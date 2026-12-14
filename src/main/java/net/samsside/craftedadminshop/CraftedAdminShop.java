package net.samsside.craftedadminshop;

import org.bukkit.plugin.java.JavaPlugin;

/**
 * CraftedAdminShop 2.0: config-file shops with their own menus, currencies, limits and a purchase log.
 *
 * <p>This is the empty skeleton; later tasks wire config, storage, menus and the command in here.
 */
public final class CraftedAdminShop extends JavaPlugin {

    @Override
    public void onEnable() {
        getLogger().info("CraftedAdminShop " + getPluginMeta().getVersion() + " enabled");
    }

    @Override
    public void onDisable() {
        getLogger().info("CraftedAdminShop " + getPluginMeta().getVersion() + " disabled");
    }
}
