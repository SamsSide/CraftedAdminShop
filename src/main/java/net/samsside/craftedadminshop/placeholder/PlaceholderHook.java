package net.samsside.craftedadminshop.placeholder;

import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Registers {@link ShopPlaceholders}. Call only once PlaceholderAPI is enabled: this class is the only place the
 * plugin's wiring touches the expansion type, so servers without PlaceholderAPI never load it.
 */
public final class PlaceholderHook {

    /** Stops the expansion answering ({@link #close}) and removes it from PlaceholderAPI ({@link #unregister}). */
    public interface Handle {
        void close();

        void unregister();
    }

    private PlaceholderHook() {
    }

    /** The registered expansion, or empty (with a WARNING) when PlaceholderAPI refused it. */
    public static Optional<Handle> register(Plugin plugin, ShopCatalog catalog, Supplier<Settings> settings,
                                            PlaceholderSource source, Logger logger) {
        ShopPlaceholders expansion = new ShopPlaceholders(plugin, catalog, settings, source);
        if (!expansion.register()) {
            logger.warning("PlaceholderAPI refused the %" + ShopPlaceholders.IDENTIFIER + "_...% placeholders; "
                    + "they are unavailable.");
            return Optional.empty();
        }
        logger.info("PlaceholderAPI found - registered the %" + ShopPlaceholders.IDENTIFIER + "_...% placeholders.");
        return Optional.of(new Handle() {
            @Override
            public void close() {
                expansion.close();
            }

            @Override
            public void unregister() {
                expansion.unregister();
            }
        });
    }
}
