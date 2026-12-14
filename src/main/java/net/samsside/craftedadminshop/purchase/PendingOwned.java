package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.limit.EntryKey;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-time entries bought a moment ago whose permission LuckPerms may not show yet (spec §9.3). Holding them here
 * stops a second purchase in the gap between the grant and LuckPerms' cache catching up. An entry leaves when
 * LuckPerms shows the node (the caller {@link #remove}s it), when the purchase is refunded or failed, or after
 * {@link #TTL_MILLIS}. Survives quit (a relog inside the gap must not reopen it).
 *
 * <p>Thread-safe: written on the main thread, read by placeholders on any thread.
 */
public final class PendingOwned {

    /** Five minutes (spec §9.3). */
    public static final long TTL_MILLIS = 5 * 60 * 1000L;

    private record Key(UUID player, EntryKey entry) {
    }

    private final Map<Key, Long> added = new ConcurrentHashMap<>();

    /** Marks the entry pending for the player from {@code nowMillis}. */
    public void add(UUID player, EntryKey entry, long nowMillis) {
        added.put(new Key(Objects.requireNonNull(player), Objects.requireNonNull(entry)), nowMillis);
    }

    public void remove(UUID player, EntryKey entry) {
        added.remove(new Key(player, entry));
    }

    /**
     * True while the entry is pending; an entry older than {@link #TTL_MILLIS} is dropped and reads false. A clock
     * that stepped back keeps the entry (it expires once the clock passes the TTL again): refusing a little longer
     * is the safe side.
     */
    public boolean isPending(UUID player, EntryKey entry, long nowMillis) {
        Key key = new Key(player, entry);
        Long at = added.get(key);
        if (at == null) {
            return false;
        }
        if (nowMillis - at >= TTL_MILLIS) {
            added.remove(key, at);
            return false;
        }
        return true;
    }

    public int size() {
        return added.size();
    }

    public void clear() {
        added.clear();
    }
}
