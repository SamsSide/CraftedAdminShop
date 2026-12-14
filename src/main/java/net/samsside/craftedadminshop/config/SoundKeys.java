package net.samsside.craftedadminshop.config;

import net.kyori.adventure.key.Key;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Turns configured sound names into adventure {@link Key}s without needing a server.
 *
 * <p>2.0 writes sounds as vanilla keys ({@code entity.player.levelup}). 1.x wrote Bukkit enum names
 * ({@code BLOCK_NOTE_BLOCK_PLING}); {@link #fromLegacy(String)} converts those on a best-effort basis:
 * the enum name does not record where the dots go, so known compound words (note_block,
 * experience_orb ...) are kept together. A wrong guess is only an unknown sound, which the player of
 * the sound reports once.
 */
public final class SoundKeys {

    /** Words in vanilla sound keys that contain an underscore, as token sequences. Longest first wins. */
    private static final List<List<String>> COMPOUNDS = List.of(
            List.of("stone", "pressure", "plate"), List.of("wooden", "pressure", "plate"),
            List.of("note", "block"), List.of("experience", "orb"), List.of("iron", "golem"),
            List.of("snow", "golem"), List.of("ender", "dragon"), List.of("ender", "chest"),
            List.of("end", "portal"), List.of("end", "gateway"), List.of("wooden", "door"),
            List.of("iron", "door"), List.of("wooden", "trapdoor"), List.of("iron", "trapdoor"),
            List.of("stone", "button"), List.of("wooden", "button"), List.of("brewing", "stand"),
            List.of("enchantment", "table"), List.of("chorus", "flower"), List.of("chorus", "fruit"),
            List.of("zombie", "villager"), List.of("wither", "skeleton"), List.of("polar", "bear"),
            List.of("tropical", "fish"), List.of("magma", "cube"), List.of("armor", "stand"),
            List.of("item", "frame"), List.of("amethyst", "block"), List.of("amethyst", "cluster"),
            List.of("sculk", "sensor"), List.of("sculk", "shrieker"), List.of("sweet", "berry", "bush"),
            List.of("glass", "bottle"), List.of("shulker", "box"), List.of("piglin", "brute"));

    private SoundKeys() {
    }

    /**
     * Parses a configured sound. Blank means silence (empty). A value with no dot or colon is treated
     * as a 1.x enum name.
     *
     * @return the key, or empty when blank or not a valid key
     */
    public static Optional<Key> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String value = raw.trim();
        if (value.indexOf('.') < 0 && value.indexOf(':') < 0) {
            value = fromLegacy(value);
        }
        value = value.toLowerCase(Locale.ROOT);
        return Key.parseable(value) ? Optional.of(Key.key(value)) : Optional.empty();
    }

    /** {@code BLOCK_NOTE_BLOCK_PLING} to {@code block.note_block.pling}. A dotted value is returned lower-cased. */
    public static String fromLegacy(String legacy) {
        String lower = legacy.trim().toLowerCase(Locale.ROOT);
        if (lower.indexOf('.') >= 0 || lower.indexOf(':') >= 0) {
            return lower;
        }
        String[] tokens = lower.split("_");
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < tokens.length) {
            int take = 1;
            for (List<String> compound : COMPOUNDS) {
                // never swallow the category (first token) into a compound
                if (i > 0 && compound.size() > take && matches(tokens, i, compound)) {
                    take = compound.size();
                }
            }
            if (out.length() > 0) {
                out.append('.');
            }
            out.append(String.join("_", Arrays.copyOfRange(tokens, i, i + take)));
            i += take;
        }
        return out.toString();
    }

    private static boolean matches(String[] tokens, int from, List<String> compound) {
        if (from + compound.size() > tokens.length) {
            return false;
        }
        for (int k = 0; k < compound.size(); k++) {
            if (!tokens[from + k].equals(compound.get(k))) {
                return false;
            }
        }
        return true;
    }
}
