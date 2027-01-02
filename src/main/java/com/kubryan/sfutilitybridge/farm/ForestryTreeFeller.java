package com.kubryan.sfutilitybridge.farm;

import org.bukkit.Material;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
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
 *     <li>安全跨葉橋接：分枝樹種（大橡木／紅樹／深色橡木／叢林／相思／櫻花等）可跨越同類樹葉 1 格補捉空中斷連側枝，
 *         並檢查候選連通元件是否扎根土壤，絕不誤併隔壁獨立扎根的鄰樹。</li>
 *     <li>紅樹根系完整支援：可由地面 {@code MANGROVE_ROOTS} 起算向上連通整棵紅樹，保留地層泥濘紅樹根，並在樹幹投影中心補種單株胎生苗。</li>
 *     <li>樹冠連通 BFS 清葉與跨樹種孤兒葉收尾：取代過小的固定盒子，保護緊鄰活原木的葉片，並清理已無任何活原木支撐的孤兒自然葉／黏液葉。</li>
 *     <li>浮空殘木純淨樹冠環境判定：圍欄空閒清掃時僅清除完全不接觸土壤與建築方塊的空中殘木。</li>
 * </ul>
 */
final class ForestryTreeFeller {

    static final int MAX_LOGS_PER_FELL = 512;
    static final int MAX_LEAVES_PER_FELL = 2560;
    static final int MAX_LEAF_BFS_DEPTH = 7;
    static final int MAX_MANGROVE_ROOTS_PER_FELL = 256;
    static final int MAX_BRIDGED_COMPONENT_LOGS = 64;
    static final int MAX_FLOATING_CLUSTER_LOGS = 128;

    private static final int[][] CARDINAL_OFFSETS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private static final int[][] FULL_NEIGHBOR_OFFSETS = buildFullNeighborOffsets();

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

    record CollectedMangrove(Set<GridPos> logs, Set<GridPos> roots, boolean foundLeaves) {
    }

    record CollectedCanopy(Set<GridPos> leaves, Set<GridPos> outerRemainingNaturalLeaves) {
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
                for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                    int dx = off[0], dy = off[1], dz = off[2];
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
        return new CollectedTree(logs, foundLeaves);
    }

    /**
     * 安全跨葉橋接（僅供分枝樹種使用）：從已收集之主幹原木出發，跨越最多 1 格「同類樹葉」尋找隔葉斷連的同種側枝原木。
     * <p>
     * 安全機制：對每個跨葉觸及的候選原木，會先做有限大小的連通分量探查；只要該分量內任一原木（或其下方連通紅樹根）
     * 直接踩在土壤上，或分量大於 {@link #MAX_BRIDGED_COMPONENT_LOGS}，即判定為獨立扎根的鄰樹而非斷連側枝，絕不誤併！
     */
    static Set<GridPos> collectBridgedBranchLogs(
            Set<GridPos> baseLogs,
            int minAllowedY,
            int maxY,
            int maxTotalLogs,
            BlockCoordPredicate isTargetLog,
            BlockCoordPredicate isBridgeLeaf,
            BlockCoordPredicate isSoil,
            BlockCoordPredicate isMangroveRoot
    ) {
        Set<GridPos> result = new LinkedHashSet<>(baseLogs);
        if (baseLogs.isEmpty() || isBridgeLeaf == null || isSoil == null) {
            return result;
        }
        BlockCoordPredicate rootPred = isMangroveRoot != null ? isMangroveRoot : (x, y, z) -> false;

        Set<GridPos> rejected = new HashSet<>();
        List<GridPos> frontier = new ArrayList<>(baseLogs);

        // 最多執行兩輪跨葉跳躍（支援多段斷連大橡樹／紅樹側枝），仍維持極低開銷
        for (int hop = 0; hop < 2 && !frontier.isEmpty() && result.size() < maxTotalLogs; hop++) {
            Set<GridPos> bridgeLeaves = new HashSet<>();
            for (GridPos log : frontier) {
                for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                    int lx = log.x() + off[0];
                    int ly = log.y() + off[1];
                    int lz = log.z() + off[2];
                    if (ly < minAllowedY || ly > maxY) continue;
                    GridPos lp = new GridPos(lx, ly, lz);
                    if (!result.contains(lp) && isBridgeLeaf.test(lx, ly, lz)) {
                        bridgeLeaves.add(lp);
                    }
                }
            }

            List<GridPos> nextFrontier = new ArrayList<>();
            for (GridPos leafPos : bridgeLeaves) {
                if (result.size() >= maxTotalLogs) {
                    break;
                }
                for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                    int cx = leafPos.x() + off[0];
                    int cy = leafPos.y() + off[1];
                    int cz = leafPos.z() + off[2];
                    if (cy < minAllowedY || cy > maxY) continue;
                    GridPos cand = new GridPos(cx, cy, cz);
                    if (result.contains(cand) || rejected.contains(cand)) {
                        continue;
                    }
                    if (!isTargetLog.test(cx, cy, cz)) {
                        continue;
                    }

                    // 展開該候選原木於「排除已收集原木後」的連通分量，確認是否完全未扎根土壤
                    Set<GridPos> component = exploreUnrootedBranchComponent(
                            cand, minAllowedY, maxY, result, isTargetLog, rootPred, isSoil
                    );
                    if (component == null) {
                        // 扎根土壤（屬隔壁獨立活樹）或超過側枝上限 → 整組拒收並快取防重複展開
                        markConnectedRejected(cand, minAllowedY, maxY, result, rejected, isTargetLog);
                        continue;
                    }
                    if (result.size() + component.size() > maxTotalLogs) {
                        continue;
                    }
                    for (GridPos added : component) {
                        if (result.add(added)) {
                            nextFrontier.add(added);
                        }
                    }
                }
            }
            frontier = nextFrontier;
        }
        return result;
    }

    private static Set<GridPos> exploreUnrootedBranchComponent(
            GridPos seed,
            int minAllowedY,
            int maxY,
            Set<GridPos> alreadyFelled,
            BlockCoordPredicate isTargetLog,
            BlockCoordPredicate isMangroveRoot,
            BlockCoordPredicate isSoil
    ) {
        Set<GridPos> compLogs = new LinkedHashSet<>();
        Set<GridPos> visited = new HashSet<>();
        ArrayDeque<GridPos> q = new ArrayDeque<>();
        visited.add(seed);
        q.addLast(seed);

        while (!q.isEmpty()) {
            GridPos cur = q.pollFirst();
            boolean isLog = isTargetLog.test(cur.x(), cur.y(), cur.z());
            if (isLog) {
                compLogs.add(cur);
                if (compLogs.size() > MAX_BRIDGED_COMPONENT_LOGS) {
                    return null;
                }
            }
            // 只要分量中任一原木或紅樹根下方直接踩在土壤上，即視為獨立扎根的鄰樹 → 拒收
            if (isSoil.test(cur.x(), cur.y() - 1, cur.z())) {
                return null;
            }
            for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                int nx = cur.x() + off[0];
                int ny = cur.y() + off[1];
                int nz = cur.z() + off[2];
                if (ny < minAllowedY || ny > maxY) continue;
                GridPos nb = new GridPos(nx, ny, nz);
                if (alreadyFelled.contains(nb) || !visited.add(nb)) {
                    continue;
                }
                if (isTargetLog.test(nx, ny, nz) || isMangroveRoot.test(nx, ny, nz)) {
                    q.addLast(nb);
                    if (visited.size() > MAX_BRIDGED_COMPONENT_LOGS * 2) {
                        return null;
                    }
                }
            }
        }
        return compLogs;
    }

    private static void markConnectedRejected(
            GridPos seed,
            int minAllowedY,
            int maxY,
            Set<GridPos> alreadyFelled,
            Set<GridPos> rejected,
            BlockCoordPredicate isTargetLog
    ) {
        ArrayDeque<GridPos> q = new ArrayDeque<>();
        if (rejected.add(seed)) {
            q.addLast(seed);
        }
        int budget = 128;
        while (!q.isEmpty() && budget-- > 0) {
            GridPos cur = q.pollFirst();
            for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                int nx = cur.x() + off[0];
                int ny = cur.y() + off[1];
                int nz = cur.z() + off[2];
                if (ny < minAllowedY || ny > maxY) continue;
                GridPos nb = new GridPos(nx, ny, nz);
                if (!alreadyFelled.contains(nb) && isTargetLog.test(nx, ny, nz) && rejected.add(nb)) {
                    q.addLast(nb);
                }
            }
        }
    }

    /**
     * 紅樹（Mangrove）專屬連通掃描：從地面 {@code MANGROVE_ROOTS} 或 {@code MANGROVE_LOG} 出發，
     * 同時遍歷連通的地上紅樹根與紅樹原木，完整收割懸空於根系之上的紅樹主幹，且不破壞地層的 {@code MUDDY_MANGROVE_ROOTS}。
     */
    static CollectedMangrove collectMangroveTree(
            GridPos startPos,
            int minAllowedY,
            int maxY,
            int maxLogs,
            int maxRoots,
            BlockCoordPredicate isMangroveLog,
            BlockCoordPredicate isMangroveRoot,
            BlockCoordPredicate isLeaf
    ) {
        Set<GridPos> logs = new LinkedHashSet<>();
        Set<GridPos> roots = new LinkedHashSet<>();
        Set<GridPos> visited = new HashSet<>();
        ArrayDeque<GridPos> queue = new ArrayDeque<>();

        if (isMangroveLog.test(startPos.x(), startPos.y(), startPos.z())
                || isMangroveRoot.test(startPos.x(), startPos.y(), startPos.z())) {
            visited.add(startPos);
            queue.addLast(startPos);
        }

        boolean foundLeaves = false;
        while (!queue.isEmpty()) {
            GridPos cur = queue.pollFirst();
            boolean isLog = isMangroveLog.test(cur.x(), cur.y(), cur.z());
            boolean isRoot = !isLog && isMangroveRoot.test(cur.x(), cur.y(), cur.z());
            if (isLog) {
                if (logs.size() >= maxLogs) continue;
                logs.add(cur);
            } else if (isRoot) {
                if (roots.size() >= maxRoots) continue;
                roots.add(cur);
            } else {
                continue;
            }

            for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                int nx = cur.x() + off[0];
                int ny = cur.y() + off[1];
                int nz = cur.z() + off[2];
                if (isLeaf.test(nx, ny, nz)) {
                    foundLeaves = true;
                    continue;
                }
                if (ny < minAllowedY || ny > maxY) continue;
                GridPos nb = new GridPos(nx, ny, nz);
                if (visited.contains(nb)) continue;
                if ((logs.size() < maxLogs && isMangroveLog.test(nx, ny, nz))
                        || (roots.size() < maxRoots && isMangroveRoot.test(nx, ny, nz))) {
                    visited.add(nb);
                    queue.addLast(nb);
                }
            }
        }
        return new CollectedMangrove(logs, roots, foundLeaves);
    }

    /**
     * 從紅樹所有落地土壤格點中，選出最接近「紅樹原木中心投影 (avgX, avgZ)」的單一補種位置。
     */
    static GridPos pickMangroveReplantSpot(Set<GridPos> logs, List<GridPos> groundedSpots) {
        if (groundedSpots == null || groundedSpots.isEmpty()) {
            return null;
        }
        if (logs == null || logs.isEmpty()) {
            return groundedSpots.get(0);
        }
        double sumX = 0.0;
        double sumZ = 0.0;
        int minLogY = Integer.MAX_VALUE;
        for (GridPos p : logs) {
            if (p.y() < minLogY) {
                minLogY = p.y();
            }
        }
        int baseCount = 0;
        for (GridPos p : logs) {
            if (p.y() <= minLogY + 2) {
                sumX += p.x();
                sumZ += p.z();
                baseCount++;
            }
        }
        double centerX = sumX / Math.max(1, baseCount);
        double centerZ = sumZ / Math.max(1, baseCount);

        GridPos best = groundedSpots.get(0);
        double bestDistSq = Double.MAX_VALUE;
        for (GridPos spot : groundedSpots) {
            double dx = spot.x() - centerX;
            double dz = spot.z() - centerZ;
            double d2 = dx * dx + dz * dz;
            if (d2 < bestDistSq || (d2 == bestDistSq && spot.y() < best.y())) {
                bestDistSq = d2;
                best = spot;
            }
        }
        return best;
    }

    /**
     * 樹冠連通 BFS 清葉器：從本次砍伐原木出發，第 1 層採 26 鄰格（補捉斜角樹冠）、第 2..maxDepth 層採 6 面連通。
     * <ul>
     *     <li>緊鄰其他未砍原木（距離 1 格）的葉片立即保護且停止穿透，避免密植鄰樹被剃禿。</li>
     *     <li>支援清理「主體對應葉」以及「已無任何活原木支撐的異種孤兒自然葉／孤兒黏液葉」。</li>
     *     <li>同步回傳位於清葉邊界外、仍為原版自然葉的剩餘外圍葉，供呼叫端交給 FastLeafDecay 保險收尾。</li>
     * </ul>
     */
    static CollectedCanopy collectCanopyLeaves(
            Set<GridPos> felledLogs,
            int minY,
            int maxY,
            int maxDepth,
            int maxLeaves,
            BlockCoordPredicate isAnyLeaf,
            BlockCoordPredicate isClearableLeaf,
            BlockCoordPredicate isRemainingNaturalLeaf,
            BlockCoordPredicate hasAdjacentUnfelledLog
    ) {
        Set<GridPos> leaves = new LinkedHashSet<>();
        Set<GridPos> outerRemainingNatural = new LinkedHashSet<>();
        if (felledLogs == null || felledLogs.isEmpty()) {
            return new CollectedCanopy(leaves, outerRemainingNatural);
        }

        Set<GridPos> visited = new HashSet<>(felledLogs.size() * 4);
        ArrayDeque<BfsNode> queue = new ArrayDeque<>(felledLogs.size() * 2);

        for (GridPos log : felledLogs) {
            if (visited.add(log)) {
                queue.addLast(new BfsNode(log.x(), log.y(), log.z(), 0));
            }
        }

        while (!queue.isEmpty()) {
            BfsNode cur = queue.pollFirst();
            int nextDepth = cur.depth() + 1;
            int[][] offsets = (cur.depth() == 0) ? FULL_NEIGHBOR_OFFSETS : CARDINAL_OFFSETS;

            for (int[] off : offsets) {
                int nx = cur.x() + off[0];
                int ny = cur.y() + off[1];
                int nz = cur.z() + off[2];
                if (ny < minY || ny > maxY) {
                    continue;
                }
                GridPos nextPos = new GridPos(nx, ny, nz);
                if (!visited.add(nextPos)) {
                    continue;
                }
                if (!isAnyLeaf.test(nx, ny, nz)) {
                    continue;
                }
                if (hasAdjacentUnfelledLog.test(nx, ny, nz)) {
                    // 保護緊貼鄰樹活原木的葉片，並停止向鄰樹樹冠繼續擴散
                    continue;
                }
                if (nextDepth > maxDepth || leaves.size() >= maxLeaves) {
                    if (isRemainingNaturalLeaf != null && isRemainingNaturalLeaf.test(nx, ny, nz)) {
                        outerRemainingNatural.add(nextPos);
                    }
                    continue;
                }
                if (!isClearableLeaf.test(nx, ny, nz)) {
                    continue;
                }
                leaves.add(nextPos);
                queue.addLast(new BfsNode(nx, ny, nz, nextDepth));
            }
        }
        return new CollectedCanopy(leaves, outerRemainingNatural);
    }

    /**
     * 圍欄模式空閒清掃專用的「孤立浮空殘木分量」探查：
     * 採用嚴格白名單安全防線——整組連通原木（含紅樹根）不得觸及土壤，且周圍 26 鄰格（排除分量自身）
     * 必須 100% 屬於純淨樹冠環境（空氣／樹葉／藤蔓／可可豆／苔蘚地毯／懸掛紅樹苗／可收穫果實），
     * 只要接觸任何建築方塊、蜂窩、樹液龍頭、地面或 Slimefun 機器，立即回傳 {@code null} 放棄清理！
     */
    static Set<GridPos> collectIsolatedFloatingLogCluster(
            GridPos seed,
            int minY,
            int maxY,
            int maxLogs,
            BlockCoordPredicate isClusterWood,
            BlockCoordPredicate isSoil,
            BlockCoordPredicate isPureCanopyEnvironment
    ) {
        if (!isClusterWood.test(seed.x(), seed.y(), seed.z())) {
            return null;
        }
        Set<GridPos> cluster = new LinkedHashSet<>();
        ArrayDeque<GridPos> queue = new ArrayDeque<>();
        cluster.add(seed);
        queue.addLast(seed);

        while (!queue.isEmpty()) {
            GridPos cur = queue.pollFirst();
            if (isSoil.test(cur.x(), cur.y() - 1, cur.z())) {
                return null;
            }
            for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                int nx = cur.x() + off[0];
                int ny = cur.y() + off[1];
                int nz = cur.z() + off[2];
                if (ny < minY || ny > maxY) {
                    return null;
                }
                GridPos nb = new GridPos(nx, ny, nz);
                if (cluster.contains(nb)) {
                    continue;
                }
                if (isClusterWood.test(nx, ny, nz)) {
                    if (cluster.size() >= maxLogs) {
                        return null;
                    }
                    cluster.add(nb);
                    queue.addLast(nb);
                } else if (!isPureCanopyEnvironment.test(nx, ny, nz)) {
                    return null;
                }
            }
        }
        return cluster;
    }

    static boolean hasAdjacentUnfelledLog(
            int x,
            int y,
            int z,
            Set<GridPos> felledLogs,
            BlockCoordPredicate isAnyLog
    ) {
        for (int[] off : FULL_NEIGHBOR_OFFSETS) {
            int nx = x + off[0];
            int ny = y + off[1];
            int nz = z + off[2];
            if (!felledLogs.contains(new GridPos(nx, ny, nz)) && isAnyLog.test(nx, ny, nz)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasUnfelledLogWithinRadius(
            int x,
            int y,
            int z,
            int radius,
            Set<GridPos> felledLogs,
            BlockCoordPredicate isAnyLog
    ) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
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

    private static int[][] buildFullNeighborOffsets() {
        int[][] offsets = new int[26][3];
        int idx = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    offsets[idx][0] = dx;
                    offsets[idx][1] = dy;
                    offsets[idx][2] = dz;
                    idx++;
                }
            }
        }
        return offsets;
    }

    private record BfsNode(int x, int y, int z, int depth) {
    }
}
