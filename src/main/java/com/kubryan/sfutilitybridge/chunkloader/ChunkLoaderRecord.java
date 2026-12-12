package com.kubryan.sfutilitybridge.chunkloader;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.UUID;

/**
 * 單一座區塊加載器的持久化狀態資料模型。
 */
public final class ChunkLoaderRecord {

    private final String blockKey;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final UUID ownerUuid;
    private String ownerName;
    private final boolean advanced;
    private int radius; // 0 = 1x1, 1 = 3x3, 2 = 5x5
    private boolean enabled;
    private boolean keepLoadedOffline;
    private double fuelSeconds;

    public ChunkLoaderRecord(
            String blockKey,
            String worldName,
            int x,
            int y,
            int z,
            UUID ownerUuid,
            String ownerName,
            boolean advanced,
            int radius,
            boolean enabled,
            boolean keepLoadedOffline,
            double fuelSeconds
    ) {
        this.blockKey = blockKey;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName != null ? ownerName : "Unknown";
        this.advanced = advanced;
        this.radius = advanced ? Math.max(0, Math.min(2, radius)) : 0;
        this.enabled = enabled;
        this.keepLoadedOffline = keepLoadedOffline;
        this.fuelSeconds = Math.max(0.0, fuelSeconds);
    }

    public String getBlockKey() { return blockKey; }
    public String getWorldName() { return worldName; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }
    public int getChunkX() { return x >> 4; }
    public int getChunkZ() { return z >> 4; }
    public UUID getOwnerUuid() { return ownerUuid; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) {
        if (ownerName != null && !ownerName.isBlank()) {
            this.ownerName = ownerName;
        }
    }
    public boolean isAdvanced() { return advanced; }
    public int getRadius() { return advanced ? radius : 0; }
    public void setRadius(int radius) {
        this.radius = advanced ? Math.max(0, Math.min(2, radius)) : 0;
    }
    public int getChunkAreaCount() {
        int side = getRadius() * 2 + 1;
        return side * side;
    }
    public String getRangeLabel() {
        int side = getRadius() * 2 + 1;
        return side + "×" + side + " (" + (side * side) + " 區塊)";
    }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isKeepLoadedOffline() { return keepLoadedOffline; }
    public void setKeepLoadedOffline(boolean keepLoadedOffline) { this.keepLoadedOffline = keepLoadedOffline; }
    public double getFuelSeconds() { return fuelSeconds; }
    public void setFuelSeconds(double fuelSeconds) { this.fuelSeconds = Math.max(0.0, fuelSeconds); }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z);
    }

    public ChunkLoaderRecord copy() {
        return new ChunkLoaderRecord(
                blockKey, worldName, x, y, z,
                ownerUuid, ownerName, advanced, radius,
                enabled, keepLoadedOffline, fuelSeconds
        );
    }

    public static String makeBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + "," + y + "," + z;
    }
}
