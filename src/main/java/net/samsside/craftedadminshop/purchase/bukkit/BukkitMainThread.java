package net.samsside.craftedadminshop.purchase.bukkit;

import net.samsside.craftedadminshop.purchase.MainThread;
import org.bukkit.Bukkit;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.logging.Level;

/** {@link MainThread} over the Bukkit scheduler. Once the plugin is disabling, tasks are dropped (logged once each). */
public final class BukkitMainThread implements MainThread {

    private static final long MILLIS_PER_TICK = 50;

    private final Plugin plugin;

    public BukkitMainThread(Plugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(Runnable task) {
        if (!plugin.isEnabled()) {
            plugin.getLogger().warning("Skipped a purchase step: the plugin is disabling (any unfinished purchase "
                    + "goes to review at the next start).");
            return;
        }
        try {
            Bukkit.getScheduler().runTask(plugin, task);
        } catch (IllegalPluginAccessException e) {
            plugin.getLogger().log(Level.WARNING, "Skipped a purchase step: the plugin is disabling", e);
        }
    }

    @Override
    public Cancellable later(long delayMillis, Runnable task) {
        if (!plugin.isEnabled()) {
            return () -> { };
        }
        long ticks = Math.max(1, (delayMillis + MILLIS_PER_TICK - 1) / MILLIS_PER_TICK);
        try {
            BukkitTask scheduled = Bukkit.getScheduler().runTaskLater(plugin, task, ticks);
            return scheduled::cancel;
        } catch (IllegalPluginAccessException e) {
            plugin.getLogger().log(Level.WARNING, "Could not schedule a purchase timeout: the plugin is disabling", e);
            return () -> { };
        }
    }

    @Override
    public boolean isMainThread() {
        return Bukkit.isPrimaryThread();
    }
}
