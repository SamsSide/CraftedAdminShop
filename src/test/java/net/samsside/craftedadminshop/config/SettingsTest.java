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
                  purchase: "Not A Sound!"
                """);

        assertEquals(2000, s.clickCooldownMs());
        assertEquals(3, s.purchaseTimeoutSeconds());
        assertEquals(1, s.logKeepDays());
        assertEquals(0, s.confirmDefaultThreshold());
        assertEquals(ZoneId.of("UTC"), s.zone());
        assertTrue(s.sounds().purchase().isEmpty());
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
        assertEquals("entity.player.levelup", s.sounds().purchase().orElseThrow().asString().replace("minecraft:", ""));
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
                  click: ""
                bedrock:
                  unicode-fallback: true
                """);

        assertEquals("", s.serverContext());
        assertTrue(s.sounds().click().isEmpty());
        assertTrue(s.bedrockUnicodeFallback());
        assertEquals(1, warnings.size());
    }

    @Test
    void legacySoundNamesStillWork() throws Exception {
        Settings s = parse("sounds:\n  purchase: BLOCK_NOTE_BLOCK_PLING\n");

        assertEquals("minecraft:block.note_block.pling", s.sounds().purchase().orElseThrow().asString());
        assertTrue(warnings.isEmpty());
    }
}
