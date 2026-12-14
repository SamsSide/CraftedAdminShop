package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigMigrationTest {

    private static final Logger LOG = Logger.getLogger("test");

    @TempDir
    Path dir;

    private static String fixture(String name) throws IOException {
        try (var in = ConfigMigrationTest.class.getResourceAsStream("/v1/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void migratesV1SoundAndLogging() throws Exception {
        String v1 = fixture("config.yml");
        Files.writeString(dir.resolve("config.yml"), v1);

        boolean migrated = ConfigMigration.migrateIfV1(dir.toFile(), LOG);

        assertTrue(migrated);
        assertEquals(v1, Files.readString(dir.resolve("config-v1.yml.bak")), "the old file is kept verbatim");
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(2, now.getInt("config-version"));
        assertEquals("block.note_block.pling", now.getString("sounds.purchase"));
        assertFalse(now.getBoolean("logging.console"));
        assertTrue(now.getBoolean("logging.file"), "untouched defaults stay");
        assertFalse(now.isSet("shop-entries"), "1.x entries are not carried over");
        assertTrue(Files.readString(dir.resolve("config.yml")).contains("# Internal schema version"),
                "the default's comments survive the carry-over");
    }

    @Test
    void migratesV1MessagesToTheV2Default() throws Exception {
        String v1 = fixture("messages.yml");
        Files.writeString(dir.resolve("messages.yml"), v1);

        assertTrue(ConfigMigration.migrateIfV1(dir.toFile(), LOG));

        assertEquals(v1, Files.readString(dir.resolve("messages-v1.yml.bak")));
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("messages.yml").toFile());
        assertEquals(2, now.getInt("config-version"));
        assertTrue(now.isString("purchase.success"));
    }

    @Test
    void leavesV2Alone() throws Exception {
        String v2 = "config-version: 2\nsounds:\n  purchase: \"\"\n";
        Files.writeString(dir.resolve("config.yml"), v2);
        Files.writeString(dir.resolve("messages.yml"), "config-version: 2\nprefix: \"x\"\n");

        assertFalse(ConfigMigration.migrateIfV1(dir.toFile(), LOG));

        assertEquals(v2, Files.readString(dir.resolve("config.yml")));
        assertFalse(new File(dir.toFile(), "config-v1.yml.bak").exists());
        assertFalse(new File(dir.toFile(), "messages-v1.yml.bak").exists());
    }

    @Test
    void silentSoundStaysSilent() throws Exception {
        Files.writeString(dir.resolve("config.yml"),
                "config-version: 1\nsettings:\n  sound-on-success: \"\"\n  log-transactions: true\n");

        ConfigMigration.migrateIfV1(dir.toFile(), LOG);

        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals("", now.getString("sounds.purchase"));
        assertTrue(now.getBoolean("logging.console"));
    }

    @Test
    void anExistingBackupIsNeverOverwritten() throws Exception {
        Files.writeString(dir.resolve("config-v1.yml.bak"), "older backup");
        Files.writeString(dir.resolve("config.yml"), fixture("config.yml"));

        ConfigMigration.migrateIfV1(dir.toFile(), LOG);

        assertEquals("older backup", Files.readString(dir.resolve("config-v1.yml.bak")));
        assertTrue(Files.exists(dir.resolve("config-v1.yml.bak.2")));
    }

    @Test
    void anUnparsableFileIsLeftUntouched() throws Exception {
        String broken = "config-version: 1\n  : : bad\n\t- [";
        Files.writeString(dir.resolve("config.yml"), broken);

        assertFalse(ConfigMigration.migrateIfV1(dir.toFile(), LOG));

        assertEquals(broken, Files.readString(dir.resolve("config.yml")));
    }
}
