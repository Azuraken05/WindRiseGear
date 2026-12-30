package me.windrise.pets;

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

public final class WindRisePetsPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private PetRegistry registry;
    private PetDataStore dataStore;
    private VaultBridge vault;
    private DiscordBridge discord;
    private PetFollowerEngine followers;
    private AzuraraTraderManager trader;
    private PetGachaGui gui;
    private PetTradeManager trades;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.registry = new PetRegistry();
        this.dataStore = new PetDataStore(this);
        this.vault = new VaultBridge(this);
        this.discord = new DiscordBridge(this);
        this.followers = new PetFollowerEngine(this);
        this.trader = new AzuraraTraderManager(this);
        this.gui = new PetGachaGui(this);
        this.trades = new PetTradeManager(this);

        var pm = Bukkit.getPluginManager();
        pm.registerEvents(followers, this);
        pm.registerEvents(trader, this);
        pm.registerEvents(gui, this);
        pm.registerEvents(trades, this);

        var cmd = getCommand("pets");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }

        followers.startTasks();
        trader.startGuardTask();
        Bukkit.getScheduler().runTaskLater(this, () -> trader.spawnOrRespawn(), 60L);

        getLogger().info("WindRisePets 1.2.0 enabled! " + registry.all().size() + " custom pets, Pet Trading, DiscordSRV & Azurara ready.");
    }

    @Override
    public void onDisable() {
        if (dataStore != null) dataStore.save();
        if (followers != null) followers.cleanupAll();
    }

    public Component color(String raw) {
        return raw == null ? Component.empty() : LegacyComponentSerializer.legacyAmpersand().deserialize(raw);
    }

    public PetRegistry registry() { return registry; }
    public PetDataStore data() { return dataStore; }
    public VaultBridge vault() { return vault; }
    public DiscordBridge discord() { return discord; }
    public PetFollowerEngine followers() { return followers; }
    public AzuraraTraderManager trader() { return trader; }
    public PetGachaGui gui() { return gui; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) gui.openCollection(p);
            else sender.sendMessage("Usage: /pets <settrader|spawnazurara|give|setpity|reload>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "trade" -> {
                if (!(sender instanceof Player p) || args.length < 2) {
                    sender.sendMessage("§eUsage: /pets trade <player>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    return true;
                }
                trades.sendRequest(p, target);
            }
            case "accept" -> {
                if (sender instanceof Player p) trades.acceptRequest(p);
            }
            case "decline" -> {
                if (sender instanceof Player p) trades.declineRequest(p);
            }
            case "settrader" -> {
                if (!sender.hasPermission("windrisepets.admin") || !(sender instanceof Player p)) {
                    sender.sendMessage("§cAdmin player only.");
                    return true;
                }
                trader.setTraderLocation(p.getLocation());
                sender.sendMessage("§aMoved §dAzurara §ato your exact location in Central!");
            }
            case "spawnazurara" -> {
                if (!sender.hasPermission("windrisepets.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                trader.spawnOrRespawn();
                sender.sendMessage("§aRespawned §dAzurara§a!");
            }
            case "give" -> {
                if (!sender.hasPermission("windrisepets.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                if (args.length < 3) {
                    sender.sendMessage("§eUsage: /pets give <player> <petId>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    return true;
                }
                PetDefinition def = registry.get(args[2]);
                if (def == null) {
                    sender.sendMessage("§cUnknown pet id: " + args[2]);
                    return true;
                }
                dataStore.grantPet(target.getUniqueId(), def.id());
                sender.sendMessage("§aGave " + def.rarity().color + def.displayName() + " §ato §e" + target.getName() + "§a!");
                target.sendMessage("§aYou received companion pet " + def.rarity().color + def.displayName() + "§a! Use §e/pets§a to summon.");
            }
            case "setpity" -> {
                if (!sender.hasPermission("windrisepets.admin") || args.length < 3) {
                    sender.sendMessage("§eUsage: /pets setpity <player> <amount>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage("§cPlayer not found.");
                    return true;
                }
                try {
                    dataStore.setPity(target.getUniqueId(), Integer.parseInt(args[2]));
                    sender.sendMessage("§aSet §e" + target.getName() + "§a's pet pity to §d" + args[2] + "§a.");
                } catch (NumberFormatException ignored) {
                    sender.sendMessage("§cInvalid number.");
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("windrisepets.admin")) {
                    sender.sendMessage("§cNo permission.");
                    return true;
                }
                reloadConfig();
                dataStore.reload();
                sender.sendMessage("§aWindRisePets reloaded!");
            }
            default -> {
                if (sender instanceof Player p) gui.openCollection(p);
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(List.of("trade", "accept", "decline"));
            if (sender.hasPermission("windrisepets.admin")) {
                out.addAll(List.of("settrader", "spawnazurara", "give", "setpity", "reload"));
            }
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("trade") || args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("setpity"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            for (PetDefinition d : registry.all()) out.add(d.id());
        }
        String pref = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(pref));
        return out;
    }
}
