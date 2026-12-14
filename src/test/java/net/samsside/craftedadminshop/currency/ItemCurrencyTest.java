package net.samsside.craftedadminshop.currency;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemCurrencyTest {

    private static StackView currency(int slot, int amount) {
        return new StackView(slot, true, amount, true);
    }

    private static ItemCurrency.Take take(int slot, int amount) {
        return new ItemCurrency.Take(slot, amount);
    }

    @Test
    void exactAcrossStacks() {
        List<StackView> inv = List.of(currency(7, 64), currency(2, 10), currency(30, 64));
        assertEquals(138, ItemCurrency.count(inv));
        assertEquals(Optional.of(List.of(take(2, 10), take(7, 64), take(30, 26))), ItemCurrency.plan(inv, 100));
        assertEquals(Optional.of(List.of(take(2, 10), take(7, 64), take(30, 64))), ItemCurrency.plan(inv, 138),
                "exactly everything");
        assertEquals(Optional.of(List.of(take(2, 5))), ItemCurrency.plan(inv, 5), "lowest slot first, partial stack");
    }

    @Test
    void offhandLast() {
        List<StackView> inv = List.of(currency(ItemCurrency.OFFHAND_SLOT, 20), currency(35, 5), currency(0, 3));
        assertEquals(Optional.of(List.of(take(0, 3), take(35, 5))), ItemCurrency.plan(inv, 8),
                "storage covers it: off-hand untouched");
        assertEquals(Optional.of(List.of(take(0, 3), take(35, 5), take(ItemCurrency.OFFHAND_SLOT, 2))),
                ItemCurrency.plan(inv, 10));
    }

    @Test
    void ignoresArmourAndNonMatching() {
        List<StackView> inv = List.of(
                new StackView(36, true, 64, false),   // armour slot: never counted
                new StackView(1, false, 64, true),    // a lookalike that does not match
                new StackView(2, true, 0, true),      // empty
                new StackView(3, true, -4, true),     // nonsense amount
                currency(4, 6));
        assertEquals(6, ItemCurrency.count(inv));
        assertEquals(Optional.of(List.of(take(4, 6))), ItemCurrency.plan(inv, 6));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, 7));
    }

    @Test
    void notEnoughTakesNothing() {
        List<StackView> inv = List.of(currency(0, 64), currency(1, 35));
        assertEquals(99, ItemCurrency.count(inv));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, 100));
        assertEquals(Optional.empty(), ItemCurrency.plan(List.of(), 1));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, Long.MAX_VALUE));
    }

    @Test
    void zeroPriceTakesNothingAndNegativeIsRefused() {
        List<StackView> inv = List.of(currency(0, 64));
        assertEquals(Optional.of(List.of()), ItemCurrency.plan(inv, 0));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, -1));
    }

    @Test
    void aRepeatedSlotCountsOnce() {
        List<StackView> inv = List.of(currency(5, 10), currency(5, 10));
        assertEquals(10, ItemCurrency.count(inv));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, 15), "never plans more than the slot holds");
    }

    @Test
    void planIsUnmodifiableAndNullsAreRejected() {
        List<ItemCurrency.Take> plan = ItemCurrency.plan(List.of(currency(0, 5)), 2).orElseThrow();
        assertThrows(UnsupportedOperationException.class, () -> plan.add(take(1, 1)));
        assertEquals(0, ItemCurrency.count(null));
        assertEquals(Optional.empty(), ItemCurrency.plan(null, 1));
        assertTrue(ItemCurrency.plan(java.util.Arrays.asList(null, currency(1, 4)), 4).isPresent(),
                "a null view is skipped");
    }

    @Test
    void slotsOutsideStorageAndOffhandNeverCountEvenWhenFlagged() {
        List<StackView> inv = List.of(
                currency(36, 64),                     // boots, wrongly flagged as storage
                currency(39, 64),                     // helmet, wrongly flagged
                currency(41, 64),                     // beyond the player inventory
                currency(-1, 64),                     // nonsense slot
                currency(35, 2),                      // last storage slot: counts
                currency(ItemCurrency.OFFHAND_SLOT, 3));
        assertEquals(5, ItemCurrency.count(inv));
        assertEquals(Optional.of(List.of(take(35, 2), take(ItemCurrency.OFFHAND_SLOT, 3))), ItemCurrency.plan(inv, 5));
        assertEquals(Optional.empty(), ItemCurrency.plan(inv, 6), "armour stacks are never planned");
    }
}
