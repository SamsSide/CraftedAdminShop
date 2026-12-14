package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.MenuConfig.IconSpec;
import net.samsside.craftedadminshop.integration.ItemRef;
import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Builds fresh icon stacks for the menus: an ItemsAdder item when it is there, else the configured vanilla fallback.
 * Every stack is new per render, so nothing shown is ever a real item. Main thread (ItemsAdder).
 */
final class IconFactory {

    /** The stand-in for an entry whose icon can't be built; it still carries the entry's name. */
    static final Material ENTRY_FALLBACK = Material.BARRIER;
    /** The stand-in when a menus.yml fallback is a material with no item form. */
    static final Material SPEC_FALLBACK = Material.PAPER;

    private final ItemsAdderSupport itemsAdder;
    private final Logger logger;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();

    IconFactory(ItemsAdderSupport itemsAdder, Logger logger) {
        this.itemsAdder = itemsAdder;
        this.logger = logger;
    }

    /** A menus.yml icon: its ItemsAdder item, else its fallback material. */
    ItemStack fromSpec(IconSpec spec, String where) {
        if (spec.icon() != null && !spec.icon().isBlank()) {
            Optional<ItemRef> ref = ItemRef.parse(spec.icon());
            if (ref.isPresent() && ref.get() instanceof ItemRef.ItemsAdderRef custom) {
                Optional<ItemStack> made = itemsAdder.create(custom.namespacedId(), 1);
                if (made.isPresent()) {
                    return made.get();
                }
            }
        }
        return plain(spec.fallback(), SPEC_FALLBACK, 1, where);
    }

    /**
     * An item reference from a shop file ({@code itemsadder:ns:id} or {@code material:NAME}) or the exact bytes of an
     * item, at {@code amount} (clamped to 1..max stack). Falls back to {@code fallback} when nothing can be built.
     */
    ItemStack fromRef(String ref, byte[] data, int amount, Material fallback, String where) {
        ItemStack base = null;
        if (data != null && data.length > 0) {
            try {
                base = ItemStack.deserializeBytes(data);
            } catch (RuntimeException e) {
                warnOnce("data:" + where, Level.WARNING, where + ": the saved item data does not decode on this "
                        + "server; showing " + fallback + ".", e);
            }
        }
        if (base == null && ref != null && !ref.isBlank()) {
            Optional<ItemRef> parsed = ItemRef.parse(ref);
            if (parsed.isPresent()) {
                switch (parsed.get()) {
                    case ItemRef.ItemsAdderRef custom -> base = itemsAdder.create(custom.namespacedId(), 1).orElse(null);
                    case ItemRef.MaterialRef material -> {
                        if (material.material().isItem()) {
                            base = new ItemStack(material.material());
                        } else {
                            warnOnce("noitem:" + material.material(), Level.WARNING, where + ": "
                                    + material.material() + " has no item form; showing " + fallback + ".", null);
                        }
                    }
                }
            }
        }
        if (base == null || base.getType().isAir()) {
            base = plain(fallback, SPEC_FALLBACK, 1, where);
        }
        base.setAmount(Math.max(1, Math.min(amount, base.getMaxStackSize())));
        return base;
    }

    /** The first {@code item} grant exactly as it would be given (amount clamped to 64), if it builds. */
    Optional<ItemStack> grantItem(Grant.ItemGrant grant, String where) {
        ItemStack base = null;
        if (grant.hasData()) {
            try {
                base = ItemStack.deserializeBytes(grant.itemData());
            } catch (RuntimeException e) {
                warnOnce("data:" + where, Level.WARNING, where + ": the item-data does not decode on this server.", e);
            }
        } else {
            Optional<ItemRef> parsed = ItemRef.parse(grant.itemRef());
            if (parsed.isPresent()) {
                base = switch (parsed.get()) {
                    case ItemRef.ItemsAdderRef custom -> itemsAdder.create(custom.namespacedId(), 1).orElse(null);
                    case ItemRef.MaterialRef material ->
                            material.material().isItem() ? new ItemStack(material.material()) : null;
                };
            }
        }
        if (base == null || base.getType().isAir()) {
            return Optional.empty();
        }
        base.setAmount(Math.max(1, Math.min(Math.min(grant.amount(), 64), base.getMaxStackSize())));
        return Optional.of(base);
    }

    /** A menus.yml button: its icon dressed with its name and lore, filled with {@code tags}; no hint line. */
    ItemStack button(IconSpec look, String where, TagResolver tags) {
        return button(look, where, tags, "");
    }

    /**
     * As {@link #button(IconSpec, String, TagResolver)}, with {@code <hint>} lore lines filled with the viewer's
     * {@code hint} (dropped when it is empty).
     */
    ItemStack button(IconSpec look, String where, TagResolver tags, String hint) {
        List<Component> lore = new ArrayList<>();
        for (String line : HintLines.expand(look.lore(), hint)) {
            lore.add(TextUtil.render(line, tags));
        }
        return dress(fromSpec(look, "menus.yml " + where), TextUtil.render(look.name(), tags), lore);
    }

    /**
     * Sets the name (when not null) and lore, each line not italic. A null name keeps the item's own name (an
     * {@code icon-data} item with its own name and no entry name).
     */
    static ItemStack dress(ItemStack stack, Component name, List<Component> lore) {
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }
        if (name != null) {
            meta.displayName(plainStyle(name));
        }
        List<Component> lines = new ArrayList<>(lore.size());
        for (Component line : lore) {
            lines.add(plainStyle(line));
        }
        meta.lore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    /** Glints the stack (the selected category tab). */
    static void glint(ItemStack stack) {
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setEnchantmentGlintOverride(true);
            stack.setItemMeta(meta);
        }
    }

    static Component plainStyle(Component line) {
        return line.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private ItemStack plain(Material wanted, Material standIn, int amount, String where) {
        Material material = wanted;
        if (material == null || material.isAir() || !material.isItem()) {
            warnOnce("noitem:" + wanted, Level.WARNING, where + ": fallback " + wanted
                    + " has no item form; showing " + standIn + ".", null);
            material = standIn;
        }
        return new ItemStack(material, Math.max(1, amount));
    }

    private void warnOnce(String key, Level level, String message, Throwable error) {
        if (warned.add(key)) {
            if (error == null) {
                logger.log(level, message);
            } else {
                logger.log(level, message, error);
            }
        }
    }
}
