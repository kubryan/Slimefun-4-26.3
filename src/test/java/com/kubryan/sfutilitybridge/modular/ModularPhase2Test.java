package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import com.kubryan.sfutilitybridge.modular.ModularModels.SoulMobTier;
import com.kubryan.sfutilitybridge.modular.ModularPhase2Bridge.DropToken;
import com.kubryan.sfutilitybridge.modular.ModularPhase2Bridge.PlantProfile;
import com.kubryan.sfutilitybridge.modular.ModularPhase2Bridge.SoulCoreValidation;
import com.kubryan.sfutilitybridge.modular.ModularPhase2Bridge.WasherInputKind;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SFU 模塊化重工二期離線單元測試：
 * 覆蓋離心洗礦廠機率分布、直洗 2× 水電、無塵水培溫室多母株線性水電／骨粉加速、
 * 電磁靈魂模擬塔滿罐與刷怪籠驗證／Boss 封鎖／4 階電費／掉落表，以及三座新藍圖結構完整性。
 */
final class ModularPhase2Test {

    @Test
    void washerFaithfulProbabilitiesAndDirectGravelWash() {
        Random rng = new Random(20261227L);
        Map<String, Integer> dustCounts = new HashMap<>();
        int stoneChunks = 0;
        for (int i = 0; i < 900; i++) {
            List<DropToken> drops = ModularPhase2Bridge.rollWasherDrops(WasherInputKind.SIFTED_ORE, false, rng);
            assertEquals(2, drops.size(), "篩礦洗滌應必出 1 粉 + 1 石塊");
            dustCounts.merge(drops.get(0).slimefunId(), 1, Integer::sum);
            if ("STONE_CHUNK".equals(drops.get(1).slimefunId())) stoneChunks++;
        }
        assertEquals(900, stoneChunks);
        assertEquals(9, dustCounts.size(), "應均勻覆蓋全部 9 種 Slimefun 金屬粉");

        // 礫石標準模式應出 SIFTED_ORE，絕不直接出粉
        int siftedHits = 0;
        for (int i = 0; i < 500; i++) {
            List<DropToken> drops = ModularPhase2Bridge.rollWasherDrops(WasherInputKind.GRAVEL, false, rng);
            for (DropToken d : drops) {
                if ("SIFTED_ORE".equals(d.slimefunId())) siftedHits++;
                if (d.slimefunId() != null) {
                    assertFalse(ModularPhase2Bridge.NINE_SLIMEFUN_DUSTS.contains(d.slimefunId()));
                }
            }
        }
        assertTrue(siftedHits > 100 && siftedHits < 260, "礫石篩礦命中應符合約 35% 原版機率: " + siftedHits);

        // 礫石直洗模式：命中篩礦時直接轉為 粉 + 石塊，且收 2× 水電
        int directDustHits = 0;
        for (int i = 0; i < 500; i++) {
            List<DropToken> drops = ModularPhase2Bridge.rollWasherDrops(WasherInputKind.GRAVEL, true, rng);
            for (DropToken d : drops) {
                assertNotEquals("SIFTED_ORE", d.slimefunId());
                if (d.slimefunId() != null && ModularPhase2Bridge.NINE_SLIMEFUN_DUSTS.contains(d.slimefunId())) {
                    directDustHits++;
                }
            }
        }
        assertTrue(directDustHits > 100 && directDustHits < 260);
        assertEquals(240, ModularModels.computeWasherEnergyPerSec(120, true));
        assertEquals(120, ModularModels.computeWasherEnergyPerSec(120, false));
        assertEquals(400, ModularModels.computeWasherWaterMb(50, true, 4));
        assertEquals(200, ModularModels.computeWasherWaterMb(50, false, 4));

        // 地獄淘金盤應產出石英／金粒等
        int netherTotal = 0;
        for (int i = 0; i < 200; i++) {
            netherTotal += ModularPhase2Bridge.rollWasherDrops(WasherInputKind.SOUL_SAND_OR_SOIL, false, rng).size();
        }
        assertEquals(200, netherTotal);
    }

    @Test
    void greenhousePlantResolutionBoneMealAndWaterScaling() {
        PlantProfile wheat = ModularPhase2Bridge.resolveVanillaPlantProfile(Material.WHEAT_SEEDS);
        assertNotNull(wheat);
        assertEquals(Material.WHEAT, wheat.outputMaterial());
        assertEquals(10, wheat.durationSeconds());
        assertEquals(180, wheat.energyPerSec());

        // 禁止凋零玫瑰進溫室複製
        assertNull(ModularPhase2Bridge.resolveVanillaPlantProfile(Material.WITHER_ROSE));

        // 擴充植物辨識：ExoticGarden / SlimyTreeTaps
        PlantProfile mango = ModularPhase2Bridge.buildAddonPlantProfile("MANGO_SAPLING", "MANGO", "芒果", "ExoticGarden");
        assertNotNull(mango);
        assertEquals("ExoticGarden", mango.sourceAddon());
        assertFalse(mango.yieldsSapBonus());

        PlantProfile rubber = ModularPhase2Bridge.buildAddonPlantProfile("RUBBER_SAPLING", "RUBBER_SAPLING", "橡膠樹苗", "SlimyTreeTaps");
        assertNotNull(rubber);
        assertTrue(rubber.yieldsSapBonus(), "SlimyTreeTaps 橡膠樹苗應順產樹液");

        // 骨粉 1.5× 加速與多母株線性耗水
        assertEquals(7, ModularModels.computeGreenhouseDuration(10, true));
        assertEquals(10, ModularModels.computeGreenhouseDuration(10, false));
        assertEquals(5, ModularModels.computeGreenhouseDuration(7, true));
        assertEquals(400, ModularModels.computeGreenhouseWaterMb(100, 4, 1));
        assertEquals(1600, ModularModels.computeGreenhouseWaterMb(100, 4, 4));
    }

    @Test
    void soulSimulatorValidationTieringAndBossBanlist() {
        // 滿階 SoulJar 放行（Blaze = T3）
        SoulCoreValidation blazeJar = ModularPhase2Bridge.validateSoulCoreMetadata(
                "FILLED_BLAZE_SOUL_JAR", "SoulJars", Material.PLAYER_HEAD,
                "Soul Jar (Blaze)", List.of("Filled Soul Jar", "Killed Souls: 128 / 128"),
                null, null, 128, Set.of()
        );
        assertTrue(blazeJar.valid(), () -> "預期通過但失敗: " + blazeJar.errorMessage());
        assertEquals("BLAZE", blazeJar.profile().entityTypeName());
        assertEquals(SoulMobTier.T3_NETHER_END, blazeJar.profile().tier());
        assertEquals(780, blazeJar.profile().tier().baseEnergyPerSec());

        // 未集滿 SoulJar 拒絕
        SoulCoreValidation halfJar = ModularPhase2Bridge.validateSoulCoreMetadata(
                "SOUL_JAR", "SoulJars", Material.PLAYER_HEAD,
                "Soul Jar (Zombie)", List.of("Killed Souls: 12 / 128"),
                null, null, 12, Set.of()
        );
        assertFalse(halfJar.valid());

        // 破損刷怪籠拒絕
        SoulCoreValidation brokenSpawner = ModularPhase2Bridge.validateSoulCoreMetadata(
                "BROKEN_SPAWNER", "Slimefun", Material.SPAWNER,
                "破損刷怪籠 (殭屍)", List.of("Type: ZOMBIE"),
                "ZOMBIE", null, null, Set.of()
        );
        assertFalse(brokenSpawner.valid());

        // 修復／電動刷怪籠（凋零骷髏 = T4 1600 J/s）
        SoulCoreValidation witherSkel = ModularPhase2Bridge.validateSoulCoreMetadata(
                "REPAIRED_SPAWNER", "Slimefun", Material.SPAWNER,
                "強化刷怪籠 (凋零骷髏)", List.of("Type: WITHER_SKELETON"),
                "WITHER_SKELETON", null, null, Set.of()
        );
        assertTrue(witherSkel.valid());
        assertEquals(SoulMobTier.T4_ELITE, witherSkel.profile().tier());
        assertEquals(1600, witherSkel.profile().tier().baseEnergyPerSec());

        // 絕對禁止 Boss 與受保護生物
        for (String banned : List.of("WITHER", "ENDER_DRAGON", "WARDEN", "ELDER_GUARDIAN", "VILLAGER", "IRON_GOLEM")) {
            SoulCoreValidation res = ModularPhase2Bridge.validateSoulCoreMetadata(
                    "FILLED_" + banned + "_SOUL_JAR", "SoulJars", Material.PLAYER_HEAD,
                    "Soul Jar (" + banned + ")", List.of("Filled"),
                    null, banned, 128, Set.of()
            );
            assertFalse(res.valid(), "應封鎖 Boss／保護生物: " + banned);
        }

        // 自訂額外黑名單生效
        SoulCoreValidation customBan = ModularPhase2Bridge.validateSoulCoreMetadata(
                "REPAIRED_SPAWNER", "Slimefun", Material.SPAWNER,
                "Spawner (SHULKER)", List.of(), "SHULKER", null, null, Set.of("SHULKER")
        );
        assertFalse(customBan.valid());

        // 忠實掉落表 + 經驗瓶產出
        Random rng = new Random(42L);
        int blazeRods = 0;
        int xpBottles = 0;
        for (int i = 0; i < 300; i++) {
            for (DropToken tok : ModularPhase2Bridge.rollSoulSimulatorDrops("BLAZE", rng)) {
                if (tok.material() == Material.BLAZE_ROD) blazeRods += tok.amount();
                if (tok.material() == Material.EXPERIENCE_BOTTLE) xpBottles += tok.amount();
            }
        }
        assertTrue(blazeRods > 150);
        assertTrue(xpBottles > 50);
    }

    @Test
    void phase2HatchRulesAndBlueprintsAndExtraFlags() {
        // 離心洗礦廠：必備輸入＋輸出＋能源＋流體
        assertNotNull(ModularModels.validateHatchRulesForMachine(MachineType.ORE_WASHER, 1, 1, 1, 0, 0, false));
        assertNull(ModularModels.validateHatchRulesForMachine(MachineType.ORE_WASHER, 1, 1, 1, 0, 1, false));

        // 水培溫室：免輸入倉、必備輸出＋能源＋流體
        assertNull(ModularModels.validateHatchRulesForMachine(MachineType.HYDROPONIC_GREENHOUSE, 0, 1, 1, 0, 1, false));
        assertNotNull(ModularModels.validateHatchRulesForMachine(MachineType.HYDROPONIC_GREENHOUSE, 0, 1, 1, 0, 0, false));

        // 靈魂模擬塔：免輸入倉與流體倉、必備輸出＋能源
        assertNull(ModularModels.validateHatchRulesForMachine(MachineType.SOUL_SIMULATOR, 0, 1, 1, 1, 0, false));
        assertNotNull(ModularModels.validateHatchRulesForMachine(MachineType.SOUL_SIMULATOR, 0, 1, 0, 0, 0, false));

        // 藍圖結構驗證（5×5×4 與 5×5×5）
        assertEquals(4, ModularStructureScanner.buildWasherMultiblockStructure().getHeight());
        assertEquals(5, ModularStructureScanner.buildGreenhouseMultiblockStructure().getHeight());
        assertEquals(5, ModularStructureScanner.buildSoulSimulatorMultiblockStructure().getHeight());

        // ExtraFlags 序列化來回一致
        ModularMachineRecord rec = new ModularMachineRecord(
                "world", 10, 64, 20, MachineType.ORE_WASHER,
                ModularModels.MachineFacing.NORTH, UUID.randomUUID(), "Tester"
        );
        assertFalse(rec.isDirectGravelWash());
        rec.setDirectGravelWash(true);
        String enc = rec.encodeExtraFlags();
        rec.setDirectGravelWash(false);
        rec.decodeExtraFlags(enc);
        assertTrue(rec.isDirectGravelWash());
    }
}
