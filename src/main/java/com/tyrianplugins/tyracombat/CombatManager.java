package com.tyrianplugins.tyracombat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

/** Knows who is in combat, and shows it to them. Main thread only. */
public final class CombatManager implements Runnable {

    private final TyraCombat plugin;
    private final LongSupplier clock;
    private final Map<UUID, CombatTag> tags = new HashMap<>();

    CombatManager(TyraCombat plugin, LongSupplier clock) {
        this.plugin = plugin;
        this.clock = clock;
    }

    /** Creative, spectator, dead and bypassing players, and everyone in an ignored world, can't be in combat. */
    public boolean canFight(Player player) {
        return (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE)
            && !player.isDead()
            && !this.plugin.settings().ignoredWorlds().contains(player.getWorld().getName().toLowerCase(Locale.ROOT))
            && !player.hasPermission("tyracombat.bypass");
    }

    /** Puts both players in combat, or neither if one of them can't fight. */
    public void fight(Player attacker, Player victim) {
        if (attacker.equals(victim) || !this.canFight(attacker) || !this.canFight(victim)) {
            return;
        }
        this.tag(attacker, victim);
        this.tag(victim, attacker);
    }

    private void tag(Player player, Player opponent) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        boolean started = tag == null || tag.over(this.now());
        if (tag == null) {
            tag = new CombatTag();
            this.tags.put(player.getUniqueId(), tag);
        }
        tag.hit(opponent.getUniqueId(), this.now(), this.plugin.settings().durationMillis());
        this.begin(player, tag, started);
    }

    /** For /combat tag: in combat without an opponent. */
    void tagManually(Player player, int seconds) {
        CombatTag tag = this.tags.computeIfAbsent(player.getUniqueId(), id -> new CombatTag());
        boolean started = tag.over(this.now());
        tag.extend(this.now(), seconds * 1000L);
        this.begin(player, tag, started);
    }

    private void begin(Player player, CombatTag tag, boolean started) {
        if (started) {
            this.plugin.messages().send(player, "combat.start", this.values(tag));
            if (this.plugin.settings().blockElytra() && player.isGliding()) {
                player.setGliding(false);
            }
            if (this.plugin.settings().blockFlight() && player.isFlying()) {
                player.setFlying(false);
            }
        }
        this.show(player, tag);
    }

    public boolean inCombat(UUID player) {
        CombatTag tag = this.tags.get(player);
        return tag != null && !tag.over(this.now());
    }

    /** Remaining seconds, 0 if not in combat. */
    public long seconds(UUID player) {
        CombatTag tag = this.tags.get(player);
        return tag == null ? 0 : tag.seconds(this.now());
    }

    /** Opponents, the latest one first. */
    public List<UUID> opponents(UUID player) {
        CombatTag tag = this.tags.get(player);
        return tag == null || tag.over(this.now()) ? List.of() : tag.opponents(this.now());
    }

    /** "Steve", or "Steve +2" when fighting more players. Empty if there is no opponent. */
    public String opponentText(UUID player) {
        List<UUID> opponents = this.opponents(player);
        if (opponents.isEmpty()) {
            return "";
        }
        String name = name(opponents.getFirst());
        return opponents.size() == 1 ? name : name + " +" + (opponents.size() - 1);
    }

    List<Player> inCombat() {
        List<Player> result = new ArrayList<>();
        for (UUID id : this.tags.keySet()) {
            Player player = Bukkit.getPlayer(id);
            if (player != null && this.inCombat(id)) {
                result.add(player);
            }
        }
        return result;
    }

    /** Ends a player's combat. Returns false if they were not in combat. */
    boolean end(Player player, boolean tell) {
        CombatTag tag = this.tags.remove(player.getUniqueId());
        if (tag == null) {
            return false;
        }
        this.hide(player, tag);
        if (tell) {
            this.plugin.messages().send(player, "combat.end");
        }
        return true;
    }

    /** A player died or logged out: whoever was only fighting them is free to go. */
    void opponentGone(UUID gone) {
        if (!this.plugin.settings().endOnOpponentDeath()) {
            return;
        }
        for (UUID id : List.copyOf(this.tags.keySet())) {
            CombatTag tag = this.tags.get(id);
            if (tag != null && tag.hasOpponent(gone) && tag.removeOpponent(gone)) {
                Player player = Bukkit.getPlayer(id);
                if (player == null) {
                    this.tags.remove(id);
                } else {
                    this.end(player, true);
                }
            }
        }
    }

    /** Tells a player that something is blocked, at most once a second. */
    void notice(Player player, String key) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        if (tag != null && tag.nextNotice <= this.now()) {
            tag.nextNotice = this.now() + 1000;
            this.plugin.messages().send(player, key, this.values(tag));
        }
    }

    /** Four times a second: update the timers and end the ones that ran out. */
    @Override
    public void run() {
        if (this.tags.isEmpty()) {
            return;
        }
        for (UUID id : List.copyOf(this.tags.keySet())) {
            CombatTag tag = this.tags.get(id);
            Player player = Bukkit.getPlayer(id);
            if (tag == null) {
                continue;
            }
            if (player == null) {
                if (tag.over(this.now())) {
                    this.tags.remove(id);
                }
            } else if (tag.over(this.now()) || !this.canFight(player)) {
                this.end(player, true);
            } else {
                this.keepInPlace(player, tag);
                this.show(player, tag);
                Settings settings = this.plugin.settings();
                if (settings.wall()) {
                    tag.wall.update(player, this.plugin.areas(), settings.wallBlock().createBlockData(), settings.wallDistance());
                }
            }
        }
    }

    /** Brings back whoever got over an edge without walking: in a boat, on a horse or pushed by a piston. */
    private void keepInPlace(Player player, CombatTag tag) {
        Location place = player.getLocation();
        if (tag.allowedPlace == null || !place.getWorld().equals(tag.allowedPlace.getWorld()) || this.plugin.areas().allows(tag.allowedPlace, place)) {
            tag.allowedPlace = place;
            return;
        }
        Location back = tag.allowedPlace.clone();
        back.setYaw(place.getYaw());
        back.setPitch(place.getPitch());
        player.leaveVehicle();
        player.teleport(back, TeleportCause.UNKNOWN);
        this.edgeNotice(player, back);
    }

    /** The player was teleported, and that was fine. */
    void moved(Player player, Location to) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        if (tag != null) {
            tag.allowedPlace = to.clone();
        }
    }

    void edgeNotice(Player player, Location from) {
        this.notice(player, this.plugin.areas().inside(from, Area.Kind.PVP) ? "blocked.leave-pvp-area" : "blocked.enter-safe-area");
    }

    private void show(Player player, CombatTag tag) {
        Settings settings = this.plugin.settings();
        TagResolver values = this.values(tag);
        String key = tag.opponents(this.now()).isEmpty() ? "combat.timer-no-opponent" : "combat.timer";
        Component text = this.plugin.messages().get(player, key, values);
        if (text == null) {
            this.hideTimer(player, tag);
            return;
        }
        if (settings.actionBar()) {
            player.sendActionBar(text);
        }
        if (settings.bossBar()) {
            if (tag.bar == null) {
                tag.bar = BossBar.bossBar(text, tag.progress(this.now()), settings.barColor(), settings.barStyle());
                player.showBossBar(tag.bar);
            } else {
                // Only changes are sent to the player
                tag.bar.name(text).progress(tag.progress(this.now()));
            }
        }
    }

    private void hide(Player player, CombatTag tag) {
        this.hideTimer(player, tag);
        tag.wall.hide(player);
    }

    private void hideTimer(Player player, CombatTag tag) {
        if (tag.bar != null) {
            player.hideBossBar(tag.bar);
            tag.bar = null;
        }
        if (this.plugin.settings().actionBar()) {
            player.sendActionBar(Component.empty());
        }
    }

    /** The player left without a punishment. The timer keeps running, and shows again if they are back in time. */
    void left(Player player) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        if (tag != null) {
            this.hide(player, tag);
            tag.allowedPlace = null;
        }
    }

    /** Takes all bars and walls away, so they come back with the new settings after a reload. */
    void hideAll() {
        this.tags.forEach((id, tag) -> {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                this.hide(player, tag);
            }
        });
    }

    private TagResolver values(CombatTag tag) {
        List<UUID> opponents = tag.opponents(this.now());
        String name = opponents.isEmpty() ? "?" : name(opponents.getFirst());
        return TagResolver.resolver(
            Placeholder.unparsed("seconds", String.valueOf(tag.seconds(this.now()))),
            Placeholder.unparsed("opponent", opponents.size() < 2 ? name : name + " +" + (opponents.size() - 1)));
    }

    static String name(UUID id) {
        Player player = Bukkit.getPlayer(id);
        if (player != null) {
            return player.getName();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(id);
        return offline.getName() == null ? "?" : offline.getName();
    }

    private long now() {
        return this.clock.getAsLong();
    }
}
