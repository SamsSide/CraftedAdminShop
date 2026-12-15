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

        boolean migrated = ConfigMigration.migrateOldFiles(dir.toFile(), LOG);

        assertTrue(migrated);
        assertEquals(v1, Files.readString(dir.resolve("config-v1.yml.bak")), "the old file is kept verbatim");
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(3, now.getInt("config-version"));
        assertEquals("block.note_block.pling", now.getString("sounds.success.sound"));
        assertEquals("block.note_block.bass", now.getString("sounds.error.sound"), "untouched defaults stay");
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

        assertTrue(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(v1, Files.readString(dir.resolve("messages-v1.yml.bak")));
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("messages.yml").toFile());
        assertEquals(2, now.getInt("config-version"));
        assertTrue(now.isString("purchase.success"));
    }

    @Test
    void leavesCurrentFilesAlone() throws Exception {
        String v3 = "config-version: 3\nsounds:\n  success:\n    sound: \"\"\n";
        Files.writeString(dir.resolve("config.yml"), v3);
        Files.writeString(dir.resolve("messages.yml"), "config-version: 2\nprefix: \"x\"\n");

        assertFalse(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(v3, Files.readString(dir.resolve("config.yml")));
        assertFalse(new File(dir.toFile(), "config-v2.yml.bak").exists());
        assertFalse(new File(dir.toFile(), "config-v1.yml.bak").exists());
        assertFalse(new File(dir.toFile(), "messages-v1.yml.bak").exists());
    }

    @Test
    void silentSoundStaysSilent() throws Exception {
        Files.writeString(dir.resolve("config.yml"),
                "config-version: 1\nsettings:\n  sound-on-success: \"\"\n  log-transactions: true\n");

        ConfigMigration.migrateOldFiles(dir.toFile(), LOG);

        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals("", now.getString("sounds.success.sound"));
        assertTrue(now.getBoolean("logging.console"));
    }

    @Test
    void anExistingBackupIsNeverOverwritten() throws Exception {
        Files.writeString(dir.resolve("config-v1.yml.bak"), "older backup");
        Files.writeString(dir.resolve("config.yml"), fixture("config.yml"));

        ConfigMigration.migrateOldFiles(dir.toFile(), LOG);

        assertEquals("older backup", Files.readString(dir.resolve("config-v1.yml.bak")));
        assertTrue(Files.exists(dir.resolve("config-v1.yml.bak.2")));
    }

    @Test
    void anUnparsableFileIsLeftUntouched() throws Exception {
        String broken = "config-version: 1\n  : : bad\n\t- [";
        Files.writeString(dir.resolve("config.yml"), broken);

        assertFalse(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(broken, Files.readString(dir.resolve("config.yml")));
    }

    // ------------------------------------------------------------------ v2 -> v3 (per-event sounds)

    private static String v2Fixture() throws IOException {
        try (var in = ConfigMigrationTest.class.getResourceAsStream("/v2/config.yml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void migratesV2SoundsIntoPerEventSections() throws Exception {
        String v2 = v2Fixture();
        Files.writeString(dir.resolve("config.yml"), v2);

        assertTrue(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(v2, Files.readString(dir.resolve("config-v2.yml.bak")), "the old file is kept verbatim");
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(3, now.getInt("config-version"));
        assertEquals("block.note_block.pling", now.getString("sounds.success.sound"), "purchase carried");
        assertEquals("", now.getString("sounds.error.sound"), "an empty refused stays silent");
        assertEquals("ui.button.click", now.getString("sounds.click.sound"), "click carried");
        assertTrue(now.getBoolean("sounds.enabled"));
        assertEquals(0.7, now.getDouble("sounds.success.volume"), 0.0001);
        assertEquals(1.2, now.getDouble("sounds.success.pitch"), 0.0001);
        assertEquals("item.book.page_turn", now.getString("sounds.open.sound"), "the other events get the defaults");
        assertEquals("block.note_block.chime", now.getString("sounds.confirm.sound"));
        for (String old : new String[] {"purchase", "refused"}) {
            assertFalse(now.isSet("sounds." + old), "sounds." + old + " is gone");
        }
        assertTrue(now.isConfigurationSection("sounds.click"), "sounds.click is a section now");
    }

    @Test
    void v2MigrationKeepsEverythingElseAndTheComments() throws Exception {
        Files.writeString(dir.resolve("config.yml"), v2Fixture());

        ConfigMigration.migrateOldFiles(dir.toFile(), LOG);

        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(450, now.getInt("click-cooldown-ms"), "an admin's value survives");
        assertEquals("redsmp", now.getString("server-context"));
        assertEquals("Europe/London", now.getString("timezone"));
        assertEquals("craftedeconomy", now.getString("currencies.money.type"));
        assertTrue(now.getBoolean("logging.file"));
        String text = Files.readString(dir.resolve("config.yml"));
        assertTrue(text.contains("# Internal schema version"), "comments outside sounds survive");
        assertTrue(text.contains("# A purchase went through."), "the new sections carry their comments");
        assertTrue(text.indexOf("\nsounds:") < text.indexOf("\nlogging:"), "sounds stays where it was");
    }

    @Test
    void v2StepIsPureAndOnlyTouchesSounds() throws Exception {
        YamlConfiguration user = new YamlConfiguration();
        user.loadFromString("config-version: 2\nfoo: bar\nsounds:\n  purchase: ENTITY_PLAYER_LEVELUP\n  click: \"\"\n");
        YamlConfiguration bundled = ConfigMerger.loadBundled("config.yml");

        ConfigMigration.migrateV2ToV3(user, bundled, LOG);

        assertEquals(3, user.getInt("config-version"));
        assertEquals("bar", user.getString("foo"));
        assertEquals("ENTITY_PLAYER_LEVELUP", user.getString("sounds.success.sound"), "values are carried verbatim");
        assertEquals("", user.getString("sounds.click.sound"));
        assertEquals("block.note_block.bass", user.getString("sounds.error.sound"), "refused was never set: default");
    }

    @Test
    void v1ConfigEndsAtV3ThroughTheFullLoad() throws Exception {
        Files.writeString(dir.resolve("config.yml"), fixture("config.yml"));

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertTrue(Files.exists(dir.resolve("config-v1.yml.bak")));
        assertFalse(Files.exists(dir.resolve("config-v2.yml.bak")), "one hop from the 1.x file to the current one");
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(3, now.getInt("config-version"));
        assertEquals("block.note_block.pling", now.getString("sounds.success.sound"));
        assertEquals("minecraft:block.note_block.pling",
                loaded.settings().sounds().resolve(SoundEvent.SUCCESS).orElseThrow().key().asString());
        assertTrue(loaded.warnings().isEmpty(), loaded.warnings().toString());
    }

    @Test
    void v2ConfigLoadsWithTheCarriedSoundsAndNothingToMerge() throws Exception {
        Files.writeString(dir.resolve("config.yml"), v2Fixture());

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        SoundSet sounds = loaded.settings().sounds();
        assertEquals("minecraft:block.note_block.pling", sounds.resolve(SoundEvent.SUCCESS).orElseThrow().key().asString());
        assertTrue(sounds.resolve(SoundEvent.ERROR).isEmpty(), "refused \"\" kept that event silent");
        assertEquals("minecraft:ui.button.click", sounds.resolve(SoundEvent.CLICK).orElseThrow().key().asString());
        assertEquals("minecraft:item.book.page_turn", sounds.resolve(SoundEvent.OPEN).orElseThrow().key().asString());
        assertEquals(450, loaded.settings().clickCooldownMs());
        assertTrue(loaded.warnings().isEmpty(), loaded.warnings().toString());
        assertFalse(Files.exists(dir.resolve("config.yml.bak")), "the migration already wrote everything: no merge");
    }

    @Test
    void anUnparsableV2FileIsLeftUntouched() throws Exception {
        String broken = "config-version: 2\nsounds: [unclosed\n";
        Files.writeString(dir.resolve("config.yml"), broken);

        assertFalse(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(broken, Files.readString(dir.resolve("config.yml")));
        assertFalse(Files.exists(dir.resolve("config-v2.yml.bak")));
    }

    @Test
    void setScalarFollowsANestedPathAndKeepsComments() {
        String yaml = "# top\nsounds:\n  # c\n  open:\n    sound: a\n  success:\n    sound: b\n    volume: 1\nother:\n  success:\n    sound: z\n";

        String out = ConfigMigration.setScalar(yaml, new String[] {"sounds", "success", "sound"}, "NEW");

        assertEquals("# top\nsounds:\n  # c\n  open:\n    sound: a\n  success:\n    sound: NEW\n    volume: 1\nother:\n  success:\n    sound: z\n", out);
    }

    private static String bundled(String name) throws IOException {
        return ConfigMerger.bundledText(name);
    }

    @Test
    void untouchedV1MenusBecomeTheV2Default() throws Exception {
        String v1 = bundled(ConfigMigration.MENUS_V1_DEFAULT);
        Files.writeString(dir.resolve("menus.yml"), v1);

        assertTrue(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(v1, Files.readString(dir.resolve("menus-v1.yml.bak")), "the old file is kept verbatim");
        assertEquals(bundled("menus.yml"), Files.readString(dir.resolve("menus.yml")), "the new default, comments too");
    }

    @Test
    void editedV1MenusKeepTheEditsAndTakeTheNewDefaultsElsewhere() throws Exception {
        YamlConfiguration user = ConfigMerger.loadBundled(ConfigMigration.MENUS_V1_DEFAULT);
        user.set("shop.icons.close.name", "<red>Shut");
        user.set("shop.states.owned.lore", java.util.List.of("", "<green>Yours"));
        Files.writeString(dir.resolve("menus.yml"), user.saveToString());

        assertTrue(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));

        assertEquals(user.saveToString(), Files.readString(dir.resolve("menus-v1.yml.bak")), "backup written");
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("menus.yml").toFile());
        assertEquals(2, now.getInt("config-version"));
        assertEquals("<red>Shut", now.getString("shop.icons.close.name"), "an edit is kept");
        assertTrue(Files.readString(dir.resolve("menus.yml")).contains("The entry rows stay empty."),
                "untouched 2.0 comments take the 2.1 wording");
        assertEquals(java.util.List.of("", "<green>Yours"), now.getStringList("shop.states.owned.lore"));
        assertEquals(java.util.List.of("", "<gray>Price: <price>", "<limit-lines>", "", "<hint>"),
                now.getStringList("shop.states.cant-afford.lore"), "an untouched default takes the new value");
        assertFalse(now.isSet("shop.icons.balance"), "a dropped default goes");
        assertFalse(now.isSet("shop.hints.category-other"));
        assertFalse(now.isSet("shop.lines.category-selected"));
        assertTrue(now.isSet("shop.lines.limit"), "an unchanged default that v2 keeps stays");
    }

    @Test
    void anEditedDroppedKeyIsKept() throws Exception {
        YamlConfiguration user = ConfigMerger.loadBundled(ConfigMigration.MENUS_V1_DEFAULT);
        user.set("shop.icons.balance.name", "<gold>Money");
        YamlConfiguration v1 = ConfigMerger.loadBundled(ConfigMigration.MENUS_V1_DEFAULT);

        ConfigMigration.migrateMenusV1ToV2(user, v1, ConfigMerger.loadBundled("menus.yml"));

        assertEquals("<gold>Money", user.getString("shop.icons.balance.name"));
        assertFalse(user.isSet("shop.icons.balance.fallback"), "its untouched siblings go");
    }

    @Test
    void v2MenusAreLeftAlone() throws Exception {
        String v2 = bundled("menus.yml");
        Files.writeString(dir.resolve("menus.yml"), v2);

        assertFalse(ConfigMigration.migrateOldFiles(dir.toFile(), LOG));
        assertEquals(v2, Files.readString(dir.resolve("menus.yml")));
        assertFalse(Files.exists(dir.resolve("menus-v1.yml.bak")));
    }
}
