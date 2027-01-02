package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BlockPos;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorTheme;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.DetectMode;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.OpResult;
import com.kubryan.sfutilitybridge.database.DatabaseMigration;
import com.kubryan.sfutilitybridge.database.DatabaseProvider;
import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ConveyorRepositoryTest {

    @TempDir
    Path tempDir;

    private static Connection nonClosingProxy(Connection real) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> "close".equals(method.getName()) ? null : method.invoke(real, args)
        );
    }

    private static DatabaseProvider sqliteProvider(Connection realConn) {
        return new DatabaseProvider() {
            @Override public void initialize() {}
            @Override public Connection getConnection() { return nonClosingProxy(realConn); }
            @Override public DatabaseType getType() { return DatabaseType.SQLITE; }
            @Override public SqlDialect getDialect() { return new SqlDialect.SqliteDialect(); }
            @Override public boolean isAvailable() { return true; }
            @Override public boolean ping() { return true; }
            @Override public void shutdown() {}
        };
    }

    @Test
    void supportsMigrationV1CrudRelayJsonFanOutAndReloadOnSqlite() throws Exception {
        try (Connection realConn = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            DatabaseProvider provider = sqliteProvider(realConn);
            DatabaseMigration migration = ConveyorRepository.createMigrationV1();
            migration.migrate(new DatabaseMigration.MigrationContext(provider.getConnection(), provider.getDialect(), "sfub_"));

            File unusedYaml = tempDir.resolve("unused.yml").toFile();
            ConveyorRepository repo = new ConveyorRepository(Logger.getLogger("ConveyorRepoTest"), unusedYaml);
            repo.initializeWithDatabase(provider, "sfub_");
            assertTrue(repo.isUsingDatabase());

            UUID alice = UUID.randomUUID();
            BlockPos input = new BlockPos(10, 64, 20);
            BlockPos relay1 = new BlockPos(20, 64, 20);
            BlockPos relay2 = new BlockPos(20, 68, 24);
            BlockPos outA = new BlockPos(20, 68, 30);
            BlockPos outB = new BlockPos(30, 64, 20);

            // 1. 建立帶 2 個中繼點的輸送帶
            OpResult<ConveyorBelt> createdA = repo.createBelt(
                    alice, "world", input, outA, List.of(relay1, relay2), 5, 16, false);
            assertTrue(createdA.success());
            ConveyorBelt beltA = createdA.value();
            assertNotNull(beltA);

            // 2. 禁止相同 (input, output) 重複配對
            assertFalse(repo.createBelt(alice, "world", input, outA, List.of(), 5, 16, false).success());

            // 3. 允許 1 對多分流與共用中繼節點
            OpResult<ConveyorBelt> createdB = repo.createBelt(
                    alice, "world", input, outB, List.of(relay1), 5, 16, false);
            assertTrue(createdB.success());
            assertEquals(2, repo.findByEndpoint("world", 10, 64, 20).size());
            assertEquals(2, repo.findTouchingNode("world", 20, 64, 20).size());

            // 4. 更新主題、偵測模式與速度並重載驗證持久化
            ConveyorBelt updatedA = beltA
                    .withTheme(ConveyorTheme.COPPER_FACTORY)
                    .withDetectMode(DetectMode.SINGLE_SOURCE)
                    .withSpeed(5.5)
                    .withEnabled(false);
            assertTrue(repo.updateBelt(updatedA).success());

            ConveyorRepository reloaded = new ConveyorRepository(Logger.getLogger("ConveyorRepoReload"), unusedYaml);
            reloaded.initializeWithDatabase(provider, "sfub_");
            assertEquals(2, reloaded.getAllBelts().size());

            ConveyorBelt loadedA = reloaded.getById(beltA.id()).orElseThrow();
            assertEquals(ConveyorTheme.COPPER_FACTORY, loadedA.theme());
            assertEquals(DetectMode.SINGLE_SOURCE, loadedA.detectMode());
            assertEquals(5.5, loadedA.speedBlocksPerSec(), 1e-6);
            assertFalse(loadedA.enabled());
            assertEquals(List.of(relay1, relay2), loadedA.relayNodes());
            assertEquals(5, loadedA.cargoFrequency());

            // 5. 刪除驗證
            assertTrue(reloaded.deleteBelt(beltA.id()).isPresent());
            ConveyorRepository reloadedAfterDelete = new ConveyorRepository(Logger.getLogger("ConveyorRepoAfterDel"), unusedYaml);
            reloadedAfterDelete.initializeWithDatabase(provider, "sfub_");
            assertEquals(1, reloadedAfterDelete.getAllBelts().size());
        }
    }

    @Test
    void supportsYamlFallbackAndPerPlayerCap() {
        File yamlFile = tempDir.resolve("conveyors.yml").toFile();
        ConveyorRepository repo = new ConveyorRepository(Logger.getLogger("ConveyorYamlTest"), yamlFile);
        repo.initializeYamlOnly();
        assertFalse(repo.isUsingDatabase());

        UUID bob = UUID.randomUUID();
        assertTrue(repo.createBelt(bob, "world", new BlockPos(0, 64, 0), new BlockPos(5, 64, 0),
                List.of(new BlockPos(2, 64, 0)), 3, 1, false).success());
        // 達到 maxPerPlayer=1 拒絕
        assertFalse(repo.createBelt(bob, "world", new BlockPos(0, 64, 0), new BlockPos(6, 64, 0),
                List.of(), 3, 1, false).success());
        // bypass 豁免允許
        assertTrue(repo.createBelt(bob, "world", new BlockPos(0, 64, 0), new BlockPos(6, 64, 0),
                List.of(), 3, 1, true).success());

        assertTrue(yamlFile.exists());
        ConveyorRepository reloaded = new ConveyorRepository(Logger.getLogger("ConveyorYamlReload"), yamlFile);
        reloaded.initializeYamlOnly();
        assertEquals(2, reloaded.countByOwner(bob));
    }
}
