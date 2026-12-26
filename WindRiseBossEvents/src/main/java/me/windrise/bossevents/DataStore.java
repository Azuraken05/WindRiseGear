package me.windrise.bossevents;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.logging.Level;

public final class DataStore {
    private final BossEventsPlugin plugin;
    private final File file;
    private final Object ioLock = new Object();

    private StoredLocation spawnPoint;
    private StoredLocation joinPoint;

    public DataStore(BossEventsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        spawnPoint = null;
        joinPoint = null;
        if (!file.exists()) return;

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        spawnPoint = readLocation(yaml.getConfigurationSection("spawn-point"));
        joinPoint = readLocation(yaml.getConfigurationSection("join-point"));
    }

    private String serialize() {
        YamlConfiguration yaml = new YamlConfiguration();
        writeLocation(yaml, "spawn-point", spawnPoint);
        writeLocation(yaml, "join-point", joinPoint);
        return yaml.saveToString();
    }

    public void saveAsync() {
        if (!plugin.isEnabled()) {
            saveSync();
            return;
        }
        String content = serialize();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeToDisk(content));
    }

    public void saveSync() {
        writeToDisk(serialize());
    }

    private void writeToDisk(String content) {
        synchronized (ioLock) {
            try {
                File parent = file.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save data.yml", e);
            }
        }
    }

    public boolean hasSpawnPoint() {
        return spawnPoint != null;
    }

    public Location getSpawnPoint() {
        return spawnPoint == null ? null : spawnPoint.toLocation();
    }

    public void setSpawnPoint(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.spawnPoint = StoredLocation.fromLocation(loc);
        saveAsync();
    }

    public boolean hasJoinPoint() {
        return joinPoint != null;
    }

    public Location getJoinPoint() {
        return joinPoint == null ? null : joinPoint.toLocation();
    }

    public void setJoinPoint(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.joinPoint = StoredLocation.fromLocation(loc);
        saveAsync();
    }

    private static StoredLocation readLocation(ConfigurationSection sec) {
        if (sec == null) return null;
        String world = sec.getString("world");
        if (world == null || world.isBlank()) return null;
        return new StoredLocation(
                world,
                sec.getDouble("x"),
                sec.getDouble("y"),
                sec.getDouble("z"),
                (float) sec.getDouble("yaw"),
                (float) sec.getDouble("pitch")
        );
    }

    private static void writeLocation(YamlConfiguration yaml, String path, StoredLocation loc) {
        if (loc == null) return;
        yaml.set(path + ".world", loc.world);
        yaml.set(path + ".x", loc.x);
        yaml.set(path + ".y", loc.y);
        yaml.set(path + ".z", loc.z);
        yaml.set(path + ".yaw", loc.yaw);
        yaml.set(path + ".pitch", loc.pitch);
    }

    private record StoredLocation(String world, double x, double y, double z, float yaw, float pitch) {
        static StoredLocation fromLocation(Location loc) {
            return new StoredLocation(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        }

        Location toLocation() {
            World w = Bukkit.getWorld(world);
            if (w == null) return null;
            return new Location(w, x, y, z, yaw, pitch);
        }
    }
}
