package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * 單座農場管理器的持久化狀態模型（含設定、武器裝備槽、9 格食物槽與 9 格戰利品槽）。
 */
public final class FarmManagerRecord {

    public static final int FOOD_SLOT_COUNT = 9;
    public static final int LOOT_SLOT_COUNT = 9;
    public static final int MAX_STORED_EXP = 100_000;

    private final String blockKey;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final UUID ownerUuid;
    private String ownerName;

    private boolean enabled;
    private boolean autoBreedEnabled;
    private boolean autoCullEnabled;
    private int maxAdultsPerType;
    private int storedExp;

    private ItemStack weapon;
    private final ItemStack[] foodSlots = new ItemStack[FOOD_SLOT_COUNT];
    private final ItemStack[] lootSlots = new ItemStack[LOOT_SLOT_COUNT];

    public FarmManagerRecord(
            String blockKey,
            String worldName,
            int x,
            int y,
            int z,
            UUID ownerUuid,
            String ownerName,
            boolean enabled,
            boolean autoBreedEnabled,
            boolean autoCullEnabled,
            int maxAdultsPerType
    ) {
        this.blockKey = blockKey;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName != null ? ownerName : "Unknown";
        this.enabled = enabled;
        this.autoBreedEnabled = autoBreedEnabled;
        this.autoCullEnabled = autoCullEnabled;
        this.maxAdultsPerType = Math.clamp(maxAdultsPerType, 2, 64);
    }

    public String getBlockKey() { return blockKey; }
    public String getWorldName() { return worldName; }
    public int getX() { return x; }
    public int getY() { return y; }
    public int getZ() { return z; }
    public UUID getOwnerUuid() { return ownerUuid; }
    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) {
        if (ownerName != null && !ownerName.isBlank()) {
            this.ownerName = ownerName;
        }
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isAutoBreedEnabled() { return autoBreedEnabled; }
    public void setAutoBreedEnabled(boolean autoBreedEnabled) { this.autoBreedEnabled = autoBreedEnabled; }
    public boolean isAutoCullEnabled() { return autoCullEnabled; }
    public void setAutoCullEnabled(boolean autoCullEnabled) { this.autoCullEnabled = autoCullEnabled; }
    public int getMaxAdultsPerType() { return maxAdultsPerType; }
    public void setMaxAdultsPerType(int maxAdultsPerType) { this.maxAdultsPerType = Math.clamp(maxAdultsPerType, 2, 64); }

    public int getStoredExp() { return storedExp; }
    public void setStoredExp(int storedExp) { this.storedExp = Math.clamp(storedExp, 0, MAX_STORED_EXP); }
    public int addStoredExp(int delta) {
        if (delta <= 0) return 0;
        int before = this.storedExp;
        this.storedExp = Math.min(MAX_STORED_EXP, this.storedExp + delta);
        return this.storedExp - before;
    }
    public int takeAllStoredExp() {
        int taken = this.storedExp;
        this.storedExp = 0;
        return taken;
    }

    public ItemStack getWeapon() { return weapon; }
    public void setWeapon(ItemStack weapon) { this.weapon = (weapon == null || weapon.getType().isAir()) ? null : weapon; }

    public ItemStack[] getFoodSlots() { return foodSlots; }
    public ItemStack[] getLootSlots() { return lootSlots; }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z);
    }

    public FarmManagerRecord deepCopy() {
        FarmManagerRecord copy = new FarmManagerRecord(
                blockKey, worldName, x, y, z, ownerUuid, ownerName,
                enabled, autoBreedEnabled, autoCullEnabled, maxAdultsPerType
        );
        copy.storedExp = this.storedExp;
        copy.weapon = (weapon != null) ? weapon.clone() : null;
        for (int i = 0; i < FOOD_SLOT_COUNT; i++) {
            copy.foodSlots[i] = (foodSlots[i] != null) ? foodSlots[i].clone() : null;
        }
        for (int i = 0; i < LOOT_SLOT_COUNT; i++) {
            copy.lootSlots[i] = (lootSlots[i] != null) ? lootSlots[i].clone() : null;
        }
        return copy;
    }

    public static String makeBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + "," + y + "," + z;
    }
}
