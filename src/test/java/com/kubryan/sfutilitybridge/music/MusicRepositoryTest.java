package com.kubryan.sfutilitybridge.music;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MusicRepositoryTest {

    @Test
    void persistsAndReloadsPreferencesViaYamlFallback(@TempDir Path tempDir) {
        File file = tempDir.resolve("music-prefs.yml").toFile();
        UUID uid = UUID.randomUUID();

        MusicRepository repo1 = new MusicRepository(null, file);
        repo1.setDefaultNowPlayingMode(MusicModels.NowPlayingMode.NONE);
        repo1.initialize(); // plugin == null -> 自動進入 YAML 備援

        var updated = new MusicModels.PlayerMusicSettings(
                uid,
                true,
                60,
                false,
                true,
                MusicModels.RepeatMode.REPEAT_ONE,
                MusicModels.NowPlayingMode.NONE,
                Set.of("disc_pigstep", "disc_cat")
        );
        repo1.updateSettings(updated);
        assertTrue(file.isFile());

        MusicRepository repo2 = new MusicRepository(null, file);
        repo2.initialize();
        var loaded = repo2.getSettings(uid);

        assertTrue(loaded.muted());
        assertEquals(60, loaded.volumePercent());
        assertFalse(loaded.contextEnabled());
        assertTrue(loaded.broadcastEnabled());
        assertEquals(MusicModels.RepeatMode.REPEAT_ONE, loaded.repeatMode());
        assertEquals(Set.of("disc_pigstep", "disc_cat"), loaded.favorites());
    }
}
