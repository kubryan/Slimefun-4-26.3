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
    public static final int FLAG_DESTROY_FILTER = 1;

    private final String blockKey;
    private final AgroMachineType type;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final UUID ownerUuid;
    private String ownerName;

    private boolean enabled;
    /** 依機器類型而定的主要選項開關（農田：不收種子；牧場：先殺後採；林業：true=圍欄模式 / false=預設21×21模式） */
    private boolean optionFlag;
    /** 依機器類型而定的擴充位元旗標（林業：bit 0 = 過濾銷毀模式開關） */
    private int extraFlags;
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
        this(blockKey, type, worldName, x, y, z, ownerUuid, ownerName, enabled, optionFlag, 0, storedExp);
    }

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
            int extraFlags,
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
        this.extraFlags = extraFlags;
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

    public int getExtraFlags() { return extraFlags; }
    public void setExtraFlags(int extraFlags) { this.extraFlags = extraFlags; }

    public boolean isDestroyFilterEnabled() {
        return (extraFlags & FLAG_DESTROY_FILTER) != 0;
    }

    public void setDestroyFilterEnabled(boolean enabled) {
        if (enabled) {
            this.extraFlags |= FLAG_DESTROY_FILTER;
        } else {
            this.extraFlags &= ~FLAG_DESTROY_FILTER;
        }
    }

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
                enabled, optionFlag, extraFlags, storedExp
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

    /**
     * 純離線可測之過濾銷毀比對邏輯：
     * <ul>
     *     <li>任一方帶有 Slimefun ID 時，嚴格比對相同 Slimefun ID（防止同底材的原版樹苗誤殺黏液果樹苗）。</li>
     *     <li>雙方皆為原版物品時，比對原版 {@link org.bukkit.Material}。</li>
     * </ul>
     */
    public static boolean matchesDestroyFilterKey(
            String candSfId,
            org.bukkit.Material candMat,
            String filterSfId,
            org.bukkit.Material filterMat
    ) {
        if (candSfId != null || filterSfId != null) {
            return candSfId != null && candSfId.equalsIgnoreCase(filterSfId);
        }
        return candMat != null && candMat == filterMat;
    }
}
