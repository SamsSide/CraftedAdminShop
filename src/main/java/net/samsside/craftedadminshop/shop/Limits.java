package net.samsside.craftedadminshop.shop;

import java.util.Objects;

/**
 * An entry's caps: per player and across the whole server.
 *
 * @param player caps counted per buyer
 * @param global caps counted over every buyer
 */
public record Limits(PeriodLimits player, PeriodLimits global) {

    public static final Limits NONE = new Limits(PeriodLimits.NONE, PeriodLimits.NONE);

    public Limits {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(global, "global");
    }

    /** True when any window of either scope has a cap. */
    public boolean any() {
        return player.any() || global.any();
    }
}
