package net.samsside.craftedadminshop.menu;

import net.samsside.craftedadminshop.config.MenuConfig.HintSpec;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * Java / Bedrock wording for a menu's hint lines ("Click to confirm." / "Tap to confirm."), as pure text so it can be
 * tested without a server. A lore template holding {@code <hint>} gets the viewer's hint; it is dropped when that
 * hint is empty.
 */
final class HintLines {

    static final String HINT = "<hint>";

    private HintLines() {
    }

    /** The hint {@code name} of the menu for this viewer, or "" when the menu has no such hint. */
    static String forViewer(MenuSpec spec, String name, boolean bedrock) {
        HintSpec hint = spec.hints().get(name);
        return hint == null ? "" : hint.forViewer(bedrock);
    }

    /** The lore templates with {@code <hint>} filled in; a line holding it is dropped when {@code hint} is empty. */
    static List<String> expand(List<String> lore, String hint) {
        List<String> out = new ArrayList<>(lore.size());
        for (String line : lore) {
            if (!line.contains(HINT)) {
                out.add(line);
            } else if (hint != null && !hint.isEmpty()) {
                out.add(line.replace(HINT, hint));
            }
        }
        return out;
    }
}
