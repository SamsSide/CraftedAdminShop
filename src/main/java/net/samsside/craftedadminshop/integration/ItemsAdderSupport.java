package net.samsside.craftedadminshop.integration;

import net.samsside.craftedadminshop.integration.itemsadder.ItemsAdderBridgeImpl;
import net.samsside.craftedadminshop.integration.itemsadder.ItemsAdderReloadListener;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
    private volatile ItemsAdderBridge bridge;
    /** Resolved font-image glyphs (and known-missing ones once ItemsAdder is ready); cleared on every IA load. */
    private final Map<String, Optional<String>> glyphs = new ConcurrentHashMap<>();
    /** Font images already reported missing, so each is logged once per ItemsAdder load. */
    private final Set<String> reportedMissing = ConcurrentHashMap.newKeySet();
    /**
     * Bumped by {@link #invalidate()}. A lookup that started before an invalidate must not write its (possibly stale)
     * answer into the fresh cache, so writes land only while the generation they started in is still current.
     */
    private final AtomicInteger generation = new AtomicInteger();
    private final Object cacheLock = new Object();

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

    /** The stack's {@code namespace:id}; empty for a vanilla stack, or always when ItemsAdder is absent. */
    public Optional<String> customId(ItemStack stack) {
        if (!isPresent() || stack == null) {
            return Optional.empty();
        }
        return call(() -> bridge.customId(stack), Optional.<String>empty(), "customId", "<stack>");
    }

    /**
     * A fresh stack of exactly {@code amount} of the custom item; empty when ItemsAdder is absent, the id is unknown,
     * or {@code amount} is outside {@code 1..maxStackSize}. Main thread.
     */
    public Optional<ItemStack> create(String namespacedId, int amount) {
        if (!isPresent() || namespacedId == null) {
            return Optional.empty();
        }
        return call(() -> bridge.create(namespacedId, amount), Optional.<ItemStack>empty(), "create", namespacedId);
    }

    /**
     * The font image's character(s) for {@code CurrencyFormat}; empty when ItemsAdder is absent or the font image is
     * unknown, so the caller falls back to the currency's Unicode symbol. An unknown font image is logged once per
     * ItemsAdder load. Cached until the next ItemsAdder load ({@link #invalidate()}).
     */
    public Optional<String> glyph(String fontImageId) {
        if (fontImageId == null || fontImageId.isBlank() || !isPresent()) {
            return Optional.empty();
        }
        Optional<String> cached = glyphs.get(fontImageId);
        if (cached != null) {
            return cached;
        }
        int seen = generation.get();
        Optional<String> found = call(() -> bridge.glyph(fontImageId), Optional.<String>empty(), "glyph", fontImageId);
        if (found.isPresent()) {
            cacheIfCurrent(seen, fontImageId, found);
        } else if (ready()) {
            // Only a loaded ItemsAdder can say a font image is missing; before that it is just "not loaded yet".
            if (cacheIfCurrent(seen, fontImageId, found) && reportedMissing.add(fontImageId)) {
                logger.warning("ItemsAdder font image '" + fontImageId + "' not found; amounts in that currency use "
                        + "its bedrock-symbol instead.");
            }
        }
        return found;
    }

    /** True once ItemsAdder is present and has loaded its items. */
    public boolean ready() {
        return isPresent() && call(() -> bridge.ready(), false, "ready", "-");
    }

    /** Writes a lookup's answer unless an {@link #invalidate()} happened since it started. */
    private boolean cacheIfCurrent(int seen, String fontImageId, Optional<String> answer) {
        synchronized (cacheLock) {
            if (generation.get() != seen) {
                return false;
            }
            glyphs.put(fontImageId, answer);
            return true;
        }
    }

    /** Drops cached glyphs and missing-image reports; called on every ItemsAdder load and on the plugin's reload. */
    public void invalidate() {
        synchronized (cacheLock) {
            generation.incrementAndGet();
            glyphs.clear();
            reportedMissing.clear();
        }
    }

    /**
     * Runs {@code onLoaded} (after {@link #invalidate()}) every time ItemsAdder (re)loads its data: at start-up, on
     * {@code /iareload} and {@code /iazip}. Registers nothing when ItemsAdder is absent. Returns whether it registered.
     */
    public boolean onDataLoaded(Plugin plugin, Runnable onLoaded) {
        if (!isPresent()) {
            return false;
        }
        try {
            ItemsAdderReloadListener.register(plugin, () -> {
                invalidate();
                onLoaded.run();
            });
            return true;
        } catch (RuntimeException | LinkageError failure) {
            logger.log(Level.WARNING, "Could not listen for ItemsAdder loads; custom items resolve only after "
                    + "/cas reload.", failure);
            return false;
        }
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
