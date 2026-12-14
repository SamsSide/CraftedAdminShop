package net.samsside.craftedadminshop.limit;

/** A limit window. {@link LimitWindow} says where each one starts and resets. */
public enum Period {
    /** From 00:00 today in the configured zone. */
    DAY,
    /** From Monday 00:00 this week in the configured zone. */
    WEEK,
    /** From the 1st of this month, 00:00, in the configured zone. */
    MONTH,
    /** Every purchase ever (from the epoch); never resets. */
    TOTAL
}
