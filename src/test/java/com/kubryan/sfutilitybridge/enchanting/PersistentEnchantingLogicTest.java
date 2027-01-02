package com.kubryan.sfutilitybridge.enchanting;

import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.BlockKey;
import com.kubryan.sfutilitybridge.enchanting.PersistentEnchantingLogic.SessionLockTracker;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersistentEnchantingLogicTest {

    @Test
    void blockKeyEncodeDecodeHandlesCommasAndRejectsMalformed() {
        BlockKey key = new BlockKey("world_nether", -12, 70, 345);
        assertEquals(key, BlockKey.decode(key.encode()));

        BlockKey commaWorld = new BlockKey("my,world,2", 1, -60, 2);
        assertEquals(commaWorld, BlockKey.decode(commaWorld.encode()));

        assertNull(BlockKey.decode(null));
        assertNull(BlockKey.decode(""));
        assertNull(BlockKey.decode("world,1,2"));
        assertNull(BlockKey.decode("world,a,2,3"));
        assertNull(BlockKey.decode(",1,2,3"));
    }

    @Test
    void normalizesAndClampsLapisAmountStrictly() {
        assertEquals(32, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", false, false, 32, 64));
        assertEquals(64, PersistentEnchantingLogic.normalizeLapisAmount("lapis_lazuli", false, false, 99, 64));
        assertEquals(20, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", false, false, 45, 20));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", false, false, 0, 64));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", false, false, -5, 64));

        // 排除 Slimefun 物品、自訂 Meta 與非青金石材料
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", true, false, 32, 64));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_LAZULI", false, true, 32, 64));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("LAPIS_BLOCK", false, false, 32, 64));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount("DIAMOND", false, false, 32, 64));
        assertEquals(0, PersistentEnchantingLogic.normalizeLapisAmount(null, false, false, 32, 64));

        assertEquals(1, PersistentEnchantingLogic.clampMaxStoredLapis(0));
        assertEquals(64, PersistentEnchantingLogic.clampMaxStoredLapis(128));
    }

    @Test
    void sessionLockTrackerEnforcesSingleOccupancyAndCleanRelease() {
        SessionLockTracker tracker = new SessionLockTracker();
        BlockKey tableA = new BlockKey("world", 10, 64, 10);
        BlockKey tableB = new BlockKey("world", 20, 64, 20);
        UUID player1 = UUID.randomUUID();
        UUID player2 = UUID.randomUUID();

        // 首位玩家取得鎖
        var acq1 = tracker.tryAcquire(tableA, player1);
        assertTrue(acq1.acquired());
        assertNull(acq1.currentOwnerUuid());
        assertEquals(player1, tracker.getOwner(tableA));

        // 第二位玩家不得取得同一座附魔台
        var acq2Blocked = tracker.tryAcquire(tableA, player2);
        assertFalse(acq2Blocked.acquired());
        assertEquals(player1, acq2Blocked.currentOwnerUuid());

        // 首位玩家切至另一座附魔台時自動釋放舊座
        assertTrue(tracker.tryAcquire(tableB, player1).acquired());
        assertNull(tracker.getOwner(tableA));
        assertEquals(player1, tracker.getOwner(tableB));

        // 現在第二位玩家可安全取得 tableA
        assertTrue(tracker.tryAcquire(tableA, player2).acquired());
        assertEquals(tableA, tracker.releaseByPlayer(player2));
        assertNull(tracker.getOwner(tableA));
    }

    @Test
    void sqliteMigrationAndCrudOperateAtomicallyInMemory() throws Exception {
        try (Connection realConn = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            SqlDialect dialect = new SqlDialect.SqliteDialect();
            DatabaseMigration v1 = PersistentEnchantingRepository.migrationV1();
            assertEquals(PersistentEnchantingRepository.MODULE_ID, v1.moduleId());
            assertEquals(1, v1.version());

            // 執行 v1 遷移兩次驗證 CREATE TABLE IF NOT EXISTS 冪等
            DatabaseMigration.MigrationContext ctx = new DatabaseMigration.MigrationContext(realConn, dialect, "sfub_");
            v1.migrate(ctx);
            v1.migrate(ctx);

            String fullTable = "sfub_" + PersistentEnchantingRepository.TABLE_NAME;
            BlockKey k1 = new BlockKey("world", 100, 65, -200);
            BlockKey k2 = new BlockKey("world_nether", 5, 128, 9);

            // 新增與 Upsert 更新
            PersistentEnchantingRepository.upsertRow(realConn, dialect, fullTable, k1, 24, 1000L);
            PersistentEnchantingRepository.upsertRow(realConn, dialect, fullTable, k2, 64, 1001L);
            PersistentEnchantingRepository.upsertRow(realConn, dialect, fullTable, k1, 18, 2000L);

            Map<BlockKey, Integer> loaded = PersistentEnchantingRepository.loadAllRows(realConn, fullTable);
            assertEquals(2, loaded.size());
            assertEquals(18, loaded.get(k1));
            assertEquals(64, loaded.get(k2));

            // 原子刪除
            assertEquals(1, PersistentEnchantingRepository.deleteRow(realConn, fullTable, k1));
            assertEquals(0, PersistentEnchantingRepository.deleteRow(realConn, fullTable, k1));

            Map<BlockKey, Integer> afterDelete = PersistentEnchantingRepository.loadAllRows(realConn, fullTable);
            assertEquals(1, afterDelete.size());
            assertFalse(afterDelete.containsKey(k1));
            assertEquals(64, afterDelete.get(k2));
        }
    }
}
