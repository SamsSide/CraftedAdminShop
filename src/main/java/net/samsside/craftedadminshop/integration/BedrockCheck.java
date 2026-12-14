package net.samsside.craftedadminshop.integration;

import org.bukkit.Server;
import org.bukkit.entity.Player;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Whether a viewer plays on Bedrock (through Geyser and Floodgate), for wording and currency symbols. No Floodgate
 * type appears here, so this interface loads on every server; {@link FloodgateBedrockCheck} is touched only by
 * {@link #connect} once Floodgate is enabled.
 */
public interface BedrockCheck {

    /** The name in Floodgate's {@code plugin.yml}. */
    String PLUGIN_NAME = "floodgate";

    /** Everyone is treated as Java: the check when Floodgate is absent. */
    BedrockCheck JAVA_ONLY = player -> false;

    /** True when the player joined through Floodgate. Any thread; false for null. */
    boolean isBedrock(Player player);

    /**
     * Floodgate's check, or {@link #JAVA_ONLY} (with one log line) when Floodgate is absent or can't be hooked.
     */
    static BedrockCheck connect(Server server, Logger logger) {
        if (!server.getPluginManager().isPluginEnabled(PLUGIN_NAME)) {
            logger.info("Floodgate not found; every player is treated as Java.");
            return JAVA_ONLY;
        }
        try {
            BedrockCheck check = FloodgateBedrockCheck.create(server, logger);
            logger.info("Floodgate found - Bedrock players will be detected.");
            return check;
        } catch (LinkageError | RuntimeException e) {
            logger.log(Level.WARNING, "Floodgate is enabled but could not be hooked; every player is treated as "
                    + "Java.", e);
            return JAVA_ONLY;
        }
    }
}
