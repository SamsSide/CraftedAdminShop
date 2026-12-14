package net.samsside.craftedadminshop.listener;

import net.samsside.craftedadminshop.purchase.PlayerSessions;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Objects;

/**
 * Join: load the player's limit counts and balances (async, installed back on the main thread only if they are still
 * online). Quit: forget every per-player cache. The work is in {@link PlayerSessions}; this only translates events.
 */
public final class PlayerListener implements Listener {

    private final PlayerSessions sessions;

    public PlayerListener(PlayerSessions sessions) {
        this.sessions = Objects.requireNonNull(sessions, "sessions");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        sessions.join(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        sessions.quit(event.getPlayer().getUniqueId());
    }
}
