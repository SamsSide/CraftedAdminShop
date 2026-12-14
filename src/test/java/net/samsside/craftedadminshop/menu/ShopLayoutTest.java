package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.samsside.craftedadminshop.menu.ShopLayout.Button;
import org.junit.jupiter.api.Test;

class ShopLayoutTest {

    @Test
    void fiveEntriesFillFromLeft() {
        ShopLayout layout = ShopLayout.of(5, 0, 0, 4);

        assertEquals(3, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14), layout.entrySlots());
        assertEquals(4, layout.infoSlot());
        assertTrue(layout.categorySlots().isEmpty());
    }

    @Test
    void nineEntriesWrapLeftAligned() {
        ShopLayout layout = ShopLayout.of(9, 0, 0, 4);

        assertEquals(4, layout.rows());
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20), layout.entrySlots());
    }

    @Test
    void thirtyEntriesPage() {
        ShopLayout first = ShopLayout.of(30, 0, 0, 4);
        List<Integer> grid = new ArrayList<>();
        for (int row = 1; row <= 4; row++) {
            for (int col = 1; col <= 7; col++) {
                grid.add(row * 9 + col);
            }
        }
        assertEquals(6, first.rows());
        assertEquals(2, first.pages());
        assertEquals(0, first.firstIndex());
        assertEquals(grid, first.entrySlots());

        ShopLayout second = ShopLayout.of(30, 1, 0, 4);
        assertEquals(6, second.rows(), "every page of a category has the same height");
        assertEquals(28, second.firstIndex());
        assertEquals(List.of(10, 11), second.entrySlots());

        ShopLayout clamped = ShopLayout.of(30, 9, 0, 4);
        assertEquals(1, clamped.page());
    }

    @Test
    void categoryRowCentred() {
        ShopLayout seven = ShopLayout.of(3, 0, 7, 4);
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7), seven.categorySlots());
        assertEquals(-1, seven.infoSlot(), "the info button moves to the bottom row");

        assertEquals(List.of(3, 5), ShopLayout.of(3, 0, 2, 4).categorySlots());
        assertTrue(ShopLayout.of(3, 0, 1, 4).categorySlots().isEmpty(), "one category is no tab row");
        assertEquals(9, ShopLayout.of(3, 0, 12, 4).categorySlots().size());
    }

    @Test
    void bottomRowCentred() {
        // one page, no categories: close alone in the middle of row 2
        assertEquals(Map.of(Button.CLOSE, 22), ShopLayout.of(5, 0, 0, 4).bottom());
        // one page with categories: balance and close, centre column empty
        assertEquals(Map.of(Button.INFO, 21, Button.CLOSE, 23), ShopLayout.of(5, 0, 3, 4).bottom());
        // two pages, no categories: prev, close, next
        assertEquals(Map.of(Button.PREV, 48, Button.CLOSE, 49, Button.NEXT, 50), ShopLayout.of(30, 0, 0, 4).bottom());
        // two pages with categories: four buttons, centre column empty
        assertEquals(Map.of(Button.PREV, 47, Button.INFO, 48, Button.CLOSE, 50, Button.NEXT, 51),
                ShopLayout.of(30, 1, 4, 4).bottom());
    }

    @Test
    void emptyCategoryStillHasOneContentRow() {
        ShopLayout layout = ShopLayout.of(0, 0, 3, 4);

        assertEquals(3, layout.rows());
        assertEquals(1, layout.pages());
        assertTrue(layout.entrySlots().isEmpty());
    }

    @Test
    void confirmAndPreviewRowsCentre() {
        assertEquals(List.of(12, 13, 14), ShopLayout.centredRow(1, 3));
        assertEquals(List.of(12, 14), ShopLayout.centredRow(1, 2));
        assertEquals(List.of(21, 23), ShopLayout.centredRow(2, 2));
        assertEquals(List.of(22), ShopLayout.centredRow(2, 1));
    }
}
