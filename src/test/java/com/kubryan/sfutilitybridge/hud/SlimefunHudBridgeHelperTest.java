package com.kubryan.sfutilitybridge.hud;

import com.kubryan.sfutilitybridge.hud.SlimefunHudBridgeHelper.GeoResourceEntry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SlimefunHudBridgeHelperTest {

    @Test
    void formatsDynamicGeoResourcesAcrossVanillaAndAddonBiomes() {
        // 終界不再硬編碼為「無地理資源」，可動態呈現 TranscEndence / SlimefunWarfare 註冊資源
        String endSummary = SlimefunHudBridgeHelper.formatSidebarGeoSummary(List.of(
                new GeoResourceEntry("void_bit", "Void Bit", 6),
                new GeoResourceEntry("ender_essence", "§5終界精華", 14)
        ), 2);
        assertEquals("終界精華 / 虛空碎片", endSummary);

        // 超過 2 種資源時按產量降序截斷並顯示 +N，避免側邊欄過寬
        String crowded = SlimefunHudBridgeHelper.formatSidebarGeoSummary(List.of(
                new GeoResourceEntry("oil", "Oil", 40),
                new GeoResourceEntry("salt", "Salt", 25),
                new GeoResourceEntry("uranium", "Uranium", 10),
                new GeoResourceEntry("monazite", "Monazite", 8)
        ), 2);
        assertEquals("石油 / 海鹽 +2", crowded);

        // 空清單回傳「無地理資源」
        assertEquals("無地理資源", SlimefunHudBridgeHelper.formatSidebarGeoSummary(List.of(), 2));
    }

    @Test
    void formatsBulkStorageAndMultiChestHudSuffixesCleanly() {
        String emptyBarrel = SlimefunHudBridgeHelper.formatBulkStorageHudSuffix("蓬鬆木桶", null, 0L, 51_200L);
        assertTrue(emptyBarrel.contains("蓬鬆木桶"));
        assertTrue(emptyBarrel.contains("空桶"));
        assertTrue(emptyBarrel.contains("51.2K"));

        String filledQuantum = SlimefunHudBridgeHelper.formatBulkStorageHudSuffix(
                "網路量子儲存", "原石", 1_500_000L, 2_000_000_000L);
        assertTrue(filledQuantum.contains("網路量子儲存"));
        assertTrue(filledQuantum.contains("原石"));
        assertTrue(filledQuantum.contains("1.50M"));
        assertTrue(filledQuantum.contains("2.00B"));

        String chest = SlimefunHudBridgeHelper.formatMultiChestHudSuffix("黏液多格箱", 12, 27, 4_200L);
        assertTrue(chest.contains("12&7/27"));
        assertTrue(chest.contains("4,200 件"));
    }

    @Test
    void identifiesElectricSpawnersAndTranslatesMobNames() {
        assertTrue(SlimefunHudBridgeHelper.isElectricSpawnerItem("ELECTRIC_SPAWNER_ZOMBIE", "me.mrCookieSlime.ElectricSpawners.ElectricSpawner"));
        assertTrue(SlimefunHudBridgeHelper.isElectricSpawnerItem("POWERED_SPAWNER", "com.example.PoweredSpawner"));
        assertFalse(SlimefunHudBridgeHelper.isElectricSpawnerItem("ELECTRIC_FURNACE", "io.github.ElectricFurnace"));

        assertEquals("殭屍", SlimefunHudBridgeHelper.extractElectricSpawnerMobLabel("ELECTRIC_SPAWNER_ZOMBIE"));
        assertEquals("凋零骷髏", SlimefunHudBridgeHelper.extractElectricSpawnerMobLabel("ELECTRIC_SPAWNER_WITHER_SKELETON_2"));
        assertEquals("Allay", SlimefunHudBridgeHelper.extractElectricSpawnerMobLabel("ELECTRIC_SPAWNER_ALLAY"));
    }

    @Test
    void recognizesAllSfuDedicatedMachinesForHudPriority() {
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_FLUX_PLUG"));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_FLUX_POINT"));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_SOUL_FORGE_CORE"));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_CRUSHING_MILL_CORE"));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_KINETIC_WINDMILL"));
        assertTrue(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("SFU_CHUNK_DESTROYER_T1"));
        assertFalse(SlimefunHudBridgeHelper.isSfuDedicatedMachineId("ELECTRIC_FURNACE_3"));
    }
}
