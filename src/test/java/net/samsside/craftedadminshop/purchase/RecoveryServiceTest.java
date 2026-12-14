package net.samsside.craftedadminshop.purchase;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.log.PurchaseLog;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeInventory;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMain;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeMoney;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakePlayers;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeRecords;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.FakeVirtual;
import net.samsside.craftedadminshop.purchase.PurchaseFakes.MutableClock;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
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
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecoveryServiceTest {

    private static final UUID STEVE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @TempDir
    Path logs;

    private FakeMain main;
    private FakePlayers players;
    private FakeInventory inventory;
    private FakeRecords records;
    private FakeVirtual virtual;
    private MoneyGateway money;
    private FakeMoney fakeMoney;
    private RecoveryService recovery;
    private final List<RecoveryService.Resolution> done = new ArrayList<>();

    @BeforeEach
    void setUp() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-14T12:00:00Z"));
        main = new FakeMain(clock);
        players = new FakePlayers();
        players.online.add(STEVE);
        inventory = new FakeInventory(players);
        records = new FakeRecords();
        virtual = new FakeVirtual();
        fakeMoney = new FakeMoney();
        money = fakeMoney;
        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        currencies.put("gems", new CurrencyDef("gems", CurrencyType.CRAFTEDECONOMY, "", "shop", "gems", "gem",
                "<aqua><amount></aqua>", "", "♦"));
        currencies.put("coins", new CurrencyDef("coins", CurrencyType.ITEM, "material:EMERALD", "", "coins", "coin",
                "<green><amount></green>", "", "●"));
        Settings settings = new Settings("test", ZoneId.of("UTC"), 0, 10, 0, false,
                new Settings.Sounds(Optional.empty(), Optional.empty(), Optional.empty()), false, false, 30,
                currencies);
        Logger logger = Logger.getLogger("RecoveryServiceTest");
        recovery = new RecoveryService(records, virtual, () -> Optional.of(money), inventory, () -> settings, main,
                new PurchaseLog(logger, logs, () -> settings, clock, Runnable::run), logger);
    }

    private long review(String currency, long price) {
        return records.insert(PurchaseRow.create(STEVE, "Steve", "s", "e", "Thing", currency, price,
                PurchaseStatus.REVIEW, "grant 2 failed", 1L)).join();
    }

    private RecoveryService.Outcome resolve(long id, boolean refund) {
        recovery.resolve(id, refund, "Sam", done::add);
        main.drain();
        return done.get(done.size() - 1).outcome();
    }

    @Test
    void refundPaysOnceEvenWhenAskedTwice() {
        long id = review("gems", 50);
        assertEquals(RecoveryService.Outcome.REFUNDED, resolve(id, true));
        assertEquals(RecoveryService.Outcome.NOT_IN_REVIEW, resolve(id, true));
        assertEquals(List.of("pay shop 50 shop:s/e refund #" + id), fakeMoney.calls);
        assertEquals(PurchaseStatus.REFUNDED, records.rows.get(id).status());
        assertTrue(records.rows.get(id).detail().contains("refunded by Sam"));
    }

    @Test
    void unknownRefundGoesBackToReview() {
        money = new FakeMoney() {
            @Override
            public CompletableFuture<TransferOutcome> pay(UUID player, String account, long amount, String reason) {
                return CompletableFuture.failedFuture(new IllegalStateException("timeout"));
            }
        };
        long id = review("gems", 50);
        assertEquals(RecoveryService.Outcome.REFUND_FAILED, resolve(id, true));
        assertEquals(PurchaseStatus.REVIEW, records.rows.get(id).status());
        assertTrue(records.rows.get(id).detail().contains("check the balance"), records.rows.get(id).detail());
    }

    @Test
    void itemRefundForAnOfflinePlayerIsByHand() {
        long id = review("coins", 4);
        players.online.remove(STEVE);
        assertEquals(RecoveryService.Outcome.GIVE_ITEMS_BY_HAND, resolve(id, true));
        assertEquals(PurchaseStatus.REFUNDED, records.rows.get(id).status());

        long online = review("coins", 4);
        players.online.add(STEVE);
        assertEquals(RecoveryService.Outcome.REFUNDED, resolve(online, true));
        assertEquals(4, inventory.coins(STEVE));
    }

    @Test
    void completeAndMissingRows() {
        long id = review("gems", 50);
        assertEquals(RecoveryService.Outcome.COMPLETED, resolve(id, false));
        assertEquals(PurchaseStatus.COMPLETE, records.rows.get(id).status());
        assertEquals(RecoveryService.Outcome.NOT_IN_REVIEW, resolve(999, false));
        assertTrue(fakeMoney.calls.isEmpty());
    }

    @Test
    void balancesStayUntouchedForCompletes() {
        fakeMoney.balances.put(STEVE, 10L);
        long id = review("gems", 50);
        resolve(id, false);
        assertEquals(OptionalLong.of(10), fakeMoney.balance(STEVE).join());
    }
}
