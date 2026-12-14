package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.MenuConfig.IconSpec;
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
 * Draws the shop menu (spec §7.1) for one viewer: category tabs or the info button in row 0, the entries in columns
 * 1–7 filled from the top left, the bottom row's buttons centred, filler everywhere else. Main thread.
 */
final class ShopMenu {

    /** Default info slot (menus.yml {@code shop.slots.info}). */
    static final int DEFAULT_INFO_SLOT = 4;

    private final ShopMenus menus;

    ShopMenu(ShopMenus menus) {
        this.menus = menus;
    }

    /**
     * Shows the shop. Redraws {@code reuse} in place when it is the player's open menu and the size and title are
     * unchanged; otherwise opens a new inventory. Never call from inside a click handler.
     */
    ShopMenuHolder show(Player player, Shop shop, String categoryId, int page, ShopMenuHolder reuse) {
        ShopMenus.Deps d = menus.deps();
        Settings settings = d.settings().get();
        Messages messages = d.messages().get();
        MenuSpec spec = d.menus().get().shop();
        boolean bedrock = menus.bedrock(player);
        int generation = d.catalog().generation();

        List<Entry> visible = new ArrayList<>();
        for (Entry entry : shop.entriesIn(categoryId)) {
            if (menus.entries().visible(player, entry)) {
                visible.add(entry);
            }
        }
        List<Category> categories = shop.categories();
        if (categories.size() > ShopLayout.MAX_CATEGORIES) {
            menus.warnOnce("tabs:" + shop.id(), "Shop " + shop.id() + " has " + categories.size()
                    + " categories; only the first " + ShopLayout.MAX_CATEGORIES + " get a tab.");
        }
        int configuredInfo = spec.slots().getOrDefault("info", DEFAULT_INFO_SLOT);
        ShopLayout layout = ShopLayout.of(visible.size(), page, categories.size(), configuredInfo);
        int size = layout.rows() * 9;

        Optional<CurrencyDef> currency = settings.currency(shop.currencyId());
        Component balance = currency
                .map(c -> TextUtil.render(d.currencies().format(player, c, d.currencies().balanceNow(player, c))))
                .orElse(Component.empty());
        Component shopTitle = TextUtil.render(PlaceholderText.apply(player, shop.title()));
        Component categoryName = shop.category(categoryId)
                .map(c -> TextUtil.render(PlaceholderText.apply(player, c.name()))).orElse(Component.empty());
        // <category-name> is the shown category everywhere but on a tab (its own name), so it is added last
        TagResolver frame = TagResolver.resolver(Placeholder.component("shop-title", shopTitle),
                Placeholder.component("balance", balance),
                Placeholder.unparsed("page", Integer.toString(layout.page() + 1)),
                Placeholder.unparsed("pages", Integer.toString(layout.pages())));
        TagResolver common = TagResolver.resolver(frame, Placeholder.component("category-name", categoryName));
        Component title = TextUtil.render(spec.title(), common);

        ItemStack[] items = new ItemStack[size];
        Map<Integer, ShopMenuHolder.Action> actions = new HashMap<>();

        // row 0: tabs, or the info button
        if (layout.infoSlot() >= 0) {
            int slot = menus.slot(spec, "info", DEFAULT_INFO_SLOT, size);
            items[slot] = info(player, shop, spec, common);
            if (ShopLayout.contentSlots(layout.rows() - 2).contains(slot) || slot >= size - 9) {
                menus.warnOnce("collide:shop:info:" + slot, "menus.yml shop.slots.info " + slot
                        + " lies in the entry area or the button row, which cover it. Put it in the top row.");
            }
        }
        for (int i = 0; i < layout.categorySlots().size(); i++) {
            Category category = categories.get(i);
            boolean selected = category.id().equals(categoryId);
            items[layout.categorySlots().get(i)] = tab(player, bedrock, category, selected, spec, frame);
            if (!selected) {
                actions.put(layout.categorySlots().get(i), new ShopMenuHolder.Tab(category.id()));
            }
        }

        // the entries of this page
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
                case INFO -> items[slot] = menus.icons().button(spec.icon("balance"), "shop.icons.balance", common);
                case CLOSE -> {
                    items[slot] = menus.icons().button(spec.icon("close"), "shop.icons.close", common);
                    actions.put(slot, new ShopMenuHolder.Close());
                }
            }
        }

        // filler in every slot left
        ItemStack filler = menus.icons().button(spec.icon("filler"), "shop.icons.filler", common);
        for (int slot = 0; slot < size; slot++) {
            if (items[slot] == null) {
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

    private ItemStack info(Player player, Shop shop, MenuSpec spec, TagResolver common) {
        IconSpec look = spec.icon("info");
        ItemStack stack = shop.iconRef() == null || shop.iconRef().isBlank()
                ? menus.icons().fromSpec(look, "menus.yml shop.icons.info")
                : menus.icons().fromRef(shop.iconRef(), null, 1, look.fallback(), "Shop " + shop.id() + " icon");
        List<Component> lore = new ArrayList<>();
        for (String line : look.lore()) {
            if (line.trim().equals("<description>")) {
                for (String description : shop.description()) {
                    lore.add(TextUtil.render(PlaceholderText.apply(player, description)));
                }
            } else {
                lore.add(TextUtil.render(line, common));
            }
        }
        return IconFactory.dress(stack, TextUtil.render(look.name(), common), lore);
    }

    private ItemStack tab(Player player, boolean bedrock, Category category, boolean selected, MenuSpec spec,
                          TagResolver frame) {
        IconSpec look = spec.icon("category");
        ItemStack stack = category.iconRef() == null || category.iconRef().isBlank()
                ? menus.icons().fromSpec(look, "menus.yml shop.icons.category")
                : menus.icons().fromRef(category.iconRef(), null, 1, look.fallback(),
                "Category " + category.id() + " icon");
        TagResolver tags = TagResolver.resolver(frame, Placeholder.component("category-name",
                TextUtil.render(PlaceholderText.apply(player, category.name()))));
        List<Component> lore = new ArrayList<>();
        for (String line : look.lore()) {
            lore.add(TextUtil.render(line, tags));
        }
        String state = selected ? spec.lines().getOrDefault("category-selected", "")
                : HintLines.forViewer(spec, "category-other", bedrock);
        if (!state.isEmpty()) {
            lore.add(TextUtil.render(state, tags));
        }
        IconFactory.dress(stack, TextUtil.render(look.name(), tags), lore);
        if (selected) {
            IconFactory.glint(stack);
        }
        return stack;
    }
}
