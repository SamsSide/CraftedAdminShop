package net.samsside.craftedadminshop.purchase;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One purchase in flight per player (spec §9.2, §9.7). A second click, a second menu or a confirm screen clicked
 * twice while a purchase is still charging or granting is refused with {@code purchase.busy}.
 *
 * <p>Purchases start on the main thread, so this guards re-entrancy rather than parallel threads; the set is
 * concurrent anyway so off-thread readers (placeholders, disable) can ask {@link #contains} and {@link #size}.
 */
public final class InFlight {

    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    /** False when this player already has a purchase in flight. */
    public boolean tryAcquire(UUID player) {
        return active.add(player);
    }

    public void release(UUID player) {
        active.remove(player);
    }

    public boolean contains(UUID player) {
        return active.contains(player);
    }

    public int size() {
        return active.size();
    }

    public void clear() {
        active.clear();
    }
}
