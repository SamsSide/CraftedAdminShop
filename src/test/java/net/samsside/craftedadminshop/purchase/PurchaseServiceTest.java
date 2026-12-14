package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.ConfigMerger;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.config.SoundSet;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.log.PurchaseLog;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeConsole;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeInventory;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeLuckPerms;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMain;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMoney;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakePlayers;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeRecords;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeVirtual;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.MutableClock;
import net.samsside.craftedadminshop.shop.ConfirmMode;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.Limits;
import net.samsside.craftedadminshop.shop.LoadReport;
import net.samsside.craftedadminshop.shop.PeriodLimits;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurchaseServiceTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID ALEX = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final String SHOP = "s";
    private static final Grant STONE = new Grant.ItemGrant("material:STONE", new byte[0], 1);

    @TempDir
    Path logs;

    private MutableClock clock;
    private FakeMain main;
    private FakePlayers players;
    private FakeInventory inventory;
    private FakeConsole console;
    private FakeRecords records;
    private FakeMoney money;
    private FakeVirtual virtual;
    private FakeLuckPerms luckPerms;
    private Settings settings;
    private ShopCatalog catalog;
    private LimitCache limits;
    private CountsMirror mirror;
    private PurchaseService service;
    private final List<PurchaseResult> results = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-14T12:00:00Z"));
        main = new FakeMain(clock);
        players = new FakePlayers();
        players.online.add(STEVE);
        players.online.add(ALEX);
        inventory = new FakeInventory(players);
        console = new FakeConsole();
        records = new FakeRecords();
        money = new FakeMoney();
        virtual = new FakeVirtual();
        luckPerms = new FakeLuckPerms();
        settings = settings(ZoneId.of("Europe/London"), 0);
    }

    // ------------------------------------------------------------------ fixtures

    private static CurrencyDef currency(String id, CurrencyType type) {
        return new CurrencyDef(id, type, type == CurrencyType.ITEM ? "material:EMERALD" : "",
                type == CurrencyType.CRAFTEDECONOMY ? "shop" : "", id, id, "<aqua><amount></aqua>", "", "♦");
    }

    private static Settings settings(ZoneId zone, int cooldownMs) {
        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        for (CurrencyDef def : new CurrencyDef[]{currency("coins", CurrencyType.ITEM),
                currency("gems", CurrencyType.CRAFTEDECONOMY), currency("points", CurrencyType.VIRTUAL),
                currency("stars", CurrencyType.VIRTUAL)}) {
            currencies.put(def.id(), def);
        }
        return new Settings("test", zone, cooldownMs, 10, 0, false,
                SoundSet.SILENT, true, false, 30,
                currencies);
    }

    private static Entry entry(String id, long price, String currency, Limits limits, ConfirmMode confirm,
                               Grant... grants) {
        return new Entry(SHOP, id, "", 0, true, "material:STONE", new byte[0], 1, "<green>" + id, List.of(), price,
                currency, confirm, "", false, "", limits, List.of(grants), "");
    }

    private static Entry entry(String id, long price, String currency, Grant... grants) {
        return entry(id, price, currency, Limits.NONE, ConfirmMode.NEVER, grants);
    }

    private static Limits playerLimits(long total, long day) {
        return new Limits(new PeriodLimits(total, day, 0, 0), PeriodLimits.NONE);
    }

    private static Limits globalTotal(long total) {
        return new Limits(PeriodLimits.NONE, new PeriodLimits(total, 0, 0, 0));
    }

    /** Builds the catalog and the service with these entries; limit counts loaded empty for both players. */
    private void start(Entry... entries) {
        catalog = new ShopCatalog();
        Shop shop = new Shop(SHOP, "Shop", "material:CHEST", List.of(), "coins", "", 0, true, List.of(),
                List.of(entries));
        catalog.swap(new LoadReport(Map.of(SHOP, shop), List.of(), List.of()));
        limits = new LimitCache(new LimitWindow(settings.zone()), clock);
        limits.load(STEVE, Counts.empty(clock.instant()));
        limits.load(ALEX, Counts.empty(clock.instant()));
        limits.loadGlobal(Counts.empty(clock.instant()));
        mirror = new CountsMirror();
        Messages messages;
        try {
            messages = new Messages(new YamlConfiguration(), ConfigMerger.loadBundled("messages.yml"));
        } catch (Exception e) {
            throw new IllegalStateException("bundled messages.yml", e);
        }
        Logger logger = Logger.getLogger("PurchaseServiceTest");
        CurrencyService currencies = new CurrencyService(() -> settings, inventory,
                () -> Optional.<MoneyGateway>of(money), virtual, icon -> Optional.empty(), BedrockCheck.JAVA_ONLY,
                logger);
        PurchaseLog log = new PurchaseLog(logger, logs, () -> settings, clock, Runnable::run);
        service = new PurchaseService(new PurchaseService.Deps(() -> settings, () -> messages, catalog, limits,
                records, virtual, () -> Optional.<MoneyGateway>of(money),
                () -> Optional.<LuckPermsGateway>of(luckPerms), currencies, log, mirror, main, players, inventory,
                console, clock, logger));
    }

    /** Clicks the entry at its current price and generation; returns the result if it came back already. */
    private PurchaseResult click(UUID who, String entryId, boolean confirmed) {
        long price = catalog.entry(SHOP, entryId).orElseThrow().price();
        return click(who, entryId, price, catalog.generation(), confirmed);
    }

    private PurchaseResult click(UUID who, String entryId, long price, int generation, boolean confirmed) {
        int before = results.size();
        service.attempt(new PurchaseRequest(who, who.equals(STEVE) ? "Steve" : "Alex", SHOP, entryId, price,
                generation, confirmed), results::add);
        return results.size() > before ? results.get(results.size() - 1) : null;
    }

    private PurchaseResult last() {
        return results.get(results.size() - 1);
    }

    private void afterCooldown() {
        main.advance(1000);
    }

    // ------------------------------------------------------------------ the pipeline

    @Test
    void itemCurrencySuccessSameTick() {
        start(entry("key", 4, "coins", playerLimits(0, 5), ConfirmMode.NEVER,
                new Grant.CommandGrant("give {player} key 1", 0)));
        inventory.setCoins(STEVE, 0, 10);

        PurchaseResult result = click(STEVE, "key", false);

        // Finished inside the click, before the main queue ran even once.
        assertEquals(PurchaseResult.SUCCESS, result);
        assertEquals(6, inventory.coins(STEVE));
        assertEquals(List.of("give Steve key 1"), console.ran);
        assertEquals(List.of("insert 1 COMPLETE"), records.history, "one COMPLETE row, queued in the same step");
        PurchaseRow row = records.only();
        assertEquals("key", row.itemName());
        assertEquals(4, row.price());
        assertEquals(1, limits.count(STEVE, new EntryKey(SHOP, "key"), Period.DAY), "reservation became a count");
        assertFalse(service.isInFlight(STEVE));
        assertEquals(List.of("purchase.success", "purchase.balance"), players.keysFor(STEVE));
        assertEquals(List.of(SoundEvent.SUCCESS), players.sounds, "one SUCCESS sound for one click");
        assertEquals(1L, mirror.player(STEVE, new EntryKey(SHOP, "key"), Period.DAY).orElse(-1));
    }

    @Test
    void notEnough() {
        start(entry("key", 4, "coins", STONE));
        inventory.setCoins(STEVE, 0, 3);

        assertEquals(PurchaseResult.NOT_ENOUGH, click(STEVE, "key", false));

        assertEquals(3, inventory.coins(STEVE), "nothing taken");
        assertTrue(inventory.given.isEmpty());
        assertTrue(records.rows.isEmpty());
        assertEquals(List.of("purchase.not-enough"), players.keysFor(STEVE));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds, "one ERROR sound for the refusal");
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void ownedRefused() {
        start(entry("hat", 4, "coins", new Grant.PermissionGrant("cosmetic.hat", false)));
        inventory.setCoins(STEVE, 0, 10);
        players.owned.put(STEVE, java.util.Set.of("cosmetic.hat"));

        assertEquals(PurchaseResult.OWNED, click(STEVE, "hat", true));

        assertEquals(10, inventory.coins(STEVE));
        assertTrue(luckPerms.granted.isEmpty());
        assertEquals(List.of("purchase.owned"), players.keysFor(STEVE));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds);
    }

    @Test
    void secondClickWhileInFlightIsBusy() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;

        assertNull(click(STEVE, "key", false), "waiting for CraftedEconomy");
        main.drain();
        assertEquals(1, money.heldCharges.size());
        assertTrue(service.isInFlight(STEVE));

        afterCooldown();
        assertEquals(PurchaseResult.BUSY, click(STEVE, "key", false));
        assertEquals(1, money.calls.size(), "charged once");
        assertTrue(players.keysFor(STEVE).contains("purchase.busy"));

        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();
        assertEquals(PurchaseResult.SUCCESS, last());
        assertEquals(50L, money.balances.get(STEVE));
        assertEquals(List.of("material:STONE x1"), inventory.given);
        assertEquals(List.of("insert 1 PENDING", "update 1 CHARGED", "update 1 COMPLETE"), records.history);
    }

    @Test
    void oneTimeRefusedBeforeLuckPermsCatchesUp() {
        start(entry("hat", 4, "coins", Limits.NONE, ConfirmMode.AUTO,
                new Grant.PermissionGrant("cosmetic.hat", false)));
        inventory.setCoins(STEVE, 0, 10);

        assertEquals(PurchaseResult.CONFIRM_NEEDED, click(STEVE, "hat", false), "one-time entries confirm");
        afterCooldown();
        click(STEVE, "hat", true);
        main.drain();
        assertEquals(PurchaseResult.SUCCESS, last());
        assertEquals(List.of("cosmetic.hat server=test"), luckPerms.granted);
        assertEquals(List.of("insert 1 CHARGED", "update 1 COMPLETE"), records.history,
                "an async grant leaves a CHARGED row first");

        // LuckPerms' cache doesn't show the node yet: the pending entry still refuses.
        afterCooldown();
        assertEquals(PurchaseResult.OWNED, click(STEVE, "hat", true));
        assertEquals(6, inventory.coins(STEVE), "charged once");
        assertTrue(service.ownedOrPending(STEVE, catalog.entry(SHOP, "hat").orElseThrow()));

        // Five minutes on, still not shown: the pending mark expires.
        main.advance(PendingOwned.TTL_MILLIS);
        assertFalse(service.ownedOrPending(STEVE, catalog.entry(SHOP, "hat").orElseThrow()));

        // Once LuckPerms shows the node, ownership answers by itself.
        players.owned.put(STEVE, java.util.Set.of("cosmetic.hat"));
        assertEquals(PurchaseResult.OWNED, click(STEVE, "hat", true));
    }

    @Test
    void cooldownIgnoresClick() {
        settings = settings(ZoneId.of("Europe/London"), 300);
        start(entry("key", 4, "coins", STONE));
        inventory.setCoins(STEVE, 0, 20);

        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false));
        int told = players.told.size();
        clock.advanceMillis(100);
        assertEquals(PurchaseResult.COOLDOWN, click(STEVE, "key", false));
        assertEquals(told, players.told.size(), "ignored silently");
        assertEquals(List.of(SoundEvent.SUCCESS), players.sounds, "the ignored click makes no sound");
        assertEquals(16, inventory.coins(STEVE), "charged once");

        clock.advanceMillis(400);
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false));
        assertEquals(12, inventory.coins(STEVE));
    }

    @Test
    void staleGenerationIsChanged() {
        start(entry("key", 4, "coins", STONE));
        inventory.setCoins(STEVE, 0, 10);
        int generation = catalog.generation();

        assertEquals(PurchaseResult.CHANGED, click(STEVE, "key", 4, generation - 1, false));
        afterCooldown();
        assertEquals(PurchaseResult.CHANGED, click(STEVE, "key", 3, generation, false), "price changed");
        afterCooldown();
        assertEquals(PurchaseResult.CHANGED, click(STEVE, "gone", 4, generation, false), "entry removed");

        assertEquals(10, inventory.coins(STEVE));
        assertEquals(List.of("purchase.changed", "purchase.changed", "purchase.changed"), players.keysFor(STEVE));
    }

    @Test
    void playerLimitPerDayResetsAtMidnightLondon() {
        // 22:30 UTC on 14 June is 23:30 in London (BST).
        clock.set(Instant.parse("2026-06-14T22:30:00Z"));
        start(entry("key", 1, "coins", playerLimits(0, 1), ConfirmMode.NEVER, STONE));
        inventory.setCoins(STEVE, 0, 10);

        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false));
        clock.set(Instant.parse("2026-06-14T22:50:00Z"));
        assertEquals(PurchaseResult.LIMIT_PLAYER, click(STEVE, "key", false));
        assertTrue(players.keysFor(STEVE).contains("purchase.limit-player"));

        // 23:01 UTC is still the 14th in UTC, but 00:01 on the 15th in London: a new day.
        clock.set(Instant.parse("2026-06-14T23:01:00Z"));
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false));
        assertEquals(8, inventory.coins(STEVE));
    }

    @Test
    void playerTotalLimitUsesTotalMessage() {
        start(entry("key", 1, "coins", playerLimits(1, 0), ConfirmMode.NEVER, STONE));
        inventory.setCoins(STEVE, 0, 10);
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false));
        afterCooldown();
        assertEquals(PurchaseResult.LIMIT_PLAYER, click(STEVE, "key", false));
        assertEquals("purchase.limit-player-total", players.keysFor(STEVE).getLast());
    }

    @Test
    void limitedEntryWaitsForLoadedCounts() {
        start(entry("key", 1, "coins", playerLimits(0, 1), ConfirmMode.NEVER, STONE));
        limits.forget(STEVE);
        inventory.setCoins(STEVE, 0, 10);
        assertEquals(PurchaseResult.LOADING, click(STEVE, "key", false));
        players.permissions.put(STEVE, java.util.Set.of(PurchaseService.PERM_BYPASS_LIMITS));
        afterCooldown();
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", false), "bypass ignores limits");
    }

    @Test
    void globalStockRace() {
        start(entry("crown", 50, "gems", globalTotal(1), ConfirmMode.NEVER, STONE));
        money.balances.put(STEVE, 100L);
        money.balances.put(ALEX, 100L);
        money.holdCharges = true;

        assertNull(click(STEVE, "crown", false));
        main.drain();
        // Steve's purchase holds the last unit while CraftedEconomy thinks.
        assertEquals(PurchaseResult.SOLD_OUT, click(ALEX, "crown", false));
        assertEquals(List.of("purchase.sold-out"), players.keysFor(ALEX));

        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();
        assertEquals(PurchaseResult.SUCCESS, results.get(results.size() - 1));
        assertEquals(PurchaseResult.SOLD_OUT, click(ALEX, "crown", false));
        assertEquals(1, money.calls.size(), "only Steve was ever charged");
        assertEquals(100L, money.balances.get(ALEX));
        assertEquals(1L, limits.globalCount(new EntryKey(SHOP, "crown"), Period.TOTAL));
    }

    @Test
    void noSpaceTakesNothing() {
        start(entry("stone", 4, "coins", new Grant.ItemGrant("material:STONE", new byte[0], 64)));
        inventory.setCoins(STEVE, 0, 10);
        inventory.freeSlots.put(STEVE, 0);

        assertEquals(PurchaseResult.INVENTORY_FULL, click(STEVE, "stone", false));

        assertEquals(10, inventory.coins(STEVE));
        assertTrue(inventory.given.isEmpty());
        assertTrue(records.rows.isEmpty());
        assertEquals(List.of("purchase.inventory-full"), players.keysFor(STEVE));
    }

    @Test
    void paymentThatEmptiesASlotMakesRoom() {
        start(entry("stone", 4, "coins", new Grant.ItemGrant("material:STONE", new byte[0], 64)));
        inventory.setCoins(STEVE, 3, 4);
        inventory.freeSlots.put(STEVE, 0);
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "stone", false));
        assertEquals(List.of("material:STONE x64"), inventory.given);
    }

    @Test
    void firstGrantFailsRefunds() {
        start(entry("key", 4, "coins", playerLimits(0, 1), ConfirmMode.NEVER,
                new Grant.CommandGrant("crates give {player} vote", 0), STONE));
        inventory.setCoins(STEVE, 0, 10);
        console.failing.add("crates");

        assertEquals(PurchaseResult.REFUNDED, click(STEVE, "key", false));

        assertEquals(10, inventory.coins(STEVE), "the very same coins went back");
        assertTrue(inventory.given.isEmpty(), "the later grant never ran");
        assertEquals(PurchaseStatus.REFUNDED, records.only().status());
        assertEquals(0, limits.count(STEVE, new EntryKey(SHOP, "key"), Period.DAY), "reservation released");
        assertEquals(List.of("purchase.refunded"), players.keysFor(STEVE));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds, "REFUNDED sounds as an error, once");
        assertTrue(players.staffAlerts.isEmpty());
    }

    @Test
    void firstGrantFailsRefundsCraftedEconomy() {
        start(entry("key", 50, "gems", new Grant.CommandGrant("crates give {player} vote", 0)));
        money.balances.put(STEVE, 100L);
        console.failing.add("crates");

        click(STEVE, "key", false);
        main.drain();

        assertEquals(PurchaseResult.REFUNDED, last());
        assertEquals(List.of("charge shop 50 shop:s/key", "pay shop 50 shop:s/key"), money.calls);
        assertEquals(100L, money.balances.get(STEVE));
        assertEquals(PurchaseStatus.REFUNDED, records.only().status());
    }

    @Test
    void laterGrantFailsGoesToReview() {
        start(entry("bundle", 4, "coins", playerLimits(0, 5), ConfirmMode.NEVER, STONE,
                new Grant.CommandGrant("crates give {player} vote", 0)));
        inventory.setCoins(STEVE, 0, 10);
        console.failing.add("crates");

        assertEquals(PurchaseResult.REVIEW, click(STEVE, "bundle", false));
        main.drain();

        assertEquals(6, inventory.coins(STEVE), "no refund: the stone was already given");
        assertEquals(List.of("material:STONE x1"), inventory.given);
        PurchaseRow row = records.only();
        assertEquals(PurchaseStatus.REVIEW, row.status());
        assertTrue(row.detail().contains("grants 1/2 ran"), row.detail());
        assertEquals(1, limits.count(STEVE, new EntryKey(SHOP, "bundle"), Period.DAY), "review counts");
        assertEquals(List.of("purchase.review"), players.keysFor(STEVE));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds, "REVIEW sounds as an error, once");
        assertEquals(List.of(PurchaseService.PERM_REVIEW + " purchase.staff-alert"), players.staffAlerts);
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void ceTimeoutGoesToReview() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;

        click(STEVE, "key", false);
        main.drain();
        assertTrue(service.isInFlight(STEVE));

        main.advance(10_000);   // purchase-timeout-seconds: 10

        assertEquals(PurchaseResult.REVIEW, last());
        assertFalse(service.isInFlight(STEVE));
        assertEquals(PurchaseStatus.REVIEW, records.only().status());
        assertEquals(List.of(PurchaseService.PERM_REVIEW + " purchase.staff-alert"), players.staffAlerts);
        assertTrue(inventory.given.isEmpty(), "never granted on a guess");

        // CraftedEconomy answers late: noted on the row, still nothing granted or refunded.
        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();
        assertTrue(inventory.given.isEmpty());
        assertEquals(1, money.calls.size());
        assertTrue(records.only().detail().contains("late answer to the charge: SUCCESS"), records.only().detail());
        assertEquals(1, results.size());
    }

    @Test
    void unknownChargeOutcomeGoesToReview() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;
        click(STEVE, "key", false);
        main.drain();
        money.heldCharges.get(0).completeExceptionally(new IllegalStateException("CraftedEconomy returned no result"));
        main.drain();
        assertEquals(PurchaseResult.REVIEW, last());
        assertTrue(inventory.given.isEmpty());
        assertEquals(List.of("charge shop 50 shop:s/key"), money.calls, "no refund on an unknown outcome");
    }

    @Test
    void disconnectDuringCeChargeRefunds() {
        start(entry("key", 50, "gems", new Grant.CommandGrant("give {player} key 1", 0)));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;

        click(STEVE, "key", false);
        main.drain();
        players.online.remove(STEVE);
        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();

        assertEquals(PurchaseResult.REFUNDED, last());
        assertTrue(console.ran.isEmpty(), "nothing granted to a player who left");
        assertEquals(100L, money.balances.get(STEVE));
        assertEquals("pay shop 50 shop:s/key", money.calls.getLast());
        assertEquals(PurchaseStatus.REFUNDED, records.only().status());
    }

    @Test
    void ceInsufficientFundsFailsTheRow() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 10L);
        // The cache is empty, so the pre-check lets CraftedEconomy decide.
        click(STEVE, "key", false);
        main.drain();
        assertEquals(PurchaseResult.NOT_ENOUGH, last());
        assertEquals(PurchaseStatus.FAILED, records.only().status());
        assertTrue(inventory.given.isEmpty());
        assertTrue(players.keysFor(STEVE).contains("purchase.not-enough"));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds, "one ERROR sound after the charge was refused");
    }

    @Test
    void databaseDownRefusesAsyncBeforeCharging() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 100L);
        records.failInserts = true;

        click(STEVE, "key", false);
        main.drain();

        assertEquals(PurchaseResult.UNAVAILABLE, last());
        assertTrue(money.calls.isEmpty(), "never charged without a PENDING row");
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void slowDatabaseTimesOutBeforeCharging() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 100L);
        records.holdInserts = true;

        click(STEVE, "key", false);
        main.advance(10_000);
        assertEquals(PurchaseResult.UNAVAILABLE, last());
        assertTrue(money.calls.isEmpty());

        records.releaseInserts();
        main.drain();
        assertEquals(PurchaseStatus.FAILED, records.only().status(), "the late row is closed as FAILED");
        assertTrue(money.calls.isEmpty());
    }

    @Test
    void confirmNeededOpensConfirm() {
        settings = new Settings("test", ZoneId.of("Europe/London"), 0, 10, 5, false, settings.sounds(), true, false,
                30, settings.currencies());
        start(entry("key", 5, "coins", Limits.NONE, ConfirmMode.AUTO, STONE));
        inventory.setCoins(STEVE, 0, 10);

        assertEquals(PurchaseResult.CONFIRM_NEEDED, click(STEVE, "key", false));
        assertEquals(10, inventory.coins(STEVE));
        assertTrue(players.told.isEmpty(), "the caller opens the confirm screen; no chat line");
        assertTrue(players.sounds.isEmpty(), "the confirm screen plays CONFIRM itself; the service plays nothing");

        afterCooldown();
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "key", true));
        assertEquals(5, inventory.coins(STEVE));
    }

    @Test
    void virtualDebitAndCredit() {
        start(entry("swap", 20, "points", new Grant.CurrencyGrant("stars", 3)));
        virtual.set("points", STEVE, 50);

        click(STEVE, "swap", false);
        main.drain();

        assertEquals(PurchaseResult.SUCCESS, last());
        assertEquals(30, virtual.get("points", STEVE));
        assertEquals(3, virtual.get("stars", STEVE));
        assertEquals(List.of("points -20 shop:s/swap CraftedAdminShop", "stars +3 shop:s/swap CraftedAdminShop"),
                virtual.ledger);
        assertEquals(PurchaseStatus.COMPLETE, records.only().status());
    }

    @Test
    void virtualDebitRefusedIsNotEnough() {
        start(entry("swap", 20, "points", new Grant.CurrencyGrant("stars", 3)));
        virtual.set("points", STEVE, 5);
        click(STEVE, "swap", false);
        main.drain();
        assertEquals(PurchaseResult.NOT_ENOUGH, last());
        assertEquals(0, virtual.get("stars", STEVE));
        assertEquals(PurchaseStatus.FAILED, records.only().status());
    }

    @Test
    void currencyDisabledByNewSettingsIsUnavailable() {
        start(entry("key", 4, "coins", new Grant.CurrencyGrant("stars", 1)));
        inventory.setCoins(STEVE, 0, 10);
        Map<String, CurrencyDef> fewer = new LinkedHashMap<>(settings.currencies());
        fewer.remove("stars");
        settings = new Settings("test", settings.zone(), 0, 10, 0, false, settings.sounds(), true, false, 30, fewer);

        assertEquals(PurchaseResult.UNAVAILABLE, click(STEVE, "key", false));
        assertEquals(10, inventory.coins(STEVE));
    }

    @Test
    void buyPermissionLocks() {
        Entry locked = new Entry(SHOP, "vip", "", 0, true, "material:STONE", new byte[0], 1, "VIP", List.of(), 1,
                "coins", ConfirmMode.NEVER, "shop.vip", false, "", Limits.NONE, List.of(STONE), "");
        start(locked);
        inventory.setCoins(STEVE, 0, 10);
        assertEquals(PurchaseResult.LOCKED, click(STEVE, "vip", false));
        assertEquals(List.of(SoundEvent.ERROR), players.sounds);
        players.permissions.put(STEVE, java.util.Set.of("shop.vip"));
        afterCooldown();
        assertEquals(PurchaseResult.SUCCESS, click(STEVE, "vip", false));
    }

    @Test
    void luckPermsUnknownOnFirstGrantGoesToReview() {
        start(entry("hat", 4, "coins", Limits.NONE, ConfirmMode.NEVER,
                new Grant.PermissionGrant("cosmetic.hat", false)));
        inventory.setCoins(STEVE, 0, 10);
        luckPerms.answer = node -> CompletableFuture.failedFuture(new IllegalStateException("save failed"));

        click(STEVE, "hat", false);
        main.drain();

        assertEquals(PurchaseResult.REVIEW, last(), "LuckPerms may have saved it: no refund");
        assertEquals(6, inventory.coins(STEVE));
        assertEquals(List.of("insert 1 CHARGED", "update 1 REVIEW"), records.history);
    }

    @Test
    void closedServiceRefusesNewPurchases() {
        start(entry("key", 4, "coins", STONE));
        inventory.setCoins(STEVE, 0, 10);
        service.close();
        assertEquals(PurchaseResult.UNAVAILABLE, click(STEVE, "key", false));
        assertEquals(10, inventory.coins(STEVE));
        assertTrue(service.awaitOutstanding(java.time.Duration.ofMillis(10)));
    }

    @Test
    void shortDurationFormats() {
        assertEquals("3d 4h", PurchaseService.shortDuration(java.time.Duration.ofHours(76).plusMinutes(5)));
        assertEquals("2h 15m", PurchaseService.shortDuration(java.time.Duration.ofMinutes(135)));
        assertEquals("15m", PurchaseService.shortDuration(java.time.Duration.ofMinutes(15)));
        assertEquals("1m", PurchaseService.shortDuration(java.time.Duration.ofSeconds(5)));
    }

    // ------------------------------------------------------------------ fix round 1

    @Test
    void spaceGoneDuringCeChargeRefunds() {
        start(entry("stone", 50, "gems", new Grant.ItemGrant("material:STONE", new byte[0], 64)));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;

        click(STEVE, "stone", false);
        main.drain();
        inventory.freeSlots.put(STEVE, 0);   // the inventory fills while CraftedEconomy thinks
        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();

        assertEquals(PurchaseResult.REFUNDED, last());
        assertTrue(inventory.given.isEmpty(), "nothing given");
        assertEquals(List.of("charge shop 50 shop:s/stone", "pay shop 50 shop:s/stone"), money.calls,
                "paid back exactly once");
        assertEquals(100L, money.balances.get(STEVE));
        assertEquals(PurchaseStatus.REFUNDED, records.only().status());
    }

    private void assertReviewNotRefunded() {
        assertEquals(PurchaseResult.REVIEW, last());
        assertEquals(PurchaseStatus.REVIEW, records.only().status());
        assertFalse(records.history.stream().anyMatch(line -> line.endsWith("REFUNDED")),
                "never marked refunded: " + records.history);
        assertEquals(List.of(PurchaseService.PERM_REVIEW + " purchase.staff-alert"), players.staffAlerts);
        assertTrue(players.keysFor(STEVE).contains("purchase.review"));
        assertFalse(players.keysFor(STEVE).contains("purchase.refunded"));
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void refundRefusedByCraftedEconomyGoesToReview() {
        start(entry("key", 50, "gems", new Grant.CommandGrant("crates give {player} vote", 0)));
        money.balances.put(STEVE, 100L);
        console.failing.add("crates");
        money.payOutcome = TransferOutcome.UNAVAILABLE;

        click(STEVE, "key", false);
        main.drain();

        assertReviewNotRefunded();
        assertEquals(1, money.calls.stream().filter(call -> call.startsWith("pay")).count());
        assertEquals(50L, money.balances.get(STEVE));
        assertTrue(records.only().detail().contains("refund failed: CraftedEconomy answered UNAVAILABLE"),
                records.only().detail());
    }

    @Test
    void refundThatThrowsGoesToReview() {
        start(entry("key", 50, "gems", new Grant.CommandGrant("crates give {player} vote", 0)));
        money.balances.put(STEVE, 100L);
        console.failing.add("crates");
        money.payThrows = true;

        click(STEVE, "key", false);
        main.drain();

        assertReviewNotRefunded();
        assertTrue(records.only().detail().contains("refund outcome unknown"), records.only().detail());
    }

    @Test
    void itemsThatCannotGoBackGoToReview() {
        start(entry("key", 4, "coins", new Grant.CommandGrant("crates give {player} vote", 0)));
        inventory.setCoins(STEVE, 0, 10);
        console.failing.add("crates");
        inventory.giveBackFails = true;

        assertEquals(PurchaseResult.REVIEW, click(STEVE, "key", false));
        main.drain();

        assertReviewNotRefunded();
        assertEquals(6, inventory.coins(STEVE));
    }

    @Test
    void firstCommandThatThrowsGoesToReviewNotRefund() {
        start(entry("key", 4, "coins", new Grant.CommandGrant("crates give {player} vote", 0)));
        inventory.setCoins(STEVE, 0, 10);
        console.throwing.add("crates");

        assertEquals(PurchaseResult.REVIEW, click(STEVE, "key", false));
        main.drain();

        assertReviewNotRefunded();
        assertEquals(6, inventory.coins(STEVE), "it may have given the key: no refund");
    }

    @Test
    void failureAfterCompleteCommitsLimitsOnce() {
        start(entry("key", 1, "coins", new Limits(new PeriodLimits(0, 5, 0, 0), new PeriodLimits(0, 5, 0, 0)),
                ConfirmMode.NEVER, STONE));
        inventory.setCoins(STEVE, 0, 10);
        players.throwOn.add("purchase.success");

        assertEquals(PurchaseResult.REVIEW, click(STEVE, "key", false));
        main.drain();

        EntryKey key = new EntryKey(SHOP, "key");
        assertEquals(1, limits.count(STEVE, key, Period.DAY), "committed once, not twice");
        assertEquals(1, limits.globalCount(key, Period.DAY));
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void notEnoughAfterChargeTellsBeforeDone() {
        start(entry("key", 50, "gems", STONE));
        money.balances.put(STEVE, 10L);
        List<Boolean> toldFirst = new ArrayList<>();

        service.attempt(new PurchaseRequest(STEVE, "Steve", SHOP, "key", 50, catalog.generation(), false),
                result -> {
                    toldFirst.add(players.keysFor(STEVE).contains("purchase.not-enough"));
                    results.add(result);
                });
        main.drain();

        assertEquals(PurchaseResult.NOT_ENOUGH, last());
        assertEquals(List.of(true), toldFirst, "the player is told before the caller hears the result");
        assertFalse(service.isInFlight(STEVE));
    }

    @Test
    void reloadMidPurchaseUsesSnapshot() {
        start(entry("key", 50, "gems", new Grant.CommandGrant("give {player} key 1", 0)));
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;
        click(STEVE, "key", false);
        main.drain();
        assertTrue(service.isInFlight(STEVE), "CraftedEconomy hasn't answered yet");

        // /cas reload while the charge is out: new price, new grant, and the currency gone from config.yml.
        Shop changed = new Shop(SHOP, "Shop", "material:CHEST", List.of(), "coins", "", 0, true, List.of(),
                List.of(entry("key", 99, "gems", new Grant.CommandGrant("give {player} other 64", 0))));
        catalog.swap(new LoadReport(Map.of(SHOP, changed), List.of(), List.of()));
        Map<String, CurrencyDef> withoutGems = new LinkedHashMap<>(settings.currencies());
        withoutGems.remove("gems");
        settings = new Settings("test", settings.zone(), 0, 10, 0, false, SoundSet.SILENT, true, false, 30,
                withoutGems);

        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();

        assertEquals(PurchaseResult.SUCCESS, last(), "the purchase finishes as it was clicked");
        assertEquals(List.of("give Steve key 1"), console.ran, "the grant of the snapshot, not the reloaded one");
        assertEquals(50L, money.balances.get(STEVE), "charged the clicked price once");
        assertEquals(50, records.only().price());
        assertEquals(PurchaseStatus.COMPLETE, records.only().status());

        // The next click sees the reload.
        afterCooldown();
        assertEquals(PurchaseResult.CHANGED, click(STEVE, "key", 50, catalog.generation() - 1, false));
    }

    @Test
    void permissionConstantsMatchPluginYmlNodes() {
        assertEquals(net.samsside.craftedadminshop.command.Nodes.BYPASS_LIMITS, PurchaseService.PERM_BYPASS_LIMITS);
        assertEquals(net.samsside.craftedadminshop.command.Nodes.REVIEW, PurchaseService.PERM_REVIEW);
    }
}
