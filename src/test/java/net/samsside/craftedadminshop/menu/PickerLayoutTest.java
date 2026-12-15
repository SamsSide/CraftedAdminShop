package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PickerLayoutTest {

    @Test
    void cosmeticShopSevenCategoriesLikeTheOldMenu() {
        PickerLayout layout = PickerLayout.of(7, 4);

        assertEquals(3, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16), layout.categorySlots());
        assertEquals(4, layout.infoSlot());
        assertEquals(22, layout.closeSlot());
    }

    @Test
    void fewCategoriesAreCentred() {
        assertEquals(List.of(12, 14), PickerLayout.of(2, 4).categorySlots());
        assertEquals(List.of(12, 13, 14), PickerLayout.of(3, 4).categorySlots());
        assertEquals(List.of(10, 11, 12, 14, 15, 16), PickerLayout.of(6, 4).categorySlots());
    }

    @Test
    void moreThanOneRowFillsWholeRowsThenCentresTheLast() {
        PickerLayout layout = PickerLayout.of(10, 4);

        assertEquals(4, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 21, 22, 23), layout.categorySlots());
        assertEquals(31, layout.closeSlot());
    }

    @Test
    void cappedAtFourRows() {
        PickerLayout layout = PickerLayout.of(40, 4);

        assertEquals(6, layout.rows());
        assertEquals(PickerLayout.MAX_CATEGORIES, layout.categorySlots().size());
        assertEquals(49, layout.closeSlot());
    }
}
