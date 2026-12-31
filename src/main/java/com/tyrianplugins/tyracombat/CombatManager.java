package com.tyrianplugins.tyracombat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;

/** Knows who is in combat, and shows it to them. Main thread only. */
public final class CombatManager implements Runnable {

    private static final Sound START = Sound.sound(Key.key("block.note_block.bass"), Sound.Source.MASTER, 1, 0.7f);
    private static final Sound END = Sound.sound(Key.key("block.note_block.pling"), Sound.Source.MASTER, 0.6f, 1.6f);

    private final TyraCombat plugin;
    private final LongSupplier clock;
    private final Map<UUID, CombatTag> tags = new HashMap<>();

    CombatManager(TyraCombat plugin, LongSupplier clock) {
        this.plugin = plugin;
        this.clock = clock;
    }

    /** Creative, spectator, dead and bypassing players, and everyone in an ignored world, can't be in combat. */
    public boolean canFight(Player player) {
        Set<String> ignored = this.plugin.settings().ignoredWorlds();
        return (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE)
            && !player.isDead()
            && (ignored.isEmpty() || !ignored.contains(player.getWorld().getName().toLowerCase(Locale.ROOT)))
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
        tag.hit(opponent.getUniqueId(), opponent.getName(), this.now(), this.plugin.settings().durationMillis());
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
            this.sound(player, START);
            if (this.plugin.settings().blockElytra() && player.isGliding()) {
                player.setGliding(false);
            }
            if (this.plugin.settings().blockFlight() && player.isFlying()) {
                player.setFlying(false);
            }
            tag.allowedPlace = player.getLocation();
            tag.tied = false;
        }
        tag.tied |= this.plugin.areas().inside(player.getLocation(), Area.Kind.PVP);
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
        CombatTag tag = this.tags.get(player);
        return tag == null || tag.over(this.now()) ? "" : tag.opponentText(this.now());
    }

    String latestOpponent(UUID player) {
        CombatTag tag = this.tags.get(player);
        return tag == null ? "?" : tag.latestOpponent();
    }

    /** Remembers a hit for the summary at the end. */
    void addDamage(Player attacker, Player victim, double damage) {
        CombatTag tag = this.tags.get(attacker.getUniqueId());
        if (tag != null && tag.hasOpponent(victim.getUniqueId())) {
            tag.addDamage(victim.getUniqueId(), damage);
        }
    }

    /** Tells both players how the fight went. Has to run before their combat ends. */
    void summary(Player winner, Player loser) {
        CombatTag won = this.tags.get(winner.getUniqueId());
        CombatTag lost = this.tags.get(loser.getUniqueId());
        if (!this.plugin.settings().summary() || winner.equals(loser) || won == null || lost == null || !won.hasOpponent(loser.getUniqueId())) {
            return;
        }
        this.summary(winner, "combat.summary-won", loser, won.damageTo(loser.getUniqueId()), lost.damageTo(winner.getUniqueId()), winner.getHealth());
        this.summary(loser, "combat.summary-lost", winner, lost.damageTo(winner.getUniqueId()), won.damageTo(loser.getUniqueId()), winner.getHealth());
    }

    private void summary(Player player, String key, Player opponent, CombatTag.Damage dealt, CombatTag.Damage taken, double health) {
        this.plugin.messages().send(player, key,
            Placeholder.unparsed("opponent", opponent.getName()),
            Placeholder.unparsed("dealt", hearts(player, dealt.total)),
            Placeholder.unparsed("hits", String.valueOf(dealt.hits)),
            Placeholder.unparsed("taken", hearts(player, taken.total)),
            Placeholder.unparsed("health", hearts(player, health)));
    }

    private static String hearts(Player player, double health) {
        return String.format(player.locale(), "%.1f", health / 2);
    }

    /** Puts an item on cooldown. It ends early if the combat does. */
    void cooldown(Player player, Material item) {
        Integer ticks = this.plugin.settings().cooldowns().get(item);
        CombatTag tag = this.tags.get(player.getUniqueId());
        if (ticks != null && tag != null && !tag.over(this.now())) {
            // One tick later, because the game sets its own ender pearl cooldown after the throw
            Bukkit.getScheduler().runTask(this.plugin, () -> {
                if (this.tags.get(player.getUniqueId()) == tag) {
                    player.setCooldown(item, ticks);
                    tag.cooldowns.add(item);
                }
            });
        }
    }

    private void sound(Player player, Sound sound) {
        if (this.plugin.settings().sounds()) {
            player.playSound(sound);
        }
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
        tag.cooldowns.forEach(item -> player.setCooldown(item, 0));
        if (tell) {
            this.plugin.messages().send(player, "combat.end");
            this.sound(player, END);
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
                    tag.wall.update(player, this.plugin.areas(), tag.tied, settings.wallLook(), settings.wallDistance());
                }
            }
        }
    }

    /** Brings back whoever got over an edge without walking: in a boat, on a horse or pushed by a piston. */
    private void keepInPlace(Player player, CombatTag tag) {
        Location place = player.getLocation();
        if (tag.allowedPlace == null || this.plugin.areas().allows(tag.tied, tag.allowedPlace, place)) {
            tag.allowedPlace = place;
            tag.tied |= this.plugin.areas().inside(place, Area.Kind.PVP);
            return;
        }
        Location back = tag.allowedPlace.clone();
        back.setYaw(place.getYaw());
        back.setPitch(place.getPitch());
        player.leaveVehicle();
        player.teleport(back, TeleportCause.UNKNOWN);
        this.edgeNotice(player, place);
    }

    /** The player was teleported, and that was fine. */
    void moved(Player player, Location to) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        if (tag != null) {
            tag.allowedPlace = to.clone();
            tag.tied = this.plugin.areas().inside(to, Area.Kind.PVP);
        }
    }

    /** False if an area's edge is in the way. Always true outside combat. */
    boolean mayGo(Player player, Location from, Location to) {
        CombatTag tag = this.tags.get(player.getUniqueId());
        return tag == null || tag.over(this.now())
            || this.plugin.areas().allows(tag.tied || this.plugin.areas().inside(from, Area.Kind.PVP), from, to);
    }

    void edgeNotice(Player player, Location to) {
        this.notice(player, !this.plugin.areas().inside(to, Area.Kind.SAFE) ? "blocked.leave-pvp-area" : "blocked.enter-safe-area");
    }

    private void show(Player player, CombatTag tag) {
        Settings settings = this.plugin.settings();
        long seconds = tag.seconds(this.now());
        String opponent = tag.opponentText(this.now());
        if (seconds == tag.shownSeconds && opponent.equals(tag.shownOpponent)) {
            if (tag.bar != null) {
                tag.bar.progress(tag.progress(this.now()));
            }
            return;
        }
        tag.shownSeconds = seconds;
        tag.shownOpponent = opponent;
        TagResolver values = this.values(tag);
        String key = opponent.isEmpty() ? "combat.timer-no-opponent" : "combat.timer";
        Component text = this.plugin.messages().get(player, key, values);
        if (text == null) {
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
        tag.shownSeconds = -1;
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
        String opponent = tag.opponentText(this.now());
        return TagResolver.resolver(
            Placeholder.unparsed("seconds", String.valueOf(tag.seconds(this.now()))),
            Placeholder.unparsed("opponent", opponent.isEmpty() ? "?" : opponent));
    }

    long now() {
        return this.clock.getAsLong();
    }
}
