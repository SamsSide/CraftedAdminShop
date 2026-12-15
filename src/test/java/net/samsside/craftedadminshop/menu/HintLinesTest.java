package net.samsside.craftedadminshop.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.samsside.craftedadminshop.config.ConfigMerger;
import net.samsside.craftedadminshop.config.MenuConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** Bedrock players read "Tap", Java players "Click" (review fix 2), from the bundled menus.yml. */
class HintLinesTest {

    private static MenuConfig bundled() throws Exception {
        List<String> warnings = new ArrayList<>();
        MenuConfig menus = MenuConfig.from(new YamlConfiguration(), ConfigMerger.loadBundled("menus.yml"),
                warnings::add);
        assertTrue(warnings.isEmpty(), warnings.toString());
        return menus;
    }

    @Test
    void confirmButtonSaysTapOnBedrock() throws Exception {
        MenuConfig.MenuSpec confirm = bundled().confirm();
        List<String> lore = confirm.icon("confirm").lore();

        assertEquals(List.of("<gray>Tap to confirm."),
                HintLines.expand(lore, HintLines.forViewer(confirm, "confirm", true)));
        assertEquals(List.of("<gray>Click to confirm."),
                HintLines.expand(lore, HintLines.forViewer(confirm, "confirm", false)));
    }

    @Test
    void pickerCategorySaysTapOnBedrock() throws Exception {
        MenuConfig.MenuSpec picker = bundled().picker();
        List<String> lore = picker.icon("category").lore();

        assertEquals(List.of("<gray><count> items", "", "<gray>Tap to open"),
                HintLines.expand(lore, HintLines.forViewer(picker, "category", true)));
        assertEquals(List.of("<gray><count> items", "", "<gray>Click to open"),
                HintLines.expand(lore, HintLines.forViewer(picker, "category", false)));
    }

    @Test
    void ownedEntrySaysTapToPreviewOnBedrock() throws Exception {
        assertEquals("<gray>Tap to preview", HintLines.forViewer(bundled().shop(), "owned", true));
    }

    @Test
    void emptyHintDropsItsLine() throws Exception {
        assertEquals(List.of("<gray>Top"), HintLines.expand(List.of("<gray>Top", "<hint>"), ""));
        assertEquals(List.of(), HintLines.expand(List.of("<hint>"), HintLines.forViewer(bundled().preview(), "x",
                true)));
    }
}
