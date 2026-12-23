package com.earth2me.essentials.economy.vault;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.OfflinePlayerStub;
import com.earth2me.essentials.User;
import com.earth2me.essentials.api.NoLoanPermittedException;
import com.earth2me.essentials.api.UserDoesNotExistException;
import com.earth2me.essentials.config.EssentialsUserConfiguration;
import com.earth2me.essentials.utils.NumberUtil;
import net.ess3.api.MaxMoneyException;
import net.milkbowl.vault2.economy.Economy;
import net.milkbowl.vault2.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.io.File;
import java.math.BigDecimal;
import java.text.MessageFormat;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

/**
 * VaultUnlocked economy provider. Balances stay {@link BigDecimal}; accounts are UUID based.
 */
public class VaultUnlockedEconomyProvider implements Economy {
    private static final String WARN_NPC_RECREATE_1 = "Account creation was requested for NPC user {0}, but an account file with UUID {1} already exists.";
    private static final String WARN_NPC_RECREATE_2 = "Essentials will create a new account as requested by the other plugin, but this is almost certainly a bug and should be reported.";

    private final Essentials ess;

    public VaultUnlockedEconomyProvider(final Essentials essentials) {
        this.ess = essentials;
    }

    @Override
    public boolean isEnabled() {
        return ess.isEnabled();
    }

    @Override
    public String getName() {
        return "EssentialsX Economy";
    }

    @Override
    public boolean hasSharedAccountSupport() {
        return false;
    }

    @Override
    public boolean hasMultiCurrencySupport() {
        return false;
    }

    @Override
    public int fractionalDigits(final String pluginName) {
        return -1;
    }

    @Override
    public String format(final BigDecimal amount) {
        return ess.getAdventureFacet().miniToLegacy(NumberUtil.displayCurrency(amount, ess));
    }

    @Override
    public String format(final String pluginName, final BigDecimal amount) {
        return format(amount);
    }

    @Override
    public String format(final BigDecimal amount, final String currency) {
        return format(amount);
    }

    @Override
    public String format(final String pluginName, final BigDecimal amount, final String currency) {
        return format(amount);
    }

    @Override
    public boolean hasCurrency(final String currency) {
        return currency != null && currency.equalsIgnoreCase(currencyName());
    }

    @Override
    public String getDefaultCurrency(final String pluginName) {
        return currencyName();
    }

    @Override
    public String defaultCurrencyNamePlural(final String pluginName) {
        return currencyName();
    }

    @Override
    public String defaultCurrencyNameSingular(final String pluginName) {
        return currencyName();
    }

    @Override
    public Collection<String> currencies() {
        return Collections.singleton(currencyName());
    }

    @Override
    public boolean createAccount(final UUID accountID, final String name) {
        return createAccount(accountID, name, true);
    }

    @Override
    public boolean createAccount(final UUID accountID, final String name, final boolean player) {
        if (accountID == null || com.earth2me.essentials.api.Economy.playerExists(accountID)) {
            return false;
        }
        if (!player || accountID.version() == 2 || accountID.version() == 3) {
            return createNpcAccount(accountID, name);
        }
        final OfflinePlayer offline = ess.getServer().getOfflinePlayer(accountID);
        final Player userPlayer;
        if (offline instanceof Player) {
            userPlayer = (Player) offline;
        } else {
            final OfflinePlayerStub stub = new OfflinePlayerStub(accountID, ess.getServer());
            stub.setName(name != null ? name : offline.getName());
            userPlayer = stub;
        }
        ess.getUsers().getUser(userPlayer);
        return true;
    }

    @Override
    public boolean createAccount(final UUID accountID, final String name, final String worldName) {
        return createAccount(accountID, name);
    }

    @Override
    public boolean createAccount(final UUID accountID, final String name, final String worldName, final boolean player) {
        return createAccount(accountID, name, player);
    }

    @Override
    public Map<UUID, String> getUUIDNameMap() {
        final Map<UUID, String> names = new HashMap<>();
        for (final UUID uuid : ess.getUsers().getAllUserUUIDs()) {
            final User user = ess.getUsers().loadUncachedUser(uuid);
            if (user != null && user.getName() != null) {
                names.put(uuid, user.getName());
            }
        }
        return names;
    }

    @Override
    public Optional<String> getAccountName(final UUID accountID) {
        final User user = ess.getUser(accountID);
        if (user == null || user.getName() == null) {
            return Optional.empty();
        }
        return Optional.of(user.getName());
    }

    @Override
    public boolean hasAccount(final UUID accountID) {
        return com.earth2me.essentials.api.Economy.playerExists(accountID);
    }

    @Override
    public boolean hasAccount(final UUID accountID, final String worldName) {
        return hasAccount(accountID);
    }

    @Override
    public boolean renameAccount(final UUID accountID, final String name) {
        return false;
    }

    @Override
    public boolean renameAccount(final String pluginName, final UUID accountID, final String name) {
        return false;
    }

    @Override
    public boolean deleteAccount(final String pluginName, final UUID accountID) {
        return false;
    }

    @Override
    public boolean accountSupportsCurrency(final String pluginName, final UUID accountID, final String currency) {
        return hasAccount(accountID) && hasCurrency(currency);
    }

    @Override
    public boolean accountSupportsCurrency(final String pluginName, final UUID accountID, final String currency, final String world) {
        return accountSupportsCurrency(pluginName, accountID, currency);
    }

    @Override
    public BigDecimal getBalance(final String pluginName, final UUID accountID) {
        try {
            return com.earth2me.essentials.api.Economy.getMoneyExact(accountID);
        } catch (final UserDoesNotExistException e) {
            createAccount(accountID, null, true);
            return ess.getSettings().getStartingBalance();
        }
    }

    @Override
    public BigDecimal getBalance(final String pluginName, final UUID accountID, final String world) {
        return getBalance(pluginName, accountID);
    }

    @Override
    public BigDecimal getBalance(final String pluginName, final UUID accountID, final String world, final String currency) {
        return getBalance(pluginName, accountID);
    }

    @Override
    public boolean has(final String pluginName, final UUID accountID, final BigDecimal amount) {
        try {
            return com.earth2me.essentials.api.Economy.hasEnough(accountID, amount);
        } catch (final UserDoesNotExistException e) {
            return false;
        }
    }

    @Override
    public boolean has(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return has(pluginName, accountID, amount);
    }

    @Override
    public boolean has(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return has(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse set(final String pluginName, final UUID accountID, final BigDecimal amount) {
        if (amount == null) {
            return failure(accountID, "Amount cannot be null.");
        }
        try {
            final BigDecimal before = balanceOrZero(accountID);
            com.earth2me.essentials.api.Economy.setMoney(accountID, amount);
            return success(amount.subtract(before).abs(), accountID);
        } catch (final UserDoesNotExistException e) {
            return missing();
        } catch (final NoLoanPermittedException e) {
            return failure(accountID, "Loan was not permitted!");
        } catch (final MaxMoneyException e) {
            return failure(accountID, "User goes over maximum money limit!");
        }
    }

    @Override
    public EconomyResponse set(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return set(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse set(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return set(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse canWithdraw(final String pluginName, final UUID accountID, final BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return failure(accountID, "Cannot withdraw negative funds!");
        }
        if (!has(pluginName, accountID, amount) && ess.getSettings().getMinMoney().signum() >= 0) {
            return failure(accountID, "Insufficient funds.");
        }
        return success(amount, accountID);
    }

    @Override
    public EconomyResponse canWithdraw(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return canWithdraw(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse canWithdraw(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return canWithdraw(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse withdraw(final String pluginName, final UUID accountID, final BigDecimal amount) {
        if (accountID == null) {
            return missing();
        }
        if (amount == null || amount.signum() < 0) {
            return failure(accountID, "Cannot withdraw negative funds!");
        }
        try {
            com.earth2me.essentials.api.Economy.subtract(accountID, amount);
            return success(amount, accountID);
        } catch (final UserDoesNotExistException e) {
            return missing();
        } catch (final NoLoanPermittedException e) {
            return failure(accountID, "Loan was not permitted!");
        } catch (final MaxMoneyException e) {
            return failure(accountID, "User goes over maximum money limit!");
        }
    }

    @Override
    public EconomyResponse withdraw(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return withdraw(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse withdraw(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return withdraw(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse canDeposit(final String pluginName, final UUID accountID, final BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return failure(accountID, "Cannot deposit negative funds");
        }
        final BigDecimal balance = balanceOrZero(accountID);
        if (balance.add(amount).compareTo(ess.getSettings().getMaxMoney()) > 0) {
            return failure(accountID, "User goes over maximum money limit!");
        }
        return success(amount, accountID);
    }

    @Override
    public EconomyResponse canDeposit(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return canDeposit(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse canDeposit(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return canDeposit(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse deposit(final String pluginName, final UUID accountID, final BigDecimal amount) {
        if (accountID == null) {
            return missing();
        }
        if (amount == null || amount.signum() < 0) {
            return failure(accountID, "Cannot deposit negative funds");
        }
        try {
            com.earth2me.essentials.api.Economy.add(accountID, amount);
            return success(amount, accountID);
        } catch (final UserDoesNotExistException e) {
            return missing();
        } catch (final NoLoanPermittedException e) {
            return failure(accountID, "Loan was not permitted!");
        } catch (final MaxMoneyException e) {
            return failure(accountID, "User goes over maximum money limit!");
        }
    }

    @Override
    public EconomyResponse deposit(final String pluginName, final UUID accountID, final String worldName, final BigDecimal amount) {
        return deposit(pluginName, accountID, amount);
    }

    @Override
    public EconomyResponse deposit(final String pluginName, final UUID accountID, final String worldName, final String currency, final BigDecimal amount) {
        return deposit(pluginName, accountID, amount);
    }

    @Override
    public boolean createSharedAccount(final String pluginName, final UUID accountID, final String name, final UUID owner) {
        return false;
    }

    @Override
    public boolean isAccountOwner(final String pluginName, final UUID accountID, final UUID uuid) {
        return false;
    }

    @Override
    public boolean setOwner(final String pluginName, final UUID accountID, final UUID uuid) {
        return false;
    }

    @Override
    public boolean isAccountMember(final String pluginName, final UUID accountID, final UUID uuid) {
        return false;
    }

    @Override
    public boolean addAccountMember(final String pluginName, final UUID accountID, final UUID uuid) {
        return false;
    }

    @Override
    public boolean addAccountMember(final String pluginName, final UUID accountID, final UUID uuid, final net.milkbowl.vault2.economy.AccountPermission... initialPermissions) {
        return false;
    }

    @Override
    public boolean removeAccountMember(final String pluginName, final UUID accountID, final UUID uuid) {
        return false;
    }

    @Override
    public boolean hasAccountPermission(final String pluginName, final UUID accountID, final UUID uuid, final net.milkbowl.vault2.economy.AccountPermission permission) {
        return false;
    }

    @Override
    public boolean updateAccountPermission(final String pluginName, final UUID accountID, final UUID uuid, final net.milkbowl.vault2.economy.AccountPermission permission, final boolean value) {
        return false;
    }

    private boolean createNpcAccount(final UUID uuid, final String name) {
        final File folder = new File(ess.getDataFolder(), "userdata");
        if (!folder.exists() && !folder.mkdirs()) {
            throw new RuntimeException("Error while creating userdata directory!");
        }
        final File npcFile = new File(folder, uuid + ".yml");
        if (npcFile.exists()) {
            ess.getLogger().log(Level.SEVERE, MessageFormat.format(WARN_NPC_RECREATE_1, name, uuid.toString()), new RuntimeException());
            ess.getLogger().log(Level.SEVERE, WARN_NPC_RECREATE_2);
        }
        final EssentialsUserConfiguration npcConfig = new EssentialsUserConfiguration(name, uuid, npcFile);
        npcConfig.load();
        npcConfig.setProperty("npc", true);
        npcConfig.setProperty("last-account-name", name);
        npcConfig.setProperty("money", ess.getSettings().getStartingBalance());
        npcConfig.blockingSave();
        ess.getUsers().addCachedNpcName(uuid, name);
        ess.getUsers().getUser(uuid);
        return true;
    }

    private String currencyName() {
        return ess.getSettings().getCurrencySymbol();
    }

    private BigDecimal balanceOrZero(final UUID accountID) {
        try {
            return com.earth2me.essentials.api.Economy.getMoneyExact(accountID);
        } catch (final UserDoesNotExistException e) {
            return BigDecimal.ZERO;
        }
    }

    private EconomyResponse success(final BigDecimal amount, final UUID accountID) {
        return new EconomyResponse(amount, balanceOrZero(accountID), EconomyResponse.ResponseType.SUCCESS, "");
    }

    private EconomyResponse failure(final UUID accountID, final String message) {
        return new EconomyResponse(BigDecimal.ZERO, balanceOrZero(accountID), EconomyResponse.ResponseType.FAILURE, message);
    }

    private EconomyResponse missing() {
        return new EconomyResponse(BigDecimal.ZERO, BigDecimal.ZERO, EconomyResponse.ResponseType.FAILURE, "User does not exist!");
    }
}
