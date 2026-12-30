package me.windrise.worldevents;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class WorldEventManager implements Listener {
    private final WorldEventsPlugin plugin;
    private final NamespacedKey riftMobKey;
    private final NamespacedKey leyMobKey;
    private final NamespacedKey crystalKey;
    private final NamespacedKey seelieKey;
    private final NamespacedKey goblinKey;
    private final NamespacedKey voidMobKey;

    private String activeEvent = null; // bloodmoon, meteor, leyline, starfall, goblin, harvest, voidstorm
    private long eventEndsMs = 0L;
    private BossBar eventBar;
    private long nextStarfallDropMs = 0L;
    private long nextGoblinSpawnMs = 0L;

    private Location eventLoc;
    private ArmorStand eventCore;
    private boolean leyGold = false;
    private boolean leyStarted = false;
    private int leyWave = 0;
    private final Set<UUID> activeGuardians = new HashSet<>();
    private final Set<UUID> participants = new HashSet<>();

    private final List<Seelie> seelies = new ArrayList<>();
    private long nextAutoEventMs = 0L;
    private long nextSeelieMs = 0L;

    private static final class Seelie {
        final ArmorStand stand;
        final Location court;
        int steps = 0;

        Seelie(ArmorStand stand, Location court) {
            this.stand = stand;
            this.court = court;
        }
    }

    public WorldEventManager(WorldEventsPlugin plugin) {
        this.plugin = plugin;
        this.riftMobKey = new NamespacedKey(plugin, "rift_guardian");
        this.leyMobKey = new NamespacedKey(plugin, "leyline_mob");
        this.crystalKey = new NamespacedKey(plugin, "blood_crystal");
        this.seelieKey = new NamespacedKey(plugin, "seelie_spirit");
        this.goblinKey = new NamespacedKey(plugin, "treasure_goblin");
        this.voidMobKey = new NamespacedKey(plugin, "void_wraith");
    }

    public String activeEventName() {
        return activeEvent == null ? "None" : activeEvent;
    }

    public void startTasks() {
        long now = System.currentTimeMillis();
        nextAutoEventMs = now + plugin.getConfig().getLong("world-events.interval-minutes", 25L) * 60_000L;
        nextSeelieMs = now + plugin.getConfig().getLong("world-events.seelie-spawn-interval-minutes", 12L) * 60_000L;

        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long t = System.currentTimeMillis();
            if (!plugin.getConfig().getBoolean("world-events.enabled", true)) return;

            // Tick active event
            if (activeEvent != null) {
                if (t >= eventEndsMs) {
                    stopEvent(true);
                } else {
                    tickActiveEvent(t);
                }
            } else if (t >= nextAutoEventMs) {
                nextAutoEventMs = t + plugin.getConfig().getLong("world-events.interval-minutes", 25L) * 60_000L;
                int minP = plugin.getConfig().getInt("world-events.min-players", 1);
                if (Bukkit.getOnlinePlayers().size() >= minP) {
                    String[] pool = {"bloodmoon", "meteor", "leyline", "starfall", "goblin", "harvest", "voidstorm"};
                    startEvent(pool[ThreadLocalRandom.current().nextInt(pool.length)]);
                }
            }

            // Wandering Seelie spawn
            if (t >= nextSeelieMs) {
                nextSeelieMs = t + plugin.getConfig().getLong("world-events.seelie-spawn-interval-minutes", 12L) * 60_000L;
                if (!Bukkit.getOnlinePlayers().isEmpty() && seelies.size() < 2) {
                    spawnSeelie();
                }
            }
            tickSeelies();
        }, 20L, 20L);
    }

    public boolean startEvent(String type) {
        stopEvent(false);
        String t = type.toLowerCase(Locale.ROOT);
        if (t.equals("seelie")) {
            return spawnSeelie();
        }
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (players.isEmpty()) return false;
        Player anchor = players.get(ThreadLocalRandom.current().nextInt(players.size()));

        switch (t) {
            case "bloodmoon" -> {
                activeEvent = "bloodmoon";
                int dur = plugin.getConfig().getInt("world-events.blood-moon-duration-seconds", 300);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                eventBar = BossBar.bossBar(plugin.color("&4&l🩸 BLOOD MOON &7— 2x Drops & Blood Crystals!"),
                        1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
                Bukkit.broadcast(plugin.color("&4&l[World Event] &cA crimson &4&lBLOOD MOON &crises! Natural monsters drop &e2x loot &c& &dBlood Crystals&c!"));
                plugin.discord().sendMessage("🩸 **WORLD EVENT: BLOOD MOON!** A crimson moon has risen! Natural mobs drop **2x loot**, **2x XP**, and **$2,500 Blood Moon Crystals** for 5 minutes!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 0.7f);
                }
                return true;
            }
            case "meteor" -> {
                Location spot = findWildernessSpot(anchor, 35, 85);
                if (spot == null) return false;
                activeEvent = "meteor";
                eventLoc = spot;
                int dur = plugin.getConfig().getInt("world-events.meteor-duration-seconds", 240);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                eventBar = BossBar.bossBar(plugin.color("&6&l☄ METEOR RIFT &e(" + spot.getBlockX() + ", " + spot.getBlockY() + ", " + spot.getBlockZ() + ")"),
                        1.0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_6);
                spawnCoreAndGuardians(spot, "&6&l☄ Meteor Rift Core", Material.AMETHYST_CLUSTER, 6, riftMobKey, "&5Rift Guardian");
                Bukkit.broadcast(plugin.color("&6&l[World Event] &eA &6&lMETEOR RIFT &estruck at &f" + fmt(spot)
                        + "&e! Defeat the 6 guardians and claim the Rift Core!"));
                plugin.discord().sendMessage("☄️ **WORLD EVENT: METEOR RIFT!** A meteor crashed at **`" + fmt(spot) + "`**! Defeat 6 Rift Guardians for **Netherite, Diamonds, Gapples & $15,000**!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 0.7f);
                }
                return true;
            }
            case "leyline" -> {
                Location spot = findWildernessSpot(anchor, 30, 80);
                if (spot == null) return false;
                activeEvent = "leyline";
                eventLoc = spot;
                leyGold = ThreadLocalRandom.current().nextBoolean();
                leyStarted = false;
                leyWave = 0;
                int dur = plugin.getConfig().getInt("world-events.leyline-duration-seconds", 300);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                String lbl = leyGold ? "&e&l✦ Blossom of Wealth" : "&b&l✦ Blossom of Revelation";
                eventBar = BossBar.bossBar(plugin.color(lbl + " &7(" + fmt(spot) + ")"),
                        1.0f, leyGold ? BossBar.Color.YELLOW : BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_6);
                spawnCoreAndGuardians(spot, lbl + " &7(Right-Click!)",
                        leyGold ? Material.SUNFLOWER : Material.CORNFLOWER, 0, leyMobKey, "");
                Bukkit.broadcast(plugin.color("&b&l[World Event] " + lbl + " &femerged at &e" + fmt(spot)
                        + "&f! Right-click the Blossom to challenge the Ley Line!"));
                plugin.discord().sendMessage("⚡ **WORLD EVENT: LEY LINE OUTCROP!** A **" + (leyGold ? "Blossom of Wealth ($20,000)" : "Blossom of Revelation (1,800 XP)") + "** opened at **`" + fmt(spot) + "`**!");
                for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(eventBar);
                return true;
            }
            case "starfall" -> {
                activeEvent = "starfall";
                int dur = plugin.getConfig().getInt("world-events.starfall-duration-seconds", 180);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                nextStarfallDropMs = System.currentTimeMillis() + 3000L;
                eventBar = BossBar.bossBar(plugin.color("&e&l🌟 STARFALL SHOWER &7— Shooting stars dropping nearby!"),
                        1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
                Bukkit.broadcast(plugin.color("&e&l[World Event] &fA &e&lSTARFALL SHOWER &fhas begun! Look out for falling stars awarding &bDiamonds, XP & &6$3,000&f!"));
                plugin.discord().sendMessage("🌟 **WORLD EVENT: STARFALL SHOWER!** Shooting stars are raining across WindRise for 3 minutes — grab **Diamonds, XP & $3,000 Starlight Shards**!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.3f);
                }
                return true;
            }
            case "goblin" -> {
                activeEvent = "goblin";
                int dur = plugin.getConfig().getInt("world-events.goblin-duration-seconds", 180);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                nextGoblinSpawnMs = System.currentTimeMillis() + 2000L;
                eventBar = BossBar.bossBar(plugin.color("&6&l💰 TREASURE GOBLIN RAID &7— Hunt golden goblins!"),
                        1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
                Bukkit.broadcast(plugin.color("&6&l[World Event] &eA &6&lTREASURE GOBLIN RAID &eis live! Slay golden goblins for &bDiamonds, Gapples & &a$10,000&e!"));
                plugin.discord().sendMessage("💰 **WORLD EVENT: TREASURE GOBLIN RAID!** Golden Treasure Goblins are spawning near players — slay them for **Diamonds, Emeralds, Gapples & $10,000**!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.8f);
                }
                return true;
            }
            case "harvest" -> {
                activeEvent = "harvest";
                int dur = plugin.getConfig().getInt("world-events.harvest-duration-seconds", 300);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                eventBar = BossBar.bossBar(plugin.color("&a&l🌿 GOLDEN HARVEST &7— 2x Ores & Crops + Haste II!"),
                        1.0f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
                Bukkit.broadcast(plugin.color("&a&l[World Event] &eA &a&lGOLDEN HARVEST BLESSING &ecovers WindRise! Enjoy &bHaste II, Luck II & 2x Ores/Crops&e!"));
                plugin.discord().sendMessage("🌿 **WORLD EVENT: GOLDEN HARVEST!** Everyone gains **Haste II, Luck II & 2x Ore/Crop Drops** for 5 minutes! Happy mining & farming!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.3f);
                }
                return true;
            }
            case "voidstorm" -> {
                Location spot = findWildernessSpot(anchor, 35, 85);
                if (spot == null) return false;
                activeEvent = "voidstorm";
                eventLoc = spot;
                int dur = plugin.getConfig().getInt("world-events.voidstorm-duration-seconds", 240);
                eventEndsMs = System.currentTimeMillis() + dur * 1000L;
                eventBar = BossBar.bossBar(plugin.color("&5&l⛈ ABYSSAL VOID STORM &d(" + fmt(spot) + ")"),
                        1.0f, BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10);
                spawnCoreAndGuardians(spot, "&5&l⛈ Void Storm Core", Material.CRYING_OBSIDIAN, 8, voidMobKey, "&5Void Wraith");
                Bukkit.broadcast(plugin.color("&5&l[World Event] &dAn &5&lABYSSAL VOID STORM &dtore open at &f" + fmt(spot)
                        + "&d! Defeat 8 Void Wraiths for &bNetherite Scrap, Totem, Diamonds & &6$18,000&d!"));
                plugin.discord().sendMessage("⛈️ **WORLD EVENT: ABYSSAL VOID STORM!** A void rift tore open at **`" + fmt(spot) + "`**! Defeat 8 Void Wraiths for **3x Netherite Scrap, Totem, 12 Diamonds & $18,000**!");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.showBossBar(eventBar);
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 0.7f);
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    public void stopEvent(boolean announce) {
        if (eventBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(eventBar);
            eventBar = null;
        }
        if (eventCore != null && eventCore.isValid()) eventCore.remove();
        eventCore = null;
        for (UUID u : activeGuardians) {
            Entity e = Bukkit.getEntity(u);
            if (e != null && e.isValid()) e.remove();
        }
        activeGuardians.clear();
        participants.clear();
        if (announce && activeEvent != null) {
            Bukkit.broadcast(plugin.color("&7[World Event] The &e" + activeEvent.toUpperCase(Locale.ROOT) + " &7event has ended."));
        }
        activeEvent = null;
        eventLoc = null;
        leyStarted = false;
        leyWave = 0;
    }

    private void tickActiveEvent(long now) {
        double maxSec = switch (activeEvent) {
            case "bloodmoon" -> plugin.getConfig().getDouble("world-events.blood-moon-duration-seconds", 300);
            case "meteor" -> plugin.getConfig().getDouble("world-events.meteor-duration-seconds", 240);
            case "starfall" -> plugin.getConfig().getDouble("world-events.starfall-duration-seconds", 180);
            case "goblin" -> plugin.getConfig().getDouble("world-events.goblin-duration-seconds", 180);
            case "harvest" -> plugin.getConfig().getDouble("world-events.harvest-duration-seconds", 300);
            case "voidstorm" -> plugin.getConfig().getDouble("world-events.voidstorm-duration-seconds", 240);
            default -> plugin.getConfig().getDouble("world-events.leyline-duration-seconds", 300);
        };
        float prog = (float) Math.max(0.0, Math.min(1.0, (eventEndsMs - now) / (maxSec * 1000.0)));
        if (eventBar != null) {
            eventBar.progress(prog);
            for (Player p : Bukkit.getOnlinePlayers()) p.showBossBar(eventBar);
        }

        if (activeEvent.equals("bloodmoon")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.getWorld().spawnParticle(Particle.ASH, p.getLocation().add(0, 2.2, 0), 8, 6, 2, 6, 0.02);
            }
            return;
        }

        if (activeEvent.equals("harvest")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, 1, true, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.LUCK, 60, 1, true, false, true));
                p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1.5, 0), 2, 2.5, 1.0, 2.5, 0.02);
            }
            return;
        }

        if (activeEvent.equals("starfall")) {
            if (now >= nextStarfallDropMs) {
                nextStarfallDropMs = now + 9000L;
                List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
                if (!players.isEmpty()) {
                    Player p = players.get(ThreadLocalRandom.current().nextInt(players.size()));
                    Location drop = findWildernessSpot(p, 8, 22);
                    if (drop != null) {
                        World w = drop.getWorld();
                        for (int y = 0; y < 14; y += 2) {
                            w.spawnParticle(Particle.END_ROD, drop.clone().add(0, y, 0), 6, 0.2, 0.3, 0.2, 0.04);
                        }
                        w.spawnParticle(Particle.FIREWORK, drop.clone().add(0, 1, 0), 18, 0.5, 0.5, 0.5, 0.12);
                        w.playSound(drop, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 1.5f);
                        w.dropItemNaturally(drop, new ItemStack(Material.DIAMOND, 2));
                        w.dropItemNaturally(drop, new ItemStack(Material.EXPERIENCE_BOTTLE, 4));
                        plugin.eco().pay(p, 3000.0);
                        p.sendMessage(plugin.color("&e✦ A shooting star landed near &f" + fmt(drop) + "&e! &a(+$3,000 bonus!)"));
                    }
                }
            }
            return;
        }

        if (activeEvent.equals("goblin")) {
            if (now >= nextGoblinSpawnMs && activeGuardians.size() < 4) {
                nextGoblinSpawnMs = now + 18000L;
                List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
                if (!players.isEmpty()) {
                    Player p = players.get(ThreadLocalRandom.current().nextInt(players.size()));
                    Location sp = findWildernessSpot(p, 12, 26);
                    if (sp != null) spawnTreasureGoblin(sp, p);
                }
            }
            return;
        }

        activeGuardians.removeIf(id -> {
            Entity e = Bukkit.getEntity(id);
            return e == null || !e.isValid() || e.isDead();
        });

        if (eventLoc != null && eventLoc.getWorld() != null) {
            Particle beacon = activeEvent.equals("meteor") ? Particle.FLAME
                    : activeEvent.equals("voidstorm") ? Particle.REVERSE_PORTAL
                    : (leyGold ? Particle.WAX_ON : Particle.SOUL_FIRE_FLAME);
            for (int y = 0; y < 18; y += 2) {
                eventLoc.getWorld().spawnParticle(beacon, eventLoc.clone().add(0, y + 0.5, 0), 2, 0.25, 0.3, 0.25, 0.01);
            }
        }

        if (activeEvent.equals("leyline") && leyStarted && activeGuardians.isEmpty()) {
            if (leyWave < 3) {
                leyWave++;
                spawnWave(eventLoc, leyWave + 2, leyMobKey, leyGold ? "&eGolden Construct" : "&bLey Sprite");
                Bukkit.broadcast(plugin.color("&b[Ley Line] &fWave &e" + leyWave + "/3 &fapproaches at &e" + fmt(eventLoc) + "&f!"));
            } else {
                grantEventRewards(eventLoc, leyGold ? 20000.0 : 8000.0, leyGold ? 12 : 8, leyGold ? 500 : 1800,
                        leyGold ? "&e&l✦ Blossom of Wealth Cleared!" : "&b&l✦ Blossom of Revelation Cleared!");
                stopEvent(false);
            }
        }
    }

    private void spawnCoreAndGuardians(Location loc, String label, Material icon, int count, NamespacedKey key, String mobName) {
        this.eventCore = loc.getWorld().spawn(loc.clone().add(0, 0.4, 0), ArmorStand.class, st -> {
            st.setInvisible(true);
            st.setGravity(false);
            st.setInvulnerable(true);
            st.setBasePlate(false);
            st.setSmall(false);
            st.setPersistent(false);
            st.customName(plugin.color(label));
            st.setCustomNameVisible(true);
            var eq = st.getEquipment();
            if (eq != null) eq.setHelmet(new ItemStack(icon));
        });
        if (count > 0) spawnWave(loc, count, key, mobName);
    }

    private void spawnWave(Location center, int count, NamespacedKey key, String mobName) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0 * i) / count;
            Location sp = center.clone().add(Math.cos(ang) * 4.5, 0.5, Math.sin(ang) * 4.5);
            LivingEntity m = (i % 2 == 0)
                    ? center.getWorld().spawn(sp, WitherSkeleton.class)
                    : center.getWorld().spawn(sp, Stray.class);
            m.customName(plugin.color(mobName));
            m.setCustomNameVisible(true);
            m.setRemoveWhenFarAway(false);
            var hp = m.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) {
                hp.setBaseValue(45.0);
                m.setHealth(45.0);
            }
            m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            activeGuardians.add(m.getUniqueId());
        }
    }

    private boolean spawnSeelie() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        if (players.isEmpty()) return false;
        Player p = players.get(ThreadLocalRandom.current().nextInt(players.size()));
        Location start = findWildernessSpot(p, 12, 28);
        if (start == null) return false;
        Location court = start.clone().add(ThreadLocalRandom.current().nextInt(-24, 25), 0, ThreadLocalRandom.current().nextInt(-24, 25));
        court.setY(court.getWorld().getHighestBlockYAt(court) + 1.2);

        ArmorStand st = start.getWorld().spawn(start.clone().add(0, 1.4, 0), ArmorStand.class, a -> {
            a.setInvisible(true);
            a.setSmall(true);
            a.setMarker(true);
            a.setGravity(false);
            a.setInvulnerable(true);
            a.setPersistent(false);
            a.customName(plugin.color("&b&l✦ Wandering Seelie"));
            a.setCustomNameVisible(true);
            var eq = a.getEquipment();
            if (eq != null) eq.setHelmet(new ItemStack(Material.SEA_LANTERN));
            a.getPersistentDataContainer().set(seelieKey, PersistentDataType.BYTE, (byte) 1);
        });
        seelies.add(new Seelie(st, court));
        p.sendMessage(plugin.color("&b✦ A glowing &lWandering Seelie &bappeared nearby at &e" + fmt(start) + "&b! Follow it for treasure!"));
        return true;
    }

    private void tickSeelies() {
        var it = seelies.iterator();
        while (it.hasNext()) {
            Seelie s = it.next();
            if (s.stand == null || !s.stand.isValid()) {
                it.remove();
                continue;
            }
            Location cur = s.stand.getLocation();
            cur.getWorld().spawnParticle(Particle.END_ROD, cur.clone().add(0, 0.8, 0), 3, 0.2, 0.2, 0.2, 0.02);
            Player near = null;
            for (Player p : cur.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(cur) <= 36.0) {
                    near = p;
                    break;
                }
            }
            if (near != null) {
                Vector to = s.court.toVector().subtract(cur.toVector());
                if (to.length() <= 3.0 || s.steps >= 18) {
                    near.sendMessage(plugin.color("&b&l✦ Seelie Guided Home! &eReceived treasure!"));
                    near.playSound(near.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.4f);
                    cur.getWorld().dropItemNaturally(cur, new ItemStack(Material.DIAMOND, 6));
                    cur.getWorld().dropItemNaturally(cur, new ItemStack(Material.GOLDEN_APPLE, 2));
                    near.giveExp(350);
                    plugin.eco().pay(near, 5000.0);
                    s.stand.remove();
                    it.remove();
                } else {
                    Location next = cur.clone().add(to.normalize().multiply(2.0));
                    next.setY(Math.max(cur.getY(), cur.getWorld().getHighestBlockYAt(next) + 1.5));
                    s.stand.teleport(next);
                    s.steps++;
                }
            }
        }
    }

    @EventHandler
    public void onInteractCore(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (eventCore == null || !event.getRightClicked().equals(eventCore)) return;
        event.setCancelled(true);
        Player p = event.getPlayer();
        participants.add(p.getUniqueId());

        if ("meteor".equals(activeEvent)) {
            if (!activeGuardians.isEmpty()) {
                p.sendMessage(plugin.color("&cDefeat the remaining &e" + activeGuardians.size() + " &cRift Guardians first!"));
                return;
            }
            grantEventRewards(eventLoc, 15000.0, 10, 600, "&6&l☄ Meteor Rift Claimed!");
            eventLoc.getWorld().dropItemNaturally(eventLoc, new ItemStack(Material.NETHERITE_INGOT, 2));
            eventLoc.getWorld().dropItemNaturally(eventLoc, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 1));
            stopEvent(false);
        } else if ("voidstorm".equals(activeEvent)) {
            if (!activeGuardians.isEmpty()) {
                p.sendMessage(plugin.color("&cDefeat the remaining &d" + activeGuardians.size() + " &cVoid Wraiths first!"));
                return;
            }
            grantEventRewards(eventLoc, 18000.0, 12, 800, "&5&l⛈ Void Storm Cleared!");
            eventLoc.getWorld().dropItemNaturally(eventLoc, new ItemStack(Material.NETHERITE_SCRAP, 3));
            eventLoc.getWorld().dropItemNaturally(eventLoc, new ItemStack(Material.TOTEM_OF_UNDYING, 1));
            stopEvent(false);
        } else if ("leyline".equals(activeEvent)) {
            if (!leyStarted) {
                leyStarted = true;
                leyWave = 1;
                spawnWave(eventLoc, 3, leyMobKey, leyGold ? "&eGolden Construct" : "&bLey Sprite");
                p.sendMessage(plugin.color("&b✦ Ley Line Challenge started! Defeat 3 waves to claim the Blossom!"));
            } else {
                p.sendMessage(plugin.color("&eWave " + leyWave + "/3 active — &c" + activeGuardians.size() + " &eenemies left!"));
            }
        }
    }

    @EventHandler
    public void onMobSpawn(CreatureSpawnEvent event) {
        if (!"bloodmoon".equals(activeEvent)) return;
        if (event.getEntity() instanceof Enemy e) {
            e.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 300, 0, false, false));
            e.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 20 * 300, 0, false, false));
        }
    }

    private void spawnTreasureGoblin(Location sp, Player nearby) {
        Zombie gob = sp.getWorld().spawn(sp, Zombie.class, z -> {
            z.setBaby();
            z.setShouldBurnInDay(false);
            z.setRemoveWhenFarAway(false);
            z.customName(plugin.color("&6&l💰 Treasure Goblin"));
            z.setCustomNameVisible(true);
            z.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 180, 0, false, false));
            z.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 180, 1, false, false));
            var hp = z.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) { hp.setBaseValue(65.0); z.setHealth(65.0); }
            var eq = z.getEquipment();
            if (eq != null) {
                eq.setHelmet(new ItemStack(Material.GOLDEN_HELMET));
                eq.setChestplate(new ItemStack(Material.GOLDEN_CHESTPLATE));
                eq.setLeggings(new ItemStack(Material.GOLDEN_LEGGINGS));
                eq.setBoots(new ItemStack(Material.GOLDEN_BOOTS));
                eq.setItemInMainHand(new ItemStack(Material.GOLD_BLOCK));
                eq.setHelmetDropChance(0f); eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f); eq.setBootsDropChance(0f);
                eq.setItemInMainHandDropChance(0f);
            }
            z.getPersistentDataContainer().set(goblinKey, PersistentDataType.BYTE, (byte) 1);
        });
        activeGuardians.add(gob.getUniqueId());
        nearby.sendMessage(plugin.color("&6✦ A golden &lTreasure Goblin &espotted near &f" + fmt(sp) + "&e!"));
    }

    @EventHandler
    public void onHarvestBreak(org.bukkit.event.block.BlockBreakEvent event) {
        if (!"harvest".equals(activeEvent)) return;
        Material m = event.getBlock().getType();
        ItemStack bonus = switch (m) {
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> new ItemStack(Material.DIAMOND, 1);
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> new ItemStack(Material.EMERALD, 1);
            case GOLD_ORE, DEEPSLATE_GOLD_ORE -> new ItemStack(Material.RAW_GOLD, 1);
            case IRON_ORE, DEEPSLATE_IRON_ORE -> new ItemStack(Material.RAW_IRON, 1);
            case ANCIENT_DEBRIS -> new ItemStack(Material.ANCIENT_DEBRIS, 1);
            case WHEAT, CARROTS, POTATOES, BEETROOTS -> {
                if (event.getBlock().getBlockData() instanceof org.bukkit.block.data.Ageable ag && ag.getAge() == ag.getMaximumAge()) {
                    yield new ItemStack(m == Material.WHEAT ? Material.WHEAT : m == Material.CARROTS ? Material.CARROT
                            : m == Material.POTATOES ? Material.POTATO : Material.BEETROOT, 2);
                }
                yield null;
            }
            default -> null;
        };
        if (bonus != null) {
            event.getBlock().getWorld().dropItemNaturally(event.getBlock().getLocation().add(0.5, 0.5, 0.5), bonus);
            event.getPlayer().getWorld().spawnParticle(Particle.HAPPY_VILLAGER, event.getBlock().getLocation().add(0.5, 0.5, 0.5), 4, 0.25, 0.25, 0.25, 0.02);
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent event) {
        LivingEntity ent = event.getEntity();
        Player killer = ent.getKiller();
        if (ent.getPersistentDataContainer().has(riftMobKey, PersistentDataType.BYTE)
                || ent.getPersistentDataContainer().has(leyMobKey, PersistentDataType.BYTE)
                || ent.getPersistentDataContainer().has(voidMobKey, PersistentDataType.BYTE)) {
            activeGuardians.remove(ent.getUniqueId());
            if (killer != null) participants.add(killer.getUniqueId());
        }
        if (ent.getPersistentDataContainer().has(goblinKey, PersistentDataType.BYTE)) {
            activeGuardians.remove(ent.getUniqueId());
            Location dl = ent.getLocation();
            dl.getWorld().dropItemNaturally(dl, new ItemStack(Material.DIAMOND, 6));
            dl.getWorld().dropItemNaturally(dl, new ItemStack(Material.EMERALD, 12));
            dl.getWorld().dropItemNaturally(dl, new ItemStack(Material.GOLDEN_APPLE, 2));
            dl.getWorld().spawnParticle(Particle.FIREWORK, dl.add(0, 1, 0), 25, 0.6, 0.6, 0.6, 0.1);
            if (killer != null) {
                plugin.eco().pay(killer, 10000.0);
                killer.giveExp(350);
                killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.3f);
                killer.sendMessage(plugin.color("&6&l💰 Treasure Goblin Slain! &a+$10,000 &7• &b6 Diamonds &7• &a12 Emeralds!"));
            }
        }
        if ("bloodmoon".equals(activeEvent) && ent instanceof Enemy && killer != null) {
            event.setDroppedExp(event.getDroppedExp() * 2);
            List<ItemStack> extra = new ArrayList<>();
            for (ItemStack d : event.getDrops()) extra.add(d.clone());
            event.getDrops().addAll(extra);
            if (ThreadLocalRandom.current().nextInt(100) < 20) {
                ItemStack crystal = new ItemStack(Material.AMETHYST_SHARD);
                ItemMeta m = crystal.getItemMeta();
                if (m != null) {
                    m.displayName(plugin.color("&4&lBlood Moon Crystal"));
                    m.lore(List.of(plugin.color("&7Rare Blood Moon drop — worth $2,500!")));
                    m.setEnchantmentGlintOverride(true);
                    m.getPersistentDataContainer().set(crystalKey, PersistentDataType.BYTE, (byte) 1);
                    crystal.setItemMeta(m);
                }
                event.getDrops().add(crystal);
                plugin.eco().pay(killer, 2500.0);
                killer.sendActionBar(plugin.color("&4✦ Blood Moon Crystal! &a+$2,500"));
            }
        }
    }

    private void grantEventRewards(Location loc, double money, int diamonds, int xp, String title) {
        Set<UUID> receivers = new HashSet<>(participants);
        if (loc != null && loc.getWorld() != null) {
            for (Player p : loc.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(loc) <= 900.0) receivers.add(p.getUniqueId());
            }
        }
        Bukkit.broadcast(plugin.color(title + " &7(" + receivers.size() + " participant(s) rewarded!)"));
        for (UUID id : receivers) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) continue;
            plugin.eco().pay(p, money);
            p.giveExp(xp);
            p.getInventory().addItem(new ItemStack(Material.DIAMOND, diamonds));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
            p.sendMessage(plugin.color("&aRewards: &6$" + (long) money + " &7• &b" + diamonds + " Diamonds &7• &e" + xp + " XP"));
        }
    }

    private Location findWildernessSpot(Player anchor, int minDist, int maxDist) {
        World w = anchor.getWorld();
        for (int i = 0; i < 12; i++) {
            double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
            double dist = ThreadLocalRandom.current().nextDouble(minDist, maxDist);
            int x = anchor.getLocation().getBlockX() + (int) Math.round(Math.cos(ang) * dist);
            int z = anchor.getLocation().getBlockZ() + (int) Math.round(Math.sin(ang) * dist);
            int y = w.getHighestBlockYAt(x, z);
            if (y > w.getMinHeight() + 5 && !w.getBlockAt(x, y, z).isLiquid()) {
                return new Location(w, x + 0.5, y + 1.0, z + 0.5);
            }
        }
        return null;
    }

    private String fmt(Location loc) {
        return loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
    }

    public void cleanupAll() {
        stopEvent(false);
        for (Seelie s : seelies) {
            if (s.stand != null && s.stand.isValid()) s.stand.remove();
        }
        seelies.clear();
    }
}
