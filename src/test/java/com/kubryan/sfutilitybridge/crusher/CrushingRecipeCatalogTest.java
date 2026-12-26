package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMode;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.CompressedTier;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.DynamicAddonRecipe;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.OutputToken;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.RepackEntry;
import com.kubryan.sfutilitybridge.crusher.CrushingRecipeCatalog.ResolvedCrush;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

class CrushingRecipeCatalogTest {

    @Test
    void repositoryModuleIdIsValidSqlIdentifier() {
        assertDoesNotThrow(() -> SqlDialect.validateIdentifier(CrushingMillRepository.MODULE_ID));
    }

    @Test
    void singleStageVsPipelineAndStoneChunkParity() {
        // 1A: 單步模式走 圓石 -> 礫石 -> 篩礦 -> 九大礦粉 + STONE_CHUNK
        ResolvedCrush cobbleSingle = CrushingRecipeCatalog.resolveRecipe(null, Material.COBBLESTONE, CrushingMode.SINGLE_STAGE, Map.of(), Map.of());
        assertNotNull(cobbleSingle);
        assertEquals(Material.GRAVEL, cobbleSingle.outputs().getFirst().vanillaMaterial());

        ResolvedCrush gravelSingle = CrushingRecipeCatalog.resolveRecipe(null, Material.GRAVEL, CrushingMode.SINGLE_STAGE, Map.of(), Map.of());
        assertNotNull(gravelSingle);
        assertEquals("SIFTED_ORE", gravelSingle.outputs().getFirst().slimefunId());

        ResolvedCrush sifted = CrushingRecipeCatalog.resolveRecipe("SIFTED_ORE", Material.GUNPOWDER, CrushingMode.SINGLE_STAGE, Map.of(), Map.of());
        assertNotNull(sifted);
        assertTrue(sifted.randomNineMetalDust());
        assertTrue(sifted.emitStoneChunk());

        // 一條龍模式：圓石直接出九大金屬礦粉＋STONE_CHUNK
        ResolvedCrush cobblePipe = CrushingRecipeCatalog.resolveRecipe(null, Material.COBBLESTONE, CrushingMode.ORE_PIPELINE, Map.of(), Map.of());
        assertNotNull(cobblePipe);
        assertTrue(cobblePipe.randomNineMetalDust());
        assertTrue(cobblePipe.emitStoneChunk());

        List<OutputToken> rolled = CrushingRecipeCatalog.rollOutputsForSingleUnit(
                cobblePipe, false, false, Map.of(), ThreadLocalRandom.current());
        assertEquals(2, rolled.size());
        assertTrue(CrushingRecipeCatalog.NINE_SLIMEFUN_DUSTS.contains(rolled.get(0).slimefunId()));
        assertEquals(CrushingRecipeCatalog.SF_STONE_CHUNK, rolled.get(1).slimefunId());
    }

    @Test
    void respectsVanillaSlimefunOreRatesAndSmelterGold4KCopperIngot() {
        // 2: 尊重黏液科技原版倍率：*_ORE = 2x, RAW_* = 1x
        ResolvedCrush ironOre = CrushingRecipeCatalog.resolveRecipe(null, Material.IRON_ORE, CrushingMode.SINGLE_STAGE, Map.of(), Map.of());
        assertNotNull(ironOre);
        assertEquals(2, ironOre.outputs().getFirst().amount());
        assertEquals("IRON_DUST", ironOre.outputs().getFirst().slimefunId());

        ResolvedCrush rawIron = CrushingRecipeCatalog.resolveRecipe(null, Material.RAW_IRON, CrushingMode.SINGLE_STAGE, Map.of(), Map.of());
        assertNotNull(rawIron);
        assertEquals(1, rawIron.outputs().getFirst().amount());

        // 3A: 高溫電弧燒結貼合 Slimefun 冶煉爐：鐵->原版鐵錠、金->GOLD_4K、銅->SF COPPER_INGOT
        OutputToken ironIngot = CrushingRecipeCatalog.resolveSmeltedIngot(OutputToken.slimefun("IRON_DUST", 2), Map.of());
        assertNotNull(ironIngot);
        assertNull(ironIngot.slimefunId());
        assertEquals(Material.IRON_INGOT, ironIngot.vanillaMaterial());
        assertEquals(2, ironIngot.amount());

        OutputToken gold4k = CrushingRecipeCatalog.resolveSmeltedIngot(OutputToken.slimefun("GOLD_DUST", 2), Map.of());
        assertNotNull(gold4k);
        assertEquals("GOLD_4K", gold4k.slimefunId());
        assertEquals(2, gold4k.amount());

        OutputToken sfCopper = CrushingRecipeCatalog.resolveSmeltedIngot(OutputToken.slimefun("COPPER_DUST", 2), Map.of());
        assertNotNull(sfCopper);
        assertEquals("COPPER_INGOT", sfCopper.slimefunId());
    }

    @Test
    void dynamicAddonBridgeAntiCycleAndFortuneWhitelistProtection() {
        List<DynamicAddonRecipe> raw = List.of(
                // 正常 SlimefunOreChunks 礦塊配方（允許磁力暴擊）
                new DynamicAddonRecipe("SF:IRON_ORE_CHUNK", 1, OutputToken.slimefun("IRON_DUST", 2), "SlimefunOreChunks", false, true),
                // 正常 Galactifun 太空礦（嚴格 1:1 不開放暴擊）
                new DynamicAddonRecipe("SF:LUNAR_ORE", 1, OutputToken.slimefun("LUNAR_DUST", 1), "Galactifun", false, false),
                // 惡意雙向循環配方 A <-> B（必須被斬斷防刷物）
                new DynamicAddonRecipe("SF:CYCLE_A", 1, OutputToken.slimefun("CYCLE_B", 1), "TestAddon", false, false),
                new DynamicAddonRecipe("SF:CYCLE_B", 1, OutputToken.slimefun("CYCLE_A", 1), "TestAddon", false, false),
                // 黑名單項目
                new DynamicAddonRecipe("SF:BANNED_ORE", 1, OutputToken.slimefun("BANNED_DUST", 1), "TestAddon", false, false),
                // 試圖覆蓋原版 GRAVEL -> DIRT（必須被核心礦業主線保護擋下）
                new DynamicAddonRecipe("VANILLA:GRAVEL", 1, OutputToken.vanilla(Material.DIRT, 1), "Slimefun", true, false)
        );

        Map<String, DynamicAddonRecipe> safe = CrushingRecipeCatalog.filterSafeDynamicRecipes(raw, Set.of("BANNED_ORE"));
        assertTrue(safe.containsKey("SF:IRON_ORE_CHUNK"));
        assertTrue(safe.containsKey("SF:LUNAR_ORE"));
        assertFalse(safe.containsKey("SF:CYCLE_A"), "雙向循環配方必須被攔截");
        assertFalse(safe.containsKey("SF:CYCLE_B"), "雙向循環配方必須被攔截");
        assertFalse(safe.containsKey("SF:BANNED_ORE"), "黑名單配方必須被攔截");
        assertFalse(safe.containsKey("VANILLA:GRAVEL"), "不可覆蓋核心礫石->篩礦主線");

        assertTrue(CrushingRecipeCatalog.isAddonFortuneEligible("SlimefunOreChunks", "TIN_ORE_CHUNK"));
        assertFalse(CrushingRecipeCatalog.isAddonFortuneEligible("Galactifun", "LUNAR_ORE"));
        assertFalse(CrushingRecipeCatalog.isAddonFortuneEligible("InfinityExpansion", "MAGSTEEL"));
    }

    @Test
    void compressedCobblestoneGreedyRepackIs100PercentLossless() {
        List<CompressedTier> tiers = List.of(
                new CompressedTier("COMPRESSED_COBBLESTONE_1", 9),
                new CompressedTier("COMPRESSED_COBBLESTONE_2", 81),
                new CompressedTier("COMPRESSED_COBBLESTONE_3", 729),
                new CompressedTier("COMPRESSED_COBBLESTONE_4", 6561)
        );

        // 729 + 2*81 + 3*9 + 5 = 923
        List<RepackEntry> repacked = CrushingRecipeCatalog.repackCompressedQueue(923L, tiers);
        assertEquals(4, repacked.size());
        assertEquals("COMPRESSED_COBBLESTONE_3", repacked.get(0).slimefunId());
        assertEquals(1, repacked.get(0).count());
        assertEquals("COMPRESSED_COBBLESTONE_2", repacked.get(1).slimefunId());
        assertEquals(2, repacked.get(1).count());
        assertEquals("COMPRESSED_COBBLESTONE_1", repacked.get(2).slimefunId());
        assertEquals(3, repacked.get(2).count());
        assertEquals(Material.COBBLESTONE, repacked.get(3).vanillaMaterial());
        assertEquals(5, repacked.get(3).count());

        // 驗證無壓縮階級時全部安全退回普通圓石
        List<RepackEntry> plain = CrushingRecipeCatalog.repackCompressedQueue(100L, List.of());
        assertEquals(1, plain.size());
        assertEquals(Material.COBBLESTONE, plain.getFirst().vanillaMaterial());
        assertEquals(100, plain.getFirst().count());
    }

    @Test
    void energyAndBatchAndIdleSpinMath() {
        assertEquals(4, CrushingRecipeCatalog.computeBatchSize(false));
        assertEquals(12, CrushingRecipeCatalog.computeBatchSize(true));

        assertEquals(48, CrushingRecipeCatalog.computeEnergyPerUnit(CrushingMode.SINGLE_STAGE, false, false, false, 1.0));
        assertEquals(120, CrushingRecipeCatalog.computeEnergyPerUnit(CrushingMode.ORE_PIPELINE, false, false, false, 1.0));
        // 一條龍 + 超頻(2.0) + 燒結(1.4) = 336 J/單位
        assertEquals(336, CrushingRecipeCatalog.computeEnergyPerUnit(CrushingMode.ORE_PIPELINE, true, false, true, 1.0));

        // 視覺角速度：斷電靜止 < 待命空轉 < 正常粉碎 < 超頻粉碎
        float stopped = CrushingRecipeCatalog.computeAngularStepRadPer2Ticks(false, false, false);
        float idle = CrushingRecipeCatalog.computeAngularStepRadPer2Ticks(false, true, false);
        float active = CrushingRecipeCatalog.computeAngularStepRadPer2Ticks(true, true, false);
        float overclock = CrushingRecipeCatalog.computeAngularStepRadPer2Ticks(true, true, true);
        assertEquals(0.0f, stopped);
        assertTrue(idle > 0.0f && idle < active && active < overclock);
    }
}
