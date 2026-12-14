package net.samsside.craftedadminshop.command;

import java.util.Locale;
import java.util.Optional;

/** The sub-commands, in help order: the one list the router, the usage line and tab-complete all read. */
public enum Sub {
    OPEN("open", Nodes.OPEN, "/cas open <shop> <player> [category]"),
    RELOAD("reload", Nodes.RELOAD, "/cas reload"),
    HISTORY("history", Nodes.HISTORY, "/cas history <player> [page]"),
    REVIEW("review", Nodes.REVIEW, "/cas review [page]"),
    RESOLVE("resolve", Nodes.REVIEW, "/cas resolve <purchaseId> <refund|complete>"),
    CURRENCY("currency", Nodes.CURRENCY, "/cas currency <give|take|set|balance> <player> <currency> [amount]"),
    LIMITS("limits", Nodes.LIMITS, "/cas limits reset <player> <shop> <entry>");

    private final String id;
    private final String node;
    private final String usage;

    Sub(String id, String node, String usage) {
        this.id = id;
        this.node = node;
        this.usage = usage;
    }

    public String id() {
        return id;
    }

    /** The permission node needed to run (and to see in tab-complete). */
    public String node() {
        return node;
    }

    public String usage() {
        return usage;
    }

    /** The sub-command typed as {@code input}, any case. */
    public static Optional<Sub> find(String input) {
        String wanted = input.toLowerCase(Locale.ROOT);
        for (Sub sub : values()) {
            if (sub.id.equals(wanted)) {
                return Optional.of(sub);
            }
        }
        return Optional.empty();
    }
}
