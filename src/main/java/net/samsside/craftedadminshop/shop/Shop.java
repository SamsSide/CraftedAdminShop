package net.samsside.craftedadminshop.shop;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One shop file, fully validated. Categories and entries are sorted by {@code order}, ties in file order.
 *
 * @param id             the file name without {@code .yml}, {@code [a-z0-9_-]{1,32}}
 * @param title          raw menu title
 * @param iconRef        raw item reference for the info button
 * @param description    raw description lines
 * @param currencyId     default currency of its entries (a configured, enabled currency)
 * @param openPermission "" = anyone; checked when a player (not the console) opens the shop
 * @param confirmAt      price at/over which an {@code auto} entry confirms; 0 = use the config default
 * @param enabled        false = loaded but cannot be opened
 * @param categories     empty = one grid; two or more = a category picker first
 * @param entries        the entries that passed validation
 * @param centred        true ({@code layout: centred}) = a fixed set: each page's entries sit centred in their rows;
 *                       false ({@code layout: list}, the default) = stock that comes and goes: from the top left
 */
public record Shop(String id, String title, String iconRef, List<String> description, String currencyId,
                   String openPermission, long confirmAt, boolean enabled, List<Category> categories,
                   List<Entry> entries, boolean centred) {

    /** Icon used when a shop or category icon is missing or invalid. */
    public static final String DEFAULT_ICON = "material:CHEST";

    /** A shop with the default {@code layout: list}. */
    public Shop(String id, String title, String iconRef, List<String> description, String currencyId,
                String openPermission, long confirmAt, boolean enabled, List<Category> categories,
                List<Entry> entries) {
        this(id, title, iconRef, description, currencyId, openPermission, confirmAt, enabled, categories, entries,
                false);
    }

    public Shop {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(currencyId, "currencyId");
        description = List.copyOf(description);
        categories = List.copyOf(categories);
        entries = List.copyOf(entries);
    }

    /** The entry with this id, if the shop has it. */
    public Optional<Entry> entry(String entryId) {
        for (Entry entry : entries) {
            if (entry.id().equals(entryId)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    /** The category with this id, if the shop has it. */
    public Optional<Category> category(String categoryId) {
        for (Category category : categories) {
            if (category.id().equals(categoryId)) {
                return Optional.of(category);
            }
        }
        return Optional.empty();
    }

    /** The entries in this category, in display order. For a shop without categories use {@code ""}. */
    public List<Entry> entriesIn(String categoryId) {
        return entries.stream().filter(entry -> entry.categoryId().equals(categoryId)).toList();
    }
}
