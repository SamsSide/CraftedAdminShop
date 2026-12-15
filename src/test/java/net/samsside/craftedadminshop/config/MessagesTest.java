package net.samsside.craftedadminshop.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    private static Messages messages(String adminYaml) throws Exception {
        YamlConfiguration admin = new YamlConfiguration();
        admin.loadFromString(adminYaml);
        return new Messages(admin, ConfigMerger.loadBundled("messages.yml"));
    }

    @Test
    void rendersPrefixAndPlaceholders() throws Exception {
        Messages m = messages("");

        String text = m.plain("purchase.success", false,
                Placeholder.unparsed("item", "Bread"), Placeholder.unparsed("price", "5 diamonds"));

        assertEquals("ѕʜᴏᴘ » You bought Bread for 5 diamonds.", text);
    }

    @Test
    void playerTextIsInsertedUnparsed() throws Exception {
        Messages m = messages("");

        Component c = m.render("player-not-online", false, Placeholder.unparsed("player", "<red>Evil</red>"));

        assertTrue(m.plain("player-not-online", false, Placeholder.unparsed("player", "<red>Evil</red>"))
                .contains("<red>Evil</red>"));
        assertFalse(c.children().isEmpty());
    }

    @Test
    void adminValueWinsAndMissingKeyFallsBackToTheBundledDefault() throws Exception {
        Messages m = messages("purchase:\n  busy: \"<prefix>Hold on.\"\n");

        assertEquals("ѕʜᴏᴘ » Hold on.", m.plain("purchase.busy", false));
        assertEquals("ѕʜᴏᴘ » That item just changed. Have another look.", m.plain("purchase.changed", false));
    }

    @Test
    void emptyStringSwitchesAMessageOff() throws Exception {
        Messages m = messages("purchase:\n  busy: \"\"\n");

        assertFalse(m.isEnabled("purchase.busy", false));
        assertEquals(Component.empty(), m.render("purchase.busy", false));
    }

    @Test
    void theBalanceLineAfterAPurchaseIsOffByDefault() throws Exception {
        Messages m = messages("");

        assertFalse(m.isEnabled("purchase.balance", false));
        assertTrue(m.isEnabled("purchase.success", false));
    }

    @Test
    void theBalanceLineCanBeSwitchedBackOn() throws Exception {
        Messages m = messages("purchase:\n  balance: \"<prefix>You have <balance> left.\"\n");

        assertEquals("ѕʜᴏᴘ » You have 5 left.",
                m.plain("purchase.balance", false, Placeholder.unparsed("balance", "5")));
    }

    @Test
    void unknownKeyRendersAsTheKeyNotNull() throws Exception {
        assertEquals("no.such.key", messages("").plain("no.such.key", false));
    }

    @Test
    void bedrockOverrideOnlyAppliesToBedrockViewers() throws Exception {
        Messages m = messages("bedrock:\n  purchase:\n    busy: \"Tap busy\"\n");

        assertEquals("Tap busy", m.plain("purchase.busy", true));
        assertEquals("ѕʜᴏᴘ » Still finishing your last purchase.", m.plain("purchase.busy", false));
    }

    @Test
    void bundledFileHoldsEverySpecKey() throws Exception {
        YamlConfiguration bundled = ConfigMerger.loadBundled("messages.yml");
        Set<String> keys = Set.of(
                "prefix", "no-permission", "player-only", "usage", "unknown-subcommand", "player-not-online",
                "unknown-shop", "unknown-entry", "unknown-currency", "invalid-number", "reloaded", "reload-failed",
                "reload.shop-failed", "reload.shop-failed-new", "command-failed",
                "purchase.success", "purchase.balance", "purchase.not-enough", "purchase.owned",
                "purchase.limit-player", "purchase.limit-player-total", "purchase.sold-out",
                "purchase.inventory-full", "purchase.busy", "purchase.locked", "purchase.changed",
                "purchase.loading", "purchase.unavailable", "purchase.refunded", "purchase.review",
                "purchase.staff-alert",
                "period.day", "period.week", "period.month", "period.total", "reset.format",
                "open.unknown-shop", "open.shop-closed", "open.no-access", "open.opened",
                "history.header", "history.line", "history.empty", "history.footer",
                "status.COMPLETE", "status.REFUNDED", "status.REVIEW", "status.PENDING", "status.CHARGED",
                "status.FAILED",
                "review.header", "review.line", "review.empty",
                "resolve.refunded", "resolve.completed", "resolve.not-in-review", "resolve.refund-failed",
                "resolve.give-items-by-hand",
                "currency.balance", "currency.changed", "currency.not-virtual", "currency.not-enough",
                "limits.reset");
        for (String key : keys) {
            assertTrue(bundled.isString(key), "messages.yml is missing " + key);
        }
        assertEquals(2, bundled.getInt("config-version"));
    }

    @Test
    void specDefaultsAreVerbatim() throws Exception {
        YamlConfiguration bundled = ConfigMerger.loadBundled("messages.yml");

        assertEquals("<green>ѕʜᴏᴘ</green> <dark_gray>»</dark_gray> ", bundled.getString("prefix"));
        assertEquals("<prefix><red>You need <price> for <white><item></white>. You have <balance>.",
                bundled.getString("purchase.not-enough"));
        assertEquals("<prefix><red>You can't buy <white><item></white> again <period>. It resets <reset>.",
                bundled.getString("purchase.limit-player"));
        assertEquals("in <time>", bundled.getString("reset.format"));
        assertEquals("<green>done", bundled.getString("status.COMPLETE"));
        assertEquals("<prefix><green>Reset <yellow><player></yellow>'s limits on <white><shop>/<entry></white> (<count> purchases).",
                bundled.getString("limits.reset"));
        assertEquals("<prefix><red>Shop <white><shop></white> didn't load: <reason>. The old copy is still live.",
                bundled.getString("reload.shop-failed"));
        assertEquals("<prefix><red>Shop <white><shop></white> didn't load: <reason>.",
                bundled.getString("reload.shop-failed-new"));
    }
}
