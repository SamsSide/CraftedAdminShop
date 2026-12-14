package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.ConfigMerger;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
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
import net.samsside.craftedadminshop.store.PurchaseStatus;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The join / quit / reload bookkeeping behind {@code listener/PlayerListener} (Task 10). */
class PlayerSessionsTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final String SHOP = "s";
    private static final EntryKey KEY = new EntryKey(SHOP, "key");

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
    private Settings settings;
    private ShopCatalog catalog;
    private LimitCache limits;
    private CountsMirror mirror;
    private CurrencyService currencies;
    private PurchaseService service;
    private PlayerSessions sessions;
    private final List<PurchaseResult> results = new ArrayList<>();

    /** Count queries the sessions asked for, answered by hand. */
    private record Asked(UUID player, Set<EntryKey> keys, Instant now, CompletableFuture<Counts> answer) {
    }

    private final List<Asked> asked = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-14T12:00:00Z"));
        main = new FakeMain(clock);
        players = new FakePlayers();
        players.online.add(STEVE);
        inventory = new FakeInventory(players);
        console = new FakeConsole();
        records = new FakeRecords();
        money = new FakeMoney();
        virtual = new FakeVirtual();
        Map<String, CurrencyDef> defs = new LinkedHashMap<>();
        defs.put("gems", new CurrencyDef("gems", CurrencyType.CRAFTEDECONOMY, "", "shop", "gems", "gem",
                "<aqua><amount></aqua>", "", "♦"));
        settings = new Settings("test", ZoneId.of("Europe/London"), 300, 10, 0, false, SoundSet.SILENT, false, false,
                30, defs);
        catalog = new ShopCatalog();
        swapIn(entry("key", 50, new Limits(new PeriodLimits(0, 2, 0, 0), PeriodLimits.NONE)));
        limits = new LimitCache(new LimitWindow(settings.zone()), clock);
        mirror = new CountsMirror();
        Logger logger = Logger.getLogger("PlayerSessionsTest");
        Messages messages;
        try {
            messages = new Messages(new YamlConfiguration(), ConfigMerger.loadBundled("messages.yml"));
        } catch (Exception e) {
            throw new IllegalStateException("bundled messages.yml", e);
        }
        currencies = new CurrencyService(() -> settings, inventory, () -> Optional.<MoneyGateway>of(money), virtual,
                icon -> Optional.empty(), BedrockCheck.JAVA_ONLY, logger);
        PurchaseLog log = new PurchaseLog(logger, logs, () -> settings, clock, Runnable::run);
        service = new PurchaseService(new PurchaseService.Deps(() -> settings, () -> messages, catalog, limits,
                records, virtual, () -> Optional.<MoneyGateway>of(money),
                () -> Optional.<LuckPermsGateway>of(new FakeLuckPerms()), currencies, log, mirror, main, players,
                inventory, console, clock, logger));
        sessions = new PlayerSessions(new PlayerSessions.Deps(catalog, limits, mirror, currencies, service,
                this::askPlayer, this::askGlobal, players.online::contains, main, clock, logger));
    }

    private CompletableFuture<Counts> askPlayer(UUID player, Collection<EntryKey> keys, LimitWindow window,
                                                Instant now) {
        CompletableFuture<Counts> answer = new CompletableFuture<>();
        asked.add(new Asked(player, Set.copyOf(keys), now, answer));
        return answer;
    }

    private CompletableFuture<Counts> askGlobal(Collection<EntryKey> keys, LimitWindow window, Instant now) {
        CompletableFuture<Counts> answer = new CompletableFuture<>();
        asked.add(new Asked(null, Set.copyOf(keys), now, answer));
        return answer;
    }

    private static Entry entry(String id, long price, Limits limits) {
        return new Entry(SHOP, id, "", 0, true, "material:STONE", new byte[0], 1, "<green>" + id, List.of(), price,
                "gems", ConfirmMode.NEVER, "", false, "", limits,
                List.of(new Grant.CommandGrant("give {player} " + id + " 1", 0)), "");
    }

    private void swapIn(Entry... entries) {
        Shop shop = new Shop(SHOP, "Shop", "material:CHEST", List.of(), "gems", "", 0, true, List.of(),
                List.of(entries));
        catalog.swap(new LoadReport(Map.of(SHOP, shop), List.of(), List.of()));
    }

    /** Answers the last query asked for this player (null = global) with these day counts. */
    private void answer(UUID player, Map<EntryKey, Long> dayCounts) {
        Asked q = asked.stream().filter(a -> java.util.Objects.equals(a.player(), player)).reduce((a, b) -> b)
                .orElseThrow();
        Counts.Builder built = Counts.builder(q.now());
        dayCounts.forEach((key, n) -> built.set(key, Period.DAY, n).set(key, Period.TOTAL, n));
        q.answer().complete(built.build());
        main.drain();
    }

    private void joined() {
        sessions.join(STEVE);
        answer(STEVE, Map.of(KEY, 1L));
    }

    private PurchaseResult click(String entryId) {
        int before = results.size();
        service.attempt(new PurchaseRequest(STEVE, "Steve", SHOP, entryId,
                catalog.entry(SHOP, entryId).orElseThrow().price(), catalog.generation(), false), results::add);
        return results.size() > before ? results.get(results.size() - 1) : null;
    }

    // ------------------------------------------------------------------ join

    @Test
    void joinLoadsLimitCountsMirrorAndBalances() {
        money.balances.put(STEVE, 120L);

        sessions.join(STEVE);
        assertFalse(limits.isReady(STEVE), "limited entries answer 'loading' until the counts land");
        assertEquals(Set.of(KEY), asked.get(0).keys(), "only entries with a per-player limit are counted");
        answer(STEVE, Map.of(KEY, 1L));

        assertTrue(limits.isReady(STEVE));
        assertEquals(1, limits.count(STEVE, KEY, Period.DAY));
        assertEquals(OptionalLong.of(1), mirror.player(STEVE, KEY, Period.DAY), "placeholders see the counts");
        assertEquals(OptionalLong.of(120), currencies.cached(STEVE, "gems"), "balances cached for the menus");
    }

    @Test
    void joinCountsThatLandAfterTheyQuitAreDropped() {
        sessions.join(STEVE);
        players.online.remove(STEVE);
        sessions.quit(STEVE);

        answer(STEVE, Map.of(KEY, 1L));

        assertFalse(limits.isReady(STEVE), "nothing kept for a player who left");
        assertEquals(OptionalLong.empty(), mirror.player(STEVE, KEY, Period.DAY));
    }

    @Test
    void aFailedJoinQueryLeavesLimitedEntriesLoading() {
        sessions.join(STEVE);
        asked.get(0).answer().completeExceptionally(new IllegalStateException("database is closed"));
        main.drain();

        assertFalse(limits.isReady(STEVE), "never treat a failed count as zero");
    }

    // ------------------------------------------------------------------ quit

    @Test
    void quitForgetsEveryCache() {
        money.balances.put(STEVE, 120L);
        joined();
        assertEquals(PurchaseResult.SUCCESS, settle(click("key")));
        assertTrue(currencies.cached(STEVE, "gems").isPresent());

        players.online.remove(STEVE);
        sessions.quit(STEVE);

        assertFalse(limits.isReady(STEVE), "limit counts forgotten");
        assertEquals(OptionalLong.empty(), mirror.player(STEVE, KEY, Period.DAY), "placeholder mirror forgotten");
        assertEquals(OptionalLong.empty(), currencies.cached(STEVE, "gems"), "balance cache forgotten");
        // Click cooldown forgotten: a rejoin inside click-cooldown-ms is not silently ignored.
        players.online.add(STEVE);
        joined();
        assertNotEquals(PurchaseResult.COOLDOWN, click("key"));
    }

    private PurchaseResult settle(PurchaseResult immediate) {
        main.drain();
        return immediate != null ? immediate : results.get(results.size() - 1);
    }

    @Test
    void quitDuringPurchaseRefundsAfterCharge() {
        joined();
        money.balances.put(STEVE, 100L);
        money.holdCharges = true;

        click("key");
        main.drain();
        assertTrue(service.isInFlight(STEVE));
        players.online.remove(STEVE);
        sessions.quit(STEVE);                 // PlayerQuitEvent while CraftedEconomy is still answering
        money.answer(0, TransferOutcome.SUCCESS);
        main.drain();

        assertEquals(PurchaseResult.REFUNDED, results.get(results.size() - 1));
        assertTrue(console.ran.isEmpty(), "nothing granted to a player who left");
        assertEquals(100L, money.balances.get(STEVE), "charged, then paid back");
        assertEquals(PurchaseStatus.REFUNDED, records.only().status());
        assertFalse(service.isInFlight(STEVE));
        assertFalse(limits.isReady(STEVE), "the late result didn't re-create the quitter's counts");
    }

    // ------------------------------------------------------------------ reload

    @Test
    void reloadMakesLimitedEntriesWaitForCountsThatCoverNewLimits() {
        joined();
        sessions.loadGlobal();
        answer(null, Map.of());
        EntryKey lamp = new EntryKey(SHOP, "lamp");

        // /cas reload: the lamp gets a per-player limit it didn't have when Steve joined.
        swapIn(entry("key", 50, new Limits(new PeriodLimits(0, 2, 0, 0), PeriodLimits.NONE)),
                entry("lamp", 5, new Limits(new PeriodLimits(0, 1, 0, 0), PeriodLimits.NONE)));
        sessions.reloadAll(List.of(STEVE));

        assertFalse(limits.isReady(STEVE), "no purchase of a limited entry until the new counts land");
        assertFalse(limits.isGlobalReady());
        assertEquals(PurchaseResult.LOADING, click("lamp"));
        Asked steve = asked.stream().filter(a -> STEVE.equals(a.player())).reduce((a, b) -> b).orElseThrow();
        assertEquals(Set.of(KEY, lamp), steve.keys(), "the new limit is counted");

        clock.advanceMillis(1000);
        answer(STEVE, Map.of(KEY, 1L, lamp, 1L));
        answer(null, Map.of());

        assertTrue(limits.isReady(STEVE));
        assertEquals(1, limits.count(STEVE, lamp, Period.DAY), "rows bought before the limit existed count");
        assertEquals(OptionalLong.of(1), mirror.player(STEVE, lamp, Period.DAY));
        assertEquals(PurchaseResult.LIMIT_PLAYER, click("lamp"));
    }
}
