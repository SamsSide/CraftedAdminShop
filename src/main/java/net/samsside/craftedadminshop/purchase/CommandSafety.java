package net.samsside.craftedadminshop.purchase;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Guards console command grants against player-name injection (spec §9.4). Commands come only from staff-edited
 * shop files; the one player-controlled value is the name, which goes in only when it is a plain Minecraft name,
 * optionally with Floodgate's {@code .} prefix.
 */
public final class CommandSafety {

    /** {@code ^\.?[A-Za-z0-9_]{1,16}$}, ASCII only, matched against the whole string. */
    private static final Pattern SAFE_NAME = Pattern.compile("\\.?[A-Za-z0-9_]{1,16}");

    private CommandSafety() {
    }

    /** True when {@code name} may be put into a console command. */
    public static boolean safeName(String name) {
        return name != null && SAFE_NAME.matcher(name).matches();
    }

    /**
     * The command with every {@code {player}} and {@code {uuid}} filled in.
     *
     * @throws IllegalArgumentException when the name is not {@link #safeName safe} or an argument is null; the grant
     *                                  must fail before anything runs
     */
    public static String fill(String template, String name, UUID uuid) {
        if (template == null || uuid == null) {
            throw new IllegalArgumentException("command template and uuid are required");
        }
        if (!safeName(name)) {
            throw new IllegalArgumentException("player name is not safe for a command");
        }
        return template.replace("{uuid}", uuid.toString()).replace("{player}", name);
    }
}
