package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The category picker of a shop with two or more categories (spec 2.1 §2.2). Holds the shop, the catalog generation
 * and, per slot, what a click does. A click resolves through {@link #action(int)}, never through the clicked item.
 * Main thread only.
 */
public final class PickerMenuHolder extends BaseMenuHolder {

    /** What a slot does. A slot without one is inert (filler, empty, the info button). */
    public sealed interface Action permits Open, Close {
    }

    /** A category button: opens that category's items on page 1. */
    public record Open(String categoryId) implements Action {
    }

    /** Close the menu. */
    public record Close() implements Action {
    }

    private final String shopId;
    private Component title;
    private final Map<Integer, Action> actions = new HashMap<>();

    PickerMenuHolder(UUID viewer, String shopId, int generation, long openedAt) {
        super(viewer, generation, openedAt);
        this.shopId = shopId;
    }

    public String shopId() {
        return shopId;
    }

    /** The action of the slot, or null. */
    public Action action(int slot) {
        return actions.get(slot);
    }

    Component renderedTitle() {
        return title;
    }

    /** Replaces everything the holder remembers about the last render. */
    void rendered(int generation, Component title, Map<Integer, Action> actions) {
        this.title = title;
        generation(generation);
        this.actions.clear();
        this.actions.putAll(actions);
    }
}
