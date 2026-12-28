package me.windrise.builds;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

public final class BuildCommand implements CommandExecutor, TabCompleter {
    private final BuildsPlugin plugin;
    private final PasteSession session;
    private final Path schematicsDir;
    private final Map<UUID, PendingConfirm> pendingConfirms = new HashMap<>();

    private record PendingConfirm(
            String name,
            Path file,
            String worldName,
            int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ,
            boolean includeAir,
            long expiresAtMs
    ) {}

    public BuildCommand(BuildsPlugin plugin, PasteSession session, Path schematicsDir) {
        this.plugin = plugin;
        this.session = session;
        this.schematicsDir = schematicsDir;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("windrisebuilds.admin")) {
            sender.sendMessage(plugin.color("&cYou do not have permission to do that."));
            return true;
        }
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list" -> handleList(sender);
            case "paste" -> handlePaste(sender, args);
            case "undo" -> session.startUndo(sender);
            case "cancel" -> session.cancel(sender);
            default -> sendUsage(sender);
        }
        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(plugin.color("&eUsage: /wrbuild <list | paste <name> [air] [confirm] | undo | cancel>"));
    }

    private void handleList(CommandSender sender) {
        UUID playerId = sender instanceof Player p ? p.getUniqueId() : null;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<String> lines = new ArrayList<>();
            try {
                Files.createDirectories(schematicsDir);
                List<Path> files = new ArrayList<>();
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(schematicsDir, "*.schem")) {
                    for (Path p : stream) {
                        if (Files.isRegularFile(p)) files.add(p);
                    }
                }
                files.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
                for (Path p : files) {
                    String fileName = p.getFileName().toString();
                    String baseName = fileName.substring(0, fileName.length() - ".schem".length());
                    try {
                        Schematic.Header h = Schematic.loadHeader(p);
                        lines.add("&a- &f" + baseName + " &7(" + h.width() + " x " + h.height() + " x " + h.length() + ", v" + h.version() + ")");
                    } catch (IOException e) {
                        lines.add("&c- &f" + baseName + " &7(failed to read: " + e.getMessage() + ")");
                    }
                }
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to list schematics", e);
                Bukkit.getScheduler().runTask(plugin, () ->
                        reply(playerId, "&cFailed to read schematics folder: " + e.getMessage()));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (lines.isEmpty()) {
                    reply(playerId, "&eNo .schem files found in &fplugins/WindRiseBuilds/schematics/&e.");
                    return;
                }
                reply(playerId, "&bSchematics (&f" + lines.size() + "&b):");
                for (String line : lines) {
                    reply(playerId, line);
                }
            });
        });
    }

    private void handlePaste(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be used in-game.");
            return;
        }
        if (args.length < 2 || args.length > 4) {
            player.sendMessage(plugin.color("&eUsage: /wrbuild paste <name> [air] [confirm]"));
            return;
        }

        String rawName = args[1];
        boolean includeAir = false;
        boolean confirm = false;

        if (args.length == 3) {
            String opt = args[2].toLowerCase(Locale.ROOT);
            if ("air".equals(opt)) {
                includeAir = true;
            } else if ("confirm".equals(opt)) {
                confirm = true;
            } else {
                player.sendMessage(plugin.color("&eUsage: /wrbuild paste <name> [air] [confirm]"));
                return;
            }
        } else if (args.length == 4) {
            if ("air".equalsIgnoreCase(args[2]) && "confirm".equalsIgnoreCase(args[3])) {
                includeAir = true;
                confirm = true;
            } else {
                player.sendMessage(plugin.color("&eUsage: /wrbuild paste <name> [air] [confirm]"));
                return;
            }
        }

        if (session.isBusy()) {
            player.sendMessage(plugin.color("&cAnother paste or undo is already running. Use /wrbuild cancel first."));
            return;
        }

        if (rawName.contains("/") || rawName.contains("\\") || rawName.contains("..")) {
            player.sendMessage(plugin.color("&cInvalid schematic name."));
            return;
        }

        String cleanName = rawName.endsWith(".schem")
                ? rawName.substring(0, rawName.length() - ".schem".length())
                : rawName;
        Path file = schematicsDir.resolve(cleanName + ".schem").normalize();
        if (!file.startsWith(schematicsDir.normalize()) || !Files.isRegularFile(file)) {
            player.sendMessage(plugin.color("&cSchematic '&f" + cleanName + "&c' not found in plugins/WindRiseBuilds/schematics/."));
            return;
        }

        if (!confirm) {
            previewPaste(player, cleanName, file, includeAir);
        } else {
            executeConfirmedPaste(player, cleanName, includeAir);
        }
    }

    private void previewPaste(Player player, String cleanName, Path file, boolean includeAir) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation().clone();
        World world = loc.getWorld();
        if (world == null) {
            player.sendMessage(plugin.color("&cYour world is unavailable."));
            return;
        }
        String worldName = world.getName();
        int px = loc.getBlockX();
        int py = loc.getBlockY();
        int pz = loc.getBlockZ();
        int minAllowedY = world.getMinHeight();
        int maxAllowedY = world.getMaxHeight() - 1;
        int timeoutSec = Math.max(5, plugin.getConfig().getInt("confirm-timeout-seconds", 30));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Schematic.Header h;
            try {
                h = Schematic.loadHeader(file);
            } catch (IOException e) {
                plugin.getLogger().log(Level.WARNING, "Failed to read schematic header: " + file, e);
                Bukkit.getScheduler().runTask(plugin, () ->
                        reply(uuid, "&cFailed to read schematic '&f" + cleanName + "&c': " + e.getMessage()));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player p = Bukkit.getPlayer(uuid);
                if (p == null || !p.isOnline()) return;

                int minX = px + h.offsetX();
                int minY = py + h.offsetY();
                int minZ = pz + h.offsetZ();
                int maxX = minX + h.width() - 1;
                int maxY = minY + h.height() - 1;
                int maxZ = minZ + h.length() - 1;

                if (minY < minAllowedY || maxY > maxAllowedY) {
                    if (minY < minAllowedY) {
                        int below = minAllowedY - minY;
                        p.sendMessage(plugin.color("&cRefused: region extends &f" + below
                                + " &cblock(s) below world min height (" + minAllowedY + ")."));
                    }
                    if (maxY > maxAllowedY) {
                        int above = maxY - maxAllowedY;
                        p.sendMessage(plugin.color("&cRefused: region extends &f" + above
                                + " &cblock(s) above world max height (" + maxAllowedY + ")."));
                    }
                    return;
                }

                long expiresAt = System.currentTimeMillis() + timeoutSec * 1000L;
                pendingConfirms.put(uuid, new PendingConfirm(
                        cleanName, file, worldName,
                        minX, minY, minZ, maxX, maxY, maxZ,
                        includeAir, expiresAt
                ));

                String cmdExample = "/wrbuild paste " + cleanName + (includeAir ? " air" : "") + " confirm";
                p.sendMessage(plugin.color("&8&m----------------------------------------"));
                p.sendMessage(plugin.color("&bSchematic: &f" + cleanName + " &7(" + h.width() + " x " + h.height() + " x " + h.length() + ")"));
                p.sendMessage(plugin.color("&bWorld: &f" + worldName + " &7| Air: &f" + (includeAir ? "PLACED" : "SKIPPED")));
                p.sendMessage(plugin.color("&bRegion min: &f(" + minX + ", " + minY + ", " + minZ + ")"));
                p.sendMessage(plugin.color("&bRegion max: &f(" + maxX + ", " + maxY + ", " + maxZ + ")"));
                p.sendMessage(plugin.color("&eRun the same command again with 'confirm' within " + timeoutSec + " seconds:"));
                p.sendMessage(plugin.color("&f" + cmdExample));
                p.sendMessage(plugin.color("&8&m----------------------------------------"));
            });
        });
    }

    private void executeConfirmedPaste(Player player, String cleanName, boolean includeAir) {
        UUID uuid = player.getUniqueId();
        PendingConfirm pending = pendingConfirms.get(uuid);
        if (pending == null || System.currentTimeMillis() > pending.expiresAtMs()) {
            pendingConfirms.remove(uuid);
            player.sendMessage(plugin.color("&cNo active paste confirmation found or it expired. Run /wrbuild paste "
                    + cleanName + (includeAir ? " air" : "") + " first."));
            return;
        }
        if (!pending.name().equalsIgnoreCase(cleanName) || pending.includeAir() != includeAir) {
            player.sendMessage(plugin.color("&cConfirmation mismatch. Run /wrbuild paste "
                    + cleanName + (includeAir ? " air" : "") + " first."));
            return;
        }

        World world = Bukkit.getWorld(pending.worldName());
        if (world == null) {
            pendingConfirms.remove(uuid);
            player.sendMessage(plugin.color("&cTarget world '&f" + pending.worldName() + "&c' is not loaded."));
            return;
        }
        int minAllowedY = world.getMinHeight();
        int maxAllowedY = world.getMaxHeight() - 1;
        if (pending.minY() < minAllowedY || pending.maxY() > maxAllowedY) {
            pendingConfirms.remove(uuid);
            player.sendMessage(plugin.color("&cRegion is outside world height limits."));
            return;
        }

        pendingConfirms.remove(uuid);
        player.sendMessage(plugin.color("&eParsing schematic &f" + pending.name() + " &eoff the main thread..."));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Schematic schematic;
            try {
                schematic = Schematic.load(pending.file());
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to parse schematic: " + pending.file(), e);
                Bukkit.getScheduler().runTask(plugin, () ->
                        reply(uuid, "&cFailed to parse schematic '&f" + pending.name() + "&c': " + e.getMessage()));
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player online = Bukkit.getPlayer(uuid);
                CommandSender target = online != null ? online : Bukkit.getConsoleSender();
                World w = Bukkit.getWorld(pending.worldName());
                if (w == null) {
                    target.sendMessage(plugin.color("&cTarget world '&f" + pending.worldName() + "&c' is no longer loaded."));
                    return;
                }
                session.startPaste(target, pending.name(), schematic, w,
                        pending.minX(), pending.minY(), pending.minZ(), pending.includeAir());
            });
        });
    }

    private void reply(UUID playerId, String message) {
        if (playerId == null) {
            Bukkit.getConsoleSender().sendMessage(plugin.color(message));
            return;
        }
        Player p = Bukkit.getPlayer(playerId);
        if (p != null && p.isOnline()) {
            p.sendMessage(plugin.color(message));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("windrisebuilds.admin")) return out;

        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (String sub : List.of("list", "paste", "undo", "cancel")) {
                if (sub.startsWith(prefix)) out.add(sub);
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("paste")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if (Files.isDirectory(schematicsDir)) {
                try (DirectoryStream<Path> stream = Files.newDirectoryStream(schematicsDir, "*.schem")) {
                    for (Path p : stream) {
                        String fn = p.getFileName().toString();
                        String base = fn.substring(0, fn.length() - ".schem".length());
                        if (base.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                            out.add(base);
                        }
                    }
                } catch (IOException ignored) {
                }
            }
            Collections.sort(out);
        } else if (args.length == 3 && args[0].equalsIgnoreCase("paste")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            for (String opt : List.of("air", "confirm")) {
                if (opt.startsWith(prefix)) out.add(opt);
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("paste") && args[2].equalsIgnoreCase("air")) {
            if ("confirm".startsWith(args[3].toLowerCase(Locale.ROOT))) {
                out.add("confirm");
            }
        }
        return out;
    }
}
