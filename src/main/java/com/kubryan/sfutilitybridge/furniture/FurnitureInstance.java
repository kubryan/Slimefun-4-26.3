package com.kubryan.sfutilitybridge.furniture;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 已放置於世界中的單件傢俱執行期與持久化狀態。
 */
public final class FurnitureInstance {

    /** 不可變方塊座標鍵（避免直接持有 Bukkit World 參考）。 */
    public record BlockKey(String world, int x, int y, int z) {
        public String chunkKey() {
            return world + ":" + (x >> 4) + ":" + (z >> 4);
        }

        public String serialized() {
            return world + "," + x + "," + y + "," + z;
        }
    }

    /** 展示格／花盆中單一已擺放物品的序列化狀態。 */
    public record DisplaySlotEntry(String itemBase64, boolean flatPose) {
    }

    private final UUID instanceId;
    private final BlockKey anchor;
    private final String definitionId;
    private final UUID ownerUuid;

    private float yawDegrees;
    private float offsetX;
    private float offsetY;
    private float offsetZ;
    private FurnitureWoodType woodType;
    private FurnitureDyeColor dyeColor;
    private boolean active;
    private String musicTrackId;
    private int musicRadius;
    private final Map<Integer, DisplaySlotEntry> displayItems = new LinkedHashMap<>();
    private List<BlockKey> occupiedCells = List.of();
    private BlockKey lightCell;
    private long updatedAt;

    public FurnitureInstance(
            UUID instanceId,
            BlockKey anchor,
            String definitionId,
            UUID ownerUuid,
            float yawDegrees,
            float offsetX,
            float offsetY,
            float offsetZ,
            FurnitureWoodType woodType,
            FurnitureDyeColor dyeColor,
            boolean active,
            String musicTrackId,
            int musicRadius,
            Map<Integer, DisplaySlotEntry> initialDisplayItems,
            long updatedAt
    ) {
        this.instanceId = Objects.requireNonNull(instanceId, "instanceId");
        this.anchor = Objects.requireNonNull(anchor, "anchor");
        this.definitionId = Objects.requireNonNull(definitionId, "definitionId");
        this.ownerUuid = Objects.requireNonNull(ownerUuid, "ownerUuid");
        this.yawDegrees = FurniturePolicy.normalizeYaw(yawDegrees);
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
        this.woodType = woodType != null ? woodType : FurnitureWoodType.OAK;
        this.dyeColor = dyeColor != null ? dyeColor : FurnitureDyeColor.WHITE;
        this.active = active;
        this.musicTrackId = musicTrackId;
        this.musicRadius = Math.max(4, Math.min(32, musicRadius));
        if (initialDisplayItems != null && !initialDisplayItems.isEmpty()) {
            this.displayItems.putAll(initialDisplayItems);
        }
        this.updatedAt = updatedAt > 0L ? updatedAt : System.currentTimeMillis();
    }

    public UUID instanceId() {
        return instanceId;
    }

    public BlockKey anchor() {
        return anchor;
    }

    public String definitionId() {
        return definitionId;
    }

    public UUID ownerUuid() {
        return ownerUuid;
    }

    public float yawDegrees() {
        return yawDegrees;
    }

    public void setYawDegrees(float yawDegrees) {
        this.yawDegrees = FurniturePolicy.normalizeYaw(yawDegrees);
        touch();
    }

    public float offsetX() {
        return offsetX;
    }

    public float offsetY() {
        return offsetY;
    }

    public float offsetZ() {
        return offsetZ;
    }

    public void setOffsets(float offsetX, float offsetY, float offsetZ) {
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
        touch();
    }

    public FurnitureWoodType woodType() {
        return woodType;
    }

    public void setWoodType(FurnitureWoodType woodType) {
        if (woodType != null) {
            this.woodType = woodType;
            touch();
        }
    }

    public FurnitureDyeColor dyeColor() {
        return dyeColor;
    }

    public void setDyeColor(FurnitureDyeColor dyeColor) {
        if (dyeColor != null) {
            this.dyeColor = dyeColor;
            touch();
        }
    }

    public boolean active() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
        touch();
    }

    public String musicTrackId() {
        return musicTrackId;
    }

    public void setMusicTrackId(String musicTrackId) {
        this.musicTrackId = (musicTrackId == null || musicTrackId.isBlank()) ? null : musicTrackId.trim();
        touch();
    }

    public int musicRadius() {
        return musicRadius;
    }

    public void setMusicRadius(int musicRadius) {
        this.musicRadius = Math.max(4, Math.min(32, musicRadius));
        touch();
    }

    public Map<Integer, DisplaySlotEntry> displayItemsView() {
        return Collections.unmodifiableMap(displayItems);
    }

    public DisplaySlotEntry getDisplayItem(int slotIndex) {
        return displayItems.get(slotIndex);
    }

    public void putDisplayItem(int slotIndex, DisplaySlotEntry entry) {
        if (entry == null || entry.itemBase64() == null || entry.itemBase64().isBlank()) {
            displayItems.remove(slotIndex);
        } else {
            displayItems.put(slotIndex, entry);
        }
        touch();
    }

    public DisplaySlotEntry removeDisplayItem(int slotIndex) {
        DisplaySlotEntry removed = displayItems.remove(slotIndex);
        if (removed != null) {
            touch();
        }
        return removed;
    }

    public List<BlockKey> occupiedCells() {
        return occupiedCells;
    }

    public void setOccupiedCells(List<BlockKey> occupiedCells) {
        this.occupiedCells = occupiedCells == null ? List.of() : List.copyOf(occupiedCells);
    }

    public BlockKey lightCell() {
        return lightCell;
    }

    public void setLightCell(BlockKey lightCell) {
        this.lightCell = lightCell;
    }

    public long updatedAt() {
        return updatedAt;
    }

    private void touch() {
        this.updatedAt = System.currentTimeMillis();
    }
}
