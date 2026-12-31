package com.tyrianplugins.tyracombat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.event.player.PlayerToggleFlightEvent;

/** What a player can't do while in combat. */
final class RestrictionListener implements Listener {

    private final TyraCombat plugin;

    RestrictionListener(TyraCombat plugin) {
        this.plugin = plugin;
    }

    private boolean inCombat(Player player) {
        return this.plugin.combat().inCombat(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!this.inCombat(event.getPlayer())) {
            return;
        }
        String line = event.getMessage().substring(1).trim().toLowerCase(Locale.ROOT);
        String label = line.split("\\s+", 2)[0];
        Command command = Bukkit.getCommandMap().getCommand(label);
        if (command != null && command.equals(this.plugin.getCommand("tyracombat"))) {
            return;
        }
        // Compare with every name of the command, so /essentials:ehome is caught by "home" too
        Set<String> names = new LinkedHashSet<>();
        names.add(label.substring(label.indexOf(':') + 1));
        if (command != null) {
            names.add(command.getName().toLowerCase(Locale.ROOT));
            command.getAliases().forEach(alias -> names.add(alias.toLowerCase(Locale.ROOT)));
        }
        String arguments = line.substring(label.length()).trim().replaceAll("\\s+", " ");
        if (listed(this.plugin.settings().commands(), names, arguments) != this.plugin.settings().commandsAllowMode()) {
            event.setCancelled(true);
            this.plugin.combat().notice(event.getPlayer(), "blocked.command");
        }
    }

    /** An entry is a command ("home") or the start of one ("is home"). */
    static boolean listed(List<String> entries, Set<String> names, String arguments) {
        for (String name : names) {
            String line = (name + " " + arguments).trim() + " ";
            for (String entry : entries) {
                if (line.startsWith(entry + " ")) {
                    return true;
                }
            }
        }
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && this.plugin.settings().blockElytra() && event.getEntity() instanceof Player player && this.inCombat(player)) {
            event.setCancelled(true);
            this.plugin.combat().notice(player, "blocked.elytra");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFly(PlayerToggleFlightEvent event) {
        if (event.isFlying() && this.plugin.settings().blockFlight() && this.inCombat(event.getPlayer())) {
            event.setCancelled(true);
            this.plugin.combat().notice(event.getPlayer(), "blocked.flight");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onRiptide(PlayerRiptideEvent event) {
        if (this.plugin.settings().blockRiptide() && this.inCombat(event.getPlayer())) {
            event.setCancelled(true);
            this.plugin.combat().notice(event.getPlayer(), "blocked.riptide");
        }
    }

    /** No ignoreCancelled here: clicking air always counts as cancelled. */
    @EventHandler
    public void onPearl(PlayerInteractEvent event) {
        if (event.getAction().isRightClick() && event.getMaterial() == Material.ENDER_PEARL
            && this.plugin.settings().blockPearls() && this.inCombat(event.getPlayer())) {
            event.setUseItemInHand(Event.Result.DENY);
            this.plugin.combat().notice(event.getPlayer(), "blocked.ender-pearl");
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent event) {
        if (event.getItem().getType() == Material.CHORUS_FRUIT && this.plugin.settings().blockChorus() && this.inCombat(event.getPlayer())) {
            event.setCancelled(true);
            this.plugin.combat().notice(event.getPlayer(), "blocked.chorus-fruit");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterThrow(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof EnderPearl pearl && pearl.getShooter() instanceof Player player) {
            this.plugin.combat().cooldown(player, Material.ENDER_PEARL);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void afterEating(PlayerItemConsumeEvent event) {
        this.plugin.combat().cooldown(event.getPlayer(), event.getItem().getType());
    }

    /** Catches a /tpa or /home that was started before the fight. Short ones are let through: anticheats use those. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!this.plugin.settings().blockTeleports()
            || event.getCause() != TeleportCause.PLUGIN && event.getCause() != TeleportCause.COMMAND
            || !this.inCombat(event.getPlayer())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (!from.getWorld().equals(to.getWorld()) || from.distance(to) > this.plugin.settings().teleportDistance()) {
            event.setCancelled(true);
            this.plugin.combat().notice(event.getPlayer(), "blocked.teleport");
        }
    }
}
