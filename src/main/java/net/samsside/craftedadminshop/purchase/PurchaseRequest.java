package net.samsside.craftedadminshop.purchase;

import java.util.Objects;
import java.util.UUID;

/**
 * One purchase click, as the menu saw it (spec §9.1).
 *
 * @param player        the buyer
 * @param playerName    the buyer's name now (goes into command grants only if it is a safe name)
 * @param shopId        the shop
 * @param entryId       the entry
 * @param renderedPrice the price the menu (or confirm screen) showed
 * @param generation    the catalog generation the menu was drawn from
 * @param confirmed     true for the confirm screen's button: a confirm-needed entry is bought, not re-asked
 */
public record PurchaseRequest(UUID player, String playerName, String shopId, String entryId, long renderedPrice,
                              int generation, boolean confirmed) {

    public PurchaseRequest {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(playerName, "playerName");
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(entryId, "entryId");
    }
}
