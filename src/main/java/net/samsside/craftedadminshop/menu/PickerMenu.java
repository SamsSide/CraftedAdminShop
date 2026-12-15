package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.integration.PlaceholderText;
import net.samsside.craftedadminshop.shop.Category;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Draws the category picker of a shop with two or more categories (spec 2.1 §2.2), the old DeluxeMenus cosmetic shop
 * shape: the shop info in the top row, the category buttons centred in columns 1–7, close in the middle of the bottom
 * row, filler only in the top and bottom rows. Main thread.
 */
final class PickerMenu {

    /** Default info slot (menus.yml {@code picker.slots.info}). */
    static final int DEFAULT_INFO_SLOT = 4;

    private final ShopMenus menus;

    PickerMenu(ShopMenus menus) {
        this.menus = menus;
    }

    /**
     * Shows the picker. Redraws {@code reuse} in place when it is the player's open menu and the size and title are
     * unchanged; otherwise opens a new inventory. Never call from inside a click handler.
     */
    PickerMenuHolder show(Player player, Shop shop, PickerMenuHolder reuse) {
        ShopMenus.Deps d = menus.deps();
        MenuSpec spec = d.menus().get().picker();
        int generation = d.catalog().generation();
        List<Category> categories = shop.categories();
        if (categories.size() > PickerLayout.MAX_CATEGORIES) {
            menus.warnOnce("picker:" + shop.id(), "Shop " + shop.id() + " has " + categories.size()
                    + " categories; the picker shows the first " + PickerLayout.MAX_CATEGORIES + ".");
        }
        int configuredInfo = spec.slots().getOrDefault("info", DEFAULT_INFO_SLOT);
        PickerLayout layout = PickerLayout.of(categories.size(), configuredInfo);
        int size = layout.rows() * 9;

        Component shopTitle = TextUtil.render(PlaceholderText.apply(player, shop.title()));
        TagResolver common = TagResolver.resolver(Placeholder.component("shop-title", shopTitle),
                Placeholder.component("balance", menus.balance(player, shop)));
        Component title = TextUtil.render(spec.title(), common);

        ItemStack[] items = new ItemStack[size];
        Map<Integer, PickerMenuHolder.Action> actions = new HashMap<>();

        int infoSlot = menus.slot(spec, "info", DEFAULT_INFO_SLOT, size);
        if (infoSlot >= 9) {
            menus.warnOnce("collide:picker:info:" + infoSlot, "menus.yml picker.slots.info " + infoSlot
                    + " is not in the top row; the categories or close cover it. Put it in the top row (0-8).");
        }
        items[infoSlot] = menus.shopInfo(player, shop, spec.icon("info"), "picker.icons.info", common);

        String hint = HintLines.forViewer(spec, "category", menus.bedrock(player));
        for (int i = 0; i < layout.categorySlots().size(); i++) {
            Category category = categories.get(i);
            int slot = layout.categorySlots().get(i);
            Component name = TextUtil.render(PlaceholderText.apply(player, category.name()));
            TagResolver tags = TagResolver.resolver(common, Placeholder.component("category-name", name),
                    Placeholder.unparsed("count", Integer.toString(visibleCount(player, shop, category))));
            items[slot] = menus.categoryIcon(player, category, spec.icon("category"), "picker.icons.category", tags,
                    hint);
            actions.put(slot, new PickerMenuHolder.Open(category.id()));
        }

        items[layout.closeSlot()] = menus.icons().button(spec.icon("close"), "picker.icons.close", common);
        actions.put(layout.closeSlot(), new PickerMenuHolder.Close());

        ItemStack filler = menus.icons().button(spec.icon("filler"), "picker.icons.filler", common);
        for (int slot = 0; slot < size; slot++) {
            if (items[slot] == null && ShopLayout.frame(slot, layout.rows())) {
                items[slot] = filler.clone();
            }
        }

        PickerMenuHolder holder;
        Inventory inventory;
        boolean reopen;
        if (reuse != null && menus.openHolder(player) == reuse && reuse.shopId().equals(shop.id())
                && reuse.getInventory().getSize() == size && Objects.equals(reuse.renderedTitle(), title)) {
            holder = reuse;
            inventory = reuse.getInventory();
            reopen = false;
        } else {
            holder = new PickerMenuHolder(player.getUniqueId(), shop.id(), generation, d.clock().millis());
            inventory = Bukkit.createInventory(holder, size, title);
            holder.attach(inventory);
            reopen = true;
        }
        holder.rendered(generation, title, actions);
        inventory.setContents(items);
        if (reopen) {
            player.openInventory(inventory);
        }
        return holder;
    }

    private int visibleCount(Player player, Shop shop, Category category) {
        int count = 0;
        for (Entry entry : shop.entriesIn(category.id())) {
            if (menus.entries().visible(player, entry)) {
                count++;
            }
        }
        return count;
    }
}
