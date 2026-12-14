package net.samsside.craftedadminshop.shop;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * One purchasable thing, fully validated. Text fields are raw (MiniMessage or legacy, PlaceholderAPI
 * unresolved) and item references are unresolved strings or bytes: rendering and item building happen in
 * the menu and purchase code.
 *
 * @param shopId          the shop's id (its file name)
 * @param id              {@code [a-z0-9_-]{1,64}}
 * @param categoryId      the category id, "" when the shop has no categories
 * @param order           sort position within its category (ties keep file order)
 * @param enabled         false = never shown or sold
 * @param iconRef         raw item reference for the icon, "" when {@code iconData} is used
 * @param iconData        serialized item for the icon, empty when {@code iconRef} is used
 * @param iconAmount      1..64, the stack size shown on the icon
 * @param name            raw display name
 * @param lore            raw lore lines
 * @param price           1..1,000,000,000 in {@code currencyId}
 * @param currencyId      the entry's currency, or the shop's default when the entry names none
 * @param confirm         confirmation mode
 * @param buyPermission   "" = anyone who can open the shop
 * @param hideWhenLocked  hide the entry from players without {@code buyPermission}
 * @param previewCommand  console command for "Try it on", "" = none
 * @param limits          purchase caps
 * @param grants          what the purchase hands over, never empty
 * @param ownedPermission for {@code one-time: true} entries, the node that proves ownership, else ""
 */
public record Entry(String shopId, String id, String categoryId, int order, boolean enabled, String iconRef,
                    byte[] iconData, int iconAmount, String name, List<String> lore, long price,
                    String currencyId, ConfirmMode confirm, String buyPermission, boolean hideWhenLocked,
                    String previewCommand, Limits limits, List<Grant> grants, String ownedPermission) {

    public Entry {
        Objects.requireNonNull(shopId, "shopId");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(iconRef, "iconRef");
        Objects.requireNonNull(currencyId, "currencyId");
        Objects.requireNonNull(confirm, "confirm");
        Objects.requireNonNull(limits, "limits");
        iconData = iconData.clone();
        lore = List.copyOf(lore);
        grants = List.copyOf(grants);
        if (grants.isEmpty()) {
            throw new IllegalArgumentException("an entry needs at least one grant");
        }
    }

    @Override
    public byte[] iconData() {
        return iconData.clone();
    }

    /** True when the icon is an exact serialized item rather than a reference. */
    public boolean hasIconData() {
        return iconData.length > 0;
    }

    /**
     * One-time: it has a {@code permission} grant, or {@code one-time: true} with an {@code owned-permission}.
     * A player who owns a one-time entry can't buy it again.
     */
    public boolean oneTime() {
        return !ownedPermission.isEmpty() || grants.stream().anyMatch(Grant.PermissionGrant.class::isInstance);
    }

    /** The permission nodes that prove ownership of a one-time entry; empty for a repeatable one. */
    public List<String> ownedNodes() {
        Set<String> nodes = new LinkedHashSet<>();
        for (Grant grant : grants) {
            if (grant instanceof Grant.PermissionGrant permission) {
                nodes.add(permission.node());
            }
        }
        if (!ownedPermission.isEmpty()) {
            nodes.add(ownedPermission);
        }
        return new ArrayList<>(nodes);
    }

    /**
     * Whether buying asks "Are you sure?". {@code ALWAYS} yes, {@code NEVER} no; {@code AUTO} yes for a
     * one-time entry or when the price reaches the threshold. The threshold is the shop's {@code confirmAt},
     * or {@code defaultThreshold} (from config.yml) when that is 0; when both are 0 only one-time entries
     * confirm.
     */
    public boolean needsConfirm(long confirmAt, long defaultThreshold) {
        return switch (confirm) {
            case ALWAYS -> true;
            case NEVER -> false;
            case AUTO -> {
                if (oneTime()) {
                    yield true;
                }
                long threshold = confirmAt > 0 ? confirmAt : defaultThreshold;
                yield threshold > 0 && price >= threshold;
            }
        };
    }
}
