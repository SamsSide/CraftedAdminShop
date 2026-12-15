package net.samsside.craftedadminshop.config;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuConfigTest {

    private final List<String> warnings = new ArrayList<>();

    private MenuConfig parse(String adminYaml) throws Exception {
        YamlConfiguration admin = new YamlConfiguration();
        admin.loadFromString(adminYaml);
        return MenuConfig.from(admin, ConfigMerger.loadBundled("menus.yml"), warnings::add);
    }

    @Test
    void bundledMenusMatchTheSpecIconsAndHints() throws Exception {
        MenuConfig m = parse("");

        assertTrue(warnings.isEmpty(), warnings.toString());
        MenuConfig.MenuSpec shop = m.shop();
        assertEquals("itemsadder:craftedui:filler_gray", shop.icon("filler").icon());
        assertEquals(Material.GRAY_STAINED_GLASS_PANE, shop.icon("filler").fallback());
        assertEquals("itemsadder:craftedui:btn_prev", shop.icon("prev").icon());
        assertEquals(Material.ARROW, shop.icon("next").fallback());
        assertEquals(Material.BARRIER, shop.icon("close").fallback());
        assertEquals(Material.ARROW, shop.icon("back").fallback());
        assertEquals("<dark_gray><category-text>", shop.categoryTitle());
        for (String state : shop.states().keySet()) {
            for (String line : shop.states().get(state).lore()) {
                assertFalse(line.contains("You need"), state + " must not say what the player lacks: " + line);
            }
        }
        assertTrue(shop.states().get("available").lore().contains("<gray>Price: <price>"));
        assertTrue(shop.states().get("cant-afford").lore().contains("<gray>Price: <price>"));

        MenuConfig.MenuSpec picker = m.picker();
        assertEquals(4, picker.slot("info"));
        assertEquals(Material.BARRIER, picker.icon("close").fallback());
        assertEquals("<gray>Tap to open", picker.hints().get("category").bedrock());
        assertEquals("", picker.categoryTitle());
        assertEquals(4, shop.slot("info"));
        assertEquals(0, shop.rows(), "the shop sizes itself");

        MenuConfig.StateSpec locked = shop.states().get("locked");
        assertEquals("itemsadder:craftedui:state_locked", locked.iconOverride().orElseThrow().icon());
        assertEquals(Material.GRAY_DYE, locked.iconOverride().orElseThrow().fallback());
        assertEquals(List.of("available", "owned", "cant-afford", "limit", "sold-out", "locked", "unavailable"),
                List.copyOf(shop.states().keySet().stream().sorted(java.util.Comparator.comparingInt(
                        List.of("available", "owned", "cant-afford", "limit", "sold-out", "locked", "unavailable")::indexOf))
                        .toList()));

        MenuConfig.HintSpec buy = shop.hints().get("buy");
        assertEquals("<gray>Left-click to buy <dark_gray>·</dark_gray> <gray>Right-click to preview", buy.java());
        assertEquals("<gray>Tap to buy", buy.bedrock());
        assertEquals("<gray>Tap to buy", buy.forViewer(true));
        assertEquals("<gray>Click to preview", shop.hints().get("owned").java());
        assertEquals("buy", shop.states().get("available").hint());
        assertEquals("owned", shop.states().get("owned").hint());

        MenuConfig.MenuSpec confirm = m.confirm();
        assertEquals(3, confirm.rows());
        assertEquals(Material.LIME_STAINED_GLASS_PANE, confirm.icon("confirm").fallback());
        assertEquals(Material.RED_STAINED_GLASS_PANE, confirm.icon("cancel").fallback());
        assertEquals(Material.SPYGLASS, confirm.icon("preview").fallback());
        assertEquals(12, confirm.slot("confirm"));
        assertEquals(13, confirm.slot("preview"));
        assertEquals(14, confirm.slot("cancel"));

        MenuConfig.MenuSpec preview = m.preview();
        assertEquals(Material.ARMOR_STAND, preview.icon("try-on").fallback());
        assertEquals("itemsadder:craftedui:btn_back", preview.icon("back").icon());
        assertEquals(13, preview.slot("item"));
    }

    @Test
    void adminOverridesWinAndBadValuesFallBackWithAWarning() throws Exception {
        MenuConfig m = parse("""
                confirm:
                  title: "<red>Sure?"
                  rows: 9
                  icons:
                    cancel:
                      name: "<red>Nope"
                      fallback: NOT_A_MATERIAL
                shop:
                  states:
                    owned:
                      hint: nonsense
                """);

        assertEquals("<red>Sure?", m.confirm().title());
        assertEquals(3, m.confirm().rows());
        assertEquals("<red>Nope", m.confirm().icon("cancel").name());
        assertEquals(Material.RED_STAINED_GLASS_PANE, m.confirm().icon("cancel").fallback());
        assertEquals("", m.shop().states().get("owned").hint());
        assertEquals(3, warnings.size(), warnings.toString());
    }
}
