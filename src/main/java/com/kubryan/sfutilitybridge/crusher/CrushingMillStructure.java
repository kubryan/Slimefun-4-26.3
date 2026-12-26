package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.BlockedPos;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillFacing;
import com.kubryan.sfutilitybridge.kinetic.KineticStructure;
import com.kubryan.sfutilitybridge.modular.ModularModels;
import com.kubryan.sfutilitybridge.modular.ModularStructureScanner;
import com.kubryan.sfutilitybridge.multiblock.BlockMatcher;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 巨型雙齒輪粉碎磨坊 5×5×4 多方塊結構定義（自動接軌 {@code /ponder} 3D 逐格教學）與即時機座驗證器。
 * <ul>
 *     <li>以中央驅動核心 {@code SFU_CRUSHING_MILL_CORE}（{@code WAXED_CHISELED_COPPER}）為原點 {@code (0, 0, 0)}。</li>
 *     <li>Y-1：5×5 重型底盤（四角與外框深板岩磚、四邊中點銅塊、中央十字鐵塊）。</li>
 *     <li>Y+0：中央核心＋左右兩端（依朝向 N/S 或 E/W）深板岩磚與鐵塊軸承柱。</li>
 *     <li>Y+1：左右兩端鐵塊＋鐵柵欄支架，中央 3×3 完全淨空容納兩顆 3.5m 巨齒輪。</li>
 *     <li>Y+2：四角銅塊護角，中央正上方開放作為實景投料口（上方放箱子／漏斗可自動吸料）。</li>
 * </ul>
 */
public final class CrushingMillStructure {

    private CrushingMillStructure() {
    }

    public record RigValidationResult(
            boolean valid,
            @Nullable String errorMessage,
            @Nullable BlockedPos errorPos
    ) {
        public static RigValidationResult ok() {
            return new RigValidationResult(true, null, null);
        }
    }

    public static MultiblockStructure buildMultiblockStructure() {
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚");
        BlockMatcher iron = BlockMatcher.material(Material.IRON_BLOCK, "鐵塊");
        BlockMatcher copper = buildAnyCopperMatcher();
        BlockMatcher bars = BlockMatcher.material(Material.IRON_BARS, "鐵柵欄");
        BlockMatcher core = BlockMatcher.slimefun(
                CrushingMillModels.CORE_ID,
                "巨型雙齒輪粉碎磨坊核心",
                Material.WAXED_CHISELED_COPPER
        );

        return MultiblockStructure.builder()
                // Y-1：5×5 重型承重底盤
                .layer(
                        "DDKDD",
                        "D_I_D",
                        "KIIIK",
                        "D_I_D",
                        "DDKDD"
                )
                // Y+0：中央核心＋左右軸承座
                .layer(
                        "_____",
                        "D___D",
                        "I_C_I",
                        "D___D",
                        "_____"
                )
                // Y+1：左右鋼構懸臂支架（中央 3×3 淨空給雙巨齒輪）
                .layer(
                        "_____",
                        "B___B",
                        "I___I",
                        "B___B",
                        "_____"
                )
                // Y+2：四角護柱＋頂端雙側銅軸帽
                .layer(
                        "D___D",
                        "_____",
                        "K___K",
                        "_____",
                        "D___D"
                )
                .key('D', deepBrick)
                .key('I', iron)
                .key('K', copper)
                .key('B', bars)
                .key('C', core)
                .trigger('C')
                .build();
    }

    /**
     * 即時驗證 5×5×4 機座完整性與中央 3×3 巨輪旋轉區無障礙物。
     */
    public static RigValidationResult validateLiveRig(Block core, MillFacing facing) {
        if (core == null) {
            return new RigValidationResult(false, "找不到核心方塊", null);
        }
        // 1. Y-1 底盤檢查
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                boolean isCenterCross = (dx == 0 && Math.abs(dz) <= 1) || (dz == 0 && Math.abs(dx) <= 1);
                boolean isMidEdge = (Math.abs(dx) == 2 && dz == 0) || (Math.abs(dz) == 2 && dx == 0);
                Block b = core.getRelative(dx, -1, dz);
                if (isCenterCross) {
                    if (b.getType() != Material.IRON_BLOCK) {
                        return fail(b, "Y-1 中央十字底座缺少鐵塊");
                    }
                } else if (isMidEdge) {
                    if (!KineticStructure.isAnyCopperBlock(b.getType())) {
                        return fail(b, "Y-1 四邊中點缺少銅塊");
                    }
                } else if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
                    String sfId = ModularStructureScanner.getSlimefunBlockId(b);
                    boolean isModularShellOrHatch = ModularModels.CASING_ID.equalsIgnoreCase(sfId)
                            || ModularModels.resolveHatchSpec(sfId) != null;
                    if (b.getType() != Material.DEEPSLATE_BRICKS && !isModularShellOrHatch) {
                        return fail(b, "Y-1 外框缺少深板岩磚、工業機械外殼或模塊化倉室");
                    }
                }
            }
        }

        boolean alongX = facing == null || facing.wheelsAlongX();

        // 2. Y+0 / Y+1 / Y+2 左右兩側軸承支架（依朝向旋轉）
        for (int side : new int[]{-2, 2}) {
            Block y0Center = relOriented(core, alongX, side, 0, 0);
            if (y0Center.getType() != Material.IRON_BLOCK) return fail(y0Center, "Y+0 兩側軸承中心缺少鐵塊");

            Block y0A = relOriented(core, alongX, side, 0, -1);
            if (y0A.getType() != Material.DEEPSLATE_BRICKS) return fail(y0A, "Y+0 兩側支座缺少深板岩磚");

            Block y0B = relOriented(core, alongX, side, 0, 1);
            if (y0B.getType() != Material.DEEPSLATE_BRICKS) return fail(y0B, "Y+0 兩側支座缺少深板岩磚");

            Block y1Center = relOriented(core, alongX, side, 1, 0);
            if (y1Center.getType() != Material.IRON_BLOCK) return fail(y1Center, "Y+1 兩側懸臂中心缺少鐵塊");

            Block y1A = relOriented(core, alongX, side, 1, -1);
            if (y1A.getType() != Material.IRON_BARS) return fail(y1A, "Y+1 兩側護欄缺少鐵柵欄");

            Block y1B = relOriented(core, alongX, side, 1, 1);
            if (y1B.getType() != Material.IRON_BARS) return fail(y1B, "Y+1 兩側護欄缺少鐵柵欄");

            Block y2Cap = relOriented(core, alongX, side, 2, 0);
            if (!KineticStructure.isAnyCopperBlock(y2Cap.getType())) return fail(y2Cap, "Y+2 兩側軸帽缺少銅塊");

            Block y2C1 = relOriented(core, alongX, side, 2, -2);
            if (y2C1.getType() != Material.DEEPSLATE_BRICKS) return fail(y2C1, "Y+2 四角護柱缺少深板岩磚");

            Block y2C2 = relOriented(core, alongX, side, 2, 2);
            if (y2C2.getType() != Material.DEEPSLATE_BRICKS) return fail(y2C2, "Y+2 四角護柱缺少深板岩磚");
        }

        // 3. Y+1 中央 3×3 巨齒輪咬合空間必須保持淨空（不可被實心方塊卡死齒輪）
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block bay = core.getRelative(dx, 1, dz);
                if (!bay.getType().isAir() && bay.getType().isSolid()) {
                    return fail(bay, "Y+1 中央 3×3 齒輪空間被實心方塊擋住");
                }
            }
        }

        return RigValidationResult.ok();
    }

    private static Block relOriented(Block core, boolean alongX, int side, int dy, int depth) {
        return alongX
                ? core.getRelative(side, dy, depth)
                : core.getRelative(depth, dy, side);
    }

    private static RigValidationResult fail(Block b, String msg) {
        return new RigValidationResult(false, msg, new BlockedPos(b.getX(), b.getY(), b.getZ(), msg));
    }

    private static BlockMatcher buildAnyCopperMatcher() {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                if (block == null || !KineticStructure.isAnyCopperBlock(block.getType())) {
                    return false;
                }
                try {
                    return BlockStorage.check(block) == null;
                } catch (Throwable ignored) {
                    return true;
                }
            }

            @Override
            public String displayName() { return "銅塊（任意氧化／打蠟）"; }

            @Override
            public ItemStack representativeItem() { return new ItemStack(Material.WAXED_COPPER_BLOCK); }

            @Override
            public Material previewBlockMaterial() { return Material.WAXED_COPPER_BLOCK; }

            @Override
            public String summaryKey() { return "sfu:any_copper_block"; }
        };
    }
}
