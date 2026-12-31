package com.tyrianplugins.tyracombat;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.Material;

/** One player's fight: when it ends, against whom, and what is shown to them. */
final class CombatTag {

    /** The name is kept, because looking up an offline player's name reads a file. */
    private record Opponent(String name, long until) {
    }

    /** What this player did to one opponent. */
    static final class Damage {
        double total;
        int hits;
    }

    /** Who they fight, the latest opponent last. */
    private final LinkedHashMap<UUID, Opponent> opponents = new LinkedHashMap<>();
    private final Map<UUID, Damage> damage = new HashMap<>();
    private long until;
    private long length = 1;

    final Wall wall = new Wall();
    final Set<Material> cooldowns = EnumSet.noneOf(Material.class);
    BossBar bar;
    long nextNotice;
    /** The seconds and opponent on the screen now. The text is only made again when one of them changes. */
    long shownSeconds = -1;
    String shownOpponent = "";
    /** The last place on the right side of every edge, null until the first check. */
    Location allowedPlace;
    /** Was in a PvP area during this combat, so it can't be left. Kept even in mid-air or during a glitch. */
    boolean tied;

    void hit(UUID opponent, String name, long now, long duration) {
        this.opponents.remove(opponent);
        this.opponents.put(opponent, new Opponent(name, now + duration));
        this.extend(now, duration);
    }

    void extend(long now, long duration) {
        if (now + duration >= this.until) {
            this.until = now + duration;
            this.length = duration;
        }
    }

    void addDamage(UUID opponent, double amount) {
        Damage dealt = this.damage.computeIfAbsent(opponent, id -> new Damage());
        dealt.total += amount;
        dealt.hits++;
    }

    Damage damageTo(UUID opponent) {
        return this.damage.getOrDefault(opponent, new Damage());
    }

    /** Returns true if that was the last opponent, so the fight is over. */
    boolean removeOpponent(UUID opponent) {
        if (this.opponents.remove(opponent) == null) {
            return false;
        }
        this.damage.remove(opponent);
        this.until = this.opponents.values().stream().mapToLong(Opponent::until).max().orElse(0);
        return this.opponents.isEmpty();
    }

    boolean hasOpponent(UUID opponent) {
        return this.opponents.containsKey(opponent);
    }

    /** Current opponents, the latest one first. */
    List<UUID> opponents(long now) {
        List<UUID> result = new ArrayList<>();
        this.opponents.forEach((id, opponent) -> {
            if (opponent.until > now) {
                result.addFirst(id);
            }
        });
        return result;
    }

    /** "Steve", or "Steve +2" when fighting more players. Empty if there is no opponent. */
    String opponentText(long now) {
        String latest = "";
        int count = 0;
        for (Opponent opponent : this.opponents.values()) {
            if (opponent.until > now) {
                latest = opponent.name;
                count++;
            }
        }
        return count < 2 ? latest : latest + " +" + (count - 1);
    }

    String latestOpponent() {
        return this.opponents.isEmpty() ? "?" : this.opponents.lastEntry().getValue().name;
    }

    boolean over(long now) {
        return this.until <= now;
    }

    /** Remaining seconds, rounded up, so it never shows 0 while still in combat. */
    long seconds(long now) {
        return Math.max(0, (this.until - now + 999) / 1000);
    }

    float progress(long now) {
        return Math.clamp((float) (this.until - now) / this.length, 0f, 1f);
    }
}
