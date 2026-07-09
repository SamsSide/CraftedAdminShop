package net.samsside.craftedadminshop.shop;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Immutable, case-insensitive map of entry ID to {@link ShopEntry}, rebuilt wholesale on reload.
 *
 * <p>Entries that failed validation never reach the registry, so they are indistinguishable from an
 * entry that was never configured: both surface as {@code unknown-entry}.
 */
public final class ShopRegistry {

    private static final ShopRegistry EMPTY = new ShopRegistry(Map.of());

    private final Map<String, ShopEntry> entries;

    private ShopRegistry(Map<String, ShopEntry> entries) {
        this.entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    public static ShopRegistry of(Map<String, ShopEntry> entries) {
        return entries.isEmpty() ? EMPTY : new ShopRegistry(entries);
    }

    public static ShopRegistry empty() {
        return EMPTY;
    }

    public Optional<ShopEntry> find(String id) {
        if (id == null || id.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entries.get(id.toLowerCase(Locale.ROOT)));
    }

    public Collection<ShopEntry> all() {
        return entries.values();
    }

    public int size() {
        return entries.size();
    }
}
