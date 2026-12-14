package net.samsside.craftedadminshop.purchase;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;

/**
 * Waits for an async answer (database, CraftedEconomy, LuckPerms) without blocking: the answer, or the timeout, comes
 * back on the main thread, exactly one of the two. An answer that arrives after the timeout goes to {@code late}
 * instead (to be logged; the purchase has already moved on). Also tracks every outstanding future so disable can wait
 * a bounded time for them (spec §9.6).
 */
final class Waits {

    private final MainThread main;
    private final Set<CompletableFuture<?>> outstanding = ConcurrentHashMap.newKeySet();

    Waits(MainThread main) {
        this.main = main;
    }

    /**
     * @param result  the answer (value, or the unwrapped error), on the main thread, if it beat the timeout
     * @param timeout run on the main thread if the timeout came first
     * @param late    the answer, on the main thread, if it came after the timeout
     */
    <T> void onMain(CompletableFuture<T> future, long timeoutMillis, BiConsumer<T, Throwable> result,
                    Runnable timeout, BiConsumer<T, Throwable> late) {
        boolean[] settled = {false};   // main thread only
        outstanding.add(future);
        MainThread.Cancellable timer = main.later(timeoutMillis, () -> {
            if (!settled[0]) {
                settled[0] = true;
                timeout.run();
            }
        });
        future.whenComplete((value, error) -> {
            outstanding.remove(future);
            main.execute(() -> {
                Throwable cause = unwrap(error);
                if (settled[0]) {
                    late.accept(value, cause);
                    return;
                }
                settled[0] = true;
                timer.cancel();
                result.accept(value, cause);
            });
        });
    }

    /** Futures still waiting for an answer. */
    int outstanding() {
        return outstanding.size();
    }

    /**
     * Blocks up to {@code timeoutMillis} for every outstanding future to answer (disable only). True when none is
     * left. Their main-thread follow-ups may never run; rows they leave PENDING or CHARGED become REVIEW at the next
     * enable.
     */
    boolean awaitOutstanding(long timeoutMillis) {
        CompletableFuture<?>[] all = outstanding.toArray(new CompletableFuture<?>[0]);
        if (all.length == 0) {
            return true;
        }
        try {
            CompletableFuture.allOf(all).get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | CompletionException e) {
            // A failed future is still an answer; a timeout leaves some behind (reported below).
        }
        for (CompletableFuture<?> future : all) {
            if (!future.isDone()) {
                return false;
            }
        }
        return true;
    }

    static Throwable unwrap(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** One short line naming an error, for row details and logs. */
    static String describe(Throwable error) {
        if (error == null) {
            return "no error";
        }
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
