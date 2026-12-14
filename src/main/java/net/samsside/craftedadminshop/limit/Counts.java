package net.samsside.craftedadminshop.limit;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Limit counts read from the {@code purchases} table at one moment ({@link #asOf()}): for each entry, how
 * many counting purchases fall in the current DAY, WEEK, MONTH and TOTAL window as of that moment.
 *
 * <p>Immutable once built; safe to hand from the database thread to the main thread. A missing entry or
 * period reads as 0.
 */
public final class Counts {

    private final Instant asOf;
    private final Map<EntryKey, Map<Period, Long>> counts;

    private Counts(Instant asOf, Map<EntryKey, Map<Period, Long>> counts) {
        this.asOf = asOf;
        this.counts = counts;
    }

    /** No purchases, as of {@code asOf}. */
    public static Counts empty(Instant asOf) {
        return new Counts(Objects.requireNonNull(asOf, "asOf"), Map.of());
    }

    public static Builder builder(Instant asOf) {
        return new Builder(asOf);
    }

    /** The moment the windows were computed for (the {@code now} passed to the query). */
    public Instant asOf() {
        return asOf;
    }

    public long get(EntryKey key, Period period) {
        Map<Period, Long> byPeriod = counts.get(key);
        if (byPeriod == null) return 0L;
        Long n = byPeriod.get(period);
        return n == null ? 0L : n;
    }

    /** Entries with at least one recorded count. */
    public Set<EntryKey> keys() {
        return counts.keySet();
    }

    @Override
    public String toString() {
        return "Counts{asOf=" + asOf + ", " + counts + "}";
    }

    public static final class Builder {
        private final Instant asOf;
        private final Map<EntryKey, Map<Period, Long>> counts = new HashMap<>();

        private Builder(Instant asOf) {
            this.asOf = Objects.requireNonNull(asOf, "asOf");
        }

        public Builder set(EntryKey key, Period period, long count) {
            if (count < 0) throw new IllegalArgumentException("negative count " + count + " for " + key);
            counts.computeIfAbsent(Objects.requireNonNull(key, "key"), k -> new EnumMap<>(Period.class))
                    .put(Objects.requireNonNull(period, "period"), count);
            return this;
        }

        public Counts build() {
            Map<EntryKey, Map<Period, Long>> copy = new HashMap<>();
            counts.forEach((k, v) -> copy.put(k, Collections.unmodifiableMap(new EnumMap<>(v))));
            return new Counts(asOf, Collections.unmodifiableMap(copy));
        }
    }
}
