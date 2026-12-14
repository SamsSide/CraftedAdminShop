package net.samsside.craftedadminshop.sound;

import net.kyori.adventure.sound.Sound;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.config.SoundSpec;
import net.samsside.craftedadminshop.menu.MenuSounds;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Plays the shared menu sound set from {@code config.yml} {@code sounds:}, to that player only. Reads the live
 * settings on every call, so a reload takes effect at once. Used by the menus and by the purchase pipeline. Main
 * thread.
 */
public final class SoundPlayer implements MenuSounds {

    private final Supplier<Settings> settings;

    public SoundPlayer(Supplier<Settings> settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public void play(Player player, SoundEvent event) {
        sound(settings.get(), event).ifPresent(player::playSound);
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
