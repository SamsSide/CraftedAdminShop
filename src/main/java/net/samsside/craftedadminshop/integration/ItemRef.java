package net.samsside.craftedadminshop.integration;

import org.bukkit.Material;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A parsed item reference from a config or shop file: {@code itemsadder:<namespace>:<id>} or
 * {@code material:<MATERIAL>}. Parsing is pure: whether the ItemsAdder item exists is asked later, through
 * {@link ItemsAdderSupport}.
 */
public sealed interface ItemRef permits ItemRef.ItemsAdderRef, ItemRef.MaterialRef {

    /** An ItemsAdder item by its {@code namespace:id} (lower case). */
    record ItemsAdderRef(String namespacedId) implements ItemRef {
        public ItemsAdderRef {
            Objects.requireNonNull(namespacedId, "namespacedId");
        }
    }

    /** A vanilla item type (never air, never a legacy material). */
    record MaterialRef(Material material) implements ItemRef {
        public MaterialRef {
            Objects.requireNonNull(material, "material");
        }
    }

    String ITEMSADDER_PREFIX = "itemsadder:";
    String MATERIAL_PREFIX = "material:";

    /**
     * The reference, or empty when {@code raw} is neither form, the ItemsAdder id is not {@code ns:id}, or the
     * material is unknown, air or legacy. Prefixes are case-insensitive; an ItemsAdder id is lower-cased (ItemsAdder
     * ids are lower case) and a material name upper-cased.
     */
    static Optional<ItemRef> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String text = raw.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith(ITEMSADDER_PREFIX)) {
            String id = lower.substring(ITEMSADDER_PREFIX.length());
            return Patterns.NAMESPACED_ID.matcher(id).matches()
                    ? Optional.of(new ItemsAdderRef(id)) : Optional.empty();
        }
        if (lower.startsWith(MATERIAL_PREFIX)) {
            String name = text.substring(MATERIAL_PREFIX.length()).toUpperCase(Locale.ROOT);
            if (!Patterns.MATERIAL_NAME.matcher(name).matches() || name.startsWith("LEGACY_")
                    || Patterns.AIR.contains(name)) {
                return Optional.empty();
            }
            Material material = Material.getMaterial(name);
            if (material == null) {
                return Optional.empty();
            }
            return Optional.of(new MaterialRef(material));
        }
        return Optional.empty();
    }

    /** Holder so the patterns are not public interface constants. */
    final class Patterns {
        static final Pattern NAMESPACED_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
        static final Pattern MATERIAL_NAME = Pattern.compile("[A-Z0-9_]+");
        /** By name: {@code Material#isAir} needs the server's registries, which a parse must not. */
        static final Set<String> AIR = Set.of("AIR", "CAVE_AIR", "VOID_AIR");

        private Patterns() {
        }
    }
}
