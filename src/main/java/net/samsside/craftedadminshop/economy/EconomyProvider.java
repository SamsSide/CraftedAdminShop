package net.samsside.craftedadminshop.economy;

import org.bukkit.OfflinePlayer;

/**
 * The plugin's whole view of the economy. Deliberately free of any Vault type so that classes holding
 * an {@code EconomyProvider} can load on a server with no Vault installed.
 */
public interface EconomyProvider {

    /** Re-checked before every transaction: a provider may disappear mid-session. */
    boolean isAvailable();

    boolean has(OfflinePlayer player, double amount);

    double balance(OfflinePlayer player);

    /** @return true only if the money genuinely left the account */
    boolean withdraw(OfflinePlayer player, double amount);

    /** @return true only if the money genuinely reached the account */
    boolean deposit(OfflinePlayer player, double amount);

    /** Name of the backing economy plugin, for console logging. */
    String providerName();
}
