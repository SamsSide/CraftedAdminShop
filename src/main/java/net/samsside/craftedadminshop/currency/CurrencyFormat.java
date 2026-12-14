package net.samsside.craftedadminshop.currency;

import net.samsside.craftedadminshop.config.CurrencyDef;

import java.util.Locale;

/**
 * Turns an amount of a currency into MiniMessage text (spec §4.3). One renderer for menus, chat and the formatted
 * placeholders; pure, so the caller resolves the viewer's platform and the glyph first.
 * <ul>
 *   <li>Normally: the currency's {@code amount-format} with {@code <amount>} = the grouped number ({@code 1,200}),
 *       a space, then {@code <white>glyph</white>} (the ItemsAdder font image's character).</li>
 *   <li>Unicode form, when {@code useUnicode} is set (Floodgate viewer with {@code bedrock.unicode-fallback: true})
 *       or the glyph is missing: {@code amount-format} with {@code <amount>} = {@code <grouped> <bedrock-symbol>}.</li>
 * </ul>
 * Amounts are whole numbers; a negative amount is shown as 0.
 */
public final class CurrencyFormat {

    /** The tag an {@code amount-format} wraps. */
    public static final String AMOUNT_TAG = "<amount>";

    private CurrencyFormat() {
    }

    /**
     * MiniMessage text for {@code amount} of {@code currency}.
     *
     * @param useUnicode  true for the Unicode form ({@code bedrock.unicode-fallback} and a Floodgate viewer)
     * @param glyphOrNull the font image's character, or null / empty when it can't be resolved
     */
    public static String render(CurrencyDef currency, long amount, boolean useUnicode, String glyphOrNull) {
        String grouped = group(amount);
        String format = amountFormat(currency);
        if (useUnicode || glyphOrNull == null || glyphOrNull.isEmpty()) {
            String symbol = currency.bedrockSymbol() == null ? "" : currency.bedrockSymbol();
            String number = symbol.isEmpty() ? grouped : grouped + " " + symbol;
            return format.replace(AMOUNT_TAG, number);
        }
        return format.replace(AMOUNT_TAG, grouped) + " <white>" + escape(glyphOrNull) + "</white>";
    }

    /** Plain text for console and log lines: {@code 1,200 diamonds}, {@code 1 diamond}. */
    public static String plain(CurrencyDef currency, long amount) {
        long shown = Math.max(0, amount);
        String singular = currency.nameSingular();
        String word = shown == 1 && singular != null && !singular.isBlank() ? singular : currency.name();
        return group(shown) + " " + word;
    }

    /** The number grouped in threes with commas, whatever the JVM locale; negative shows as 0. */
    public static String group(long amount) {
        return String.format(Locale.ROOT, "%,d", Math.max(0, amount));
    }

    /** The currency's format, or a bare {@code <amount>} when it is blank or lost the tag (the number must show). */
    private static String amountFormat(CurrencyDef currency) {
        String format = currency.amountFormat();
        if (format == null || !format.contains(AMOUNT_TAG)) {
            return AMOUNT_TAG;
        }
        return format;
    }

    /** A glyph is one character from ItemsAdder; make sure it can never open a MiniMessage tag. */
    private static String escape(String glyph) {
        return glyph.replace("\\", "\\\\").replace("<", "\\<");
    }
}
