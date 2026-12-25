package com.kubryan.sfutilitybridge.chunkdestroyer;

import com.kubryan.sfutilitybridge.multiblock.BlockMatcher;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Piston;
import org.bukkit.block.data.type.PistonHead;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 區塊破壞器 5×5×4 重型龍門鑽井架結構定義、驗證與 4 顆朝上活塞安全律動控制器。
 * <p>
 * 結構尺寸：5×5×4（實心方塊 47 格；4 顆活塞正上方 Y+1 保留為行程空間）：
 * <ul>
 *     <li>Y+0（重型底座）：四角階級主材、外邊/內角工業鋼架、內邊 4 顆朝上活塞、中央供電核心。</li>
 *     <li>Y+1（活塞行程窗）：四角階級主材、外邊透視桁架、中央玻璃導管、活塞正上方 4 格留空。</li>
 *     <li>Y+2（上段龍門柱）：四角工業鋼架、外邊透視桁架、中央玻璃導管。</li>
 *     <li>Y+3（十字龍門頂樑）：四角階級主材、十字工業鋼架頂樑、中央聚焦頂冠。</li>
 * </ul>
 */
public final class ChunkDestroyerStructure {

    /** 4 顆朝上律動活塞相對於核心 (0, 0, 0) 的座標偏移（北、南、西、東） */
    public static final int[][] PISTON_OFFSETS = {
            {0, 0, -1}, // 北（組 A）
            {0, 0, 1},  // 南（組 A）
            {-1, 0, 0}, // 西（組 B）
            {1, 0, 0}   // 東（組 B）
    };

    /** Y+0 底座外圍緊鄰的 16 格搜尋偏移（供 T3+ 自動推送相鄰箱子或簡易儲物網路節點） */
    public static final int[][] EXTERNAL_STORAGE_OFFSETS = {
            {0, -1, 0}, {0, 0, -3}, {0, 0, 3}, {-3, 0, 0}, {3, 0, 0},
            {-2, 0, -3}, {2, 0, -3}, {-2, 0, 3}, {2, 0, 3},
            {-3, 0, -2}, {-3, 0, 2}, {3, 0, -2}, {3, 0, 2}
    };

    private ChunkDestroyerStructure() {
    }

    /**
     * 建構指定階級的 5×5×4 {@link MultiblockStructure}（供 Slimefun 指南逐層圖、板手診斷與 Ponder 3D 動畫自動使用）。
     */
    public static MultiblockStructure buildMultiblockStructure(ChunkDestroyerTier tier) {
        BlockMatcher glassConduit = buildGlassConduitMatcher();
        BlockMatcher upwardPiston = buildUpwardPistonMatcher();

        return MultiblockStructure.builder()
                // Y+0 重型底座（17 格）
                .layer(
                        "T_F_T",
                        "_FPF_",
                        "FPCPF",
                        "_FPF_",
                        "T_F_T"
                )
                // Y+1 活塞行程與透視窗（9 格；活塞正上方 4 格以 _ 允許空氣或伸出的活塞頭）
                .layer(
                        "T_R_T",
                        "_____",
                        "R_G_R",
                        "_____",
                        "T_R_T"
                )
                // Y+2 上段龍門支架（9 格）
                .layer(
                        "F_R_F",
                        "_____",
                        "R_G_R",
                        "_____",
                        "F_R_F"
                )
                // Y+3 十字龍門頂樑與聚焦頂冠（13 格）
                .layer(
                        "T_F_T",
                        "__F__",
                        "FFA_F".replace("A_F", "FAF"),
                        "__F__",
                        "T_F_T"
                )
                .key('T', BlockMatcher.material(tier.pillarMaterial(), tier.pillarLabel()))
                .key('F', BlockMatcher.material(tier.frameMaterial(), tier.frameLabel()))
                .key('P', upwardPiston)
                .key('R', BlockMatcher.material(tier.trussMaterial(), tier.trussLabel()))
                .key('G', glassConduit)
                .key('A', BlockMatcher.material(tier.capMaterial(), tier.capLabel()))
                .key('C', BlockMatcher.slimefun(
                        tier.coreItemId(),
                        stripColor(tier.coreDisplayName()),
                        tier.coreBlockMaterial()
                ))
                .trigger('C')
                .build();
    }

    /**
     * 離線測試輔助：計算單座 5×5×4 結構應包含的實體方塊總數（應為 48？註：17+9+9+13 = 48 含核心；不含核心為 47）。
     */
    public static int expectedTotalBlockCount() {
        return 48; // 17 (Y0) + 9 (Y1) + 9 (Y2) + 13 (Y3)
    }

    /**
     * 即時驗證世界中的 5×5×4 多方塊結構完整性；回傳 null 表示完整，否則回傳第一處缺失提示。
     */
    public static @Nullable String validateLiveRig(Block coreBlock, ChunkDestroyerTier tier) {
        if (coreBlock == null) {
            return "核心方塊不存在";
        }
        World w = coreBlock.getWorld();
        int cx = coreBlock.getX();
        int cy = coreBlock.getY();
        int cz = coreBlock.getZ();

        // 檢查 4 顆朝上活塞 + 上方行程空間（僅允許空氣或本機伸出中的活塞頭）
        for (int[] off : PISTON_OFFSETS) {
            Block pb = w.getBlockAt(cx + off[0], cy + off[1], cz + off[2]);
            if (pb.getType() != Material.PISTON
                    || !(pb.getBlockData() instanceof Piston pistonData)
                    || pistonData.getFacing() != BlockFace.UP) {
                return "底座內圈缺少朝上普通活塞 (" + pb.getX() + "," + pb.getY() + "," + pb.getZ() + ")";
            }
            Block above = w.getBlockAt(cx + off[0], cy + 1, cz + off[2]);
            Material aboveType = above.getType();
            if (!aboveType.isAir() && aboveType != Material.PISTON_HEAD) {
                return "活塞上方行程空間被方塊阻擋 (" + above.getX() + "," + above.getY() + "," + above.getZ() + ")";
            }
        }

        // Y+0 外角 4 格階級主材
        int[][] corners = {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}};
        for (int[] c : corners) {
            if (!isPlainMaterial(w.getBlockAt(cx + c[0], cy, cz + c[1]), tier.pillarMaterial())) {
                return "第 1 層四角缺少「" + tier.pillarLabel() + "」";
            }
            if (!isPlainMaterial(w.getBlockAt(cx + c[0], cy + 1, cz + c[1]), tier.pillarMaterial())) {
                return "第 2 層四角缺少「" + tier.pillarLabel() + "」";
            }
            if (!isPlainMaterial(w.getBlockAt(cx + c[0], cy + 2, cz + c[1]), tier.frameMaterial())) {
                return "第 3 層四角缺少「" + tier.frameLabel() + "」";
            }
            if (!isPlainMaterial(w.getBlockAt(cx + c[0], cy + 3, cz + c[1]), tier.pillarMaterial())) {
                return "第 4 層四角缺少「" + tier.pillarLabel() + "」";
            }
        }

        // Y+0 外邊中點 + 內角（共 8 格鋼架）
        int[][] y0Frames = {
                {0, -2}, {0, 2}, {-2, 0}, {2, 0},
                {-1, -1}, {1, -1}, {-1, 1}, {1, 1}
        };
        for (int[] f : y0Frames) {
            if (!isPlainMaterial(w.getBlockAt(cx + f[0], cy, cz + f[1]), tier.frameMaterial())) {
                return "第 1 層底座缺少「" + tier.frameLabel() + "」";
            }
        }

        // Y+1 & Y+2 四邊透視桁架（共 8 格）
        int[][] midEdges = {{0, -2}, {0, 2}, {-2, 0}, {2, 0}};
        for (int[] e : midEdges) {
            if (!isPlainMaterial(w.getBlockAt(cx + e[0], cy + 1, cz + e[1]), tier.trussMaterial())) {
                return "第 2 層四邊缺少「" + tier.trussLabel() + "」";
            }
            if (!isPlainMaterial(w.getBlockAt(cx + e[0], cy + 2, cz + e[1]), tier.trussMaterial())) {
                return "第 3 層四邊缺少「" + tier.trussLabel() + "」";
            }
        }

        // Y+1 & Y+2 中央玻璃雷射導管
        if (!isGlassConduitMaterial(w.getBlockAt(cx, cy + 1, cz).getType())
                || !isGlassConduitMaterial(w.getBlockAt(cx, cy + 2, cz).getType())) {
            return "中央雷射導管（第 2～3 層正中）缺少玻璃方塊";
        }

        // Y+3 十字鋼架頂樑（8 格）+ 正中聚焦頂冠（1 格）
        int[][] topBeam = {{0, -2}, {0, -1}, {0, 1}, {0, 2}, {-2, 0}, {-1, 0}, {1, 0}, {2, 0}};
        for (int[] b : topBeam) {
            if (!isPlainMaterial(w.getBlockAt(cx + b[0], cy + 3, cz + b[1]), tier.frameMaterial())) {
                return "第 4 層十字龍門頂樑缺少「" + tier.frameLabel() + "」";
            }
        }
        if (!isPlainMaterial(w.getBlockAt(cx, cy + 3, cz), tier.capMaterial())) {
            return "第 4 層中央頂冠缺少「" + tier.capLabel() + "」";
        }

        return null;
    }

    /**
     * 切換 4 顆朝上活塞交替伸展狀態（偶數拍南北伸出、奇數拍東西伸出）。
     */
    public static void applyAlternatingPistonAnimation(Block coreBlock, boolean phaseAExtended) {
        if (coreBlock == null) {
            return;
        }
        World w = coreBlock.getWorld();
        int cx = coreBlock.getX();
        int cy = coreBlock.getY();
        int cz = coreBlock.getZ();

        for (int i = 0; i < PISTON_OFFSETS.length; i++) {
            boolean extend = (i < 2) ? phaseAExtended : !phaseAExtended;
            int[] off = PISTON_OFFSETS[i];
            Block pb = w.getBlockAt(cx + off[0], cy, cz + off[2]);
            Block headBlock = w.getBlockAt(cx + off[0], cy + 1, cz + off[2]);
            setSingleUpwardPiston(pb, headBlock, extend);
        }
    }

    /**
     * 安全收回全部 4 顆活塞（於停機、斷電、滿槽、玩家離遠、拆機與關服時呼叫）。
     */
    public static void retractAllPistons(Block coreBlock) {
        if (coreBlock == null) {
            return;
        }
        World w = coreBlock.getWorld();
        int cx = coreBlock.getX();
        int cy = coreBlock.getY();
        int cz = coreBlock.getZ();

        for (int[] off : PISTON_OFFSETS) {
            Block pb = w.getBlockAt(cx + off[0], cy, cz + off[2]);
            Block headBlock = w.getBlockAt(cx + off[0], cy + 1, cz + off[2]);
            setSingleUpwardPiston(pb, headBlock, false);
        }
    }

    private static void setSingleUpwardPiston(Block pistonBlock, Block headBlock, boolean extend) {
        if (pistonBlock.getType() != Material.PISTON) {
            if (headBlock.getType() == Material.PISTON_HEAD) {
                headBlock.setType(Material.AIR, false);
            }
            return;
        }
        BlockData data = pistonBlock.getBlockData();
        if (!(data instanceof Piston piston) || piston.getFacing() != BlockFace.UP) {
            return;
        }
        if (extend) {
            if (!headBlock.getType().isAir() && headBlock.getType() != Material.PISTON_HEAD) {
                return;
            }
            if (!piston.isExtended()) {
                piston.setExtended(true);
                pistonBlock.setBlockData(piston, false);
            }
            if (headBlock.getType() != Material.PISTON_HEAD) {
                PistonHead head = (PistonHead) Material.PISTON_HEAD.createBlockData();
                head.setFacing(BlockFace.UP);
                headBlock.setBlockData(head, false);
            }
        } else {
            if (headBlock.getType() == Material.PISTON_HEAD) {
                headBlock.setType(Material.AIR, false);
            }
            if (piston.isExtended()) {
                piston.setExtended(false);
                pistonBlock.setBlockData(piston, false);
            }
        }
    }

    public static boolean isGlassConduitMaterial(Material mat) {
        if (mat == null) {
            return false;
        }
        if (mat == Material.GLASS || mat == Material.TINTED_GLASS) {
            return true;
        }
        String name = mat.name();
        return name.endsWith("_STAINED_GLASS");
    }

    public static List<Block> getExternalNeighborBlocks(Block coreBlock) {
        List<Block> result = new ArrayList<>(EXTERNAL_STORAGE_OFFSETS.length);
        if (coreBlock == null) {
            return result;
        }
        World w = coreBlock.getWorld();
        int cx = coreBlock.getX();
        int cy = coreBlock.getY();
        int cz = coreBlock.getZ();
        for (int[] off : EXTERNAL_STORAGE_OFFSETS) {
            result.add(w.getBlockAt(cx + off[0], cy + off[1], cz + off[2]));
        }
        return result;
    }

    private static boolean isPlainMaterial(Block block, Material expected) {
        if (block == null || block.getType() != expected) {
            return false;
        }
        try {
            return BlockStorage.check(block) == null;
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static BlockMatcher buildGlassConduitMatcher() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || !isGlassConduitMaterial(block.getType())) {
                    return false;
                }
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() {
                return "玻璃方塊（含染色／遮光玻璃）";
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(Material.GLASS);
            }

            @Override
            public String summaryKey() {
                return "custom:glass_conduit";
            }
        };
    }

    private static BlockMatcher buildUpwardPistonMatcher() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || block.getType() != Material.PISTON) {
                    return false;
                }
                if (!(block.getBlockData() instanceof Piston p) || p.getFacing() != BlockFace.UP) {
                    return false;
                }
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() {
                return "普通活塞（朝上）";
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(Material.PISTON);
            }

            @Override
            public BlockFace previewBlockFacing() {
                return BlockFace.UP;
            }

            @Override
            public String summaryKey() {
                return "custom:piston_up";
            }
        };
    }

    private static String stripColor(String s) {
        return s == null ? "" : s.replaceAll("&[0-9a-fA-Fk-oK-OrR]", "");
    }
}
