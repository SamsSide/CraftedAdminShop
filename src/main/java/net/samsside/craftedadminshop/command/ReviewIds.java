package net.samsside.craftedadminshop.command;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Purchase ids staff have seen in {@code /cas review} (or an alert), so tab-complete can offer them for
 * {@code /cas resolve} without touching the database. Any thread; bounded.
 */
public final class ReviewIds {

    private static final int LIMIT = 200;

    private final Set<Long> ids = ConcurrentHashMap.newKeySet();

    /** Remembers ids (a review page, a staff alert). */
    public void add(Collection<Long> seen) {
        if (ids.size() > LIMIT) {
            ids.clear();
        }
        ids.addAll(seen);
    }

    /** Forgets an id that was resolved. */
    public void remove(long id) {
        ids.remove(id);
    }

    /** The remembered ids, oldest (lowest) first. */
    public List<String> snapshot() {
        return ids.stream().sorted().map(String::valueOf).toList();
    }
}
