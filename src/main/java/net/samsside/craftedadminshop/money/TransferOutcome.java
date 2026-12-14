package net.samsside.craftedadminshop.money;

/**
 * What a money movement came to. A future that completes <em>exceptionally</em> is none of these: it means the
 * outcome is unknown (the money may or may not have moved), and the caller sends the purchase to REVIEW rather than
 * refunding or granting.
 */
public enum TransferOutcome {
    /** The money moved. */
    SUCCESS,
    /** The paying side had too little; nothing moved. */
    INSUFFICIENT_FUNDS,
    /** One side has no account; nothing moved. */
    NO_ACCOUNT,
    /** The economy's database is down or busy; nothing moved. */
    UNAVAILABLE,
    /** The economy's database failed the transaction; it was rolled back, nothing moved. */
    ERROR,
    /** Refused before any database work (bad amount, account or caller); nothing moved. */
    REFUSED
}
