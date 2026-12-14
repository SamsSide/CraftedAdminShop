package net.samsside.craftedadminshop.log;

import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseLogTest {

    @TempDir
    Path dir;

    private static Settings settings(boolean file, int keepDays) {
        return new Settings("test", ZoneId.of("Europe/London"), 300, 10, 0, false,
                new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), false, file, keepDays,
                Map.of());
    }

    @Test
    void lineFormat() {
        assertEquals("Purchase #123 COMPLETE: Steve bought shards/tag_apex for 28 shards",
                PurchaseLog.line(123, PurchaseStatus.COMPLETE, "Steve", "shards", "tag_apex", "28 shards"));
        assertEquals("Purchase #? REVIEW: Steve bought a/b for 1 gem",
                PurchaseLog.line(-1, PurchaseStatus.REVIEW, "Steve", "a", "b", "1 gem"));
    }

    @Test
    void appendsToTheDailyFileInTheConfiguredZone() throws Exception {
        // 23:30 UTC on 30 June is 00:30 on 1 July in London.
        Clock clock = Clock.fixed(Instant.parse("2026-06-30T23:30:00Z"), ZoneOffset.UTC);
        PurchaseLog log = new PurchaseLog(Logger.getLogger("t"), dir, () -> settings(true, 30), clock, Runnable::run);
        log.record(1, PurchaseStatus.COMPLETE, "Steve", "s", "e", "4 coins");
        log.record(2, PurchaseStatus.REFUNDED, "Alex", "s", "e", "4 coins");
        Path file = dir.resolve("purchases-2026-07-01.log");
        String text = Files.readString(file);
        assertTrue(text.contains("Purchase #1 COMPLETE: Steve bought s/e for 4 coins"), text);
        assertTrue(text.indexOf("#1 ") < text.indexOf("#2 "), "in order");
    }

    @Test
    void fileOffWritesNothing() {
        PurchaseLog log = new PurchaseLog(Logger.getLogger("t"), dir, () -> settings(false, 30), Clock.systemUTC(),
                Runnable::run);
        log.record(1, PurchaseStatus.COMPLETE, "Steve", "s", "e", "4 coins");
        assertFalse(Files.exists(dir.resolve("purchases-" + LocalDate.now(ZoneOffset.UTC) + ".log")));
    }

    @Test
    void prunesOnlyOldDailyFiles() throws Exception {
        for (String name : new String[]{"purchases-2026-11-13.log", "purchases-2026-11-14.log",
                "purchases-2026-12-14.log", "notes.txt", "purchases-latest.log"}) {
            Files.writeString(dir.resolve(name), "x");
        }
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC);
        PurchaseLog log = new PurchaseLog(Logger.getLogger("t"), dir, () -> settings(true, 30), clock, Runnable::run);
        assertEquals(1, log.pruneOldFiles().get());
        assertFalse(Files.exists(dir.resolve("purchases-2026-11-13.log")), "31 days old");
        assertTrue(Files.exists(dir.resolve("purchases-2026-11-14.log")), "30 days old is kept");
        assertTrue(Files.exists(dir.resolve("notes.txt")));
        assertTrue(Files.exists(dir.resolve("purchases-latest.log")));
    }
}
