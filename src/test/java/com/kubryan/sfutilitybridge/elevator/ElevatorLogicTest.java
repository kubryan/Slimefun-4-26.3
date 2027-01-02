package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.database.DatabaseType;
import com.kubryan.sfutilitybridge.database.SqlDialect;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.AccessMode;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.DoorFacing;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.PendingSafeReturn;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath.FloorValidationError;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath.FloorValidationResult;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath.TripProfile;
import com.kubryan.sfutilitybridge.music.provider.ElevatorMusicProvider;
import com.kubryan.sfutilitybridge.research.SfuResearchRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 平滑實體電梯純邏輯與記憶體 SQLite 整合測試（零 Paper {@code Registry} 依賴）。
 */
class ElevatorLogicTest {

    // ==================== 1. S-curve 運動曲線邊界與 2× 超頻 ====================

    @Test
    void sCurveProfileBoundariesMonotonicityAndOverclockScaling() {
        // 長程 40 格：基礎 4.0 b/s vs 超頻 8.0 b/s
        TripProfile baseLong = ElevatorMotionMath.buildTripProfile(40.0, 4.0);
        TripProfile ocLong = ElevatorMotionMath.buildTripProfile(40.0, 8.0);

        assertEquals(0.0, ElevatorMotionMath.sampleProgress(baseLong, 0.0), 1e-9);
        assertEquals(1.0, ElevatorMotionMath.sampleProgress(baseLong, baseLong.totalSec()), 1e-9);
        assertEquals(0.0, ElevatorMotionMath.sampleProgress(baseLong, -1.0), 1e-9);
        assertEquals(1.0, ElevatorMotionMath.sampleProgress(baseLong, baseLong.totalSec() + 5.0), 1e-9);

        // 確認單調遞增無倒退或超調震盪
        double prev = -1.0;
        for (int i = 0; i <= 100; i++) {
            double t = baseLong.totalSec() * i / 100.0;
            double p = ElevatorMotionMath.sampleProgress(baseLong, t);
            assertTrue(p >= prev - 1e-12 && p >= 0.0 && p <= 1.0, "進度應單調位於 [0,1]");
            prev = p;
        }

        // 超頻巡航速度加倍，長程總耗時明顯縮短（接近減半）
        assertTrue(ocLong.totalSec() < baseLong.totalSec() * 0.62,
                "超頻應顯著縮短長程時間: base=" + baseLong.totalSec() + ", oc=" + ocLong.totalSec());

        // 短程 3 格：不超速震盪、自動縮放加減速段、起終點精準
        TripProfile shortTrip = ElevatorMotionMath.buildTripProfile(3.0, 8.0);
        assertEquals(0.0, shortTrip.cruiseSec(), 1e-9);
        assertTrue(shortTrip.peakSpeed() <= 8.0 + 1e-9);
        assertEquals(64.0, ElevatorMotionMath.sampleY(64.0, 67.0, shortTrip, 0.0), 1e-9);
        assertEquals(67.0, ElevatorMotionMath.sampleY(64.0, 67.0, shortTrip, shortTrip.totalSec()), 1e-9);

        // 反向下降（100 -> 60）同樣平滑精準
        assertEquals(100.0, ElevatorMotionMath.sampleY(100.0, 60.0, baseLong, 0.0), 1e-9);
        assertEquals(60.0, ElevatorMotionMath.sampleY(100.0, 60.0, baseLong, baseLong.totalSec()), 1e-9);
        assertTrue(ElevatorMotionMath.sampleY(100.0, 60.0, baseLong, baseLong.totalSec() / 2.0) < 100.0);
    }

    // ==================== 2. 樓層對齊、衝突驗證、2×2 象限與乘位矩陣 ====================

    @Test
    void floorValidationRejectsOutOfRangeAbovePulleyTooCloseAndOverLimit() {
        UUID shaftId = UUID.randomUUID();
        List<ElevatorFloor> existing = new ArrayList<>();
        existing.add(new ElevatorFloor(
                UUID.randomUUID(), shaftId, 12, 65, 10, 12.5, 64.0, 10.5, 0f, "1F", 64, DoorFacing.EAST));

        // 合法新樓層（Y=70，間距 6 格，距中心 2 格，低於捲揚機 100）
        FloorValidationResult ok = ElevatorMotionMath.validateNewFloor(
                10, 100, 10, ShaftSize.STANDARD_3X3, 0, 0,
                existing, 12, 71, 10, 70, 16, 192, 3, 4);
        assertTrue(ok.isOk());

        // 超出水平距離（距中心 8 格 > 4）
        FloorValidationResult far = ElevatorMotionMath.validateNewFloor(
                10, 100, 10, ShaftSize.STANDARD_3X3, 0, 0,
                existing, 18, 71, 10, 70, 16, 192, 3, 4);
        assertEquals(FloorValidationError.HORIZONTAL_OUT_OF_RANGE, far.error());

        // 高於捲揚機 - 3 上限（pulleyY=100，Y=98 不合法）
        FloorValidationResult tooHigh = ElevatorMotionMath.validateNewFloor(
                10, 100, 10, ShaftSize.STANDARD_3X3, 0, 0,
                existing, 12, 99, 10, 98, 16, 192, 3, 4);
        assertEquals(FloorValidationError.ABOVE_PULLEY_LIMIT, tooHigh.error());

        // 樓層間距 < 3 格（64 與 66 間距僅 2 格）
        FloorValidationResult tooClose = ElevatorMotionMath.validateNewFloor(
                10, 100, 10, ShaftSize.STANDARD_3X3, 0, 0,
                existing, 12, 67, 10, 66, 16, 192, 3, 4);
        assertEquals(FloorValidationError.FLOOR_GAP_TOO_SMALL, tooClose.error());

        // 超過最大行程高度（192 格）
        FloorValidationResult tooDeep = ElevatorMotionMath.validateNewFloor(
                10, 200, 10, ShaftSize.STANDARD_3X3, 0, 0,
                List.of(), 12, 6, 10, 5, 16, 192, 3, 4);
        assertEquals(FloorValidationError.EXCEEDS_MAX_TRAVEL_HEIGHT, tooDeep.error());

        // 超過 16 層上限
        List<ElevatorFloor> sixteen = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            sixteen.add(new ElevatorFloor(
                    UUID.randomUUID(), shaftId, 12, 10 + i * 4, 10,
                    12.5, 10 + i * 4, 10.5, 0f, (i + 1) + "F", 10 + i * 4, DoorFacing.EAST));
        }
        FloorValidationResult overMax = ElevatorMotionMath.validateNewFloor(
                10, 150, 10, ShaftSize.STANDARD_3X3, 0, 0,
                sixteen, 12, 90, 10, 89, 16, 192, 3, 4);
        assertEquals(FloorValidationError.MAX_FLOORS_REACHED, overMax.error());
    }

    @Test
    void shaftGeometryCompactQuadrantsAndSeatMatricesAreConsistent() {
        assertEquals(10.5, ElevatorMotionMath.shaftCenterX(10, ShaftSize.STANDARD_3X3, 0), 1e-9);
        assertEquals(11.0, ElevatorMotionMath.shaftCenterX(10, ShaftSize.COMPACT_2X2, 0), 1e-9);
        assertEquals(10.0, ElevatorMotionMath.shaftCenterX(10, ShaftSize.COMPACT_2X2, -1), 1e-9);

        assertEquals(9, ElevatorMotionMath.shaftFootprintColumns(10, 10, ShaftSize.STANDARD_3X3, 0, 0).size());
        assertEquals(4, ElevatorMotionMath.shaftFootprintColumns(10, 10, ShaftSize.COMPACT_2X2, -1, 0).size());

        // 四個 2×2 象限循環 4 次回到原點
        int[] q = {0, 0};
        for (int i = 0; i < 4; i++) {
            q = ElevatorMotionMath.nextCompactQuadrant(q[0], q[1]);
        }
        assertArrayEquals(new int[]{0, 0}, q);

        assertEquals(4, ElevatorMotionMath.seatOffsets(ShaftSize.STANDARD_3X3).length);
        assertEquals(2, ElevatorMotionMath.seatOffsets(ShaftSize.COMPACT_2X2).length);

        assertEquals(DoorFacing.EAST, ElevatorMotionMath.computeDoorFacing(10.5, 10.5, 13.0, 10.5));
        assertEquals(DoorFacing.NORTH, ElevatorMotionMath.computeDoorFacing(10.5, 10.5, 10.5, 8.0));
    }

    // ==================== 3. 權限矩陣 ====================

    @Test
    void accessMatrixRespectsPrivateSquadPublicAndAdminBypass() {
        UUID owner = UUID.randomUUID();
        UUID teammate = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        // PRIVATE
        assertTrue(ElevatorMotionMath.canRide(AccessMode.PRIVATE, owner, owner, false, false));
        assertFalse(ElevatorMotionMath.canRide(AccessMode.PRIVATE, owner, teammate, true, false));
        assertFalse(ElevatorMotionMath.canRide(AccessMode.PRIVATE, owner, stranger, false, false));
        assertTrue(ElevatorMotionMath.canRide(AccessMode.PRIVATE, owner, stranger, false, true));

        // SQUAD
        assertTrue(ElevatorMotionMath.canRide(AccessMode.SQUAD, owner, owner, false, false));
        assertTrue(ElevatorMotionMath.canRide(AccessMode.SQUAD, owner, teammate, true, false));
        assertFalse(ElevatorMotionMath.canRide(AccessMode.SQUAD, owner, stranger, false, false));
        assertTrue(ElevatorMotionMath.canRide(AccessMode.SQUAD, owner, stranger, false, true));

        // PUBLIC
        assertTrue(ElevatorMotionMath.canRide(AccessMode.PUBLIC, owner, stranger, false, false));
        assertFalse(ElevatorMotionMath.canRide(AccessMode.PUBLIC, owner, null, false, false));
    }

    // ==================== 4. 電梯音樂門檻與優先級 290 ====================

    @Test
    void elevatorMusicRespectsToggleThresholdAndPriority290() {
        assertFalse(ElevatorMotionMath.shouldTriggerElevatorMusic(false, "playlist:lounge", 50.0, 20));
        assertFalse(ElevatorMotionMath.shouldTriggerElevatorMusic(true, "", 50.0, 20));
        assertFalse(ElevatorMotionMath.shouldTriggerElevatorMusic(true, "playlist:lounge", 19.5, 20));
        assertTrue(ElevatorMotionMath.shouldTriggerElevatorMusic(true, "playlist:lounge", 20.0, 20));
        assertTrue(ElevatorMotionMath.shouldTriggerElevatorMusic(true, "track_jazz", 45.0, 20));

        assertNull(ElevatorMusicProvider.resolveMatch("s1", true, "playlist:lounge", 10.0, 20));
        var match = ElevatorMusicProvider.resolveMatch("s1", true, "playlist:lounge", 32.0, 20);
        assertNotNull(match);
        assertEquals("elevator", match.providerId());
        assertEquals("playlist:lounge", match.trackId());

        ElevatorMusicProvider provider = new ElevatorMusicProvider(null);
        assertEquals(290, provider.priority());
        assertEquals("elevator", provider.id());

        // 確認 Slimefun 研究 #850029 已註冊且不與現有 ID 衝突
        boolean found850029 = SfuResearchRegistry.defaultSpecs().stream()
                .anyMatch(s -> s.researchId() == 850029 && "sfu_elevator_system".equals(s.configKey())
                        && s.itemIds().size() == 4);
        assertTrue(found850029, "應於 SfuResearchRegistry 註冊研究 #850029");
    }

    // ==================== 5. 記憶體 SQLite 遷移、CRUD、級聯刪除與 YAML 降級恢復 ====================

    @Test
    void inMemorySqliteMigrationCrudCascadeDeleteAndYamlFallbackWork(@TempDir Path tempDir) throws Exception {
        File yamlFallback = tempDir.resolve("elevators.yml").toFile();

        UUID shaftId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID f1Id = UUID.randomUUID();
        UUID f2Id = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();

        ElevatorShaft shaft = new ElevatorShaft(
                shaftId, "主堡全景梯", "world", 100, 120, -40,
                ShaftSize.COMPACT_2X2, -1, 0,
                CabinTheme.PANORAMA_GLASS,
                List.of(CabinTheme.WALNUT_BRASS, CabinTheme.PANORAMA_GLASS),
                f1Id, AccessMode.SQUAD, ownerId, null,
                true, "playlist:elevator_jazz", 24, true, 1_700_000_000_000L
        );
        shaft.floors().add(new ElevatorFloor(
                f1Id, shaftId, 102, 65, -40, 102.5, 64.0, -39.5, 90f, "1F 大廳", 64, DoorFacing.EAST));
        shaft.floors().add(new ElevatorFloor(
                f2Id, shaftId, 102, 95, -40, 102.5, 94.0, -39.5, 90f, "頂樓觀景", 94, DoorFacing.NORTH));

        Map<UUID, PendingSafeReturn> pending = Map.of(
                riderId, new PendingSafeReturn(riderId, "world", 102.5, 64.0, -39.5, 90f)
        );

        // 5A. 記憶體 SQLite 遷移 + CRUD + ON DELETE CASCADE 測試
        try (Connection conn = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            ElevatorRepository.applyMigrationsForTest(conn, SqlDialect.forType(DatabaseType.SQLITE), "sfu_");
            ElevatorRepository.saveAllOnConnectionForTest(conn, "sfu_", List.of(shaft), pending);

            ElevatorRepository.LoadedData loaded = ElevatorRepository.loadAllOnConnectionForTest(conn, "sfu_");
            assertEquals(1, loaded.shafts().size());
            ElevatorShaft restored = loaded.shafts().get(0);
            assertEquals("主堡全景梯", restored.name());
            assertEquals(ShaftSize.COMPACT_2X2, restored.shaftSize());
            assertEquals(-1, restored.shaftOffsetX());
            assertEquals(0, restored.shaftOffsetZ());
            assertEquals(CabinTheme.PANORAMA_GLASS, restored.theme());
            assertTrue(restored.isThemeUnlocked(CabinTheme.WALNUT_BRASS));
            assertTrue(restored.isThemeUnlocked(CabinTheme.PANORAMA_GLASS));
            assertFalse(restored.isThemeUnlocked(CabinTheme.COPPER_FREIGHT));
            assertEquals(AccessMode.SQUAD, restored.accessMode());
            assertTrue(restored.isMusicEnabled());
            assertEquals("playlist:elevator_jazz", restored.musicPlaylist());
            assertEquals(24, restored.musicMinBlocks());
            assertEquals(2, restored.floors().size());
            // 樓層應依 Y 由高到低排序
            assertEquals("頂樓觀景", restored.floors().get(0).floorName());
            assertEquals(DoorFacing.NORTH, restored.floors().get(0).doorFacing());
            assertEquals("1F 大廳", restored.floors().get(1).floorName());
            assertEquals(1, loaded.pendingReturns().size());
            assertEquals(64.0, loaded.pendingReturns().get(riderId).y(), 1e-6);

            // 驗證刪除電梯時 ON DELETE CASCADE 自動清除子表樓層
            assertTrue(ElevatorRepository.deleteShaftOnConnectionForTest(conn, "sfu_", shaftId));
            try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM sfu_elevator_floors");
                 ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1), "刪除電梯後子表 elevator_floors 應級聯歸零");
            }
        }

        // 5B. 無資料庫時本地 YAML 降級存檔與快照還原
        ElevatorRepository.saveToYamlForTest(yamlFallback, List.of(shaft), pending);
        assertTrue(yamlFallback.exists(), "無 DB 時應建立 elevators.yml 備援檔");
        ElevatorRepository.LoadedData fromYaml = ElevatorRepository.loadFromYamlForTest(yamlFallback);
        assertEquals(1, fromYaml.shafts().size());
        assertEquals(2, fromYaml.shafts().get(0).floors().size());
        assertEquals(CabinTheme.PANORAMA_GLASS, fromYaml.shafts().get(0).theme());
        assertEquals(1, fromYaml.pendingReturns().size());
    }
}
