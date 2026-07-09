package net.samsside.craftedadminshop.integration;

import org.bukkit.inventory.ItemStack;

/**
 * The plugin's entire ItemsAdder surface, expressed only in Bukkit and JDK types.
 *
 * <p>Because no {@code dev.lone.*} type appears in this interface, classes that depend on it load
 * safely on servers without ItemsAdder. The single implementation lives in
 * {@code integration.itemsadder} and is instantiated only behind an {@code isPluginEnabled} guard.
 */
public interface ItemsAdderBridge {

    /** @return a fresh stack of the custom item, or null if it is not in the registry */
    ItemStack createItemStack(String namespacedId);

    /** @return the stack's {@code namespace:id}, or null if it is not an ItemsAdder item */
    String namespacedIdOf(ItemStack stack);

    boolean isInRegistry(String namespacedId);

    /** @return the item's configured display name, or null if it is not in the registry */
    String displayName(String namespacedId);
}
