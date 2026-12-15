package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.PlaceholderText;
import net.samsside.craftedadminshop.menu.ShopLayout.Button;
import net.samsside.craftedadminshop.shop.Category;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Draws a shop's item menu (spec 2.1 §2.3) for one viewer: the info button in the top row (the shop's, or on a
 * category's page the category's), the entries in columns 1–7 filled from the top left, the bottom row's buttons
 * centred (previous, back to the categories, close, next), filler only in the top and bottom rows. The entry rows are
 * left empty around the entries. Main thread.
 */
final class ShopMenu {

    /** Default info slot (menus.yml {@code shop.slots.info}). */
    static final int DEFAULT_INFO_SLOT = 4;

    private final ShopMenus menus;

    ShopMenu(ShopMenus menus) {
        this.menus = menus;
    }

    /**
     * Shows the shop (no categories, {@code categoryId} "") or one category's page. Redraws {@code reuse} in place
     * when it is the player's open menu and the size and title are unchanged; otherwise opens a new inventory. Never
     * call from inside a click handler.
     */
    ShopMenuHolder show(Player player, Shop shop, String categoryId, int page, ShopMenuHolder reuse) {
        ShopMenus.Deps d = menus.deps();
        Settings settings = d.settings().get();
        Messages messages = d.messages().get();
        MenuSpec spec = d.menus().get().shop();
        int generation = d.catalog().generation();

        List<Entry> visible = new ArrayList<>();
        for (Entry entry : shop.entriesIn(categoryId)) {
            if (menus.entries().visible(player, entry)) {
                visible.add(entry);
            }
        }
        boolean back = ShopMenus.hasPicker(shop);
        int configuredInfo = spec.slots().getOrDefault("info", DEFAULT_INFO_SLOT);
        ShopLayout layout = ShopLayout.of(visible.size(), page, back, configuredInfo);
        int size = layout.rows() * 9;

        Component balance = menus.balance(player, shop);
        Component shopTitle = TextUtil.render(PlaceholderText.apply(player, shop.title()));
        Optional<Category> category = shop.category(categoryId);
        Component categoryName = category
                .map(c -> TextUtil.render(PlaceholderText.apply(player, c.name()))).orElse(Component.empty());
        TagResolver common = TagResolver.resolver(Placeholder.component("shop-title", shopTitle),
                Placeholder.component("balance", balance),
                Placeholder.component("category-name", categoryName),
                Placeholder.unparsed("category-text", PlainTextComponentSerializer.plainText().serialize(categoryName)),
                Placeholder.unparsed("page", Integer.toString(layout.page() + 1)),
                Placeholder.unparsed("pages", Integer.toString(layout.pages())));
        String titleTemplate = category.isPresent() && !spec.categoryTitle().isEmpty()
                ? spec.categoryTitle() : spec.title();
        Component title = TextUtil.render(titleTemplate, common);

        ItemStack[] items = new ItemStack[size];
        Map<Integer, ShopMenuHolder.Action> actions = new HashMap<>();

        // top row: the info button
        int infoSlot = menus.slot(spec, "info", DEFAULT_INFO_SLOT, size);
        if (infoSlot >= 9) {
            menus.warnOnce("collide:shop:info:" + infoSlot, "menus.yml shop.slots.info " + infoSlot
                    + " is not in the top row; the entries or the buttons cover it. Put it in the top row (0-8).");
        }
        items[infoSlot] = category.isPresent()
                ? menus.categoryIcon(player, category.get(), spec.icon("category-info"), "shop.icons.category-info",
                common, "")
                : menus.shopInfo(player, shop, spec.icon("info"), "shop.icons.info", common);

        // the entries of this page
        boolean bedrock = menus.bedrock(player);
        for (int i = 0; i < layout.entrySlots().size(); i++) {
            Entry entry = visible.get(layout.firstIndex() + i);
            int slot = layout.entrySlots().get(i);
            EntryRenderer.Facts facts = menus.entries().facts(player, shop, entry, settings);
            items[slot] = menus.entries().icon(player, bedrock, shop, entry, facts, spec, messages);
            actions.put(slot, new ShopMenuHolder.Buy(entry.id(), entry.price(),
                    facts.state() == EntryRenderer.State.OWNED));
        }

        // the bottom row
        for (Map.Entry<Button, Integer> button : layout.bottom().entrySet()) {
            int slot = button.getValue();
            switch (button.getKey()) {
                case PREV -> {
                    items[slot] = menus.icons().button(spec.icon("prev"), "shop.icons.prev", common);
                    if (layout.page() > 0) {
                        actions.put(slot, new ShopMenuHolder.Prev(layout.page() - 1));
                    }
                }
                case NEXT -> {
                    items[slot] = menus.icons().button(spec.icon("next"), "shop.icons.next", common);
                    if (layout.page() < layout.pages() - 1) {
                        actions.put(slot, new ShopMenuHolder.Next(layout.page() + 1));
                    }
                }
                case BACK -> {
                    items[slot] = menus.icons().button(spec.icon("back"), "shop.icons.back", common);
                    actions.put(slot, new ShopMenuHolder.Back());
                }
                case CLOSE -> {
                    items[slot] = menus.icons().button(spec.icon("close"), "shop.icons.close", common);
                    actions.put(slot, new ShopMenuHolder.Close());
                }
            }
        }

        // filler in the top and bottom rows only: the entry rows stay empty where more items could go
        ItemStack filler = menus.icons().button(spec.icon("filler"), "shop.icons.filler", common);
        for (int slot = 0; slot < size; slot++) {
            if (items[slot] == null && ShopLayout.frame(slot, layout.rows())) {
                items[slot] = filler.clone();
            }
        }

        ShopMenuHolder holder;
        Inventory inventory;
        boolean reopen;
        if (reuse != null && menus.openHolder(player) == reuse && reuse.shopId().equals(shop.id())
                && reuse.getInventory().getSize() == size && Objects.equals(reuse.renderedTitle(), title)) {
            holder = reuse;
            inventory = reuse.getInventory();
            reopen = false;
        } else {
            holder = new ShopMenuHolder(player.getUniqueId(), shop.id(), categoryId, layout.page(), generation,
                    d.clock().millis());
            inventory = Bukkit.createInventory(holder, size, title);
            holder.attach(inventory);
            reopen = true;
        }
        holder.rendered(categoryId, layout.page(), generation, title, actions);
        inventory.setContents(items);
        if (reopen) {
            player.openInventory(inventory);
        }
        return holder;
    }
}
