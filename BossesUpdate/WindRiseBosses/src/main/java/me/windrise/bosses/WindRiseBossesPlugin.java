package me.windrise.bosses;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public final class WindRiseBossesPlugin extends JavaPlugin {
    private CustomItems customItems;
    private BossManager bossManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        customItems = new CustomItems(this);
        bossManager = new BossManager(this, customItems);

        getServer().getPluginManager().registerEvents(customItems, this);
        getServer().getPluginManager().registerEvents(bossManager, this);

        PluginCommand cmd = getCommand("wrboss");
        if (cmd != null) {
            BossCommand executor = new BossCommand(this, bossManager, customItems);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        } else {
            getLogger().warning("Command '/wrboss' is missing from plugin.yml!");
        }

        bossManager.startTickTask();
        getLogger().info("WindRiseBosses v" + getPluginMeta().getVersion() + " enabled (El Silbón & Krampus ready).");
    }

    @Override
    public void onDisable() {
        if (bossManager != null) {
            bossManager.shutdown();
        }
        if (customItems != null) {
            customItems.shutdown();
        }
    }

    public CustomItems getCustomItems() {
        return customItems;
    }

    public BossManager getBossManager() {
        return bossManager;
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }

    public Component itemText(String text) {
        return color(text).decoration(TextDecoration.ITALIC, false);
    }

    public void giveOrDrop(Player player, ItemStack item) {
        if (player == null || item == null || item.getType().isAir()) return;
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        for (ItemStack extra : left.values()) {
            if (extra != null && !extra.getType().isAir()) {
                player.getWorld().dropItem(player.getLocation(), extra);
            }
        }
    }
}
