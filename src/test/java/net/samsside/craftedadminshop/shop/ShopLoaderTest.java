package net.samsside.craftedadminshop.shop;

import net.samsside.craftedadminshop.config.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.samsside.craftedadminshop.shop.ShopFixtures.entry;
import static net.samsside.craftedadminshop.shop.ShopFixtures.shop;
import static net.samsside.craftedadminshop.shop.ShopFixtures.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopLoaderTest {

    @TempDir
    File dir;

    private final Settings settings = ShopFixtures.settings();

    private LoadReport load() {
        return ShopLoader.loadAll(dir, settings);
    }

    private void copyResource(String resource, String fileName) throws IOException {
        try (InputStream in = getClass().getResourceAsStream(resource)) {
            Files.copy(in, new File(dir, fileName).toPath());
        }
    }

    @Test
    void loadsFullExample() throws IOException {
        copyResource("/shops/full.yml", "full.yml");

        LoadReport report = load();

        assertEquals(List.of(), report.errors());
        assertEquals(List.of(), report.warnings());
        assertEquals(List.of("Shop full: 5 entries, currency gems"), report.infos());
        Shop shop = report.shops().get("full");
        assertEquals("full", shop.id());
        assertEquals("<dark_gray>Full Shop", shop.title());
        assertEquals("itemsadder:demo:logo", shop.iconRef());
        assertEquals(List.of("<gray>Line one.", "<gray>Line two."), shop.description());
        assertEquals("gems", shop.currencyId());
        assertEquals("demo.shop.open", shop.openPermission());
        assertEquals(50, shop.confirmAt());
        assertTrue(shop.enabled());
        // categories sorted by order: food (1) before tools (2)
        assertEquals(List.of("food", "tools"), shop.categories().stream().map(Category::id).toList());
        // entries sorted by order, ties in file order: disabled_one (0), bread (1), pickaxe (2), vip (3), pass (4)
        assertEquals(List.of("disabled_one", "bread", "pickaxe", "vip", "pass"),
                shop.entries().stream().map(Entry::id).toList());
        assertEquals(List.of("disabled_one", "pickaxe"),
                shop.entriesIn("tools").stream().map(Entry::id).toList());

        Entry pickaxe = shop.entry("pickaxe").orElseThrow();
        assertEquals("tools", pickaxe.categoryId());
        assertEquals("itemsadder:demo:pickaxe", pickaxe.iconRef());
        assertEquals(20, pickaxe.price());
        assertEquals("gems", pickaxe.currencyId());
        assertEquals("demo.buy.tools", pickaxe.buyPermission());
        assertTrue(pickaxe.hideWhenLocked());
        assertEquals("demo preview {player} pickaxe", pickaxe.previewCommand());
        assertEquals(new PeriodLimits(1, 0, 0, 0), pickaxe.limits().player());
        assertEquals(new PeriodLimits(100, 10, 0, 0), pickaxe.limits().global());
        assertEquals(List.of(new Grant.ItemGrant("itemsadder:demo:pickaxe", new byte[0], 1),
                new Grant.CommandGrant("demo log {player} pickaxe", 0)), pickaxe.grants());

        Entry bread = shop.entry("bread").orElseThrow();
        assertEquals("coins", bread.currencyId(), "entry currency overrides the shop default");
        assertEquals(16, bread.iconAmount());
        assertEquals(List.of("<gray>Tasty."), bread.lore());
        assertEquals(ConfirmMode.AUTO, bread.confirm());

        Entry vip = shop.entry("vip").orElseThrow();
        assertEquals(new Grant.PermissionGrant("demo.vip", false), vip.grants().get(0));
        assertEquals(new Grant.PermissionGrant("demo.vip.global", true), vip.grants().get(1));
        assertEquals(new Grant.CrateOwnershipGrant("Demo_Reward-1"), vip.grants().get(2));
        assertEquals(new Grant.CurrencyGrant("gems", 3), vip.grants().get(3));

        Entry pass = shop.entry("pass").orElseThrow();
        assertEquals("demo.pass", pass.ownedPermission());
        assertEquals(ConfirmMode.NEVER, pass.confirm());
        assertEquals(new Grant.CommandGrant("demo pass {player}", 2), pass.grants().get(0));

        Entry disabled = shop.entry("disabled_one").orElseThrow();
        assertFalse(disabled.enabled());
        assertEquals("disabled_one", disabled.name(), "name defaults to the entry id");
        assertEquals("material:STONE", disabled.iconRef(), "icon is borrowed from the first item grant");
    }

    @Test
    void loadsBundledExample() throws IOException {
        copyResource("/shops/example.yml", "example.yml");

        LoadReport report = load();

        assertEquals(List.of(), report.errors());
        assertEquals(List.of(), report.warnings());
        assertEquals(List.of("Shop example: 2 entries, currency money"), report.infos());
        assertTrue(report.shops().get("example").entry("title_vip").orElseThrow().oneTime());
    }

    @Test
    void layoutIsListByDefaultAndCentredWhenAsked() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));
        write(dir, "b.yml", "layout: centred\n" + shop(entry("x", "")));
        write(dir, "c.yml", "layout: Centered\n" + shop(entry("x", "")));
        write(dir, "d.yml", "layout: sideways\n" + shop(entry("x", "")));
        write(dir, "e.yml", "layout: [centred]\n" + shop(entry("x", "")));

        LoadReport report = load();

        assertEquals(List.of(), report.errors());
        assertFalse(report.shops().get("a").centred());
        assertTrue(report.shops().get("b").centred());
        assertTrue(report.shops().get("c").centred());
        assertFalse(report.shops().get("d").centred());
        assertFalse(report.shops().get("e").centred(), "a non-text layout still loads the shop");
        assertEquals(List.of("Shop d: layout 'sideways' must be list or centred; using list.",
                "Shop e: layout '(not a word)' must be list or centred; using list."), report.warnings());
    }

    @Test
    void skipsEntryWithUnknownCurrency() throws IOException {
        write(dir, "a.yml", shop(entry("good", "") + entry("bad", "    currency: nope\n")));

        LoadReport report = load();

        assertEquals(List.of(), report.errors());
        assertEquals(List.of("Shop a: entry bad skipped: unknown or disabled currency 'nope'."), report.warnings());
        assertEquals(List.of("good"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertEquals(List.of("Shop a: 1 entries, currency gems"), report.infos());
    }

    @Test
    void skipsEntryWithNoGrants() throws IOException {
        write(dir, "a.yml", """
                currency: gems
                entries:
                  empty:
                    icon: "material:STONE"
                    price: 5
                    grants: []
                  missing:
                    icon: "material:STONE"
                    price: 5
                  unknown_type:
                    icon: "material:STONE"
                    price: 5
                    grants:
                      - type: teleport
                """);

        LoadReport report = load();

        assertEquals(List.of(
                "Shop a: entry empty skipped: it has no grants.",
                "Shop a: entry missing skipped: it has no grants.",
                "Shop a: entry unknown_type skipped: grant 1: unknown grant type 'teleport'.",
                "Shop a: has no usable entries."), report.warnings());
        assertTrue(report.shops().get("a").entries().isEmpty());
    }

    @Test
    void skipsShopWithYamlError() throws IOException {
        write(dir, "broken.yml", "currency: gems\nentries: [unclosed\n  - nope: {\n");
        write(dir, "fine.yml", shop(entry("x", "")));
        write(dir, "badcurrency.yml", "currency: nope\nentries: {}\n");
        write(dir, "Bad Id.yml", shop(entry("x", "")));
        write(dir, "notes.txt", "ignored");

        LoadReport report = load();

        assertEquals(List.of("fine"), List.copyOf(report.shops().keySet()));
        assertEquals(Set.of("broken", "badcurrency"), report.failedShops());
        assertEquals(3, report.errors().size(), report.errors().toString());
        assertTrue(report.errors().stream().anyMatch(e -> e.startsWith("Shop file broken.yml skipped: YAML error: ")),
                report.errors().toString());
        assertTrue(report.errors().contains(
                "Shop file badcurrency.yml skipped: default currency 'nope' is unknown or disabled in config.yml."));
        assertTrue(report.errors().stream().anyMatch(e -> e.startsWith("Shop file Bad Id.yml skipped: the id ")));
    }

    @Test
    void rejectsBadNodeAndPrice() throws IOException {
        write(dir, "a.yml", shop(entry("ok", "")
                + entry("zero_price", "").replace("price: 10", "price: 0")
                + entry("huge_price", "").replace("price: 10", "price: 1000000001")
                + entry("max_price", "").replace("price: 10", "price: 1000000000")
                + entry("float_price", "").replace("price: 10", "price: 2.5")
                + entry("bad_buy_node", "    buy-permission: \"Bad Node!\"\n")
                + entry("bad_grant_node", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                "type: permission\n        node: \"has space\"")
                + entry("bad_amount", "").replace("amount: 1", "amount: 2305")
                + entry("bad_space", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                "type: command\n        command: \"say hi\"\n        space: 37")
                + entry("bad_icon_amount", "    icon-amount: 65\n")
                + entry("negative_limit", "    limits:\n      player: { day: -1 }\n")
                + entry("bad_limit_key", "    limits:\n      player: { daily: 5 }\n")
                + entry("bad_item_ref", "").replace("item: \"material:STONE\"", "item: \"material:stone\"")
                + entry("bad_ia_ref", "").replace("item: \"material:STONE\"", "item: \"itemsadder:onlyone\"")
                + entry("bad_data", "").replace("item: \"material:STONE\"", "item-data: \"!!notbase64!!\"")));

        LoadReport report = load();

        assertEquals(List.of("ok", "max_price"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertEquals(13, report.warnings().stream().filter(w -> w.contains("skipped")).count(),
                report.warnings().toString());
        assertWarn(report, "zero_price", "price 0 is out of range 1..1000000000.");
        assertWarn(report, "huge_price", "price 1000000001 is out of range 1..1000000000.");
        assertWarn(report, "float_price", "price must be a whole number (it is '2.5').");
        assertWarn(report, "bad_buy_node", "buy-permission 'Bad Node!' is not a permission node");
        assertWarn(report, "bad_grant_node", "grant 1: node 'has space' is not a permission node");
        assertWarn(report, "bad_amount", "grant 1: amount 2305 is out of range 1..2304.");
        assertWarn(report, "bad_space", "grant 1: space 37 is out of range 0..36.");
        assertWarn(report, "bad_icon_amount", "icon-amount 65 is out of range 1..64.");
        assertWarn(report, "negative_limit", "limits.player.day -1 must be 0 or more.");
        assertWarn(report, "bad_limit_key", "unknown limits.player key 'daily'");
        assertWarn(report, "bad_item_ref", "grant 1: item 'material:stone' is not itemsadder:<ns:id> or material:<NAME>.");
        assertWarn(report, "bad_ia_ref", "grant 1: item 'itemsadder:onlyone' is not itemsadder");
        assertWarn(report, "bad_data", "grant 1: item-data is not valid base64.");
    }

    private static void assertWarn(LoadReport report, String entry, String reasonStart) {
        String prefix = "Shop a: entry " + entry + " skipped: ";
        assertTrue(report.warnings().stream().anyMatch(w -> w.startsWith(prefix + reasonStart)),
                entry + " -> " + report.warnings());
    }

    @Test
    void acceptsItemDataAndRejectsBadCategory() throws IOException {
        String data = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3});
        write(dir, "a.yml", """
                currency: gems
                categories:
                  one: { name: "One", icon: "material:STONE", order: 1 }
                  "Bad Cat": { name: "Bad" }
                entries:
                  exact:
                    category: one
                    icon-data: "%s"
                    price: 5
                    grants:
                      - type: item
                        item-data: "%s"
                        amount: 3
                  nocat:
                    price: 5
                    icon: "material:STONE"
                    grants: [ { type: item, item: "material:STONE" } ]
                  wrongcat:
                    category: two
                    price: 5
                    icon: "material:STONE"
                    grants: [ { type: item, item: "material:STONE" } ]
                """.formatted(data, data));

        LoadReport report = load();

        Shop shop = report.shops().get("a");
        assertEquals(List.of("one"), shop.categories().stream().map(Category::id).toList());
        Entry exact = shop.entry("exact").orElseThrow();
        assertTrue(exact.hasIconData());
        assertEquals("", exact.iconRef());
        assertEquals(List.of((byte) 1, (byte) 2, (byte) 3), List.of(exact.iconData()[0], exact.iconData()[1], exact.iconData()[2]));
        Grant.ItemGrant grant = assertInstanceOf(Grant.ItemGrant.class, exact.grants().get(0));
        assertEquals(3, grant.amount());
        assertEquals("", grant.itemRef());
        assertTrue(grant.hasData());
        assertEquals(List.of("exact"), shop.entries().stream().map(Entry::id).toList());
        assertTrue(report.warnings().contains("Shop a: category Bad Cat skipped: the id must be 1-64 characters of a-z, 0-9, _ or -."),
                report.warnings().toString());
        assertTrue(report.warnings().contains("Shop a: entry nocat skipped: it has no category, and this shop has categories."));
        assertTrue(report.warnings().contains("Shop a: entry wrongcat skipped: unknown category 'two'."));
    }

    @Test
    void currencyGrantNeedsDepositableCurrency() throws IOException {
        write(dir, "a.yml", shop(
                entry("item_cur", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                        "type: currency\n        currency: coins\n        amount: 1")
                + entry("ok_cur", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                        "type: currency\n        currency: points\n        amount: 2")));

        LoadReport report = load();

        assertEquals(List.of("ok_cur"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertTrue(report.warnings().stream().anyMatch(w -> w.contains("entry item_cur skipped: grant 1: currency 'coins' is an item currency")));
    }

    @Test
    void oneTimeFromPermissionGrant() throws IOException {
        write(dir, "a.yml", shop(
                entry("perm", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                        "type: permission\n        node: demo.a")
                + entry("flag", "    one-time: true\n    owned-permission: demo.b\n")
                + entry("plain", "")
                + entry("flag_without_node", "    one-time: true\n")
                + entry("node_without_flag", "    owned-permission: demo.c\n")));

        LoadReport report = load();

        Shop shop = report.shops().get("a");
        assertTrue(shop.entry("perm").orElseThrow().oneTime());
        assertEquals(List.of("demo.a"), shop.entry("perm").orElseThrow().ownedNodes());
        assertTrue(shop.entry("flag").orElseThrow().oneTime());
        assertEquals(List.of("demo.b"), shop.entry("flag").orElseThrow().ownedNodes());
        assertFalse(shop.entry("plain").orElseThrow().oneTime());
        assertEquals(List.of(), shop.entry("plain").orElseThrow().ownedNodes());
        assertTrue(shop.entry("flag_without_node").isEmpty());
        assertTrue(shop.entry("node_without_flag").isEmpty());
        assertTrue(report.warnings().contains("Shop a: entry flag_without_node skipped: one-time: true needs an owned-permission node."));
    }

    @Test
    void confirmAutoRules() throws IOException {
        write(dir, "a.yml", shop(
                entry("cheap", "").replace("price: 10", "price: 4")
                + entry("pricey", "").replace("price: 10", "price: 100")
                + entry("always", "    confirm: always\n").replace("price: 10", "price: 1")
                + entry("never", "    confirm: never\n").replace("price: 10", "price: 100")
                + entry("one_time", "    one-time: true\n    owned-permission: demo.x\n")
                        .replace("price: 10", "price: 1")
                + entry("one_time_never", "    one-time: true\n    owned-permission: demo.y\n    confirm: never\n")));
        Shop shop = load().shops().get("a");
        Entry cheap = shop.entry("cheap").orElseThrow();
        Entry pricey = shop.entry("pricey").orElseThrow();

        assertTrue(pricey.needsConfirm(100, 0), "price >= confirm-at");
        assertTrue(pricey.needsConfirm(50, 0));
        assertFalse(pricey.needsConfirm(101, 0));
        assertFalse(cheap.needsConfirm(100, 0));
        assertTrue(cheap.needsConfirm(0, 4), "confirm-at 0 falls back to the default threshold");
        assertFalse(cheap.needsConfirm(0, 5));
        assertTrue(cheap.needsConfirm(4, 99), "a shop confirm-at wins over the default");
        assertFalse(pricey.needsConfirm(0, 0), "confirm-at 0 and default 0: only one-time confirms");
        assertTrue(shop.entry("one_time").orElseThrow().needsConfirm(0, 0), "one-time confirms under auto");
        assertTrue(shop.entry("always").orElseThrow().needsConfirm(0, 0));
        assertFalse(shop.entry("never").orElseThrow().needsConfirm(1, 1));
        assertFalse(shop.entry("one_time_never").orElseThrow().needsConfirm(1, 1));
    }

    @Test
    void shopLevelValuesAreChecked() throws IOException {
        write(dir, "perm.yml", "currency: gems\nopen-permission: \"Has Space\"\nentries: {}\n");
        write(dir, "disabled.yml", "currency: gems\nenabled: false\n" + "entries:\n" + entry("x", ""));
        write(dir, "badicon.yml", "currency: gems\nicon: \"nonsense\"\nentries:\n" + entry("x", ""));
        write(dir, "nocurrency.yml", "entries:\n" + entry("x", ""));

        LoadReport report = load();

        assertEquals(List.of("badicon", "disabled"), List.copyOf(report.shops().keySet()));
        assertEquals("material:CHEST", report.shops().get("badicon").iconRef());
        assertEquals(1, report.warnings().stream().filter(w -> w.startsWith("Shop badicon: icon 'nonsense'")).count());
        assertFalse(report.shops().get("disabled").enabled());
        assertTrue(report.errors().stream().anyMatch(e -> e.startsWith("Shop file perm.yml skipped: open-permission")));
        assertTrue(report.errors().stream().anyMatch(e -> e.startsWith("Shop file nocurrency.yml skipped: no default currency")));
    }

    @Test
    void unreadableFolderIsReportedNotThrown() {
        LoadReport report = ShopLoader.loadAll(new File(dir, "missing"), settings);

        assertFalse(report.folderReadable());
        assertEquals(1, report.errors().size());
        assertTrue(report.shops().isEmpty());
    }

    @Test
    void reportMapIsImmutable() throws IOException {
        write(dir, "a.yml", shop(entry("x", "")));

        Map<String, Shop> shops = load().shops();

        assertThrows(UnsupportedOperationException.class, shops::clear);
    }

    @Test
    void unknownEntryKeyFailsTheEntry() throws IOException {
        write(dir, "a.yml", shop(entry("ok", "")
                + entry("typo_limit", "    limit:\n      player: { day: 1 }\n")
                + entry("typo_perm", "    buy-permision: \"demo.buy\"\n")));

        LoadReport report = load();

        assertEquals(List.of("ok"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertTrue(report.warnings().contains("Shop a: entry typo_limit skipped: unknown key 'limit'"),
                report.warnings().toString());
        assertTrue(report.warnings().contains("Shop a: entry typo_perm skipped: unknown key 'buy-permision'"),
                report.warnings().toString());
    }

    @Test
    void unknownGrantKeyFailsTheEntry() throws IOException {
        write(dir, "a.yml", shop(entry("ok", "")
                + entry("typo_space", "").replace("type: item\n        item: \"material:STONE\"\n        amount: 1",
                        "type: command\n        command: \"say hi\"\n        spcae: 5")
                + entry("stray_key", "").replace("amount: 1", "amount: 1\n        node: demo.x")));

        LoadReport report = load();

        assertEquals(List.of("ok"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertTrue(report.warnings().contains("Shop a: entry typo_space skipped: grant 1: unknown key 'spcae'"),
                report.warnings().toString());
        assertTrue(report.warnings().contains("Shop a: entry stray_key skipped: grant 1: unknown key 'node'"),
                report.warnings().toString());
    }

    @Test
    void unknownKeyUnderLimitsFailsTheEntry() throws IOException {
        write(dir, "a.yml", shop(entry("ok", "")
                + entry("typo_scope", "    limits:\n      players: { day: 1 }\n")));

        LoadReport report = load();

        assertEquals(List.of("ok"), report.shops().get("a").entries().stream().map(Entry::id).toList());
        assertTrue(report.warnings().contains("Shop a: entry typo_scope skipped: unknown limits key 'players' (use player or global)."),
                report.warnings().toString());
    }

    @Test
    void unknownShopOrCategoryKeyFailsTheFile() throws IOException {
        write(dir, "typo_shop.yml", "currency: gems\nopen-permision: \"demo.open\"\nentries:\n" + entry("x", ""));
        write(dir, "typo_cat.yml", "currency: gems\ncategories:\n  c: { name: \"C\", colour: red }\nentries: {}\n");
        write(dir, "fine.yml", shop(entry("x", "")));

        LoadReport report = load();

        assertEquals(List.of("fine"), List.copyOf(report.shops().keySet()));
        assertEquals(Set.of("typo_shop", "typo_cat"), report.failedShops());
        assertTrue(report.errors().contains("Shop file typo_shop.yml skipped: unknown key 'open-permision'"),
                report.errors().toString());
        assertTrue(report.errors().contains("Shop file typo_cat.yml skipped: category c: unknown key 'colour'"),
                report.errors().toString());
    }

    @Test
    void badConfigVersionFailsTheFile() throws IOException {
        write(dir, "words.yml", "config-version: one\n" + shop(entry("x", "")));
        write(dir, "fraction.yml", "config-version: 1.5\n" + shop(entry("x", "")));
        write(dir, "newer.yml", "config-version: 2\n" + shop(entry("x", "")));

        LoadReport report = load();

        assertEquals(List.of("newer"), List.copyOf(report.shops().keySet()));
        assertTrue(report.errors().contains("Shop file words.yml skipped: config-version must be a whole number (it is 'one')."),
                report.errors().toString());
        assertTrue(report.errors().stream().anyMatch(e -> e.startsWith("Shop file fraction.yml skipped: config-version must be a whole number")));
        assertTrue(report.warnings().stream().anyMatch(w -> w.startsWith("Shop newer: config-version 2 is newer")));
    }

    @Test
    void wrongExtensionsAreReportedNotLoaded() throws IOException {
        write(dir, "good.yml", shop(entry("x", "")));
        write(dir, "other.yaml", shop(entry("x", "")));
        write(dir, "Upper.YML", shop(entry("x", "")));
        write(dir, "readme.txt", "hello");

        LoadReport report = load();

        assertEquals(List.of("good"), List.copyOf(report.shops().keySet()));
        assertEquals(List.of("Not loaded: Upper.YML, other.yaml (shop files must be named <id>.yml, all lower case)."),
                report.warnings());
    }
}
