package net.samsside.craftedadminshop.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/**
 * Who ran the command, as a port: lets the router and its handlers run in plain JUnit without a server.
 * Used on the main thread only.
 */
public interface Caller {

    /** True when the sender holds the node. */
    boolean has(String node);

    /** True for the console sender (an NPC's console command runs as it); players and command blocks are not. */
    boolean isConsole();

    /** The sender's name ({@code CONSOLE} for the console); recorded as the staff member on admin actions. */
    String name();

    /** True for a Floodgate (Bedrock) player. */
    boolean bedrock();

    /** A {@code messages.yml} key rendered for this sender. */
    Component render(String key, TagResolver... resolvers);

    /** Sends a {@code messages.yml} key to the sender; nothing when the message is switched off. */
    void send(String key, TagResolver... resolvers);
}
