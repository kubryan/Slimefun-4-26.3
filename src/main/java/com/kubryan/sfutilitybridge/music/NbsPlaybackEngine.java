package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.logging.Level;

/**
 * 輕量 NBS 逐 tick 排程播放器（全服共用單一 {@link BukkitTask}，無人聽歌時 O(1) 早退）。
 */
public final class NbsPlaybackEngine implements MusicEngine {

    private static final Sound[] INSTRUMENTS = {
            Sound.BLOCK_NOTE_BLOCK_HARP,
            Sound.BLOCK_NOTE_BLOCK_BASS,
            Sound.BLOCK_NOTE_BLOCK_BASEDRUM,
            Sound.BLOCK_NOTE_BLOCK_SNARE,
            Sound.BLOCK_NOTE_BLOCK_HAT,
            Sound.BLOCK_NOTE_BLOCK_GUITAR,
            Sound.BLOCK_NOTE_BLOCK_FLUTE,
            Sound.BLOCK_NOTE_BLOCK_BELL,
            Sound.BLOCK_NOTE_BLOCK_CHIME,
            Sound.BLOCK_NOTE_BLOCK_XYLOPHONE,
            Sound.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE,
            Sound.BLOCK_NOTE_BLOCK_COW_BELL,
            Sound.BLOCK_NOTE_BLOCK_DIDGERIDOO,
            Sound.BLOCK_NOTE_BLOCK_BIT,
            Sound.BLOCK_NOTE_BLOCK_BANJO,
            Sound.BLOCK_NOTE_BLOCK_PLING
    };

    private static final class PlaybackState {
        final MusicModels.MusicTrack track;
        final NbsSong song;
        volatile boolean loop;
        float volumeMultiplier;
        int currentTick = 0;
        double accumulator = 0.0;

        PlaybackState(MusicModels.MusicTrack track, NbsSong song, boolean loop, float volumeMultiplier) {
            this.track = track;
            this.song = song;
            this.loop = loop;
            this.volumeMultiplier = volumeMultiplier;
        }
    }

    private final SFUtilityBridge plugin;
    private final Path musicDir;
    private final Map<String, NbsSong> songCache = new ConcurrentHashMap<>();
    /** 負快取：不存在或解析失敗的 .nbs 檔名，避免每秒輪詢重複讀碟與洗主控台警告（重載時清空） */
    private final java.util.Set<String> failedSongCache = ConcurrentHashMap.newKeySet();
    private final java.util.Set<String> loadingSongs = ConcurrentHashMap.newKeySet();
    private final Map<UUID, PlaybackState> activePlayers = new ConcurrentHashMap<>();
    private volatile SoundCategory category = SoundCategory.RECORDS;
    private volatile int maxFileSizeMb = 4;
    private volatile @Nullable BiConsumer<UUID, MusicModels.MusicTrack> onTrackFinished;
    private BukkitTask task;

    public NbsPlaybackEngine(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.musicDir = plugin.getDataFolder().toPath().resolve("music");
    }

    public void configure(SoundCategory category, int maxFileSizeMb, @Nullable BiConsumer<UUID, MusicModels.MusicTrack> onFinished) {
        this.category = category != null ? category : SoundCategory.RECORDS;
        this.maxFileSizeMb = Math.clamp(maxFileSizeMb, 1, 16);
        this.onTrackFinished = onFinished;
    }

    public void clearCache() {
        songCache.clear();
        failedSongCache.clear();
        loadingSongs.clear();
    }

    public @Nullable NbsSong loadSong(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }
        String safe = Path.of(fileName).getFileName().toString().toLowerCase(Locale.ROOT);
        NbsSong cached = songCache.get(safe);
        if (cached != null) {
            return cached;
        }
        if (failedSongCache.contains(safe)) {
            return null;
        }
        Path resolved = musicDir.resolve(fileName).normalize();
        if (!resolved.startsWith(musicDir.normalize())) {
            failedSongCache.add(safe);
            return null;
        }
        // 非同步預載，不在主執行緒同步讀大型 .nbs 檔案
        if (Bukkit.isPrimaryThread() && plugin.isEnabled()) {
            if (loadingSongs.add(safe)) {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        NbsSong parsed = NbsParser.parseFile(resolved, maxFileSizeMb);
                        songCache.put(safe, parsed);
                    } catch (Exception ex) {
                        failedSongCache.add(safe);
                        plugin.getLogger().log(Level.WARNING, "[Music] 讀取 NBS 樂譜失敗（已快取略過，重載可重試）：" + fileName + " -> " + ex.getMessage());
                    } finally {
                        loadingSongs.remove(safe);
                    }
                });
            }
            return null;
        }
        try {
            NbsSong parsed = NbsParser.parseFile(resolved, maxFileSizeMb);
            songCache.put(safe, parsed);
            return parsed;
        } catch (Exception ex) {
            failedSongCache.add(safe);
            plugin.getLogger().log(Level.WARNING, "[Music] 讀取 NBS 樂譜失敗（已快取略過，重載可重試）：" + fileName + " -> " + ex.getMessage());
            return null;
        }
    }

    public boolean canLoad(MusicModels.MusicTrack track) {
        return track != null && track.type() == MusicModels.TrackType.NBS && loadSong(track.source()) != null;
    }

    @Override
    public boolean supports(MusicModels.MusicTrack track) {
        return track != null && track.type() == MusicModels.TrackType.NBS;
    }

    @Override
    public void start(Player player, MusicModels.MusicTrack track, float volumeMultiplier, boolean loop) {
        if (player == null || track == null) return;
        NbsSong song = loadSong(track.source());
        if (song == null) {
            stop(player);
            return;
        }
        activePlayers.put(player.getUniqueId(), new PlaybackState(track, song, loop, Math.clamp(volumeMultiplier, 0f, 1.5f)));
        ensureTaskRunning();
    }

    @Override
    public void updateVolume(Player player, float volumeMultiplier) {
        if (player == null) return;
        PlaybackState st = activePlayers.get(player.getUniqueId());
        if (st != null) {
            st.volumeMultiplier = Math.clamp(volumeMultiplier, 0f, 1.5f);
        }
    }

    @Override
    public void setLoop(Player player, boolean loop) {
        if (player == null) return;
        PlaybackState st = activePlayers.get(player.getUniqueId());
        if (st != null) {
            st.loop = loop;
        }
    }

    @Override
    public void stop(Player player) {
        if (player != null) {
            activePlayers.remove(player.getUniqueId());
        }
    }

    @Override
    public boolean isRunning(Player player) {
        return player != null && activePlayers.containsKey(player.getUniqueId());
    }

    @Override
    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        activePlayers.clear();
        songCache.clear();
        failedSongCache.clear();
        loadingSongs.clear();
    }

    private void ensureTaskRunning() {
        if (task == null && plugin.isEnabled()) {
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
        }
    }

    private void tick() {
        if (activePlayers.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PlaybackState>> it = activePlayers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PlaybackState> entry = it.next();
            UUID uuid = entry.getKey();
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                it.remove();
                continue;
            }
            PlaybackState st = entry.getValue();
            if (st.volumeMultiplier <= 0.001f) {
                continue;
            }
            // Minecraft 20 TPS -> 每 server tick 推進 tempo / 20.0 個 NBS tick
            st.accumulator += st.song.tempoTicksPerSecond() / 20.0;
            while (st.accumulator >= 1.0) {
                st.accumulator -= 1.0;
                playTickNotes(player, st);
                st.currentTick++;
                if (st.currentTick >= Math.max(1, st.song.lengthTicks())) {
                    if (st.loop) {
                        st.currentTick = Math.max(0, Math.min(st.song.loopStartTick(), st.song.lengthTicks() - 1));
                    } else {
                        it.remove();
                        if (onTrackFinished != null) {
                            onTrackFinished.accept(uuid, st.track);
                        }
                        break;
                    }
                }
            }
        }
    }

    private void playTickNotes(Player player, PlaybackState st) {
        List<NbsSong.NbsNote> notes = st.song.notesByTick().get(st.currentTick);
        if (notes == null || notes.isEmpty()) {
            return;
        }
        Location loc = player.getLocation();
        for (NbsSong.NbsNote note : notes) {
            int instIdx = note.instrument();
            Sound sound = (instIdx >= 0 && instIdx < INSTRUMENTS.length) ? INSTRUMENTS[instIdx] : Sound.BLOCK_NOTE_BLOCK_HARP;
            float layerVol = st.song.layerVolume(note.layer()) / 100.0f;
            float noteVel = Math.clamp(note.velocity(), 0, 100) / 100.0f;
            float finalVol = Math.clamp(layerVol * noteVel * st.track.volume() * st.volumeMultiplier, 0.0f, 1.5f);
            if (finalVol <= 0.001f) continue;
            float pitch = NbsParser.keyToPitch(note.key(), note.pitchOffset());
            player.playSound(loc, sound, category, finalVol, pitch);
        }
    }
}
