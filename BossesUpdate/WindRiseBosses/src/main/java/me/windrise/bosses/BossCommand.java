package me.windrise.bosses;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BossCommand implements CommandExecutor, TabCompleter {
    private final WindRiseBossesPlugin plugin;
    private final BossManager manager;
    private final CustomItems items;

    public BossCommand(WindRiseBossesPlugin plugin, BossManager manager, CustomItems items) {
        this.plugin = plugin;
        this.manager = manager;
        this.items = items;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("mobilemode")) {
            if (sender instanceof Player p) {
                p.performCommand("bw mobilemode");
            } else {
                sender.sendMessage("This command can only be used in-game.");
            }
            return true;
        }
        if (!sender.hasPermission("wrboss.admin")) {
            sender.sendMessage(plugin.color("&cYou do not have permission to do that."));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(plugin.color("&eUsage: /wrboss <spawn <silbon|krampus> [x y z] | killall | reload | give <player> <item>>"));
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "spawn" -> handleSpawn(sender, args);
            case "killall" -> {
                int removed = manager.killAll();
                sender.sendMessage(plugin.color("&aRemoved &f" + removed + " &aactive WindRise boss(es) and their minions."));
            }
            case "reload" -> {
                plugin.reloadConfig();
                sender.sendMessage(plugin.color("&aWindRiseBosses configuration reloaded!"));
            }
            case "give" -> handleGive(sender, args);
            default -> sender.sendMessage(plugin.color("&eUsage: /wrboss <spawn <silbon|krampus> [x y z] | killall | reload | give <player> <item>>"));
        }
        return true;
    }

    private void handleSpawn(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.color("&eUsage: /wrboss spawn <silbon|krampus> [x y z]"));
            return;
        }
        String id = args[1].toLowerCase(Locale.ROOT);
        if (!id.equals("silbon") && !id.equals("krampus")) {
            sender.sendMessage(plugin.color("&cUnknown boss: &f" + args[1] + "&c. Choose &fsilbon &cor &fkrampus&c."));
            return;
        }

        Location loc;
        if (args.length >= 5) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage("Console must provide world-bound coordinates via in-game command.");
                return;
            }
            try {
                double x = Double.parseDouble(args[2]);
                double y = Double.parseDouble(args[3]);
                double z = Double.parseDouble(args[4]);
                loc = new Location(p.getWorld(), x, y, z);
            } catch (NumberFormatException e) {
                sender.sendMessage(plugin.color("&cInvalid coordinates."));
                return;
            }
        } else if (sender instanceof Player p) {
            loc = p.getLocation();
        } else {
            sender.sendMessage("Run this command in-game to spawn at your location.");
            return;
        }

        if (manager.spawnBoss(id, loc) != null) {
            sender.sendMessage(plugin.color("&aSpawned &f" + id + " &aat &7(" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")&a."));
        } else {
            sender.sendMessage(plugin.color("&cFailed to spawn boss '" + id + "'."));
        }
    }

    private void handleGive(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(plugin.color("&eUsage: /wrboss give <player> <" + String.join("|", CustomItems.GIVEABLE_IDS) + ">"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(plugin.color("&cPlayer not found: &f" + args[1]));
            return;
        }
        ItemStack stack = items.createItem(args[2]);
        if (stack == null) {
            sender.sendMessage(plugin.color("&cUnknown item: &f" + args[2]));
            return;
        }
        plugin.giveOrDrop(target, stack);
        sender.sendMessage(plugin.color("&aGave &f" + args[2] + " &ato &f" + target.getName() + "&a."));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("wrboss.admin")) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            match(out, args[0], "spawn", "killall", "reload", "give", "mobilemode");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            match(out, args[1], "silbon", "krampus");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            String p = args[1].toLowerCase(Locale.ROOT);
            for (Player pl : Bukkit.getOnlinePlayers()) {
                if (pl.getName().toLowerCase(Locale.ROOT).startsWith(p)) out.add(pl.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            match(out, args[2], CustomItems.GIVEABLE_IDS.toArray(new String[0]));
        }
        return out;
    }

    private static void match(List<String> out, String raw, String... options) {
        String p = raw.toLowerCase(Locale.ROOT);
        for (String o : options) {
            if (o.startsWith(p)) out.add(o);
        }
    }
}
