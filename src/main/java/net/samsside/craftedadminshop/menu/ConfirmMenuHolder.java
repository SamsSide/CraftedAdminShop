package net.samsside.craftedadminshop.menu;

import java.util.Map;
import java.util.UUID;

/**
 * The "Are you sure?" screen (spec §7.2). Holds the entry id, the price and currency shown, the catalog generation,
 * and where to go back to; the confirm button re-runs every check with exactly these values. Main thread only.
 */
public final class ConfirmMenuHolder extends BaseMenuHolder {

    /** What a slot does. */
    public enum Action { CONFIRM, PREVIEW, CANCEL }

    private final String shopId;
    private final String entryId;
    private final long renderedPrice;
    private final String currencyId;
    private final String categoryId;
    private final int page;
    private final Map<Integer, Action> actions;
    private boolean submitted;

    ConfirmMenuHolder(UUID viewer, String shopId, String entryId, long renderedPrice, String currencyId,
                      int generation, String categoryId, int page, Map<Integer, Action> actions, long openedAt) {
        super(viewer, generation, openedAt);
        this.shopId = shopId;
        this.entryId = entryId;
        this.renderedPrice = renderedPrice;
        this.currencyId = currencyId;
        this.categoryId = categoryId;
        this.page = page;
        this.actions = Map.copyOf(actions);
    }

    public String shopId() {
        return shopId;
    }

    public String entryId() {
        return entryId;
    }

    public long renderedPrice() {
        return renderedPrice;
    }

    public String currencyId() {
        return currencyId;
    }

    /** The shop category to return to. */
    public String categoryId() {
        return categoryId;
    }

    /** The shop page to return to. */
    public int page() {
        return page;
    }

    /** The action of the slot, or null. */
    public Action action(int slot) {
        return actions.get(slot);
    }

    /** Marks the confirm button used; false when it already was (one purchase per screen). */
    boolean submit() {
        if (submitted) {
            return false;
        }
        submitted = true;
        return true;
    }

    /** The click was ignored (cooldown): the button may be used again. */
    void release() {
        submitted = false;
    }
}
