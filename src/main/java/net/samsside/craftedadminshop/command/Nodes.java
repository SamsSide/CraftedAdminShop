package net.samsside.craftedadminshop.command;

/** Every permission node of the 2.0 plugin; all are declared in plugin.yml. There is no player command. */
public final class Nodes {

    /** The root command itself (plugin.yml gives it to {@code /craftedadminshop}); parent of nothing. */
    public static final String COMMAND = "craftedadminshop.admin.command";
    /** Parent of every {@code craftedadminshop.admin.*} node. */
    public static final String ADMIN = "craftedadminshop.admin";
    public static final String OPEN = "craftedadminshop.admin.open";
    public static final String RELOAD = "craftedadminshop.admin.reload";
    public static final String HISTORY = "craftedadminshop.admin.history";
    /** Both {@code /cas review} and {@code /cas resolve}. */
    public static final String REVIEW = "craftedadminshop.admin.review";
    public static final String CURRENCY = "craftedadminshop.admin.currency";
    public static final String LIMITS = "craftedadminshop.admin.limits";
    /** Ignores purchase limits (tests); default false and not a child of {@link #ADMIN}. */
    public static final String BYPASS_LIMITS = "craftedadminshop.bypass.limits";

    private Nodes() {
    }
}
