package me.windrise.worldevents;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;

public final class VaultEcoBridge {
    private Object econ;
    private Method deposit;

    public VaultEcoBridge(WorldEventsPlugin plugin) {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) return;
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null) return;
            this.econ = rsp.getProvider();
            this.deposit = econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            plugin.getLogger().info("Hooked into Vault economy.");
        } catch (Throwable ignored) {
            this.econ = null;
        }
    }

    public boolean isAvailable() { return econ != null; }

    public void pay(OfflinePlayer p, double amount) {
        if (econ == null || amount <= 0) return;
        try {
            deposit.invoke(econ, p, amount);
        } catch (Throwable ignored) {
        }
    }
}
