package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/**
 * 輕量 NBS 逐 tick 排程播放器（全服共用單一 {@link BukkitTask}，無人聽歌時 O(1) 早退）。
 * 支援開服／重載非同步預載快取與 {@code stillValid} 請求序號競態防護。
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
    private final Set<String> failedSongCache = ConcurrentHashMap.newKeySet();
    private final Set<String> loadingSongs = ConcurrentHashMap.newKeySet();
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

    /**
     * 於背景執行緒批次預載所有設定的 NBS 樂譜至快取，避免玩家首次播放時閃現 fallback。
     */
    public void preloadAsync(@Nullable Collection<MusicModels.MusicTrack> tracks) {
        if (tracks == null || tracks.isEmpty() || !plugin.isEnabled()) {
            return;
        }
        Set<String> sources = new LinkedHashSet<>();
        for (MusicModels.MusicTrack t : tracks) {
            if (t != null && t.type() == MusicModels.TrackType.NBS && t.source() != null && !t.source().isBlank()) {
                sources.add(t.source().trim());
            }
        }
        if (sources.isEmpty()) {
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int loaded = 0;
            for (String src : sources) {
                if (loadSongBlocking(src) != null) {
                    loaded++;
                }
            }
            if (loaded > 0) {
                plugin.getLogger().info("[Music] 已預載 " + loaded + "/" + sources.size() + " 首紅石音符盒（NBS）樂譜至快取。");
            }
        });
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
        Path resolved = resolveSafePath(fileName);
        if (resolved == null) {
            failedSongCache.add(safe);
            return null;
        }
        // 非同步預載，不在主執行緒同步讀大型 .nbs 檔案
        if (Bukkit.isPrimaryThread() && plugin.isEnabled()) {
            if (loadingSongs.add(safe)) {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        loadSongBlocking(fileName);
                    } finally {
                        loadingSongs.remove(safe);
                    }
                });
            }
            return null;
        }
        return loadSongBlocking(fileName);
    }

    private @Nullable NbsSong loadSongBlocking(String fileName) {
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
        Path resolved = resolveSafePath(fileName);
        if (resolved == null) {
            failedSongCache.add(safe);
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

    private @Nullable Path resolveSafePath(String fileName) {
        Path resolved = musicDir.resolve(fileName).normalize();
        if (!resolved.startsWith(musicDir.normalize())) {
            return null;
        }
        return resolved;
    }

    public boolean canLoad(MusicModels.MusicTrack track) {
        if (track == null || track.type() != MusicModels.TrackType.NBS || track.source() == null || track.source().isBlank()) {
            return false;
        }
        String safe = Path.of(track.source()).getFileName().toString().toLowerCase(Locale.ROOT);
        if (songCache.containsKey(safe)) {
            return true;
        }
        if (failedSongCache.contains(safe)) {
            return false;
        }
        Path resolved = resolveSafePath(track.source());
        if (resolved == null || !Files.isRegularFile(resolved)) {
            failedSongCache.add(safe);
            return false;
        }
        // 若尚未在快取中，觸發非同步預載並視為可播（start 會於讀取完成後檢查 requestSeq 再啟動）
        loadSong(track.source());
        return true;
    }

    @Override
    public boolean supports(MusicModels.MusicTrack track) {
        return track != null && track.type() == MusicModels.TrackType.NBS;
    }

    @Override
    public void start(Player player, MusicModels.MusicTrack track, float volumeMultiplier, boolean loop) {
        start(player, track, volumeMultiplier, loop, () -> true);
    }

    /**
     * 啟動播放；若樂譜尚未進入快取，將於背景讀檔後切回主執行緒再次驗證 {@code stillValid}，
     * 防止玩家快速切歌時過期的非同步回呼覆蓋正在播放的新曲（QA 護欄 2）。
     */
    public void start(
            Player player,
            MusicModels.MusicTrack track,
            float volumeMultiplier,
            boolean loop,
            @Nullable BooleanSupplier stillValid
    ) {
        if (player == null || track == null) return;
        UUID uuid = player.getUniqueId();
        float clampedVol = Math.clamp(volumeMultiplier, 0f, 1.5f);
        String safe = Path.of(track.source()).getFileName().toString().toLowerCase(Locale.ROOT);
        NbsSong cached = songCache.get(safe);
        if (cached != null) {
            if (stillValid != null && !stillValid.getAsBoolean()) {
                return;
            }
            activePlayers.put(uuid, new PlaybackState(track, cached, loop, clampedVol));
            ensureTaskRunning();
            return;
        }
        if (failedSongCache.contains(safe)) {
            stop(player);
            return;
        }
        if (Bukkit.isPrimaryThread() && plugin.isEnabled()) {
            stop(player);
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                NbsSong parsed = loadSongBlocking(track.source());
                if (parsed == null || !plugin.isEnabled()) {
                    return;
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player online = Bukkit.getPlayer(uuid);
                    if (online == null || !online.isOnline()) {
                        return;
                    }
                    if (stillValid != null && !stillValid.getAsBoolean()) {
                        return;
                    }
                    activePlayers.put(uuid, new PlaybackState(track, parsed, loop, clampedVol));
                    ensureTaskRunning();
                });
            });
            return;
        }
        NbsSong parsed = loadSongBlocking(track.source());
        if (parsed == null) {
            stop(player);
            return;
        }
        if (stillValid != null && !stillValid.getAsBoolean()) {
            return;
        }
        activePlayers.put(uuid, new PlaybackState(track, parsed, loop, clampedVol));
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
