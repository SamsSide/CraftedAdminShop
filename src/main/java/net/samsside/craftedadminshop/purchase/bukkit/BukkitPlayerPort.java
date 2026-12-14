package net.samsside.craftedadminshop.purchase.bukkit;

import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.integration.PlaceholderText;
import net.samsside.craftedadminshop.menu.MenuSounds;
import net.samsside.craftedadminshop.purchase.PlayerPort;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** {@link PlayerPort} over online Bukkit players. Main thread. */
public final class BukkitPlayerPort implements PlayerPort {

    private final Supplier<Messages> messages;
    private final BedrockCheck bedrock;
    private final Supplier<Optional<LuckPermsGateway>> luckPerms;
    private final MenuSounds sounds;

    public BukkitPlayerPort(Supplier<Messages> messages, BedrockCheck bedrock,
                            Supplier<Optional<LuckPermsGateway>> luckPerms, MenuSounds sounds) {
        this.sounds = sounds;
        this.messages = messages;
        this.bedrock = bedrock;
        this.luckPerms = luckPerms;
    }

    private static Player player(UUID id) {
        Player player = Bukkit.getPlayer(id);
        return player != null && player.isOnline() ? player : null;
    }

    @Override
    public boolean online(UUID player) {
        return player(player) != null;
    }

    @Override
    public boolean hasPermission(UUID id, String node) {
        Player player = player(id);
        return player != null && player.hasPermission(node);
    }

    @Override
    public boolean owns(UUID id, String node, boolean global) {
        Player player = player(id);
        return player != null && luckPerms.get().map(gateway -> gateway.owns(player, node, global)).orElse(false);
    }

    @Override
    public boolean bedrock(UUID id) {
        Player player = player(id);
        return player != null && bedrock.isBedrock(player);
    }

    @Override
    public String fillPlaceholders(UUID id, String text) {
        Player player = player(id);
        return player == null ? (text == null ? "" : text) : PlaceholderText.apply(player, text);
    }

    @Override
    public void tell(UUID id, String key, TagResolver... resolvers) {
        Player player = player(id);
        if (player != null) {
            messages.get().send(player, key, bedrock.isBedrock(player), resolvers);
        }
    }

    @Override
    public void sound(UUID id, SoundEvent event) {
        Player player = player(id);
        if (player != null) {
            sounds.play(player, event);
        }
    }

    @Override
    public void alertStaff(String permission, String key, TagResolver... resolvers) {
        Messages current = messages.get();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(permission)) {
                current.send(player, key, bedrock.isBedrock(player), resolvers);
            }
        }
    }
}
