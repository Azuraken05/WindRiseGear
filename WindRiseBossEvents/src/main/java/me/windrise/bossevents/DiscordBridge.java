package me.windrise.bossevents;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.logging.Level;

public final class DiscordBridge {
    private final BossEventsPlugin plugin;

    private boolean hookReady = false;
    private boolean warnedMissingChannel = false;

    private Method srvGetPlugin;
    private Method srvGetChannelByName;
    private Method srvGetMainChannel;
    private Method utilGetChannelById;
    private Method utilQueueMessage;

    public DiscordBridge(BossEventsPlugin plugin) {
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
            plugin.getLogger().log(Level.WARNING, "DiscordSRV detected, but reflection hook failed", t);
            hookReady = false;
            return false;
        }
    }

    public void sendMessage(String message, boolean includeRolePing) {
        if (message == null || message.isBlank()) return;
        if (!ensureHooked()) return;

        try {
            Object srv = srvGetPlugin.invoke(null);
            if (srv == null) return;

            Object channel = null;
            String channelId = plugin.getConfig().getString("discord.channel-id", "").trim();
            if (!channelId.isEmpty()) {
                channel = utilGetChannelById.invoke(null, channelId);
            }
            if (channel == null) {
                String channelName = plugin.getConfig().getString("discord.channel-name", "global").trim();
                if (!channelName.isEmpty()) {
                    channel = srvGetChannelByName.invoke(srv, channelName);
                }
            }
            if (channel == null) {
                channel = srvGetMainChannel.invoke(srv);
            }
            if (channel == null) {
                if (!warnedMissingChannel) {
                    warnedMissingChannel = true;
                    plugin.getLogger().warning("DiscordSRV channel not ready yet; skipping boss announcement.");
                }
                return;
            }
            warnedMissingChannel = false;

            String finalMsg = message;
            if (includeRolePing) {
                String ping = plugin.getConfig().getString("discord.role-ping", "").trim();
                if (!ping.isEmpty()) {
                    finalMsg = ping + "\n" + message;
                }
            }
            utilQueueMessage.invoke(null, channel, finalMsg);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Failed to send DiscordSRV message", t);
        }
    }
}
