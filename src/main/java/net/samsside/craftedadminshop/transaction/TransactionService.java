package net.samsside.craftedadminshop.transaction;

import net.samsside.craftedadminshop.CraftedAdminShop;
import net.samsside.craftedadminshop.config.MessageService;
import net.samsside.craftedadminshop.economy.EconomyProvider;
import net.samsside.craftedadminshop.shop.ItemService;
import net.samsside.craftedadminshop.shop.ShopEntry;
import net.samsside.craftedadminshop.util.Numbers;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * Performs buys and sells. Always invoked on the main thread, always under a per-player lock.
 *
 * <p>The step order in each method is the safety property, not an implementation detail:
 *
 * <ul>
 *   <li><b>Buy</b>: resolve item, then check space, then check funds, then withdraw, then give. Nothing
 *       is charged until the items are known to fit, and nothing is given until the money is known to
 *       have left. A give that somehow fails is undone and the money refunded.
 *   <li><b>Sell</b>: verify the full bundle is held, then remove it, then deposit. Nothing is paid until
 *       the items are gone. A deposit that fails puts the items back.
 * </ul>
 */
public final class TransactionService {

    private final CraftedAdminShop plugin;
    private final TransactionLock lock;

    public TransactionService(CraftedAdminShop plugin, TransactionLock lock) {
        this.plugin = plugin;
        this.lock = lock;
    }

    public void buy(CommandSender sender, String entryId, String playerName) {
        Player target = resolveTarget(sender, playerName);
        if (target == null) {
            return;
        }
        UUID playerId = target.getUniqueId();
        if (!lock.tryAcquire(playerId)) {
            notify(sender, target, "transaction-in-progress", "player", target.getName());
            return;
        }
        try {
            doBuy(sender, target, entryId);
        } finally {
            lock.release(playerId);
        }
    }

    public void sell(CommandSender sender, String entryId, String playerName) {
        Player target = resolveTarget(sender, playerName);
        if (target == null) {
            return;
        }
        UUID playerId = target.getUniqueId();
        if (!lock.tryAcquire(playerId)) {
            notify(sender, target, "transaction-in-progress", "player", target.getName());
            return;
        }
        try {
            doSell(sender, target, entryId);
        } finally {
            lock.release(playerId);
        }
    }

    private void doBuy(CommandSender sender, Player target, String entryId) {
        ShopEntry entry = plugin.registry().find(entryId).orElse(null);
        if (entry == null) {
            notify(sender, target, "unknown-entry", "id", entryId, "player", target.getName());
            return;
        }
        ItemService items = plugin.items();
        String itemName = items.displayName(entry);

        if (!entry.isBuyable()) {
            notify(sender, target, "entry-not-buyable", "id", entry.id(), "item", itemName,
                    "player", target.getName());
            return;
        }

        EconomyProvider economy = plugin.economy();
        if (!economy.isAvailable()) {
            notify(sender, target, "economy-unavailable", "id", entry.id(), "player", target.getName());
            return;
        }

        ItemStack prototype = items.isAvailable(entry.item()) ? items.prototype(entry.item()) : null;
        if (prototype == null) {
            notify(sender, target, "item-unavailable", "item", itemName, "id", entry.item().raw(),
                    "player", target.getName());
            return;
        }

        Inventory inventory = target.getInventory();
        int amount = entry.amount();
        if (!items.canFullyReceive(inventory, prototype, amount)) {
            notify(sender, target, "inventory-full", "item", itemName, "amount", amount,
                    "id", entry.id(), "player", target.getName());
            return;
        }

        double price = entry.buyPrice();
        double balance = economy.balance(target);
        if (price > 0.0D && !economy.has(target, price)) {
            notify(sender, target, "insufficient-funds",
                    "item", itemName, "amount", amount, "id", entry.id(),
                    "price", Numbers.format(price),
                    "balance", Numbers.format(balance),
                    "shortfall", Numbers.format(Math.max(0.0D, price - balance)),
                    "currency", plugin.settings().currencyFor(price),
                    "player", target.getName());
            return;
        }

        ItemStack[] snapshot = ItemService.snapshot(inventory);
        if (price > 0.0D && !economy.withdraw(target, price)) {
            notify(sender, target, "economy-unavailable", "id", entry.id(), "player", target.getName());
            return;
        }

        int notGiven = items.give(inventory, prototype, amount);
        target.updateInventory();
        if (notGiven > 0) {
            ItemService.restore(inventory, snapshot);
            target.updateInventory();
            plugin.getLogger().severe("Buy of '" + entry.id() + "' for " + target.getName()
                    + " failed after the withdrawal: " + notGiven + " of " + amount
                    + " items did not fit. Rolling the inventory back and refunding " + Numbers.format(price) + ".");
            if (price > 0.0D && !economy.deposit(target, price)) {
                plugin.getLogger().severe("REFUND FAILED for " + target.getName() + ": " + Numbers.format(price)
                        + " was withdrawn and not returned. Reimburse this player manually.");
            }
            notify(sender, target, "inventory-full", "item", itemName, "amount", amount,
                    "id", entry.id(), "player", target.getName());
            return;
        }

        plugin.messages().send(target, "buy-success",
                "amount", amount, "item", itemName, "id", entry.id(),
                "price", Numbers.format(price),
                "new_balance", Numbers.format(economy.balance(target)),
                "currency", plugin.settings().currencyFor(price),
                "player", target.getName());
        logTransaction("BUY", target, entry, amount, price);
        playSuccessSound(target);
    }

    private void doSell(CommandSender sender, Player target, String entryId) {
        ShopEntry entry = plugin.registry().find(entryId).orElse(null);
        if (entry == null) {
            notify(sender, target, "unknown-entry", "id", entryId, "player", target.getName());
            return;
        }
        ItemService items = plugin.items();
        String itemName = items.displayName(entry);

        if (!entry.isSellable()) {
            notify(sender, target, "entry-not-sellable", "id", entry.id(), "item", itemName,
                    "player", target.getName());
            return;
        }

        EconomyProvider economy = plugin.economy();
        if (!economy.isAvailable()) {
            notify(sender, target, "economy-unavailable", "id", entry.id(), "player", target.getName());
            return;
        }

        // Refuse rather than fall back to the base material: an unloaded ItemsAdder item must never be
        // confused with the vanilla item it is built from.
        if (!items.isAvailable(entry.item())) {
            notify(sender, target, "item-unavailable", "item", itemName, "id", entry.item().raw(),
                    "player", target.getName());
            return;
        }

        Inventory inventory = target.getInventory();
        Predicate<ItemStack> matcher = items.matcher(entry.item());
        int amount = entry.amount();
        int held = items.count(inventory, matcher);
        if (held < amount) {
            notify(sender, target, "not-enough-items", "item", itemName, "amount", amount,
                    "has", held, "id", entry.id(), "player", target.getName());
            return;
        }

        ItemStack[] snapshot = ItemService.snapshot(inventory);
        if (!items.removeExact(inventory, matcher, amount)) {
            notify(sender, target, "not-enough-items", "item", itemName, "amount", amount,
                    "has", items.count(inventory, matcher), "id", entry.id(), "player", target.getName());
            return;
        }
        target.updateInventory();

        double price = entry.sellPrice();
        if (price > 0.0D && !economy.deposit(target, price)) {
            ItemService.restore(inventory, snapshot);
            target.updateInventory();
            plugin.getLogger().severe("Sell of '" + entry.id() + "' for " + target.getName()
                    + " failed: the deposit of " + Numbers.format(price)
                    + " was refused. The items have been returned.");
            notify(sender, target, "economy-unavailable", "id", entry.id(), "player", target.getName());
            return;
        }

        plugin.messages().send(target, "sell-success",
                "amount", amount, "item", itemName, "id", entry.id(),
                "price", Numbers.format(price),
                "new_balance", Numbers.format(economy.balance(target)),
                "currency", plugin.settings().currencyFor(price),
                "player", target.getName());
        logTransaction("SELL", target, entry, amount, price);
        playSuccessSound(target);
    }

    /**
     * Plays the configured success chime to the transacting player only. Nearby players do not hear it.
     * Does nothing when the sound is disabled (blank config) or the configured name was unresolvable.
     */
    private void playSuccessSound(Player target) {
        Sound sound = plugin.settings().successSound();
        if (sound == null) {
            return;
        }
        target.playSound(target.getLocation(), sound, SoundCategory.MASTER, 1.0F, 1.0F);
    }

    /** Exact match only: a prefix match could route a transaction to the wrong player. */
    private Player resolveTarget(CommandSender sender, String playerName) {
        Player target = Bukkit.getPlayerExact(playerName);
        if (target == null) {
            plugin.messages().send(sender, "player-not-found", "player", playerName);
            return null;
        }
        return target;
    }

    /**
     * Tells the player what happened to their click, and tells the operator who fired the command. When an
     * operator runs the command on themselves, they are told once.
     */
    private void notify(CommandSender sender, Player target, String key, Object... placeholders) {
        MessageService messages = plugin.messages();
        messages.send(target, key, placeholders);
        if (!(sender instanceof Player player) || !player.getUniqueId().equals(target.getUniqueId())) {
            messages.send(sender, key, placeholders);
        }
    }

    private void logTransaction(String kind, Player target, ShopEntry entry, int amount, double price) {
        if (!plugin.settings().logTransactions()) {
            return;
        }
        plugin.getLogger().info(kind + " " + target.getName() + " entry='" + entry.id() + "' item='"
                + entry.item().raw() + "' amount=" + amount + " price=" + Numbers.format(price));
    }
}
