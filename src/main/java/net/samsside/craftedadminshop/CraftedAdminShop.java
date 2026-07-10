package net.samsside.craftedadminshop;

import net.samsside.craftedadminshop.command.AdminShopCommand;
import net.samsside.craftedadminshop.config.ConfigMerger;
import net.samsside.craftedadminshop.config.MessageService;
import net.samsside.craftedadminshop.config.Settings;
import net.samsside.craftedadminshop.economy.EconomyProvider;
import net.samsside.craftedadminshop.economy.NoEconomyProvider;
import net.samsside.craftedadminshop.economy.VaultEconomyProvider;
import net.samsside.craftedadminshop.integration.ItemsAdderSupport;
import net.samsside.craftedadminshop.integration.itemsadder.ItemsAdderReloadListener;
import net.samsside.craftedadminshop.placeholder.AdminShopExpansion;
import net.samsside.craftedadminshop.shop.ItemService;
import net.samsside.craftedadminshop.shop.ShopEntryLoader;
import net.samsside.craftedadminshop.shop.ShopRegistry;
import net.samsside.craftedadminshop.transaction.TransactionLock;
import net.samsside.craftedadminshop.transaction.TransactionService;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Set;
import java.util.logging.Level;

/**
 * Console-driven admin shop backend.
 *
 * <p>A DeluxeMenus GUI fires {@code craftedadminshop buy|sell <entryId> <playerName>} from console; this
 * plugin owns the rules that the GUI cannot be trusted to enforce: balance, inventory space, item
 * identity, and transaction atomicity.
 *
 * <p>Vault, PlaceholderAPI and ItemsAdder are all optional. Each is reached through a class that is only
 * loaded once the corresponding plugin is confirmed enabled, so none of their types are ever resolved on
 * a server that lacks them.
 */
public final class CraftedAdminShop extends JavaPlugin {

    private static final String CONFIG_FILE = "config.yml";

    /** The merge must never resurrect example entries an operator deliberately deleted. */
    private static final Set<String> PROTECTED_CONFIG_SECTIONS = Set.of("shop-entries");

    private final TransactionLock transactionLock = new TransactionLock();

    private MessageService messages;
    private ItemsAdderSupport itemsAdder;
    private ItemService items;
    private TransactionService transactions;

    private EconomyProvider economy = new NoEconomyProvider();
    private Settings settings = new Settings("diamond", "diamonds", true, null);
    private ShopRegistry registry = ShopRegistry.empty();

    /** Held as a Runnable so no PlaceholderAPI type appears in a field of this class. */
    private Runnable placeholderUnregister;

    @Override
    public void onEnable() {
        getLogger().info("Enabling CraftedAdminShop v" + getPluginMeta().getVersion() + " by SamsSide.");

        messages = new MessageService(this);
        messages.loadBundledDefaults();

        itemsAdder = new ItemsAdderSupport(getLogger());
        itemsAdder.initialise();
        items = new ItemService(itemsAdder);

        hookEconomy();

        try {
            loadConfiguration();
        } catch (Exception failure) {
            getLogger().log(Level.SEVERE, "Could not load the configuration. No shop entries are active; "
                    + "fix the file, then run /craftedadminshop reload.", failure);
        }

        transactions = new TransactionService(this, transactionLock);

        if (!registerCommand()) {
            return;
        }
        if (itemsAdder.isPresent()) {
            ItemsAdderReloadListener.register(this, this::onItemsAdderDataLoaded);
        }
        registerPlaceholders();

        getLogger().info("CraftedAdminShop enabled.");
    }

    @Override
    public void onDisable() {
        if (placeholderUnregister != null) {
            try {
                placeholderUnregister.run();
            } catch (RuntimeException | LinkageError failure) {
                getLogger().log(Level.WARNING, "Failed to unregister the PlaceholderAPI expansion.", failure);
            }
            placeholderUnregister = null;
        }
        transactionLock.clear();
        getLogger().info("CraftedAdminShop disabled.");
    }

    /**
     * Rebuilds config.yml, messages.yml and the entry map. On failure the previous state is left intact,
     * so a typo in the config cannot take a live shop offline.
     */
    public void reloadEverything() throws Exception {
        hookEconomy();
        loadConfiguration();
    }

    private void loadConfiguration() throws Exception {
        logMerge(ConfigMerger.merge(this, CONFIG_FILE, PROTECTED_CONFIG_SECTIONS));
        reloadConfig();
        logMerge(messages.load());

        Settings loadedSettings = Settings.from(getConfig(), getLogger());
        ShopEntryLoader.LoadResult result = ShopEntryLoader.load(getConfig(), itemsAdder, getLogger());

        this.settings = loadedSettings;
        this.registry = result.registry();
    }

    private void logMerge(ConfigMerger.Result result) {
        if (result.created()) {
            getLogger().info("Wrote a default " + result.fileName() + ".");
            return;
        }
        List<String> added = result.addedKeys();
        if (added.isEmpty()) {
            getLogger().info("Loaded " + result.fileName() + "; no new keys to merge.");
            return;
        }
        getLogger().info("Merged " + added.size() + " new key(s) into " + result.fileName()
                + " (existing values preserved): " + String.join(", ", added));
    }

    private void hookEconomy() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            economy = new NoEconomyProvider();
            getLogger().warning("Vault is not installed. Every buy and sell will be rejected with the "
                    + "'economy-unavailable' message.");
            return;
        }
        try {
            EconomyProvider provider = VaultEconomyProvider.create(getLogger());
            if (provider.isAvailable()) {
                getLogger().info("Hooked into Vault, backed by economy provider '" + provider.providerName() + "'.");
            } else {
                getLogger().warning("Vault is installed but no economy provider is registered with it. Every "
                        + "buy and sell will be rejected with the 'economy-unavailable' message.");
            }
            economy = provider;
        } catch (RuntimeException | LinkageError failure) {
            economy = new NoEconomyProvider();
            getLogger().log(Level.SEVERE, "Vault is installed but could not be hooked. Every buy and sell "
                    + "will be rejected.", failure);
        }
    }

    private boolean registerCommand() {
        PluginCommand command = getCommand("craftedadminshop");
        if (command == null) {
            getLogger().severe("The 'craftedadminshop' command is missing from plugin.yml. Disabling.");
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        AdminShopCommand handler = new AdminShopCommand(this);
        command.setExecutor(handler);
        command.setTabCompleter(handler);
        return true;
    }

    private void registerPlaceholders() {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            getLogger().info("PlaceholderAPI not detected. Shop placeholders will not be available.");
            return;
        }
        try {
            placeholderUnregister = AdminShopExpansion.register(this);
            getLogger().info("Registered the PlaceholderAPI expansion 'craftedadminshop'.");
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Could not register the PlaceholderAPI expansion.", failure);
        }
    }

    /** Fired by ItemsAdder once its items exist, including after {@code /iareload} and {@code /iazip}. */
    private void onItemsAdderDataLoaded() {
        getLogger().info("ItemsAdder finished loading its data. Re-checking custom shop entries.");
        ShopEntryLoader.revalidateCustomEntries(registry, itemsAdder, getLogger());
    }

    public MessageService messages() {
        return messages;
    }

    public Settings settings() {
        return settings;
    }

    public ShopRegistry registry() {
        return registry;
    }

    public ItemService items() {
        return items;
    }

    public EconomyProvider economy() {
        return economy;
    }

    public TransactionService transactions() {
        return transactions;
    }
}
