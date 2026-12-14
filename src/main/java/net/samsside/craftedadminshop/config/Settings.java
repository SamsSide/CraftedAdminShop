package net.samsside.craftedadminshop.config;

import net.kyori.adventure.key.Key;
import org.bukkit.configuration.ConfigurationSection;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The validated, immutable form of {@code config.yml}. Built once per load; nothing reads the YAML at use
 * sites. Every bad value is clamped or dropped and reported through the {@code warn} callback.
 *
 * @param serverContext           LuckPerms {@code server} context; blank = permission grants unavailable
 * @param zone                    zone for day/week/month limit periods
 * @param clickCooldownMs         0..2000
 * @param purchaseTimeoutSeconds  3..60
 * @param confirmDefaultThreshold price at/over which a buy confirms for shops without {@code confirm-at}
 * @param bedrockUnicodeFallback  Floodgate viewers get {@code bedrock-symbol} instead of the font icon
 * @param sounds                  feedback sounds, empty = silent
 * @param logConsole              one INFO line per finished purchase
 * @param logFile                 also append to {@code logs/purchases-YYYY-MM-DD.log}
 * @param logKeepDays             1..3650
 * @param currencies              enabled currencies by id, in file order
 */
public record Settings(String serverContext, ZoneId zone, int clickCooldownMs, int purchaseTimeoutSeconds,
                       long confirmDefaultThreshold, boolean bedrockUnicodeFallback, Sounds sounds,
                       boolean logConsole, boolean logFile, int logKeepDays,
                       Map<String, CurrencyDef> currencies) {

    /** Feedback sounds as namespaced keys; empty = silent. */
    public record Sounds(Optional<Key> purchase, Optional<Key> refused, Optional<Key> click) {
    }

    private static final Pattern CURRENCY_ID = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern ITEM_REF =
            Pattern.compile("(?i)(itemsadder:[a-z0-9_.-]+:[a-z0-9_./-]+|material:[a-z0-9_]+)");
    private static final Pattern FONT_IMAGE = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final String DEFAULT_AMOUNT_FORMAT = "<aqua><amount></aqua>";
    private static final String DEFAULT_SYMBOL = "♦";

    public Settings {
        currencies = Collections.unmodifiableMap(new LinkedHashMap<>(currencies));
    }

    /** The currency for {@code id}, if it is defined and valid. */
    public Optional<CurrencyDef> currency(String id) {
        return Optional.ofNullable(currencies.get(id));
    }

    /**
     * Validates {@code config.yml}.
     *
     * @param config the parsed file (or its defaults)
     * @param warn   receives one message per bad value, naming the key, the value and the fallback
     */
    public static Settings from(ConfigurationSection config, Consumer<String> warn) {
        String context = config.getString("server-context", "redsmp").trim();
        if (context.isEmpty()) {
            warn.accept("server-context is blank: permission grants and ownership checks are unavailable.");
        }

        ZoneId zone = ZoneId.of("UTC");
        String zoneRaw = config.getString("timezone", "Europe/London").trim();
        try {
            zone = ZoneId.of(zoneRaw);
        } catch (DateTimeException bad) {
            warn.accept("timezone '" + zoneRaw + "' is not a time zone id; using UTC.");
        }

        int cooldown = clampInt(config, "click-cooldown-ms", 300, 0, 2000, warn);
        int timeout = clampInt(config, "purchase-timeout-seconds", 10, 3, 60, warn);

        long threshold = 0;
        if (config.isSet("confirm.default-threshold")) {
            Object raw = config.get("confirm.default-threshold");
            if (raw instanceof Number number && number.longValue() >= 0) {
                threshold = number.longValue();
            } else {
                warn.accept("confirm.default-threshold " + raw + " is not a whole number of 0 or more; using 0.");
            }
        }

        Sounds sounds = new Sounds(
                sound(config, "sounds.purchase", "entity.player.levelup", warn),
                sound(config, "sounds.refused", "entity.villager.no", warn),
                sound(config, "sounds.click", "ui.button.click", warn));

        int keepDays = clampInt(config, "logging.keep-days", 30, 1, 3650, warn);

        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("currencies");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection def = section.getConfigurationSection(id);
                if (def == null) {
                    warn.accept("currencies." + id + " is not a section; currency disabled.");
                    continue;
                }
                parseCurrency(id, def, warn).ifPresent(currency -> currencies.put(id, currency));
            }
        }

        return new Settings(context, zone, cooldown, timeout, threshold,
                config.getBoolean("bedrock.unicode-fallback", false), sounds,
                config.getBoolean("logging.console", true), config.getBoolean("logging.file", true),
                keepDays, currencies);
    }

    private static int clampInt(ConfigurationSection config, String key, int def, int min, int max,
                                Consumer<String> warn) {
        if (!config.isSet(key)) {
            return def;
        }
        Object raw = config.get(key);
        if (!(raw instanceof Number number)) {
            warn.accept(key + " '" + raw + "' is not a number; using " + def + ".");
            return def;
        }
        long value = number.longValue();
        if (value < min || value > max) {
            int clamped = (int) Math.max(min, Math.min(max, value));
            warn.accept(key + " " + value + " is out of range " + min + ".." + max + "; clamped to " + clamped + ".");
            return clamped;
        }
        return (int) value;
    }

    private static Optional<Key> sound(ConfigurationSection config, String path, String def, Consumer<String> warn) {
        String raw = config.isSet(path) ? config.getString(path, "") : def;
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        Optional<Key> key = SoundKeys.parse(raw);
        if (key.isEmpty()) {
            warn.accept(path + " '" + raw.trim() + "' is not a valid sound key; that sound is silent.");
        }
        return key;
    }

    private static Optional<CurrencyDef> parseCurrency(String id, ConfigurationSection def, Consumer<String> warn) {
        String where = "currencies." + id;
        if (!CURRENCY_ID.matcher(id).matches()) {
            warn.accept(where + ": the id must be 1-32 characters of a-z, 0-9 and _; currency disabled.");
            return Optional.empty();
        }
        String typeRaw = def.getString("type", "");
        Optional<CurrencyType> type = CurrencyType.parse(typeRaw);
        if (type.isEmpty()) {
            warn.accept(where + ".type '" + typeRaw + "' must be craftedeconomy, item or virtual; currency disabled.");
            return Optional.empty();
        }

        String item = "";
        String account = "";
        if (type.get() == CurrencyType.ITEM) {
            item = def.getString("item", "").trim();
            if (!ITEM_REF.matcher(item).matches()) {
                warn.accept(where + ".item '" + item
                        + "' must be itemsadder:<namespace:id> or material:<MATERIAL>; currency disabled.");
                return Optional.empty();
            }
        } else if (type.get() == CurrencyType.CRAFTEDECONOMY) {
            account = def.getString("account", "").trim();
            if (account.isEmpty()) {
                warn.accept(where + ".account is required for a craftedeconomy currency; currency disabled.");
                return Optional.empty();
            }
        }

        String format = def.getString("amount-format", DEFAULT_AMOUNT_FORMAT);
        if (!format.contains("<amount>")) {
            warn.accept(where + ".amount-format '" + format + "' has no <amount>; currency disabled.");
            return Optional.empty();
        }

        String name = def.getString("name", id).trim();
        if (name.isEmpty()) {
            name = id;
        }
        String singular = def.getString("name-singular", name).trim();
        if (singular.isEmpty()) {
            singular = name;
        }

        String icon = def.getString("icon", "").trim().toLowerCase(Locale.ROOT);
        if (!icon.isEmpty() && !FONT_IMAGE.matcher(icon).matches()) {
            warn.accept(where + ".icon '" + icon + "' is not a font image id (namespace:image); no icon used.");
            icon = "";
        }
        String symbol = def.getString("bedrock-symbol", DEFAULT_SYMBOL);
        if (symbol.isBlank()) {
            symbol = DEFAULT_SYMBOL;
        }

        return Optional.of(new CurrencyDef(id, type.get(), item, account, name, singular, format, icon, symbol));
    }
}
