package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads the plugin's three own files: migrate 1.x, create or merge, validate into immutable objects.
 *
 * <p>{@link #load} builds everything into new objects and either returns all of them or throws, so a
 * reload can swap all-or-nothing. A file that cannot be parsed is never modified. The {@code shops/}
 * folder and shop files are not loaded here; this only writes {@code shops/example.yml} when the folder
 * does not exist yet.
 */
public final class ConfigFiles {

    public static final String CONFIG = "config.yml";
    public static final String MESSAGES = "messages.yml";
    public static final String MENUS = "menus.yml";
    public static final String SHOPS_DIR = "shops";
    public static final String EXAMPLE_SHOP = "shops/example.yml";

    /**
     * Everything loaded from the three files.
     *
     * @param warnings every bad-value warning raised while validating (already logged)
     */
    public record Loaded(Settings settings, Messages messages, MenuConfig menus, List<String> warnings) {

        public Loaded {
            warnings = List.copyOf(warnings);
        }
    }

    /** A file could not be read or parsed. The file on disk was not changed. */
    public static final class LoadException extends Exception {

        public LoadException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private ConfigFiles() {
    }

    /**
     * Migrates, merges and validates. Throws instead of half-loading.
     *
     * @throws LoadException a file is unreadable or has a YAML error (the file is left alone)
     */
    public static Loaded load(File dataFolder, Logger log) throws LoadException {
        if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
            throw new LoadException("Could not create " + dataFolder, null);
        }
        ConfigMigration.migrateOldFiles(dataFolder, log);
        List<String> pending = ConfigMigration.pending(dataFolder);
        if (!pending.isEmpty()) {
            // merging would stamp the new config-version on an old file and its upgrade would never run
            throw new LoadException("Could not upgrade " + String.join(", ", pending)
                    + " (see the error above); the file is left as it was.", null);
        }

        merge(dataFolder, CONFIG, Set.of("currencies"), log);
        merge(dataFolder, MESSAGES, Set.of(), log);
        merge(dataFolder, MENUS, Set.of(), log);
        writeExampleShop(dataFolder, log);

        try {
            YamlConfiguration config = read(dataFolder, CONFIG);
            YamlConfiguration messages = read(dataFolder, MESSAGES);
            YamlConfiguration menus = read(dataFolder, MENUS);
            Loaded loaded = build(config, messages, menus);
            for (String warning : loaded.warnings()) {
                log.warning(warning);
            }
            if (loaded.settings().serverContext().isEmpty()) {
                log.severe("server-context in config.yml is blank: permission grants and ownership checks "
                        + "are unavailable until it is set.");
            }
            return loaded;
        } catch (IOException | InvalidConfigurationException failure) {
            throw new LoadException("Could not read the configuration files: " + failure.getMessage(), failure);
        }
    }

    /**
     * Startup variant: if a file is broken, logs SEVERE and runs on the bundled defaults (the admin's
     * file stays untouched on disk). The fallback never carries the bundled {@code server-context}: a broken
     * config on a test server must not grant permissions in the production context, so permission grants and
     * ownership checks stay unavailable until the file is fixed and reloaded.
     */
    public static Loaded loadOrDefaults(File dataFolder, Logger log) {
        try {
            return load(dataFolder, log);
        } catch (LoadException failure) {
            log.log(Level.SEVERE, failure.getMessage() + " Running on the built-in defaults until it is fixed.",
                    failure.getCause() == null ? failure : failure.getCause());
            Loaded fallback = defaults();
            log.severe("server-context is blank while running on the built-in defaults: permission grants and "
                    + "ownership checks are unavailable until config.yml is fixed and /cas reload is run.");
            return new Loaded(fallback.settings().withoutServerContext(), fallback.messages(), fallback.menus(),
                    fallback.warnings());
        }
    }

    /** The bundled files only, never touching disk. */
    public static Loaded defaults() {
        try {
            return build(ConfigMerger.loadBundled(CONFIG), ConfigMerger.loadBundled(MESSAGES),
                    ConfigMerger.loadBundled(MENUS));
        } catch (IOException | InvalidConfigurationException failure) {
            throw new IllegalStateException("The plugin jar's default configuration files are broken", failure);
        }
    }

    private static Loaded build(YamlConfiguration config, YamlConfiguration messages, YamlConfiguration menus)
            throws IOException, InvalidConfigurationException {
        List<String> warnings = new ArrayList<>();
        Settings settings = Settings.from(config, warnings::add);
        MenuConfig menuConfig = MenuConfig.from(menus, ConfigMerger.loadBundled(MENUS), warnings::add);
        Messages text = new Messages(messages, ConfigMerger.loadBundled(MESSAGES));
        return new Loaded(settings, text, menuConfig, warnings);
    }

    private static void merge(File dataFolder, String name, Set<String> protectedSections, Logger log)
            throws LoadException {
        try {
            ConfigMerger.Result result = ConfigMerger.merge(dataFolder, name, protectedSections);
            if (result.created()) {
                log.info("Created default " + name);
            } else if (!result.addedKeys().isEmpty()) {
                log.info("Merged " + result.addedKeys().size() + " new key(s) into " + name
                        + " (the previous copy is " + name + ".bak).");
            }
        } catch (IOException | InvalidConfigurationException failure) {
            throw new LoadException("Could not read " + name + ": " + failure.getMessage(), failure);
        }
    }

    private static void writeExampleShop(File dataFolder, Logger log) throws LoadException {
        File shops = new File(dataFolder, SHOPS_DIR);
        if (shops.exists()) {
            return;
        }
        try {
            ConfigMerger.writeBundled(EXAMPLE_SHOP, new File(dataFolder, EXAMPLE_SHOP));
            log.info("Created the shops folder with an example shop (shops/example.yml).");
        } catch (IOException failure) {
            throw new LoadException("Could not create " + EXAMPLE_SHOP + ": " + failure.getMessage(), failure);
        }
    }

    private static YamlConfiguration read(File dataFolder, String name)
            throws IOException, InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(new File(dataFolder, name));
        return yaml;
    }
}
