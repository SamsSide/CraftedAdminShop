package net.samsside.craftedadminshop.command;

import java.util.regex.Pattern;

/** Pure argument parsing for {@code /cas}: whole numbers with bounds, never an exception. */
public final class CasArgs {

    /** The most one give/take/set may name (spec §3). */
    public static final long MAX_AMOUNT = 1_000_000_000L;
    /** Smallest give/take amount; {@code set} may also be 0. */
    public static final long MIN_CHANGE = 1L;

    private static final Pattern WHOLE = Pattern.compile("-?[0-9]{1,18}");

    /** The result of parsing a whole number against bounds. */
    public sealed interface Number {
        record Valid(long value) implements Number {
        }

        /** Not a whole number at all (letters, decimals, empty, too many digits). */
        record NotANumber(String input) implements Number {
        }

        /** A whole number outside the allowed range. */
        record OutOfRange(String input) implements Number {
        }
    }

    private CasArgs() {
    }

    /** {@code input} as a whole number in {@code min..max}. */
    public static Number number(String input, long min, long max) {
        if (input == null || !WHOLE.matcher(input).matches()) {
            return new Number.NotANumber(String.valueOf(input));
        }
        long value = Long.parseLong(input);
        return value < min || value > max ? new Number.OutOfRange(input) : new Number.Valid(value);
    }

    /** A give/take amount (1..1,000,000,000) or, with {@code allowZero}, a set amount (0..1,000,000,000). */
    public static Number amount(String input, boolean allowZero) {
        return number(input, allowZero ? 0 : MIN_CHANGE, MAX_AMOUNT);
    }

    /** A page number, 1 or more (up to an int). */
    public static Number page(String input) {
        return number(input, 1, Integer.MAX_VALUE);
    }

    /** A purchase id, 1 or more. */
    public static Number purchaseId(String input) {
        return number(input, 1, Long.MAX_VALUE);
    }

    /** How many pages hold {@code total} rows, never less than 1. */
    public static int pages(long total, int pageSize) {
        return (int) Math.max(1, (total + pageSize - 1) / pageSize);
    }
}
