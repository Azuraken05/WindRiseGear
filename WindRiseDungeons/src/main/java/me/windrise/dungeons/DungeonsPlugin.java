package me.windrise.dungeons;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.DecimalFormat;
import java.util.Map;

public final class DungeonsPlugin extends JavaPlugin {
    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.##");

    private DataStore dataStore;
    private DungeonLootTable lootTable;
    private DungeonManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        dataStore = new DataStore(this);
        dataStore.load();

        DiscordBridge discord = new DiscordBridge(this);
        ChamberGenerator generator = new ChamberGenerator(this);
        SchematicArenaManager schematicManager = new SchematicArenaManager(this, generator);
        schematicManager.init();
        DungeonBossController bossController = new DungeonBossController(this);
        lootTable = new DungeonLootTable(this);
        manager = new DungeonManager(this, dataStore, discord, generator, schematicManager, bossController, lootTable);

        getServer().getPluginManager().registerEvents(manager, this);
        getServer().getPluginManager().registerEvents(lootTable, this);
        PluginCommand cmd = getCommand("dungeon");
        if (cmd != null) {
            cmd.setExecutor(manager);
            cmd.setTabCompleter(manager);
        } else {
            getLogger().warning("Command '/dungeon' is missing from plugin.yml!");
        }

        lootTable.startArmorPassivesTask();
        manager.initWorldAndTasks();
        getLogger().info("WindRiseDungeons v" + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        if (manager != null) manager.shutdown();
        if (lootTable != null) lootTable.shutdown();
        if (dataStore != null) dataStore.saveSync();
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
        return MONEY_FMT.format(amount);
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
}
