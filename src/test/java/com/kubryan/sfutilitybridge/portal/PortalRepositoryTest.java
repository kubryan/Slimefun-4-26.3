package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseProvider;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.portal.PortalModels.BindTransition;
import com.kubryan.sfutilitybridge.portal.PortalModels.OpResult;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class PortalRepositoryTest {

    @TempDir
    Path tempDir;

    private static Connection nonClosingProxy(Connection real) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    return method.invoke(real, args);
                }
        );
    }

    private static DatabaseProvider sqliteProvider(Connection realConn) {
        return new DatabaseProvider() {
            @Override
            public void initialize() {}

            @Override
            public Connection getConnection() { return nonClosingProxy(realConn); }

            @Override
            public DatabaseType getType() { return DatabaseType.SQLITE; }

            @Override
            public SqlDialect getDialect() { return new SqlDialect.SqliteDialect(); }

            @Override
            public boolean isAvailable() { return true; }

            @Override
            public boolean ping() { return true; }

            @Override
            public void shutdown() {}
        };
    }

    @Test
    void enforcesVisibilityIsolationTwoNodeLimitCascadeAndReloadOnSqlite() throws Exception {
        try (Connection realConn = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            DatabaseProvider provider = sqliteProvider(realConn);
            DatabaseMigration migration = PortalRepository.createMigrationV1();
            migration.migrate(new DatabaseMigration.MigrationContext(provider.getConnection(), provider.getDialect(), "sfub_"));

            File unusedYaml = tempDir.resolve("unused.yml").toFile();
            PortalRepository repo = new PortalRepository(Logger.getLogger("PortalTest"), unusedYaml);
            repo.initializeWithDatabase(provider, "sfub_");
            assertTrue(repo.isUsingDatabase());

            UUID alice = UUID.randomUUID();
            UUID bob = UUID.randomUUID();
            UUID carol = UUID.randomUUID();

            // 1. PRIVATE 與 TRUSTED 允許不同玩家使用相同名稱，PUBLIC 全服唯一（不分大小寫）
            PortalFrequency alicePriv = repo.createFrequency(alice, "Base", PortalVisibility.PRIVATE, PortalColor.CYAN, 10).value();
            PortalFrequency bobPriv = repo.createFrequency(bob, "Base", PortalVisibility.PRIVATE, PortalColor.RED, 10).value();
            assertNotNull(alicePriv);
            assertNotNull(bobPriv);
            assertFalse(repo.createFrequency(alice, "base", PortalVisibility.PRIVATE, PortalColor.BLUE, 10).success());

            assertTrue(repo.createFrequency(alice, "Market", PortalVisibility.PUBLIC, PortalColor.LIME, 10).success());
            assertFalse(repo.createFrequency(bob, "market", PortalVisibility.PUBLIC, PortalColor.YELLOW, 10).success());

            PortalFrequency aliceTrusted = repo.createFrequency(alice, "Guild", PortalVisibility.TRUSTED, PortalColor.PURPLE, 10).value();
            assertNotNull(aliceTrusted);
            assertTrue(repo.addTrusted(aliceTrusted.id(), alice, false, bob, 15).success());

            // 2. 三層可見性查詢隔離
            assertEquals(1, repo.listVisibleFrequencies(carol, false).size()); // 僅 Market
            assertEquals(3, repo.listVisibleFrequencies(bob, false).size());   // Bob's Base + Guild + Market
            assertEquals(3, repo.listVisibleFrequencies(alice, false).size()); // Alice Base + Guild + Market
            assertEquals(4, repo.listVisibleFrequencies(carol, true).size());  // 管理員可見全部

            // 3. 2/2 雙向配對與第 3 座門滿額拒絕
            PortalNode n1 = repo.upsertNode("world", 0, 64, 0, PortalAxis.X, 2, 3, alice);
            PortalNode n2 = repo.upsertNode("world_nether", 10, 64, 10, PortalAxis.Z, 2, 3, bob);
            PortalNode n3 = repo.upsertNode("world_the_end", 20, 64, 20, PortalAxis.X, 3, 4, carol);

            OpResult<BindTransition> b1 = repo.bindNodeToFrequency(n1.id(), aliceTrusted.id(), alice, false);
            assertTrue(b1.success());
            assertEquals(1, b1.value().newLinkedCount());
            assertFalse(b1.value().isNowPaired());

            // Carol 非信任好友，拒絕接入 TRUSTED
            assertFalse(repo.bindNodeToFrequency(n3.id(), aliceTrusted.id(), carol, false).success());

            // Bob 在信任名單內，成功配對為 2/2
            OpResult<BindTransition> b2 = repo.bindNodeToFrequency(n2.id(), aliceTrusted.id(), bob, false);
            assertTrue(b2.success());
            assertTrue(b2.value().isNowPaired());
            assertEquals(n1.id(), b2.value().newPeerNode().id());

            // 第 3 座門即使管理員也必須受 2/2 上限拒絕
            assertFalse(repo.bindNodeToFrequency(n3.id(), aliceTrusted.id(), carol, true).success());

            // 4. 更換 16 色並從資料庫重新載入確認持久化
            assertFalse(repo.updateColor(aliceTrusted.id(), bob, false, PortalColor.ORANGE).success());
            assertTrue(repo.updateColor(aliceTrusted.id(), alice, false, PortalColor.ORANGE).success());

            PortalRepository reloaded = new PortalRepository(Logger.getLogger("PortalTestReload"), unusedYaml);
            reloaded.initializeWithDatabase(provider, "sfub_");
            assertEquals(PortalColor.ORANGE, reloaded.getFrequency(aliceTrusted.id()).orElseThrow().color());
            assertEquals(2, reloaded.getNodesByFrequency(aliceTrusted.id()).size());
            assertTrue(reloaded.getFrequency(aliceTrusted.id()).orElseThrow().trustedUuids().contains(bob));

            // 5. 拆除 n2 應將頻率降回 1/2 並回傳受影響對端 n1
            Optional<PortalNode> affectedPeer = reloaded.removeNode(n2.id());
            assertTrue(affectedPeer.isPresent());
            assertEquals(n1.id(), affectedPeer.get().id());
            assertEquals(1, reloaded.getNodesByFrequency(aliceTrusted.id()).size());

            // 6. 刪除頻率會級聯清除信任名單並解除 n1 綁定
            OpResult<List<PortalNode>> del = reloaded.deleteFrequency(aliceTrusted.id(), alice, false);
            assertTrue(del.success());
            assertEquals(1, del.value().size());
            assertFalse(reloaded.getNodeById(n1.id()).orElseThrow().isBound());
            assertTrue(reloaded.getFrequency(aliceTrusted.id()).isEmpty());
        }
    }

    @Test
    void supportsYamlFallbackAndMaxPerPlayerLimit() {
        File yamlFile = tempDir.resolve("portals.yml").toFile();
        PortalRepository repo = new PortalRepository(Logger.getLogger("PortalYamlTest"), yamlFile);
        repo.initializeYamlOnly();
        assertFalse(repo.isUsingDatabase());

        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();

        PortalFrequency f1 = repo.createFrequency(alice, "One", PortalVisibility.TRUSTED, PortalColor.PINK, 2).value();
        assertNotNull(f1);
        assertTrue(repo.createFrequency(alice, "Two", PortalVisibility.PRIVATE, PortalColor.BLUE, 2).success());
        assertFalse(repo.createFrequency(alice, "Three", PortalVisibility.PRIVATE, PortalColor.GREEN, 2).success());

        assertTrue(repo.addTrusted(f1.id(), alice, false, bob, 5).success());
        PortalNode node = repo.upsertNode("world", 5, 70, 5, PortalAxis.X, 4, 4, alice);
        assertTrue(repo.bindNodeToFrequency(node.id(), f1.id(), alice, false).success());

        assertTrue(yamlFile.exists());

        PortalRepository reloaded = new PortalRepository(Logger.getLogger("PortalYamlReload"), yamlFile);
        reloaded.initializeYamlOnly();
        assertEquals(2, reloaded.listVisibleFrequencies(alice, false).size());
        assertTrue(reloaded.getFrequency(f1.id()).orElseThrow().trustedUuids().contains(bob));
        assertEquals(f1.id(), reloaded.getNodeByPos("world", 5, 70, 5).orElseThrow().frequencyId());
    }
}
