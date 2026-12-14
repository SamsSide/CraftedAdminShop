package net.samsside.craftedadminshop.shop;

/**
 * A category tab of a shop.
 *
 * @param id      {@code [a-z0-9_-]{1,64}}
 * @param name    raw MiniMessage or legacy text; rendered later
 * @param iconRef raw {@code itemsadder:<ns:id>} or {@code material:<NAME>}; resolved by the menu code
 * @param order   sort position (ties keep file order)
 */
public record Category(String id, String name, String iconRef, int order) {
}
