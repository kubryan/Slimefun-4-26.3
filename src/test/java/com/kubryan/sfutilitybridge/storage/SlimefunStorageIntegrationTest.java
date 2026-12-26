package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.storage.SlimefunStorageClassifier.SlimefunStorageKind;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SlimefunStorageIntegrationTest {

    @Test
    void classifiesAllFourSupportedSlimefunStorageEcosystemsAccurately() {
        // 1. 蓬鬆科技（FluffyMachines）大木桶
        assertEquals(SlimefunStorageKind.FLUFFY_BARREL, SlimefunStorageClassifier.classify(
                "BIGGEST_FLUFFY_BARREL", "FluffyMachines",
                "io.ncbpfluffybear.fluffymachines.items.Barrel",
                false, false, true, true, true, true, Set.of()
        ));

        // 2. 無盡擴充（InfinityExpansion）儲存單元
        assertEquals(SlimefunStorageKind.INFINITY_STORAGE, SlimefunStorageClassifier.classify(
                "INFINITY_STORAGE", "InfinityExpansion",
                "io.github.mooy1.infinityexpansion.items.storage.StorageUnit",
                false, false, true, true, true, true, Set.of()
        ));

        // 3. 網路（Networks）量子儲存
        assertEquals(SlimefunStorageKind.NETWORKS_QUANTUM, SlimefunStorageClassifier.classify(
                "NTW_QUANTUM_STORAGE_8", "Networks",
                "io.github.sefiraat.networks.slimefun.network.NetworkQuantumStorage",
                false, false, true, true, true, true, Set.of()
        ));

        // 4. SimpleStorage & Slimefun 純儲物多格箱
        assertEquals(SlimefunStorageKind.SLIMEFUN_MULTI_CHEST, SlimefunStorageClassifier.classify(
                "DIAMOND_CHEST", "SimpleStorage",
                "io.example.simplestorage.DiamondChest",
                false, false, true, true, true, true, Set.of()
        ));
        assertEquals(SlimefunStorageKind.SLIMEFUN_MULTI_CHEST, SlimefunStorageClassifier.classify(
                "CARGO_STORAGE_UNIT", "Slimefun",
                "io.github.thebusybiscuit.slimefun4.implementation.items.cargo.CargoStorageUnit",
                false, false, true, true, true, true, Set.of()
        ));
        // 服主自訂額外白名單多格箱
        assertEquals(SlimefunStorageKind.SLIMEFUN_MULTI_CHEST, SlimefunStorageClassifier.classify(
                "CUSTOM_VAULT_BOX", "CustomAddon",
                "com.example.CustomVaultBox",
                false, false, true, true, true, true, Set.of("CUSTOM_VAULT_BOX")
        ));
    }

    @Test
    void strictlyRejectsMachinesGeneratorsTrashCansAndSfuCustomBlocks() {
        // 垃圾桶絕不納入
        assertEquals(SlimefunStorageKind.NONE, SlimefunStorageClassifier.classify(
                "TRASH_CAN", "Slimefun",
                "io.github.thebusybiscuit.slimefun4.implementation.items.cargo.TrashCan",
                false, false, true, true, true, true, Set.of()
        ));
        // 能源機器絕不納入
        assertEquals(SlimefunStorageKind.NONE, SlimefunStorageClassifier.classify(
                "ELECTRIC_FURNACE_3", "Slimefun",
                "io.github.thebusybiscuit.slimefun4.implementation.items.electric.machines.ElectricFurnace",
                true, true, true, true, true, true, Set.of()
        ));
        // 配方加工機器絕不納入
        assertEquals(SlimefunStorageKind.NONE, SlimefunStorageClassifier.classify(
                "AUTO_CRAFTER", "FluffyMachines",
                "io.ncbpfluffybear.fluffymachines.machines.AutoCrafter",
                false, true, true, true, true, true, Set.of()
        ));
        // 本服自訂機台（SFU_*）絕不納入
        assertEquals(SlimefunStorageKind.NONE, SlimefunStorageClassifier.classify(
                "SFU_CRUSHING_MILL_CORE", "SFUtilityBridge",
                "com.kubryan.sfutilitybridge.crusher.CrushingMillSlimefunRegistry$CrushingCoreBlock",
                true, false, true, true, true, true, Set.of()
        ));
        // 關閉蓬鬆開關時停用蓬鬆桶
        assertEquals(SlimefunStorageKind.NONE, SlimefunStorageClassifier.classify(
                "SMALL_FLUFFY_BARREL", "FluffyMachines",
                "io.ncbpfluffybear.fluffymachines.items.Barrel",
                false, false, false, true, true, true, Set.of()
        ));
    }

    @Test
    void forcePreventVoidExcessAlwaysClampsToRemainingCapacity() {
        // 已存 1727980 / 1728000，試圖存入 64 個 -> 嚴格只允許存入 20 個，剩餘 44 個絕不送去虛空銷毀
        assertEquals(20, SlimefunStorageClassifier.computeSafeBulkInsertAmount(1_727_980L, 1_728_000L, 64));
        // 已滿或超容 -> 回傳 0，絕不吃物
        assertEquals(0, SlimefunStorageClassifier.computeSafeBulkInsertAmount(1_728_000L, 1_728_000L, 64));
        assertEquals(0, SlimefunStorageClassifier.computeSafeBulkInsertAmount(1_728_050L, 1_728_000L, 64));
        // 空間充裕（支援億級無盡／量子儲存）
        assertEquals(64, SlimefunStorageClassifier.computeSafeBulkInsertAmount(1_500_000_000L, 2_000_000_000L, 64));
    }

    @Test
    void intersectTransportSlotsKeepsOnlySharedSafeStorageSlots() {
        int[] insert = {0, 1, 2, 10, 11};
        int[] withdraw = {1, 2, 11, 16};
        assertArrayEquals(new int[]{1, 2, 11}, SlimefunStorageClassifier.intersectTransportSlots(insert, withdraw));
        assertEquals(0, SlimefunStorageClassifier.intersectTransportSlots(null, withdraw).length);
    }
}
