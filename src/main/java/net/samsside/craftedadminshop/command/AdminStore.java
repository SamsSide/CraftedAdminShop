package net.samsside.craftedadminshop.command;

import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStore;
import net.samsside.craftedadminshop.store.VirtualStore;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The slice of {@link PurchaseStore} and {@link VirtualStore} that {@code /cas} uses, as an interface so tests can fake
 * the database. {@link #of} adapts the real stores; every future completes on the database thread, so callers hop back
 * to the main thread before touching Bukkit or the {@code LimitCache}.
 */
public interface AdminStore {

    CompletableFuture<List<PurchaseRow>> history(UUID player, int page, int size);

    CompletableFuture<Integer> count(UUID player);

    CompletableFuture<List<PurchaseRow>> inReview(int page);

    CompletableFuture<Integer> reviewCount();

    /** Stops the player's past purchases of the entry counting towards limits; returns how many rows changed. */
    CompletableFuture<Integer> resetLimits(UUID player, String shop, String entry);

    CompletableFuture<Counts> countsForPlayer(UUID player, Collection<EntryKey> keys, LimitWindow window, Instant now);

    CompletableFuture<Counts> globalCounts(Collection<EntryKey> keys, LimitWindow window, Instant now);

    CompletableFuture<Long> balance(String currency, UUID player);

    /** True when taken, false when the balance is too low. */
    CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason, String actor);

    /** The new balance. */
    CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason, String actor);

    /** The new balance. */
    CompletableFuture<Long> set(String currency, UUID player, long amount, String reason, String actor);

    static AdminStore of(PurchaseStore purchases, VirtualStore virtual) {
        Objects.requireNonNull(purchases, "purchases");
        Objects.requireNonNull(virtual, "virtual");
        return new AdminStore() {
            @Override
            public CompletableFuture<List<PurchaseRow>> history(UUID player, int page, int size) {
                return purchases.history(player, page, size);
            }

            @Override
            public CompletableFuture<Integer> count(UUID player) {
                return purchases.count(player);
            }

            @Override
            public CompletableFuture<List<PurchaseRow>> inReview(int page) {
                return purchases.inReview(page);
            }

            @Override
            public CompletableFuture<Integer> reviewCount() {
                return purchases.reviewCount();
            }

            @Override
            public CompletableFuture<Integer> resetLimits(UUID player, String shop, String entry) {
                return purchases.resetLimits(player, shop, entry);
            }

            @Override
            public CompletableFuture<Counts> countsForPlayer(UUID player, Collection<EntryKey> keys,
                                                             LimitWindow window, Instant now) {
                return purchases.countsForPlayer(player, keys, window, now);
            }

            @Override
            public CompletableFuture<Counts> globalCounts(Collection<EntryKey> keys, LimitWindow window,
                                                          Instant now) {
                return purchases.globalCounts(keys, window, now);
            }

            @Override
            public CompletableFuture<Long> balance(String currency, UUID player) {
                return virtual.balance(currency, player);
            }

            @Override
            public CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason,
                                                    String actor) {
                return virtual.debit(currency, player, amount, reason, actor);
            }

            @Override
            public CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason,
                                                  String actor) {
                return virtual.credit(currency, player, amount, reason, actor);
            }

            @Override
            public CompletableFuture<Long> set(String currency, UUID player, long amount, String reason,
                                               String actor) {
                return virtual.set(currency, player, amount, reason, actor);
            }
        };
    }
}
