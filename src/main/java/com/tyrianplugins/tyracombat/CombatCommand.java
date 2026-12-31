package com.tyrianplugins.tyracombat;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

final class CombatCommand implements TabExecutor {

    private static final List<String> ADMIN = List.of("list", "tag", "untag", "wand", "area", "reload");
    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,32}");

    private final TyraCombat plugin;
    private final Wand wand;

    CombatCommand(TyraCombat plugin, Wand wand) {
        this.plugin = plugin;
        this.wand = wand;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!sender.hasPermission("tyracombat.admin") || action.isEmpty() && sender instanceof Player) {
            this.status(sender);
            return true;
        }
        switch (action) {
            case "list" -> this.list(sender);
            case "tag" -> this.tag(sender, args);
            case "untag" -> this.untag(sender, args);
            case "wand" -> this.wand(sender);
            case "area" -> this.area(sender, label, args);
            case "reload" -> this.plugin.messages().send(sender, this.plugin.reload() ? "command.reloaded" : "command.reload-failed");
            default -> this.plugin.messages().send(sender, "command.usage", Placeholder.unparsed("command", label));
        }
        return true;
    }

    private void status(CommandSender sender) {
        if (!(sender instanceof Player player) || !this.plugin.combat().inCombat(player.getUniqueId())) {
            this.plugin.messages().send(sender, "command.status-safe");
            return;
        }
        String opponent = this.plugin.combat().opponentText(player.getUniqueId());
        this.plugin.messages().send(sender, opponent.isEmpty() ? "command.status-no-opponent" : "command.status", this.values(player));
    }

    private void list(CommandSender sender) {
        List<Player> players = this.plugin.combat().inCombat();
        if (players.isEmpty()) {
            this.plugin.messages().send(sender, "command.list-empty");
            return;
        }
        this.plugin.messages().send(sender, "command.list-header", Placeholder.unparsed("count", String.valueOf(players.size())));
        for (Player player : players) {
            this.plugin.messages().send(sender, "command.list-entry", this.values(player));
        }
    }

    private void tag(CommandSender sender, String[] args) {
        Player target = this.target(sender, args);
        if (target == null) {
            return;
        }
        int seconds = (int) (this.plugin.settings().durationMillis() / 1000);
        if (args.length > 2) {
            try {
                seconds = Integer.parseInt(args[2]);
            } catch (NumberFormatException e) {
                seconds = 0;
            }
            if (seconds < 1 || seconds > 3600) {
                this.plugin.messages().send(sender, "command.bad-seconds");
                return;
            }
        }
        if (!this.plugin.combat().canFight(target)) {
            this.plugin.messages().send(sender, "command.cannot-tag", Placeholder.unparsed("player", target.getName()));
            return;
        }
        this.plugin.combat().tagManually(target, seconds);
        this.plugin.messages().send(sender, "command.tagged", this.values(target));
    }

    private void untag(CommandSender sender, String[] args) {
        Player target = this.target(sender, args);
        if (target != null) {
            boolean ended = this.plugin.combat().end(target, true);
            this.plugin.messages().send(sender, ended ? "command.untagged" : "command.not-in-combat", Placeholder.unparsed("player", target.getName()));
        }
    }

    private void wand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.plugin.messages().send(sender, "command.players-only");
            return;
        }
        this.plugin.messages().send(player, this.wand.give(player) ? "wand.given" : "wand.no-room");
    }

    private void area(CommandSender sender, String label, String[] args) {
        String action = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
        try {
            if (action.equals("list")) {
                this.listAreas(sender);
            } else if (action.equals("create") && args.length > 2) {
                this.createArea(sender, label, args);
            } else if (action.equals("redefine") && args.length > 2) {
                this.redefineArea(sender, label, args[2]);
            } else if (action.equals("delete") && args.length > 2) {
                Area area = this.plugin.areas().get(args[2]);
                if (area != null) {
                    this.plugin.areas().remove(area);
                }
                this.plugin.messages().send(sender, area == null ? "area.unknown" : "area.deleted", Placeholder.unparsed("name", args[2]));
            } else {
                this.plugin.messages().send(sender, "area.help", Placeholder.unparsed("command", label));
            }
        } catch (IOException e) {
            this.plugin.getLogger().log(Level.SEVERE, "Couldn't save areas.yml", e);
            this.plugin.messages().send(sender, "area.save-failed");
        }
    }

    private void createArea(CommandSender sender, String label, String[] args) throws IOException {
        if (!(sender instanceof Player player)) {
            this.plugin.messages().send(sender, "command.players-only");
            return;
        }
        String name = args[2].toLowerCase(Locale.ROOT);
        List<String> options = Arrays.stream(args).skip(3).map(option -> option.toLowerCase(Locale.ROOT)).toList();
        if (!List.of("pvp", "safe", "exact").containsAll(options) || options.contains("pvp") && options.contains("safe")) {
            this.plugin.messages().send(sender, "area.help", Placeholder.unparsed("command", label));
            return;
        }
        if (!NAME.matcher(name).matches()) {
            this.plugin.messages().send(sender, "area.bad-name");
            return;
        }
        if (this.plugin.areas().get(name) != null) {
            this.plugin.messages().send(sender, "area.exists", Placeholder.unparsed("name", name));
            return;
        }
        Area.Kind kind = options.contains("safe") ? Area.Kind.SAFE : Area.Kind.PVP;
        Wand.Selection selection = this.wand.selection(player);
        Area area = selection == null ? null : selection.area(name, kind, options.contains("exact"));
        if (area == null) {
            this.plugin.messages().send(sender, "area.nothing-selected", Placeholder.unparsed("command", label));
            return;
        }
        this.plugin.areas().add(area);
        this.wand.clear(player);
        this.plugin.messages().send(sender, kind == Area.Kind.PVP ? "area.created-pvp" : "area.created-safe", areaValues(area));
    }

    private void redefineArea(CommandSender sender, String label, String name) throws IOException {
        if (!(sender instanceof Player player)) {
            this.plugin.messages().send(sender, "command.players-only");
            return;
        }
        Area old = this.plugin.areas().get(name);
        if (old == null) {
            this.plugin.messages().send(sender, "area.unknown", Placeholder.unparsed("name", name));
            return;
        }
        Wand.Selection selection = this.wand.selection(player);
        Area area = selection == null ? null : selection.area(old.name(), old.kind(), old.exact());
        if (area == null) {
            this.plugin.messages().send(sender, "area.nothing-selected", Placeholder.unparsed("command", label));
            return;
        }
        this.plugin.areas().add(area);
        this.wand.clear(player);
        this.plugin.messages().send(sender, "area.redefined", areaValues(area));
    }

    private void listAreas(CommandSender sender) {
        if (this.plugin.areas().all().isEmpty()) {
            this.plugin.messages().send(sender, "area.list-empty");
            return;
        }
        for (Area area : this.plugin.areas().all()) {
            this.plugin.messages().send(sender, area.kind() == Area.Kind.PVP ? "area.list-pvp" : "area.list-safe", areaValues(area));
        }
    }

    private static TagResolver areaValues(Area area) {
        return TagResolver.resolver(
            Placeholder.unparsed("name", area.name()),
            Placeholder.unparsed("size", area.size()),
            Placeholder.unparsed("world", area.world()),
            Placeholder.unparsed("corner", area.minX() + ", " + area.minY() + ", " + area.minZ()));
    }

    private Player target(CommandSender sender, String[] args) {
        Player target = args.length < 2 ? null : Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            this.plugin.messages().send(sender, "command.no-player");
        }
        return target;
    }

    private TagResolver values(Player player) {
        String opponent = this.plugin.combat().opponentText(player.getUniqueId());
        return TagResolver.resolver(
            Placeholder.unparsed("player", player.getName()),
            Placeholder.unparsed("opponent", opponent.isEmpty() ? "-" : opponent),
            Placeholder.unparsed("seconds", String.valueOf(this.plugin.combat().seconds(player.getUniqueId()))));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("tyracombat.admin")) {
            return List.of();
        }
        Stream<String> options = switch (args.length) {
            case 1 -> ADMIN.stream();
            case 2 -> switch (args[0].toLowerCase(Locale.ROOT)) {
                case "tag" -> Bukkit.getOnlinePlayers().stream().map(Player::getName);
                case "untag" -> this.plugin.combat().inCombat().stream().map(Player::getName);
                case "area" -> Stream.of("create", "redefine", "delete", "list");
                default -> Stream.empty();
            };
            case 3 -> args[0].equalsIgnoreCase("area") && (args[1].equalsIgnoreCase("delete") || args[1].equalsIgnoreCase("redefine"))
                ? this.plugin.areas().all().stream().map(Area::name) : Stream.empty();
            case 4, 5 -> args[0].equalsIgnoreCase("area") && args[1].equalsIgnoreCase("create")
                ? Stream.of("pvp", "safe", "exact") : Stream.empty();
            default -> Stream.empty();
        };
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(option -> option.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
