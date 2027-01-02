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
 * 動態環境事件 BGM 提供者（{@code priority = 130}）：
 * 優先於靜態生態域（{@code 120}）與日夜時間（{@code 100}），處理釣魚、雷雨與下雨情境。
 * <ul>
 *     <li>內部優先序：{@code fishing > thunder > rain}。</li>
 *     <li>確保玩家在專屬生態域（如櫻花林）內拋竿或遇雷雨時仍能即時切換動態情境 BGM，結束後平滑回歸該生態域曲目。</li>
 * </ul>
 */
public final class DynamicEnvironmentMusicProvider implements MusicContextProvider {

    private final Supplier<MusicConfig> configSupplier;

    public DynamicEnvironmentMusicProvider(Supplier<MusicConfig> configSupplier) {
        this.configSupplier = configSupplier;
    }

    @Override
    public String id() {
        return "environment_dynamic";
    }

    @Override
    public int priority() {
        return 130;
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
        return resolveDynamicMatch(isFishing, isNormalWorld, isThundering, isRaining, cfg.environmentTrackMap());
    }

    /**
     * 純邏輯動態事件選擇器（供 JUnit 5 離線測試直接驗證）。
     */
    public static @Nullable MusicModels.MusicContextMatch resolveDynamicMatch(
            boolean isFishing,
            boolean isNormalWorld,
            boolean isThundering,
            boolean isRaining,
            @Nullable Map<String, String> envTracks
    ) {
        if (envTracks == null || envTracks.isEmpty()) {
            return null;
        }
        if (isFishing) {
            String track = nonBlank(envTracks.get(EnvironmentMusicProvider.KEY_FISHING));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment_dynamic", "env:" + EnvironmentMusicProvider.KEY_FISHING, track, true);
            }
        }
        if (!isNormalWorld) {
            return null;
        }
        if (isThundering) {
            String track = nonBlank(envTracks.get(EnvironmentMusicProvider.KEY_THUNDER));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment_dynamic", "env:" + EnvironmentMusicProvider.KEY_THUNDER, track, true);
            }
        }
        if (isRaining) {
            String track = nonBlank(envTracks.get(EnvironmentMusicProvider.KEY_RAIN));
            if (track != null) {
                return new MusicModels.MusicContextMatch("environment_dynamic", "env:" + EnvironmentMusicProvider.KEY_RAIN, track, true);
            }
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
