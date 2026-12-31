package com.tyrianplugins.tyracombat;

import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;

/**
 * The wall at the edge of an area. Only its player sees it, and nothing in the world changes: the blocks are only sent
 * to the player, around where they are, and taken back when they walk away.
 */
final class Wall {

    /** From below the feet to well above the head, so nobody can jump on top of it. */
    private static final int BELOW = 1;
    private static final int ABOVE = 4;
    /** Clicking a shown block makes the real one appear, so the whole wall is sent again this often. */
    private static final int RESEND_EVERY = 4;

    private World world;
    private Set<BlockPosition> shown = new HashSet<>();
    private int updates;
    // Where the wall was last worked out for, to skip that while the player stands still
    private int x;
    private int y;
    private int z;
    private Areas areas;
    private int version;
    private boolean tied;

    void update(Player player, Areas areas, boolean tied, BlockData look, int distance) {
        Location place = player.getLocation();
        if (!place.getWorld().equals(this.world)) {
            // The old world's blocks are gone from the player's game anyway
            this.shown.clear();
            this.world = place.getWorld();
            this.areas = null;
        }
        boolean all = ++this.updates % RESEND_EVERY == 0;
        if (!all && areas == this.areas && tied == this.tied && areas.version() == this.version
            && place.getBlockX() == this.x && place.getBlockY() == this.y && place.getBlockZ() == this.z) {
            return;
        }
        this.areas = areas;
        this.tied = tied;
        this.version = areas.version();
        this.x = place.getBlockX();
        this.y = place.getBlockY();
        this.z = place.getBlockZ();
        List<Area> near = areas.near(place, distance);
        Set<BlockPosition> wanted = near.isEmpty() ? Set.of() : positions(place, near, tied, distance);
        if (wanted.isEmpty() && this.shown.isEmpty()) {
            return;
        }
        Map<BlockPosition, BlockData> changes = new HashMap<>();
        for (BlockPosition position : this.shown) {
            if (!wanted.contains(position)) {
                this.restore(position, changes);
            }
        }
        for (BlockPosition position : wanted) {
            if (all || !this.shown.contains(position)) {
                changes.put(position, look);
            }
        }
        this.shown = new HashSet<>(wanted);
        if (!changes.isEmpty()) {
            player.sendMultiBlockChange(changes);
        }
    }

    void hide(Player player) {
        if (!this.shown.isEmpty() && player.getWorld().equals(this.world)) {
            Map<BlockPosition, BlockData> changes = new HashMap<>();
            this.shown.forEach(position -> this.restore(position, changes));
            if (!changes.isEmpty()) {
                player.sendMultiBlockChange(changes);
            }
        }
        this.shown.clear();
        this.areas = null;
    }

    private void restore(BlockPosition position, Map<BlockPosition, BlockData> changes) {
        // An unloaded chunk is sent fresh when the player comes back
        if (this.world.isChunkLoaded(position.blockX() >> 4, position.blockZ() >> 4)) {
            changes.put(position, this.world.getBlockData(position.blockX(), position.blockY(), position.blockZ()));
        }
    }

    /** The first blocks on the forbidden side. Real walls and floors stay as they are. */
    private static Set<BlockPosition> positions(Location place, List<Area> areas, boolean tied, int distance) {
        World world = place.getWorld();
        int px = place.getBlockX();
        int py = place.getBlockY();
        int pz = place.getBlockZ();
        boolean inSafe = Areas.inside(areas, px, py, pz, Area.Kind.SAFE);
        int size = 2 * distance + 3;
        int height = BELOW + ABOVE + 3;

        // One block more in every direction, to see which blocks are next to an allowed one
        boolean[][][] allowed = new boolean[size][height][size];
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < height; y++) {
                for (int z = 0; z < size; z++) {
                    int bx = px + x - distance - 1;
                    int by = py + y - BELOW - 1;
                    int bz = pz + z - distance - 1;
                    allowed[x][y][z] = (!tied || Areas.inside(areas, bx, by, bz, Area.Kind.PVP))
                        && (inSafe || !Areas.inside(areas, bx, by, bz, Area.Kind.SAFE));
                }
            }
        }
        Set<BlockPosition> result = new HashSet<>();
        for (int x = 1; x < size - 1; x++) {
            for (int y = 1; y < height - 1; y++) {
                for (int z = 1; z < size - 1; z++) {
                    if (allowed[x][y][z] || !(allowed[x - 1][y][z] || allowed[x + 1][y][z] || allowed[x][y][z - 1]
                        || allowed[x][y][z + 1] || allowed[x][y - 1][z] || allowed[x][y + 1][z])) {
                        continue;
                    }
                    int bx = px + x - distance - 1;
                    int by = py + y - BELOW - 1;
                    int bz = pz + z - distance - 1;
                    if (by < world.getMinHeight() || by >= world.getMaxHeight() || !world.isChunkLoaded(bx >> 4, bz >> 4)) {
                        continue;
                    }
                    Block block = world.getBlockAt(bx, by, bz);
                    if (block.isPassable()) {
                        result.add(Position.block(bx, by, bz));
                    }
                }
            }
        }
        return result;
    }
}
