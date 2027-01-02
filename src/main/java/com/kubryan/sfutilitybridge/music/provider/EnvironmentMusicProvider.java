package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.music.MusicConfig;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * 日夜環境 BGM 提供者（{@code priority = 100}，高於 {@link WorldMusicProvider} = 10，低於 {@link BiomeMusicProvider} = 120）。
 * <ul>
 *     <li>實際執行期由 {@link DynamicEnvironmentMusicProvider}（130）優先處理 {@code fishing > thunder > rain}，
 *         本類別則負責主世界 {@code night}／{@code day} 時段背景音樂。</li>
 *     <li>保留 {@link #resolveMatch} 完整純邏輯方法供向後相容與單元測試。</li>
 * </ul>
 */
public final class EnvironmentMusicProvider implements MusicContextProvider {

    public static final String KEY_FISHING = "fishing";
    public static final String KEY_THUNDER = "thunder";
    public static final String KEY_RAIN = "rain";
    public static final String KEY_NIGHT = "night";
    public static final String KEY_DAY = "day";

    private final Supplier<MusicConfig> configSupplier;

    public EnvironmentMusicProvider(Supplier<MusicConfig> configSupplier) {
        this.configSupplier = configSupplier;
    }

    @Override
    public String id() {
        return "environment";
    }

    @Override
    public int priority() {
        return 100;
    }

    @Override
    public @Nullable MusicModels.MusicContextMatch match(Player player) {
        if (player == null || player.getWorld() == null) {
            return null;
        }
        MusicConfig cfg = configSupplier.get();
        if (cfg == null || !cfg.environmentContextEnabled() || cfg.environmentTrackMap().isEmpty()) {
            return null;
        }
        World world = player.getWorld();
        boolean isNormalWorld = world.getEnvironment() == World.Environment.NORMAL;
        long worldTime = world.getTime();
        return resolveTimeMatch(isNormalWorld, worldTime, cfg.environmentTrackMap());
    }

    /**
     * 純邏輯主世界日夜選擇器（供 JUnit 5 與本類別 {@link #match} 共用）。
     */
    public static @Nullable MusicModels.MusicContextMatch resolveTimeMatch(
            boolean isNormalWorld,
            long worldTime,
            @Nullable Map<String, String> envTracks
    ) {
        if (!isNormalWorld || envTracks == null || envTracks.isEmpty()) {
            return null;
        }
        long normalizedTime = Math.floorMod(worldTime, 24000L);
        boolean isNight = normalizedTime >= 13000L && normalizedTime < 23000L;
        String timeKey = isNight ? KEY_NIGHT : KEY_DAY;
        String track = nonBlank(envTracks.get(timeKey));
        if (track != null) {
            return new MusicModels.MusicContextMatch("environment", "env:" + timeKey, track, true);
        }
        return null;
    }

    /**
     * 完整純邏輯環境 BGM 選擇器（內部優先序：{@code fishing > thunder > rain > night > day}，維持既有測試相容）。
     */
    public static @Nullable MusicModels.MusicContextMatch resolveMatch(
            boolean isFishing,
            boolean isNormalWorld,
            boolean isThundering,
            boolean isRaining,
            long worldTime,
            @Nullable Map<String, String> envTracks
    ) {
        if (envTracks == null || envTracks.isEmpty()) {
            return null;
        }
        if (isFishing) {
            String track = nonBlank(envTracks.get(KEY_FISHING));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment", "env:" + KEY_FISHING, track, true);
            }
        }
        if (!isNormalWorld) {
            return null;
        }
        if (isThundering) {
            String track = nonBlank(envTracks.get(KEY_THUNDER));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment", "env:" + KEY_THUNDER, track, true);
            }
        }
        if (isRaining) {
            String track = nonBlank(envTracks.get(KEY_RAIN));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment", "env:" + KEY_RAIN, track, true);
            }
        }
        return resolveTimeMatch(true, worldTime, envTracks);
    }

    private static @Nullable String nonBlank(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
