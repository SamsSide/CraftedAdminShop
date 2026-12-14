package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.currency.ItemCurrency;
import net.samsside.craftedadminshop.currency.StackView;
import net.samsside.craftedadminshop.shop.Grant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The player's inventory as the pipeline sees it, by UUID, with no {@code ItemStack} crossing the port: item
 * currencies are {@link StackView}s and {@link ItemCurrency.Take}s, item grants are {@link Grant.ItemGrant}s, and the
 * stacks taken for a purchase are an opaque {@link Taken}. Main thread only. An offline player has no inventory:
 * views are empty and every change answers false / empty without doing anything.
 */
public interface InventoryPort {

    /** The exact stacks removed by {@link #take}, kept so a refund gives back the very same items. */
    interface Taken {
        /** Units of the currency removed. */
        long units();
    }

    /** True when the currency's item can be recognised now (a material, or ItemsAdder present and loaded). */
    boolean currencyUsable(CurrencyDef currency);

    /**
     * Every storage slot (0–35) and the off-hand (40) flagged {@code storageOrOffhand = true}, armour (36–39)
     * flagged false; {@code matches} is the currency's matcher (ItemsAdder id, or an unmodified material).
     */
    List<StackView> currencyViews(UUID player, CurrencyDef currency);

    /**
     * Removes exactly the takes, all or nothing: every slot is re-checked (still the currency, still holds the
     * amount) before anything changes. Empty when offline or any check fails (nothing taken).
     */
    Optional<Taken> take(UUID player, CurrencyDef currency, List<ItemCurrency.Take> takes);

    /** Puts taken stacks back, overflow dropped at the player's feet. False when offline (nothing given). */
    boolean giveBack(UUID player, Taken taken);

    /**
     * Gives {@code amount} fresh units of an item currency (a staff refund), overflow dropped at the feet. False when
     * offline or the item can't be built (nothing given).
     */
    boolean giveCurrency(UUID player, CurrencyDef currency, long amount);

    /** True when the grant's item can be built now (ItemsAdder item registered, {@code item-data} decodes). */
    boolean itemAvailable(Grant.ItemGrant grant);

    /**
     * Free storage slots the purchase is short of (0 = it fits): the item grants stacked onto a copy of the storage
     * contents the way {@code addItem} would, after removing {@code takesFirst} (the item-currency payment, which can
     * free a slot), plus {@code extraSlots} empty slots for command grants. Offline counts as not fitting.
     *
     * @param currency   the item currency being paid, or null when the purchase isn't paid in items
     * @param takesFirst the payment plan, or an empty list
     */
    int missingSlots(UUID player, List<Grant.ItemGrant> items, int extraSlots, CurrencyDef currency,
                     List<ItemCurrency.Take> takesFirst);

    /**
     * Adds the grant's items (split into stacks), overflow dropped at the feet. All or nothing on building: if any
     * stack can't be built nothing is added. False when offline or unbuildable.
     */
    boolean give(UUID player, Grant.ItemGrant grant);
}
