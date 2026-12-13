package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * 單座自動化農牧擴充機器的持久化狀態（支援工具槽、9 格耗材輸入槽、9 格產物輸出槽與經驗儲槽）。
 */
public final class AgroMachineRecord {

    public static final int INPUT_SLOT_COUNT = 9;
    public static final int OUTPUT_SLOT_COUNT = 9;
    public static final int MAX_STORED_EXP = 100_000;

    private final String blockKey;
    private final AgroMachineType type;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final UUID ownerUuid;
    private String ownerName;

    private boolean enabled;
    /** 依機器類型而定的額外開關（例如農田管理器：true = 不收種子） */
    private boolean optionFlag;
    private int storedExp;

    private ItemStack tool;
    private final ItemStack[] inputSlots = new ItemStack[INPUT_SLOT_COUNT];
    private final ItemStack[] outputSlots = new ItemStack[OUTPUT_SLOT_COUNT];

    /** 執行期冷卻計數（不需落盤） */
    private transient int tickCooldown;

    public AgroMachineRecord(
            String blockKey,
            AgroMachineType type,
            String worldName,
            int x,
            int y,
            int z,
            UUID ownerUuid,
            String ownerName,
            boolean enabled,
            boolean optionFlag,
            int storedExp
    ) {
        this.blockKey = blockKey;
        this.type = type;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName != null ? ownerName : "Unknown";
        this.enabled = enabled;
        this.optionFlag = optionFlag;
        this.storedExp = Math.clamp(storedExp, 0, MAX_STORED_EXP);
    }

    public String getBlockKey() { return blockKey; }
    public AgroMachineType getType() { return type; }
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
    public boolean isOptionFlag() { return optionFlag; }
    public void setOptionFlag(boolean optionFlag) { this.optionFlag = optionFlag; }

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

    public ItemStack getTool() { return tool; }
    public void setTool(ItemStack tool) { this.tool = (tool == null || tool.getType().isAir()) ? null : tool; }
    public ItemStack[] getInputSlots() { return inputSlots; }
    public ItemStack[] getOutputSlots() { return outputSlots; }

    public int getTickCooldown() { return tickCooldown; }
    public void setTickCooldown(int tickCooldown) { this.tickCooldown = Math.max(0, tickCooldown); }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z);
    }

    public AgroMachineRecord deepCopy() {
        AgroMachineRecord copy = new AgroMachineRecord(
                blockKey, type, worldName, x, y, z, ownerUuid, ownerName,
                enabled, optionFlag, storedExp
        );
        copy.tool = (tool != null) ? tool.clone() : null;
        for (int i = 0; i < INPUT_SLOT_COUNT; i++) {
            copy.inputSlots[i] = (inputSlots[i] != null) ? inputSlots[i].clone() : null;
        }
        for (int i = 0; i < OUTPUT_SLOT_COUNT; i++) {
            copy.outputSlots[i] = (outputSlots[i] != null) ? outputSlots[i].clone() : null;
        }
        return copy;
    }

    public static String makeBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + "," + y + "," + z;
    }
}
