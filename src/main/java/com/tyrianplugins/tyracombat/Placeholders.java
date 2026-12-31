package com.tyrianplugins.tyracombat;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %tyracombat_...% for PlaceholderAPI. */
final class Placeholders extends PlaceholderExpansion {

    private final TyraCombat plugin;

    Placeholders(TyraCombat plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "tyracombat";
    }

    @Override
    public String getAuthor() {
        return "Tyrian Plugins";
    }

    @Override
    public String getVersion() {
        return this.plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String name) {
        if (player == null) {
            return "";
        }
        CombatManager combat = this.plugin.combat();
        return switch (name) {
            case "in_combat" -> combat.inCombat(player.getUniqueId()) ? "yes" : "no";
            case "seconds" -> String.valueOf(combat.seconds(player.getUniqueId()));
            case "opponent" -> combat.opponentText(player.getUniqueId());
            default -> null;
        };
    }
}
