package me.windrise.weapons;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.*;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class ProtectionBridge {
    private final BossWeaponsPlugin plugin;

    public ProtectionBridge(BossWeaponsPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isSafeOrProtected(Location loc) {
        if (loc == null || loc.getWorld() == null) return true;
        if (!plugin.getConfig().getBoolean("protection.respect-safezones", true)) return false;

        // 1. WindRiseSafeZones check (reflection so zero hard compile dependency)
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

        // 2. GriefPrevention claim check (if installed)
        Plugin gp = Bukkit.getPluginManager().getPlugin("GriefPrevention");
        if (gp != null && gp.isEnabled()) {
            try {
                Field dsField = gp.getClass().getDeclaredField("dataStore");
                dsField.setAccessible(true);
                Object ds = dsField.get(gp);
                if (ds != null) {
                    for (Method m : ds.getClass().getMethods()) {
                        if (m.getName().equals("getClaimAt") && m.getParameterCount() == 3) {
                            Object claim = m.invoke(ds, loc, true, null);
                            if (claim != null) return true;
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 3. WorldGuard region check (if installed — block skill AoE in pvp=deny regions)
        Plugin wg = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (wg != null && wg.isEnabled()) {
            try {
                Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
                Object instance = wgClass.getMethod("getInstance").invoke(null);
                Object platform = instance.getClass().getMethod("getPlatform").invoke(instance);
                Object container = platform.getClass().getMethod("getRegionContainer").invoke(platform);
                Object query = container.getClass().getMethod("createQuery").invoke(container);
                Class<?> adapter = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
                Object weLoc = adapter.getMethod("adapt", Location.class).invoke(null, loc);
                Class<?> flags = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
                Object pvpFlag = flags.getField("PVP").get(null);
                Class<?> stateFlag = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag");
                Object[] flagArr = (Object[]) java.lang.reflect.Array.newInstance(stateFlag, 1);
                flagArr[0] = pvpFlag;
                for (Method m : query.getClass().getMethods()) {
                    if (m.getName().equals("testState") && m.getParameterCount() == 3) {
                        Object allowed = m.invoke(query, weLoc, null, flagArr);
                        if (Boolean.FALSE.equals(allowed)) return true;
                        break;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        return false;
    }

    public boolean canTarget(Player caster, Entity entity) {
        if (entity == null || !entity.isValid() || entity.isDead()) return false;
        if (entity.equals(caster)) return false;
        if (!(entity instanceof LivingEntity living)) return false;
        if (living instanceof ArmorStand) return false;
        if (living instanceof Tameable t && t.isTamed()) return false;
        if (living instanceof Villager || living instanceof WanderingTrader) return false;
        if (isSafeOrProtected(living.getLocation())) return false;

        if (living instanceof Player target) {
            if (!plugin.getConfig().getBoolean("protection.allow-pvp-skills", false)) return false;
            return target.getWorld().equals(caster.getWorld()) && !isSafeOrProtected(caster.getLocation());
        }
        return isHostile(living);
    }

    public static boolean isHostile(LivingEntity e) {
        return e instanceof Monster
                || e instanceof Slime
                || e instanceof Phantom
                || e instanceof Ghast
                || e instanceof Hoglin
                || e instanceof Shulker
                || e instanceof Wither
                || e instanceof EnderDragon
                || e instanceof Breeze;
    }

    public List<LivingEntity> findHostileTargets(Player caster, Location center, double radius, int maxTargets) {
        if (center == null || center.getWorld() == null) return List.of();
        double rSq = radius * radius;
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (!canTarget(caster, e)) continue;
            LivingEntity le = (LivingEntity) e;
            if (le.getLocation().distanceSquared(center) <= rSq) {
                out.add(le);
            }
        }
        out.sort(Comparator.comparingDouble(le -> le.getLocation().distanceSquared(center)));
        if (out.size() > maxTargets) {
            return new ArrayList<>(out.subList(0, maxTargets));
        }
        return out;
    }

    public List<Player> findNearbyAllies(Player caster, Location center, double radius) {
        if (center == null || center.getWorld() == null) return List.of(caster);
        double rSq = radius * radius;
        List<Player> out = new ArrayList<>();
        for (Player p : center.getWorld().getPlayers()) {
            if (p.isOnline() && !p.isDead() && p.getLocation().distanceSquared(center) <= rSq) {
                out.add(p);
            }
        }
        if (!out.contains(caster)) out.add(caster);
        return out;
    }

    public boolean isBossEntity(LivingEntity le) {
        if (le == null) return false;
        if (le instanceof Wither || le instanceof EnderDragon) return true;
        var pdc = le.getPersistentDataContainer();
        for (var k : pdc.getKeys()) {
            String ks = k.getKey();
            if (ks.contains("boss") || ks.contains("harbinger") || ks.contains("mahoraga") || ks.contains("meta")) {
                return true;
            }
        }
        return le.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH) != null
                && le.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue() >= 250.0;
    }
}
