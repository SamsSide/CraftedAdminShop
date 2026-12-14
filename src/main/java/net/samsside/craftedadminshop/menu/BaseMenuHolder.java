package net.samsside.craftedadminshop.menu;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;
import java.util.UUID;

/**
 * What every shop-plugin menu's holder knows: whose menu it is, its inventory, the catalog generation it was drawn
 * from, and the last accepted click (Bedrock sends one tap as several clicks). A menu is ours exactly when its top
 * inventory's holder is one of these; the title never decides. Main thread only.
 */
public abstract sealed class BaseMenuHolder implements InventoryHolder
        permits ShopMenuHolder, ConfirmMenuHolder, PreviewMenuHolder {

    private final UUID viewer;
    private Inventory inventory;
    private int generation;
    private long lastClick = Long.MIN_VALUE;

    protected BaseMenuHolder(UUID viewer, int generation) {
        this.viewer = Objects.requireNonNull(viewer, "viewer");
        this.generation = generation;
    }

    public UUID viewer() {
        return viewer;
    }

    /** The catalog generation the menu was last drawn from. */
    public int generation() {
        return generation;
    }

    void generation(int generation) {
        this.generation = generation;
    }

    void attach(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    /** True (and remembered) when this click is at least {@code gapMillis} after the last accepted one. */
    boolean acceptClick(long now, long gapMillis) {
        if (lastClick != Long.MIN_VALUE && now >= lastClick && now - lastClick < gapMillis) {
            return false;
        }
        lastClick = now;
        return true;
    }
}
