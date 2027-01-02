package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorPathMath.PathSegment;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 全服 3D 展示實體安全閥與智慧優先級降級策略（純邏輯，零 Bukkit 依賴）：
 * <ol>
 *     <li>最近 {@code activeFlowWindowTicks}（預設 60 秒）內有偵測到物品流動者優先（{@code lastTransferTick} 越新越前）。</li>
 *     <li>同組內依距離最近在線玩家越近優先。</li>
 *     <li>超過 {@code maxActiveBelts} 或 {@code maxTotalDisplayEntities} 者自動降級為 {@link BudgetTier#DEGRADED_BASE_ONLY}（僅保留底板，關閉滾輪／橫紋／物品與快照）。</li>
 * </ol>
 */
public final class ConveyorBudgetPolicy {

    private ConveyorBudgetPolicy() {
    }

    public enum BudgetTier {
        /** 完整 Create 視覺（磨製深板岩台階＋兩側銅條＋旋轉滾輪機匣＋頻道色環＋滾動橫紋＋物品動畫） */
        FULL,
        /** 降級模式（僅保留台階底板，停用滾輪／橫紋／物品與快照以守住全服實體安全閥） */
        DEGRADED_BASE_ONLY
    }

    public record BeltCandidate(
            String beltId,
            long lastTransferTick,
            double nearestPlayerDistanceSq,
            int estimatedFullEntities,
            int estimatedDegradedEntities
    ) {
    }

    public record BudgetDecision(
            Map<String, BudgetTier> tiers,
            int fullBeltCount,
            int degradedBeltCount,
            int estimatedTotalEntities
    ) {
    }

    /** 估算單條輸送帶在完整模式下的展示實體數（含每 2 格分段台階＋兩側銅條＋橫紋＋機匣＋預留物品數）。 */
    public static int estimateFullEntities(
            List<PathSegment> segments,
            int nodeCount,
            boolean renderRails,
            boolean renderMovingSlats,
            int activeItemCount
    ) {
        int baseTiles = countBaseTiles(segments);
        int rails = renderRails ? baseTiles * 2 : 0;
        int slats = renderMovingSlats ? countSlats(segments) : 0;
        // 每個節點：外殼機匣(1) + 旋轉軸心(1) + 頂部頻道色環(1) = 3
        int casings = Math.max(0, nodeCount) * 3;
        return baseTiles + rails + slats + casings + Math.max(0, activeItemCount);
    }

    /** 估算降級模式下的展示實體數（僅每 2 格台階底板）。 */
    public static int estimateDegradedEntities(List<PathSegment> segments) {
        return countBaseTiles(segments);
    }

    public static int countBaseTiles(List<PathSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (PathSegment seg : segments) {
            total += ConveyorPathMath.tileCountForSegment(seg.length(), ConveyorPathMath.DEFAULT_TILE_LENGTH_BLOCKS);
        }
        return total;
    }

    public static int countSlats(List<PathSegment> segments) {
        if (segments == null || segments.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (PathSegment seg : segments) {
            total += Math.max(1, (int) Math.floor(seg.length() / 2.0));
        }
        return total;
    }

    /** 依 GCP 友善全服預算分配各活躍候選輸送帶的渲染層級。 */
    public static BudgetDecision evaluate(
            List<BeltCandidate> candidates,
            long currentTick,
            long activeFlowWindowTicks,
            int maxActiveBelts,
            int maxTotalDisplayEntities
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return new BudgetDecision(Map.of(), 0, 0, 0);
        }

        List<BeltCandidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator
                .comparing((BeltCandidate c) -> isRecentlyFlowing(c, currentTick, activeFlowWindowTicks)).reversed()
                .thenComparing((BeltCandidate c) -> isRecentlyFlowing(c, currentTick, activeFlowWindowTicks)
                        ? -c.lastTransferTick()
                        : 0L)
                .thenComparingDouble(BeltCandidate::nearestPlayerDistanceSq)
                .thenComparing(BeltCandidate::beltId));

        Map<String, BudgetTier> tiers = new LinkedHashMap<>(sorted.size());
        int fullCount = 0;
        int degradedCount = 0;
        int usedEntities = 0;

        int safeMaxBelts = Math.max(0, maxActiveBelts);
        int safeMaxEntities = Math.max(0, maxTotalDisplayEntities);

        for (BeltCandidate c : sorted) {
            int fullCost = Math.max(1, c.estimatedFullEntities());
            int degradedCost = Math.max(1, c.estimatedDegradedEntities());
            if (fullCount < safeMaxBelts && (usedEntities + fullCost) <= safeMaxEntities) {
                tiers.put(c.beltId(), BudgetTier.FULL);
                fullCount++;
                usedEntities += fullCost;
            } else {
                tiers.put(c.beltId(), BudgetTier.DEGRADED_BASE_ONLY);
                degradedCount++;
                usedEntities += degradedCost;
            }
        }

        return new BudgetDecision(Map.copyOf(tiers), fullCount, degradedCount, usedEntities);
    }

    private static boolean isRecentlyFlowing(BeltCandidate c, long currentTick, long windowTicks) {
        if (c.lastTransferTick() <= 0L || windowTicks <= 0L) {
            return false;
        }
        return (currentTick - c.lastTransferTick()) <= windowTicks;
    }
}
