package net.samsside.craftedadminshop.purchase;

/**
 * Whether a player owns a permission-granted entry (spec §9.3). LuckPerms answers the permission check and names the
 * node that decided it; the player owns the entry only when the answer is TRUE <em>and</em> that deciding node is the
 * entry's own key. So {@code *}, {@code cc.*} or {@code cc.tag.*} held by staff never count as owning a cosmetic, and
 * a wildcard configured as the node itself never owns either.
 */
public final class Ownership {

    private Ownership() {
    }

    /**
     * @param node            the entry's permission node from the shop file
     * @param resultTrue      LuckPerms' cached permission data answered TRUE in the current contexts
     * @param decidingNodeKey the key of the node that decided that answer, or null when none did
     */
    public static boolean decide(String node, boolean resultTrue, String decidingNodeKey) {
        if (!resultTrue || node == null || decidingNodeKey == null || isWildcard(node)) {
            return false;
        }
        return decidingNodeKey.equalsIgnoreCase(node);
    }

    /** Blank, {@code *}, or anything ending in {@code .*}. */
    private static boolean isWildcard(String node) {
        return node.isBlank() || node.equals("*") || node.endsWith(".*");
    }
}
