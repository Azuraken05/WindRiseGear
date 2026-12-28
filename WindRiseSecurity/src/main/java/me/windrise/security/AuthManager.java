package me.windrise.security;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class AuthManager implements Listener {
    private static final int PBKDF2_ITERATIONS = 65536;
    private static final int KEY_BITS = 256;
    private static final Set<String> WEAK_PASSWORDS = Set.of(
            "123456", "1234567", "12345678", "123456789", "1234567890",
            "password", "password1", "qwerty", "qwerty123", "abc123",
            "letmein", "admin123", "minecraft", "windrise", "111111", "000000"
    );
    private static final Set<String> ALLOWED_UNAUTH_CMDS = Set.of("login", "l", "register", "reg");

    private static final class Account {
        final String key;
        String canonicalName;
        String uuid;
        String saltB64;
        String hashB64;
        String registerIp;
        String lastIp;
        long lastLoginMs;

        Account(String key, String canonicalName, String uuid, String saltB64, String hashB64,
                String registerIp, String lastIp, long lastLoginMs) {
            this.key = key;
            this.canonicalName = canonicalName;
            this.uuid = uuid;
            this.saltB64 = saltB64;
            this.hashB64 = hashB64;
            this.registerIp = registerIp;
            this.lastIp = lastIp;
            this.lastLoginMs = lastLoginMs;
        }
    }

    private final WindRiseSecurityPlugin plugin;
    private final File dataFile;
    private final SecureRandom random = new SecureRandom();

    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final Set<String> onlineNamesLower = ConcurrentHashMap.newKeySet();
    private final Set<UUID> unauthenticated = ConcurrentHashMap.newKeySet();
    private final Map<UUID, BukkitTask> reminderTasks = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> timeoutTasks = new ConcurrentHashMap<>();
    private final Map<String, Integer> failedAttempts = new ConcurrentHashMap<>();
    private final Map<String, Long> ipLockoutUntil = new ConcurrentHashMap<>();

    private Method floodgateInstanceMethod;
    private Method floodgateCheckMethod;
    private boolean floodgateChecked = false;

    public AuthManager(WindRiseSecurityPlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "auth.yml");
        load();
        for (Player p : Bukkit.getOnlinePlayers()) {
            onlineNamesLower.add(p.getName().toLowerCase(Locale.ROOT));
        }
    }

    public boolean isAuthenticated(UUID uuid) {
        return !unauthenticated.contains(uuid);
    }

    public int getRegisteredCount() {
        return accounts.size();
    }

    public int getPendingAuthCount() {
        return unauthenticated.size();
    }

    public boolean isBedrockPlayer(UUID uuid) {
        if (!floodgateChecked) {
            floodgateChecked = true;
            try {
                Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                floodgateInstanceMethod = apiClass.getMethod("getInstance");
                floodgateCheckMethod = apiClass.getMethod("isFloodgatePlayer", UUID.class);
            } catch (Throwable ignored) {
            }
        }
        if (floodgateInstanceMethod != null && floodgateCheckMethod != null) {
            try {
                Object api = floodgateInstanceMethod.invoke(null);
                if (api != null && Boolean.TRUE.equals(floodgateCheckMethod.invoke(api, uuid))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return uuid.toString().startsWith("00000000-0000-0000-");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (!plugin.getConfig().getBoolean("auth.enabled", true)) return;
        String name = event.getName();
        String key = name.toLowerCase(Locale.ROOT);
        String ip = event.getAddress() != null ? event.getAddress().getHostAddress() : "";

        // IP lockout check
        long lockUntil = ipLockoutUntil.getOrDefault(ip, 0L);
        long now = System.currentTimeMillis();
        if (lockUntil > now) {
            long sec = (lockUntil - now + 999L) / 1000L;
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    plugin.color("&cToo many failed login attempts!\n&7Please wait &f" + sec + "s &7before trying again."));
            return;
        }

        // Duplicate login check (prevents kicking/spoofing an online player)
        if (plugin.getConfig().getBoolean("auth.block-duplicate-login", true) && onlineNamesLower.contains(key)) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                    plugin.color("&cA player with this username is already online!"));
            return;
        }

        // Exact capitalization check against registered account
        Account acc = accounts.get(key);
        if (acc != null && plugin.getConfig().getBoolean("auth.enforce-exact-case", true)) {
            if (!acc.canonicalName.equals(name)) {
                event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER,
                        plugin.color("&cWrong username capitalization!\n&7Please join as &f" + acc.canonicalName));
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();
        String key = p.getName().toLowerCase(Locale.ROOT);
        onlineNamesLower.add(key);

        if (!plugin.getConfig().getBoolean("auth.enabled", true)) return;

        // Auto-login verified Bedrock / Floodgate players
        if (plugin.getConfig().getBoolean("auth.auto-login-bedrock", true) && isBedrockPlayer(u)) {
            unauthenticated.remove(u);
            p.sendMessage(plugin.color("&a&l✔ &fBedrock account verified via Floodgate — &aauto-logged in!"));
            return;
        }

        Account acc = accounts.get(key);
        String ip = getIp(p);
        long sessionMs = plugin.getConfig().getLong("auth.session-minutes", 30L) * 60_000L;
        if (acc != null && sessionMs > 0 && !ip.isEmpty() && ip.equals(acc.lastIp)
                && (System.currentTimeMillis() - acc.lastLoginMs) <= sessionMs) {
            acc.lastLoginMs = System.currentTimeMillis();
            unauthenticated.remove(u);
            p.sendMessage(plugin.color("&a&l✔ &7Session restored — welcome back, &f" + p.getName() + "&7!"));
            return;
        }

        lockPlayer(p, acc != null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();
        onlineNamesLower.remove(p.getName().toLowerCase(Locale.ROOT));
        if (unauthenticated.remove(u)) {
            unlockVisuals(p);
        }
        cancelTasks(u);
    }

    private void lockPlayer(Player p, boolean isRegistered) {
        UUID u = p.getUniqueId();
        unauthenticated.add(u);
        p.setInvulnerable(true);
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 20 * 300, 0, false, false, false));
        sendAuthPrompt(p, isRegistered);

        cancelTasks(u);
        BukkitTask rem = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!p.isOnline() || !unauthenticated.contains(u)) {
                cancelTasks(u);
                return;
            }
            sendAuthPrompt(p, accounts.containsKey(p.getName().toLowerCase(Locale.ROOT)));
        }, 160L, 160L);
        reminderTasks.put(u, rem);

        long timeoutSec = Math.max(15L, plugin.getConfig().getLong("auth.timeout-seconds", 60L));
        BukkitTask timeout = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && unauthenticated.contains(u)) {
                p.kick(plugin.color("&cAuthentication timed out!\n&7Please rejoin and "
                        + (accounts.containsKey(p.getName().toLowerCase(Locale.ROOT)) ? "use /login <password>." : "use /register <pass> <pass>.")));
            }
        }, timeoutSec * 20L);
        timeoutTasks.put(u, timeout);
    }

    private void completeAuth(Player p) {
        UUID u = p.getUniqueId();
        unauthenticated.remove(u);
        cancelTasks(u);
        unlockVisuals(p);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
        p.clearTitle();
    }

    private void unlockVisuals(Player p) {
        p.setInvulnerable(false);
        p.removePotionEffect(PotionEffectType.BLINDNESS);
    }

    public void cleanupAllOnDisable() {
        for (UUID u : new ArrayList<>(unauthenticated)) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) {
                unlockVisuals(p);
            }
            cancelTasks(u);
        }
        unauthenticated.clear();
        save();
    }

    private void cancelTasks(UUID u) {
        BukkitTask r = reminderTasks.remove(u);
        if (r != null) r.cancel();
        BukkitTask t = timeoutTasks.remove(u);
        if (t != null) t.cancel();
    }

    private void sendAuthPrompt(Player p, boolean isRegistered) {
        if (isRegistered) {
            p.showTitle(Title.title(
                    plugin.color("&e&lWINDRISE AUTH"),
                    plugin.color("&7Type &f/login <password>"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(6), Duration.ofMillis(300))
            ));
            p.sendMessage(plugin.color("&e&l[AUTH] &7Please log in using &f/login <password>"));
        } else {
            p.showTitle(Title.title(
                    plugin.color("&b&lWELCOME TO WINDRISE"),
                    plugin.color("&7Type &f/register <pass> <pass>"),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(6), Duration.ofMillis(300))
            ));
            p.sendMessage(plugin.color("&b&l[AUTH] &7Protect your account! Type &f/register <password> <confirmPassword>"));
        }
    }

    public void handleRegister(Player p, String[] args) {
        if (!plugin.getConfig().getBoolean("auth.enabled", true)) {
            p.sendMessage(plugin.color("&eAuth is currently disabled."));
            return;
        }
        if (isBedrockPlayer(p.getUniqueId()) && plugin.getConfig().getBoolean("auth.auto-login-bedrock", true)) {
            p.sendMessage(plugin.color("&aBedrock accounts are auto-verified via Floodgate — no password needed!"));
            return;
        }
        String key = p.getName().toLowerCase(Locale.ROOT);
        if (accounts.containsKey(key)) {
            p.sendMessage(plugin.color("&cThis account is already registered! Use &f/login <password>&c."));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(plugin.color("&eUsage: &f/register <password> <confirmPassword>"));
            return;
        }
        String pass = args[0];
        String confirm = args[1];
        if (!pass.equals(confirm)) {
            p.sendMessage(plugin.color("&cPasswords do not match! Try again."));
            return;
        }
        String err = validatePassword(p.getName(), pass);
        if (err != null) {
            p.sendMessage(plugin.color("&c" + err));
            return;
        }

        String ip = getIp(p);
        int maxPerIp = plugin.getConfig().getInt("auth.max-accounts-per-ip", 3);
        if (maxPerIp > 0 && !ip.isEmpty()) {
            long count = accounts.values().stream().filter(a -> ip.equals(a.registerIp)).count();
            if (count >= maxPerIp) {
                p.sendMessage(plugin.color("&cAccount limit reached for this IP (&f" + maxPerIp + "&c). Contact an admin if needed."));
                plugin.alertOps("&c[SEC] &e" + p.getName() + " &7hit IP registration limit (&f" + ip + "&7).");
                return;
            }
        }

        byte[] salt = new byte[16];
        random.nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        String hashB64 = hashPassword(pass, salt);
        Account acc = new Account(key, p.getName(), p.getUniqueId().toString(), saltB64, hashB64, ip, ip, System.currentTimeMillis());
        accounts.put(key, acc);
        save();
        completeAuth(p);
        p.sendMessage(plugin.color("&a&l✔ Registered & logged in! &7Welcome to WindRise, &f" + p.getName() + "&7!"));
    }

    public void handleLogin(Player p, String[] args) {
        if (!plugin.getConfig().getBoolean("auth.enabled", true)) {
            p.sendMessage(plugin.color("&eAuth is currently disabled."));
            return;
        }
        if (isAuthenticated(p.getUniqueId())) {
            p.sendMessage(plugin.color("&aYou are already logged in!"));
            return;
        }
        String key = p.getName().toLowerCase(Locale.ROOT);
        Account acc = accounts.get(key);
        if (acc == null) {
            p.sendMessage(plugin.color("&eYou aren't registered yet! Use &f/register <password> <confirmPassword>&e."));
            return;
        }
        if (args.length < 1) {
            p.sendMessage(plugin.color("&eUsage: &f/login <password>"));
            return;
        }
        String ip = getIp(p);
        if (verifyPassword(args[0], acc.saltB64, acc.hashB64)) {
            failedAttempts.remove(ip);
            ipLockoutUntil.remove(ip);
            acc.lastIp = ip;
            acc.lastLoginMs = System.currentTimeMillis();
            save();
            completeAuth(p);
            p.sendMessage(plugin.color("&a&l✔ Logged in! &7Welcome back, &f" + p.getName() + "&7!"));
        } else {
            int maxFails = Math.max(1, plugin.getConfig().getInt("auth.max-failed-attempts", 5));
            int fails = failedAttempts.merge(ip, 1, Integer::sum);
            int left = Math.max(0, maxFails - fails);
            if (fails >= maxFails) {
                long lockMin = Math.max(1L, plugin.getConfig().getLong("auth.lockout-minutes", 5L));
                ipLockoutUntil.put(ip, System.currentTimeMillis() + lockMin * 60_000L);
                failedAttempts.remove(ip);
                plugin.alertOps("&c[SEC] &e" + p.getName() + " &7(" + ip + ") locked out for &f" + lockMin + "m &7after failed logins!");
                p.kick(plugin.color("&cToo many failed login attempts!\n&7Locked out for &f" + lockMin + " minute(s)&7."));
            } else {
                p.sendMessage(plugin.color("&cWrong password! Attempts left: &f" + left));
            }
        }
    }

    public void handleChangePassword(Player p, String[] args) {
        if (!isAuthenticated(p.getUniqueId())) {
            p.sendMessage(plugin.color("&cPlease log in first!"));
            return;
        }
        if (args.length < 2) {
            p.sendMessage(plugin.color("&eUsage: &f/changepassword <oldPassword> <newPassword>"));
            return;
        }
        String key = p.getName().toLowerCase(Locale.ROOT);
        Account acc = accounts.get(key);
        if (acc == null) {
            p.sendMessage(plugin.color("&cYou do not have a registered password."));
            return;
        }
        if (!verifyPassword(args[0], acc.saltB64, acc.hashB64)) {
            p.sendMessage(plugin.color("&cOld password is incorrect!"));
            return;
        }
        String err = validatePassword(p.getName(), args[1]);
        if (err != null) {
            p.sendMessage(plugin.color("&c" + err));
            return;
        }
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        acc.saltB64 = Base64.getEncoder().encodeToString(salt);
        acc.hashB64 = hashPassword(args[1], salt);
        save();
        p.sendMessage(plugin.color("&a&l✔ Password updated successfully!"));
    }

    public void handleLogout(Player p) {
        if (!plugin.getConfig().getBoolean("auth.enabled", true)) return;
        String key = p.getName().toLowerCase(Locale.ROOT);
        Account acc = accounts.get(key);
        if (acc == null) {
            p.sendMessage(plugin.color("&eYou do not have a registered password (Bedrock auto-login?)."));
            return;
        }
        acc.lastLoginMs = 0L;
        save();
        lockPlayer(p, true);
        p.sendMessage(plugin.color("&eLogged out! Use &f/login <password> &eto continue."));
    }

    public boolean adminResetPassword(String name, String newPass) {
        String key = name.toLowerCase(Locale.ROOT);
        Account acc = accounts.get(key);
        if (acc == null) return false;
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        acc.saltB64 = Base64.getEncoder().encodeToString(salt);
        acc.hashB64 = hashPassword(newPass, salt);
        acc.lastLoginMs = 0L;
        save();
        return true;
    }

    public boolean adminUnregister(String name) {
        String key = name.toLowerCase(Locale.ROOT);
        Account removed = accounts.remove(key);
        if (removed == null) return false;
        save();
        return true;
    }

    public boolean adminForceLogin(Player target) {
        if (target == null || !target.isOnline()) return false;
        if (!unauthenticated.contains(target.getUniqueId())) return false;
        completeAuth(target);
        target.sendMessage(plugin.color("&aYou were logged in by an administrator."));
        return true;
    }

    public List<String> getAltsForPlayer(String name) {
        Account acc = accounts.get(name.toLowerCase(Locale.ROOT));
        if (acc == null) return List.of();
        Set<String> ips = new HashSet<>();
        if (acc.registerIp != null && !acc.registerIp.isEmpty()) ips.add(acc.registerIp);
        if (acc.lastIp != null && !acc.lastIp.isEmpty()) ips.add(acc.lastIp);
        if (ips.isEmpty()) return List.of(acc.canonicalName);

        List<String> out = new ArrayList<>();
        for (Account other : accounts.values()) {
            if (ips.contains(other.registerIp) || ips.contains(other.lastIp)) {
                out.add(other.canonicalName);
            }
        }
        Collections.sort(out);
        return out;
    }

    private String validatePassword(String username, String pass) {
        int min = plugin.getConfig().getInt("auth.min-password-length", 6);
        int max = plugin.getConfig().getInt("auth.max-password-length", 32);
        if (pass.length() < min) return "Password must be at least " + min + " characters long.";
        if (pass.length() > max) return "Password cannot exceed " + max + " characters.";
        if (plugin.getConfig().getBoolean("auth.block-weak-passwords", true)) {
            String low = pass.toLowerCase(Locale.ROOT);
            if (WEAK_PASSWORDS.contains(low) || low.equals(username.toLowerCase(Locale.ROOT))) {
                return "Password is too weak or matches your username. Pick a stronger password!";
            }
        }
        return null;
    }

    private String hashPassword(String password, byte[] salt) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] hash = skf.generateSecret(spec).getEncoded();
            spec.clearPassword();
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception e) {
            throw new IllegalStateException("Password hashing failed", e);
        }
    }

    private boolean verifyPassword(String input, String saltB64, String expectedHashB64) {
        try {
            byte[] salt = Base64.getDecoder().decode(saltB64);
            byte[] expected = Base64.getDecoder().decode(expectedHashB64);
            PBEKeySpec spec = new PBEKeySpec(input.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            byte[] actual = skf.generateSecret(spec).getEncoded();
            spec.clearPassword();
            return MessageDigest.isEqual(actual, expected);
        } catch (Exception e) {
            return false;
        }
    }

    private static String getIp(Player p) {
        if (p.getAddress() == null || p.getAddress().getAddress() == null) return "";
        return p.getAddress().getAddress().getHostAddress();
    }

    // ==================== LOCKDOWN LISTENERS WHILE UNAUTHENTICATED ====================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!unauthenticated.contains(event.getPlayer().getUniqueId())) return;
        Location f = event.getFrom();
        Location t = event.getTo();
        if (t == null) return;
        if (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ()) {
            Location lock = f.clone();
            lock.setYaw(t.getYaw());
            lock.setPitch(t.getPitch());
            event.setTo(lock);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.color("&cLog in first before chatting! (&f/login <password>&c)"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!unauthenticated.contains(event.getPlayer().getUniqueId())) return;
        String msg = event.getMessage().trim();
        String label = msg.startsWith("/") ? msg.substring(1) : msg;
        int space = label.indexOf(' ');
        if (space >= 0) label = label.substring(0, space);
        int colon = label.indexOf(':');
        if (colon >= 0) label = label.substring(colon + 1);
        if (!ALLOWED_UNAUTH_CMDS.contains(label.toLowerCase(Locale.ROOT))) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.color("&cPlease authenticate first! (&f/login <pass> &cor &f/register <pass> <pass>&c)"));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player p && unauthenticated.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInvOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player p && unauthenticated.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && unauthenticated.contains(p.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (unauthenticated.contains(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && unauthenticated.contains(p.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDealDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player p && unauthenticated.contains(p.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHunger(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player p && unauthenticated.contains(p.getUniqueId())) event.setCancelled(true);
    }

    public void load() {
        accounts.clear();
        if (!dataFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection sec = yml.getConfigurationSection("accounts");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            String base = key + ".";
            String canonical = sec.getString(base + "canonical-name", key);
            String uuid = sec.getString(base + "uuid", "");
            String salt = sec.getString(base + "salt", "");
            String hash = sec.getString(base + "hash", "");
            String regIp = sec.getString(base + "register-ip", "");
            String lastIp = sec.getString(base + "last-ip", "");
            long lastMs = sec.getLong(base + "last-login-ms", 0L);
            if (!salt.isEmpty() && !hash.isEmpty()) {
                accounts.put(key.toLowerCase(Locale.ROOT), new Account(key.toLowerCase(Locale.ROOT), canonical, uuid, salt, hash, regIp, lastIp, lastMs));
            }
        }
    }

    public synchronized void save() {
        plugin.getDataFolder().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        for (Account a : accounts.values()) {
            String base = "accounts." + a.key;
            yml.set(base + ".canonical-name", a.canonicalName);
            yml.set(base + ".uuid", a.uuid);
            yml.set(base + ".salt", a.saltB64);
            yml.set(base + ".hash", a.hashB64);
            yml.set(base + ".register-ip", a.registerIp);
            yml.set(base + ".last-ip", a.lastIp);
            yml.set(base + ".last-login-ms", a.lastLoginMs);
        }
        try {
            yml.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save auth.yml: " + e.getMessage());
        }
    }
}
