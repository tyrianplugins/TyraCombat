package com.tyrianplugins.tyracombat;

import com.destroystokyo.paper.ParticleBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** The wand: left click one corner, right click the other. While held, it shows the selection and the areas nearby. */
final class Wand implements Listener, Runnable {

    private static final int VIEW = 32;

    /** The two corners, either can be null. */
    static final class Selection {
        final String world;
        int[] first;
        int[] second;

        Selection(String world) {
            this.world = world;
        }

        Area area(String name, Area.Kind kind, boolean exact) {
            return this.first == null || this.second == null ? null : Area.of(name, this.world, kind, exact,
                this.first[0], this.first[1], this.first[2], this.second[0], this.second[1], this.second[2]);
        }
    }

    private final TyraCombat plugin;
    private final NamespacedKey key;
    private final Map<UUID, Selection> selections = new HashMap<>();

    Wand(TyraCombat plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "wand");
    }

    Selection selection(Player player) {
        return this.selections.get(player.getUniqueId());
    }

    void clear(Player player) {
        this.selections.remove(player.getUniqueId());
    }

    boolean isWand(ItemStack item) {
        return item != null && item.getType() == Material.BLAZE_ROD && item.getPersistentDataContainer().has(this.key);
    }

    /** Returns false if there is no room for it. */
    boolean give(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (this.isWand(item)) {
                return true;
            }
        }
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        wand.editMeta(meta -> {
            Component name = this.plugin.messages().get(player, "wand.name");
            if (name != null) {
                meta.itemName(name);
            }
            meta.setEnchantmentGlintOverride(true);
            meta.getPersistentDataContainer().set(this.key, PersistentDataType.BOOLEAN, true);
        });
        return player.getInventory().addItem(wand).isEmpty();
    }

    /** First of all, so that selecting works in protected regions too. It changes nothing there. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || !this.isWand(event.getItem()) || !event.getPlayer().hasPermission("tyracombat.admin")) {
            return;
        }
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        if (event.getHand() == EquipmentSlot.HAND) {
            this.corner(event.getPlayer(), event.getAction() == Action.LEFT_CLICK_BLOCK, block.getLocation());
        }
    }

    void corner(Player player, boolean first, Location place) {
        String world = place.getWorld().getName();
        Selection selection = this.selections.get(player.getUniqueId());
        if (selection == null || !selection.world.equals(world)) {
            selection = new Selection(world);
            this.selections.put(player.getUniqueId(), selection);
        }
        int[] corner = {place.getBlockX(), place.getBlockY(), place.getBlockZ()};
        if (first) {
            selection.first = corner;
        } else {
            selection.second = corner;
        }
        Area box = selection.area("", Area.Kind.PVP, true);
        this.plugin.messages().send(player, box != null ? "wand.selected" : first ? "wand.first" : "wand.second",
            Placeholder.unparsed("corner", corner[0] + ", " + corner[1] + ", " + corner[2]),
            Placeholder.unparsed("size", box == null ? "" : box.size()));
    }

    /** The wand never breaks anything, not even in creative mode. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBreak(BlockBreakEvent event) {
        if (this.isWand(event.getPlayer().getInventory().getItemInMainHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        this.clear(event.getPlayer());
    }

    /** Twice a second: outlines for everyone holding a wand. White = selection, red = PvP, green = safe. */
    @Override
    public void run() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!this.isWand(player.getInventory().getItemInMainHand()) || !player.hasPermission("tyracombat.admin")) {
                continue;
            }
            for (Area area : this.plugin.areas().all()) {
                draw(player, area, area.kind() == Area.Kind.PVP ? Color.RED : Color.LIME);
            }
            Selection selection = this.selections.get(player.getUniqueId());
            Area box = selection == null ? null : selection.area("", Area.Kind.PVP, true);
            if (box != null) {
                draw(player, box, Color.WHITE);
            }
        }
    }

    private static void draw(Player player, Area area, Color color) {
        Location eye = player.getLocation();
        if (!area.world().equals(eye.getWorld().getName())) {
            return;
        }
        // An area without a height is drawn as a ring around the player's feet and head
        double bottom = area.exact() ? area.minY() : Math.floor(eye.getY()) + 0.1;
        double top = area.exact() ? area.maxY() + 1 : bottom + 2;
        ParticleBuilder dust = new ParticleBuilder(Particle.DUST).receivers(player).force(true).color(color, 1.2f);
        int[] xs = {area.minX(), area.maxX() + 1};
        int[] zs = {area.minZ(), area.maxZ() + 1};
        for (double y : new double[] {bottom, top}) {
            for (int z : zs) {
                for (double x = Math.max(xs[0], eye.getBlockX() - VIEW); x <= Math.min(xs[1], eye.getBlockX() + VIEW); x++) {
                    point(dust, eye, x, y, z);
                }
            }
            for (int x : xs) {
                for (double z = Math.max(zs[0], eye.getBlockZ() - VIEW); z <= Math.min(zs[1], eye.getBlockZ() + VIEW); z++) {
                    point(dust, eye, x, y, z);
                }
            }
        }
        for (int x : xs) {
            for (int z : zs) {
                for (double y = Math.max(bottom, eye.getBlockY() - VIEW); y <= Math.min(top, eye.getBlockY() + VIEW); y++) {
                    point(dust, eye, x, y, z);
                }
            }
        }
    }

    private static void point(ParticleBuilder dust, Location eye, double x, double y, double z) {
        if (Math.abs(x - eye.getX()) <= VIEW && Math.abs(y - eye.getY()) <= VIEW && Math.abs(z - eye.getZ()) <= VIEW) {
            dust.location(eye.getWorld(), x, y, z).spawn();
        }
    }
}
