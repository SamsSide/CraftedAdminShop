package net.samsside.craftedadminshop.integration;

import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.geysermc.floodgate.api.FloodgateApi;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * {@link BedrockCheck} through {@code FloodgateApi#isFloodgatePlayer}. The only class that imports
 * {@code org.geysermc.*}; constructed only by {@link BedrockCheck#connect} once Floodgate is enabled.
 */
final class FloodgateBedrockCheck implements BedrockCheck {

    private final Server server;
    private final Logger logger;
    private final AtomicBoolean failing = new AtomicBoolean();

    private FloodgateBedrockCheck(Server server, Logger logger) {
        this.server = server;
        this.logger = logger;
    }

    /** Throws when Floodgate's API isn't there; {@link BedrockCheck#connect} catches it. */
    static FloodgateBedrockCheck create(Server server, Logger logger) {
        if (FloodgateApi.getInstance() == null) {
            throw new IllegalStateException("FloodgateApi.getInstance() is null");
        }
        return new FloodgateBedrockCheck(server, logger);
    }

    @Override
    public boolean isBedrock(Player player) {
        if (player == null || !server.getPluginManager().isPluginEnabled(PLUGIN_NAME)) {
            return false;
        }
        try {
            boolean bedrock = FloodgateApi.getInstance().isFloodgatePlayer(player.getUniqueId());
            failing.set(false);
            return bedrock;
        } catch (RuntimeException | LinkageError e) {
            if (failing.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "Floodgate lookup failed; treating players as Java until it answers.", e);
            }
            return false;
        }
    }
}
