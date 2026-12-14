package net.samsside.craftedadminshop.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where everything goes in a shop menu (spec §7.1), as pure numbers so it can be tested without a server.
 * <ul>
 *   <li>rows = 2 + content rows; content rows = ceil(visible entries / 7), at least 1 and at most 4, so a long
 *       category is shown in pages of 28 and every page of it has the same height;</li>
 *   <li>entries fill columns 1–7 of the content rows from the top left, row by row; a short last row stays
 *       left-aligned (entries come and go, so they are not centred);</li>
 *   <li>row 0 holds the category buttons, centred, when the shop has 2 or more categories; otherwise the shop info
 *       button sits in its configured slot;</li>
 *   <li>the bottom row holds only the buttons that apply, centred: previous page and next page (both, whenever the
 *       category has more than one page; the one with nowhere to go is inert), the balance button (only when row 0
 *       holds categories) and close.</li>
 * </ul>
 *
 * @param rows          chest rows (3–6)
 * @param pages         pages in the category (at least 1)
 * @param page          the page shown, 0-based and clamped to the pages there are
 * @param firstIndex    index of the first visible entry on this page
 * @param entrySlots    one slot per entry on this page, in entry order
 * @param categorySlots one slot per category button, in category order; empty without a category row
 * @param infoSlot      the shop info button's slot, or -1 when row 0 holds categories
 * @param bottom        the bottom-row buttons that apply and their slots
 */
public record ShopLayout(int rows, int pages, int page, int firstIndex, List<Integer> entrySlots,
                         List<Integer> categorySlots, int infoSlot, Map<Button, Integer> bottom) {

    /** Entry columns per content row (columns 1–7; 0 and 8 are filler). */
    public static final int PER_ROW = 7;
    /** Most content rows a shop menu has. */
    public static final int MAX_CONTENT_ROWS = 4;
    /** Entries per page. */
    public static final int PER_PAGE = PER_ROW * MAX_CONTENT_ROWS;
    /** Most category buttons row 0 can hold. */
    public static final int MAX_CATEGORIES = 9;

    /** A bottom-row button. */
    public enum Button { PREV, INFO, CLOSE, NEXT }

    public ShopLayout {
        entrySlots = List.copyOf(entrySlots);
        categorySlots = List.copyOf(categorySlots);
        bottom = Collections.unmodifiableMap(new EnumMap<>(bottom));
    }

    /**
     * The layout of one page.
     *
     * @param visible       entries the viewer can see in the category
     * @param requestedPage 0-based page; clamped
     * @param categoryCount categories in the shop (a tab row needs 2 or more; more than 9 are cut to 9)
     * @param infoSlot      the configured info slot, used only without a tab row
     */
    public static ShopLayout of(int visible, int requestedPage, int categoryCount, int infoSlot) {
        int count = Math.max(0, visible);
        int contentRows = Math.max(1, Math.min(MAX_CONTENT_ROWS, (count + PER_ROW - 1) / PER_ROW));
        int rows = 2 + contentRows;
        int pages = Math.max(1, (count + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(0, Math.min(pages - 1, requestedPage));
        int first = page * PER_PAGE;
        int onPage = Math.max(0, Math.min(PER_PAGE, count - first));

        List<Integer> entrySlots = contentSlots(contentRows).subList(0, onPage);

        boolean tabs = categoryCount >= 2;
        List<Integer> categorySlots = tabs
                ? Centring.place(row(0), Math.min(MAX_CATEGORIES, categoryCount)) : List.of();

        List<Button> buttons = new ArrayList<>();
        if (pages > 1) {
            buttons.add(Button.PREV);
        }
        if (tabs) {
            buttons.add(Button.INFO);
        }
        buttons.add(Button.CLOSE);
        if (pages > 1) {
            buttons.add(Button.NEXT);
        }
        List<Integer> placed = centredRow(rows - 1, buttons.size());
        Map<Button, Integer> bottom = new EnumMap<>(Button.class);
        for (int i = 0; i < buttons.size(); i++) {
            bottom.put(buttons.get(i), placed.get(i));
        }
        return new ShopLayout(rows, pages, page, first, entrySlots, categorySlots, tabs ? -1 : infoSlot, bottom);
    }

    /** The slots of columns 1–7 of rows 1..contentRows, in reading order. */
    public static List<Integer> contentSlots(int contentRows) {
        List<Integer> out = new ArrayList<>();
        for (int r = 1; r <= contentRows; r++) {
            for (int c = 1; c <= PER_ROW; c++) {
                out.add(r * 9 + c);
            }
        }
        return out;
    }

    /** {@code count} buttons centred in chest row {@code row} by Sam's rule (1 → column 4; 2 → 3, 5; 3 → 3–5 …). */
    public static List<Integer> centredRow(int row, int count) {
        return Centring.place(row(row), Math.min(9, count));
    }

    /**
     * Named slots that share a slot with an earlier name, as {@code "a and b share slot N"}, in map order. Empty when
     * every slot is different.
     */
    public static List<String> collisions(Map<String, Integer> named) {
        Map<Integer, String> seen = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> slot : named.entrySet()) {
            String earlier = seen.putIfAbsent(slot.getValue(), slot.getKey());
            if (earlier != null) {
                out.add(earlier + " and " + slot.getKey() + " share slot " + slot.getValue());
            }
        }
        return out;
    }

    /** True when {@code slot} exists in a menu of {@code size} slots. */
    public static boolean fits(int slot, int size) {
        return slot >= 0 && slot < size;
    }

    private static List<Integer> row(int row) {
        List<Integer> out = new ArrayList<>(9);
        for (int c = 0; c < 9; c++) {
            out.add(row * 9 + c);
        }
        return out;
    }
}
