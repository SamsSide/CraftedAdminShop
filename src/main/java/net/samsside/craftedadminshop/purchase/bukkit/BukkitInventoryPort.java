package net.samsside.craftedadminshop.purchase.bukkit;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.currency.ItemCurrency;
import net.samsside.craftedadminshop.currency.StackView;
import net.samsside.craftedadminshop.integration.ItemRef;
import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import net.samsside.craftedadminshop.purchase.InventoryPort;
import net.samsside.craftedadminshop.purchase.SpaceCheck;
import net.samsside.craftedadminshop.shop.Grant;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link InventoryPort} over the online player's {@link PlayerInventory}. The only place the pipeline touches
 * {@link ItemStack}s. Main thread. Only top-level stacks are ever looked at: shulker boxes and bundles are stacks of
 * their own type, never their contents.
 */
public final class BukkitInventoryPort implements InventoryPort {

    private static final int ARMOUR_FIRST = 36;

    private final ItemsAdderSupport itemsAdder;
    private final Logger logger;
    /** Materials already reported as having no item form. */
    private final Set<Material> warnedNoItem = ConcurrentHashMap.newKeySet();

    public BukkitInventoryPort(ItemsAdderSupport itemsAdder, Logger logger) {
        this.itemsAdder = itemsAdder;
        this.logger = logger;
    }

    /** The stacks a {@link #take} removed. */
    private record TakenStacks(List<ItemStack> stacks, long units) implements Taken {
    }

    private static Player player(UUID id) {
        Player player = Bukkit.getPlayer(id);
        return player != null && player.isOnline() ? player : null;
    }

    // ---------------------------------------------------------------- item currency

    @Override
    public boolean currencyUsable(CurrencyDef currency) {
        Optional<ItemRef> ref = ItemRef.parse(currency.item());
        if (ref.isEmpty()) {
            return false;
        }
        return switch (ref.get()) {
            case ItemRef.MaterialRef material -> isItem(material.material());
            case ItemRef.ItemsAdderRef custom -> itemsAdder.ready() && itemsAdder.isItemLoaded(custom.namespacedId());
        };
    }

    /**
     * Matches the currency: the ItemsAdder id exactly, or the material with no custom name, item name, lore, item
     * model or custom model data (and not an ItemsAdder item).
     */
    private Predicate<ItemStack> matcher(CurrencyDef currency) {
        Optional<ItemRef> ref = ItemRef.parse(currency.item());
        if (ref.isEmpty()) {
            return stack -> false;
        }
        return switch (ref.get()) {
            case ItemRef.ItemsAdderRef custom -> stack -> !empty(stack)
                    && itemsAdder.customId(stack).filter(custom.namespacedId()::equals).isPresent();
            case ItemRef.MaterialRef material -> stack -> !empty(stack) && stack.getType() == material.material()
                    && plain(stack) && itemsAdder.customId(stack).isEmpty();
        };
    }

    @SuppressWarnings("deprecation") // hasCustomModelData: the legacy int form is still how old items carry it
    private static boolean plain(ItemStack stack) {
        if (!stack.hasItemMeta()) {
            return true;
        }
        ItemMeta meta = stack.getItemMeta();
        return !(meta.hasCustomName() || meta.hasDisplayName() || meta.hasItemName() || meta.hasLore()
                || meta.hasItemModel()
                || meta.hasCustomModelData() || meta.hasCustomModelDataComponent());
    }

    private static boolean empty(ItemStack stack) {
        return stack == null || stack.getType().isAir() || stack.getAmount() <= 0;
    }

    @Override
    public List<StackView> currencyViews(UUID id, CurrencyDef currency) {
        Player player = player(id);
        if (player == null) {
            return List.of();
        }
        Predicate<ItemStack> matches = matcher(currency);
        PlayerInventory inventory = player.getInventory();
        List<StackView> views = new ArrayList<>();
        ItemStack[] storage = inventory.getStorageContents();
        for (int slot = 0; slot < storage.length && slot < SpaceCheck.STORAGE_SLOTS; slot++) {
            views.add(view(slot, storage[slot], matches, true));
        }
        ItemStack[] armour = inventory.getArmorContents();
        for (int i = 0; i < armour.length; i++) {
            views.add(view(ARMOUR_FIRST + i, armour[i], matches, false));
        }
        views.add(view(ItemCurrency.OFFHAND_SLOT, inventory.getItemInOffHand(), matches, true));
        return views;
    }

    private static StackView view(int slot, ItemStack stack, Predicate<ItemStack> matches, boolean storageOrOffhand) {
        boolean match = !empty(stack) && matches.test(stack);
        return new StackView(slot, match, empty(stack) ? 0 : stack.getAmount(), storageOrOffhand);
    }

    @Override
    public Optional<Taken> take(UUID id, CurrencyDef currency, List<ItemCurrency.Take> takes) {
        Player player = player(id);
        if (player == null) {
            return Optional.empty();
        }
        PlayerInventory inventory = player.getInventory();
        Predicate<ItemStack> matches = matcher(currency);
        // Check every take first: all or nothing.
        for (ItemCurrency.Take take : takes) {
            int slot = take.slot();
            boolean payable = (slot >= 0 && slot < SpaceCheck.STORAGE_SLOTS) || slot == ItemCurrency.OFFHAND_SLOT;
            ItemStack stack = payable ? inventory.getItem(slot) : null;
            if (!payable || take.amount() <= 0 || empty(stack) || !matches.test(stack)
                    || stack.getAmount() < take.amount()) {
                return Optional.empty();
            }
        }
        List<ItemStack> removed = new ArrayList<>();
        long units = 0;
        for (ItemCurrency.Take take : takes) {
            ItemStack stack = inventory.getItem(take.slot());
            removed.add(stack.asQuantity(take.amount()));
            int left = stack.getAmount() - take.amount();
            inventory.setItem(take.slot(), left <= 0 ? null : stack.asQuantity(left));
            units += take.amount();
        }
        return Optional.of(new TakenStacks(List.copyOf(removed), units));
    }

    @Override
    public boolean giveBack(UUID id, Taken taken) {
        Player player = player(id);
        if (player == null || !(taken instanceof TakenStacks stacks)) {
            return false;
        }
        addOrDrop(player, stacks.stacks().stream().map(ItemStack::clone).toList());
        return true;
    }

    @Override
    public boolean giveCurrency(UUID id, CurrencyDef currency, long amount) {
        Player player = player(id);
        if (player == null || amount <= 0) {
            return false;
        }
        Optional<ItemStack> prototype = ItemRef.parse(currency.item()).flatMap(this::prototype);
        if (prototype.isEmpty()) {
            return false;
        }
        addOrDrop(player, split(prototype.get(), amount));
        return true;
    }

    // ---------------------------------------------------------------- item grants

    @Override
    public boolean itemAvailable(Grant.ItemGrant grant) {
        return prototype(grant).isPresent();
    }

    @Override
    public int missingSlots(UUID id, List<Grant.ItemGrant> items, int extraSlots, CurrencyDef currency,
                            List<ItemCurrency.Take> takesFirst) {
        Player player = player(id);
        if (player == null) {
            return Math.max(1, extraSlots);
        }
        List<ItemStack> prototypes = new ArrayList<>();
        List<SpaceCheck.Want> wants = new ArrayList<>();
        for (Grant.ItemGrant grant : items) {
            Optional<ItemStack> prototype = prototype(grant);
            if (prototype.isEmpty()) {
                return Integer.MAX_VALUE;   // can't be built: never "fits" (the availability check refuses first)
            }
            int kind = kindOf(prototypes, prototype.get());
            if (kind < 0) {
                prototypes.add(prototype.get());
                kind = prototypes.size() - 1;
            }
            wants.add(new SpaceCheck.Want(kind, grant.amount(), Math.max(1, prototype.get().getMaxStackSize())));
        }
        ItemStack[] storage = player.getInventory().getStorageContents();
        List<SpaceCheck.Slot> slots = new ArrayList<>();
        for (int i = 0; i < SpaceCheck.STORAGE_SLOTS; i++) {
            ItemStack stack = i < storage.length ? storage[i] : null;
            if (empty(stack)) {
                slots.add(new SpaceCheck.Slot(SpaceCheck.EMPTY, 0, 0));
            } else {
                int kind = kindOf(prototypes, stack);
                slots.add(new SpaceCheck.Slot(kind < 0 ? SpaceCheck.OTHER : kind, stack.getAmount(),
                        stack.getMaxStackSize()));
            }
        }
        if (currency != null && !takesFirst.isEmpty()) {
            slots = SpaceCheck.afterTakes(slots, takesFirst);
        }
        return SpaceCheck.missingSlots(slots, wants, extraSlots);
    }

    @Override
    public boolean give(UUID id, Grant.ItemGrant grant) {
        Player player = player(id);
        if (player == null) {
            return false;
        }
        Optional<ItemStack> prototype = prototype(grant);
        if (prototype.isEmpty()) {
            return false;
        }
        addOrDrop(player, split(prototype.get(), grant.amount()));
        return true;
    }

    // ---------------------------------------------------------------- helpers

    private static int kindOf(List<ItemStack> prototypes, ItemStack stack) {
        for (int i = 0; i < prototypes.size(); i++) {
            if (prototypes.get(i).isSimilar(stack)) {
                return i;
            }
        }
        return -1;
    }

    /** One unit of the grant's item, or empty when it can't be built now. */
    private Optional<ItemStack> prototype(Grant.ItemGrant grant) {
        if (grant.hasData()) {
            try {
                ItemStack stack = ItemStack.deserializeBytes(grant.itemData());
                return empty(stack) ? Optional.empty() : Optional.of(stack.asOne());
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "An item-data grant could not be decoded", e);
                return Optional.empty();
            }
        }
        return ItemRef.parse(grant.itemRef()).flatMap(this::prototype);
    }

    private Optional<ItemStack> prototype(ItemRef ref) {
        return switch (ref) {
            case ItemRef.ItemsAdderRef custom -> itemsAdder.create(custom.namespacedId(), 1);
            case ItemRef.MaterialRef material -> isItem(material.material())
                    ? Optional.of(ItemStack.of(material.material(), 1)) : Optional.empty();
        };
    }

    /**
     * {@link ItemRef} accepts any material name; one with no item form (water, a wall-only block) can't be held, paid
     * or given, so it makes the currency or grant unavailable, with one warning per material.
     */
    private boolean isItem(Material material) {
        if (material.isItem()) {
            return true;
        }
        if (warnedNoItem.add(material)) {
            logger.warning("material:" + material.name() + " has no item form; currencies and grants using it are "
                    + "unavailable.");
        }
        return false;
    }

    /** Fresh stacks of {@code amount} units, each at most the item's max stack size. */
    private static List<ItemStack> split(ItemStack prototype, long amount) {
        int max = Math.max(1, prototype.getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();
        long left = amount;
        while (left > 0) {
            int size = (int) Math.min(left, max);
            stacks.add(prototype.asQuantity(size));
            left -= size;
        }
        return stacks;
    }

    /** Adds to the storage like {@code addItem}; whatever doesn't fit drops at the player's feet. */
    private static void addOrDrop(Player player, Collection<ItemStack> stacks) {
        if (stacks.isEmpty()) {
            return;
        }
        Collection<ItemStack> leftover = player.getInventory().addItem(stacks.toArray(new ItemStack[0])).values();
        Location feet = player.getLocation();
        for (ItemStack stack : leftover) {
            if (!empty(stack)) {
                player.getWorld().dropItem(feet, stack);
            }
        }
    }
}
