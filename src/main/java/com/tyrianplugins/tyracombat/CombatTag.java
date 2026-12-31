package com.tyrianplugins.tyracombat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;

/** One player's fight: when it ends, and against whom. */
final class CombatTag {

    /** Who they fight and until when, the latest opponent last. */
    private final Map<UUID, Long> opponents = new LinkedHashMap<>();
    private long until;
    private long length = 1;

    BossBar bar;
    long nextNotice;
    final Wall wall = new Wall();
    /** The last place on the right side of every edge, null until the first check. */
    Location allowedPlace;

    void hit(UUID opponent, long now, long duration) {
        this.opponents.remove(opponent);
        this.opponents.put(opponent, now + duration);
        this.extend(now, duration);
    }

    void extend(long now, long duration) {
        if (now + duration >= this.until) {
            this.until = now + duration;
            this.length = duration;
        }
    }

    /** Returns true if that was the last opponent, so the fight is over. */
    boolean removeOpponent(UUID opponent) {
        if (this.opponents.remove(opponent) == null) {
            return false;
        }
        this.until = this.opponents.values().stream().mapToLong(Long::longValue).max().orElse(0);
        return this.opponents.isEmpty();
    }

    boolean hasOpponent(UUID opponent) {
        return this.opponents.containsKey(opponent);
    }

    /** Opponents of the last few seconds, the latest one first. */
    List<UUID> opponents(long now) {
        List<UUID> result = new ArrayList<>();
        this.opponents.forEach((id, end) -> {
            if (end > now) {
                result.addFirst(id);
            }
        });
        return result;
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
