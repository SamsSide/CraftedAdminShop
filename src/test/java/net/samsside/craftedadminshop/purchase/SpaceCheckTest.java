package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.currency.ItemCurrency;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpaceCheckTest {

    private static List<SpaceCheck.Slot> full(SpaceCheck.Slot fill) {
        List<SpaceCheck.Slot> slots = new ArrayList<>();
        for (int i = 0; i < SpaceCheck.STORAGE_SLOTS; i++) {
            slots.add(fill);
        }
        return slots;
    }

    private static final SpaceCheck.Slot OTHER = new SpaceCheck.Slot(SpaceCheck.OTHER, 1, 64);
    private static final SpaceCheck.Slot EMPTY = new SpaceCheck.Slot(SpaceCheck.EMPTY, 0, 0);

    @Test
    void topsUpSimilarStacksBeforeUsingEmptySlots() {
        List<SpaceCheck.Slot> slots = full(OTHER);
        slots.set(4, new SpaceCheck.Slot(0, 60, 64));
        assertEquals(0, SpaceCheck.missingSlots(slots, List.of(new SpaceCheck.Want(0, 4, 64)), 0));
        assertEquals(1, SpaceCheck.missingSlots(slots, List.of(new SpaceCheck.Want(0, 5, 64)), 0));
    }

    @Test
    void bigGrantsNeedOneSlotPerMaxStack() {
        List<SpaceCheck.Slot> slots = full(OTHER);
        slots.set(0, EMPTY);
        slots.set(1, EMPTY);
        assertEquals(0, SpaceCheck.missingSlots(slots, List.of(new SpaceCheck.Want(0, 128, 64)), 0));
        assertEquals(1, SpaceCheck.missingSlots(slots, List.of(new SpaceCheck.Want(0, 129, 64)), 0));
        assertEquals(2, SpaceCheck.missingSlots(slots, List.of(new SpaceCheck.Want(0, 2, 1)), 2),
                "unstackables take a slot each, and the command grant's slots come after");
    }

    @Test
    void twoGrantsOfTheSameItemShareAPartialStack() {
        List<SpaceCheck.Slot> slots = full(OTHER);
        slots.set(0, EMPTY);
        assertEquals(0, SpaceCheck.missingSlots(slots,
                List.of(new SpaceCheck.Want(0, 10, 64), new SpaceCheck.Want(0, 20, 64)), 0));
    }

    @Test
    void aPaymentThatEmptiesASlotFreesIt() {
        List<SpaceCheck.Slot> slots = full(OTHER);
        slots.set(7, new SpaceCheck.Slot(SpaceCheck.OTHER, 5, 64));
        List<SpaceCheck.Want> wants = List.of(new SpaceCheck.Want(0, 1, 64));
        assertEquals(1, SpaceCheck.missingSlots(slots, wants, 0));
        assertEquals(1, SpaceCheck.missingSlots(SpaceCheck.afterTakes(slots, List.of(new ItemCurrency.Take(7, 4))),
                wants, 0), "a partial payment frees nothing");
        assertEquals(0, SpaceCheck.missingSlots(SpaceCheck.afterTakes(slots, List.of(new ItemCurrency.Take(7, 5))),
                wants, 0));
        assertEquals(1, SpaceCheck.missingSlots(SpaceCheck.afterTakes(slots,
                List.of(new ItemCurrency.Take(ItemCurrency.OFFHAND_SLOT, 5))), wants, 0), "the off-hand is not storage");
    }
}
