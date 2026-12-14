package net.samsside.craftedadminshop;

import net.samsside.craftedadminshop.command.AdminStore;
import net.samsside.craftedadminshop.command.BukkitPlayerDirectory;
import net.samsside.craftedadminshop.command.CasCommand;
import net.samsside.craftedadminshop.command.CommandDeps;
import net.samsside.craftedadminshop.command.ReloadOutcome;
import net.samsside.craftedadminshop.command.ReviewIds;
import net.samsside.craftedadminshop.config.ConfigFiles;
import net.samsside.craftedadminshop.config.CurrencyDef;
import net.samsside.craftedadminshop.config.CurrencyType;
import net.samsside.craftedadminshop.config.MenuConfig;
import net.samsside.craftedadminshop.config.Messages;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.currency.CurrencyService;
import net.samsside.craftedadminshop.integration.BedrockCheck;
import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import net.samsside.craftedadminshop.integration.LuckPermsGateway;
import net.samsside.craftedadminshop.integration.PlaceholderText;
import net.samsside.craftedadminshop.limit.LimitCache;
import net.samsside.craftedadminshop.limit.LimitWindow;
import net.samsside.craftedadminshop.listener.PlayerListener;
import net.samsside.craftedadminshop.log.PurchaseLog;
import net.samsside.craftedadminshop.menu.ShopMenus;
import net.samsside.craftedadminshop.money.MoneyGateway;
import net.samsside.craftedadminshop.money.MoneyGateways;
import net.samsside.craftedadminshop.placeholder.PlaceholderHook;
import net.samsside.craftedadminshop.purchase.CountsMirror;
import net.samsside.craftedadminshop.purchase.MainThread;
import net.samsside.craftedadminshop.purchase.PlayerSessions;
import net.samsside.craftedadminshop.purchase.PurchaseRecords;
import net.samsside.craftedadminshop.purchase.PurchaseService;
import net.samsside.craftedadminshop.purchase.RecoveryService;
import net.samsside.craftedadminshop.purchase.ShopFacts;
import net.samsside.craftedadminshop.purchase.VirtualBalances;
import net.samsside.craftedadminshop.purchase.bukkit.BukkitConsoleCommands;
import net.samsside.craftedadminshop.purchase.bukkit.BukkitInventoryPort;
import net.samsside.craftedadminshop.purchase.bukkit.BukkitMainThread;
import net.samsside.craftedadminshop.purchase.bukkit.BukkitPlayerPort;
import net.samsside.craftedadminshop.shop.LoadReport;
import net.samsside.craftedadminshop.shop.ShopCatalog;
import net.samsside.craftedadminshop.shop.ShopLoader;
import net.samsside.craftedadminshop.sound.SoundPlayer;
import net.samsside.craftedadminshop.store.Database;
import net.samsside.craftedadminshop.store.PurchaseStore;
import net.samsside.craftedadminshop.store.VirtualStore;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Holds every service of the running plugin and wires them together: {@link #start} (enable), {@link #reload}
 * ({@code /cas reload}) and {@link #stop} (disable). Main thread only, except where a step says otherwise.
 *
 * <p>Enable order: config files → database → unfinished purchases to REVIEW (blocks, before anything can buy) →
 * shops → soft-depend hooks → services → command, listeners, the minute task, placeholders (registered last, so a
 * failed step leaves nothing registered). The main thread waits only on opening the database and that one update.
 */
final class Bootstrap {

    /** A step of the enable failed; the plugin disables itself. */
    static final class StartupException extends Exception {
        StartupException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final String COMMAND = "craftedadminshop";
    private static final String DATABASE_FILE = "data.db";
    private static final long STALE_WAIT_SECONDS = 15;
    private static final Duration DISABLE_WAIT = Duration.ofSeconds(5);
    private static final long TICKS_PER_MINUTE = 20L * 60;

    private final JavaPlugin plugin;
    private final Logger log;
    private final Clock clock = Clock.systemUTC();
    private final File dataFolder;

    /** Settings, messages and menus, swapped together by a reload. */
    private volatile ConfigFiles.Loaded config;
    private volatile Optional<MoneyGateway> money = Optional.empty();
    private volatile Optional<LuckPermsGateway> luckPerms = Optional.empty();

    private Database database;
    private PurchaseLog purchaseLog;
    private RecoveryService recovery;
    private ShopCatalog catalog;
    private ItemsAdderSupport itemsAdder;
    private MainThread main;
    private LimitCache limits;
    private CountsMirror mirror;
    private CurrencyService currencies;
    private PurchaseService purchases;
    private ShopMenus menus;
    private PlayerSessions sessions;
    private BukkitTask minuteTask;
    private PlaceholderHook.Handle placeholders;
    private boolean stopped;

    Bootstrap(JavaPlugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.dataFolder = plugin.getDataFolder();
    }

    private Settings settings() {
        return config.settings();
    }

    private Messages messages() {
        return config.messages();
    }

    private MenuConfig menus() {
        return config.menus();
    }

    // ------------------------------------------------------------------ enable

    void start() throws StartupException {
        // 1. config.yml, messages.yml, menus.yml (1.x migrated, new keys merged). A broken file runs on the defaults
        //    with a blank server-context, so no permission is granted in the wrong context.
        config = ConfigFiles.loadOrDefaults(dataFolder, log);

        // 2. The database (blocks: enable only).
        try {
            database = Database.open(new File(dataFolder, DATABASE_FILE), log);
        } catch (SQLException e) {
            throw new StartupException("Could not open the database " + DATABASE_FILE, e);
        }
        PurchaseStore purchaseStore = new PurchaseStore(database, clock);
        VirtualStore virtualStore = new VirtualStore(database, clock);
        PurchaseRecords records = PurchaseRecords.of(purchaseStore);
        VirtualBalances virtual = VirtualBalances.of(virtualStore);
        purchaseLog = new PurchaseLog(log, dataFolder.toPath().resolve("logs"), this::settings, clock);
        main = new BukkitMainThread(plugin);
        itemsAdder = new ItemsAdderSupport(log);
        BukkitInventoryPort inventory = new BukkitInventoryPort(itemsAdder, log);
        recovery = new RecoveryService(records, virtual, () -> money, inventory, this::settings, main, purchaseLog,
                log);

        // 3. Every PENDING / CHARGED row from the last run → REVIEW, before any purchase can start (blocks; one
        //    UPDATE). The FIFO database thread runs it before anything queued later.
        try {
            recovery.markStale().get(STALE_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StartupException("Interrupted while moving unfinished purchases to review", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new StartupException("Could not move unfinished purchases to review", e);
        }

        // 4. Shops.
        catalog = new ShopCatalog();
        LoadReport report = ShopLoader.loadAll(shopsDir(), settings());
        logReport(report);
        ShopCatalog.ReloadResult loaded = catalog.swap(report);

        // 5. Soft-depend hooks (each logs one line saying what it found).
        itemsAdder.initialise();
        money = MoneyGateways.craftedEconomy(plugin, plugin.getServer(), log);
        ensureAccounts(settings());
        luckPerms = LuckPermsGateway.connect(plugin.getServer(), log);
        LuckPermsGateway.warnIfContextDiffers(luckPerms, settings().serverContext(), log);
        BedrockCheck bedrock = BedrockCheck.connect(plugin.getServer(), log);
        PlaceholderText.useLogger(log);

        // 6. Services.
        limits = new LimitCache(new LimitWindow(settings().zone()), clock);
        mirror = new CountsMirror();
        SoundPlayer sounds = new SoundPlayer(this::settings, SoundPlayer.registry(), log);
        BukkitPlayerPort players = new BukkitPlayerPort(this::messages, bedrock, () -> luckPerms, sounds);
        currencies = new CurrencyService(this::settings, inventory, () -> money, virtual, itemsAdder::glyph, bedrock,
                log);
        purchases = new PurchaseService(new PurchaseService.Deps(this::settings, this::messages, catalog, limits,
                records, virtual, () -> money, () -> luckPerms, currencies, purchaseLog, mirror, main, players,
                inventory, new BukkitConsoleCommands(), clock, log));
        ShopFacts facts = new ShopFacts(catalog, this::settings, currencies, purchases, mirror, main);
        menus = new ShopMenus(new ShopMenus.Deps(plugin, this::menus, this::settings, this::messages, catalog,
                purchases, currencies, limits, inventory, () -> money, () -> luckPerms, itemsAdder, bedrock, sounds,
                clock));
        sessions = new PlayerSessions(new PlayerSessions.Deps(catalog, limits, mirror, currencies, purchases,
                purchaseStore::countsForPlayer, purchaseStore::globalCounts, id -> Bukkit.getPlayer(id) != null, main,
                clock, log));
        CasCommand command = new CasCommand(new CommandDeps(this::settings, this::messages, catalog,
                AdminStore.of(purchaseStore, virtualStore), limits, clock, main, menus, this::reload,
                this::resolve, currencies::format, new BukkitPlayerDirectory(), bedrock, new ReviewIds(),
                currencies::refresh, this::afterLimitsReset, log));
        purchaseLog.pruneOldFiles();

        // 7. Register, last. Nothing above registered anything with the server.
        PluginCommand pluginCommand = plugin.getCommand(COMMAND);
        if (pluginCommand == null) {
            throw new StartupException("plugin.yml has no '" + COMMAND + "' command", null);
        }
        pluginCommand.setExecutor(command);
        pluginCommand.setTabCompleter(command);
        PluginManager pm = plugin.getServer().getPluginManager();
        pm.registerEvents(menus.listener(), plugin);
        pm.registerEvents(new PlayerListener(sessions), plugin);
        itemsAdder.onDataLoaded(plugin, this::onItemsAdderLoaded);
        if (itemsAdder.ready()) {
            warmGlyphs();
        }
        sessions.loadGlobal();
        for (UUID id : onlineIds()) {
            sessions.join(id);   // a /reload or plugin manager: players already online
        }
        minuteTask = plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> sessions.refreshMirrors(onlineIds()), TICKS_PER_MINUTE, TICKS_PER_MINUTE);
        if (pm.isPluginEnabled(PlaceholderText.PLUGIN_NAME)) {
            placeholders = PlaceholderHook.register(plugin, catalog, this::settings, facts, log).orElse(null);
        } else {
            log.info("PlaceholderAPI not found; the %craftedadminshop_...% placeholders are unavailable.");
        }
        log.info("CraftedAdminShop " + plugin.getPluginMeta().getVersion() + " enabled: " + loaded.shopCount()
                + " shop(s), " + settings().currencies().size() + " currenc" + (settings().currencies().size() == 1
                ? "y" : "ies") + ", server-context '" + settings().serverContext() + "'.");
    }

    // ------------------------------------------------------------------ reload

    /**
     * {@code /cas reload}, main thread. Everything is parsed into new objects first; only if the config files parse
     * and the shops folder is readable are settings, messages, menus and shops swapped in, in this one step. A shop
     * file that fails keeps its previous copy and is reported. Then the global and online players' limit counts are
     * re-read (limited entries say "loading" until they land) and open menus redraw.
     *
     * <p>Ruling: the files are read on the main thread, because the command answers in the same call; they are a few
     * small YAML files read only when staff run the command.
     */
    private ReloadOutcome reload() {
        ConfigFiles.Loaded next;
        try {
            next = ConfigFiles.load(dataFolder, log);
        } catch (ConfigFiles.LoadException e) {
            log.log(Level.SEVERE, "Reload failed: " + e.getMessage() + " Nothing was changed.",
                    e.getCause() == null ? e : e.getCause());
            return new ReloadOutcome.Failed();
        }
        LoadReport report = ShopLoader.loadAll(shopsDir(), next.settings());
        logReport(report);
        if (!report.folderReadable()) {
            log.severe("Reload failed: the shops folder could not be read. Nothing was changed.");
            return new ReloadOutcome.Failed();
        }

        // Apply, in one main-thread step: no click can see new settings with old shops.
        config = next;
        ShopCatalog.ReloadResult result = catalog.swap(report);
        if (!next.settings().zone().equals(limits.window().zone())) {
            log.warning("timezone is now " + next.settings().zone() + ", but day/week/month limits keep using "
                    + limits.window().zone() + " until the next restart.");
        }
        // Applied: a follow-up that throws is logged, never turned into "reload failed" (the swap already happened).
        followUp("re-reading the currency icons", () -> {
            itemsAdder.invalidate();
            warmGlyphs();
        });
        followUp("checking the CraftedEconomy accounts", () -> ensureAccounts(next.settings()));
        followUp("comparing server-context with LuckPerms",
                () -> LuckPermsGateway.warnIfContextDiffers(luckPerms, next.settings().serverContext(), log));
        followUp("re-reading the limit counts", () -> sessions.reloadAll(onlineIds()));
        followUp("redrawing open shop menus", () -> menus.redrawAll(result.generation()));

        List<ReloadOutcome.ShopFailure> failures = new ArrayList<>();
        for (String shop : result.keptPrevious()) {
            failures.add(new ReloadOutcome.ShopFailure(shop, reason(report, shop), true));
        }
        for (String shop : result.failedWithoutPrevious()) {
            failures.add(new ReloadOutcome.ShopFailure(shop, reason(report, shop), false));
        }
        log.info("Reloaded: " + result.shopCount() + " shop(s), " + next.settings().currencies().size()
                + " currency definition(s); " + failures.size() + " shop file(s) failed.");
        return new ReloadOutcome.Reloaded(failures);
    }

    private void followUp(String what, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException e) {
            log.log(Level.SEVERE, "Reload applied, but " + what + " failed", e);
        }
    }

    /** The loader's reason for a failed shop file, without the "Shop file x.yml skipped: " lead-in. */
    private static String reason(LoadReport report, String shop) {
        String lead = "Shop file " + shop + ".yml skipped: ";
        for (String error : report.errors()) {
            if (error.startsWith(lead)) {
                return error.substring(lead.length());
            }
        }
        return "see the console";
    }

    // ------------------------------------------------------------------ disable

    /**
     * Disable, null-guarded (enable may have stopped half-way): menus closed, new purchases refused, up to 5 s for the
     * answers still out (database, CraftedEconomy, LuckPerms; refunds being resolved), placeholders removed, then the
     * purchase log and the database closed. Rows left unfinished become REVIEW at the next enable. Safe to call twice.
     */
    void stop() {
        if (stopped) {
            return;
        }
        stopped = true;
        if (minuteTask != null) {
            minuteTask.cancel();
        }
        if (placeholders != null) {
            placeholders.close();
        }
        if (menus != null) {
            try {
                menus.closeAll();
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "Closing open shop menus failed", e);
            }
        }
        if (purchases != null) {
            purchases.close();
        }
        if (recovery != null) {
            recovery.close();
        }
        long deadline = System.nanoTime() + DISABLE_WAIT.toNanos();
        if (purchases != null) {
            int inFlight = purchases.inFlightCount();
            if (!purchases.awaitOutstanding(remaining(deadline))) {
                log.warning(inFlight + " purchase(s) had no answer within " + DISABLE_WAIT.toSeconds()
                        + " s; they go to review at the next start (/cas review).");
            }
        }
        if (recovery != null && !recovery.awaitOutstanding(remaining(deadline))) {
            log.warning("A refund being resolved had no answer before the stop; it is back in review.");
        }
        if (placeholders != null) {
            try {
                placeholders.unregister();
            } catch (RuntimeException | LinkageError e) {
                log.log(Level.WARNING, "Removing the placeholders from PlaceholderAPI failed", e);
            }
        }
        HandlerList.unregisterAll(plugin);
        if (limits != null) {
            limits.clear();
        }
        if (purchaseLog != null) {
            purchaseLog.close();
        }
        if (database != null) {
            database.close();
        }
        log.info("CraftedAdminShop " + plugin.getPluginMeta().getVersion() + " disabled");
    }

    private static Duration remaining(long deadline) {
        return Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
    }

    // ------------------------------------------------------------------ helpers

    private File shopsDir() {
        return new File(dataFolder, ConfigFiles.SHOPS_DIR);
    }

    private List<UUID> onlineIds() {
        List<UUID> ids = new ArrayList<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            ids.add(player.getUniqueId());
        }
        return ids;
    }

    private void logReport(LoadReport report) {
        report.errors().forEach(log::severe);
        report.warnings().forEach(log::warning);
        report.infos().forEach(log::info);
    }

    /** CraftedEconomy system accounts the {@code craftedeconomy} currencies pay into (async; logged per account). */
    private void ensureAccounts(Settings settings) {
        Optional<MoneyGateway> gateway = money;
        Map<String, Set<String>> byAccount = new LinkedHashMap<>();
        for (CurrencyDef currency : settings.currencies().values()) {
            if (currency.type() == CurrencyType.CRAFTEDECONOMY) {
                byAccount.computeIfAbsent(currency.account(), k -> new LinkedHashSet<>()).add(currency.id());
            }
        }
        if (byAccount.isEmpty() || gateway.isEmpty()) {
            return;
        }
        byAccount.forEach((account, ids) -> gateway.get().ensureAccount(account).whenComplete((ok, error) -> {
            if (error == null && Boolean.TRUE.equals(ok)) {
                log.info("CraftedEconomy account '" + account + "' is ready for " + String.join(", ", ids) + ".");
            } else {
                log.log(Level.WARNING, "CraftedEconomy account '" + account + "' could not be created; purchases in "
                        + String.join(", ", ids) + " will fail until it exists.", error);
            }
        }));
    }

    /**
     * Resolves every currency's font image on the main thread, so placeholder and menu renders on other threads only
     * read the cache.
     */
    private void warmGlyphs() {
        for (CurrencyDef currency : settings().currencies().values()) {
            if (!currency.icon().isBlank()) {
                itemsAdder.glyph(currency.icon());
            }
        }
    }

    /** ItemsAdder (re)loaded its items and font images (start-up, /iareload, /iazip). */
    private void onItemsAdderLoaded() {
        Runnable refresh = () -> {
            warmGlyphs();
            if (menus != null && !stopped) {
                menus.refreshAll();
            }
        };
        if (Bukkit.isPrimaryThread()) {
            refresh.run();
        } else {
            main.execute(refresh);
        }
    }

    /** {@code /cas resolve}: a refund stops the row counting, so that player's and the global counts are re-read. */
    private void resolve(long id, boolean refund, String staff,
                         java.util.function.Consumer<RecoveryService.Resolution> done) {
        recovery.resolve(id, refund, staff, resolution -> {
            done.accept(resolution);
            if (resolution.outcome() == RecoveryService.Outcome.REFUNDED
                    || resolution.outcome() == RecoveryService.Outcome.GIVE_ITEMS_BY_HAND) {
                resolution.row().ifPresent(row -> sessions.recount(row.playerUuid()));
            }
        });
    }

    /** After {@code /cas limits reset} reloaded the counts: the placeholder copy follows. */
    private void afterLimitsReset(UUID player) {
        mirror.refreshPlayer(player, limits, catalog.shops());
        mirror.refreshGlobal(limits, catalog.shops());
    }
}
