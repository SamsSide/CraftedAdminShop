package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Resolves an {@link ItemSpec} to real items and moves them in and out of a player's inventory.
 *
 * <p>Only the 36 storage slots participate. Armour and the off-hand are neither filled by a purchase nor
 * drained by a sale, which keeps {@code addItem}'s target set and the sell-match set identical.
 */
public final class ItemService {

    private final ItemsAdderSupport itemsAdder;

    public ItemService(ItemsAdderSupport itemsAdder) {
        this.itemsAdder = itemsAdder;
    }

    /** Whether the entry's item can be produced or recognised right now. */
    public boolean isAvailable(ItemSpec spec) {
        return switch (spec) {
            case ItemSpec.Vanilla ignored -> true;
            case ItemSpec.Custom custom -> itemsAdder.isItemLoaded(custom.namespacedId());
        };
    }

    /** A single fresh item, used both as the thing to give and as the yardstick for matching. */
    public ItemStack prototype(ItemSpec spec) {
        return switch (spec) {
            case ItemSpec.Vanilla vanilla -> new ItemStack(vanilla.material());
            case ItemSpec.Custom custom -> itemsAdder.createItemStack(custom.namespacedId());
        };
    }

    /**
     * The rule deciding which of a player's stacks count toward a sale.
     *
     * <p>A vanilla entry accepts only stacks that are indistinguishable from a freshly created one:
     * {@code isSimilar} against a pristine prototype rejects custom names, lore, enchantments, attribute
     * modifiers, custom model data, damage, and any other metadata in a single comparison, so no future
     * metadata type can slip through a hand-written checklist. It additionally rejects ItemsAdder items,
     * which may share a base material with the entry and are worth far more than the plain form.
     *
     * <p>A custom entry matches purely on the namespaced ID, because ItemsAdder items legitimately carry
     * model data and lore. Neither rule can ever consume the other's items.
     */
    public Predicate<ItemStack> matcher(ItemSpec spec) {
        return switch (spec) {
            case ItemSpec.Vanilla vanilla -> {
                ItemStack pristine = new ItemStack(vanilla.material());
                yield stack -> stack != null
                        && stack.getType() == vanilla.material()
                        && stack.isSimilar(pristine)
                        && !itemsAdder.isCustomItem(stack);
            }
            case ItemSpec.Custom custom -> stack -> stack != null
                    && custom.namespacedId().equalsIgnoreCase(itemsAdder.namespacedIdOf(stack));
        };
    }

    public String displayName(ShopEntry entry) {
        String override = entry.displayNameOverride();
        if (override != null && !override.isBlank()) {
            return override;
        }
        return switch (entry.item()) {
            case ItemSpec.Vanilla vanilla -> titleCase(vanilla.material().name());
            case ItemSpec.Custom custom -> {
                String name = itemsAdder.displayName(custom.namespacedId());
                yield name != null ? name : custom.namespacedId();
            }
        };
    }

    /**
     * Whether {@code amount} of {@code prototype} fits entirely, counting room left in partial stacks of
     * the same item. Checked before any money moves; a partial fit is not a fit.
     */
    public boolean canFullyReceive(Inventory inventory, ItemStack prototype, int amount) {
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        int capacity = 0;
        for (ItemStack slot : inventory.getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                capacity += maxStack;
            } else if (slot.isSimilar(prototype)) {
                capacity += Math.max(0, maxStack - slot.getAmount());
            }
            if (capacity >= amount) {
                return true;
            }
        }
        return capacity >= amount;
    }

    public int count(Inventory inventory, Predicate<ItemStack> matcher) {
        int total = 0;
        for (ItemStack slot : inventory.getStorageContents()) {
            if (matcher.test(slot)) {
                total += slot.getAmount();
            }
        }
        return total;
    }

    /**
     * Adds {@code amount} of {@code prototype}.
     *
     * @return the number of items that did not fit, which is zero whenever
     *         {@link #canFullyReceive} passed on the same tick
     */
    public int give(Inventory inventory, ItemStack prototype, int amount) {
        int maxStack = Math.max(1, prototype.getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();
        for (int remaining = amount; remaining > 0; ) {
            ItemStack stack = prototype.clone();
            int size = Math.min(remaining, maxStack);
            stack.setAmount(size);
            stacks.add(stack);
            remaining -= size;
        }
        Map<Integer, ItemStack> leftovers = inventory.addItem(stacks.toArray(ItemStack[]::new));

        int notAdded = 0;
        for (ItemStack leftover : leftovers.values()) {
            notAdded += leftover.getAmount();
        }
        return notAdded;
    }

    /**
     * Removes exactly {@code amount} matching items, or nothing at all.
     *
     * <p>The removal is computed against a detached copy and only written back once it is known to
     * succeed, so a shortfall discovered midway cannot leave the inventory half-drained.
     *
     * @return false if the inventory did not hold the full amount, in which case nothing was touched
     */
    public boolean removeExact(Inventory inventory, Predicate<ItemStack> matcher, int amount) {
        ItemStack[] contents = deepClone(inventory.getStorageContents());
        int remaining = amount;

        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            ItemStack stack = contents[slot];
            if (!matcher.test(stack)) {
                continue;
            }
            int take = Math.min(remaining, stack.getAmount());
            if (take >= stack.getAmount()) {
                contents[slot] = null;
            } else {
                stack.setAmount(stack.getAmount() - take);
            }
            remaining -= take;
        }

        if (remaining > 0) {
            return false;
        }
        inventory.setStorageContents(contents);
        return true;
    }

    /** A detached copy of the storage slots, used to undo a transaction that failed after mutating them. */
    public static ItemStack[] snapshot(Inventory inventory) {
        return deepClone(inventory.getStorageContents());
    }

    public static void restore(Inventory inventory, ItemStack[] snapshot) {
        inventory.setStorageContents(deepClone(snapshot));
    }

    private static ItemStack[] deepClone(ItemStack[] source) {
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] == null ? null : source[i].clone();
        }
        return copy;
    }

    /** {@code GOLDEN_CARROT} becomes {@code Golden Carrot}. */
    private static String titleCase(String materialName) {
        String[] words = materialName.toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder(materialName.length());
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
        }
        return out.toString();
    }
}
