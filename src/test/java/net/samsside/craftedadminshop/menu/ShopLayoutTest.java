package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.samsside.craftedadminshop.menu.ShopLayout.Button;
import org.junit.jupiter.api.Test;

class ShopLayoutTest {

    @Test
    void voteShopFiveEntriesInThreeRowsWithRoomForMore() {
        ShopLayout layout = ShopLayout.of(5, 0, false);

        assertEquals(3, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14), layout.entrySlots());
        assertEquals(Map.of(Button.CLOSE, 22), layout.bottom());
        for (int slot = 9; slot <= 17; slot++) {
            assertFalse(ShopLayout.frame(slot, layout.rows()), "no filler in the entry row: slot " + slot);
        }
        assertTrue(ShopLayout.frame(0, 3));
        assertTrue(ShopLayout.frame(26, 3));
    }

    @Test
    void aCentredShopOfFiveSitsInColumnsTwoToSix() {
        ShopLayout layout = ShopLayout.of(5, 0, false, true);

        assertEquals(3, layout.rows());
        assertEquals(List.of(11, 12, 13, 14, 15), layout.entrySlots());
        assertEquals(Map.of(Button.CLOSE, 22), layout.bottom());
    }

    @Test
    void aCentredShopFillsWholeRowsAndCentresTheLastOne() {
        assertEquals(List.of(12, 14), ShopLayout.of(2, 0, false, true).entrySlots());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 21, 22, 23),
                ShopLayout.of(10, 0, false, true).entrySlots());
        ShopLayout full = ShopLayout.of(30, 0, false, true);
        assertEquals(ShopLayout.contentSlots(4), full.entrySlots(), "a full page is the whole grid");
        assertEquals(List.of(12, 14), ShopLayout.of(30, 1, false, true).entrySlots(), "page 2: two, centred");
    }

    @Test
    void shardShopFourteenEntriesGetAnEmptyRowUnder() {
        ShopLayout layout = ShopLayout.of(14, 0, false);

        assertEquals(5, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25), layout.entrySlots());
        assertEquals(Map.of(Button.CLOSE, 40), layout.bottom());
        for (int slot = 27; slot <= 35; slot++) {
            assertFalse(ShopLayout.frame(slot, layout.rows()), "row 3 stays empty: slot " + slot);
        }
    }

    @Test
    void aFullRowAlwaysGetsOneMore() {
        assertEquals(1, ShopLayout.contentRows(0));
        assertEquals(1, ShopLayout.contentRows(6));
        assertEquals(2, ShopLayout.contentRows(7));
        assertEquals(2, ShopLayout.contentRows(13));
        assertEquals(3, ShopLayout.contentRows(14));
        assertEquals(4, ShopLayout.contentRows(27));
        assertEquals(4, ShopLayout.contentRows(28), "capped at 4: a page holds 28");
        assertEquals(4, ShopLayout.contentRows(121));
    }

    @Test
    void nineEntriesWrapLeftAligned() {
        ShopLayout layout = ShopLayout.of(9, 0, false);

        assertEquals(4, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20), layout.entrySlots());
    }

    @Test
    void lightingCategoryOnePageWithBackAndClose() {
        ShopLayout layout = ShopLayout.of(24, 0, true);

        assertEquals(6, layout.rows());
        assertEquals(1, layout.pages());
        assertEquals(24, layout.entrySlots().size());
        assertEquals(List.of(37, 38, 39), layout.entrySlots().subList(21, 24), "short last row left-aligned");
        assertEquals(Map.of(Button.BACK, 48, Button.CLOSE, 50), layout.bottom());
    }

    @Test
    void plushiesPageOverFivePagesWithArrowsBackAndClose() {
        List<Integer> grid = new ArrayList<>();
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                grid.add(row * 9 + col);
            }
        }
        ShopLayout first = ShopLayout.of(121, 0, true);
        assertEquals(6, first.rows());
        assertEquals(5, first.pages());
        assertEquals(grid, first.entrySlots());
        assertEquals(Map.of(Button.PREV, 47, Button.BACK, 48, Button.CLOSE, 50, Button.NEXT, 51), first.bottom());

        ShopLayout last = ShopLayout.of(121, 4, true);
        assertEquals(6, last.rows(), "every page of a category has the same height");
        assertEquals(112, last.firstIndex());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20), last.entrySlots());

        assertEquals(4, ShopLayout.of(121, 99, true).page(), "clamped");
    }

    @Test
    void pagedShopWithoutCategoriesHasNoBack() {
        assertEquals(Map.of(Button.PREV, 48, Button.CLOSE, 49, Button.NEXT, 50),
                ShopLayout.of(30, 0, false).bottom());
    }

    @Test
    void emptyCategoryStillHasOneContentRow() {
        ShopLayout layout = ShopLayout.of(0, 0, true);

        assertEquals(3, layout.rows());
        assertEquals(1, layout.pages());
        assertTrue(layout.entrySlots().isEmpty());
        assertEquals(Map.of(Button.BACK, 21, Button.CLOSE, 23), layout.bottom());
    }

    @Test
    void confirmAndPreviewRowsCentre() {
        assertEquals(List.of(12, 13, 14), ShopLayout.centredRow(1, 3));
        assertEquals(List.of(12, 14), ShopLayout.centredRow(1, 2));
        assertEquals(List.of(21, 23), ShopLayout.centredRow(2, 2));
        assertEquals(List.of(22), ShopLayout.centredRow(2, 1));
    }
}
