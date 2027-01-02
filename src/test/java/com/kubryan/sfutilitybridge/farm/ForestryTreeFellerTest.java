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

    @Test
    void bridgedBranchLogsCaptureDetachedOakBranchWithoutMergingGroundedNeighborTree() {
        // 模擬密植橡樹林（像截圖中緊密排成網格的大橡樹）：
        // Tree A 主幹 (0,64..70,0) + 隔 1 格樹葉的空中斷連側枝 (0,71..72,2) 與 (1,72,2)
        // Tree B 獨立扎根鄰樹 (2,64..70,0)，與 Tree A 之間也只隔 1 格樹葉 (1,68,0)
        Set<GridPos> allLogs = new HashSet<>();
        Set<GridPos> baseLogs = new HashSet<>();
        for (int y = 64; y <= 70; y++) {
            GridPos a = new GridPos(0, y, 0);
            allLogs.add(a);
            baseLogs.add(a);
            allLogs.add(new GridPos(2, y, 0)); // Tree B 獨立主幹
        }
        // Tree A 隔葉側枝（未扎根土壤）
        GridPos branch1 = new GridPos(0, 71, 2);
        GridPos branch2 = new GridPos(0, 72, 2);
        GridPos branch3 = new GridPos(1, 72, 2);
        allLogs.addAll(Set.of(branch1, branch2, branch3));

        // 橋接樹葉：一格在 Tree A 與側枝之間，一格在 Tree A 與 Tree B 之間
        Set<GridPos> bridgeLeaves = Set.of(
                new GridPos(0, 70, 1), // 橋接 Tree A -> branch1
                new GridPos(1, 68, 0)  // 橋接 Tree A -> Tree B
        );
        Set<GridPos> soil = Set.of(
                new GridPos(0, 63, 0),
                new GridPos(2, 63, 0)
        );

        Set<GridPos> expanded = ForestryTreeFeller.collectBridgedBranchLogs(
                baseLogs,
                61, 104,
                ForestryTreeFeller.MAX_LOGS_PER_FELL + 56,
                (x, y, z) -> allLogs.contains(new GridPos(x, y, z)),
                (x, y, z) -> bridgeLeaves.contains(new GridPos(x, y, z)),
                (x, y, z) -> soil.contains(new GridPos(x, y, z)),
                null
        );

        assertTrue(expanded.contains(branch1), "必須補捉隔 1 格樹葉的空中斷連側枝");
        assertTrue(expanded.contains(branch2), "必須連同側枝連通原木一起收齊");
        assertTrue(expanded.contains(branch3), "必須收齊側枝橫向延伸木");
        assertFalse(expanded.contains(new GridPos(2, 68, 0)), "絕不可透過樹葉橋接誤併旁邊獨立扎根的鄰樹");
        assertFalse(expanded.contains(new GridPos(2, 64, 0)));
    }

    @Test
    void mangroveTreeCollectedFromRootsWithSingleCenterReplantSpot() {
        // 模擬紅樹：地面紅樹根分散於 (-2..2, 64, 0)，向上長出懸空紅樹主幹 (0, 66..74, 0)
        Set<GridPos> roots = new HashSet<>();
        for (int x = -2; x <= 2; x++) {
            roots.add(new GridPos(x, 64, 0));
        }
        roots.add(new GridPos(-1, 65, 0));
        roots.add(new GridPos(0, 65, 0));
        roots.add(new GridPos(1, 65, 0));

        Set<GridPos> logs = new HashSet<>();
        for (int y = 66; y <= 74; y++) {
            logs.add(new GridPos(0, y, 0));
        }
        Set<GridPos> leaves = Set.of(new GridPos(0, 75, 0));

        // 從邊緣一根紅樹根 (-2, 64, 0) 開始掃描
        ForestryTreeFeller.CollectedMangrove res = ForestryTreeFeller.collectMangroveTree(
                new GridPos(-2, 64, 0),
                61, 104,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_MANGROVE_ROOTS_PER_FELL,
                (x, y, z) -> logs.contains(new GridPos(x, y, z)),
                (x, y, z) -> roots.contains(new GridPos(x, y, z)),
                (x, y, z) -> leaves.contains(new GridPos(x, y, z))
        );

        assertTrue(res.foundLeaves());
        assertEquals(logs, res.logs(), "必須透過紅樹根系向上完整收割懸空紅樹主幹");
        assertEquals(roots, res.roots(), "必須完整收割所有連通地上紅樹根");

        // 5 個紅樹根落地點，應精準選出主幹投影正下方中心 (0, 64, 0) 單一補種位置
        GridPos replant = ForestryTreeFeller.pickMangroveReplantSpot(
                res.logs(),
                java.util.List.of(
                        new GridPos(-2, 64, 0),
                        new GridPos(-1, 64, 0),
                        new GridPos(0, 64, 0),
                        new GridPos(1, 64, 0),
                        new GridPos(2, 64, 0)
                )
        );
        assertEquals(new GridPos(0, 64, 0), replant);
    }

    @Test
    void canopyBfsClearsWideLeavesAndOrphansWhileProtectingNeighborTreeAndReportingOuterFrontier() {
        Set<GridPos> felledLogs = Set.of(new GridPos(0, 70, 0));
        Set<GridPos> unfelledNeighborLog = Set.of(new GridPos(-4, 70, 0));
        Set<GridPos> allLogs = new HashSet<>(felledLogs);
        allLogs.addAll(unfelledNeighborLog);

        // 向 +X 延伸 8 格的寬樹冠（測試突破舊版 ±3 限制並正確回傳第 8 格外圍殘葉給 FastLeafDecay）
        Set<GridPos> allLeaves = new HashSet<>();
        for (int x = 1; x <= 8; x++) {
            allLeaves.add(new GridPos(x, 70, 0));
        }
        // 向下垂掛至 dy=-3（舊版 dy>=-1 會漏掉）
        allLeaves.add(new GridPos(1, 69, 0));
        allLeaves.add(new GridPos(1, 68, 0));
        allLeaves.add(new GridPos(1, 67, 0));
        // 向 -X 延伸至鄰樹活原木旁（-3,70,0 緊貼鄰樹活原木 -4,70,0 → 必須受保護並阻斷穿透）
        allLeaves.add(new GridPos(-1, 70, 0));
        allLeaves.add(new GridPos(-2, 70, 0));
        allLeaves.add(new GridPos(-3, 70, 0));

        ForestryTreeFeller.CollectedCanopy canopy = ForestryTreeFeller.collectCanopyLeaves(
                felledLogs,
                0, 255,
                ForestryTreeFeller.MAX_LEAF_BFS_DEPTH,
                ForestryTreeFeller.MAX_LEAVES_PER_FELL,
                (x, y, z) -> allLeaves.contains(new GridPos(x, y, z)),
                (x, y, z) -> allLeaves.contains(new GridPos(x, y, z)),
                (x, y, z) -> allLeaves.contains(new GridPos(x, y, z)),
                (x, y, z) -> ForestryTreeFeller.hasAdjacentUnfelledLog(
                        x, y, z, felledLogs, (lx, ly, lz) -> allLogs.contains(new GridPos(lx, ly, lz))
                )
        );

        // 距離 1..7 皆清乾淨，含向下 dy=-3
        for (int x = 1; x <= 7; x++) {
            assertTrue(canopy.leaves().contains(new GridPos(x, 70, 0)), "BFS 必須能清到距離 " + x + " 的樹葉");
        }
        assertTrue(canopy.leaves().contains(new GridPos(1, 67, 0)), "必須能清到向下垂掛超過 dy=-1 的樹葉");
        // 第 8 格超出深度 7，應進入外圍剩餘自然葉清單交由 FastLeafDecay 收尾
        assertFalse(canopy.leaves().contains(new GridPos(8, 70, 0)));
        assertTrue(canopy.outerRemainingNaturalLeaves().contains(new GridPos(8, 70, 0)));
        // 緊貼鄰樹活原木的葉片必須保留
        assertFalse(canopy.leaves().contains(new GridPos(-3, 70, 0)));
    }

    @Test
    void isolatedFloatingLogClusterRejectsBuildingContactAndAcceptsPureCanopyFloaters() {
        Set<GridPos> floatingBranch = Set.of(new GridPos(5, 78, 5), new GridPos(6, 78, 5));
        Set<GridPos> canopyEnv = new HashSet<>();
        for (int x = 4; x <= 7; x++) {
            for (int y = 77; y <= 79; y++) {
                for (int z = 4; z <= 6; z++) {
                    GridPos p = new GridPos(x, y, z);
                    if (!floatingBranch.contains(p)) {
                        canopyEnv.add(p); // 全為空氣／自然樹葉／藤蔓
                    }
                }
            }
        }

        // 純淨樹冠環境中的浮空殘木 → 應放行清理
        Set<GridPos> ok = ForestryTreeFeller.collectIsolatedFloatingLogCluster(
                new GridPos(5, 78, 5),
                0, 255,
                ForestryTreeFeller.MAX_FLOATING_CLUSTER_LOGS,
                (x, y, z) -> floatingBranch.contains(new GridPos(x, y, z)),
                (x, y, z) -> false,
                (x, y, z) -> canopyEnv.contains(new GridPos(x, y, z))
        );
        assertEquals(floatingBranch, ok);

        // 只要任一鄰格是建築方塊（不在純淨樹冠白名單中）→ 必須整組放棄清理！
        canopyEnv.remove(new GridPos(7, 78, 5));
        Set<GridPos> rejected = ForestryTreeFeller.collectIsolatedFloatingLogCluster(
                new GridPos(5, 78, 5),
                0, 255,
                ForestryTreeFeller.MAX_FLOATING_CLUSTER_LOGS,
                (x, y, z) -> floatingBranch.contains(new GridPos(x, y, z)),
                (x, y, z) -> false,
                (x, y, z) -> canopyEnv.contains(new GridPos(x, y, z))
        );
        assertNull(rejected, "接觸建築方塊／蜂窩／機器之原木絕不可被空閒清理誤拆");
    }

    @Test
    void agroDisplayFacingQuaternionCompensatesFixedTransform180Flip() {
        // 模型正面位於 south (+Z)；FIXED 渲染前先施加 R_y(180°) → 變成 (0, 0, -1)，再套用 left_rotation
        for (org.bukkit.block.BlockFace face : new org.bukkit.block.BlockFace[]{
                org.bukkit.block.BlockFace.NORTH,
                org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST,
                org.bukkit.block.BlockFace.WEST
        }) {
            org.joml.Vector3f v = new org.joml.Vector3f(0f, 0f, -1f);
            AgroMachineDisplayManager.facingYawQuaternion(face).transform(v);
            assertEquals(face.getModX(), Math.round(v.x), "朝向 " + face + " 的 X 分量應對齊玩家方向");
            assertEquals(face.getModZ(), Math.round(v.z), "朝向 " + face + " 的 Z 分量應對齊玩家方向");
        }
    }
}
