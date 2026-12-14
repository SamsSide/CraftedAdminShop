package net.samsside.craftedadminshop.currency;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.purchase.InventoryPort;
import net.samsside.craftedadminshop.purchase.VirtualBalances;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Balances and amounts for display (menus, messages, placeholders). Item currencies are counted from the inventory
 * now (main thread); {@code craftedeconomy} and {@code virtual} balances come from a cache refreshed asynchronously
 * after every purchase, on join and on demand. The cache is a hint for display and the funds pre-check only: the
 * charge itself (a CraftedEconomy transfer or a conditional debit) is the real check.
 *
 * <p>Threads: {@link #cached} and {@link #format} are safe from any thread (PlaceholderAPI reads them off-thread);
 * {@link #balanceNow} touches the inventory and is main-thread only; {@link #refresh} may be called from any thread
 * and completes on the economy or database thread.
 */
public final class CurrencyService {

    private record Key(UUID player, String currency) {
    }

    /** A cached value and the order it was asked for in: a slow, older answer never replaces a newer one. */
    private record Stamped(long value, long seq) {
    }

    private final Supplier<Settings> settings;
    private final InventoryPort inventory;
    private final Supplier<Optional<MoneyGateway>> money;
    private final VirtualBalances virtual;
    private final Function<String, Optional<String>> glyphs;
    private final BedrockCheck bedrock;
    private final Logger logger;
    private final Map<Key, Stamped> cache = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();
    /**
     * Per player, the stamp of their last {@link #forget}: an answer asked for before it (a refresh still in flight
     * at quit) is dropped instead of re-adding the player. Removed again by the first newer value (they rejoined).
     */
    private final Map<UUID, Long> forgotten = new ConcurrentHashMap<>();

    /**
     * @param glyphs  a font image id → its character(s) ({@code ItemsAdderSupport::glyph}); empty = use the symbol
     * @param bedrock Floodgate check for {@link #format(Player, CurrencyDef, long)}
     */
    public CurrencyService(Supplier<Settings> settings, InventoryPort inventory, Supplier<Optional<MoneyGateway>> money,
                           VirtualBalances virtual, Function<String, Optional<String>> glyphs, BedrockCheck bedrock,
                           Logger logger) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.inventory = Objects.requireNonNull(inventory, "inventory");
        this.money = Objects.requireNonNull(money, "money");
        this.virtual = Objects.requireNonNull(virtual, "virtual");
        this.glyphs = Objects.requireNonNull(glyphs, "glyphs");
        this.bedrock = Objects.requireNonNull(bedrock, "bedrock");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /** The balance to show: item currencies counted now (main thread), others from the cache (0 if unknown). */
    public long balance(Player player, CurrencyDef currency) {
        return balanceNow(player.getUniqueId(), currency);
    }

    /** As {@link #balance(Player, CurrencyDef)}. */
    public long balanceNow(Player player, CurrencyDef currency) {
        return balanceNow(player.getUniqueId(), currency);
    }

    /**
     * Item currency: the units in storage + off-hand right now (main thread), also stored in the cache for off-thread
     * readers. Other types: the cached balance, 0 when not loaded.
     */
    public long balanceNow(UUID player, CurrencyDef currency) {
        if (currency.type() == CurrencyType.ITEM) {
            long count = ItemCurrency.count(inventory.currencyViews(player, currency));
            store(new Key(player, currency.id()), count, seq.incrementAndGet());
            return count;
        }
        return cached(player, currency.id()).orElse(0L);
    }

    /** The last known balance; empty when never loaded. Any thread. */
    public OptionalLong cached(UUID player, String currencyId) {
        Stamped stamped = cache.get(new Key(player, currencyId));
        return stamped == null ? OptionalLong.empty() : OptionalLong.of(stamped.value());
    }

    /** Reloads every {@code craftedeconomy} and {@code virtual} balance of the player (join, after purchases). */
    public CompletableFuture<Void> refresh(UUID player) {
        List<CompletableFuture<OptionalLong>> all = new ArrayList<>();
        for (CurrencyDef currency : settings.get().currencies().values()) {
            if (currency.type() != CurrencyType.ITEM) {
                all.add(refresh(player, currency));
            }
        }
        return CompletableFuture.allOf(all.toArray(new CompletableFuture<?>[0]));
    }

    /**
     * Reloads one balance. Completes with the fresh value, or the cached one (possibly empty) when it couldn't be
     * read; never completes exceptionally. Item currencies answer the cache (count them with {@link #balanceNow}).
     */
    public CompletableFuture<OptionalLong> refresh(UUID player, CurrencyDef currency) {
        Key key = new Key(player, currency.id());
        long mine = seq.incrementAndGet();
        CompletableFuture<OptionalLong> read;
        try {
            read = switch (currency.type()) {
                case CRAFTEDECONOMY -> money.get()
                        .map(gateway -> gateway.balance(player))
                        .orElse(CompletableFuture.completedFuture(OptionalLong.empty()));
                case VIRTUAL -> virtual.balance(currency.id(), player)
                        .thenApply(value -> value == null ? OptionalLong.empty() : OptionalLong.of(value));
                case ITEM -> CompletableFuture.completedFuture(OptionalLong.empty());
            };
        } catch (RuntimeException e) {
            read = CompletableFuture.failedFuture(e);
        }
        return read.handle((value, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not read the " + currency.id() + " balance of " + player, error);
            } else if (value != null && value.isPresent()) {
                store(key, Math.max(0, value.getAsLong()), mine);
            }
            return cached(player, currency.id());
        });
    }

    /** Drops every cached balance of the player (quit). */
    public void forget(UUID player) {
        forgotten.put(player, seq.incrementAndGet());
        cache.keySet().removeIf(key -> key.player().equals(player));
    }

    /** MiniMessage text for the amount, for this viewer (spec §4.3). Any thread. */
    public String format(Player viewer, CurrencyDef currency, long amount) {
        return format(viewer != null && bedrock.isBedrock(viewer), currency, amount);
    }

    /**
     * MiniMessage text for the amount: the Figma glyph for everyone, the Unicode symbol only for a Bedrock viewer
     * with {@code bedrock.unicode-fallback: true} or when the glyph can't be resolved. Any thread.
     */
    public String format(boolean bedrockViewer, CurrencyDef currency, long amount) {
        boolean unicode = bedrockViewer && settings.get().bedrockUnicodeFallback();
        String glyph = null;
        if (!unicode && currency.icon() != null && !currency.icon().isBlank()) {
            glyph = glyphs.apply(currency.icon()).orElse(null);
        }
        return CurrencyFormat.render(currency, amount, unicode, glyph);
    }

    private void store(Key key, long value, long stamp) {
        Long gone = forgotten.get(key.player());
        if (gone != null) {
            if (stamp < gone) {
                return;   // asked for before the player quit: don't bring them back
            }
            forgotten.remove(key.player(), gone);
        }
        cache.compute(key, (k, old) -> old == null || old.seq() < stamp ? new Stamped(value, stamp) : old);
        Long since = forgotten.get(key.player());
        if (since != null && stamp < since) {
            // forget() ran between the check above and the write: undo just this stale value.
            cache.computeIfPresent(key, (k, now) -> now.seq() == stamp ? null : now);
        }
    }
}
