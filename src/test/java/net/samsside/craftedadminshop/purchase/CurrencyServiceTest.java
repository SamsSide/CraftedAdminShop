package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@link CurrencyService}'s cache (lives here to reuse the purchase fakes). */
class CurrencyServiceTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private final CurrencyDef points = new CurrencyDef("points", CurrencyType.VIRTUAL, "", "", "points", "point",
            "<aqua><amount></aqua>", "", "♦");
    private final Settings settings = new Settings("test", ZoneId.of("UTC"), 0, 10, 0, false,
            new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), false, false, 30,
            Map.of("points", points));

    /** A virtual store whose balance reads wait until the test answers them. */
    private static final class SlowVirtual implements VirtualBalances {
        CompletableFuture<Long> pending = new CompletableFuture<>();

        @Override
        public CompletableFuture<Long> balance(String currency, UUID player) {
            return pending;
        }

        @Override
        public CompletableFuture<Boolean> debit(String c, UUID p, long a, String r, String actor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<Long> credit(String c, UUID p, long a, String r, String actor) {
            throw new UnsupportedOperationException();
        }
    }

    private CurrencyService service(SlowVirtual virtual) {
        return new CurrencyService(() -> settings, new PurchaseFakes.FakeInventory(new PurchaseFakes.FakePlayers()),
                Optional::empty, virtual, icon -> Optional.empty(), BedrockCheck.JAVA_ONLY, Logger.getLogger("t"));
    }

    @Test
    void refreshLandingAfterForgetDoesNotBringThePlayerBack() {
        SlowVirtual virtual = new SlowVirtual();
        CurrencyService currencies = service(virtual);

        CompletableFuture<OptionalLong> inFlight = currencies.refresh(STEVE, points);
        currencies.forget(STEVE);   // quit while the read is out
        virtual.pending.complete(40L);

        assertEquals(OptionalLong.empty(), inFlight.join());
        assertEquals(OptionalLong.empty(), currencies.cached(STEVE, "points"));

        // They rejoin: a new refresh is newer than the forget and is kept.
        virtual.pending = CompletableFuture.completedFuture(55L);
        assertEquals(OptionalLong.of(55), currencies.refresh(STEVE, points).join());
        assertEquals(OptionalLong.of(55), currencies.cached(STEVE, "points"));
    }

    @Test
    void anOlderAnswerNeverReplacesANewerOne() {
        SlowVirtual virtual = new SlowVirtual();
        CurrencyService currencies = service(virtual);
        CompletableFuture<Long> slow = virtual.pending;
        currencies.refresh(STEVE, points);
        virtual.pending = CompletableFuture.completedFuture(10L);
        currencies.refresh(STEVE, points);
        slow.complete(99L);
        assertEquals(OptionalLong.of(10), currencies.cached(STEVE, "points"));
    }
}
