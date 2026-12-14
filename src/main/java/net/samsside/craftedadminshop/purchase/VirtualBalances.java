package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.store.VirtualStore;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The slice of {@link VirtualStore} the pipeline uses, as an interface so tests can fake it. {@link #of} adapts the
 * real store; futures complete on the database thread.
 */
public interface VirtualBalances {

    CompletableFuture<Long> balance(String currency, UUID player);

    /** True when paid (one conditional update), false when the balance is too low. */
    CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason, String actor);

    /** The new balance. */
    CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason, String actor);

    static VirtualBalances of(VirtualStore store) {
        Objects.requireNonNull(store, "store");
        return new VirtualBalances() {
            @Override
            public CompletableFuture<Long> balance(String currency, UUID player) {
                return store.balance(currency, player);
            }

            @Override
            public CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason,
                                                    String actor) {
                return store.debit(currency, player, amount, reason, actor);
            }

            @Override
            public CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason,
                                                  String actor) {
                return store.credit(currency, player, amount, reason, actor);
            }
        };
    }
}
