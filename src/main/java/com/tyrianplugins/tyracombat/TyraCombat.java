package com.tyrianplugins.tyracombat;

import java.io.File;
import java.util.Objects;
import java.util.logging.Level;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class TyraCombat extends JavaPlugin {

    private Settings settings;
    private Messages messages;
    private CombatManager combat;
    private Areas areas;
    private Background background;

    @Override
    public void onEnable() {
        if (!this.load()) {
            this.getLogger().severe("TyraCombat is off until the file above is fixed and the server is restarted.");
            this.getServer().getPluginManager().disablePlugin(this);
            return;
        }
        this.background = new Background(this.getLogger(), this.getDataFolder().toPath().resolve("combat-logs.txt"));
        this.combat = new CombatManager(this, () -> System.nanoTime() / 1_000_000);

        this.getServer().getPluginManager().registerEvents(new FightListener(this), this);
        this.getServer().getPluginManager().registerEvents(new RestrictionListener(this), this);
        this.getServer().getPluginManager().registerEvents(new LogoutListener(this), this);
        this.getServer().getPluginManager().registerEvents(new AreaListener(this), this);
        LootListener loot = new LootListener(this);
        this.getServer().getPluginManager().registerEvents(loot, this);
        this.getServer().getScheduler().runTaskTimer(this, loot, 20, 20);
        Wand wand = new Wand(this);
        this.getServer().getPluginManager().registerEvents(wand, this);
        this.getServer().getScheduler().runTaskTimer(this, wand, 10, 10);
        this.getServer().getScheduler().runTaskTimer(this, this.combat, 5, 5);

        PluginCommand command = Objects.requireNonNull(this.getCommand("tyracombat"));
        CombatCommand executor = new CombatCommand(this, wand);
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        if (this.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new Placeholders(this).register();
        }
        // The Tyrian server core has a small combat tag of its own
        File core = new File("tyrian.yml");
        if (core.exists() && YamlConfiguration.loadConfiguration(core).getBoolean("gameplay.combat-tag.enabled")) {
            this.getLogger().warning("The combat tag in tyrian.yml is on too. Set gameplay.combat-tag.enabled to false there, or players see two timers.");
        }
    }

    @Override
    public void onDisable() {
        if (this.combat != null) {
            this.combat.hideAll();
            this.background.close();
        }
    }

    /** Reads the files again. If one has a mistake in it, the old settings stay and this returns false. */
    boolean reload() {
        this.combat.hideAll();
        return this.load();
    }

    private boolean load() {
        try {
            Settings newSettings = Settings.read(YamlFiles.load(this, "config.yml"), this.getLogger());
            Areas newAreas = Areas.load(new File(this.getDataFolder(), "areas.yml"));
            Messages newMessages = Messages.load(this, newSettings.language());
            this.areas = newAreas;
            this.messages = newMessages;
            this.settings = newSettings;
            return true;
        } catch (Exception e) {
            this.getLogger().log(Level.SEVERE, "Couldn't read the TyraCombat files: " + e.getMessage());
            return false;
        }
    }

    public Settings settings() {
        return this.settings;
    }

    public Messages messages() {
        return this.messages;
    }

    Background background() {
        return this.background;
    }

    Areas areas() {
        return this.areas;
    }

    public CombatManager combat() {
        return this.combat;
    }
}
