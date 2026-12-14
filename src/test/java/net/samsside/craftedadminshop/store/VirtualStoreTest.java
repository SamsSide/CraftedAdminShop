package net.samsside.craftedadminshop.store;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VirtualStoreTest {

    private static final Instant NOW = Instant.parse("2026-04-15T11:00:00Z");

    private TempDb temp;
    private VirtualStore store;
    private final UUID alice = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @BeforeEach
    void setUp() throws Exception {
        temp = TempDb.open("virtual");
        store = new VirtualStore(temp.db, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() throws Exception {
        temp.close();
    }

    @Test
    void debitNeverBelowZero() throws Exception {
        assertEquals(0L, store.balance("gems", alice).get(5, TimeUnit.SECONDS));
        assertFalse(store.debit("gems", alice, 1, "purchase", "test").get(5, TimeUnit.SECONDS),
                "no row yet means no balance");

        assertEquals(10L, store.credit("gems", alice, 10, "grant", "test").get(5, TimeUnit.SECONDS));
        assertFalse(store.debit("gems", alice, 11, "purchase", "test").get(5, TimeUnit.SECONDS));
        assertEquals(10L, store.balance("gems", alice).get(5, TimeUnit.SECONDS));

        // Twenty racing 1-gem debits against 10 gems: exactly ten succeed.
        List<CompletableFuture<Boolean>> racing = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            racing.add(store.debit("gems", alice, 1, "purchase", "test"));
        }
        long paid = 0;
        for (CompletableFuture<Boolean> f : racing) {
            if (f.get(5, TimeUnit.SECONDS)) paid++;
        }
        assertEquals(10, paid);
        assertEquals(0L, store.balance("gems", alice).get(5, TimeUnit.SECONDS));

        // Bad amounts are refused, not applied.
        ExecutionException negative = assertThrows(ExecutionException.class,
                () -> store.debit("gems", alice, -5, "purchase", "test").get(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalArgumentException.class, negative.getCause());
        assertThrows(ExecutionException.class,
                () -> store.set("gems", alice, -1, "admin", "test").get(5, TimeUnit.SECONDS));
        ExecutionException overflow = assertThrows(ExecutionException.class, () -> {
            store.set("gems", alice, Long.MAX_VALUE - 1, "admin", "test").get(5, TimeUnit.SECONDS);
            store.credit("gems", alice, 5, "grant", "test").get(5, TimeUnit.SECONDS);
        });
        assertInstanceOf(ArithmeticException.class, overflow.getCause());
        assertEquals(Long.MAX_VALUE - 1, store.balance("gems", alice).get(5, TimeUnit.SECONDS));
        // The other currency is untouched.
        assertEquals(0L, store.balance("stars", alice).get(5, TimeUnit.SECONDS));
    }

    @Test
    void ledgerRowPerChange() throws Exception {
        store.credit("gems", alice, 50, "currency grant", "Console").get(5, TimeUnit.SECONDS);
        assertTrue(store.debit("gems", alice, 20, "purchase #7", "alice").get(5, TimeUnit.SECONDS));
        assertFalse(store.debit("gems", alice, 100, "purchase #8", "alice").get(5, TimeUnit.SECONDS));
        assertEquals(5L, store.set("gems", alice, 5, "admin set", "Staff").get(5, TimeUnit.SECONDS));

        List<String> ledger = temp.db.submit(c -> {
            List<String> out = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT currency_id, player_uuid, delta, balance_after, reason, actor, created_at "
                            + "FROM virtual_ledger ORDER BY id");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    assertEquals("gems", rs.getString(1));
                    assertEquals(alice.toString(), rs.getString(2));
                    assertEquals(NOW.toEpochMilli(), rs.getLong(7));
                    out.add(rs.getLong(3) + "/" + rs.getLong(4) + "/" + rs.getString(5) + "/" + rs.getString(6));
                }
            }
            return out;
        }).get(5, TimeUnit.SECONDS);

        // The refused debit wrote nothing.
        assertEquals(List.of(
                "50/50/currency grant/Console",
                "-20/30/purchase #7/alice",
                "-25/5/admin set/Staff"), ledger);
        assertEquals(5L, store.balance("gems", alice).get(5, TimeUnit.SECONDS));
    }
}
