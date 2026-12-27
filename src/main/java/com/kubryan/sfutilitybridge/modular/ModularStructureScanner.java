package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.kinetic.KineticStructure;
import com.kubryan.sfutilitybridge.modular.ModularModels.AssemblyCoreKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.BlockPos;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchSpec;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineFacing;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.multiblock.BlockMatcher;
import com.kubryan.sfutilitybridge.multiblock.MultiblockStructure;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * 模塊化工業機械 5×5×4 結構驗證與中央核心辨識引擎：
 * <ul>
 *     <li>統一以控制器方塊為局部原點 {@code (localRight=0, dy=0, localDepth=0)}，廠房向內延伸 {@code localDepth ∈ [0..4]}、寬度 {@code [-2..2]}、高度 {@code [-1..2]}。</li>
 *     <li>外殼非四角柱槽位皆允許玩家自由替換為通用倉室（輸入倉／輸出倉／能源倉／並行倉／流體觸媒倉），自動驗證單主獨占鎖與並行倉數量上限。</li>
 *     <li>自動組裝線嚴格掃描中央 3×3×2 無塵核心腔室（高壓艙頂排可嵌於 Y+2 內圈），辨識玩家真實蓋出的黏液多方塊核心。</li>
 * </ul>
 */
public final class ModularStructureScanner {

    private ModularStructureScanner() {
    }

    public record ScanResult(
            boolean valid,
            boolean hatchConflict,
            @Nullable String errorMessage,
            @Nullable BlockPos errorPos,
            AssemblyCoreKind detectedCoreKind,
            @Nullable String detectedAddonCoreId,
            @Nullable String detectedAddonCoreName,
            List<ModularHatchRecord> boundHatches,
            int inputBusCount,
            int outputBusCount,
            int energyHatchCount,
            int parallelHatchCount,
            int fluidHatchCount,
            int parallelMultiplier
    ) {
        public static ScanResult fail(String msg, @Nullable BlockPos pos, boolean conflict) {
            return new ScanResult(
                    false, conflict, msg, pos,
                    AssemblyCoreKind.NONE, null, null,
                    List.of(), 0, 0, 0, 0, 0, 1
            );
        }
    }

    public static Block relativeBlock(Block controller, MachineFacing facing, int localRight, int dy, int localDepth) {
        int ox = facing.worldOffsetX(localRight, localDepth);
        int oz = facing.worldOffsetZ(localRight, localDepth);
        return controller.getRelative(ox, dy, oz);
    }

    public static @Nullable String getSlimefunBlockId(@Nullable Block block) {
        if (block == null || block.getType().isAir()) return null;
        try {
            SlimefunItem sf = BlockStorage.check(block);
            return sf != null ? sf.getId() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isModularCasing(@Nullable Block block) {
        String id = getSlimefunBlockId(block);
        return ModularModels.CASING_ID.equalsIgnoreCase(id);
    }

    public static boolean isModularGlass(@Nullable Block block) {
        String id = getSlimefunBlockId(block);
        return ModularModels.GLASS_ID.equalsIgnoreCase(id);
    }

    /**
     * 掃描並驗證 5×5×4 模塊化機台結構與全部倉室。
     *
     * @param controllerBlock      控制器方塊
     * @param machineType          機台種類（組裝線／煉金發酵槽）
     * @param facing               控制器正面朝向
     * @param controllerKey        控制器唯一鍵（用於單主獨占綁定檢查）
     * @param hatchLookup          依 blockKey 查詢已註冊倉室紀錄
     * @param addonCoreRecognizer  擴充單方塊工作台核心辨識器（傳入 Slimefun ID 回傳顯示名稱，非工作台回傳 null）
     * @param allowVanillaTable    組裝線是否允許原版工作台核心
     * @param allowAddonSingleCore 組裝線是否允許擴充單方塊核心
     */
    public static ScanResult scan(
            Block controllerBlock,
            MachineType machineType,
            MachineFacing facing,
            String controllerKey,
            Map<String, ModularHatchRecord> hatchLookup,
            @Nullable Function<String, @Nullable String> addonCoreRecognizer,
            @Nullable Function<String, @Nullable String> electricCoreRecognizer,
            boolean allowVanillaTable,
            boolean allowAddonSingleCore,
            boolean allowElectricCores
    ) {
        if (controllerBlock == null) {
            return ScanResult.fail("找不到控制器方塊", null, false);
        }
        World world = controllerBlock.getWorld();
        String worldName = world.getName();

        List<ModularHatchRecord> foundHatches = new ArrayList<>();
        int inputBuses = 0;
        int outputBuses = 0;
        int energyHatches = 0;
        int parallelHatches = 0;
        int fluidHatches = 0;
        int parallelMult = 1;
        boolean hasConflict = false;
        BlockPos conflictPos = null;

        // 預先判斷組裝線中央腔室是否為 3 格高的高壓艙（若為高壓艙，允許 Y+2 內圈中間排為平滑石半磚+發射器）
        boolean isPressureChamberCore = (machineType == MachineType.ASSEMBLY_LINE)
                && matchesPressureChamber(controllerBlock, facing);

        int maxDy = machineType.isFiveTall() ? 3 : 2;
        for (int dy = -1; dy <= maxDy; dy++) {
            for (int d = 0; d <= 4; d++) {
                for (int r = -2; r <= 2; r++) {
                    Block b = relativeBlock(controllerBlock, facing, r, dy, d);
                    BlockPos pos = new BlockPos(worldName, b.getX(), b.getY(), b.getZ());

                    // 控制器本身
                    if (r == 0 && dy == 0 && d == 0) {
                        continue;
                    }

                    // 電弧高爐 Y+3 專屬排氣煙囪層（中央 3×3 十字煙囪罩，正中 (0,3,2) 淨空）
                    if (dy == 3 && machineType == MachineType.BLAST_FURNACE) {
                        boolean isChimneyWall = (Math.abs(r) == 1 && d == 2) || (r == 0 && (d == 1 || d == 3));
                        boolean isChimneyCore = (r == 0 && d == 2);
                        if (isChimneyWall) {
                            boolean okWall = b.getType() == Material.DEEPSLATE_BRICKS
                                    || b.getType() == Material.POLISHED_BLACKSTONE_BRICKS
                                    || KineticStructure.isAnyCopperBlock(b.getType())
                                    || isModularCasing(b);
                            if (!okWall) {
                                return ScanResult.fail("Y+3 高爐煙囪罩缺少深板岩磚／黑石磚／銅塊", pos, false);
                            }
                        } else if (isChimneyCore) {
                            if (!b.getType().isAir() && b.getType().isSolid()) {
                                return ScanResult.fail("Y+3 煙囪排氣口正中央必須保持淨空", pos, false);
                            }
                        }
                        continue;
                    }

                    boolean isCorner = Math.abs(r) == 2 && (d == 0 || d == 4);
                    boolean isOuterRing = Math.abs(r) == 2 || d == 0 || d == 4;
                    boolean isRoofLayer = (machineType == MachineType.HYDROPONIC_GREENHOUSE || machineType == MachineType.SOUL_SIMULATOR)
                            ? (dy == 3)
                            : (dy == 2);

                    if (isCorner) {
                        if (machineType == MachineType.ALCHEMY_VAT) {
                            if (!KineticStructure.isAnyCopperBlock(b.getType())) {
                                return ScanResult.fail("Y" + (dy >= 0 ? "+" : "") + dy + " 四角銅柱缺少銅塊", pos, false);
                            }
                        } else if (isRoofLayer) {
                            if (!KineticStructure.isAnyCopperBlock(b.getType())
                                    && !(machineType == MachineType.SOUL_SIMULATOR && b.getType() == Material.POLISHED_BLACKSTONE_BRICKS)) {
                                return ScanResult.fail("Y+" + dy + " 四角柱頂缺少銅塊", pos, false);
                            }
                        } else {
                            boolean pillarOk = b.getType() == Material.DEEPSLATE_BRICKS
                                    || b.getType() == Material.POLISHED_BLACKSTONE_BRICKS
                                    || KineticStructure.isAnyCopperBlock(b.getType());
                            if (!pillarOk) {
                                return ScanResult.fail("Y" + (dy >= 0 ? "+" : "") + dy + " 四角承重柱缺少深板岩磚／黑石磚／銅塊", pos, false);
                            }
                        }
                        continue;
                    }

                    if (isOuterRing) {
                        // 外牆槽位：接受機械外殼、強化觀察玻璃（Y+0 及以上）或任意已註冊倉室
                        String sfId = getSlimefunBlockId(b);
                        HatchSpec spec = ModularModels.resolveHatchSpec(sfId);
                        if (spec != null) {
                            ModularHatchRecord hatch = hatchLookup.get(pos.key());
                            if (hatch == null) {
                                return ScanResult.fail("倉室資料尚未註冊，請重新放置此倉室", pos, false);
                            }
                            if (!hatch.canBindTo(controllerKey)) {
                                hasConflict = true;
                                conflictPos = pos;
                            }
                            foundHatches.add(hatch);
                            switch (spec.kind()) {
                                case INPUT_BUS, ME_INPUT_HATCH -> inputBuses++;
                                case OUTPUT_BUS, ME_OUTPUT_HATCH -> outputBuses++;
                                case ME_PATTERN_HATCH -> {
                                    inputBuses++;
                                    outputBuses++;
                                }
                                case ENERGY_HATCH -> energyHatches++;
                                case PARALLEL_HATCH -> {
                                    parallelHatches++;
                                    parallelMult = Math.max(parallelMult, spec.tier().parallelMultiplier());
                                }
                                case FLUID_HATCH -> fluidHatches++;
                            }
                            continue;
                        }

                        boolean casingOk = ModularModels.CASING_ID.equalsIgnoreCase(sfId);
                        boolean glassOk = dy >= 0 && ModularModels.GLASS_ID.equalsIgnoreCase(sfId);
                        if (!casingOk && !glassOk) {
                            String expect = (dy == -1)
                                    ? "工業機械外殼或任意模塊化倉室"
                                    : "工業機械外殼、強化工業觀察玻璃或任意模塊化倉室";
                            return ScanResult.fail("外牆 (" + b.getX() + "," + b.getY() + "," + b.getZ() + ") 缺少" + expect, pos, false);
                        }
                        continue;
                    }

                    // 內圈 3×3 檢查（|r| <= 1 且 d ∈ [1..3]）
                    if (dy == -1) {
                        boolean validFloor = switch (machineType) {
                            case ASSEMBLY_LINE, ORE_WASHER ->
                                    b.getType() == Material.IRON_BLOCK || b.getType() == Material.SMOOTH_STONE
                                            || b.getType() == Material.DEEPSLATE_BRICKS || isModularCasing(b);
                            case HYDROPONIC_GREENHOUSE ->
                                    b.getType() == Material.DIRT || b.getType() == Material.GRASS_BLOCK
                                            || b.getType() == Material.FARMLAND || b.getType() == Material.MOSS_BLOCK
                                            || b.getType() == Material.MUD || b.getType() == Material.PODZOL
                                            || b.getType() == Material.DEEPSLATE_BRICKS || isModularCasing(b);
                            case SOUL_SIMULATOR ->
                                    b.getType() == Material.SOUL_SAND || b.getType() == Material.SOUL_SOIL
                                            || b.getType() == Material.CRYING_OBSIDIAN || b.getType() == Material.POLISHED_BLACKSTONE_BRICKS
                                            || b.getType() == Material.DEEPSLATE_BRICKS || isModularCasing(b);
                            default ->
                                    b.getType() == Material.DEEPSLATE_BRICKS || b.getType() == Material.MAGMA_BLOCK || isModularCasing(b);
                        };
                        if (!validFloor) {
                            String need = switch (machineType) {
                                case ASSEMBLY_LINE, ORE_WASHER -> "鐵塊／平滑石／深板岩磚／機械外殼";
                                case HYDROPONIC_GREENHOUSE -> "泥土／草地／苔蘚塊／耕地／機械外殼";
                                case SOUL_SIMULATOR -> "靈魂土／靈魂沙／哭泣黑曜石／黑石磚／機械外殼";
                                default -> "深板岩磚／岩漿塊／機械外殼";
                            };
                            return ScanResult.fail("Y-1 內部承重底板缺少" + need, pos, false);
                        }
                    } else if (isRoofLayer) {
                        if (machineType == MachineType.ASSEMBLY_LINE) {
                            if (isPressureChamberCore && d == 2) {
                                continue;
                            }
                            if (!isModularGlass(b) && !isModularCasing(b)) {
                                return ScanResult.fail("Y+2 天窗缺少強化工業觀察玻璃或工業機械外殼", pos, false);
                            }
                        } else if (machineType == MachineType.BLAST_FURNACE) {
                            if (r == 0 && d == 2) {
                                boolean ventOk = b.getType().isAir()
                                        || b.getType() == Material.IRON_BARS
                                        || b.getType().name().contains("COPPER_GRATE");
                                if (!ventOk) {
                                    return ScanResult.fail("Y+2 高爐煙囪通道正中須保持淨空或使用鐵柵欄／銅格柵", pos, false);
                                }
                            } else if (!KineticStructure.isAnyCopperBlock(b.getType()) && !isModularCasing(b) && !isModularGlass(b)) {
                                return ScanResult.fail("Y+2 高爐頂蓋缺少銅塊／機械外殼／強化玻璃", pos, false);
                            }
                        } else if (machineType == MachineType.ALCHEMY_VAT) {
                            if (r == 0 && d == 2) {
                                boolean capOk = b.getType() == Material.LIGHTNING_ROD
                                        || b.getType() == Material.IRON_BARS
                                        || KineticStructure.isAnyCopperBlock(b.getType())
                                        || isModularCasing(b);
                                if (!capOk) {
                                    return ScanResult.fail("Y+2 中央冷凝頂蓋缺少避雷針／銅塊／鐵柵欄", pos, false);
                                }
                            } else if (!isModularGlass(b) && !isModularCasing(b) && !KineticStructure.isAnyCopperBlock(b.getType())) {
                                return ScanResult.fail("Y+2 頂蓋缺少強化觀察玻璃、銅塊或機械外殼", pos, false);
                            }
                        } else if (machineType == MachineType.ORE_WASHER) {
                            if (!isModularGlass(b) && !isModularCasing(b) && !KineticStructure.isAnyCopperBlock(b.getType()) && b.getType() != Material.IRON_BARS) {
                                return ScanResult.fail("Y+2 洗礦廠頂蓋缺少強化玻璃／機械外殼／銅塊", pos, false);
                            }
                        } else if (machineType == MachineType.HYDROPONIC_GREENHOUSE) {
                            if (!isModularGlass(b) && !isModularCasing(b) && b.getType() != Material.SEA_LANTERN && b.getType() != Material.GLOWSTONE) {
                                return ScanResult.fail("Y+3 溫室採光天窗缺少強化工業觀察玻璃／海燈籠／機械外殼", pos, false);
                            }
                        } else {
                            // SOUL_SIMULATOR Y+3 電磁頂蓋
                            if (!isModularGlass(b) && !isModularCasing(b) && !KineticStructure.isAnyCopperBlock(b.getType())
                                    && b.getType() != Material.AMETHYST_BLOCK && b.getType() != Material.CRYING_OBSIDIAN) {
                                return ScanResult.fail("Y+3 電磁拘束頂蓋缺少強化玻璃／機械外殼／銅塊／紫水晶塊", pos, false);
                            }
                        }
                    } else if (machineType != MachineType.ASSEMBLY_LINE) {
                        // 除組裝線外，中央腔室（3×3×2 或 3×3×3）必須淨空供 3D 實景動畫使用
                        if (!b.getType().isAir() && b.getType().isSolid()) {
                            return ScanResult.fail("中央反應／模擬腔室必須保持淨空（遭到方塊阻擋）", pos, false);
                        }
                    }
                }
            }
        }

        // 倉室規則與單主獨占衝突檢查
        String hatchError = ModularModels.validateHatchRulesForMachine(
                machineType,
                inputBuses, outputBuses, energyHatches, parallelHatches, fluidHatches,
                hasConflict
        );
        if (hatchError != null) {
            return ScanResult.fail(hatchError, conflictPos, hasConflict);
        }

        // 自動組裝線中央 3×3×2 真實核心工作台辨識
        AssemblyCoreKind coreKind = AssemblyCoreKind.NONE;
        String addonCoreId = null;
        String addonCoreName = null;
        if (machineType == MachineType.ASSEMBLY_LINE) {
            CoreDetectResult core = detectAssemblyCore(
                    controllerBlock, facing, isPressureChamberCore,
                    addonCoreRecognizer, electricCoreRecognizer,
                    allowVanillaTable, allowAddonSingleCore, allowElectricCores
            );
            if (!core.valid()) {
                return ScanResult.fail(core.errorMessage(), core.errorPos(), false);
            }
            coreKind = core.kind();
            addonCoreId = core.addonId();
            addonCoreName = core.addonName();
        }

        return new ScanResult(
                true, false, null, null,
                coreKind, addonCoreId, addonCoreName,
                foundHatches,
                inputBuses, outputBuses, energyHatches, parallelHatches, fluidHatches,
                parallelMult
        );
    }

    private record CoreDetectResult(
            boolean valid,
            AssemblyCoreKind kind,
            @Nullable String addonId,
            @Nullable String addonName,
            @Nullable String errorMessage,
            @Nullable BlockPos errorPos
    ) {
        static CoreDetectResult ok(AssemblyCoreKind kind) {
            return new CoreDetectResult(true, kind, null, null, null, null);
        }

        static CoreDetectResult okAddon(String id, String name) {
            return new CoreDetectResult(true, AssemblyCoreKind.ADDON_SINGLE_BLOCK, id, name, null, null);
        }

        static CoreDetectResult okElectric(String id, String name) {
            return new CoreDetectResult(true, AssemblyCoreKind.ELECTRIC_MACHINE, id, name, null, null);
        }

        static CoreDetectResult fail(String msg, @Nullable BlockPos pos) {
            return new CoreDetectResult(false, AssemblyCoreKind.NONE, null, null, msg, pos);
        }
    }

    private static CoreDetectResult detectAssemblyCore(
            Block controller,
            MachineFacing facing,
            boolean isPressureChamber,
            @Nullable Function<String, @Nullable String> addonCoreRecognizer,
            @Nullable Function<String, @Nullable String> electricCoreRecognizer,
            boolean allowVanillaTable,
            boolean allowAddonSingleCore,
            boolean allowElectricCores
    ) {
        Block centerLow = relativeBlock(controller, facing, 0, 0, 2);
        Block centerHigh = relativeBlock(controller, facing, 0, 1, 2);
        BlockPos centerPos = new BlockPos(controller.getWorld().getName(), centerLow.getX(), centerLow.getY(), centerLow.getZ());

        // 1. 高壓艙（3 格高標準 Slimefun 結構）
        if (isPressureChamber) {
            return CoreDetectResult.ok(AssemblyCoreKind.PRESSURE_CHAMBER);
        }

        // 2. 古代祭壇（中央 ANCIENT_ALTAR + 周圍 8 座 ANCIENT_PEDESTAL）
        String centerSfId = getSlimefunBlockId(centerLow);
        if ("ANCIENT_ALTAR".equalsIgnoreCase(centerSfId)) {
            int pedestals = 0;
            for (int r = -1; r <= 1; r++) {
                for (int d = 1; d <= 3; d++) {
                    if (r == 0 && d == 2) continue;
                    Block p = relativeBlock(controller, facing, r, 0, d);
                    if ("ANCIENT_PEDESTAL".equalsIgnoreCase(getSlimefunBlockId(p))) {
                        pedestals++;
                    }
                }
            }
            if (pedestals == 8) {
                return CoreDetectResult.ok(AssemblyCoreKind.ANCIENT_ALTAR);
            }
            return CoreDetectResult.fail("古代祭壇核心周圍必須擺滿 8 座古代基座（目前僅 " + pedestals + "/8）", centerPos);
        }

        // 3. 增強型合成台（下發射器＋上工作台）
        if (centerLow.getType() == Material.DISPENSER && centerHigh.getType() == Material.CRAFTING_TABLE) {
            return CoreDetectResult.ok(AssemblyCoreKind.ENHANCED_CRAFTING_TABLE);
        }

        // 4. 裝甲鍛造台（下發射器＋上鐵砧）
        if (centerLow.getType() == Material.DISPENSER && isAnyAnvil(centerHigh.getType())) {
            return CoreDetectResult.ok(AssemblyCoreKind.ARMOR_FORGE);
        }

        // 5. 魔法工作台（橫排 3 格：書櫃 + 工作台 + 發射器，左右順序皆可）
        if (centerLow.getType() == Material.CRAFTING_TABLE && centerSfId == null) {
            Block left = relativeBlock(controller, facing, -1, 0, 2);
            Block right = relativeBlock(controller, facing, 1, 0, 2);
            Block front = relativeBlock(controller, facing, 0, 0, 1);
            Block back = relativeBlock(controller, facing, 0, 0, 3);
            boolean magicLR = (left.getType() == Material.BOOKSHELF && right.getType() == Material.DISPENSER)
                    || (left.getType() == Material.DISPENSER && right.getType() == Material.BOOKSHELF);
            boolean magicFB = (front.getType() == Material.BOOKSHELF && back.getType() == Material.DISPENSER)
                    || (front.getType() == Material.DISPENSER && back.getType() == Material.BOOKSHELF);
            if (magicLR || magicFB) {
                return CoreDetectResult.ok(AssemblyCoreKind.MAGIC_WORKBENCH);
            }
            if (allowVanillaTable) {
                return CoreDetectResult.ok(AssemblyCoreKind.VANILLA_CRAFTING);
            }
            return CoreDetectResult.fail("伺服器已關閉原版工作台核心，請改放黏液科技多方塊核心", centerPos);
        }

        // 6. 黏液科技原版／擴充 AContainer 電動加工機核心（如電力碎礦機 I～III、碳壓機、電動冶煉爐、電動鑄錠機等）
        if (allowElectricCores && centerSfId != null && electricCoreRecognizer != null) {
            String electricName = electricCoreRecognizer.apply(centerSfId);
            if (electricName != null && !electricName.isBlank()) {
                return CoreDetectResult.okElectric(centerSfId.toUpperCase(Locale.ROOT), electricName);
            }
        }

        // 7. 擴充單方塊工作台核心（如 Gastronomicon 廚藝台、InfinityExpansion 無盡工作台等）
        if (allowAddonSingleCore && centerSfId != null && addonCoreRecognizer != null) {
            String addonName = addonCoreRecognizer.apply(centerSfId);
            if (addonName != null && !addonName.isBlank()) {
                return CoreDetectResult.okAddon(centerSfId.toUpperCase(Locale.ROOT), addonName);
            }
        }

        return CoreDetectResult.fail(
                "中央 3×3×2 腔室缺少真實工作台或黏液電動機器核心（請放入工作台／黏液多方塊／電力碎礦機／碳壓機／電動冶煉爐等）",
                centerPos
        );
    }

    private static boolean matchesPressureChamber(Block controller, MachineFacing facing) {
        // Y+0: P C P (橫向 r=-1,0,1 於 d=2)
        Block c0 = relativeBlock(controller, facing, 0, 0, 2);
        Block c1 = relativeBlock(controller, facing, 0, 1, 2);
        Block c2 = relativeBlock(controller, facing, 0, 2, 2);
        if (c0.getType() != Material.CAULDRON || c1.getType() != Material.GLASS || c2.getType() != Material.DISPENSER) {
            return false;
        }
        // 支援沿左右軸或前後軸擺放
        boolean lr = isPiston(relativeBlock(controller, facing, -1, 0, 2).getType())
                && isPiston(relativeBlock(controller, facing, 1, 0, 2).getType())
                && isPiston(relativeBlock(controller, facing, -1, 1, 2).getType())
                && isPiston(relativeBlock(controller, facing, 1, 1, 2).getType())
                && relativeBlock(controller, facing, -1, 2, 2).getType() == Material.SMOOTH_STONE_SLAB
                && relativeBlock(controller, facing, 1, 2, 2).getType() == Material.SMOOTH_STONE_SLAB;
        if (lr) return true;
        return isPiston(relativeBlock(controller, facing, 0, 0, 1).getType())
                && isPiston(relativeBlock(controller, facing, 0, 0, 3).getType())
                && isPiston(relativeBlock(controller, facing, 0, 1, 1).getType())
                && isPiston(relativeBlock(controller, facing, 0, 1, 3).getType())
                && relativeBlock(controller, facing, 0, 2, 1).getType() == Material.SMOOTH_STONE_SLAB
                && relativeBlock(controller, facing, 0, 2, 3).getType() == Material.SMOOTH_STONE_SLAB;
    }

    private static boolean isPiston(Material mat) {
        return mat == Material.PISTON || mat == Material.STICKY_PISTON;
    }

    private static boolean isAnyAnvil(Material mat) {
        return mat == Material.ANVIL || mat == Material.CHIPPED_ANVIL || mat == Material.DAMAGED_ANVIL;
    }

    // ===== /ponder 3D 逐格教學藍圖（標準 5×5×4 參考示範結構） =====

    public static MultiblockStructure buildAssemblyMultiblockStructure() {
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚（四角承重柱）");
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（四角柱頂）");
        BlockMatcher iron = BlockMatcher.material(Material.IRON_BLOCK, "鐵塊（內圈底板）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.ASSEMBLY_CONTROLLER_ID, "自動組裝線控制器", Material.OBSERVER);
        BlockMatcher inBus = BlockMatcher.slimefun(ModularModels.INPUT_BUS_T1, "物品輸入倉（示範位置，可自由換位）", Material.CHEST);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置，可自由換位）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（示範位置，可自由換位）", Material.WAXED_COPPER_BULB);
        BlockMatcher dispenser = BlockMatcher.material(Material.DISPENSER, "發射器（中央示範核心：增強型合成台，可換其他核心）");
        BlockMatcher table = BlockMatcher.material(Material.CRAFTING_TABLE, "工作台（中央示範核心：增強型合成台）");

        return MultiblockStructure.builder()
                // Y-1：承重底盤＋示範倉室（左進、右出、後電）
                .layer(
                        "DMEMD",
                        "MIIIM",
                        "AIIIB",
                        "MIIIM",
                        "DMMMD"
                )
                // Y+0：前中控制器＋強化玻璃外牆＋中央發射器
                .layer(
                        "DGGGD",
                        "G___G",
                        "G_P_G",
                        "G___G",
                        "DGCGD"
                )
                // Y+1：強化玻璃觀察窗＋中央工作台
                .layer(
                        "DGGGD",
                        "G___G",
                        "G_T_G",
                        "G___G",
                        "DGGGD"
                )
                // Y+2：銅帽屋頂＋玻璃天窗
                .layer(
                        "KMMMK",
                        "MGGGM",
                        "MGGGM",
                        "MGGGM",
                        "KMMMK"
                )
                .key('D', deepBrick)
                .key('K', copper)
                .key('I', iron)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('A', inBus)
                .key('B', outBus)
                .key('E', energy)
                .key('P', dispenser)
                .key('T', table)
                .trigger('C')
                .build();
    }

    public static MultiblockStructure buildAlchemyMultiblockStructure() {
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（四角銅柱）");
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚（加熱底板）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.ALCHEMY_CONTROLLER_ID, "工業煉金發酵槽控制器", Material.BLAST_FURNACE);
        BlockMatcher inBus = BlockMatcher.slimefun(ModularModels.INPUT_BUS_T1, "物品輸入倉（示範位置，可自由換位）", Material.CHEST);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置，可自由換位）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（示範位置，可自由換位）", Material.WAXED_COPPER_BULB);
        BlockMatcher fluid = BlockMatcher.slimefun(ModularModels.FLUID_HATCH_T1, "流體／觸媒倉（必裝至少 1 個）", Material.CAULDRON);
        BlockMatcher rod = BlockMatcher.material(Material.LIGHTNING_ROD, "避雷針（中央冷凝頂蓋）");

        return MultiblockStructure.builder()
                // Y-1：承重加熱底盤＋四類示範倉室
                .layer(
                        "KMEFK",
                        "MDDDM",
                        "ADDDB",
                        "MDDDM",
                        "KMMMK"
                )
                // Y+0：前中控制器＋透明玻璃反應腔（中央 3×3 淨空）
                .layer(
                        "KGGGK",
                        "G___G",
                        "G___G",
                        "G___G",
                        "KGCKG"
                )
                // Y+1：透明玻璃上腔（中央 3×3 淨空給 3D 液面升降）
                .layer(
                        "KGGGK",
                        "G___G",
                        "G___G",
                        "G___G",
                        "KGGGK"
                )
                // Y+2：冷凝盤管頂蓋
                .layer(
                        "KMMMK",
                        "MGGGM",
                        "MGRGM",
                        "MGGGM",
                        "KMMMK"
                )
                .key('K', copper)
                .key('D', deepBrick)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('A', inBus)
                .key('B', outBus)
                .key('E', energy)
                .key('F', fluid)
                .key('R', rod)
                .trigger('C')
                .build();
    }

    public static MultiblockStructure buildBlastFurnaceMultiblockStructure() {
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚／黑石磚（承重柱與煙囪罩）");
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（爐頂護角與封蓋）");
        BlockMatcher magma = BlockMatcher.material(Material.MAGMA_BLOCK, "岩漿塊／深板岩磚（耐火爐底）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.BLAST_FURNACE_CONTROLLER_ID, "工業電弧高爐控制器", Material.SMOKER);
        BlockMatcher inBus = BlockMatcher.slimefun(ModularModels.INPUT_BUS_T1, "物品輸入倉（示範位置，可自由換位）", Material.CHEST);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置，可自由換位）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（示範位置，可自由換位）", Material.WAXED_COPPER_BULB);
        BlockMatcher bars = BlockMatcher.material(Material.IRON_BARS, "鐵柵欄（煙囪排氣格柵，亦可留空）");

        return MultiblockStructure.builder()
                // Y-1：5×5 耐火承重底盤＋示範倉室（流體倉選配）
                .layer(
                        "DMEMD",
                        "MNNNM",
                        "ANNNB",
                        "MNNNM",
                        "DMMMD"
                )
                // Y+0：前中控制器＋玻璃爐膛下層（中央 3×3 淨空）
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGCGD"
                )
                // Y+1：玻璃爐膛中層（中央 3×3 淨空給 3D 熔融鐵水與電弧電極）
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                // Y+2：銅蓋爐頂＋中央排氣通道
                .layer(
                        "KMMMK",
                        "MKKKM",
                        "MKIKM",
                        "MKKKM",
                        "KMMMK"
                )
                // Y+3：高聳排氣煙囪罩（中央留空噴煙與火星）
                .layer(
                        "_____",
                        "__D__",
                        "_D_D_",
                        "__D__",
                        "_____"
                )
                .key('D', deepBrick)
                .key('K', copper)
                .key('N', magma)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('A', inBus)
                .key('B', outBus)
                .key('E', energy)
                .key('I', bars)
                .trigger('C')
                .build();
    }

    public static MultiblockStructure buildWasherMultiblockStructure() {
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚（四角承重柱）");
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（四角柱頂）");
        BlockMatcher iron = BlockMatcher.material(Material.IRON_BLOCK, "鐵塊（防鏽排污底板）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.WASHER_CONTROLLER_ID, "工業離心洗礦廠控制器", Material.CAULDRON);
        BlockMatcher inBus = BlockMatcher.slimefun(ModularModels.INPUT_BUS_T1, "物品輸入倉（示範位置）", Material.CHEST);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（示範位置）", Material.WAXED_COPPER_BULB);
        BlockMatcher fluid = BlockMatcher.slimefun(ModularModels.FLUID_HATCH_T1, "流體／觸媒倉（必裝：灌清水）", Material.CAULDRON);

        return MultiblockStructure.builder()
                .layer(
                        "DMEFD",
                        "MIIIM",
                        "AIIIB",
                        "MIIIM",
                        "DMMMD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGCGD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                .layer(
                        "KMMMK",
                        "MGGGM",
                        "MGGGM",
                        "MGGGM",
                        "KMMMK"
                )
                .key('D', deepBrick)
                .key('K', copper)
                .key('I', iron)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('A', inBus)
                .key('B', outBus)
                .key('E', energy)
                .key('F', fluid)
                .trigger('C')
                .build();
    }

    public static MultiblockStructure buildGreenhouseMultiblockStructure() {
        BlockMatcher deepBrick = BlockMatcher.material(Material.DEEPSLATE_BRICKS, "深板岩磚（四角立柱）");
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（頂層護角）");
        BlockMatcher moss = BlockMatcher.material(Material.MOSS_BLOCK, "苔蘚塊／泥土（水培基床）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃（採光天窗）", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.GREENHOUSE_CONTROLLER_ID, "巨型無塵水培溫室控制器", Material.MOSS_BLOCK);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（示範位置）", Material.WAXED_COPPER_BULB);
        BlockMatcher fluid = BlockMatcher.slimefun(ModularModels.FLUID_HATCH_T1, "流體／觸媒倉（必裝：灌水＋選配骨粉）", Material.CAULDRON);

        return MultiblockStructure.builder()
                .layer(
                        "DMEFD",
                        "MSSSM",
                        "MSSSB",
                        "MSSSM",
                        "DMMMD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGCGD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                .layer(
                        "KMMMK",
                        "MGGGM",
                        "MGGGM",
                        "MGGGM",
                        "KMMMK"
                )
                .key('D', deepBrick)
                .key('K', copper)
                .key('S', moss)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('B', outBus)
                .key('E', energy)
                .key('F', fluid)
                .trigger('C')
                .build();
    }

    public static MultiblockStructure buildSoulSimulatorMultiblockStructure() {
        BlockMatcher blackstone = BlockMatcher.material(Material.POLISHED_BLACKSTONE_BRICKS, "拋光黑石磚／深板岩磚（高壓立柱）");
        BlockMatcher copper = buildAnyCopperMatcher("銅塊（電磁頂角）");
        BlockMatcher soulSoil = BlockMatcher.material(Material.SOUL_SOIL, "靈魂土／哭泣黑曜石（拘束底座）");
        BlockMatcher amethyst = BlockMatcher.material(Material.AMETHYST_BLOCK, "紫水晶塊／銅塊（電磁共振頂蓋）");
        BlockMatcher casing = BlockMatcher.slimefun(ModularModels.CASING_ID, "工業機械外殼（可自由替換為倉室）", Material.DEEPSLATE_TILES);
        BlockMatcher glass = BlockMatcher.slimefun(ModularModels.GLASS_ID, "強化工業觀察玻璃", Material.LIGHT_GRAY_STAINED_GLASS);
        BlockMatcher controller = BlockMatcher.slimefun(ModularModels.SOUL_SIMULATOR_CONTROLLER_ID, "電磁靈魂模擬塔控制器", Material.SOUL_LANTERN);
        BlockMatcher outBus = BlockMatcher.slimefun(ModularModels.OUTPUT_BUS_T1, "物品輸出倉（示範位置）", Material.BARREL);
        BlockMatcher energy = BlockMatcher.slimefun(ModularModels.ENERGY_HATCH_T1, "能源輸入倉（建議高壓並聯）", Material.WAXED_COPPER_BULB);

        return MultiblockStructure.builder()
                .layer(
                        "DMEMD",
                        "MNNNM",
                        "MNNNB",
                        "MNNNM",
                        "DMMMD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGCGD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                .layer(
                        "DGGGD",
                        "G___G",
                        "G___G",
                        "G___G",
                        "DGGGD"
                )
                .layer(
                        "KMMMK",
                        "MGGGM",
                        "MGAGM",
                        "MGGGM",
                        "KMMMK"
                )
                .key('D', blackstone)
                .key('K', copper)
                .key('N', soulSoil)
                .key('A', amethyst)
                .key('M', casing)
                .key('G', glass)
                .key('C', controller)
                .key('B', outBus)
                .key('E', energy)
                .trigger('C')
                .build();
    }

    private static BlockMatcher buildAnyCopperMatcher(String label) {
        return new BlockMatcher() {
            @Override
            public boolean matches(Block block) {
                return block != null && KineticStructure.isAnyCopperBlock(block.getType());
            }

            @Override
            public String displayName() {
                return label;
            }

            @Override
            public org.bukkit.inventory.ItemStack representativeItem() {
                return new org.bukkit.inventory.ItemStack(Material.WAXED_COPPER_BLOCK);
            }

            @Override
            public Material previewBlockMaterial() {
                return Material.WAXED_COPPER_BLOCK;
            }

            @Override
            public String summaryKey() {
                return "any_copper_block";
            }
        };
    }
}
