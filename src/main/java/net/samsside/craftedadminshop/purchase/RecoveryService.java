package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.currency.CurrencyFormat;
import net.samsside.craftedadminshop.log.PurchaseLog;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stuck purchases (spec §9.6): unfinished rows at enable, and {@code /cas resolve <id> <refund|complete>}.
 *
 * <p>A resolve claims the row first with one conditional update ({@code REVIEW → REFUNDED} or
 * {@code REVIEW → COMPLETE}), so two staff resolving the same purchase can't both refund it. A refund that then fails
 * puts the row back to REVIEW with the reason; an unknown refund outcome (an exception or no answer) also goes back
 * to REVIEW, with a note to check the balance before trying again.
 */
public final class RecoveryService {

    /** How a resolve ended; Task 8 maps each to its {@code resolve.*} message. */
    public enum Outcome {
        /** Refunded ({@code resolve.refunded}). */
        REFUNDED,
        /** Marked complete ({@code resolve.completed}). */
        COMPLETED,
        /** No such purchase, or it isn't in REVIEW (or someone else resolved it first) ({@code resolve.not-in-review}). */
        NOT_IN_REVIEW,
        /** The refund failed or its outcome is unknown; the row is back in REVIEW ({@code resolve.refund-failed}). */
        REFUND_FAILED,
        /** Item currency and the player is offline (or the item can't be built): marked refunded, staff give it by
         *  hand ({@code resolve.give-items-by-hand}). */
        GIVE_ITEMS_BY_HAND
    }

    /**
     * @param outcome what happened
     * @param id      the purchase id asked for
     * @param row     the row as read before the resolve (empty when there is none)
     * @param price   the price in plain text for messages ({@code 28 shards}), "" when unknown; render it per viewer
     *                with {@code CurrencyService.format} when the currency is known
     */
    public record Resolution(Outcome outcome, long id, Optional<PurchaseRow> row, String price) {
    }

    private final PurchaseRecords records;
    private final VirtualBalances virtual;
    private final Supplier<Optional<MoneyGateway>> money;
    private final InventoryPort inventory;
    private final Supplier<Settings> settings;
    private final MainThread main;
    private final Waits waits;
    private final PurchaseLog log;
    private final Logger logger;
    /** Refunds whose claim was asked for and whose payment step hasn't started yet. Main thread only. */
    private final Map<Long, Claim> claiming = new HashMap<>();
    /** CE / virtual refunds waiting for their answer. Written on main, read by disable. */
    private final Map<Long, Paying> paying = new ConcurrentHashMap<>();
    /** Row updates made while stopping; disable waits for them before the database closes. */
    private final Set<CompletableFuture<?>> stopping = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    private record Claim(PurchaseRow row, String claimDetail) {
    }

    private record Paying(PurchaseRow row, String claimDetail, String who, String by,
                          CompletableFuture<TransferOutcome> transfer) {
    }

    public RecoveryService(PurchaseRecords records, VirtualBalances virtual, Supplier<Optional<MoneyGateway>> money,
                           InventoryPort inventory, Supplier<Settings> settings, MainThread main, PurchaseLog log,
                           Logger logger) {
        this.records = Objects.requireNonNull(records, "records");
        this.virtual = Objects.requireNonNull(virtual, "virtual");
        this.money = Objects.requireNonNull(money, "money");
        this.inventory = Objects.requireNonNull(inventory, "inventory");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.main = Objects.requireNonNull(main, "main");
        this.waits = new Waits(main);
        this.log = Objects.requireNonNull(log, "log");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * At enable, before any purchase can start: every PENDING or CHARGED row becomes REVIEW. Logs one WARNING with the
     * count when there were any. Completes on the database thread with the count.
     */
    public CompletableFuture<Integer> markStale() {
        return records.markStaleAsReview().whenComplete((count, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Could not move unfinished purchases to review", error);
            } else if (count != null && count > 0) {
                logger.warning(count + " purchase(s) were unfinished at the last stop and are now in review: "
                        + "/cas review");
            }
        });
    }

    /**
     * Settles one REVIEW purchase. {@code done} runs once on the main thread.
     *
     * @param refund true = give the price back, false = mark complete (staff checked the grant)
     * @param staff  who resolved it, for the row detail
     */
    public void resolve(long id, boolean refund, String staff, Consumer<Resolution> done) {
        String by = staff == null || staff.isBlank() ? "console" : staff;
        if (closed) {
            logger.warning("Resolve of purchase #" + id + " refused: the plugin is stopping.");
            deliver(done, new Resolution(Outcome.REFUND_FAILED, id, Optional.empty(), ""));
            return;
        }
        call(() -> records.get(id)).whenComplete((found, error) -> main.execute(() -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Could not read purchase #" + id + " to resolve it", error);
                deliver(done, new Resolution(Outcome.REFUND_FAILED, id, Optional.empty(), ""));
                return;
            }
            Optional<PurchaseRow> row = found == null ? Optional.empty() : found;
            if (row.isEmpty() || row.get().status() != PurchaseStatus.REVIEW) {
                deliver(done, new Resolution(Outcome.NOT_IN_REVIEW, id, row, ""));
                return;
            }
            if (refund) {
                refund(row.get(), by, done);
            } else {
                complete(row.get(), by, done);
            }
        }));
    }

    private void complete(PurchaseRow row, String by, Consumer<Resolution> done) {
        String detail = append(row.detail(), "marked complete by " + by);
        call(() -> records.updateStatusIf(row.id(), PurchaseStatus.REVIEW, PurchaseStatus.COMPLETE, detail))
                .whenComplete((claimed, error) -> main.execute(() -> {
                    String price = price(row);
                    if (error != null) {
                        logger.log(Level.SEVERE, "Could not mark purchase #" + row.id() + " complete", error);
                        deliver(done, new Resolution(Outcome.REFUND_FAILED, row.id(), Optional.of(row), price));
                    } else if (!Boolean.TRUE.equals(claimed)) {
                        deliver(done, new Resolution(Outcome.NOT_IN_REVIEW, row.id(), Optional.of(row), price));
                    } else {
                        log.record(row.id(), PurchaseStatus.COMPLETE, row.playerName(), row.shopId(), row.entryId(),
                                price);
                        deliver(done, new Resolution(Outcome.COMPLETED, row.id(), Optional.of(row), price));
                    }
                }));
    }

    private void refund(PurchaseRow row, String by, Consumer<Resolution> done) {
        String claimDetail = append(row.detail(), "refunded by " + by);
        // Remembered before the claim is asked for: if the plugin stops before the payment step runs, close()
        // puts the row back to REVIEW instead of leaving it REFUNDED with nothing paid.
        claiming.put(row.id(), new Claim(row, claimDetail));
        call(() -> records.updateStatusIf(row.id(), PurchaseStatus.REVIEW, PurchaseStatus.REFUNDED, claimDetail))
                .whenComplete((claimed, error) -> main.execute(() -> {
                    if (claiming.remove(row.id()) == null) {
                        return;   // stopped meanwhile: close() already put the row back to REVIEW
                    }
                    if (error != null) {
                        logger.log(Level.SEVERE, "Could not claim purchase #" + row.id() + " for a refund", error);
                        deliver(done, new Resolution(Outcome.REFUND_FAILED, row.id(), Optional.of(row), price(row)));
                    } else if (!Boolean.TRUE.equals(claimed)) {
                        deliver(done, new Resolution(Outcome.NOT_IN_REVIEW, row.id(), Optional.of(row), price(row)));
                    } else {
                        pay(row, by, claimDetail, done);
                    }
                }));
    }

    /** The row is claimed (REFUNDED); now move the money or items. Main thread. */
    private void pay(PurchaseRow row, String by, String claimDetail, Consumer<Resolution> done) {
        Settings current = settings.get();
        Optional<CurrencyDef> found = current.currency(row.currencyId());
        String price = price(row);
        if (found.isEmpty()) {
            unclaim(row, claimDetail, "refund by " + by + " failed: currency " + row.currencyId()
                    + " is not configured", done);
            return;
        }
        CurrencyDef currency = found.get();
        String reason = "shop:" + row.shopId() + "/" + row.entryId() + " refund #" + row.id();
        if (currency.type() == CurrencyType.ITEM) {
            boolean given;
            try {
                given = inventory.giveCurrency(row.playerUuid(), currency, row.price());
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Giving back the items of purchase #" + row.id() + " threw", e);
                given = false;
            }
            log.record(row.id(), PurchaseStatus.REFUNDED, row.playerName(), row.shopId(), row.entryId(), price);
            deliver(done, new Resolution(given ? Outcome.REFUNDED : Outcome.GIVE_ITEMS_BY_HAND, row.id(),
                    Optional.of(row), price));
            return;
        }
        CompletableFuture<TransferOutcome> transfer;
        String who;
        if (currency.type() == CurrencyType.CRAFTEDECONOMY) {
            Optional<MoneyGateway> gateway = money.get();
            if (gateway.isEmpty()) {
                unclaim(row, claimDetail, "refund by " + by + " failed: CraftedEconomy is not available", done);
                return;
            }
            who = "CraftedEconomy";
            transfer = call(() -> gateway.get().pay(row.playerUuid(), currency.account(), row.price(), reason));
        } else {
            who = "the database";
            transfer = call(() -> virtual.credit(currency.id(), row.playerUuid(), row.price(), reason,
                    PurchaseService.ACTOR)).thenApply(balance -> TransferOutcome.SUCCESS);
        }
        long timeout = current.purchaseTimeoutSeconds() * 1000L;
        paying.put(row.id(), new Paying(row, claimDetail, who, by, transfer));
        waits.onMain(transfer, timeout, (outcome, error) -> {
                    if (paying.remove(row.id()) == null) {
                        return;   // stopped meanwhile: awaitOutstanding settled the row
                    }
                    if (error == null && outcome == TransferOutcome.SUCCESS) {
                        log.record(row.id(), PurchaseStatus.REFUNDED, row.playerName(), row.shopId(), row.entryId(),
                                price);
                        deliver(done, new Resolution(Outcome.REFUNDED, row.id(), Optional.of(row), price));
                    } else if (error != null) {
                        logger.log(Level.SEVERE, "Refund of purchase #" + row.id() + " through " + who
                                + " has an unknown outcome", error);
                        unclaim(row, claimDetail, "refund by " + by + " outcome unknown (" + Waits.describe(error)
                                + "); check the balance before trying again", done);
                    } else {
                        unclaim(row, claimDetail, "refund by " + by + " failed: " + who + " answered " + outcome,
                                done);
                    }
                },
                () -> {
                    if (paying.remove(row.id()) == null) {
                        return;
                    }
                    unclaim(row, claimDetail, "refund by " + by + ": no answer from " + who + " within "
                            + current.purchaseTimeoutSeconds() + "s; check the balance before trying again", done);
                },
                (outcome, error) -> logger.warning("Late answer to the refund of purchase #" + row.id() + ": "
                        + (error != null ? Waits.describe(error) : outcome) + "; the row stays in review."));
    }

    /**
     * Disable step 1 (main thread): new resolves are refused, and every refund that was claimed but whose payment step
     * hasn't run yet goes back to REVIEW (on a stopping server that step never runs, so the row would otherwise show
     * REFUNDED with nothing paid). Spec §9.6, review item (c).
     */
    public void close() {
        closed = true;
        for (Claim claim : List.copyOf(claiming.values())) {
            backToReviewAtStop(claim.row(), claim.claimDetail(), "the plugin stopped before the refund was paid");
        }
        claiming.clear();
    }

    /**
     * Disable step 2: blocks up to {@code timeout} for refunds still waiting on CraftedEconomy or the database. A refund
     * that answered SUCCESS stays REFUNDED; one that failed, or has no answer, goes back to REVIEW (unknown: check the
     * balance). Then waits, within the same budget, for those row updates. True when nothing was left unanswered.
     */
    public boolean awaitOutstanding(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean answered = waits.awaitOutstanding(timeout.toMillis());
        for (Paying p : List.copyOf(paying.values())) {
            paying.remove(p.row().id());
            CompletableFuture<TransferOutcome> transfer = p.transfer();
            if (!transfer.isDone()) {
                backToReviewAtStop(p.row(), p.claimDetail(), "refund by " + p.by() + ": no answer from " + p.who()
                        + " before the plugin stopped; check the balance before trying again");
                continue;
            }
            TransferOutcome outcome;
            try {
                outcome = transfer.join();
            } catch (RuntimeException e) {
                backToReviewAtStop(p.row(), p.claimDetail(), "refund by " + p.by() + " outcome unknown ("
                        + Waits.describe(Waits.unwrap(e)) + "); check the balance before trying again");
                continue;
            }
            if (outcome == TransferOutcome.SUCCESS) {
                log.record(p.row().id(), PurchaseStatus.REFUNDED, p.row().playerName(), p.row().shopId(),
                        p.row().entryId(), price(p.row()));
            } else {
                backToReviewAtStop(p.row(), p.claimDetail(), "refund by " + p.by() + " failed: " + p.who()
                        + " answered " + outcome);
            }
        }
        boolean written = true;
        for (CompletableFuture<?> update : List.copyOf(stopping)) {
            long left = deadline - System.nanoTime();
            try {
                update.get(Math.max(0, left), TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                written = false;
            } catch (ExecutionException | TimeoutException e) {
                written = false;
            }
        }
        return answered && written;
    }

    /** At disable: a claimed row goes back to REVIEW straight from the database thread (no main-thread hop). */
    private void backToReviewAtStop(PurchaseRow row, String claimDetail, String why) {
        logger.severe("Purchase #" + row.id() + ": " + why + "; it is back in review.");
        CompletableFuture<Boolean> update = call(() -> records.updateStatusIf(row.id(), PurchaseStatus.REFUNDED,
                PurchaseStatus.REVIEW, append(claimDetail, why)));
        stopping.add(update);
        update.whenComplete((back, error) -> {
            if (error != null) {
                logger.log(Level.SEVERE, "Could not put purchase #" + row.id() + " back into review; it may show "
                        + "REFUNDED but was not refunded: " + why, error);
            }
        });
    }

    /** Puts a claimed row back to REVIEW with the reason; the resolve reports REFUND_FAILED. */
    private void unclaim(PurchaseRow row, String claimDetail, String why, Consumer<Resolution> done) {
        logger.severe("Purchase #" + row.id() + ": " + why);
        call(() -> records.updateStatusIf(row.id(), PurchaseStatus.REFUNDED, PurchaseStatus.REVIEW,
                append(claimDetail, why)))
                .whenComplete((back, error) -> {
                    if (error != null || !Boolean.TRUE.equals(back)) {
                        logger.log(Level.SEVERE, "Could not put purchase #" + row.id() + " back into review; it "
                                + "shows REFUNDED but was not refunded: " + why, error);
                    }
                    main.execute(() -> deliver(done, new Resolution(Outcome.REFUND_FAILED, row.id(),
                            Optional.of(row), price(row))));
                });
    }

    private String price(PurchaseRow row) {
        return settings.get().currency(row.currencyId())
                .map(currency -> CurrencyFormat.plain(currency, row.price()))
                .orElse(row.price() + " " + row.currencyId());
    }

    private void deliver(Consumer<Resolution> done, Resolution resolution) {
        try {
            done.accept(resolution);
        } catch (RuntimeException e) {
            logger.log(Level.SEVERE, "Resolve callback failed for purchase #" + resolution.id(), e);
        }
    }

    private static String append(String detail, String line) {
        return detail == null || detail.isBlank() ? line : detail + "; " + line;
    }

    private static <T> CompletableFuture<T> call(Supplier<CompletableFuture<T>> work) {
        try {
            CompletableFuture<T> future = work.get();
            return future != null ? future
                    : CompletableFuture.failedFuture(new IllegalStateException("no future returned"));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }
}
