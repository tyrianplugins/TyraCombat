package com.tyrianplugins.tyracombat;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** The PvP and safe areas, kept in areas.yml. */
final class Areas {

    private final File file;
    private final Map<String, Area> areas = new TreeMap<>();

    private Areas(File file) {
        this.file = file;
    }

    static Areas load(File file) throws IOException, InvalidConfigurationException {
        Areas result = new Areas(file);
        if (!file.exists()) {
            return result;
        }
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);
        for (String name : config.getKeys(false)) {
            ConfigurationSection section = config.getConfigurationSection(name);
            List<Integer> from = section == null ? List.of() : section.getIntegerList("from");
            List<Integer> to = section == null ? List.of() : section.getIntegerList("to");
            String type = section == null ? "" : section.getString("type", "").toLowerCase(Locale.ROOT);
            if (from.size() != 3 || to.size() != 3 || section.getString("world") == null || !type.equals("pvp") && !type.equals("safe")) {
                throw new InvalidConfigurationException("areas.yml: \"" + name + "\" needs a world, a type (pvp or safe), and from and to with 3 numbers each.");
            }
            result.areas.put(name.toLowerCase(Locale.ROOT), Area.of(name.toLowerCase(Locale.ROOT), section.getString("world"),
                type.equals("pvp") ? Area.Kind.PVP : Area.Kind.SAFE, section.getBoolean("exact"),
                from.get(0), from.get(1), from.get(2), to.get(0), to.get(1), to.get(2)));
        }
        return result;
    }

    private void save() throws IOException {
        YamlConfiguration config = new YamlConfiguration();
        config.options().setHeader(List.of("Made with /combat wand and /combat area create."));
        for (Area area : this.areas.values()) {
            ConfigurationSection section = config.createSection(area.name());
            section.set("type", area.kind().name().toLowerCase(Locale.ROOT));
            section.set("world", area.world());
            section.set("from", List.of(area.minX(), area.minY(), area.minZ()));
            section.set("to", List.of(area.maxX(), area.maxY(), area.maxZ()));
            section.set("exact", area.exact());
        }
        config.save(this.file);
    }

    Collection<Area> all() {
        return this.areas.values();
    }

    Area get(String name) {
        return this.areas.get(name.toLowerCase(Locale.ROOT));
    }

    void add(Area area) throws IOException {
        this.areas.put(area.name(), area);
        this.save();
    }

    void remove(Area area) throws IOException {
        this.areas.remove(area.name());
        this.save();
    }

    boolean any(String world, Area.Kind kind) {
        for (Area area : this.areas.values()) {
            if (area.kind() == kind && area.world().equals(world)) {
                return true;
            }
        }
        return false;
    }

    boolean inside(String world, int x, int y, int z, Area.Kind kind) {
        for (Area area : this.areas.values()) {
            if (area.kind() == kind && area.world().equals(world) && area.contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    boolean inside(Location place, Area.Kind kind) {
        return this.inside(place.getWorld().getName(), place.getBlockX(), place.getBlockY(), place.getBlockZ(), kind);
    }

    /** May someone in combat go from one place to the other? */
    boolean allows(Location from, Location to) {
        return this.areas.isEmpty()
            || (!this.inside(from, Area.Kind.PVP) || this.inside(to, Area.Kind.PVP))
            && (this.inside(from, Area.Kind.SAFE) || !this.inside(to, Area.Kind.SAFE));
    }

    /** Is an edge that could stop this player close enough to show the wall? */
    boolean edgeNear(Location place, int distance) {
        for (Area area : this.areas.values()) {
            if (area.world().equals(place.getWorld().getName()) && area.edgeNear(place, distance)) {
                return true;
            }
        }
        return false;
    }
}
