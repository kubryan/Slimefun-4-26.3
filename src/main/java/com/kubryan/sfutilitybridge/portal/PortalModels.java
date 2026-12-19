package com.kubryan.sfutilitybridge.portal;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 科技傳送門網路核心資料模型（純 Java，便於 JUnit 5 無 Bukkit 測試）。
 */
public final class PortalModels {

    public static final int MAX_NODES_PER_FREQUENCY = 2;
    public static final String PUBLIC_SCOPE_KEY = "PUBLIC";

    private PortalModels() {
    }

    /** 整數方塊座標（純資料）。 */
    public record BlockPos(int x, int y, int z) {
    }

    /**
     * 頻率唯一鍵規則：
     * <ul>
     *     <li>{@link PortalVisibility#PUBLIC}：全服唯一（scopeKey = {@code "PUBLIC"}）</li>
     *     <li>{@link PortalVisibility#PRIVATE} / {@link PortalVisibility#TRUSTED}：依建立者隔離（scopeKey = ownerUuid）</li>
     * </ul>
     */
    public static String computeScopeKey(UUID ownerUuid, PortalVisibility visibility) {
        if (visibility == PortalVisibility.PUBLIC) {
            return PUBLIC_SCOPE_KEY;
        }
        return Objects.requireNonNull(ownerUuid, "ownerUuid").toString();
    }

    public static String normalizeNameKey(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().toLowerCase(Locale.ROOT);
    }

    /** 頻率設定與權限快照。 */
    public record PortalFrequency(
            String id,
            UUID ownerUuid,
            String name,
            PortalVisibility visibility,
            PortalColor color,
            long createdAt,
            Set<UUID> trustedUuids
    ) {
        public PortalFrequency {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(ownerUuid, "ownerUuid");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(visibility, "visibility");
            Objects.requireNonNull(color, "color");
            trustedUuids = trustedUuids == null ? Set.of() : Set.copyOf(trustedUuids);
        }

        public boolean isOwner(UUID playerUuid) {
            return playerUuid != null && ownerUuid.equals(playerUuid);
        }

        public boolean canManage(UUID playerUuid, boolean isAdmin) {
            return isAdmin || isOwner(playerUuid);
        }

        public boolean canAccess(UUID playerUuid, boolean isAdmin) {
            if (isAdmin || isOwner(playerUuid)) {
                return true;
            }
            return switch (visibility) {
                case PUBLIC -> true;
                case TRUSTED -> playerUuid != null && trustedUuids.contains(playerUuid);
                case PRIVATE -> false;
            };
        }

        public String scopeKey() {
            return computeScopeKey(ownerUuid, visibility);
        }

        public String nameKey() {
            return normalizeNameKey(name);
        }
    }

    /** 已登錄之傳送門節點（對應單一 {@code SFU_PORTAL_CORE}）。 */
    public record PortalNode(
            String id,
            String world,
            int x,
            int y,
            int z,
            PortalAxis axis,
            int innerWidth,
            int innerHeight,
            @Nullable String frequencyId,
            UUID ownerUuid
    ) {
        public PortalNode {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(world, "world");
            Objects.requireNonNull(axis, "axis");
            Objects.requireNonNull(ownerUuid, "ownerUuid");
        }

        public BlockPos corePos() {
            return new BlockPos(x, y, z);
        }

        public boolean isBound() {
            return frequencyId != null && !frequencyId.isBlank();
        }
    }

    /**
     * 通過驗證的直立矩形框架幾何範圍。
     * <p>
     * 沿 {@link #axis()} 記錄外框座標區間 {@code [outerMinAxis..outerMaxAxis]} 與底部／頂部 Y 座標 {@code [bottomY..topY]}；
     * 另一條水平法線軸固定為 {@link #fixedNormal()}。
     */
    public record PortalFrameBounds(
            PortalAxis axis,
            int fixedNormal,
            int outerMinAxis,
            int outerMaxAxis,
            int bottomY,
            int topY,
            BlockPos corePos
    ) {
        public int innerWidth() {
            return outerMaxAxis - outerMinAxis - 1;
        }

        public int innerHeight() {
            return topY - bottomY - 1;
        }

        public int innerMinAxis() {
            return outerMinAxis + 1;
        }

        public int innerMaxAxis() {
            return outerMaxAxis - 1;
        }

        public int innerMinY() {
            return bottomY + 1;
        }

        public int innerMaxY() {
            return topY - 1;
        }

        /** 判斷指定方塊座標是否屬於本門外框（含核心；若該格為角落則一併視為框架範圍）。 */
        public boolean isFrameOrCoreBlock(int x, int y, int z) {
            if (y < bottomY || y > topY) {
                return false;
            }
            int axisCoord = (axis == PortalAxis.X) ? x : z;
            int normalCoord = (axis == PortalAxis.X) ? z : x;
            if (normalCoord != fixedNormal) {
                return false;
            }
            if (axisCoord < outerMinAxis || axisCoord > outerMaxAxis) {
                return false;
            }
            return y == bottomY || y == topY || axisCoord == outerMinAxis || axisCoord == outerMaxAxis;
        }

        /** 判斷指定方塊座標是否屬於本門必須存在的結構方塊（若 {@code allowMissingCorners} 為 true，則排除 4 個可選角落）。 */
        public boolean isRequiredFrameOrCoreBlock(int x, int y, int z, boolean allowMissingCorners) {
            if (!isFrameOrCoreBlock(x, y, z)) {
                return false;
            }
            if (!allowMissingCorners) {
                return true;
            }
            int axisCoord = (axis == PortalAxis.X) ? x : z;
            boolean isCornerY = (y == bottomY || y == topY);
            boolean isCornerAxis = (axisCoord == outerMinAxis || axisCoord == outerMaxAxis);
            return !(isCornerY && isCornerAxis);
        }

        /** 判斷指定方塊座標是否位於門洞空氣內徑中。 */
        public boolean isInnerAirBlock(int x, int y, int z) {
            int axisCoord = (axis == PortalAxis.X) ? x : z;
            int normalCoord = (axis == PortalAxis.X) ? z : x;
            return normalCoord == fixedNormal
                    && axisCoord >= innerMinAxis() && axisCoord <= innerMaxAxis()
                    && y >= innerMinY() && y <= innerMaxY();
        }

        /** 列出門洞內部所有空氣格座標（供 Task 4 生成每格壓薄 {@code BlockDisplay}）。 */
        public List<BlockPos> getInnerBlockCoords() {
            List<BlockPos> coords = new ArrayList<>(innerWidth() * innerHeight());
            for (int y = innerMinY(); y <= innerMaxY(); y++) {
                for (int a = innerMinAxis(); a <= innerMaxAxis(); a++) {
                    if (axis == PortalAxis.X) {
                        coords.add(new BlockPos(a, y, fixedNormal));
                    } else {
                        coords.add(new BlockPos(fixedNormal, y, a));
                    }
                }
            }
            return coords;
        }
    }

    /** 通用操作結果。 */
    public record OpResult<T>(boolean success, String message, @Nullable T value) {
        public static <T> OpResult<T> ok(String message, T value) {
            return new OpResult<>(true, message, value);
        }

        public static <T> OpResult<T> fail(String message) {
            return new OpResult<>(false, message, null);
        }
    }

    /** 綁定／解綁結果，攜帶受影響的對端節點以便即時同步門膜。 */
    public record BindTransition(
            PortalNode updatedNode,
            @Nullable String previousFrequencyId,
            @Nullable PortalNode previousPeerNode,
            @Nullable String newFrequencyId,
            @Nullable PortalNode newPeerNode,
            int newLinkedCount
    ) {
        public boolean isNowPaired() {
            return newLinkedCount >= MAX_NODES_PER_FREQUENCY && newPeerNode != null;
        }
    }

    /** 頻率連線狀態（0/2, 1/2, 2/2）。 */
    public enum FrequencyState {
        IDLE(0),
        WAITING_PAIR(1),
        READY(2);

        private final int nodeCount;

        FrequencyState(int nodeCount) {
            this.nodeCount = nodeCount;
        }

        public int nodeCount() {
            return nodeCount;
        }

        public static FrequencyState fromCount(int count) {
            if (count <= 0) return IDLE;
            if (count == 1) return WAITING_PAIR;
            return READY;
        }
    }
}
