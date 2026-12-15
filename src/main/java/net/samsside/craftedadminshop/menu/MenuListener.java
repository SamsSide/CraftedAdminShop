package net.samsside.craftedadminshop.menu;

import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.purchase.PurchaseResult;
import net.samsside.craftedadminshop.shop.Entry;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;

import java.util.Optional;
import java.util.logging.Level;

/**
 * The one listener for the picker, shop, confirm and preview menus. A menu is ours when its top inventory's holder is a
 * {@link BaseMenuHolder} (never the title). Every click in the top inventory is cancelled first, before any lookup,
 * and resolved through the holder's slot map, never the clicked item. While one is open, shift-click, number keys,
 * off-hand swap, double-click collect, drops and clicks outside the window are cancelled in the player's own
 * inventory too, and every drag touching the menu. The menu never places anything in the player's inventory or
 * touches the cursor. Opening, closing and redrawing happen on the next tick, never inside the handler.
 */
public final class MenuListener implements Listener {

    /** Clicks on one menu closer together than this are dropped (Bedrock sends one tap as several clicks). */
    static final long CLICK_GAP_MILLIS = 150;
    /** Try-on runs a console command: at most one per second per screen. */
    static final long TRY_ON_GAP_MILLIS = 1000;

    private final ShopMenus menus;

    MenuListener(ShopMenus menus) {
        this.menus = menus;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof BaseMenuHolder holder)) {
            return;
        }
        int raw = event.getRawSlot();
        boolean inTop = raw >= 0 && raw < top.getSize();
        if (inTop || !ClickRules.ownInventoryClickAllowed(event.getClick(), event.getAction())) {
            event.setCancelled(true);
        }
        if (!inTop || !(event.getWhoClicked() instanceof Player player)
                || !holder.viewer().equals(player.getUniqueId()) || holder.getInventory() != top) {
            return;
        }
        try {
            switch (holder) {
                case PickerMenuHolder picker -> pickerClick(player, picker, raw, event);
                case ShopMenuHolder shop -> shopClick(player, shop, raw, event);
                case ConfirmMenuHolder confirm -> confirmClick(player, confirm, raw, event);
                case PreviewMenuHolder preview -> previewClick(player, preview, raw, event);
            }
        } catch (RuntimeException e) {
            menus.logger().log(Level.SEVERE, "A shop menu click by " + player.getName() + " failed", e);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder(false) instanceof BaseMenuHolder)) {
            return;
        }
        int size = top.getSize();
        for (int raw : event.getRawSlots()) {
            if (raw < size) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ picker

    private void pickerClick(Player player, PickerMenuHolder holder, int slot, InventoryClickEvent event) {
        PickerMenuHolder.Action action = holder.action(slot);
        if (action == null || !ClickRules.button(event.getClick()) || !holder.settled(now())
                || !holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
            // filler, empty, the info button: nothing, no sound; nor a click meant for the screen this replaced
            // (one Bedrock tap on Back can arrive as several clicks, and must not open the category under it)
            return;
        }
        switch (action) {
            case PickerMenuHolder.Open open -> menus.later(player, holder, () -> {
                BaseMenuHolder shown = menus.showShop(player, holder.shopId(), open.categoryId(), 0, null);
                menus.deps().sounds().play(player, SoundEvent.CLICK);
                refreshBalance(player, shown);
            });
            case PickerMenuHolder.Close close -> menus.later(player, holder, () -> {
                player.closeInventory();
                menus.deps().sounds().play(player, SoundEvent.BACK);
            });
        }
    }

    // ------------------------------------------------------------------ shop

    private void shopClick(Player player, ShopMenuHolder holder, int slot, InventoryClickEvent event) {
        ShopMenuHolder.Action action = holder.action(slot);
        if (action == null) {
            return; // filler, empty, the info button, an inert page arrow: nothing, no sound
        }
        if (action instanceof ShopMenuHolder.Buy buy) {
            entryClick(player, holder, buy, ClickRules.entry(event.getClick()));
            return;
        }
        if (action instanceof ShopMenuHolder.Back && !holder.settled(now())) {
            return; // the picker click that opened this page, landing again on the Back now under it
        }
        if (!ClickRules.button(event.getClick()) || !holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
            return;
        }
        switch (action) {
            case ShopMenuHolder.Back back -> menus.later(player, holder, () -> {
                BaseMenuHolder shown = menus.showShop(player, holder.shopId(), "", 0, null);
                menus.deps().sounds().play(player, SoundEvent.BACK);
                refreshBalance(player, shown);
            });
            case ShopMenuHolder.Prev prev -> menus.later(player, holder, () -> {
                menus.showShop(player, holder.shopId(), holder.categoryId(), prev.toPage(), holder);
                menus.deps().sounds().play(player, SoundEvent.PAGE);
            });
            case ShopMenuHolder.Next next -> menus.later(player, holder, () -> {
                menus.showShop(player, holder.shopId(), holder.categoryId(), next.toPage(), holder);
                menus.deps().sounds().play(player, SoundEvent.PAGE);
            });
            case ShopMenuHolder.Close close -> menus.later(player, holder, () -> {
                player.closeInventory();
                menus.deps().sounds().play(player, SoundEvent.BACK);
            });
            case ShopMenuHolder.Buy buy -> {
                // handled above
            }
        }
    }

    /**
     * Left / tap → purchase (PurchaseService plays its own result sound; the menu plays none) or, when it asks, the
     * confirm screen (CONFIRM sound). Right → preview. An owned entry always previews and never buys.
     */
    private void entryClick(Player player, ShopMenuHolder holder, ShopMenuHolder.Buy buy, ClickRules.Intent intent) {
        if (intent == ClickRules.Intent.NONE) {
            return;
        }
        if (intent == ClickRules.Intent.PREVIEW || buy.owned()) {
            if (holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
                int generation = holder.generation();
                menus.later(player, holder, () -> menus.previewMenu().open(player, holder.shopId(), buy.entryId(),
                        holder.categoryId(), holder.page(), generation));
            }
            return;
        }
        if (!holder.settled(now())) {
            return; // a click meant for the confirm or preview screen this shop just replaced
        }
        // The purchase has its own in-flight lock and click cooldown; it gets every other buy click.
        int generation = holder.generation();
        menus.deps().purchases().attempt(player, holder.shopId(), buy.entryId(), buy.renderedPrice(), generation,
                false, result -> {
                    switch (result) {
                        case COOLDOWN -> {
                            // ignored silently
                        }
                        case CONFIRM_NEEDED -> menus.later(player, holder,
                                () -> menus.confirmMenu().open(player, holder, buy.entryId(), buy.renderedPrice()));
                        default -> redrawShop(player, holder);
                    }
                });
    }

    private void redrawShop(Player player, ShopMenuHolder holder) {
        menus.later(player, holder, () -> {
            BaseMenuHolder shown = menus.showShop(player, holder.shopId(), holder.categoryId(), holder.page(), holder);
            refreshBalance(player, shown);
        });
    }

    /** Reloads a CraftedEconomy / virtual balance for the menu just shown and redraws it in place when it arrives. */
    private void refreshBalance(Player player, BaseMenuHolder shown) {
        String shopId = switch (shown) {
            case PickerMenuHolder p -> p.shopId();
            case ShopMenuHolder s -> s.shopId();
            case null, default -> null;
        };
        if (shopId != null) {
            menus.deps().catalog().shop(shopId).ifPresent(shop -> menus.refreshBalanceThenRedraw(player, shown, shop));
        }
    }

    // ------------------------------------------------------------------ confirm

    private void confirmClick(Player player, ConfirmMenuHolder holder, int slot, InventoryClickEvent event) {
        ConfirmMenuHolder.Action action = holder.action(slot);
        if (action == null || !ClickRules.button(event.getClick())) {
            return;
        }
        switch (action) {
            case CONFIRM -> confirm(player, holder);
            case PREVIEW -> {
                if (holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
                    menus.later(player, holder, () -> menus.previewMenu().open(player, holder.shopId(),
                            holder.entryId(), holder.categoryId(), holder.page(), holder.generation()));
                }
            }
            case CANCEL -> {
                if (holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
                    menus.later(player, holder, () -> {
                        menus.showShop(player, holder.shopId(), holder.categoryId(), holder.page(), null);
                        menus.deps().sounds().play(player, SoundEvent.BACK);
                    });
                }
            }
        }
    }

    /**
     * One purchase per confirm screen: every answer except the cooldown leaves the screen for the shop (redrawn), so
     * an item-currency purchase that finished within the click can't be confirmed a second time. Clicks while the
     * player has a purchase in flight are ignored.
     */
    private void confirm(Player player, ConfirmMenuHolder holder) {
        if (!holder.settled(now()) || menus.deps().purchases().isInFlight(player.getUniqueId())
                || !holder.submit()) {
            return; // too soon after the screen opened (the entry click landing twice), or busy, or used
        }
        Optional<Entry> current = menus.deps().catalog().entry(holder.shopId(), holder.entryId());
        if (current.isPresent() && !current.get().currencyId().equals(holder.currencyId())) {
            // the price shown was in another currency: never charge in one the player didn't see
            menus.deps().messages().get().send(player, "purchase.changed", menus.bedrock(player));
            menus.deps().sounds().play(player, SoundEvent.ERROR);
            menus.later(player, holder, () -> menus.showShop(player, holder.shopId(), holder.categoryId(),
                    holder.page(), null));
            return;
        }
        menus.deps().purchases().attempt(player, holder.shopId(), holder.entryId(), holder.renderedPrice(),
                holder.generation(), true, result -> {
                    if (result == PurchaseResult.COOLDOWN) {
                        holder.release();
                        return;
                    }
                    menus.later(player, holder, () -> {
                        BaseMenuHolder shown = menus.showShop(player, holder.shopId(), holder.categoryId(),
                                holder.page(), null);
                        refreshBalance(player, shown);
                    });
                });
    }

    // ------------------------------------------------------------------ preview

    private void previewClick(Player player, PreviewMenuHolder holder, int slot, InventoryClickEvent event) {
        PreviewMenuHolder.Action action = holder.action(slot);
        if (action == null || !ClickRules.button(event.getClick()) || !holder.acceptClick(now(), CLICK_GAP_MILLIS)) {
            return;
        }
        switch (action) {
            case BACK -> menus.later(player, holder, () -> {
                menus.showShop(player, holder.shopId(), holder.categoryId(), holder.page(), null);
                menus.deps().sounds().play(player, SoundEvent.BACK);
            });
            case TRY_ON -> {
                if (holder.acceptTryOn(now(), TRY_ON_GAP_MILLIS)) {
                    menus.later(player, holder, () -> {
                        menus.deps().sounds().play(player, SoundEvent.CLICK);
                        menus.previewMenu().tryOn(player, holder);
                    });
                }
            }
        }
    }

    private long now() {
        return menus.deps().clock().millis();
    }
}
