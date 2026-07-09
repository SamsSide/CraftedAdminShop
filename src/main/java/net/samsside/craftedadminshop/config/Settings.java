package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.file.FileConfiguration;

/** The {@code settings:} block of config.yml. */
public record Settings(String currencySingular, String currencyPlural, boolean logTransactions) {

    public static Settings from(FileConfiguration config) {
        return new Settings(
                config.getString("settings.currency-name-singular", "diamond"),
                config.getString("settings.currency-name-plural", "diamonds"),
                config.getBoolean("settings.log-transactions", true));
    }

    /** The word to pair with a price, e.g. {@code 1 diamond} but {@code 500 diamonds}. */
    public String currencyFor(double price) {
        return price == 1.0D ? currencySingular : currencyPlural;
    }
}
