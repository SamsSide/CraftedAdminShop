package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeConsole;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeInventory;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeLuckPerms;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMain;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMoney;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakePlayers;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeVirtual;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.MutableClock;
import net.samsside.craftedadminshop.shop.Grant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrantRunnerTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private MutableClock clock;
    private FakeMain main;
    private FakePlayers players;
    private FakeInventory inventory;
    private FakeConsole console;
    private FakeLuckPerms luckPerms;
    private FakeMoney money;
    private FakeVirtual virtual;
    private GrantRunner runner;
    private Settings settings;
    private final List<GrantRunner.Report> reports = new ArrayList<>();

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-14T12:00:00Z"));
        main = new FakeMain(clock);
        players = new FakePlayers();
        players.online.add(STEVE);
        inventory = new FakeInventory(players);
        console = new FakeConsole();
        luckPerms = new FakeLuckPerms();
        money = new FakeMoney();
        virtual = new FakeVirtual();
        runner = new GrantRunner(main, inventory, console, () -> Optional.<LuckPermsGateway>of(luckPerms),
                () -> Optional.<MoneyGateway>of(money), virtual, Logger.getLogger("GrantRunnerTest"));
        CurrencyDef gems = new CurrencyDef("gems", CurrencyType.CRAFTEDECONOMY, "", "shop", "gems", "gem",
                "<aqua><amount></aqua>", "", "♦");
        settings = new Settings("test", ZoneId.of("UTC"), 0, 10, 0, false,
                new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), true, false, 30,
                Map.of("gems", gems));
    }

    private GrantRunner.Context as(String name) {
        return new GrantRunner.Context(STEVE, name, "s", "e", settings);
    }

    private GrantRunner.Report run(String name, Grant... grants) {
        runner.run(as(name), List.of(grants), reports::add);
        main.drain();
        assertEquals(1, reports.size(), "done exactly once");
        return reports.get(0);
    }

    @Test
    void commandFalseIsFailure() {
        console.failing.add("crates");
        GrantRunner.Report report = run("Steve", new Grant.CommandGrant("crates give {player} vote 1", 0),
                new Grant.CommandGrant("say {player}", 0));

        assertEquals(GrantRunner.Failure.FAILED, report.failure());
        assertEquals(0, report.failedIndex());
        assertTrue(report.nothingGiven(), "the first grant failed definitely: safe to refund");
        assertEquals(List.of("crates give Steve vote 1"), console.ran, "the run stopped at the failure");
    }

    @Test
    void commandThatThrowsIsUnknown() {
        ConsoleCommands throwing = command -> {
            throw new IllegalStateException("boom");
        };
        runner = new GrantRunner(main, inventory, throwing, Optional::empty, Optional::empty, virtual,
                Logger.getLogger("GrantRunnerTest"));
        GrantRunner.Report report = run("Steve", new Grant.CommandGrant("say hi", 0));
        assertEquals(GrantRunner.Failure.UNKNOWN, report.failure(), "a throw may have run part-way");
        assertFalse(report.nothingGiven(), "never refunded");

        reports.clear();
        GrantRunner.Report crate = run("Steve", new Grant.CrateOwnershipGrant("pirate_hat"));
        assertEquals(GrantRunner.Failure.UNKNOWN, crate.failure());
    }

    @Test
    void unsafeNameRefusedBeforeRun() {
        GrantRunner.Report report = run("Steve; op me", new Grant.CommandGrant("give {player} diamond 1", 0));

        assertEquals(GrantRunner.Failure.FAILED, report.failure());
        assertTrue(console.ran.isEmpty(), "nothing dispatched");
        assertTrue(report.reason().contains("not safe"), report.reason());
    }

    @Test
    void floodgateNameAndUuidAreFilled() {
        GrantRunner.Report report = run(".Bedrock_Kid", new Grant.CommandGrant("give {player} key 1 {uuid}", 0),
                new Grant.CrateOwnershipGrant("pirate_hat"));
        assertTrue(report.allRan());
        assertEquals(List.of("give .Bedrock_Kid key 1 " + STEVE, "cca grant .Bedrock_Kid pirate_hat"), console.ran);
    }

    @Test
    void laterFailureIsNotNothingGiven() {
        console.failing.add("crates");
        GrantRunner.Report report = run("Steve", new Grant.ItemGrant("material:STONE", new byte[0], 2),
                new Grant.CommandGrant("crates give {player}", 0));
        assertEquals(1, report.failedIndex());
        assertFalse(report.nothingGiven());
        assertEquals(1, report.ran());
        assertTrue(report.describe().startsWith("grants 1/2 ran (item material:STONE x2)"), report.describe());
    }

    @Test
    void permissionRefusedIsFailureButExceptionIsUnknown() {
        luckPerms.answer = node -> CompletableFuture.completedFuture(false);
        assertEquals(GrantRunner.Failure.FAILED, run("Steve", new Grant.PermissionGrant("a.b", false)).failure());

        reports.clear();
        luckPerms.answer = node -> CompletableFuture.failedFuture(new IllegalStateException("save failed"));
        GrantRunner.Report unknown = run("Steve", new Grant.PermissionGrant("a.b", true));
        assertEquals(GrantRunner.Failure.UNKNOWN, unknown.failure());
        assertFalse(unknown.nothingGiven(), "LuckPerms may have saved it");
        assertEquals(List.of("a.b server=test", "a.b"), luckPerms.granted);
    }

    @Test
    void permissionWithoutAnswerTimesOutAsUnknown() {
        luckPerms.answer = node -> new CompletableFuture<>();
        runner.run(as("Steve"), List.of(new Grant.PermissionGrant("a.b", false)), reports::add);
        main.drain();
        assertTrue(reports.isEmpty());
        main.advance(10_000);
        assertEquals(GrantRunner.Failure.UNKNOWN, reports.get(0).failure());
    }

    @Test
    void currencyGrantPaysFromTheAccount() {
        GrantRunner.Report report = run("Steve", new Grant.CurrencyGrant("gems", 7));
        assertTrue(report.allRan());
        assertEquals(List.of("pay shop 7 shop:s/e"), money.calls);
        assertEquals(7L, money.balances.get(STEVE));
    }

    @Test
    void syncGrantsFinishInTheCall() {
        runner.run(as("Steve"), List.of(new Grant.ItemGrant("material:STONE", new byte[0], 1),
                new Grant.CommandGrant("say {player}", 0)), reports::add);
        assertEquals(1, reports.size(), "no main-thread hop for synchronous grants");
        assertTrue(reports.get(0).allRan());
    }
}
