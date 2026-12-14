package net.samsside.craftedadminshop.command;

import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.purchase.MainThread;
import net.samsside.craftedadminshop.purchase.RecoveryService;
import net.samsside.craftedadminshop.shop.ShopCatalog;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Everything {@link CasCommand} needs, so the plugin's enable wires it once and tests hand it fakes.
 *
 * @param settings           the live settings (read per command, so a reload takes effect)
 * @param messages           the live messages
 * @param catalog            the live shops
 * @param store              purchase history and virtual balances ({@link AdminStore#of})
 * @param limits             the in-memory limit counts; main thread only
 * @param clock              the plugin clock
 * @param main               hops back to the main thread after database work
 * @param opener             opens a shop menu (the menu code)
 * @param reload             reloads config, messages, menus and shops; runs on the main thread
 * @param resolver           settles a REVIEW purchase ({@code RecoveryService::resolve})
 * @param prices             renders an amount of a currency for a viewer ({@code CurrencyService::format})
 * @param players            player lookup ({@link BukkitPlayerDirectory})
 * @param bedrock            Floodgate check
 * @param reviewIds          ids remembered for tab-complete; the same instance may feed staff alerts
 * @param afterBalanceChange called on the main thread after a virtual balance changed, e.g. to refresh the display
 *                           cache ({@code CurrencyService::refresh})
 * @param afterLimitsReset   called on the main thread after a player's limits were reset and their cached counts
 *                           reloaded, e.g. to refresh the placeholder mirror
 * @param logger             the plugin logger
 */
public record CommandDeps(Supplier<Settings> settings, Supplier<Messages> messages, ShopCatalog catalog,
                          AdminStore store, LimitCache limits, Clock clock, MainThread main, ShopOpener opener,
                          Supplier<ReloadOutcome> reload, Resolver resolver, PriceFormat prices,
                          PlayerDirectory players, BedrockCheck bedrock, ReviewIds reviewIds,
                          Consumer<UUID> afterBalanceChange, Consumer<UUID> afterLimitsReset, Logger logger) {

    /** Renders an amount for a viewer as MiniMessage text. */
    @FunctionalInterface
    public interface PriceFormat {
        String format(boolean bedrockViewer, CurrencyDef currency, long amount);
    }

    /** Settles one REVIEW purchase; {@code done} runs on the main thread. */
    @FunctionalInterface
    public interface Resolver {
        void resolve(long id, boolean refund, String staff, Consumer<RecoveryService.Resolution> done);
    }

    public CommandDeps {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(messages, "messages");
        Objects.requireNonNull(catalog, "catalog");
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(limits, "limits");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(main, "main");
        Objects.requireNonNull(opener, "opener");
        Objects.requireNonNull(reload, "reload");
        Objects.requireNonNull(resolver, "resolver");
        Objects.requireNonNull(prices, "prices");
        Objects.requireNonNull(players, "players");
        Objects.requireNonNull(bedrock, "bedrock");
        Objects.requireNonNull(reviewIds, "reviewIds");
        Objects.requireNonNull(afterBalanceChange, "afterBalanceChange");
        Objects.requireNonNull(afterLimitsReset, "afterLimitsReset");
        Objects.requireNonNull(logger, "logger");
    }
}
