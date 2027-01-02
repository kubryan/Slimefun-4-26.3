package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorItemFingerprint;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.DetectMode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 100% 只讀容器快照比對引擎（純邏輯，零 Bukkit 依賴）：
 * <ul>
 *     <li>{@code DUAL_VERIFIED}：取來源減少量與目標增加量交集，排除玩家手動拿取與機器消耗。</li>
 *     <li>{@code SINGLE_SOURCE} / {@code SINGLE_TARGET}：搭配最近 15 ticks 玩家互動視窗排除手動操作。</li>
 *     <li>自動依 {@code maxItemsPerBelt} 與 {@code minSpawnIntervalTicks} 節流大流量搬運，保護伺服器與客戶端 FPS。</li>
 * </ul>
 */
public final class ConveyorDiffEngine {

    /** 單端模式下排除玩家手動容器互動的靜默視窗（ticks） */
    public static final int PLAYER_INTERACT_SUPPRESS_TICKS = 15;
    /** 單次大流量快照拆分之單一物品視覺圖示上限 */
    public static final int MAX_ICONS_PER_SAMPLE_BURST = 3;

    private ConveyorDiffEngine() {
    }

    public record DetectedTransfer(
            ConveyorItemFingerprint fingerprint,
            int transferredCount,
            int iconsToSpawn
    ) {
    }

    public record DiffOutcome(
            List<DetectedTransfer> transfers,
            int totalTransferredItems,
            int totalIconsToSpawn
    ) {
        public boolean hasAnyTransfer() {
            return totalTransferredItems > 0;
        }
    }

    /**
     * 計算單次採樣週期內確認搬運的物品差異，並決定本輪應生成的 3D 展示圖示數量。
     */
    public static DiffOutcome computeDiff(
            DetectMode mode,
            Map<ConveyorItemFingerprint, Integer> prevSrc,
            Map<ConveyorItemFingerprint, Integer> currSrc,
            Map<ConveyorItemFingerprint, Integer> prevDst,
            Map<ConveyorItemFingerprint, Integer> currDst,
            boolean srcPlayerInteractedRecently,
            boolean dstPlayerInteractedRecently,
            int currentActiveIcons,
            int maxItemsPerBelt,
            long currentTick,
            long lastSpawnTick,
            int minSpawnIntervalTicks
    ) {
        DetectMode safeMode = mode == null ? DetectMode.DUAL_VERIFIED : mode;
        Map<ConveyorItemFingerprint, Integer> pSrc = prevSrc == null ? Map.of() : prevSrc;
        Map<ConveyorItemFingerprint, Integer> cSrc = currSrc == null ? Map.of() : currSrc;
        Map<ConveyorItemFingerprint, Integer> pDst = prevDst == null ? Map.of() : prevDst;
        Map<ConveyorItemFingerprint, Integer> cDst = currDst == null ? Map.of() : currDst;

        Map<ConveyorItemFingerprint, Integer> rawTransferred = new LinkedHashMap<>();

        switch (safeMode) {
            case DUAL_VERIFIED -> {
                for (Map.Entry<ConveyorItemFingerprint, Integer> entry : pSrc.entrySet()) {
                    ConveyorItemFingerprint fp = entry.getKey();
                    int beforeSrc = Math.max(0, entry.getValue());
                    int afterSrc = Math.max(0, cSrc.getOrDefault(fp, 0));
                    int deltaOut = beforeSrc - afterSrc;
                    if (deltaOut <= 0) {
                        continue;
                    }
                    int beforeDst = Math.max(0, pDst.getOrDefault(fp, 0));
                    int afterDst = Math.max(0, cDst.getOrDefault(fp, 0));
                    int deltaIn = afterDst - beforeDst;
                    int confirmed = Math.min(deltaOut, deltaIn);
                    if (confirmed > 0) {
                        rawTransferred.put(fp, confirmed);
                    }
                }
            }
            case SINGLE_SOURCE -> {
                if (!srcPlayerInteractedRecently) {
                    for (Map.Entry<ConveyorItemFingerprint, Integer> entry : pSrc.entrySet()) {
                        ConveyorItemFingerprint fp = entry.getKey();
                        int deltaOut = Math.max(0, entry.getValue()) - Math.max(0, cSrc.getOrDefault(fp, 0));
                        if (deltaOut > 0) {
                            rawTransferred.put(fp, deltaOut);
                        }
                    }
                }
            }
            case SINGLE_TARGET -> {
                if (!dstPlayerInteractedRecently) {
                    for (Map.Entry<ConveyorItemFingerprint, Integer> entry : cDst.entrySet()) {
                        ConveyorItemFingerprint fp = entry.getKey();
                        int deltaIn = Math.max(0, entry.getValue()) - Math.max(0, pDst.getOrDefault(fp, 0));
                        if (deltaIn > 0) {
                            rawTransferred.put(fp, deltaIn);
                        }
                    }
                }
            }
        }

        if (rawTransferred.isEmpty()) {
            return new DiffOutcome(List.of(), 0, 0);
        }

        boolean spawnIntervalReady = lastSpawnTick < 0L
                || (currentTick - lastSpawnTick) >= Math.max(0, minSpawnIntervalTicks);
        int remainingCapacity = spawnIntervalReady
                ? Math.max(0, maxItemsPerBelt - Math.max(0, currentActiveIcons))
                : 0;
        int burstBudget = Math.min(remainingCapacity, MAX_ICONS_PER_SAMPLE_BURST);

        List<DetectedTransfer> results = new ArrayList<>(rawTransferred.size());
        int totalItems = 0;
        int totalIcons = 0;

        for (Map.Entry<ConveyorItemFingerprint, Integer> entry : rawTransferred.entrySet()) {
            int qty = entry.getValue();
            totalItems += qty;
            int desiredIcons = desiredIconCountForStack(qty);
            int spawnIcons = Math.min(desiredIcons, Math.max(0, burstBudget - totalIcons));
            totalIcons += spawnIcons;
            results.add(new DetectedTransfer(entry.getKey(), qty, spawnIcons));
        }

        return new DiffOutcome(List.copyOf(results), totalItems, totalIcons);
    }

    /** 依單次搬運數量決定視覺拆分圖示數（1～8 -> 1 個，9～32 -> 2 個，33+ -> 3 個）。 */
    public static int desiredIconCountForStack(int transferredCount) {
        if (transferredCount <= 0) {
            return 0;
        }
        if (transferredCount <= 8) {
            return 1;
        }
        if (transferredCount <= 32) {
            return 2;
        }
        return MAX_ICONS_PER_SAMPLE_BURST;
    }
}
