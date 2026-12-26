package me.windrise.safezones;

import org.bukkit.Location;
import org.bukkit.World;

import java.util.LinkedHashMap;
import java.util.Map;

public record SafeZone(
        String name,
        String world,
        int centerX,
        int centerZ,
        int radius,
        Integer minY,
        Integer maxY
) {
    public boolean contains(Location loc) {
        if (loc == null) return false;
        World w = loc.getWorld();
        if (w == null || !w.getName().equalsIgnoreCase(world)) return false;

        int dx = Math.abs(loc.getBlockX() - centerX);
        int dz = Math.abs(loc.getBlockZ() - centerZ);
        if (dx > radius || dz > radius) return false;

        int y = loc.getBlockY();
        if (minY != null && y < minY) return false;
        if (maxY != null && y > maxY) return false;
        return true;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("world", world);
        map.put("center-x", centerX);
        map.put("center-z", centerZ);
        map.put("radius", radius);
        if (minY != null) map.put("min-y", minY);
        if (maxY != null) map.put("max-y", maxY);
        return map;
    }
}
