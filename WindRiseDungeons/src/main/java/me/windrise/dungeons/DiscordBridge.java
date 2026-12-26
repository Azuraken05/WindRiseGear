package me.windrise.dungeons;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.logging.Level;

public final class DiscordBridge {
    private final DungeonsPlugin plugin;
    private boolean hookReady = false;
    private Method srvGetPlugin;
    private Method srvGetChannelByName;
    private Method srvGetMainChannel;
    private Method utilGetChannelById;
    private Method utilQueueMessage;

    public DiscordBridge(DungeonsPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean ensureHooked() {
        if (!plugin.getConfig().getBoolean("discord.enabled", true)) return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("DiscordSRV")) {
            hookReady = false;
            return false;
        }
        if (hookReady) return true;
        try {
            Class<?> srvClass = Class.forName("github.scarsz.discordsrv.DiscordSRV");
            Class<?> utilClass = Class.forName("github.scarsz.discordsrv.util.DiscordUtil");
            Class<?> textChannelClass = Class.forName("github.scarsz.discordsrv.dependencies.jda.api.entities.TextChannel");
            srvGetPlugin = srvClass.getMethod("getPlugin");
            srvGetChannelByName = srvClass.getMethod("getDestinationTextChannelForGameChannelName", String.class);
            srvGetMainChannel = srvClass.getMethod("getMainTextChannel");
            utilGetChannelById = utilClass.getMethod("getTextChannelById", String.class);
            utilQueueMessage = utilClass.getMethod("queueMessage", textChannelClass, String.class);
            hookReady = true;
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "DiscordSRV hook failed", t);
            hookReady = false;
            return false;
        }
    }

    public void sendMessage(String message) {
        if (message == null || message.isBlank()) return;
        if (!ensureHooked()) return;
        try {
            Object srv = srvGetPlugin.invoke(null);
            if (srv == null) return;
            Object channel = null;
            String id = plugin.getConfig().getString("discord.channel-id", "").trim();
            if (!id.isEmpty()) channel = utilGetChannelById.invoke(null, id);
            if (channel == null) {
                String name = plugin.getConfig().getString("discord.channel-name", "global").trim();
                if (!name.isEmpty()) channel = srvGetChannelByName.invoke(srv, name);
            }
            if (channel == null) channel = srvGetMainChannel.invoke(srv);
            if (channel == null) return;
            utilQueueMessage.invoke(null, channel, message);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Failed to send DiscordSRV message", t);
        }
    }
}
