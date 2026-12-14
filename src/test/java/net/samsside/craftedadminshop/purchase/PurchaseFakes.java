package net.samsside.craftedadminshop.purchase;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.SoundEvent;
import net.samsside.craftedadminshop.currency.ItemCurrency;
import net.samsside.craftedadminshop.currency.StackView;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import org.bukkit.entity.Player;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/** Hand-written fakes for the pipeline's ports and gateways (JUnit only, no server). */
final class PurchaseFakes {

    private PurchaseFakes() {
    }

    /** A clock the test moves by hand. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advanceMillis(long millis) {
            now = now.plusMillis(millis);
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock self = this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return self.withZone(other);
                }

                @Override
                public Instant instant() {
                    return self.instant();
                }
            };
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The main thread: a queue the test drains, and timers that fire when the clock passes them. */
    static final class FakeMain implements MainThread {
        private final MutableClock clock;
        private final Deque<Runnable> queue = new ArrayDeque<>();
        private final List<Timer> timers = new ArrayList<>();

        private static final class Timer {
            final long due;
            final Runnable task;
            boolean cancelled;

            Timer(long due, Runnable task) {
                this.due = due;
                this.task = task;
            }
        }

        FakeMain(MutableClock clock) {
            this.clock = clock;
        }

        @Override
        public synchronized void execute(Runnable task) {
            queue.add(task);
        }

        @Override
        public synchronized Cancellable later(long delayMillis, Runnable task) {
            Timer timer = new Timer(clock.millis() + Math.max(1, delayMillis), task);
            timers.add(timer);
            return () -> timer.cancelled = true;
        }

        @Override
        public boolean isMainThread() {
            return true;
        }

        /** Runs queued tasks until none are left. */
        void drain() {
            for (int guard = 0; guard < 10_000; guard++) {
                Runnable next;
                synchronized (this) {
                    next = queue.poll();
                }
                if (next == null) {
                    return;
                }
                next.run();
            }
            throw new IllegalStateException("main queue never emptied");
        }

        /** Runs the oldest queued task only; false when the queue was empty. */
        boolean runOne() {
            Runnable next;
            synchronized (this) {
                next = queue.poll();
            }
            if (next == null) {
                return false;
            }
            next.run();
            return true;
        }

        /** Moves the clock, fires every timer now due, then drains. */
        void advance(long millis) {
            drain();
            clock.advanceMillis(millis);
            List<Timer> due = new ArrayList<>();
            synchronized (this) {
                for (Timer timer : new ArrayList<>(timers)) {
                    if (!timer.cancelled && timer.due <= clock.millis()) {
                        due.add(timer);
                        timers.remove(timer);
                    }
                }
            }
            due.forEach(timer -> timer.task.run());
            drain();
        }

        synchronized int pendingTimers() {
            return (int) timers.stream().filter(timer -> !timer.cancelled).count();
        }
    }

    /** What a player was told. */
    record Told(UUID player, String key) {
    }

    static final class FakePlayers implements PlayerPort {
        final Set<UUID> online = new HashSet<>();
        final Map<UUID, Set<String>> permissions = new HashMap<>();
        final Map<UUID, Set<String>> owned = new HashMap<>();
        final List<Told> told = new ArrayList<>();
        final List<SoundEvent> sounds = new ArrayList<>();
        final List<String> staffAlerts = new ArrayList<>();
        final Map<String, List<TagResolver>> lastResolvers = new HashMap<>();

        @Override
        public boolean online(UUID player) {
            return online.contains(player);
        }

        @Override
        public boolean hasPermission(UUID player, String node) {
            return online(player) && permissions.getOrDefault(player, Set.of()).contains(node);
        }

        @Override
        public boolean owns(UUID player, String node, boolean global) {
            return online(player) && owned.getOrDefault(player, Set.of()).contains(node);
        }

        @Override
        public boolean bedrock(UUID player) {
            return false;
        }

        @Override
        public String fillPlaceholders(UUID player, String text) {
            return text;
        }

        /** Telling one of these keys throws (a broken message or a misbehaving plugin). */
        final Set<String> throwOn = new HashSet<>();

        @Override
        public void tell(UUID player, String key, TagResolver... resolvers) {
            if (throwOn.contains(key)) {
                throw new IllegalStateException("tell " + key + " failed");
            }
            told.add(new Told(player, key));
            lastResolvers.put(key, List.of(resolvers));
        }

        @Override
        public void sound(UUID player, SoundEvent event) {
            sounds.add(event);
        }

        @Override
        public void alertStaff(String permission, String key, TagResolver... resolvers) {
            staffAlerts.add(permission + " " + key);
        }

        List<String> keysFor(UUID player) {
            return told.stream().filter(t -> t.player().equals(player)).map(Told::key).toList();
        }
    }

    /**
     * Inventory: currency units per slot (only the one item currency the tests use), a count of free storage slots,
     * and the item grants given. Grants need {@code ceil(amount / 64)} slots; a payment that empties a storage slot
     * frees it.
     */
    static final class FakeInventory implements InventoryPort {
        final Map<UUID, TreeMap<Integer, Integer>> coins = new HashMap<>();
        final Map<UUID, Integer> freeSlots = new HashMap<>();
        final List<String> given = new ArrayList<>();
        final Set<String> unbuildable = new HashSet<>();
        FakePlayers players;

        record TakenCoins(Map<Integer, Integer> bySlot, long units) implements Taken {
        }

        FakeInventory(FakePlayers players) {
            this.players = players;
        }

        void setCoins(UUID player, int slot, int amount) {
            coins.computeIfAbsent(player, k -> new TreeMap<>()).put(slot, amount);
        }

        int coins(UUID player) {
            return coins.getOrDefault(player, new TreeMap<>()).values().stream().mapToInt(Integer::intValue).sum();
        }

        @Override
        public boolean currencyUsable(CurrencyDef currency) {
            return true;
        }

        @Override
        public List<StackView> currencyViews(UUID player, CurrencyDef currency) {
            if (!players.online(player)) {
                return List.of();
            }
            List<StackView> views = new ArrayList<>();
            coins.getOrDefault(player, new TreeMap<>()).forEach((slot, amount) ->
                    views.add(new StackView(slot, true, amount, slot <= 35 || slot == 40)));
            return views;
        }

        @Override
        public Optional<Taken> take(UUID player, CurrencyDef currency, List<ItemCurrency.Take> takes) {
            if (!players.online(player)) {
                return Optional.empty();
            }
            TreeMap<Integer, Integer> slots = coins.getOrDefault(player, new TreeMap<>());
            for (ItemCurrency.Take take : takes) {
                if (slots.getOrDefault(take.slot(), 0) < take.amount()) {
                    return Optional.empty();
                }
            }
            Map<Integer, Integer> removed = new LinkedHashMap<>();
            long units = 0;
            for (ItemCurrency.Take take : takes) {
                int left = slots.get(take.slot()) - take.amount();
                if (left == 0) {
                    slots.remove(take.slot());
                } else {
                    slots.put(take.slot(), left);
                }
                removed.merge(take.slot(), take.amount(), Integer::sum);
                units += take.amount();
            }
            return Optional.of(new TakenCoins(removed, units));
        }

        /** When set, {@link #giveBack} answers false and gives nothing. */
        boolean giveBackFails;

        @Override
        public boolean giveBack(UUID player, Taken taken) {
            if (!players.online(player) || giveBackFails) {
                return false;
            }
            ((TakenCoins) taken).bySlot().forEach((slot, amount) ->
                    coins.computeIfAbsent(player, k -> new TreeMap<>()).merge(slot, amount, Integer::sum));
            return true;
        }

        @Override
        public boolean giveCurrency(UUID player, CurrencyDef currency, long amount) {
            if (!players.online(player)) {
                return false;
            }
            coins.computeIfAbsent(player, k -> new TreeMap<>()).merge(0, (int) amount, Integer::sum);
            return true;
        }

        @Override
        public boolean itemAvailable(Grant.ItemGrant grant) {
            return !unbuildable.contains(grant.itemRef());
        }

        @Override
        public int missingSlots(UUID player, List<Grant.ItemGrant> items, int extraSlots, CurrencyDef currency,
                                List<ItemCurrency.Take> takesFirst) {
            if (!players.online(player)) {
                return Math.max(1, extraSlots);
            }
            int free = freeSlots.getOrDefault(player, 36);
            if (currency != null) {
                TreeMap<Integer, Integer> slots = coins.getOrDefault(player, new TreeMap<>());
                for (ItemCurrency.Take take : takesFirst) {
                    if (take.slot() <= 35 && slots.getOrDefault(take.slot(), 0) == take.amount()) {
                        free++;
                    }
                }
            }
            long needed = extraSlots;
            for (Grant.ItemGrant item : items) {
                needed += (item.amount() + 63) / 64;
            }
            return (int) Math.max(0, needed - free);
        }

        @Override
        public boolean give(UUID player, Grant.ItemGrant grant) {
            if (!players.online(player) || unbuildable.contains(grant.itemRef())) {
                return false;
            }
            given.add(grant.itemRef() + " x" + grant.amount());
            return true;
        }
    }

    static final class FakeConsole implements ConsoleCommands {
        final List<String> ran = new ArrayList<>();
        /** Commands containing one of these answer false. */
        final Set<String> failing = new HashSet<>();
        /** Commands containing one of these throw. */
        final Set<String> throwing = new HashSet<>();

        @Override
        public boolean dispatch(String command) {
            ran.add(command);
            if (throwing.stream().anyMatch(command::contains)) {
                throw new IllegalStateException("command plugin threw");
            }
            return failing.stream().noneMatch(command::contains);
        }
    }

    /** Rows in memory. {@link #holdInserts} keeps insert futures open until {@link #releaseInserts}. */
    static final class FakeRecords implements PurchaseRecords {
        final Map<Long, PurchaseRow> rows = new LinkedHashMap<>();
        final List<String> history = new ArrayList<>();
        private final AtomicLong ids = new AtomicLong();
        boolean failInserts;
        boolean holdInserts;
        private final List<Runnable> held = new ArrayList<>();

        @Override
        public synchronized CompletableFuture<Long> insert(PurchaseRow row) {
            if (failInserts) {
                return CompletableFuture.failedFuture(new IllegalStateException("database is closed"));
            }
            CompletableFuture<Long> future = new CompletableFuture<>();
            Runnable land = () -> {
                long id = ids.incrementAndGet();
                synchronized (this) {
                    rows.put(id, row.withId(id));
                    history.add("insert " + id + " " + row.status());
                }
                future.complete(id);
            };
            if (holdInserts) {
                held.add(land);
            } else {
                land.run();
            }
            return future;
        }

        void releaseInserts() {
            List<Runnable> now;
            synchronized (this) {
                now = new ArrayList<>(held);
                held.clear();
                holdInserts = false;
            }
            now.forEach(Runnable::run);
        }

        @Override
        public synchronized CompletableFuture<Void> updateStatus(long id, PurchaseStatus status, String detail) {
            PurchaseRow row = rows.get(id);
            if (row == null) {
                return CompletableFuture.failedFuture(new IllegalArgumentException("No purchase #" + id));
            }
            rows.put(id, with(row, status, detail));
            history.add("update " + id + " " + status);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public synchronized CompletableFuture<Boolean> updateStatusIf(long id, PurchaseStatus expected,
                                                                      PurchaseStatus next, String detail) {
            PurchaseRow row = rows.get(id);
            if (row == null || row.status() != expected) {
                return CompletableFuture.completedFuture(false);
            }
            rows.put(id, with(row, next, detail));
            history.add("updateIf " + id + " " + next);
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public synchronized CompletableFuture<Optional<PurchaseRow>> get(long id) {
            return CompletableFuture.completedFuture(Optional.ofNullable(rows.get(id)));
        }

        @Override
        public CompletableFuture<Integer> markStaleAsReview() {
            return CompletableFuture.completedFuture(0);
        }

        synchronized List<PurchaseStatus> statuses() {
            return rows.values().stream().map(PurchaseRow::status).toList();
        }

        synchronized PurchaseRow only() {
            if (rows.size() != 1) {
                throw new AssertionError("expected one row, got " + rows.values());
            }
            return rows.values().iterator().next();
        }

        private static PurchaseRow with(PurchaseRow row, PurchaseStatus status, String detail) {
            return new PurchaseRow(row.id(), row.playerUuid(), row.playerName(), row.shopId(), row.entryId(),
                    row.itemName(), row.currencyId(), row.price(), status, detail == null ? row.detail() : detail,
                    row.countsLimit(), row.createdAt(), row.updatedAt() + 1);
        }
    }

    /** CraftedEconomy: balances per player; {@link #holdCharges} keeps charge futures open for the test. */
    static class FakeMoney implements MoneyGateway {
        final Map<UUID, Long> balances = new HashMap<>();
        final List<String> calls = new ArrayList<>();
        boolean holdCharges;
        final List<CompletableFuture<TransferOutcome>> heldCharges = new ArrayList<>();
        private final List<Runnable> applyOnSuccess = new ArrayList<>();

        @Override
        public CompletableFuture<OptionalLong> balance(UUID player) {
            Long balance = balances.get(player);
            return CompletableFuture.completedFuture(balance == null ? OptionalLong.empty() : OptionalLong.of(balance));
        }

        @Override
        public CompletableFuture<TransferOutcome> charge(UUID player, String account, long amount, String reason) {
            calls.add("charge " + account + " " + amount + " " + reason);
            if (holdCharges) {
                CompletableFuture<TransferOutcome> future = new CompletableFuture<>();
                heldCharges.add(future);
                applyOnSuccess.add(() -> balances.merge(player, -amount, Long::sum));
                return future;
            }
            long balance = balances.getOrDefault(player, 0L);
            if (balance < amount) {
                return CompletableFuture.completedFuture(TransferOutcome.INSUFFICIENT_FUNDS);
            }
            balances.put(player, balance - amount);
            return CompletableFuture.completedFuture(TransferOutcome.SUCCESS);
        }

        /** Answers the i-th held charge; a SUCCESS also moves the money. */
        void answer(int index, TransferOutcome outcome) {
            if (outcome == TransferOutcome.SUCCESS) {
                applyOnSuccess.get(index).run();
            }
            heldCharges.get(index).complete(outcome);
        }

        /** What {@link #pay} answers; anything but SUCCESS moves nothing. */
        TransferOutcome payOutcome = TransferOutcome.SUCCESS;
        /** When set, {@link #pay} completes exceptionally (outcome unknown). */
        boolean payThrows;

        @Override
        public CompletableFuture<TransferOutcome> pay(UUID player, String account, long amount, String reason) {
            calls.add("pay " + account + " " + amount + " " + reason);
            if (payThrows) {
                return CompletableFuture.failedFuture(new IllegalStateException("CraftedEconomy returned no result"));
            }
            if (payOutcome != TransferOutcome.SUCCESS) {
                return CompletableFuture.completedFuture(payOutcome);
            }
            balances.merge(player, amount, Long::sum);
            return CompletableFuture.completedFuture(TransferOutcome.SUCCESS);
        }

        @Override
        public CompletableFuture<Boolean> ensureAccount(String account) {
            return CompletableFuture.completedFuture(true);
        }
    }

    static final class FakeVirtual implements VirtualBalances {
        final Map<String, Long> balances = new HashMap<>();
        final List<String> ledger = new ArrayList<>();

        private static String key(String currency, UUID player) {
            return currency + "/" + player;
        }

        void set(String currency, UUID player, long amount) {
            balances.put(key(currency, player), amount);
        }

        long get(String currency, UUID player) {
            return balances.getOrDefault(key(currency, player), 0L);
        }

        @Override
        public CompletableFuture<Long> balance(String currency, UUID player) {
            return CompletableFuture.completedFuture(get(currency, player));
        }

        @Override
        public CompletableFuture<Boolean> debit(String currency, UUID player, long amount, String reason,
                                                String actor) {
            long balance = get(currency, player);
            if (balance < amount) {
                return CompletableFuture.completedFuture(false);
            }
            balances.put(key(currency, player), balance - amount);
            ledger.add(currency + " -" + amount + " " + reason + " " + actor);
            return CompletableFuture.completedFuture(true);
        }

        @Override
        public CompletableFuture<Long> credit(String currency, UUID player, long amount, String reason,
                                              String actor) {
            balances.merge(key(currency, player), amount, Long::sum);
            ledger.add(currency + " +" + amount + " " + reason + " " + actor);
            return CompletableFuture.completedFuture(get(currency, player));
        }
    }

    /** LuckPerms: grants answer through {@link #answer}; ownership is the {@link FakePlayers} side. */
    static final class FakeLuckPerms implements LuckPermsGateway {
        final List<String> granted = new ArrayList<>();
        Function<String, CompletableFuture<Boolean>> answer = node -> CompletableFuture.completedFuture(true);

        @Override
        public boolean owns(Player player, String node, boolean global) {
            return false;
        }

        @Override
        public String serverName() {
            return "test";
        }

        @Override
        public CompletableFuture<Boolean> grant(UUID player, String node, boolean global, String serverContext) {
            granted.add(node + (global ? "" : " server=" + serverContext));
            return answer.apply(node);
        }
    }
}
