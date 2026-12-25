package com.kubryan.sfutilitybridge.flux;

import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * 通量無線電力網路之純邏輯調度引擎（零 Bukkit 依賴，100% 離線單元測試可驗）：
 * <ul>
 *     <li>強制總控制台狀態判定</li>
 *     <li>優先級由高至低收電／供電＋同優先級依比例公平分攤演算法</li>
 *     <li>限流封頂計算與網路存取／管理權限判定</li>
 * </ul>
 */
public final class FluxAllocationEngine {

    private FluxAllocationEngine() {
    }

    public record NodeRequest(String blockKey, int priority, int rawAmountJ, int effectiveLimitJ) {
        public int cappedAmount() {
            if (rawAmountJ <= 0 || effectiveLimitJ <= 0) {
                return 0;
            }
            return Math.min(rawAmountJ, effectiveLimitJ);
        }
    }

    /**
     * 計算單節點本 sf-tick 的實際傳輸上限。
     */
    public static int resolveEffectiveLimit(int nodeTransferLimit, int serverMaxPerTick) {
        if (serverMaxPerTick <= 0) {
            return 0;
        }
        if (nodeTransferLimit <= 0) {
            return serverMaxPerTick;
        }
        return Math.min(nodeTransferLimit, serverMaxPerTick);
    }

    /**
     * 判定無線電力網路目前的執行期狀態（強制總控制台模式）。
     */
    public static NetworkRuntimeState evaluateRuntimeState(
            FluxNetwork network,
            boolean requireControllerChunkLoaded,
            boolean controllerChunkLoaded
    ) {
        if (network == null || network.getControllerBlockKey() == null || network.getControllerBlockKey().isBlank()) {
            return NetworkRuntimeState.NO_CONTROLLER;
        }
        if (!network.isControllerEnabled()) {
            return NetworkRuntimeState.DISABLED;
        }
        if (requireControllerChunkLoaded && !controllerChunkLoaded) {
            return NetworkRuntimeState.CONTROLLER_UNLOADED;
        }
        return NetworkRuntimeState.ACTIVE;
    }

    /**
     * 依優先級由高至低、同優先級公平比例分攤演算法，計算本 tick 每個節點實際獲配／抽取電量。
     * <p>
     * 嚴格保證：
     * <ul>
     *     <li>任一節點結果 {@code <= cappedAmount()} 且 {@code >= 0}</li>
     *     <li>全體加總 {@code <= totalBudget}（絕不無中生有刷電）</li>
     * </ul>
     */
    public static Map<String, Integer> allocateByPriority(List<NodeRequest> requests, long totalBudget) {
        Map<String, Integer> allocations = new LinkedHashMap<>();
        if (requests == null || requests.isEmpty() || totalBudget <= 0L) {
            return allocations;
        }

        // 依優先級由高到低分組
        TreeMap<Integer, List<NodeRequest>> byPriority = new TreeMap<>(Comparator.reverseOrder());
        for (NodeRequest req : requests) {
            if (req == null || req.blockKey() == null || req.cappedAmount() <= 0) {
                continue;
            }
            byPriority.computeIfAbsent(req.priority(), k -> new ArrayList<>()).add(req);
        }

        long remaining = totalBudget;
        for (List<NodeRequest> group : byPriority.values()) {
            if (remaining <= 0L) {
                break;
            }
            // 同優先級依 blockKey 穩定排序，確保餘數分配具決定性
            group.sort(Comparator.comparing(NodeRequest::blockKey));

            long groupTotal = 0L;
            for (NodeRequest req : group) {
                groupTotal += req.cappedAmount();
            }
            if (groupTotal <= 0L) {
                continue;
            }

            if (groupTotal <= remaining) {
                for (NodeRequest req : group) {
                    int cap = req.cappedAmount();
                    allocations.put(req.blockKey(), cap);
                    remaining -= cap;
                }
                continue;
            }

            // 預算吃緊：同優先級依需求比例公平分攤 + 穩定補發餘數
            long distributed = 0L;
            int[] shares = new int[group.size()];
            for (int i = 0; i < group.size(); i++) {
                int cap = group.get(i).cappedAmount();
                long shareLong = (remaining * cap) / groupTotal;
                int share = (int) Math.min(cap, Math.max(0L, shareLong));
                shares[i] = share;
                distributed += share;
            }

            long leftover = remaining - distributed;
            for (int i = 0; i < group.size() && leftover > 0L; i++) {
                int cap = group.get(i).cappedAmount();
                if (shares[i] < cap) {
                    shares[i]++;
                    leftover--;
                    distributed++;
                }
            }

            for (int i = 0; i < group.size(); i++) {
                if (shares[i] > 0) {
                    allocations.put(group.get(i).blockKey(), shares[i]);
                }
            }
            remaining -= distributed;
        }

        return allocations;
    }

    /**
     * 檢查玩家是否有權存取（綁定新節點／檢視即時流量／調整所屬節點）該無線電力網路。
     */
    public static boolean canAccessNetwork(
            FluxNetwork network,
            UUID actorUuid,
            boolean isAdmin,
            boolean inSameSquadWithOwner
    ) {
        if (network == null || actorUuid == null) {
            return false;
        }
        if (isAdmin || actorUuid.equals(network.getOwnerUuid())) {
            return true;
        }
        if (network.getAuthorizedMembersView().contains(actorUuid)) {
            return true;
        }
        return network.getAccessMode() == FluxAccessMode.SQUAD && inSameSquadWithOwner;
    }

    /**
     * 檢查玩家是否為該網路的擁有者或管理員（可改名、改權限、遠端開關／解綁、刪除網路）。
     */
    public static boolean canManageNetwork(FluxNetwork network, UUID actorUuid, boolean isAdmin) {
        if (network == null || actorUuid == null) {
            return false;
        }
        return isAdmin || actorUuid.equals(network.getOwnerUuid());
    }
}
