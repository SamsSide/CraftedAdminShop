package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The 1.x to 2.0 upgrade of the plugin's own files (spec section 4.6).
 *
 * <p>A {@code config.yml} or {@code messages.yml} at {@code config-version: 1} is renamed to
 * {@code config-v1.yml.bak} / {@code messages-v1.yml.bak} and the 2.0 default is written in its place.
 * From the old config, {@code settings.sound-on-success} becomes {@code sounds.purchase} and
 * {@code settings.log-transactions} becomes {@code logging.console}. The 1.x {@code shop-entries} are not
 * carried over. Runs before the merge, on the files exactly as the admin left them.
 */
public final class ConfigMigration {

    private static final String CONFIG = "config.yml";
    private static final String MESSAGES = "messages.yml";

    private ConfigMigration() {
    }

    /**
     * Upgrades any v1 file in {@code dataFolder}.
     *
     * @return true when at least one file was migrated
     */
    public static boolean migrateIfV1(File dataFolder, Logger log) {
        boolean migrated = false;
        try {
            migrated |= migrateConfig(dataFolder, log);
            migrated |= migrateMessages(dataFolder, log);
        } catch (IOException | InvalidConfigurationException failure) {
            // The files are left as they were (a rename happens last); the loader reports the parse error.
            log.log(Level.SEVERE, "Could not upgrade the 1.x configuration files in " + dataFolder
                    + "; leaving them untouched.", failure);
        }
        return migrated;
    }

    private static boolean migrateConfig(File dataFolder, Logger log)
            throws IOException, InvalidConfigurationException {
        File file = new File(dataFolder, CONFIG);
        YamlConfiguration old = readIfV1(file);
        if (old == null) {
            return false;
        }

        String fresh = ConfigMerger.bundledText(CONFIG);
        if (old.isSet("settings.sound-on-success")) {
            String legacy = old.getString("settings.sound-on-success", "");
            String key = legacy.isBlank() ? "" : SoundKeys.fromLegacy(legacy);
            fresh = setScalar(fresh, "sounds", "purchase", key.isEmpty() ? "\"\"" : key);
            log.info("Carried settings.sound-on-success '" + legacy + "' into sounds.purchase '" + key + "'.");
        }
        if (old.isBoolean("settings.log-transactions")) {
            boolean value = old.getBoolean("settings.log-transactions");
            fresh = setScalar(fresh, "logging", "console", Boolean.toString(value));
            log.info("Carried settings.log-transactions " + value + " into logging.console.");
        }

        File backup = uniqueBackup(dataFolder, "config-v1.yml.bak");
        Files.move(file.toPath(), backup.toPath());
        Files.writeString(file.toPath(), fresh, StandardCharsets.UTF_8);
        log.info("Upgraded config.yml from 1.x: the old file is now " + backup.getName()
                + ". The 1.x shop-entries were not carried over; build shops in shops/<id>.yml.");
        return true;
    }

    private static boolean migrateMessages(File dataFolder, Logger log)
            throws IOException, InvalidConfigurationException {
        File file = new File(dataFolder, MESSAGES);
        if (readIfV1(file) == null) {
            return false;
        }
        File backup = uniqueBackup(dataFolder, "messages-v1.yml.bak");
        Files.move(file.toPath(), backup.toPath());
        ConfigMerger.writeBundled(MESSAGES, file);
        log.info("Upgraded messages.yml from 1.x: the old file is now " + backup.getName() + ".");
        return true;
    }

    /** The parsed file when it exists and says {@code config-version: 1}, else null. */
    private static YamlConfiguration readIfV1(File file) throws IOException, InvalidConfigurationException {
        if (!file.isFile()) {
            return null;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        return yaml.getInt("config-version", 0) == 1 ? yaml : null;
    }

    private static File uniqueBackup(File dataFolder, String name) {
        File candidate = new File(dataFolder, name);
        for (int n = 2; candidate.exists(); n++) {
            candidate = new File(dataFolder, name + "." + n);
        }
        return candidate;
    }

    /**
     * Sets {@code key: value} inside the top-level {@code section:} of YAML text, keeping every comment
     * and blank line. The key must already exist in the section (the bundled default has it).
     */
    static String setScalar(String yaml, String section, String key, String value) {
        String[] lines = yaml.split("\n", -1);
        boolean inSection = false;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (!line.isEmpty() && !Character.isWhitespace(line.charAt(0)) && line.charAt(0) != '#') {
                inSection = line.startsWith(section + ":");
                continue;
            }
            if (inSection && line.startsWith("  " + key + ":")) {
                lines[i] = "  " + key + ": " + value;
                return String.join("\n", lines);
            }
        }
        throw new IllegalStateException("Bundled config.yml has no " + section + "." + key);
    }
}
