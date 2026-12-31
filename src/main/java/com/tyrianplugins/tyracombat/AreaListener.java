package com.tyrianplugins.tyracombat;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

/** Keeps players in combat on their side of an area's edge. */
final class AreaListener implements Listener {

    private final TyraCombat plugin;

    AreaListener(TyraCombat plugin) {
        this.plugin = plugin;
    }

    private boolean stopped(Player player, Location from, Location to) {
        return this.plugin.combat().inCombat(player.getUniqueId()) && !this.plugin.areas().allows(from, to);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock() || !this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            return;
        }
        // Up and down still works, so that nobody hangs in the air next to the wall
        Location to = event.getTo().clone();
        to.setX(event.getFrom().getX());
        to.setZ(event.getFrom().getZ());
        if (!this.plugin.areas().allows(event.getFrom(), to)) {
            to.setY(event.getFrom().getY());
        }
        event.setTo(to);
        this.plugin.combat().edgeNotice(event.getPlayer(), event.getFrom());
    }

    /** Pearls and chorus fruit can't get through either. Other teleports have their own setting. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        boolean checked = switch (event.getCause()) {
            case ENDER_PEARL, CONSUMABLE_EFFECT -> true;
            default -> false;
        };
        if (checked && this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
            this.plugin.combat().edgeNotice(event.getPlayer(), event.getFrom());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (event.getTo() != null && this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
            this.plugin.combat().edgeNotice(event.getPlayer(), event.getFrom());
        }
    }

    /** A teleport that was allowed is where the player belongs now. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterTeleport(PlayerTeleportEvent event) {
        this.plugin.combat().moved(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterPortal(PlayerPortalEvent event) {
        if (event.getTo() != null) {
            this.plugin.combat().moved(event.getPlayer(), event.getTo());
        }
    }
}
