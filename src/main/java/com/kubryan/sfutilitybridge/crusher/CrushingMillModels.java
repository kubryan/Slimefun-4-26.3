package com.kubryan.sfutilitybridge.crusher;

import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/**
 * 巨型雙齒輪粉碎磨坊（Giant Crushing Mill）核心資料模型、加工模式、4 套跨風格主題與 2 格升級模組定義。
 */
public final class CrushingMillModels {

    public static final String CORE_ID = "SFU_CRUSHING_MILL_CORE";
    public static final String RIG_ID = "SFU_CRUSHING_MILL_RIG";
    public static final String UPGRADE_OVERCLOCK_ID = "SFU_CRUSHER_OVERCLOCK";
    public static final String UPGRADE_FORTUNE_ID = "SFU_CRUSHER_FORTUNE";
    public static final String UPGRADE_SMELTER_ID = "SFU_CRUSHER_SMELTER";

    public static final int INPUT_SLOT_COUNT = 18;
    public static final int OUTPUT_SLOT_COUNT = 18;
    public static final int UPGRADE_SLOT_COUNT = 2;
    public static final int ENERGY_CAPACITY = 8192;

    private CrushingMillModels() {
    }

    public static String toBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + "," + y + "," + z;
    }

    public enum CrushingMode {
        SINGLE_STAGE(
                "&e單步粉碎模式",
                Material.GRAVEL,
                48,
                "圓石→礫石→篩礦→九大礦粉＋小石塊；支援原版礦石與全服擴充 ORE_CRUSHER"
        ),
        ORE_PIPELINE(
                "&b一條龍直出礦粉",
                Material.IRON_ORE,
                120,
                "圓石／壓縮圓石／礫石／石材直接多段連破出九大礦粉＋小石塊（省 3 機串接）"
        ),
        ALL_IN_ONE(
                "&a綜合精工＆萬用研磨",
                Material.WHEAT,
                56,
                "單步礦業＋原版高倍率精工（木板／骨粉／烈焰粉／線）＋全服擴充 GRIND_STONE"
        );

        private final String displayName;
        private final Material icon;
        private final int baseEnergyPerUnit;
        private final String description;

        CrushingMode(String displayName, Material icon, int baseEnergyPerUnit, String description) {
            this.displayName = displayName;
            this.icon = icon;
            this.baseEnergyPerUnit = baseEnergyPerUnit;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public Material icon() { return icon; }
        public int baseEnergyPerUnit() { return baseEnergyPerUnit; }
        public String description() { return description; }

        public CrushingMode next() {
            CrushingMode[] arr = values();
            return arr[(ordinal() + 1) % arr.length];
        }

        public static CrushingMode fromString(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return SINGLE_STAGE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return SINGLE_STAGE;
            }
        }
    }

    public enum CrushingTheme {
        INDUSTRIAL(
                "&6🏭 工業重工",
                Material.WAXED_COPPER_BLOCK,
                Material.DEEPSLATE_BRICKS,
                Material.IRON_BLOCK,
                Material.WAXED_COPPER_BLOCK,
                Material.POLISHED_DEEPSLATE,
                Particle.FLAME,
                "深板岩巨齒＋鍛鐵軸心＋銅鉚釘＋炙熱火花"
        ),
        ARCANE(
                "&d🔮 奧術魔導",
                Material.AMETHYST_BLOCK,
                Material.AMETHYST_BLOCK,
                Material.CRYING_OBSIDIAN,
                Material.PURPLE_STAINED_GLASS,
                Material.PURPUR_PILLAR,
                Particle.ENCHANT,
                "紫水晶巨輪＋哭泣黑曜石軸心＋奧術符文粒子"
        ),
        SAKURA_ZEN(
                "&d🌸 和風木構",
                Material.CHERRY_LOG,
                Material.STRIPPED_CHERRY_WOOD,
                Material.SMOOTH_STONE,
                Material.GOLD_BLOCK,
                Material.BAMBOO_MOSAIC,
                Particle.CHERRY_LEAVES,
                "櫻花竹木水磨巨輪＋平滑石磨轂＋櫻瓣飛舞"
        ),
        CYBER_MODERN(
                "&b💎 未來科技",
                Material.SEA_LANTERN,
                Material.SMOOTH_QUARTZ,
                Material.SEA_LANTERN,
                Material.CYAN_CONCRETE,
                Material.IRON_BLOCK,
                Particle.ELECTRIC_SPARK,
                "離子石英巨輪＋海晶燈發光軸心＋青色電弧"
        );

        private final String displayName;
        private final Material icon;
        private final Material rimMaterial;
        private final Material hubMaterial;
        private final Material toothMaterial;
        private final Material innerMaterial;
        private final Particle sparkParticle;
        private final String description;

        CrushingTheme(
                String displayName,
                Material icon,
                Material rimMaterial,
                Material hubMaterial,
                Material toothMaterial,
                Material innerMaterial,
                Particle sparkParticle,
                String description
        ) {
            this.displayName = displayName;
            this.icon = icon;
            this.rimMaterial = rimMaterial;
            this.hubMaterial = hubMaterial;
            this.toothMaterial = toothMaterial;
            this.innerMaterial = innerMaterial;
            this.sparkParticle = sparkParticle;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public Material icon() { return icon; }
        public Material rimMaterial() { return rimMaterial; }
        public Material hubMaterial() { return hubMaterial; }
        public Material toothMaterial() { return toothMaterial; }
        public Material innerMaterial() { return innerMaterial; }
        public Particle sparkParticle() { return sparkParticle; }
        public String description() { return description; }

        public CrushingTheme next() {
            CrushingTheme[] arr = values();
            return arr[(ordinal() + 1) % arr.length];
        }

        public static CrushingTheme fromString(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return INDUSTRIAL;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return INDUSTRIAL;
            }
        }
    }

    public enum CrushingUpgradeType {
        NONE("&7無升級模組", null, Material.GRAY_STAINED_GLASS_PANE, "點此放入升級模組"),
        OVERCLOCK(
                "&e⚡ 超頻液壓驅動軸",
                UPGRADE_OVERCLOCK_ID,
                Material.PISTON,
                "批次 4→12（速度 3×）、齒輪加速 1.8×、耗電 ×2.0"
        ),
        FORTUNE(
                "&a🍀 精選磁力分選芯",
                UPGRADE_FORTUNE_ID,
                Material.COMPASS,
                "礦業主線＆礦塊高機率暴擊額外礦粉（不套用終局稀有擴充防失衡）、耗電 ×1.25"
        ),
        SMELTER(
                "&c🔥 高溫電弧燒結模塊",
                UPGRADE_SMELTER_ID,
                Material.BLAST_FURNACE,
                "自動將產出之金屬礦粉熱熔為金屬錠（鐵/4K金/黏液銅/錫銀鉛鋁鋅鎂＋擴充粉）、耗電 ×1.4"
        );

        private final String displayName;
        private final @Nullable String slimefunId;
        private final Material icon;
        private final String description;

        CrushingUpgradeType(String displayName, @Nullable String slimefunId, Material icon, String description) {
            this.displayName = displayName;
            this.slimefunId = slimefunId;
            this.icon = icon;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public @Nullable String slimefunId() { return slimefunId; }
        public Material icon() { return icon; }
        public String description() { return description; }

        public static @Nullable CrushingUpgradeType fromSlimefunId(@Nullable String sfId) {
            if (sfId == null || sfId.isBlank()) return null;
            for (CrushingUpgradeType u : values()) {
                if (u.slimefunId != null && u.slimefunId.equalsIgnoreCase(sfId)) {
                    return u;
                }
            }
            return null;
        }

        public static CrushingUpgradeType fromString(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return NONE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }
    }

    public enum MillFacing {
        NORTH("北 (雙輪沿東西向)", true),
        EAST("東 (雙輪沿南北向)", false),
        SOUTH("南 (雙輪沿東西向)", true),
        WEST("西 (雙輪沿南北向)", false);

        private final String displayName;
        private final boolean wheelsAlongX;

        MillFacing(String displayName, boolean wheelsAlongX) {
            this.displayName = displayName;
            this.wheelsAlongX = wheelsAlongX;
        }

        public String displayName() { return displayName; }
        public boolean wheelsAlongX() { return wheelsAlongX; }

        public MillFacing rotateClockwise() {
            return switch (this) {
                case NORTH -> EAST;
                case EAST -> SOUTH;
                case SOUTH -> WEST;
                case WEST -> NORTH;
            };
        }

        public static MillFacing fromYaw(float yaw) {
            float norm = ((yaw % 360f) + 360f) % 360f;
            if (norm >= 315f || norm < 45f) return SOUTH;
            if (norm < 135f) return WEST;
            if (norm < 225f) return NORTH;
            return EAST;
        }

        public static MillFacing fromString(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return NORTH;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NORTH;
            }
        }
    }

    public enum MillStatus {
        CRUSHING("&a⚙ 高速粉碎中"),
        IDLE("&b✦ 待命空轉中"),
        NO_POWER("&c⚡ 電力不足"),
        OUTPUT_FULL("&e⚠ 輸出槽已滿"),
        INVALID_RIG("&c✖ 5×5×4 機座不完整"),
        DISABLED("&7⏸ 已暫停");

        private final String badge;

        MillStatus(String badge) {
            this.badge = badge;
        }

        public String badge() { return badge; }
    }

    public record BlockedPos(int x, int y, int z, String expectedLabel) {
    }

    /**
     * 單座巨型雙齒輪粉碎磨坊的持久化與執行期狀態。
     */
    public static final class CrushingMillRecord {
        private final String blockKey;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private final UUID ownerUuid;
        private String ownerName;

        private MillFacing facing;
        private CrushingMode mode;
        private CrushingTheme theme;
        private final CrushingUpgradeType[] upgrades = new CrushingUpgradeType[]{
                CrushingUpgradeType.NONE,
                CrushingUpgradeType.NONE
        };
        private boolean enabled;
        private boolean soundEnabled;
        private long pendingCobbleQueue;
        private long totalProcessed;

        private final ItemStack[] inputSlots = new ItemStack[INPUT_SLOT_COUNT];
        private final ItemStack[] outputSlots = new ItemStack[OUTPUT_SLOT_COUNT];

        // 執行期快取（不落盤）
        private volatile MillStatus status = MillStatus.IDLE;
        private volatile @Nullable String rigError;
        private volatile @Nullable BlockedPos rigErrorPos;
        private volatile @Nullable ItemStack activeVisualItem;
        private volatile long activeVisualUntilMs = 0L;
        private volatile int lastCharge = 0;
        private float currentAngleRad = 0.0f;
        private volatile boolean dirty = false;

        public CrushingMillRecord(
                String blockKey,
                String worldName,
                int x,
                int y,
                int z,
                UUID ownerUuid,
                String ownerName,
                MillFacing facing,
                CrushingMode mode,
                CrushingTheme theme,
                CrushingUpgradeType upgrade0,
                CrushingUpgradeType upgrade1,
                boolean enabled,
                boolean soundEnabled,
                long pendingCobbleQueue,
                long totalProcessed
        ) {
            this.blockKey = blockKey;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.ownerUuid = ownerUuid;
            this.ownerName = (ownerName != null && !ownerName.isBlank()) ? ownerName : "Unknown";
            this.facing = facing != null ? facing : MillFacing.NORTH;
            this.mode = mode != null ? mode : CrushingMode.SINGLE_STAGE;
            this.theme = theme != null ? theme : CrushingTheme.INDUSTRIAL;
            this.upgrades[0] = upgrade0 != null ? upgrade0 : CrushingUpgradeType.NONE;
            this.upgrades[1] = upgrade1 != null ? upgrade1 : CrushingUpgradeType.NONE;
            this.enabled = enabled;
            this.soundEnabled = soundEnabled;
            this.pendingCobbleQueue = Math.max(0L, pendingCobbleQueue);
            this.totalProcessed = Math.max(0L, totalProcessed);
        }

        public String blockKey() { return blockKey; }
        public String worldName() { return worldName; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public UUID ownerUuid() { return ownerUuid; }
        public String ownerName() { return ownerName; }
        public void setOwnerName(String ownerName) {
            if (ownerName != null && !ownerName.isBlank() && !ownerName.equals(this.ownerName)) {
                this.ownerName = ownerName;
                this.dirty = true;
            }
        }

        public MillFacing facing() { return facing; }
        public void setFacing(MillFacing facing) {
            if (facing != null && facing != this.facing) {
                this.facing = facing;
                this.dirty = true;
            }
        }

        public CrushingMode mode() { return mode; }
        public void setMode(CrushingMode mode) {
            if (mode != null && mode != this.mode) {
                this.mode = mode;
                this.dirty = true;
            }
        }

        public CrushingTheme theme() { return theme; }
        public void setTheme(CrushingTheme theme) {
            if (theme != null && theme != this.theme) {
                this.theme = theme;
                this.dirty = true;
            }
        }

        public CrushingUpgradeType getUpgrade(int slot) {
            return (slot >= 0 && slot < UPGRADE_SLOT_COUNT) ? upgrades[slot] : CrushingUpgradeType.NONE;
        }

        public void setUpgrade(int slot, CrushingUpgradeType type) {
            if (slot >= 0 && slot < UPGRADE_SLOT_COUNT) {
                CrushingUpgradeType safe = type != null ? type : CrushingUpgradeType.NONE;
                if (upgrades[slot] != safe) {
                    upgrades[slot] = safe;
                    this.dirty = true;
                }
            }
        }

        public boolean hasUpgrade(CrushingUpgradeType type) {
            if (type == null || type == CrushingUpgradeType.NONE) return false;
            return upgrades[0] == type || upgrades[1] == type;
        }

        public CrushingUpgradeType[] upgradesCopy() {
            return Arrays.copyOf(upgrades, upgrades.length);
        }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) {
            if (this.enabled != enabled) {
                this.enabled = enabled;
                this.dirty = true;
            }
        }

        public boolean isSoundEnabled() { return soundEnabled; }
        public void setSoundEnabled(boolean soundEnabled) {
            if (this.soundEnabled != soundEnabled) {
                this.soundEnabled = soundEnabled;
                this.dirty = true;
            }
        }

        public long pendingCobbleQueue() { return pendingCobbleQueue; }
        public void setPendingCobbleQueue(long value) {
            long clamped = Math.max(0L, value);
            if (this.pendingCobbleQueue != clamped) {
                this.pendingCobbleQueue = clamped;
                this.dirty = true;
            }
        }
        public void addPendingCobble(long delta) {
            if (delta > 0L) {
                setPendingCobbleQueue(Math.min(1_000_000L, this.pendingCobbleQueue + delta));
            }
        }

        public long totalProcessed() { return totalProcessed; }
        public void addTotalProcessed(long delta) {
            if (delta > 0L) {
                this.totalProcessed += delta;
                this.dirty = true;
            }
        }

        public ItemStack[] inputSlots() { return inputSlots; }
        public ItemStack[] outputSlots() { return outputSlots; }

        public MillStatus status() { return status; }
        public void setStatus(MillStatus status) { this.status = status != null ? status : MillStatus.IDLE; }

        public @Nullable String rigError() { return rigError; }
        public void setRigError(@Nullable String rigError) { this.rigError = rigError; }

        public @Nullable BlockedPos rigErrorPos() { return rigErrorPos; }
        public void setRigErrorPos(@Nullable BlockedPos rigErrorPos) { this.rigErrorPos = rigErrorPos; }

        public @Nullable ItemStack activeVisualItem() {
            if (System.currentTimeMillis() > activeVisualUntilMs) {
                return null;
            }
            return activeVisualItem;
        }

        public void markActiveVisual(@Nullable ItemStack item, long durationMs) {
            this.activeVisualItem = (item != null && !item.getType().isAir()) ? item.clone() : null;
            this.activeVisualUntilMs = System.currentTimeMillis() + Math.max(200L, durationMs);
        }

        public int lastCharge() { return lastCharge; }
        public void setLastCharge(int lastCharge) { this.lastCharge = Math.max(0, lastCharge); }

        public float currentAngleRad() { return currentAngleRad; }
        public void advanceAngle(float deltaRad) {
            this.currentAngleRad = (this.currentAngleRad + deltaRad) % (float) (Math.PI * 2.0);
        }

        public boolean isDirty() { return dirty; }
        public void markDirty() { this.dirty = true; }
        public void clearDirty() { this.dirty = false; }
    }
}
