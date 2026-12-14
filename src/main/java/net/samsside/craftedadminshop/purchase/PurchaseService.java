package net.samsside.craftedadminshop.purchase;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.currency.CurrencyFormat;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.currency.ItemCurrency;
import net.samsside.craftedadminshop.currency.StackView;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.log.PurchaseLog;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.TransferOutcome;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.PeriodLimits;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStatus;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.entity.Player;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The purchase pipeline (spec §9): one locked check → charge → grant → record step per click.
 *
 * <p><b>Checks</b> (§9.2), in order, on the main thread; a refusal sends its message and {@code sounds.refused} and
 * takes nothing: in flight ({@code busy}) / click cooldown (ignored silently) → generation and price
 * ({@code changed}) → shop and entry enabled, {@code buy-permission}, currency and every grant's integration →
 * ownership + {@link PendingOwned} → limits + reservations → space → funds → confirm. Then the player is marked
 * {@link InFlight}, limit units are reserved, a one-time entry goes into {@link PendingOwned} and the shop, entry and
 * settings of this moment are the purchase's snapshot (a reload mid-purchase changes nothing).
 *
 * <p><b>Charge</b> (§9.4): an {@code item} currency is taken in the same tick and the grants run at once; when every
 * grant is synchronous the purchase finishes in that tick and its one row (COMPLETE, REFUNDED or REVIEW) is queued in
 * the same step as the limit commit. If an item purchase has an async grant (permission, currency) a CHARGED row is
 * queued straight after the take so a crash leaves a trace. {@code virtual} and {@code craftedeconomy}: a PENDING row
 * must be written first (database down → refused, nothing taken), then the debit / transfer; its answer comes back
 * on the main thread. After an async charge the player must still be online and the space check is repeated, else
 * the charge is refunded.
 *
 * <p><b>Failures</b> (§9.5, §9.6): the first grant failing definitely → refund, REFUNDED. Any later failure, an
 * unknown outcome (an exception from the economy or LuckPerms), a failed refund, or no answer within
 * {@code purchase-timeout-seconds} → REVIEW: no refund (it could duplicate), the player and online
 * {@code craftedadminshop.admin.review} holders are told, a SEVERE line is logged, limits count it.
 *
 * <p><b>Threads.</b> Every public method except {@link #ownedHint}, {@link #isInFlight}, {@link #inFlightCount},
 * {@link #close} and {@link #awaitOutstanding} is main-thread only. The in-memory state (cooldowns, reservations,
 * the per-purchase state) is touched only on the main thread; async answers hop back through {@link MainThread}.
 */
public final class PurchaseService {

    /** Ignores every limit (tests); default false, not a child of {@code craftedadminshop.admin}. */
    public static final String PERM_BYPASS_LIMITS = "craftedadminshop.bypass.limits";
    /** Holders get {@code purchase.staff-alert} when a purchase goes to REVIEW. */
    public static final String PERM_REVIEW = "craftedadminshop.admin.review";
    /** The actor on virtual ledger rows the pipeline writes. */
    public static final String ACTOR = "CraftedAdminShop";

    /** Longest window first, so the message names the limit that blocks the longest. */
    private static final Period[] LONGEST_FIRST = {Period.TOTAL, Period.MONTH, Period.WEEK, Period.DAY};

    /**
     * Everything the pipeline uses. Suppliers are read per purchase, so a reload's new settings, messages or hooks
     * apply to the next click while a purchase in flight keeps its snapshot.
     */
    public record Deps(Supplier<Settings> settings, Supplier<Messages> messages, ShopCatalog catalog,
                       LimitCache limits, PurchaseRecords records, VirtualBalances virtual,
                       Supplier<Optional<MoneyGateway>> money, Supplier<Optional<LuckPermsGateway>> luckPerms,
                       CurrencyService currencies, PurchaseLog log, CountsMirror mirror, MainThread main,
                       PlayerPort players, InventoryPort inventory, ConsoleCommands console, Clock clock,
                       Logger logger) {
        public Deps {
            Objects.requireNonNull(settings, "settings");
            Objects.requireNonNull(messages, "messages");
            Objects.requireNonNull(catalog, "catalog");
            Objects.requireNonNull(limits, "limits");
            Objects.requireNonNull(records, "records");
            Objects.requireNonNull(virtual, "virtual");
            Objects.requireNonNull(money, "money");
            Objects.requireNonNull(luckPerms, "luckPerms");
            Objects.requireNonNull(currencies, "currencies");
            Objects.requireNonNull(log, "log");
            Objects.requireNonNull(mirror, "mirror");
            Objects.requireNonNull(main, "main");
            Objects.requireNonNull(players, "players");
            Objects.requireNonNull(inventory, "inventory");
            Objects.requireNonNull(console, "console");
            Objects.requireNonNull(clock, "clock");
            Objects.requireNonNull(logger, "logger");
        }
    }

    private final Deps d;
    private final Waits waits;
    private final GrantRunner grants;
    private final InFlight inFlight = new InFlight();
    private final PendingOwned pendingOwned = new PendingOwned();
    /** Last entry click per player (main thread only). */
    private final Map<UUID, Long> lastClick = new HashMap<>();
    /** Last ownership answer per player and entry, for off-thread placeholder reads. */
    private final Map<UUID, Map<EntryKey, Boolean>> ownedHints = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public PurchaseService(Deps deps) {
        this.d = Objects.requireNonNull(deps, "deps");
        this.waits = new Waits(deps.main());
        this.grants = new GrantRunner(deps.main(), waits, deps.inventory(), deps.console(), deps.luckPerms(),
                deps.money(), deps.virtual(), deps.logger());
    }

    // ---------------------------------------------------------------- public API

    /**
     * A purchase click (spec §9.1). Main thread; the click event must already be cancelled. {@code done} is called
     * exactly once, on the main thread, after the player has been told; for an item currency with synchronous grants
     * that happens before this method returns.
     *
     * @param renderedPrice the price the menu showed
     * @param generation    the catalog generation the menu was drawn from
     * @param confirmed     true from the confirm screen's button
     */
    public void attempt(Player player, String shopId, String entryId, long renderedPrice, int generation,
                        boolean confirmed, Consumer<PurchaseResult> done) {
        attempt(new PurchaseRequest(player.getUniqueId(), player.getName(), shopId, entryId, renderedPrice,
                generation, confirmed), done);
    }

    /** As {@link #attempt(Player, String, String, long, int, boolean, Consumer)}, for a request built elsewhere. */
    public void attempt(PurchaseRequest request, Consumer<PurchaseResult> done) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(done, "done");
        UUID id = request.player();
        if (closed) {
            refuse(request, PurchaseResult.UNAVAILABLE, done, "purchase.unavailable");
            return;
        }
        // 1. One purchase at a time, then the click cooldown. Every click counts as "the last click".
        Settings settings = d.settings().get();
        long now = d.clock().millis();
        Long last = lastClick.put(id, now);
        if (inFlight.contains(id)) {
            refuse(request, PurchaseResult.BUSY, done, "purchase.busy");
            return;
        }
        if (last != null && now >= last && now - last < settings.clickCooldownMs()) {
            deliver(done, PurchaseResult.COOLDOWN);
            return;
        }
        try {
            checkAndBegin(request, settings, done);
        } catch (RuntimeException e) {
            // Nothing was reserved or taken if the checks threw (begin() guards its own steps).
            d.logger().log(Level.SEVERE, "Purchase check failed for " + request.playerName() + " ("
                    + request.shopId() + "/" + request.entryId() + ")", e);
            if (!inFlight.contains(id)) {
                refuse(request, PurchaseResult.UNAVAILABLE, done, "purchase.unavailable");
            }
        }
    }

    /**
     * Whether the player owns the one-time entry (spec §9.3: every permission node of it, exact key, no wildcard)
     * or bought it a moment ago and LuckPerms hasn't caught up. False for a repeatable entry. Main thread (LuckPerms'
     * cached data); the answer is also kept for {@link #ownedHint}.
     */
    public boolean ownedOrPending(Player player, Entry entry) {
        return ownedOrPending(player.getUniqueId(), entry);
    }

    /** As {@link #ownedOrPending(Player, Entry)}. */
    public boolean ownedOrPending(UUID player, Entry entry) {
        if (!entry.oneTime()) {
            return false;
        }
        EntryKey key = new EntryKey(entry.shopId(), entry.id());
        boolean answer;
        if (ownsEveryNode(player, entry)) {
            pendingOwned.remove(player, key);
            answer = true;
        } else {
            answer = pendingOwned.isPending(player, key, d.clock().millis());
        }
        ownedHints.computeIfAbsent(player, k -> new ConcurrentHashMap<>()).put(key, answer);
        return answer;
    }

    /**
     * The last {@link #ownedOrPending} answer for the entry, or a pending purchase of it. Any thread (placeholders);
     * false when never asked.
     */
    public boolean ownedHint(UUID player, EntryKey key) {
        Map<EntryKey, Boolean> hints = ownedHints.get(player);
        return (hints != null && Boolean.TRUE.equals(hints.get(key)))
                || pendingOwned.isPending(player, key, d.clock().millis());
    }

    /** True while the player has a purchase in flight. Any thread. */
    public boolean isInFlight(UUID player) {
        return inFlight.contains(player);
    }

    /** Purchases in flight. Any thread. */
    public int inFlightCount() {
        return inFlight.size();
    }

    /** Quit: drops the player's click cooldown and ownership hints. Pending ownership stays (§9.3). Main thread. */
    public void forget(UUID player) {
        lastClick.remove(player);
        ownedHints.remove(player);
    }

    /** Disable step 1: every new attempt is refused with {@code purchase.unavailable}. Any thread. */
    public void close() {
        closed = true;
    }

    /**
     * Disable step 2: blocks up to {@code timeout} (spec: 5 s) for the database / economy / LuckPerms answers still
     * outstanding. True when none is left. Their main-thread follow-ups won't run once the plugin is disabled; a row
     * left PENDING or CHARGED becomes REVIEW at the next enable ({@code markStaleAsReview}).
     */
    public boolean awaitOutstanding(Duration timeout) {
        return waits.awaitOutstanding(timeout.toMillis());
    }

    // ---------------------------------------------------------------- checks (§9.2)

    private void checkAndBegin(PurchaseRequest req, Settings settings, Consumer<PurchaseResult> done) {
        UUID id = req.player();
        // 2. The menu's generation and price must still be the truth.
        int generation = d.catalog().generation();
        Optional<Shop> shopFound = d.catalog().shop(req.shopId());
        Optional<Entry> entryFound = shopFound.flatMap(shop -> shop.entry(req.entryId()));
        if (generation != req.generation() || d.catalog().generation() != generation || entryFound.isEmpty()
                || entryFound.get().price() != req.renderedPrice()) {
            refuse(req, PurchaseResult.CHANGED, done, "purchase.changed");
            return;
        }
        Shop shop = shopFound.get();
        Entry entry = entryFound.get();
        EntryKey key = new EntryKey(shop.id(), entry.id());
        Component item = TextUtil.render(d.players().fillPlaceholders(id, entry.name()));
        TagResolver itemTag = Placeholder.component("item", item);

        // 3. Enabled, buy-permission, currency and every grant's integration.
        if (!shop.enabled() || !entry.enabled()) {
            refuse(req, PurchaseResult.UNAVAILABLE, done, "purchase.unavailable");
            return;
        }
        if (!entry.buyPermission().isEmpty() && !d.players().hasPermission(id, entry.buyPermission())) {
            refuse(req, PurchaseResult.LOCKED, done, "purchase.locked", itemTag);
            return;
        }
        Optional<CurrencyDef> currencyFound = settings.currency(entry.currencyId());
        if (currencyFound.isEmpty() || !currencyUsable(currencyFound.get())
                || !grantsAvailable(entry, settings)) {
            refuse(req, PurchaseResult.UNAVAILABLE, done, "purchase.unavailable");
            return;
        }
        CurrencyDef currency = currencyFound.get();

        // 4. One-time: not owned, not just bought.
        if (entry.oneTime() && ownedOrPending(id, entry)) {
            refuse(req, PurchaseResult.OWNED, done, "purchase.owned", itemTag);
            return;
        }

        // 5. Limits, counted with every reservation in flight.
        boolean playerLimited = entry.limits().player().any();
        boolean globalLimited = entry.limits().global().any();
        if ((playerLimited || globalLimited) && !d.players().hasPermission(id, PERM_BYPASS_LIMITS)) {
            if ((playerLimited && !d.limits().isReady(id)) || (globalLimited && !d.limits().isGlobalReady())) {
                refuse(req, PurchaseResult.LOADING, done, "purchase.loading");
                return;
            }
            if (playerLimited && refusedByPlayerLimit(req, entry, key, itemTag, done)) {
                return;
            }
            if (globalLimited && refusedByGlobalLimit(req, entry, key, itemTag, done)) {
                return;
            }
        }

        // 6 + 7. Space (after the item payment frees what it frees), then funds.
        List<ItemCurrency.Take> plan = List.of();
        long have = -1;
        boolean enough = true;
        if (currency.type() == CurrencyType.ITEM) {
            List<StackView> views = d.inventory().currencyViews(id, currency);
            have = ItemCurrency.count(views);
            Optional<List<ItemCurrency.Take>> found = ItemCurrency.plan(views, entry.price());
            enough = found.isPresent();
            plan = found.orElse(List.of());
        } else {
            OptionalLong cached = d.currencies().cached(id, currency.id());
            if (cached.isPresent()) {
                have = cached.getAsLong();
                enough = have >= entry.price();
            }
        }
        int missing = missingSlots(id, entry, currency.type() == CurrencyType.ITEM ? currency : null, plan);
        if (missing > 0) {
            refuse(req, PurchaseResult.INVENTORY_FULL, done, "purchase.inventory-full",
                    Placeholder.unparsed("slots", Integer.toString(missing)));
            return;
        }
        if (!enough) {
            refuse(req, PurchaseResult.NOT_ENOUGH, done, "purchase.not-enough", itemTag,
                    amountTag("price", id, currency, entry.price()), amountTag("balance", id, currency, have));
            return;
        }

        // 8. Confirm.
        if (!req.confirmed() && entry.needsConfirm(shop.confirmAt(), settings.confirmDefaultThreshold())) {
            deliver(done, PurchaseResult.CONFIRM_NEEDED);
            return;
        }

        begin(new Purchase(req, shop, entry, currency, settings, key, item, playerLimited, globalLimited, done),
                plan);
    }

    private boolean refusedByPlayerLimit(PurchaseRequest req, Entry entry, EntryKey key, TagResolver itemTag,
                                         Consumer<PurchaseResult> done) {
        PeriodLimits caps = entry.limits().player();
        for (Period period : LONGEST_FIRST) {
            long cap = cap(caps, period);
            if (cap > 0 && d.limits().count(req.player(), key, period) >= cap) {
                if (period == Period.TOTAL) {
                    refuse(req, PurchaseResult.LIMIT_PLAYER, done, "purchase.limit-player-total", itemTag,
                            Placeholder.unparsed("limit", Long.toString(cap)));
                } else {
                    refuse(req, PurchaseResult.LIMIT_PLAYER, done, "purchase.limit-player", itemTag,
                            periodTag(req.player(), period), resetTag(req.player(), period));
                }
                return true;
            }
        }
        return false;
    }

    private boolean refusedByGlobalLimit(PurchaseRequest req, Entry entry, EntryKey key, TagResolver itemTag,
                                         Consumer<PurchaseResult> done) {
        PeriodLimits caps = entry.limits().global();
        for (Period period : LONGEST_FIRST) {
            long cap = cap(caps, period);
            if (cap > 0 && d.limits().globalCount(key, period) >= cap) {
                refuse(req, PurchaseResult.SOLD_OUT, done, "purchase.sold-out", itemTag,
                        periodTag(req.player(), period));
                return true;
            }
        }
        return false;
    }

    /** The currency's integration is there now (CraftedEconomy hooked, the item recognisable). */
    private boolean currencyUsable(CurrencyDef currency) {
        return switch (currency.type()) {
            case CRAFTEDECONOMY -> d.money().get().isPresent() && !currency.account().isBlank();
            case ITEM -> d.inventory().currencyUsable(currency);
            case VIRTUAL -> true;
        };
    }

    /**
     * Every grant can run now: items build, LuckPerms is hooked (and a server context is set) for permission
     * grants and for any one-time entry (ownership can't be checked without it), and every currency grant names a
     * configured, enabled, depositable currency in the current settings.
     */
    private boolean grantsAvailable(Entry entry, Settings settings) {
        boolean luckPerms = d.luckPerms().get().isPresent();
        if (entry.oneTime() && !luckPerms) {
            return false;
        }
        for (Grant grant : entry.grants()) {
            boolean ok = switch (grant) {
                case Grant.ItemGrant item -> d.inventory().itemAvailable(item);
                case Grant.PermissionGrant permission ->
                        luckPerms && (permission.global() || !settings.serverContext().isBlank());
                case Grant.CrateOwnershipGrant crate -> true;
                case Grant.CommandGrant command -> true;
                case Grant.CurrencyGrant deposit -> settings.currency(deposit.currencyId())
                        .map(def -> def.type() == CurrencyType.VIRTUAL
                                || (def.type() == CurrencyType.CRAFTEDECONOMY && currencyUsable(def)))
                        .orElse(false);
            };
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private int missingSlots(UUID player, Entry entry, CurrencyDef itemCurrency, List<ItemCurrency.Take> plan) {
        List<Grant.ItemGrant> items = new ArrayList<>();
        int extra = 0;
        for (Grant grant : entry.grants()) {
            if (grant instanceof Grant.ItemGrant item) {
                items.add(item);
            } else if (grant instanceof Grant.CommandGrant command) {
                extra += Math.max(0, command.space());
            }
        }
        if (items.isEmpty() && extra == 0) {
            return 0;
        }
        return d.inventory().missingSlots(player, items, extra, itemCurrency, plan);
    }

    private boolean ownsEveryNode(UUID player, Entry entry) {
        Map<String, Boolean> nodes = new LinkedHashMap<>();
        for (Grant grant : entry.grants()) {
            if (grant instanceof Grant.PermissionGrant permission) {
                nodes.merge(permission.node(), permission.global(), Boolean::logicalOr);
            }
        }
        if (!entry.ownedPermission().isEmpty()) {
            nodes.putIfAbsent(entry.ownedPermission(), false);
        }
        if (nodes.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, Boolean> node : nodes.entrySet()) {
            if (!d.players().owns(player, node.getKey(), node.getValue())) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- charge (§9.4)

    private void begin(Purchase p, List<ItemCurrency.Take> plan) {
        if (!inFlight.tryAcquire(p.id)) {   // cannot happen (checked above, same tick), but never run two at once
            refuse(p.req, PurchaseResult.BUSY, p.done, "purchase.busy");
            return;
        }
        guarded(p, () -> {
            if (p.holdsPlayerLimit) {
                d.limits().reserve(p.id, p.key);
            }
            if (p.holdsGlobalLimit) {
                d.limits().reserveGlobal(p.key);
            }
            if (p.entry.oneTime()) {
                pendingOwned.add(p.id, p.key, d.clock().millis());
            }
            mirror(p);
            if (p.currency.type() == CurrencyType.ITEM) {
                chargeItems(p, plan);
            } else {
                writePending(p);
            }
        });
    }

    /** Item currency: take exactly the price now, then the grants in this same tick. */
    private void chargeItems(Purchase p, List<ItemCurrency.Take> plan) {
        Optional<InventoryPort.Taken> taken = d.inventory().take(p.id, p.currency, plan);
        if (taken.isEmpty()) {
            p.note("the items could not be taken");
            endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
            return;
        }
        p.taken = taken.get();
        p.charged = true;
        p.note("took " + CurrencyFormat.plain(p.currency, p.entry.price()));
        if (hasAsyncGrant(p.entry)) {
            // Not a one-tick purchase: leave a CHARGED row so a crash before the end shows up for review.
            p.row = insert(p, PurchaseStatus.CHARGED);
        }
        runGrants(p);
    }

    /** Async currency, step 1: the PENDING row must be written before anything is charged. */
    private void writePending(Purchase p) {
        p.note("waiting for the charge");
        p.row = insert(p, PurchaseStatus.PENDING);
        waits.onMain(p.row, p.timeoutMillis(),
                (rowId, error) -> guarded(p, () -> {
                    if (error != null) {
                        d.logger().log(Level.SEVERE, "Could not record purchase of " + describe(p)
                                + " before charging; nothing was charged", error);
                        p.row = null;
                        p.note("database refused the row; nothing was charged");
                        endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
                    } else {
                        charge(p);
                    }
                }),
                () -> guarded(p, () -> {
                    // The row may still land; the FAILED update below is chained behind it.
                    p.note("no answer from the database within " + p.settings.purchaseTimeoutSeconds()
                            + "s; nothing was charged");
                    endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
                }),
                (rowId, error) -> { });
    }

    /** Async currency, step 2: the debit or CraftedEconomy transfer. */
    private void charge(Purchase p) {
        String who;
        CompletableFuture<TransferOutcome> charge;
        if (p.currency.type() == CurrencyType.CRAFTEDECONOMY) {
            Optional<MoneyGateway> money = d.money().get();
            if (money.isEmpty()) {
                p.note("CraftedEconomy is not available");
                endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
                return;
            }
            who = "CraftedEconomy";
            charge = call(() -> money.get().charge(p.id, p.currency.account(), p.entry.price(), p.reason()));
        } else {
            who = "the database";
            charge = call(() -> d.virtual().debit(p.currency.id(), p.id, p.entry.price(), p.reason(), ACTOR))
                    .thenApply(paid -> Boolean.TRUE.equals(paid) ? TransferOutcome.SUCCESS
                            : TransferOutcome.INSUFFICIENT_FUNDS);
        }
        waits.onMain(charge, p.timeoutMillis(),
                (outcome, error) -> guarded(p, () -> {
                    if (error != null) {
                        p.charged = true;   // may have moved: never guessed
                        review(p, "charge outcome unknown (" + who + ": " + Waits.describe(error) + ")");
                    } else if (outcome == TransferOutcome.SUCCESS) {
                        charged(p);
                    } else if (outcome == TransferOutcome.INSUFFICIENT_FUNDS) {
                        p.note("charge refused: " + outcome);
                        notEnoughAfterCharge(p);
                    } else {
                        p.note("charge refused: " + outcome);
                        endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
                    }
                }),
                () -> guarded(p, () -> {
                    p.charged = true;
                    review(p, "no answer from " + who + " to the charge within "
                            + p.settings.purchaseTimeoutSeconds() + "s");
                }),
                (outcome, error) -> lateAnswer(p, "charge", outcome, error));
    }

    /** Async currency, step 3: charged. Still online and still room? Then the grants, else a refund. */
    private void charged(Purchase p) {
        p.charged = true;
        p.note("charged " + CurrencyFormat.plain(p.currency, p.entry.price()));
        update(p, PurchaseStatus.CHARGED);
        if (!d.players().online(p.id)) {
            refund(p, "the player left during the charge");
            return;
        }
        if (missingSlots(p.id, p.entry, null, List.of()) > 0) {
            refund(p, "the inventory filled up during the charge");
            return;
        }
        runGrants(p);
    }

    private void runGrants(Purchase p) {
        GrantRunner.Context context = new GrantRunner.Context(p.id, p.req.playerName(), p.shop.id(), p.entry.id(),
                p.settings);
        grants.run(context, p.entry.grants(), report -> guarded(p, () -> {
            p.note(report.describe());
            if (report.allRan()) {
                complete(p);
            } else if (report.nothingGiven()) {
                refund(p, "the first grant failed, nothing was given");
            } else {
                review(p, report.describe());
            }
        }));
    }

    // ---------------------------------------------------------------- endings (§9.4–9.6)

    /** Every grant ran: COMPLETE, counts committed in the same step the row is queued. */
    private void complete(Purchase p) {
        if (p.finished) {
            return;
        }
        commitLimits(p);
        writeFinal(p, PurchaseStatus.COMPLETE);
        d.players().tell(p.id, "purchase.success", p.itemTag(), amountTag("price", p.id, p.currency, p.entry.price()));
        tellBalance(p);
        sound(p.id, p.settings.sounds().purchase());
        finish(p, PurchaseResult.SUCCESS);
    }

    /** Refunds the charge; REFUNDED when that worked, REVIEW when it didn't (§9.5). */
    private void refund(Purchase p, String why) {
        if (p.finished) {
            return;
        }
        p.note(why);
        switch (p.currency.type()) {
            case ITEM -> {
                if (p.taken != null && d.inventory().giveBack(p.id, p.taken)) {
                    refunded(p);
                } else {
                    review(p, why + "; refund failed: the items could not be given back (offline?)");
                }
            }
            case CRAFTEDECONOMY -> {
                Optional<MoneyGateway> money = d.money().get();
                if (money.isEmpty()) {
                    review(p, why + "; refund failed: CraftedEconomy is not available");
                    return;
                }
                awaitRefund(p, why, "CraftedEconomy",
                        call(() -> money.get().pay(p.id, p.currency.account(), p.entry.price(), p.reason())));
            }
            case VIRTUAL -> awaitRefund(p, why, "the database",
                    call(() -> d.virtual().credit(p.currency.id(), p.id, p.entry.price(), p.reason(), ACTOR))
                            .thenApply(balance -> TransferOutcome.SUCCESS));
        }
    }

    private void awaitRefund(Purchase p, String why, String who, CompletableFuture<TransferOutcome> refund) {
        waits.onMain(refund, p.timeoutMillis(),
                (outcome, error) -> guarded(p, () -> {
                    if (error == null && outcome == TransferOutcome.SUCCESS) {
                        refunded(p);
                    } else if (error != null) {
                        review(p, why + "; refund outcome unknown (" + who + ": " + Waits.describe(error) + ")");
                    } else {
                        review(p, why + "; refund failed: " + who + " answered " + outcome);
                    }
                }),
                () -> guarded(p, () -> review(p, why + "; no answer from " + who + " to the refund within "
                        + p.settings.purchaseTimeoutSeconds() + "s")),
                (outcome, error) -> lateAnswer(p, "refund", outcome, error));
    }

    private void refunded(Purchase p) {
        if (p.finished) {
            return;
        }
        p.note("refunded " + CurrencyFormat.plain(p.currency, p.entry.price()));
        releaseHolds(p);
        writeFinal(p, PurchaseStatus.REFUNDED);
        d.logger().warning("Purchase refunded: " + describe(p) + " — " + p.detail());
        d.players().tell(p.id, "purchase.refunded", p.itemTag(),
                amountTag("price", p.id, p.currency, p.entry.price()));
        sound(p.id, p.settings.sounds().refused());
        finish(p, PurchaseResult.REFUNDED);
    }

    /** Needs staff: no refund, limits count it, player and staff told, SEVERE logged. */
    private void review(Purchase p, String why) {
        if (p.finished) {
            return;
        }
        p.note(why);
        commitLimits(p);
        writeFinal(p, PurchaseStatus.REVIEW);
        d.logger().severe("Purchase needs review: " + describe(p) + " — " + p.detail());
        d.players().tell(p.id, "purchase.review", p.itemTag());
        sound(p.id, p.settings.sounds().refused());
        String player = p.req.playerName();
        p.row.whenComplete((rowId, error) -> d.main().execute(() -> d.players().alertStaff(PERM_REVIEW,
                "purchase.staff-alert",
                Placeholder.unparsed("id", error == null && rowId != null ? Long.toString(rowId) : "?"),
                Placeholder.unparsed("player", player), Placeholder.unparsed("reason", why))));
        finish(p, PurchaseResult.REVIEW);
    }

    /** Nothing was charged (or the charge was refused): holds released, a row (if any) marked FAILED. */
    private void endNothingTaken(Purchase p, PurchaseResult result, String key, TagResolver... resolvers) {
        if (p.finished) {
            return;
        }
        releaseHolds(p);
        if (p.row != null) {
            writeFinal(p, PurchaseStatus.FAILED);
        }
        d.players().tell(p.id, key, resolvers);
        sound(p.id, p.settings.sounds().refused());
        finish(p, result);
    }

    /** The economy said "insufficient funds" after the cached hint said enough: tell the real balance. */
    private void notEnoughAfterCharge(Purchase p) {
        if (p.finished) {
            return;
        }
        releaseHolds(p);
        writeFinal(p, PurchaseStatus.FAILED);
        sound(p.id, p.settings.sounds().refused());
        settle(p);
        // The cached hint said "enough", so read the real balance first; the caller hears the result only after
        // the player has been told. A balance that doesn't come back in time is shown from the cache.
        UUID id = p.id;
        TagResolver item = p.itemTag();
        CurrencyDef currency = p.currency;
        long price = p.entry.price();
        Consumer<PurchaseResult> done = p.done;
        LongConsumer tellThenDeliver = balance -> {
            try {
                d.players().tell(id, "purchase.not-enough", item, amountTag("price", id, currency, price),
                        amountTag("balance", id, currency, balance));
            } finally {
                deliver(done, PurchaseResult.NOT_ENOUGH);
            }
        };
        waits.onMain(d.currencies().refresh(id, currency), p.timeoutMillis(),
                (balance, error) -> tellThenDeliver.accept(
                        balance == null || balance.isEmpty() ? 0 : balance.getAsLong()),
                () -> tellThenDeliver.accept(d.currencies().cached(id, currency.id()).orElse(0L)),
                (balance, error) -> { });
    }

    private void finish(Purchase p, PurchaseResult result) {
        settle(p);
        deliver(p.done, result);
    }

    /** Marks the purchase finished: in-flight released, placeholder counts and balance caches refreshed. */
    private void settle(Purchase p) {
        p.finished = true;
        inFlight.release(p.id);
        mirror(p);
        if (p.charged) {
            if (p.currency.type() == CurrencyType.ITEM) {
                d.currencies().balanceNow(p.id, p.currency);
            }
            d.currencies().refresh(p.id);
        }
    }

    // ---------------------------------------------------------------- rows and holds

    private CompletableFuture<Long> insert(Purchase p, PurchaseStatus status) {
        PurchaseRow row = PurchaseRow.create(p.id, p.req.playerName(), p.shop.id(), p.entry.id(), p.itemPlain,
                p.currency.id(), p.entry.price(), status, p.detail(), d.clock().millis());
        return call(() -> d.records().insert(row));
    }

    /** Queues a status change behind the row's insert (the database thread is FIFO). */
    private void update(Purchase p, PurchaseStatus status) {
        String detail = p.detail();
        p.row = p.row.thenCompose(rowId -> d.records().updateStatus(rowId, status, detail).thenApply(v -> rowId));
    }

    /** The purchase's final row (an insert for a one-tick item purchase), then the log line. */
    private void writeFinal(Purchase p, PurchaseStatus status) {
        if (p.row == null) {
            p.row = insert(p, status);
        } else {
            update(p, status);
        }
        String player = p.req.playerName();
        String describe = describe(p) + " status " + status + " detail '" + p.detail() + "'";
        String price = CurrencyFormat.plain(p.currency, p.entry.price());
        String shop = p.shop.id();
        String entry = p.entry.id();
        p.row.whenComplete((rowId, error) -> {
            if (error != null) {
                d.logger().log(Level.SEVERE, "Could not record purchase (re-enter it by hand): " + describe
                        + " at " + Instant.ofEpochMilli(p.startedAt), error);
            }
            d.log().record(error == null && rowId != null ? rowId : -1, status, player, shop, entry, price);
        });
    }

    /**
     * Turns the reservations into counts. Once per purchase: if an ending throws after this and the purchase falls
     * through to review, the counts are not committed a second time.
     */
    private void commitLimits(Purchase p) {
        if (!p.limitsSettled) {
            p.limitsSettled = true;
            if (p.holdsPlayerLimit) {
                d.limits().commit(p.id, p.key);
            }
            if (p.holdsGlobalLimit) {
                d.limits().commitGlobal(p.key);
            }
        }
        inFlight.release(p.id);
    }

    /** Drops the reservations and the pending ownership. Once per purchase, like {@link #commitLimits}. */
    private void releaseHolds(Purchase p) {
        if (!p.limitsSettled) {
            p.limitsSettled = true;
            if (p.holdsPlayerLimit) {
                d.limits().release(p.id, p.key);
            }
            if (p.holdsGlobalLimit) {
                d.limits().releaseGlobal(p.key);
            }
            if (p.entry.oneTime()) {
                pendingOwned.remove(p.id, p.key);
            }
        }
        inFlight.release(p.id);
    }

    private void mirror(Purchase p) {
        if (p.holdsPlayerLimit) {
            d.mirror().refreshPlayer(p.id, d.limits(), d.catalog().shops());
        }
        if (p.holdsGlobalLimit) {
            d.mirror().refreshGlobal(d.limits(), d.catalog().shops());
        }
    }

    // ---------------------------------------------------------------- helpers

    private void tellBalance(Purchase p) {
        if (p.currency.type() == CurrencyType.ITEM) {
            long left = d.currencies().balanceNow(p.id, p.currency);
            d.players().tell(p.id, "purchase.balance", amountTag("balance", p.id, p.currency, left));
            return;
        }
        UUID id = p.id;
        CurrencyDef currency = p.currency;
        d.currencies().refresh(id, currency).whenComplete((balance, error) -> {
            if (error == null && balance != null && balance.isPresent()) {
                d.main().execute(() -> d.players().tell(id, "purchase.balance",
                        amountTag("balance", id, currency, balance.getAsLong())));
            }
        });
    }

    private void lateAnswer(Purchase p, String what, Object outcome, Throwable error) {
        String late = "late answer to the " + what + ": " + (error != null ? Waits.describe(error) : outcome);
        d.logger().warning("Purchase " + describe(p) + " already went to review; " + late);
        p.note(late);
        String detail = p.detail();
        if (p.row != null) {
            p.row.thenCompose(rowId -> d.records().updateStatusIf(rowId, PurchaseStatus.REVIEW,
                            PurchaseStatus.REVIEW, detail))
                    .exceptionally(e -> {
                        d.logger().log(Level.WARNING, "Could not note the late answer on " + describe(p), e);
                        return false;
                    });
        }
    }

    /** Runs a step; a bug or a throwing port ends the purchase safely instead of leaving it in flight. */
    private void guarded(Purchase p, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException e) {
            d.logger().log(Level.SEVERE, "Purchase step failed: " + describe(p), e);
            if (p.finished) {
                return;
            }
            try {
                if (p.charged) {
                    review(p, "internal error: " + Waits.describe(e));
                } else {
                    p.note("internal error: " + Waits.describe(e));
                    endNothingTaken(p, PurchaseResult.UNAVAILABLE, "purchase.unavailable");
                }
            } catch (RuntimeException again) {
                d.logger().log(Level.SEVERE, "Could not end purchase " + describe(p) + " cleanly", again);
                inFlight.release(p.id);
            }
        }
    }

    private void refuse(PurchaseRequest req, PurchaseResult result, Consumer<PurchaseResult> done, String key,
                        TagResolver... resolvers) {
        d.players().tell(req.player(), key, resolvers);
        sound(req.player(), d.settings().get().sounds().refused());
        deliver(done, result);
    }

    private void deliver(Consumer<PurchaseResult> done, PurchaseResult result) {
        try {
            done.accept(result);
        } catch (RuntimeException e) {
            d.logger().log(Level.SEVERE, "Purchase callback failed after " + result, e);
        }
    }

    private void sound(UUID player, Optional<Key> sound) {
        sound.ifPresent(key -> d.players().sound(player, key));
    }

    private TagResolver amountTag(String name, UUID viewer, CurrencyDef currency, long amount) {
        return Placeholder.component(name,
                TextUtil.render(d.currencies().format(d.players().bedrock(viewer), currency, Math.max(0, amount))));
    }

    private TagResolver periodTag(UUID viewer, Period period) {
        String key = "period." + period.name().toLowerCase(Locale.ROOT);
        return Placeholder.component("period", d.messages().get().render(key, d.players().bedrock(viewer)));
    }

    private TagResolver resetTag(UUID viewer, Period period) {
        Instant now = d.clock().instant();
        Duration left = Duration.between(now, d.limits().window().nextReset(period, now));
        return Placeholder.component("reset", d.messages().get().render("reset.format", d.players().bedrock(viewer),
                Placeholder.unparsed("time", shortDuration(left))));
    }

    /** {@code 3d 4h}, {@code 2h 15m}, {@code 15m}; rounded up to the minute, at least {@code 1m}. */
    static String shortDuration(Duration duration) {
        long minutes = Math.max(1, (duration.toSeconds() + 59) / 60);
        long days = minutes / (24 * 60);
        long hours = (minutes % (24 * 60)) / 60;
        long mins = minutes % 60;
        if (days > 0) {
            return days + "d " + hours + "h";
        }
        if (hours > 0) {
            return hours + "h " + mins + "m";
        }
        return mins + "m";
    }

    static long cap(PeriodLimits limits, Period period) {
        return switch (period) {
            case DAY -> limits.day();
            case WEEK -> limits.week();
            case MONTH -> limits.month();
            case TOTAL -> limits.total();
        };
    }

    private static boolean hasAsyncGrant(Entry entry) {
        return entry.grants().stream().anyMatch(grant -> grant instanceof Grant.PermissionGrant
                || grant instanceof Grant.CurrencyGrant);
    }

    private static <T> CompletableFuture<T> call(Supplier<CompletableFuture<T>> work) {
        try {
            CompletableFuture<T> future = work.get();
            return future != null ? future
                    : CompletableFuture.failedFuture(new IllegalStateException("no future returned"));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private static String describe(Purchase p) {
        return p.req.playerName() + " (" + p.id + ") buying " + p.shop.id() + "/" + p.entry.id() + " for "
                + CurrencyFormat.plain(p.currency, p.entry.price());
    }

    /** One purchase from the moment its checks passed. Main thread only. */
    private final class Purchase {
        final PurchaseRequest req;
        final UUID id;
        final Shop shop;
        final Entry entry;
        final CurrencyDef currency;
        final Settings settings;
        final EntryKey key;
        final Component item;
        final String itemPlain;
        final boolean holdsPlayerLimit;
        final boolean holdsGlobalLimit;
        final Consumer<PurchaseResult> done;
        final long startedAt;
        final List<String> notes = new ArrayList<>();
        CompletableFuture<Long> row;
        InventoryPort.Taken taken;
        boolean charged;
        boolean finished;
        /** The reservations were committed or released (exactly once). */
        boolean limitsSettled;

        Purchase(PurchaseRequest req, Shop shop, Entry entry, CurrencyDef currency, Settings settings, EntryKey key,
                 Component item, boolean holdsPlayerLimit, boolean holdsGlobalLimit, Consumer<PurchaseResult> done) {
            this.req = req;
            this.id = req.player();
            this.shop = shop;
            this.entry = entry;
            this.currency = currency;
            this.settings = settings;
            this.key = key;
            this.item = item;
            this.itemPlain = PlainTextComponentSerializer.plainText().serialize(item);
            this.holdsPlayerLimit = holdsPlayerLimit;
            this.holdsGlobalLimit = holdsGlobalLimit;
            this.done = done;
            this.startedAt = d.clock().millis();
        }

        TagResolver itemTag() {
            return Placeholder.component("item", item);
        }

        long timeoutMillis() {
            return settings.purchaseTimeoutSeconds() * 1000L;
        }

        String reason() {
            return "shop:" + shop.id() + "/" + entry.id();
        }

        void note(String line) {
            notes.add(line);
        }

        String detail() {
            return String.join("; ", notes);
        }
    }
}
