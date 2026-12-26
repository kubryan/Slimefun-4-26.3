package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Material;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 林業管理器純邏輯伐木掃描器（零 Bukkit Registry 靜態依賴，支援離線 JUnit 5 單元測試）。
 * <ul>
 *     <li>柱體完整優先：每開砍一根 {@code (x, z)} 垂直原木柱，皆從底到頂連續收完，杜絕達到軟上限時中途截斷留下空中殘木。</li>
 *     <li>支援向下探查：修正地形高低差或圍欄模式掃描順序造成的底部樹根漏砍問題。</li>
 *     <li>筆直樹種不斜連：雲杉／樺木僅採四向水平連通，避免密植大雲杉互相斜角黏連成超大區塊。</li>
 *     <li>鄰樹葉片保護：清葉時保留緊貼其他活原木的葉片，避免相鄰雲杉被誤剃成光頭而觸發無葉保護永久漏砍。</li>
 * </ul>
 */
final class ForestryTreeFeller {

    static final int MAX_LOGS_PER_FELL = 512;
    static final int MAX_LEAVES_PER_FELL = 1024;

    private ForestryTreeFeller() {
    }

    record GridPos(int x, int y, int z) {
    }

    @FunctionalInterface
    interface BlockCoordPredicate {
        boolean test(int x, int y, int z);
    }

    record CollectedTree(Set<GridPos> logs, boolean foundLeaves) {
    }

    static boolean isStraightTrunkLog(Material mat) {
        return mat == Material.SPRUCE_LOG || mat == Material.BIRCH_LOG;
    }

    /**
     * 檢查原版樹葉材質是否屬於指定原木樹種（杜絕砍雲杉時誤掃旁邊橡木／ExoticGarden 果樹的樹葉）。
     */
    static boolean matchesLogLeafMaterial(Material log, Material leaf) {
        if (log == null || leaf == null) {
            return false;
        }
        return switch (log) {
            case OAK_LOG -> leaf == Material.OAK_LEAVES
                    || leaf == Material.AZALEA_LEAVES
                    || leaf == Material.FLOWERING_AZALEA_LEAVES;
            case SPRUCE_LOG -> leaf == Material.SPRUCE_LEAVES;
            case BIRCH_LOG -> leaf == Material.BIRCH_LEAVES;
            case JUNGLE_LOG -> leaf == Material.JUNGLE_LEAVES;
            case ACACIA_LOG -> leaf == Material.ACACIA_LEAVES;
            case DARK_OAK_LOG -> leaf == Material.DARK_OAK_LEAVES;
            case CHERRY_LOG -> leaf == Material.CHERRY_LEAVES;
            case MANGROVE_LOG -> leaf == Material.MANGROVE_LEAVES;
            case PALE_OAK_LOG -> "PALE_OAK_LEAVES".equals(leaf.name());
            default -> true;
        };
    }

    /**
     * 依緊貼本次原木（距離 1 格、排除緊貼鄰樹活原木之葉片）的直連樹葉統計，嚴格判定此樹為「黏液果樹」或「原版樹」：
     * <ul>
     *     <li>唯有直連黏液果樹葉數量「嚴格大於」直連原版自然對應樹葉數量時，才判定為該佔多數的黏液果樹 ID。</li>
     *     <li>原版雲杉／橡木即使與黏液果樹樹冠相觸，也會因自身的原版自然葉佔絕大多數而穩穩維持原版判定，絕不會被劫持補種成黏液橡木苗。</li>
     * </ul>
     *
     * @return 判定為黏液果樹時回傳其 Slimefun ID；判定為原版樹時回傳 {@code null}
     */
    static String classifyTreeSpecies(int directNaturalMatchingLeaves, Map<String, Integer> directSlimefunCounts) {
        if (directSlimefunCounts == null || directSlimefunCounts.isEmpty()) {
            return null;
        }
        String bestId = null;
        int bestCount = 0;
        for (Map.Entry<String, Integer> e : directSlimefunCounts.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            int cnt = e.getValue();
            if (cnt > bestCount) {
                bestCount = cnt;
                bestId = e.getKey();
            }
        }
        if (bestId != null && bestCount > 0 && bestCount > directNaturalMatchingLeaves) {
            return bestId;
        }
        return null;
    }

    static CollectedTree collectConnectedLogs(
            GridPos startRoot,
            int minAllowedY,
            int maxY,
            boolean straightTrunk,
            int softMaxLogs,
            int hardMaxLogs,
            BlockCoordPredicate isTargetLog,
            BlockCoordPredicate isLeaf
    ) {
        Set<GridPos> logs = new LinkedHashSet<>();
        Set<GridPos> queuedSeeds = new HashSet<>();
        ArrayDeque<GridPos> queue = new ArrayDeque<>();

        if (isTargetLog.test(startRoot.x(), startRoot.y(), startRoot.z())) {
            queue.add(startRoot);
            queuedSeeds.add(startRoot);
        }

        boolean foundLeaves = false;
        while (!queue.isEmpty() && logs.size() < softMaxLogs) {
            GridPos seed = queue.pollFirst();
            if (logs.contains(seed) || !isTargetLog.test(seed.x(), seed.y(), seed.z())) {
                continue;
            }

            List<GridPos> columnLogs = new ArrayList<>();
            if (logs.add(seed)) {
                columnLogs.add(seed);
            }
            for (int ny = seed.y() + 1; ny <= maxY && logs.size() < hardMaxLogs; ny++) {
                if (!isTargetLog.test(seed.x(), ny, seed.z())) {
                    break;
                }
                GridPos pos = new GridPos(seed.x(), ny, seed.z());
                if (logs.add(pos)) {
                    columnLogs.add(pos);
                }
            }
            for (int ny = seed.y() - 1; ny >= minAllowedY && logs.size() < hardMaxLogs; ny--) {
                if (!isTargetLog.test(seed.x(), ny, seed.z())) {
                    break;
                }
                GridPos pos = new GridPos(seed.x(), ny, seed.z());
                if (logs.add(pos)) {
                    columnLogs.add(pos);
                }
            }

            for (GridPos cur : columnLogs) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = cur.x() + dx;
                            int ny = cur.y() + dy;
                            int nz = cur.z() + dz;
                            if (isLeaf.test(nx, ny, nz)) {
                                foundLeaves = true;
                                continue;
                            }
                            if (ny < minAllowedY || ny > maxY) {
                                continue;
                            }
                            if (dx == 0 && dz == 0) {
                                continue;
                            }
                            if (straightTrunk && (dy != 0 || (dx != 0 && dz != 0))) {
                                continue;
                            }
                            GridPos nb = new GridPos(nx, ny, nz);
                            if (!logs.contains(nb) && !queuedSeeds.contains(nb) && isTargetLog.test(nx, ny, nz)) {
                                queuedSeeds.add(nb);
                                queue.addLast(nb);
                            }
                        }
                    }
                }
            }
        }
        return new CollectedTree(logs, foundLeaves);
    }

    static boolean hasAdjacentUnfelledLog(
            int x,
            int y,
            int z,
            Set<GridPos> felledLogs,
            BlockCoordPredicate isAnyLog
    ) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    int nx = x + dx;
                    int ny = y + dy;
                    int nz = z + dz;
                    if (!felledLogs.contains(new GridPos(nx, ny, nz)) && isAnyLog.test(nx, ny, nz)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
