package net.samsside.craftedadminshop.config;

import net.kyori.adventure.key.Key;
import org.bukkit.configuration.ConfigurationSection;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The validated {@code sounds:} section: a master switch and one {@link SoundSpec} per {@link SoundEvent}. An event
 * with a blank or unknown sound is silent (absent from the map).
 *
 * @param enabled {@code sounds.enabled}; false silences everything
 * @param specs   the audible events
 */
public record SoundSet(boolean enabled, Map<SoundEvent, SoundSpec> specs) {

    /** Every event silent. */
    public static final SoundSet SILENT = new SoundSet(false, Map.of());

    public static final float MIN_VOLUME = 0f;
    public static final float MAX_VOLUME = 2f;
    public static final float MIN_PITCH = 0.5f;
    public static final float MAX_PITCH = 2f;

    public SoundSet {
        specs = specs.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(specs));
    }

    /** What to play for {@code event}: empty when sounds are off or that event is silent. */
    public Optional<SoundSpec> resolve(SoundEvent event) {
        return enabled ? Optional.ofNullable(specs.get(event)) : Optional.empty();
    }

    /**
     * Validates {@code sounds:} of {@code config.yml}. A missing event section or key takes the shared default; a
     * blank sound is silence; an unknown sound is silence with one warning; volume and pitch are clamped.
     *
     * @param warn receives one message per bad value, naming the key, the value and the fallback
     */
    public static SoundSet from(ConfigurationSection config, Consumer<String> warn) {
        boolean enabled = config.getBoolean("sounds.enabled", true);
        Map<SoundEvent, SoundSpec> specs = new EnumMap<>(SoundEvent.class);
        for (SoundEvent event : SoundEvent.values()) {
            String base = "sounds." + event.configKey();
            if (config.isSet(base) && !config.isConfigurationSection(base)) {
                warn.accept(base + " is not a section (sound, volume, pitch); using the default.");
                parse(config, base, event, true, warn).ifPresent(spec -> specs.put(event, spec));
                continue;
            }
            parse(config, base, event, false, warn).ifPresent(spec -> specs.put(event, spec));
        }
        return new SoundSet(enabled, specs);
    }

    private static Optional<SoundSpec> parse(ConfigurationSection config, String base, SoundEvent event,
                                             boolean useDefaults, Consumer<String> warn) {
        String soundPath = base + ".sound";
        String raw = !useDefaults && config.isSet(soundPath) ? config.getString(soundPath, "") : event.defaultSound();
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        Optional<Key> key = SoundKeys.parse(raw);
        if (key.isEmpty()) {
            warn.accept(soundPath + " '" + raw.trim() + "' is not a valid sound key; that sound is silent.");
            return Optional.empty();
        }
        float volume = number(config, base + ".volume", useDefaults, event.defaultVolume(), MIN_VOLUME, MAX_VOLUME,
                warn);
        float pitch = number(config, base + ".pitch", useDefaults, event.defaultPitch(), MIN_PITCH, MAX_PITCH, warn);
        return Optional.of(new SoundSpec(key.get(), volume, pitch));
    }

    private static float number(ConfigurationSection config, String path, boolean useDefault, float def, float min,
                                float max, Consumer<String> warn) {
        if (useDefault || !config.isSet(path)) {
            return def;
        }
        Object raw = config.get(path);
        if (!(raw instanceof Number number) || !Double.isFinite(number.doubleValue())) {
            warn.accept(path + " '" + raw + "' is not a number; using " + def + ".");
            return def;
        }
        float value = number.floatValue();
        if (value < min || value > max) {
            float clamped = Math.max(min, Math.min(max, value));
            warn.accept(path + " " + value + " is out of range " + min + ".." + max + "; clamped to " + clamped + ".");
            return clamped;
        }
        return value;
    }
}
