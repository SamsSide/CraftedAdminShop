package net.samsside.craftedadminshop.placeholder;

import net.samsside.craftedadminshop.limit.Period;
import org.bukkit.entity.Player;

/**
 * Where {@link ShopPlaceholders} gets its values. Every method is called on PlaceholderAPI's request thread (often not
 * the main thread, often every tick), so implementations answer from in-memory caches only: no database, no
 * CraftedEconomy or LuckPerms round trip, no blocking. Ids passed in are already resolved against the live catalog and
 * settings. Players are online.
 */
public interface PlaceholderSource {

    /** The player's balance of {@code currencyId}, rendered for them (MiniMessage-free text is up to the caller). */
    String balanceFormatted(Player player, String currencyId);

    /** The player's balance of {@code currencyId} as a whole number (0 when unknown). */
    long balanceRaw(Player player, String currencyId);

    /** Whether the player owns the one-time entry (false for a repeatable entry). */
    boolean owned(Player player, String shop, String entry);

    /** How many times the player has bought the entry, all time. */
    long bought(Player player, String shop, String entry);

    /** Purchases of the entry the player has left in {@code period}; -1 when that period has no player limit. */
    long left(Player player, String shop, String entry, Period period);

    /** The entry's price, rendered for the player. */
    String priceFormatted(Player player, String shop, String entry);

    /** The entry's remaining global total; -1 when it has no global total limit. */
    long stock(String shop, String entry);
}
