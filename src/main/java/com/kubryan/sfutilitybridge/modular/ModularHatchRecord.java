package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 模塊化倉室（輸入倉／輸出倉／能源倉／並行倉／流體觸媒倉）實例紀錄：
 * <ul>
 *     <li>倉室本身零獨立 Tick 排程，全數由所屬控制器統一掃描與結算。</li>
 *     <li>透過 {@link #boundControllerKey} 實作嚴格單主獨占鎖，杜絕兩座機台共用同一面牆倉室刷物。</li>
 * </ul>
 */
public final class ModularHatchRecord {

    private final String blockKey;
    private final String worldName;
    private final int x;
    private final int y;
    private final int z;
    private final HatchKind kind;
    private final HatchTier tier;
    private final UUID ownerUuid;
    private final String ownerName;

    private final ItemStack[] itemSlots;
    private FluidType fluidType = FluidType.EMPTY;
    private int fluidAmountMb = 0;
    private boolean autoTransfer = true;

    /** 執行期單主綁定鎖（控制器 blockKey；粉碎磨坊接軌時前綴為 {@code "crusher:"}） */
    private volatile @Nullable String boundControllerKey;
    private volatile boolean dirty = false;

    public ModularHatchRecord(
            String worldName,
            int x,
            int y,
            int z,
            HatchKind kind,
            HatchTier tier,
            UUID ownerUuid,
            String ownerName
    ) {
        this.blockKey = ModularModels.blockKey(worldName, x, y, z);
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.kind = kind;
        this.tier = tier;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName != null ? ownerName : "Unknown";
        int slotCount = switch (kind) {
            case INPUT_BUS, OUTPUT_BUS -> tier.busSlots();
            case FLUID_HATCH -> tier.catalystSlots();
            case ME_INPUT_HATCH, ME_OUTPUT_HATCH -> 9;
            case ENERGY_HATCH, PARALLEL_HATCH, ME_PATTERN_HATCH -> 0;
        };
        this.itemSlots = new ItemStack[slotCount];
    }

    public String blockKey() { return blockKey; }
    public String worldName() { return worldName; }
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public HatchKind kind() { return kind; }
    public HatchTier tier() { return tier; }
    public UUID ownerUuid() { return ownerUuid; }
    public String ownerName() { return ownerName; }
    public String slimefunId() { return ModularModels.hatchIdOf(kind, tier); }

    public ItemStack[] itemSlots() { return itemSlots; }

    public FluidType fluidType() { return fluidType; }
    public int fluidAmountMb() { return fluidAmountMb; }
    public int fluidCapacityMb() { return kind == HatchKind.FLUID_HATCH ? tier.fluidCapacityMb() : 0; }

    public void restoreFluid(FluidType type, int amountMb) {
        if (type == null || type == FluidType.EMPTY || amountMb <= 0) {
            this.fluidType = FluidType.EMPTY;
            this.fluidAmountMb = 0;
        } else {
            this.fluidType = type;
            this.fluidAmountMb = Math.min(fluidCapacityMb(), amountMb);
        }
    }

    /**
     * 嘗試灌入流體（不可混液；空槽自動切換液種）。
     *
     * @return 實際灌入量（mB）
     */
    public int insertFluid(FluidType incoming, int amountMb) {
        if (kind != HatchKind.FLUID_HATCH || incoming == null || incoming == FluidType.EMPTY || amountMb <= 0) {
            return 0;
        }
        if (fluidAmountMb > 0 && fluidType != incoming) {
            return 0;
        }
        int cap = fluidCapacityMb();
        int space = Math.max(0, cap - fluidAmountMb);
        int added = Math.min(space, amountMb);
        if (added > 0) {
            this.fluidType = incoming;
            this.fluidAmountMb += added;
            markDirty();
        }
        return added;
    }

    /**
     * 嘗試抽取指定量流體（不足量時回傳 {@code false} 且不扣減，保持原子性）。
     */
    public boolean consumeFluid(FluidType required, int amountMb) {
        if (kind != HatchKind.FLUID_HATCH || amountMb <= 0) return true;
        if (fluidType != required || fluidAmountMb < amountMb) return false;
        this.fluidAmountMb -= amountMb;
        if (this.fluidAmountMb <= 0) {
            this.fluidAmountMb = 0;
            this.fluidType = FluidType.EMPTY;
        }
        markDirty();
        return true;
    }

    public void clearFluid() {
        this.fluidType = FluidType.EMPTY;
        this.fluidAmountMb = 0;
        markDirty();
    }

    public boolean isAutoTransfer() { return autoTransfer; }
    public void setAutoTransfer(boolean autoTransfer) {
        this.autoTransfer = autoTransfer;
        markDirty();
    }

    public @Nullable String boundControllerKey() { return boundControllerKey; }

    /**
     * 檢查此倉室是否可被指定控制器綁定（空閒或已屬同一控制器皆為 true；屬於其他控制器則為衝突）。
     */
    public boolean canBindTo(String controllerKey) {
        String current = this.boundControllerKey;
        return current == null || current.equals(controllerKey);
    }

    public void bindTo(String controllerKey) {
        this.boundControllerKey = controllerKey;
    }

    public void unbindIfMatches(String controllerKey) {
        if (controllerKey != null && controllerKey.equals(this.boundControllerKey)) {
            this.boundControllerKey = null;
        }
    }

    public void forceUnbind() {
        this.boundControllerKey = null;
    }

    public boolean isDirty() { return dirty; }
    public void markDirty() { this.dirty = true; }
    public void clearDirty() { this.dirty = false; }
}
