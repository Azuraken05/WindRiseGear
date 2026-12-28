package me.windrise.security;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class WindRiseSecurityPlugin extends JavaPlugin {
    private static final Pattern AUTH_LOG_PATTERN = Pattern.compile(
            "(?i)issued server command:\\s*/(login|l|register|reg|changepassword|changepw|cpw)(\\s|$)"
    );

    private AuthManager auth;
    private AntiLagManager antiLag;
    private ExploitGuard exploit;
    private final Set<UUID> mutedAlerts = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        installLogFilter();

        this.auth = new AuthManager(this);
        this.antiLag = new AntiLagManager(this);
        this.exploit = new ExploitGuard(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(auth, this);
        pm.registerEvents(antiLag, this);
        pm.registerEvents(exploit, this);

        antiLag.startTasks();

        SecurityCommand cmd = new SecurityCommand(this, auth, antiLag);
        for (String name : List.of("register", "login", "changepassword", "logout", "lag", "wrsec")) {
            var pc = getCommand(name);
            if (pc != null) {
                pc.setExecutor(cmd);
                pc.setTabCompleter(cmd);
            }
        }

        getLogger().info("WindRiseSecurity v" + getPluginMeta().getVersion()
                + " enabled! (Auth: " + (getConfig().getBoolean("auth.enabled", true) ? "ON" : "OFF")
                + " | Anti-Lag: " + (getConfig().getBoolean("lag.enabled", true) ? "ON" : "OFF")
                + " | Exploit Guard: " + (getConfig().getBoolean("exploit.enabled", true) ? "ON" : "OFF") + ")");
    }

    @Override
    public void onDisable() {
        if (antiLag != null) antiLag.stopTasks();
        if (auth != null) auth.cleanupAllOnDisable();
    }

    public Component color(String s) {
        if (s == null || s.isEmpty()) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s);
    }

    public void alertOps(String message) {
        Component comp = color(message);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("windrisesecurity.admin") && !mutedAlerts.contains(p.getUniqueId())) {
                p.sendMessage(comp);
            }
        }
        getLogger().info(LegacyComponentSerializer.legacyAmpersand().serialize(comp).replaceAll("§[0-9a-fk-or]", ""));
    }

    public boolean toggleAlerts(UUID uuid) {
        if (mutedAlerts.remove(uuid)) {
            return true; // now ON
        }
        mutedAlerts.add(uuid);
        return false; // now OFF
    }

    public void reloadSecurity() {
        reloadConfig();
        antiLag.startTasks();
    }

    private void installLogFilter() {
        try {
            Class<?> logMgr = Class.forName("org.apache.logging.log4j.LogManager");
            Object rootLogger = logMgr.getMethod("getRootLogger").invoke(null);
            Class<?> filterClass = Class.forName("org.apache.logging.log4j.core.Filter");
            Class<?> resultClass = Class.forName("org.apache.logging.log4j.core.Filter$Result");
            Object deny = Enum.valueOf(resultClass.asSubclass(Enum.class), "DENY");
            Object neutral = Enum.valueOf(resultClass.asSubclass(Enum.class), "NEUTRAL");

            Object proxy = Proxy.newProxyInstance(
                    filterClass.getClassLoader(),
                    new Class<?>[]{filterClass},
                    (p, method, args) -> {
                        String mn = method.getName();
                        if ("getOnMatch".equals(mn) || "getOnMismatch".equals(mn)) return neutral;
                        if ("isStarted".equals(mn)) return true;
                        if ("isStopped".equals(mn)) return false;
                        if ("getState".equals(mn)) {
                            Class<?> lifeState = Class.forName("org.apache.logging.log4j.core.LifeCycle$State");
                            return Enum.valueOf(lifeState.asSubclass(Enum.class), "STARTED");
                        }
                        if ("filter".equals(mn) && args != null) {
                            for (Object arg : args) {
                                if (arg == null) continue;
                                String text = null;
                                if (arg instanceof String s) {
                                    text = s;
                                } else if (arg.getClass().getName().endsWith("LogEvent")) {
                                    Object msg = arg.getClass().getMethod("getMessage").invoke(arg);
                                    if (msg != null) text = String.valueOf(msg.getClass().getMethod("getFormattedMessage").invoke(msg));
                                } else if (arg.getClass().getName().contains("Message")) {
                                    text = String.valueOf(arg.getClass().getMethod("getFormattedMessage").invoke(arg));
                                }
                                if (text != null && AUTH_LOG_PATTERN.matcher(text).find()) {
                                    return deny;
                                }
                            }
                            return neutral;
                        }
                        if (method.getReturnType() == boolean.class) return false;
                        if (method.getReturnType() == int.class) return 0;
                        return null;
                    }
            );

            Method addFilter = rootLogger.getClass().getMethod("addFilter", filterClass);
            addFilter.invoke(rootLogger, proxy);
        } catch (Throwable ignored) {
            // Optional hardening; safe to continue without Log4j2 reflection
        }
    }
}
