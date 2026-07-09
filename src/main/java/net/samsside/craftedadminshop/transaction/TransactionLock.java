package net.samsside.craftedadminshop.transaction;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One in-flight transaction per player.
 *
 * <p>Transactions already run on the main thread, so this is not guarding against parallel threads. It
 * guards against re-entrancy: a rapid double-click in DeluxeMenus dispatches two console commands, and an
 * economy provider is free to fire events during a withdrawal that could dispatch a third. The second
 * caller is rejected rather than allowed to interleave with a half-finished transaction.
 */
public final class TransactionLock {

    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    /** @return false if this player already has a transaction in flight */
    public boolean tryAcquire(UUID playerId) {
        return active.add(playerId);
    }

    public void release(UUID playerId) {
        active.remove(playerId);
    }

    public void clear() {
        active.clear();
    }
}
