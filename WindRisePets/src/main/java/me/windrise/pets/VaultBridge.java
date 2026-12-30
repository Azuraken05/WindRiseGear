package me.windrise.pets;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;

public final class VaultBridge {
    private Object econ;
    private Method getBalance;
    private Method hasAmount;
    private Method withdraw;
    private Method deposit;

    public VaultBridge(WindRisePetsPlugin plugin) {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) return;
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null) return;
            this.econ = rsp.getProvider();
            this.getBalance = econClass.getMethod("getBalance", OfflinePlayer.class);
            this.hasAmount = econClass.getMethod("has", OfflinePlayer.class, double.class);
            this.withdraw = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
            this.deposit = econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            plugin.getLogger().info("Hooked into Vault economy.");
        } catch (Throwable t) {
            plugin.getLogger().warning("Vault economy unavailable — Azurara gacha requires Vault!");
            this.econ = null;
        }
    }

    public boolean isAvailable() {
        return econ != null;
    }

    public double balance(OfflinePlayer p) {
        if (econ == null) return 0.0;
        try {
            return ((Number) getBalance.invoke(econ, p)).doubleValue();
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    public boolean has(OfflinePlayer p, double amount) {
        if (econ == null) return false;
        try {
            return (boolean) hasAmount.invoke(econ, p, amount);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean withdraw(OfflinePlayer p, double amount) {
        if (econ == null) return false;
        try {
            Object resp = withdraw.invoke(econ, p, amount);
            Method ok = resp.getClass().getMethod("transactionSuccess");
            return (boolean) ok.invoke(resp);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void deposit(OfflinePlayer p, double amount) {
        if (econ == null || amount <= 0) return;
        try {
            deposit.invoke(econ, p, amount);
        } catch (Throwable ignored) {
        }
    }
}
