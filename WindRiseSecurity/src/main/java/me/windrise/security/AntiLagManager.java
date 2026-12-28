package me.windrise.security;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class AntiLagManager implements Listener {
    private static final class RedstoneCounter {
        long windowStartMs;
        int pulses;
        long pausedUntilMs;
        boolean alerted;
    }

    private final WindRiseSecurityPlugin plugin;
    private final Map<String, RedstoneCounter> redstoneMap = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private int secondsUntilClear = 300;

    public AntiLagManager(WindRiseSecurityPlugin plugin) {
        this.plugin = plugin;
    }

    public void startTasks() {
        stopTasks();
        if (!plugin.getConfig().getBoolean("lag.enabled", true)) return;

        int interval = plugin.getConfig().getInt("lag.item-clear-interval-seconds", 300);
        if (interval > 0) {
            secondsUntilClear = interval;
            tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
                if (!plugin.getConfig().getBoolean("lag.enabled", true)) return;
                secondsUntilClear--;
                if (secondsUntilClear == 30 || secondsUntilClear == 10) {
                    Bukkit.broadcast(plugin.color("&e&l[LAG] &7Clearing old junk ground items in &f" + secondsUntilClear
                            + "s &8(Boss gear, diamonds & valuables are SAFE!)"));
                } else if (secondsUntilClear <= 0) {
                    int removed = clearJunkItemsInternal();
                    if (removed > 0) {
                        Bukkit.broadcast(plugin.color("&a&l[LAG] &7Cleared &f" + removed + " &7junk ground item(s). Valuables protected!"));
                    }
                    secondsUntilClear = Math.max(60, plugin.getConfig().getInt("lag.item-clear-interval-seconds", 300));
                }
            }, 20L, 20L));
        }

        // Periodic chunk entity trimmer + redstone map cleanup every 60s
        tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("lag.enabled", true)) return;
            trimLoadedChunks();
            long now = System.currentTimeMillis();
            redstoneMap.entrySet().removeIf(e -> now > e.getValue().pausedUntilMs && (now - e.getValue().windowStartMs) > 10_000L);
        }, 1200L, 1200L));
    }

    public void stopTasks() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
    }

    public int clearJunkItemsNow(CommandSender sender) {
        int removed = clearJunkItemsInternal();
        sender.sendMessage(plugin.color("&a&l[LAG] &7Cleared &f" + removed + " &7junk ground item(s). All Boss gear, enchanted items & valuables were kept safe!"));
        return removed;
    }

    private int clearJunkItemsInternal() {
        int minAgeTicks = Math.max(0, plugin.getConfig().getInt("lag.min-item-age-seconds", 20)) * 20;
        boolean skipDungeon = plugin.getConfig().getBoolean("lag.protect-dungeon-world", true);
        int removed = 0;

        for (World w : Bukkit.getWorlds()) {
            if (skipDungeon && "windrise_dungeons".equalsIgnoreCase(w.getName())) continue;
            for (Item item : w.getEntitiesByClass(Item.class)) {
                if (item.getTicksLived() < minAgeTicks) continue;
                if (isProtectedItem(item.getItemStack())) continue;
                item.remove();
                removed++;
            }
        }
        return removed;
    }

    public static boolean isProtectedItem(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR) return false;
        Material m = stack.getType();
        String n = m.name();

        // High-value vanilla gear & drops
        if (n.startsWith("NETHERITE_") || n.contains("DIAMOND") || n.contains("EMERALD")
                || n.endsWith("SHULKER_BOX") || m == Material.TOTEM_OF_UNDYING
                || m == Material.ELYTRA || m == Material.NETHER_STAR
                || m == Material.ENCHANTED_GOLDEN_APPLE || m == Material.GOLDEN_APPLE
                || m == Material.BEACON || m == Material.HEAVY_CORE
                || m == Material.TRIDENT || m == Material.MACE
                || m == Material.HEART_OF_THE_SEA || m == Material.DRAGON_EGG
                || m == Material.ANCIENT_DEBRIS || m == Material.WRITTEN_BOOK
                || m == Material.ENCHANTED_BOOK || m == Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE) {
            return true;
        }

        if (!stack.hasItemMeta()) return false;
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return false;
        if (meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants()) return true;
        if (!meta.getPersistentDataContainer().getKeys().isEmpty()) return true;
        try {
            if (meta.hasItemModel() || meta.hasCustomModelData()) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void trimLoadedChunks() {
        int maxMobs = plugin.getConfig().getInt("lag.max-mobs-per-chunk", 35);
        int maxProj = plugin.getConfig().getInt("lag.max-projectiles-per-chunk", 25);
        boolean skipDungeon = plugin.getConfig().getBoolean("lag.protect-dungeon-world", true);

        for (World w : Bukkit.getWorlds()) {
            if (skipDungeon && "windrise_dungeons".equalsIgnoreCase(w.getName())) continue;
            for (Chunk c : w.getLoadedChunks()) {
                Entity[] ents = c.getEntities();
                if (ents.length <= Math.min(maxMobs, maxProj)) continue;

                List<LivingEntity> trimmableMobs = new ArrayList<>();
                List<Projectile> trimmableProj = new ArrayList<>();

                for (Entity e : ents) {
                    if (e instanceof Projectile proj) {
                        trimmableProj.add(proj);
                    } else if (e instanceof LivingEntity le && isTrimmableMob(le)) {
                        trimmableMobs.add(le);
                    }
                }

                if (maxMobs > 0 && trimmableMobs.size() > maxMobs) {
                    int excess = trimmableMobs.size() - maxMobs;
                    for (int i = 0; i < excess; i++) trimmableMobs.get(i).remove();
                }
                if (maxProj > 0 && trimmableProj.size() > maxProj) {
                    int excess = trimmableProj.size() - maxProj;
                    for (int i = 0; i < excess; i++) trimmableProj.get(i).remove();
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!plugin.getConfig().getBoolean("lag.enabled", true)) return;
        CreatureSpawnEvent.SpawnReason r = event.getSpawnReason();
        if (r != CreatureSpawnEvent.SpawnReason.NATURAL
                && r != CreatureSpawnEvent.SpawnReason.SPAWNER
                && r != CreatureSpawnEvent.SpawnReason.BREEDING) {
            return; // NEVER block CUSTOM/plugin boss, wave, or NPC spawns!
        }
        World w = event.getLocation().getWorld();
        if (w == null) return;
        if (plugin.getConfig().getBoolean("lag.protect-dungeon-world", true)
                && "windrise_dungeons".equalsIgnoreCase(w.getName())) {
            return;
        }
        int maxMobs = plugin.getConfig().getInt("lag.max-mobs-per-chunk", 35);
        if (maxMobs <= 0) return;

        int count = 0;
        for (Entity e : event.getLocation().getChunk().getEntities()) {
            if (e instanceof LivingEntity le && isTrimmableMob(le)) count++;
        }
        if (count >= maxMobs) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRedstone(BlockRedstoneEvent event) {
        if (!plugin.getConfig().getBoolean("lag.enabled", true)) return;
        int limit = plugin.getConfig().getInt("lag.redstone-clock-limit", 45);
        if (limit <= 0) return;
        if (event.getNewCurrent() == event.getOldCurrent()) return;

        Block b = event.getBlock();
        String key = b.getWorld().getUID() + ":" + b.getX() + "," + b.getY() + "," + b.getZ();
        long now = System.currentTimeMillis();
        RedstoneCounter rc = redstoneMap.computeIfAbsent(key, k -> {
            RedstoneCounter n = new RedstoneCounter();
            n.windowStartMs = now;
            return n;
        });

        if (now < rc.pausedUntilMs) {
            event.setNewCurrent(0);
            return;
        }
        if (now - rc.windowStartMs > 2000L) {
            rc.windowStartMs = now;
            rc.pulses = 1;
            rc.alerted = false;
            return;
        }
        rc.pulses++;
        if (rc.pulses > limit) {
            long cdSec = Math.max(3L, plugin.getConfig().getLong("lag.redstone-cooldown-seconds", 10L));
            rc.pausedUntilMs = now + cdSec * 1000L;
            event.setNewCurrent(0);
            if (!rc.alerted) {
                rc.alerted = true;
                plugin.alertOps("&e[LAG] &7Paused fast redstone clock at &f"
                        + b.getWorld().getName() + " (" + b.getX() + ", " + b.getY() + ", " + b.getZ() + ") &7for " + cdSec + "s.");
            }
        }
    }

    private static boolean isTrimmableMob(LivingEntity le) {
        if (le instanceof Player || le instanceof Villager || le instanceof WanderingTrader || le instanceof ArmorStand) {
            return false;
        }
        if (le instanceof Tameable t && t.isTamed()) return false;
        if (le.customName() != null) return false;
        if (le instanceof Wither || le instanceof EnderDragon) return false;
        var hp = le.getAttribute(Attribute.MAX_HEALTH);
        if (hp != null && hp.getValue() >= 150.0) return false;
        for (var k : le.getPersistentDataContainer().getKeys()) {
            String ks = k.getKey().toLowerCase(Locale.ROOT);
            if (ks.contains("boss") || ks.contains("harbinger") || ks.contains("mahoraga")
                    || ks.contains("meta") || ks.contains("wrboss") || ks.contains("dungeon")
                    || ks.contains("npc") || ks.contains("wave")) {
                return false;
            }
        }
        return true;
    }

    public void sendLagReport(CommandSender sender) {
        double[] tps = Bukkit.getTPS();
        double mspt = Bukkit.getAverageTickTime();
        Runtime rt = Runtime.getRuntime();
        long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long totalMb = rt.totalMemory() / (1024L * 1024L);
        long maxMb = rt.maxMemory() / (1024L * 1024L);

        int chunks = 0;
        int entities = 0;
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        worlds.sort((a, b) -> Integer.compare(b.getEntityCount(), a.getEntityCount()));
        for (World w : worlds) {
            chunks += w.getLoadedChunks().length;
            entities += w.getEntityCount();
        }

        sender.sendMessage(plugin.color("&b&l✦ WindRise Server Performance"));
        sender.sendMessage(plugin.color("  &7TPS (1m / 5m / 15m): " + fmtTps(tps[0]) + " &8/ " + fmtTps(tps[1]) + " &8/ " + fmtTps(tps[2])));
        sender.sendMessage(plugin.color("  &7Avg Tick Time (MSPT): &f" + String.format(Locale.US, "%.1f ms", mspt)));
        sender.sendMessage(plugin.color("  &7RAM: &f" + usedMb + " MB &7used / &f" + totalMb + " MB &7alloc / &f" + maxMb + " MB &7max"));
        sender.sendMessage(plugin.color("  &7Players: &f" + Bukkit.getOnlinePlayers().size()
                + " &8| &7Chunks: &f" + chunks + " &8| &7Entities: &f" + entities));
        StringBuilder top = new StringBuilder();
        for (int i = 0; i < Math.min(3, worlds.size()); i++) {
            World w = worlds.get(i);
            if (i > 0) top.append("&8, ");
            top.append("&f").append(w.getName()).append(" &7(").append(w.getEntityCount()).append(")");
        }
        sender.sendMessage(plugin.color("  &7Top Worlds: " + top));
    }

    private static String fmtTps(double v) {
        double c = Math.min(20.0, v);
        String col = c >= 18.5 ? "&a" : (c >= 15.0 ? "&e" : "&c");
        return col + String.format(Locale.US, "%.1f", c);
    }
}
