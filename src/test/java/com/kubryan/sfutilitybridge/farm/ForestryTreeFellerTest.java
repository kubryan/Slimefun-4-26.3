package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.farm.ForestryTreeFeller.CollectedTree;
import com.kubryan.sfutilitybridge.farm.ForestryTreeFeller.GridPos;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ForestryTreeFellerTest {

    @Test
    void megaSpruceFull31BlocksCollectedCompletelyWithoutMissingAnyLog() {
        Set<GridPos> logs = new HashSet<>();
        Set<GridPos> leaves = new HashSet<>();
        for (int y = 64; y < 95; y++) {
            for (int x = 0; x <= 1; x++) {
                for (int z = 0; z <= 1; z++) {
                    logs.add(new GridPos(x, y, z));
                }
            }
        }
        // 樹頂尖葉（模擬大松樹僅頂部有葉）
        leaves.add(new GridPos(0, 95, 0));

        CollectedTree res = ForestryTreeFeller.collectConnectedLogs(
                new GridPos(0, 64, 0),
                61, 104,
                ForestryTreeFeller.isStraightTrunkLog(Material.SPRUCE_LOG),
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertEquals(124, res.logs().size());
        assertEquals(logs, res.logs());
    }

    @Test
    void diagonallyAdjacentMegaSprucesDoNotMergeIntoOneFell() {
        Set<GridPos> logs = new HashSet<>();
        Set<GridPos> leaves = new HashSet<>();
        // Tree 1: (0..1, 64..93, 0..1)
        // Tree 2: (2..3, 64..93, 2..3) — 與 Tree 1 對角緊鄰
        for (int y = 64; y < 94; y++) {
            for (int dx = 0; dx <= 1; dx++) {
                for (int dz = 0; dz <= 1; dz++) {
                    logs.add(new GridPos(dx, y, dz));
                    logs.add(new GridPos(2 + dx, y, 2 + dz));
                }
            }
        }
        leaves.add(new GridPos(0, 94, 0));
        leaves.add(new GridPos(2, 94, 2));

        CollectedTree res = ForestryTreeFeller.collectConnectedLogs(
                new GridPos(0, 64, 0),
                61, 104,
                true,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertEquals(120, res.logs().size(), "對角相鄰的兩棵大雲杉應各自分開砍伐，不合併");
        assertFalse(res.logs().contains(new GridPos(2, 64, 2)));
    }

    @Test
    void solidWallExceedingSoftCapNeverSeversAnyVerticalColumnMidAir() {
        Set<GridPos> logs = new HashSet<>();
        Set<GridPos> leaves = new HashSet<>();
        // 模擬 24 根緊貼成牆的 30 格高雲杉柱（720 格，超過軟上限 512）
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 2; z++) {
                for (int y = 64; y < 94; y++) {
                    logs.add(new GridPos(x, y, z));
                }
                leaves.add(new GridPos(x, 94, z));
            }
        }

        CollectedTree res = ForestryTreeFeller.collectConnectedLogs(
                new GridPos(0, 64, 0),
                61, 104,
                true,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertTrue(res.logs().size() >= ForestryTreeFeller.MAX_LOGS_PER_FELL);
        assertEquals(0, res.logs().size() % 30, "每根被開砍的垂直柱體必須 100% 完整收完，不可留空中殘木");

        // 驗證每一根 (x, z) 柱體要嘛整根全在 res.logs()，要嘛整根完全未動
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 2; z++) {
                boolean bottomFelled = res.logs().contains(new GridPos(x, 64, z));
                for (int y = 64; y < 94; y++) {
                    assertEquals(bottomFelled, res.logs().contains(new GridPos(x, y, z)),
                            "柱體 (" + x + "," + z + ") 在 y=" + y + " 不得被半空截斷");
                }
            }
        }
    }

    @Test
    void unevenTerrainDescendsDownToCaptureLowerRootLog() {
        Set<GridPos> logs = new HashSet<>();
        Set<GridPos> leaves = new HashSet<>();
        // 柱體 A 從 y=65 起，緊鄰柱體 B 從 y=64 起（低 1 格地形）
        for (int y = 65; y <= 75; y++) logs.add(new GridPos(0, y, 0));
        for (int y = 64; y <= 74; y++) logs.add(new GridPos(1, y, 0));
        leaves.add(new GridPos(0, 76, 0));

        // 刻意從較高的 y=65 開始掃描（模擬圍欄模式順序）
        CollectedTree res = ForestryTreeFeller.collectConnectedLogs(
                new GridPos(0, 65, 0),
                62, 105,
                true,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertTrue(res.logs().contains(new GridPos(1, 64, 0)), "必須向下探查收齊較低地形的樹根原木");
        assertEquals(logs, res.logs());
    }

    @Test
    void adjacentUnfelledLogProtectsNeighborTreeLeavesFromGoingBald() {
        Set<GridPos> felledLogs = Set.of(new GridPos(0, 64, 0), new GridPos(0, 65, 0));
        Set<GridPos> allLogs = Set.of(
                new GridPos(0, 64, 0), new GridPos(0, 65, 0),
                new GridPos(3, 64, 0), new GridPos(3, 65, 0) // 旁邊另一棵未砍的雲杉
        );

        // 距離鄰樹樹幹 1 格內的樹葉必須被保護，不可被砍 A 樹時順手剃光
        assertTrue(ForestryTreeFeller.hasAdjacentUnfelledLog(
                2, 65, 0, felledLogs, (x, y, z) -> allLogs.contains(new GridPos(x, y, z))
        ));
        assertTrue(ForestryTreeFeller.hasAdjacentUnfelledLog(
                3, 66, 0, felledLogs, (x, y, z) -> allLogs.contains(new GridPos(x, y, z))
        ));
        // 僅貼著本次已砍樹木的樹葉可正常清除
        assertFalse(ForestryTreeFeller.hasAdjacentUnfelledLog(
                1, 65, 0, felledLogs, (x, y, z) -> allLogs.contains(new GridPos(x, y, z))
        ));
    }

    @Test
    void branchingTreesStillFollowDiagonalBranches() {
        Set<GridPos> logs = Set.of(
                new GridPos(0, 64, 0),
                new GridPos(0, 65, 0),
                new GridPos(1, 66, 1), // 斜向分枝（相思木／深色橡木／大型橡樹）
                new GridPos(2, 67, 2)
        );
        Set<GridPos> leaves = Set.of(new GridPos(2, 68, 2));

        CollectedTree res = ForestryTreeFeller.collectConnectedLogs(
                new GridPos(0, 64, 0),
                61, 104,
                ForestryTreeFeller.isStraightTrunkLog(Material.ACACIA_LOG),
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertEquals(logs, res.logs());
    }

    @Test
    void vanillaSpruceTouchingNearbySlimefunLeavesIsNeverHijackedAsSlimefunTree() {
        // 原版雲杉緊貼樹幹有 24 片自然雲杉葉，旁邊僅擦到 2 片鄰居 ExoticGarden 果樹葉 → 必須維持原版雲杉判定 (null)
        assertNull(ForestryTreeFeller.classifyTreeSpecies(24, Map.of("APPLE_SAPLING", 2)));
        // 即使只有 3 片自然葉、擦到 3 片黏液葉（平手），也不應誤判成黏液果樹
        assertNull(ForestryTreeFeller.classifyTreeSpecies(3, Map.of("APPLE_SAPLING", 3)));
    }

    @Test
    void slimefunFruitTreeIdentifiedAccuratelyAndPicksMajoritySpecies() {
        // 真正的 ExoticGarden 果樹直連樹葉皆為 persistent + BlockStorage（原版自然葉 0 片）→ 精準識別其果樹 ID
        assertEquals("ORANGE_SAPLING", ForestryTreeFeller.classifyTreeSpecies(0, Map.of("ORANGE_SAPLING", 16)));
        // 兩棵不同果樹相鄰時，取直連葉數量佔多數的那一種果樹 ID
        assertEquals("LEMON_SAPLING", ForestryTreeFeller.classifyTreeSpecies(1, Map.of("LEMON_SAPLING", 14, "APPLE_SAPLING", 2)));
    }

    @Test
    void matchesLogLeafMaterialStrictlySeparatesSpruceFromOakLeaves() {
        assertTrue(ForestryTreeFeller.matchesLogLeafMaterial(Material.SPRUCE_LOG, Material.SPRUCE_LEAVES));
        assertFalse(ForestryTreeFeller.matchesLogLeafMaterial(Material.SPRUCE_LOG, Material.OAK_LEAVES));
        assertTrue(ForestryTreeFeller.matchesLogLeafMaterial(Material.OAK_LOG, Material.OAK_LEAVES));
        assertTrue(ForestryTreeFeller.matchesLogLeafMaterial(Material.OAK_LOG, Material.AZALEA_LEAVES));
        assertFalse(ForestryTreeFeller.matchesLogLeafMaterial(Material.OAK_LOG, Material.SPRUCE_LEAVES));
    }
}
