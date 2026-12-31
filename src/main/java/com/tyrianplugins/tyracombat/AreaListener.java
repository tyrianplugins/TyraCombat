package com.tyrianplugins.tyracombat;

import net.kyori.adventure.text.Component;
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
        return !this.plugin.combat().mayGo(player, from, to);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock() || !this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            return;
        }
        // Up and down still works, so that nobody hangs in the air next to the wall
        Location outside = event.getTo();
        Location to = outside.clone();
        to.setX(event.getFrom().getX());
        to.setZ(event.getFrom().getZ());
        if (this.stopped(event.getPlayer(), event.getFrom(), to)) {
            to.setY(event.getFrom().getY());
        }
        event.setTo(to);
        this.plugin.combat().edgeNotice(event.getPlayer(), outside);
    }

    /** Tells players when they walk in or out. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterMove(PlayerMoveEvent event) {
        if (event.hasChangedBlock()) {
            this.announce(event.getPlayer(), event.getFrom(), event.getTo());
        }
    }

    private void announce(Player player, Location from, Location to) {
        Areas areas = this.plugin.areas();
        if (!this.plugin.settings().areaMessages() || areas.none(from.getWorld().getName()) && areas.none(to.getWorld().getName())) {
            return;
        }
        Area.Kind before = areas.kindAt(from);
        Area.Kind now = areas.kindAt(to);
        if (before != now) {
            Component text = this.plugin.messages().get(player, now == Area.Kind.PVP ? "area.entered-pvp"
                : now == Area.Kind.SAFE ? "area.entered-safe" : before == Area.Kind.PVP ? "area.left-pvp" : "area.left-safe");
            if (text != null) {
                player.sendActionBar(text);
            }
        }
    }

    /** Pearls, chorus fruit, or getting out of a boat next to the edge. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        boolean checked = switch (event.getCause()) {
            // Like the long teleports: allowed when the admin turned that setting off
            case PLUGIN, COMMAND, SPECTATE -> this.plugin.settings().blockTeleports();
            default -> true;
        };
        if (checked && this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
            this.plugin.combat().edgeNotice(event.getPlayer(), event.getTo());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPortal(PlayerPortalEvent event) {
        if (event.getTo() != null && this.stopped(event.getPlayer(), event.getFrom(), event.getTo())) {
            event.setCancelled(true);
            this.plugin.combat().edgeNotice(event.getPlayer(), event.getTo());
        }
    }

    /** A teleport that was allowed is where the player belongs now. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterTeleport(PlayerTeleportEvent event) {
        this.plugin.combat().moved(event.getPlayer(), event.getTo());
        this.announce(event.getPlayer(), event.getFrom(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterPortal(PlayerPortalEvent event) {
        if (event.getTo() != null) {
            this.plugin.combat().moved(event.getPlayer(), event.getTo());
            this.announce(event.getPlayer(), event.getFrom(), event.getTo());
        }
    }
}
