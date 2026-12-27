package com.kubryan.sfutilitybridge.slimeae;

import com.kubryan.sfutilitybridge.modular.ModularHatchRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchSpec;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchTier;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SFUtilityBridge × SlimeAE 深度連動離線單元測試：
 * 覆蓋三款 ME 倉室解析與槽位規則、AE2 丟水催化批次計算、
 * SlimeAE 充能器／壓印器組裝線核心放行與未裝 SlimeAE 時零報錯降級。
 */
final class SlimeAEIntegrationTest {

    @Test
    void meHatchesResolveAndConfigureSlotsProperly() {
        HatchSpec meIn = ModularModels.resolveHatchSpec(ModularModels.ME_INPUT_HATCH_ID);
        assertNotNull(meIn);
        assertEquals(HatchKind.ME_INPUT_HATCH, meIn.kind());
        assertEquals(ModularModels.ME_INPUT_HATCH_ID, ModularModels.hatchIdOf(HatchKind.ME_INPUT_HATCH, HatchTier.T3));

        HatchSpec meOut = ModularModels.resolveHatchSpec(ModularModels.ME_OUTPUT_HATCH_ID);
        assertNotNull(meOut);
        assertEquals(HatchKind.ME_OUTPUT_HATCH, meOut.kind());
        assertEquals(ModularModels.ME_OUTPUT_HATCH_ID, ModularModels.hatchIdOf(HatchKind.ME_OUTPUT_HATCH, HatchTier.T3));

        HatchSpec mePat = ModularModels.resolveHatchSpec(ModularModels.ME_PATTERN_HATCH_ID);
        assertNotNull(mePat);
        assertEquals(HatchKind.ME_PATTERN_HATCH, mePat.kind());
        assertEquals(ModularModels.ME_PATTERN_HATCH_ID, ModularModels.hatchIdOf(HatchKind.ME_PATTERN_HATCH, HatchTier.T3));

        UUID owner = UUID.randomUUID();
        ModularHatchRecord inRec = new ModularHatchRecord("world", 0, 64, 0, HatchKind.ME_INPUT_HATCH, HatchTier.T3, owner, "A");
        ModularHatchRecord outRec = new ModularHatchRecord("world", 1, 64, 0, HatchKind.ME_OUTPUT_HATCH, HatchTier.T3, owner, "A");
        ModularHatchRecord patRec = new ModularHatchRecord("world", 2, 64, 0, HatchKind.ME_PATTERN_HATCH, HatchTier.T3, owner, "A");
        assertEquals(9, inRec.itemSlots().length);
        assertEquals(9, outRec.itemSlots().length);
        assertEquals(0, patRec.itemSlots().length, "ME 樣板倉使用 Slimefun 原生 BlockMenu 槽位");

        // 規則驗證：1 顆 ME 樣板倉（計為 1 進＋1 出）＋ 1 顆能源倉即滿足電弧高爐與組裝線
        assertNull(ModularModels.validateHatchRulesForMachine(MachineType.BLAST_FURNACE, 1, 1, 1, 0, 0, false));
        assertNull(ModularModels.validateHatchRulesForMachine(MachineType.ASSEMBLY_LINE, 1, 1, 1, 1, 0, false));
    }

    @Test
    void waterFluixCatalysisBatchMathIsAtomicAndLossless() {
        assertEquals(0, SlimeAECrystalGrowthManager.computeFluixWaterBatches(0, 5, 5));
        assertEquals(0, SlimeAECrystalGrowthManager.computeFluixWaterBatches(5, 0, 5));
        assertEquals(0, SlimeAECrystalGrowthManager.computeFluixWaterBatches(5, 5, 0));
        assertEquals(1, SlimeAECrystalGrowthManager.computeFluixWaterBatches(1, 1, 1));
        assertEquals(7, SlimeAECrystalGrowthManager.computeFluixWaterBatches(10, 7, 64));
        assertEquals(0, SlimeAECrystalGrowthManager.computeFluixWaterBatches(-1, 5, 5));
    }

    @Test
    void slimeAEChargerAndInscriberAreAllowedAssemblyCoresAndOfflineBridgeDegradesSafely() {
        assertTrue(ModularModels.isSafeElectricCoreCandidate(SlimeAEBridge.ID_ME_CHARGER, "me.ddggdd135.slimeae.core.slimefun.Charger"));
        assertTrue(ModularModels.isSafeElectricCoreCandidate(SlimeAEBridge.ID_ME_INSCRIBER, "me.ddggdd135.slimeae.core.slimefun.Inscriber"));

        // 離線環境無 Bukkit/SlimeAEPlugin 時應安全回傳 false / null 不拋例外
        assertFalse(SlimeAEBridge.isAvailable());
        assertNull(SlimeAEBridge.getNetworkHandleAt(null));
        assertNull(SlimeAEBridge.findAdjacentNetworkHandle(null));
        assertNull(SlimeAEBridge.resolveMeInterfaceEndpoint(null));
    }
}
