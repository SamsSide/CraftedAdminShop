package net.samsside.craftedadminshop.menu;

import net.samsside.craftedadminshop.shop.Shop;

import java.util.Optional;

/**
 * Which menu a shop shows for a requested category (spec 2.1 §2.1), as a pure rule:
 * <ul>
 *   <li>no categories: the shop's one grid ({@code ""});</li>
 *   <li>one category: that category, whatever was asked;</li>
 *   <li>two or more: the asked category when the shop has it, else the category picker.</li>
 * </ul>
 */
final class ShopRoute {

    private ShopRoute() {
    }

    /** True when the shop opens on a category picker: it has two or more categories. */
    static boolean hasPicker(Shop shop) {
        return shop.categories().size() >= 2;
    }

    /** The category id to show ({@code ""} for a shop without categories), or empty for the category picker. */
    static Optional<String> of(Shop shop, String categoryId) {
        if (shop.categories().isEmpty()) {
            return Optional.of("");
        }
        if (shop.category(categoryId).isPresent()) {
            return Optional.of(categoryId);
        }
        return hasPicker(shop) ? Optional.empty() : Optional.of(shop.categories().get(0).id());
    }
}
