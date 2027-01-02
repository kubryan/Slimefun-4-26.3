package com.kubryan.sfutilitybridge.conveyor;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * 視覺輸送帶純資料模型與枚舉（零 Bukkit Registry 依賴，便於 JUnit 5 離線測試）。
 */
public final class ConveyorModels {

    public static final String BELT_ITEM_ID = "SFU_VISUAL_CONVEYOR_BELT";

    private ConveyorModels() {
    }

    /** 整數方塊座標 */
    public record BlockPos(int x, int y, int z) {
        public String posKey() {
            return x + "," + y + "," + z;
        }

        public double distanceTo(BlockPos other) {
            long dx = (long) other.x - this.x;
            long dy = (long) other.y - this.y;
            long dz = (long) other.z - this.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        public String formatShort() {
            return x + ", " + y + ", " + z;
        }
    }

    /** 只讀容器快照比對模式 */
    public enum DetectMode {
        DUAL_VERIFIED("雙端交叉驗證", "同時比對起點減少量與終點增加量交集，精準排除手動拿放與自然消耗"),
        SINGLE_SOURCE("僅監聽來源", "僅追蹤起點減少量（自動排除玩家手動操作視窗），適合高速直耗機器"),
        SINGLE_TARGET("僅監聽目標", "僅追蹤終點增加量（自動排除玩家手動操作視窗），適合多輸入匯流端");

        private final String displayName;
        private final String description;

        DetectMode(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public DetectMode next() {
            DetectMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static DetectMode fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return DUAL_VERIFIED;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return DUAL_VERIFIED;
            }
        }
    }

    /**
     * 四種預設 Create 槽型外觀主題（以 Material 名稱字串存儲，避免在單元測試載入 Bukkit Registry）。
     */
    public enum ConveyorTheme {
        INDUSTRIAL_RUBBER(
                "經典黑膠",
                "磨製深板岩台階槽型基底＋兩側切製銅細條＋鐵軸滾輪機匣",
                "POLISHED_DEEPSLATE_SLAB",
                "WAXED_CUT_COPPER",
                "BLACK_CONCRETE",
                "DEEPSLATE_TILES",
                "IRON_BLOCK",
                "POLISHED_DEEPSLATE_SLAB"
        ),
        HAZARD_YELLOW(
                "工業黃黑",
                "黑石台階基底＋工業警示黃黑邊條＋平滑石軸心",
                "BLACKSTONE_SLAB",
                "YELLOW_CONCRETE",
                "BLACK_CONCRETE",
                "POLISHED_BLACKSTONE_BRICKS",
                "SMOOTH_STONE",
                "YELLOW_CONCRETE"
        ),
        COPPER_FACTORY(
                "銅件工坊",
                "深色橡木台階皮帶＋切製銅導軌與雕紋銅機匣（與動能／粉碎工坊一致）",
                "DARK_OAK_SLAB",
                "WAXED_CUT_COPPER",
                "STRIPPED_DARK_OAK_LOG",
                "WAXED_CHISELED_COPPER",
                "WAXED_COPPER_BLOCK",
                "WAXED_CUT_COPPER"
        ),
        SCIFI_CYAN(
                "科技光帶",
                "海磷石磚台階＋海晶燈發光邊條＋青色陶土橫紋（適合傳送門基地）",
                "PRISMARINE_BRICK_SLAB",
                "SEA_LANTERN",
                "CYAN_TERRACOTTA",
                "DARK_PRISMARINE",
                "IRON_BLOCK",
                "SEA_LANTERN"
        );

        private final String displayName;
        private final String description;
        private final String baseSlabMaterial;
        private final String railMaterial;
        private final String slatMaterial;
        private final String casingMaterial;
        private final String axleMaterial;
        private final String iconMaterial;

        ConveyorTheme(
                String displayName,
                String description,
                String baseSlabMaterial,
                String railMaterial,
                String slatMaterial,
                String casingMaterial,
                String axleMaterial,
                String iconMaterial
        ) {
            this.displayName = displayName;
            this.description = description;
            this.baseSlabMaterial = baseSlabMaterial;
            this.railMaterial = railMaterial;
            this.slatMaterial = slatMaterial;
            this.casingMaterial = casingMaterial;
            this.axleMaterial = axleMaterial;
            this.iconMaterial = iconMaterial;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }
        public String baseSlabMaterial() { return baseSlabMaterial; }
        public String railMaterial() { return railMaterial; }
        public String slatMaterial() { return slatMaterial; }
        public String casingMaterial() { return casingMaterial; }
        public String axleMaterial() { return axleMaterial; }
        public String iconMaterial() { return iconMaterial; }

        public ConveyorTheme next() {
            ConveyorTheme[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static ConveyorTheme fromName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return INDUSTRIAL_RUBBER;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return INDUSTRIAL_RUBBER;
            }
        }
    }

    /** 三段標準滑動速度預設 */
    public enum BeltSpeed {
        SLOW(2.0, "慢速（2.0 格/秒）"),
        NORMAL(3.5, "標準（3.5 格/秒）"),
        FAST(5.5, "高速（5.5 格/秒）");

        private final double blocksPerSec;
        private final String label;

        BeltSpeed(double blocksPerSec, String label) {
            this.blocksPerSec = blocksPerSec;
            this.label = label;
        }

        public double blocksPerSec() { return blocksPerSec; }
        public String label() { return label; }

        public BeltSpeed next() {
            BeltSpeed[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static BeltSpeed nearest(double speed) {
            BeltSpeed best = NORMAL;
            double bestDiff = Double.MAX_VALUE;
            for (BeltSpeed candidate : values()) {
                double d = Math.abs(candidate.blocksPerSec - speed);
                if (d < bestDiff) {
                    bestDiff = d;
                    best = candidate;
                }
            }
            return best;
        }
    }

    /** 單條輸送帶的即時運作視覺狀態 */
    public enum BeltVisualState {
        ACTIVE("運作中", "&a", "§a"),
        SLEEPING("休眠中", "&7", "§7"),
        PAUSED("已暫停", "&e", "§e"),
        CARGO_DISCONNECTED("物流斷線", "&c", "§c"),
        BUDGET_DEGRADED("已達全服顯示上限", "&6", "§6");

        private final String label;
        private final String legacyColor;
        private final String sectionColor;

        BeltVisualState(String label, String legacyColor, String sectionColor) {
            this.label = label;
            this.legacyColor = legacyColor;
            this.sectionColor = sectionColor;
        }

        public String label() { return label; }
        public String legacyColor() { return legacyColor; }
        public String sectionColor() { return sectionColor; }
    }

    /** 輕量不可變物品指紋（供快照差異比對與低 GC 緩存） */
    public record ConveyorItemFingerprint(
            String materialName,
            String slimefunId,
            int displayNameHash,
            int customModelData,
            String potionType,
            boolean hasEnchants
    ) {
        public ConveyorItemFingerprint {
            materialName = materialName == null ? "AIR" : materialName;
            slimefunId = slimefunId == null ? "" : slimefunId;
            potionType = potionType == null ? "" : potionType;
        }
    }

    /** 持久化輸送帶定義（純節點拓撲與外觀設定，絕不儲存任何物品資料） */
    public record ConveyorBelt(
            String id,
            UUID ownerUuid,
            String worldName,
            BlockPos inputNode,
            BlockPos outputNode,
            List<BlockPos> relayNodes,
            int cargoFrequency,
            DetectMode detectMode,
            ConveyorTheme theme,
            double speedBlocksPerSec,
            boolean enabled,
            long createdAt
    ) {
        public ConveyorBelt {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(ownerUuid, "ownerUuid");
            Objects.requireNonNull(worldName, "worldName");
            Objects.requireNonNull(inputNode, "inputNode");
            Objects.requireNonNull(outputNode, "outputNode");
            relayNodes = relayNodes == null ? List.of() : List.copyOf(relayNodes);
            cargoFrequency = Math.max(0, Math.min(15, cargoFrequency));
            detectMode = detectMode == null ? DetectMode.DUAL_VERIFIED : detectMode;
            theme = theme == null ? ConveyorTheme.INDUSTRIAL_RUBBER : theme;
            if (speedBlocksPerSec <= 0.1 || Double.isNaN(speedBlocksPerSec)) {
                speedBlocksPerSec = BeltSpeed.NORMAL.blocksPerSec();
            }
        }

        /** 回傳依序排列的完整節點清單：input -> relay... -> output */
        public List<BlockPos> allWaypoints() {
            List<BlockPos> list = new ArrayList<>(relayNodes.size() + 2);
            list.add(inputNode);
            list.addAll(relayNodes);
            list.add(outputNode);
            return list;
        }

        public boolean isEndpoint(String world, int x, int y, int z) {
            if (!worldName.equals(world)) {
                return false;
            }
            return (inputNode.x() == x && inputNode.y() == y && inputNode.z() == z)
                    || (outputNode.x() == x && outputNode.y() == y && outputNode.z() == z);
        }

        public boolean touchesNode(String world, int x, int y, int z) {
            if (!worldName.equals(world)) {
                return false;
            }
            if (isEndpoint(world, x, y, z)) {
                return true;
            }
            for (BlockPos relay : relayNodes) {
                if (relay.x() == x && relay.y() == y && relay.z() == z) {
                    return true;
                }
            }
            return false;
        }

        public String pairKey() {
            return worldName + "|" + inputNode.posKey() + "->" + outputNode.posKey();
        }

        public ConveyorBelt withDetectMode(DetectMode next) {
            return new ConveyorBelt(id, ownerUuid, worldName, inputNode, outputNode, relayNodes,
                    cargoFrequency, next, theme, speedBlocksPerSec, enabled, createdAt);
        }

        public ConveyorBelt withTheme(ConveyorTheme next) {
            return new ConveyorBelt(id, ownerUuid, worldName, inputNode, outputNode, relayNodes,
                    cargoFrequency, detectMode, next, speedBlocksPerSec, enabled, createdAt);
        }

        public ConveyorBelt withSpeed(double nextSpeed) {
            return new ConveyorBelt(id, ownerUuid, worldName, inputNode, outputNode, relayNodes,
                    cargoFrequency, detectMode, theme, nextSpeed, enabled, createdAt);
        }

        public ConveyorBelt withEnabled(boolean nextEnabled) {
            return new ConveyorBelt(id, ownerUuid, worldName, inputNode, outputNode, relayNodes,
                    cargoFrequency, detectMode, theme, speedBlocksPerSec, nextEnabled, createdAt);
        }

        public ConveyorBelt withCargoFrequency(int nextFrequency) {
            return new ConveyorBelt(id, ownerUuid, worldName, inputNode, outputNode, relayNodes,
                    nextFrequency, detectMode, theme, speedBlocksPerSec, enabled, createdAt);
        }
    }

    /** 對應 Slimefun 頻道 0～15 的羊毛材質名稱（供滾輪機匣頂部頻道色環顯示） */
    public static String channelWoolMaterialName(int channel) {
        return switch (Math.floorMod(channel, 16)) {
            case 0 -> "WHITE_WOOL";
            case 1 -> "ORANGE_WOOL";
            case 2 -> "MAGENTA_WOOL";
            case 3 -> "LIGHT_BLUE_WOOL";
            case 4 -> "YELLOW_WOOL";
            case 5 -> "LIME_WOOL";
            case 6 -> "PINK_WOOL";
            case 7 -> "GRAY_WOOL";
            case 8 -> "LIGHT_GRAY_WOOL";
            case 9 -> "CYAN_WOOL";
            case 10 -> "PURPLE_WOOL";
            case 11 -> "BLUE_WOOL";
            case 12 -> "BROWN_WOOL";
            case 13 -> "GREEN_WOOL";
            case 14 -> "RED_WOOL";
            default -> "BLACK_WOOL";
        };
    }

    /** 對應 Slimefun 頻道 0～15 的繁體中文顏色名稱 */
    public static String channelColorLabel(int channel) {
        return switch (Math.floorMod(channel, 16)) {
            case 0 -> "白色";
            case 1 -> "橘色";
            case 2 -> "洋紅";
            case 3 -> "淺藍";
            case 4 -> "黃色";
            case 5 -> "淺綠";
            case 6 -> "粉紅";
            case 7 -> "深灰";
            case 8 -> "淺灰";
            case 9 -> "青色";
            case 10 -> "紫色";
            case 11 -> "藍色";
            case 12 -> "棕色";
            case 13 -> "綠色";
            case 14 -> "紅色";
            default -> "黑色";
        };
    }

    /** 通用操作結果封裝 */
    public record OpResult<T>(boolean success, @Nullable T value, String message) {
        public static <T> OpResult<T> ok(T value, String message) {
            return new OpResult<>(true, value, message == null ? "" : message);
        }

        public static <T> OpResult<T> fail(String message) {
            return new OpResult<>(false, null, message == null ? "操作失敗。" : message);
        }
    }
}
