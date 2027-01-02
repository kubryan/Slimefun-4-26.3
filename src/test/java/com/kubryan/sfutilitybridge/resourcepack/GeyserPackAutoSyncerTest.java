package com.kubryan.sfutilitybridge.resourcepack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class GeyserPackAutoSyncerTest {

    @Test
    void firstSyncCopiesBothFilesSecondSyncSkipsIdenticalAndUpdateOverwrites(@TempDir Path tempDir) throws Exception {
        Path geyserDir = tempDir.resolve("Geyser-Spigot");
        Files.createDirectories(geyserDir);

        byte[] packV11 = "mcpack-v11-binary".getBytes(StandardCharsets.UTF_8);
        byte[] mappingsV11 = "{\"format_version\":2,\"items\":{}}".getBytes(StandardCharsets.UTF_8);

        // 1. 初次同步：自動建立 packs/ 與 custom_mappings/ 並寫入
        GeyserPackAutoSyncer.SyncReport first = GeyserPackAutoSyncer.syncToGeyserDirectory(geyserDir, packV11, mappingsV11);
        assertTrue(first.mcpackUpdated());
        assertTrue(first.mappingsUpdated());
        assertArrayEquals(packV11, Files.readAllBytes(geyserDir.resolve("packs/SFUtilityBridge-Pack-Bedrock.mcpack")));
        assertArrayEquals(mappingsV11, Files.readAllBytes(geyserDir.resolve("custom_mappings/sfutilitybridge_mappings.json")));

        // 2. 內容完全相同時略過寫入（保護 SSD）
        GeyserPackAutoSyncer.SyncReport second = GeyserPackAutoSyncer.syncToGeyserDirectory(geyserDir, packV11, mappingsV11);
        assertFalse(second.mcpackUpdated());
        assertFalse(second.mappingsUpdated());
        assertFalse(second.anyUpdated());

        // 3. 新版 JAR 帶來更新內容時自動覆蓋（僅覆蓋有變動的檔案）
        byte[] packV12 = "mcpack-v12-binary-updated".getBytes(StandardCharsets.UTF_8);
        GeyserPackAutoSyncer.SyncReport third = GeyserPackAutoSyncer.syncToGeyserDirectory(geyserDir, packV12, mappingsV11);
        assertTrue(third.mcpackUpdated());
        assertFalse(third.mappingsUpdated());
        assertArrayEquals(packV12, Files.readAllBytes(geyserDir.resolve("packs/SFUtilityBridge-Pack-Bedrock.mcpack")));
    }

    @Test
    void skipsCleanlyWhenGeyserDirectoryDoesNotExist(@TempDir Path tempDir) throws Exception {
        Path missingDir = tempDir.resolve("Geyser-Spigot");
        GeyserPackAutoSyncer.SyncReport report = GeyserPackAutoSyncer.syncToGeyserDirectory(
                missingDir,
                new byte[]{1, 2, 3},
                new byte[]{4, 5, 6}
        );
        assertFalse(report.anyUpdated());
        assertFalse(Files.exists(missingDir), "未安裝 Geyser 時不可自動建立空資料夾");
    }
}
