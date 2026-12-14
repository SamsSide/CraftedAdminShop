package net.samsside.craftedadminshop.command;

import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/** Finds the player a command names. Main thread; never blocks on a Mojang lookup. */
public interface PlayerDirectory {

    /** Someone the command may target, online or not. */
    record Target(UUID id, String name) {
    }

    /** An online player by exact name (any case); empty when not online. */
    Optional<Player> online(String name);

    /**
     * An online player by exact name, else a known offline player by exact name ({@code getOfflinePlayerIfCached}),
     * else a UUID that belongs to a player who has joined before. Never invents a UUID for a typo.
     */
    Optional<Target> find(String input);
}
