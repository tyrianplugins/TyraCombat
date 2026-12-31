package com.tyrianplugins.tyracombat;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/** Loads yml files that also ship inside the jar, and adds settings that a newer version brought. */
final class YamlFiles {

    private YamlFiles() {
    }

    static YamlConfiguration load(JavaPlugin plugin, String name) throws IOException, InvalidConfigurationException {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);

        YamlConfiguration defaults = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(plugin.getResource(name), name), StandardCharsets.UTF_8)) {
            defaults.load(reader);
        }
        if (addMissing(config, defaults)) {
            config.save(file);
        }
        return config;
    }

    static boolean addMissing(YamlConfiguration config, YamlConfiguration defaults) {
        boolean changed = false;
        for (String key : defaults.getKeys(true)) {
            if (config.contains(key)) {
                continue;
            }
            if (defaults.isConfigurationSection(key)) {
                config.createSection(key);
            } else {
                config.set(key, defaults.get(key));
            }
            config.setComments(key, defaults.getComments(key));
            changed = true;
        }
        return changed;
    }
}
