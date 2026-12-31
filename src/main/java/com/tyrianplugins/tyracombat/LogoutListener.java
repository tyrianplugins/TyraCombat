package com.tyrianplugins.tyracombat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;

/** Punishes combat loggers, and ends fights when someone dies. */
final class LogoutListener implements Listener {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final TyraCombat plugin;
    private final NamespacedKey loggedKey;
    /** The player being killed for logging out right now. */
    private UUID punishing;

    LogoutListener(TyraCombat plugin) {
        this.plugin = plugin;
        this.loggedKey = new NamespacedKey(plugin, "combat_logged");
    }

    /** First in line, so that plugins which store inventories on quit already see the empty one. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        CombatManager combat = this.plugin.combat();
        if (!combat.inCombat(player.getUniqueId())) {
            combat.end(player, false);
            return;
        }
        if (!this.plugin.settings().punishedReasons().contains(event.getReason()) || Bukkit.isStopping() || !combat.canFight(player)) {
            combat.left(player);
            return;
        }

        List<UUID> opponents = combat.opponents(player.getUniqueId());
        String opponent = opponents.isEmpty() ? "?" : CombatManager.name(opponents.getFirst());
        long seconds = combat.seconds(player.getUniqueId());
        Location place = player.getLocation();

        if (this.plugin.settings().lightning()) {
            place.getWorld().strikeLightningEffect(place);
        }
        if (this.plugin.settings().kill()) {
            this.kill(player, opponents);
        }
        combat.end(player, false);
        combat.opponentGone(player.getUniqueId());

        if (this.plugin.settings().broadcast()) {
            TagResolver values = TagResolver.resolver(Placeholder.unparsed("player", player.getName()), Placeholder.unparsed("opponent", opponent));
            String key = opponents.isEmpty() ? "logout.broadcast-no-opponent" : "logout.broadcast";
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.equals(player)) {
                    this.plugin.messages().send(viewer, key, values);
                }
            }
        }
        String summary = player.getName() + " (" + player.getUniqueId() + ") logged out in combat with " + opponent + ", " + seconds
            + "s left, at " + place.getWorld().getName() + " " + place.getBlockX() + " " + place.getBlockY() + " " + place.getBlockZ()
            + " (" + event.getReason() + (player.isDead() ? ", killed)" : ")");
        this.plugin.getLogger().info(summary);
        if (this.plugin.settings().logFile()) {
            this.write(summary);
        }
        for (String command : this.plugin.settings().consoleCommands()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", player.getName()).replace("%opponent%", opponent));
        }
    }

    /** A normal death, so drops, graves and statistics work as usual. A totem doesn't help. */
    private void kill(Player player, List<UUID> opponents) {
        for (UUID id : opponents) {
            Player killer = Bukkit.getPlayer(id);
            if (killer != null) {
                player.setKiller(killer);
                break;
            }
        }
        this.punishing = player.getUniqueId();
        try {
            player.setHealth(0);
        } finally {
            this.punishing = null;
        }
        if (player.isDead()) {
            // Saved with the player, so they are told even after a restart
            player.getPersistentDataContainer().set(this.loggedKey, PersistentDataType.BOOLEAN, true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeathMessage(PlayerDeathEvent event) {
        if (event.getEntity().getUniqueId().equals(this.punishing) && this.plugin.settings().broadcast()) {
            event.deathMessage(null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (!player.getUniqueId().equals(this.punishing)) {
            this.plugin.combat().end(player, false);
            this.plugin.combat().opponentGone(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.getPersistentDataContainer().has(this.loggedKey)) {
            player.getPersistentDataContainer().remove(this.loggedKey);
            this.plugin.messages().send(player, "logout.punished");
        }
    }

    private void write(String line) {
        Path file = this.plugin.getDataFolder().toPath().resolve("combat-logs.txt");
        try {
            Files.writeString(file, "[" + LocalDateTime.now().format(TIME) + "] " + line + System.lineSeparator(),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            this.plugin.getLogger().warning("Couldn't write combat-logs.txt: " + e.getMessage());
        }
    }
}
