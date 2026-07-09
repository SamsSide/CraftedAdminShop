package net.samsside.craftedadminshop.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Formats prices and balances for display. */
public final class Numbers {

    /** {@link DecimalFormat} is not thread-safe and PlaceholderAPI may query off the main thread. */
    private static final ThreadLocal<DecimalFormat> FORMAT = ThreadLocal.withInitial(
            () -> new DecimalFormat("#0.##", DecimalFormatSymbols.getInstance(Locale.US)));

    private Numbers() {
    }

    /** Renders {@code 500.0} as {@code "500"} and {@code 12.505} as {@code "12.51"}. */
    public static String format(double value) {
        if (!Double.isFinite(value)) {
            return "0";
        }
        return FORMAT.get().format(value);
    }
}
