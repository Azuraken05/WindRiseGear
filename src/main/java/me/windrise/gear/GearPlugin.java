package me.windrise.gear;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.DecimalFormat;
import java.util.Map;

public final class GearPlugin extends JavaPlugin {
    private static final DecimalFormat MONEY_FORMAT = new DecimalFormat("#,##0.##");

    private DataStore dataStore;
    private ItemFactory itemFactory;
    private ArmorShop armorShop;
    private CentralMenu centralMenu;
    private RankingsManager rankingsManager;
    private WaveManager waveManager;
    private DailyRewardManager dailyRewardManager;
    private HubNpcManager hubNpcManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        dataStore = new DataStore(this);
        dataStore.load();

        itemFactory = new ItemFactory(this);
        armorShop = new ArmorShop(this, itemFactory);
        centralMenu = new CentralMenu(this, dataStore, itemFactory);
        rankingsManager = new RankingsManager(this, dataStore, itemFactory);
        waveManager = new WaveManager(this, dataStore, itemFactory);
        dailyRewardManager = new DailyRewardManager(this, dataStore, itemFactory);
        hubNpcManager = new HubNpcManager(this);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new GuiListener(this), this);
        pm.registerEvents(armorShop, this);
        pm.registerEvents(centralMenu, this);
        pm.registerEvents(rankingsManager, this);
        pm.registerEvents(waveManager, this);
        pm.registerEvents(dailyRewardManager, this);
        pm.registerEvents(hubNpcManager, this);

        registerCommand("wgear", armorShop, armorShop);
        registerCommand("central", centralMenu, centralMenu);
        registerCommand("menu", centralMenu, centralMenu);
        registerCommand("leaderboard", rankingsManager, rankingsManager);
        registerCommand("wave", waveManager, waveManager);
        registerCommand("daily", dailyRewardManager, dailyRewardManager);

        centralMenu.startZonePerksTask();
        rankingsManager.startRefreshTask();
        waveManager.startScheduler();

        getLogger().info("WindRiseGear v" + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        if (waveManager != null) waveManager.shutdown();
        if (rankingsManager != null) rankingsManager.shutdown();
        if (centralMenu != null) centralMenu.shutdown();
        if (dataStore != null) dataStore.saveSync();
    }

    private void registerCommand(String name, org.bukkit.command.CommandExecutor executor,
                                 org.bukkit.command.TabCompleter completer) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("Command '/" + name + "' is missing from plugin.yml!");
            return;
        }
        cmd.setExecutor(executor);
        cmd.setTabCompleter(completer);
    }

    public void reloadPluginConfig(CommandSender sender) {
        reloadConfig();
        rankingsManager.startRefreshTask();
        waveManager.onConfigReload();
        sender.sendMessage(color("&aWindRiseGear configuration reloaded!"));
    }

    public Economy getEconomy() {
        RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
        return provider == null ? null : provider.getProvider();
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    public Component guiComponent(String text) {
        return color(text).decoration(TextDecoration.ITALIC, false);
    }

    public String formatMoney(double amount) {
        return MONEY_FORMAT.format(amount);
    }

    public void giveOrDrop(Player player, ItemStack... stacks) {
        if (player == null || stacks == null || stacks.length == 0) return;
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(stacks);
        for (ItemStack left : leftovers.values()) {
            if (left != null && !left.getType().isAir()) {
                player.getWorld().dropItem(player.getLocation(), left);
            }
        }
    }

    public DataStore getDataStore() {
        return dataStore;
    }

    public ItemFactory getItemFactory() {
        return itemFactory;
    }

    public ArmorShop getArmorShop() {
        return armorShop;
    }

    public CentralMenu getCentralMenu() {
        return centralMenu;
    }

    public RankingsManager getRankingsManager() {
        return rankingsManager;
    }

    public WaveManager getWaveManager() {
        return waveManager;
    }

    public DailyRewardManager getDailyRewardManager() {
        return dailyRewardManager;
    }

    public HubNpcManager getHubNpcManager() {
        return hubNpcManager;
    }
}
