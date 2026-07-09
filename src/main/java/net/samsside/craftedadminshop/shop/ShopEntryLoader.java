package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.logging.Logger;

/**
 * Parses and validates the {@code shop-entries} section.
 *
 * <p>An entry that fails validation is skipped with a warning and never enters the registry; the
 * remaining entries load and the plugin enables. An entry whose ItemsAdder item has not resolved yet
 * still enters the registry: ItemsAdder loads its data asynchronously, so an unresolved custom item at
 * enable time means "not yet", not "never". Availability is therefore re-checked live at transaction
 * time rather than frozen here.
 */
public final class ShopEntryLoader {

    private static final String SECTION = "shop-entries";
    private static final Pattern NAMESPACED_ID = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");

    /**
     * @param loaded             entries that reached the registry
     * @param skipped            entries rejected by validation
     * @param awaitingItemsAdder custom entries waiting for ItemsAdder to finish loading its data
     * @param inactive           custom entries that cannot work because ItemsAdder is not installed
     */
    public record LoadResult(ShopRegistry registry, int loaded, int skipped, int awaitingItemsAdder, int inactive) {
    }

    private ShopEntryLoader() {
    }

    public static LoadResult load(FileConfiguration config, ItemsAdderSupport itemsAdder, Logger logger) {
        ConfigurationSection root = config.getConfigurationSection(SECTION);
        if (root == null) {
            logger.warning("config.yml has no '" + SECTION + "' section. No shop entries are active.");
            return new LoadResult(ShopRegistry.empty(), 0, 0, 0, 0);
        }

        Map<String, ShopEntry> entries = new LinkedHashMap<>();
        int skipped = 0;
        int awaiting = 0;
        int inactive = 0;

        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            if (section == null) {
                logger.warning(reject(key, "it is not a configuration block"));
                skipped++;
                continue;
            }
            String id = key.toLowerCase(Locale.ROOT);
            if (entries.containsKey(id)) {
                logger.warning(reject(key, "another entry already uses that ID (IDs are case-insensitive)"));
                skipped++;
                continue;
            }
            ShopEntry entry = parse(id, key, section, logger);
            if (entry == null) {
                skipped++;
                continue;
            }
            entries.put(id, entry);

            if (entry.item() instanceof ItemSpec.Custom custom) {
                if (!itemsAdder.isPresent()) {
                    logger.warning("Shop entry '" + key + "' uses the ItemsAdder item '" + custom.namespacedId()
                            + "' but ItemsAdder is not installed. The entry is inactive and any use of it will be "
                            + "rejected with 'item-unavailable'.");
                    inactive++;
                } else if (!itemsAdder.isItemLoaded(custom.namespacedId())) {
                    logger.info("Shop entry '" + key + "' references '" + custom.namespacedId()
                            + "', which ItemsAdder has not registered yet. Deferring until ItemsAdder loads its data.");
                    awaiting++;
                }
            }
        }

        logger.info("Loaded " + entries.size() + " shop " + plural(entries.size(), "entry", "entries")
                + " (" + skipped + " skipped, " + awaiting + " awaiting ItemsAdder, " + inactive + " inactive).");
        return new LoadResult(ShopRegistry.of(entries), entries.size(), skipped, awaiting, inactive);
    }

    /**
     * Re-checks every ItemsAdder-backed entry after {@code ItemsAdderLoadDataEvent}. Purely informational:
     * item resolution is always performed live, so nothing needs rebuilding.
     */
    public static void revalidateCustomEntries(ShopRegistry registry, ItemsAdderSupport itemsAdder, Logger logger) {
        int resolved = 0;
        int missing = 0;
        for (ShopEntry entry : registry.all()) {
            if (!(entry.item() instanceof ItemSpec.Custom custom)) {
                continue;
            }
            if (itemsAdder.isItemLoaded(custom.namespacedId())) {
                resolved++;
            } else {
                missing++;
                logger.warning("Shop entry '" + entry.id() + "' references '" + custom.namespacedId()
                        + "', which is still not in the ItemsAdder registry. Uses of it will be rejected with "
                        + "'item-unavailable'.");
            }
        }
        if (resolved > 0 || missing > 0) {
            logger.info("ItemsAdder data loaded: " + resolved + " custom shop " + plural(resolved, "entry", "entries")
                    + " resolved, " + missing + " unresolved.");
        }
    }

    /** @return the parsed entry, or null if it failed validation (already logged) */
    private static ShopEntry parse(String id, String key, ConfigurationSection section, Logger logger) {
        Integer amount = parseAmount(key, section, logger);
        if (amount == null) {
            return null;
        }

        ParsedPrice buy = parsePrice(key, section, "buy-price", logger);
        ParsedPrice sell = parsePrice(key, section, "sell-price", logger);
        if (!buy.valid() || !sell.valid()) {
            return null;
        }
        if (buy.value() == null && sell.value() == null) {
            logger.warning(reject(key, "it defines neither 'buy-price' nor 'sell-price'"));
            return null;
        }

        ItemSpec item = parseItem(key, section, logger);
        if (item == null) {
            return null;
        }

        String displayName = section.getString("display-name");
        return new ShopEntry(id, item, amount, buy.value(), sell.value(), displayName);
    }

    private static Integer parseAmount(String key, ConfigurationSection section, Logger logger) {
        if (!section.contains("amount")) {
            logger.warning(reject(key, "'amount' is missing"));
            return null;
        }
        if (!section.isInt("amount")) {
            logger.warning(reject(key, "'amount' must be a whole number"));
            return null;
        }
        int amount = section.getInt("amount");
        if (amount < 1) {
            logger.warning(reject(key, "'amount' must be at least 1 but is " + amount));
            return null;
        }
        return amount;
    }

    /** @param value null means the key was absent, which disables that side of the trade */
    private record ParsedPrice(boolean valid, Double value) {

        static ParsedPrice absent() {
            return new ParsedPrice(true, null);
        }

        static ParsedPrice invalid() {
            return new ParsedPrice(false, null);
        }

        static ParsedPrice of(double value) {
            return new ParsedPrice(true, value);
        }
    }

    private static ParsedPrice parsePrice(String key, ConfigurationSection section, String path, Logger logger) {
        Object raw = section.get(path);
        if (raw == null) {
            return ParsedPrice.absent();
        }
        if (!(raw instanceof Number number)) {
            logger.warning(reject(key, "'" + path + "' must be a number but is '" + raw + "'"));
            return ParsedPrice.invalid();
        }
        double value = number.doubleValue();
        if (!Double.isFinite(value) || value < 0.0D) {
            logger.warning(reject(key, "'" + path + "' must be zero or greater but is " + value));
            return ParsedPrice.invalid();
        }
        return ParsedPrice.of(value);
    }

    private static ItemSpec parseItem(String key, ConfigurationSection section, Logger logger) {
        String raw = section.getString("item");
        if (raw == null || raw.isBlank()) {
            logger.warning(reject(key, "'item' is missing"));
            return null;
        }
        String trimmed = raw.trim();

        if (trimmed.indexOf(':') >= 0) {
            String namespacedId = trimmed.toLowerCase(Locale.ROOT);
            if (!NAMESPACED_ID.matcher(namespacedId).matches()) {
                logger.warning(reject(key, "'item' looks like an ItemsAdder ID but '" + trimmed
                        + "' is not a valid namespace:id"));
                return null;
            }
            return new ItemSpec.Custom(namespacedId);
        }

        Material material = Material.matchMaterial(trimmed);
        if (material == null || material.isLegacy()) {
            logger.warning(reject(key, "'" + trimmed + "' is not a known material"));
            return null;
        }
        if (material.isAir() || !material.isItem()) {
            logger.warning(reject(key, "'" + trimmed + "' cannot exist as an item"));
            return null;
        }
        return new ItemSpec.Vanilla(material, trimmed);
    }

    private static String reject(String key, String reason) {
        return "Skipping shop entry '" + key + "': " + reason + ".";
    }

    private static String plural(int count, String singular, String plural) {
        return count == 1 ? singular : plural;
    }
}
