package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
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
 * example {@code currencies} an operator deliberately deleted.
 *
 * <p>Works on plain files and classpath resources, so it needs no server and no plugin instance.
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

    /**
     * Merges the bundled resource {@code fileName} into {@code dataFolder/fileName}. A missing file is
     * written verbatim from the jar (comments and blank lines intact). A file that cannot be parsed is
     * never touched: the exception propagates.
     */
    public static Result merge(File dataFolder, String fileName, Set<String> protectedSections)
            throws IOException, InvalidConfigurationException {

        File target = new File(dataFolder, fileName);
        if (!target.exists()) {
            writeBundled(fileName, target);
            return new Result(fileName, true, List.of());
        }

        YamlConfiguration bundled = loadBundled(fileName);
        YamlConfiguration user = new YamlConfiguration();
        user.load(target);

        List<String> added = new ArrayList<>();
        copyMissingProtectedSections(bundled, user, protectedSections, added);
        copyMissingKeys(bundled, user, protectedSections, added);

        boolean versionChanged = syncConfigVersion(bundled, user);
        if (!added.isEmpty() || versionChanged) {
            Files.copy(target.toPath(), new File(dataFolder, fileName + ".bak").toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
            user.save(target);
        }
        return new Result(fileName, false, added);
    }

    /** Loads the pristine copy shipped inside the jar. Never touches disk. */
    public static YamlConfiguration loadBundled(String fileName)
            throws IOException, InvalidConfigurationException {

        try (InputStream stream = openBundled(fileName);
             Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            YamlConfiguration bundled = new YamlConfiguration();
            bundled.load(reader);
            return bundled;
        }
    }

    /** Copies the bundled resource to {@code target} byte for byte, creating parent folders. */
    public static void writeBundled(String fileName, File target) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Could not create folder " + parent);
        }
        try (InputStream stream = openBundled(fileName)) {
            Files.copy(stream, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The bundled resource as text, exactly as shipped (comments and blank lines intact). */
    public static String bundledText(String fileName) throws IOException {
        try (InputStream stream = openBundled(fileName)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream openBundled(String fileName) throws IOException {
        InputStream stream = ConfigMerger.class.getResourceAsStream("/" + fileName);
        if (stream == null) {
            throw new IOException("Bundled resource '" + fileName + "' is missing from the plugin jar");
        }
        return stream;
    }

    private static void copyMissingProtectedSections(YamlConfiguration bundled, YamlConfiguration user,
                                                     Set<String> protectedSections, List<String> added) {
        for (String section : protectedSections) {
            if (user.contains(section, true) || !bundled.contains(section, true)) {
                continue;
            }
            ConfigurationSection source = bundled.getConfigurationSection(section);
            if (source == null) {
                user.set(section, bundled.get(section));
            } else {
                user.createSection(section, source.getValues(true));
            }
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
