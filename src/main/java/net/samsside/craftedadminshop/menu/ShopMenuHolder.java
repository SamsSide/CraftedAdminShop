package net.samsside.craftedadminshop.menu;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;

/**
 * A shop's item menu (spec 2.1 §2.3): a shop without categories, or one category's page. Holds what was rendered:
 * the shop, category, page, catalog generation and, per slot, the action with the entry id and the price the viewer
 * saw. A click resolves through {@link #action(int)}, never through the clicked item. Main thread only.
 */
public final class ShopMenuHolder extends BaseMenuHolder {

    /** What a slot does. A slot without one is inert (filler, empty, the info button). */
    public sealed interface Action permits Buy, Back, Prev, Next, Close {
    }

    /** An entry: left → purchase (or confirm), right → preview. */
    public record Buy(String entryId, long renderedPrice, boolean owned) implements Action {
    }

    /** Back to the shop's category picker. */
    public record Back() implements Action {
    }

    /** Previous page. */
    public record Prev(int toPage) implements Action {
    }

    /** Next page. */
    public record Next(int toPage) implements Action {
    }

    /** Close the menu. */
    public record Close() implements Action {
    }

    private final String shopId;
    private String categoryId;
    private int page;
    private Component title;
    private final Map<Integer, Action> actions = new HashMap<>();

    ShopMenuHolder(UUID viewer, String shopId, String categoryId, int page, int generation, long openedAt) {
        super(viewer, generation, openedAt);
        this.shopId = shopId;
        this.categoryId = categoryId;
        this.page = page;
    }

    public String shopId() {
        return shopId;
    }

    /** The category shown, "" for a shop without categories. */
    public String categoryId() {
        return categoryId;
    }

    /** The page shown, 0-based. */
    public int page() {
        return page;
    }

    /** The action of the slot, or null. */
    public Action action(int slot) {
        return actions.get(slot);
    }

    Component renderedTitle() {
        return title;
    }

    /** Replaces everything the holder remembers about the last render. */
    void rendered(String categoryId, int page, int generation, Component title, Map<Integer, Action> actions) {
        this.categoryId = categoryId;
        this.page = page;
        this.title = title;
        generation(generation);
        this.actions.clear();
        this.actions.putAll(actions);
    }
}
