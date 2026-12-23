package com.earth2me.essentials.economy.layers;

import net.milkbowl.vault2.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Loads the VaultUnlocked economy service only after the API class is present.
 * Kept separate from {@link VaultLayer} so servers with classic Vault never resolve vault2 classes.
 */
final class VaultUnlockedEconomyAccess {
    private static final String PLUGIN = "Essentials";

    private Economy economy;

    boolean load() {
        try {
            Class.forName("net.milkbowl.vault2.economy.Economy");
        } catch (final ClassNotFoundException ignored) {
            economy = null;
            return false;
        }
        economy = Bukkit.getServicesManager().load(Economy.class);
        return economy != null;
    }

    void clear() {
        economy = null;
    }

    boolean isEssentials() {
        final String name = economy.getName();
        return "Essentials Economy".equals(name) || "EssentialsX Economy".equals(name);
    }

    String backendName() {
        return economy.getName();
    }

    boolean hasAccount(final OfflinePlayer player) {
        return economy.hasAccount(player.getUniqueId());
    }

    boolean createPlayerAccount(final OfflinePlayer player) {
        final UUID uuid = player.getUniqueId();
        if (economy.hasAccount(uuid)) {
            return false;
        }
        final boolean realPlayer = uuid.version() == 4;
        return economy.createAccount(uuid, player.getName(), realPlayer);
    }

    BigDecimal getBalance(final OfflinePlayer player) {
        return economy.getBalance(PLUGIN, player.getUniqueId());
    }

    boolean deposit(final OfflinePlayer player, final BigDecimal amount) {
        return economy.deposit(PLUGIN, player.getUniqueId(), amount).transactionSuccess();
    }

    boolean withdraw(final OfflinePlayer player, final BigDecimal amount) {
        return economy.withdraw(PLUGIN, player.getUniqueId(), amount).transactionSuccess();
    }

    boolean set(final OfflinePlayer player, final BigDecimal amount) {
        return economy.set(PLUGIN, player.getUniqueId(), amount).transactionSuccess();
    }
}
