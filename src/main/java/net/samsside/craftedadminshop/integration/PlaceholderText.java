package net.samsside.craftedadminshop.integration;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Fills other plugins' {@code %placeholders%} (e.g. ItemsAdder's {@code %img_common%}) in configured text before it is
 * parsed as MiniMessage. Without PlaceholderAPI the text comes back unchanged. PlaceholderAPI's class is touched only
 * inside {@link Papi}, after the enabled check.
 */
public final class PlaceholderText {

    /** The name in PlaceholderAPI's {@code plugin.yml}. */
    public static final String PLUGIN_NAME = "PlaceholderAPI";

    private static final AtomicBoolean FAILED_ONCE = new AtomicBoolean();
    private static volatile Logger logger = Logger.getLogger("CraftedAdminShop");

    private PlaceholderText() {
    }

    /** Where a PlaceholderAPI failure is logged (once); call at enable with the plugin's logger. */
    public static void useLogger(Logger pluginLogger) {
        if (pluginLogger != null) {
            logger = pluginLogger;
        }
    }

    /**
     * {@code text} with PlaceholderAPI placeholders filled for {@code viewer}, or unchanged when PlaceholderAPI is
     * absent, the text has no {@code %}, or PlaceholderAPI throws. Null text is "". Main thread.
     */
    public static String apply(Player viewer, String text) {
        if (text == null) {
            return "";
        }
        if (text.indexOf('%') < 0 || !Bukkit.getPluginManager().isPluginEnabled(PLUGIN_NAME)) {
            return text;
        }
        try {
            String filled = Papi.fill(viewer, text);
            return filled == null ? text : filled;
        } catch (RuntimeException | LinkageError e) {
            if (FAILED_ONCE.compareAndSet(false, true)) {
                logger.log(Level.WARNING, "PlaceholderAPI failed to fill placeholders; showing text unfilled.", e);
            }
            return text;
        }
    }

    /** The only reference to PlaceholderAPI's class; loaded on first use, after the enabled check. */
    private static final class Papi {
        static String fill(Player viewer, String text) {
            return PlaceholderAPI.setPlaceholders(viewer, text);
        }
    }
}
