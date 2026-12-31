package com.tyrianplugins.tyracombat;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.player.PlayerQuitEvent.QuitReason;

/** Everything from config.yml, read once per reload. */
public record Settings(
    String language,
    long durationMillis,
    boolean endOnOpponentDeath,
    Set<String> ignoredWorlds,
    boolean pets,
    boolean harmfulPotions,
    boolean bedsAndAnchors,
    boolean bossBar,
    boolean actionBar,
    BossBar.Color barColor,
    BossBar.Overlay barStyle,
    Set<QuitReason> punishedReasons,
    boolean kill,
    boolean lightning,
    boolean broadcast,
    boolean logFile,
    List<String> consoleCommands,
    boolean commandsAllowMode,
    List<String> commands,
    boolean blockElytra,
    boolean blockFlight,
    boolean blockRiptide,
    boolean blockPearls,
    boolean blockChorus,
    boolean blockTeleports,
    double teleportDistance,
    boolean wall,
    Material wallBlock,
    int wallDistance,
    boolean safeAreasNoPvp,
    boolean pvpAreasOnly
) {

    public static Settings read(FileConfiguration config, Logger log) {
        Set<QuitReason> reasons = EnumSet.noneOf(QuitReason.class);
        if (config.getBoolean("logout.punish.disconnect")) {
            reasons.add(QuitReason.DISCONNECTED);
        }
        if (config.getBoolean("logout.punish.timeout")) {
            reasons.add(QuitReason.TIMED_OUT);
        }
        if (config.getBoolean("logout.punish.connection-error")) {
            reasons.add(QuitReason.ERRONEOUS_STATE);
        }
        if (config.getBoolean("logout.punish.kick")) {
            reasons.add(QuitReason.KICKED);
        }

        int seconds = config.getInt("combat.seconds");
        if (seconds < 1) {
            log.warning("config.yml: combat.seconds must be at least 1, using 15.");
            seconds = 15;
        }
        String display = choice(config, log, "display.type", "bossbar", List.of("bossbar", "actionbar", "both", "none"));
        String mode = choice(config, log, "restrictions.commands.mode", "block", List.of("block", "allow"));

        return new Settings(
            config.getString("language", "auto").toLowerCase(Locale.ROOT),
            seconds * 1000L,
            config.getBoolean("combat.end-when-opponent-dies"),
            lower(config.getStringList("combat.ignored-worlds")).stream().collect(Collectors.toUnmodifiableSet()),
            config.getBoolean("combat.tag-from.pets"),
            config.getBoolean("combat.tag-from.harmful-potions"),
            config.getBoolean("combat.tag-from.beds-and-anchors"),
            display.equals("bossbar") || display.equals("both"),
            display.equals("actionbar") || display.equals("both"),
            constant(config, log, "display.bossbar-color", BossBar.Color.class, BossBar.Color.RED),
            constant(config, log, "display.bossbar-style", BossBar.Overlay.class, BossBar.Overlay.PROGRESS),
            reasons,
            config.getBoolean("logout.kill"),
            config.getBoolean("logout.lightning"),
            config.getBoolean("logout.broadcast"),
            config.getBoolean("logout.log-to-file"),
            List.copyOf(config.getStringList("logout.console-commands")),
            mode.equals("allow"),
            lower(config.getStringList("restrictions.commands.list")).stream()
                .map(entry -> entry.startsWith("/") ? entry.substring(1) : entry)
                .filter(entry -> !entry.isEmpty())
                .toList(),
            config.getBoolean("restrictions.elytra"),
            config.getBoolean("restrictions.flight"),
            config.getBoolean("restrictions.riptide"),
            config.getBoolean("restrictions.ender-pearl"),
            config.getBoolean("restrictions.chorus-fruit"),
            config.getBoolean("restrictions.teleport.block"),
            Math.max(0, config.getDouble("restrictions.teleport.min-distance")),
            config.getBoolean("areas.wall.show"),
            block(config, log),
            Math.clamp(config.getInt("areas.wall.distance"), 2, 10),
            config.getBoolean("areas.no-pvp-in-safe-areas"),
            config.getBoolean("areas.pvp-only-in-pvp-areas")
        );
    }

    private static Material block(FileConfiguration config, Logger log) {
        String name = config.getString("areas.wall.block", "red_wool");
        Material material = Material.matchMaterial(name);
        if (material == null || !material.isBlock() || !material.isSolid()) {
            log.warning("config.yml: areas.wall.block can't be \"" + name + "\", using red_wool.");
            return Material.RED_WOOL;
        }
        return material;
    }

    private static List<String> lower(List<String> list) {
        return list.stream().map(entry -> entry.trim().toLowerCase(Locale.ROOT)).toList();
    }

    private static String choice(FileConfiguration config, Logger log, String path, String fallback, List<String> allowed) {
        String value = config.getString(path, fallback).toLowerCase(Locale.ROOT);
        if (allowed.contains(value)) {
            return value;
        }
        log.warning("config.yml: " + path + " can't be \"" + value + "\", using " + fallback + ". Possible: " + String.join(", ", allowed));
        return fallback;
    }

    private static <E extends Enum<E>> E constant(FileConfiguration config, Logger log, String path, Class<E> type, E fallback) {
        List<String> names = java.util.Arrays.stream(type.getEnumConstants()).map(e -> e.name().toLowerCase(Locale.ROOT)).toList();
        String value = choice(config, log, path, fallback.name().toLowerCase(Locale.ROOT), names);
        return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
    }
}
