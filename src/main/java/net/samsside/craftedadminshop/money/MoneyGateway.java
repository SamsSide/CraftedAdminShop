package net.samsside.craftedadminshop.money;

import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * The shop's whole view of a player-balance economy, in whole units ({@code long}). No economy type appears here, so
 * every class but the implementation loads without the economy plugin.
 *
 * <p>Threads: futures may complete on any thread (an economy database thread, or at once on the caller's thread when
 * refused early). Hop to the main thread before touching a player or the world.
 *
 * <p>A transfer future that completes exceptionally means <b>unknown</b>: the caller must not treat it as a failure
 * (no refund, no "not enough") but send the purchase to review.
 */
public interface MoneyGateway {

    /** The player's balance floored to whole units; empty when it can't be read. Never completes exceptionally. */
    CompletableFuture<OptionalLong> balance(UUID player);

    /**
     * Moves {@code amount} from the player to this plugin's system {@code account} (a purchase). A non-positive
     * amount is {@link TransferOutcome#REFUSED} without asking the economy.
     */
    CompletableFuture<TransferOutcome> charge(UUID player, String account, long amount, String reason);

    /**
     * Moves {@code amount} from this plugin's system {@code account} to the player (a refund or a currency grant). A
     * non-positive amount is {@link TransferOutcome#REFUSED} without asking the economy.
     */
    CompletableFuture<TransferOutcome> pay(UUID player, String account, long amount, String reason);

    /**
     * Creates this plugin's system {@code account} (an ordinary account that can be paid out of) if missing. True
     * when it exists afterwards. Never completes exceptionally.
     */
    CompletableFuture<Boolean> ensureAccount(String account);
}
