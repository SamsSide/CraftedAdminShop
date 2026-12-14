package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.shop.ShopCatalog;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Per-player bookkeeping around the purchase pipeline: what a join loads, what a quit forgets, and the limit counts a
 * reload or a refund has made stale (spec §6: per-player counts load on join, global counts at enable and on reload).
 *
 * <p><b>Main thread only.</b> Count queries run on the database thread; their answers hop back through
 * {@link MainThread} and are installed only if the player is still online. {@code now} for every query is taken
 * from the same clock as {@link LimitCache}, on the main thread, before the query is submitted (its rule).
 */
public final class PlayerSessions {

    /** A player's limit counts ({@code PurchaseStore::countsForPlayer}). */
    @FunctionalInterface
    public interface PlayerCounts {
        CompletableFuture<Counts> query(UUID player, Collection<EntryKey> keys, LimitWindow window, Instant now);
    }

    /** Everyone's limit counts ({@code PurchaseStore::globalCounts}). */
    @FunctionalInterface
    public interface GlobalCounts {
        CompletableFuture<Counts> query(Collection<EntryKey> keys, LimitWindow window, Instant now);
    }

    /**
     * @param online whether a player is online right now (re-checked after every database hop)
     * @param clock  the {@link LimitCache}'s clock
     */
    public record Deps(ShopCatalog catalog, LimitCache limits, CountsMirror mirror, CurrencyService currencies,
                       PurchaseService purchases, PlayerCounts playerCounts, GlobalCounts globalCounts,
                       Predicate<UUID> online, MainThread main, Clock clock, Logger logger) {
        public Deps {
            Objects.requireNonNull(catalog, "catalog");
            Objects.requireNonNull(limits, "limits");
            Objects.requireNonNull(mirror, "mirror");
            Objects.requireNonNull(currencies, "currencies");
            Objects.requireNonNull(purchases, "purchases");
            Objects.requireNonNull(playerCounts, "playerCounts");
            Objects.requireNonNull(globalCounts, "globalCounts");
            Objects.requireNonNull(online, "online");
            Objects.requireNonNull(main, "main");
            Objects.requireNonNull(clock, "clock");
            Objects.requireNonNull(logger, "logger");
        }
    }

    private final Deps d;

    public PlayerSessions(Deps deps) {
        this.d = Objects.requireNonNull(deps, "deps");
    }

    /** Join (and every player already online at enable): limit counts, then the placeholder mirror, and balances. */
    public void join(UUID player) {
        loadPlayer(player);
        refreshBalances(player);
    }

    /**
     * Quit: the click cooldown and ownership hints, the balance cache, the placeholder copy and the limit counts. A
     * purchase still in flight finishes on its own (refunded if the charge lands after they left, spec §9.4); its row
     * counts at their next join.
     */
    public void quit(UUID player) {
        d.purchases().forget(player);
        d.currencies().forget(player);
        d.mirror().forget(player);
        d.limits().forget(player);
    }

    /** Global counts (enable). Until they land, globally limited entries answer {@code purchase.loading}. */
    public void loadGlobal() {
        Instant now = d.clock().instant();
        queryGlobal(now);
    }

    /**
     * After a reload swapped the catalog: the counts held were read for the old limited entries, so every online
     * player and the global counts wait ({@code purchase.loading} for limited entries) until counts covering the new
     * entries land. Reservations of purchases in flight are kept.
     */
    public void reloadAll(Collection<UUID> online) {
        Instant now = d.clock().instant();
        d.limits().unreadyGlobal(now);
        for (UUID player : online) {
            d.limits().unready(player, now);
        }
        queryGlobal(now);
        for (UUID player : online) {
            queryPlayer(player, now);
        }
    }

    /**
     * After {@code /cas resolve} refunded a purchase (its row stopped counting): reload that player's counts if they
     * are online and loaded, and the global counts.
     */
    public void recount(UUID player) {
        Instant now = d.clock().instant();
        if (d.online().test(player) && d.limits().isReady(player)) {
            queryPlayer(player, now);
        }
        if (d.limits().isGlobalReady()) {
            queryGlobal(now);
        }
    }

    /** Every minute: the placeholder mirror follows day / week / month rollovers. */
    public void refreshMirrors(Collection<UUID> online) {
        Collection<Shop> shops = d.catalog().shops();
        for (UUID player : online) {
            d.mirror().refreshPlayer(player, d.limits(), shops);
        }
        d.mirror().refreshGlobal(d.limits(), shops);
    }

    // ------------------------------------------------------------------ internals

    private void loadPlayer(UUID player) {
        queryPlayer(player, d.clock().instant());
    }

    private void queryPlayer(UUID player, Instant now) {
        List<EntryKey> keys = limitedKeys(true);
        CompletableFuture<Counts> counts;
        try {
            counts = d.playerCounts().query(player, keys, d.limits().window(), now);
        } catch (RuntimeException e) {
            counts = CompletableFuture.failedFuture(e);
        }
        counts.whenComplete((loaded, error) -> d.main().execute(() -> {
            if (error != null || loaded == null) {
                d.logger().log(Level.SEVERE, "Could not load the purchase limit counts of " + player
                        + "; their limited entries say 'loading' until they rejoin.", error);
                return;
            }
            if (!d.online().test(player)) {
                return;   // left while the query ran: nothing is kept for offline players
            }
            d.limits().load(player, loaded);
            d.mirror().refreshPlayer(player, d.limits(), d.catalog().shops());
        }));
    }

    private void queryGlobal(Instant now) {
        List<EntryKey> keys = limitedKeys(false);
        CompletableFuture<Counts> counts;
        try {
            counts = d.globalCounts().query(keys, d.limits().window(), now);
        } catch (RuntimeException e) {
            counts = CompletableFuture.failedFuture(e);
        }
        counts.whenComplete((loaded, error) -> d.main().execute(() -> {
            if (error != null || loaded == null) {
                d.logger().log(Level.SEVERE, "Could not load the global purchase limit counts; globally limited "
                        + "entries say 'loading' until /cas reload.", error);
                return;
            }
            d.limits().loadGlobal(loaded);
            d.mirror().refreshGlobal(d.limits(), d.catalog().shops());
        }));
    }

    private void refreshBalances(UUID player) {
        try {
            d.currencies().refresh(player).whenComplete((ignored, error) -> {
                if (error != null) {
                    d.logger().log(Level.WARNING, "Could not read the balances of " + player
                            + "; menus show them once they load.", error);
                }
            });
        } catch (RuntimeException e) {
            d.logger().log(Level.WARNING, "Could not read the balances of " + player, e);
        }
    }

    /** Entries with a per-player ({@code player = true}) or global limit in the live catalog. */
    private List<EntryKey> limitedKeys(boolean player) {
        List<EntryKey> keys = new ArrayList<>();
        for (Shop shop : d.catalog().shops()) {
            for (Entry entry : shop.entries()) {
                if (player ? entry.limits().player().any() : entry.limits().global().any()) {
                    keys.add(new EntryKey(shop.id(), entry.id()));
                }
            }
        }
        return keys;
    }
}
