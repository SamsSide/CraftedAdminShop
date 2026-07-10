package net.samsside.craftedadminshop.config;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.logging.Logger;

/**
 * The {@code settings:} block of config.yml.
 *
 * <p>{@code successSound} is the already-resolved sound to play on a completed buy or sell, or
 * {@code null} when the feature is disabled (blank value) or the configured name could not be
 * resolved. Resolution and any warning happen once here, at load, never per transaction.
 */
public record Settings(String currencySingular, String currencyPlural, boolean logTransactions,
                       Sound successSound) {

    public static Settings from(FileConfiguration config, Logger logger) {
        return new Settings(
                config.getString("settings.currency-name-singular", "diamond"),
                config.getString("settings.currency-name-plural", "diamonds"),
                config.getBoolean("settings.log-transactions", true),
                resolveSuccessSound(config.getString("settings.sound-on-success", "ENTITY_PLAYER_LEVELUP"), logger));
    }

    /** The word to pair with a price, e.g. {@code 1 diamond} but {@code 500 diamonds}. */
    public String currencyFor(double price) {
        return price == 1.0D ? currencySingular : currencyPlural;
    }

    /**
     * Turns a configured sound name into a {@link Sound}, or {@code null} when the feature is off or the
     * name is unknown. Accepts the underscore enum form ({@code ENTITY_PLAYER_LEVELUP}), the dotted key
     * form ({@code entity.player.levelup}), and an optional {@code minecraft:} prefix. A blank value
     * disables the sound silently; an unknown non-blank value disables it and logs one warning.
     *
     * <p>{@code Sound.valueOf(...)} is deliberately not used: in Paper 1.21.11 {@code Sound} is a
     * registry-backed interface, so resolution goes through {@link Registry#SOUNDS}.
     */
    private static Sound resolveSuccessSound(String raw, Logger logger) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String path = raw.trim();
        if (path.regionMatches(true, 0, "minecraft:", 0, "minecraft:".length())) {
            path = path.substring("minecraft:".length());
        }
        path = path.toLowerCase().replace('_', '.');

        // NamespacedKey.minecraft(...) throws on characters outside [a-z0-9/._-], so a garbled value
        // must be caught here and treated as "unknown" rather than allowed to fail the whole config load.
        Sound sound = null;
        try {
            NamespacedKey key = NamespacedKey.minecraft(path);
            if (key != null) {
                sound = Registry.SOUNDS.get(key);
            }
        } catch (IllegalArgumentException malformed) {
            sound = null;
        }
        if (sound == null) {
            logger.warning("Unknown sound-on-success value '" + raw.trim() + "' - no success sound will play. "
                    + "Use a vanilla sound name such as ENTITY_PLAYER_LEVELUP.");
        }
        return sound;
    }
}
