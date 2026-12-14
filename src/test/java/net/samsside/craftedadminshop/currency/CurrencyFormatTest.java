package net.samsside.craftedadminshop.currency;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CurrencyFormatTest {

    private static final String GLYPH = "";

    private static final CurrencyDef MONEY = new CurrencyDef("money", CurrencyType.CRAFTEDECONOMY, "", "shop",
            "diamonds", "diamond", "<aqua><amount></aqua>", "example:money", "♦");
    private static final CurrencyDef SHARDS = new CurrencyDef("shards", CurrencyType.ITEM,
            "itemsadder:example:shard", "", "shards", "shard", "<light_purple><amount></light_purple>",
            "example:shards", "✦");
    private static final CurrencyDef TOKENS = new CurrencyDef("tokens", CurrencyType.ITEM,
            "itemsadder:example:token", "", "Voting Tokens", "Voting Token", "<gold><amount></gold>",
            "example:tokens", "✪");

    @Test
    void javaUsesGlyphInWhite() {
        assertEquals("<aqua>1,200</aqua> <white>" + GLYPH + "</white>",
                CurrencyFormat.render(MONEY, 1200, false, GLYPH));
    }

    @Test
    void unicodeSwitchUsesSymbol() {
        assertEquals("<aqua>1,200 ♦</aqua>", CurrencyFormat.render(MONEY, 1200, true, GLYPH),
                "the switch wins even when the glyph resolves");
    }

    @Test
    void missingGlyphFallsBack() {
        assertEquals("<aqua>1,200 ♦</aqua>", CurrencyFormat.render(MONEY, 1200, false, null));
        assertEquals("<aqua>1,200 ♦</aqua>", CurrencyFormat.render(MONEY, 1200, false, ""));
    }

    @Test
    void shardsAndTokens() {
        assertEquals("<light_purple>64</light_purple> <white>" + GLYPH + "</white>",
                CurrencyFormat.render(SHARDS, 64, false, GLYPH));
        assertEquals("<light_purple>64 ✦</light_purple>", CurrencyFormat.render(SHARDS, 64, true, GLYPH));
        assertEquals("<gold>1 ✪</gold>", CurrencyFormat.render(TOKENS, 1, false, null));
        assertEquals("<gold>3</gold> <white>" + GLYPH + "</white>", CurrencyFormat.render(TOKENS, 3, false, GLYPH));
    }

    @Test
    void groupsWithCommasWhateverTheDefaultLocale() {
        java.util.Locale before = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY); // would group with '.'
            assertEquals("1,000,000", CurrencyFormat.group(1_000_000));
            assertEquals("<aqua>1,000,000 ♦</aqua>", CurrencyFormat.render(MONEY, 1_000_000, true, null));
        } finally {
            java.util.Locale.setDefault(before);
        }
        assertEquals("0", CurrencyFormat.group(0));
        assertEquals("999", CurrencyFormat.group(999));
        assertEquals("1,000", CurrencyFormat.group(1000));
        assertEquals("9,223,372,036,854,775,807", CurrencyFormat.group(Long.MAX_VALUE));
    }

    @Test
    void negativeAmountsShowAsZero() {
        assertEquals("<aqua>0</aqua> <white>" + GLYPH + "</white>", CurrencyFormat.render(MONEY, -5, false, GLYPH));
        assertEquals("<aqua>0 ♦</aqua>", CurrencyFormat.render(MONEY, Long.MIN_VALUE, true, GLYPH));
        assertEquals("0 diamonds", CurrencyFormat.plain(MONEY, -1));
    }

    @Test
    void everyAmountTagIsReplaced() {
        CurrencyDef twice = new CurrencyDef("x", CurrencyType.VIRTUAL, "", "", "points", "point",
                "<green><amount></green>/<amount>", "", "•");
        assertEquals("<green>12</green>/12 <white>" + GLYPH + "</white>",
                CurrencyFormat.render(twice, 12, false, GLYPH));
    }

    @Test
    void aFormatWithoutAmountStillShowsTheNumber() {
        CurrencyDef broken = new CurrencyDef("x", CurrencyType.VIRTUAL, "", "", "points", "point", "<green>", "", "•");
        assertEquals("12 •", CurrencyFormat.render(broken, 12, false, null));
    }

    @Test
    void glyphCannotOpenATag() {
        assertEquals("<aqua>5</aqua> <white>\\<b></white>", CurrencyFormat.render(MONEY, 5, false, "<b>"));
    }

    @Test
    void plainUsesSingularOnlyForOne() {
        assertEquals("1,200 diamonds", CurrencyFormat.plain(MONEY, 1200));
        assertEquals("1 diamond", CurrencyFormat.plain(MONEY, 1));
        assertEquals("0 diamonds", CurrencyFormat.plain(MONEY, 0));
        assertEquals("1 Voting Token", CurrencyFormat.plain(TOKENS, 1));
        assertEquals("2 Voting Tokens", CurrencyFormat.plain(TOKENS, 2));
        CurrencyDef noSingular = new CurrencyDef("x", CurrencyType.VIRTUAL, "", "", "points", "", "<amount>", "", "•");
        assertEquals("1 points", CurrencyFormat.plain(noSingular, 1), "blank singular falls back to the plural");
    }
}
