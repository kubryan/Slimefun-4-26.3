package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.hud.SlimefunHudBridgeHelper;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchSpec;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineFacing;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SFU 模塊化工業機械系統純邏輯離線單元測試（零 Bukkit Registry 依賴）：
 * 驗證非線性並行電費、倉室數量與單主獨占防刷規則、流體槽原子操作、粉碎磨坊接軌上限與 HUD 路由。
 */
final class ModularMachineryLogicTest {

    @Test
    void parallelEnergyCurveIsStrictlySuperlinearAndMatchesSpecAnchors() {
        assertEquals(1.0, ModularModels.computeParallelEnergyFactor(1), 1e-6);
        assertEquals(2.2, ModularModels.computeParallelEnergyFactor(2), 1e-6);
        assertEquals(5.0, ModularModels.computeParallelEnergyFactor(4), 1e-6);
        assertEquals(11.5, ModularModels.computeParallelEnergyFactor(8), 1e-6);

        double prevPerBatch = ModularModels.computeParallelEnergyFactor(1);
        for (int p = 2; p <= 8; p++) {
            double perBatch = ModularModels.computeParallelEnergyFactor(p) / p;
            assertTrue(perBatch > prevPerBatch, "每批平均熱損耗電應隨並行倍數嚴格上升 (p=" + p + ")");
            prevPerBatch = perBatch;
        }
    }

    @Test
    void effectiveParallelDegradesGracefullyWhenEnergyIsLimited() {
        int base = 1000;
        // 滿電（12,000 J/s）足以支撐 8×（需要 11,500 J/s）
        assertEquals(8, ModularModels.computeEffectiveParallel(8, 8, base, 12_000, 1.0));
        // 若電力僅 5,200 J/s，自動降至 4×（需要 5,000 J/s），絕不卡死也不白嫖 8×
        assertEquals(4, ModularModels.computeEffectiveParallel(8, 8, base, 5_200, 1.0));
        // 若材料只夠 3 批，封頂於 3×
        assertEquals(3, ModularModels.computeEffectiveParallel(8, 3, base, 12_000, 1.0));
        // 電力連 1× 都付不起時回傳 0（觸發 NO_POWER）
        assertEquals(0, ModularModels.computeEffectiveParallel(8, 8, base, 999, 1.0));
    }

    @Test
    void hatchValidationEnforcesSingleParallelCapOwnershipAndFluidRequirements() {
        // 合法組裝線配置（不強制流體倉）
        assertNull(ModularModels.validateHatchRules(1, 1, 1, 1, 0, false, false));
        // 合法煉金槽配置（須至少 1 流體倉）
        assertNull(ModularModels.validateHatchRules(2, 1, 2, 1, 1, true, false));
        // 煉金槽缺流體倉 → 攔截
        assertNotNull(ModularModels.validateHatchRules(1, 1, 1, 0, 0, true, false));
        // 並行倉裝 2 個 → 強制攔截
        assertNotNull(ModularModels.validateHatchRules(1, 1, 1, 2, 0, false, false));
        // 單主歸屬衝突（兩台工廠共用倉室）→ 強制攔截防刷物
        assertNotNull(ModularModels.validateHatchRules(1, 1, 1, 0, 0, false, true));
        // 缺輸入／輸出／能源任一倉 → 攔截
        assertNotNull(ModularModels.validateHatchRules(0, 1, 1, 0, 0, false, false));
        assertNotNull(ModularModels.validateHatchRules(1, 0, 1, 0, 0, false, false));
        assertNotNull(ModularModels.validateHatchRules(1, 1, 0, 0, 0, false, false));
    }

    @Test
    void hatchSingleOwnerBindingPreventsCrossMachineSharing() {
        ModularHatchRecord hatch = new ModularHatchRecord(
                "world", 10, 64, 20, HatchKind.INPUT_BUS, HatchTier.T2, UUID.randomUUID(), "Tester");
        assertEquals(18, hatch.itemSlots().length);
        assertTrue(hatch.canBindTo("world:10:65:18"));

        hatch.bindTo("world:10:65:18");
        assertTrue(hatch.canBindTo("world:10:65:18"));
        assertFalse(hatch.canBindTo("world:15:65:18"));

        // 錯誤控制器不能解綁別人的倉室
        hatch.unbindIfMatches("world:15:65:18");
        assertEquals("world:10:65:18", hatch.boundControllerKey());

        // 擁有者解綁後釋放回空閒
        hatch.unbindIfMatches("world:10:65:18");
        assertNull(hatch.boundControllerKey());
        assertTrue(hatch.canBindTo("world:15:65:18"));
    }

    @Test
    void fluidHatchRejectsMixingAndConsumesAtomically() {
        ModularHatchRecord fh = new ModularHatchRecord(
                "world", 1, 64, 1, HatchKind.FLUID_HATCH, HatchTier.T1, UUID.randomUUID(), "Alchemist");
        assertEquals(8_000, fh.fluidCapacityMb());
        assertEquals(3, fh.itemSlots().length);

        assertEquals(1000, fh.insertFluid(FluidType.WATER, 1000));
        // 不可混液
        assertEquals(0, fh.insertFluid(FluidType.HONEY, 250));
        assertEquals(FluidType.WATER, fh.fluidType());
        assertEquals(1000, fh.fluidAmountMb());

        // 不足量原子扣減必須失敗且維持原量
        assertFalse(fh.consumeFluid(FluidType.WATER, 1500));
        assertEquals(1000, fh.fluidAmountMb());

        // 足量扣減至 0 自動恢復 EMPTY 狀態，允許換液
        assertTrue(fh.consumeFluid(FluidType.WATER, 1000));
        assertEquals(FluidType.EMPTY, fh.fluidType());
        assertEquals(250, fh.insertFluid(FluidType.HONEY, 250));
        assertEquals(FluidType.HONEY, fh.fluidType());
    }

    @Test
    void crusherCombinedMultiplierRespectsHardCapOf16x() {
        assertEquals(1, ModularModels.computeCrushingCombinedMultiplier(false, 1));
        assertEquals(3, ModularModels.computeCrushingCombinedMultiplier(true, 1));
        assertEquals(6, ModularModels.computeCrushingCombinedMultiplier(true, 2));
        assertEquals(12, ModularModels.computeCrushingCombinedMultiplier(true, 4));
        // 超頻 3× 搭配 T3 並行倉 8×（理論 24×）必須封頂於 16× 防破平衡
        assertEquals(16, ModularModels.computeCrushingCombinedMultiplier(true, 8));
    }

    @Test
    void hatchSpecResolutionAndFacingRotationAndHudRoutingWorkCorrectly() {
        for (HatchKind kind : HatchKind.values()) {
            boolean singleTierMe = kind == HatchKind.ME_INPUT_HATCH
                    || kind == HatchKind.ME_OUTPUT_HATCH
                    || kind == HatchKind.ME_PATTERN_HATCH;
            for (HatchTier tier : HatchTier.values()) {
                String id = ModularModels.hatchIdOf(kind, tier);
                HatchSpec spec = ModularModels.resolveHatchSpec(id);
                assertNotNull(spec, "應能反查倉室規格：" + id);
                assertEquals(kind, spec.kind());
                assertEquals(singleTierMe ? HatchTier.T3 : tier, spec.tier());
                assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId(id));
            }
        }
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId(ModularModels.ASSEMBLY_CONTROLLER_ID));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId(ModularModels.ALCHEMY_CONTROLLER_ID));

        // 確認四方向旋轉 4 次必回原點，且中心深度 offset 長度恆為 2
        MachineFacing f = MachineFacing.NORTH;
        for (int i = 0; i < 4; i++) {
            int ox = f.worldOffsetX(0, 2);
            int oz = f.worldOffsetZ(0, 2);
            assertEquals(2, Math.abs(ox) + Math.abs(oz));
            f = f.nextClockwise();
        }
        assertEquals(MachineFacing.NORTH, f);

        ModularMachineRecord rec = new ModularMachineRecord(
                "world", 0, 64, 0, MachineType.ASSEMBLY_LINE, MachineFacing.NORTH, UUID.randomUUID(), "Builder");
        assertEquals(0, rec.countConfiguredRecipes());
        rec.setRecipeSlot(0, new ModularModels.RecipeMemorySlot("ASM:TEST", "測試配方", "VANILLA:IRON_BLOCK", true));
        assertEquals(1, rec.countConfiguredRecipes());
    }

    @Test
    void electricContainerSpeedDurationEnergyAndSafetyFilterWorkCorrectly() {
        // 電力碎礦機 III（10× 速、原機 90 J/s = 45 J/SF-tick）：
        // 4s 配方（8 SF-tick / 10 = 0 SF-tick）→ 1 秒完工；I 型（8 SF-tick）→ 5 秒完工
        assertEquals(1, ModularModels.computeElectricContainerDurationSeconds(0));
        assertEquals(2, ModularModels.computeElectricContainerDurationSeconds(2));
        assertEquals(5, ModularModels.computeElectricContainerDurationSeconds(8));
        assertEquals(16, ModularModels.computeElectricContainerDurationSeconds(30));

        // 90 J/s（45 J/SF-tick）× 1.25 模塊化溢價 = 113 J/s；高階機 2,000 J/s → 2,500 J/s
        assertEquals(113, ModularModels.computeElectricContainerEnergyPerSec(45, 1.25));
        assertEquals(2500, ModularModels.computeElectricContainerEnergyPerSec(1000, 1.25));
        // 極低耗電小機仍有 64 J/s 最低門檻
        assertEquals(64, ModularModels.computeElectricContainerEnergyPerSec(4, 1.25));

        // 合法確定性加工機放行
        assertTrue(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_ORE_GRINDER_3", "ElectricOreGrinder"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("CARBON_PRESS_3", "CarbonPress"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_SMELTERY_2", "ElectricSmeltery"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_INGOT_FACTORY_3", "ElectricIngotFactory"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("HEATED_PRESSURE_CHAMBER_2", "HeatedPressureChamber"));

        // 高風險／隨機／發電／附魔／儲物機器強制攔截防刷物與破平衡
        assertFalse(ModularModels.isSafeElectricCoreCandidate("AUTO_ENCHANTER_2", "AutoEnchanter"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("AUTO_DISENCHANTER", "AutoDisenchanter"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("AUTO_ANVIL_2", "AutoAnvil"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_DUST_WASHER_3", "ElectricDustWasher"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_GOLD_PAN_3", "ElectricGoldPan"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("NUCLEAR_REACTOR", "NuclearReactor"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("ELECTRIC_SPAWNER_ZOMBIE", "ElectricSpawner"));

        // 51 擴充常見無中生有／模擬型機器攔截，確定性擴充加工機放行
        assertFalse(ModularModels.isSafeElectricCoreCandidate("VOID_HARVESTER", "VoidHarvester"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("SINGULARITY_CONSTRUCTOR", "SingularityConstructor"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("STONEWORKS_FACTORY", "StoneworksFactory"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("DUST_EXTRACTOR", "DustExtractor"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("VIRTUAL_FARM", "VirtualFarm"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("MOB_SIMULATION_CHAMBER", "MobSimulationChamber"));
        assertFalse(ModularModels.isSafeElectricCoreCandidate("SMART_FACTORY", "SmartFactory"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("CIRCUIT_PRESS", "CircuitPress"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("CHEMICAL_REACTOR_GF", "ChemicalReactor"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("BULLET_PRESS", "BulletPress"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("GEAR_TRANSFORMER", "GearTransformer"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate("INGOT_FORMER", "IngotFormer"));

        // 統一擴充基底與手動覆寫優先序（覆寫 > 反射偵測 > 統一基底）
        assertEquals(1200, ModularModels.resolveAddonElectricEnergyPerSec(0, -1, 1.25, 1200));
        assertEquals(250, ModularModels.resolveAddonElectricEnergyPerSec(0, 100, 1.25, 1200));
        assertEquals(3000, ModularModels.resolveAddonElectricEnergyPerSec(3000, 100, 1.25, 1200));

        assertEquals(4, ModularModels.resolveAddonElectricDurationSeconds(0, -1, 1, 4));
        assertEquals(2, ModularModels.resolveAddonElectricDurationSeconds(0, -1, 2, 4));
        assertEquals(6, ModularModels.resolveAddonElectricDurationSeconds(6, 0, 10, 4));
    }

    @Test
    void blastFurnaceLavaBoostMathAndResourcePackShellVisibilityGuardWork() {
        // 岩漿助燃 1.5× 加速（向上取整，至少 1 秒）；純電維持 1.0×
        assertEquals(6, ModularModels.computeBlastFurnaceDuration(6, false));
        assertEquals(4, ModularModels.computeBlastFurnaceDuration(6, true));
        assertEquals(3, ModularModels.computeBlastFurnaceDuration(4, true));
        assertEquals(1, ModularModels.computeBlastFurnaceDuration(1, true));

        // 電弧高爐流體倉選配（0 個流體倉亦合法成機）
        assertNull(ModularModels.validateHatchRules(1, 1, 1, 1, 0, false, false));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId(ModularModels.BLAST_FURNACE_CONTROLLER_ID));

        // 材質包裝甲覆膜可見性：基岩版永遠不顯示（防紫黑）；Java 版需載入伺服器材質包或開啟 forceShowJava
        assertFalse(ModularModels.shouldShowResourcePackShell(false, true, false, true));
        assertFalse(ModularModels.shouldShowResourcePackShell(true, true, true, true));
        assertFalse(ModularModels.shouldShowResourcePackShell(true, false, false, false));
        assertTrue(ModularModels.shouldShowResourcePackShell(true, false, false, true));
        assertTrue(ModularModels.shouldShowResourcePackShell(true, true, false, false));
    }
}
