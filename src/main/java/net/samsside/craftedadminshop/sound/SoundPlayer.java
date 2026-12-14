package net.samsside.craftedadminshop.sound;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.config.SoundSpec;
import net.samsside.craftedadminshop.menu.MenuSounds;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Plays the shared menu sound set from {@code config.yml} {@code sounds:}, to that player only. Reads the live
 * settings on every call, so a reload takes effect at once. Used by the menus and by the purchase pipeline. Main
 * thread.
 *
 * <p>A {@code minecraft:} sound the server doesn't know (a typo, or a legacy enum name the migration guessed wrong) is
 * silent and logged once (spec §4.1). Other namespaces are resource-pack sounds the server can't list, so they are
 * played as written.
 */
public final class SoundPlayer implements MenuSounds {

    private final Supplier<Settings> settings;
    private final Predicate<Key> knownVanilla;
    private final Logger logger;
    private final Set<Key> reported = ConcurrentHashMap.newKeySet();

    /**
     * @param knownVanilla whether the server's sound registry has a {@code minecraft:} key ({@link #registry()})
     */
    public SoundPlayer(Supplier<Settings> settings, Predicate<Key> knownVanilla, Logger logger) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.knownVanilla = Objects.requireNonNull(knownVanilla, "knownVanilla");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** The server's sound registry; main thread (the registry is ready once plugins enable). */
    public static Predicate<Key> registry() {
        return key -> RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT).get(key) != null;
    }

    @Override
    public void play(Player player, SoundEvent event) {
        checked(event).ifPresent(player::playSound);
    }

    /** The sound to play now, or empty when it is silent or an unknown vanilla key (warned about once). */
    Optional<Sound> checked(SoundEvent event) {
        Optional<Sound> sound = sound(settings.get(), event);
        if (sound.isEmpty()) {
            return sound;
        }
        Key key = sound.get().name();
        if (!Key.MINECRAFT_NAMESPACE.equals(key.namespace())) {
            return sound;
        }
        boolean known;
        try {
            known = knownVanilla.test(key);
        } catch (RuntimeException e) {
            known = true;   // can't tell: play it, the client ignores what it doesn't have
        }
        if (known) {
            return sound;
        }
        if (reported.add(key)) {
            logger.warning("config.yml sounds." + event.configKey() + ": unknown sound '" + key.asString()
                    + "'; that event is silent until it is fixed.");
        }
        return Optional.empty();
    }

    /**
     * The sound to play for {@code event}: empty when {@code sounds.enabled} is off or that event is silent. Master
     * source, so the player's sound settings apply; heard only by whoever it is played to.
     */
    static Optional<Sound> sound(Settings settings, SoundEvent event) {
        return settings.sounds().resolve(event).map(SoundPlayer::toSound);
    }

    static Sound toSound(SoundSpec spec) {
        return Sound.sound(spec.key(), Sound.Source.MASTER, spec.volume(), spec.pitch());
    }
}
