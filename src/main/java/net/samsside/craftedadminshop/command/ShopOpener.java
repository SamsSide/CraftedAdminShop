package net.samsside.craftedadminshop.command;

import net.samsside.craftedadminshop.shop.Shop;
import org.bukkit.entity.Player;

import java.util.Optional;

/**
 * Opens a shop menu for a player. The menu code (Task 9) implements it; {@code /cas open} has already checked that the
 * shop exists and is enabled, that the category (when given) exists in the shop, and the open permission, so the
 * implementation only builds and shows the menu. Called on the main thread.
 */
@FunctionalInterface
public interface ShopOpener {

    /**
     * @param target   the online player who gets the menu
     * @param shop     the live shop
     * @param category a category id of that shop to start on, empty for the first
     */
    void open(Player target, Shop shop, Optional<String> category);
}
