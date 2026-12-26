package me.windrise.builds;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;

public final class BuildsPlugin extends JavaPlugin {
    private PasteSession pasteSession;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        Path schematicsDir = getDataFolder().toPath().resolve("schematics");
        Path undoDir = getDataFolder().toPath().resolve("undo");
        try {
            Files.createDirectories(schematicsDir);
            Files.createDirectories(undoDir);
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Failed to create plugin data directories", e);
        }

        pasteSession = new PasteSession(this);
        BuildCommand cmdHandler = new BuildCommand(this, pasteSession, schematicsDir);

        PluginCommand cmd = getCommand("wrbuild");
        if (cmd != null) {
            cmd.setExecutor(cmdHandler);
            cmd.setTabCompleter(cmdHandler);
        } else {
            getLogger().warning("Command '/wrbuild' is missing from plugin.yml!");
        }

        getLogger().info("WindRiseBuilds v" + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        if (pasteSession != null) {
            pasteSession.shutdown();
        }
    }

    public Component color(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text);
    }
}
