package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.placeholder.PlaceholderSource;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * The {@link PlaceholderSource} for {@code %craftedadminshop_...%}. PlaceholderAPI asks on any thread, so every answer
 * comes from something safe to read there:
 * <ul>
 *   <li>balances: {@link CurrencyService#cached} (refreshed after purchases and on join); an item currency is counted
 *       live only when asked on the main thread, else its last count;</li>
 *   <li>owned: on the main thread {@link PurchaseService#ownedOrPending} (LuckPerms' cached data); off it,
 *       {@link PurchaseService#ownedHint} (the last main-thread answer, or a purchase just made);</li>
 *   <li>bought / left / stock: {@link CountsMirror}, the main thread's copy of the limit counts. {@code bought_} is
 *       known only for entries with a per-player limit (their counts are the ones loaded); others answer 0;</li>
 *   <li>price: the live catalog, formatted per viewer.</li>
 * </ul>
 * When a value isn't known yet the answer is {@code 0} / {@code ""} rather than a guess.
 */
public final class ShopFacts implements PlaceholderSource {

    private final ShopCatalog catalog;
    private final Supplier<Settings> settings;
    private final CurrencyService currencies;
    private final PurchaseService purchases;
    private final CountsMirror mirror;
    private final MainThread main;

    public ShopFacts(ShopCatalog catalog, Supplier<Settings> settings, CurrencyService currencies,
                     PurchaseService purchases, CountsMirror mirror, MainThread main) {
        this.catalog = Objects.requireNonNull(catalog, "catalog");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.currencies = Objects.requireNonNull(currencies, "currencies");
        this.purchases = Objects.requireNonNull(purchases, "purchases");
        this.mirror = Objects.requireNonNull(mirror, "mirror");
        this.main = Objects.requireNonNull(main, "main");
    }

    @Override
    public String balanceFormatted(Player player, String currencyId) {
        Optional<CurrencyDef> currency = settings.get().currency(currencyId);
        if (currency.isEmpty()) {
            return "";
        }
        OptionalLong balance = balance(player, currency.get());
        return balance.isPresent() ? currencies.format(player, currency.get(), balance.getAsLong()) : "";
    }

    @Override
    public long balanceRaw(Player player, String currencyId) {
        return settings.get().currency(currencyId).map(currency -> balance(player, currency).orElse(0L)).orElse(0L);
    }

    @Override
    public boolean owned(Player player, String shop, String entry) {
        Optional<Entry> found = catalog.entry(shop, entry);
        if (found.isEmpty() || !found.get().oneTime()) {
            return false;
        }
        if (main.isMainThread()) {
            return purchases.ownedOrPending(player.getUniqueId(), found.get());
        }
        return purchases.ownedHint(player.getUniqueId(), new EntryKey(shop, entry));
    }

    @Override
    public long bought(Player player, String shop, String entry) {
        return mirror.player(player.getUniqueId(), new EntryKey(shop, entry), Period.TOTAL).orElse(0L);
    }

    @Override
    public long left(Player player, String shop, String entry, Period period) {
        Optional<Entry> found = catalog.entry(shop, entry);
        if (found.isEmpty()) {
            return 0;
        }
        long cap = PurchaseService.cap(found.get().limits().player(), period);
        if (cap <= 0) {
            return -1;
        }
        OptionalLong count = mirror.player(player.getUniqueId(), new EntryKey(shop, entry), period);
        return count.isPresent() ? Math.max(0, cap - count.getAsLong()) : 0;
    }

    @Override
    public String priceFormatted(Player player, String shop, String entry) {
        Optional<Entry> found = catalog.entry(shop, entry);
        if (found.isEmpty()) {
            return "";
        }
        Optional<CurrencyDef> currency = settings.get().currency(found.get().currencyId());
        return currency.map(def -> currencies.format(player, def, found.get().price())).orElse("");
    }

    @Override
    public long stock(String shop, String entry) {
        Optional<Entry> found = catalog.entry(shop, entry);
        if (found.isEmpty()) {
            return 0;
        }
        long cap = found.get().limits().global().total();
        if (cap <= 0) {
            return -1;
        }
        OptionalLong count = mirror.global(new EntryKey(shop, entry), Period.TOTAL);
        return count.isPresent() ? Math.max(0, cap - count.getAsLong()) : 0;
    }

    private OptionalLong balance(Player player, CurrencyDef currency) {
        if (currency.type() == CurrencyType.ITEM && main.isMainThread()) {
            return OptionalLong.of(currencies.balanceNow(player.getUniqueId(), currency));
        }
        return currencies.cached(player.getUniqueId(), currency.id());
    }
}
