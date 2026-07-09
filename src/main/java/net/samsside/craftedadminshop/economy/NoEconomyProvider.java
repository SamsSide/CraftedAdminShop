package net.samsside.craftedadminshop.economy;

import org.bukkit.OfflinePlayer;

/**
 * Used when Vault is absent or failed to hook. Every transaction against it is rejected, which surfaces
 * to the player as the {@code economy-unavailable} message rather than as an exception.
 */
public final class NoEconomyProvider implements EconomyProvider {

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        return false;
    }

    @Override
    public double balance(OfflinePlayer player) {
        return 0.0D;
    }

    @Override
    public boolean withdraw(OfflinePlayer player, double amount) {
        return false;
    }

    @Override
    public boolean deposit(OfflinePlayer player, double amount) {
        return false;
    }

    @Override
    public String providerName() {
        return "none";
    }
}
