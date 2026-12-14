package net.samsside.craftedadminshop.config;

import net.kyori.adventure.key.Key;

/**
 * One configured sound.
 *
 * @param key    the vanilla sound key
 * @param volume 0..2
 * @param pitch  0.5..2
 */
public record SoundSpec(Key key, float volume, float pitch) {
}
