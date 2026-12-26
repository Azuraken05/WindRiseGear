package me.windrise.gear;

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
    private static final double DEFAULT_WAVE_RADIUS = 25.0;

    private final GearPlugin plugin;
    private final File file;
    private final Object ioLock = new Object();

    private StoredLocation centralLocation;
    private StoredLocation waveCenter;
    private double waveRadius = DEFAULT_WAVE_RADIUS;

    public record DailyProgress(long lastClaimEpochDay, int streak) {}

    private final Map<UUID, Integer> bossKills = new HashMap<>();
    private final Map<UUID, Integer> bestWaves = new HashMap<>();
    private final Map<UUID, DailyProgress> dailyProgress = new HashMap<>();
    private final Map<UUID, String> playerNames = new HashMap<>();
    private final Set<UUID> welcomedPlayers = new HashSet<>();
    private final Set<UUID> menuItemGiven = new HashSet<>();
    private final Map<String, Map<UUID, Double>> cachedPlaceholders = new HashMap<>();

    public DataStore(GearPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public void load() {
        centralLocation = null;
        waveCenter = null;
        waveRadius = DEFAULT_WAVE_RADIUS;
        bossKills.clear();
        bestWaves.clear();
        dailyProgress.clear();
        playerNames.clear();
        welcomedPlayers.clear();
        menuItemGiven.clear();
        cachedPlaceholders.clear();

        if (!file.exists()) {
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        centralLocation = readLocation(yaml.getConfigurationSection("central"));
        waveCenter = readLocation(yaml.getConfigurationSection("wave.center"));
        waveRadius = yaml.getDouble("wave.radius", DEFAULT_WAVE_RADIUS);
        if (waveRadius < 5.0 || waveRadius > 200.0) {
            waveRadius = DEFAULT_WAVE_RADIUS;
        }

        ConfigurationSection killsSec = yaml.getConfigurationSection("boss-kills");
        if (killsSec != null) {
            for (String key : killsSec.getKeys(false)) {
                UUID uuid = parseUuid(key);
                if (uuid != null) {
                    bossKills.put(uuid, Math.max(0, killsSec.getInt(key)));
                }
            }
        }

        ConfigurationSection wavesSec = yaml.getConfigurationSection("best-waves");
        if (wavesSec != null) {
            for (String key : wavesSec.getKeys(false)) {
                UUID uuid = parseUuid(key);
                if (uuid != null) {
                    bestWaves.put(uuid, Math.max(0, wavesSec.getInt(key)));
                }
            }
        }

        ConfigurationSection dailySec = yaml.getConfigurationSection("daily-rewards");
        if (dailySec != null) {
            for (String key : dailySec.getKeys(false)) {
                UUID uuid = parseUuid(key);
                ConfigurationSection sub = dailySec.getConfigurationSection(key);
                if (uuid != null && sub != null) {
                    long lastDay = sub.getLong("last-day", -1L);
                    int streak = Math.max(0, sub.getInt("streak", 0));
                    if (lastDay >= 0 && streak > 0) {
                        dailyProgress.put(uuid, new DailyProgress(lastDay, streak));
                    }
                }
            }
        }

        ConfigurationSection namesSec = yaml.getConfigurationSection("player-names");
        if (namesSec != null) {
            for (String key : namesSec.getKeys(false)) {
                UUID uuid = parseUuid(key);
                String name = namesSec.getString(key);
                if (uuid != null && name != null && !name.isBlank()) {
                    playerNames.put(uuid, name);
                }
            }
        }

        for (String s : yaml.getStringList("welcomed")) {
            UUID uuid = parseUuid(s);
            if (uuid != null) welcomedPlayers.add(uuid);
        }

        for (String s : yaml.getStringList("menu-item-given")) {
            UUID uuid = parseUuid(s);
            if (uuid != null) menuItemGiven.add(uuid);
        }

        ConfigurationSection phSec = yaml.getConfigurationSection("placeholder-cache");
        if (phSec != null) {
            for (String boardKey : phSec.getKeys(false)) {
                ConfigurationSection boardSec = phSec.getConfigurationSection(boardKey);
                if (boardSec == null) continue;
                Map<UUID, Double> map = new HashMap<>();
                for (String key : boardSec.getKeys(false)) {
                    UUID uuid = parseUuid(key);
                    if (uuid != null) {
                        map.put(uuid, boardSec.getDouble(key));
                    }
                }
                cachedPlaceholders.put(boardKey, map);
            }
        }
    }

    private String serialize() {
        YamlConfiguration yaml = new YamlConfiguration();
        writeLocation(yaml, "central", centralLocation);
        writeLocation(yaml, "wave.center", waveCenter);
        yaml.set("wave.radius", waveRadius);

        for (Map.Entry<UUID, Integer> e : bossKills.entrySet()) {
            yaml.set("boss-kills." + e.getKey(), e.getValue());
        }
        for (Map.Entry<UUID, Integer> e : bestWaves.entrySet()) {
            yaml.set("best-waves." + e.getKey(), e.getValue());
        }
        for (Map.Entry<UUID, DailyProgress> e : dailyProgress.entrySet()) {
            yaml.set("daily-rewards." + e.getKey() + ".last-day", e.getValue().lastClaimEpochDay());
            yaml.set("daily-rewards." + e.getKey() + ".streak", e.getValue().streak());
        }
        for (Map.Entry<UUID, String> e : playerNames.entrySet()) {
            yaml.set("player-names." + e.getKey(), e.getValue());
        }
        List<String> welcomedList = new ArrayList<>(welcomedPlayers.size());
        for (UUID u : welcomedPlayers) welcomedList.add(u.toString());
        yaml.set("welcomed", welcomedList);

        List<String> menuList = new ArrayList<>(menuItemGiven.size());
        for (UUID u : menuItemGiven) menuList.add(u.toString());
        yaml.set("menu-item-given", menuList);

        for (Map.Entry<String, Map<UUID, Double>> board : cachedPlaceholders.entrySet()) {
            for (Map.Entry<UUID, Double> e : board.getValue().entrySet()) {
                yaml.set("placeholder-cache." + board.getKey() + "." + e.getKey(), e.getValue());
            }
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
                if (parent != null && !parent.exists()) {
                    parent.mkdirs();
                }
                Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save data.yml", e);
            }
        }
    }

    public Location getCentralLocation() {
        return centralLocation == null ? null : centralLocation.toLocation();
    }

    public boolean hasCentralLocation() {
        return centralLocation != null;
    }

    public void setCentralLocation(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.centralLocation = StoredLocation.fromLocation(loc);
        saveAsync();
    }

    public Location getWaveCenter() {
        return waveCenter == null ? null : waveCenter.toLocation();
    }

    public boolean hasWaveCenter() {
        return waveCenter != null;
    }

    public void setWaveCenter(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        this.waveCenter = StoredLocation.fromLocation(loc);
        saveAsync();
    }

    public double getWaveRadius() {
        return waveRadius;
    }

    public void setWaveRadius(double radius) {
        this.waveRadius = radius;
        saveAsync();
    }

    public int getBossKills(UUID uuid) {
        return bossKills.getOrDefault(uuid, 0);
    }

    public Map<UUID, Integer> getBossKillsSnapshot() {
        return new HashMap<>(bossKills);
    }

    public int incrementBossKills(UUID uuid, String name) {
        int next = bossKills.getOrDefault(uuid, 0) + 1;
        bossKills.put(uuid, next);
        if (name != null && !name.isBlank()) {
            playerNames.put(uuid, name);
        }
        saveAsync();
        return next;
    }

    public int getBestWave(UUID uuid) {
        return bestWaves.getOrDefault(uuid, 0);
    }

    public Map<UUID, Integer> getBestWavesSnapshot() {
        return new HashMap<>(bestWaves);
    }

    public boolean recordBestWave(UUID uuid, String name, int wave) {
        if (uuid == null || wave <= 0) return false;
        int prev = bestWaves.getOrDefault(uuid, 0);
        if (wave > prev) {
            bestWaves.put(uuid, wave);
            if (name != null && !name.isBlank()) {
                playerNames.put(uuid, name);
            }
            saveAsync();
            return true;
        }
        return false;
    }

    public DailyProgress getDailyProgress(UUID uuid) {
        return dailyProgress.get(uuid);
    }

    public void setDailyProgress(UUID uuid, long epochDay, int streak) {
        if (uuid == null) return;
        dailyProgress.put(uuid, new DailyProgress(epochDay, streak));
        saveAsync();
    }

    public String getPlayerName(UUID uuid) {
        return playerNames.get(uuid);
    }

    public void recordPlayerName(UUID uuid, String name) {
        if (uuid == null || name == null || name.isBlank()) return;
        String prev = playerNames.put(uuid, name);
        if (!name.equals(prev)) {
            saveAsync();
        }
    }

    public boolean hasBeenWelcomed(UUID uuid) {
        return welcomedPlayers.contains(uuid);
    }

    public void markWelcomed(UUID uuid) {
        if (welcomedPlayers.add(uuid)) {
            saveAsync();
        }
    }

    public boolean hasReceivedMenuItem(UUID uuid) {
        return menuItemGiven.contains(uuid);
    }

    public void markMenuItemGiven(UUID uuid) {
        if (menuItemGiven.add(uuid)) {
            saveAsync();
        }
    }

    public Double getCachedPlaceholder(String boardKey, UUID uuid) {
        Map<UUID, Double> map = cachedPlaceholders.get(boardKey);
        return map == null ? null : map.get(uuid);
    }

    public boolean setCachedPlaceholder(String boardKey, UUID uuid, double value) {
        Map<UUID, Double> map = cachedPlaceholders.computeIfAbsent(boardKey, k -> new HashMap<>());
        Double prev = map.put(uuid, value);
        return prev == null || Double.compare(prev, value) != 0;
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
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
            return new StoredLocation(
                    loc.getWorld().getName(),
                    loc.getX(),
                    loc.getY(),
                    loc.getZ(),
                    loc.getYaw(),
                    loc.getPitch()
            );
        }

        Location toLocation() {
            World w = Bukkit.getWorld(world);
            if (w == null) return null;
            return new Location(w, x, y, z, yaw, pitch);
        }
    }
}
