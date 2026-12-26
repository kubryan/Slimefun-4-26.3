package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.kinetic.KineticModels.BlockedPos;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticFacing;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.multiblock.BlockMatcher;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 風力風車與水力水車 3×3×3 精巧工業多方塊結構定義、即時機座驗證與環境（通暢度／水流／落差）掃描器。
 * <p>
 * <ul>
 *     <li>3×3×3 機座設計極度親民，可直接嵌入玩家自建的歐式風車塔頂、現代風機塔柱或河岸磨坊機房。</li>
 *     <li>自動產出 {@link MultiblockStructure}，無縫接軌 {@code /ponder} 3D 逐格教學與診斷扳手。</li>
 * </ul>
 */
public final class KineticStructure {

    private static final int MAX_BLOCKED_SAMPLES = 24;

    private KineticStructure() {
    }

    public record EnvironmentScan(
            double clearanceRatio,
            double waterWeightedCount,
            boolean hasWaterfall,
            List<BlockedPos> blockedSamples
    ) {
    }

    /**
     * 建構 3×3×3 {@link MultiblockStructure}（供 Slimefun 指南逐層圖、診斷扳手與 Ponder 3D 教學）。
     */
    public static MultiblockStructure buildMultiblockStructure(KineticGeneratorType type) {
        if (type == KineticGeneratorType.WATERWHEEL) {
            BlockMatcher stoneBrick = BlockMatcher.material(Material.STONE_BRICKS, "石磚");
            BlockMatcher copper = buildCopperMatcher();
            BlockMatcher log = buildWoodBeamMatcher();
            BlockMatcher iron = BlockMatcher.material(Material.IRON_BLOCK, "鐵塊");
            BlockMatcher core = BlockMatcher.slimefun(
                    KineticModels.WATERWHEEL_CORE_ID,
                    "水力發電機核心",
                    KineticGeneratorType.WATERWHEEL.coreMaterial()
            );

            return MultiblockStructure.builder()
                    // Y-1 河岸石基
                    .layer(
                            "SLS",
                            "LIL",
                            "SLS"
                    )
                    // Y+0 水輪傳動核心層（正前方留空伸出橫軸）
                    .layer(
                            "SCS".replace("SCS", "S_S"),
                            "KCK",
                            "SBS".replace("SBS", "SSS")
                    )
                    // Y+1 軸承頂樑
                    .layer(
                            "_L_",
                            "LIL",
                            "_L_"
                    )
                    .key('S', stoneBrick)
                    .key('L', log)
                    .key('I', iron)
                    .key('K', copper)
                    .key('C', core)
                    .trigger('C')
                    .build();
        }

        // 風力風車 3×3×3 工業軸承機座
        BlockMatcher deepslate = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚");
        BlockMatcher copper = buildCopperMatcher();
        BlockMatcher iron = BlockMatcher.material(Material.IRON_BLOCK, "鐵塊");
        BlockMatcher core = BlockMatcher.slimefun(
                KineticModels.WINDMILL_CORE_ID,
                "風力發電機核心",
                KineticGeneratorType.WINDMILL.coreMaterial()
        );

        return MultiblockStructure.builder()
                // Y-1 重型塔頂基座
                .layer(
                        "DKD",
                        "KIK",
                        "DKD"
                )
                // Y+0 傳動核心層（正前方留空伸出風車主軸）
                .layer(
                        "D_D",
                        "KCK",
                        "DDD"
                )
                // Y+1 避雷頂蓋層
                .layer(
                        "_K_",
                        "KIK",
                        "_K_"
                )
                .key('D', deepslate)
                .key('K', copper)
                .key('I', iron)
                .key('C', core)
                .trigger('C')
                .build();
    }

    /**
     * 即時驗證世界中的 3×3×3 機座結構完整性（支援 4 個水平朝向，建築黨友善：銅塊不限氧化或打蠟狀態）。
     *
     * @return {@code null} 表示結構完整；否則回傳第一處缺失提示。
     */
    public static @Nullable String validateLiveRig(Block coreBlock, KineticGeneratorType type, KineticFacing facing) {
        if (coreBlock == null) {
            return "核心方塊不存在";
        }
        World w = coreBlock.getWorld();
        int cx = coreBlock.getX();
        int cy = coreBlock.getY();
        int cz = coreBlock.getZ();

        int fx = facing.dx();
        int fz = facing.dz();
        int rx = facing.rightX();
        int rz = facing.rightZ();

        if (type == KineticGeneratorType.WINDMILL) {
            // Y-1：四角深板岩磚、四邊銅塊、中央鐵塊
            if (w.getBlockAt(cx, cy - 1, cz).getType() != Material.IRON_BLOCK) {
                return "底部中央（Y-1）缺少鐵塊";
            }
            for (int a : new int[]{-1, 1}) {
                for (int b : new int[]{-1, 1}) {
                    if (w.getBlockAt(cx + a, cy - 1, cz + b).getType() != Material.DEEPSLATE_BRICKS) {
                        return "底層四角（Y-1）需擺放深板岩磚";
                    }
                }
            }
            for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (!isAnyCopperBlock(w.getBlockAt(cx + off[0], cy - 1, cz + off[1]).getType())) {
                    return "底層四邊（Y-1）需擺放銅塊（任意打蠟／氧化皆可）";
                }
            }
            // Y+0：左右銅塊、後方三格深板岩磚、前角兩格深板岩磚、正前方留空出軸
            if (!isAnyCopperBlock(w.getBlockAt(cx + rx, cy, cz + rz).getType())
                    || !isAnyCopperBlock(w.getBlockAt(cx - rx, cy, cz - rz).getType())) {
                return "中層左右兩側（Y+0）缺少銅塊軸承";
            }
            for (int side : new int[]{-1, 0, 1}) {
                if (w.getBlockAt(cx - fx + rx * side, cy, cz - fz + rz * side).getType() != Material.DEEPSLATE_BRICKS) {
                    return "中層後方 3 格（Y+0）缺少深板岩磚機殼";
                }
            }
            if (w.getBlockAt(cx + fx + rx, cy, cz + fz + rz).getType() != Material.DEEPSLATE_BRICKS
                    || w.getBlockAt(cx + fx - rx, cy, cz + fz - rz).getType() != Material.DEEPSLATE_BRICKS) {
                return "中層前側左右兩角（Y+0）缺少深板岩磚";
            }
            if (w.getBlockAt(cx + fx, cy, cz + fz).getType().isSolid()) {
                return "核心正前方 1 格需留空以伸出風車主軸";
            }
            // Y+1：中央鐵塊＋四邊銅塊
            if (w.getBlockAt(cx, cy + 1, cz).getType() != Material.IRON_BLOCK) {
                return "頂層中央（Y+1）缺少鐵塊";
            }
            for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (!isAnyCopperBlock(w.getBlockAt(cx + off[0], cy + 1, cz + off[1]).getType())) {
                    return "頂層四邊（Y+1）缺少銅塊";
                }
            }
            return null;
        }

        // WATERWHEEL 3×3×3 河岸機座驗證
        if (w.getBlockAt(cx, cy - 1, cz).getType() != Material.IRON_BLOCK) {
            return "底部中央（Y-1）缺少鐵塊";
        }
        for (int a : new int[]{-1, 1}) {
            for (int b : new int[]{-1, 1}) {
                if (w.getBlockAt(cx + a, cy - 1, cz + b).getType() != Material.STONE_BRICKS) {
                    return "底層四角（Y-1）需擺放石磚";
                }
            }
        }
        for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            if (!isWoodBeamBlock(w.getBlockAt(cx + off[0], cy - 1, cz + off[1]).getType())) {
                return "底層四邊（Y-1）需擺放原木（任意木種原木／去皮原木皆可）";
            }
        }
        if (!isAnyCopperBlock(w.getBlockAt(cx + rx, cy, cz + rz).getType())
                || !isAnyCopperBlock(w.getBlockAt(cx - rx, cy, cz - rz).getType())) {
            return "中層左右兩側（Y+0）缺少銅塊軸承";
        }
        for (int side : new int[]{-1, 0, 1}) {
            if (w.getBlockAt(cx - fx + rx * side, cy, cz - fz + rz * side).getType() != Material.STONE_BRICKS) {
                return "中層後方 3 格（Y+0）缺少石磚機殼";
            }
        }
        if (w.getBlockAt(cx + fx + rx, cy, cz + fz + rz).getType() != Material.STONE_BRICKS
                || w.getBlockAt(cx + fx - rx, cy, cz + fz - rz).getType() != Material.STONE_BRICKS) {
            return "中層前側左右兩角（Y+0）缺少石磚";
        }
        if (w.getBlockAt(cx + fx, cy, cz + fz).getType().isSolid()) {
            return "核心正前方 1 格需留空以伸出水車橫軸";
        }
        if (w.getBlockAt(cx, cy + 1, cz).getType() != Material.IRON_BLOCK) {
            return "頂層中央（Y+1）缺少鐵塊";
        }
        for (int[] off : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            if (!isWoodBeamBlock(w.getBlockAt(cx + off[0], cy + 1, cz + off[1]).getType())) {
                return "頂層四邊（Y+1）缺少原木頂樑";
            }
        }
        return null;
    }

    /**
     * 掃描葉片／水車輪所在旋轉圓盤的空間通暢度，以及水車的水流接觸格數與瀑布落差。
     */
    public static EnvironmentScan scanEnvironment(World world, KineticGeneratorRecord rec) {
        if (world == null || rec.rotorCount() <= 0) {
            return new EnvironmentScan(1.0, 0.0, false, List.of());
        }
        KineticFacing f = rec.facing();
        double radius = KineticPowerMath.computeWheelRadius(rec.type(), rec.rotorCount());
        int radCeil = (int) Math.ceil(radius);

        // 輪盤中心座標（機座正前方 2 格處之方塊平面）
        int planeX = rec.x() + f.dx() * 2;
        int planeY = rec.y();
        int planeZ = rec.z() + f.dz() * 2;
        int rx = f.rightX();
        int rz = f.rightZ();

        int totalSamples = 0;
        int clearSamples = 0;
        double waterWeighted = 0.0;
        boolean hasWaterfall = false;
        List<BlockedPos> blocked = new ArrayList<>();

        double radSq = (radius + 0.35) * (radius + 0.35);
        for (int du = -radCeil; du <= radCeil; du++) {
            for (int dy = -radCeil; dy <= radCeil; dy++) {
                double distSq = (double) du * du + (double) dy * dy;
                if (distSq > radSq || distSq < 0.75) {
                    continue;
                }
                int bx = planeX + rx * du;
                int by = planeY + dy;
                int bz = planeZ + rz * du;
                if (by < world.getMinHeight() || by >= world.getMaxHeight()) {
                    continue;
                }
                if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                    continue;
                }

                Block b = world.getBlockAt(bx, by, bz);
                Material mat = b.getType();
                totalSamples++;

                if (rec.type() == KineticGeneratorType.WATERWHEEL) {
                    double waterWeight = readWaterWeight(b);
                    if (waterWeight > 0.0) {
                        clearSamples++;
                        // 接觸水車下半部或外緣的水方塊皆計入驅動力
                        if (dy <= 1 || Math.abs(du) >= Math.max(1, radCeil - 2)) {
                            waterWeighted += waterWeight;
                        }
                        // 上半部或側上緣有流動下落水柱即視為瀑布落差加成
                        if (dy >= 1 && waterWeight >= 1.5) {
                            hasWaterfall = true;
                        }
                        continue;
                    }
                    if (!mat.isSolid() || isPassableWaterPlant(mat)) {
                        clearSamples++;
                    } else if (blocked.size() < MAX_BLOCKED_SAMPLES) {
                        blocked.add(new BlockedPos(bx, by, bz));
                    }
                } else {
                    if (!mat.isSolid()) {
                        clearSamples++;
                    } else if (blocked.size() < MAX_BLOCKED_SAMPLES) {
                        blocked.add(new BlockedPos(bx, by, bz));
                    }
                }
            }
        }

        double clearance = (totalSamples <= 0) ? 1.0 : ((double) clearSamples / totalSamples);
        return new EnvironmentScan(clearance, waterWeighted, hasWaterfall, blocked);
    }

    private static double readWaterWeight(Block block) {
        Material mat = block.getType();
        if (mat == Material.WATER) {
            BlockData data = block.getBlockData();
            if (data instanceof Levelled lvl && lvl.getLevel() > 0) {
                return 1.5; // 流動水／瀑布水權重 1.5×
            }
            return 1.0; // 靜止水源 1.0×
        }
        if (mat == Material.BUBBLE_COLUMN) {
            return 1.5;
        }
        if (block.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged()) {
            return 0.75;
        }
        return 0.0;
    }

    private static boolean isPassableWaterPlant(Material mat) {
        return mat == Material.SEAGRASS
                || mat == Material.TALL_SEAGRASS
                || mat == Material.KELP
                || mat == Material.KELP_PLANT;
    }

    public static boolean isAnyCopperBlock(Material mat) {
        if (mat == null) return false;
        String name = mat.name();
        return name.equals("COPPER_BLOCK")
                || name.equals("EXPOSED_COPPER")
                || name.equals("WEATHERED_COPPER")
                || name.equals("OXIDIZED_COPPER")
                || name.equals("WAXED_COPPER_BLOCK")
                || name.equals("WAXED_EXPOSED_COPPER")
                || name.equals("WAXED_WEATHERED_COPPER")
                || name.equals("WAXED_OXIDIZED_COPPER")
                || name.endsWith("_CUT_COPPER")
                || name.equals("CUT_COPPER");
    }

    public static boolean isWoodBeamBlock(Material mat) {
        if (mat == null) return false;
        String name = mat.name();
        return name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.equals("BAMBOO_BLOCK");
    }

    private static BlockMatcher buildCopperMatcher() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || !isAnyCopperBlock(block.getType())) {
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
                return "銅塊（任意氧化／打蠟）";
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(Material.WAXED_COPPER_BLOCK);
            }

            @Override
            public Material previewBlockMaterial() {
                return Material.WAXED_COPPER_BLOCK;
            }

            @Override
            public String summaryKey() {
                return "sfu:any_copper_block";
            }
        };
    }

    private static BlockMatcher buildWoodBeamMatcher() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || !isWoodBeamBlock(block.getType())) {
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
                return "原木（任意木種）";
            }

            @Override
            public ItemStack representativeItem() {
                return new ItemStack(Material.OAK_LOG);
            }

            @Override
            public Material previewBlockMaterial() {
                return Material.OAK_LOG;
            }

            @Override
            public String summaryKey() {
                return "sfu:any_wood_beam";
            }
        };
    }
}
