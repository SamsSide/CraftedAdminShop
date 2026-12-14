package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A thread-safe copy of the {@link LimitCache} counts that placeholders need ({@code bought_}, {@code left_},
 * {@code stock_}). {@link LimitCache} is main-thread only; this copy is rebuilt on the main thread after every
 * purchase step that changes a count and after every load, and read from any thread. A copy is only as fresh as its
 * last refresh: a day/week/month window that rolls over shows the old count until the next refresh (Task 10 can
 * refresh online players periodically). Unknown → empty, which placeholders answer as {@code 0}.
 */
public final class CountsMirror {

    private final Map<UUID, Map<EntryKey, Map<Period, Long>>> players = new ConcurrentHashMap<>();
    private volatile Map<EntryKey, Map<Period, Long>> global;

    /**
     * Copies the player's counts for every entry with a per-player limit. Main thread. Does nothing until the
     * player's counts have loaded.
     */
    public void refreshPlayer(UUID player, LimitCache cache, Collection<Shop> shops) {
        if (!cache.isReady(player)) {
            return;
        }
        Map<EntryKey, Map<Period, Long>> copy = new HashMap<>();
        for (Shop shop : shops) {
            for (Entry entry : shop.entries()) {
                if (entry.limits().player().any()) {
                    EntryKey key = new EntryKey(shop.id(), entry.id());
                    Map<Period, Long> byPeriod = new EnumMap<>(Period.class);
                    for (Period period : Period.values()) {
                        byPeriod.put(period, cache.count(player, key, period));
                    }
                    copy.put(key, byPeriod);
                }
            }
        }
        players.put(player, Map.copyOf(copy));
    }

    /** Copies the global counts of every entry with a global limit. Main thread. Nothing until they loaded. */
    public void refreshGlobal(LimitCache cache, Collection<Shop> shops) {
        if (!cache.isGlobalReady()) {
            return;
        }
        Map<EntryKey, Map<Period, Long>> copy = new HashMap<>();
        for (Shop shop : shops) {
            for (Entry entry : shop.entries()) {
                if (entry.limits().global().any()) {
                    EntryKey key = new EntryKey(shop.id(), entry.id());
                    Map<Period, Long> byPeriod = new EnumMap<>(Period.class);
                    for (Period period : Period.values()) {
                        byPeriod.put(period, cache.globalCount(key, period));
                    }
                    copy.put(key, byPeriod);
                }
            }
        }
        global = Map.copyOf(copy);
    }

    /** The player's count of the entry in the period's current window as of the last refresh. Any thread. */
    public OptionalLong player(UUID player, EntryKey key, Period period) {
        Map<EntryKey, Map<Period, Long>> counts = players.get(player);
        return lookup(counts, key, period);
    }

    /** Everyone's count of the entry as of the last refresh. Any thread. */
    public OptionalLong global(EntryKey key, Period period) {
        return lookup(global, key, period);
    }

    /** Drops the player's copy (quit). */
    public void forget(UUID player) {
        players.remove(player);
    }

    private static OptionalLong lookup(Map<EntryKey, Map<Period, Long>> counts, EntryKey key, Period period) {
        if (counts == null) {
            return OptionalLong.empty();
        }
        Map<Period, Long> byPeriod = counts.get(key);
        Long value = byPeriod == null ? null : byPeriod.get(period);
        return value == null ? OptionalLong.empty() : OptionalLong.of(value);
    }
}
