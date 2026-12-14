package net.samsside.craftedadminshop.purchase;

/** Console command dispatch as a port (command and crate-ownership grants). Main thread only. */
public interface ConsoleCommands {

    /**
     * Runs {@code command} as the console. The return value is Bukkit's: false when no command ran (unknown command
     * or its executor said no). May throw if the command's plugin throws.
     */
    boolean dispatch(String command);
}
