package net.samsside.craftedadminshop.limit;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LimitWindowTest {

    private final LimitWindow london = new LimitWindow(ZoneId.of("Europe/London"));

    private static Instant at(String iso) {
        return Instant.parse(iso);
    }

    @Test
    void dayWeekMonthBoundariesLondon() {
        // Wednesday 14 Jan 2026, 15:00 GMT (winter: London = UTC).
        Instant winter = at("2026-01-14T15:00:00Z");
        assertEquals(at("2026-01-14T00:00:00Z"), london.start(Period.DAY, winter));
        assertEquals(at("2026-01-15T00:00:00Z"), london.nextReset(Period.DAY, winter));
        assertEquals(at("2026-01-12T00:00:00Z"), london.start(Period.WEEK, winter), "Monday 12 Jan");
        assertEquals(at("2026-01-19T00:00:00Z"), london.nextReset(Period.WEEK, winter));
        assertEquals(at("2026-01-01T00:00:00Z"), london.start(Period.MONTH, winter));
        assertEquals(at("2026-02-01T00:00:00Z"), london.nextReset(Period.MONTH, winter));
        assertEquals(Instant.EPOCH, london.start(Period.TOTAL, winter));
        assertEquals(Instant.MAX, london.nextReset(Period.TOTAL, winter));

        // Sunday 29 Mar 2026, the BST change (01:00 GMT -> 02:00 BST). 12:00 BST = 11:00Z.
        Instant changeDay = at("2026-03-29T11:00:00Z");
        assertEquals(at("2026-03-29T00:00:00Z"), london.start(Period.DAY, changeDay), "midnight was still GMT");
        assertEquals(at("2026-03-29T23:00:00Z"), london.nextReset(Period.DAY, changeDay), "next midnight is BST");
        assertEquals(at("2026-03-23T00:00:00Z"), london.start(Period.WEEK, changeDay), "Monday 23 Mar, GMT");
        assertEquals(at("2026-03-29T23:00:00Z"), london.nextReset(Period.WEEK, changeDay), "Monday 30 Mar, BST");
        assertEquals(at("2026-03-01T00:00:00Z"), london.start(Period.MONTH, changeDay));
        assertEquals(at("2026-03-31T23:00:00Z"), london.nextReset(Period.MONTH, changeDay), "1 Apr 00:00 BST");

        // Sunday -> Monday week rollover: Sunday 23:59:59 BST is still last week, Monday 00:00 BST starts a new one.
        Instant sundayLate = at("2026-03-29T22:59:59Z");
        Instant mondayStart = at("2026-03-29T23:00:00Z");
        assertEquals(at("2026-03-23T00:00:00Z"), london.start(Period.WEEK, sundayLate));
        assertEquals(mondayStart, london.start(Period.WEEK, mondayStart));
        assertEquals(mondayStart, london.start(Period.DAY, mondayStart));
        assertEquals(at("2026-04-05T23:00:00Z"), london.nextReset(Period.WEEK, mondayStart), "Monday 6 Apr, BST");

        // Summer: 1 Jul 2026 00:30 BST is 30 Jun 23:30Z, but already July in London.
        Instant julyFirst = at("2026-06-30T23:30:00Z");
        assertEquals(at("2026-06-30T23:00:00Z"), london.start(Period.MONTH, julyFirst));
        assertEquals(at("2026-06-30T23:00:00Z"), london.start(Period.DAY, julyFirst));
        assertEquals(at("2026-06-28T23:00:00Z"), london.start(Period.WEEK, julyFirst), "Monday 29 Jun, BST");

        // Back to GMT on Sunday 25 Oct 2026: that day is 25 hours long.
        Instant octChange = at("2026-10-25T12:00:00Z");
        assertEquals(at("2026-10-24T23:00:00Z"), london.start(Period.DAY, octChange));
        assertEquals(at("2026-10-26T00:00:00Z"), london.nextReset(Period.DAY, octChange));
    }
}
