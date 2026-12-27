package com.kubryan.sfutilitybridge.modular;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * SFU 模塊化工業機械系統（Modular Machinery）核心純 Java 資料模型與平衡數學公式：
 * <ul>
 *     <li>零 Bukkit Registry 靜態依賴，確保離線 JUnit 5 單元測試可直接覆蓋非線性電費、並行倉上限與單主綁定邏輯。</li>
 *     <li>統一規範 2 款結構方塊、5 類 15 款倉室、2 座全新旗艦控制器與粉碎磨坊接軌上限。</li>
 * </ul>
 */
public final class ModularModels {

    // ===== Slimefun 物品 ID 常數 =====
    public static final String CASING_ID = "SFU_MM_CASING";
    public static final String GLASS_ID = "SFU_MM_GLASS";

    public static final String ASSEMBLY_CONTROLLER_ID = "SFU_MM_ASSEMBLY_CONTROLLER";
    public static final String ALCHEMY_CONTROLLER_ID = "SFU_MM_ALCHEMY_CONTROLLER";
    public static final String BLAST_FURNACE_CONTROLLER_ID = "SFU_MM_BLAST_FURNACE_CONTROLLER";
    public static final String WASHER_CONTROLLER_ID = "SFU_MM_WASHER_CONTROLLER";
    public static final String GREENHOUSE_CONTROLLER_ID = "SFU_MM_GREENHOUSE_CONTROLLER";
    public static final String SOUL_SIMULATOR_CONTROLLER_ID = "SFU_MM_SOUL_SIMULATOR_CONTROLLER";

    public static final String ASSEMBLY_RIG_ID = "SFU_MM_ASSEMBLY_RIG";
    public static final String ALCHEMY_RIG_ID = "SFU_MM_ALCHEMY_RIG";
    public static final String BLAST_FURNACE_RIG_ID = "SFU_MM_BLAST_FURNACE_RIG";
    public static final String WASHER_RIG_ID = "SFU_MM_WASHER_RIG";
    public static final String GREENHOUSE_RIG_ID = "SFU_MM_GREENHOUSE_RIG";
    public static final String SOUL_SIMULATOR_RIG_ID = "SFU_MM_SOUL_SIMULATOR_RIG";

    public static final int DEFAULT_LAVA_BOOST_MB_PER_BATCH = 100;
    public static final int DEFAULT_WASHER_WATER_MB_PER_BATCH = 50;
    public static final int DEFAULT_GREENHOUSE_WATER_MB_PER_PLANT = 100;
    public static final int GREENHOUSE_MOTHER_SLOTS = 4;
    public static final int SOUL_CORE_SLOTS = 1;
    public static final int MODULE_ITEM_SLOTS = 4;

    public static final String INPUT_BUS_T1 = "SFU_MM_INPUT_BUS_T1";
    public static final String INPUT_BUS_T2 = "SFU_MM_INPUT_BUS_T2";
    public static final String INPUT_BUS_T3 = "SFU_MM_INPUT_BUS_T3";

    public static final String OUTPUT_BUS_T1 = "SFU_MM_OUTPUT_BUS_T1";
    public static final String OUTPUT_BUS_T2 = "SFU_MM_OUTPUT_BUS_T2";
    public static final String OUTPUT_BUS_T3 = "SFU_MM_OUTPUT_BUS_T3";

    public static final String ENERGY_HATCH_T1 = "SFU_MM_ENERGY_HATCH_T1";
    public static final String ENERGY_HATCH_T2 = "SFU_MM_ENERGY_HATCH_T2";
    public static final String ENERGY_HATCH_T3 = "SFU_MM_ENERGY_HATCH_T3";

    public static final String PARALLEL_HATCH_T1 = "SFU_MM_PARALLEL_HATCH_T1";
    public static final String PARALLEL_HATCH_T2 = "SFU_MM_PARALLEL_HATCH_T2";
    public static final String PARALLEL_HATCH_T3 = "SFU_MM_PARALLEL_HATCH_T3";

    public static final String FLUID_HATCH_T1 = "SFU_MM_FLUID_HATCH_T1";
    public static final String FLUID_HATCH_T2 = "SFU_MM_FLUID_HATCH_T2";
    public static final String FLUID_HATCH_T3 = "SFU_MM_FLUID_HATCH_T3";

    public static final String ME_INPUT_HATCH_ID = "SFU_MM_ME_INPUT_HATCH";
    public static final String ME_OUTPUT_HATCH_ID = "SFU_MM_ME_OUTPUT_HATCH";
    public static final String ME_PATTERN_HATCH_ID = "SFU_MM_ME_PATTERN_HATCH";

    public static final int RECIPE_MEMORY_SLOTS = 9;
    public static final int MAX_PARALLEL_HATCHES = 1;
    public static final int MAX_CRUSHER_COMBINED_MULTIPLIER = 16;

    private ModularModels() {
    }

    public static String blockKey(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    public record BlockPos(String world, int x, int y, int z) {
        public String key() {
            return blockKey(world, x, y, z);
        }
    }

    public enum MachineType {
        ASSEMBLY_LINE("多擴充自動組裝線", ASSEMBLY_CONTROLLER_ID, Material.CRAFTING_TABLE),
        ALCHEMY_VAT("工業煉金與發酵蒸餾槽", ALCHEMY_CONTROLLER_ID, Material.BREWING_STAND),
        BLAST_FURNACE("工業電弧高爐", BLAST_FURNACE_CONTROLLER_ID, Material.BLAST_FURNACE),
        ORE_WASHER("工業離心洗礦廠", WASHER_CONTROLLER_ID, Material.CAULDRON),
        HYDROPONIC_GREENHOUSE("巨型無塵水培溫室", GREENHOUSE_CONTROLLER_ID, Material.MOSS_BLOCK),
        SOUL_SIMULATOR("電磁靈魂模擬塔", SOUL_SIMULATOR_CONTROLLER_ID, Material.SOUL_LANTERN);

        private final String displayName;
        private final String controllerId;
        private final Material icon;

        MachineType(String displayName, String controllerId, Material icon) {
            this.displayName = displayName;
            this.controllerId = controllerId;
            this.icon = icon;
        }

        public String displayName() { return displayName; }
        public String controllerId() { return controllerId; }
        public Material icon() { return icon; }

        public boolean usesRecipeMemorySlots() {
            return this == ASSEMBLY_LINE || this == ALCHEMY_VAT || this == BLAST_FURNACE;
        }

        public boolean requiresInputBus() {
            return this == ASSEMBLY_LINE || this == ALCHEMY_VAT || this == BLAST_FURNACE || this == ORE_WASHER;
        }

        public boolean requiresFluidHatch() {
            return this == ALCHEMY_VAT || this == ORE_WASHER || this == HYDROPONIC_GREENHOUSE;
        }

        public boolean isFiveTall() {
            return this == BLAST_FURNACE || this == HYDROPONIC_GREENHOUSE || this == SOUL_SIMULATOR;
        }

        public String dimensionsLabel() {
            return isFiveTall() ? "5×5×5" : "5×5×4";
        }

        public static @Nullable MachineType fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    public enum SoulMobTier {
        T1_COMMON(220, 6, "T1 低階生物"),
        T2_HOSTILE(420, 7, "T2 常見敵對"),
        T3_NETHER_END(780, 8, "T3 異界中階"),
        T4_ELITE(1600, 10, "T4 終局菁英");

        private final int baseEnergyPerSec;
        private final int baseDurationSeconds;
        private final String label;

        SoulMobTier(int baseEnergyPerSec, int baseDurationSeconds, String label) {
            this.baseEnergyPerSec = baseEnergyPerSec;
            this.baseDurationSeconds = baseDurationSeconds;
            this.label = label;
        }

        public int baseEnergyPerSec() { return baseEnergyPerSec; }
        public int baseDurationSeconds() { return baseDurationSeconds; }
        public String label() { return label; }
    }

    public enum HatchKind {
        INPUT_BUS("物品輸入倉"),
        OUTPUT_BUS("物品輸出倉"),
        ENERGY_HATCH("能源輸入倉"),
        PARALLEL_HATCH("並行控制倉"),
        FLUID_HATCH("流體／觸媒倉"),
        ME_INPUT_HATCH("ME 輸入倉"),
        ME_OUTPUT_HATCH("ME 輸出倉"),
        ME_PATTERN_HATCH("ME 樣板聯動倉");

        private final String displayName;

        HatchKind(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() { return displayName; }

        public static @Nullable HatchKind fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    public enum HatchTier {
        T1(1, "T1 基礎", 9, 2_048, 256, 2, 2.2, 8_000, 3),
        T2(2, "T2 進階", 18, 16_384, 1_024, 4, 5.0, 32_000, 6),
        T3(3, "T3 終局", 27, 65_536, 4_096, 8, 11.5, 128_000, 9);

        private final int level;
        private final String label;
        private final int busSlots;
        private final int energyCapacity;
        private final int energyMaxInputPerTick;
        private final int parallelMultiplier;
        private final double parallelEnergyFactor;
        private final int fluidCapacityMb;
        private final int catalystSlots;

        HatchTier(
                int level,
                String label,
                int busSlots,
                int energyCapacity,
                int energyMaxInputPerTick,
                int parallelMultiplier,
                double parallelEnergyFactor,
                int fluidCapacityMb,
                int catalystSlots
        ) {
            this.level = level;
            this.label = label;
            this.busSlots = busSlots;
            this.energyCapacity = energyCapacity;
            this.energyMaxInputPerTick = energyMaxInputPerTick;
            this.parallelMultiplier = parallelMultiplier;
            this.parallelEnergyFactor = parallelEnergyFactor;
            this.fluidCapacityMb = fluidCapacityMb;
            this.catalystSlots = catalystSlots;
        }

        public int level() { return level; }
        public String label() { return label; }
        public int busSlots() { return busSlots; }
        public int energyCapacity() { return energyCapacity; }
        public int energyMaxInputPerTick() { return energyMaxInputPerTick; }
        public int energyMaxInputPerSec() { return energyMaxInputPerTick * 20; }
        public int parallelMultiplier() { return parallelMultiplier; }
        public double parallelEnergyFactor() { return parallelEnergyFactor; }
        public int fluidCapacityMb() { return fluidCapacityMb; }
        public int catalystSlots() { return catalystSlots; }

        public static HatchTier fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return T1;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return T1;
            }
        }
    }

    public record HatchSpec(HatchKind kind, HatchTier tier, String slimefunId) {
        public String displayName() {
            return tier.label() + " " + kind.displayName();
        }
    }

    public static @Nullable HatchSpec resolveHatchSpec(@Nullable String slimefunId) {
        if (slimefunId == null || slimefunId.isBlank()) return null;
        return switch (slimefunId.trim().toUpperCase(Locale.ROOT)) {
            case INPUT_BUS_T1 -> new HatchSpec(HatchKind.INPUT_BUS, HatchTier.T1, INPUT_BUS_T1);
            case INPUT_BUS_T2 -> new HatchSpec(HatchKind.INPUT_BUS, HatchTier.T2, INPUT_BUS_T2);
            case INPUT_BUS_T3 -> new HatchSpec(HatchKind.INPUT_BUS, HatchTier.T3, INPUT_BUS_T3);
            case OUTPUT_BUS_T1 -> new HatchSpec(HatchKind.OUTPUT_BUS, HatchTier.T1, OUTPUT_BUS_T1);
            case OUTPUT_BUS_T2 -> new HatchSpec(HatchKind.OUTPUT_BUS, HatchTier.T2, OUTPUT_BUS_T2);
            case OUTPUT_BUS_T3 -> new HatchSpec(HatchKind.OUTPUT_BUS, HatchTier.T3, OUTPUT_BUS_T3);
            case ENERGY_HATCH_T1 -> new HatchSpec(HatchKind.ENERGY_HATCH, HatchTier.T1, ENERGY_HATCH_T1);
            case ENERGY_HATCH_T2 -> new HatchSpec(HatchKind.ENERGY_HATCH, HatchTier.T2, ENERGY_HATCH_T2);
            case ENERGY_HATCH_T3 -> new HatchSpec(HatchKind.ENERGY_HATCH, HatchTier.T3, ENERGY_HATCH_T3);
            case PARALLEL_HATCH_T1 -> new HatchSpec(HatchKind.PARALLEL_HATCH, HatchTier.T1, PARALLEL_HATCH_T1);
            case PARALLEL_HATCH_T2 -> new HatchSpec(HatchKind.PARALLEL_HATCH, HatchTier.T2, PARALLEL_HATCH_T2);
            case PARALLEL_HATCH_T3 -> new HatchSpec(HatchKind.PARALLEL_HATCH, HatchTier.T3, PARALLEL_HATCH_T3);
            case FLUID_HATCH_T1 -> new HatchSpec(HatchKind.FLUID_HATCH, HatchTier.T1, FLUID_HATCH_T1);
            case FLUID_HATCH_T2 -> new HatchSpec(HatchKind.FLUID_HATCH, HatchTier.T2, FLUID_HATCH_T2);
            case FLUID_HATCH_T3 -> new HatchSpec(HatchKind.FLUID_HATCH, HatchTier.T3, FLUID_HATCH_T3);
            case ME_INPUT_HATCH_ID -> new HatchSpec(HatchKind.ME_INPUT_HATCH, HatchTier.T3, ME_INPUT_HATCH_ID);
            case ME_OUTPUT_HATCH_ID -> new HatchSpec(HatchKind.ME_OUTPUT_HATCH, HatchTier.T3, ME_OUTPUT_HATCH_ID);
            case ME_PATTERN_HATCH_ID -> new HatchSpec(HatchKind.ME_PATTERN_HATCH, HatchTier.T3, ME_PATTERN_HATCH_ID);
            default -> null;
        };
    }

    public static String hatchIdOf(HatchKind kind, HatchTier tier) {
        return switch (kind) {
            case INPUT_BUS -> switch (tier) { case T1 -> INPUT_BUS_T1; case T2 -> INPUT_BUS_T2; case T3 -> INPUT_BUS_T3; };
            case OUTPUT_BUS -> switch (tier) { case T1 -> OUTPUT_BUS_T1; case T2 -> OUTPUT_BUS_T2; case T3 -> OUTPUT_BUS_T3; };
            case ENERGY_HATCH -> switch (tier) { case T1 -> ENERGY_HATCH_T1; case T2 -> ENERGY_HATCH_T2; case T3 -> ENERGY_HATCH_T3; };
            case PARALLEL_HATCH -> switch (tier) { case T1 -> PARALLEL_HATCH_T1; case T2 -> PARALLEL_HATCH_T2; case T3 -> PARALLEL_HATCH_T3; };
            case FLUID_HATCH -> switch (tier) { case T1 -> FLUID_HATCH_T1; case T2 -> FLUID_HATCH_T2; case T3 -> FLUID_HATCH_T3; };
            case ME_INPUT_HATCH -> ME_INPUT_HATCH_ID;
            case ME_OUTPUT_HATCH -> ME_OUTPUT_HATCH_ID;
            case ME_PATTERN_HATCH -> ME_PATTERN_HATCH_ID;
        };
    }

    /**
     * 控制器正面朝向（facing 指向玩家站立處，into 指向廠房內部中心方向）。
     */
    public enum MachineFacing {
        NORTH("朝北（廠房向南延伸）", 0, 1, 1, 0),
        SOUTH("朝南（廠房向北延伸）", 0, -1, -1, 0),
        EAST("朝東（廠房向西延伸）", -1, 0, 0, 1),
        WEST("朝西（廠房向東延伸）", 1, 0, 0, -1);

        private final String displayName;
        private final int intoX;
        private final int intoZ;
        private final int rightX;
        private final int rightZ;

        MachineFacing(String displayName, int intoX, int intoZ, int rightX, int rightZ) {
            this.displayName = displayName;
            this.intoX = intoX;
            this.intoZ = intoZ;
            this.rightX = rightX;
            this.rightZ = rightZ;
        }

        public String displayName() { return displayName; }
        public int intoX() { return intoX; }
        public int intoZ() { return intoZ; }
        public int rightX() { return rightX; }
        public int rightZ() { return rightZ; }

        /**
         * 將廠房局部座標 {@code (localRight ∈ [-2,2], dy ∈ [-1,2], localDepth ∈ [0,4])} 轉為相對於控制器的世界偏移。
         * 控制器位於 {@code (localRight=0, dy=0, localDepth=0)}，機台中心位於 {@code (0, 0, 2)}。
         */
        public int worldOffsetX(int localRight, int localDepth) {
            return localRight * rightX + localDepth * intoX;
        }

        public int worldOffsetZ(int localRight, int localDepth) {
            return localRight * rightZ + localDepth * intoZ;
        }

        public MachineFacing nextClockwise() {
            return switch (this) {
                case NORTH -> EAST;
                case EAST -> SOUTH;
                case SOUTH -> WEST;
                case WEST -> NORTH;
            };
        }

        public static MachineFacing fromYaw(float yaw) {
            float norm = ((yaw % 360f) + 360f) % 360f;
            // 玩家面朝方向與控制器正面相反（控制器朝向玩家）
            if (norm >= 315f || norm < 45f) return NORTH; // 玩家面南 → 控制器朝北
            if (norm >= 45f && norm < 135f) return EAST;  // 玩家面西 → 控制器朝東
            if (norm >= 135f && norm < 225f) return SOUTH;// 玩家面北 → 控制器朝南
            return WEST;                                   // 玩家面東 → 控制器朝西
        }

        public static MachineFacing fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return NORTH;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NORTH;
            }
        }
    }

    public enum MachineTheme {
        INDUSTRIAL("&6工業鋼鐵", "經典銅鋼機械臂與工業警示光效", Material.WAXED_COPPER_BLOCK, Material.IRON_BLOCK),
        ARCANE("&d奧術秘法", "紫晶光環、附魔符文與秘法能源導流", Material.AMETHYST_BLOCK, Material.CRYING_OBSIDIAN),
        EASTERN("&e和風匠藝", "紅銅金飾與櫻木紋理工坊美學", Material.GOLD_BLOCK, Material.STRIPPED_CHERRY_LOG),
        CYBER("&b未來賽博", "深色鍍鉻裝甲與青色高能雷射光束", Material.SEA_LANTERN, Material.NETHERITE_BLOCK);

        private final String displayName;
        private final String description;
        private final Material accentBlock;
        private final Material frameBlock;

        MachineTheme(String displayName, String description, Material accentBlock, Material frameBlock) {
            this.displayName = displayName;
            this.description = description;
            this.accentBlock = accentBlock;
            this.frameBlock = frameBlock;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }
        public Material accentBlock() { return accentBlock; }
        public Material frameBlock() { return frameBlock; }

        public MachineTheme next() {
            MachineTheme[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static MachineTheme fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return INDUSTRIAL;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return INDUSTRIAL;
            }
        }
    }

    public enum MachineStatus {
        RUNNING("&a▶ 運轉中"),
        IDLE("&e⏸ 待機（等待原料）"),
        NO_RECIPE("&7○ 未設定配方"),
        NO_POWER("&c⚡ 電力不足"),
        MISSING_FLUID("&9💧 缺少流體／觸媒"),
        OUTPUT_FULL("&6⚠ 輸出倉已滿（暫停保護）"),
        INVALID_STRUCTURE("&c✖ 結構不完整"),
        HATCH_CONFLICT("&c✖ 倉室歸屬衝突"),
        DISABLED("&8⏹ 已停機");

        private final String badge;

        MachineStatus(String badge) {
            this.badge = badge;
        }

        public String badge() { return badge; }
    }

    public enum AssemblyCoreKind {
        NONE("未偵測到核心工作台", null),
        VANILLA_CRAFTING("原版工作台核心", "VANILLA_CRAFTING"),
        ENHANCED_CRAFTING_TABLE("增強型合成台核心", "ENHANCED_CRAFTING_TABLE"),
        MAGIC_WORKBENCH("魔法工作台核心", "MAGIC_WORKBENCH"),
        ARMOR_FORGE("裝甲鍛造台核心", "ARMOR_FORGE"),
        PRESSURE_CHAMBER("壓力室核心", "PRESSURE_CHAMBER"),
        ANCIENT_ALTAR("古代祭壇核心", "ANCIENT_ALTAR"),
        ADDON_SINGLE_BLOCK("擴充專屬工作台核心", "ADDON_SINGLE_BLOCK"),
        ELECTRIC_MACHINE("黏液電動機器核心", "ELECTRIC");

        private final String displayName;
        private final @Nullable String recipeScopeKey;

        AssemblyCoreKind(String displayName, @Nullable String recipeScopeKey) {
            this.displayName = displayName;
            this.recipeScopeKey = recipeScopeKey;
        }

        public String displayName() { return displayName; }
        public @Nullable String recipeScopeKey() { return recipeScopeKey; }
    }

    public enum FluidType {
        EMPTY("空槽", 0x555555, Material.GLASS),
        WATER("純淨水", 0x3F76E4, Material.BLUE_STAINED_GLASS),
        LAVA("高溫岩漿", 0xE65C1A, Material.ORANGE_STAINED_GLASS),
        MILK("鮮乳基底", 0xF2F2F2, Material.WHITE_STAINED_GLASS),
        HONEY("蜂蜜原液", 0xF5B32E, Material.YELLOW_STAINED_GLASS),
        TREE_SAP("樹液／樹脂", 0x45B354, Material.LIME_STAINED_GLASS),
        FERMENT_BASE("發酵原液", 0xC88A2E, Material.YELLOW_STAINED_GLASS);

        private final String displayName;
        private final int rgb;
        private final Material liquidDisplayBlock;

        FluidType(String displayName, int rgb, Material liquidDisplayBlock) {
            this.displayName = displayName;
            this.rgb = rgb;
            this.liquidDisplayBlock = liquidDisplayBlock;
        }

        public String displayName() { return displayName; }
        public int rgb() { return rgb; }
        public Material liquidDisplayBlock() { return liquidDisplayBlock; }

        public static FluidType fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return EMPTY;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return EMPTY;
            }
        }
    }

    public record RecipeMemorySlot(
            String recipeId,
            String displayName,
            String outputToken,
            boolean enabled
    ) {
        public RecipeMemorySlot withEnabled(boolean nextEnabled) {
            return new RecipeMemorySlot(recipeId, displayName, outputToken, nextEnabled);
        }
    }

    // ===== 純數學平衡計算（100% 離線可單元測試） =====

    /**
     * 非線性並行熱損係數（嚴格錨定設計規格：1×=1.0、2×=2.2、4×=5.0、8×=11.5，其餘整數平滑超線性內插）。
     */
    public static double computeParallelEnergyFactor(int parallel) {
        if (parallel <= 1) return 1.0;
        if (parallel == 2) return 2.2;
        if (parallel == 3) return 3.55;
        if (parallel == 4) return 5.0;
        if (parallel >= 8) {
            return 11.5 + (parallel - 8) * 1.8;
        }
        // 5, 6, 7 在 (4, 5.0) 與 (8, 11.5) 之間平滑遞增
        double t = (parallel - 4) / 4.0;
        return 5.0 + t * (11.5 - 5.0);
    }

    /**
     * 計算在目標並行倍率下的每秒真實耗電（J/s）。
     */
    public static int computeEnergyPerSec(int baseEnergyPerSec, int parallel, double configMultiplier) {
        int base = Math.max(1, baseEnergyPerSec);
        int effP = Math.max(1, parallel);
        double scale = Math.clamp(configMultiplier, 0.25, 4.0);
        return Math.max(1, (int) Math.round(base * computeParallelEnergyFactor(effP) * scale));
    }

    /**
     * 依並行倉等級、可用總能源（蓄電＋每秒供電上限）與原料可支撐最大批數，計算實際生效並行倍數（1..maxHatchParallel）。
     */
    public static int computeEffectiveParallel(
            int hatchMaxParallel,
            int availableMaterialBatches,
            int baseEnergyPerSec,
            int totalEnergyAvailableForTick,
            double configMultiplier
    ) {
        int cap = Math.min(Math.max(1, hatchMaxParallel), Math.max(0, availableMaterialBatches));
        if (cap <= 0) return 0;
        for (int p = cap; p >= 1; p--) {
            int required = computeEnergyPerSec(baseEnergyPerSec, p, configMultiplier);
            if (totalEnergyAvailableForTick >= required) {
                return p;
            }
        }
        return 0;
    }

    /**
     * 驗證模塊化機台倉室數量與歸屬衝突（純邏輯，供單元測試與結構掃描共用）。
     *
     * @return 合法時回傳 {@code null}；異常時回傳精準中文錯誤原因
     */
    public static @Nullable String validateHatchRules(
            int inputBuses,
            int outputBuses,
            int energyHatches,
            int parallelHatches,
            int fluidHatches,
            boolean requireFluidHatch,
            boolean hasHatchOwnershipConflict
    ) {
        if (hasHatchOwnershipConflict) {
            return "偵測到倉室已被另一座機台獨占綁定（禁止多機共用倉室防刷物）";
        }
        if (parallelHatches > MAX_PARALLEL_HATCHES) {
            return "並行控制倉最多僅限安裝 " + MAX_PARALLEL_HATCHES + " 個（目前裝了 " + parallelHatches + " 個）";
        }
        if (inputBuses < 1) {
            return "至少需要安裝 1 個「物品輸入倉」";
        }
        if (outputBuses < 1) {
            return "至少需要安裝 1 個「物品輸出倉」";
        }
        if (energyHatches < 1) {
            return "至少需要安裝 1 個「能源輸入倉」";
        }
        if (requireFluidHatch && fluidHatches < 1) {
            return "此機台至少需要安裝 1 個「流體／觸媒倉」";
        }
        return null;
    }

    /**
     * 依機台類型驗證倉室需求（水培溫室與靈魂模擬塔使用控制器內建母株／核心槽，不強制輸入倉）。
     */
    public static @Nullable String validateHatchRulesForMachine(
            MachineType type,
            int inputBuses,
            int outputBuses,
            int energyHatches,
            int parallelHatches,
            int fluidHatches,
            boolean hasHatchOwnershipConflict
    ) {
        if (hasHatchOwnershipConflict) {
            return "偵測到倉室已被另一座機台獨占綁定（禁止多機共用倉室防刷物）";
        }
        if (parallelHatches > MAX_PARALLEL_HATCHES) {
            return "並行控制倉最多僅限安裝 " + MAX_PARALLEL_HATCHES + " 個（目前裝了 " + parallelHatches + " 個）";
        }
        if (type.requiresInputBus() && inputBuses < 1) {
            return "至少需要安裝 1 個「物品輸入倉」";
        }
        if (outputBuses < 1) {
            return "至少需要安裝 1 個「物品輸出倉」";
        }
        if (energyHatches < 1) {
            return "至少需要安裝 1 個「能源輸入倉」";
        }
        if (type.requiresFluidHatch() && fluidHatches < 1) {
            return type.displayName() + "至少需要安裝 1 個「流體／觸媒倉」";
        }
        return null;
    }

    /**
     * 工業離心洗礦廠耗電計算：啟用礫石直洗兩段合一模式時，按原版複合工段收取 2× 電費。
     */
    public static int computeWasherEnergyPerSec(int baseEnergyPerSec, boolean directGravelWash) {
        int base = Math.max(64, baseEnergyPerSec);
        return directGravelWash ? base * 2 : base;
    }

    /**
     * 工業離心洗礦廠耗水計算（mB）：直洗模式耗 2× 水，並依並行倍數線性倍增。
     */
    public static int computeWasherWaterMb(int baseWaterMb, boolean directGravelWash, int parallel) {
        int base = Math.max(10, baseWaterMb);
        return (directGravelWash ? base * 2 : base) * Math.max(1, parallel);
    }

    /**
     * 無塵水培溫室週期工時：流體倉觸媒槽備有骨粉時啟用 1.5× 生長加速。
     */
    public static int computeGreenhouseDuration(int baseSeconds, boolean boneMealBoosted) {
        int base = Math.max(1, baseSeconds);
        if (!boneMealBoosted) return base;
        return Math.max(1, (int) Math.ceil(base / 1.5));
    }

    /**
     * 無塵水培溫室多母株同時收成耗水量（mB）：裝幾株母株即按比例消耗幾倍水量。
     */
    public static int computeGreenhouseWaterMb(int waterPerPlantMb, int activePlantCount, int parallel) {
        if (activePlantCount <= 0) return 0;
        return Math.max(10, waterPerPlantMb) * activePlantCount * Math.max(1, parallel);
    }

    private static final Set<String> DEFAULT_BANNED_SOUL_ENTITIES = Set.of(
            "ENDER_DRAGON", "WITHER", "WARDEN", "ELDER_GUARDIAN",
            "GIANT", "ILLUSIONER", "PLAYER", "IRON_GOLEM",
            "VILLAGER", "WANDERING_TRADER", "ALLAY", "SNIFFER",
            "ARMOR_STAND", "MARKER", "INTERACTION"
    );

    public static boolean isBannedSoulEntity(@Nullable String entityTypeName, @Nullable Set<String> extraBlacklist) {
        if (entityTypeName == null || entityTypeName.isBlank()) return true;
        String norm = entityTypeName.trim().toUpperCase(Locale.ROOT);
        if (DEFAULT_BANNED_SOUL_ENTITIES.contains(norm)) return true;
        if (extraBlacklist != null) {
            for (String b : extraBlacklist) {
                if (b != null && norm.equals(b.trim().toUpperCase(Locale.ROOT))) {
                    return true;
                }
            }
        }
        return false;
    }

    public static SoulMobTier classifySoulMobTier(@Nullable String entityTypeName) {
        if (entityTypeName == null || entityTypeName.isBlank()) return SoulMobTier.T2_HOSTILE;
        return switch (entityTypeName.trim().toUpperCase(Locale.ROOT)) {
            case "WITHER_SKELETON", "SHULKER", "EVOKER", "RAVAGER", "GHAST", "BREEZE", "VINDICATOR", "PIGLIN_BRUTE" ->
                    SoulMobTier.T4_ELITE;
            case "BLAZE", "ENDERMAN", "MAGMA_CUBE", "WITCH", "PIGLIN", "ZOMBIFIED_PIGLIN", "HOGLIN",
                    "GUARDIAN", "PHANTOM", "VEX", "STRIDER", "PILLAGER", "BOGGED" ->
                    SoulMobTier.T3_NETHER_END;
            case "COW", "PIG", "SHEEP", "CHICKEN", "RABBIT", "SQUID", "GLOW_SQUID",
                    "MOOSHROOM", "HORSE", "DONKEY", "LLAMA", "TURTLE", "FROG", "COD", "SALMON", "TROPICAL_FISH", "PUFFERFISH", "GOAT" ->
                    SoulMobTier.T1_COMMON;
            default -> SoulMobTier.T2_HOSTILE;
        };
    }

    /**
     * 重型粉碎磨坊接軌模塊化並行倉後的總倍率計算（嚴格受 {@link #MAX_CRUSHER_COMBINED_MULTIPLIER} 16× 上限約束）。
     */
    public static int computeCrushingCombinedMultiplier(boolean hasOverclockUpgrade, int parallelHatchMultiplier) {
        int oc = hasOverclockUpgrade ? 3 : 1;
        int par = Math.max(1, parallelHatchMultiplier);
        return Math.min(MAX_CRUSHER_COMBINED_MULTIPLIER, oc * par);
    }

    /**
     * 工業電弧高爐工時計算：選配岩漿高溫助燃時以 1.5× 加速（至少 1 秒），無岩漿維持 1.0× 純電基準。
     */
    public static int computeBlastFurnaceDuration(int baseSeconds, boolean lavaBoosted) {
        int base = Math.max(1, baseSeconds);
        if (!lavaBoosted) return base;
        return Math.max(1, (int) Math.ceil(base / 1.5));
    }

    /**
     * 判斷指定玩家是否應看到模塊化 3D 材質包裝甲覆膜（嚴格保護基岩版與未載入附加材質包玩家，零紫黑方塊）。
     */
    public static boolean shouldShowResourcePackShell(
            boolean shellEnabled,
            boolean forceShowJava,
            boolean isBedrockPlayer,
            boolean hasLoadedServerPack
    ) {
        if (!shellEnabled || isBedrockPlayer) {
            return false;
        }
        return forceShowJava || hasLoadedServerPack;
    }

    /**
     * 將 Slimefun4 {@code AContainer} 內部 {@code MachineRecipe.getTicks()}（已除以該機階級 {@code getSpeed()} 之 Slimefun tick，1 SF tick = 0.5 秒）
     * 換算為模塊化控制器真實工時秒數（至少 1 秒；高階 III 型 10× 速自然縮短至 1 秒）。
     */
    public static int computeElectricContainerDurationSeconds(int machineRecipeSfTicks) {
        int safeTicks = Math.max(0, machineRecipeSfTicks);
        return Math.max(1, (int) Math.ceil((safeTicks + 1) * 0.5));
    }

    /**
     * 將 Slimefun4 {@code AContainer.getEnergyConsumption()}（每 0.5 秒 SF tick 耗電）換算為 1× 模塊化每秒耗電（J/s），
     * 完整繼承原機電費曲線並加上模塊化自動物流溢價（預設 ×1.25）。
     */
    public static int computeElectricContainerEnergyPerSec(int energyPerSfTick, double overheadMultiplier) {
        int rawPerSec = Math.max(1, energyPerSfTick) * 2;
        double mult = Math.clamp(overheadMultiplier, 1.0, 4.0);
        return Math.max(64, (int) Math.round(rawPerSec * mult));
    }

    /**
     * 解析非 {@code AContainer} 擴充電動機器之最終 1× 耗電（優先序：服主手動覆寫 ＞ 原機反射偵測 ＞ 統一擴充基底）。
     */
    public static int resolveAddonElectricEnergyPerSec(
            int overrideEnergyPerSec,
            int detectedEnergyPerSfTick,
            double overheadMultiplier,
            int defaultBaselineEnergyPerSec
    ) {
        if (overrideEnergyPerSec > 0) {
            return Math.max(64, overrideEnergyPerSec);
        }
        if (detectedEnergyPerSfTick > 0) {
            return computeElectricContainerEnergyPerSec(detectedEnergyPerSfTick, overheadMultiplier);
        }
        return Math.max(64, defaultBaselineEnergyPerSec);
    }

    /**
     * 解析非 {@code AContainer} 擴充電動機器之最終 1× 工時秒數（優先序：服主手動覆寫 ＞ 原機速度推算 ＞ 統一擴充基底）。
     */
    public static int resolveAddonElectricDurationSeconds(
            int overrideCraftSeconds,
            int detectedMachineRecipeTicks,
            int detectedSpeed,
            int defaultBaselineCraftSeconds
    ) {
        if (overrideCraftSeconds > 0) {
            return Math.max(1, overrideCraftSeconds);
        }
        if (detectedMachineRecipeTicks >= 0) {
            return computeElectricContainerDurationSeconds(detectedMachineRecipeTicks);
        }
        int base = Math.max(1, defaultBaselineCraftSeconds);
        if (detectedSpeed > 1) {
            return Math.max(1, (int) Math.ceil((double) base / detectedSpeed));
        }
        return base;
    }

    /**
     * 判斷指定 Slimefun 電動機器（{@code AContainer} 或 51 插件擴充電動加工機）是否為可安全納入自動組裝線之確定性加工核心，
     * 嚴格排除附魔／去魔／鐵砧／自動合成／發電機／核電／刷怪籠／儲物／隨機抽獎與無中生有產出型機器。
     */
    public static boolean isSafeElectricCoreCandidate(@Nullable String slimefunId, @Nullable String className) {
        if (slimefunId == null || slimefunId.isBlank()) return false;
        String id = slimefunId.trim().toUpperCase(Locale.ROOT);
        String cls = className == null ? "" : className.trim().toUpperCase(Locale.ROOT);

        String[] blockedKeywords = {
                "ENCHANTER", "DISENCHANTER", "AUTO_ANVIL", "AUTO_BREWER",
                "AUTO_CRAFTER", "VANILLA_AUTO_CRAFTER", "ENHANCED_AUTO_CRAFTER",
                "ARMOR_AUTO_CRAFTER", "MAGIC_AUTO_CRAFTER", "SMART_FACTORY",
                "SPAWNER", "GENERATOR", "NUCLEAR_REACTOR", "BIO_REACTOR", "NETHER_STAR_REACTOR", "SOLAR", "TURBINE",
                "CHARGING", "CAPACITOR", "CARGO", "TRASH", "STORAGE",
                "BARREL", "NETWORK", "ANDROID", "QUARRY", "MINER",
                "GEO_MINER", "OIL_PUMP", "DUST_WASHER", "GOLD_PAN",
                "LUCKY", "HOLOGRAM", "EXP_COLLECTOR", "BOOK_BINDER",
                "FLUID_PUMP", "TELEPORTER", "ELEVATOR", "BACKPACK",
                // 51 擴充常見無中生有／隨機模擬／環境功能機（非確定性雙向加工機）
                "VOID_HARVESTER", "SINGULARITY", "VIRTUAL_FARM", "TREE_GROWER",
                "GROWTH_CHAMBER", "SEED_PLANTER", "MOB_SIMULATION", "MOB_DATA",
                "STONEWORKS", "COBBLE_GEN", "COBBLESTONE_GEN", "MATERIAL_GEN",
                "DUST_EXTRACTOR", "RESOURCE_SYNTHESIZER", "MATERIAL_HIVE",
                "ATMOSPHERIC_HARVESTER", "OXYGEN_SEALER", "METEOR_ATTRACTOR",
                "WEATHER_CONTROLLER", "ANTIGRAVITY", "STIMULATOR"
        };
        for (String kw : blockedKeywords) {
            if (id.contains(kw) || cls.contains(kw)) {
                return false;
            }
        }
        return true;
    }

    // ===== 運行期機台主紀錄 =====

    public static final class ModularMachineRecord {
        private final String blockKey;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private final MachineType machineType;
        private final UUID ownerUuid;
        private final String ownerName;

        private MachineFacing facing;
        private MachineTheme theme;
        private boolean enabled;
        private boolean soundEnabled;
        private final RecipeMemorySlot[] recipeSlots = new RecipeMemorySlot[RECIPE_MEMORY_SLOTS];
        private final ItemStack[] moduleItems = new ItemStack[MODULE_ITEM_SLOTS];
        private boolean directGravelWash = false;
        private long totalCrafted;

        // 進行中作業（原位持久化防重啟吞料／刷物）
        private @Nullable String activeRecipeId;
        private @Nullable String activeRecipeName;
        private int activeParallel;
        private int progressSeconds;
        private int targetSeconds;
        private int activeColorRgb = 0x3F76E4;
        private final List<ItemStack> pendingOutputs = new ArrayList<>();

        // 執行期快取狀態
        private volatile MachineStatus status = MachineStatus.IDLE;
        private volatile @Nullable String structureError;
        private volatile @Nullable BlockPos errorPos;
        private volatile AssemblyCoreKind detectedCoreKind = AssemblyCoreKind.NONE;
        private volatile @Nullable String detectedAddonCoreId;
        private volatile @Nullable String detectedAddonCoreName;
        private volatile List<String> boundHatchKeys = List.of();
        private volatile int cachedEnergyStored = 0;
        private volatile int cachedEnergyCapacity = 0;
        private volatile int cachedEnergyMaxInputPerSec = 0;
        private volatile int cachedParallelMultiplier = 1;
        private volatile int cachedInputBusCount = 0;
        private volatile int cachedOutputBusCount = 0;
        private volatile int cachedEnergyHatchCount = 0;
        private volatile int cachedFluidHatchCount = 0;
        private volatile int recipeRoundRobinCursor = 0;
        private volatile float animPhase = 0.0f;
        private volatile boolean activeLavaBoosted = false;
        private volatile boolean activeBoneMealBoosted = false;
        private volatile @Nullable String activeSoulEntityName;
        private volatile int activeGreenhouseColorRgb = 0x4ADE80;
        private volatile boolean formedLastScan = false;
        private volatile boolean dirty = false;

        public ModularMachineRecord(
                String worldName,
                int x,
                int y,
                int z,
                MachineType machineType,
                MachineFacing facing,
                UUID ownerUuid,
                String ownerName
        ) {
            this.blockKey = ModularModels.blockKey(worldName, x, y, z);
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.machineType = machineType;
            this.facing = facing != null ? facing : MachineFacing.NORTH;
            this.ownerUuid = ownerUuid;
            this.ownerName = ownerName != null ? ownerName : "Unknown";
            this.theme = MachineTheme.INDUSTRIAL;
            this.enabled = true;
            this.soundEnabled = true;
        }

        public String blockKey() { return blockKey; }
        public String worldName() { return worldName; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public MachineType machineType() { return machineType; }
        public UUID ownerUuid() { return ownerUuid; }
        public String ownerName() { return ownerName; }

        public MachineFacing facing() { return facing; }
        public void setFacing(MachineFacing facing) { this.facing = facing; markDirty(); }

        public MachineTheme theme() { return theme; }
        public void setTheme(MachineTheme theme) { this.theme = theme != null ? theme : MachineTheme.INDUSTRIAL; markDirty(); }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; markDirty(); }

        public boolean isSoundEnabled() { return soundEnabled; }
        public void setSoundEnabled(boolean soundEnabled) { this.soundEnabled = soundEnabled; markDirty(); }

        public RecipeMemorySlot[] recipeSlots() { return recipeSlots; }

        public void setRecipeSlot(int idx, @Nullable RecipeMemorySlot slot) {
            if (idx < 0 || idx >= recipeSlots.length) return;
            recipeSlots[idx] = slot;
            markDirty();
        }

        public int countConfiguredRecipes() {
            int c = 0;
            for (RecipeMemorySlot s : recipeSlots) {
                if (s != null) c++;
            }
            return c;
        }

        public ItemStack[] moduleItems() { return moduleItems; }

        public @Nullable ItemStack getModuleItem(int idx) {
            if (idx < 0 || idx >= moduleItems.length) return null;
            return moduleItems[idx];
        }

        public void setModuleItem(int idx, @Nullable ItemStack item) {
            if (idx < 0 || idx >= moduleItems.length) return;
            moduleItems[idx] = (item == null || item.getType().isAir() || item.getAmount() <= 0) ? null : item.clone();
            markDirty();
        }

        public int countModuleItems() {
            int c = 0;
            for (ItemStack s : moduleItems) {
                if (s != null && !s.getType().isAir() && s.getAmount() > 0) c++;
            }
            return c;
        }

        public boolean isDirectGravelWash() { return directGravelWash; }

        public void setDirectGravelWash(boolean directGravelWash) {
            this.directGravelWash = directGravelWash;
            markDirty();
        }

        public String encodeExtraFlags() {
            return directGravelWash ? "direct_wash=1" : "";
        }

        public void decodeExtraFlags(@Nullable String raw) {
            this.directGravelWash = raw != null && raw.contains("direct_wash=1");
        }

        public boolean isActiveBoneMealBoosted() { return activeBoneMealBoosted; }
        public void setActiveBoneMealBoosted(boolean boosted) { this.activeBoneMealBoosted = boosted; }

        public @Nullable String activeSoulEntityName() { return activeSoulEntityName; }
        public void setActiveSoulEntityName(@Nullable String name) { this.activeSoulEntityName = name; }

        public int activeGreenhouseColorRgb() { return activeGreenhouseColorRgb; }
        public void setActiveGreenhouseColorRgb(int rgb) { this.activeGreenhouseColorRgb = rgb; }

        public long totalCrafted() { return totalCrafted; }
        public void setTotalCrafted(long totalCrafted) { this.totalCrafted = Math.max(0L, totalCrafted); }
        public void addTotalCrafted(long delta) { if (delta > 0) { this.totalCrafted += delta; markDirty(); } }

        public @Nullable String activeRecipeId() { return activeRecipeId; }
        public @Nullable String activeRecipeName() { return activeRecipeName; }
        public int activeParallel() { return activeParallel; }
        public int progressSeconds() { return progressSeconds; }
        public int targetSeconds() { return targetSeconds; }
        public int activeColorRgb() { return activeColorRgb; }
        public boolean hasActiveJob() { return activeRecipeId != null && targetSeconds > 0; }

        public void startJob(String recipeId, String recipeName, int parallel, int targetSeconds, int colorRgb) {
            this.activeRecipeId = recipeId;
            this.activeRecipeName = recipeName;
            this.activeParallel = Math.max(1, parallel);
            this.progressSeconds = 0;
            this.targetSeconds = Math.max(1, targetSeconds);
            this.activeColorRgb = colorRgb;
            markDirty();
        }

        public void restoreJobState(
                @Nullable String recipeId,
                @Nullable String recipeName,
                int parallel,
                int progress,
                int target,
                int colorRgb
        ) {
            this.activeRecipeId = (recipeId != null && !recipeId.isBlank()) ? recipeId : null;
            this.activeRecipeName = recipeName;
            this.activeParallel = Math.max(0, parallel);
            this.progressSeconds = Math.max(0, progress);
            this.targetSeconds = Math.max(0, target);
            this.activeColorRgb = colorRgb != 0 ? colorRgb : 0x3F76E4;
        }

        public void advanceProgressSeconds(int delta) {
            this.progressSeconds = Math.min(this.targetSeconds, this.progressSeconds + Math.max(0, delta));
            markDirty();
        }

        public void clearActiveJob() {
            this.activeRecipeId = null;
            this.activeRecipeName = null;
            this.activeParallel = 0;
            this.progressSeconds = 0;
            this.targetSeconds = 0;
            markDirty();
        }

        public List<ItemStack> pendingOutputs() { return pendingOutputs; }
        public boolean hasPendingOutputs() { return !pendingOutputs.isEmpty(); }

        public MachineStatus status() { return status; }
        public void setStatus(MachineStatus status) { this.status = status; }

        public @Nullable String structureError() { return structureError; }
        public @Nullable BlockPos errorPos() { return errorPos; }
        public void setStructureError(@Nullable String error, @Nullable BlockPos pos) {
            this.structureError = error;
            this.errorPos = pos;
        }

        public AssemblyCoreKind detectedCoreKind() { return detectedCoreKind; }
        public @Nullable String detectedAddonCoreId() { return detectedAddonCoreId; }
        public @Nullable String detectedAddonCoreName() { return detectedAddonCoreName; }

        public void setDetectedCore(AssemblyCoreKind kind, @Nullable String addonId, @Nullable String addonName) {
            this.detectedCoreKind = kind != null ? kind : AssemblyCoreKind.NONE;
            this.detectedAddonCoreId = addonId;
            this.detectedAddonCoreName = addonName;
        }

        public List<String> boundHatchKeys() { return boundHatchKeys; }
        public void setBoundHatchKeys(List<String> keys) {
            this.boundHatchKeys = keys == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(keys)));
        }

        public int cachedEnergyStored() { return cachedEnergyStored; }
        public int cachedEnergyCapacity() { return cachedEnergyCapacity; }
        public int cachedEnergyMaxInputPerSec() { return cachedEnergyMaxInputPerSec; }
        public void setCachedEnergy(int stored, int capacity, int maxInputPerSec) {
            this.cachedEnergyStored = Math.max(0, stored);
            this.cachedEnergyCapacity = Math.max(0, capacity);
            this.cachedEnergyMaxInputPerSec = Math.max(0, maxInputPerSec);
        }

        public int cachedParallelMultiplier() { return cachedParallelMultiplier; }
        public void setCachedParallelMultiplier(int mult) { this.cachedParallelMultiplier = Math.max(1, mult); }

        public int cachedInputBusCount() { return cachedInputBusCount; }
        public int cachedOutputBusCount() { return cachedOutputBusCount; }
        public int cachedEnergyHatchCount() { return cachedEnergyHatchCount; }
        public int cachedFluidHatchCount() { return cachedFluidHatchCount; }
        public void setCachedHatchCounts(int in, int out, int en, int fl) {
            this.cachedInputBusCount = in;
            this.cachedOutputBusCount = out;
            this.cachedEnergyHatchCount = en;
            this.cachedFluidHatchCount = fl;
        }

        public int nextRecipeCursor() {
            int cur = recipeRoundRobinCursor;
            recipeRoundRobinCursor = (recipeRoundRobinCursor + 1) % RECIPE_MEMORY_SLOTS;
            return cur;
        }

        public float animPhase() { return animPhase; }
        public void advanceAnimPhase(float step) {
            this.animPhase = (this.animPhase + step) % (float) (Math.PI * 2.0);
        }

        public boolean isActiveLavaBoosted() { return activeLavaBoosted; }
        public void setActiveLavaBoosted(boolean boosted) { this.activeLavaBoosted = boosted; }

        public boolean wasFormedLastScan() { return formedLastScan; }
        public void setFormedLastScan(boolean formed) { this.formedLastScan = formed; }

        public boolean isDirty() { return dirty; }
        public void markDirty() { this.dirty = true; }
        public void clearDirty() { this.dirty = false; }
    }
}
