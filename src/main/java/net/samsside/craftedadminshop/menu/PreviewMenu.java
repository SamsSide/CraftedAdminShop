package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.purchase.CommandSafety;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;

/**
 * Draws the preview screen (spec §7.3): the first item grant exactly as it would be given (amount clamped to 64),
 * else the entry icon with its own lore, in slot 13; in the bottom row, centred, back and (with a preview-command)
 * "Try it on", which runs that command as the console and closes the menu. Main thread.
 */
final class PreviewMenu {

    static final int DEFAULT_ITEM = 13;

    private final ShopMenus menus;

    PreviewMenu(ShopMenus menus) {
        this.menus = menus;
    }

    /** Opens the preview of the entry, with the CLICK sound. Never from inside a click handler. */
    void open(Player player, String shopId, String entryId, String categoryId, int page, int generation) {
        ShopMenus.Deps d = menus.deps();
        Optional<Shop> shop = d.catalog().shop(shopId);
        Optional<Entry> found = shop.flatMap(s -> s.entry(entryId));
        if (found.isEmpty()) {
            menus.showShop(player, shopId, categoryId, page, null);
            return;
        }
        Entry entry = found.get();
        MenuSpec spec = d.menus().get().preview();
        int rows = menus.fixedRows(spec);
        int size = rows * 9;
        TagResolver tags = TagResolver.resolver(Placeholder.component("item", nameOf(player, entry)));

        ItemStack[] items = new ItemStack[size];
        Map<Integer, PreviewMenuHolder.Action> actions = new HashMap<>();
        int itemSlot = menus.slot(spec, "item", DEFAULT_ITEM, size);
        items[itemSlot] = shown(player, shop.get(), entry);

        List<PreviewMenuHolder.Action> buttons = new ArrayList<>();
        buttons.add(PreviewMenuHolder.Action.BACK);
        if (!entry.previewCommand().isEmpty()) {
            buttons.add(PreviewMenuHolder.Action.TRY_ON);
        }
        List<Integer> slots = ShopLayout.centredRow(rows - 1, buttons.size());
        Map<String, Integer> named = new LinkedHashMap<>();
        named.put("item", itemSlot);
        for (int i = 0; i < buttons.size(); i++) {
            named.put(buttons.get(i) == PreviewMenuHolder.Action.BACK ? "back" : "try-on", slots.get(i));
        }
        menus.warnCollisions("preview", named);
        for (int i = 0; i < buttons.size(); i++) {
            String icon = buttons.get(i) == PreviewMenuHolder.Action.BACK ? "back" : "try-on";
            items[slots.get(i)] = menus.icons().button(spec.icon(icon), "preview.icons." + icon, tags);
            actions.put(slots.get(i), buttons.get(i));
        }
        ItemStack filler = menus.icons().button(spec.icon("filler"), "preview.icons.filler", tags);
        for (int i = 0; i < size; i++) {
            if (items[i] == null) {
                items[i] = filler.clone();
            }
        }

        PreviewMenuHolder holder = new PreviewMenuHolder(player.getUniqueId(), shopId, entryId, generation,
                categoryId, page, actions, d.clock().millis());
        Inventory inventory = Bukkit.createInventory(holder, size, TextUtil.render(spec.title(), tags));
        holder.attach(inventory);
        inventory.setContents(items);
        player.openInventory(inventory);
        d.sounds().play(player, SoundEvent.CLICK);
    }

    /**
     * "Try it on": the entry's preview-command as the console with {@code {player}} filled in, then the menu closes.
     * A name that is not safe for a command, or a failing command, does nothing for the player and is logged once.
     */
    void tryOn(Player player, PreviewMenuHolder holder) {
        Optional<Entry> entry = menus.deps().catalog().entry(holder.shopId(), holder.entryId());
        if (entry.isEmpty() || entry.get().previewCommand().isEmpty()) {
            return;
        }
        String key = holder.shopId() + "/" + holder.entryId();
        String command;
        try {
            command = CommandSafety.fill(entry.get().previewCommand(), player.getName(), player.getUniqueId());
        } catch (IllegalArgumentException unsafe) {
            menus.warnOnce("tryon-name:" + key + ":" + player.getUniqueId(), "Try-on for " + key + " skipped: "
                    + "the player name '" + player.getName() + "' is not safe to put in a command.");
            return;
        }
        player.closeInventory();
        try {
            if (!Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)) {
                menus.warnOnce("tryon-unknown:" + key, "Try-on for " + key + ": the console did not know the "
                        + "command '" + command + "'.");
            }
        } catch (RuntimeException e) {
            menus.logger().log(Level.SEVERE, "Try-on for " + key + " failed running '" + command + "'", e);
        }
    }

    private ItemStack shown(Player player, Shop shop, Entry entry) {
        for (Grant grant : entry.grants()) {
            if (grant instanceof Grant.ItemGrant item) {
                Optional<ItemStack> given = menus.icons().grantItem(item,
                        "Shop " + shop.id() + " entry " + entry.id() + " item grant");
                if (given.isPresent()) {
                    return given.get();
                }
                break;
            }
        }
        return menus.entries().plainIcon(player, shop, entry);
    }

    private static Component nameOf(Player player, Entry entry) {
        Component name = EntryRenderer.name(player, entry);
        return name == null ? Component.text(entry.id()) : name;
    }
}
