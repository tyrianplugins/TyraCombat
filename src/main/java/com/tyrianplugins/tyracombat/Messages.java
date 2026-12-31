package com.tyrianplugins.tyracombat;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

/** Messages from the lang folder, in each player's own language. Accepts MiniMessage and &amp; codes. */
public final class Messages {

    private static final Pattern LEGACY = Pattern.compile("&(#[0-9a-fA-F]{6}|[0-9a-fk-orA-FK-OR])");
    private static final Map<Character, String> TAGS = Map.ofEntries(
        Map.entry('0', "black"), Map.entry('1', "dark_blue"), Map.entry('2', "dark_green"), Map.entry('3', "dark_aqua"),
        Map.entry('4', "dark_red"), Map.entry('5', "dark_purple"), Map.entry('6', "gold"), Map.entry('7', "gray"),
        Map.entry('8', "dark_gray"), Map.entry('9', "blue"), Map.entry('a', "green"), Map.entry('b', "aqua"),
        Map.entry('c', "red"), Map.entry('d', "light_purple"), Map.entry('e', "yellow"), Map.entry('f', "white"),
        Map.entry('k', "obfuscated"), Map.entry('l', "bold"), Map.entry('m', "strikethrough"),
        Map.entry('n', "underlined"), Map.entry('o', "italic"));

    private final String language;
    /** By language, then by key. The & codes are already converted. */
    private final Map<String, Map<String, String>> languages;

    private Messages(String language, Map<String, Map<String, String>> languages) {
        this.language = language;
        this.languages = languages;
    }

    static Messages load(JavaPlugin plugin, String language) throws Exception {
        Map<String, Map<String, String>> languages = new HashMap<>();
        languages.put("en", texts(YamlFiles.load(plugin, "lang/en.yml")));
        languages.put("hu", texts(YamlFiles.load(plugin, "lang/hu.yml")));
        // Any other file in the folder is a language too: de.yml is used for German clients.
        File[] files = new File(plugin.getDataFolder(), "lang").listFiles((dir, name) -> name.endsWith(".yml"));
        for (File file : files == null ? new File[0] : files) {
            String name = file.getName().substring(0, file.getName().length() - 4).toLowerCase(Locale.ROOT);
            if (!languages.containsKey(name)) {
                YamlConfiguration config = new YamlConfiguration();
                config.load(file);
                languages.put(name, texts(config));
            }
        }
        if (!language.equals("auto") && !languages.containsKey(language)) {
            plugin.getLogger().warning("There is no lang/" + language + ".yml, using English.");
        }
        return new Messages(language, languages);
    }

    /** The message, or null if it is turned off with "". */
    public Component get(CommandSender viewer, String key, TagResolver... values) {
        String wanted = !this.language.equals("auto") ? this.language
            : viewer instanceof Player player ? player.locale().getLanguage() : "en";
        Map<String, String> english = this.languages.get("en");
        String text = this.languages.getOrDefault(wanted, english).get(key);
        if (text == null) {
            text = english.getOrDefault(key, key);
        }
        return text.isEmpty() ? null : MiniMessage.miniMessage().deserialize(text, values);
    }

    private static Map<String, String> texts(YamlConfiguration config) {
        Map<String, String> result = new HashMap<>();
        for (String key : config.getKeys(true)) {
            if (!config.isConfigurationSection(key)) {
                result.put(key, convert(config.getString(key, "")));
            }
        }
        return result;
    }

    public void send(CommandSender viewer, String key, TagResolver... values) {
        Component message = this.get(viewer, key, values);
        if (message != null) {
            viewer.sendMessage(message);
        }
    }

    /** Turns &amp;c, &amp;l and &amp;#ff0000 into MiniMessage tags. Like in the game, a color also ends bold and the rest. */
    static String convert(String text) {
        Matcher matcher = LEGACY.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String code = matcher.group(1).toLowerCase(Locale.ROOT);
            String tag;
            if (code.startsWith("#")) {
                tag = "<reset><" + code + ">";
            } else if (code.equals("r")) {
                tag = "<reset>";
            } else {
                char c = code.charAt(0);
                tag = (c >= 'k' ? "" : "<reset>") + "<" + TAGS.get(c) + ">";
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(tag));
        }
        return matcher.appendTail(result).toString();
    }
}
