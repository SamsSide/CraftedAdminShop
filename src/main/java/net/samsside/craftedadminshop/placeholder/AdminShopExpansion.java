package net.samsside.craftedadminshop.placeholder;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.samsside.craftedadminshop.CraftedAdminShop;
import net.samsside.craftedadminshop.shop.ShopEntry;
import net.samsside.craftedadminshop.util.Numbers;
import org.bukkit.OfflinePlayer;

import java.util.Locale;

/**
 * Exposes entry prices, amounts and names so a DeluxeMenus GUI can render live values straight from this
 * plugin's config, keeping the front end and the backend in step.
 *
 * <p>The only class importing {@code me.clip.placeholderapi}; registered exclusively from behind an
 * {@code isPluginEnabled("PlaceholderAPI")} guard.
 *
 * <p>Supported: {@code %craftedadminshop_buyprice_<entryId>%}, {@code _sellprice_}, {@code _amount_},
 * {@code _name_}. Entry IDs may themselves contain underscores.
 */
public final class AdminShopExpansion extends PlaceholderExpansion {

    private final CraftedAdminShop plugin;

    private AdminShopExpansion(CraftedAdminShop plugin) {
        this.plugin = plugin;
    }

    /**
     * Registers the expansion.
     *
     * @return a handle that unregisters it, held by the caller as a plain {@link Runnable} so that no
     *         PlaceholderAPI type leaks into a field of the main plugin class
     */
    public static Runnable register(CraftedAdminShop plugin) {
        AdminShopExpansion expansion = new AdminShopExpansion(plugin);
        if (!expansion.register()) {
            throw new IllegalStateException("PlaceholderAPI refused the CraftedAdminShop expansion");
        }
        return expansion::unregister;
    }

    @Override
    public String getIdentifier() {
        return "craftedadminshop";
    }

    @Override
    public String getAuthor() {
        return "SamsSide";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        int separator = params.indexOf('_');
        if (separator <= 0 || separator == params.length() - 1) {
            return null;
        }
        String type = params.substring(0, separator).toLowerCase(Locale.ROOT);
        String entryId = params.substring(separator + 1);

        ShopEntry entry = plugin.registry().find(entryId).orElse(null);
        if (entry == null) {
            return notAvailable();
        }
        return switch (type) {
            case "buyprice" -> entry.isBuyable() ? Numbers.format(entry.buyPrice()) : notAvailable();
            case "sellprice" -> entry.isSellable() ? Numbers.format(entry.sellPrice()) : notAvailable();
            case "amount" -> String.valueOf(entry.amount());
            case "name" -> plugin.items().displayName(entry);
            // An unrecognised type is not ours; null leaves the placeholder untouched.
            default -> null;
        };
    }

    private String notAvailable() {
        String value = plugin.messages().raw("placeholder-na");
        return value == null ? "" : value;
    }
}
