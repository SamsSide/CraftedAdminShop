package net.samsside.craftedadminshop.command;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;

/** {@link PlayerDirectory} over the Bukkit server. */
public final class BukkitPlayerDirectory implements PlayerDirectory {

    /** Floodgate names carry a prefix, so a name can be 17 characters; a UUID is 36. */
    private static final int MAX_INPUT = 36;

    @Override
    public Optional<Player> online(String name) {
        if (name.isEmpty() || name.length() > MAX_INPUT) {
            return Optional.empty();
        }
        return Optional.ofNullable(Bukkit.getPlayerExact(name));
    }

    @Override
    public Optional<Target> find(String input) {
        if (input.isEmpty() || input.length() > MAX_INPUT) {
            return Optional.empty();
        }
        Player online = Bukkit.getPlayerExact(input);
        if (online != null) {
            return Optional.of(new Target(online.getUniqueId(), online.getName()));
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(input);
        if (cached != null) {
            String name = cached.getName();
            return Optional.of(new Target(cached.getUniqueId(), name == null ? input : name));
        }
        UUID uuid = parseUuid(input);
        if (uuid != null) {
            OfflinePlayer known = Bukkit.getOfflinePlayer(uuid);
            if (known.hasPlayedBefore() || known.isOnline()) {
                String name = known.getName();
                return Optional.of(new Target(uuid, name == null ? uuid.toString() : name));
            }
        }
        return Optional.empty();
    }

    private static UUID parseUuid(String input) {
        if (input.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(input);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
