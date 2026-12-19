package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.portal.PortalConfig.FrameLimits;
import com.kubryan.sfutilitybridge.portal.PortalModels.BlockPos;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Optional;

/**
 * 科技傳送門直立矩形框架驗證器（支援東西軸 {@link PortalAxis#X} 與南北軸 {@link PortalAxis#Z}）。
 * <p>
 * 僅依 Slimefun {@link BlockStorage} 辨識 {@value #FRAME_ITEM_ID} 與 {@value #CORE_ITEM_ID}，
 * 徹底防止原版深板岩磚／磁石混充；核心邏輯採純介面 {@link BlockRoleQuery} 以便 JUnit 5 無 Bukkit 測試。
 */
public final class PortalFrameValidator {

    public static final String FRAME_ITEM_ID = "SFU_PORTAL_FRAME";
    public static final String CORE_ITEM_ID = "SFU_PORTAL_CORE";

    public enum BlockRole {
        AIR,
        FRAME,
        CORE,
        OTHER
    }

    @FunctionalInterface
    public interface BlockRoleQuery {
        BlockRole roleAt(int x, int y, int z);
    }

    private PortalFrameValidator() {
    }

    /**
     * 以 Bukkit {@link World} 與 Slimefun {@link BlockStorage} 驗證指定核心座標之傳送門框架。
     */
    public static Optional<PortalFrameBounds> validate(
            World world,
            int coreX,
            int coreY,
            int coreZ,
            PortalConfig config
    ) {
        if (world == null || config == null) {
            return Optional.empty();
        }
        return validate(
                (x, y, z) -> queryBukkitRole(world, x, y, z),
                new BlockPos(coreX, coreY, coreZ),
                config.getFrameLimits()
        );
    }

    private static BlockRole queryBukkitRole(World world, int x, int y, int z) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) {
            return BlockRole.OTHER;
        }
        Block block = world.getBlockAt(x, y, z);
        if (block.getType().isAir()) {
            return BlockRole.AIR;
        }
        String sfId = BlockStorage.checkID(block);
        if (FRAME_ITEM_ID.equals(sfId)) {
            return BlockRole.FRAME;
        }
        if (CORE_ITEM_ID.equals(sfId)) {
            return BlockRole.CORE;
        }
        return BlockRole.OTHER;
    }

    /**
     * 純邏輯框架掃描：核心須位於底部橫樑上，自動嘗試 {@link PortalAxis#X} 與 {@link PortalAxis#Z}。
     */
    public static Optional<PortalFrameBounds> validate(
            BlockRoleQuery query,
            BlockPos corePos,
            FrameLimits limits
    ) {
        if (query == null || corePos == null || limits == null) {
            return Optional.empty();
        }
        if (query.roleAt(corePos.x(), corePos.y(), corePos.z()) != BlockRole.CORE) {
            return Optional.empty();
        }
        Optional<PortalFrameBounds> xAxis = scanAxis(query, corePos, PortalAxis.X, limits);
        if (xAxis.isPresent()) {
            return xAxis;
        }
        return scanAxis(query, corePos, PortalAxis.Z, limits);
    }

    /**
     * 針對已知 {@link PortalAxis} 與幾何邊界重建框架座標（供保護監聽與 Display 管理共用）。
     */
    public static PortalFrameBounds buildBounds(
            PortalAxis axis,
            int coreX,
            int coreY,
            int coreZ,
            int innerWidth,
            int innerHeight,
            BlockRoleQuery query,
            FrameLimits limits
    ) {
        Optional<PortalFrameBounds> scanned = scanAxis(query, new BlockPos(coreX, coreY, coreZ), axis, limits);
        if (scanned.isPresent()
                && scanned.get().innerWidth() == innerWidth
                && scanned.get().innerHeight() == innerHeight) {
            return scanned.get();
        }
        return null;
    }

    private static Optional<PortalFrameBounds> scanAxis(
            BlockRoleQuery query,
            BlockPos corePos,
            PortalAxis axis,
            FrameLimits limits
    ) {
        int coreAxis = (axis == PortalAxis.X) ? corePos.x() : corePos.z();
        int normal = (axis == PortalAxis.X) ? corePos.z() : corePos.x();
        int bottomY = corePos.y();
        int maxScanAxis = limits.maxInnerWidth() + 1;
        int maxScanY = limits.maxInnerHeight() + 1;

        // 1. 沿底部橫樑往負方向與正方向尋找左右邊界（允許核心位於底邊任意有效位置，不強制正中央）
        int outerMinAxis = findOuterEdge(query, axis, normal, bottomY, coreAxis, -1, maxScanAxis, limits.allowMissingCorners());
        int outerMaxAxis = findOuterEdge(query, axis, normal, bottomY, coreAxis, 1, maxScanAxis, limits.allowMissingCorners());
        if (outerMinAxis == Integer.MIN_VALUE || outerMaxAxis == Integer.MIN_VALUE) {
            return Optional.empty();
        }

        int innerWidth = outerMaxAxis - outerMinAxis - 1;
        if (innerWidth < limits.minInnerWidth() || innerWidth > limits.maxInnerWidth()) {
            return Optional.empty();
        }

        // 2. 從核心正上方往上掃描至頂部橫樑（遇到非空氣即停）
        int topY = -1;
        for (int dy = 1; dy <= maxScanY; dy++) {
            int y = bottomY + dy;
            BlockRole role = roleOnAxis(query, axis, normal, coreAxis, y);
            if (role == BlockRole.AIR) {
                continue;
            }
            if (role == BlockRole.FRAME) {
                topY = y;
                break;
            }
            // 核心正上方被非空氣、非框架方塊阻擋
            return Optional.empty();
        }
        if (topY == -1) {
            return Optional.empty();
        }

        int innerHeight = topY - bottomY - 1;
        if (innerHeight < limits.minInnerHeight() || innerHeight > limits.maxInnerHeight()) {
            return Optional.empty();
        }

        // 3. 驗證四條非角落邊樑
        // 底邊（核心本體以外須全為 FRAME）
        for (int a = outerMinAxis + 1; a <= outerMaxAxis - 1; a++) {
            if (a == coreAxis) {
                continue;
            }
            if (roleOnAxis(query, axis, normal, a, bottomY) != BlockRole.FRAME) {
                return Optional.empty();
            }
        }
        // 頂邊（須全為 FRAME）
        for (int a = outerMinAxis + 1; a <= outerMaxAxis - 1; a++) {
            if (roleOnAxis(query, axis, normal, a, topY) != BlockRole.FRAME) {
                return Optional.empty();
            }
        }
        // 左右直柱（不含上下角落，須全為 FRAME）
        for (int y = bottomY + 1; y <= topY - 1; y++) {
            if (roleOnAxis(query, axis, normal, outerMinAxis, y) != BlockRole.FRAME) {
                return Optional.empty();
            }
            if (roleOnAxis(query, axis, normal, outerMaxAxis, y) != BlockRole.FRAME) {
                return Optional.empty();
            }
        }

        // 4. 若不允許缺角，嚴格檢查四個角落皆須為 FRAME
        if (!limits.allowMissingCorners()) {
            if (roleOnAxis(query, axis, normal, outerMinAxis, bottomY) != BlockRole.FRAME
                    || roleOnAxis(query, axis, normal, outerMaxAxis, bottomY) != BlockRole.FRAME
                    || roleOnAxis(query, axis, normal, outerMinAxis, topY) != BlockRole.FRAME
                    || roleOnAxis(query, axis, normal, outerMaxAxis, topY) != BlockRole.FRAME) {
                return Optional.empty();
            }
        }

        // 5. 嚴格確認門洞內所有格子皆為空氣
        for (int y = bottomY + 1; y <= topY - 1; y++) {
            for (int a = outerMinAxis + 1; a <= outerMaxAxis - 1; a++) {
                if (roleOnAxis(query, axis, normal, a, y) != BlockRole.AIR) {
                    return Optional.empty();
                }
            }
        }

        return Optional.of(new PortalFrameBounds(axis, normal, outerMinAxis, outerMaxAxis, bottomY, topY, corePos));
    }

    /**
     * 從底部核心座標沿 {@code dir}（-1 或 +1）找出該側外框柱子的軸座標。
     * <p>
     * 支援「允許缺角」情境：底邊終止時若下一格並非 FRAME，直接回傳該終止格作為角落座標並交由後續直柱驗證。
     */
    private static int findOuterEdge(
            BlockRoleQuery query,
            PortalAxis axis,
            int normal,
            int bottomY,
            int coreAxis,
            int dir,
            int maxScan,
            boolean allowMissingCorners
    ) {
        for (int step = 1; step <= maxScan; step++) {
            int a = coreAxis + dir * step;
            BlockRole roleBottom = roleOnAxis(query, axis, normal, a, bottomY);
            BlockRole roleAbove = roleOnAxis(query, axis, normal, a, bottomY + 1);

            if (roleBottom == BlockRole.FRAME) {
                // 若上方一格是框架，代表此格正是直柱（無論底角之後是否延伸，這就是門框外柱）
                if (roleAbove == BlockRole.FRAME) {
                    return a;
                }
                // 否則仍在底邊橫樑上，繼續往前走
                continue;
            }
            if (allowMissingCorners && roleAbove == BlockRole.FRAME) {
                // 缺角但上方有直柱，回傳此缺角座標
                return a;
            }
            return Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    private static BlockRole roleOnAxis(BlockRoleQuery query, PortalAxis axis, int normal, int axisCoord, int y) {
        if (axis == PortalAxis.X) {
            return query.roleAt(axisCoord, y, normal);
        }
        return query.roleAt(normal, y, axisCoord);
    }
}
