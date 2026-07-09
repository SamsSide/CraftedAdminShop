package net.samsside.craftedadminshop.integration;

import net.samsside.craftedadminshop.integration.itemsadder.ItemsAdderBridgeImpl;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Guarded facade over {@link ItemsAdderBridge}.
 *
 * <p>Every method answers safely when ItemsAdder is missing: no custom item resolves, no stack is ever
 * reported as custom, and no {@code dev.lone.*} class is loaded. The bridge implementation is only
 * constructed once the plugin is known to be enabled.
 */
public final class ItemsAdderSupport {

    private static final String PLUGIN_NAME = "ItemsAdder";

    private final Logger logger;
    private ItemsAdderBridge bridge;

    public ItemsAdderSupport(Logger logger) {
        this.logger = logger;
    }

    public void initialise() {
        if (!isPluginEnabled()) {
            logger.info("ItemsAdder not detected. Vanilla shop entries work as normal; entries using a "
                    + "namespace:id item will be inactive.");
            return;
        }
        try {
            bridge = new ItemsAdderBridgeImpl();
            logger.info("Hooked into ItemsAdder. Custom item entries are enabled.");
        } catch (RuntimeException | LinkageError failure) {
            bridge = null;
            logger.log(Level.SEVERE, "ItemsAdder is installed but the API could not be hooked. "
                    + "Custom item entries will be inactive.", failure);
        }
    }

    private static boolean isPluginEnabled() {
        return Bukkit.getPluginManager().isPluginEnabled(PLUGIN_NAME);
    }

    /** True when ItemsAdder is loaded and its API is reachable. Says nothing about any specific item. */
    public boolean isPresent() {
        return bridge != null && isPluginEnabled();
    }

    /** True when ItemsAdder has finished registering this specific item. */
    public boolean isItemLoaded(String namespacedId) {
        return isPresent() && call(() -> bridge.isInRegistry(namespacedId), false, "isInRegistry", namespacedId);
    }

    public ItemStack createItemStack(String namespacedId) {
        return isPresent() ? call(() -> bridge.createItemStack(namespacedId), null, "createItemStack", namespacedId) : null;
    }

    public String namespacedIdOf(ItemStack stack) {
        return isPresent() ? call(() -> bridge.namespacedIdOf(stack), null, "namespacedIdOf", "<stack>") : null;
    }

    public String displayName(String namespacedId) {
        return isPresent() ? call(() -> bridge.displayName(namespacedId), null, "displayName", namespacedId) : null;
    }

    /** True when this stack is an ItemsAdder custom item. Always false when ItemsAdder is absent. */
    public boolean isCustomItem(ItemStack stack) {
        return namespacedIdOf(stack) != null;
    }

    /**
     * ItemsAdder can throw while its data is mid-reload. Failing a lookup is always safe here: the caller
     * treats it as "item not available" and refuses the transaction.
     */
    private <T> T call(ThrowingSupplier<T> supplier, T fallback, String operation, String subject) {
        try {
            return supplier.get();
        } catch (RuntimeException | LinkageError failure) {
            logger.log(Level.WARNING, "ItemsAdder " + operation + "(" + subject + ") failed; "
                    + "treating the item as unavailable.", failure);
            return fallback;
        }
    }

    @FunctionalInterface
    private interface ThrowingSupplier<T> {
        T get();
    }
}
