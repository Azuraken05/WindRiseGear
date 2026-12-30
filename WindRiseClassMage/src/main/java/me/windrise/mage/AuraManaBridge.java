package me.windrise.mage;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuraManaBridge {

    private final ClassMagePlugin plugin;
    private Object auraApi;
    private Method getUserMethod;
    private Method getManaMethod;
    private Method consumeManaMethod;
    private Method setManaMethod;
    private Method getMaxManaMethod;

    private Object safeZonePlugin;
    private Method safeZoneCheckMethod;

    private final Map<UUID, Double> fallbackMana = new ConcurrentHashMap<>();

    public AuraManaBridge(ClassMagePlugin plugin) {
        this.plugin = plugin;
        hookAuraSkills();
        hookSafeZones();
    }

    private void hookAuraSkills() {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("AuraSkills")) return;
            Class<?> apiClass = Class.forName("dev.aurelium.auraskills.api.AuraSkillsApi");
            Method getMethod = apiClass.getMethod("get");
            Object api = getMethod.invoke(null);
            if (api == null) return;
            Method getUser = api.getClass().getMethod("getUser", UUID.class);
            this.auraApi = api;
            this.getUserMethod = getUser;
            plugin.getLogger().info("Hooked into AuraSkills mana pool.");
        } catch (Throwable t) {
            plugin.getLogger().info("AuraSkills not available; using built-in ClassMage mana pool.");
            this.auraApi = null;
        }
    }

    private void hookSafeZones() {
        try {
            Plugin sz = Bukkit.getPluginManager().getPlugin("WindRiseSafeZones");
            if (sz != null && sz.isEnabled()) {
                this.safeZonePlugin = sz;
                for (String name : new String[]{"isInSafeZone", "isSafeZone"}) {
                    try {
                        this.safeZoneCheckMethod = sz.getClass().getMethod(name, Location.class);
                        plugin.getLogger().info("Hooked into WindRiseSafeZones (" + name + ").");
                        break;
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public boolean isInSafeZone(Location loc) {
        if (loc == null || !plugin.getConfig().getBoolean("safezone-block-offensive", true)) return false;
        if (safeZonePlugin != null && safeZoneCheckMethod != null) {
            try {
                Object res = safeZoneCheckMethod.invoke(safeZonePlugin, loc);
                if (res instanceof Boolean b && b) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private Object getAuraUser(UUID id) {
        if (auraApi == null || getUserMethod == null) return null;
        try {
            Object user = getUserMethod.invoke(auraApi, id);
            if (user != null && getManaMethod == null) {
                Class<?> uc = user.getClass();
                getManaMethod = uc.getMethod("getMana");
                consumeManaMethod = uc.getMethod("consumeMana", double.class);
                try {
                    setManaMethod = uc.getMethod("setMana", double.class);
                } catch (NoSuchMethodException ignored) {
                }
                try {
                    getMaxManaMethod = uc.getMethod("getMaxMana");
                } catch (NoSuchMethodException ignored) {
                }
            }
            return user;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public double getMaxMana(Player player) {
        Object user = getAuraUser(player.getUniqueId());
        if (user != null && getMaxManaMethod != null) {
            try {
                return ((Number) getMaxManaMethod.invoke(user)).doubleValue();
            } catch (Throwable ignored) {
            }
        }
        return 100.0 + plugin.data().getLevel(player.getUniqueId()) * 5.0;
    }

    public double getMana(Player player) {
        Object user = getAuraUser(player.getUniqueId());
        if (user != null && getManaMethod != null) {
            try {
                return ((Number) getManaMethod.invoke(user)).doubleValue();
            } catch (Throwable ignored) {
            }
        }
        return fallbackMana.computeIfAbsent(player.getUniqueId(), k -> getMaxMana(player));
    }

    public boolean consumeMana(Player player, double cost) {
        if (cost <= 0) return true;
        Object user = getAuraUser(player.getUniqueId());
        if (user != null && consumeManaMethod != null) {
            try {
                Object res = consumeManaMethod.invoke(user, cost);
                return res instanceof Boolean b ? b : true;
            } catch (Throwable ignored) {
            }
        }
        double cur = getMana(player);
        if (cur < cost) return false;
        fallbackMana.put(player.getUniqueId(), cur - cost);
        return true;
    }

    public void addMana(Player player, double amount) {
        if (amount <= 0) return;
        Object user = getAuraUser(player.getUniqueId());
        if (user != null && getManaMethod != null && setManaMethod != null) {
            try {
                double cur = ((Number) getManaMethod.invoke(user)).doubleValue();
                double max = getMaxMana(player);
                setManaMethod.invoke(user, Math.min(max, cur + amount));
                return;
            } catch (Throwable ignored) {
            }
        }
        double max = getMaxMana(player);
        double cur = fallbackMana.computeIfAbsent(player.getUniqueId(), k -> max);
        fallbackMana.put(player.getUniqueId(), Math.min(max, cur + amount));
    }

    public void tickFallbackRegen() {
        if (auraApi != null) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            double max = getMaxMana(p);
            double cur = fallbackMana.computeIfAbsent(p.getUniqueId(), k -> max);
            if (cur < max) {
                fallbackMana.put(p.getUniqueId(), Math.min(max, cur + 3.5));
            }
        }
    }

    public void cleanup(UUID id) {
        fallbackMana.remove(id);
    }
}
