package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.currency.ItemCurrency;

import java.util.ArrayList;
import java.util.List;

/**
 * Will the grants fit (spec §9.2 step 6)? A stack-aware simulation of {@code addItem} over a copy of the 36 storage
 * slots, with no Bukkit type: the adapter turns each slot into a {@link Slot} whose {@code kind} says which grant item
 * it stacks with ({@code isSimilar}), and each grant into a {@link Want}. Pure; any thread.
 */
public final class SpaceCheck {

    /** {@link Slot#kind} of an empty slot. */
    public static final int EMPTY = -1;
    /** {@link Slot#kind} of a slot holding something no grant stacks with. */
    public static final int OTHER = -2;
    /** Storage slots 0–35 (hotbar and main inventory); armour and the off-hand never take grant items. */
    public static final int STORAGE_SLOTS = 36;

    /**
     * One storage slot.
     *
     * @param kind     {@link #EMPTY}, {@link #OTHER}, or the index of the grant item this stack is similar to
     * @param amount   the stack size
     * @param maxStack the stack's max size
     */
    public record Slot(int kind, int amount, int maxStack) {
    }

    /**
     * Units of one grant item to add.
     *
     * @param kind     the grant item's index (grants of similar items share one)
     * @param amount   units
     * @param maxStack the item's max stack size (at least 1)
     */
    public record Want(int kind, long amount, int maxStack) {
    }

    private SpaceCheck() {
    }

    /**
     * The slot list after removing the item-currency payment: a take from a storage slot lowers its amount, and a
     * slot taken to zero becomes empty. Takes from the off-hand or outside storage change nothing here.
     */
    public static List<Slot> afterTakes(List<Slot> slots, List<ItemCurrency.Take> takes) {
        List<Slot> out = new ArrayList<>(slots);
        for (ItemCurrency.Take take : takes) {
            int i = take.slot();
            if (i < 0 || i >= out.size() || i >= STORAGE_SLOTS) {
                continue;
            }
            Slot slot = out.get(i);
            int left = slot.amount() - take.amount();
            out.set(i, left <= 0 ? new Slot(EMPTY, 0, 0) : new Slot(slot.kind(), left, slot.maxStack()));
        }
        return out;
    }

    /**
     * Empty slots the purchase is short of: 0 when every want fits (topping up similar stacks first, then filling
     * empty slots one max-stack at a time) and {@code extraSlots} empty slots are still free afterwards.
     */
    public static int missingSlots(List<Slot> slots, List<Want> wants, int extraSlots) {
        List<int[]> partial = new ArrayList<>();   // {kind, amount, max} of non-full stacks, real or new
        int empty = 0;
        for (int i = 0; i < Math.min(slots.size(), STORAGE_SLOTS); i++) {
            Slot slot = slots.get(i);
            if (slot == null || slot.kind() == EMPTY || slot.amount() <= 0) {
                empty++;
            } else if (slot.kind() >= 0 && slot.amount() < slot.maxStack()) {
                partial.add(new int[]{slot.kind(), slot.amount(), slot.maxStack()});
            }
        }
        long missing = 0;
        for (Want want : wants) {
            long left = Math.max(0, want.amount());
            int max = Math.max(1, want.maxStack());
            for (int[] stack : partial) {
                if (left == 0) {
                    break;
                }
                if (stack[0] == want.kind() && stack[1] < stack[2]) {
                    int add = (int) Math.min(left, stack[2] - stack[1]);
                    stack[1] += add;
                    left -= add;
                }
            }
            while (left > 0) {
                int put = (int) Math.min(left, max);
                if (empty > 0) {
                    empty--;
                } else {
                    missing++;
                }
                if (put < max) {
                    partial.add(new int[]{want.kind(), put, max});
                }
                left -= put;
            }
        }
        missing += Math.max(0, extraSlots - empty);
        return (int) Math.min(Integer.MAX_VALUE, missing);
    }
}
