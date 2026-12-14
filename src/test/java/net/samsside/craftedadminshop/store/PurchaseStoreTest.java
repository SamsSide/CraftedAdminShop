package net.samsside.craftedadminshop.store;

import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.limit.Period;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseStoreTest {

    private static final ZoneId LONDON = ZoneId.of("Europe/London");
    /** Wednesday 15 April 2026, 12:00 BST. */
    private static final Instant NOW = Instant.parse("2026-04-15T11:00:00Z");

    private TempDb temp;
    private PurchaseStore store;
    private final UUID alice = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private final UUID bob = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private final EntryKey sword = new EntryKey("example", "sword");
    private final EntryKey apple = new EntryKey("example", "apple");

    @BeforeEach
    void setUp() throws Exception {
        temp = TempDb.open("purchases");
        store = new PurchaseStore(temp.db, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() throws Exception {
        temp.close();
    }

    private long insert(UUID player, EntryKey key, PurchaseStatus status, Instant at) throws Exception {
        PurchaseRow row = PurchaseRow.create(player, "Player" + player.toString().charAt(35), key.shop(), key.entry(),
                "Sword", "money", 5, status, null, at.toEpochMilli());
        return store.insert(row).get(5, TimeUnit.SECONDS);
    }

    @Test
    void insertAndHistoryNewestFirst() throws Exception {
        long first = insert(alice, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(300));
        long second = insert(alice, apple, PurchaseStatus.PENDING, NOW.minusSeconds(200));
        long third = insert(alice, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(100));
        insert(bob, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(50));

        assertTrue(first > 0 && second > first && third > second, "ids are assigned in order");

        List<PurchaseRow> page1 = store.history(alice, 1, 2).get(5, TimeUnit.SECONDS);
        assertEquals(List.of(third, second), page1.stream().map(PurchaseRow::id).toList());
        List<PurchaseRow> page2 = store.history(alice, 2, 2).get(5, TimeUnit.SECONDS);
        assertEquals(List.of(first), page2.stream().map(PurchaseRow::id).toList());
        assertEquals(3, store.count(alice).get(5, TimeUnit.SECONDS));

        PurchaseRow read = store.get(second).get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals(alice, read.playerUuid());
        assertEquals("example", read.shopId());
        assertEquals("apple", read.entryId());
        assertEquals("money", read.currencyId());
        assertEquals(5, read.price());
        assertEquals(PurchaseStatus.PENDING, read.status());
        assertTrue(read.countsLimit());
        assertEquals(NOW.minusSeconds(200).toEpochMilli(), read.createdAt());

        store.updateStatus(second, PurchaseStatus.COMPLETE, "granted: item").get(5, TimeUnit.SECONDS);
        PurchaseRow updated = store.get(second).get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals(PurchaseStatus.COMPLETE, updated.status());
        assertEquals("granted: item", updated.detail());
        assertEquals(NOW.toEpochMilli(), updated.updatedAt());

        assertEquals(Optional.empty(), store.get(9999).get(5, TimeUnit.SECONDS));
    }

    @Test
    void countsOnlyCountingStatuses() throws Exception {
        LimitWindow window = new LimitWindow(LONDON);
        for (PurchaseStatus status : PurchaseStatus.values()) {
            insert(alice, sword, status, NOW.minusSeconds(60));
        }
        // Before today (00:00 BST on 15 Apr = 23:00Z on 14 Apr) but inside this week (Mon 13 Apr).
        insert(alice, sword, PurchaseStatus.COMPLETE, Instant.parse("2026-04-14T22:30:00Z"));
        // Last month.
        insert(alice, sword, PurchaseStatus.COMPLETE, Instant.parse("2026-03-20T12:00:00Z"));
        insert(bob, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(60));

        Counts mine = store.countsForPlayer(alice, List.of(sword, apple), window, NOW).get(5, TimeUnit.SECONDS);
        // PENDING, CHARGED, COMPLETE, REVIEW count; REFUNDED and FAILED do not.
        assertEquals(4, mine.get(sword, Period.DAY));
        assertEquals(5, mine.get(sword, Period.WEEK));
        assertEquals(5, mine.get(sword, Period.MONTH));
        assertEquals(6, mine.get(sword, Period.TOTAL));
        assertEquals(0, mine.get(apple, Period.TOTAL));
        assertEquals(NOW, mine.asOf());

        Counts global = store.globalCounts(List.of(sword), window, NOW).get(5, TimeUnit.SECONDS);
        assertEquals(5, global.get(sword, Period.DAY));
        assertEquals(7, global.get(sword, Period.TOTAL));
    }

    @Test
    void resetLimitsStopsCounting() throws Exception {
        LimitWindow window = new LimitWindow(LONDON);
        long kept = insert(alice, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(60));
        insert(alice, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(30));
        insert(alice, apple, PurchaseStatus.COMPLETE, NOW.minusSeconds(30));
        insert(bob, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(30));

        assertEquals(2, store.resetLimits(alice, "example", "sword").get(5, TimeUnit.SECONDS));

        Counts mine = store.countsForPlayer(alice, List.of(sword, apple), window, NOW).get(5, TimeUnit.SECONDS);
        assertEquals(0, mine.get(sword, Period.TOTAL));
        assertEquals(1, mine.get(apple, Period.TOTAL));
        Counts global = store.globalCounts(List.of(sword), window, NOW).get(5, TimeUnit.SECONDS);
        assertEquals(1, global.get(sword, Period.TOTAL), "only bob's purchase still counts");

        // History is kept.
        assertEquals(3, store.count(alice).get(5, TimeUnit.SECONDS));
        PurchaseRow row = store.get(kept).get(5, TimeUnit.SECONDS).orElseThrow();
        assertFalse(row.countsLimit());
        assertEquals(PurchaseStatus.COMPLETE, row.status());
        // A second reset finds nothing left to stop.
        assertEquals(0, store.resetLimits(alice, "example", "sword").get(5, TimeUnit.SECONDS));
    }

    @Test
    void staleRowsBecomeReview() throws Exception {
        long pending = insert(alice, sword, PurchaseStatus.PENDING, NOW.minusSeconds(60));
        long charged = insert(alice, sword, PurchaseStatus.CHARGED, NOW.minusSeconds(60));
        long complete = insert(alice, sword, PurchaseStatus.COMPLETE, NOW.minusSeconds(60));
        long failed = insert(alice, sword, PurchaseStatus.FAILED, NOW.minusSeconds(60));

        assertEquals(2, store.markStaleAsReview().get(5, TimeUnit.SECONDS));

        PurchaseRow p = store.get(pending).get(5, TimeUnit.SECONDS).orElseThrow();
        PurchaseRow c = store.get(charged).get(5, TimeUnit.SECONDS).orElseThrow();
        assertEquals(PurchaseStatus.REVIEW, p.status());
        assertEquals(PurchaseStatus.REVIEW, c.status());
        assertTrue(p.detail().startsWith("found unfinished at startup"), p.detail());
        assertTrue(p.detail().contains("PENDING"), "keeps what it was: " + p.detail());
        assertTrue(c.detail().contains("CHARGED"), "keeps what it was: " + c.detail());
        assertEquals(PurchaseStatus.COMPLETE, store.get(complete).get(5, TimeUnit.SECONDS).orElseThrow().status());
        assertEquals(PurchaseStatus.FAILED, store.get(failed).get(5, TimeUnit.SECONDS).orElseThrow().status());

        assertEquals(List.of(pending, charged),
                store.inReview(1).get(5, TimeUnit.SECONDS).stream().map(PurchaseRow::id).toList());
        assertEquals(2, store.reviewCount().get(5, TimeUnit.SECONDS));

        // Settling is guarded: the second of two racing resolves changes nothing.
        assertTrue(store.updateStatusIf(pending, PurchaseStatus.REVIEW, PurchaseStatus.REFUNDED, "refunded by Staff")
                .get(5, TimeUnit.SECONDS));
        assertFalse(store.updateStatusIf(pending, PurchaseStatus.REVIEW, PurchaseStatus.COMPLETE, "completed by Staff")
                .get(5, TimeUnit.SECONDS));
        assertEquals(PurchaseStatus.REFUNDED, store.get(pending).get(5, TimeUnit.SECONDS).orElseThrow().status());
    }

    @Test
    void schemaIsVersionOne() throws Exception {
        int version = temp.db.submit(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT version FROM schema_version");
                 ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }).get(5, TimeUnit.SECONDS);
        assertEquals(SchemaMigrator.CURRENT_VERSION, version);
    }
}
