package net.samsside.craftedadminshop.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {

    private final List<String> warnings = new ArrayList<>();

    private Settings parse(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return Settings.from(config, warnings::add);
    }

    @Test
    void clampsOutOfRangeValues() throws Exception {
        Settings s = parse("""
                click-cooldown-ms: 99999
                purchase-timeout-seconds: 1
                logging:
                  keep-days: 0
                confirm:
                  default-threshold: -5
                timezone: Mars/Olympus
                sounds:
                  success:
                    sound: "Not A Sound!"
                """);

        assertEquals(2000, s.clickCooldownMs());
        assertEquals(3, s.purchaseTimeoutSeconds());
        assertEquals(1, s.logKeepDays());
        assertEquals(0, s.confirmDefaultThreshold());
        assertEquals(ZoneId.of("UTC"), s.zone());
        assertTrue(s.sounds().resolve(SoundEvent.SUCCESS).isEmpty());
        assertEquals(6, warnings.size(), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("click-cooldown-ms") && w.contains("2000")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("timezone") && w.contains("Mars/Olympus")));
    }

    @Test
    void disablesInvalidCurrencyWithWarning() throws Exception {
        Settings s = parse("""
                currencies:
                  good:
                    type: virtual
                    name: "gems"
                  BadId:
                    type: virtual
                  no_type:
                    name: "x"
                  weird_type:
                    type: gold
                  no_account:
                    type: craftedeconomy
                  bad_item:
                    type: item
                    item: "emerald"
                  no_amount:
                    type: virtual
                    amount-format: "<aqua>lots</aqua>"
                """);

        assertEquals(List.of("good"), List.copyOf(s.currencies().keySet()));
        assertEquals(6, warnings.size(), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("currencies.no_account") && w.contains("account")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("currencies.bad_item.item")));
        assertTrue(warnings.stream().anyMatch(w -> w.contains("currencies.no_amount") && w.contains("<amount>")));
    }

    @Test
    void parsesTheThreeCurrencyTypes() throws Exception {
        Settings s = parse("""
                currencies:
                  money:
                    type: CraftedEconomy
                    account: shop
                    name: "money"
                    name-singular: "money"
                    amount-format: "<aqua><amount></aqua>"
                    icon: "crafteddesign:sb_f_diamonds"
                    bedrock-symbol: "♦"
                  shards:
                    type: item
                    item: "itemsadder:ns:shard"
                    name: "shards"
                  pts:
                    type: item
                    item: "material:EMERALD"
                  v:
                    type: virtual
                """);

        assertTrue(warnings.isEmpty(), warnings.toString());
        CurrencyDef money = s.currency("money").orElseThrow();
        assertEquals(CurrencyType.CRAFTEDECONOMY, money.type());
        assertEquals("shop", money.account());
        assertEquals("", money.item());
        assertEquals("crafteddesign:sb_f_diamonds", money.icon());
        CurrencyDef shards = s.currency("shards").orElseThrow();
        assertEquals("itemsadder:ns:shard", shards.item());
        assertEquals("shards", shards.nameSingular(), "singular defaults to the plural name");
        assertEquals("♦", shards.bedrockSymbol(), "default symbol");
        assertEquals("<aqua><amount></aqua>", shards.amountFormat());
        assertEquals(CurrencyType.VIRTUAL, s.currency("v").orElseThrow().type());
        assertEquals(Optional.empty(), s.currency("missing"));
    }

    @Test
    void invalidIconIsDroppedButCurrencyKept() throws Exception {
        Settings s = parse("""
                currencies:
                  v:
                    type: virtual
                    icon: "not an id"
                """);

        assertEquals("", s.currency("v").orElseThrow().icon());
        assertEquals(1, warnings.size());
    }

    @Test
    void defaultsMatchTheSpecWhenKeysAreAbsent() throws Exception {
        Settings s = parse("config-version: 2\n");

        assertEquals("redsmp", s.serverContext());
        assertEquals(ZoneId.of("Europe/London"), s.zone());
        assertEquals(300, s.clickCooldownMs());
        assertEquals(10, s.purchaseTimeoutSeconds());
        assertEquals(0, s.confirmDefaultThreshold());
        assertFalse(s.bedrockUnicodeFallback());
        assertTrue(s.sounds().enabled());
        assertTrue(s.logConsole());
        assertTrue(s.logFile());
        assertEquals(30, s.logKeepDays());
        assertTrue(s.currencies().isEmpty());
        assertTrue(warnings.isEmpty());
    }

    @Test
    void blankServerContextWarnsAndSilentSoundIsAllowed() throws Exception {
        Settings s = parse("""
                server-context: "  "
                sounds:
                  click:
                    sound: ""
                bedrock:
                  unicode-fallback: true
                """);

        assertEquals("", s.serverContext());
        assertTrue(s.sounds().resolve(SoundEvent.CLICK).isEmpty());
        assertTrue(s.sounds().resolve(SoundEvent.BACK).isPresent(), "a silent event leaves the others alone");
        assertTrue(s.bedrockUnicodeFallback());
        assertEquals(1, warnings.size());
    }

    @Test
    void legacySoundNamesStillWork() throws Exception {
        Settings s = parse("sounds:\n  success:\n    sound: BLOCK_NOTE_BLOCK_PLING\n");

        assertEquals("minecraft:block.note_block.pling", s.sounds().resolve(SoundEvent.SUCCESS).orElseThrow().key().asString());
        assertTrue(warnings.isEmpty());
    }

    /** The shared set from spec 4.1 / the UI rule: event, sound, volume, pitch. */
    private static final Object[][] TABLE = {
            {SoundEvent.OPEN, "open", "minecraft:item.book.page_turn", 0.6f, 1.0f},
            {SoundEvent.CLICK, "click", "minecraft:ui.button.click", 0.4f, 1.0f},
            {SoundEvent.BACK, "back", "minecraft:ui.button.click", 0.4f, 0.8f},
            {SoundEvent.PAGE, "page", "minecraft:item.book.page_turn", 0.6f, 1.3f},
            {SoundEvent.SUCCESS, "success", "minecraft:entity.experience_orb.pickup", 0.7f, 1.2f},
            {SoundEvent.BIG_REWARD, "big-reward", "minecraft:entity.player.levelup", 0.7f, 1.0f},
            {SoundEvent.ERROR, "error", "minecraft:block.note_block.bass", 0.8f, 0.6f},
            {SoundEvent.TOGGLE_ON, "toggle-on", "minecraft:block.note_block.pling", 0.6f, 1.6f},
            {SoundEvent.TOGGLE_OFF, "toggle-off", "minecraft:block.note_block.pling", 0.6f, 0.8f},
            {SoundEvent.CONFIRM, "confirm", "minecraft:block.note_block.chime", 0.6f, 1.0f},
    };

    private static void assertTable(SoundSet set) {
        assertEquals(SoundEvent.values().length, TABLE.length);
        for (Object[] row : TABLE) {
            SoundEvent event = (SoundEvent) row[0];
            assertEquals(row[1], event.configKey());
            SoundSpec spec = set.resolve(event).orElseThrow();
            assertEquals(row[2], spec.key().asString(), event.toString());
            assertEquals((float) row[3], spec.volume(), 0.0001f, event + " volume");
            assertEquals((float) row[4], spec.pitch(), 0.0001f, event + " pitch");
        }
    }

    @Test
    void soundDefaultsMatchTheSharedSetWhenTheSectionIsAbsent() throws Exception {
        Settings s = parse("config-version: 3\n");

        assertTrue(s.sounds().enabled());
        assertTable(s.sounds());
        assertTrue(warnings.isEmpty());
    }

    @Test
    void theBundledConfigCarriesTheSharedSet() throws Exception {
        Settings s = ConfigFiles.defaults().settings();

        assertTrue(s.sounds().enabled());
        assertTable(s.sounds());
        assertEquals(3, ConfigMerger.loadBundled("config.yml").getInt("config-version"));
    }

    @Test
    void soundVolumeAndPitchAreClamped() throws Exception {
        Settings s = parse("""
                sounds:
                  open:
                    volume: 9
                    pitch: 0.1
                  click:
                    volume: -1
                    pitch: 7
                  back:
                    volume: lots
                """);

        SoundSpec open = s.sounds().resolve(SoundEvent.OPEN).orElseThrow();
        assertEquals(2f, open.volume());
        assertEquals(0.5f, open.pitch());
        SoundSpec click = s.sounds().resolve(SoundEvent.CLICK).orElseThrow();
        assertEquals(0f, click.volume());
        assertEquals(2f, click.pitch());
        assertEquals(0.4f, s.sounds().resolve(SoundEvent.BACK).orElseThrow().volume(), "non-number: the default");
        assertEquals(5, warnings.size(), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("sounds.open.volume") && w.contains("clamped to 2.0")));
    }

    @Test
    void anUnknownSoundSilencesOnlyThatEventWithOneWarning() throws Exception {
        Settings s = parse("sounds:\n  error:\n    sound: \"No Such Sound!\"\n");

        assertTrue(s.sounds().resolve(SoundEvent.ERROR).isEmpty());
        assertTrue(s.sounds().resolve(SoundEvent.SUCCESS).isPresent());
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("sounds.error.sound"));
    }

    @Test
    void soundsEnabledFalseSilencesEverything() throws Exception {
        Settings s = parse("sounds:\n  enabled: false\n");

        assertFalse(s.sounds().enabled());
        for (SoundEvent event : SoundEvent.values()) {
            assertTrue(s.sounds().resolve(event).isEmpty(), event.toString());
        }
    }

    @Test
    void aSoundEventThatIsNotASectionWarnsAndUsesTheDefault() throws Exception {
        Settings s = parse("sounds:\n  click: entity.player.levelup\n");

        assertEquals("minecraft:ui.button.click", s.sounds().resolve(SoundEvent.CLICK).orElseThrow().key().asString());
        assertEquals(1, warnings.size(), warnings.toString());
    }
}
