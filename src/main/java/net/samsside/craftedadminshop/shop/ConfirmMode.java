package net.samsside.craftedadminshop.shop;

import java.util.Locale;
import java.util.Optional;

/** Whether buying an entry asks "Are you sure?" first. */
public enum ConfirmMode {
    /** Confirm when the entry is one-time or its price reaches the confirm threshold. */
    AUTO,
    /** Always confirm. */
    ALWAYS,
    /** Never confirm. */
    NEVER;

    /** Parses {@code auto}, {@code always} or {@code never} (any case); empty when it is anything else. */
    public static Optional<ConfirmMode> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "auto" -> Optional.of(AUTO);
            case "always" -> Optional.of(ALWAYS);
            case "never" -> Optional.of(NEVER);
            default -> Optional.empty();
        };
    }
}
