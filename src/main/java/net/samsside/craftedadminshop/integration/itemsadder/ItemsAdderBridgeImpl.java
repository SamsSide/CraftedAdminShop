package net.samsside.craftedadminshop.integration.itemsadder;

import dev.lone.itemsadder.api.CustomStack;
import dev.lone.itemsadder.api.FontImages.FontImageWrapper;
import dev.lone.itemsadder.api.ItemsAdder;
import net.samsside.craftedadminshop.integration.ItemsAdderBridge;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;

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

    @Override
    public Optional<String> customId(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return Optional.empty();
        }
        CustomStack custom = CustomStack.byItemStack(stack);
        return custom == null ? Optional.empty() : Optional.ofNullable(custom.getNamespacedID());
    }

    @Override
    public Optional<ItemStack> create(String namespacedId, int amount) {
        if (namespacedId == null || amount < 1) {
            return Optional.empty();
        }
        CustomStack custom = CustomStack.getInstance(namespacedId);
        if (custom == null) {
            return Optional.empty();
        }
        ItemStack stack = custom.getItemStack().clone();
        if (amount > stack.getMaxStackSize()) {
            return Optional.empty();
        }
        stack.setAmount(amount);
        return Optional.of(stack);
    }

    @Override
    public Optional<String> glyph(String fontImageId) {
        if (fontImageId == null || fontImageId.isBlank()) {
            return Optional.empty();
        }
        FontImageWrapper image = new FontImageWrapper(fontImageId);
        if (!image.exists()) {
            return Optional.empty();
        }
        String glyph = image.getString();
        return glyph == null || glyph.isEmpty() ? Optional.empty() : Optional.of(glyph);
    }

    @Override
    public boolean ready() {
        return ItemsAdder.areItemsLoaded() || !CustomStack.getNamespacedIdsInRegistry().isEmpty();
    }
}
