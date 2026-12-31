package com.tyrianplugins.tyracombat;

import org.bukkit.Location;

/** A box of blocks. Without exact it reaches from the bottom to the top of the world. */
record Area(String name, String world, Kind kind, boolean exact, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

    enum Kind {
        /** Players in combat can't leave it. */
        PVP,
        /** Players in combat can't enter it. */
        SAFE
    }

    static Area of(String name, String world, Kind kind, boolean exact, int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Area(name, world, kind, exact, Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
            Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    /** Exact PvP areas get some room above and below: often only the floor is selected, and players jump. */
    private static final int ROOM = 5;

    private int bottom() {
        return this.kind == Kind.PVP ? this.minY - ROOM : this.minY;
    }

    private int top() {
        return this.kind == Kind.PVP ? this.maxY + ROOM : this.maxY;
    }

    boolean contains(int x, int y, int z) {
        return x >= this.minX && x <= this.maxX && z >= this.minZ && z <= this.maxZ
            && (!this.exact || y >= this.bottom() && y <= this.top());
    }

    /** Is the area this close, or closer? Also true inside it. */
    boolean near(Location place, int distance) {
        int x = place.getBlockX();
        int y = place.getBlockY();
        int z = place.getBlockZ();
        return x >= this.minX - distance && x <= this.maxX + distance && z >= this.minZ - distance && z <= this.maxZ + distance
            && (!this.exact || y >= this.bottom() - distance && y <= this.top() + distance);
    }

    /** Inside, with every edge further away than this. */
    boolean deepInside(Location place, int distance) {
        int x = place.getBlockX();
        int y = place.getBlockY();
        int z = place.getBlockZ();
        return x > this.minX + distance && x < this.maxX - distance && z > this.minZ + distance && z < this.maxZ - distance
            && (!this.exact || y > this.bottom() + distance && y < this.top() - distance);
    }

    String size() {
        return (this.maxX - this.minX + 1) + "x" + (this.exact ? (this.maxY - this.minY + 1) + "x" : "") + (this.maxZ - this.minZ + 1);
    }
}
