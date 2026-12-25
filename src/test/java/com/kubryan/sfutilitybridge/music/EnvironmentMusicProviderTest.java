package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.music.provider.EnvironmentMusicProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 音樂系統 Phase 2 情境自動 BGM 提供者離線單元測試（驗證優先序與世界過濾）。
 */
class EnvironmentMusicProviderTest {

    @Test
    void resolvesPriorityFishingOverThunderRainNightDay() {
        Map<String, String> map = Map.of(
                "fishing", "disc_cat",
                "thunder", "disc_pigstep",
                "rain", "disc_stal",
                "night", "disc_otherside",
                "day", "disc_relic"
        );

        // Fishing wins even during thunder/night or non-overworld
        var fishMatch = EnvironmentMusicProvider.resolveMatch(true, false, true, true, 18000L, map);
        assertNotNull(fishMatch);
        assertEquals("disc_cat", fishMatch.trackId());
        assertEquals("env:fishing", fishMatch.contextKey());

        // Thunder wins over rain and night in overworld
        var thunderMatch = EnvironmentMusicProvider.resolveMatch(false, true, true, true, 18000L, map);
        assertNotNull(thunderMatch);
        assertEquals("disc_pigstep", thunderMatch.trackId());

        // Rain wins over night/day in overworld
        var rainMatch = EnvironmentMusicProvider.resolveMatch(false, true, false, true, 6000L, map);
        assertNotNull(rainMatch);
        assertEquals("disc_stal", rainMatch.trackId());

        // Night (13000..22999)
        var nightMatch = EnvironmentMusicProvider.resolveMatch(false, true, false, false, 15000L, map);
        assertNotNull(nightMatch);
        assertEquals("disc_otherside", nightMatch.trackId());

        // Day (0..12999, 23000..23999)
        var dayMatch = EnvironmentMusicProvider.resolveMatch(false, true, false, false, 6000L, map);
        assertNotNull(dayMatch);
        assertEquals("disc_relic", dayMatch.trackId());

        // Nether/End ignores weather/day/night when not fishing
        assertNull(EnvironmentMusicProvider.resolveMatch(false, false, true, true, 15000L, map));
    }

    @Test
    void returnsNullWhenMatchedKeyIsUnconfigured() {
        Map<String, String> onlyNight = Map.of("night", "disc_stal");
        assertNull(EnvironmentMusicProvider.resolveMatch(false, true, false, false, 4000L, onlyNight));
        var night = EnvironmentMusicProvider.resolveMatch(false, true, false, false, 14000L, onlyNight);
        assertNotNull(night);
        assertEquals("disc_stal", night.trackId());
    }
}
