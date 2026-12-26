package com.kubryan.sfutilitybridge.chunkdestroyer;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 區塊破壞器（Chunk Destroyer）核心資料模型與純邏輯演算（100% 可離線單元測試）：
 * <ul>
 *     <li>1×1 區塊（16×16）逐格由上而下掃描遊標（X/Y/Z 精準斷點）。</li>
 *     <li>5×5×4 機器本體與正下方安全承重基座防自毀邊界判定。</li>
 *     <li>不可破壞方塊黑名單、精準採礦預設礦石清單、基礎大宗雜物清單與邊緣防倒灌外圈判定。</li>
 * </ul>
 */
public final class ChunkDestroyerModels {

    public static final int OUTPUT_SLOTS = 27;
    public static final int MAX_CUSTOM_FILTER_ENTRIES = 18;

    private ChunkDestroyerModels() {
    }

    public enum MiningMode {
        CLEAR("整地挖空", "清除目標區塊所有可破壞方塊"),
        ORE_ONLY("精準採礦", "僅採礦石與目標方塊，原地換回母岩不留坑");

        private final String displayName;
        private final String description;

        MiningMode(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public static MiningMode parse(@Nullable String raw) {
            if ("ORE_ONLY".equalsIgnoreCase(raw)) {
                return ORE_ONLY;
            }
            return CLEAR;
        }
    }

    public enum FilterMode {
        VOID_LIST("黑名單虛空", "清單內的方塊直接虛空銷毀"),
        KEEP_ONLY("白名單保留", "僅保留清單內的物品，其餘一律銷毀");

        private final String displayName;
        private final String description;

        FilterMode(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public static FilterMode parse(@Nullable String raw) {
            if ("KEEP_ONLY".equalsIgnoreCase(raw)) {
                return KEEP_ONLY;
            }
            return VOID_LIST;
        }
    }

    public enum MachineStatus {
        IDLE("&7⏸ 待命"),
        RUNNING("&a▶ 運轉中"),
        PAUSED_LOW_POWER("&c⚡ 電力不足暫停"),
        PAUSED_OUTPUT_FULL("&e📦 輸出槽已滿暫停"),
        PAUSED_INVALID_RIG("&c✖ 多方塊結構不完整"),
        PAUSED_LIMIT("&e⚠ 超過同開台數上限"),
        COMPLETED("&b✔ 本區塊已挖掘完畢");

        private final String badge;

        MachineStatus(String badge) {
            this.badge = badge;
        }

        public String badge() { return badge; }
    }

    /** 預設大宗雜物清單（T1 起一鍵虛空開關生效） */
    public static final Set<Material> DEFAULT_TRASH_MATERIALS = Set.of(
            Material.COBBLESTONE,
            Material.COBBLED_DEEPSLATE,
            Material.STONE,
            Material.DEEPSLATE,
            Material.DIRT,
            Material.COARSE_DIRT,
            Material.GRAVEL,
            Material.GRANITE,
            Material.DIORITE,
            Material.ANDESITE,
            Material.TUFF,
            Material.NETHERRACK,
            Material.BLACKSTONE,
            Material.BASALT,
            Material.END_STONE
    );

    /** 精準採礦預設目標清單（全部原版礦石＋遠古遺骸＋紫水晶） */
    public static final Set<Material> DEFAULT_ORE_MATERIALS = EnumSet.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_GOLD_ORE, Material.NETHER_QUARTZ_ORE,
            Material.ANCIENT_DEBRIS,
            Material.AMETHYST_CLUSTER, Material.AMETHYST_BLOCK
    );

    /** 絕對不可破壞的原版方塊黑名單 */
    public static final Set<Material> UNBREAKABLE_MATERIALS = EnumSet.of(
            Material.AIR, Material.CAVE_AIR, Material.VOID_AIR,
            Material.BEDROCK, Material.BARRIER, Material.LIGHT,
            Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK, Material.REPEATING_COMMAND_BLOCK,
            Material.STRUCTURE_BLOCK, Material.STRUCTURE_VOID, Material.JIGSAW,
            Material.END_PORTAL_FRAME, Material.END_PORTAL, Material.END_GATEWAY,
            Material.NETHER_PORTAL, Material.REINFORCED_DEEPSLATE,
            Material.SPAWNER, Material.TRIAL_SPAWNER, Material.VAULT,
            Material.BUDDING_AMETHYST, Material.DRAGON_EGG
    );

    public static String toBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + ":" + y + ":" + z;
    }

    /**
     * 判斷某座標是否位於本機 5×5×4 結構及正下方 1 層安全承重底座內（永遠不可自毀）。
     */
    public static boolean isInsideProtectedSelfFootprint(
            int coreX, int coreY, int coreZ,
            int targetX, int targetY, int targetZ
    ) {
        return Math.abs(targetX - coreX) <= 2
                && Math.abs(targetZ - coreZ) <= 2
                && targetY >= (coreY - 1)
                && targetY <= (coreY + 3);
    }

    /**
     * 判斷某座標是否位於 1×1 區塊（16×16）最外圈邊界（用於 T2+ 整地模式邊緣玻璃防倒灌）。
     */
    public static boolean isChunkOuterEdge(int blockX, int blockZ) {
        int lx = Math.floorMod(blockX, 16);
        int lz = Math.floorMod(blockZ, 16);
        return lx == 0 || lx == 15 || lz == 0 || lz == 15;
    }

    public static boolean isLiquid(Material mat) {
        return mat == Material.WATER || mat == Material.LAVA;
    }

    public static boolean isUnbreakableVanilla(Material mat) {
        return mat == null || UNBREAKABLE_MATERIALS.contains(mat);
    }

    /**
     * 精準採礦模式原地替換母岩材質（不留坑、不破壞洞穴與流體結構）。
     */
    public static Material replacementStoneFor(World.Environment env, int y) {
        if (env == World.Environment.NETHER) {
            return Material.NETHERRACK;
        }
        if (env == World.Environment.THE_END) {
            return Material.END_STONE;
        }
        return y < 0 ? Material.DEEPSLATE : Material.STONE;
    }

    /**
     * 判斷該方塊在「精準採礦模式」下是否應被採集。
     * <p>
     * 僅當 T4+ 處於「{@link FilterMode#KEEP_ONLY} 白名單保留模式」時，自訂清單內的方塊才會被視為額外採集目標；
     * 若處於「{@link FilterMode#VOID_LIST} 黑名單虛空銷毀模式」，清單代表欲丟棄的雜物，不會被當成額外目標挖掘（避免挖完立刻銷毀白耗電）。
     */
    public static boolean isOreModeTarget(
            Material mat,
            ChunkDestroyerTier tier,
            FilterMode filterMode,
            Set<Material> customFilter
    ) {
        if (mat == null || isUnbreakableVanilla(mat) || isLiquid(mat)) {
            return false;
        }
        if (DEFAULT_ORE_MATERIALS.contains(mat)) {
            return true;
        }
        return tier.supportsCustomFilter()
                && filterMode == FilterMode.KEEP_ONLY
                && customFilter != null
                && customFilter.contains(mat);
    }

    /** 相容既有呼叫端：未指定模式時視為白名單保留模式。 */
    public static boolean isOreModeTarget(Material mat, ChunkDestroyerTier tier, Set<Material> customFilter) {
        return isOreModeTarget(mat, tier, FilterMode.KEEP_ONLY, customFilter);
    }

    /**
     * 判斷某掉落物是否應被雜物過濾器直接虛空銷毀。
     */
    public static boolean isAirMaterial(@Nullable Material mat) {
        return mat == null || mat == Material.AIR || mat == Material.CAVE_AIR || mat == Material.VOID_AIR;
    }

    public static boolean shouldVoidDrop(
            Material dropMat,
            boolean voidDefaultTrash,
            ChunkDestroyerTier tier,
            FilterMode filterMode,
            Set<Material> customFilter
    ) {
        if (isAirMaterial(dropMat)) {
            return true;
        }
        if (tier.supportsCustomFilter() && customFilter != null && !customFilter.isEmpty()) {
            if (filterMode == FilterMode.KEEP_ONLY) {
                return !customFilter.contains(dropMat);
            }
            if (customFilter.contains(dropMat)) {
                return true;
            }
        }
        return voidDefaultTrash && DEFAULT_TRASH_MATERIALS.contains(dropMat);
    }

    /**
     * 1×1 區塊（16×16）掃描遊標座標（localX ∈ 0..15, localZ ∈ 0..15, y 從 maxY 遞減至 minY）。
     */
    public record ScanCursor(int localX, int y, int localZ, boolean finished) {
        public static ScanCursor start(int maxY, int minY) {
            if (maxY < minY) {
                return new ScanCursor(0, minY, 0, true);
            }
            return new ScanCursor(0, maxY, 0, false);
        }

        public ScanCursor next(int minY) {
            if (finished) {
                return this;
            }
            int nx = localX + 1;
            int nz = localZ;
            int ny = y;
            if (nx >= 16) {
                nx = 0;
                nz++;
                if (nz >= 16) {
                    nz = 0;
                    ny--;
                    if (ny < minY) {
                        return new ScanCursor(0, minY, 0, true);
                    }
                }
            }
            return new ScanCursor(nx, ny, nz, false);
        }

        public int worldX(int chunkX) {
            return (chunkX << 4) + localX;
        }

        public int worldZ(int chunkZ) {
            return (chunkZ << 4) + localZ;
        }
    }

    /**
     * 單台區塊破壞器運行狀態實例。
     */
    public static final class DestroyerMachine {
        private final String blockKey;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private final ChunkDestroyerTier tier;
        private final UUID ownerUuid;

        private boolean running;
        private MiningMode mode;
        private boolean silkTouch;
        private boolean drainLiquids;
        private boolean sealLiquidWalls;
        private boolean voidDefaultTrash;
        private boolean effectsEnabled;
        private int yMin;
        private int yMax;
        private int cursorLocalX;
        private int cursorY;
        private int cursorLocalZ;
        private boolean completed;
        private long totalMined;
        private FilterMode filterMode;
        private final Set<Material> customFilterMaterials = new LinkedHashSet<>();
        private final ItemStack[] outputSlots = new ItemStack[OUTPUT_SLOTS];

        private transient MachineStatus status = MachineStatus.IDLE;
        private transient boolean dirty = false;
        private transient boolean pistonsExtendedPhase = false;
        private transient boolean chunkTicketHeld = false;

        public DestroyerMachine(
                String worldName,
                int x,
                int y,
                int z,
                ChunkDestroyerTier tier,
                UUID ownerUuid,
                int worldMinY
        ) {
            this.blockKey = toBlockKey(worldName, x, y, z);
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.tier = tier;
            this.ownerUuid = ownerUuid;

            this.running = false;
            this.mode = MiningMode.CLEAR;
            this.silkTouch = false;
            this.drainLiquids = tier.supportsLiquidDrain();
            this.sealLiquidWalls = tier.supportsLiquidDrain();
            this.voidDefaultTrash = false;
            this.effectsEnabled = true;
            this.yMin = worldMinY;
            this.yMax = Math.max(worldMinY, y - 2);
            this.cursorLocalX = 0;
            this.cursorY = this.yMax;
            this.cursorLocalZ = 0;
            this.completed = false;
            this.totalMined = 0L;
            this.filterMode = FilterMode.VOID_LIST;
        }

        public String blockKey() { return blockKey; }
        public String worldName() { return worldName; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public int chunkX() { return x >> 4; }
        public int chunkZ() { return z >> 4; }
        public ChunkDestroyerTier tier() { return tier; }
        public UUID ownerUuid() { return ownerUuid; }

        public boolean isRunning() { return running; }
        public void setRunning(boolean running) { this.running = running; this.dirty = true; }

        public MiningMode mode() { return mode; }
        public void setMode(MiningMode mode) {
            this.mode = (mode == MiningMode.ORE_ONLY && !tier.supportsOreOnlyMode()) ? MiningMode.CLEAR : mode;
            this.dirty = true;
        }

        public boolean isSilkTouch() { return silkTouch && tier.supportsSilkTouch(); }
        public void setSilkTouch(boolean silkTouch) { this.silkTouch = silkTouch && tier.supportsSilkTouch(); this.dirty = true; }

        public boolean isDrainLiquids() { return drainLiquids && tier.supportsLiquidDrain(); }
        public void setDrainLiquids(boolean drainLiquids) { this.drainLiquids = drainLiquids && tier.supportsLiquidDrain(); this.dirty = true; }

        public boolean isSealLiquidWalls() { return sealLiquidWalls && tier.supportsLiquidDrain(); }
        public void setSealLiquidWalls(boolean sealLiquidWalls) { this.sealLiquidWalls = sealLiquidWalls && tier.supportsLiquidDrain(); this.dirty = true; }

        public boolean isVoidDefaultTrash() { return voidDefaultTrash; }
        public void setVoidDefaultTrash(boolean voidDefaultTrash) { this.voidDefaultTrash = voidDefaultTrash; this.dirty = true; }

        public boolean isEffectsEnabled() { return effectsEnabled; }
        public void setEffectsEnabled(boolean effectsEnabled) { this.effectsEnabled = effectsEnabled; this.dirty = true; }

        public int yMin() { return yMin; }
        public int yMax() { return yMax; }
        public void setYRange(int newMin, int newMax) {
            this.yMin = Math.min(newMin, newMax);
            this.yMax = Math.max(newMin, newMax);
            if (this.cursorY > this.yMax || this.cursorY < this.yMin) {
                resetCursor();
            }
            this.dirty = true;
        }

        public ScanCursor cursor() {
            return new ScanCursor(cursorLocalX, cursorY, cursorLocalZ, completed);
        }

        public void setCursor(ScanCursor c) {
            this.cursorLocalX = c.localX();
            this.cursorY = c.y();
            this.cursorLocalZ = c.localZ();
            this.completed = c.finished();
            this.dirty = true;
        }

        public void resetCursor() {
            ScanCursor start = ScanCursor.start(yMax, yMin);
            setCursor(start);
            this.status = running ? MachineStatus.RUNNING : MachineStatus.IDLE;
        }

        public boolean isCompleted() { return completed; }

        public long totalMined() { return totalMined; }
        public void addMined(long delta) { this.totalMined += delta; this.dirty = true; }
        public void setTotalMined(long total) { this.totalMined = Math.max(0L, total); }

        public FilterMode filterMode() { return filterMode; }
        public void setFilterMode(FilterMode filterMode) { this.filterMode = filterMode != null ? filterMode : FilterMode.VOID_LIST; this.dirty = true; }

        public Set<Material> customFilterMaterials() { return customFilterMaterials; }
        public void markDirty() { this.dirty = true; }
        public boolean isDirty() { return dirty; }
        public void clearDirty() { this.dirty = false; }

        public ItemStack[] outputSlots() { return outputSlots; }

        public MachineStatus status() { return status; }
        public void setStatus(MachineStatus status) { this.status = status; }

        public boolean isPistonsExtendedPhase() { return pistonsExtendedPhase; }
        public void setPistonsExtendedPhase(boolean phase) { this.pistonsExtendedPhase = phase; }

        public boolean isChunkTicketHeld() { return chunkTicketHeld; }
        public void setChunkTicketHeld(boolean held) { this.chunkTicketHeld = held; }

        public double progressPercent() {
            if (completed) {
                return 100.0;
            }
            int totalLayers = Math.max(1, (yMax - yMin) + 1);
            int totalBlocks = totalLayers * 256;
            int doneLayers = Math.max(0, yMax - cursorY);
            int doneInLayer = cursorLocalZ * 16 + cursorLocalX;
            int done = Math.min(totalBlocks, doneLayers * 256 + doneInLayer);
            return (done * 100.0) / totalBlocks;
        }
    }
}
