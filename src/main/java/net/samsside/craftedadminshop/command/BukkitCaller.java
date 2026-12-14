package net.samsside.craftedadminshop.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

import java.util.function.Supplier;

/** A Bukkit {@link CommandSender} as a {@link Caller}. */
final class BukkitCaller implements Caller {

    private final CommandSender sender;
    private final Supplier<Messages> messages;
    private final BedrockCheck bedrock;

    BukkitCaller(CommandSender sender, Supplier<Messages> messages, BedrockCheck bedrock) {
        this.sender = sender;
        this.messages = messages;
        this.bedrock = bedrock;
    }

    @Override
    public boolean has(String node) {
        return sender.hasPermission(node);
    }

    @Override
    public boolean isConsole() {
        return sender instanceof ConsoleCommandSender;
    }

    @Override
    public String name() {
        return sender.getName();
    }

    @Override
    public boolean bedrock() {
        return sender instanceof Player player && bedrock.isBedrock(player);
    }

    @Override
    public Component render(String key, TagResolver... resolvers) {
        return messages.get().render(key, bedrock(), resolvers);
    }

    @Override
    public void send(String key, TagResolver... resolvers) {
        messages.get().send(sender, key, bedrock(), resolvers);
    }
}
