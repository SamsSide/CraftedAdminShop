package net.samsside.craftedadminshop.purchase;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.SoundEvent;

import java.util.UUID;

/**
 * The online-player side of a purchase, by UUID, so the pipeline needs no {@code Player} (and runs in plain JUnit).
 * Main thread only. Every method is harmless for a player who has gone offline: queries answer false and messages
 * and sounds are dropped.
 */
public interface PlayerPort {

    boolean online(UUID player);

    boolean hasPermission(UUID player, String node);

    /**
     * LuckPerms ownership of {@code node} (spec §9.3, wildcards never count); false when offline or LuckPerms is
     * absent.
     */
    boolean owns(UUID player, String node, boolean global);

    /** True for a Floodgate (Bedrock) player. */
    boolean bedrock(UUID player);

    /** {@code text} with PlaceholderAPI filled for the player; unchanged when PlaceholderAPI is absent or offline. */
    String fillPlaceholders(UUID player, String text);

    /** Sends {@code messages.yml} key {@code key} to the player, worded for their platform. */
    void tell(UUID player, String key, TagResolver... resolvers);

    /** Plays the configured sound for {@code event} to this player only (nothing when sounds are off or silent). */
    void sound(UUID player, SoundEvent event);

    /** Sends {@code key} to every online player holding {@code permission}. */
    void alertStaff(String permission, String key, TagResolver... resolvers);
}
