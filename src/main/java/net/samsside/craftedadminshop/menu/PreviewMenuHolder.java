package net.samsside.craftedadminshop.menu;

import java.util.Map;
import java.util.UUID;

/** The preview screen (spec §7.3): which entry it shows and where "back" returns to. Main thread only. */
public final class PreviewMenuHolder extends BaseMenuHolder {

    /** What a slot does. */
    public enum Action { BACK, TRY_ON }

    private final String shopId;
    private final String entryId;
    private final String categoryId;
    private final int page;
    private final Map<Integer, Action> actions;
    private long lastTryOn = Long.MIN_VALUE;

    PreviewMenuHolder(UUID viewer, String shopId, String entryId, int generation, String categoryId, int page,
                      Map<Integer, Action> actions, long openedAt) {
        super(viewer, generation, openedAt);
        this.shopId = shopId;
        this.entryId = entryId;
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

    /** One try-on per {@code gapMillis}: the button runs a console command. */
    boolean acceptTryOn(long now, long gapMillis) {
        if (lastTryOn != Long.MIN_VALUE && now >= lastTryOn && now - lastTryOn < gapMillis) {
            return false;
        }
        lastTryOn = now;
        return true;
    }
}
