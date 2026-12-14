package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Shared test setup: generic currencies and shop files written into a temp folder. */
final class ShopFixtures {

    private ShopFixtures() {
    }

    static CurrencyDef currency(String id, CurrencyType type) {
        String item = type == CurrencyType.ITEM ? "material:EMERALD" : "";
        String account = type == CurrencyType.CRAFTEDECONOMY ? "shop" : "";
        return new CurrencyDef(id, type, item, account, id, id, "<aqua><amount></aqua>", "", "♦");
    }

    /** gems (craftedeconomy), coins (item), points (virtual), money (craftedeconomy). */
    static Settings settings() {
        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        for (CurrencyDef def : new CurrencyDef[]{currency("gems", CurrencyType.CRAFTEDECONOMY),
                currency("coins", CurrencyType.ITEM), currency("points", CurrencyType.VIRTUAL),
                currency("money", CurrencyType.CRAFTEDECONOMY)}) {
            currencies.put(def.id(), def);
        }
        return new Settings("test", ZoneId.of("UTC"), 300, 10, 0, false,
                new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), true, true, 30,
                currencies);
    }

    static File write(File dir, String fileName, String yaml) throws IOException {
        File file = new File(dir, fileName);
        Files.writeString(file.toPath(), yaml, StandardCharsets.UTF_8);
        return file;
    }

    /** A minimal valid shop with the given extra entry YAML (indented under {@code entries:}). */
    static String shop(String entries) {
        return "currency: gems\nentries:\n" + entries;
    }

    /** A valid entry body (4-space indent) for tweaking one line at a time. */
    static String entry(String id, String extra) {
        return "  " + id + ":\n    icon: \"material:STONE\"\n    price: 10\n" + extra
                + "    grants:\n      - type: item\n        item: \"material:STONE\"\n        amount: 1\n";
    }
}
