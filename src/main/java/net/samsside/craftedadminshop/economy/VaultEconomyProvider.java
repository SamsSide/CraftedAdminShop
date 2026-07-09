package net.samsside.craftedadminshop.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The only class in the plugin that touches {@code net.milkbowl.vault}. It is instantiated exclusively
 * from behind a {@code isPluginEnabled("Vault")} guard, so its classes are never resolved on a server
 * without Vault.
 *
 * <p>Vault itself talks to whichever economy plugin is registered as a service; this plugin never names
 * a concrete economy implementation.
 */
public final class VaultEconomyProvider implements EconomyProvider {

    private final Logger logger;
    private Economy economy;

    private VaultEconomyProvider(Logger logger) {
        this.logger = logger;
        refresh();
    }

    /** Only call once {@code Bukkit.getPluginManager().isPluginEnabled("Vault")} is known to be true. */
    public static EconomyProvider create(Logger logger) {
        return new VaultEconomyProvider(logger);
    }

    private void refresh() {
        RegisteredServiceProvider<Economy> registration =
                Bukkit.getServicesManager().getRegistration(Economy.class);
        economy = registration == null ? null : registration.getProvider();
    }

    @Override
    public boolean isAvailable() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            economy = null;
            return false;
        }
        if (economy == null) {
            refresh();
        }
        return economy != null && economy.isEnabled();
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        if (!isAvailable()) {
            return false;
        }
        try {
            return economy.has(player, amount);
        } catch (RuntimeException exception) {
            logger.log(Level.SEVERE, "Economy provider threw while checking the balance of "
                    + player.getName(), exception);
            return false;
        }
    }

    @Override
    public double balance(OfflinePlayer player) {
        if (!isAvailable()) {
            return 0.0D;
        }
        try {
            return economy.getBalance(player);
        } catch (RuntimeException exception) {
            logger.log(Level.SEVERE, "Economy provider threw while reading the balance of "
                    + player.getName(), exception);
            return 0.0D;
        }
    }

    @Override
    public boolean withdraw(OfflinePlayer player, double amount) {
        return transact(player, amount, true);
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        return transact(player, amount, false);
    }

    private boolean transact(OfflinePlayer player, double amount, boolean withdrawal) {
        if (!isAvailable()) {
            return false;
        }
        String verb = withdrawal ? "withdraw" : "deposit";
        try {
            EconomyResponse response = withdrawal
                    ? economy.withdrawPlayer(player, amount)
                    : economy.depositPlayer(player, amount);

            if (response == null) {
                logger.severe("Economy provider returned no response when trying to " + verb + " "
                        + amount + " for " + player.getName());
                return false;
            }
            if (!response.transactionSuccess()) {
                logger.warning("Economy provider refused to " + verb + " " + amount + " for "
                        + player.getName() + ": " + response.errorMessage);
                return false;
            }
            return true;
        } catch (RuntimeException exception) {
            logger.log(Level.SEVERE, "Economy provider threw while trying to " + verb + " " + amount
                    + " for " + player.getName(), exception);
            return false;
        }
    }

    @Override
    public String providerName() {
        return economy == null ? "none" : economy.getName();
    }
}
