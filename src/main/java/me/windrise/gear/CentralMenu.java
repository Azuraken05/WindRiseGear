package me.windrise.gear;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;

public final class CentralMenu implements CommandExecutor, TabCompleter, Listener {
    private static final String ACTION_ARMOR = "hub_armor";
    private static final String ACTION_JOBS = "hub_jobs";
    private static final String ACTION_CLASSES = "hub_classes";
    private static final String ACTION_RANKINGS = "hub_rankings";
    private static final String ACTION_DAILY = "hub_daily";
    private static final String ACTION_DUNGEON = "hub_dungeon";
    private static final String ACTION_RTP = "hub_rtp";
    private static final String ACTION_GUIDE = "hub_guide";
    private static final String ACTION_BACK_HUB = "open_hub";
    private static final String ACTION_TOPIC_PREFIX = "guide_topic_";

    private static final List<String> GUIDE_TOPIC_KEYS = List.of(
            "jobs", "classes", "shop", "boss-arena", "wave-events", "earn-money"
    );

    private final GearPlugin plugin;
    private final DataStore dataStore;
    private final ItemFactory items;

    private final Map<UUID, WarmupState> activeWarmups = new HashMap<>();
    private final Map<UUID, Long> cooldownUntilMs = new HashMap<>();
    private final Map<UUID, Long> lastMenuInteractMs = new HashMap<>();
    private final Set<UUID> pendingRespawnMenu = new HashSet<>();
    private final Set<UUID> hubSpeedPlayers = new HashSet<>();
    private BukkitTask zonePerksTask;

    private record WarmupState(BukkitTask task, Location startLocation) {}

    public CentralMenu(GearPlugin plugin, DataStore dataStore, ItemFactory items) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.items = items;
    }

    public void startZonePerksTask() {
        if (zonePerksTask != null) {
            zonePerksTask.cancel();
            zonePerksTask = null;
        }
        zonePerksTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            boolean enabled = plugin.getConfig().getBoolean("central.zone.enabled", true);
            int speedAmp = plugin.getConfig().getInt("central.zone.speed-amplifier", 0);

            for (Player player : Bukkit.getOnlinePlayers()) {
                UUID uuid = player.getUniqueId();
                if (enabled && speedAmp >= 0 && !player.isDead() && isInCentralZone(player.getLocation())) {
                    PotionEffect existing = player.getPotionEffect(PotionEffectType.SPEED);
                    if (existing == null || existing.getAmplifier() <= speedAmp) {
                        player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, speedAmp, true, false, false));
                        hubSpeedPlayers.add(uuid);
                    }
                } else if (hubSpeedPlayers.remove(uuid)) {
                    PotionEffect existing = player.getPotionEffect(PotionEffectType.SPEED);
                    if (existing != null && existing.getAmplifier() == speedAmp && existing.getDuration() <= 85) {
                        player.removePotionEffect(PotionEffectType.SPEED);
                    }
                }
            }
        }, 20L, 40L);
    }

    public boolean isInCentralZone(Location loc) {
        if (!plugin.getConfig().getBoolean("central.zone.enabled", true)) return false;
        if (loc == null || loc.getWorld() == null) return false;
        Location center = dataStore.getCentralLocation();
        if (center == null || center.getWorld() == null || !center.getWorld().equals(loc.getWorld())) return false;
        int radius = plugin.getConfig().getInt("central.zone.radius", 90);
        if (radius <= 0) return false;
        return Math.abs(loc.getBlockX() - center.getBlockX()) <= radius
                && Math.abs(loc.getBlockZ() - center.getBlockZ()) <= radius;
    }

    public void shutdown() {
        if (zonePerksTask != null) {
            zonePerksTask.cancel();
            zonePerksTask = null;
        }
        hubSpeedPlayers.clear();
        for (WarmupState state : activeWarmups.values()) {
            state.task().cancel();
        }
        activeWarmups.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if ("menu".equals(cmd)) {
            return handleMenuCommand(sender, args);
        }
        return handleCentralCommand(sender, args);
    }

    private boolean handleMenuCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("item")) {
            if (hasServerMenuItem(player)) {
                player.sendMessage(plugin.color("&eYou already have the Server Menu item in your inventory."));
                return true;
            }
            giveMenuItem(player);
            player.sendMessage(plugin.color("&aYou received your &bServer Menu &aitem!"));
            return true;
        }
        openHub(player);
        return true;
    }

    private boolean handleCentralCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("set")) {
            if (!player.hasPermission("windrisegear.admin")) {
                player.sendMessage(plugin.color("&cYou do not have permission to do that."));
                return true;
            }
            dataStore.setCentralLocation(player.getLocation());
            int r = plugin.getConfig().getInt("central.zone.radius", 90);
            player.sendMessage(plugin.color("&aCentral location saved to your current position. Zone perks square radius: &f" + r + "&a."));
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("radius")) {
            if (!player.hasPermission("windrisegear.admin")) {
                player.sendMessage(plugin.color("&cYou do not have permission to do that."));
                return true;
            }
            if (args.length < 2) {
                int current = plugin.getConfig().getInt("central.zone.radius", 90);
                player.sendMessage(plugin.color("&eUsage: /central radius <5-500> (current: " + current + ")"));
                return true;
            }
            int radius;
            try {
                radius = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                player.sendMessage(plugin.color("&cInvalid radius number."));
                return true;
            }
            if (radius < 5 || radius > 500) {
                player.sendMessage(plugin.color("&cRadius must be between 5 and 500."));
                return true;
            }
            plugin.getConfig().set("central.zone.radius", radius);
            plugin.saveConfig();
            player.sendMessage(plugin.color("&aCentral zone radius set to &f" + radius + " &ablocks (square)."));
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("npc")) {
            if (!player.hasPermission("windrisegear.admin")) {
                player.sendMessage(plugin.color("&cYou do not have permission to do that."));
                return true;
            }
            plugin.getHubNpcManager().handleNpcCommand(player, args);
            return true;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("menu")) {
            openHub(player);
            return true;
        }
        startCentralTeleport(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if ("menu".equalsIgnoreCase(command.getName())) {
            if (args.length == 1) addMatch(out, args[0].toLowerCase(Locale.ROOT), "item");
            return out;
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            addMatch(out, prefix, "menu");
            if (sender.hasPermission("windrisegear.admin")) {
                addMatch(out, prefix, "set");
                addMatch(out, prefix, "radius");
                addMatch(out, prefix, "npc");
            }
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("npc") && sender.hasPermission("windrisegear.admin")) {
            return plugin.getHubNpcManager().tabComplete(args);
        }
        return out;
    }

    private void startCentralTeleport(Player player) {
        if (!dataStore.hasCentralLocation()) {
            player.sendMessage(plugin.color("&cCentral has not been set yet. Ask an admin to run /central set."));
            return;
        }
        Location target = dataStore.getCentralLocation();
        if (target == null) {
            player.sendMessage(plugin.color("&cCentral world is currently unavailable."));
            return;
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        long cdUntil = cooldownUntilMs.getOrDefault(uuid, 0L);
        if (now < cdUntil) {
            long left = (cdUntil - now + 999L) / 1000L;
            player.sendMessage(plugin.color("&cPlease wait &f" + left + "s &cbefore using /central again."));
            return;
        }

        cancelWarmup(uuid, false, null);

        int warmup = Math.max(0, plugin.getConfig().getInt("central.warmup-seconds", 5));
        int cooldown = Math.max(0, plugin.getConfig().getInt("central.cooldown-seconds", 30));

        if (warmup == 0) {
            player.teleport(target);
            if (cooldown > 0) cooldownUntilMs.put(uuid, now + cooldown * 1000L);
            player.sendMessage(plugin.color("&aTeleported to &bCentral&a!"));
            return;
        }

        Location start = player.getLocation().clone();
        player.sendMessage(plugin.color("&eTeleporting to &bCentral &ein &f" + warmup + "s&e. Do not move!"));

        final int[] remaining = {warmup};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || player.isDead()) {
                cancelWarmup(uuid, false, null);
                return;
            }
            remaining[0]--;
            if (remaining[0] <= 0) {
                cancelWarmup(uuid, false, null);
                Location dest = dataStore.getCentralLocation();
                if (dest == null) {
                    player.sendMessage(plugin.color("&cCentral world is currently unavailable."));
                    return;
                }
                player.teleport(dest);
                int cd = Math.max(0, plugin.getConfig().getInt("central.cooldown-seconds", 30));
                if (cd > 0) cooldownUntilMs.put(uuid, System.currentTimeMillis() + cd * 1000L);
                player.sendMessage(plugin.color("&aTeleported to &bCentral&a!"));
            } else if (remaining[0] <= 3) {
                player.sendMessage(plugin.color("&eTeleporting in &f" + remaining[0] + "s..."));
            }
        }, 20L, 20L);

        activeWarmups.put(uuid, new WarmupState(task, start));
    }

    private void cancelWarmup(UUID uuid, boolean notify, Player player) {
        WarmupState state = activeWarmups.remove(uuid);
        if (state != null) {
            state.task().cancel();
            if (notify && player != null && player.isOnline()) {
                player.sendMessage(plugin.color("&cTeleport cancelled because you moved."));
            }
        }
    }

    public void openHub(Player player) {
        if (!player.isOnline()) return;

        String title = plugin.getConfig().getString("central.menu.title", "&bWindRise Hub");
        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.CENTRAL_HUB);
        Inventory inv = Bukkit.createInventory(holder, 36, plugin.guiComponent(title));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        String classesCmd = plugin.getConfig().getString("central.menu.classes-command", "class");
        boolean showClasses = classesCmd != null && !classesCmd.trim().isEmpty();
        String rtpCmd = plugin.getConfig().getString("central.menu.rtp-command", "rtp");
        boolean showRtp = rtpCmd != null && !rtpCmd.trim().isEmpty();
        String dungeonCmd = plugin.getConfig().getString("central.menu.dungeon-command", "dungeon");
        boolean showDungeon = dungeonCmd != null && !dungeonCmd.trim().isEmpty();
        boolean dailyReady = plugin.getDailyRewardManager().canClaimToday(player.getUniqueId());

        ItemStack armorBtn = items.guiItem(Material.NETHERITE_CHESTPLATE, "&bArmor Shop",
                List.of("&7Buy special WindRise armor", "&7with money and Boss Cores.", "", "&aClick to open!"),
                ACTION_ARMOR);
        ItemStack jobsBtn = items.guiItem(Material.IRON_PICKAXE, "&aJobs",
                List.of("&7Earn money by working jobs.", "", "&aClick to open!"),
                ACTION_JOBS);
        ItemStack classesBtn = items.guiItem(Material.ENCHANTED_BOOK, "&dClasses",
                List.of("&7Choose or view your Mage class.", "", "&aClick to open!"),
                ACTION_CLASSES);
        ItemStack rankingsBtn = items.guiItem(Material.GOLD_INGOT, "&6Rankings",
                List.of("&7View the server Top 10", "&7leaderboards and your rank.", "", "&aClick to open!"),
                ACTION_RANKINGS);
        ItemStack dailyBtn = items.guiItem(dailyReady ? Material.EMERALD_BLOCK : Material.CHEST,
                dailyReady ? "&a&lDaily Rewards &e(READY!)" : "&6Daily Rewards",
                dailyReady
                        ? List.of("&7Claim your daily login streak", "&7for cash, items & Boss Cores!", "", "&aClick to claim!")
                        : List.of("&7Check your 7-day login streak.", "&7Already claimed today.", "", "&eClick to view!"),
                ACTION_DAILY);
        ItemStack dungeonBtn = items.guiItem(Material.ENDER_EYE, "&5&lInfinite Dungeon",
                List.of("&7Conquer endless floors with changing", "&7terrains, checkpoints & Floor 50+ OP Bosses!", "", "&aClick to enter!"),
                ACTION_DUNGEON);
        ItemStack rtpBtn = items.guiItem(Material.COMPASS, "&2Wilderness (RTP)",
                List.of("&7Teleport to a random safe", "&7location to start your base.", "", "&aClick to teleport!"),
                ACTION_RTP);
        ItemStack guideBtn = items.guiItem(Material.BOOK, "&eNew Player Guide",
                List.of("&7Learn about jobs, classes, shop,", "&7bosses, waves, and earning money.", "", "&aClick to open!"),
                ACTION_GUIDE);

        if (showClasses) {
            inv.setItem(10, armorBtn);
            inv.setItem(12, jobsBtn);
            inv.setItem(14, classesBtn);
            inv.setItem(16, rankingsBtn);
        } else {
            inv.setItem(11, armorBtn);
            inv.setItem(13, jobsBtn);
            inv.setItem(15, rankingsBtn);
        }

        List<ItemStack> row3 = new ArrayList<>(4);
        row3.add(dailyBtn);
        if (showDungeon) row3.add(dungeonBtn);
        if (showRtp) row3.add(rtpBtn);
        row3.add(guideBtn);

        int[] row3Slots = switch (row3.size()) {
            case 4 -> new int[]{19, 21, 23, 25};
            case 3 -> new int[]{20, 22, 24};
            default -> new int[]{21, 23};
        };
        for (int i = 0; i < row3.size() && i < row3Slots.length; i++) {
            inv.setItem(row3Slots[i], row3.get(i));
        }

        player.openInventory(inv);
    }

    public void handleHubClick(Player player, String action) {
        switch (action) {
            case ACTION_ARMOR -> plugin.getArmorShop().open(player);
            case ACTION_JOBS -> runMenuCommand(player, plugin.getConfig().getString("central.menu.jobs-command", "jobs browse"));
            case ACTION_CLASSES -> runMenuCommand(player, plugin.getConfig().getString("central.menu.classes-command", ""));
            case ACTION_RANKINGS -> plugin.getRankingsManager().openOverview(player);
            case ACTION_DAILY -> plugin.getDailyRewardManager().open(player);
            case ACTION_DUNGEON -> runMenuCommand(player, plugin.getConfig().getString("central.menu.dungeon-command", "dungeon"));
            case ACTION_RTP -> runMenuCommand(player, plugin.getConfig().getString("central.menu.rtp-command", "rtp"));
            case ACTION_GUIDE -> openGuide(player);
            default -> {}
        }
    }

    public void runMenuCommand(Player player, String rawCmd) {
        if (rawCmd == null || rawCmd.trim().isEmpty()) return;
        String clean = rawCmd.trim();
        if (clean.startsWith("/")) clean = clean.substring(1);
        final String commandToRun = clean;
        player.closeInventory();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                player.performCommand(commandToRun);
            }
        });
    }

    public void openGuide(Player player) {
        if (!player.isOnline()) return;

        String title = plugin.getConfig().getString("guide.title", "&bNew Player Guide");
        GuiHolder holder = new GuiHolder(GuiHolder.MenuType.GUIDE);
        Inventory inv = Bukkit.createInventory(holder, 27, plugin.guiComponent(title));
        holder.setInventory(inv);

        ItemStack filler = items.fillerPane();
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }

        int[] slots = {10, 11, 12, 14, 15, 16};
        for (int i = 0; i < GUIDE_TOPIC_KEYS.size() && i < slots.length; i++) {
            String key = GUIDE_TOPIC_KEYS.get(i);
            ConfigurationSection sec = plugin.getConfig().getConfigurationSection("guide.topics." + key);
            if (sec == null) continue;
            String topicTitle = sec.getString("title", "&e" + key);
            String matName = sec.getString("material", "BOOK");
            Material mat = Material.matchMaterial(matName == null ? "BOOK" : matName);
            if (mat == null || mat.isAir()) mat = Material.BOOK;
            List<String> lines = new ArrayList<>(sec.getStringList("lines"));
            lines.add("");
            lines.add("&8Click to print in chat");
            inv.setItem(slots[i], items.guiItem(mat, topicTitle, lines, ACTION_TOPIC_PREFIX + key));
        }

        inv.setItem(22, items.guiItem(Material.ARROW, "&7Back to Main Menu", List.of("&8Return to WindRise Hub"), ACTION_BACK_HUB));
        player.openInventory(inv);
    }

    public void handleGuideClick(Player player, String action) {
        if (ACTION_BACK_HUB.equals(action)) {
            openHub(player);
            return;
        }
        if (action.startsWith(ACTION_TOPIC_PREFIX)) {
            String key = action.substring(ACTION_TOPIC_PREFIX.length());
            ConfigurationSection sec = plugin.getConfig().getConfigurationSection("guide.topics." + key);
            if (sec == null) return;
            player.closeInventory();
            player.sendMessage(plugin.color("&8&m----------------------------------------"));
            player.sendMessage(plugin.color(sec.getString("title", key)));
            for (String line : sec.getStringList("lines")) {
                player.sendMessage(plugin.color(line));
            }
            player.sendMessage(plugin.color("&8&m----------------------------------------"));
        }
    }

    public boolean hasServerMenuItem(Player player) {
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (items.isServerMenu(stack)) return true;
        }
        for (ItemStack stack : player.getInventory().getArmorContents()) {
            if (items.isServerMenu(stack)) return true;
        }
        return items.isServerMenu(player.getInventory().getItemInOffHand());
    }

    private void giveMenuItem(Player player) {
        ItemStack star = items.createServerMenuItem();
        ItemStack slot8 = player.getInventory().getItem(8);
        if (slot8 == null || slot8.getType().isAir()) {
            player.getInventory().setItem(8, star);
        } else {
            plugin.giveOrDrop(player, star);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        dataStore.recordPlayerName(uuid, player.getName());

        boolean firstJoin = !player.hasPlayedBefore() && !dataStore.hasBeenWelcomed(uuid);
        boolean needsMenuItem = !dataStore.hasReceivedMenuItem(uuid);
        boolean restoreAfterDeath = pendingRespawnMenu.remove(uuid) && !player.isDead();

        if (firstJoin) {
            dataStore.markWelcomed(uuid);
        }
        if (needsMenuItem) {
            dataStore.markMenuItemGiven(uuid);
        }

        if (firstJoin || needsMenuItem || restoreAfterDeath) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                if (firstJoin) {
                    Location central = dataStore.getCentralLocation();
                    if (central != null) {
                        player.teleport(central);
                    }
                    String t = plugin.getConfig().getString("central.welcome.title", "&b&lWelcome!");
                    String sub = plugin.getConfig().getString("central.welcome.subtitle", "");
                    Title title = Title.title(
                            plugin.color(t),
                            plugin.color(sub),
                            Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(4), Duration.ofSeconds(1))
                    );
                    player.showTitle(title);
                    for (String line : plugin.getConfig().getStringList("central.welcome.chat")) {
                        player.sendMessage(plugin.color(line));
                    }
                }
                if ((needsMenuItem || restoreAfterDeath) && !hasServerMenuItem(player)) {
                    giveMenuItem(player);
                }
            }, 2L);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        WarmupState state = activeWarmups.get(uuid);
        if (state == null || event.getTo() == null) return;

        Location start = state.startLocation();
        Location to = event.getTo();
        if (start.getWorld() == null || !start.getWorld().equals(to.getWorld())
                || start.distanceSquared(to) > 0.09) {
            cancelWarmup(uuid, true, event.getPlayer());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cancelWarmup(uuid, false, null);
        lastMenuInteractMs.remove(uuid);
        hubSpeedPlayers.remove(uuid);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCentralPvp(EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("central.zone.no-pvp", true)) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = resolvePlayerAttacker(event.getDamager());
        if (attacker == null || attacker.equals(victim)) return;

        if (isInCentralZone(victim.getLocation()) || isInCentralZone(attacker.getLocation())) {
            event.setCancelled(true);
        }
    }

    private Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj) {
            ProjectileSource src = proj.getShooter();
            if (src instanceof Player p) return p;
        }
        if (damager instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player p) {
            return p;
        }
        if (damager instanceof Tameable tame && tame.getOwner() instanceof Player p) {
            return p;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCentralFallDamage(EntityDamageEvent event) {
        if (!plugin.getConfig().getBoolean("central.zone.no-fall-damage", true)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
        if (event.getEntity() instanceof Player player && isInCentralZone(player.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCentralHunger(FoodLevelChangeEvent event) {
        if (!plugin.getConfig().getBoolean("central.zone.no-hunger", true)) return;
        if (event.getEntity() instanceof Player player
                && event.getFoodLevel() < player.getFoodLevel()
                && isInCentralZone(player.getLocation())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack stack = event.getItem();
        if (!items.isServerMenu(stack)) return;

        event.setCancelled(true);
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        long prev = lastMenuInteractMs.getOrDefault(player.getUniqueId(), 0L);
        if (now - prev < 250L) return;
        lastMenuInteractMs.put(player.getUniqueId(), now);

        openHub(player);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        if (items.isServerMenu(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof ItemFrame)) return;
        EquipmentSlot hand = event.getHand();
        ItemStack held = hand == EquipmentSlot.OFF_HAND
                ? event.getPlayer().getInventory().getItemInOffHand()
                : event.getPlayer().getInventory().getItemInMainHand();
        if (items.isServerMenu(held)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClickProtectMenu(InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof GuiHolder) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        ClickType click = event.getClick();

        if ((click == ClickType.DROP || click == ClickType.CONTROL_DROP) && items.isServerMenu(current)) {
            event.setCancelled(true);
            return;
        }
        if (event.getSlotType() == InventoryType.SlotType.OUTSIDE && items.isServerMenu(cursor)) {
            event.setCancelled(true);
            return;
        }
        if (event.getView().getTopInventory().getType() != InventoryType.CRAFTING) {
            if (items.isServerMenu(current) || items.isServerMenu(cursor)) {
                event.setCancelled(true);
                return;
            }
            if (click == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
                ItemStack hotbar = player.getInventory().getItem(event.getHotbarButton());
                if (items.isServerMenu(hotbar)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        cancelWarmup(player.getUniqueId(), false, null);

        if (event.getKeepInventory()) return;
        boolean removed = event.getDrops().removeIf(items::isServerMenu);
        if (removed) {
            pendingRespawnMenu.add(player.getUniqueId());
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!pendingRespawnMenu.remove(player.getUniqueId())) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && !hasServerMenuItem(player)) {
                giveMenuItem(player);
            }
        }, 1L);
    }

    private static void addMatch(List<String> out, String prefix, String candidate) {
        if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            out.add(candidate);
        }
    }
}
