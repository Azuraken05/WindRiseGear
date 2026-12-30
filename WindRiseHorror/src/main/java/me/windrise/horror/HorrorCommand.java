package me.windrise.horror;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class HorrorCommand implements CommandExecutor, TabCompleter {
    private final WindRiseHorrorPlugin plugin;
    private final HorrorEncounterManager encounters;

    public HorrorCommand(WindRiseHorrorPlugin plugin, HorrorEncounterManager encounters) {
        this.plugin = plugin;
        this.encounters = encounters;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            if (!(sender instanceof Player p)) {
                sender.sendMessage(plugin.color("&dWindRiseHorror v" + plugin.getPluginMeta().getVersion()
                        + " &7— Types: &f" + String.join(", ", HorrorEncounterManager.ALL_TYPES)));
                return true;
            }
            boolean off = plugin.isOptedOut(p.getUniqueId());
            long cd = plugin.getCooldownRemainingSec(p.getUniqueId());
            p.sendMessage(plugin.color("&8&l[&4&lHORROR&8&l] &7Personal scares: " + (off ? "&aOFF (opted out)" : "&cON")
                    + " &8| &7Cooldown: &f" + cd + "s"
                    + " &8| &7Use &f/horror toggle &7to switch."));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "toggle" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                boolean nowOff = plugin.toggleOptOut(p.getUniqueId());
                p.sendMessage(plugin.color(nowOff
                        ? "&a&l[HORROR] &7Random horror encounters &aDISABLED &7for you. Sleep peacefully!"
                        : "&c&l[HORROR] &7Random horror encounters &cENABLED &7for you... watch your back at night."));
            }
            case "trigger" -> {
                if (!sender.hasPermission("windrisehorror.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission."));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(plugin.color("&eUsage: /horror trigger <" + String.join("|", HorrorEncounterManager.ALL_TYPES) + "|random> [player]"));
                    return true;
                }
                Player target = args.length >= 3 ? Bukkit.getPlayer(args[2]) : (sender instanceof Player p ? p : null);
                if (target == null) {
                    sender.sendMessage(plugin.color("&cPlayer not found."));
                    return true;
                }
                String type = args[1].toLowerCase(Locale.ROOT);
                if (type.equals("random")) {
                    type = encounters.pickWeightedType();
                }
                if (!encounters.trigger(target, type)) {
                    sender.sendMessage(plugin.color("&cUnknown horror type: &f" + args[1]));
                    return true;
                }
                sender.sendMessage(plugin.color("&dTriggered &f" + type + " &don &e" + target.getName() + "&d!"));
            }
            case "stop" -> {
                if (!sender.hasPermission("windrisehorror.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission."));
                    return true;
                }
                if (args.length >= 2) {
                    Player target = Bukkit.getPlayer(args[1]);
                    if (target == null) { sender.sendMessage(plugin.color("&cPlayer not found.")); return true; }
                    encounters.stopEncounter(target.getUniqueId());
                    sender.sendMessage(plugin.color("&aStopped active horror encounter for &f" + target.getName() + "&a."));
                } else {
                    encounters.cleanupAll();
                    sender.sendMessage(plugin.color("&aStopped all active horror encounters."));
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("windrisehorror.admin")) {
                    sender.sendMessage(plugin.color("&cNo permission."));
                    return true;
                }
                plugin.reloadHorror();
                sender.sendMessage(plugin.color("&aWindRiseHorror config reloaded!"));
            }
            default -> sender.sendMessage(plugin.color("&eUsage: /horror <toggle | status | trigger <type|random> [player] | stop [player] | reload>"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String pref = args[0].toLowerCase(Locale.ROOT);
            List<String> cmds = sender.hasPermission("windrisehorror.admin")
                    ? List.of("toggle", "status", "trigger", "stop", "reload")
                    : List.of("toggle", "status");
            for (String s : cmds) if (s.startsWith(pref)) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("trigger") && sender.hasPermission("windrisehorror.admin")) {
            String pref = args[1].toLowerCase(Locale.ROOT);
            if ("random".startsWith(pref)) out.add("random");
            for (String s : HorrorEncounterManager.ALL_TYPES) if (s.startsWith(pref)) out.add(s);
        } else if (((args.length == 3 && args[0].equalsIgnoreCase("trigger")) || (args.length == 2 && args[0].equalsIgnoreCase("stop")))
                && sender.hasPermission("windrisehorror.admin")) {
            String pref = args[args.length - 1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(p.getName());
            }
        }
        return out;
    }
}
