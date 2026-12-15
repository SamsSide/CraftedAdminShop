package net.samsside.craftedadminshop.menu;

import java.util.List;

/**
 * Where everything goes in a shop's category picker (spec 2.1 §2.2), as pure numbers. The categories are a small fixed
 * set, so they are centred: they fill columns 1–7 of the content rows, whole rows first, the last row centred by Sam's
 * rule (seven categories → 10–16). Rows = 2 + ceil(categories / 7), at most 4 content rows. The info button sits in its
 * configured top-row slot and close is centred in the bottom row. Only the top and bottom rows get filler.
 *
 * @param rows          chest rows (3–6)
 * @param categorySlots one slot per category shown, in category order
 * @param infoSlot      the configured info slot
 * @param closeSlot     the close button's slot
 */
public record PickerLayout(int rows, List<Integer> categorySlots, int infoSlot, int closeSlot) {

    /** Most categories a picker shows. */
    public static final int MAX_CATEGORIES = ShopLayout.PER_PAGE;

    public PickerLayout {
        categorySlots = List.copyOf(categorySlots);
    }

    /**
     * @param categories categories in the shop (more than {@link #MAX_CATEGORIES} are cut)
     * @param infoSlot   the configured info slot
     */
    public static PickerLayout of(int categories, int infoSlot) {
        int shown = Math.max(0, Math.min(MAX_CATEGORIES, categories));
        int contentRows = Math.max(1, Math.min(ShopLayout.MAX_CONTENT_ROWS,
                (shown + ShopLayout.PER_ROW - 1) / ShopLayout.PER_ROW));
        int rows = 2 + contentRows;
        List<Integer> slots = Centring.place(ShopLayout.contentSlots(contentRows), shown);
        int close = ShopLayout.centredRow(rows - 1, 1).get(0);
        return new PickerLayout(rows, slots, infoSlot, close);
    }
}
