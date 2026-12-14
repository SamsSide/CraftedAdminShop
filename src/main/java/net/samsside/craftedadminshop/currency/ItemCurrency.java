package net.samsside.craftedadminshop.currency;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Counting and exact removal planning for an {@code item} currency (spec §9.4). Only matching stacks in storage and
 * the off-hand count; armour never does. The plan takes from the lowest slot index first and the off-hand last, sums
 * to exactly the price, never asks a slot for more than it holds, and is all-or-nothing: when the inventory can't
 * pay, there is no plan and nothing is taken.
 */
public final class ItemCurrency {

    /** {@code PlayerInventory}'s off-hand slot index: always drawn from last. */
    public static final int OFFHAND_SLOT = 40;

    /** The last {@code PlayerInventory} storage slot (hotbar 0–8, main 9–35); 36–39 are armour. */
    public static final int LAST_STORAGE_SLOT = 35;

    /** Take {@code amount} units from {@code slot}. */
    public record Take(int slot, int amount) {
    }

    private ItemCurrency() {
    }

    /** How many units of the currency the views hold (eligible stacks only). */
    public static long count(List<StackView> views) {
        long total = 0;
        for (StackView view : eligible(views)) {
            total += view.amount();
        }
        return total;
    }

    /**
     * The exact takes that remove {@code price} units, or empty when there aren't enough (or the price is negative).
     * A price of 0 gives an empty plan: nothing to take.
     */
    public static Optional<List<Take>> plan(List<StackView> views, long price) {
        if (price < 0) {
            return Optional.empty();
        }
        List<StackView> ordered = eligible(views);
        ordered.sort(Comparator.comparingInt((StackView v) -> v.slot() == OFFHAND_SLOT ? 1 : 0)
                .thenComparingInt(StackView::slot));
        List<Take> takes = new ArrayList<>();
        long left = price;
        for (StackView view : ordered) {
            if (left == 0) {
                break;
            }
            int amount = (int) Math.min(left, view.amount());
            takes.add(new Take(view.slot(), amount));
            left -= amount;
        }
        if (left > 0) {
            return Optional.empty();
        }
        return Optional.of(List.copyOf(takes));
    }

    /** Storage (0–35) or the off-hand (40): the only slots that ever pay, whatever a view's flag says. */
    static boolean payableSlot(int slot) {
        return (slot >= 0 && slot <= LAST_STORAGE_SLOT) || slot == OFFHAND_SLOT;
    }

    /** Matching, positive, storage/off-hand views; a slot seen twice counts once (the first view wins). */
    private static List<StackView> eligible(List<StackView> views) {
        List<StackView> out = new ArrayList<>();
        if (views == null) {
            return out;
        }
        Set<Integer> seen = new HashSet<>();
        for (StackView view : views) {
            if (view == null || !view.matches() || !view.storageOrOffhand() || !payableSlot(view.slot())
                    || view.amount() <= 0) {
                continue;
            }
            if (seen.add(view.slot())) {
                out.add(view);
            }
        }
        return out;
    }
}
