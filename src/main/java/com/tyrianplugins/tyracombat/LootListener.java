package com.tyrianplugins.tyracombat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;

/** For a few seconds, only the killer can pick up what a player dropped. */
final class LootListener implements Listener, Runnable {

    private record Loot(UUID killer, String name, long until) {
    }

    private final TyraCombat plugin;
    private final Map<UUID, Loot> items = new HashMap<>();

    // The drops appear right after the death event, in the same tick. If a grave plugin took them, none do.
    private Loot dropping;
    private Location dropPlace;
    private int dropTick;
    private int dropsLeft;

    LootListener(TyraCombat plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        this.dropping = null;
        Player player = event.getEntity();
        Player killer = player.getKiller();
        long protect = this.plugin.settings().lootMillis();
        if (protect > 0 && killer != null && !killer.equals(player) && !event.getDrops().isEmpty()) {
            this.dropping = new Loot(killer.getUniqueId(), killer.getName(), this.plugin.combat().now() + protect);
            this.dropPlace = player.getLocation();
            this.dropTick = Bukkit.getCurrentTick();
            this.dropsLeft = event.getDrops().size();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent event) {
        if (this.dropping == null) {
            return;
        }
        if (this.dropTick != Bukkit.getCurrentTick() || this.dropsLeft <= 0) {
            this.dropping = null;
            return;
        }
        Location place = event.getEntity().getLocation();
        if (place.getWorld().equals(this.dropPlace.getWorld()) && place.distanceSquared(this.dropPlace) <= 9) {
            this.items.put(event.getEntity().getUniqueId(), this.dropping);
            this.dropsLeft--;
        }
    }

    /** The loot this item belongs to, or null if anyone can take it. Free too once the killer has left. */
    private Loot loot(Item item) {
        Loot loot = this.items.isEmpty() ? null : this.items.get(item.getUniqueId());
        return loot == null || loot.until <= this.plugin.combat().now() || Bukkit.getPlayer(loot.killer) == null ? null : loot;
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        Loot loot = this.loot(event.getItem());
        if (loot == null || loot.killer.equals(event.getEntity().getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        // Tried again every tick while standing on it
        if (event.getEntity() instanceof Player player && Bukkit.getCurrentTick() % 10 == 0) {
            Component text = this.plugin.messages().get(player, "loot.protected", Placeholder.unparsed("killer", loot.name),
                Placeholder.unparsed("seconds", String.valueOf((loot.until - this.plugin.combat().now() + 999) / 1000)));
            if (text != null) {
                player.sendActionBar(text);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onHopper(InventoryPickupItemEvent event) {
        if (this.loot(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    /** A protected stack must not disappear into an unprotected one, or the other way round. */
    @EventHandler(ignoreCancelled = true)
    public void onMerge(ItemMergeEvent event) {
        if (!this.items.isEmpty() && this.loot(event.getEntity()) != this.loot(event.getTarget())) {
            event.setCancelled(true);
        }
    }

    /** Once a second: forget loot that is free again. */
    @Override
    public void run() {
        if (!this.items.isEmpty()) {
            long now = this.plugin.combat().now();
            this.items.values().removeIf(loot -> loot.until <= now);
        }
    }
}
