package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.samsside.craftedadminshop.shop.Category;
import net.samsside.craftedadminshop.shop.Shop;
import org.junit.jupiter.api.Test;

class ShopRouteTest {

    private static Shop shop(int categories) {
        List<Category> list = new ArrayList<>();
        for (int i = 0; i < categories; i++) {
            list.add(new Category("c" + i, "C" + i, "", i));
        }
        return new Shop("s", "S", "", List.of(), "money", "", 0, true, list, List.of());
    }

    @Test
    void noCategoriesShowTheOneGrid() {
        assertEquals(Optional.of(""), ShopRoute.of(shop(0), ""));
        assertEquals(Optional.of(""), ShopRoute.of(shop(0), "anything"));
        assertFalse(ShopRoute.hasPicker(shop(0)));
    }

    @Test
    void oneCategoryShowsItWithoutAPicker() {
        assertEquals(Optional.of("c0"), ShopRoute.of(shop(1), ""));
        assertEquals(Optional.of("c0"), ShopRoute.of(shop(1), "unknown"));
        assertFalse(ShopRoute.hasPicker(shop(1)), "no back button");
    }

    @Test
    void twoOrMoreCategoriesShowThePickerUnlessOneIsAsked() {
        Shop cosmetics = shop(7);
        assertTrue(ShopRoute.hasPicker(cosmetics));
        assertEquals(Optional.empty(), ShopRoute.of(cosmetics, ""));
        assertEquals(Optional.empty(), ShopRoute.of(cosmetics, "unknown"));
        assertEquals(Optional.of("c3"), ShopRoute.of(cosmetics, "c3"));
    }
}
