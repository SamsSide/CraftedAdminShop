package net.samsside.craftedadminshop.money;

import net.craftedsurvival.craftedeconomy.api.TransferResult;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftedEconomyGatewayTest {

    @Test
    void firstFoundPrefersService() {
        AtomicBoolean fallbackAsked = new AtomicBoolean();
        Optional<String> found = CraftedEconomyGateway.firstFound(() -> "service", () -> true, () -> {
            fallbackAsked.set(true);
            return "static";
        });
        assertEquals(Optional.of("service"), found);
        assertFalse(fallbackAsked.get(), "the static accessor must not be touched when the service answers");
    }

    @Test
    void fallbackUsedOnlyWhileEnabled() {
        assertEquals(Optional.of("static"), CraftedEconomyGateway.firstFound(() -> null, () -> true, () -> "static"));
        AtomicBoolean fallbackAsked = new AtomicBoolean();
        Optional<String> disabled = CraftedEconomyGateway.firstFound(() -> null, () -> false, () -> {
            fallbackAsked.set(true);
            return "static";
        });
        assertTrue(disabled.isEmpty());
        assertFalse(fallbackAsked.get(), "a disabled CraftedEconomy's static accessor must not be called");
    }

    @Test
    void fallbackSwallowsLinkageError() {
        assertTrue(CraftedEconomyGateway.<String>firstFound(() -> null, () -> true, () -> {
            throw new NoClassDefFoundError("net/craftedsurvival/craftedeconomy/CraftedEconomy");
        }).isEmpty());
        assertTrue(CraftedEconomyGateway.<String>firstFound(() -> null, () -> true, () -> {
            throw new IllegalStateException("not enabled yet");
        }).isEmpty());
        assertTrue(CraftedEconomyGateway.<String>firstFound(() -> null, () -> true, () -> null).isEmpty());
    }

    /** The whole table: every CraftedEconomy result and what the shop makes of it. */
    @Test
    void mapsEveryResult() {
        Map<TransferResult, TransferOutcome> expected = new EnumMap<>(TransferResult.class);
        expected.put(TransferResult.SUCCESS, TransferOutcome.SUCCESS);
        expected.put(TransferResult.INSUFFICIENT_FUNDS, TransferOutcome.INSUFFICIENT_FUNDS);
        expected.put(TransferResult.NO_ACCOUNT, TransferOutcome.NO_ACCOUNT);
        expected.put(TransferResult.DATABASE_UNAVAILABLE, TransferOutcome.UNAVAILABLE);
        expected.put(TransferResult.RETRY_FAILED, TransferOutcome.UNAVAILABLE);
        expected.put(TransferResult.DATABASE_ERROR, TransferOutcome.ERROR);
        expected.put(TransferResult.INVALID_AMOUNT, TransferOutcome.REFUSED);
        expected.put(TransferResult.SAME_ACCOUNT, TransferOutcome.REFUSED);
        expected.put(TransferResult.FORBIDDEN, TransferOutcome.REFUSED);
        expected.put(TransferResult.SINK_DEBIT, TransferOutcome.REFUSED);

        assertEquals(TransferResult.values().length, expected.size(), "a CraftedEconomy result has no row here");
        for (TransferResult result : TransferResult.values()) {
            assertEquals(expected.get(result), CraftedEconomyGateway.map(result), result.name());
        }
    }

    /** No result is "unknown" (the caller sends the purchase to review), never a failure that would be refunded. */
    @Test
    void noResultIsUnknownNotFailure() {
        assertThrows(IllegalStateException.class, () -> CraftedEconomyGateway.map(null));
    }

    @Test
    void amountsConvertExactlyAndRejectNonPositive() {
        assertEquals(1200.0, CraftedEconomyGateway.toDouble(1200L));
        assertEquals(1_000_000_000.0, CraftedEconomyGateway.toDouble(1_000_000_000L));
        assertTrue(CraftedEconomyGateway.acceptable(1L));
        assertFalse(CraftedEconomyGateway.acceptable(0L));
        assertFalse(CraftedEconomyGateway.acceptable(-5L));
        assertFalse(CraftedEconomyGateway.acceptable((1L << 53) + 1), "beyond exact double range");
    }
}
