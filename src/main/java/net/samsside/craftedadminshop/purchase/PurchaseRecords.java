package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import net.samsside.craftedadminshop.store.PurchaseStore;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * The slice of {@link PurchaseStore} the pipeline and recovery use, as an interface so tests can fake the database
 * (fail it, delay it). {@link #of} adapts the real store; every future completes on the database thread.
 */
public interface PurchaseRecords {

    CompletableFuture<Long> insert(PurchaseRow row);

    CompletableFuture<Void> updateStatus(long id, PurchaseStatus status, String detail);

    CompletableFuture<Boolean> updateStatusIf(long id, PurchaseStatus expected, PurchaseStatus next, String detail);

    CompletableFuture<Optional<PurchaseRow>> get(long id);

    CompletableFuture<Integer> markStaleAsReview();

    static PurchaseRecords of(PurchaseStore store) {
        Objects.requireNonNull(store, "store");
        return new PurchaseRecords() {
            @Override
            public CompletableFuture<Long> insert(PurchaseRow row) {
                return store.insert(row);
            }

            @Override
            public CompletableFuture<Void> updateStatus(long id, PurchaseStatus status, String detail) {
                return store.updateStatus(id, status, detail);
            }

            @Override
            public CompletableFuture<Boolean> updateStatusIf(long id, PurchaseStatus expected, PurchaseStatus next,
                                                             String detail) {
                return store.updateStatusIf(id, expected, next, detail);
            }

            @Override
            public CompletableFuture<Optional<PurchaseRow>> get(long id) {
                return store.get(id);
            }

            @Override
            public CompletableFuture<Integer> markStaleAsReview() {
                return store.markStaleAsReview();
            }
        };
    }
}
