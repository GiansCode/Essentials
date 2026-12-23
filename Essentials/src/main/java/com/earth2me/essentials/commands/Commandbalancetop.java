package com.earth2me.essentials.commands;

import com.earth2me.essentials.CommandSource;
import com.earth2me.essentials.textreader.SimpleTextInput;
import com.earth2me.essentials.textreader.TextPager;
import com.earth2me.essentials.adventure.AdventureUtil;
import com.earth2me.essentials.utils.EnumUtil;
import com.earth2me.essentials.utils.NumberUtil;
import com.earth2me.essentials.utils.VersionUtil;
import com.google.common.collect.Lists;
import net.essentialsx.api.v2.services.BalanceTop;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.Statistic;
import org.bukkit.command.BlockCommandSender;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import static com.earth2me.essentials.I18n.tlLiteral;

public class Commandbalancetop extends EssentialsCommand {
    public static final int MINUSERS = 50;
    private static final int CACHETIME = 2 * 60 * 1000;
    private static final Statistic PLAY_ONE_TICK = EnumUtil.getStatistic("PLAY_ONE_MINUTE", "PLAY_ONE_TICK");
    private static SimpleTextInput cache = new SimpleTextInput();

    public Commandbalancetop() {
        super("balancetop");
    }

    private void outputCache(final CommandSource sender, final int page) {
        final Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ess.getBalanceTop().getCacheAge());
        final DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
        final Runnable runnable = () -> {
            sender.sendTl("balanceTop", format.format(cal.getTime()));
            new TextPager(cache).showPage(Integer.toString(page), null, "balancetop", sender);
        };
        if (sender.isPlayer()) {
            ess.runOnEntity(sender.getPlayer(), runnable);
        } else if (sender.getSender() instanceof BlockCommandSender || !ess.isGlobalThread()) {
            ess.scheduleGlobalDelayedTask(runnable);
        } else {
            runnable.run();
        }
    }

    @Override
    protected void run(final Server server, final CommandSource sender, final String commandLabel, final String[] args) throws Exception {
        int page = 0;
        boolean force = false;
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0]);
            } catch (final NumberFormatException ex) {
                if (args[0].equalsIgnoreCase("force") && (!sender.isPlayer() || ess.getUser(sender.getPlayer()).isAuthorized("essentials.balancetop.force"))) {
                    force = true;
                }
            }
        }

        if (!force && ess.getBalanceTop().getCacheAge() > System.currentTimeMillis() - CACHETIME) {
            outputCache(sender, page);
            return;
        }

        // If there are less than 50 users in our usermap, there is no need to display a warning as these calculations should be done quickly
        if (ess.getUsers().getUserCount() > MINUSERS) {
            sender.sendTl("orderBalances", ess.getUsers().getUserCount());
        }

        ess.runTaskAsynchronously(new Viewer(sender, page, force));
    }

    @Override
    protected List<String> getTabCompleteOptions(final Server server, final CommandSource sender, final String commandLabel, final String[] args) {
        if (args.length == 1) {
            final List<String> options = Lists.newArrayList("1");
            if (!sender.isPlayer() || ess.getUser(sender.getPlayer()).isAuthorized("essentials.balancetop.force")) {
                options.add("force");
            }
            return options;
        } else {
            return Collections.emptyList();
        }
    }

    private class Viewer implements Runnable {
        private final transient CommandSource sender;
        private final transient int page;
        private final transient boolean force;

        Viewer(final CommandSource sender, final int page, final boolean force) {
            this.sender = sender;
            this.page = page;
            this.force = force;
        }

        @Override
        public void run() {
            if (ess.getSettings().isEcoDisabled()) {
                if (ess.getSettings().isDebug()) {
                    ess.getLogger().info("Internal economy functions disabled, aborting baltop.");
                }
                return;
            }

            final boolean fresh = force || ess.getBalanceTop().isCacheLocked() || ess.getBalanceTop().getCacheAge() <= System.currentTimeMillis() - CACHETIME;
            final CompletableFuture<Void> future = fresh ? ess.getBalanceTop().calculateBalanceTopMapAsync() : CompletableFuture.completedFuture(null);
            future.whenComplete((ignored, error) -> {
                if (error != null) {
                    ess.getLogger().log(Level.WARNING, "Failed to calculate balance top", error);
                    return;
                }
                if (fresh) {
                    cache = buildCache();
                }
                outputCache(sender, page);
            });
        }

        private SimpleTextInput buildCache() {
            final SimpleTextInput newCache = new SimpleTextInput();
            newCache.getLines().add(ess.getAdventureFacet().miniToLegacy(tlLiteral("serverTotal", AdventureUtil.parsed(NumberUtil.displayCurrency(ess.getBalanceTop().getBalanceTopTotal(), ess)))));
            final boolean showZero = ess.getSettings().showZeroBaltop();
            final BigDecimal minBalance = ess.getSettings().getBaltopMinBalance();
            final long minPlaytime = ess.getSettings().getBaltopMinPlaytime();
            final boolean checkPlaytime = minPlaytime > 0;
            final boolean offlineStatisticSupported = VersionUtil.getServerBukkitVersion().isHigherThanOrEqualTo(VersionUtil.v1_15_2_R01);
            int pos = 1;
            for (final Map.Entry<UUID, BalanceTop.Entry> entry : ess.getBalanceTop().getBalanceTopCache().entrySet()) {
                final BigDecimal balance = entry.getValue().getBalance();
                // Checking if player meets the requirements of minimum balance and minimum playtime to be listed in baltop list
                if ((showZero || balance.compareTo(BigDecimal.ZERO) > 0) && balance.compareTo(minBalance) >= 0
                        && meetsPlaytimeRequirement(entry.getKey(), checkPlaytime, offlineStatisticSupported, minPlaytime)) {
                    newCache.getLines().add(ess.getAdventureFacet().miniToLegacy(tlLiteral("balanceTopLine", pos, entry.getValue().getDisplayName(), AdventureUtil.parsed(NumberUtil.displayCurrency(balance, ess)))));
                }
                pos++;
            }
            return newCache;
        }

        private boolean meetsPlaytimeRequirement(final UUID uuid, final boolean checkPlaytime, final boolean offlineStatisticSupported, final long minPlaytime) {
            if (!checkPlaytime) {
                return true;
            }

            final long playtime = lookupPlaytime(uuid, offlineStatisticSupported);
            // Play time in seconds
            final long playTimeSecs = Math.max(playtime / 20, 0);
            // Skip playtime check for offline players on versions below 1.15.2
            return playtime == -1 || playTimeSecs >= minPlaytime;
        }

        private long lookupPlaytime(final UUID uuid, final boolean offlineStatisticSupported) {
            final Player online = ess.getServer().getPlayer(uuid);
            if (online != null) {
                return online.getStatistic(PLAY_ONE_TICK);
            }
            if (offlineStatisticSupported) {
                final OfflinePlayer offlinePlayer = Bukkit.getServer().getOfflinePlayer(uuid);
                return offlinePlayer.getStatistic(PLAY_ONE_TICK);
            }
            return -1;
        }
    }
}
