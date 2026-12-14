package net.samsside.craftedadminshop.placeholder;

import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.placeholder.ShopPlaceholderParser.Kind;
import net.samsside.craftedadminshop.placeholder.ShopPlaceholderParser.Parsed;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopPlaceholderParserTest {

    /** Shops "tags" and "tags_rare" (prefix of each other), entries with underscores; currencies incl. "raw_gold". */
    private static final Map<String, Set<String>> SHOPS = Map.of(
            "tags", Set.of("red_tag", "rare_red", "rare_blue"),
            "tags_rare", Set.of("blue", "gold_day"),
            "kits", Set.of("starter"));
    private static final Set<String> CURRENCIES = Set.of("gems", "raw_gold", "gold");

    private static Optional<Parsed> parse(String params) {
        return ShopPlaceholderParser.parse(params, SHOPS.keySet(),
                (shop, entry) -> SHOPS.getOrDefault(shop, Set.of()).contains(entry), CURRENCIES::contains);
    }

    @Test
    void balanceFormattedAndRaw() {
        assertEquals(Optional.of(new Parsed.Balance("gems", false)), parse("balance_gems"));
        assertEquals(Optional.of(new Parsed.Balance("gems", true)), parse("balance_raw_gems"));
        assertEquals(Optional.of(new Parsed.Balance("gold", true)), parse("balance_raw_gold"),
                "balance_raw_<id> wins over a currency literally named raw_<id>");
        assertEquals(Optional.of(new Parsed.Balance("raw_gold", true)), parse("balance_raw_raw_gold"));
    }

    @Test
    void entryValuesResolveUnderscoredIdsLongestShopFirst() {
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.OWNED, "tags", "red_tag", null)), parse("owned_tags_red_tag"));
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.BOUGHT, "tags_rare", "blue", null)),
                parse("bought_tags_rare_blue"));
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.PRICE, "tags", "rare_red", null)),
                parse("price_tags_rare_red"), "falls back to the shorter shop when the longer has no such entry");
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.PRICE, "tags_rare", "blue", null)),
                parse("price_tags_rare_blue"), "truly ambiguous text goes to the longest shop id");
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.STOCK, "kits", "starter", null)), parse("stock_kits_starter"));
    }

    @Test
    void leftTakesThePeriodFromTheEnd() {
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.LEFT, "kits", "starter", Period.DAY)),
                parse("left_kits_starter_day"));
        assertEquals(Optional.of(new Parsed.EntryValue(Kind.LEFT, "tags_rare", "gold_day", Period.TOTAL)),
                parse("left_tags_rare_gold_day_total"));
        for (Period period : Period.values()) {
            String suffix = period.name().toLowerCase(java.util.Locale.ROOT);
            assertEquals(Optional.of(new Parsed.EntryValue(Kind.LEFT, "kits", "starter", period)),
                    parse("left_kits_starter_" + suffix));
        }
    }

    @Test
    void knownKindWithUnknownIdIsUnresolvedTypedForItsValue() {
        assertEquals(Optional.of(new Parsed.Unresolved(false)), parse("balance_nope"));
        assertEquals(Optional.of(new Parsed.Unresolved(true)), parse("balance_raw_nope"));
        assertEquals(Optional.of(new Parsed.Unresolved(false)), parse("owned_kits_nope"));
        assertEquals(Optional.of(new Parsed.Unresolved(true)), parse("bought_nope_starter"));
        assertEquals(Optional.of(new Parsed.Unresolved(true)), parse("left_kits_starter_year"));
        assertEquals(Optional.of(new Parsed.Unresolved(true)), parse("left_kits_starter"));
        assertEquals(Optional.of(new Parsed.Unresolved(false)), parse("price_"));
        assertEquals(Optional.of(new Parsed.Unresolved(true)), parse("stock_kits"));
    }

    @Test
    void notOursIsEmpty() {
        for (String params : List.of("", "foo", "balance", "ownedkits_starter", "BALANCE_gems")) {
            assertTrue(parse(params).isEmpty(), params);
        }
    }

    @Test
    void numericKindsSayZeroTextKindsSayBlank() {
        assertTrue(Kind.BOUGHT.numeric() && Kind.LEFT.numeric() && Kind.STOCK.numeric());
        assertTrue(!Kind.OWNED.numeric() && !Kind.PRICE.numeric());
    }
}
