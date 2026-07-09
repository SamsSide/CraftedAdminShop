package net.samsside.craftedadminshop.shop;

/**
 * One immutable shop bundle: a fixed item, a fixed quantity, and up to two prices.
 *
 * @param id                  the config key, normalised to lower case
 * @param item                vanilla material or ItemsAdder namespaced ID
 * @param amount              bundle size, always at least 1
 * @param buyPrice            null when the entry is sell-only
 * @param sellPrice           null when the entry is buy-only
 * @param displayNameOverride null when the name should be derived from the item
 */
public record ShopEntry(String id, ItemSpec item, int amount, Double buyPrice, Double sellPrice,
                        String displayNameOverride) {

    public boolean isBuyable() {
        return buyPrice != null;
    }

    public boolean isSellable() {
        return sellPrice != null;
    }
}
