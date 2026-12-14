package net.samsside.craftedadminshop.limit;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Objects;

/**
 * Where each limit {@link Period} starts and when it next resets, in one zone (Europe/London on the network).
 *
 * <p>DAY starts at 00:00, WEEK at Monday 00:00, MONTH at the 1st 00:00, all local to the zone, so the
 * boundaries follow daylight-saving changes (a 23- or 25-hour day). TOTAL starts at the epoch and
 * never resets: {@link #nextReset} returns {@link Instant#MAX} for it.
 *
 * <p>Pure and immutable; safe from any thread.
 */
public final class LimitWindow {

    private final ZoneId zone;

    public LimitWindow(ZoneId zone) {
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    public ZoneId zone() {
        return zone;
    }

    /** The first instant of the window {@code now} falls in (inclusive). */
    public Instant start(Period period, Instant now) {
        LocalDate today = now.atZone(zone).toLocalDate();
        return switch (period) {
            case DAY -> today.atStartOfDay(zone).toInstant();
            case WEEK -> monday(today).atStartOfDay(zone).toInstant();
            case MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant();
            case TOTAL -> Instant.EPOCH;
        };
    }

    /** The first instant of the next window, or {@link Instant#MAX} for TOTAL (never resets). */
    public Instant nextReset(Period period, Instant now) {
        LocalDate today = now.atZone(zone).toLocalDate();
        return switch (period) {
            case DAY -> today.plusDays(1).atStartOfDay(zone).toInstant();
            case WEEK -> monday(today).plusWeeks(1).atStartOfDay(zone).toInstant();
            case MONTH -> today.withDayOfMonth(1).plusMonths(1).atStartOfDay(zone).toInstant();
            case TOTAL -> Instant.MAX;
        };
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
