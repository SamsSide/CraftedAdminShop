package net.samsside.craftedadminshop.shop;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The live shops. Readers take a consistent immutable snapshot from any thread; {@link #swap} replaces
 * the whole snapshot in one step, so a reload never half-applies. A shop whose file failed to load keeps
 * its previous copy.
 */
public final class ShopCatalog {

    /**
     * The outcome of a {@link #swap}.
     *
     * @param applied             false when nothing changed (the shops folder was unreadable)
     * @param generation          the catalog generation after the swap
     * @param shopCount           shops live after the swap
     * @param keptPrevious        failed shops whose previous copy stays live
     * @param failedWithoutPrevious failed shops that have no previous copy, so are not live
     * @param warnings            the report's warnings
     * @param errors              the report's errors
     */
    public record ReloadResult(boolean applied, int generation, int shopCount, List<String> keptPrevious,
                               List<String> failedWithoutPrevious, List<String> warnings, List<String> errors) {

        public ReloadResult {
            keptPrevious = List.copyOf(keptPrevious);
            failedWithoutPrevious = List.copyOf(failedWithoutPrevious);
            warnings = List.copyOf(warnings);
            errors = List.copyOf(errors);
        }
    }

    private record Snapshot(int generation, Map<String, Shop> shops) {
    }

    private final AtomicReference<Snapshot> current = new AtomicReference<>(new Snapshot(0, Map.of()));

    /** Starts at 0 (empty) and goes up by one for every applied {@link #swap}. */
    public int generation() {
        return current.get().generation();
    }

    public Optional<Shop> shop(String id) {
        return Optional.ofNullable(current.get().shops().get(id));
    }

    public Optional<Entry> entry(String shopId, String entryId) {
        return shop(shopId).flatMap(shop -> shop.entry(entryId));
    }

    /** All live shops, ordered by id. The collection is an immutable snapshot. */
    public Collection<Shop> shops() {
        return current.get().shops().values();
    }

    /** The live shops by id: pass it as {@code previous} to {@link #swap(LoadReport, Map)}. */
    public Map<String, Shop> snapshot() {
        return current.get().shops();
    }

    /** {@link #swap(LoadReport, Map)} falling back to the shops that are live right now. */
    public synchronized ReloadResult swap(LoadReport report) {
        return swap(report, snapshot());
    }

    /**
     * Replaces the live shops with the report's, and bumps the generation. A shop in
     * {@link LoadReport#failedShops()} keeps its copy from {@code previous}; a shop whose file is gone
     * is dropped. If the folder was unreadable nothing changes.
     *
     * @param previous the copies to fall back to for failed shops (normally {@link #snapshot()})
     */
    public synchronized ReloadResult swap(LoadReport report, Map<String, Shop> previous) {
        Snapshot before = current.get();
        if (!report.folderReadable()) {
            return new ReloadResult(false, before.generation(), before.shops().size(), List.of(), List.of(),
                    report.warnings(), report.errors());
        }
        Map<String, Shop> next = new TreeMap<>(report.shops());
        List<String> kept = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        for (String failed : report.failedShops()) {
            Shop old = previous.get(failed);
            if (old != null && !next.containsKey(failed)) {
                next.put(failed, old);
                kept.add(failed);
            } else if (old == null) {
                dropped.add(failed);
            }
        }
        Snapshot after = new Snapshot(before.generation() + 1, Collections.unmodifiableMap(next));
        current.set(after);
        return new ReloadResult(true, after.generation(), next.size(), kept, dropped, report.warnings(),
                report.errors());
    }
}
