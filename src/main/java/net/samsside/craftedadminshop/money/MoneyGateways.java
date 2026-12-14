package net.samsside.craftedadminshop.money;

import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loader-safe entry point for {@link MoneyGateway}s. No economy type appears here, so this class loads on every
 * server; {@link CraftedEconomyGateway} (which imports CraftedEconomy) is touched only once CraftedEconomy is enabled.
 */
public final class MoneyGateways {

    /** The name in CraftedEconomy's {@code plugin.yml}. */
    public static final String CRAFTED_ECONOMY = "CraftedEconomy";

    private MoneyGateways() {
    }

    /**
     * The CraftedEconomy gateway, or empty (with one log line saying why) when CraftedEconomy is absent, disabled or
     * its API can't be reached. Empty means {@code craftedeconomy} currencies are unavailable.
     */
    public static Optional<MoneyGateway> craftedEconomy(Plugin plugin, Server server, Logger logger) {
        if (!server.getPluginManager().isPluginEnabled(CRAFTED_ECONOMY)) {
            logger.info("CraftedEconomy not found; craftedeconomy currencies are unavailable.");
            return Optional.empty();
        }
        try {
            Optional<MoneyGateway> gateway = CraftedEconomyGateway.connect(plugin, server);
            if (gateway.isPresent()) {
                logger.info("CraftedEconomy found - craftedeconomy currencies are enabled.");
            } else {
                logger.warning("CraftedEconomy is enabled but its API did not answer; craftedeconomy currencies "
                        + "are unavailable.");
            }
            return gateway;
        } catch (LinkageError | RuntimeException e) {
            logger.log(Level.WARNING, "CraftedEconomy is enabled but could not be hooked (needs 1.3.0 or newer); "
                    + "craftedeconomy currencies are unavailable.", e);
            return Optional.empty();
        }
    }
}
