package net.samsside.craftedadminshop.money;

import net.craftedsurvival.craftedeconomy.CraftedEconomy;
import net.craftedsurvival.craftedeconomy.CraftedEconomyAPI;
import net.craftedsurvival.craftedeconomy.api.AccountKind;
import net.craftedsurvival.craftedeconomy.api.AccountRef;
import net.craftedsurvival.craftedeconomy.api.TransferResult;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * {@link MoneyGateway} over CraftedEconomy 1.3.0. The only class in the plugin that imports
 * {@code net.craftedsurvival.*}; it is loaded only through {@link #connect}, which callers reach after checking that
 * CraftedEconomy is enabled (and which survives it not being there).
 *
 * <p>System accounts are this plugin's own ({@code AccountRef.system(plugin, name)}), so no other plugin can move them
 * and this plugin can't touch anyone else's. Amounts are whole units; they become a {@code double} only at the
 * CraftedEconomy call, where every value up to 2<sup>53</sup> is exact.
 */
public final class CraftedEconomyGateway implements MoneyGateway {

    /** The largest whole amount a {@code double} holds exactly. */
    static final long MAX_EXACT = 1L << 53;

    private final Plugin plugin;
    private final CraftedEconomyAPI api;

    CraftedEconomyGateway(Plugin plugin, CraftedEconomyAPI api) {
        if (plugin == null || api == null) {
            throw new IllegalArgumentException("CraftedEconomyGateway needs the plugin and the API");
        }
        this.plugin = plugin;
        this.api = api;
    }

    /**
     * The gateway over CraftedEconomy's API, or empty when it cannot be found (see {@link #lookup}). The caller never
     * sees a CraftedEconomy type. Safe to call when CraftedEconomy is not installed: the linkage error is caught here.
     */
    public static Optional<MoneyGateway> connect(Plugin plugin, Server server) {
        try {
            return lookup(server).map(api -> new CraftedEconomyGateway(plugin, api));
        } catch (LinkageError | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * CraftedEconomy's API: from the ServicesManager when it is registered there, else (CraftedEconomy 1.3.0 never
     * registers it) from its static {@code CraftedEconomy.getAPI()} while the plugin is enabled.
     */
    private static Optional<CraftedEconomyAPI> lookup(Server server) {
        return firstFound(() -> server.getServicesManager().load(CraftedEconomyAPI.class),
                () -> server.getPluginManager().isPluginEnabled("CraftedEconomy"),
                CraftedEconomy::getAPI);
    }

    /**
     * The registered service, else the fallback accessor (asked only while {@code enabled}); a fallback that throws
     * (including a linkage error) or answers null is empty.
     */
    static <T> Optional<T> firstFound(Supplier<T> service, BooleanSupplier enabled, Supplier<T> fallback) {
        T registered = service.get();
        if (registered != null) {
            return Optional.of(registered);
        }
        if (!enabled.getAsBoolean()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(fallback.get());
        } catch (RuntimeException | LinkageError e) {
            return Optional.empty();
        }
    }

    @Override
    public CompletableFuture<OptionalLong> balance(UUID player) {
        if (player == null) {
            return CompletableFuture.completedFuture(OptionalLong.empty());
        }
        return call(() -> api.getBalance(player))
                .handle((value, error) -> {
                    if (error != null || value == null || value.isNaN() || value.isInfinite()) {
                        return OptionalLong.empty();
                    }
                    return OptionalLong.of((long) Math.floor(value));
                });
    }

    @Override
    public CompletableFuture<TransferOutcome> charge(UUID player, String account, long amount, String reason) {
        if (player == null || account == null || account.isBlank() || !acceptable(amount)) {
            return CompletableFuture.completedFuture(TransferOutcome.REFUSED);
        }
        return transfer(AccountRef.player(player), AccountRef.system(plugin, account), amount, reason);
    }

    @Override
    public CompletableFuture<TransferOutcome> pay(UUID player, String account, long amount, String reason) {
        if (player == null || account == null || account.isBlank() || !acceptable(amount)) {
            return CompletableFuture.completedFuture(TransferOutcome.REFUSED);
        }
        return transfer(AccountRef.system(plugin, account), AccountRef.player(player), amount, reason);
    }

    @Override
    public CompletableFuture<Boolean> ensureAccount(String account) {
        if (account == null || account.isBlank()) {
            return CompletableFuture.completedFuture(false);
        }
        return call(() -> api.ensureSystemAccount(plugin, account, AccountKind.ACCOUNT))
                .handle((ok, error) -> error == null && Boolean.TRUE.equals(ok));
    }

    private CompletableFuture<TransferOutcome> transfer(AccountRef from, AccountRef to, long amount, String reason) {
        double exact = toDouble(amount);
        // CE's future never completes exceptionally; a throw, a null future or a null result here is "unknown", left
        // exceptional so the purchase goes to review rather than guessing that nothing moved.
        return call(() -> api.transfer(plugin, from, to, exact, reason))
                .thenApply(CraftedEconomyGateway::map);
    }

    /** A positive whole amount a {@code double} carries exactly. */
    static boolean acceptable(long amount) {
        return amount > 0 && amount <= MAX_EXACT;
    }

    /** The one place a whole amount becomes CraftedEconomy's {@code double}. */
    static double toDouble(long amount) {
        if (!acceptable(amount)) {
            throw new IllegalArgumentException("amount not a positive exact whole number: " + amount);
        }
        return (double) amount;
    }

    /** CraftedEconomy's result as the shop's outcome; null (no result) throws, which makes the future unknown. */
    static TransferOutcome map(TransferResult result) {
        if (result == null) {
            throw new IllegalStateException("CraftedEconomy returned no transfer result");
        }
        return switch (result) {
            case SUCCESS -> TransferOutcome.SUCCESS;
            case INSUFFICIENT_FUNDS -> TransferOutcome.INSUFFICIENT_FUNDS;
            case NO_ACCOUNT -> TransferOutcome.NO_ACCOUNT;
            case DATABASE_UNAVAILABLE, RETRY_FAILED -> TransferOutcome.UNAVAILABLE;
            case DATABASE_ERROR -> TransferOutcome.ERROR;
            case INVALID_AMOUNT, SAME_ACCOUNT, FORBIDDEN, SINK_DEBIT -> TransferOutcome.REFUSED;
        };
    }

    /** Runs a CraftedEconomy call; a throw (including a linkage error) or a null future becomes a failed future. */
    private static <T> CompletableFuture<T> call(Supplier<CompletableFuture<T>> work) {
        try {
            CompletableFuture<T> future = work.get();
            return future != null ? future
                    : CompletableFuture.failedFuture(new IllegalStateException("CraftedEconomy returned no future"));
        } catch (RuntimeException | LinkageError e) {
            return CompletableFuture.failedFuture(e);
        }
    }
}
