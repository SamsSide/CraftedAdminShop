package net.samsside.craftedadminshop.purchase;

/**
 * How a purchase attempt ended. The service has already told the player (message + sound) by the time the caller's
 * callback sees this; the caller only redraws, or opens the confirm screen for {@link #CONFIRM_NEEDED}.
 */
public enum PurchaseResult {

    /** Charged and every grant ran ({@code purchase.success}). */
    SUCCESS(false),
    /** Charged, the first grant failed before anything was given, and the price went back ({@code purchase.refunded}). */
    REFUNDED(false),
    /** Charged (or maybe charged) and something went wrong; staff check it ({@code purchase.review}). */
    REVIEW(false),
    /** Every check passed; the caller opens the confirm screen and calls again with {@code confirmed = true}. */
    CONFIRM_NEEDED(true),

    /** Within {@code click-cooldown-ms} of the last click: ignored silently. */
    COOLDOWN(true),
    /** A purchase of this player's is still in flight ({@code purchase.busy}). */
    BUSY(true),
    /** Catalog generation, entry or price differs from what the menu showed ({@code purchase.changed}). */
    CHANGED(true),
    /** Shop or entry disabled, currency or an integration missing, the database or economy refused ({@code purchase.unavailable}). */
    UNAVAILABLE(true),
    /** No {@code buy-permission} ({@code purchase.locked}). */
    LOCKED(true),
    /** A one-time entry the player owns or just bought ({@code purchase.owned}). */
    OWNED(true),
    /** The player's (or the global) limit counts haven't loaded yet ({@code purchase.loading}). */
    LOADING(true),
    /** A per-player limit is reached ({@code purchase.limit-player} / {@code purchase.limit-player-total}). */
    LIMIT_PLAYER(true),
    /** A global limit is reached ({@code purchase.sold-out}). */
    SOLD_OUT(true),
    /** The grants don't fit ({@code purchase.inventory-full}). */
    INVENTORY_FULL(true),
    /** Not enough of the currency ({@code purchase.not-enough}). */
    NOT_ENOUGH(true);

    private final boolean nothingTaken;

    PurchaseResult(boolean nothingTaken) {
        this.nothingTaken = nothingTaken;
    }

    /** True for every outcome in which nothing was charged and nothing given. */
    public boolean nothingTaken() {
        return nothingTaken;
    }
}
