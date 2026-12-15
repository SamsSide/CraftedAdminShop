package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFilesTest {

    private static final Logger LOG = Logger.getLogger("test");

    @TempDir
    Path dir;

    @Test
    void freshInstallWritesDefaultsAndLoadsThemWithoutWarnings() throws Exception {
        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertTrue(Files.exists(dir.resolve("config.yml")));
        assertTrue(Files.exists(dir.resolve("messages.yml")));
        assertTrue(Files.exists(dir.resolve("menus.yml")));
        assertTrue(Files.exists(dir.resolve("shops/example.yml")));
        assertTrue(loaded.warnings().isEmpty(), loaded.warnings().toString());

        Settings s = loaded.settings();
        assertEquals("redsmp", s.serverContext());
        assertFalse(s.bedrockUnicodeFallback());
        assertEquals(1, s.currencies().size());
        CurrencyDef money = s.currency("money").orElseThrow();
        assertEquals(CurrencyType.CRAFTEDECONOMY, money.type());
        assertEquals("shop", money.account());
        assertEquals("<aqua><amount></aqua>", money.amountFormat());
        assertEquals("", money.icon());
        assertEquals("♦", money.bedrockSymbol());
    }

    @Test
    void theShippedExampleShopIsGenericAndUsesTheShippedCurrency() throws Exception {
        ConfigFiles.load(dir.toFile(), LOG);

        YamlConfiguration shop = YamlConfiguration.loadConfiguration(dir.resolve("shops/example.yml").toFile());
        assertEquals("money", shop.getString("currency"));
        assertEquals(java.util.Set.of("bread", "title_vip"), shop.getConfigurationSection("entries").getKeys(false));
        assertEquals(16, shop.getMapList("entries.bread.grants").get(0).get("amount"));
        assertEquals("material:BREAD", shop.getMapList("entries.bread.grants").get(0).get("item"));
        assertEquals(5, shop.getInt("entries.bread.price"));
        assertEquals(100, shop.getInt("entries.title_vip.price"));
        assertEquals("example.vip", shop.getMapList("entries.title_vip.grants").get(0).get("node"));
    }

    @Test
    void shopsFolderIsNotRewrittenWhenItExists() throws Exception {
        Files.createDirectories(dir.resolve("shops"));

        ConfigFiles.load(dir.toFile(), LOG);

        assertFalse(Files.exists(dir.resolve("shops/example.yml")));
    }

    @Test
    void mergeAddsMissingKeysKeepsUserValuesAndStampsTheVersion() throws Exception {
        Files.writeString(dir.resolve("config.yml"), """
                config-version: 2
                server-context: mine
                click-cooldown-ms: 500
                """);

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertEquals("mine", loaded.settings().serverContext());
        assertEquals(500, loaded.settings().clickCooldownMs());
        YamlConfiguration merged = YamlConfiguration.loadConfiguration(dir.resolve("config.yml").toFile());
        assertEquals(3, merged.getInt("config-version"));
        assertEquals(10, merged.getInt("purchase-timeout-seconds"));
        assertTrue(Files.exists(dir.resolve("config.yml.bak")), "the pre-merge copy is kept");
    }

    @Test
    void anAdminDeletedCurrencySectionIsNotResurrectedButAMissingOneIs() throws Exception {
        Files.writeString(dir.resolve("config.yml"), """
                config-version: 2
                currencies:
                  custom:
                    type: virtual
                """);

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertEquals(java.util.Set.of("custom"), loaded.settings().currencies().keySet(),
                "the shipped 'money' example is not merged into an existing currencies section");

        Path other = Files.createDirectory(dir.resolve("other"));
        Files.writeString(other.resolve("config.yml"), "config-version: 2\n");
        ConfigFiles.Loaded fresh = ConfigFiles.load(other.toFile(), LOG);
        assertTrue(fresh.settings().currencies().containsKey("money"), "absent section is copied");
    }

    @Test
    void brokenYamlIsNeverModifiedAndLoadFails() throws Exception {
        String broken = "config-version: 2\nclick-cooldown-ms: [unclosed\n";
        Files.writeString(dir.resolve("config.yml"), broken);

        assertThrows(ConfigFiles.LoadException.class, () -> ConfigFiles.load(dir.toFile(), LOG));

        assertEquals(broken, Files.readString(dir.resolve("config.yml")));
        assertFalse(Files.exists(dir.resolve("config.yml.bak")));
    }

    @Test
    void loadOrDefaultsFallsBackToTheBundledDefaultsOnBrokenYaml() throws Exception {
        Files.writeString(dir.resolve("config.yml"), "click-cooldown-ms: [unclosed\n");

        ConfigFiles.Loaded loaded = ConfigFiles.loadOrDefaults(dir.toFile(), LOG);

        assertEquals(300, loaded.settings().clickCooldownMs());
    }

    @Test
    void theDefaultsFallbackNeverCarriesTheBundledServerContext() throws Exception {
        Files.writeString(dir.resolve("config.yml"), "click-cooldown-ms: [unclosed\n");

        ConfigFiles.Loaded loaded = ConfigFiles.loadOrDefaults(dir.toFile(), LOG);

        // The bundled file says redsmp: a broken config on Testing must not grant with server=redsmp.
        assertEquals("", loaded.settings().serverContext(), "permission grants unavailable until the file is fixed");
    }

    @Test
    void v1FilesAreMigratedThenLoaded() throws Exception {
        try (var in = getClass().getResourceAsStream("/v1/config.yml")) {
            Files.write(dir.resolve("config.yml"), in.readAllBytes());
        }

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertTrue(Files.exists(dir.resolve("config-v1.yml.bak")));
        assertFalse(loaded.settings().logConsole());
        assertEquals("minecraft:block.note_block.pling",
                loaded.settings().sounds().resolve(SoundEvent.SUCCESS).orElseThrow().key().asString());
        assertTrue(loaded.warnings().isEmpty(), loaded.warnings().toString());
    }

    @Test
    void editedV1MenusMigrateThenMergeAndLoadWithoutWarnings() throws Exception {
        YamlConfiguration user = ConfigMerger.loadBundled(ConfigMigration.MENUS_V1_DEFAULT);
        user.set("shop.icons.close.name", "<red>Shut");
        Files.writeString(dir.resolve("menus.yml"), user.saveToString());

        ConfigFiles.Loaded loaded = ConfigFiles.load(dir.toFile(), LOG);

        assertTrue(loaded.warnings().isEmpty(), loaded.warnings().toString());
        assertEquals("<red>Shut", loaded.menus().shop().icon("close").name());
        assertEquals("<gray>Back to the categories.", loaded.menus().shop().icon("back").lore().get(0));
        YamlConfiguration now = YamlConfiguration.loadConfiguration(dir.resolve("menus.yml").toFile());
        assertEquals(2, now.getInt("config-version"));
        assertTrue(now.isSet("picker.icons.category.name"), "the merge added the new picker section");
    }

    @Test
    void aMenusFileThatCouldNotBeUpgradedIsNeverMergedOver() throws Exception {
        String v1 = ConfigMerger.bundledText(ConfigMigration.MENUS_V1_DEFAULT);
        Files.writeString(dir.resolve("menus.yml"), v1);
        // a read-only folder: the file still reads, but the menus-v1.yml.bak copy (and any save) fails
        assertTrue(dir.toFile().setWritable(false));
        try {
            org.junit.jupiter.api.Assumptions.assumeFalse(Files.isWritable(dir),
                    "running as root: a read-only folder can't be simulated");
            ConfigFiles.LoadException failure = assertThrows(ConfigFiles.LoadException.class,
                    () -> ConfigFiles.load(dir.toFile(), LOG));
            assertTrue(failure.getMessage().contains("menus.yml"), failure.getMessage());
        } finally {
            assertTrue(dir.toFile().setWritable(true));
        }
        assertEquals(v1, Files.readString(dir.resolve("menus.yml")), "left exactly as it was, still version 1");
    }

    @Test
    void pendingListsOnlyOldVersions() throws Exception {
        Files.writeString(dir.resolve("menus.yml"), "config-version: 1\n");
        Files.writeString(dir.resolve("messages.yml"), "config-version: 2\n");
        Files.writeString(dir.resolve("config.yml"), "broken: [\n");

        assertEquals(java.util.List.of("menus.yml"), ConfigMigration.pending(dir.toFile()));
    }
}
