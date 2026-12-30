package me.windrise.worldevents;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class WorldEventsPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private VaultEcoBridge eco;
    private DiscordBridge discord;
    private WorldEventManager events;
    private FishingManager fishing;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.eco = new VaultEcoBridge(this);
        this.discord = new DiscordBridge(this);
        this.events = new WorldEventManager(this);
        this.fishing = new FishingManager(this);

        var pm = Bukkit.getPluginManager();
        pm.registerEvents(events, this);
        pm.registerEvents(fishing, this);

        for (String cmdName : List.of("wevent", "fish")) {
            var c = getCommand(cmdName);
            if (c != null) {
                c.setExecutor(this);
                c.setTabCompleter(this);
            }
        }

        events.startTasks();
        fishing.startTasks();
        getLogger().info("WindRiseWorldEvents 1.1.0 enabled! 8 World Events, Fishing Tourneys & DiscordSRV active.");
    }

    @Override
    public void onDisable() {
        if (events != null) events.cleanupAll();
        if (fishing != null) fishing.cleanupAll();
    }

    public Component color(String raw) {
        return raw == null ? Component.empty() : LegacyComponentSerializer.legacyAmpersand().deserialize(raw);
    }

    public VaultEcoBridge eco() { return eco; }
    public DiscordBridge discord() { return discord; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (cmd.equals("fish")) {
            if (args.length == 0 || args[0].equalsIgnoreCase("gui")) {
                if (sender instanceof Player p) fishing.openGui(p);
                else fishing.sendTop(sender);
                return true;
            }
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "sell" -> {
                    if (sender instanceof Player p) fishing.sellAllFish(p);
                }
                case "top" -> fishing.sendTop(sender);
                case "start" -> {
                    if (!sender.hasPermission("windriseevents.admin")) {
                        sender.sendMessage("§cNo permission.");
                        return true;
                    }
                    fishing.startTournament();
                    sender.sendMessage("§aFishing Tournament started!");
                }
                case "stop" -> {
                    if (!sender.hasPermission("windriseevents.admin")) {
                        sender.sendMessage("§cNo permission.");
                        return true;
                    }
                    fishing.endTournament();
                    sender.sendMessage("§eFishing Tournament ended.");
                }
                default -> {
                    if (sender instanceof Player p) fishing.openGui(p);
                }
            }
            return true;
        }

        // /wevent
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(color("&b[World Events] &7Active: &e" + events.activeEventName()));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "start" -> {
                if (!sender.hasPermission("windriseevents.admin") || args.length < 2) {
                    sender.sendMessage("§eUsage: /wevent start <bloodmoon|meteor|leyline|seelie|starfall|goblin|harvest|voidstorm>");
                    return true;
                }
                boolean ok = events.startEvent(args[1]);
                sender.sendMessage(ok ? "§aStarted event: §e" + args[1] : "§cFailed to start event (need online player or valid name).");
            }
            case "stop" -> {
                if (!sender.hasPermission("windriseevents.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                events.stopEvent(true);
                sender.sendMessage("§eStopped active world event.");
            }
            case "reload" -> {
                if (!sender.hasPermission("windriseevents.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                reloadConfig();
                sender.sendMessage("§aWindRiseWorldEvents config reloaded!");
            }
            default -> sender.sendMessage("§eUsage: /wevent <status|start <bloodmoon|meteor|leyline|seelie>|stop|reload>");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (command.getName().equalsIgnoreCase("fish") && args.length == 1) {
            out.addAll(List.of("gui", "sell", "top"));
            if (sender.hasPermission("windriseevents.admin")) out.addAll(List.of("start", "stop"));
        } else if (command.getName().equalsIgnoreCase("wevent")) {
            if (args.length == 1) {
                out.add("status");
                if (sender.hasPermission("windriseevents.admin")) out.addAll(List.of("start", "stop", "reload"));
            } else if (args.length == 2 && args[0].equalsIgnoreCase("start")) {
                out.addAll(List.of("bloodmoon", "meteor", "leyline", "seelie", "starfall", "goblin", "harvest", "voidstorm"));
            }
        }
        String pref = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(pref));
        return out;
    }
}
