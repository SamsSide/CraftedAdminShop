package net.samsside.craftedadminshop.purchase.bukkit;

import net.samsside.craftedadminshop.purchase.ConsoleCommands;
import org.bukkit.Bukkit;

/** {@link ConsoleCommands} as the server console. A single leading {@code /} is dropped. Main thread. */
public final class BukkitConsoleCommands implements ConsoleCommands {

    @Override
    public boolean dispatch(String command) {
        String line = command.startsWith("/") ? command.substring(1) : command;
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
    }
}
