package net.samsside.craftedadminshop.purchase;

/**
 * The server main thread as a port, so the pipeline runs under a fake scheduler in tests. Every callback of an async
 * step (database, CraftedEconomy, LuckPerms) comes back through {@link #execute} before it touches a player, an
 * inventory or the in-memory limit counts.
 */
public interface MainThread {

    /** A scheduled task that can be called off. */
    interface Cancellable {
        void cancel();
    }

    /** Runs the task on the main thread soon (the next tick on a server). Safe from any thread. */
    void execute(Runnable task);

    /** Runs the task on the main thread after about {@code delayMillis} (at least one tick). Safe from any thread. */
    Cancellable later(long delayMillis, Runnable task);

    /** True when the caller is on the main thread. */
    boolean isMainThread();
}
