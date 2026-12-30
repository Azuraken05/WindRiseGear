package me.windrise.mage;

import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MageDataStore {

    private final ClassMagePlugin plugin;
    private final File file;
    private FileConfiguration data;

    public MageDataStore(ClassMagePlugin plugin) {
        this.plugin = plugin;
        if (!plugin.getDataFolder().exists()) {
            //noinspection ResultOfMethodCallIgnored
            plugin.getDataFolder().mkdirs();
        }
        this.file = new File(plugin.getDataFolder(), "data.yml");
        reload();
    }

    public void reload() {
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    public void save() {
        try {
            data.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save data.yml: " + ex.getMessage());
        }
    }

    public int maxLevel() {
        return Math.max(20, plugin.getConfig().getInt("max-level", 50));
    }

    public static int xpFor(int level) {
        return 20 * level * level;
    }

    public int getXp(UUID id) {
        return Math.max(0, data.getInt(id + ".xp", 0));
    }

    public int getLevel(UUID id) {
        return levelFromXp(getXp(id));
    }

    public int levelFromXp(int xp) {
        int max = maxLevel();
        int level = 1;
        while (level < max && xp >= xpFor(level + 1)) {
            level++;
        }
        return level;
    }

    public MageClass getClass(UUID id) {
        return MageClass.fromName(data.getString(id + ".class"));
    }

    public void setClass(UUID id, MageClass mc) {
        if (mc == null) {
            data.set(id + ".class", null);
        } else {
            data.set(id + ".class", mc.name());
            data.set(id + ".spell", 0);
        }
        save();
    }

    public int getSpellIndex(UUID id) {
        return Math.max(0, data.getInt(id + ".spell", 0));
    }

    public void setSpellIndex(UUID id, int index) {
        data.set(id + ".spell", Math.max(0, index));
        save();
    }

    public List<MageSpell> getUnlockedSpells(MageClass mc, int level) {
        List<MageSpell> out = new ArrayList<>();
        if (mc == null) return out;
        for (MageSpell s : mc.spells) {
            if (level >= s.unlockLevel()) {
                out.add(s);
            }
        }
        return out;
    }

    public List<MagePerk> getUnlockedPerks(MageClass mc, int level) {
        List<MagePerk> out = new ArrayList<>();
        if (mc == null) return out;
        for (MagePerk p : mc.perks) {
            if (level >= p.unlockLevel()) {
                out.add(p);
            }
        }
        return out;
    }

    public MageSpell getActiveSpell(UUID id) {
        MageClass mc = getClass(id);
        if (mc == null) return null;
        List<MageSpell> unlocked = getUnlockedSpells(mc, getLevel(id));
        if (unlocked.isEmpty()) return null;
        int idx = getSpellIndex(id);
        if (idx >= unlocked.size()) {
            idx = 0;
            setSpellIndex(id, 0);
        }
        return unlocked.get(idx);
    }

    public MageSpell cycleSpell(Player player) {
        UUID id = player.getUniqueId();
        MageClass mc = getClass(id);
        if (mc == null) return null;
        List<MageSpell> unlocked = getUnlockedSpells(mc, getLevel(id));
        if (unlocked.isEmpty()) return null;
        int next = (getSpellIndex(id) + 1) % unlocked.size();
        setSpellIndex(id, next);
        return unlocked.get(next);
    }

    public void addXp(Player player, int amount) {
        if (amount <= 0) return;
        UUID id = player.getUniqueId();
        int oldXp = getXp(id);
        int oldLevel = levelFromXp(oldXp);
        int newXp = oldXp + amount;
        int newLevel = levelFromXp(newXp);
        data.set(id + ".xp", newXp);
        save();

        if (newLevel > oldLevel) {
            MageClass mc = getClass(id);
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.15f);
            player.sendMessage("§6§lLEVEL UP! §eYour Mage Level is now §f" + newLevel + "§e/§f" + maxLevel() + "§e!");
            if (mc != null) {
                for (MageSpell s : mc.spells) {
                    if (s.unlockLevel() > oldLevel && s.unlockLevel() <= newLevel) {
                        player.sendMessage("  §a+ New Spell Unlocked: " + mc.color + "§l" + s.name() + " §7(Lv " + s.unlockLevel() + ", " + s.type() + ")");
                    }
                }
                for (MagePerk p : mc.perks) {
                    if (p.unlockLevel() > oldLevel && p.unlockLevel() <= newLevel) {
                        player.sendMessage("  §b+ New Perk Unlocked: §f§l" + p.name() + " §7— " + p.description());
                    }
                }
            }
        }
    }

    public String progressBar(UUID id) {
        int lvl = getLevel(id);
        if (lvl >= maxLevel()) return "§6██████████ §eMAX";
        int xp = getXp(id);
        int curReq = xpFor(lvl);
        int nextReq = xpFor(lvl + 1);
        double frac = Math.max(0.0, Math.min(1.0, (double) (xp - curReq) / Math.max(1, nextReq - curReq)));
        int filled = (int) Math.round(frac * 10);
        return "§a" + "█".repeat(filled) + "§7" + "█".repeat(10 - filled) + " §f" + (int) Math.round(frac * 100) + "%";
    }
}
