package com.kubryan.sfutilitybridge.music.provider;

import com.kubryan.sfutilitybridge.music.MusicConfig;
import com.kubryan.sfutilitybridge.music.MusicContextProvider;
import com.kubryan.sfutilitybridge.music.MusicModels;
import org.bukkit.World;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Phase 2 情境提供者：依玩家環境情境（釣魚／雷雨／下雨／夜晚／白天）自動切換柔和 BGM。
 * <ul>
 *     <li>優先級：{@code priority = 100}（高於 {@link WorldMusicProvider} = 10，低於 {@link LandMusicProvider} = 200）。</li>
 *     <li>內部優先序：{@code fishing > thunder > rain > night > day}。</li>
 *     <li>所有曲目 ID 皆於 {@code gameplay/music.yml} 的 {@code music.contexts.environment} 設定，留空則不強制覆寫。</li>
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
        FishHook hook = player.getFishHook();
        boolean isFishing = (hook != null && hook.isValid());
        boolean isNormalWorld = world.getEnvironment() == World.Environment.NORMAL;
        boolean isThundering = isNormalWorld && world.isThundering();
        boolean isRaining = isNormalWorld && world.hasStorm();
        long worldTime = world.getTime();

        return resolveMatch(isFishing, isNormalWorld, isThundering, isRaining, worldTime, cfg.environmentTrackMap());
    }

    /**
     * 純邏輯環境 BGM 選擇器（供 JUnit 5 離線測試直接驗證優先序）。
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
        long normalizedTime = Math.floorMod(worldTime, 24000L);
        boolean isNight = normalizedTime >= 13000L && normalizedTime < 23000L;
        String timeKey = isNight ? KEY_NIGHT : KEY_DAY;
        String track = nonBlank(envTracks.get(timeKey));
        if (track != null) {
            return new MusicModels.MusicContextMatch("environment", "env:" + timeKey, track, true);
        }
        return null;
    }

    private static @Nullable String nonBlank(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
