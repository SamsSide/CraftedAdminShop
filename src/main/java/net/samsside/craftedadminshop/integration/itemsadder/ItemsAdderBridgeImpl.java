package net.samsside.craftedadminshop.integration.itemsadder;

import dev.lone.itemsadder.api.CustomStack;
import net.samsside.craftedadminshop.integration.ItemsAdderBridge;
import org.bukkit.inventory.ItemStack;

/**
 * The only class in the plugin that imports {@code dev.lone.itemsadder}, alongside
 * {@link ItemsAdderReloadListener}. Constructed exclusively from
 * {@code ItemsAdderSupport#initialise()} once ItemsAdder is confirmed enabled, so these types are never
 * resolved otherwise.
 */
public final class ItemsAdderBridgeImpl implements ItemsAdderBridge {

    @Override
    public ItemStack createItemStack(String namespacedId) {
        CustomStack custom = CustomStack.getInstance(namespacedId);
        return custom == null ? null : custom.getItemStack().clone();
    }

    @Override
    public String namespacedIdOf(ItemStack stack) {
        if (stack == null) {
            return null;
        }
        CustomStack custom = CustomStack.byItemStack(stack);
        return custom == null ? null : custom.getNamespacedID();
    }

    @Override
    public boolean isInRegistry(String namespacedId) {
        return CustomStack.isInRegistry(namespacedId);
    }

    @Override
    public String displayName(String namespacedId) {
        CustomStack custom = CustomStack.getInstance(namespacedId);
        return custom == null ? null : custom.getDisplayName();
    }
}
