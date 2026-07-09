package net.samsside.craftedadminshop.util;

import org.bukkit.command.CommandSender;

/** Permission nodes, all declared as {@code default: op} in plugin.yml. */
public final class Permissions {

    public static final String BUY = "craftedadminshop.buy";
    public static final String SELL = "craftedadminshop.sell";
    public static final String RELOAD = "craftedadminshop.reload";

    private Permissions() {
    }

    /** True if the sender may use at least one sub-command. Used to decide between usage and no-permission. */
    public static boolean hasAny(CommandSender sender) {
        return sender.hasPermission(BUY) || sender.hasPermission(SELL) || sender.hasPermission(RELOAD);
    }
}
