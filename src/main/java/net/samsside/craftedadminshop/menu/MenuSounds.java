package net.samsside.craftedadminshop.menu;

import org.bukkit.entity.Player;

/** Plays the shared menu sound for an event. Main thread. */
@FunctionalInterface
public interface MenuSounds {

    /** Silent. */
    MenuSounds NONE = (player, event) -> {
    };

    void play(Player player, SoundEvent event);
}
