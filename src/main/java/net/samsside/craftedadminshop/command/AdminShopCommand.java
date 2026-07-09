package net.samsside.craftedadminshop.command;

import net.samsside.craftedadminshop.CraftedAdminShop;
import net.samsside.craftedadminshop.shop.ShopEntry;
import net.samsside.craftedadminshop.util.Permissions;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The single root command. Designed to be dispatched from console by DeluxeMenus, but safe when an
 * operator types it.
 *
 * <p>Tab completion never suggests anything the sender lacks permission for, and never returns null,
 * because a null completion makes Bukkit fall back to suggesting online player names.
 */
public final class AdminShopCommand implements CommandExecutor, TabCompleter {

    /** Entry IDs and player names are bounded before use; nothing longer can be a real one. */
    private static final int MAX_ARGUMENT_LENGTH = 64;

    private static final List<String> SUB_COMMANDS = List.of("buy", "sell", "reload");

    private final CraftedAdminShop plugin;

    public AdminShopCommand(CraftedAdminShop plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendRootResponse(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "buy" -> handleTrade(sender, args, true);
            case "sell" -> handleTrade(sender, args, false);
            case "reload" -> handleReload(sender, args);
            default -> sendRootResponse(sender);
        }
        return true;
    }

    private void sendRootResponse(CommandSender sender) {
        plugin.messages().send(sender, Permissions.hasAny(sender) ? "usage-root" : "no-permission");
    }

    private void handleTrade(CommandSender sender, String[] args, boolean buying) {
        String permission = buying ? Permissions.BUY : Permissions.SELL;
        if (!sender.hasPermission(permission)) {
            plugin.messages().send(sender, "no-permission");
            return;
        }
        if (args.length != 3) {
            plugin.messages().send(sender, buying ? "usage-buy" : "usage-sell");
            return;
        }

        String entryId = args[1];
        String playerName = args[2];
        if (entryId.length() > MAX_ARGUMENT_LENGTH) {
            plugin.messages().send(sender, "unknown-entry", "id", entryId.substring(0, MAX_ARGUMENT_LENGTH));
            return;
        }
        if (playerName.length() > MAX_ARGUMENT_LENGTH) {
            plugin.messages().send(sender, "player-not-found", "player", playerName.substring(0, MAX_ARGUMENT_LENGTH));
            return;
        }

        // Inventory and economy mutation must happen on the main thread, whoever dispatched the command.
        runOnMainThread(() -> {
            if (buying) {
                plugin.transactions().buy(sender, entryId, playerName);
            } else {
                plugin.transactions().sell(sender, entryId, playerName);
            }
        });
    }

    private void handleReload(CommandSender sender, String[] args) {
        if (!sender.hasPermission(Permissions.RELOAD)) {
            plugin.messages().send(sender, "no-permission");
            return;
        }
        if (args.length != 1) {
            plugin.messages().send(sender, "usage-reload");
            return;
        }
        runOnMainThread(() -> {
            try {
                plugin.reloadEverything();
                plugin.messages().send(sender, "reload-success", "entries", plugin.registry().size());
            } catch (Exception failure) {
                plugin.getLogger().severe("Reload failed: " + failure.getMessage());
                plugin.messages().send(sender, "reload-failed", "error", String.valueOf(failure.getMessage()));
            }
        });
    }

    private void runOnMainThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return switch (args.length) {
            case 1 -> filter(permittedSubCommands(sender), args[0]);
            case 2 -> completeEntryIds(sender, args[0], args[1]);
            case 3 -> completePlayerNames(sender, args[0], args[2]);
            default -> Collections.emptyList();
        };
    }

    private List<String> permittedSubCommands(CommandSender sender) {
        List<String> permitted = new ArrayList<>(SUB_COMMANDS.size());
        for (String sub : SUB_COMMANDS) {
            if (sender.hasPermission(permissionFor(sub))) {
                permitted.add(sub);
            }
        }
        return permitted;
    }

    /** Only entry IDs that are valid for this action and whose item resolves right now. */
    private List<String> completeEntryIds(CommandSender sender, String subCommand, String partial) {
        Boolean buying = tradeDirection(subCommand);
        if (buying == null || !sender.hasPermission(permissionFor(subCommand))) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>();
        for (ShopEntry entry : plugin.registry().all()) {
            boolean usable = buying ? entry.isBuyable() : entry.isSellable();
            if (usable && plugin.items().isAvailable(entry.item())) {
                ids.add(entry.id());
            }
        }
        return filter(ids, partial);
    }

    private List<String> completePlayerNames(CommandSender sender, String subCommand, String partial) {
        if (tradeDirection(subCommand) == null || !sender.hasPermission(permissionFor(subCommand))) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!(sender instanceof Player viewer) || viewer.canSee(online)) {
                names.add(online.getName());
            }
        }
        return filter(names, partial);
    }

    /** @return true for buy, false for sell, null when the sub-command takes no entry or player */
    private static Boolean tradeDirection(String subCommand) {
        return switch (subCommand.toLowerCase(Locale.ROOT)) {
            case "buy" -> Boolean.TRUE;
            case "sell" -> Boolean.FALSE;
            default -> null;
        };
    }

    private static String permissionFor(String subCommand) {
        return switch (subCommand.toLowerCase(Locale.ROOT)) {
            case "buy" -> Permissions.BUY;
            case "sell" -> Permissions.SELL;
            case "reload" -> Permissions.RELOAD;
            default -> Permissions.RELOAD;
        };
    }

    private static List<String> filter(List<String> candidates, String partial) {
        List<String> matches = new ArrayList<>(candidates.size());
        StringUtil.copyPartialMatches(partial, candidates, matches);
        Collections.sort(matches);
        return matches;
    }
}
