package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Draws the "Are you sure?" screen (spec §7.2): the entry in slot 4, and in row 1, centred, confirm ("Buy for
 * <price>"), preview (only when the entry has an item grant or a preview-command) and cancel. The holder keeps the
 * entry id, the price and currency shown and the catalog generation; the confirm click re-runs every check with
 * them. Main thread.
 */
final class ConfirmMenu {

    static final int DEFAULT_ENTRY = 4;
    static final int DEFAULT_CONFIRM = 12;
    static final int DEFAULT_PREVIEW = 13;
    static final int DEFAULT_CANCEL = 14;

    private final ShopMenus menus;

    ConfirmMenu(ShopMenus menus) {
        this.menus = menus;
    }

    /**
     * Opens the screen for the entry at the price and generation the shop menu showed, with the CONFIRM sound.
     * Back to the shop instead (redrawn) when the entry or its currency is gone. Never from inside a click handler.
     */
    void open(Player player, ShopMenuHolder from, String entryId, long renderedPrice) {
        ShopMenus.Deps d = menus.deps();
        Optional<Shop> shop = d.catalog().shop(from.shopId());
        Optional<Entry> found = shop.flatMap(s -> s.entry(entryId));
        Optional<CurrencyDef> currency = found.flatMap(e -> d.settings().get().currency(e.currencyId()));
        if (found.isEmpty() || currency.isEmpty()) {
            menus.showShop(player, from.shopId(), from.categoryId(), from.page(), from);
            return;
        }
        Entry entry = found.get();
        MenuSpec spec = d.menus().get().confirm();
        int size = menus.fixedRows(spec) * 9;

        Component price = TextUtil.render(d.currencies().format(player, currency.get(), renderedPrice));
        TagResolver tags = TagResolver.resolver(Placeholder.component("price", price),
                Placeholder.component("item", nameOf(player, entry)));
        boolean withPreview = hasPreview(entry);

        ItemStack[] items = new ItemStack[size];
        Map<Integer, ConfirmMenuHolder.Action> actions = new HashMap<>();
        Map<ConfirmMenuHolder.Action, Integer> slots = new EnumMap<>(ConfirmMenuHolder.Action.class);
        slots.put(ConfirmMenuHolder.Action.CONFIRM, menus.slot(spec, "confirm", DEFAULT_CONFIRM, size));
        if (withPreview) {
            slots.put(ConfirmMenuHolder.Action.PREVIEW, menus.slot(spec, "preview", DEFAULT_PREVIEW, size));
        }
        slots.put(ConfirmMenuHolder.Action.CANCEL, menus.slot(spec, "cancel", DEFAULT_CANCEL, size));

        int entrySlot = menus.slot(spec, "entry", DEFAULT_ENTRY, size);
        Map<String, Integer> named = new LinkedHashMap<>();
        named.put("entry", entrySlot);
        slots.forEach((action, slot) -> named.put(action.name().toLowerCase(Locale.ROOT), slot));
        menus.warnCollisions("confirm", named);
        String hint = HintLines.forViewer(spec, "confirm", menus.bedrock(player));

        items[entrySlot] = menus.entries().plainIcon(player, shop.get(), entry);
        for (Map.Entry<ConfirmMenuHolder.Action, Integer> slot : slots.entrySet()) {
            String icon = switch (slot.getKey()) {
                case CONFIRM -> "confirm";
                case PREVIEW -> "preview";
                case CANCEL -> "cancel";
            };
            items[slot.getValue()] = menus.icons().button(spec.icon(icon), "confirm.icons." + icon, tags,
                    slot.getKey() == ConfirmMenuHolder.Action.CONFIRM ? hint : "");
            actions.put(slot.getValue(), slot.getKey());
        }
        ItemStack filler = menus.icons().button(spec.icon("filler"), "confirm.icons.filler", tags);
        for (int i = 0; i < size; i++) {
            if (items[i] == null) {
                items[i] = filler.clone();
            }
        }

        ConfirmMenuHolder holder = new ConfirmMenuHolder(player.getUniqueId(), from.shopId(), entryId, renderedPrice,
                currency.get().id(), from.generation(), from.categoryId(), from.page(), actions, d.clock().millis());
        Inventory inventory = Bukkit.createInventory(holder, size, TextUtil.render(spec.title(), tags));
        holder.attach(inventory);
        inventory.setContents(items);
        player.openInventory(inventory);
        d.sounds().play(player, SoundEvent.CONFIRM);
    }

    /** Preview is offered when there is something to look at: an item grant, or a try-on command. */
    static boolean hasPreview(Entry entry) {
        return !entry.previewCommand().isEmpty()
                || entry.grants().stream().anyMatch(Grant.ItemGrant.class::isInstance);
    }

    private static Component nameOf(Player player, Entry entry) {
        Component name = EntryRenderer.name(player, entry);
        return name == null ? Component.text(entry.id()) : name;
    }
}
