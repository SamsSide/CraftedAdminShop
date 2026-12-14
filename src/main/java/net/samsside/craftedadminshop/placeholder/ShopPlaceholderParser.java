package net.samsside.craftedadminshop.placeholder;

import net.samsside.craftedadminshop.limit.Period;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Parses the text after {@code %craftedadminshop_} (spec §8). Shop, entry and currency ids may contain {@code _}, so
 * ids are resolved against the live ones: shops longest id first (falling back to a shorter shop id when the longer
 * one has no such entry), the period of {@code left_} always the last segment. Pure.
 */
final class ShopPlaceholderParser {

    /** The per-entry placeholders. */
    enum Kind {
        OWNED("owned_", false),
        BOUGHT("bought_", true),
        LEFT("left_", true),
        PRICE("price_", false),
        STOCK("stock_", true);

        private final String prefix;
        private final boolean numeric;

        Kind(String prefix, boolean numeric) {
            this.prefix = prefix;
            this.numeric = numeric;
        }

        /** Numeric placeholders answer "0" when there is no value; text ones answer "". */
        boolean numeric() {
            return numeric;
        }
    }

    /** What a placeholder asks for. */
    sealed interface Parsed {
        /** {@code balance_<currency>} or {@code balance_raw_<currency>}. */
        record Balance(String currency, boolean raw) implements Parsed {
        }

        /** A per-entry value; {@code period} only for {@link Kind#LEFT}, else null. */
        record EntryValue(Kind kind, String shop, String entry, Period period) implements Parsed {
        }

        /** One of ours, but the id doesn't resolve: answer "0" when {@code numeric}, else "". */
        record Unresolved(boolean numeric) implements Parsed {
        }
    }

    private static final String BALANCE_RAW = "balance_raw_";
    private static final String BALANCE = "balance_";

    private ShopPlaceholderParser() {
    }

    /**
     * @param params      the placeholder text after the identifier and its {@code _}
     * @param shopIds     the live shop ids
     * @param entryExists whether {@code (shop, entry)} is a live entry
     * @param currencyExists whether a currency id is defined
     * @return empty when the placeholder is not one of ours (PlaceholderAPI then leaves it as typed)
     */
    static Optional<Parsed> parse(String params, Collection<String> shopIds, BiPredicate<String, String> entryExists,
                                  Predicate<String> currencyExists) {
        if (params == null || params.isEmpty()) {
            return Optional.empty();
        }
        if (params.startsWith(BALANCE_RAW)) {
            String id = params.substring(BALANCE_RAW.length());
            if (currencyExists.test(id)) {
                return Optional.of(new Parsed.Balance(id, true));
            }
            // balance_<currency> for a currency whose own id starts with raw_
            String plainId = params.substring(BALANCE.length());
            return Optional.of(currencyExists.test(plainId)
                    ? new Parsed.Balance(plainId, false) : new Parsed.Unresolved(true));
        }
        if (params.startsWith(BALANCE)) {
            String id = params.substring(BALANCE.length());
            return Optional.of(currencyExists.test(id) ? new Parsed.Balance(id, false) : new Parsed.Unresolved(false));
        }
        for (Kind kind : Kind.values()) {
            if (params.startsWith(kind.prefix)) {
                return Optional.of(entryValue(kind, params.substring(kind.prefix.length()), shopIds, entryExists));
            }
        }
        return Optional.empty();
    }

    private static Parsed entryValue(Kind kind, String rest, Collection<String> shopIds,
                                     BiPredicate<String, String> entryExists) {
        Period period = null;
        if (kind == Kind.LEFT) {
            int cut = rest.lastIndexOf('_');
            if (cut < 0) {
                return new Parsed.Unresolved(true);
            }
            period = period(rest.substring(cut + 1));
            if (period == null) {
                return new Parsed.Unresolved(true);
            }
            rest = rest.substring(0, cut);
        }
        List<String> byLength = new ArrayList<>(shopIds);
        byLength.sort(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
        for (String shop : byLength) {
            if (rest.length() > shop.length() + 1 && rest.startsWith(shop) && rest.charAt(shop.length()) == '_') {
                String entry = rest.substring(shop.length() + 1);
                if (entryExists.test(shop, entry)) {
                    return new Parsed.EntryValue(kind, shop, entry, period);
                }
            }
        }
        return new Parsed.Unresolved(kind.numeric());
    }

    private static Period period(String text) {
        for (Period period : Period.values()) {
            if (period.name().toLowerCase(Locale.ROOT).equals(text)) {
                return period;
            }
        }
        return null;
    }
}
