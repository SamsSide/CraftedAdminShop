package net.samsside.craftedadminshop.limit;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Limit counts in memory, per online player and globally, plus in-flight reservations.
 *
 * <p><b>Main thread only.</b> Every method must be called on the server main thread; the maps are plain
 * {@link HashMap}s with no locking, which is what makes "check the count, then reserve" one atomic step
 * for two players racing the last global stock. Database results ({@link Counts}) are loaded on the
 * database thread and handed in here by the caller after hopping back to the main thread.
 *
 * <p>The count for an entry and period is: the loaded count (only while its window is still the current
 * one), plus purchases committed in memory since the load that fall in the current window, plus open
 * reservations. Windows therefore roll over at midnight / Monday / the 1st without a reload.
 *
 * <p>Reloads never under-count. Pass {@code now} for a load from this cache's clock, taken on the main
 * thread <em>before</em> submitting the query: a commit made before that moment has its row in the query
 * result and is dropped on load; a commit made after it is kept. A purchase in flight across a reload can
 * be counted twice until the next load, which refuses early rather than oversells. A load older than the
 * one already held is ignored.
 */
public final class LimitCache {

    private final LimitWindow window;
    private final Clock clock;
    private final Map<UUID, Tally> players = new HashMap<>();
    private final Tally global = new Tally();

    public LimitCache(LimitWindow window, Clock clock) {
        this.window = Objects.requireNonNull(window, "window");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public LimitWindow window() {
        return window;
    }

    // ---- per player ----

    /** Installs counts read from the database for a player (main thread). */
    public void load(UUID player, Counts counts) {
        players.computeIfAbsent(Objects.requireNonNull(player, "player"), k -> new Tally()).load(counts);
    }

    /** True once a player's counts have loaded; until then limited entries are refused ({@code purchase.loading}). */
    public boolean isReady(UUID player) {
        Tally t = players.get(player);
        return t != null && t.loaded != null;
    }

    /** Counted purchases plus open reservations of the entry in the current window. */
    public long count(UUID player, EntryKey key, Period period) {
        Tally t = players.get(player);
        return t == null ? 0L : t.count(key, period, clock.instant());
    }

    /** Holds one unit of the entry for an in-flight purchase. */
    public void reserve(UUID player, EntryKey key) {
        players.computeIfAbsent(Objects.requireNonNull(player, "player"), k -> new Tally()).reserve(key);
    }

    /** Drops one reservation (purchase refused, failed or refunded). Never goes below zero. */
    public void release(UUID player, EntryKey key) {
        Tally t = players.get(player);
        if (t != null) t.release(key);
    }

    /** Turns one reservation into a counted purchase (purchase completed or sent to review). */
    public void commit(UUID player, EntryKey key) {
        Tally t = players.get(player);
        if (t != null) t.commit(key, clock.instant());
    }

    /**
     * The player's loaded counts no longer cover every limited entry (a reload added or changed limits): until a load
     * asked for at or after {@code since} lands, {@link #isReady} is false, so limited entries answer
     * {@code purchase.loading} instead of under-counting. Reservations and commits are kept. For a player whose join
     * load is still coming, that (older) load is ignored too. Online players only ({@link #forget} on quit). Take
     * {@code since} from this cache's clock on the main thread before submitting the new query.
     */
    public void unready(UUID player, Instant since) {
        players.computeIfAbsent(Objects.requireNonNull(player, "player"), k -> new Tally())
                .unready(Objects.requireNonNull(since, "since"));
    }

    /** As {@link #unready} for the global counts. */
    public void unreadyGlobal(Instant since) {
        global.unready(Objects.requireNonNull(since, "since"));
    }

    /** Drops everything held for a player (quit). Their purchase rows still count at the next load. */
    public void forget(UUID player) {
        players.remove(player);
    }

    // ---- global ----

    /** Installs global counts read from the database (enable and reload). */
    public void loadGlobal(Counts counts) {
        global.load(counts);
    }

    public boolean isGlobalReady() {
        return global.loaded != null;
    }

    public long globalCount(EntryKey key, Period period) {
        return global.count(key, period, clock.instant());
    }

    public void reserveGlobal(EntryKey key) {
        global.reserve(key);
    }

    public void releaseGlobal(EntryKey key) {
        global.release(key);
    }

    public void commitGlobal(EntryKey key) {
        global.commit(key, clock.instant());
    }

    /** Forgets every player and the global counts (disable). */
    public void clear() {
        players.clear();
        global.loaded = null;
        global.floor = null;
        global.reserved.clear();
        global.commits.clear();
    }

    /** One set of loaded counts, commits since the load and open reservations. */
    private final class Tally {
        Counts loaded;
        /** Loads read before this moment are ignored (set by {@link #unready}). */
        Instant floor;
        final Map<EntryKey, Integer> reserved = new HashMap<>();
        final Map<EntryKey, List<Instant>> commits = new HashMap<>();

        void load(Counts counts) {
            Objects.requireNonNull(counts, "counts");
            if (loaded != null && counts.asOf().isBefore(loaded.asOf())) return; // a stale load arrived late
            if (floor != null && counts.asOf().isBefore(floor)) return;            // read before a reload
            loaded = counts;
            Instant asOf = counts.asOf();
            commits.values().forEach(list -> list.removeIf(at -> at.isBefore(asOf)));
            commits.values().removeIf(List::isEmpty);
        }

        void unready(Instant since) {
            loaded = null;
            if (floor == null || since.isAfter(floor)) floor = since;
        }

        long count(EntryKey key, Period period, Instant now) {
            Instant start = window.start(period, now);
            long n = 0;
            if (loaded != null && !start.isAfter(window.start(period, loaded.asOf()))) {
                n += loaded.get(key, period);
            }
            List<Instant> landed = commits.get(key);
            if (landed != null) {
                for (Instant at : landed) {
                    if (!at.isBefore(start)) n++;
                }
            }
            return n + reserved.getOrDefault(key, 0);
        }

        void reserve(EntryKey key) {
            reserved.merge(Objects.requireNonNull(key, "key"), 1, Integer::sum);
        }

        void release(EntryKey key) {
            reserved.computeIfPresent(key, (k, n) -> n <= 1 ? null : n - 1);
        }

        void commit(EntryKey key, Instant at) {
            release(key);
            commits.computeIfAbsent(Objects.requireNonNull(key, "key"), k -> new ArrayList<>()).add(at);
        }
    }
}
