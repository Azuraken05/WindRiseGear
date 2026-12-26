package me.windrise.dungeons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;

public final class DataStore {
    private final DungeonsPlugin plugin;
    private final File file;
    private final Object ioLock = new Object();

    private StoredLocation exitLocation;
    private final Map<UUID, Integer> bestFloor = new HashMap<>();
    private final Map<UUID, Integer> totalClears = new HashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();

    public DataStore(DungeonsPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        exitLocation = null;
        bestFloor.clear();
        totalClears.clear();
        playerNames.clear();

        if (!file.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        exitLocation = readLocation(yaml.getConfigurationSection("exit"));

        ConfigurationSection bestSec = yaml.getConfigurationSection("best-floor");
        if (bestSec != null) {
            for (String k : bestSec.getKeys(false)) {
                UUID u = parseUuid(k);
                if (u != null) bestFloor.put(u, Math.max(0, bestSec.getInt(k)));
            }
        }

        ConfigurationSection clearSec = yaml.getConfigurationSection("total-clears");
        if (clearSec != null) {
            for (String k : clearSec.getKeys(false)) {
                UUID u = parseUuid(k);
                if (u != null) totalClears.put(u, Math.max(0, clearSec.getInt(k)));
            }
        }

        ConfigurationSection nameSec = yaml.getConfigurationSection("player-names");
        if (nameSec != null) {
            for (String k : nameSec.getKeys(false)) {
                UUID u = parseUuid(k);
                String n = nameSec.getString(k);
                if (u != null && n != null && !n.isBlank()) playerNames.put(u, n);
            }
        }
    }

    private String serialize() {
        YamlConfiguration yaml = new YamlConfiguration();
        writeLocation(yaml, "exit", exitLocation);
        for (Map.Entry<UUID, Integer> e : bestFloor.entrySet()) {
            yaml.set("best-floor." + e.getKey(), e.getValue());
        }
        for (Map.Entry<UUID, Integer> e : totalClears.entrySet()) {
            yaml.set("total-clears." + e.getKey(), e.getValue());
        }
        for (Map.Entry<UUID, String> e : playerNames.entrySet()) {
            yaml.set("player-names." + e.getKey(), e.getValue());
        }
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

    public Location getExitLocation() {
        return exitLocation == null ? null : exitLocation.toLocation();
    }

    public void setExitLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.exitLocation = StoredLocation.fromLocation(loc);
        saveAsync();
    }

    public int getBestFloor(UUID uuid) {
        return bestFloor.getOrDefault(uuid, 0);
    }

    public Map<UUID, Integer> getBestFloorSnapshot() {
        return new HashMap<>(bestFloor);
    }

    public String getPlayerName(UUID uuid) {
        return playerNames.get(uuid);
    }

    public void recordFloorCleared(UUID uuid, String name, int clearedFloor) {
        if (uuid == null || clearedFloor <= 0) return;
        totalClears.merge(uuid, 1, Integer::sum);
        if (name != null && !name.isBlank()) {
            playerNames.put(uuid, name);
        }
        int prev = bestFloor.getOrDefault(uuid, 0);
        if (clearedFloor > prev) {
            bestFloor.put(uuid, clearedFloor);
        }
        saveAsync();
    }

    public List<Integer> getUnlockedCheckpoints(UUID uuid, int interval) {
        int safeInterval = Math.max(1, interval);
        int best = getBestFloor(uuid);
        List<Integer> out = new ArrayList<>();
        out.add(1);
        for (int cp = safeInterval + 1; cp <= best + 1; cp += safeInterval) {
            if (!out.contains(cp)) {
                out.add(cp);
            }
        }
        return out;
    }

    private static UUID parseUuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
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
