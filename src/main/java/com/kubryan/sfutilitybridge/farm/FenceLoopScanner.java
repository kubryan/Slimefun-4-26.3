package com.kubryan.sfutilitybridge.farm;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 農場管理器封閉柵欄迴圈掃描器：
 * <ul>
 *     <li>支援任意種類混搭的柵欄（{@link Tag#FENCES}）、柵欄門（{@link Tag#FENCE_GATES}）與石牆（{@link Tag#WALLS}）。</li>
 *     <li>嚴格要求圍成「單一簡單封閉迴圈」：每個邊界節點度數必須嚴格等於 2，禁止 T 字／十字分岔與缺口。</li>
 *     <li>旁邊緊貼一般實心方塊完全允許（不計為柵欄分岔）。</li>
 *     <li>支援兩種擺放模式：① 農場管理器本身作為邊界的一格（接 2 根柵欄）；② 農場管理器緊貼封閉柵欄外側。</li>
 *     <li>以 2D 外圍 Flood-Fill 精準計算任意多邊形圍欄內部的所有 (x, z) 格子。</li>
 * </ul>
 */
public final class FenceLoopScanner {

    private static final BlockFace[] HORIZONTAL = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private FenceLoopScanner() {
    }

    public record TileCoord(int x, int z) {}

    public record ScanResult(
            boolean valid,
            String errorMessage,
            Set<TileCoord> perimeterTiles,
            Set<TileCoord> interiorTiles,
            List<Block> errorBlocks,
            boolean managerIsPartOfPerimeter
    ) {
        public static ScanResult invalid(String reason, List<Block> errorBlocks) {
            return new ScanResult(false, reason, Set.of(), Set.of(),
                    errorBlocks != null ? Collections.unmodifiableList(errorBlocks) : List.of(), false);
        }

        public static ScanResult valid(
                Set<TileCoord> perimeter,
                Set<TileCoord> interior,
                boolean managerIsPartOfPerimeter
        ) {
            return new ScanResult(true, null,
                    Collections.unmodifiableSet(perimeter),
                    Collections.unmodifiableSet(interior),
                    List.of(),
                    managerIsPartOfPerimeter);
        }
    }

    public static boolean isFenceBoundary(Block block) {
        if (block == null) {
            return false;
        }
        if (Tag.FENCES.isTagged(block.getType())
                || Tag.FENCE_GATES.isTagged(block.getType())
                || Tag.WALLS.isTagged(block.getType())) {
            return true;
        }
        // 允許農場管理器、牧場採集機與林業管理器作為封閉柵欄邊界的一員（支援嵌於柵欄上）
        try {
            String sfId = BlockStorage.checkID(block);
            if (FarmManagerService.FARM_MANAGER_ID.equals(sfId)
                    || AgroMachineType.RANCH_COLLECTOR.getSlimefunId().equals(sfId)
                    || AgroMachineType.TREE_FORESTER.getSlimefunId().equals(sfId)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 先掃描 {@code block} 所在高度的封閉柵欄圈；若該層無相鄰柵欄，則自動向下檢查 1 格（Y - 1），
     * 讓上下疊放於農場管理器上方的牧場採集機可直接共用同一圈圍欄。
     */
    public static ScanResult scanPenWithVerticalFallback(Block block, int maxPerimeter, int maxArea) {
        ScanResult direct = scanPen(block, maxPerimeter, maxArea);
        if (direct.valid() || block == null) {
            return direct;
        }
        Block below = block.getRelative(BlockFace.DOWN);
        ScanResult belowRes = scanPen(below, maxPerimeter, maxArea);
        return belowRes.valid() ? belowRes : direct;
    }

    public static ScanResult scanPen(Block managerBlock, int maxPerimeter, int maxArea) {
        if (managerBlock == null || managerBlock.getWorld() == null) {
            return ScanResult.invalid("無效的管理器位置。", List.of());
        }
        World world = managerBlock.getWorld();
        int y = managerBlock.getY();
        TileCoord managerTile = new TileCoord(managerBlock.getX(), managerBlock.getZ());

        // 找出與管理器水平相鄰的所有柵欄／柵欄門
        List<Block> adjacentFences = new ArrayList<>();
        for (BlockFace face : HORIZONTAL) {
            Block nb = managerBlock.getRelative(face);
            if (isFenceBoundary(nb)) {
                adjacentFences.add(nb);
            }
        }
        if (adjacentFences.isEmpty()) {
            return ScanResult.invalid("農場管理器周圍未連接任何柵欄或柵欄門！", List.of(managerBlock));
        }

        // BFS 收集所有與上述柵欄相連的柵欄連通分量（僅沿柵欄／柵欄門走，一般方塊不視為分岔）
        Set<TileCoord> fenceSet = new HashSet<>();
        ArrayDeque<TileCoord> queue = new ArrayDeque<>();
        for (Block f : adjacentFences) {
            TileCoord tc = new TileCoord(f.getX(), f.getZ());
            if (fenceSet.add(tc)) {
                queue.add(tc);
            }
        }

        while (!queue.isEmpty()) {
            if (fenceSet.size() > maxPerimeter) {
                return ScanResult.invalid("相連柵欄數量超過上限（最多 " + maxPerimeter + " 格）！", List.of(managerBlock));
            }
            TileCoord cur = queue.poll();
            for (BlockFace face : HORIZONTAL) {
                int nx = cur.x() + face.getModX();
                int nz = cur.z() + face.getModZ();
                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                    return ScanResult.invalid("柵欄範圍跨越未加載區塊，請確保圍欄所在區塊已加載。", List.of());
                }
                TileCoord next = new TileCoord(nx, nz);
                if (next.equals(managerTile) || fenceSet.contains(next)) {
                    continue;
                }
                if (isFenceBoundary(world.getBlockAt(nx, y, nz))) {
                    fenceSet.add(next);
                    queue.add(next);
                }
            }
        }

        // 檢查模式 A：管理器本身就是圍欄邊界的一格（管理器接 2 根柵欄，且所有柵欄+管理器節點度數皆嚴格為 2）
        Set<TileCoord> perimeterWithManager = new HashSet<>(fenceSet);
        perimeterWithManager.add(managerTile);
        List<Block> errorsModeA = findInvalidDegreeBlocks(world, y, perimeterWithManager);
        if (errorsModeA.isEmpty() && isSingleConnectedComponent(perimeterWithManager)) {
            return buildInteriorResult(perimeterWithManager, maxArea, true);
        }

        // 檢查模式 B：管理器緊貼在完整封閉柵欄圈外側（所有柵欄節點度數皆嚴格為 2，且為單一迴圈）
        List<Block> errorsModeB = findInvalidDegreeBlocks(world, y, fenceSet);
        if (errorsModeB.isEmpty() && isSingleConnectedComponent(fenceSet)) {
            return buildInteriorResult(fenceSet, maxArea, false);
        }

        // 兩種模式皆不成立：回報錯誤較少的錯誤位置供紅色粒子高亮
        List<Block> chosenErrors = (errorsModeA.size() <= errorsModeB.size()) ? errorsModeA : errorsModeB;
        boolean hasBranch = false;
        Set<TileCoord> checkGraph = (errorsModeA.size() <= errorsModeB.size()) ? perimeterWithManager : fenceSet;
        for (Block eb : chosenErrors) {
            if (degreeIn(checkGraph, new TileCoord(eb.getX(), eb.getZ())) >= 3) {
                hasBranch = true;
                break;
            }
        }
        String msg = hasBranch
                ? "柵欄出現分岔（T 字或十字相連，不可柵欄連著柵欄隔間），請改為單一封閉柵欄圈！"
                : "柵欄未完全封閉或存在斷口，請圍成完整封閉的一圈！";
        return ScanResult.invalid(msg, chosenErrors);
    }

    private static List<Block> findInvalidDegreeBlocks(World world, int y, Set<TileCoord> graph) {
        List<Block> bad = new ArrayList<>();
        for (TileCoord tc : graph) {
            int deg = degreeIn(graph, tc);
            if (deg != 2) {
                bad.add(world.getBlockAt(tc.x(), y, tc.z()));
            }
        }
        return bad;
    }

    private static int degreeIn(Set<TileCoord> graph, TileCoord tc) {
        int deg = 0;
        for (BlockFace f : HORIZONTAL) {
            if (graph.contains(new TileCoord(tc.x() + f.getModX(), tc.z() + f.getModZ()))) {
                deg++;
            }
        }
        return deg;
    }

    private static boolean isSingleConnectedComponent(Set<TileCoord> graph) {
        if (graph.size() < 4) {
            return false;
        }
        TileCoord start = graph.iterator().next();
        Set<TileCoord> visited = new HashSet<>();
        ArrayDeque<TileCoord> q = new ArrayDeque<>();
        visited.add(start);
        q.add(start);
        while (!q.isEmpty()) {
            TileCoord cur = q.poll();
            for (BlockFace f : HORIZONTAL) {
                TileCoord next = new TileCoord(cur.x() + f.getModX(), cur.z() + f.getModZ());
                if (graph.contains(next) && visited.add(next)) {
                    q.add(next);
                }
            }
        }
        return visited.size() == graph.size();
    }

    private static ScanResult buildInteriorResult(
            Set<TileCoord> perimeter,
            int maxArea,
            boolean managerIsPartOfPerimeter
    ) {
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (TileCoord tc : perimeter) {
            if (tc.x() < minX) minX = tc.x();
            if (tc.x() > maxX) maxX = tc.x();
            if (tc.z() < minZ) minZ = tc.z();
            if (tc.z() > maxZ) maxZ = tc.z();
        }

        int padMinX = minX - 1, padMaxX = maxX + 1;
        int padMinZ = minZ - 1, padMaxZ = maxZ + 1;
        long boxArea = (long) (padMaxX - padMinX + 1) * (padMaxZ - padMinZ + 1);
        if (boxArea > (long) maxArea * 4L + 256L) {
            return ScanResult.invalid("圍欄包圍範圍過大，請縮小至 " + maxArea + " 格面積以內。", List.of());
        }

        // 外圍 Flood-Fill 找出所有外部格
        Set<TileCoord> exterior = new HashSet<>();
        ArrayDeque<TileCoord> q = new ArrayDeque<>();
        TileCoord seed = new TileCoord(padMinX, padMinZ);
        exterior.add(seed);
        q.add(seed);

        while (!q.isEmpty()) {
            TileCoord cur = q.poll();
            for (BlockFace f : HORIZONTAL) {
                int nx = cur.x() + f.getModX();
                int nz = cur.z() + f.getModZ();
                if (nx < padMinX || nx > padMaxX || nz < padMinZ || nz > padMaxZ) {
                    continue;
                }
                TileCoord next = new TileCoord(nx, nz);
                if (!perimeter.contains(next) && exterior.add(next)) {
                    q.add(next);
                }
            }
        }

        // 邊界盒內所有「非邊界且非外部」的格子即為精準內部格
        Set<TileCoord> interior = new HashSet<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                TileCoord tc = new TileCoord(x, z);
                if (!perimeter.contains(tc) && !exterior.contains(tc)) {
                    interior.add(tc);
                }
            }
        }

        if (interior.isEmpty()) {
            return ScanResult.invalid("柵欄內部沒有任何可供動物站立的空間！", List.of());
        }
        if (interior.size() > maxArea) {
            return ScanResult.invalid("圍欄內部面積（" + interior.size() + " 格）超過上限（" + maxArea + " 格）！", List.of());
        }

        return ScanResult.valid(perimeter, interior, managerIsPartOfPerimeter);
    }
}
