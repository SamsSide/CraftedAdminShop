package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Merges the copy of a YAML file bundled in the jar into the copy on disk.
 *
 * <p>Keys the user is missing are added (with their default comments); keys the user already has are
 * left untouched, values and comments alike. Keys the user has added that the default does not know
 * about are never removed.
 *
 * <p>Sections named in {@code protectedSections} are exempt: they are copied wholesale only when the
 * user has no such section at all. This is what stops a jar update from silently resurrecting the
 * example {@code shop-entries} an operator deliberately deleted.
 */
public final class ConfigMerger {

    /** @param created true when the file did not exist and was written fresh from the jar */
    public record Result(String fileName, boolean created, List<String> addedKeys) {

        public boolean changed() {
            return created || !addedKeys.isEmpty();
        }
    }

    private ConfigMerger() {
    }

    public static Result merge(JavaPlugin plugin, String fileName, Set<String> protectedSections)
            throws IOException, InvalidConfigurationException {

        File target = new File(plugin.getDataFolder(), fileName);
        if (!target.exists()) {
            plugin.saveResource(fileName, false);
            return new Result(fileName, true, List.of());
        }

        YamlConfiguration bundled = loadBundled(plugin, fileName);
        YamlConfiguration user = new YamlConfiguration();
        user.load(target);

        List<String> added = new ArrayList<>();
        copyMissingProtectedSections(bundled, user, protectedSections, added);
        copyMissingKeys(bundled, user, protectedSections, added);

        boolean versionChanged = syncConfigVersion(bundled, user);
        if (!added.isEmpty() || versionChanged) {
            user.save(target);
        }
        return new Result(fileName, false, added);
    }

    /** Loads the pristine copy shipped inside the jar. Never touches disk. */
    public static YamlConfiguration loadBundled(JavaPlugin plugin, String fileName)
            throws IOException, InvalidConfigurationException {

        InputStream stream = plugin.getResource(fileName);
        if (stream == null) {
            throw new IOException("Bundled resource '" + fileName + "' is missing from the plugin jar");
        }
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            YamlConfiguration bundled = new YamlConfiguration();
            bundled.load(reader);
            return bundled;
        }
    }

    private static void copyMissingProtectedSections(YamlConfiguration bundled, YamlConfiguration user,
                                                     Set<String> protectedSections, List<String> added) {
        for (String section : protectedSections) {
            if (user.contains(section, true) || !bundled.contains(section, true)) {
                continue;
            }
            user.set(section, bundled.get(section));
            copyComments(bundled, user, section);
            for (String child : bundled.getKeys(true)) {
                if (child.startsWith(section + ".")) {
                    copyComments(bundled, user, child);
                }
            }
            added.add(section);
        }
    }

    private static void copyMissingKeys(YamlConfiguration bundled, YamlConfiguration user,
                                        Set<String> protectedSections, List<String> added) {
        for (String key : bundled.getKeys(true)) {
            if (isProtected(key, protectedSections)) {
                continue;
            }
            Object defaultValue = bundled.get(key);
            if (defaultValue instanceof ConfigurationSection) {
                if (!user.isConfigurationSection(key)) {
                    user.createSection(key);
                    copyComments(bundled, user, key);
                    added.add(key);
                }
                continue;
            }
            if (!user.contains(key, true)) {
                user.set(key, defaultValue);
                copyComments(bundled, user, key);
                added.add(key);
            }
        }
    }

    /** Returns true when the on-disk config-version differed from the bundled one. */
    private static boolean syncConfigVersion(YamlConfiguration bundled, YamlConfiguration user) {
        if (!bundled.contains("config-version", true)) {
            return false;
        }
        Object bundledVersion = bundled.get("config-version");
        if (bundledVersion.equals(user.get("config-version"))) {
            return false;
        }
        user.set("config-version", bundledVersion);
        return true;
    }

    private static void copyComments(YamlConfiguration from, YamlConfiguration to, String key) {
        to.setComments(key, from.getComments(key));
        to.setInlineComments(key, from.getInlineComments(key));
    }

    private static boolean isProtected(String key, Set<String> protectedSections) {
        for (String section : protectedSections) {
            if (key.equals(section) || key.startsWith(section + ".")) {
                return true;
            }
        }
        return false;
    }
}
