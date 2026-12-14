package net.samsside.craftedadminshop.shop;

/**
 * Purchase caps over the four windows. 0 means no cap for that window.
 *
 * @param total lifetime cap
 * @param day   cap per day
 * @param week  cap per week
 * @param month cap per month
 */
public record PeriodLimits(long total, long day, long week, long month) {

    public static final PeriodLimits NONE = new PeriodLimits(0, 0, 0, 0);

    public PeriodLimits {
        if (total < 0 || day < 0 || week < 0 || month < 0) {
            throw new IllegalArgumentException("limits cannot be negative");
        }
    }

    /** True when at least one window has a cap. */
    public boolean any() {
        return total > 0 || day > 0 || week > 0 || month > 0;
    }
}
