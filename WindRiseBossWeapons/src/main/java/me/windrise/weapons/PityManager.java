package me.windrise.weapons;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class PityManager implements Listener {
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final BossWeaponsPlugin plugin;
    private final WeaponRegistry registry;
    private final ItemUpgrader upgrader;
    private final ProtectionBridge protection;
    private final File dataFile;

    private final Map<UUID, Integer> pityCount = new HashMap<>();
    private final Map<UUID, Integer> totalKills = new HashMap<>();
    private final Map<UUID, Integer> totalWins = new HashMap<>();
    private final Map<UUID, Map<UUID, Double>> bossDamage = new HashMap<>();

    public PityManager(BossWeaponsPlugin plugin, WeaponRegistry registry, ItemUpgrader upgrader, ProtectionBridge protection) {
        this.plugin = plugin;
        this.registry = registry;
        this.upgrader = upgrader;
        this.protection = protection;
        this.dataFile = new File(plugin.getDataFolder(), "pity.yml");
        load();
    }

    public void startCleanupTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            bossDamage.keySet().removeIf(id -> {
                Entity e = Bukkit.getEntity(id);
                return e == null || !e.isValid() || e.isDead();
            });
        }, 6000L, 6000L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("pity.enabled", true)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;
        if (victim instanceof Player) return;

        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker == null) return;

        if (resolveBossProfile(victim) == null) return;

        double dealt = event.getFinalDamage();
        if (dealt <= 0.0) return;
        double tracked = Math.max(1.0, dealt);
        bossDamage.computeIfAbsent(victim.getUniqueId(), k -> new HashMap<>())
                .merge(attacker.getUniqueId(), tracked, Double::sum);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity dead = event.getEntity();
        Map<UUID, Double> dmgMap = bossDamage.remove(dead.getUniqueId());
        if (!plugin.getConfig().getBoolean("pity.enabled", true)) return;
        if (dead instanceof Player) return;

        BossWeaponProfile prof = resolveBossProfile(dead);
        if (prof == null) return;

        double minDamage = plugin.getConfig().getDouble("pity.min-damage", 10.0);
        Set<UUID> participants = new LinkedHashSet<>();
        if (dmgMap != null) {
            for (var e : dmgMap.entrySet()) {
                if (e.getValue() >= minDamage) {
                    participants.add(e.getKey());
                }
            }
        }
        Player killer = dead.getKiller();
        if (killer != null) {
            participants.add(killer.getUniqueId());
        }
        if (participants.isEmpty()) return;

        int hardPity = Math.max(1, plugin.getConfig().getInt("pity.hard-pity", 10));
        boolean broadcast = plugin.getConfig().getBoolean("pity.broadcast-pity-drops", true);
        boolean changed = false;

        for (UUID u : participants) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline()) continue;

            int kills = totalKills.merge(u, 1, Integer::sum);
            int curPity = pityCount.merge(u, 1, Integer::sum);
            changed = true;

            double chance = getChanceForKill(curPity);
            boolean won = ThreadLocalRandom.current().nextDouble(100.0) < chance;

            if (won) {
                int wonAt = curPity;
                pityCount.put(u, 0);
                totalWins.merge(u, 1, Integer::sum);

                ItemStack weapon = upgrader.createFresh(prof);
                Map<Integer, ItemStack> overflow = p.getInventory().addItem(weapon);
                for (ItemStack rem : overflow.values()) {
                    p.getWorld().dropItemNaturally(p.getLocation(), rem);
                }

                p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.0f);
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.2f);
                p.sendMessage(plugin.color(
                        "&d&l★ MYTHIC PITY DROP! &fYou received &d" + prof.canonicalName()
                                + " &ffrom &e" + prof.bossDisplayName()
                                + " &8(Pity " + wonAt + "/" + hardPity + " • Kill #" + kills + ")&f!"
                ));

                if (broadcast) {
                    Bukkit.broadcast(plugin.color(
                            "&d&l[PITY DROP] &e" + p.getName()
                                    + " &fclaimed &d" + prof.canonicalName()
                                    + " &ffrom &6" + prof.bossDisplayName()
                                    + " &8(Pity " + wonAt + "/" + hardPity + ")&f!"
                    ));
                }
            } else {
                double nextChance = getChanceForKill(curPity + 1);
                p.sendMessage(plugin.color(
                        "&e✦ Boss Pity: &f" + curPity + "/" + hardPity
                                + " &7(Next kill drop chance: &a" + formatPct(nextChance)
                                + "&7) &8— /pity"
                ));
            }
        }

        if (changed) save();
    }

    public double getChanceForKill(int killNumberAfterIncrement) {
        int hardPity = Math.max(1, plugin.getConfig().getInt("pity.hard-pity", 10));
        int softStart = Math.max(1, plugin.getConfig().getInt("pity.soft-pity-start", 6));
        double baseChance = Math.max(0.0, plugin.getConfig().getDouble("pity.base-chance", 5.0));
        double softStep = Math.max(0.0, plugin.getConfig().getDouble("pity.soft-pity-step", 15.0));

        if (killNumberAfterIncrement >= hardPity) {
            return 100.0;
        }
        if (killNumberAfterIncrement >= softStart) {
            return Math.min(95.0, baseChance + (killNumberAfterIncrement - softStart + 1) * softStep);
        }
        return Math.min(100.0, baseChance);
    }

    public void setPity(UUID uuid, int value) {
        pityCount.put(uuid, Math.max(0, value));
        save();
    }

    public void sendPityStatus(CommandSender viewer, OfflinePlayer target) {
        UUID u = target.getUniqueId();
        int hardPity = Math.max(1, plugin.getConfig().getInt("pity.hard-pity", 10));
        int curPity = pityCount.getOrDefault(u, 0);
        int kills = totalKills.getOrDefault(u, 0);
        int wins = totalWins.getOrDefault(u, 0);
        double nextChance = getChanceForKill(curPity + 1);
        int softStart = Math.max(1, plugin.getConfig().getInt("pity.soft-pity-start", 6));

        int barLen = Math.min(20, Math.max(10, hardPity));
        int filled = (int) Math.round(Math.min(1.0, curPity / (double) hardPity) * barLen);
        StringBuilder bar = new StringBuilder("&d");
        for (int i = 0; i < filled; i++) bar.append("■");
        bar.append("&8");
        for (int i = filled; i < barLen; i++) bar.append("■");

        String name = target.getName() != null ? target.getName() : u.toString();
        viewer.sendMessage(plugin.color("&d&l✦ Boss Weapon Pity &8— &f" + name));
        viewer.sendMessage(plugin.color("  " + bar + " &f" + curPity + "/" + hardPity));
        viewer.sendMessage(plugin.color("  &7Next Boss Kill Chance: &a" + formatPct(nextChance)
                + (curPity + 1 >= hardPity ? " &d&l(GUARANTEED!)" : (curPity + 1 >= softStart ? " &e(Soft Pity Active!)" : ""))));
        viewer.sendMessage(plugin.color("  &7Boss Kills Participated: &f" + kills + " &8| &7Pity Weapons Won: &d" + wins));
        viewer.sendMessage(plugin.color("  &8Deals ≥" + formatNum(plugin.getConfig().getDouble("pity.min-damage", 10.0)) + " dmg to any boss to earn pity & roll!"));
    }

    public BossWeaponProfile resolveBossProfile(LivingEntity entity) {
        if (entity == null || entity instanceof Player) return null;

        var pdc = entity.getPersistentDataContainer();
        boolean hasBossPdc = false;
        for (var k : pdc.getKeys()) {
            String ks = k.getKey().toLowerCase(Locale.ROOT);
            if (ks.contains("minion") || ks.contains("replica") || ks.contains("clone")) {
                return null;
            }
            if (ks.contains("boss") || ks.contains("harbinger") || ks.contains("wrboss")
                    || ks.contains("mahoraga") || ks.contains("meta")) {
                hasBossPdc = true;
            }
            if ("wrboss_type".equals(ks)) {
                String wrType = pdc.get(k, PersistentDataType.STRING);
                if (wrType != null) {
                    BossWeaponProfile wrProf = registry.getByBoss(wrType.toLowerCase(Locale.ROOT));
                    if (wrProf != null) return wrProf;
                }
            }
        }

        if (entity.customName() == null) return null;

        double maxHp = 20.0;
        var hpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        if (hpAttr != null) maxHp = hpAttr.getValue();

        if (!hasBossPdc && !protection.isBossEntity(entity) && maxHp < 150.0) {
            return null;
        }

        String raw = PLAIN.serialize(entity.customName());
        String norm = normalizeName(raw);
        if (norm.isEmpty()) return null;

        String bossId = matchBossId(norm);
        return bossId != null ? registry.getByBoss(bossId) : null;
    }

    private static String normalizeName(String input) {
        String s = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        s = s.replaceAll("[^a-z0-9.,\\s-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
        return s;
    }

    private static String matchBossId(String norm) {
        // Standalone & Folklore
        if (norm.contains("silbon")) return "silbon";
        if (norm.contains("krampus")) return "krampus";
        if (norm.contains("mahoraga")) return "mahoraga";
        if (norm.contains("matrix of eternally") || norm.contains("m.e.t.a") || norm.equals("meta") || norm.contains("transcendent algorithms")) return "meta";

        // Genshin Impact (13)
        if (norm.contains("dottore")) return "dottore";
        if (norm.contains("shouki")) return "shouki";
        if (norm.contains("childe") || norm.contains("tartaglia")) return "childe";
        if (norm.contains("signora")) return "signora";
        if (norm.contains("arlecchino") || norm.contains("knave")) return "knave";
        if (norm.contains("raiden") || norm.contains("narukami ogosho")) return "raiden";
        if (norm.contains("ronova")) return "ronova";
        if (norm.contains("dvalin") || norm.contains("stormterror")) return "dvalin";
        if (norm.contains("boreas") || norm.contains("dominator of wolves")) return "boreas";
        if (norm.contains("azhdaha")) return "azhdaha";
        if (norm.contains("apep")) return "apep";
        if (norm.contains("narwhal")) return "narwhal";
        if (norm.contains("eroded primal fire") || norm.contains("eroded")) return "eroded";

        // Honkai: Star Rail (7)
        if (norm.contains("phainon")) return "phainon";
        if (norm.equals("aha") || norm.contains("aha,") || norm.contains("elation")) return "aha";
        if (norm.contains("aventurine")) return "aventurine";
        if (norm.contains("hoolay")) return "hoolay";
        if (norm.contains("argenti")) return "argenti";
        if (norm.contains("pom-pom") || norm.contains("pom pom")) return "kingpompom";
        if (norm.contains("yabuli")) return "yabuli";

        // Jujutsu Kaisen (4)
        if (norm.contains("sukuna")) return "sukuna";
        if (norm.contains("gojo")) return "gojo";
        if (norm.contains("jogo")) return "jogo";
        if (norm.contains("hakari")) return "hakari";

        // JoJo's Bizarre Adventure (6)
        if (norm.contains("made in heaven")) return "mih";
        if (norm.contains("gold experience requiem")) return "gerequiem";
        if (norm.contains("the world")) return "theworld";
        if (norm.contains("killer queen")) return "killerqueen";
        if (norm.contains("d4c") || norm.contains("dirty deeds")) return "d4c";
        if (norm.contains("wonder of you")) return "woy";

        // Other Anime (6)
        if (norm.contains("luffy")) return "luffy";
        if (norm.contains("madara")) return "madara";
        if (norm.equals("pain") || norm.startsWith("pain ") || norm.contains("six paths")) return "seren";
        if (norm.contains("aizen")) return "aizen";
        if (norm.contains("goku")) return "gokuui";
        if (norm.contains("lucifero")) return "lucifero";

        // Comics & Superheroes (5)
        if (norm.contains("doctor doom")) return "vaelor";
        if (norm.contains("thanos")) return "malgrath";
        if (norm.contains("invincible")) return "kestrel";
        if (norm.contains("thragg")) return "korrath";
        if (norm.contains("wally")) return "wally";

        // Greek Mythology (5)
        if (norm.contains("zeus")) return "zeus";
        if (norm.contains("poseidon")) return "poseidon";
        if (norm.contains("hades")) return "hades";
        if (norm.contains("athena")) return "athena";
        if (norm.contains("apollo")) return "apollo";

        // Gaming Legends (3)
        if (norm.contains("radahn")) return "eskarion";
        if (norm.contains("malenia")) return "veyra";
        if (norm.contains("absolute virtue")) return "paragon";

        return null;
    }

    public void load() {
        pityCount.clear();
        totalKills.clear();
        totalWins.clear();
        if (!dataFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection players = yml.getConfigurationSection("players");
        if (players == null) return;
        for (String key : players.getKeys(false)) {
            try {
                UUID u = UUID.fromString(key);
                pityCount.put(u, Math.max(0, players.getInt(key + ".pity", 0)));
                totalKills.put(u, Math.max(0, players.getInt(key + ".kills", 0)));
                totalWins.put(u, Math.max(0, players.getInt(key + ".wins", 0)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void save() {
        plugin.getDataFolder().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        Set<UUID> all = new HashSet<>();
        all.addAll(pityCount.keySet());
        all.addAll(totalKills.keySet());
        all.addAll(totalWins.keySet());
        for (UUID u : all) {
            String base = "players." + u;
            yml.set(base + ".pity", pityCount.getOrDefault(u, 0));
            yml.set(base + ".kills", totalKills.getOrDefault(u, 0));
            yml.set(base + ".wins", totalWins.getOrDefault(u, 0));
        }
        try {
            yml.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save pity.yml: " + e.getMessage());
        }
    }

    private static String formatPct(double pct) {
        return (pct == Math.floor(pct)) ? ((long) pct) + "%" : String.format(Locale.US, "%.1f%%", pct);
    }

    private static String formatNum(double v) {
        return (v == Math.floor(v)) ? String.valueOf((long) v) : String.format(Locale.US, "%.1f", v);
    }
}
