package net.samsside.craftedadminshop.limit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitCacheTest {

    private final UUID alice = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private final EntryKey sword = new EntryKey("example", "sword");
    private final EntryKey apple = new EntryKey("example", "apple");

    /** A clock the test moves by hand. */
    private static final class MovableClock extends Clock {
        final AtomicReference<Instant> now;

        MovableClock(Instant start) {
            this.now = new AtomicReference<>(start);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    }

    @Test
    void reservationsCountUntilReleased() {
        // Wednesday 15 Apr 2026, 22:00 BST.
        MovableClock clock = new MovableClock(Instant.parse("2026-04-15T21:00:00Z"));
        LimitCache cache = new LimitCache(new LimitWindow(ZoneId.of("Europe/London")), clock);

        assertFalse(cache.isReady(alice));
        Counts loaded = Counts.builder(clock.instant())
                .set(sword, Period.DAY, 1).set(sword, Period.WEEK, 2)
                .set(sword, Period.MONTH, 3).set(sword, Period.TOTAL, 4)
                .build();
        cache.load(alice, loaded);
        assertTrue(cache.isReady(alice));
        assertEquals(1, cache.count(alice, sword, Period.DAY));
        assertEquals(4, cache.count(alice, sword, Period.TOTAL));
        assertEquals(0, cache.count(alice, apple, Period.TOTAL));

        // A reservation counts in every period while the purchase is in flight...
        cache.reserve(alice, sword);
        cache.reserve(alice, sword);
        assertEquals(3, cache.count(alice, sword, Period.DAY));
        assertEquals(6, cache.count(alice, sword, Period.TOTAL));
        // ...and stops counting once released (refused / refunded).
        cache.release(alice, sword);
        assertEquals(2, cache.count(alice, sword, Period.DAY));
        // A committed reservation becomes a count.
        cache.commit(alice, sword);
        assertEquals(2, cache.count(alice, sword, Period.DAY));
        assertEquals(5, cache.count(alice, sword, Period.TOTAL));
        // Releasing more than was reserved never goes negative.
        cache.release(alice, sword);
        cache.release(alice, sword);
        assertEquals(2, cache.count(alice, sword, Period.DAY));

        // A reload replaces the loaded counts and keeps reservations in flight.
        cache.reserve(alice, apple);
        clock.now.set(Instant.parse("2026-04-15T21:30:00Z"));
        cache.load(alice, Counts.builder(clock.instant())
                .set(sword, Period.DAY, 2).set(sword, Period.TOTAL, 5).build());
        assertEquals(2, cache.count(alice, sword, Period.DAY), "the commit is in the reloaded rows, not counted twice");
        assertEquals(5, cache.count(alice, sword, Period.TOTAL));
        assertEquals(1, cache.count(alice, apple, Period.DAY), "the in-flight apple still counts");
        // An older load arriving late is ignored.
        cache.load(alice, Counts.builder(Instant.parse("2026-04-15T21:10:00Z")).build());
        assertEquals(2, cache.count(alice, sword, Period.DAY));
        cache.release(alice, apple);

        // Midnight London: today's count rolls over without a reload; the week's does not.
        cache.commit(alice, sword); // no reservation: still a purchase that landed
        assertEquals(3, cache.count(alice, sword, Period.DAY));
        clock.now.set(Instant.parse("2026-04-15T23:00:00Z")); // Thu 16 Apr 00:00 BST
        assertEquals(0, cache.count(alice, sword, Period.DAY));
        assertEquals(6, cache.count(alice, sword, Period.TOTAL));
        cache.commit(alice, sword);
        assertEquals(1, cache.count(alice, sword, Period.DAY));

        // Global counts work the same way.
        assertFalse(cache.isGlobalReady());
        cache.loadGlobal(Counts.builder(clock.instant()).set(sword, Period.TOTAL, 9).build());
        assertTrue(cache.isGlobalReady());
        cache.reserveGlobal(sword);
        assertEquals(10, cache.globalCount(sword, Period.TOTAL));
        cache.releaseGlobal(sword);
        assertEquals(9, cache.globalCount(sword, Period.TOTAL));
        cache.reserveGlobal(sword);
        cache.commitGlobal(sword);
        assertEquals(10, cache.globalCount(sword, Period.TOTAL));

        // Quit forgets the player.
        cache.forget(alice);
        assertFalse(cache.isReady(alice));
        assertEquals(0, cache.count(alice, sword, Period.TOTAL));
    }
}
