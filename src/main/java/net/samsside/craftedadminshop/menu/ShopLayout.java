package net.samsside.craftedadminshop.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where everything goes in a shop's item menu (spec 2.1 §2.3), as pure numbers so it can be tested without a server.
 * <ul>
 *   <li>rows = 2 + content rows; content rows = ceil((visible entries + 1) / 7), at least 1 and at most 4, so a
 *       category that fits on one page always has a free slot where another item could go, and a long category is
 *       shown in pages of 28 that all have the same height;</li>
 *   <li>entries fill columns 1–7 of the content rows from the top left, row by row; a short last row stays
 *       left-aligned (entries come and go, so they are not centred). A shop with {@code layout: centred} is a
 *       fixed set instead: whole rows fill in reading order and the last, short row is centred
 *       ({@link Centring}, so 5 entries take columns 2–6);</li>
 *   <li>the content rows hold no filler at all: only the top and bottom rows are framed ({@link #frame});</li>
 *   <li>row 0 holds the info button (its slot comes from menus.yml);</li>
 *   <li>the bottom row holds only the buttons that apply, centred, in this order: previous page, back (to the
 *       category picker, only when the shop has one), close, next page. The arrows show whenever the category has
 *       more than one page; the one with nowhere to go is inert.</li>
 * </ul>
 *
 * @param rows       chest rows (3–6)
 * @param pages      pages in the category (at least 1)
 * @param page       the page shown, 0-based and clamped to the pages there are
 * @param firstIndex index of the first visible entry on this page
 * @param entrySlots one slot per entry on this page, in entry order
 * @param bottom     the bottom-row buttons that apply and their slots
 */
public record ShopLayout(int rows, int pages, int page, int firstIndex, List<Integer> entrySlots,
                         Map<Button, Integer> bottom) {

    /** Entry columns per content row (columns 1–7). */
    public static final int PER_ROW = 7;
    /** Most content rows a shop menu has. */
    public static final int MAX_CONTENT_ROWS = 4;
    /** Entries per page. */
    public static final int PER_PAGE = PER_ROW * MAX_CONTENT_ROWS;

    /** A bottom-row button, in left-to-right order. */
    public enum Button { PREV, BACK, CLOSE, NEXT }

    public ShopLayout {
        entrySlots = List.copyOf(entrySlots);
        bottom = Collections.unmodifiableMap(new EnumMap<>(bottom));
    }

    /**
     * The layout of one page.
     *
     * @param visible       entries the viewer can see in the category
     * @param requestedPage 0-based page; clamped
     * @param back          true when the shop has a category picker to go back to
     */
    public static ShopLayout of(int visible, int requestedPage, boolean back) {
        return of(visible, requestedPage, back, false);
    }

    /**
     * The layout of one page.
     *
     * @param visible       entries the viewer can see in the category
     * @param requestedPage 0-based page; clamped
     * @param back          true when the shop has a category picker to go back to
     * @param centred       true for a {@code layout: centred} shop: the page's short last row is centred
     */
    public static ShopLayout of(int visible, int requestedPage, boolean back, boolean centred) {
        int count = Math.max(0, visible);
        int contentRows = contentRows(count);
        int rows = 2 + contentRows;
        int pages = Math.max(1, (count + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(0, Math.min(pages - 1, requestedPage));
        int first = page * PER_PAGE;
        int onPage = Math.max(0, Math.min(PER_PAGE, count - first));

        List<Integer> entrySlots = centred
                ? Centring.place(contentSlots(contentRows), onPage)
                : contentSlots(contentRows).subList(0, onPage);

        List<Button> buttons = new ArrayList<>();
        if (pages > 1) {
            buttons.add(Button.PREV);
        }
        if (back) {
            buttons.add(Button.BACK);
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
        return new ShopLayout(rows, pages, page, first, entrySlots, bottom);
    }

    /** Content rows for {@code count} entries: room for one more, at least 1, at most {@link #MAX_CONTENT_ROWS}. */
    static int contentRows(int count) {
        return Math.max(1, Math.min(MAX_CONTENT_ROWS, (Math.max(0, count) + 1 + PER_ROW - 1) / PER_ROW));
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

    /** True for a slot of the top or bottom row of a {@code rows}-row menu: the only rows that get filler. */
    public static boolean frame(int slot, int rows) {
        return slot < 9 || slot >= (rows - 1) * 9;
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
