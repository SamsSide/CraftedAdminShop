package net.samsside.craftedadminshop.shop;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a load of the {@code shops/} folder produced. The loader never logs; the caller logs these lines
 * (errors at SEVERE, warnings at WARNING, infos at INFO) and hands the report to {@link ShopCatalog#swap}.
 *
 * @param shops          every shop that loaded, by id, in file-name order
 * @param failedShops    ids of shop files that exist but were skipped; a reload keeps their previous copy
 * @param warnings       {@code Shop <shop>: entry <entry> skipped: <reason>} and other non-fatal notes
 * @param errors         {@code Shop file <file> skipped: <reason>} and folder problems
 * @param infos          {@code Shop <shop>: <n> entries, currency <c>}, one per loaded shop
 * @param folderReadable false when the shops folder itself could not be listed; nothing is known, so a
 *                       reload must change nothing
 */
public record LoadReport(Map<String, Shop> shops, Set<String> failedShops, List<String> warnings,
                         List<String> errors, List<String> infos, boolean folderReadable) {

    public LoadReport {
        shops = Collections.unmodifiableMap(new LinkedHashMap<>(shops));
        failedShops = Collections.unmodifiableSet(new LinkedHashSet<>(failedShops));
        warnings = List.copyOf(warnings);
        errors = List.copyOf(errors);
        infos = List.copyOf(infos);
    }

    /** A readable folder with no failed files and no info lines; handy for tests and simple callers. */
    public LoadReport(Map<String, Shop> shops, List<String> warnings, List<String> errors) {
        this(shops, Set.of(), warnings, errors, List.of(), true);
    }

    /** True when anything was skipped or warned about. */
    public boolean hasProblems() {
        return !warnings.isEmpty() || !errors.isEmpty();
    }
}
