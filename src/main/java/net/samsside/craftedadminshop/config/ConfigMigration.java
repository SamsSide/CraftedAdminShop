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
 * The upgrade of the plugin's own files from older versions (spec section 4.6). Runs before the merge, on the
 * files exactly as the admin left them.
 *
 * <p><b>v1 to current:</b> a {@code config.yml} or {@code messages.yml} at {@code config-version: 1} is renamed to
 * {@code config-v1.yml.bak} / {@code messages-v1.yml.bak} and the bundled default is written in its place.
 * From the old config, {@code settings.sound-on-success} becomes {@code sounds.success.sound} and
 * {@code settings.log-transactions} becomes {@code logging.console}. The 1.x {@code shop-entries} are not
 * carried over.
 *
 * <p><b>config.yml v2 to v3:</b> the three single sound keys become the per-event {@code sounds:} sections:
 * {@code sounds.purchase} to {@code sounds.success.sound}, {@code sounds.refused} to {@code sounds.error.sound},
 * {@code sounds.click} to {@code sounds.click.sound} (values kept; {@code ""} keeps that event silent). The old file
 * is copied to {@code config-v2.yml.bak}; everything else in it, comments included, is untouched.
 */
public final class ConfigMigration {

    private static final String CONFIG = "config.yml";
    private static final String MESSAGES = "messages.yml";

    private ConfigMigration() {
    }

    /**
     * Upgrades any old file in {@code dataFolder}: v1 files first, then a v2 {@code config.yml}.
     *
     * @return true when at least one file was migrated
     */
    public static boolean migrateOldFiles(File dataFolder, Logger log) {
        boolean migrated = false;
        try {
            migrated |= migrateConfig(dataFolder, log);
            migrated |= migrateMessages(dataFolder, log);
            migrated |= migrateConfigV2(dataFolder, log);
        } catch (IOException | InvalidConfigurationException failure) {
            // The files are left as they were (a rename happens last); the loader reports the parse error.
            log.log(Level.SEVERE, "Could not upgrade the old configuration files in " + dataFolder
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
            fresh = setScalar(fresh, new String[] {"sounds", "success", "sound"}, key.isEmpty() ? "\"\"" : key);
            log.info("Carried settings.sound-on-success '" + legacy + "' into sounds.success.sound '" + key + "'.");
        }
        if (old.isBoolean("settings.log-transactions")) {
            boolean value = old.getBoolean("settings.log-transactions");
            fresh = setScalar(fresh, new String[] {"logging", "console"}, Boolean.toString(value));
            log.info("Carried settings.log-transactions " + value + " into logging.console.");
        }

        File backup = uniqueBackup(dataFolder, "config-v1.yml.bak");
        Files.move(file.toPath(), backup.toPath());
        Files.writeString(file.toPath(), fresh, StandardCharsets.UTF_8);
        log.info("Upgraded config.yml from 1.x: the old file is now " + backup.getName()
                + ". The 1.x shop-entries were not carried over; build shops in shops/<id>.yml.");
        return true;
    }

    private static boolean migrateConfigV2(File dataFolder, Logger log)
            throws IOException, InvalidConfigurationException {
        File file = new File(dataFolder, CONFIG);
        if (!file.isFile()) {
            return false;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file);
        if (yaml.getInt("config-version", 0) != 2) {
            return false;
        }
        migrateV2ToV3(yaml, ConfigMerger.loadBundled(CONFIG), log);
        File backup = uniqueBackup(dataFolder, "config-v2.yml.bak");
        Files.copy(file.toPath(), backup.toPath());
        yaml.save(file);
        log.info("Upgraded config.yml from v2 to v3 (per-event sounds): the old file is now also " + backup.getName()
                + ".");
        return true;
    }

    /**
     * The v2 to v3 step, pure: the single sound keys move into the per-event sections and the rest of the
     * {@code sounds:} section is filled from the bundled default (values and comments), in the bundled order.
     * Everything outside {@code sounds:} is untouched.
     */
    static void migrateV2ToV3(YamlConfiguration user, YamlConfiguration bundled, Logger log) {
        String purchase = soundValue(user, "sounds.purchase");
        String refused = soundValue(user, "sounds.refused");
        String click = soundValue(user, "sounds.click");
        for (String old : new String[] {"purchase", "refused", "click"}) {
            user.set("sounds." + old, null);
        }
        for (String key : bundled.getKeys(true)) {
            if (!key.equals("sounds") && !key.startsWith("sounds.")) {
                continue;
            }
            if (bundled.isConfigurationSection(key)) {
                if (!user.isConfigurationSection(key)) {
                    user.createSection(key);
                }
            } else {
                user.set(key, bundled.get(key));
            }
            user.setComments(key, bundled.getComments(key));
            user.setInlineComments(key, bundled.getInlineComments(key));
        }
        carry(user, log, "sounds.purchase", purchase, "sounds.success.sound");
        carry(user, log, "sounds.refused", refused, "sounds.error.sound");
        carry(user, log, "sounds.click", click, "sounds.click.sound");
        user.set("config-version", 3);
    }

    /** The old value of a single sound key, or null when it was never set (the default then applies). */
    private static String soundValue(YamlConfiguration yaml, String path) {
        return yaml.isString(path) ? yaml.getString(path) : null;
    }

    private static void carry(YamlConfiguration user, Logger log, String from, String value, String to) {
        if (value == null) {
            return;
        }
        user.set(to, value);
        log.info("Carried " + from + " '" + value + "' into " + to + ".");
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
     * Sets the scalar at {@code path} (for example {@code sounds, success, sound}) in YAML text, keeping every
     * comment and blank line. Each path element is a key two spaces deeper than the last; the path must already
     * exist in the text (the bundled default has it).
     */
    static String setScalar(String yaml, String[] path, String value) {
        String[] lines = yaml.split("\n", -1);
        int depth = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                continue;
            }
            int indent = line.length() - line.stripLeading().length();
            if (indent > depth * 2) {
                continue; // deeper than the part of the path we have matched so far
            }
            if (indent < depth * 2) {
                break; // left the section the path is in without finding the key
            }
            if (line.startsWith(path[depth] + ":", indent)) {
                if (depth == path.length - 1) {
                    lines[i] = " ".repeat(indent) + path[depth] + ": " + value;
                    return String.join("\n", lines);
                }
                depth++;
            }
        }
        throw new IllegalStateException("Bundled config.yml has no " + String.join(".", path));
    }
}
