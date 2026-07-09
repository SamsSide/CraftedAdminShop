package net.samsside.craftedadminshop.config;

import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.Set;

/**
 * Loads messages.yml and renders its entries. Every player-visible and operator-visible string in the
 * plugin passes through here; none are hard-coded.
 *
 * <p>A key missing from the operator's file falls back to the copy bundled in the jar, so a damaged or
 * hand-truncated messages.yml degrades to defaults rather than to blank output.
 */
public final class MessageService {

    public static final String FILE_NAME = "messages.yml";
    private static final String PREFIX_KEY = "prefix";

    private final JavaPlugin plugin;

    private YamlConfiguration active = new YamlConfiguration();
    private YamlConfiguration bundled = new YamlConfiguration();
    private String prefix = "";

    public MessageService(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Loads only the copy bundled in the jar. Called before anything else can fail, so that even a plugin
     * whose configuration blew up on startup can still speak to operators using default wording.
     */
    public void loadBundledDefaults() {
        try {
            this.bundled = ConfigMerger.loadBundled(plugin, FILE_NAME);
            this.prefix = rawOrEmpty(PREFIX_KEY);
        } catch (Exception failure) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE,
                    "Could not read the bundled " + FILE_NAME + " from the jar.", failure);
        }
    }

    /** Merges then loads messages.yml. Throws if the file cannot be read; existing state is kept intact. */
    public ConfigMerger.Result load() throws Exception {
        ConfigMerger.Result result = ConfigMerger.merge(plugin, FILE_NAME, Set.of());

        YamlConfiguration loadedBundled = ConfigMerger.loadBundled(plugin, FILE_NAME);
        YamlConfiguration loadedActive = new YamlConfiguration();
        loadedActive.load(new File(plugin.getDataFolder(), FILE_NAME));

        this.bundled = loadedBundled;
        this.active = loadedActive;
        this.prefix = rawOrEmpty(PREFIX_KEY);
        return result;
    }

    /**
     * The configured string for {@code key}, falling back to the bundled default.
     *
     * @return null when the key exists in neither file
     */
    public String raw(String key) {
        String value = active.getString(key);
        if (value != null) {
            return value;
        }
        String fallback = bundled.getString(key);
        if (fallback == null) {
            plugin.getLogger().warning("Message key '" + key + "' is missing from " + FILE_NAME
                    + " and from the bundled defaults. Nothing will be sent for it.");
        }
        return fallback;
    }

    private String rawOrEmpty(String key) {
        String value = raw(key);
        return value == null ? "" : value;
    }

    /**
     * Sends {@code key} to {@code target}, substituting {@code %name%} placeholders from the
     * key/value pairs. An empty configured message is suppressed entirely.
     *
     * @param placeholders alternating name and value, e.g. {@code "amount", 20, "item", "Diamond"}
     */
    public void send(CommandSender target, String key, Object... placeholders) {
        String body = raw(key);
        if (body == null || body.isEmpty()) {
            return;
        }
        target.sendMessage(TextUtil.render(substitute(prefix + body, placeholders)));
    }

    private static String substitute(String template, Object... placeholders) {
        if (placeholders.length % 2 != 0) {
            throw new IllegalArgumentException("Placeholders must be name/value pairs, got " + placeholders.length);
        }
        String result = template;
        for (int i = 0; i < placeholders.length; i += 2) {
            result = result.replace("%" + placeholders[i] + "%", String.valueOf(placeholders[i + 1]));
        }
        return result;
    }
}
