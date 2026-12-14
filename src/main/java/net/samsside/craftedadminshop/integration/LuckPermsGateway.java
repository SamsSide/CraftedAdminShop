package net.samsside.craftedadminshop.integration;

import org.bukkit.Server;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The shop's view of LuckPerms: ownership of permission-granted entries (spec §9.3) and permission grants. No
 * LuckPerms type appears here, so this interface loads on every server; {@link LuckPermsHook} is touched only by
 * {@link #connect} once LuckPerms is enabled.
 */
public interface LuckPermsGateway {

    /** The name in LuckPerms' {@code plugin.yml}. */
    String PLUGIN_NAME = "LuckPerms";

    /**
     * Whether the online player owns {@code node}: LuckPerms' cached permission data in the player's current contexts
     * answers TRUE <em>and</em> the node that decided it has exactly that key ({@code Ownership.decide}), so a
     * wildcard never counts. With {@code global} (the grant is context-free) the check is also made with the
     * player's contexts minus {@code server}, and either answer owning is enough. Main thread; reads only cached data.
     * False when the player isn't loaded in LuckPerms or LuckPerms throws.
     */
    boolean owns(Player player, String node, boolean global);

    /**
     * Adds {@code node = true} to the player (loading them if offline) and saves: with context
     * {@code server=<serverContext>} unless {@code global}. Completes {@code true} when the node was added or the
     * player already had exactly that node, {@code false} when LuckPerms refused it or the arguments are unusable
     * (blank node, or no server context for a non-global grant). Completes <b>exceptionally</b> when LuckPerms failed
     * part-way (load or save): unknown, the node may or may not be saved.
     */
    CompletableFuture<Boolean> grant(UUID player, String node, boolean global, String serverContext);

    /** LuckPerms' own server name ({@code server:} in its config), or null when it can't say. */
    String serverName();

    /**
     * The console warning for a {@code server-context} that differs from LuckPerms' server name, or empty when they
     * match (case-insensitively, as LuckPerms compares context values), when the context is blank (Settings already
     * warns about that) or when LuckPerms gave no name. Grants go to {@code server=<serverContext>}, but LuckPerms
     * here checks {@code server=<its name>}, so a granted entry would never show as owned on this server.
     */
    static Optional<String> contextMismatch(String serverContext, String luckPermsServer) {
        if (serverContext == null || serverContext.isBlank() || luckPermsServer == null
                || luckPermsServer.isBlank() || serverContext.trim().equalsIgnoreCase(luckPermsServer.trim())) {
            return Optional.empty();
        }
        return Optional.of("server-context '" + serverContext.trim() + "' differs from LuckPerms' server name '"
                + luckPermsServer.trim() + "': permission grants will not show as owned here.");
    }

    /** Logs {@link #contextMismatch} as one WARNING when LuckPerms is hooked; a failing name lookup is logged too. */
    static void warnIfContextDiffers(Optional<LuckPermsGateway> gateway, String serverContext, Logger logger) {
        if (gateway.isEmpty()) {
            return;
        }
        String name;
        try {
            name = gateway.get().serverName();
        } catch (LinkageError | RuntimeException e) {
            logger.log(Level.WARNING, "Could not read LuckPerms' server name to compare with server-context.", e);
            return;
        }
        contextMismatch(serverContext, name).ifPresent(logger::warning);
    }

    /**
     * The LuckPerms gateway, or empty (with one log line) when LuckPerms is absent or can't be hooked. Empty means
     * permission entries are unavailable.
     */
    static Optional<LuckPermsGateway> connect(Server server, Logger logger) {
        if (!server.getPluginManager().isPluginEnabled(PLUGIN_NAME)) {
            logger.info("LuckPerms not found; permission entries are unavailable.");
            return Optional.empty();
        }
        try {
            LuckPermsGateway hook = LuckPermsHook.create(logger);
            logger.info("LuckPerms found - permission entries are enabled.");
            return Optional.of(hook);
        } catch (LinkageError | RuntimeException e) {
            logger.log(Level.WARNING, "LuckPerms is enabled but could not be hooked; permission entries are "
                    + "unavailable.", e);
            return Optional.empty();
        }
    }
}
