package net.samsside.craftedadminshop.menu;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.MenuConfig.HintSpec;
import net.samsside.craftedadminshop.config.MenuConfig.MenuSpec;
import net.samsside.craftedadminshop.config.MenuConfig.StateSpec;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.PlaceholderText;
import net.samsside.craftedadminshop.limit.EntryKey;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.Period;
import net.samsside.craftedadminshop.purchase.PurchaseService;
import net.samsside.craftedadminshop.shop.Entry;
import net.samsside.craftedadminshop.shop.Grant;
import net.samsside.craftedadminshop.shop.PeriodLimits;
import net.samsside.craftedadminshop.shop.Shop;
import net.samsside.craftedadminshop.util.TextUtil;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * An entry as one viewer sees it right now (spec §7.1): which state block applies, and the icon with the entry's own
 * name and lore followed by that block. Per viewer: PlaceholderAPI for the entry text, "Tap" hints for Bedrock, the
 * currency glyph or (Bedrock with {@code bedrock.unicode-fallback}) the Unicode symbol. What is shown is only a
 * picture: the click re-checks everything in {@link PurchaseService}. Main thread.
 */
final class EntryRenderer {

    /** The state blocks of menus.yml {@code shop.states}. */
    enum State {
        AVAILABLE("available"), OWNED("owned"), CANT_AFFORD("cant-afford"), LIMIT("limit"), SOLD_OUT("sold-out"),
        LOCKED("locked"), UNAVAILABLE("unavailable");

        final String key;

        State(String key) {
            this.key = key;
        }
    }

    /** One player-limit line: {@code <left> of <limit> left <period>}. */
    record LimitLine(Period period, long cap, long left) {
    }

    /**
     * Everything the state block needs.
     *
     * @param blocking the period whose limit (player for LIMIT, global for SOLD_OUT) blocks, else null
     * @param stock    the tightest global stock left, empty without a global limit (or before global counts load)
     */
    record Facts(State state, Optional<CurrencyDef> currency, OptionalLong balance, List<LimitLine> limitLines,
                 OptionalLong stock, Period stockPeriod, Period blocking) {
    }

    /** Display order of limit lines. */
    private static final Period[] SHORTEST_FIRST = {Period.DAY, Period.WEEK, Period.MONTH, Period.TOTAL};
    /** The service's order: the longest blocking window is the one named. */
    private static final Period[] LONGEST_FIRST = {Period.TOTAL, Period.MONTH, Period.WEEK, Period.DAY};

    private static final String LIMIT_LINES = "<limit-lines>";
    private static final String STOCK_LINE = "<stock-line>";
    private static final String HINT = "<hint>";
    private static final String RESET = "<reset>";

    private final ShopMenus menus;

    EntryRenderer(ShopMenus menus) {
        this.menus = menus;
    }

    /** Shown at all: enabled, and not hidden by {@code hide-when-locked} for a viewer without the buy-permission. */
    boolean visible(Player viewer, Entry entry) {
        return entry.enabled() && !(entry.hideWhenLocked() && locked(viewer, entry));
    }

    static boolean locked(Player viewer, Entry entry) {
        return !entry.buyPermission().isEmpty() && !viewer.hasPermission(entry.buyPermission());
    }

    Facts facts(Player viewer, Shop shop, Entry entry, Settings settings) {
        ShopMenus.Deps d = menus.deps();
        UUID id = viewer.getUniqueId();
        LimitCache limits = d.limits();
        EntryKey key = new EntryKey(shop.id(), entry.id());
        Optional<CurrencyDef> currency = settings.currency(entry.currencyId());

        List<LimitLine> lines = new ArrayList<>();
        PeriodLimits mine = entry.limits().player();
        boolean ready = limits.isReady(id);
        for (Period period : SHORTEST_FIRST) {
            long cap = cap(mine, period);
            if (cap > 0) {
                long used = ready ? limits.count(id, key, period) : 0;
                lines.add(new LimitLine(period, cap, Math.max(0, cap - used)));
            }
        }
        Period playerBlock = null;
        if (ready) {
            for (Period period : LONGEST_FIRST) {
                long cap = cap(mine, period);
                if (cap > 0 && limits.count(id, key, period) >= cap) {
                    playerBlock = period;
                    break;
                }
            }
        }

        OptionalLong stock = OptionalLong.empty();
        Period stockPeriod = null;
        Period soldOut = null;
        PeriodLimits global = entry.limits().global();
        if (global.any() && limits.isGlobalReady()) {
            for (Period period : LONGEST_FIRST) {
                long cap = cap(global, period);
                if (cap <= 0) {
                    continue;
                }
                long left = Math.max(0, cap - limits.globalCount(key, period));
                if (stock.isEmpty() || left < stock.getAsLong()) {
                    stock = OptionalLong.of(left);
                    stockPeriod = period;
                }
                if (left == 0 && soldOut == null) {
                    soldOut = period;
                }
            }
        }

        OptionalLong balance = OptionalLong.empty();
        if (currency.isPresent()) {
            balance = currency.get().type() == CurrencyType.ITEM
                    ? OptionalLong.of(d.currencies().balanceNow(id, currency.get()))
                    : d.currencies().cached(id, currency.get().id());
        }

        boolean bypass = viewer.hasPermission(PurchaseService.PERM_BYPASS_LIMITS);
        State state;
        Period blocking = null;
        if (!available(shop, entry, settings, currency)) {
            state = State.UNAVAILABLE;
        } else if (locked(viewer, entry)) {
            state = State.LOCKED;
        } else if (entry.oneTime() && d.purchases().ownedOrPending(viewer, entry)) {
            state = State.OWNED;
        } else if (!bypass && playerBlock != null) {
            state = State.LIMIT;
            blocking = playerBlock;
        } else if (!bypass && soldOut != null) {
            state = State.SOLD_OUT;
            blocking = soldOut;
        } else if (balance.isPresent() && balance.getAsLong() < entry.price()) {
            state = State.CANT_AFFORD;
        } else {
            state = State.AVAILABLE;
        }
        return new Facts(state, currency, balance, lines, stock, stockPeriod, blocking);
    }

    /**
     * Ruling 4: the entry's currency must exist in the current settings, and every integration it needs must be
     * hooked (the same checks as the purchase step 3, so the menu says "Not available right now" before a click).
     */
    private boolean available(Shop shop, Entry entry, Settings settings, Optional<CurrencyDef> currency) {
        ShopMenus.Deps d = menus.deps();
        if (!shop.enabled() || !entry.enabled() || currency.isEmpty() || !currencyUsable(currency.get())) {
            return false;
        }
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

    private boolean currencyUsable(CurrencyDef currency) {
        ShopMenus.Deps d = menus.deps();
        return switch (currency.type()) {
            case CRAFTEDECONOMY -> d.money().get().isPresent() && !currency.account().isBlank();
            case ITEM -> d.inventory().currencyUsable(currency);
            case VIRTUAL -> true;
        };
    }

    /** The entry's icon with its name, its lore and the state block. */
    ItemStack icon(Player viewer, boolean bedrock, Shop shop, Entry entry, Facts facts, MenuSpec spec,
                   Messages messages) {
        StateSpec state = spec.states().get(facts.state().key);
        String where = "Shop " + shop.id() + " entry " + entry.id();
        ItemStack stack = state != null && state.iconOverride().isPresent()
                ? menus.icons().fromSpec(state.iconOverride().get(), "menus.yml shop.states." + facts.state().key)
                : menus.icons().fromRef(entry.iconRef(), entry.iconData(), entry.iconAmount(),
                IconFactory.ENTRY_FALLBACK, where);
        List<Component> lore = new ArrayList<>(entryLore(viewer, entry));
        if (state != null) {
            lore.addAll(stateLore(viewer, bedrock, entry, facts, state, spec, messages));
        }
        return IconFactory.dress(stack, name(viewer, entry), lore);
    }

    /** The entry's icon with only its own name and lore (confirm screen, preview fallback). */
    ItemStack plainIcon(Player viewer, Shop shop, Entry entry) {
        ItemStack stack = menus.icons().fromRef(entry.iconRef(), entry.iconData(), entry.iconAmount(),
                IconFactory.ENTRY_FALLBACK, "Shop " + shop.id() + " entry " + entry.id());
        return IconFactory.dress(stack, name(viewer, entry), entryLore(viewer, entry));
    }

    /** The entry's name for the viewer, or null to keep an {@code icon-data} item's own name. */
    static Component name(Player viewer, Entry entry) {
        if (entry.name() == null || entry.name().isBlank()) {
            return null;
        }
        return TextUtil.render(PlaceholderText.apply(viewer, entry.name()));
    }

    static List<Component> entryLore(Player viewer, Entry entry) {
        List<Component> out = new ArrayList<>(entry.lore().size());
        for (String line : entry.lore()) {
            out.add(TextUtil.render(PlaceholderText.apply(viewer, line)));
        }
        return out;
    }

    private List<Component> stateLore(Player viewer, boolean bedrock, Entry entry, Facts facts, StateSpec state,
                                      MenuSpec spec, Messages messages) {
        String hint = "";
        if (!state.hint().isEmpty()) {
            HintSpec hints = spec.hints().get(state.hint());
            hint = hints == null ? "" : hints.forViewer(bedrock);
        }
        Component empty = Component.empty();
        Component price = facts.currency().map(c -> amount(viewer, c, entry.price())).orElse(empty);
        long missing = facts.balance().isPresent() ? Math.max(0, entry.price() - facts.balance().getAsLong()) : 0;
        Component shortfall = facts.currency().map(c -> amount(viewer, c, missing)).orElse(empty);
        Component balance = facts.currency().filter(c -> facts.balance().isPresent())
                .map(c -> amount(viewer, c, facts.balance().getAsLong())).orElse(empty);
        Component period = facts.blocking() == null ? empty : period(messages, bedrock, facts.blocking());
        boolean totalLimit = facts.state() == State.LIMIT && facts.blocking() == Period.TOTAL;
        Component reset = facts.blocking() == null || totalLimit ? empty : reset(messages, bedrock, facts.blocking());
        // <period> differs per line (the blocking period, a limit line's, the stock's), so it is never in "base"
        TagResolver base = TagResolver.resolver(Placeholder.component("price", price),
                Placeholder.component("shortfall", shortfall), Placeholder.component("balance", balance),
                Placeholder.component("reset", reset));
        TagResolver common = TagResolver.resolver(base, Placeholder.component("period", period));
        String limitText = spec.lines().getOrDefault("limit", "");

        List<Component> out = new ArrayList<>();
        List<Boolean> blank = new ArrayList<>();
        for (String template : state.lore()) {
            boolean limitToken = template.contains(LIMIT_LINES);
            if (limitToken || (totalLimit && template.contains(RESET))) {
                // a reached total limit never resets: its "resets <reset>" line shows the limit lines instead
                for (LimitLine limit : facts.limitLines()) {
                    String line = limitToken ? template.replace(LIMIT_LINES, limitText) : limitText;
                    add(out, blank, line, TagResolver.resolver(base,
                            Placeholder.unparsed("left", Long.toString(limit.left())),
                            Placeholder.unparsed("limit", Long.toString(limit.cap())),
                            Placeholder.component("period", period(messages, bedrock, limit.period()))));
                }
                continue;
            }
            if (template.contains(STOCK_LINE)) {
                if (facts.stock().isPresent()) {
                    add(out, blank, template.replace(STOCK_LINE, spec.lines().getOrDefault("stock", "")),
                            TagResolver.resolver(base,
                                    Placeholder.unparsed("left", Long.toString(facts.stock().getAsLong())),
                                    Placeholder.component("period", facts.stockPeriod() == null ? empty
                                            : period(messages, bedrock, facts.stockPeriod()))));
                }
                continue;
            }
            if (template.contains(HINT)) {
                if (!hint.isEmpty()) {
                    add(out, blank, template.replace(HINT, hint), common);
                }
                continue;
            }
            add(out, blank, template, common);
        }
        // a dropped hint or limit line can leave blank lines at the end
        while (!blank.isEmpty() && blank.get(blank.size() - 1)) {
            blank.remove(blank.size() - 1);
            out.remove(out.size() - 1);
        }
        return out;
    }

    private static void add(List<Component> out, List<Boolean> blank, String template, TagResolver resolver) {
        out.add(TextUtil.render(template, resolver));
        blank.add(template.isBlank());
    }

    private Component amount(Player viewer, CurrencyDef currency, long amount) {
        return TextUtil.render(menus.deps().currencies().format(viewer, currency, Math.max(0, amount)));
    }

    private static Component period(Messages messages, boolean bedrock, Period period) {
        return messages.render("period." + period.name().toLowerCase(Locale.ROOT), bedrock);
    }

    private Component reset(Messages messages, boolean bedrock, Period period) {
        Instant now = menus.deps().clock().instant();
        Duration left = Duration.between(now, menus.deps().limits().window().nextReset(period, now));
        return messages.render("reset.format", bedrock, Placeholder.unparsed("time", shortDuration(left)));
    }

    /** {@code 3d 4h}, {@code 2h 15m}, {@code 15m}; rounded up to the minute, at least {@code 1m} (as the chat lines). */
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
}
