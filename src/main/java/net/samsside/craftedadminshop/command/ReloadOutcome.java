package net.samsside.craftedadminshop.command;

import java.util.List;

/** What {@code /cas reload} gets back from the plugin's reload: all-or-nothing, with per-shop failures reported. */
public sealed interface ReloadOutcome {

    /**
     * A shop whose file did not load. {@code keptPrevious}: its previous copy stays live; otherwise the shop had no
     * previous copy and is not live.
     */
    record ShopFailure(String shop, String reason, boolean keptPrevious) {
    }

    /** The reload was applied. {@code shopFailures} lists shop files that were skipped. */
    record Reloaded(List<ShopFailure> shopFailures) implements ReloadOutcome {
        public Reloaded {
            shopFailures = List.copyOf(shopFailures);
        }
    }

    /** Nothing was applied (bad config, unreadable folder); the previous state is kept. The cause is already logged. */
    record Failed() implements ReloadOutcome {
    }

    static ReloadOutcome ok() {
        return new Reloaded(List.of());
    }
}
