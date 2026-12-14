package net.samsside.craftedadminshop.limit;

import java.util.Objects;

/** One shop entry: the shop id (file name) and the entry id inside it, as stored in {@code purchases}. */
public record EntryKey(String shop, String entry) {

    public EntryKey {
        Objects.requireNonNull(shop, "shop");
        Objects.requireNonNull(entry, "entry");
    }

    @Override
    public String toString() {
        return shop + "/" + entry;
    }
}
