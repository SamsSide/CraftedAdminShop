package net.samsside.craftedadminshop.store;

import java.util.EnumSet;
import java.util.Set;

/** The {@code purchases.status} column, stored by name. */
public enum PurchaseStatus {
    /** Row written before an async charge; the charge has not answered yet. */
    PENDING,
    /** Charged, grants not finished yet. */
    CHARGED,
    /** Charged and every grant ran. */
    COMPLETE,
    /** Charged, then given back. */
    REFUNDED,
    /** Needs staff: a later grant failed, a refund failed, a timeout, or found unfinished at startup. */
    REVIEW,
    /** Nothing was taken (e.g. the CraftedEconomy transfer refused). */
    FAILED;

    /** The statuses that count towards limits (with {@code counts_limit = 1}). */
    public static final Set<PurchaseStatus> COUNTING =
            Set.copyOf(EnumSet.of(PENDING, CHARGED, COMPLETE, REVIEW));

    /** Statuses a crash can leave behind; {@code markStaleAsReview} moves them to REVIEW at enable. */
    public static final Set<PurchaseStatus> UNFINISHED = Set.copyOf(EnumSet.of(PENDING, CHARGED));

    public boolean countsTowardsLimits() {
        return COUNTING.contains(this);
    }
}
