package com.kubryan.sfutilitybridge.storage;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證儲物終端／無線終端「開啟期間鎖定格位順序＋預設不自動排序」純邏輯行為（零 Bukkit Registry 依賴）。
 */
final class StorageTerminalLockedOrderTest {

    private record DummyEntry(String id, long count) {
    }

    @Test
    void sortModeStartsWithNoneAndCyclesAllModes() {
        assertEquals(StorageNetworkManager.SortMode.NONE, StorageNetworkManager.SortMode.values()[0]);
        assertEquals(StorageNetworkManager.SortMode.COUNT_DESC, StorageNetworkManager.SortMode.NONE.next());
        assertEquals(StorageNetworkManager.SortMode.COUNT_ASC, StorageNetworkManager.SortMode.COUNT_DESC.next());
        assertEquals(StorageNetworkManager.SortMode.NAME_ASC, StorageNetworkManager.SortMode.COUNT_ASC.next());
        assertEquals(StorageNetworkManager.SortMode.NONE, StorageNetworkManager.SortMode.NAME_ASC.next());

        // 驗證 PDC 持久化字串還原與無效值安全退回預設
        assertEquals(StorageNetworkManager.SortMode.COUNT_DESC, StorageNetworkManager.SortMode.fromStoredName("COUNT_DESC"));
        assertEquals(StorageNetworkManager.SortMode.NAME_ASC, StorageNetworkManager.SortMode.fromStoredName(" name_asc "));
        assertEquals(StorageNetworkManager.SortMode.NONE, StorageNetworkManager.SortMode.fromStoredName(null));
        assertEquals(StorageNetworkManager.SortMode.NONE, StorageNetworkManager.SortMode.fromStoredName("UNKNOWN"));

        assertEquals(StorageNetworkManager.WithdrawMode.HALF, StorageNetworkManager.WithdrawMode.fromStoredName("HALF"));
        assertEquals(StorageNetworkManager.WithdrawMode.STACK, StorageNetworkManager.WithdrawMode.fromStoredName("INVALID"));
    }

    @Test
    void lockedDisplayOrderPreventsJumpingWhenCountsDropOrDeplete() {
        List<String> lockedKeys = new ArrayList<>(List.of("IRON", "GOLD", "COPPER"));

        // 玩家從 IRON 領走兩組（數量從 192 降到 64，低於 GOLD=120 與 COPPER=100）
        // 必須維持 IRON 在 index 0，絕不因數量變少而跳去後面！
        List<DummyEntry> afterWithdraw = List.of(
                new DummyEntry("GOLD", 120),
                new DummyEntry("COPPER", 100),
                new DummyEntry("IRON", 64)
        );
        List<DummyEntry> ordered = StorageNetworkManager.applyLockedDisplayOrder(
                lockedKeys, afterWithdraw, DummyEntry::id, Objects::equals);
        assertEquals(3, ordered.size());
        assertEquals("IRON", ordered.get(0).id());
        assertEquals(64L, ordered.get(0).count());
        assertEquals("GOLD", ordered.get(1).id());
        assertEquals("COPPER", ordered.get(2).id());

        // 玩家把 IRON 領空歸零，且新存入 DIAMOND：
        // index 0 留空（null）不把 GOLD 左移到游標底下，新品 DIAMOND 附在尾端 index 3
        List<DummyEntry> afterDepleteAndDeposit = List.of(
                new DummyEntry("GOLD", 120),
                new DummyEntry("COPPER", 100),
                new DummyEntry("DIAMOND", 16)
        );
        List<DummyEntry> ordered2 = StorageNetworkManager.applyLockedDisplayOrder(
                lockedKeys, afterDepleteAndDeposit, DummyEntry::id, Objects::equals);
        assertEquals(4, ordered2.size());
        assertNull(ordered2.get(0));
        assertEquals("GOLD", ordered2.get(1).id());
        assertEquals("COPPER", ordered2.get(2).id());
        assertEquals("DIAMOND", ordered2.get(3).id());
        assertEquals(List.of("IRON", "GOLD", "COPPER", "DIAMOND"), lockedKeys);
    }
}
