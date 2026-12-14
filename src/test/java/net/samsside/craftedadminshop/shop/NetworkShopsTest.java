package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Loads a real folder of shop files with the loader and prints what it found. Skipped unless run with
 * {@code -Dnetwork.shops=<folder>}; currencies diamonds (CraftedEconomy), shards and tokens (items).
 */
class NetworkShopsTest {

    @Test
    void loadsTheFolderNamedByTheSystemProperty() {
        String folder = System.getProperty("network.shops");
        assumeTrue(folder != null && !folder.isBlank(), "set -Dnetwork.shops=<folder> to run this check");

        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        currencies.put("diamonds", new CurrencyDef("diamonds", CurrencyType.CRAFTEDECONOMY, "", "shop", "diamonds",
                "diamond", "<aqua><amount></aqua>", "", "♦"));
        currencies.put("shards", new CurrencyDef("shards", CurrencyType.ITEM, "material:AMETHYST_SHARD", "", "shards",
                "shard", "<light_purple><amount></light_purple>", "", "✦"));
        currencies.put("tokens", new CurrencyDef("tokens", CurrencyType.ITEM, "material:GOLD_NUGGET", "", "tokens",
                "token", "<gold><amount></gold>", "", "✪"));
        Settings settings = new Settings("redsmp", ZoneId.of("UTC"), 300, 10, 0, false,
                new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), true, true, 30, currencies);

        LoadReport report = ShopLoader.loadAll(new File(folder), settings);

        System.out.println("NETWORK-SHOPS infos:");
        report.infos().forEach(line -> System.out.println("NETWORK-SHOPS   " + line));
        System.out.println("NETWORK-SHOPS warnings (" + report.warnings().size() + "):");
        report.warnings().forEach(line -> System.out.println("NETWORK-SHOPS   " + line));
        System.out.println("NETWORK-SHOPS errors (" + report.errors().size() + "):");
        report.errors().forEach(line -> System.out.println("NETWORK-SHOPS   " + line));
        assertTrue(report.errors().isEmpty() && report.warnings().isEmpty(), "the folder must load clean");
    }
}
