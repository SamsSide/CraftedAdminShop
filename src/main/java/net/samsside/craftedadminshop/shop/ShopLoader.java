package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Parses and validates {@code shops/<id>.yml} files into immutable {@link Shop}s.
 *
 * <p>Pure file parsing: safe to call off the main thread, touches no Bukkit registry and never logs.
 * Everything it has to say comes back in the {@link LoadReport}. Rules are spec §4.4 and §4.5: a bad
 * file (YAML error, bad id, bad shop-level value, unknown or disabled default currency) is skipped as a
 * whole; a bad entry is skipped on its own with a warning naming shop and entry.
 *
 * <p>Items are only checked for syntax here ({@code itemsadder:<ns>:<id>}, {@code material:<NAME>},
 * base64 for {@code item-data}); turning them into stacks is the menu and purchase code's job.
 */
public final class ShopLoader {

    static final long MAX_PRICE = 1_000_000_000L;
    static final int MAX_ITEM_AMOUNT = 2304;
    static final int MAX_SPACE = 36;
    static final int MAX_ICON_AMOUNT = 64;
    static final int MAX_ORDER = 1_000_000;
    /** Longest name, title, lore line, description line or id-like text. */
    static final int MAX_TEXT = 512;
    static final int MAX_LINES = 40;
    static final int MAX_COMMAND = 1000;
    /** Largest decoded {@code item-data} / {@code icon-data}. */
    static final int MAX_ITEM_BYTES = 262_144;

    private static final Pattern SHOP_ID = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern ENTRY_ID = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final Pattern NODE = Pattern.compile("[a-z0-9._-]{1,128}");
    private static final Pattern REWARD_ID = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern ITEM_REF =
            Pattern.compile("itemsadder:[a-z0-9_.-]+:[a-z0-9_.-]+|material:[A-Z0-9_]+");
    private static final Set<String> SHOP_KEYS = Set.of("config-version", "title", "icon", "description", "currency",
            "open-permission", "confirm-at", "enabled", "layout", "categories", "entries");
    private static final Set<String> CATEGORY_KEYS = Set.of("name", "icon", "order");
    private static final Set<String> ENTRY_KEYS = Set.of("category", "order", "enabled", "icon", "icon-data",
            "icon-amount", "name", "lore", "price", "currency", "confirm", "buy-permission", "hide-when-locked",
            "preview-command", "limits", "one-time", "owned-permission", "grants");
    private static final Set<String> ITEM_GRANT_KEYS = Set.of("type", "item", "item-data", "amount");
    private static final Set<String> PERMISSION_GRANT_KEYS = Set.of("type", "node", "context");
    private static final Set<String> CRATE_GRANT_KEYS = Set.of("type", "reward-id");
    private static final Set<String> COMMAND_GRANT_KEYS = Set.of("type", "command", "space");
    private static final Set<String> CURRENCY_GRANT_KEYS = Set.of("type", "currency", "amount");
    private static final String SUFFIX = ".yml";
    private static final int SUPPORTED_VERSION = 1;

    private ShopLoader() {
    }

    /** True when {@code ref} is {@code itemsadder:<ns>:<id>} or {@code material:<UPPER_NAME>}. */
    public static boolean isItemRef(String ref) {
        return ITEM_REF.matcher(ref).matches();
    }

    /**
     * Loads every {@code *.yml} directly inside {@code shopsDir}, in file-name order.
     *
     * @param shopsDir the {@code shops/} folder
     * @param settings supplies the enabled currencies
     */
    public static LoadReport loadAll(File shopsDir, Settings settings) {
        List<String> warnings = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<String> infos = new ArrayList<>();
        Map<String, Shop> shops = new LinkedHashMap<>();
        Set<String> failed = new LinkedHashSet<>();

        File[] all = shopsDir.listFiles(File::isFile);
        if (all == null) {
            errors.add("Shops folder " + shopsDir.getPath() + " could not be read; no shop was changed.");
            return new LoadReport(shops, failed, warnings, errors, infos, false);
        }
        Arrays.sort(all, Comparator.comparing(File::getName));
        List<File> files = new ArrayList<>();
        List<String> ignored = new ArrayList<>();
        for (File file : all) {
            String lower = file.getName().toLowerCase(Locale.ROOT);
            if (file.getName().endsWith(SUFFIX)) {
                files.add(file);
            } else if (lower.endsWith(SUFFIX) || lower.endsWith(".yaml")) {
                ignored.add(file.getName());
            }
        }
        if (!ignored.isEmpty()) {
            warnings.add("Not loaded: " + String.join(", ", ignored) + " (shop files must be named <id>.yml, "
                    + "all lower case).");
        }

        for (File file : files) {
            String fileName = file.getName();
            String id = fileName.substring(0, fileName.length() - SUFFIX.length());
            if (!SHOP_ID.matcher(id).matches()) {
                errors.add("Shop file " + fileName + " skipped: the id '" + id
                        + "' must be 1-32 characters of a-z, 0-9, _ or -.");
                continue;
            }
            try {
                YamlConfiguration yaml = read(file);
                Shop shop = parseShop(id, yaml, settings, warnings);
                shops.put(id, shop);
                infos.add("Shop " + id + ": " + shop.entries().size() + " entries, currency " + shop.currencyId());
            } catch (Invalid bad) {
                errors.add("Shop file " + fileName + " skipped: " + bad.getMessage());
                failed.add(id);
            } catch (RuntimeException e) {
                errors.add("Shop file " + fileName + " skipped: internal error: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                failed.add(id);
            }
        }
        return new LoadReport(shops, failed, warnings, errors, infos, true);
    }

    // ---------------------------------------------------------------- shop

    private static YamlConfiguration read(File file) throws Invalid {
        String text;
        try {
            text = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new Invalid("the file could not be read (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(text);
        } catch (InvalidConfigurationException | RuntimeException e) {
            throw new Invalid("YAML error: " + firstLine(e.getMessage()));
        }
        return yaml;
    }

    private static Shop parseShop(String id, YamlConfiguration yaml, Settings settings, List<String> warnings)
            throws Invalid {
        unknownKey(yaml.getKeys(false), SHOP_KEYS, "");
        long version = whole(yaml.get("config-version"), "config-version", SUPPORTED_VERSION, 1, Long.MAX_VALUE);
        if (version > SUPPORTED_VERSION) {
            warnings.add("Shop " + id + ": config-version " + version + " is newer than this plugin understands ("
                    + SUPPORTED_VERSION + "); loading it anyway.");
        }

        String title = text(yaml, "title", id, MAX_TEXT);
        List<String> description = lines(yaml, "description");

        String iconRef = text(yaml, "icon", Shop.DEFAULT_ICON, MAX_TEXT).trim();
        if (!isItemRef(iconRef)) {
            warnings.add("Shop " + id + ": icon '" + iconRef + "' is not itemsadder:<ns:id> or material:<NAME>; using "
                    + Shop.DEFAULT_ICON + ".");
            iconRef = Shop.DEFAULT_ICON;
        }

        String currency = text(yaml, "currency", "", 64).trim();
        if (currency.isEmpty()) {
            throw new Invalid("no default currency: set 'currency:' to one of " + settings.currencies().keySet() + ".");
        }
        if (settings.currency(currency).isEmpty()) {
            throw new Invalid("default currency '" + currency + "' is unknown or disabled in config.yml.");
        }

        String openPermission = text(yaml, "open-permission", "", MAX_TEXT).trim();
        if (!openPermission.isEmpty() && !NODE.matcher(openPermission).matches()) {
            throw new Invalid("open-permission '" + openPermission + "' is not a permission node ([a-z0-9._-], 1-128).");
        }
        long confirmAt = whole(yaml.get("confirm-at"), "confirm-at", 0, 0, MAX_PRICE);
        boolean enabled = bool(yaml, "enabled", true);
        // optional and only cosmetic: anything but list/centred warns and uses list, never skips the shop
        Object layoutRaw = yaml.get("layout", "list");
        String layout = layoutRaw instanceof String str ? str.trim().toLowerCase(Locale.ROOT) : "";
        boolean centred = layout.equals("centred") || layout.equals("centered");
        if (!centred && !layout.equals("list")) {
            String shown = layoutRaw instanceof String str && str.length() <= 32 ? str.trim() : "(not a word)";
            warnings.add("Shop " + id + ": layout '" + shown + "' must be list or centred; using list.");
        }

        List<Category> categories = parseCategories(id, yaml, warnings);
        Set<String> categoryIds = new LinkedHashSet<>();
        categories.forEach(category -> categoryIds.add(category.id()));

        List<Entry> entries = new ArrayList<>();
        Object entriesRaw = yaml.get("entries");
        if (entriesRaw != null && !(entriesRaw instanceof ConfigurationSection)) {
            throw new Invalid("'entries' must be a section of entry ids.");
        }
        if (entriesRaw instanceof ConfigurationSection section) {
            for (String entryId : section.getKeys(false)) {
                ConfigurationSection entrySection = section.getConfigurationSection(entryId);
                try {
                    if (!ENTRY_ID.matcher(entryId).matches()) {
                        throw new Invalid("the id must be 1-64 characters of a-z, 0-9, _ or -.");
                    }
                    if (entrySection == null) {
                        throw new Invalid("it is not a section.");
                    }
                    entries.add(parseEntry(id, entryId, entrySection, currency, categoryIds, settings));
                } catch (Invalid bad) {
                    warnings.add("Shop " + id + ": entry " + entryId + " skipped: " + bad.getMessage());
                }
            }
        }
        if (entries.isEmpty()) {
            warnings.add("Shop " + id + ": has no usable entries.");
        }
        entries.sort(Comparator.comparingInt(Entry::order)); // stable: ties keep file order

        return new Shop(id, title, iconRef, description, currency, openPermission, confirmAt, enabled, categories,
                entries, centred);
    }

    private static List<Category> parseCategories(String shopId, YamlConfiguration yaml, List<String> warnings)
            throws Invalid {
        Object raw = yaml.get("categories");
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof ConfigurationSection section)) {
            throw new Invalid("'categories' must be a section of category ids.");
        }
        List<Category> categories = new ArrayList<>();
        for (String id : section.getKeys(false)) {
            ConfigurationSection def = section.getConfigurationSection(id);
            if (def != null) {
                unknownKey(def.getKeys(false), CATEGORY_KEYS, "category " + id + ": ");
            }
            try {
                if (!ENTRY_ID.matcher(id).matches()) {
                    throw new Invalid("the id must be 1-64 characters of a-z, 0-9, _ or -.");
                }
                if (def == null) {
                    throw new Invalid("it is not a section.");
                }
                String icon = text(def, "icon", Shop.DEFAULT_ICON, MAX_TEXT).trim();
                if (!isItemRef(icon)) {
                    warnings.add("Shop " + shopId + ": category " + id + " icon '" + icon + "' is not "
                            + "itemsadder:<ns:id> or material:<NAME>; using " + Shop.DEFAULT_ICON + ".");
                    icon = Shop.DEFAULT_ICON;
                }
                categories.add(new Category(id, text(def, "name", id, MAX_TEXT), icon,
                        (int) whole(def.get("order"), "order", 0, -MAX_ORDER, MAX_ORDER)));
            } catch (Invalid bad) {
                warnings.add("Shop " + shopId + ": category " + id + " skipped: " + bad.getMessage());
            }
        }
        categories.sort(Comparator.comparingInt(Category::order));
        return categories;
    }

    // --------------------------------------------------------------- entry

    private static Entry parseEntry(String shopId, String id, ConfigurationSection e, String shopCurrency,
                                    Set<String> categoryIds, Settings settings) throws Invalid {
        unknownKey(e.getKeys(false), ENTRY_KEYS, "");
        String category = text(e, "category", "", MAX_TEXT).trim();
        if (category.isEmpty()) {
            if (!categoryIds.isEmpty()) {
                throw new Invalid("it has no category, and this shop has categories.");
            }
        } else if (!categoryIds.contains(category)) {
            throw new Invalid("unknown category '" + category + "'.");
        }

        int order = (int) whole(e.get("order"), "order", 0, -MAX_ORDER, MAX_ORDER);
        boolean enabled = bool(e, "enabled", true);
        String name = text(e, "name", id, MAX_TEXT);
        List<String> lore = lines(e, "lore");

        if (!e.isSet("price")) {
            throw new Invalid("price is missing.");
        }
        long price = whole(e.get("price"), "price", 0, 1, MAX_PRICE);

        String currency = text(e, "currency", shopCurrency, 64).trim();
        if (currency.isEmpty()) {
            currency = shopCurrency;
        }
        if (settings.currency(currency).isEmpty()) {
            throw new Invalid("unknown or disabled currency '" + currency + "'.");
        }

        String confirmRaw = text(e, "confirm", "auto", 16);
        ConfirmMode confirm = ConfirmMode.parse(confirmRaw)
                .orElseThrow(() -> new Invalid("confirm '" + confirmRaw + "' must be auto, always or never."));

        String buyPermission = text(e, "buy-permission", "", MAX_TEXT).trim();
        if (!buyPermission.isEmpty() && !NODE.matcher(buyPermission).matches()) {
            throw new Invalid("buy-permission '" + buyPermission + "' is not a permission node ([a-z0-9._-], 1-128).");
        }
        boolean hideWhenLocked = bool(e, "hide-when-locked", false);

        String preview = text(e, "preview-command", "", MAX_COMMAND).trim();
        if (hasControlChars(preview)) {
            throw new Invalid("preview-command contains a line break or control character.");
        }

        Limits limits = parseLimits(e);

        boolean oneTime = bool(e, "one-time", false);
        String owned = text(e, "owned-permission", "", MAX_TEXT).trim();
        if (oneTime && owned.isEmpty()) {
            throw new Invalid("one-time: true needs an owned-permission node.");
        }
        if (!oneTime && !owned.isEmpty()) {
            throw new Invalid("owned-permission is only used with one-time: true.");
        }
        if (!owned.isEmpty() && !NODE.matcher(owned).matches()) {
            throw new Invalid("owned-permission '" + owned + "' is not a permission node ([a-z0-9._-], 1-128).");
        }

        List<Grant> grants = parseGrants(e, settings);

        long iconAmount = whole(e.get("icon-amount"), "icon-amount", 1, 1, MAX_ICON_AMOUNT);
        String iconRef = text(e, "icon", "", MAX_TEXT).trim();
        byte[] iconData = new byte[0];
        String iconDataRaw = text(e, "icon-data", "", MAX_ITEM_BYTES * 2).trim();
        if (!iconDataRaw.isEmpty()) {
            iconData = decode(iconDataRaw, "icon-data");
            if (!iconRef.isEmpty()) {
                throw new Invalid("give either icon or icon-data, not both.");
            }
        } else if (iconRef.isEmpty()) {
            // No icon written: show the first item the entry hands over.
            for (Grant grant : grants) {
                if (grant instanceof Grant.ItemGrant item) {
                    iconRef = item.itemRef();
                    iconData = item.itemData();
                    break;
                }
            }
            if (iconRef.isEmpty() && iconData.length == 0) {
                throw new Invalid("it has no icon and no item grant to borrow one from.");
            }
        } else if (!isItemRef(iconRef)) {
            throw new Invalid("icon '" + iconRef + "' is not itemsadder:<ns:id> or material:<NAME>.");
        }

        return new Entry(shopId, id, category, order, enabled, iconRef, iconData, (int) iconAmount, name, lore, price,
                currency, confirm, buyPermission, hideWhenLocked, preview, limits, grants, owned);
    }

    private static Limits parseLimits(ConfigurationSection e) throws Invalid {
        Object raw = e.get("limits");
        if (raw == null) {
            return Limits.NONE;
        }
        if (!(raw instanceof ConfigurationSection section)) {
            throw new Invalid("limits must be a section with 'player' and/or 'global'.");
        }
        for (String key : section.getKeys(false)) {
            if (!key.equals("player") && !key.equals("global")) {
                throw new Invalid("unknown limits key '" + key + "' (use player or global).");
            }
        }
        return new Limits(periodLimits(section, "player"), periodLimits(section, "global"));
    }

    private static PeriodLimits periodLimits(ConfigurationSection limits, String scope) throws Invalid {
        Object raw = limits.get(scope);
        if (raw == null) {
            return PeriodLimits.NONE;
        }
        if (!(raw instanceof ConfigurationSection section)) {
            throw new Invalid("limits." + scope + " must be a section with total, day, week and month.");
        }
        for (String key : section.getKeys(false)) {
            if (!Set.of("total", "day", "week", "month").contains(key)) {
                throw new Invalid("unknown limits." + scope + " key '" + key + "' (use total, day, week or month).");
            }
        }
        String base = "limits." + scope + ".";
        return new PeriodLimits(
                whole(section.get("total"), base + "total", 0, 0, Long.MAX_VALUE),
                whole(section.get("day"), base + "day", 0, 0, Long.MAX_VALUE),
                whole(section.get("week"), base + "week", 0, 0, Long.MAX_VALUE),
                whole(section.get("month"), base + "month", 0, 0, Long.MAX_VALUE));
    }

    // -------------------------------------------------------------- grants

    private static List<Grant> parseGrants(ConfigurationSection e, Settings settings) throws Invalid {
        Object raw = e.get("grants");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            throw new Invalid("it has no grants.");
        }
        List<Grant> grants = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Object item = list.get(i);
            String label = "grant " + (i + 1);
            if (!(item instanceof Map<?, ?> map)) {
                throw new Invalid(label + " is not a map with a 'type'.");
            }
            try {
                grants.add(parseGrant(map, settings));
            } catch (Invalid bad) {
                throw new Invalid(label + ": " + bad.getMessage());
            }
        }
        return grants;
    }

    private static Grant parseGrant(Map<?, ?> map, Settings settings) throws Invalid {
        String type = mapText(map, "type", "", 64).trim().toLowerCase(Locale.ROOT);
        switch (type) {
            case "item": {
                unknownKey(keysOf(map), ITEM_GRANT_KEYS, "");
                String ref = mapText(map, "item", "", MAX_TEXT).trim();
                String data = mapText(map, "item-data", "", MAX_ITEM_BYTES * 2).trim();
                long amount = whole(map.get("amount"), "amount", 1, 1, MAX_ITEM_AMOUNT);
                if (!ref.isEmpty() && !data.isEmpty()) {
                    throw new Invalid("give either item or item-data, not both.");
                }
                if (!data.isEmpty()) {
                    return new Grant.ItemGrant("", decode(data, "item-data"), (int) amount);
                }
                if (ref.isEmpty()) {
                    throw new Invalid("an item grant needs 'item' or 'item-data'.");
                }
                if (!isItemRef(ref)) {
                    throw new Invalid("item '" + ref + "' is not itemsadder:<ns:id> or material:<NAME>.");
                }
                return new Grant.ItemGrant(ref, new byte[0], (int) amount);
            }
            case "permission": {
                unknownKey(keysOf(map), PERMISSION_GRANT_KEYS, "");
                String node = mapText(map, "node", "", MAX_TEXT).trim();
                if (!NODE.matcher(node).matches()) {
                    throw new Invalid("node '" + node + "' is not a permission node ([a-z0-9._-], 1-128).");
                }
                String context = mapText(map, "context", "server", 16).trim().toLowerCase(Locale.ROOT);
                if (!context.equals("server") && !context.equals("global")) {
                    throw new Invalid("context '" + context + "' must be server or global.");
                }
                return new Grant.PermissionGrant(node, context.equals("global"));
            }
            case "crate-ownership": {
                unknownKey(keysOf(map), CRATE_GRANT_KEYS, "");
                String reward = mapText(map, "reward-id", "", MAX_TEXT).trim();
                if (!REWARD_ID.matcher(reward).matches()) {
                    throw new Invalid("reward-id '" + reward + "' must be 1-64 characters of A-Z, a-z, 0-9, _, . or -.");
                }
                return new Grant.CrateOwnershipGrant(reward);
            }
            case "command": {
                unknownKey(keysOf(map), COMMAND_GRANT_KEYS, "");
                String command = mapText(map, "command", "", MAX_COMMAND).trim();
                if (command.isEmpty()) {
                    throw new Invalid("a command grant needs a 'command'.");
                }
                if (hasControlChars(command)) {
                    throw new Invalid("command contains a line break or control character.");
                }
                long space = whole(map.get("space"), "space", 0, 0, MAX_SPACE);
                return new Grant.CommandGrant(command, (int) space);
            }
            case "currency": {
                unknownKey(keysOf(map), CURRENCY_GRANT_KEYS, "");
                String currency = mapText(map, "currency", "", 64).trim();
                Optional<CurrencyDef> def = settings.currency(currency);
                if (def.isEmpty()) {
                    throw new Invalid("unknown or disabled currency '" + currency + "'.");
                }
                if (def.get().type() == CurrencyType.ITEM) {
                    throw new Invalid("currency '" + currency + "' is an item currency; only craftedeconomy and "
                            + "virtual currencies can be deposited.");
                }
                if (map.get("amount") == null) {
                    throw new Invalid("a currency grant needs an 'amount'.");
                }
                return new Grant.CurrencyGrant(currency, whole(map.get("amount"), "amount", 1, 1, MAX_PRICE));
            }
            case "":
                throw new Invalid("it has no 'type'.");
            default:
                throw new Invalid("unknown grant type '" + type + "'.");
        }
    }

    // ------------------------------------------------------------- helpers

    /** A key the plugin doesn't read is a typo that would silently drop a rule, so it fails the unit it is in. */
    private static void unknownKey(Set<String> actual, Set<String> known, String where) throws Invalid {
        for (String key : actual) {
            if (!known.contains(key)) {
                throw new Invalid(where + "unknown key '" + key + "'");
            }
        }
    }

    private static Set<String> keysOf(Map<?, ?> map) {
        Set<String> keys = new LinkedHashSet<>();
        map.keySet().forEach(key -> keys.add(String.valueOf(key)));
        return keys;
    }

    private static byte[] decode(String base64, String key) throws Invalid {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException e) {
            throw new Invalid(key + " is not valid base64.");
        }
        if (bytes.length == 0) {
            throw new Invalid(key + " is empty.");
        }
        if (bytes.length > MAX_ITEM_BYTES) {
            throw new Invalid(key + " is larger than " + MAX_ITEM_BYTES + " bytes.");
        }
        return bytes;
    }

    private static boolean bool(ConfigurationSection section, String key, boolean def) throws Invalid {
        Object raw = section.get(key);
        if (raw == null) {
            return def;
        }
        if (raw instanceof Boolean value) {
            return value;
        }
        throw new Invalid(key + " must be true or false (it is '" + raw + "').");
    }

    /** A whole number: absent gives {@code def}; non-integers and values outside {@code min..max} are invalid. */
    private static long whole(Object raw, String key, long def, long min, long max) throws Invalid {
        if (raw == null) {
            return def;
        }
        if (raw instanceof Integer || raw instanceof Long || raw instanceof Short || raw instanceof Byte) {
            long value = ((Number) raw).longValue();
            if (value < min || value > max) {
                throw new Invalid(max == Long.MAX_VALUE
                        ? key + " " + value + " must be " + min + " or more."
                        : key + " " + value + " is out of range " + min + ".." + max + ".");
            }
            return value;
        }
        throw new Invalid(key + " must be a whole number (it is '" + raw + "').");
    }

    private static String text(ConfigurationSection section, String key, String def, int max) throws Invalid {
        return scalar(section.get(key), key, def, max);
    }

    private static String mapText(Map<?, ?> map, String key, String def, int max) throws Invalid {
        return scalar(map.get(key), key, def, max);
    }

    private static String scalar(Object raw, String key, String def, int max) throws Invalid {
        if (raw == null) {
            return def;
        }
        if (!(raw instanceof String) && !(raw instanceof Number) && !(raw instanceof Boolean)) {
            throw new Invalid(key + " must be text.");
        }
        String value = raw.toString();
        if (value.length() > max) {
            throw new Invalid(key + " is longer than " + max + " characters.");
        }
        return value;
    }

    /** A text or list-of-text key as lines; at most {@link #MAX_LINES} lines of {@link #MAX_TEXT} characters. */
    private static List<String> lines(ConfigurationSection section, String key) throws Invalid {
        Object raw = section.get(key);
        if (raw == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            if (list.size() > MAX_LINES) {
                throw new Invalid(key + " has more than " + MAX_LINES + " lines.");
            }
            for (Object line : list) {
                out.add(scalar(line == null ? "" : line, key, "", MAX_TEXT));
            }
        } else {
            out.add(scalar(raw, key, "", MAX_TEXT));
        }
        return out;
    }

    private static boolean hasControlChars(String value) {
        return value.chars().anyMatch(c -> c < 0x20 || c == 0x7f);
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "unknown";
        }
        String trimmed = message.strip();
        int newline = trimmed.indexOf('\n');
        return newline < 0 ? trimmed : trimmed.substring(0, newline).strip();
    }

    /** A validation failure: its message is the reason shown in the skip line. */
    private static final class Invalid extends Exception {

        Invalid(String message) {
            super(message, null, false, false);
        }
    }
}
