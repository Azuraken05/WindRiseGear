package me.windrise.security;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public final class SecurityCommand implements CommandExecutor, TabCompleter {
    private final WindRiseSecurityPlugin plugin;
    private final AuthManager auth;
    private final AntiLagManager antiLag;

    public SecurityCommand(WindRiseSecurityPlugin plugin, AuthManager auth, AntiLagManager antiLag) {
        this.plugin = plugin;
        this.auth = auth;
        this.antiLag = antiLag;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "register" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                auth.handleRegister(p, args);
            }
            case "login" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                auth.handleLogin(p, args);
            }
            case "changepassword" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                auth.handleChangePassword(p, args);
            }
            case "logout" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
                auth.handleLogout(p);
            }
            case "lag" -> antiLag.sendLagReport(sender);
            case "wrsec" -> handleAdmin(sender, args);
        }
        return true;
    }

    private void handleAdmin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("windrisesecurity.admin")) {
            sender.sendMessage(plugin.color("&cNo permission."));
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            sender.sendMessage(plugin.color("&b&l✦ WindRiseSecurity v" + plugin.getPluginMeta().getVersion()));
            sender.sendMessage(plugin.color("  &7Auth: " + flag("auth.enabled")
                    + " &8| &7Registered: &f" + auth.getRegisteredCount()
                    + " &8| &7Pending Login: &e" + auth.getPendingAuthCount()));
            sender.sendMessage(plugin.color("  &7Bedrock Auto-Login: " + flag("auth.auto-login-bedrock")
                    + " &8| &7Anti-Lag: " + flag("lag.enabled")
                    + " &8| &7Exploit Guard: " + flag("exploit.enabled")));
            sender.sendMessage(plugin.color("  &8Commands: /wrsec <status|tps|clearitems|alerts|alts|resetpass|unregister|forcelogin|reload>"));
            return;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "tps" -> antiLag.sendLagReport(sender);
            case "clearitems" -> antiLag.clearJunkItemsNow(sender);
            case "alerts" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return; }
                boolean on = plugin.toggleAlerts(p.getUniqueId());
                p.sendMessage(plugin.color(on ? "&aSecurity alerts &lON&a." : "&eSecurity alerts &lMUTED&e."));
            }
            case "alts" -> {
                if (args.length < 2) { sender.sendMessage(plugin.color("&eUsage: /wrsec alts <player>")); return; }
                List<String> alts = auth.getAltsForPlayer(args[1]);
                if (alts.isEmpty()) {
                    sender.sendMessage(plugin.color("&cNo registered account found for &f" + args[1]));
                } else {
                    sender.sendMessage(plugin.color("&eAccounts sharing IP with &f" + args[1] + "&e: &f" + String.join(", ", alts)));
                }
            }
            case "resetpass" -> {
                if (args.length < 3) { sender.sendMessage(plugin.color("&eUsage: /wrsec resetpass <player> <newPassword>")); return; }
                if (auth.adminResetPassword(args[1], args[2])) {
                    sender.sendMessage(plugin.color("&aReset password for &f" + args[1] + "&a!"));
                } else {
                    sender.sendMessage(plugin.color("&cAccount not found: &f" + args[1]));
                }
            }
            case "unregister" -> {
                if (args.length < 2) { sender.sendMessage(plugin.color("&eUsage: /wrsec unregister <player>")); return; }
                if (auth.adminUnregister(args[1])) {
                    sender.sendMessage(plugin.color("&aUnregistered account &f" + args[1] + "&a."));
                } else {
                    sender.sendMessage(plugin.color("&cAccount not found: &f" + args[1]));
                }
            }
            case "forcelogin" -> {
                if (args.length < 2) { sender.sendMessage(plugin.color("&eUsage: /wrsec forcelogin <player>")); return; }
                Player target = Bukkit.getPlayer(args[1]);
                if (auth.adminForceLogin(target)) {
                    sender.sendMessage(plugin.color("&aForce-logged in &f" + target.getName() + "&a."));
                } else {
                    sender.sendMessage(plugin.color("&cPlayer is not online or already authenticated."));
                }
            }
            case "reload" -> {
                plugin.reloadSecurity();
                sender.sendMessage(plugin.color("&aWindRiseSecurity config reloaded!"));
            }
            default -> sender.sendMessage(plugin.color("&eUsage: /wrsec <status | tps | clearitems | alerts | alts <player> | resetpass <player> <newpass> | unregister <player> | forcelogin <player> | reload>"));
        }
    }

    private String flag(String path) {
        return plugin.getConfig().getBoolean(path, true) ? "&aON" : "&cOFF";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!command.getName().equalsIgnoreCase("wrsec") || !sender.hasPermission("windrisesecurity.admin")) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            String pref = args[0].toLowerCase(Locale.ROOT);
            for (String s : List.of("status", "tps", "clearitems", "alerts", "alts", "resetpass", "unregister", "forcelogin", "reload")) {
                if (s.startsWith(pref)) out.add(s);
            }
        } else if (args.length == 2 && List.of("alts", "resetpass", "unregister", "forcelogin").contains(args[0].toLowerCase(Locale.ROOT))) {
            String pref = args[1].toLowerCase(Locale.ROOT);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pref)) out.add(p.getName());
            }
        }
        return out;
    }
}
