package me.windrise.bossevents;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class BossEventsPlugin extends JavaPlugin {
    private DataStore dataStore;
    private BossEventManager manager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        dataStore = new DataStore(this);
        dataStore.load();

        DiscordBridge discord = new DiscordBridge(this);
        BossSpawner spawner = new BossSpawner(this);
        manager = new BossEventManager(this, dataStore, discord, spawner);

        getServer().getPluginManager().registerEvents(manager, this);
        PluginCommand cmd = getCommand("bossevent");
        if (cmd != null) {
            cmd.setExecutor(manager);
            cmd.setTabCompleter(manager);
        } else {
            getLogger().warning("Command '/bossevent' is missing from plugin.yml!");
        }

        manager.startScheduler();
        getLogger().info("WindRiseBossEvents v" + getPluginMeta().getVersion() + " enabled. Detected "
                + spawner.getAvailablePool().size() + " boss(es) in pool.");
    }

    @Override
    public void onDisable() {
        if (manager != null) manager.shutdown();
        if (dataStore != null) dataStore.saveSync();
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }
}
