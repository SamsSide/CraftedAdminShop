package net.samsside.craftedadminshop;

import org.bukkit.plugin.java.JavaPlugin;

import java.util.logging.Level;

/**
 * CraftedAdminShop 2.0: config-file shops with their own menus, currencies, limits and a purchase log.
 *
 * <p>Thin on purpose: {@link Bootstrap} wires and unwires every service. A failed enable step logs SEVERE with what it
 * was doing and disables the plugin, which runs {@link Bootstrap#stop} on whatever had started.
 */
public final class CraftedAdminShop extends JavaPlugin {

    private Bootstrap bootstrap;

    @Override
    public void onEnable() {
        bootstrap = new Bootstrap(this);
        try {
            bootstrap.start();
        } catch (Bootstrap.StartupException | RuntimeException | LinkageError e) {
            getLogger().log(Level.SEVERE, "CraftedAdminShop could not start (" + e.getMessage()
                    + "); disabling it. No shop opens until this is fixed and the server restarts.", e);
            getServer().getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (bootstrap != null) {
            bootstrap.stop();
            bootstrap = null;
        }
    }
}
