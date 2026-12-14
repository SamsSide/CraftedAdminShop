package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.samsside.craftedadminshop.menu.ClickRules.Intent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;

class ClickRulesTest {

    @Test
    void leftShiftLeftNumberKeyAndDropBuy() {
        for (ClickType click : new ClickType[]{ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY,
                ClickType.DROP, ClickType.CONTROL_DROP}) {
            assertEquals(Intent.BUY, ClickRules.entry(click), click.name());
        }
    }

    @Test
    void rightClicksPreview() {
        assertEquals(Intent.PREVIEW, ClickRules.entry(ClickType.RIGHT));
        assertEquals(Intent.PREVIEW, ClickRules.entry(ClickType.SHIFT_RIGHT));
    }

    @Test
    void doubleClickCreativeMiddleAndOffhandDoNothing() {
        for (ClickType click : new ClickType[]{ClickType.DOUBLE_CLICK, ClickType.CREATIVE, ClickType.MIDDLE,
                ClickType.SWAP_OFFHAND, ClickType.WINDOW_BORDER_LEFT, ClickType.UNKNOWN}) {
            assertEquals(Intent.NONE, ClickRules.entry(click), click.name());
            assertFalse(ClickRules.button(click), click.name());
        }
    }

    @Test
    void ownInventoryAllowsOnlyPlainPickupAndPlace() {
        assertTrue(ClickRules.ownInventoryClickAllowed(ClickType.LEFT, InventoryAction.PICKUP_ALL));
        assertTrue(ClickRules.ownInventoryClickAllowed(ClickType.RIGHT, InventoryAction.PLACE_ONE));
        assertTrue(ClickRules.ownInventoryClickAllowed(ClickType.LEFT, InventoryAction.SWAP_WITH_CURSOR));

        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.SHIFT_LEFT, InventoryAction.MOVE_TO_OTHER_INVENTORY));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.NUMBER_KEY, InventoryAction.HOTBAR_SWAP));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.SWAP_OFFHAND, InventoryAction.HOTBAR_SWAP));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.DOUBLE_CLICK, InventoryAction.COLLECT_TO_CURSOR));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.LEFT, InventoryAction.COLLECT_TO_CURSOR));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.DROP, InventoryAction.DROP_ONE_SLOT));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.CONTROL_DROP, InventoryAction.DROP_ALL_SLOT));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.WINDOW_BORDER_LEFT, InventoryAction.DROP_ALL_CURSOR));
        assertFalse(ClickRules.ownInventoryClickAllowed(ClickType.CREATIVE, InventoryAction.CLONE_STACK));
    }
}
