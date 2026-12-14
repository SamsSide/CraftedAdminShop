package net.samsside.craftedadminshop.config;

import java.util.Locale;
import java.util.Optional;

/** How a currency is held and moved. */
public enum CurrencyType {

    /** A player's CraftedEconomy balance. */
    CRAFTEDECONOMY,
    /** Items taken from the player's inventory. */
    ITEM,
    /** A balance this plugin keeps in its own database. */
    VIRTUAL;

    /** Parses the {@code type:} value of a currency, case-insensitively. */
    public static Optional<CurrencyType> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String wanted = raw.trim().toUpperCase(Locale.ROOT);
        for (CurrencyType type : values()) {
            if (type.name().equals(wanted)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
