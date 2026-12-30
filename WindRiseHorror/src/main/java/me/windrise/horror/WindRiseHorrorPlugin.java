package me.windrise.horror;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class WindRiseHorrorPlugin extends JavaPlugin {
    private final Set<UUID> optedOut = new HashSet<>();
    private final Map<UUID, Long> cooldownUntil = new HashMap<>();
    private File playersFile;
    private HorrorEncounterManager encounters;
    private BukkitTask schedulerTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.playersFile = new File(getDataFolder(), "players.yml");
        loadPlayers();

        this.encounters = new HorrorEncounterManager(this);
        getServer().getPluginManager().registerEvents(encounters, this);

        HorrorCommand cmd = new HorrorCommand(this, encounters);
        var pc = getCommand("horror");
        if (pc != null) {
            pc.setExecutor(cmd);
            pc.setTabCompleter(cmd);
        }

        startScheduler();
        getLogger().info("WindRiseHorror v" + getPluginMeta().getVersion() + " enabled! (7 folklore/night encounters ready)");
    }

    @Override
    public void onDisable() {
        if (schedulerTask != null) schedulerTask.cancel();
        if (encounters != null) encounters.cleanupAll();
    }

    public void reloadHorror() {
        reloadConfig();
        startScheduler();
    }

    private void startScheduler() {
        if (schedulerTask != null) schedulerTask.cancel();
        long intervalTicks = Math.max(15L, getConfig().getLong("settings.check-interval-seconds", 45L)) * 20L;
        schedulerTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (!getConfig().getBoolean("settings.enabled", true)) return;
            double chance = getConfig().getDouble("settings.trigger-chance-percent", 18.0);
            long cdMs = Math.max(30L, getConfig().getLong("settings.player-cooldown-seconds", 300L)) * 1000L;
            long now = System.currentTimeMillis();

            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!isHauntableEnvironment(p)) continue;
                if (encounters.hasActiveEncounter(p.getUniqueId())) continue;
                if (cooldownUntil.getOrDefault(p.getUniqueId(), 0L) > now) continue;
                if (ThreadLocalRandom.current().nextDouble(100.0) < chance) {
                    cooldownUntil.put(p.getUniqueId(), now + cdMs);
                    encounters.triggerRandom(p);
                }
            }
        }, intervalTicks, intervalTicks);
    }

    public boolean isHauntableEnvironment(Player p) {
        if (p == null || !p.isOnline() || p.isDead()) return false;
        if (isOptedOut(p.getUniqueId())) return false;
        GameMode gm = p.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return false;

        World w = p.getWorld();
        if (getConfig().getBoolean("settings.ignore-dungeon-world", true)
                && "windrise_dungeons".equalsIgnoreCase(w.getName())) {
            return false;
        }
        if (isInSafeZone(p.getLocation())) return false;

        long time = w.getTime();
        long nightStart = getConfig().getLong("settings.night-start-tick", 13000L);
        long nightEnd = getConfig().getLong("settings.night-end-tick", 23500L);
        boolean isOverworld = w.getEnvironment() == World.Environment.NORMAL;
        boolean isNight = isOverworld && time >= nightStart && time <= nightEnd;
        if (isNight) return true;

        if (getConfig().getBoolean("settings.allow-in-caves", true)) {
            int maxY = getConfig().getInt("settings.cave-max-y", 40);
            int maxSky = getConfig().getInt("settings.cave-max-sky-light", 2);
            Location loc = p.getLocation();
            return loc.getBlockY() <= maxY && loc.getBlock().getLightFromSky() <= maxSky;
        }
        return false;
    }

    public boolean isNight(World w) {
        if (w.getEnvironment() != World.Environment.NORMAL) return false;
        long time = w.getTime();
        return time >= getConfig().getLong("settings.night-start-tick", 13000L)
                && time <= getConfig().getLong("settings.night-end-tick", 23500L);
    }

    public boolean isInSafeZone(Location loc) {
        if (loc == null || loc.getWorld() == null) return true;
        if (!getConfig().getBoolean("settings.respect-safezones", true)) return false;
        Plugin sz = Bukkit.getPluginManager().getPlugin("WindRiseSafeZones");
        if (sz != null && sz.isEnabled()) {
            try {
                Field f = sz.getClass().getDeclaredField("zones");
                f.setAccessible(true);
                if (f.get(sz) instanceof List<?> list) {
                    for (Object zone : list) {
                        Method contains = zone.getClass().getMethod("contains", Location.class);
                        if (Boolean.TRUE.equals(contains.invoke(zone, loc))) {
                            return true;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public boolean isOptedOut(UUID uuid) {
        return optedOut.contains(uuid);
    }

    public boolean toggleOptOut(UUID uuid) {
        boolean nowOptedOut;
        if (optedOut.remove(uuid)) {
            nowOptedOut = false;
        } else {
            optedOut.add(uuid);
            encounters.stopEncounter(uuid);
            nowOptedOut = true;
        }
        savePlayers();
        return nowOptedOut;
    }

    public long getCooldownRemainingSec(UUID uuid) {
        long rem = cooldownUntil.getOrDefault(uuid, 0L) - System.currentTimeMillis();
        return rem <= 0 ? 0L : (rem + 999L) / 1000L;
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    private void loadPlayers() {
        optedOut.clear();
        if (!playersFile.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(playersFile);
        for (String s : yml.getStringList("opted-out")) {
            try { optedOut.add(UUID.fromString(s)); } catch (IllegalArgumentException ignored) {}
        }
    }

    private void savePlayers() {
        getDataFolder().mkdirs();
        YamlConfiguration yml = new YamlConfiguration();
        yml.set("opted-out", optedOut.stream().map(UUID::toString).toList());
        try { yml.save(playersFile); } catch (IOException ignored) {}
    }
}
