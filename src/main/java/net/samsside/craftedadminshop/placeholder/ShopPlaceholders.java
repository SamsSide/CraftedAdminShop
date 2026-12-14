package net.samsside.craftedadminshop.placeholder;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.placeholder.ShopPlaceholderParser.Parsed;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The {@code %craftedadminshop_<...>%} placeholders (spec §8). The only class that imports PlaceholderAPI's expansion
 * type; construct and {@link #register()} it only when PlaceholderAPI is enabled.
 *
 * <p>Ids are resolved against the live {@link ShopCatalog} and the current {@link Settings}; values come from a
 * {@link PlaceholderSource}, which serves caches only. Offline players and unknown ids answer {@code ""} for text
 * values and {@code "0"} for numbers ({@code stock_} works without a player). A placeholder that is not ours answers
 * null, so PlaceholderAPI leaves it as typed.
 */
public final class ShopPlaceholders extends PlaceholderExpansion {

    /** {@code %craftedadminshop_...%}. */
    public static final String IDENTIFIER = "craftedadminshop";

    private final Plugin plugin;
    private final ShopCatalog catalog;
    private final Supplier<Settings> settings;
    private final PlaceholderSource source;
    private final Logger logger;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean failing = new AtomicBoolean();

    /**
     * @param settings the current settings (re-read on every request, so a reload's new currencies apply at once)
     */
    public ShopPlaceholders(Plugin plugin, ShopCatalog catalog, Supplier<Settings> settings,
                            PlaceholderSource source) {
        this.plugin = plugin;
        this.catalog = catalog;
        this.settings = settings;
        this.source = source;
        this.logger = plugin.getLogger();
    }

    @Override
    public @NotNull String getIdentifier() {
        return IDENTIFIER;
    }

    @Override
    public @NotNull String getAuthor() {
        return "SamsSide";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    /** From now on every request answers "" / "0" without asking the source; call first in {@code onDisable}. */
    public void close() {
        closed.set(true);
    }

    @Override
    public String onRequest(OfflinePlayer offline, @NotNull String params) {
        Settings current = settings.get();
        Map<String, ?> shops = catalog.snapshot();
        Optional<Parsed> parsed = ShopPlaceholderParser.parse(params, shops.keySet(),
                (shop, entry) -> catalog.entry(shop, entry).isPresent(),
                id -> current != null && current.currency(id).isPresent());
        if (parsed.isEmpty()) {
            return null;
        }
        Parsed request = parsed.get();
        boolean numeric = numeric(request);
        if (closed.get() || request instanceof Parsed.Unresolved) {
            return blank(numeric);
        }
        Player player = offline == null ? null : offline.getPlayer();
        try {
            String value = answer(request, player);
            if (failing.compareAndSet(true, false)) {
                logger.info("Shop placeholders are answering again.");
            }
            return value == null ? blank(numeric) : value;
        } catch (RuntimeException e) {
            if (failing.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "Shop placeholder '" + params + "' failed; answering blank until the "
                        + "placeholders work again.", e);
            }
            return blank(numeric);
        }
    }

    /** The value, or null for "no value" (offline player). */
    private String answer(Parsed request, Player player) {
        if (request instanceof Parsed.Balance balance) {
            if (player == null) {
                return null;
            }
            return balance.raw()
                    ? Long.toString(source.balanceRaw(player, balance.currency()))
                    : source.balanceFormatted(player, balance.currency());
        }
        Parsed.EntryValue value = (Parsed.EntryValue) request;
        if (value.kind() == ShopPlaceholderParser.Kind.STOCK) {
            return Long.toString(source.stock(value.shop(), value.entry()));
        }
        if (player == null) {
            return null;
        }
        return switch (value.kind()) {
            case OWNED -> source.owned(player, value.shop(), value.entry()) ? "yes" : "no";
            case BOUGHT -> Long.toString(source.bought(player, value.shop(), value.entry()));
            case LEFT -> Long.toString(source.left(player, value.shop(), value.entry(), value.period()));
            case PRICE -> source.priceFormatted(player, value.shop(), value.entry());
            case STOCK -> Long.toString(source.stock(value.shop(), value.entry()));
        };
    }

    private static boolean numeric(Parsed request) {
        if (request instanceof Parsed.Balance balance) {
            return balance.raw();
        }
        if (request instanceof Parsed.EntryValue value) {
            return value.kind().numeric();
        }
        return ((Parsed.Unresolved) request).numeric();
    }

    private static String blank(boolean numeric) {
        return numeric ? "0" : "";
    }
}
