package net.samsside.craftedadminshop.integration;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.cacheddata.Result;
import net.luckperms.api.context.Context;
import net.luckperms.api.context.ImmutableContextSet;
import net.luckperms.api.model.data.DataMutateResult;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.query.QueryOptions;
import net.luckperms.api.util.Tristate;
import net.samsside.craftedadminshop.purchase.Ownership;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link LuckPermsGateway} over the LuckPerms 5.5 API. One of the two classes that import {@code net.luckperms.*}
 * (with nothing else); constructed only by {@link LuckPermsGateway#connect} once LuckPerms is enabled.
 */
final class LuckPermsHook implements LuckPermsGateway {

    /** The LuckPerms context key a non-global grant is scoped to. */
    static final String SERVER_CONTEXT = "server";

    private final LuckPerms luckPerms;
    private final Logger logger;
    /** Ownership checks run often (menu draws); a LuckPerms failure is logged once until one succeeds again. */
    private final AtomicBoolean ownsFailing = new AtomicBoolean();

    private LuckPermsHook(LuckPerms luckPerms, Logger logger) {
        this.luckPerms = luckPerms;
        this.logger = logger;
    }

    /** Throws (IllegalStateException, or a LinkageError) when LuckPerms' API is not loaded. */
    static LuckPermsHook create(Logger logger) {
        return new LuckPermsHook(LuckPermsProvider.get(), logger);
    }

    @Override
    public String serverName() {
        return luckPerms.getServerName();
    }

    @Override
    public boolean owns(Player player, String node, boolean global) {
        if (player == null || node == null || node.isBlank()) {
            return false;
        }
        try {
            User user = luckPerms.getUserManager().getUser(player.getUniqueId());
            if (user == null) {
                return false;
            }
            QueryOptions current = luckPerms.getPlayerAdapter(Player.class).getQueryOptions(player);
            boolean owned = ownedIn(user, current, node) || (global && ownedIn(user, withoutServer(current), node));
            if (ownsFailing.compareAndSet(true, false)) {
                logger.info("LuckPerms ownership checks are answering again.");
            }
            return owned;
        } catch (RuntimeException e) {
            if (ownsFailing.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "LuckPerms ownership check for " + player.getUniqueId() + " / " + node
                        + " failed; treating the entry as not owned until LuckPerms answers again.", e);
            }
            return false;
        }
    }

    /** TRUE from the cached data in {@code options}, decided by a node whose key is exactly {@code node}. */
    private static boolean ownedIn(User user, QueryOptions options, String node) {
        Result<Tristate, Node> result = user.getCachedData().getPermissionData(options).queryPermission(node);
        Node deciding = result.node();
        return Ownership.decide(node, result.result() == Tristate.TRUE, deciding == null ? null : deciding.getKey());
    }

    /** {@code options} with every {@code server} context removed (what a context-free grant applies in). */
    private static QueryOptions withoutServer(QueryOptions options) {
        ImmutableContextSet.Builder contexts = ImmutableContextSet.builder();
        for (Context context : options.context()) {
            if (!SERVER_CONTEXT.equalsIgnoreCase(context.getKey())) {
                contexts.add(context);
            }
        }
        return options.toBuilder().context(contexts.build()).build();
    }

    @Override
    public CompletableFuture<Boolean> grant(UUID player, String node, boolean global, String serverContext) {
        if (player == null || node == null || node.isBlank()
                || (!global && (serverContext == null || serverContext.isBlank()))) {
            return CompletableFuture.completedFuture(false);
        }
        Node toAdd;
        try {
            toAdd = global
                    ? Node.builder(node).value(true).build()
                    : Node.builder(node).value(true).withContext(SERVER_CONTEXT, serverContext).build();
        } catch (RuntimeException e) {
            // Nothing was sent to LuckPerms: a definite "not granted".
            logger.log(Level.WARNING, "LuckPerms refused to build node '" + node + "' for " + player + ".", e);
            return CompletableFuture.completedFuture(false);
        }
        AtomicReference<DataMutateResult> added = new AtomicReference<>();
        CompletableFuture<Void> saved;
        try {
            saved = luckPerms.getUserManager().modifyUser(player, user -> added.set(user.data().add(toAdd)));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
        if (saved == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("LuckPerms returned no future"));
        }
        // modifyUser loads the user, runs the change, then saves; an exceptional completion (load or save failed) is
        // passed through as "unknown".
        return saved.thenApply(ignored -> {
            DataMutateResult result = added.get();
            return result != null && (result.wasSuccessful() || result == DataMutateResult.FAIL_ALREADY_HAS);
        });
    }
}
