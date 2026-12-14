package net.samsside.craftedadminshop.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Tab-complete for {@code /cas}: pure and cache-only (it runs on the main thread for every keystroke). A sender sees only
 * the sub-commands whose node they hold, and nothing at all below a sub-command they may not run. Never returns null.
 */
public final class CasTabCompleter {

    /** What the completer may offer; every list comes from memory. */
    public interface Directory {
        List<String> shopIds();

        List<String> categoryIds(String shop);

        List<String> entryIds(String shop);

        /** Purchase ids staff have seen in review. */
        List<String> reviewIds();

        List<String> virtualCurrencyIds();
    }

    private static final int CAP = 50;
    private static final List<String> RESOLVE_ACTIONS = List.of("refund", "complete");
    private static final List<String> CURRENCY_ACTIONS = List.of("give", "take", "set", "balance");
    private static final List<String> LIMIT_ACTIONS = List.of("reset");

    private final Directory directory;

    public CasTabCompleter(Directory directory) {
        this.directory = directory;
    }

    /**
     * @param has     whether the sender holds a node
     * @param players names of the online players the sender can see
     * @param args    the typed arguments; the last one is being completed
     */
    public List<String> complete(Predicate<String> has, List<String> players, String[] args) {
        if (args.length == 0) {
            return List.of();
        }
        if (args.length == 1) {
            List<String> subs = new ArrayList<>();
            for (Sub sub : Sub.values()) {
                if (has.test(sub.node())) {
                    subs.add(sub.id());
                }
            }
            return filter(subs, args[0]);
        }
        Sub sub = Sub.find(args[0]).orElse(null);
        if (sub == null || !has.test(sub.node())) {
            return List.of();
        }
        int at = args.length; // 2 = the first argument after the sub-command
        String typed = args[at - 1];
        return filter(options(sub, at, args, players), typed);
    }

    private List<String> options(Sub sub, int at, String[] args, List<String> players) {
        return switch (sub) {
            case OPEN -> switch (at) {
                case 2 -> directory.shopIds();
                case 3 -> players;
                case 4 -> directory.categoryIds(args[1]);
                default -> List.of();
            };
            case HISTORY -> at == 2 ? players : List.of();
            case RESOLVE -> switch (at) {
                case 2 -> directory.reviewIds();
                case 3 -> RESOLVE_ACTIONS;
                default -> List.of();
            };
            case CURRENCY -> switch (at) {
                case 2 -> CURRENCY_ACTIONS;
                case 3 -> players;
                case 4 -> directory.virtualCurrencyIds();
                default -> List.of();
            };
            case LIMITS -> switch (at) {
                case 2 -> LIMIT_ACTIONS;
                case 3 -> players;
                case 4 -> directory.shopIds();
                case 5 -> directory.entryIds(args[3]);
                default -> List.of();
            };
            case RELOAD, REVIEW -> List.of();
        };
    }

    private static List<String> filter(List<String> options, String typed) {
        String prefix = typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                out.add(option);
                if (out.size() == CAP) {
                    break;
                }
            }
        }
        return out;
    }
}
