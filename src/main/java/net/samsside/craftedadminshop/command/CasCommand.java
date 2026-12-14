package net.samsside.craftedadminshop.command;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.currency.CurrencyFormat;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.purchase.RecoveryService;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.store.PurchaseRow;
import net.samsside.craftedadminshop.store.PurchaseStore;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * {@code /craftedadminshop} (alias {@code /cas}): open, reload, history, review, resolve, currency, limits (spec §3).
 * Staff only; no player command exists. {@link #onCommand} only wraps the sender; {@link #run} is the router and is what
 * the tests drive.
 *
 * <p>Order for every sub-command: its permission node, then arity, then the arguments. Everything works from the console.
 * Database work runs on the database thread and replies on the main thread.
 */
public final class CasCommand implements TabExecutor {

    /** Rows per page of {@code history}. */
    public static final int HISTORY_PAGE_SIZE = 10;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);

    private final CommandDeps d;
    private final CasTabCompleter completer;

    public CasCommand(CommandDeps deps) {
        this.d = deps;
        this.completer = new CasTabCompleter(new CasTabCompleter.Directory() {
            @Override
            public List<String> shopIds() {
                return d.catalog().shops().stream().map(Shop::id).toList();
            }

            @Override
            public List<String> categoryIds(String shop) {
                return d.catalog().shop(shop.toLowerCase(Locale.ROOT))
                        .map(s -> s.categories().stream().map(c -> c.id()).toList()).orElse(List.of());
            }

            @Override
            public List<String> entryIds(String shop) {
                return d.catalog().shop(shop.toLowerCase(Locale.ROOT))
                        .map(s -> s.entries().stream().map(Entry::id).toList()).orElse(List.of());
            }

            @Override
            public List<String> reviewIds() {
                return d.reviewIds().snapshot();
            }

            @Override
            public List<String> virtualCurrencyIds() {
                return d.settings().get().currencies().values().stream()
                        .filter(c -> c.type() == CurrencyType.VIRTUAL).map(CurrencyDef::id).toList();
            }
        });
    }

    // ---- Bukkit adapter ----

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String[] args) {
        run(new BukkitCaller(sender, d.messages(), d.bedrock()), label, args);
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> players = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!(sender instanceof Player viewer) || viewer.canSee(online)) {
                players.add(online.getName());
            }
        }
        return completer.complete(sender::hasPermission, players, args);
    }

    // ---- router ----

    /** Runs one command line for {@code caller}. Main thread. */
    public void run(Caller c, String label, String[] args) {
        if (args.length == 0) {
            if (!hasAny(c)) {
                c.send("no-permission");
                return;
            }
            c.send("usage", Placeholder.unparsed("usage", "/" + label + " <" + permittedSubs(c) + ">"));
            return;
        }
        Optional<Sub> found = Sub.find(args[0]);
        if (found.isEmpty()) {
            if (!hasAny(c)) {
                c.send("no-permission");
            } else {
                c.send("unknown-subcommand", Placeholder.unparsed("cmd", label));
            }
            return;
        }
        Sub sub = found.get();
        if (!c.has(sub.node())) {
            c.send("no-permission");
            return;
        }
        switch (sub) {
            case OPEN -> open(c, args);
            case RELOAD -> reload(c);
            case HISTORY -> history(c, args);
            case REVIEW -> review(c, args);
            case RESOLVE -> resolve(c, args);
            case CURRENCY -> currency(c, args);
            case LIMITS -> limits(c, args);
        }
    }

    private static boolean hasAny(Caller c) {
        for (Sub sub : Sub.values()) {
            if (c.has(sub.node())) {
                return true;
            }
        }
        return false;
    }

    private static String permittedSubs(Caller c) {
        List<String> ids = new ArrayList<>();
        for (Sub sub : Sub.values()) {
            if (c.has(sub.node())) {
                ids.add(sub.id());
            }
        }
        return String.join("|", ids);
    }

    private static void usage(Caller c, Sub sub) {
        c.send("usage", Placeholder.unparsed("usage", sub.usage()));
    }

    private static void invalidNumber(Caller c, String input) {
        c.send("invalid-number", Placeholder.unparsed("input", input));
    }

    private static void notOnline(Caller c, String name) {
        c.send("player-not-online", Placeholder.unparsed("player", name));
    }

    // ---- open ----

    private void open(Caller c, String[] a) {
        if (a.length < 3 || a.length > 4) {
            usage(c, Sub.OPEN);
            return;
        }
        Optional<Shop> shop = d.catalog().shop(a[1].toLowerCase(Locale.ROOT));
        if (shop.isEmpty()) {
            c.send("open.unknown-shop", Placeholder.unparsed("shop", a[1]));
            return;
        }
        Optional<Player> target = d.players().online(a[2]);
        if (target.isEmpty()) {
            notOnline(c, a[2]);
            return;
        }
        Shop s = shop.get();
        if (!s.enabled()) {
            c.send("open.shop-closed", Placeholder.unparsed("shop", s.id()));
            return;
        }
        // The console (an NPC) ignores the shop's open-permission; a player must hold it.
        if (!c.isConsole() && !s.openPermission().isEmpty() && !c.has(s.openPermission())) {
            c.send("open.no-access", Placeholder.unparsed("shop", s.id()));
            return;
        }
        Optional<String> category = Optional.empty();
        if (a.length == 4) {
            String id = a[3].toLowerCase(Locale.ROOT);
            if (s.category(id).isEmpty()) {
                usage(c, Sub.OPEN);
                return;
            }
            category = Optional.of(id);
        }
        d.opener().open(target.get(), s, category);
        c.send("open.opened", Placeholder.unparsed("shop", s.id()),
                Placeholder.unparsed("player", target.get().getName()));
    }

    // ---- reload ----

    private void reload(Caller c) {
        ReloadOutcome outcome;
        try {
            outcome = d.reload().get();
        } catch (RuntimeException e) {
            d.logger().log(Level.SEVERE, "Reload failed", e);
            outcome = new ReloadOutcome.Failed();
        }
        switch (outcome) {
            case ReloadOutcome.Failed failed -> c.send("reload-failed");
            case ReloadOutcome.Reloaded ok -> {
                for (ReloadOutcome.ShopFailure failure : ok.shopFailures()) {
                    c.send(failure.keptPrevious() ? "reload.shop-failed" : "reload.shop-failed-new",
                            Placeholder.unparsed("shop", failure.shop()),
                            Placeholder.unparsed("reason", failure.reason()));
                }
                c.send("reloaded");
            }
        }
    }

    // ---- history / review ----

    private record Listing(int total, int page, int pages, List<PurchaseRow> rows) {
    }

    private void history(Caller c, String[] a) {
        if (a.length < 2 || a.length > 3) {
            usage(c, Sub.HISTORY);
            return;
        }
        int page = 1;
        if (a.length == 3) {
            if (!(CasArgs.page(a[2]) instanceof CasArgs.Number.Valid valid)) {
                invalidNumber(c, a[2]);
                return;
            }
            page = (int) valid.value();
        }
        Optional<PlayerDirectory.Target> target = d.players().find(a[1]);
        if (target.isEmpty()) {
            notOnline(c, a[1]);
            return;
        }
        UUID id = target.get().id();
        String name = target.get().name();
        int wanted = page;
        d.store().count(id).thenCompose(total -> {
            int pages = CasArgs.pages(total, HISTORY_PAGE_SIZE);
            int shown = Math.min(wanted, pages);
            return d.store().history(id, shown, HISTORY_PAGE_SIZE)
                    .thenApply(rows -> new Listing(total, shown, pages, rows));
        }).whenComplete((listing, error) -> d.main().execute(() -> {
            if (error != null) {
                d.logger().log(Level.SEVERE, "Could not read the purchase history of " + id, error);
                c.send("command-failed");
                return;
            }
            TagResolver player = Placeholder.unparsed("player", name);
            if (listing.total() == 0) {
                c.send("history.empty", player);
                return;
            }
            c.send("history.header", player, Placeholder.unparsed("page", Integer.toString(listing.page())),
                    Placeholder.unparsed("pages", Integer.toString(listing.pages())));
            for (PurchaseRow row : listing.rows()) {
                c.send("history.line", Placeholder.unparsed("id", Long.toString(row.id())),
                        Placeholder.unparsed("date", date(row.createdAt())),
                        Placeholder.unparsed("shop", row.shopId()), Placeholder.unparsed("entry", row.entryId()),
                        Placeholder.component("price", price(c, row.currencyId(), row.price())),
                        Placeholder.component("status", c.render("status." + row.status().name())));
            }
            if (listing.page() < listing.pages()) {
                c.send("history.footer", player, Placeholder.unparsed("next", Integer.toString(listing.page() + 1)));
            }
        }));
    }

    private void review(Caller c, String[] a) {
        if (a.length > 2) {
            usage(c, Sub.REVIEW);
            return;
        }
        int page = 1;
        if (a.length == 2) {
            if (!(CasArgs.page(a[1]) instanceof CasArgs.Number.Valid valid)) {
                invalidNumber(c, a[1]);
                return;
            }
            page = (int) valid.value();
        }
        int wanted = page;
        d.store().reviewCount().thenCompose(total -> {
            int pages = CasArgs.pages(total, PurchaseStore.REVIEW_PAGE_SIZE);
            int shown = Math.min(wanted, pages);
            return d.store().inReview(shown).thenApply(rows -> new Listing(total, shown, pages, rows));
        }).whenComplete((listing, error) -> d.main().execute(() -> {
            if (error != null) {
                d.logger().log(Level.SEVERE, "Could not read the purchases in review", error);
                c.send("command-failed");
                return;
            }
            if (listing.total() == 0) {
                c.send("review.empty");
                return;
            }
            d.reviewIds().add(listing.rows().stream().map(PurchaseRow::id).toList());
            c.send("review.header", Placeholder.unparsed("page", Integer.toString(listing.page())),
                    Placeholder.unparsed("pages", Integer.toString(listing.pages())));
            for (PurchaseRow row : listing.rows()) {
                c.send("review.line", Placeholder.unparsed("id", Long.toString(row.id())),
                        Placeholder.unparsed("player", row.playerName()),
                        Placeholder.unparsed("entry", row.shopId() + "/" + row.entryId()),
                        Placeholder.component("price", price(c, row.currencyId(), row.price())),
                        Placeholder.unparsed("detail", row.detail() == null ? "" : row.detail()));
            }
            if (listing.page() < listing.pages()) {
                c.send("review.footer", Placeholder.unparsed("next", Integer.toString(listing.page() + 1)));
            }
        }));
    }

    // ---- resolve ----

    private void resolve(Caller c, String[] a) {
        if (a.length != 3) {
            usage(c, Sub.RESOLVE);
            return;
        }
        String action = a[2].toLowerCase(Locale.ROOT);
        if (!action.equals("refund") && !action.equals("complete")) {
            usage(c, Sub.RESOLVE);
            return;
        }
        if (!(CasArgs.purchaseId(a[1]) instanceof CasArgs.Number.Valid id)) {
            invalidNumber(c, a[1]);
            return;
        }
        d.resolver().resolve(id.value(), action.equals("refund"), c.name(), resolution -> resolved(c, resolution));
    }

    private void resolved(Caller c, RecoveryService.Resolution r) {
        TagResolver id = Placeholder.unparsed("id", Long.toString(r.id()));
        String player = r.row().map(PurchaseRow::playerName).orElse("");
        Component price = r.row().map(row -> price(c, row.currencyId(), row.price()))
                .orElseGet(() -> Component.text(r.price()));
        TagResolver who = Placeholder.unparsed("player", player);
        TagResolver cost = Placeholder.component("price", price);
        switch (r.outcome()) {
            case REFUNDED -> {
                d.reviewIds().remove(r.id());
                c.send("resolve.refunded", id, who, cost);
            }
            case COMPLETED -> {
                d.reviewIds().remove(r.id());
                c.send("resolve.completed", id, who, cost);
            }
            case NOT_IN_REVIEW -> {
                d.reviewIds().remove(r.id());
                c.send("resolve.not-in-review", id);
            }
            case REFUND_FAILED -> c.send("resolve.refund-failed", id);
            case GIVE_ITEMS_BY_HAND -> {
                d.reviewIds().remove(r.id());
                c.send("resolve.give-items-by-hand", id, who, cost);
            }
        }
    }

    // ---- currency ----

    private static final List<String> CURRENCY_ACTIONS = List.of("give", "take", "set", "balance");

    private void currency(Caller c, String[] a) {
        if (a.length < 2) {
            usage(c, Sub.CURRENCY);
            return;
        }
        String action = a[1].toLowerCase(Locale.ROOT);
        if (!CURRENCY_ACTIONS.contains(action)) {
            usage(c, Sub.CURRENCY);
            return;
        }
        boolean balanceOnly = action.equals("balance");
        if (a.length != (balanceOnly ? 4 : 5)) {
            usage(c, Sub.CURRENCY);
            return;
        }
        Optional<PlayerDirectory.Target> target = d.players().find(a[2]);
        if (target.isEmpty()) {
            notOnline(c, a[2]);
            return;
        }
        Optional<CurrencyDef> found = d.settings().get().currency(a[3].toLowerCase(Locale.ROOT));
        if (found.isEmpty()) {
            c.send("unknown-currency", Placeholder.unparsed("currency", a[3]));
            return;
        }
        CurrencyDef def = found.get();
        if (def.type() != CurrencyType.VIRTUAL) {
            c.send("currency.not-virtual", Placeholder.unparsed("currency", def.id()));
            return;
        }
        long amount = 0;
        if (!balanceOnly) {
            if (!(CasArgs.amount(a[4], action.equals("set")) instanceof CasArgs.Number.Valid valid)) {
                invalidNumber(c, a[4]);
                return;
            }
            amount = valid.value();
        }
        UUID id = target.get().id();
        String name = target.get().name();
        switch (action) {
            case "balance" -> finish(c, "read the " + def.id() + " balance of " + id, d.store().balance(def.id(), id),
                    balance -> c.send("currency.balance", Placeholder.unparsed("player", name),
                            Placeholder.unparsed("currency", def.name()),
                            Placeholder.component("balance", money(c, def, balance))));
            case "give" -> {
                long give = amount;
                finish(c, "give " + give + " " + def.id() + " to " + id,
                        d.store().credit(def.id(), id, give, "admin give", c.name()),
                        balance -> changed(c, def, id, name, give, balance));
            }
            case "take" -> {
                long take = amount;
                finish(c, "take " + take + " " + def.id() + " from " + id,
                        d.store().debit(def.id(), id, take, "admin take", c.name())
                                .thenCompose(paid -> d.store().balance(def.id(), id)
                                        .thenApply(balance -> new Taken(paid, balance))),
                        taken -> {
                            if (taken.paid()) {
                                changed(c, def, id, name, -take, taken.balance());
                            } else {
                                c.send("currency.not-enough", Placeholder.unparsed("player", name),
                                        Placeholder.unparsed("currency", def.name()),
                                        Placeholder.component("amount", money(c, def, take)),
                                        Placeholder.component("balance", money(c, def, taken.balance())));
                            }
                        });
            }
            default -> {
                long set = amount;
                finish(c, "set the " + def.id() + " balance of " + id + " to " + set, d.store().balance(def.id(), id)
                        .thenCompose(before -> d.store().set(def.id(), id, set, "admin set", c.name())
                                .thenApply(after -> new long[]{after - before, after})),
                        pair -> changed(c, def, id, name, pair[0], pair[1]));
            }
        }
    }

    /** The result of a take: whether the debit went through, and the balance afterwards. */
    private record Taken(boolean paid, long balance) {
    }

    private void changed(Caller c, CurrencyDef def, UUID id, String name, long delta, long balance) {
        Component amount = delta < 0 ? Component.text("-").append(money(c, def, -delta)) : money(c, def, delta);
        c.send("currency.changed", Placeholder.unparsed("player", name), Placeholder.unparsed("currency", def.name()),
                Placeholder.component("amount", amount), Placeholder.component("balance", money(c, def, balance)));
        d.afterBalanceChange().accept(id);
    }

    /** Waits for a database future, then runs {@code then} on the main thread; a failure is logged. */
    private <T> void finish(Caller c, String what, CompletableFuture<T> future, Consumer<T> then) {
        future.whenComplete((value, error) -> d.main().execute(() -> {
            if (error != null) {
                d.logger().log(Level.SEVERE, "Could not " + what, error);
                c.send("command-failed");
                return;
            }
            then.accept(value);
        }));
    }

    // ---- limits ----

    private void limits(Caller c, String[] a) {
        if (a.length != 5 || !a[1].equalsIgnoreCase("reset")) {
            usage(c, Sub.LIMITS);
            return;
        }
        String shopId = a[3].toLowerCase(Locale.ROOT);
        Optional<Shop> shop = d.catalog().shop(shopId);
        if (shop.isEmpty()) {
            c.send("unknown-shop", Placeholder.unparsed("shop", a[3]));
            return;
        }
        String entryId = a[4].toLowerCase(Locale.ROOT);
        if (shop.get().entry(entryId).isEmpty()) {
            c.send("unknown-entry", Placeholder.unparsed("shop", shopId), Placeholder.unparsed("entry", a[4]));
            return;
        }
        Optional<PlayerDirectory.Target> target = d.players().find(a[2]);
        if (target.isEmpty()) {
            notOnline(c, a[2]);
            return;
        }
        UUID id = target.get().id();
        String name = target.get().name();
        finish(c, "reset the limits of " + id + " on " + shopId + "/" + entryId,
                d.store().resetLimits(id, shopId, entryId), count -> {
                    c.send("limits.reset", Placeholder.unparsed("player", name), Placeholder.unparsed("shop", shopId),
                            Placeholder.unparsed("entry", entryId), Placeholder.unparsed("count", count.toString()));
                    reloadCounts(c, id);
                });
    }

    /**
     * After a reset the cached counts are stale: read them again. A reset also frees global stock (the global count
     * reads the same flag), so that is reloaded too. {@code now} is taken here on the main thread before the query, as
     * {@code LimitCache} asks. Main thread.
     */
    private void reloadCounts(Caller c, UUID player) {
        Instant now = d.clock().instant();
        List<EntryKey> playerKeys = new ArrayList<>();
        List<EntryKey> globalKeys = new ArrayList<>();
        for (Shop shop : d.catalog().shops()) {
            for (Entry entry : shop.entries()) {
                EntryKey key = new EntryKey(shop.id(), entry.id());
                if (entry.limits().player().any()) {
                    playerKeys.add(key);
                }
                if (entry.limits().global().any()) {
                    globalKeys.add(key);
                }
            }
        }
        boolean playerLoaded = d.limits().isReady(player);
        boolean globalLoaded = d.limits().isGlobalReady();
        var window = d.limits().window();
        var playerCounts = playerLoaded ? d.store().countsForPlayer(player, playerKeys, window, now) : null;
        var globalCounts = globalLoaded ? d.store().globalCounts(globalKeys, window, now) : null;
        CompletableFuture<Void> both = CompletableFuture.allOf(
                playerCounts == null ? CompletableFuture.completedFuture(null) : playerCounts,
                globalCounts == null ? CompletableFuture.completedFuture(null) : globalCounts);
        both.whenComplete((ignored, error) -> d.main().execute(() -> {
            if (error != null) {
                d.logger().log(Level.SEVERE, "Could not reload the limit counts of " + player
                        + " after a reset; they refresh the next time they join", error);
                c.send("command-failed");
                return;
            }
            if (playerCounts != null && d.limits().isReady(player)) {
                d.limits().load(player, playerCounts.join());
            }
            if (globalCounts != null && d.limits().isGlobalReady()) {
                d.limits().loadGlobal(globalCounts.join());
            }
            d.afterLimitsReset().accept(player);
        }));
    }

    // ---- rendering ----

    private String date(long epochMillis) {
        return DATE.withZone(d.settings().get().zone()).format(Instant.ofEpochMilli(epochMillis));
    }

    private Component money(Caller c, CurrencyDef def, long amount) {
        return TextUtil.render(d.prices().format(c.bedrock(), def, amount));
    }

    /** A price for a purchase row; a currency that is no longer configured shows its id. */
    private Component price(Caller c, String currencyId, long amount) {
        Optional<CurrencyDef> def = d.settings().get().currency(currencyId);
        if (def.isPresent()) {
            return money(c, def.get(), amount);
        }
        return Component.text(CurrencyFormat.group(amount) + " " + currencyId);
    }
}
