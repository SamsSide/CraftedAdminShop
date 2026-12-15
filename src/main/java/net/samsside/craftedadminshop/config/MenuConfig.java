package net.samsside.craftedadminshop.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The validated form of {@code menus.yml}: titles, slots, icons, entry state blocks and hint lines for the
 * shared menus ({@code picker}, {@code shop}, {@code confirm}, {@code preview}). Texts are raw MiniMessage /
 * legacy templates; the menu code renders them with its own placeholders.
 *
 * <p>Anything missing or invalid in the admin's file falls back to the bundled copy, so every menu and
 * icon always exists.
 */
public record MenuConfig(Map<String, MenuSpec> menus) {

    public static final String PICKER = "picker";
    public static final String SHOP = "shop";
    public static final String CONFIRM = "confirm";
    public static final String PREVIEW = "preview";

    /**
     * One button or filler.
     *
     * @param icon     {@code itemsadder:<ns:id>} or "" (none)
     * @param fallback vanilla material when ItemsAdder or the item is missing
     * @param name     name template
     * @param lore     lore templates
     */
    public record IconSpec(String icon, Material fallback, String name, List<String> lore) {
    }

    /**
     * A hint line, by viewer. An empty string means no hint line.
     */
    public record HintSpec(String java, String bedrock) {

        public String forViewer(boolean bedrockViewer) {
            return bedrockViewer ? bedrock : java;
        }
    }

    /**
     * An entry state block (available, owned, cant-afford, limit, sold-out, locked, unavailable).
     *
     * @param iconOverride replaces the entry's icon in this state (only {@code locked} sets it)
     * @param lore         lore templates appended after the entry's own lore
     * @param hint         name of a {@link MenuSpec#hints()} entry, or "" for none
     */
    public record StateSpec(Optional<IconSpec> iconOverride, List<String> lore, String hint) {
    }

    /**
     * One menu.
     *
     * @param id     picker, shop, confirm or preview
     * @param title  title template
     * @param categoryTitle title template of a category's page ({@code shop} only, else "")
     * @param rows   fixed row count, or 0 when the menu sizes itself (shop)
     * @param slots  named slot numbers (info, entry, confirm, preview, cancel, item)
     * @param icons  named icons
     * @param lines  named single-line templates (shop only)
     * @param hints  named hint lines (shop only)
     * @param states entry state blocks (shop only)
     */
    public record MenuSpec(String id, String title, String categoryTitle, int rows, Map<String, Integer> slots,
                           Map<String, IconSpec> icons, Map<String, String> lines,
                           Map<String, HintSpec> hints, Map<String, StateSpec> states) {

        public MenuSpec {
            slots = Map.copyOf(slots);
            icons = Map.copyOf(icons);
            lines = Map.copyOf(lines);
            hints = Map.copyOf(hints);
            states = Map.copyOf(states);
        }

        /** The icon named {@code name}. Every icon listed in the bundled menus.yml exists. */
        public IconSpec icon(String name) {
            IconSpec spec = icons.get(name);
            if (spec == null) {
                throw new IllegalArgumentException("menus.yml has no icon '" + name + "' in menu " + id);
            }
            return spec;
        }

        public int slot(String name) {
            Integer slot = slots.get(name);
            if (slot == null) {
                throw new IllegalArgumentException("menus.yml has no slot '" + name + "' in menu " + id);
            }
            return slot;
        }
    }

    public MenuConfig {
        menus = Collections.unmodifiableMap(new LinkedHashMap<>(menus));
    }

    public MenuSpec menu(String id) {
        MenuSpec spec = menus.get(id);
        if (spec == null) {
            throw new IllegalArgumentException("Unknown menu '" + id + "'");
        }
        return spec;
    }

    public MenuSpec picker() {
        return menu(PICKER);
    }

    public MenuSpec shop() {
        return menu(SHOP);
    }

    public MenuSpec confirm() {
        return menu(CONFIRM);
    }

    public MenuSpec preview() {
        return menu(PREVIEW);
    }

    /**
     * Parses {@code menus.yml}.
     *
     * @param user    the admin's merged file
     * @param bundled the pristine jar copy, used for anything missing or invalid in {@code user}
     * @param warn    receives one message per bad value
     */
    public static MenuConfig from(YamlConfiguration user, YamlConfiguration bundled, Consumer<String> warn) {
        Map<String, MenuSpec> menus = new LinkedHashMap<>();
        for (String id : List.of(PICKER, SHOP, CONFIRM, PREVIEW)) {
            menus.put(id, parseMenu(id, user, bundled, warn));
        }
        return new MenuConfig(menus);
    }

    private static MenuSpec parseMenu(String id, YamlConfiguration user, YamlConfiguration bundled,
                                      Consumer<String> warn) {
        ConfigurationSection mine = user.getConfigurationSection(id);
        ConfigurationSection base = bundled.getConfigurationSection(id);
        if (base == null) {
            throw new IllegalStateException("Bundled menus.yml has no '" + id + "' section");
        }

        String title = text(mine, base, "title", id + ".title", warn);
        String categoryTitle = base.isSet("category-title")
                ? text(mine, base, "category-title", id + ".category-title", warn) : "";
        int rows = 0;
        if (base.isSet("rows")) {
            rows = rows(mine, base, id, warn);
        }

        Map<String, Integer> slots = new LinkedHashMap<>();
        for (String name : base.getConfigurationSection("slots") == null
                ? List.<String>of() : base.getConfigurationSection("slots").getKeys(false)) {
            slots.put(name, slot(mine, base, name, id, warn));
        }

        Map<String, IconSpec> icons = new LinkedHashMap<>();
        ConfigurationSection baseIcons = base.getConfigurationSection("icons");
        if (baseIcons != null) {
            for (String name : baseIcons.getKeys(false)) {
                icons.put(name, icon(sub(mine, "icons." + name), baseIcons.getConfigurationSection(name),
                        id + ".icons." + name, warn));
            }
        }

        Map<String, String> lines = new LinkedHashMap<>();
        ConfigurationSection baseLines = base.getConfigurationSection("lines");
        if (baseLines != null) {
            for (String name : baseLines.getKeys(false)) {
                lines.put(name, text(mine, base, "lines." + name, id + ".lines." + name, warn));
            }
        }

        Map<String, HintSpec> hints = new LinkedHashMap<>();
        ConfigurationSection baseHints = base.getConfigurationSection("hints");
        if (baseHints != null) {
            for (String name : baseHints.getKeys(false)) {
                ConfigurationSection mineHint = sub(mine, "hints." + name);
                hints.put(name, new HintSpec(
                        optionalText(mineHint, baseHints.getConfigurationSection(name), "java"),
                        optionalText(mineHint, baseHints.getConfigurationSection(name), "bedrock")));
            }
        }

        Map<String, StateSpec> states = new LinkedHashMap<>();
        ConfigurationSection baseStates = base.getConfigurationSection("states");
        if (baseStates != null) {
            for (String name : baseStates.getKeys(false)) {
                ConfigurationSection baseState = baseStates.getConfigurationSection(name);
                ConfigurationSection mineState = sub(mine, "states." + name);
                String where = id + ".states." + name;
                Optional<IconSpec> override = Optional.empty();
                if (baseState.isSet("icon")) {
                    IconSpec spec = icon(mineState, baseState, where, warn);
                    override = Optional.of(new IconSpec(spec.icon(), spec.fallback(), "", List.of()));
                }
                List<String> lore = stringList(mineState, baseState, "lore");
                String hint = optionalText(mineState, baseState, "hint");
                if (!hint.isEmpty() && !hints.containsKey(hint)) {
                    warn.accept(where + ".hint '" + hint + "' is not one of " + hints.keySet()
                            + "; no hint line.");
                    hint = "";
                }
                states.put(name, new StateSpec(override, lore, hint));
            }
        }
        return new MenuSpec(id, title, categoryTitle, rows, slots, icons, lines, hints, states);
    }

    private static ConfigurationSection sub(ConfigurationSection parent, String path) {
        return parent == null ? null : parent.getConfigurationSection(path);
    }

    /** A required string: the admin's value, else the bundled one. */
    private static String text(ConfigurationSection mine, ConfigurationSection base, String path, String where,
                               Consumer<String> warn) {
        if (mine != null && mine.isString(path)) {
            return mine.getString(path, "");
        }
        if (mine != null && mine.isSet(path)) {
            warn.accept("menus.yml " + where + " is not text; using the default.");
        }
        return base.getString(path, "");
    }

    /** A string that may legitimately be empty. */
    private static String optionalText(ConfigurationSection mine, ConfigurationSection base, String path) {
        if (mine != null && mine.isString(path)) {
            return mine.getString(path, "");
        }
        return base == null ? "" : base.getString(path, "");
    }

    private static List<String> stringList(ConfigurationSection mine, ConfigurationSection base, String path) {
        if (mine != null && mine.isList(path)) {
            return List.copyOf(mine.getStringList(path));
        }
        return List.copyOf(base.getStringList(path));
    }

    private static int rows(ConfigurationSection mine, ConfigurationSection base, String id, Consumer<String> warn) {
        int def = base.getInt("rows", 3);
        if (mine == null || !mine.isSet("rows")) {
            return def;
        }
        int value = mine.getInt("rows", def);
        if (value < 1 || value > 6) {
            warn.accept("menus.yml " + id + ".rows " + value + " must be 1..6; using " + def + ".");
            return def;
        }
        return value;
    }

    private static int slot(ConfigurationSection mine, ConfigurationSection base, String name, String id,
                            Consumer<String> warn) {
        int def = base.getInt("slots." + name);
        if (mine == null || !mine.isSet("slots." + name)) {
            return def;
        }
        int value = mine.getInt("slots." + name, def);
        if (value < 0 || value > 53) {
            warn.accept("menus.yml " + id + ".slots." + name + " " + value + " must be 0..53; using " + def + ".");
            return def;
        }
        return value;
    }

    private static IconSpec icon(ConfigurationSection mine, ConfigurationSection base, String where,
                                 Consumer<String> warn) {
        String icon = optionalText(mine, base, "icon").trim();
        if (!icon.isEmpty() && !icon.regionMatches(true, 0, "itemsadder:", 0, "itemsadder:".length())) {
            warn.accept("menus.yml " + where + ".icon '" + icon + "' must be itemsadder:<namespace:id> or empty; "
                    + "using the default.");
            icon = base.getString("icon", "").trim();
        }
        Material fallback = material(mine == null ? null : mine.getString("fallback"));
        if (fallback == null) {
            if (mine != null && mine.isSet("fallback")) {
                warn.accept("menus.yml " + where + ".fallback '" + mine.getString("fallback")
                        + "' is not a material; using the default.");
            }
            fallback = material(base.getString("fallback"));
        }
        if (fallback == null) {
            fallback = Material.PAPER;
        }
        return new IconSpec(icon, fallback, text(mine, base, "name", where + ".name", warn),
                stringList(mine, base, "lore"));
    }

    private static Material material(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return Material.getMaterial(name.trim().toUpperCase(Locale.ROOT));
    }
}
