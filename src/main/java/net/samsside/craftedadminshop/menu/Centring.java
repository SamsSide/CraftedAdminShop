package net.samsside.craftedadminshop.menu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a list of things goes in a menu's allowed slots so that a short list sits centred in its 9-column row.
 * The one rule every shop menu shares (spec §7, the same rule as CraftedAuction's {@code core/Centring}):
 * <ul>
 *   <li>odd counts centre exactly on column 4: 1 → 4; 3 → 3,4,5; 5 → 2–6; 7 → 1–7; 9 → 0–8;</li>
 *   <li>even counts are symmetric with column 4 left empty: 2 → 3,5; 4 → 2,3,5,6; 6 → 1,2,3,5,6,7;
 *       8 → 0–3,5–8;</li>
 *   <li>a list longer than one row fills whole rows in reading order and centres only its last row;</li>
 *   <li>a paired row (say a label under each icon) takes the same columns ({@link #pair}).</li>
 * </ul>
 * The allowed slots come from menus.yml and are never left: when a row of allowed slots does not hold every column
 * the rule wants (a spaced row such as 10, 12, 14, 16), the row is centred by position within its own slots instead.
 */
public final class Centring {

    /** The centre column of a chest row. */
    public static final int CENTRE = 4;

    private Centring() {
    }

    /** The columns (0–8) the rule gives {@code count} items in one full row; empty outside 1..9. */
    public static List<Integer> columns(int count) {
        List<Integer> out = new ArrayList<>();
        if (count < 1 || count > 9) {
            return out;
        }
        if (count % 2 == 1) {
            for (int c = CENTRE - count / 2; c <= CENTRE + count / 2; c++) {
                out.add(c);
            }
        } else {
            int half = count / 2;
            for (int c = CENTRE - half; c < CENTRE; c++) {
                out.add(c);
            }
            for (int c = CENTRE + 1; c <= CENTRE + half; c++) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * The slots {@code count} items fill, in order, out of {@code allowed} (the menu's slot list, in its own order).
     * Whole rows of allowed slots fill first; the last, short row is centred. A count above the allowed size is
     * capped; zero or less gives an empty list.
     */
    public static List<Integer> place(List<Integer> allowed, int count) {
        List<Integer> out = new ArrayList<>();
        if (allowed == null || allowed.isEmpty() || count <= 0) {
            return out;
        }
        int left = Math.min(count, allowed.size());
        for (List<Integer> row : rows(allowed)) {
            if (left <= 0) {
                break;
            }
            if (left >= row.size()) {
                out.addAll(row);
                left -= row.size();
            } else {
                out.addAll(centreInRow(row, left));
                left = 0;
            }
        }
        return out;
    }

    /** The slots one row below (positive) or above (negative) each placed slot: the same columns, for a paired row. */
    public static List<Integer> pair(List<Integer> placed, int rowsDown) {
        List<Integer> out = new ArrayList<>(placed.size());
        for (int slot : placed) {
            out.add(slot + rowsDown * 9);
        }
        return out;
    }

    /** The allowed slots grouped by chest row, rows in first-seen order, each row in column order. */
    static List<List<Integer>> rows(List<Integer> allowed) {
        Map<Integer, List<Integer>> byRow = new LinkedHashMap<>();
        for (int slot : allowed) {
            List<Integer> row = byRow.computeIfAbsent(Math.floorDiv(slot, 9), r -> new ArrayList<>());
            if (!row.contains(slot)) {
                row.add(slot);
            }
        }
        List<List<Integer>> out = new ArrayList<>();
        for (List<Integer> row : byRow.values()) {
            row.sort(Integer::compare);
            out.add(row);
        }
        return out;
    }

    /** {@code k} slots out of one row's allowed slots (fewer than the row holds), centred. */
    private static List<Integer> centreInRow(List<Integer> row, int k) {
        int base = Math.floorDiv(row.get(0), 9) * 9;
        List<Integer> wanted = new ArrayList<>();
        for (int column : columns(k)) {
            wanted.add(base + column);
        }
        if (row.containsAll(wanted)) {
            return wanted;
        }
        // the row does not hold the rule's columns: centre by position within the row's own slots
        int m = row.size();
        List<Integer> out = new ArrayList<>();
        if ((m - k) % 2 == 0 || k % 2 == 1) {
            int start = (m - k) / 2; // an odd count in an even row has no exact centre: it leans left by half a slot
            for (int i = start; i < start + k; i++) {
                out.add(row.get(i));
            }
        } else {
            int mid = m / 2; // even count, odd row: leave the middle slot empty
            for (int i = mid - k / 2; i < mid; i++) {
                out.add(row.get(i));
            }
            for (int i = mid + 1; i <= mid + k / 2; i++) {
                out.add(row.get(i));
            }
        }
        return out;
    }
}
