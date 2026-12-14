package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The open-time click guards (review fix 1) and the slot-collision check (fix 4). */
class MenuGuardsTest {

    private static final UUID VIEWER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final long OPENED = 10_000;

    @Test
    void confirmIgnoredRightAfterOpen() {
        ConfirmMenuHolder confirm = new ConfirmMenuHolder(VIEWER, "shop", "entry", 5, "money", 1, "", 0, Map.of(),
                OPENED);

        assertFalse(confirm.settled(OPENED), "the entry click that opened it must not confirm");
        assertFalse(confirm.settled(OPENED + 350));
        assertFalse(confirm.settled(OPENED + 499));
        assertTrue(confirm.settled(OPENED + 500));
        assertTrue(confirm.settled(OPENED + 5_000));
    }

    @Test
    void entryIgnoredRightAfterReturnFromConfirm() {
        // cancel / confirm / back on the confirm or preview screen opens a fresh shop holder
        ShopMenuHolder shop = new ShopMenuHolder(VIEWER, "shop", "", 0, 1, OPENED);

        assertFalse(shop.settled(OPENED + 100), "a stray click must not buy what is under the cursor");
        assertTrue(shop.settled(OPENED + ClickRules.OPEN_GUARD_MILLIS));
    }

    @Test
    void clockSteppingBackNeverLocksAScreen() {
        assertTrue(ClickRules.settled(OPENED, OPENED - 60_000, ClickRules.OPEN_GUARD_MILLIS));
    }

    @Test
    void slotCollisionsAreNamed() {
        Map<String, Integer> named = new LinkedHashMap<>();
        named.put("entry", 4);
        named.put("confirm", 12);
        named.put("preview", 12);
        named.put("cancel", 14);

        assertEquals(List.of("confirm and preview share slot 12"), ShopLayout.collisions(named));
        assertTrue(ShopLayout.collisions(Map.of("entry", 4, "confirm", 12, "cancel", 14)).isEmpty());
    }
}
