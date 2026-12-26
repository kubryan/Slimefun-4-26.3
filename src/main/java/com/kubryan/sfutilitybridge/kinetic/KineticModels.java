package com.kubryan.sfutilitybridge.kinetic;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 動能綠能工坊（Kinetic Green Power）核心資料模型：
 * 涵蓋風力風車（Windmill）與水力水車（Waterwheel）兩大自然巨構、4+4 套免費外觀主題、
 * 1～8 枚模組化轉子、進階升級模組與即時環境診斷狀態。
 */
public final class KineticModels {

    public static final String WINDMILL_CORE_ID = "SFU_WINDMILL_CORE";
    public static final String WINDMILL_RIG_ID = "SFU_WINDMILL_RIG";
    public static final String WATERWHEEL_CORE_ID = "SFU_WATERWHEEL_CORE";
    public static final String WATERWHEEL_RIG_ID = "SFU_WATERWHEEL_RIG";

    public static final String WIND_BLADE_ID = "SFU_WIND_BLADE";
    public static final String WATER_BUCKET_ID = "SFU_WATER_BUCKET_WHEEL";
    public static final String GEARBOX_UPGRADE_ID = "SFU_KINETIC_GEARBOX";
    public static final String TURBO_BEARING_UPGRADE_ID = "SFU_KINETIC_TURBO_BEARING";

    public static final int MIN_ROTORS = 1;
    public static final int MAX_ROTORS = 8;

    private KineticModels() {
    }

    public enum KineticGeneratorType {
        WINDMILL(
                WINDMILL_CORE_ID,
                WINDMILL_RIG_ID,
                WIND_BLADE_ID,
                "風力發電機",
                "&b&l大型旋轉風力風車",
                "風帆葉片",
                Material.WAXED_COPPER_BULB,
                Material.DEEPSLATE_BRICKS,
                384,
                1.35
        ),
        WATERWHEEL(
                WATERWHEEL_CORE_ID,
                WATERWHEEL_RIG_ID,
                WATER_BUCKET_ID,
                "水力發電機",
                "&3&l大型旋轉水力水車",
                "水車斗組",
                Material.WAXED_WEATHERED_COPPER_BULB,
                Material.STONE_BRICKS,
                512,
                1.40
        );

        private final String coreItemId;
        private final String multiblockItemId;
        private final String rotorItemId;
        private final String shortLabel;
        private final String displayName;
        private final String rotorLabel;
        private final Material coreMaterial;
        private final Material rigIconMaterial;
        private final int defaultMaxOutputPerSec;
        private final double hubForwardOffset;

        KineticGeneratorType(
                String coreItemId,
                String multiblockItemId,
                String rotorItemId,
                String shortLabel,
                String displayName,
                String rotorLabel,
                Material coreMaterial,
                Material rigIconMaterial,
                int defaultMaxOutputPerSec,
                double hubForwardOffset
        ) {
            this.coreItemId = coreItemId;
            this.multiblockItemId = multiblockItemId;
            this.rotorItemId = rotorItemId;
            this.shortLabel = shortLabel;
            this.displayName = displayName;
            this.rotorLabel = rotorLabel;
            this.coreMaterial = coreMaterial;
            this.rigIconMaterial = rigIconMaterial;
            this.defaultMaxOutputPerSec = defaultMaxOutputPerSec;
            this.hubForwardOffset = hubForwardOffset;
        }

        public String coreItemId() { return coreItemId; }
        public String multiblockItemId() { return multiblockItemId; }
        public String rotorItemId() { return rotorItemId; }
        public String shortLabel() { return shortLabel; }
        public String displayName() { return displayName; }
        public String rotorLabel() { return rotorLabel; }
        public Material coreMaterial() { return coreMaterial; }
        public Material rigIconMaterial() { return rigIconMaterial; }
        public int defaultMaxOutputPerSec() { return defaultMaxOutputPerSec; }
        public double hubForwardOffset() { return hubForwardOffset; }

        public static @Nullable KineticGeneratorType fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
    }

    public enum KineticFacing {
        NORTH(0, -1, BlockFace.NORTH, "北方 (-Z)"),
        EAST(1, 0, BlockFace.EAST, "東方 (+X)"),
        SOUTH(0, 1, BlockFace.SOUTH, "南方 (+Z)"),
        WEST(-1, 0, BlockFace.WEST, "西方 (-X)");

        private final int dx;
        private final int dz;
        private final BlockFace blockFace;
        private final String displayName;

        KineticFacing(int dx, int dz, BlockFace blockFace, String displayName) {
            this.dx = dx;
            this.dz = dz;
            this.blockFace = blockFace;
            this.displayName = displayName;
        }

        public int dx() { return dx; }
        public int dz() { return dz; }
        public BlockFace blockFace() { return blockFace; }
        public String displayName() { return displayName; }

        /** 輪盤水平切線單位向量 X（與朝向垂直） */
        public int rightX() { return -dz; }
        /** 輪盤水平切線單位向量 Z（與朝向垂直） */
        public int rightZ() { return dx; }

        public KineticFacing rotateClockwise() {
            KineticFacing[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static KineticFacing fromPlayerFacing(BlockFace face) {
            if (face == null) return NORTH;
            return switch (face) {
                case NORTH -> SOUTH;
                case SOUTH -> NORTH;
                case EAST -> WEST;
                case WEST -> EAST;
                default -> NORTH;
            };
        }

        public static KineticFacing fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return NORTH;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NORTH;
            }
        }
    }

    public enum KineticTheme {
        // ===== 風力風車 4 套免費主題 =====
        DUTCH_WOOD(
                KineticGeneratorType.WINDMILL,
                "荷蘭木帆",
                Material.OAK_PLANKS,
                Material.DARK_OAK_LOG,
                Material.OAK_PLANKS,
                Material.WHITE_WOOL,
                Material.WAXED_COPPER_BLOCK
        ),
        MODERN_TURBINE(
                KineticGeneratorType.WINDMILL,
                "現代三葉白風機",
                Material.SMOOTH_QUARTZ,
                Material.IRON_BLOCK,
                Material.WHITE_CONCRETE,
                Material.SMOOTH_QUARTZ,
                Material.SEA_LANTERN
        ),
        INDUSTRIAL_COPPER(
                KineticGeneratorType.WINDMILL,
                "工業銅鐵風機",
                Material.WAXED_COPPER_BLOCK,
                Material.DEEPSLATE_TILES,
                Material.WAXED_COPPER_BLOCK,
                Material.LIGHT_GRAY_CONCRETE,
                Material.IRON_BLOCK
        ),
        SAKURA_ZEN(
                KineticGeneratorType.WINDMILL,
                "櫻花和風風車",
                Material.CHERRY_PLANKS,
                Material.CHERRY_LOG,
                Material.CHERRY_PLANKS,
                Material.PINK_WOOL,
                Material.WHITE_WOOL
        ),

        // ===== 水力水車 4 套免費主題 =====
        OAK_MILL(
                KineticGeneratorType.WATERWHEEL,
                "古樸橡木水車",
                Material.OAK_LOG,
                Material.DARK_OAK_LOG,
                Material.OAK_PLANKS,
                Material.SPRUCE_PLANKS,
                Material.IRON_BLOCK
        ),
        DEEPSLATE_IRON(
                KineticGeneratorType.WATERWHEEL,
                "鍛鐵深板岩水車",
                Material.DEEPSLATE_BRICKS,
                Material.IRON_BLOCK,
                Material.POLISHED_DEEPSLATE,
                Material.IRON_BLOCK,
                Material.WAXED_COPPER_BLOCK
        ),
        COPPER_INDUSTRIAL(
                KineticGeneratorType.WATERWHEEL,
                "工業銅鉚釘水車",
                Material.WAXED_COPPER_BLOCK,
                Material.WAXED_OXIDIZED_COPPER,
                Material.WAXED_COPPER_BLOCK,
                Material.DIORITE,
                Material.DEEPSLATE_TILES
        ),
        BAMBOO_ZEN(
                KineticGeneratorType.WATERWHEEL,
                "竹林和風水車",
                Material.BAMBOO_BLOCK,
                Material.BAMBOO_MOSAIC,
                Material.BAMBOO_PLANKS,
                Material.STRIPPED_BAMBOO_BLOCK,
                Material.MOSSY_STONE_BRICKS
        );

        private final KineticGeneratorType generatorType;
        private final String displayName;
        private final Material iconMaterial;
        private final Material hubMaterial;
        private final Material spokeMaterial;
        private final Material bladeMaterial;
        private final Material trimMaterial;

        KineticTheme(
                KineticGeneratorType generatorType,
                String displayName,
                Material iconMaterial,
                Material hubMaterial,
                Material spokeMaterial,
                Material bladeMaterial,
                Material trimMaterial
        ) {
            this.generatorType = generatorType;
            this.displayName = displayName;
            this.iconMaterial = iconMaterial;
            this.hubMaterial = hubMaterial;
            this.spokeMaterial = spokeMaterial;
            this.bladeMaterial = bladeMaterial;
            this.trimMaterial = trimMaterial;
        }

        public KineticGeneratorType generatorType() { return generatorType; }
        public String displayName() { return displayName; }
        public Material iconMaterial() { return iconMaterial; }
        public Material hubMaterial() { return hubMaterial; }
        public Material spokeMaterial() { return spokeMaterial; }
        public Material bladeMaterial() { return bladeMaterial; }
        public Material trimMaterial() { return trimMaterial; }

        public static KineticTheme defaultFor(KineticGeneratorType type) {
            return (type == KineticGeneratorType.WATERWHEEL) ? OAK_MILL : DUTCH_WOOD;
        }

        public KineticTheme nextFor(KineticGeneratorType type) {
            List<KineticTheme> matching = new ArrayList<>();
            for (KineticTheme t : values()) {
                if (t.generatorType == type) {
                    matching.add(t);
                }
            }
            int idx = matching.indexOf(this);
            return matching.get((idx + 1) % matching.size());
        }

        public static KineticTheme fromName(@Nullable String raw, KineticGeneratorType type) {
            if (raw != null && !raw.isBlank()) {
                try {
                    KineticTheme parsed = valueOf(raw.trim().toUpperCase(Locale.ROOT));
                    if (parsed.generatorType == type) {
                        return parsed;
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            return defaultFor(type);
        }
    }

    public enum KineticUpgradeType {
        NONE(null, "無升級模組", Material.GRAY_STAINED_GLASS_PANE, "&7尚未安裝進階升級模組"),
        GEARBOX(
                GEARBOX_UPGRADE_ID,
                "高速增速齒輪箱",
                Material.PISTON,
                "&a+25% 發電出力 &8｜ &b+30% 旋轉速度"
        ),
        TURBO_BEARING(
                TURBO_BEARING_UPGRADE_ID,
                "暴風水力增幅軸承",
                Material.LIGHTNING_ROD,
                "&b風車雨雪／雷暴大幅增幅 &8｜ &3水車瀑布與流速大幅增幅"
        );

        private final @Nullable String slimefunItemId;
        private final String displayName;
        private final Material iconMaterial;
        private final String summary;

        KineticUpgradeType(@Nullable String slimefunItemId, String displayName, Material iconMaterial, String summary) {
            this.slimefunItemId = slimefunItemId;
            this.displayName = displayName;
            this.iconMaterial = iconMaterial;
            this.summary = summary;
        }

        public @Nullable String slimefunItemId() { return slimefunItemId; }
        public String displayName() { return displayName; }
        public Material iconMaterial() { return iconMaterial; }
        public String summary() { return summary; }

        public static KineticUpgradeType fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return NONE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }

        public static @Nullable KineticUpgradeType fromSlimefunId(@Nullable String sfId) {
            if (sfId == null || sfId.isBlank()) return null;
            for (KineticUpgradeType t : values()) {
                if (t.slimefunItemId != null && t.slimefunItemId.equalsIgnoreCase(sfId)) {
                    return t;
                }
            }
            return null;
        }
    }

    public enum GeneratorStatus {
        RUNNING("&a● 運轉發電中"),
        PAUSED("&7⏸ 已手動暫停"),
        NO_ROTOR("&e⚠ 尚未安裝葉片／水車斗"),
        INVALID_RIG("&c✘ 3×3×3 機座結構不完整"),
        BLOCKED("&c✘ 旋轉空間遭方塊嚴重阻擋"),
        NO_WATER("&c✘ 水流接觸不足（至少需 3 格水）");

        private final String badge;

        GeneratorStatus(String badge) {
            this.badge = badge;
        }

        public String badge() { return badge; }
    }

    public record BlockedPos(int x, int y, int z) {
    }

    public static String toBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + ":" + y + ":" + z;
    }

    /**
     * 單座風力風車／水力水車完整持久化與執行期狀態。
     */
    public static final class KineticGeneratorRecord {
        private final String blockKey;
        private final KineticGeneratorType type;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private final UUID ownerUuid;
        private String ownerName;

        private KineticFacing facing;
        private KineticTheme theme;
        private int rotorCount;
        private KineticUpgradeType upgrade;
        private boolean enabled;
        private boolean soundEnabled;

        // 執行期快取（不落盤，啟動／每 5 秒重算）
        private volatile GeneratorStatus status = GeneratorStatus.NO_ROTOR;
        private volatile String rigError = null;
        private volatile int currentOutputPerSec = 0;
        private volatile double clearanceRatio = 1.0;
        private volatile double waterWeightedCount = 0.0;
        private volatile boolean hasWaterfall = false;
        private volatile int wakeNeighborCount = 0;
        private volatile List<BlockedPos> blockedSamples = List.of();
        private volatile boolean dirty = false;

        public KineticGeneratorRecord(
                String blockKey,
                KineticGeneratorType type,
                String worldName,
                int x,
                int y,
                int z,
                UUID ownerUuid,
                String ownerName,
                KineticFacing facing,
                KineticTheme theme,
                int rotorCount,
                KineticUpgradeType upgrade,
                boolean enabled,
                boolean soundEnabled
        ) {
            this.blockKey = blockKey;
            this.type = type;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.ownerUuid = ownerUuid;
            this.ownerName = ownerName != null ? ownerName : "Unknown";
            this.facing = facing != null ? facing : KineticFacing.NORTH;
            this.theme = (theme != null && theme.generatorType() == type) ? theme : KineticTheme.defaultFor(type);
            this.rotorCount = Math.clamp(rotorCount, 0, MAX_ROTORS);
            this.upgrade = upgrade != null ? upgrade : KineticUpgradeType.NONE;
            this.enabled = enabled;
            this.soundEnabled = soundEnabled;
        }

        public String blockKey() { return blockKey; }
        public KineticGeneratorType type() { return type; }
        public String worldName() { return worldName; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public UUID ownerUuid() { return ownerUuid; }
        public String ownerName() { return ownerName; }
        public void setOwnerName(String name) { if (name != null && !name.isBlank()) this.ownerName = name; }

        public KineticFacing facing() { return facing; }
        public void setFacing(KineticFacing facing) { this.facing = facing; this.dirty = true; }

        public KineticTheme theme() { return theme; }
        public void setTheme(KineticTheme theme) {
            if (theme != null && theme.generatorType() == this.type) {
                this.theme = theme;
                this.dirty = true;
            }
        }

        public int rotorCount() { return rotorCount; }
        public void setRotorCount(int count) {
            this.rotorCount = Math.clamp(count, 0, MAX_ROTORS);
            this.dirty = true;
        }

        public KineticUpgradeType upgrade() { return upgrade; }
        public void setUpgrade(KineticUpgradeType upgrade) {
            this.upgrade = upgrade != null ? upgrade : KineticUpgradeType.NONE;
            this.dirty = true;
        }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; this.dirty = true; }

        public boolean isSoundEnabled() { return soundEnabled; }
        public void setSoundEnabled(boolean soundEnabled) { this.soundEnabled = soundEnabled; this.dirty = true; }

        public GeneratorStatus status() { return status; }
        public void setStatus(GeneratorStatus status) { this.status = status; }

        public @Nullable String rigError() { return rigError; }
        public void setRigError(@Nullable String rigError) { this.rigError = rigError; }

        public int currentOutputPerSec() { return currentOutputPerSec; }
        public void setCurrentOutputPerSec(int outputPerSec) { this.currentOutputPerSec = Math.max(0, outputPerSec); }

        public double clearanceRatio() { return clearanceRatio; }
        public void setClearanceRatio(double ratio) { this.clearanceRatio = Math.clamp(ratio, 0.0, 1.0); }

        public double waterWeightedCount() { return waterWeightedCount; }
        public void setWaterWeightedCount(double count) { this.waterWeightedCount = Math.max(0.0, count); }

        public boolean hasWaterfall() { return hasWaterfall; }
        public void setHasWaterfall(boolean hasWaterfall) { this.hasWaterfall = hasWaterfall; }

        public int wakeNeighborCount() { return wakeNeighborCount; }
        public void setWakeNeighborCount(int wakeNeighborCount) { this.wakeNeighborCount = Math.max(0, wakeNeighborCount); }

        public List<BlockedPos> blockedSamples() { return blockedSamples; }
        public void setBlockedSamples(List<BlockedPos> samples) {
            this.blockedSamples = samples != null ? List.copyOf(samples) : List.of();
        }

        public boolean isDirty() { return dirty; }
        public void clearDirty() { this.dirty = false; }
        public void markDirty() { this.dirty = true; }
    }
}
