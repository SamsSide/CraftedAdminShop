package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.shop.Grant;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Hands over an entry's grants, in order, on the main thread (spec §9.4). Item, command and crate-ownership grants
 * run in the calling tick; permission and currency grants wait for LuckPerms / CraftedEconomy / the database for at
 * most {@code purchase-timeout-seconds}, and the next grant starts only after the previous one answered. The first
 * grant that doesn't succeed stops the run.
 *
 * <p>A grant either {@link Failure#FAILED failed} (it definitely gave nothing: refused, {@code false}, an unsafe name
 * caught before the command ran) or its outcome is {@link Failure#UNKNOWN unknown} (an exception from LuckPerms or the
 * economy, or no answer in time: it may have been given). The caller refunds only when the very first grant FAILED;
 * anything else is REVIEW (§9.5).
 */
public final class GrantRunner {

    /** CraftedCratesAddon's command for a {@code crate-ownership} grant (spec §4.4). */
    static final String CRATE_OWNERSHIP_COMMAND = "cca grant {player} ";

    /** Who a run is for. The settings are the purchase's snapshot (server context, currencies, timeout). */
    public record Context(UUID player, String playerName, String shopId, String entryId, Settings settings) {
        public Context {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(playerName, "playerName");
            Objects.requireNonNull(settings, "settings");
        }

        /** {@code shop:<shop>/<entry>}: the reason on CraftedEconomy transfers and virtual ledger rows. */
        public String reason() {
            return "shop:" + shopId + "/" + entryId;
        }
    }

    /** How the run stopped. */
    public enum Failure {
        /** Every grant ran. */
        NONE,
        /** The failed grant definitely gave nothing. */
        FAILED,
        /** The failed grant may have been given. */
        UNKNOWN
    }

    /**
     * The outcome of a run.
     *
     * @param total       grants in the entry
     * @param ran         grants that completed, in order, before the stop (all of them when {@code failure == NONE})
     * @param failedIndex index of the grant that stopped the run, -1 when none did
     * @param failure     how it stopped
     * @param reason      what went wrong ("" when nothing did)
     * @param steps       one short line per grant that ran, for the row detail
     */
    public record Report(int total, int ran, int failedIndex, Failure failure, String reason, List<String> steps) {
        public Report {
            steps = List.copyOf(steps);
        }

        public boolean allRan() {
            return failure == Failure.NONE;
        }

        /** True when nothing at all was given: the first grant failed definitely. Only then is a refund safe. */
        public boolean nothingGiven() {
            return failure == Failure.FAILED && failedIndex == 0;
        }

        /** {@code grants 1/3 ran (item ...); grant 2 (command) failed: ...} for the row detail. */
        public String describe() {
            StringBuilder out = new StringBuilder("grants ").append(ran).append('/').append(total).append(" ran");
            if (!steps.isEmpty()) {
                out.append(" (").append(String.join(", ", steps)).append(')');
            }
            if (failure != Failure.NONE) {
                out.append("; grant ").append(failedIndex + 1).append(' ')
                        .append(failure == Failure.UNKNOWN ? "outcome unknown: " : "failed: ").append(reason);
            }
            return out.toString();
        }
    }

    private final Waits waits;
    private final InventoryPort inventory;
    private final ConsoleCommands console;
    private final Supplier<Optional<LuckPermsGateway>> luckPerms;
    private final Supplier<Optional<MoneyGateway>> money;
    private final VirtualBalances virtual;
    private final Logger logger;

    public GrantRunner(MainThread main, InventoryPort inventory, ConsoleCommands console,
                       Supplier<Optional<LuckPermsGateway>> luckPerms, Supplier<Optional<MoneyGateway>> money,
                       VirtualBalances virtual, Logger logger) {
        this(main, new Waits(main), inventory, console, luckPerms, money, virtual, logger);
    }

    GrantRunner(MainThread main, Waits waits, InventoryPort inventory, ConsoleCommands console,
                Supplier<Optional<LuckPermsGateway>> luckPerms, Supplier<Optional<MoneyGateway>> money,
                VirtualBalances virtual, Logger logger) {
        Objects.requireNonNull(main, "main");
        this.waits = Objects.requireNonNull(waits, "waits");
        this.inventory = Objects.requireNonNull(inventory, "inventory");
        this.console = Objects.requireNonNull(console, "console");
        this.luckPerms = Objects.requireNonNull(luckPerms, "luckPerms");
        this.money = Objects.requireNonNull(money, "money");
        this.virtual = Objects.requireNonNull(virtual, "virtual");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * Runs the grants in order. Main thread. {@code done} is called exactly once, on the main thread: in this same
     * call when every grant is synchronous (item, command, crate-ownership), else after the last async answer.
     */
    public void run(Context context, List<Grant> grants, Consumer<Report> done) {
        step(context, List.copyOf(grants), 0, new ArrayList<>(), done);
    }

    private void step(Context ctx, List<Grant> grants, int index, List<String> steps, Consumer<Report> done) {
        if (index == grants.size()) {
            done.accept(new Report(grants.size(), index, -1, Failure.NONE, "", steps));
            return;
        }
        Grant grant = grants.get(index);
        Consumer<String> next = step -> {
            steps.add(step);
            step(ctx, grants, index + 1, steps, done);
        };
        Consumer<String> failed = reason -> done.accept(
                new Report(grants.size(), index, index, Failure.FAILED, reason, steps));
        Consumer<String> unknown = reason -> done.accept(
                new Report(grants.size(), index, index, Failure.UNKNOWN, reason, steps));
        try {
            switch (grant) {
                case Grant.ItemGrant item -> giveItems(ctx, item, next, failed);
                case Grant.CommandGrant command ->
                        dispatch(ctx, command.command(), "command", next, failed, unknown);
                case Grant.CrateOwnershipGrant crate ->
                        dispatch(ctx, CRATE_OWNERSHIP_COMMAND + crate.rewardId(), "crate-ownership " + crate.rewardId(),
                                next, failed, unknown);
                case Grant.PermissionGrant permission -> grantPermission(ctx, permission, next, failed, unknown);
                case Grant.CurrencyGrant currency -> deposit(ctx, currency, next, failed, unknown);
            }
        } catch (RuntimeException e) {
            // A bug or a misbehaving integration: whatever the grant did is unknown.
            logger.log(Level.SEVERE, "Grant " + (index + 1) + " of " + ctx.reason() + " for " + ctx.playerName()
                    + " threw", e);
            unknown.accept("threw " + Waits.describe(e));
        }
    }

    private void giveItems(Context ctx, Grant.ItemGrant item, Consumer<String> next, Consumer<String> failed) {
        String what = "item " + (item.hasData() ? "item-data" : item.itemRef()) + " x" + item.amount();
        if (inventory.give(ctx.player(), item)) {
            next.accept(what);
        } else {
            failed.accept(what + " could not be given (offline or the item can't be built)");
        }
    }

    /**
     * Runs a console command grant. An unsafe name or a {@code false} answer is a definite failure (nothing ran, or
     * the command said it did nothing); a command that <em>throws</em> may have done part of its work, so its outcome
     * is unknown and the purchase goes to review, never refunded.
     */
    private void dispatch(Context ctx, String template, String what, Consumer<String> next, Consumer<String> failed,
                          Consumer<String> unknown) {
        String command;
        try {
            command = CommandSafety.fill(template, ctx.playerName(), ctx.player());
        } catch (IllegalArgumentException unsafe) {
            failed.accept(what + " not run: the player name is not safe for a command");
            return;
        }
        boolean ran;
        try {
            ran = console.dispatch(command);
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "Grant command '" + command + "' for " + ctx.reason() + " threw", e);
            unknown.accept(what + " threw " + Waits.describe(e) + " (it may have run part-way)");
            return;
        }
        if (ran) {
            next.accept(what);
        } else {
            failed.accept(what + " '" + command + "' returned false");
        }
    }

    private void grantPermission(Context ctx, Grant.PermissionGrant permission, Consumer<String> next,
                                 Consumer<String> failed, Consumer<String> unknown) {
        String what = "permission " + permission.node();
        Optional<LuckPermsGateway> gateway = luckPerms.get();
        if (gateway.isEmpty()) {
            failed.accept(what + ": LuckPerms is not available");
            return;
        }
        String context = ctx.settings().serverContext();
        if (!permission.global() && (context == null || context.isBlank())) {
            failed.accept(what + ": server-context is blank");
            return;
        }
        CompletableFuture<Boolean> future = guard(() -> gateway.get().grant(ctx.player(), permission.node(),
                permission.global(), context));
        await(ctx, future, "LuckPerms", what, (added, error) -> {
            if (error != null) {
                unknown.accept(what + ": LuckPerms failed part-way (" + Waits.describe(error) + ")");
            } else if (Boolean.TRUE.equals(added)) {
                next.accept(what);
            } else {
                failed.accept(what + ": LuckPerms refused it");
            }
        }, unknown);
    }

    private void deposit(Context ctx, Grant.CurrencyGrant grant, Consumer<String> next, Consumer<String> failed,
                         Consumer<String> unknown) {
        String what = "currency " + grant.currencyId() + " x" + grant.amount();
        Optional<CurrencyDef> def = ctx.settings().currency(grant.currencyId());
        if (def.isEmpty()) {
            failed.accept(what + ": the currency is not configured");
            return;
        }
        if (def.get().type() == CurrencyType.CRAFTEDECONOMY) {
            Optional<MoneyGateway> gateway = money.get();
            if (gateway.isEmpty()) {
                failed.accept(what + ": CraftedEconomy is not available");
                return;
            }
            CompletableFuture<TransferOutcome> future = guard(() -> gateway.get().pay(ctx.player(),
                    def.get().account(), grant.amount(), ctx.reason()));
            await(ctx, future, "CraftedEconomy", what, (outcome, error) -> {
                if (error != null) {
                    unknown.accept(what + ": CraftedEconomy outcome unknown (" + Waits.describe(error) + ")");
                } else if (outcome == TransferOutcome.SUCCESS) {
                    next.accept(what);
                } else {
                    failed.accept(what + ": CraftedEconomy answered " + outcome);
                }
            }, unknown);
        } else if (def.get().type() == CurrencyType.VIRTUAL) {
            CompletableFuture<Long> future = guard(() -> virtual.credit(grant.currencyId(), ctx.player(),
                    grant.amount(), ctx.reason(), PurchaseService.ACTOR));
            await(ctx, future, "the database", what, (balance, error) -> {
                if (error != null) {
                    unknown.accept(what + ": database outcome unknown (" + Waits.describe(error) + ")");
                } else {
                    next.accept(what);
                }
            }, unknown);
        } else {
            failed.accept(what + ": an item currency can't be deposited");
        }
    }

    private <T> void await(Context ctx, CompletableFuture<T> future, String who, String what,
                           BiConsumer<T, Throwable> answer, Consumer<String> unknown) {
        long timeoutMillis = ctx.settings().purchaseTimeoutSeconds() * 1000L;
        waits.onMain(future, timeoutMillis, answer,
                () -> unknown.accept(what + ": no answer from " + who + " within "
                        + ctx.settings().purchaseTimeoutSeconds() + "s"),
                (value, error) -> logger.warning("Late answer from " + who + " for " + what + " (" + ctx.reason()
                        + ", " + ctx.playerName() + "): " + (error != null ? Waits.describe(error) : value)
                        + "; the purchase was already sent to review."));
    }

    /** A call that throws becomes a failed future: the outcome is unknown, never guessed. */
    private static <T> CompletableFuture<T> guard(Supplier<CompletableFuture<T>> call) {
        try {
            CompletableFuture<T> future = call.get();
            return future != null ? future
                    : CompletableFuture.failedFuture(new IllegalStateException("no future returned"));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }
}
