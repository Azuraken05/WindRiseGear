package me.windrise.safezones;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class SafeZonesPlugin extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final EnumSet<SpawnReason> BLOCKED_REASONS = EnumSet.of(
            SpawnReason.NATURAL,
            SpawnReason.CHUNK_GEN,
            SpawnReason.SPAWNER,
            SpawnReason.REINFORCEMENTS,
            SpawnReason.VILLAGE_INVASION,
            SpawnReason.PATROL,
            SpawnReason.RAID
    );

    private final List<SafeZone> zones = new ArrayList<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadZones();

        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand cmd = getCommand("safezone");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        } else {
            getLogger().warning("Command '/safezone' is missing from plugin.yml!");
        }

        getLogger().info("WindRiseSafeZones v" + getPluginMeta().getVersion() + " enabled with " + zones.size() + " zone(s).");
    }

    private void loadZones() {
        zones.clear();
        List<Map<?, ?>> rawList = getConfig().getMapList("zones");
        for (int i = 0; i < rawList.size(); i++) {
            Map<?, ?> entry = rawList.get(i);
            String name = readString(entry, "name");
            String world = readString(entry, "world");
            Integer cx = readInt(entry, "center-x", "x");
            Integer cz = readInt(entry, "center-z", "z");
            Integer radius = readInt(entry, "radius", null);
            Integer minY = readInt(entry, "min-y", null);
            Integer maxY = readInt(entry, "max-y", null);

            if (name == null || world == null || cx == null || cz == null || radius == null || radius < 1) {
                getLogger().warning("Skipping invalid safe zone entry at index " + i + " in config.yml.");
                continue;
            }
            zones.add(new SafeZone(name, world, cx, cz, radius, minY, maxY));
        }
    }

    private void saveZones() {
        List<Map<String, Object>> serialized = new ArrayList<>(zones.size());
        for (SafeZone zone : zones) {
            serialized.add(zone.toMap());
        }
        getConfig().set("zones", serialized);
        saveConfig();
    }

    private static String readString(Map<?, ?> map, String key) {
        Object val = map.get(key);
        if (val == null) return null;
        String s = val.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private static Integer readInt(Map<?, ?> map, String key, String fallbackKey) {
        Object val = map.get(key);
        if (val == null && fallbackKey != null) val = map.get(fallbackKey);
        if (val == null) return null;
        if (val instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(val.toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean isBlockedHostile(LivingEntity entity) {
        return entity instanceof Monster
                || entity instanceof Slime
                || entity instanceof Phantom
                || entity instanceof Ghast
                || entity instanceof Hoglin
                || entity instanceof Shulker
                || entity instanceof Enderman;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (zones.isEmpty()) return;
        if (!BLOCKED_REASONS.contains(event.getSpawnReason())) return;
        if (!isBlockedHostile(event.getEntity())) return;

        Location loc = event.getLocation();
        for (SafeZone zone : zones) {
            if (zone.contains(loc)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("windrisesafezones.admin")) {
            sender.sendMessage(color("&cYou do not have permission to do that."));
            return true;
        }
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "add" -> handleAdd(sender, args);
            case "remove" -> handleRemove(sender, args);
            case "list" -> handleList(sender);
            case "reload" -> handleReload(sender);
            default -> sendUsage(sender);
        }
        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(color("&eUsage: /safezone <add <name> <radius> | remove <name> | list | reload>"));
    }

    private void handleAdd(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(color("&eUsage: /safezone add <name> <radius>"));
            return;
        }
        String name = args[1].trim();
        if (name.isEmpty()) {
            player.sendMessage(color("&cZone name cannot be empty."));
            return;
        }
        int radius;
        try {
            radius = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            player.sendMessage(color("&cInvalid radius number."));
            return;
        }
        if (radius < 1) {
            player.sendMessage(color("&cRadius must be at least 1."));
            return;
        }
        for (SafeZone existing : zones) {
            if (existing.name().equalsIgnoreCase(name)) {
                player.sendMessage(color("&cA safe zone named '&f" + existing.name() + "&c' already exists."));
                return;
            }
        }

        Location loc = player.getLocation();
        String worldName = loc.getWorld().getName();
        int cx = loc.getBlockX();
        int cz = loc.getBlockZ();
        SafeZone zone = new SafeZone(name, worldName, cx, cz, radius, null, null);
        zones.add(zone);
        saveZones();

        player.sendMessage(color("&aAdded safe zone '&f" + name + "&a' in &f" + worldName
                + " &acenter=(" + cx + ", " + cz + ") square radius=&f" + radius
                + " &7[X: " + (cx - radius) + ".." + (cx + radius)
                + ", Z: " + (cz - radius) + ".." + (cz + radius) + "]"));
    }

    private void handleRemove(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(color("&eUsage: /safezone remove <name>"));
            return;
        }
        String target = args[1].trim();
        boolean removed = zones.removeIf(z -> z.name().equalsIgnoreCase(target));
        if (!removed) {
            sender.sendMessage(color("&cSafe zone '&f" + target + "&c' not found."));
            return;
        }
        saveZones();
        sender.sendMessage(color("&aRemoved safe zone '&f" + target + "&a'."));
    }

    private void handleList(CommandSender sender) {
        if (zones.isEmpty()) {
            sender.sendMessage(color("&eNo safe zones configured."));
            return;
        }
        sender.sendMessage(color("&bSafe Zones (&f" + zones.size() + "&b):"));
        for (SafeZone z : zones) {
            String yRange = (z.minY() == null && z.maxY() == null)
                    ? "all Y"
                    : "Y: " + (z.minY() == null ? "min" : z.minY()) + ".." + (z.maxY() == null ? "max" : z.maxY());
            sender.sendMessage(color("&a- &f" + z.name() + " &7(" + z.world()
                    + ", center " + z.centerX() + "/" + z.centerZ()
                    + ", radius " + z.radius() + ", " + yRange + ")"));
        }
    }

    private void handleReload(CommandSender sender) {
        reloadConfig();
        loadZones();
        sender.sendMessage(color("&aWindRiseSafeZones reloaded! Loaded &f" + zones.size() + " &azone(s)."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("windrisesafezones.admin")) return out;

        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String sub : List.of("add", "remove", "list", "reload")) {
                if (sub.startsWith(prefix)) out.add(sub);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (SafeZone z : zones) {
                if (z.name().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(z.name());
                }
            }
        }
        return out;
    }

    private Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }
}
