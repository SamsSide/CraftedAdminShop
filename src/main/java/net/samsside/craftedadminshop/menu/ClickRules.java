package net.samsside.craftedadminshop.menu;

import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which clicks do what in the shop menus (spec §7), as pure rules so they can be tested without a server. Every
 * click in the top inventory is cancelled before these are asked; they only decide what the cancelled click means.
 */
final class ClickRules {

    /** What a click on an entry asks for. */
    enum Intent { BUY, PREVIEW, NONE }

    /**
     * Left click, Bedrock tap (arrives as LEFT), shift-left, number key and drop keys buy; right and shift-right are
     * the Java preview shortcut. A double click is not a buy: it arrives as a LEFT followed by a DOUBLE_CLICK, and with
     * {@code click-cooldown-ms: 0} the second would be a second purchase. Creative, middle and off-hand do nothing.
     */
    private static final Set<ClickType> BUY = EnumSet.of(ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY,
            ClickType.DROP, ClickType.CONTROL_DROP);
    private static final Set<ClickType> PREVIEW = EnumSet.of(ClickType.RIGHT, ClickType.SHIFT_RIGHT);
    /** Buttons (tabs, arrows, close, confirm, cancel, back, try-on) answer plain and shift clicks of either button. */
    private static final Set<ClickType> BUTTON = EnumSet.of(ClickType.LEFT, ClickType.SHIFT_LEFT, ClickType.RIGHT,
            ClickType.SHIFT_RIGHT);

    /** Clicks in the player's own inventory that only touch the clicked slot and the cursor. */
    private static final Set<ClickType> OWN_CLICK = EnumSet.of(ClickType.LEFT, ClickType.RIGHT);
    private static final Set<InventoryAction> OWN_ACTION = EnumSet.of(InventoryAction.NOTHING,
            InventoryAction.PICKUP_ALL, InventoryAction.PICKUP_SOME, InventoryAction.PICKUP_HALF,
            InventoryAction.PICKUP_ONE, InventoryAction.PLACE_ALL, InventoryAction.PLACE_SOME,
            InventoryAction.PLACE_ONE, InventoryAction.SWAP_WITH_CURSOR, InventoryAction.PICKUP_FROM_BUNDLE,
            InventoryAction.PICKUP_ALL_INTO_BUNDLE, InventoryAction.PICKUP_SOME_INTO_BUNDLE,
            InventoryAction.PLACE_FROM_BUNDLE, InventoryAction.PLACE_ALL_INTO_BUNDLE,
            InventoryAction.PLACE_SOME_INTO_BUNDLE);

    /** Clicks on a screen this soon after it opened are ignored (they were aimed at the screen before it). */
    static final long OPEN_GUARD_MILLIS = 500;

    private ClickRules() {
    }

    /**
     * True when a click at {@code now} comes at least {@code guardMillis} after the screen opened at
     * {@code openedAt}. A clock that stepped back counts as settled (never locks a screen).
     */
    static boolean settled(long openedAt, long now, long guardMillis) {
        return now < openedAt || now - openedAt >= guardMillis;
    }

    static Intent entry(ClickType click) {
        if (BUY.contains(click)) {
            return Intent.BUY;
        }
        if (PREVIEW.contains(click)) {
            return Intent.PREVIEW;
        }
        return Intent.NONE;
    }

    static boolean button(ClickType click) {
        return BUTTON.contains(click);
    }

    /**
     * True when a click in the player's own (bottom) inventory may go ahead while a shop menu is open: a plain left
     * or right click that picks up, places or swaps within that slot. Shift-click (moves into the menu), number keys
     * and off-hand swaps, double-click collect (pulls from the menu too), drops, clicks outside the window and
     * creative clones are cancelled.
     */
    static boolean ownInventoryClickAllowed(ClickType click, InventoryAction action) {
        return OWN_CLICK.contains(click) && OWN_ACTION.contains(action);
    }
}
