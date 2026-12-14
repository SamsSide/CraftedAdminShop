package net.samsside.craftedadminshop.menu;

import net.samsside.craftedadminshop.command.ShopOpener;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.MenuConfig;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.purchase.InventoryPort;
import net.samsside.craftedadminshop.purchase.PurchaseService;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The entry point for the shop, confirm and preview menus (spec §7): {@link #open} shows a shop to a player,
 * {@link #redrawAll} redraws every open menu after a catalog reload, {@link #closeAll} closes them on disable.
 * Register {@link #listener()} once. Main thread only.
 */
public final class ShopMenus implements ShopOpener {

    /**
     * Everything the menus read. Suppliers are read per render, so a reload's settings, menus and messages show on
     * the next redraw.
     */
    public record Deps(Plugin plugin, Supplier<MenuConfig> menus, Supplier<Settings> settings,
                       Supplier<Messages> messages, ShopCatalog catalog, PurchaseService purchases,
                       CurrencyService currencies, LimitCache limits, InventoryPort inventory,
                       Supplier<Optional<MoneyGateway>> money, Supplier<Optional<LuckPermsGateway>> luckPerms,
                       ItemsAdderSupport itemsAdder, BedrockCheck bedrock, MenuSounds sounds, Clock clock) {
        public Deps {
            Objects.requireNonNull(plugin, "plugin");
            Objects.requireNonNull(menus, "menus");
            Objects.requireNonNull(settings, "settings");
            Objects.requireNonNull(messages, "messages");
            Objects.requireNonNull(catalog, "catalog");
            Objects.requireNonNull(purchases, "purchases");
            Objects.requireNonNull(currencies, "currencies");
            Objects.requireNonNull(limits, "limits");
            Objects.requireNonNull(inventory, "inventory");
            Objects.requireNonNull(money, "money");
            Objects.requireNonNull(luckPerms, "luckPerms");
            Objects.requireNonNull(itemsAdder, "itemsAdder");
            Objects.requireNonNull(bedrock, "bedrock");
            Objects.requireNonNull(sounds, "sounds");
            Objects.requireNonNull(clock, "clock");
        }
    }

    /** The smallest confirm and preview screen: their buttons sit in rows 1 and 2. */
    static final int MIN_FIXED_ROWS = 3;

    private final Deps d;
    private final Logger logger;
    private final IconFactory icons;
    private final EntryRenderer entries;
    private final ShopMenu shop;
    private final ConfirmMenu confirm;
    private final PreviewMenu preview;
    private final MenuListener listener;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    public ShopMenus(Deps deps) {
        this.d = Objects.requireNonNull(deps, "deps");
        this.logger = deps.plugin().getLogger();
        this.icons = new IconFactory(deps.itemsAdder(), logger);
        this.entries = new EntryRenderer(this);
        this.shop = new ShopMenu(this);
        this.confirm = new ConfirmMenu(this);
        this.preview = new PreviewMenu(this);
        this.listener = new MenuListener(this);
    }

    /** The one listener for all three menus; register it once at enable. */
    public MenuListener listener() {
        return listener;
    }

    /**
     * Shows the shop to the player, on {@code category} (or the first category), page 1, with the OPEN sound.
     * {@code /cas open} has checked the shop and the permissions. Main thread, never from inside a click handler.
     */
    @Override
    public void open(Player player, Shop target, Optional<String> category) {
        String categoryId = target.categories().isEmpty() ? ""
                : category.filter(id -> target.category(id).isPresent())
                .orElse(target.categories().get(0).id());
        ShopMenuHolder holder = shop.show(player, target, categoryId, 0, null);
        d.sounds().play(player, SoundEvent.OPEN);
        refreshBalanceThenRedraw(player, holder, target);
    }

    /**
     * Redraws every open menu drawn from another catalog generation (call after a reload, on the main thread): a shop
     * menu shows the new shop at the same category and page; a confirm or preview screen goes back to the shop
     * (its price may have changed). A shop that no longer exists closes the menu. No sound.
     */
    public void redrawAll(int generation) {
        redraw(holder -> holder.generation() != generation);
    }

    /**
     * Redraws every open shop menu in place whatever its generation (ItemsAdder reloaded: icons and currency glyphs
     * may resolve differently now). Confirm and preview screens are left alone: their price and entry didn't change,
     * and the shop redraws when they go back to it. Main thread.
     */
    public void refreshAll() {
        redraw(holder -> holder instanceof ShopMenuHolder);
    }

    private void redraw(java.util.function.Predicate<BaseMenuHolder> which) {
        for (Player player : List.copyOf(d.plugin().getServer().getOnlinePlayers())) {
            BaseMenuHolder holder = openHolder(player);
            if (holder == null || !which.test(holder)) {
                continue;
            }
            try {
                switch (holder) {
                    case ShopMenuHolder s -> showShop(player, s.shopId(), s.categoryId(), s.page(), s);
                    case ConfirmMenuHolder c -> showShop(player, c.shopId(), c.categoryId(), c.page(), null);
                    case PreviewMenuHolder p -> showShop(player, p.shopId(), p.categoryId(), p.page(), null);
                }
            } catch (RuntimeException e) {
                logger.log(Level.SEVERE, "Redrawing the shop menu of " + player.getName() + " after a reload failed",
                        e);
                player.closeInventory();
            }
        }
    }

    /** Closes every open shop, confirm and preview menu (plugin disable). Main thread. */
    public void closeAll() {
        for (Player player : List.copyOf(d.plugin().getServer().getOnlinePlayers())) {
            if (openHolder(player) != null) {
                player.closeInventory();
            }
        }
    }

    // ------------------------------------------------------------------ package API for the menus and listener

    Deps deps() {
        return d;
    }

    IconFactory icons() {
        return icons;
    }

    EntryRenderer entries() {
        return entries;
    }

    ShopMenu shopMenu() {
        return shop;
    }

    ConfirmMenu confirmMenu() {
        return confirm;
    }

    PreviewMenu previewMenu() {
        return preview;
    }

    Logger logger() {
        return logger;
    }

    boolean bedrock(Player player) {
        return d.bedrock().isBedrock(player);
    }

    /**
     * Shows the shop {@code shopId} at the category and page, redrawing {@code reuse} in place when it is still the
     * player's open menu and the size and title still fit; closes the player's menu when the shop is gone.
     *
     * @return the holder now shown, or null when the shop is gone
     */
    ShopMenuHolder showShop(Player player, String shopId, String categoryId, int page, ShopMenuHolder reuse) {
        Optional<Shop> target = d.catalog().shop(shopId);
        if (target.isEmpty()) {
            if (openHolder(player) != null) {
                player.closeInventory();
            }
            return null;
        }
        Shop s = target.get();
        String category = s.categories().isEmpty() ? ""
                : s.category(categoryId).isPresent() ? categoryId : s.categories().get(0).id();
        return shop.show(player, s, category, page, reuse);
    }

    /** This plugin's menu on the player's screen (and theirs), or null. */
    BaseMenuHolder openHolder(Player player) {
        Inventory top = player.getOpenInventory().getTopInventory();
        if (top.getHolder(false) instanceof BaseMenuHolder holder && holder.viewer().equals(player.getUniqueId())
                && holder.getInventory() == top) {
            return holder;
        }
        return null;
    }

    /**
     * Runs {@code work} on the next tick if {@code holder} is still the player's open menu then. Menus are never
     * opened or closed inside a click handler, and a player who closed the menu meanwhile gets nothing.
     */
    void later(Player player, BaseMenuHolder holder, Runnable work) {
        runSync(() -> {
            if (player.isOnline() && openHolder(player) == holder) {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    logger.log(Level.SEVERE, "A shop menu action for " + player.getName() + " failed", e);
                }
            }
        });
    }

    /**
     * For a {@code craftedeconomy} or {@code virtual} shop currency: reloads the cached balance and, when it arrives,
     * redraws the menu in place if it is still open (no sound). Item currencies are counted at render time.
     */
    void refreshBalanceThenRedraw(Player player, ShopMenuHolder holder, Shop target) {
        if (holder == null) {
            return;
        }
        Optional<CurrencyDef> currency = d.settings().get().currency(target.currencyId());
        Set<CurrencyDef> wanted = new LinkedHashSet<>();
        currency.ifPresent(wanted::add);
        for (Entry entry : target.entriesIn(holder.categoryId())) {
            d.settings().get().currency(entry.currencyId()).ifPresent(wanted::add);
        }
        List<CompletableFuture<?>> loads = new ArrayList<>();
        for (CurrencyDef def : wanted) {
            if (def.type() != CurrencyType.ITEM) {
                loads.add(d.currencies().refresh(player.getUniqueId(), def));
            }
        }
        if (loads.isEmpty()) {
            return;
        }
        CompletableFuture.allOf(loads.toArray(new CompletableFuture<?>[0]))
                .whenComplete((ignored, error) -> runSync(() -> {
                    if (player.isOnline() && openHolder(player) == holder) {
                        showShop(player, holder.shopId(), holder.categoryId(), holder.page(), holder);
                    }
                }));
    }

    /** The configured slot, or {@code fallback} (with one warning) when it lies outside this menu's size. */
    int slot(MenuSpec spec, String name, int fallback, int size) {
        int slot = spec.slots().getOrDefault(name, fallback);
        if (ShopLayout.fits(slot, size)) {
            return slot;
        }
        warnOnce("slot:" + spec.id() + "." + name + ":" + slot + ":" + size, "menus.yml " + spec.id() + ".slots."
                + name + " " + slot + " is outside the " + size + "-slot menu; using " + fallback + ".");
        return fallback;
    }

    /** The confirm or preview screen's rows: at least 3 (one warning when menus.yml asks for fewer). */
    int fixedRows(MenuSpec spec) {
        if (spec.rows() >= MIN_FIXED_ROWS) {
            return spec.rows();
        }
        warnOnce("rows:" + spec.id() + ":" + spec.rows(), "menus.yml " + spec.id() + ".rows " + spec.rows()
                + " leaves no room for the buttons; using " + MIN_FIXED_ROWS + ".");
        return MIN_FIXED_ROWS;
    }

    /** One warning per pair of a menu's slots that land on the same slot (only one of them can show). */
    void warnCollisions(String menuId, Map<String, Integer> named) {
        for (String clash : ShopLayout.collisions(named)) {
            warnOnce("collide:" + menuId + ":" + clash, "menus.yml " + menuId + ": " + clash
                    + "; only one of them shows. Move one in menus.yml.");
        }
    }

    void warnOnce(String key, String message) {
        if (warned.add(key)) {
            logger.warning(message);
        }
    }

    private void runSync(Runnable work) {
        Plugin plugin = d.plugin();
        if (!plugin.isEnabled()) {
            return;
        }
        try {
            plugin.getServer().getScheduler().runTask(plugin, work);
        } catch (IllegalPluginAccessException e) {
            logger.log(Level.FINE, "Skipped a shop menu task: the plugin is disabling", e);
        }
    }
}
