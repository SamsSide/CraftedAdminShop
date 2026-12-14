package net.samsside.craftedadminshop.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.config.SoundSet;
import net.samsside.craftedadminshop.limit.Counts;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.purchase.MainThread;
import net.samsside.craftedadminshop.purchase.RecoveryService;
import net.samsside.craftedadminshop.shop.ConfirmMode;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.LoadReport;
import net.samsside.craftedadminshop.shop.Limits;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code /cas}: routing, permissions, argument bounds and tab-complete, through fakes (no server). */
class CasArgsTest {

    private static final UUID STEVE_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Set<String> ALL_NODES = Set.of(Nodes.OPEN, Nodes.RELOAD, Nodes.HISTORY, Nodes.REVIEW,
            Nodes.CURRENCY, Nodes.LIMITS);

    // ---- fakes ----

    /** A sender holding some nodes; remembers the message keys it was sent. */
    private static final class FakeCaller implements Caller {
        final Set<String> nodes;
        final boolean console;
        final List<String> sent = new ArrayList<>();

        FakeCaller(boolean console, Set<String> nodes) {
            this.console = console;
            this.nodes = nodes;
        }

        @Override
        public boolean has(String node) {
            return nodes.contains(node);
        }

        @Override
        public boolean isConsole() {
            return console;
        }

        @Override
        public String name() {
            return console ? "CONSOLE" : "Staff";
        }

        @Override
        public boolean bedrock() {
            return false;
        }

        @Override
        public Component render(String key, TagResolver... resolvers) {
            return Component.text(key);
        }

        @Override
        public void send(String key, TagResolver... resolvers) {
            sent.add(key);
        }
    }

    /** A database that answers at once and writes down every call. */
    private static final class FakeStore implements AdminStore {
        final List<String> calls = new ArrayList<>();
        long balance = 50;
        int total = 0;
        boolean failing = false;

        private <T> CompletableFuture<T> answer(T value) {
            return failing ? CompletableFuture.failedFuture(new IllegalStateException("db down"))
                    : CompletableFuture.completedFuture(value);
        }

        @Override
        public CompletableFuture<List<PurchaseRow>> history(UUID player, int page, int size) {
            calls.add("history " + page);
            return answer(List.of(row(1)));
        }

        @Override
        public CompletableFuture<Integer> count(UUID player) {
            return answer(total);
        }

        @Override
        public CompletableFuture<List<PurchaseRow>> inReview(int page) {
            calls.add("inReview " + page);
            return answer(List.of(row(7)));
        }

        @Override
        public CompletableFuture<Integer> reviewCount() {
            return answer(total);
        }

        @Override
        public CompletableFuture<Integer> resetLimits(UUID player, String shop, String entry) {
            calls.add("resetLimits " + shop + "/" + entry);
            return answer(3);
        }

        @Override
        public CompletableFuture<Counts> countsForPlayer(UUID player, java.util.Collection<EntryKey> keys,
                                                         LimitWindow window, Instant now) {
            calls.add("countsForPlayer");
            return CompletableFuture.completedFuture(Counts.empty(now));
        }

        @Override
        public CompletableFuture<Counts> globalCounts(java.util.Collection<EntryKey> keys, LimitWindow window,
                                                      Instant now) {
            calls.add("globalCounts");
            return CompletableFuture.completedFuture(Counts.empty(now));
        }

        @Override
        public CompletableFuture<Long> balance(String currency, UUID player) {
            calls.add("balance " + currency);
            return answer(balance);
        }

        @Override
        public CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason,
                                                String actor) {
            calls.add("debit " + amount);
            if (balance < amount) {
                return CompletableFuture.completedFuture(false);
            }
            balance -= amount;
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason,
                                              String actor) {
            calls.add("credit " + amount);
            balance += amount;
            return answer(balance);
        }

        @Override
        public CompletableFuture<Long> set(String currency, UUID player, long amount, String reason, String actor) {
            calls.add("set " + amount);
            balance = amount;
            return answer(balance);
        }
    }

    private static PurchaseRow row(long id) {
        return new PurchaseRow(id, STEVE_ID, "Steve", "shop", "sword", "Sword", "points", 5, PurchaseStatus.REVIEW,
                "grant failed", true, 1_000L, 1_000L);
    }

    private static Player player(String name, UUID id) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getName" -> name;
                    case "getUniqueId" -> id;
                    case "hashCode" -> id.hashCode();
                    case "equals" -> proxy == args[0];
                    case "toString" -> "Player[" + name + "]";
                    default -> method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }

    private static Entry entry(String id) {
        return new Entry("shop", id, "", 0, true, "material:STONE", new byte[0], 1, "Name", List.of(), 10, "points",
                ConfirmMode.AUTO, "", false, "", Limits.NONE, List.of(new Grant.ItemGrant("material:STONE", new byte[0],
                1)), "");
    }

    private static Shop shop(String id, String openPermission, boolean enabled) {
        return new Shop(id, "Title", "material:CHEST", List.of(), "points", openPermission, 0, enabled, List.of(),
                List.of(entry("sword")));
    }

    private static CurrencyDef currency(String id, CurrencyType type) {
        return new CurrencyDef(id, type, "", "", id, id, "<aqua><amount></aqua>", "", "♦");
    }

    // ---- fixture ----

    private FakeStore store;
    private ShopCatalog catalog;
    private LimitCache limits;
    private final List<String> opened = new ArrayList<>();
    private final List<String> resolved = new ArrayList<>();
    private final List<String> hooks = new ArrayList<>();
    private RecoveryService.Outcome nextOutcome = RecoveryService.Outcome.REFUNDED;
    private ReloadOutcome nextReload = ReloadOutcome.ok();
    private CasCommand command;
    private CasTabCompleter completer;

    @BeforeEach
    void setUp() {
        store = new FakeStore();
        catalog = new ShopCatalog();
        Map<String, Shop> shops = new LinkedHashMap<>();
        shops.put("shop", shop("shop", "", true));
        shops.put("vip", shop("vip", "shop.vip", true));
        catalog.swap(new LoadReport(shops, List.of(), List.of()));
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC);
        limits = new LimitCache(new LimitWindow(ZoneOffset.UTC), clock);

        Map<String, CurrencyDef> currencies = new LinkedHashMap<>();
        currencies.put("points", currency("points", CurrencyType.VIRTUAL));
        currencies.put("gems", currency("gems", CurrencyType.CRAFTEDECONOMY));
        currencies.put("coins", currency("coins", CurrencyType.ITEM));
        Settings settings = new Settings("test", ZoneId.of("UTC"), 300, 10, 0, false,
                SoundSet.SILENT, true, true, 30,
                currencies);

        Player steve = player("Steve", STEVE_ID);
        PlayerDirectory directory = new PlayerDirectory() {
            @Override
            public Optional<Player> online(String name) {
                return name.equalsIgnoreCase("steve") ? Optional.of(steve) : Optional.empty();
            }

            @Override
            public Optional<Target> find(String input) {
                return online(input).map(p -> new Target(STEVE_ID, "Steve"));
            }
        };
        MainThread now = new MainThread() {
            @Override
            public void execute(Runnable task) {
                task.run();
            }

            @Override
            public Cancellable later(long delayMillis, Runnable task) {
                task.run();
                return () -> {
                };
            }

            @Override
            public boolean isMainThread() {
                return true;
            }
        };
        CommandDeps.Resolver resolver = (id, refund, staff, done) -> {
            resolved.add(id + (refund ? " refund " : " complete ") + staff);
            done.accept(new RecoveryService.Resolution(nextOutcome, id, Optional.of(row(id)), "5 points"));
        };
        CommandDeps deps = new CommandDeps(() -> settings, () -> null, catalog, store, limits, clock, now,
                (target, shop, category) -> opened.add(target.getName() + " " + shop.id() + " " + category.orElse("-")),
                () -> nextReload, resolver, (bedrock, def, amount) -> amount + " " + def.id(), directory,
                player -> false, new ReviewIds(), id -> hooks.add("balance " + id), id -> hooks.add("limits " + id),
                java.util.logging.Logger.getLogger("test"));
        command = new CasCommand(deps);
        completer = new CasTabCompleter(new CasTabCompleter.Directory() {
            @Override
            public List<String> shopIds() {
                return List.of("shop", "vip");
            }

            @Override
            public List<String> categoryIds(String shop) {
                return List.of("tools");
            }

            @Override
            public List<String> entryIds(String shop) {
                return List.of("sword");
            }

            @Override
            public List<String> reviewIds() {
                return List.of("7");
            }

            @Override
            public List<String> virtualCurrencyIds() {
                return List.of("points");
            }
        });
    }

    private FakeCaller staff(String... nodes) {
        return new FakeCaller(false, Set.of(nodes));
    }

    private FakeCaller console() {
        return new FakeCaller(true, ALL_NODES);
    }

    private static List<String> sample(Sub sub) {
        return switch (sub) {
            case OPEN -> List.of("open", "shop", "steve");
            case RELOAD -> List.of("reload");
            case HISTORY -> List.of("history", "steve");
            case REVIEW -> List.of("review");
            case RESOLVE -> List.of("resolve", "7", "refund");
            case CURRENCY -> List.of("currency", "balance", "steve", "points");
            case LIMITS -> List.of("limits", "reset", "steve", "shop", "sword");
        };
    }

    private void run(FakeCaller caller, List<String> args) {
        command.run(caller, "cas", args.toArray(String[]::new));
    }

    private void run(FakeCaller caller, String... args) {
        command.run(caller, "cas", args);
    }

    // ---- tests ----

    @Test
    void eachSubcommandNeedsItsNode() {
        for (Sub sub : Sub.values()) {
            // Everything except this sub's node (review and resolve share one): refused, nothing happened.
            Set<String> others = new HashSet<>(ALL_NODES);
            others.remove(sub.node());
            FakeCaller denied = new FakeCaller(false, others);
            run(denied, sample(sub));
            assertEquals(List.of("no-permission"), denied.sent, sub + " without " + sub.node());

            // Only this sub's node: it runs (no refusal).
            FakeCaller allowed = staff(sub.node());
            run(allowed, sample(sub));
            assertFalse(allowed.sent.contains("no-permission"), sub + " with " + sub.node());
            assertFalse(allowed.sent.isEmpty(), sub + " answered");
        }
        // The denied runs did nothing at all: one open and one resolve, from the allowed runs.
        assertEquals(1, opened.size());
        assertEquals(1, resolved.size());

        // A sender with no node learns nothing: not even whether a sub-command exists.
        FakeCaller nobody = staff();
        run(nobody, "banana");
        run(nobody);
        assertEquals(List.of("no-permission", "no-permission"), nobody.sent);
        // With a node an unknown word is reported as such.
        FakeCaller some = staff(Nodes.RELOAD);
        run(some, "banana");
        assertEquals(List.of("unknown-subcommand"), some.sent);
    }

    @Test
    void tabCompleteHidesUnpermitted() {
        Set<String> historyOnly = Set.of(Nodes.HISTORY);
        assertEquals(List.of("history"), completer.complete(historyOnly::contains, List.of("Steve"), new String[]{""}));
        assertEquals(List.of("Steve"),
                completer.complete(historyOnly::contains, List.of("Steve"), new String[]{"history", ""}));
        // Below a sub-command the sender may not run: nothing, and never null.
        assertEquals(List.of(), completer.complete(historyOnly::contains, List.of("Steve"), new String[]{"open", ""}));
        assertEquals(List.of(),
                completer.complete(historyOnly::contains, List.of("Steve"), new String[]{"currency", "give", ""}));
        // No node at all: nothing.
        assertEquals(List.of(), completer.complete(n -> false, List.of("Steve"), new String[]{""}));
        assertEquals(List.of(), completer.complete(n -> false, List.of("Steve"), new String[]{"history", ""}));

        // Review's node shows review and resolve; the full set lists all seven, prefix-filtered.
        assertEquals(List.of("review", "resolve"),
                completer.complete(Set.of(Nodes.REVIEW)::contains, List.of(), new String[]{"re"}).stream()
                        .filter(s -> !s.equals("reload")).toList());
        assertEquals(List.of("open", "reload", "history", "review", "resolve", "currency", "limits"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{""}));
        // Arguments.
        assertEquals(List.of("shop", "vip"), completer.complete(ALL_NODES::contains, List.of(), new String[]{"open", ""}));
        assertEquals(List.of("tools"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{"open", "shop", "steve", ""}));
        assertEquals(List.of("give", "take", "set", "balance"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{"currency", ""}));
        assertEquals(List.of("points"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{"currency", "give", "steve", "p"}));
        assertEquals(List.of("sword"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{"limits", "reset", "steve", "shop", ""}));
        assertEquals(List.of("refund", "complete"),
                completer.complete(ALL_NODES::contains, List.of(), new String[]{"resolve", "7", ""}));
    }

    @Test
    void currencyRefusesNonVirtual() {
        for (String id : List.of("gems", "coins")) {
            FakeCaller caller = console();
            run(caller, "currency", "give", "steve", id, "5");
            assertEquals(List.of("currency.not-virtual"), caller.sent, id);
        }
        assertTrue(store.calls.isEmpty(), "no database call for a non-virtual currency: " + store.calls);

        FakeCaller unknown = console();
        run(unknown, "currency", "give", "steve", "nope", "5");
        assertEquals(List.of("unknown-currency"), unknown.sent);

        FakeCaller ok = console();
        run(ok, "currency", "give", "steve", "points", "5");
        assertEquals(List.of("currency.changed"), ok.sent);
        assertEquals(List.of("credit 5"), store.calls);
        assertEquals(List.of("balance " + STEVE_ID), hooks);
    }

    @Test
    void amountBounds() {
        assertInstanceOf(CasArgs.Number.OutOfRange.class, CasArgs.amount("0", false));
        assertInstanceOf(CasArgs.Number.Valid.class, CasArgs.amount("1", false));
        assertInstanceOf(CasArgs.Number.Valid.class, CasArgs.amount("1000000000", false));
        assertInstanceOf(CasArgs.Number.OutOfRange.class, CasArgs.amount("1000000001", false));
        assertInstanceOf(CasArgs.Number.Valid.class, CasArgs.amount("0", true));
        assertInstanceOf(CasArgs.Number.OutOfRange.class, CasArgs.amount("-1", true));
        assertInstanceOf(CasArgs.Number.NotANumber.class, CasArgs.amount("1.5", false));
        assertInstanceOf(CasArgs.Number.NotANumber.class, CasArgs.amount("ten", false));
        assertInstanceOf(CasArgs.Number.NotANumber.class, CasArgs.amount("", false));
        assertInstanceOf(CasArgs.Number.NotANumber.class, CasArgs.amount("99999999999999999999", false));

        // Through the command: out-of-range and non-numeric are refused before the database is touched.
        for (String bad : List.of("0", "-5", "1000000001", "abc", "2.5")) {
            FakeCaller caller = console();
            run(caller, "currency", "give", "steve", "points", bad);
            assertEquals(List.of("invalid-number"), caller.sent, "give " + bad);
        }
        FakeCaller takeZero = console();
        run(takeZero, "currency", "take", "steve", "points", "0");
        assertEquals(List.of("invalid-number"), takeZero.sent);
        assertTrue(store.calls.isEmpty(), "nothing written for bad amounts: " + store.calls);

        FakeCaller setZero = console();
        run(setZero, "currency", "set", "steve", "points", "0");
        assertEquals(List.of("currency.changed"), setZero.sent);
        FakeCaller giveMax = console();
        run(giveMax, "currency", "give", "steve", "points", "1000000000");
        assertEquals(List.of("currency.changed"), giveMax.sent);
        assertEquals(List.of("balance points", "set 0", "credit 1000000000"), store.calls);
    }

    @Test
    void takeMoreThanTheBalanceIsRefused() {
        store.balance = 3;
        FakeCaller caller = console();
        run(caller, "currency", "take", "steve", "points", "10");
        assertEquals(List.of("currency.not-enough"), caller.sent);
        assertEquals(3, store.balance);
        assertTrue(hooks.isEmpty());
    }

    @Test
    void openFromConsoleSkipsOpenPermission() {
        FakeCaller console = new FakeCaller(true, Set.of(Nodes.OPEN));
        run(console, "open", "vip", "steve");
        assertEquals(List.of("open.opened"), console.sent);
        assertEquals(List.of("Steve vip -"), opened);

        // A player needs the shop's own permission as well as the admin node.
        FakeCaller noVip = staff(Nodes.OPEN);
        run(noVip, "open", "vip", "steve");
        assertEquals(List.of("open.no-access"), noVip.sent);
        assertEquals(1, opened.size());

        FakeCaller vip = staff(Nodes.OPEN, "shop.vip");
        run(vip, "open", "vip", "steve");
        assertEquals(List.of("open.opened"), vip.sent);
        assertEquals(2, opened.size());

        // A shop with no open-permission needs only the admin node.
        FakeCaller plain = staff(Nodes.OPEN);
        run(plain, "open", "shop", "steve");
        assertEquals(List.of("open.opened"), plain.sent);
    }

    @Test
    void openReportsWhatIsMissing() {
        FakeCaller unknownShop = console();
        run(unknownShop, "open", "nope", "steve");
        assertEquals(List.of("open.unknown-shop"), unknownShop.sent);

        FakeCaller offline = console();
        run(offline, "open", "shop", "alex");
        assertEquals(List.of("player-not-online"), offline.sent);

        FakeCaller unknownCategory = console();
        run(unknownCategory, "open", "shop", "steve", "tools");
        assertEquals(List.of("usage"), unknownCategory.sent);

        FakeCaller closed = console();
        Map<String, Shop> shops = new LinkedHashMap<>(catalog.snapshot());
        shops.put("shut", shop("shut", "", false));
        catalog.swap(new LoadReport(shops, List.of(), List.of()));
        run(closed, "open", "shut", "steve");
        assertEquals(List.of("open.shop-closed"), closed.sent);
        assertTrue(opened.isEmpty());
    }

    @Test
    void historyClampsThePageAndKeepsNamesOnTheDatabaseThread() {
        store.total = 25;
        FakeCaller caller = console();
        run(caller, "history", "steve", "9");
        assertEquals(List.of("history 3"), store.calls);
        assertEquals(List.of("history.header", "history.line"), caller.sent);

        FakeCaller bad = console();
        run(bad, "history", "steve", "0");
        assertEquals(List.of("invalid-number"), bad.sent);

        store.total = 0;
        FakeCaller empty = console();
        run(empty, "history", "steve");
        assertEquals(List.of("history.empty"), empty.sent);

        FakeCaller nobody = console();
        run(nobody, "history", "alex");
        assertEquals(List.of("player-not-online"), nobody.sent);
    }

    @Test
    void resolveMapsEachOutcomeToItsMessage() {
        Map<RecoveryService.Outcome, String> expected = Map.of(
                RecoveryService.Outcome.REFUNDED, "resolve.refunded",
                RecoveryService.Outcome.COMPLETED, "resolve.completed",
                RecoveryService.Outcome.NOT_IN_REVIEW, "resolve.not-in-review",
                RecoveryService.Outcome.REFUND_FAILED, "resolve.refund-failed",
                RecoveryService.Outcome.GIVE_ITEMS_BY_HAND, "resolve.give-items-by-hand");
        for (var e : expected.entrySet()) {
            nextOutcome = e.getKey();
            FakeCaller caller = console();
            run(caller, "resolve", "7", "refund");
            assertEquals(List.of(e.getValue()), caller.sent, e.getKey().name());
        }
        assertEquals("7 refund CONSOLE", resolved.getFirst());

        FakeCaller badId = console();
        run(badId, "resolve", "x", "refund");
        assertEquals(List.of("invalid-number"), badId.sent);
        FakeCaller badAction = console();
        run(badAction, "resolve", "7", "maybe");
        assertEquals(List.of("usage"), badAction.sent);
        assertEquals(expected.size(), resolved.size());
    }

    @Test
    void limitsResetReloadsTheOnlinePlayersCounts() {
        limits.load(STEVE_ID, Counts.empty(Instant.parse("2026-12-14T09:00:00Z")));
        FakeCaller caller = console();
        run(caller, "limits", "reset", "steve", "shop", "sword");
        assertEquals(List.of("limits.reset"), caller.sent);
        assertEquals(List.of("resetLimits shop/sword", "countsForPlayer"), store.calls);
        assertEquals(List.of("limits " + STEVE_ID), hooks);

        // A player whose counts are not cached has nothing to reload.
        store.calls.clear();
        hooks.clear();
        limits.forget(STEVE_ID);
        run(console(), "limits", "reset", "steve", "shop", "sword");
        assertEquals(List.of("resetLimits shop/sword"), store.calls);

        FakeCaller noShop = console();
        run(noShop, "limits", "reset", "steve", "nope", "sword");
        assertEquals(List.of("unknown-shop"), noShop.sent);
        FakeCaller noEntry = console();
        run(noEntry, "limits", "reset", "steve", "shop", "axe");
        assertEquals(List.of("unknown-entry"), noEntry.sent);
    }

    @Test
    void aDatabaseFailureTellsStaff() {
        store.failing = true;
        store.total = 5;
        List<List<String>> lines = List.of(List.of("history", "steve"), List.of("review"),
                List.of("currency", "balance", "steve", "points"), List.of("currency", "give", "steve", "points", "5"),
                List.of("limits", "reset", "steve", "shop", "sword"));
        for (List<String> line : lines) {
            FakeCaller caller = console();
            run(caller, line);
            assertEquals(List.of("command-failed"), caller.sent, String.join(" ", line));
        }
        assertTrue(hooks.isEmpty());
    }

    @Test
    void reloadReportsEachFailedShopThenTheResult() {
        FakeCaller ok = console();
        run(ok, "reload");
        assertEquals(List.of("reloaded"), ok.sent);

        nextReload = new ReloadOutcome.Reloaded(List.of(new ReloadOutcome.ShopFailure("a", "bad", true),
                new ReloadOutcome.ShopFailure("b", "worse", false)));
        FakeCaller partial = console();
        run(partial, "reload");
        assertEquals(List.of("reload.shop-failed", "reload.shop-failed-new", "reloaded"), partial.sent);

        nextReload = new ReloadOutcome.Failed();
        FakeCaller failed = console();
        run(failed, "reload");
        assertEquals(List.of("reload-failed"), failed.sent);
    }
}
