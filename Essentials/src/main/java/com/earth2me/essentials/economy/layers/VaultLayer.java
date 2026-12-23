package com.earth2me.essentials.economy.layers;

import com.earth2me.essentials.economy.EconomyLayer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.math.BigDecimal;

public class VaultLayer implements EconomyLayer {
    private Plugin plugin;
    private Economy adapter;
    private final VaultUnlockedEconomyAccess unlocked = new VaultUnlockedEconomyAccess();
    private boolean useUnlocked;

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        if (useUnlocked) {
            return unlocked.hasAccount(player);
        }
        return adapter.hasAccount(player);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        if (useUnlocked) {
            return unlocked.createPlayerAccount(player);
        }
        return adapter.createPlayerAccount(player);
    }

    @Override
    public BigDecimal getBalance(OfflinePlayer player) {
        if (useUnlocked) {
            return unlocked.getBalance(player);
        }
        return BigDecimal.valueOf(adapter.getBalance(player));
    }

    @Override
    public boolean deposit(OfflinePlayer player, BigDecimal amount) {
        if (useUnlocked) {
            return unlocked.deposit(player, amount);
        }
        return adapter.depositPlayer(player, amount.doubleValue()).transactionSuccess();
    }

    @Override
    public boolean withdraw(OfflinePlayer player, BigDecimal amount) {
        if (useUnlocked) {
            return unlocked.withdraw(player, amount);
        }
        return adapter.withdrawPlayer(player, amount.doubleValue()).transactionSuccess();
    }

    @Override
    public boolean set(OfflinePlayer player, BigDecimal amount) {
        if (useUnlocked) {
            return unlocked.set(player, amount);
        }
        return EconomyLayer.super.set(player, amount);
    }

    @Override
    public String getName() {
        return useUnlocked ? "VaultUnlocked Compatibility Layer" : "Vault Compatibility Layer";
    }

    @Override
    public String getBackendName() {
        if (useUnlocked) {
            return unlocked.backendName();
        }
        return adapter.getName();
    }

    @Override
    public void enable(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onServerLoad() {
        adapter = null;
        useUnlocked = unlocked.load();
        if (useUnlocked) {
            return !unlocked.isEssentials();
        }
        unlocked.clear();
        this.adapter = Bukkit.getServicesManager().load(Economy.class);
        return adapter != null && !adapter.getName().equals("Essentials Economy") && !adapter.getName().equals("EssentialsX Economy");
    }

    @Override
    public void disable() {
        this.plugin = null;
        this.adapter = null;
        this.useUnlocked = false;
        this.unlocked.clear();
    }

    @Override
    public String getPluginName() {
        return "Vault";
    }

    @Override
    public String getPluginVersion() {
        return plugin == null ? null : plugin.getDescription().getVersion();
    }
}
