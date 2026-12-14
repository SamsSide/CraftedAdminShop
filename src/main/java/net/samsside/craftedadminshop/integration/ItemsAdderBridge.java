package net.samsside.craftedadminshop.integration;

import org.bukkit.inventory.ItemStack;

import java.util.Optional;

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

    /** The stack's {@code namespace:id}; empty for null, air or a vanilla stack. */
    Optional<String> customId(ItemStack stack);

    /**
     * A fresh stack of exactly {@code amount} of the custom item; empty when the id is not in the registry or
     * {@code amount} is outside {@code 1..maxStackSize} (the caller splits bigger amounts, never a silent clamp).
     */
    Optional<ItemStack> create(String namespacedId, int amount);

    /** The font image's character(s) ({@code FontImageWrapper#getString}); empty when the font image is unknown. */
    Optional<String> glyph(String fontImageId);

    /** True once ItemsAdder has loaded its items (so a missing id really is missing, not "not loaded yet"). */
    boolean ready();
}
