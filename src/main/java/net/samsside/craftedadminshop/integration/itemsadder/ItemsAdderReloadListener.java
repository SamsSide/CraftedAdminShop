package net.samsside.craftedadminshop.integration.itemsadder;

import dev.lone.itemsadder.api.Events.ItemsAdderLoadDataEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * ItemsAdder registers its items asynchronously after server start, and again on {@code /iareload} and
 * {@code /iazip}. Until this event fires, a custom item legitimately does not resolve, so entries that
 * reference one must not be condemned at plugin enable.
 *
 * <p>Registered only when ItemsAdder is enabled, which keeps {@link ItemsAdderLoadDataEvent} off the
 * classpath of every other server.
 */
public final class ItemsAdderReloadListener implements Listener {

    private final Runnable onDataLoaded;

    private ItemsAdderReloadListener(Runnable onDataLoaded) {
        this.onDataLoaded = onDataLoaded;
    }

    /** Only call once ItemsAdder is confirmed enabled. */
    public static void register(Plugin plugin, Runnable onDataLoaded) {
        Bukkit.getPluginManager().registerEvents(new ItemsAdderReloadListener(onDataLoaded), plugin);
    }

    @EventHandler
    public void onItemsAdderLoadData(ItemsAdderLoadDataEvent event) {
        onDataLoaded.run();
    }
}
