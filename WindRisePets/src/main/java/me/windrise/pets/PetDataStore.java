package me.windrise.pets;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class PetDataStore {
    private final WindRisePetsPlugin plugin;
    private final File file;
    private FileConfiguration data;

    public PetDataStore(WindRisePetsPlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) {
            //noinspection ResultOfMethodCallIgnored
            plugin.getDataFolder().mkdirs();
        }
        this.file = new File(plugin.getDataFolder(), "pets.yml");
        reload();
    }

    public void reload() {
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void save() {
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save pets.yml: " + ex.getMessage());
        }
    }

    public int getTotalRolls(UUID id) {
        return Math.max(0, data.getInt(id + ".rolls", 0));
    }

    public void addRoll(UUID id) {
        data.set(id + ".rolls", getTotalRolls(id) + 1);
    }

    public int getPity(UUID id) {
        return Math.max(0, data.getInt(id + ".pity", 0));
    }

    public void setPity(UUID id, int val) {
        data.set(id + ".pity", Math.max(0, val));
        save();
    }

    public String getActivePetId(UUID id) {
        return data.getString(id + ".active");
    }

    public void setActivePetId(UUID id, String petId) {
        data.set(id + ".active", petId);
        save();
    }

    public int getPetLevel(UUID id, String petId) {
        return Math.max(0, data.getInt(id + ".owned." + petId, 0));
    }

    public boolean grantPet(UUID id, String petId) {
        int cur = getPetLevel(id, petId);
        boolean isNew = cur == 0;
        int next = Math.min(5, cur + 1);
        data.set(id + ".owned." + petId, next);
        save();
        return isNew;
    }

    public int removePet(UUID id, String petId) {
        int cur = getPetLevel(id, petId);
        if (cur <= 0) return 0;
        data.set(id + ".owned." + petId, null);
        if (petId.equals(getActivePetId(id))) {
            data.set(id + ".active", null);
        }
        save();
        return cur;
    }

    public void transferPet(UUID from, UUID to, String petId) {
        int lvl = removePet(from, petId);
        if (lvl <= 0) return;
        int curRecv = getPetLevel(to, petId);
        int merged = curRecv > 0 ? Math.min(5, Math.max(curRecv, lvl) + 1) : lvl;
        data.set(to + ".owned." + petId, merged);
        save();
    }

    public Map<String, Integer> getOwnedPets(UUID id) {
        Map<String, Integer> out = new LinkedHashMap<>();
        ConfigurationSection sec = data.getConfigurationSection(id + ".owned");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                int lvl = sec.getInt(key, 0);
                if (lvl > 0) out.put(key, lvl);
            }
        }
        return out;
    }
}
