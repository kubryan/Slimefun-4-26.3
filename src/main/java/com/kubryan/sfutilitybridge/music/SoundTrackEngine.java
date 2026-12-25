package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * 原版唱片／音效與 {@code .ogg} 材質包音檔播放引擎（使用統一 {@link SoundCategory} 避免衝突）。
 */
public final class SoundTrackEngine implements MusicEngine {

    private static final class ActiveSound {
        final MusicModels.MusicTrack track;
        final SoundCategory category;
        volatile boolean loop;
        float volumeMultiplier;
        long endsAtMs;

        ActiveSound(MusicModels.MusicTrack track, SoundCategory category, boolean loop, float volumeMultiplier, long endsAtMs) {
            this.track = track;
            this.category = category;
            this.loop = loop;
            this.volumeMultiplier = volumeMultiplier;
            this.endsAtMs = endsAtMs;
        }
    }

    private final SFUtilityBridge plugin;
    private final Map<UUID, ActiveSound> active = new ConcurrentHashMap<>();
    private volatile SoundCategory category = SoundCategory.RECORDS;
    private volatile @Nullable BiConsumer<UUID, MusicModels.MusicTrack> onTrackFinished;
    private BukkitTask monitorTask;

    public SoundTrackEngine(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void configure(SoundCategory category, @Nullable BiConsumer<UUID, MusicModels.MusicTrack> onFinished) {
        this.category = category != null ? category : SoundCategory.RECORDS;
        this.onTrackFinished = onFinished;
    }

    /** 依曲目長度與音調計算實際播放毫秒數（避免低音調曲目提前重播自重疊）。 */
    public static long computeEffectiveDurationMs(int durationSeconds, float pitch) {
        if (durationSeconds <= 0) {
            return -1L;
        }
        float safePitch = Math.clamp(pitch, 0.5f, 2.0f);
        return Math.max(1000L, Math.round((durationSeconds * 1000.0) / safePitch));
    }

    @Override
    public boolean supports(MusicModels.MusicTrack track) {
        return track != null && (track.type() == MusicModels.TrackType.VANILLA || track.type() == MusicModels.TrackType.OGG_PACK);
    }

    @Override
    public void start(Player player, MusicModels.MusicTrack track, float volumeMultiplier, boolean loop) {
        if (player == null || track == null) return;
        stop(player);
        SoundCategory playCat = this.category;
        float vol = Math.clamp(track.volume() * volumeMultiplier, 0.0f, 1.5f);
        if (vol > 0.001f) {
            // 綁定玩家實體播放（取代固定座標），確保玩家移動超過 16 格或搭乘空中纜車時音樂全程不淡出
            player.playSound(player, track.source(), playCat, vol, track.pitch());
        }
        long durMs = computeEffectiveDurationMs(track.durationSeconds(), track.pitch());
        long endsAt = (durMs > 0L) ? (System.currentTimeMillis() + durMs) : Long.MAX_VALUE;
        active.put(player.getUniqueId(), new ActiveSound(track, playCat, loop, volumeMultiplier, endsAt));
        ensureTask();
    }

    @Override
    public void updateVolume(Player player, float volumeMultiplier) {
        if (player == null) return;
        ActiveSound st = active.get(player.getUniqueId());
        if (st != null) {
            st.volumeMultiplier = volumeMultiplier;
            if (volumeMultiplier <= 0.001f) {
                player.stopSound(st.track.source(), st.category);
            }
        }
    }

    @Override
    public void setLoop(Player player, boolean loop) {
        if (player == null) return;
        ActiveSound st = active.get(player.getUniqueId());
        if (st != null) {
            st.loop = loop;
        }
    }

    @Override
    public void stop(Player player) {
        if (player == null) return;
        ActiveSound prev = active.remove(player.getUniqueId());
        if (prev != null) {
            try {
                player.stopSound(prev.track.source(), prev.category);
            } catch (Throwable ignored) {
                player.stopSound(prev.category);
            }
        }
    }

    @Override
    public boolean isRunning(Player player) {
        return player != null && active.containsKey(player.getUniqueId());
    }

    @Override
    public void shutdown() {
        if (monitorTask != null) {
            monitorTask.cancel();
            monitorTask = null;
        }
        for (Map.Entry<UUID, ActiveSound> entry : active.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null && p.isOnline()) {
                try {
                    p.stopSound(entry.getValue().track.source(), entry.getValue().category);
                } catch (Throwable ignored) {
                }
            }
        }
        active.clear();
    }

    private void ensureTask() {
        if (monitorTask == null && plugin.isEnabled()) {
            monitorTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
        }
    }

    private void tick() {
        if (active.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ActiveSound>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ActiveSound> e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null || !p.isOnline()) {
                it.remove();
                continue;
            }
            ActiveSound st = e.getValue();
            if (now < st.endsAtMs) {
                continue;
            }
            if (st.loop) {
                float vol = Math.clamp(st.track.volume() * st.volumeMultiplier, 0.0f, 1.5f);
                if (vol > 0.001f) {
                    p.stopSound(st.track.source(), st.category);
                    p.playSound(p, st.track.source(), st.category, vol, st.track.pitch());
                }
                long durMs = computeEffectiveDurationMs(st.track.durationSeconds(), st.track.pitch());
                st.endsAtMs = (durMs > 0L) ? (now + durMs) : Long.MAX_VALUE;
            } else {
                it.remove();
                if (onTrackFinished != null) {
                    onTrackFinished.accept(e.getKey(), st.track);
                }
            }
        }
    }
}
