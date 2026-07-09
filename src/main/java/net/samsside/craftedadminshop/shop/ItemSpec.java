package net.samsside.craftedadminshop.shop;

import org.bukkit.Material;

/**
 * What an entry's {@code item:} value resolved to. A value containing {@code ':'} is an ItemsAdder
 * namespaced ID; anything else is a vanilla {@link Material}.
 */
public sealed interface ItemSpec {

    /** The value exactly as it will be shown back to operators and players. */
    String raw();

    record Vanilla(Material material, String raw) implements ItemSpec {
    }

    record Custom(String namespacedId) implements ItemSpec {

        @Override
        public String raw() {
            return namespacedId;
        }
    }
}
