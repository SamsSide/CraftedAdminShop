package net.samsside.craftedadminshop.store;

import java.util.Objects;
import java.util.UUID;

/**
 * One row of the {@code purchases} table, every column. {@code id} is 0 before the row is inserted;
 * {@link PurchaseStore#insert} ignores it and returns the assigned id. Times are epoch milliseconds.
 * {@code detail} may be null.
 */
public record PurchaseRow(
        long id,
        UUID playerUuid,
        String playerName,
        String shopId,
        String entryId,
        String itemName,
        String currencyId,
        long price,
        PurchaseStatus status,
        String detail,
        boolean countsLimit,
        long createdAt,
        long updatedAt) {

    public PurchaseRow {
        Objects.requireNonNull(playerUuid, "playerUuid");
        Objects.requireNonNull(playerName, "playerName");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(itemName, "itemName");
        Objects.requireNonNull(currencyId, "currencyId");
        Objects.requireNonNull(status, "status");
        if (price < 0) throw new IllegalArgumentException("negative price " + price);
    }

    /** A new row to insert: no id yet, counts towards limits, created and updated at {@code nowMillis}. */
    public static PurchaseRow create(UUID playerUuid, String playerName, String shopId, String entryId,
                                     String itemName, String currencyId, long price, PurchaseStatus status,
                                     String detail, long nowMillis) {
        return new PurchaseRow(0L, playerUuid, playerName, shopId, entryId, itemName, currencyId, price, status,
                detail, true, nowMillis, nowMillis);
    }

    public PurchaseRow withId(long newId) {
        return new PurchaseRow(newId, playerUuid, playerName, shopId, entryId, itemName, currencyId, price, status,
                detail, countsLimit, createdAt, updatedAt);
    }
}
