package com.kubryan.sfutilitybridge.storage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證無線／儲物終端高效提取與鎖定排序演算法之純邏輯正確性（零 Bukkit Registry 依賴）：
 * <ul>
 *     <li>O(N) {@link StorageNetworkManager#applyLockedDisplayOrderByKey} 與既有鎖定格位語意一致</li>
 *     <li>{@link StorageNetworkManager#extractFromEndpointsOrdered} 優先消耗提示端點且不重複造訪，不足時無縫回退</li>
 *     <li>{@link StorageNetworkManager#computeAdditionalNeededForBatchCraft} 與 {@link StorageNetworkManager#computeActualBatchCrafts} 精準守恆</li>
 * </ul>
 */
final class StorageTerminalPerformanceTest {

    private record DummyEntry(String id, long count) {
    }

    private static final class FakeEndpoint {
        final String name;
        final boolean bulk;
        int stock;
        final AtomicInteger visits = new AtomicInteger();

        FakeEndpoint(String name, boolean bulk, int stock) {
            this.name = name;
            this.bulk = bulk;
            this.stock = stock;
        }

        int take(int want) {
            visits.incrementAndGet();
            int got = Math.min(stock, want);
            stock -= got;
            return got;
        }
    }

    @Test
    void lockedDisplayOrderByKeyMatchesExpectedSemanticsAndScales() {
        List<String> lockedKeys = new ArrayList<>(List.of("IRON", "GOLD", "COPPER"));

        List<DummyEntry> afterWithdraw = List.of(
                new DummyEntry("GOLD", 120),
                new DummyEntry("COPPER", 100),
                new DummyEntry("IRON", 64)
        );
        List<DummyEntry> ordered = StorageNetworkManager.applyLockedDisplayOrderByKey(
                lockedKeys, afterWithdraw, DummyEntry::id);
        assertEquals(3, ordered.size());
        assertEquals("IRON", ordered.get(0).id());
        assertEquals(64L, ordered.get(0).count());
        assertEquals("GOLD", ordered.get(1).id());
        assertEquals("COPPER", ordered.get(2).id());

        // IRON 領空保留 null、新存入 DIAMOND 附加尾端
        List<DummyEntry> afterDepleteAndDeposit = List.of(
                new DummyEntry("GOLD", 120),
                new DummyEntry("COPPER", 100),
                new DummyEntry("DIAMOND", 16)
        );
        List<DummyEntry> ordered2 = StorageNetworkManager.applyLockedDisplayOrderByKey(
                lockedKeys, afterDepleteAndDeposit, DummyEntry::id);
        assertEquals(4, ordered2.size());
        assertNull(ordered2.get(0));
        assertEquals("GOLD", ordered2.get(1).id());
        assertEquals("COPPER", ordered2.get(2).id());
        assertEquals("DIAMOND", ordered2.get(3).id());
        assertEquals(List.of("IRON", "GOLD", "COPPER", "DIAMOND"), lockedKeys);

        // 大量品項（3,000 種）仍能於極短時間完成 O(N) 對應
        List<String> manyLocked = new ArrayList<>(3000);
        List<DummyEntry> manyFresh = new ArrayList<>(3000);
        for (int i = 0; i < 3000; i++) {
            String key = "ITEM_" + i;
            manyLocked.add(key);
            if (i != 1500) {
                manyFresh.add(new DummyEntry(key, 3000L - i));
            }
        }
        List<DummyEntry> manyOrdered = StorageNetworkManager.applyLockedDisplayOrderByKey(
                manyLocked, manyFresh, DummyEntry::id);
        assertEquals(3000, manyOrdered.size());
        assertNull(manyOrdered.get(1500));
        assertEquals("ITEM_0", manyOrdered.get(0).id());
        assertEquals("ITEM_2999", manyOrdered.get(2999).id());
    }

    @Test
    void indexedExtractionTouchesOnlyHintedEndpointsWhenSufficient() {
        List<FakeEndpoint> all = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            all.add(new FakeEndpoint("empty-chest-" + i, false, 0));
        }
        FakeEndpoint hintedChest = new FakeEndpoint("hinted-chest", false, 20);
        FakeEndpoint hintedBarrel = new FakeEndpoint("hinted-barrel", true, 1000);
        all.add(hintedChest);
        all.add(hintedBarrel);

        // 傳入重複提示亦應安全去重，且先抽普通箱 20 個、再抽大桶 44 個，絕不掃描其餘 100 個空箱
        int taken = StorageNetworkManager.extractFromEndpointsOrdered(
                all,
                List.of(hintedChest, hintedBarrel, hintedBarrel),
                64,
                ep -> ep.bulk,
                FakeEndpoint::take
        );

        assertEquals(64, taken);
        assertEquals(0, hintedChest.stock);
        assertEquals(956, hintedBarrel.stock);
        assertEquals(1, hintedChest.visits.get());
        assertEquals(1, hintedBarrel.visits.get());
        for (int i = 0; i < 100; i++) {
            assertEquals(0, all.get(i).visits.get(), "不應掃描無關空箱 #" + i);
        }
    }

    @Test
    void indexedExtractionFallsBackCleanlyWithoutRevisitingHintedEndpoints() {
        FakeEndpoint fallbackChest = new FakeEndpoint("fallback-chest", false, 50);
        FakeEndpoint hintedChest = new FakeEndpoint("hinted-chest", false, 10);
        FakeEndpoint fallbackBarrel = new FakeEndpoint("fallback-barrel", true, 200);
        List<FakeEndpoint> all = List.of(fallbackChest, hintedChest, fallbackBarrel);

        int taken = StorageNetworkManager.extractFromEndpointsOrdered(
                all,
                List.of(hintedChest),
                64,
                ep -> ep.bulk,
                FakeEndpoint::take
        );

        assertEquals(64, taken);
        assertEquals(0, hintedChest.stock);
        assertEquals(0, fallbackChest.stock);
        assertEquals(196, fallbackBarrel.stock);
        assertEquals(1, hintedChest.visits.get(), "提示端點不得被重複提取");
        assertEquals(1, fallbackChest.visits.get());
        assertEquals(1, fallbackBarrel.visits.get());
    }

    @Test
    void batchCraftPlanComputesExactAdditionalNeedAndActualCrafts() {
        // 熔爐配方：8 鵝卵石 -> 1 熔爐；合成格每格 1 個（共 8 個），欲合成 64 個
        Map<String, Integer> perCraft = Map.of("COBBLESTONE", 8);
        Map<String, Integer> inGrid = Map.of("COBBLESTONE", 8);

        Map<String, Integer> extraNeeded = StorageNetworkManager.computeAdditionalNeededForBatchCraft(
                64, perCraft, inGrid);
        assertEquals(Map.of("COBBLESTONE", 504), extraNeeded);

        // 網路足量時完成全部 64 次
        assertEquals(64, StorageNetworkManager.computeActualBatchCrafts(
                64, perCraft, inGrid, Map.of("COBBLESTONE", 504)));

        // 網路僅剩 100 個時：(8 + 100) / 8 = 13 次（剩餘 4 個歸還）
        assertEquals(13, StorageNetworkManager.computeActualBatchCrafts(
                64, perCraft, inGrid, Map.of("COBBLESTONE", 100)));

        // 多材料瓶頸（鐵錠充裕、木棍不足）
        Map<String, Integer> torchPerCraft = Map.of("COAL", 1, "STICK", 1);
        Map<String, Integer> torchGrid = Map.of("COAL", 1, "STICK", 1);
        assertEquals(11, StorageNetworkManager.computeActualBatchCrafts(
                16, torchPerCraft, torchGrid, Map.of("COAL", 15, "STICK", 10)));
    }
}
