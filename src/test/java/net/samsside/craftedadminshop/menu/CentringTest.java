package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CentringTest {

    private static final List<Integer> FULL_ROW = range(18, 26);      // a whole 9-wide row
    private static final List<Integer> SEVEN_ROW = range(37, 43);     // columns 1-7
    private static final List<Integer> GRID = List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43);

    @ParameterizedTest(name = "{0} item(s) -> columns {1}")
    @CsvSource(delimiter = ';', value = {
            "1; 4",
            "2; 3 5",
            "3; 3 4 5",
            "4; 2 3 5 6",
            "5; 2 3 4 5 6",
            "6; 1 2 3 5 6 7",
            "7; 1 2 3 4 5 6 7",
            "8; 0 1 2 3 5 6 7 8",
            "9; 0 1 2 3 4 5 6 7 8"})
    void eachCountOneToNineCentresInAFullRow(int count, String columns) {
        List<Integer> expected = cols(columns);
        assertEquals(expected, Centring.columns(count));
        assertEquals(expected.stream().map(c -> 18 + c).toList(), Centring.place(FULL_ROW, count));
    }

    @Test
    void columnsAreSymmetricAboutTheCentre() {
        for (int k = 1; k <= 9; k++) {
            List<Integer> c = Centring.columns(k);
            assertEquals(k, c.size());
            for (int col : c) {
                assertTrue(c.contains(8 - col), "count " + k + " column " + col + " has no mirror");
            }
            assertEquals(k % 2 == 1, c.contains(Centring.CENTRE), "count " + k);
        }
    }

    @Test
    void aSevenWideRowTakesTheSameColumns() {
        assertEquals(List.of(40), Centring.place(SEVEN_ROW, 1));
        assertEquals(List.of(39, 41), Centring.place(SEVEN_ROW, 2));
        assertEquals(List.of(38, 39, 41, 42), Centring.place(SEVEN_ROW, 4));
        assertEquals(List.of(37, 38, 39, 41, 42, 43), Centring.place(SEVEN_ROW, 6));
        assertEquals(SEVEN_ROW, Centring.place(SEVEN_ROW, 7));
        assertEquals(SEVEN_ROW, Centring.place(SEVEN_ROW, 12), "capped at the allowed slots");
    }

    @Test
    void aLongListFillsWholeRowsAndCentresOnlyTheLastRow() {
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 21, 22, 23), Centring.place(GRID, 10));
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 29, 30, 32, 33),
                Centring.place(GRID, 18));
        assertEquals(GRID.subList(0, 14), Centring.place(GRID, 14), "two exactly full rows");
        assertEquals(GRID, Centring.place(GRID, 28));
    }

    @Test
    void nineEntriesInColumnsOneToSevenFillRowOneAndCentreTwoInRowTwo() {
        List<Integer> twoRows = List.of(10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25);
        assertEquals(List.of(10, 11, 12, 13, 14, 15, 16, 21, 23), Centring.place(twoRows, 9));
    }

    @Test
    void nothingToPlaceGivesNoSlots() {
        assertEquals(List.of(), Centring.place(FULL_ROW, 0));
        assertEquals(List.of(), Centring.place(FULL_ROW, -3));
        assertEquals(List.of(), Centring.place(List.of(), 4));
        assertEquals(List.of(), Centring.columns(0));
        assertEquals(List.of(), Centring.columns(10));
    }

    @Test
    void aSpacedRowCentresWithinItsOwnSlots() {
        List<Integer> spaced = List.of(10, 12, 14, 16); // columns 1, 3, 5, 7: the rule's columns are not there
        assertEquals(List.of(12, 14), Centring.place(spaced, 2));
        assertEquals(spaced, Centring.place(spaced, 4));
        List<Integer> three = List.of(20, 22, 24);
        assertEquals(List.of(22), Centring.place(three, 1));
        assertEquals(List.of(20, 24), Centring.place(three, 2), "even count in an odd row skips the middle");
    }

    @Test
    void aPairedRowStaysAlignedColumnForColumn() {
        for (int k = 1; k <= 7; k++) {
            List<Integer> icons = Centring.place(SEVEN_ROW, k);
            List<Integer> labels = Centring.pair(icons, -1);
            assertEquals(icons.size(), labels.size());
            for (int i = 0; i < icons.size(); i++) {
                assertEquals(icons.get(i) % 9, labels.get(i) % 9, "count " + k + " item " + i);
                assertEquals(icons.get(i) - 9, labels.get(i));
            }
        }
        assertEquals(List.of(48, 50), Centring.pair(Centring.place(range(36, 44), 2), 1));
    }

    @Test
    void allowedSlotsInAnyOrderAreReadRowByRow() {
        assertEquals(List.of(21, 22, 23), Centring.place(List.of(25, 24, 23, 22, 21, 20, 19), 3));
    }

    private static List<Integer> range(int from, int to) {
        return IntStream.rangeClosed(from, to).boxed().toList();
    }

    private static List<Integer> cols(String s) {
        return java.util.Arrays.stream(s.trim().split("\\s+")).map(Integer::parseInt).toList();
    }
}
