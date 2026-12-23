package com.earth2me.essentials;

import com.earth2me.essentials.economy.EconomyLayer;
import com.earth2me.essentials.economy.EconomyLayers;
import com.earth2me.essentials.userstorage.ModernUserMap;
import com.earth2me.essentials.userstorage.UserdataBalanceReader;
import com.earth2me.essentials.utils.VersionUtil;
import net.ess3.api.IEssentials;
import net.essentialsx.api.v2.services.BalanceTop;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

public class BalanceTopImpl implements BalanceTop {
    private static final int PARALLEL_THRESHOLD = 200;
    private final IEssentials ess;
    private volatile LinkedHashMap<UUID, BalanceTop.Entry> topCache = new LinkedHashMap<>();
    private volatile BigDecimal balanceTopTotal = BigDecimal.ZERO;
    private volatile long cacheAge = 0;
    private volatile CompletableFuture<Void> cacheLock;

    public BalanceTopImpl(IEssentials ess) {
        this.ess = ess;
        ess.getServer().getServicesManager().register(BalanceTop.class, this, ess, ServicePriority.Normal);
    }

    private void calculateBalanceTopMap(final Map<UUID, ScannedBalance> online) {
        final List<Entry> entries = new ArrayList<>();
        BigDecimal newTotal = BigDecimal.ZERO;
        final boolean includeNpcs = ess.getSettings().isNpcsInBalanceRanking();
        final File userdataFolder = new File(ess.getDataFolder(), "userdata");
        final List<UUID> offline = new ArrayList<>();

        for (final UUID uuid : ess.getUsers().getAllUserUUIDs()) {
            if (!online.containsKey(uuid)) {
                offline.add(uuid);
            }
        }

        final List<ScannedBalance> scannedOffline = scanOffline(offline, userdataFolder);
        for (final ScannedBalance scanned : scannedOffline) {
            newTotal = accumulate(scanned, includeNpcs, entries, newTotal);
        }
        for (final ScannedBalance scanned : online.values()) {
            newTotal = accumulate(scanned, includeNpcs, entries, newTotal);
        }

        final LinkedHashMap<UUID, Entry> sortedMap = new LinkedHashMap<>();
        entries.sort((entry1, entry2) -> entry2.getBalance().compareTo(entry1.getBalance()));
        final int entryLimit = ess.getSettings().getBaltopEntryLimit();
        final int limit = entryLimit == -1 ? entries.size() : Math.min(entryLimit, entries.size());
        for (int i = 0; i < limit; i++) {
            final Entry entry = entries.get(i);
            sortedMap.put(entry.getUuid(), entry);
        }
        topCache = sortedMap;
        balanceTopTotal = newTotal;
        cacheAge = System.currentTimeMillis();
    }

    private BigDecimal accumulate(final ScannedBalance scanned, final boolean includeNpcs, final List<Entry> entries, final BigDecimal total) {
        if (scanned == null) {
            return total;
        }
        if (!includeNpcs && scanned.npc) {
            return total;
        }
        if (scanned.exempt) {
            return total;
        }
        entries.add(new BalanceTop.Entry(scanned.uuid, scanned.name, scanned.money));
        return total.add(scanned.money);
    }

    private List<ScannedBalance> scanOffline(final List<UUID> uuids, final File userdataFolder) {
        if (uuids.isEmpty()) {
            return Collections.emptyList();
        }
        if (uuids.size() < PARALLEL_THRESHOLD) {
            final List<ScannedBalance> scanned = new ArrayList<>(uuids.size());
            for (final UUID uuid : uuids) {
                final ScannedBalance balance = scanOfflineUser(uuid, userdataFolder);
                if (balance != null) {
                    scanned.add(balance);
                }
            }
            return scanned;
        }

        final int workers = Math.max(2, Math.min(16, Runtime.getRuntime().availableProcessors()));
        final ExecutorService pool = Executors.newFixedThreadPool(workers, new ThreadFactory() {
            private final AtomicInteger index = new AtomicInteger();

            @Override
            public Thread newThread(final Runnable runnable) {
                final Thread thread = new Thread(runnable, "Essentials-baltop-" + index.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }
        });
        try {
            final int chunkSize = Math.max(32, (uuids.size() + workers - 1) / workers);
            final List<Future<List<ScannedBalance>>> futures = new ArrayList<>();
            for (int start = 0; start < uuids.size(); start += chunkSize) {
                final int from = start;
                final int to = Math.min(uuids.size(), start + chunkSize);
                futures.add(pool.submit(() -> {
                    final List<ScannedBalance> scanned = new ArrayList<>(to - from);
                    for (int i = from; i < to; i++) {
                        final ScannedBalance balance = scanOfflineUser(uuids.get(i), userdataFolder);
                        if (balance != null) {
                            scanned.add(balance);
                        }
                    }
                    return scanned;
                }));
            }

            final List<ScannedBalance> scanned = new ArrayList<>(uuids.size());
            for (final Future<List<ScannedBalance>> future : futures) {
                scanned.addAll(future.get());
            }
            return scanned;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Balance top calculation was interrupted", e);
        } catch (final ExecutionException e) {
            throw new RuntimeException("Balance top calculation failed", e.getCause() == null ? e : e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    private ScannedBalance scanOfflineUser(final UUID uuid, final File userdataFolder) {
        final User cached = getCachedUser(uuid);
        if (cached != null) {
            return fromUser(cached, false);
        }

        final File userFile = new File(userdataFolder, uuid.toString() + ".yml");
        final UserdataBalanceReader.Snapshot snapshot;
        try {
            snapshot = UserdataBalanceReader.read(userFile);
        } catch (final IOException e) {
            if (ess.getSettings().isDebug()) {
                ess.getLogger().log(Level.WARNING, "Failed to read userdata for baltop: " + userFile.getName(), e);
            }
            return null;
        }
        if (snapshot == null) {
            return null;
        }

        final BigDecimal money = resolveMoney(uuid, snapshot.getMoney(), snapshot.isNpc(), null);
        final String name = snapshot.getLastAccountName() != null ? snapshot.getLastAccountName() : uuid.toString();
        return new ScannedBalance(uuid, name, money, snapshot.isNpc(), snapshot.isBaltopExempt());
    }

    private ScannedBalance fromUser(final User user, final boolean online) {
        final String name;
        if (user.getBase() instanceof OfflinePlayerStub) {
            name = user.getLastAccountName();
        } else if (user.isHidden() || (VersionUtil.FOLIA && !ess.isEntityThread(user.getBase()))) {
            name = user.getName();
        } else {
            name = user.getDisplayName();
        }
        final BigDecimal money = online ? user.getMoney() : resolveMoney(user.getUUID(), user.getMoney(), user.isNPC(), user.getBase());
        final boolean exempt = online ? user.isBaltopExempt() : user.isBaltopExcludeCache();
        return new ScannedBalance(user.getUUID(), name, money, user.isNPC(), exempt);
    }

    private BigDecimal resolveMoney(final UUID uuid, final BigDecimal storedMoney, final boolean npc, final OfflinePlayer existingBase) {
        if (ess.getSettings().isEcoDisabled()) {
            return BigDecimal.ZERO;
        }

        BigDecimal money = storedMoney;
        if (money == null) {
            money = npc ? BigDecimal.ZERO : ess.getSettings().getStartingBalance();
        }
        if (money.compareTo(ess.getSettings().getMaxMoney()) > 0) {
            money = ess.getSettings().getMaxMoney();
        }
        if (money.compareTo(ess.getSettings().getMinMoney()) < 0) {
            money = ess.getSettings().getMinMoney();
        }

        final EconomyLayer layer = EconomyLayers.getSelectedLayer();
        if (layer == null) {
            return money;
        }

        final OfflinePlayer base = existingBase != null ? existingBase : ess.getServer().getOfflinePlayer(uuid);
        if (layer.hasAccount(base)) {
            return layer.getBalance(base);
        }
        return money;
    }

    private User getCachedUser(final UUID uuid) {
        if (ess.getUsers() instanceof ModernUserMap) {
            return ((ModernUserMap) ess.getUsers()).getCachedUser(uuid);
        }
        if (ess.getUsers().isCached(uuid)) {
            return ess.getUsers().loadUncachedUser(uuid);
        }
        return null;
    }

    private Map<UUID, ScannedBalance> snapshotOnline() {
        final Map<UUID, ScannedBalance> online = new HashMap<>();
        for (final Player player : ess.getServer().getOnlinePlayers()) {
            final User user = ess.getUser(player);
            if (user == null) {
                continue;
            }
            online.put(player.getUniqueId(), fromUser(user, true));
        }
        return online;
    }

    private void completeCalculation(final CompletableFuture<Void> future) {
        try {
            final Map<UUID, ScannedBalance> online = snapshotOnline();
            ess.runTaskAsynchronously(() -> {
                try {
                    calculateBalanceTopMap(online);
                    future.complete(null);
                } catch (final Throwable throwable) {
                    future.completeExceptionally(throwable);
                    ess.getLogger().log(Level.WARNING, "Failed to calculate balance top", throwable);
                } finally {
                    clearLock(future);
                }
            });
        } catch (final Throwable throwable) {
            future.completeExceptionally(throwable);
            ess.getLogger().log(Level.WARNING, "Failed to snapshot online players for balance top", throwable);
            clearLock(future);
        }
    }

    private void clearLock(final CompletableFuture<Void> future) {
        synchronized (this) {
            if (cacheLock == future) {
                cacheLock = null;
            }
        }
    }

    @Override
    public CompletableFuture<Void> calculateBalanceTopMapAsync() {
        synchronized (this) {
            if (cacheLock != null) {
                return cacheLock;
            }
            cacheLock = new CompletableFuture<>();
        }
        final CompletableFuture<Void> future = cacheLock;
        ess.ensureGlobal(() -> completeCalculation(future));
        return future;
    }

    @Override
    public Map<UUID, Entry> getBalanceTopCache() {
        return Collections.unmodifiableMap(topCache);
    }

    @Override
    public long getCacheAge() {
        return cacheAge;
    }

    @Override
    public BigDecimal getBalanceTopTotal() {
        return balanceTopTotal;
    }

    public boolean isCacheLocked() {
        return cacheLock != null;
    }

    private static final class ScannedBalance {
        private final UUID uuid;
        private final String name;
        private final BigDecimal money;
        private final boolean npc;
        private final boolean exempt;

        private ScannedBalance(final UUID uuid, final String name, final BigDecimal money, final boolean npc, final boolean exempt) {
            this.uuid = uuid;
            this.name = name;
            this.money = money;
            this.npc = npc;
            this.exempt = exempt;
        }
    }
}
