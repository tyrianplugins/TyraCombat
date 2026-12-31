package com.tyrianplugins.tyracombat;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.potion.PotionEffectType;

/** Decides which hits count as a fight. */
final class FightListener implements Listener {

    /** How far a bed or respawn anchor can hurt: twice the explosion's power of 5. */
    private static final double EXPLOSION_REACH = 10;

    private final TyraCombat plugin;

    // The last bed or anchor that was clicked. It explodes in the same tick, and the game doesn't say who did it.
    private Player clicker;
    private Location clicked;
    private int clickTick = -1;

    FightListener(TyraCombat plugin) {
        this.plugin = plugin;
    }

    /** Areas that don't allow PvP. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onProtectedDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player victim) {
            Player attacker = this.attacker(event, victim);
            if (attacker != null && this.isProtected(attacker, victim)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onProtectedSplash(PotionSplashEvent event) {
        if (event.getPotion().getShooter() instanceof Player thrower && harmful(event)) {
            for (LivingEntity entity : event.getAffectedEntities()) {
                if (entity instanceof Player victim && this.isProtected(thrower, victim)) {
                    event.setIntensity(victim, 0);
                }
            }
        }
    }

    private boolean isProtected(Player attacker, Player victim) {
        Areas areas = this.plugin.areas();
        if (attacker.equals(victim) || areas.all().isEmpty()) {
            return false;
        }
        Location from = attacker.getLocation();
        Location to = victim.getLocation();
        return this.plugin.settings().safeAreasNoPvp() && (areas.inside(from, Area.Kind.SAFE) || areas.inside(to, Area.Kind.SAFE))
            || this.plugin.settings().pvpAreasOnly() && areas.any(to.getWorld().getName(), Area.Kind.PVP)
            && !(areas.inside(from, Area.Kind.PVP) && areas.inside(to, Area.Kind.PVP));
    }

    private static boolean harmful(PotionSplashEvent event) {
        return event.getPotion().getEffects().stream()
            .anyMatch(effect -> effect.getType().getEffectCategory() == PotionEffectType.Category.HARMFUL);
    }

    /** Hits cancelled by region or team plugins never get here. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player victim) {
            Player attacker = this.attacker(event, victim);
            if (attacker != null) {
                this.plugin.combat().fight(attacker, victim);
                this.plugin.combat().addDamage(attacker, victim, Math.min(event.getFinalDamage(), victim.getHealth()));
            }
        }
    }

    private Player attacker(EntityDamageEvent event, Player victim) {
        // The causing entity is the player behind an arrow, a trident, a potion, a wind charge, TNT or an end crystal.
        Entity source = event.getDamageSource().getCausingEntity();
        if (source instanceof Player player) {
            return player;
        }
        if (source instanceof Tameable pet && this.plugin.settings().pets() && pet.getOwner() instanceof Player owner && owner.isOnline()) {
            return owner;
        }
        if (source == null && event.getCause() == DamageCause.BLOCK_EXPLOSION && this.clicker != null
            && this.plugin.settings().bedsAndAnchors() && this.clickTick == Bukkit.getCurrentTick()
            && victim.getWorld().equals(this.clicked.getWorld())
            && victim.getLocation().distance(this.clicked) <= EXPLOSION_REACH + 2) {
            return this.clicker;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK && block != null
            && (block.getType() == Material.RESPAWN_ANCHOR || Tag.BEDS.isTagged(block.getType()))) {
            this.clicker = event.getPlayer();
            this.clicked = block.getLocation();
            this.clickTick = Bukkit.getCurrentTick();
        }
    }

    /** Poison, weakness and slowness do no damage by themselves, but throwing them at someone is still an attack. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        if (!this.plugin.settings().harmfulPotions() || !(event.getPotion().getShooter() instanceof Player thrower) || !harmful(event)) {
            return;
        }
        for (LivingEntity entity : event.getAffectedEntities()) {
            if (entity instanceof Player victim && event.getIntensity(victim) > 0) {
                this.plugin.combat().fight(thrower, victim);
            }
        }
    }
}
