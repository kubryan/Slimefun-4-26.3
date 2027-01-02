package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * 分層優先級調度器（{@code PERSONAL > CONTEXT > BROADCAST}）、統一播放佇列、
 * 情境歌單（{@code playlist:<id>}）輪播、智慧降級、防抖與競態防護。
 */
public final class MusicPlaybackCoordinator {

    private record PersonalState(
            String trackId,
            MusicModels.PlaybackQueue queue,
            long requestSeq
    ) {
    }

    private record ContextPlaylistState(
            String contextKey,
            String playlistId,
            List<String> trackIds,
            int currentIndex,
            boolean shuffled
    ) {
    }

    private record DebounceState(String candidateKey, long firstSeenMs) {
    }

    /** 純邏輯佇列推進結果（供 JUnit 5 離線測試與實際執行共用）。 */
    public record QueueAdvanceResult(
            boolean found,
            @Nullable String nextTrackId,
            int nextIndex,
            boolean reachedEnd
    ) {
        public static final QueueAdvanceResult ENDED = new QueueAdvanceResult(false, null, 0, true);
        public static final QueueAdvanceResult NONE_PLAYABLE = new QueueAdvanceResult(false, null, 0, false);
    }

    private final SFUtilityBridge plugin;
    private final MusicLibrary library;
    private final MusicRepository repository;
    private final SoundTrackEngine soundEngine;
    private final NbsPlaybackEngine nbsEngine;

    private final List<MusicContextProvider> providers = new ArrayList<>();
    private final Map<UUID, PersonalState> personalTracks = new ConcurrentHashMap<>();
    private final Map<UUID, ContextPlaylistState> contextPlaylists = new ConcurrentHashMap<>();
    private final Map<UUID, MusicModels.ResolvedPlayback> activeResolved = new ConcurrentHashMap<>();
    private final Map<UUID, DebounceState> contextDebounce = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastStableContextKey = new ConcurrentHashMap<>();
    private final Map<UUID, Long> playbackRequestSeq = new ConcurrentHashMap<>();
    private final AtomicLong requestSeqCounter = new AtomicLong(0);

    private volatile MusicConfig config;
    private volatile @Nullable String broadcastTrackId;
    private BukkitTask pollTask;

    public MusicPlaybackCoordinator(
            SFUtilityBridge plugin,
            MusicLibrary library,
            MusicRepository repository,
            SoundTrackEngine soundEngine,
            NbsPlaybackEngine nbsEngine,
            MusicConfig config
    ) {
        this.plugin = plugin;
        this.library = library;
        this.repository = repository;
        this.soundEngine = soundEngine;
        this.nbsEngine = nbsEngine;
        this.config = config;
    }

    public void registerProvider(MusicContextProvider provider) {
        if (provider == null) return;
        providers.removeIf(p -> p.id().equalsIgnoreCase(provider.id()));
        providers.add(provider);
        providers.sort(Comparator.comparingInt(MusicContextProvider::priority).reversed());
    }

    public void reload(MusicConfig nextConfig) {
        this.config = nextConfig;
        stopPoll();
        if (!nextConfig.enabled()) {
            stopAll();
            this.soundEngine.configure(nextConfig.soundCategory(), this::handleTrackFinished);
            this.nbsEngine.configure(nextConfig.soundCategory(), nextConfig.nbsMaxFileSizeMb(), this::handleTrackFinished);
            this.nbsEngine.clearCache();
            return;
        }
        // 先停止舊音效再套用新 SoundCategory，避免換分類後殘留舊音軌重疊
        this.soundEngine.shutdown();
        this.nbsEngine.shutdown();
        this.activeResolved.clear();
        this.contextPlaylists.clear();
        this.soundEngine.configure(nextConfig.soundCategory(), this::handleTrackFinished);
        this.nbsEngine.configure(nextConfig.soundCategory(), nextConfig.nbsMaxFileSizeMb(), this::handleTrackFinished);
        this.nbsEngine.clearCache();
        startPoll();
        for (Player p : Bukkit.getOnlinePlayers()) {
            refreshPlayer(p, true);
        }
    }

    public void start() {
        reload(config);
    }

    public void shutdown() {
        stopPoll();
        stopAll();
    }

    private void startPoll() {
        if (pollTask == null && plugin.isEnabled() && config.enabled()) {
            long interval = config.contextPollIntervalTicks();
            pollTask = Bukkit.getScheduler().runTaskTimer(plugin, this::pollContexts, interval, interval);
        }
    }

    private void stopPoll() {
        if (pollTask != null) {
            pollTask.cancel();
            pollTask = null;
        }
    }

    private void stopAll() {
        soundEngine.shutdown();
        nbsEngine.shutdown();
        activeResolved.clear();
        personalTracks.clear();
        contextPlaylists.clear();
        contextDebounce.clear();
        lastStableContextKey.clear();
        playbackRequestSeq.clear();
        broadcastTrackId = null;
    }

    // ==================== 純邏輯 Helper（供 JUnit 5 離線測試） ====================

    public static MusicModels.ResolvedPlayback resolveLayeredTrack(
            MusicLibrary library,
            MusicModels.PlayerMusicSettings settings,
            @Nullable String personalTrackId,
            @Nullable MusicModels.MusicContextMatch contextMatch,
            @Nullable String broadcastTrackId,
            Predicate<MusicModels.MusicTrack> canPlay
    ) {
        if (settings.muted()) {
            return MusicModels.ResolvedPlayback.EMPTY;
        }
        // 1. PERSONAL
        if (personalTrackId != null) {
            var fb = library.resolvePlayable(personalTrackId, canPlay);
            if (fb.track() != null) {
                boolean loop = settings.repeatMode() == MusicModels.RepeatMode.REPEAT_ONE;
                return new MusicModels.ResolvedPlayback(
                        MusicModels.MusicLayer.PERSONAL,
                        library.get(personalTrackId),
                        fb.track(),
                        fb.fallbackUsed(),
                        loop,
                        null
                );
            }
        }
        // 2. CONTEXT
        if (settings.contextEnabled() && contextMatch != null) {
            var fb = library.resolvePlayable(contextMatch.trackId(), canPlay);
            if (fb.track() != null) {
                return new MusicModels.ResolvedPlayback(
                        MusicModels.MusicLayer.CONTEXT,
                        library.get(contextMatch.trackId()),
                        fb.track(),
                        fb.fallbackUsed(),
                        contextMatch.loop() && fb.track().loopByDefault(),
                        contextMatch.contextKey()
                );
            }
        }
        // 3. BROADCAST
        if (settings.broadcastEnabled() && broadcastTrackId != null) {
            var fb = library.resolvePlayable(broadcastTrackId, canPlay);
            if (fb.track() != null) {
                return new MusicModels.ResolvedPlayback(
                        MusicModels.MusicLayer.BROADCAST,
                        library.get(broadcastTrackId),
                        fb.track(),
                        fb.fallbackUsed(),
                        fb.track().loopByDefault(),
                        "broadcast"
                );
            }
        }
        return MusicModels.ResolvedPlayback.EMPTY;
    }

    /**
     * 建立不可變洗牌或順序快照佇列（決策 2A）。
     */
    public static MusicModels.PlaybackQueue createQueueSnapshot(
            MusicModels.PlaybackSourceType sourceType,
            @Nullable String sourceId,
            List<String> validTrackIds,
            @Nullable String startTrackId,
            boolean shuffle,
            Random random
    ) {
        if (validTrackIds == null || validTrackIds.isEmpty()) {
            return new MusicModels.PlaybackQueue(sourceType, sourceId, List.of(), 0, shuffle);
        }
        List<String> copy = new ArrayList<>(validTrackIds);
        String normStart = (startTrackId == null || startTrackId.isBlank())
                ? null
                : startTrackId.trim().toLowerCase(Locale.ROOT);
        int startIndex = 0;
        if (shuffle) {
            if (copy.size() > 1) {
                Collections.shuffle(copy, random);
            }
            if (normStart != null) {
                int found = copy.indexOf(normStart);
                if (found > 0) {
                    Collections.swap(copy, 0, found);
                }
            }
            startIndex = 0;
        } else if (normStart != null) {
            int found = copy.indexOf(normStart);
            if (found >= 0) {
                startIndex = found;
            }
        }
        return new MusicModels.PlaybackQueue(sourceType, sourceId, List.copyOf(copy), startIndex, shuffle);
    }

    /**
     * 防無窮迴圈佇列推進核心（QA 護欄 1）：嚴格使用迴圈上界 {@code maxAttempts = size}（禁止遞迴）。
     *
     * @param queue     目前佇列快照
     * @param step      {@code +1} 往下一首，{@code -1} 往上一首
     * @param wrap      {@code true} 允許繞回（{@code REPEAT_LIST} 或手動切歌），{@code false} 遇結尾即停（{@code OFF} 播完）
     * @param canPlayId 檢查該 trackId 是否存在於曲庫、具權限且可解析播放
     */
    public static QueueAdvanceResult advanceQueue(
            MusicModels.PlaybackQueue queue,
            int step,
            boolean wrap,
            Predicate<String> canPlayId
    ) {
        if (queue == null || queue.trackIds().isEmpty()) {
            return QueueAdvanceResult.NONE_PLAYABLE;
        }
        List<String> ids = queue.trackIds();
        int size = ids.size();
        int dir = (step >= 0) ? 1 : -1;
        int cursor = Math.clamp(queue.currentIndex(), 0, size - 1);

        for (int attempt = 0; attempt < size; attempt++) {
            int nextIdx = cursor + dir;
            if (nextIdx < 0 || nextIdx >= size) {
                if (!wrap) {
                    return QueueAdvanceResult.ENDED;
                }
                nextIdx = Math.floorMod(nextIdx, size);
            }
            cursor = nextIdx;
            String candidate = ids.get(cursor);
            if (canPlayId.test(candidate)) {
                return new QueueAdvanceResult(true, candidate, cursor, false);
            }
        }
        return QueueAdvanceResult.NONE_PLAYABLE;
    }

    /**
     * 競態序號驗證輔助（QA 護欄 2）：僅當回呼持有的 {@code seq} 等於玩家最新請求序號才允許開播。
     */
    public static boolean isRequestSeqCurrent(long expectedSeq, @Nullable Long latestSeq) {
        return latestSeq != null && latestSeq == expectedSeq;
    }

    public static boolean isTrackPlayableForClient(
            MusicModels.MusicTrack track,
            boolean isBedrock,
            boolean javaPackLoaded,
            boolean bedrockPackAssumedLoaded,
            boolean nbsExists
    ) {
        if (track == null) return false;
        return switch (track.type()) {
            case VANILLA -> true;
            case OGG_PACK -> isBedrock ? bedrockPackAssumedLoaded : javaPackLoaded;
            case NBS -> nbsExists;
        };
    }

    public static boolean isDebounceSatisfied(long firstSeenMs, long nowMs, long debounceMs) {
        return debounceMs <= 0L || (nowMs - firstSeenMs) >= debounceMs;
    }

    // ==================== 玩家控制 API ====================

    public @Nullable String getBroadcastTrackId() {
        return broadcastTrackId;
    }

    public MusicModels.ResolvedPlayback getActivePlayback(UUID playerUuid) {
        return activeResolved.getOrDefault(playerUuid, MusicModels.ResolvedPlayback.EMPTY);
    }

    public @Nullable MusicModels.MusicContextMatch inspectContextMatch(Player player) {
        return (player == null) ? null : findHighestContextMatch(player);
    }

    public List<String> getRegisteredProviderLabels() {
        List<String> labels = new ArrayList<>(providers.size());
        for (MusicContextProvider p : providers) {
            labels.add(p.id() + "(" + p.priority() + ")");
        }
        return labels;
    }

    public String describePersonalSource(UUID playerUuid) {
        PersonalState st = personalTracks.get(playerUuid);
        if (st == null) {
            return "無（使用區域／廣播層）";
        }
        MusicModels.PlaybackQueue q = st.queue();
        return switch (q.sourceType()) {
            case PLAYLIST -> {
                MusicModels.MusicPlaylist pl = library.getPlaylist(q.sourceId());
                String name = (pl != null) ? stripColor(pl.title()) : (q.sourceId() != null ? q.sourceId() : "歌單");
                int size = q.trackIds().size();
                int pos = size > 0 ? Math.min(q.currentIndex() + 1, size) : 0;
                yield "歌單：" + name + (q.shuffled() ? "（隨機）" : "") + "（" + pos + "/" + size + "）";
            }
            case FAVORITES -> {
                int size = q.trackIds().size();
                int pos = size > 0 ? Math.min(q.currentIndex() + 1, size) : 0;
                yield "我的收藏" + (q.shuffled() ? "（隨機）" : "") + "（" + pos + "/" + size + "）";
            }
            case CATEGORY -> "分類：" + (q.sourceId() != null ? q.sourceId() : "all");
            case ALL -> "全曲庫";
        };
    }

    public boolean playPersonal(Player player, String trackId, @Nullable String categoryFilter) {
        if (!config.enabled() || player == null) return false;
        MusicModels.MusicTrack track = library.get(trackId);
        if (track == null) return false;
        if (!hasTrackPermission(player, track)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 你沒有播放此曲目的權限。"));
            return false;
        }
        String normCat = (categoryFilter == null || categoryFilter.isBlank() || "all".equalsIgnoreCase(categoryFilter))
                ? null : categoryFilter.trim().toLowerCase(Locale.ROOT);
        MusicModels.PlaybackQueue queue = new MusicModels.PlaybackQueue(
                normCat == null ? MusicModels.PlaybackSourceType.ALL : MusicModels.PlaybackSourceType.CATEGORY,
                normCat,
                List.of(),
                0,
                false
        );
        long seq = requestSeqCounter.incrementAndGet();
        personalTracks.put(player.getUniqueId(), new PersonalState(track.normalizedId(), queue, seq));
        unmuteIfMuted(player);
        refreshPlayer(player, true);
        return true;
    }

    public boolean playPlaylist(Player player, String playlistId, @Nullable String startTrackId, @Nullable Boolean shuffleOverride) {
        if (!config.enabled() || player == null) return false;
        MusicModels.MusicPlaylist playlist = library.getPlaylist(playlistId);
        if (playlist == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 找不到歌單：&f" + playlistId));
            return false;
        }
        if (playlist.permission() != null && !player.hasPermission(playlist.permission())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[音樂] 你沒有播放歌單「" + stripColor(playlist.title()) + "」的權限。"));
            return false;
        }
        List<String> validIds = new ArrayList<>();
        for (MusicModels.MusicTrack t : library.tracksInPlaylist(playlist.normalizedId())) {
            if (hasTrackPermission(player, t)) {
                validIds.add(t.normalizedId());
            }
        }
        if (validIds.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[音樂] 歌單「" + stripColor(playlist.title()) + "」目前沒有可播放的曲目。"));
            return false;
        }
        boolean shuffled = (shuffleOverride != null) ? shuffleOverride : playlist.shuffleDefault();
        MusicModels.PlaybackQueue queue = createQueueSnapshot(
                MusicModels.PlaybackSourceType.PLAYLIST,
                playlist.normalizedId(),
                validIds,
                startTrackId,
                shuffled,
                ThreadLocalRandom.current()
        );
        String firstTrackId = queue.trackIds().get(queue.currentIndex());
        long seq = requestSeqCounter.incrementAndGet();
        personalTracks.put(player.getUniqueId(), new PersonalState(firstTrackId, queue, seq));
        unmuteIfMuted(player);
        refreshPlayer(player, true);
        return true;
    }

    public boolean playFavorites(Player player, @Nullable String startTrackId, boolean shuffle) {
        if (!config.enabled() || player == null) return false;
        var settings = repository.getSettings(player.getUniqueId());
        List<String> validIds = new ArrayList<>();
        for (String favId : settings.favorites()) {
            MusicModels.MusicTrack t = library.get(favId);
            if (t != null && hasTrackPermission(player, t)) {
                validIds.add(t.normalizedId());
            }
        }
        if (validIds.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[音樂] 你的收藏清單目前沒有可播放的曲目。"));
            return false;
        }
        MusicModels.PlaybackQueue queue = createQueueSnapshot(
                MusicModels.PlaybackSourceType.FAVORITES,
                null,
                validIds,
                startTrackId,
                shuffle,
                ThreadLocalRandom.current()
        );
        String firstTrackId = queue.trackIds().get(queue.currentIndex());
        long seq = requestSeqCounter.incrementAndGet();
        personalTracks.put(player.getUniqueId(), new PersonalState(firstTrackId, queue, seq));
        unmuteIfMuted(player);
        refreshPlayer(player, true);
        return true;
    }

    public void stopPersonal(Player player) {
        if (player == null) return;
        personalTracks.remove(player.getUniqueId());
        requestSeqCounter.incrementAndGet();
        refreshPlayer(player, true);
    }

    public boolean nextPersonal(Player player) {
        if (!config.enabled() || player == null) return false;
        PersonalState cur = personalTracks.get(player.getUniqueId());
        if (cur != null && cur.queue().hasSnapshot()) {
            return stepPersonalQueue(player, cur, +1, true);
        }
        String cat = (cur != null && cur.queue().sourceType() == MusicModels.PlaybackSourceType.CATEGORY)
                ? cur.queue().sourceId() : null;
        String curId = cur != null ? cur.trackId() : null;
        MusicModels.MusicTrack next = library.nextTrack(curId, cat);
        return next != null && playPersonal(player, next.id(), cat);
    }

    public boolean prevPersonal(Player player) {
        if (!config.enabled() || player == null) return false;
        PersonalState cur = personalTracks.get(player.getUniqueId());
        if (cur != null && cur.queue().hasSnapshot()) {
            var settings = repository.getSettings(player.getUniqueId());
            if (settings.repeatMode() == MusicModels.RepeatMode.OFF && cur.queue().currentIndex() == 0) {
                // 手動 prevPersonal 在 index == 0 且 OFF 時停在 0 重播
                String firstId = cur.queue().trackIds().get(0);
                long seq = requestSeqCounter.incrementAndGet();
                personalTracks.put(player.getUniqueId(), new PersonalState(firstId, cur.queue(), seq));
                activeResolved.remove(player.getUniqueId());
                refreshPlayer(player, true);
                return true;
            }
            return stepPersonalQueue(player, cur, -1, true);
        }
        String cat = (cur != null && cur.queue().sourceType() == MusicModels.PlaybackSourceType.CATEGORY)
                ? cur.queue().sourceId() : null;
        String curId = cur != null ? cur.trackId() : null;
        MusicModels.MusicTrack prev = library.prevTrack(curId, cat);
        return prev != null && playPersonal(player, prev.id(), cat);
    }

    private boolean stepPersonalQueue(Player player, PersonalState cur, int step, boolean wrap) {
        QueueAdvanceResult res = advanceQueue(cur.queue(), step, wrap, id -> isTrackIdPlayableForPlayer(player, id));
        if (!res.found()) {
            if (res.reachedEnd()) {
                stopPersonal(player);
            } else {
                stopPersonal(player);
                player.sendMessage(BaseMenu.colorizeItemText("&e[音樂] 佇列內目前沒有可播放的曲目，已停止個人播放。"));
            }
            return false;
        }
        MusicModels.PlaybackQueue nextQueue = new MusicModels.PlaybackQueue(
                cur.queue().sourceType(),
                cur.queue().sourceId(),
                cur.queue().trackIds(),
                res.nextIndex(),
                cur.queue().shuffled()
        );
        long seq = requestSeqCounter.incrementAndGet();
        personalTracks.put(player.getUniqueId(), new PersonalState(res.nextTrackId(), nextQueue, seq));
        // 若單曲歌單切歌到同一首，清掉 activeResolved 讓其重新開播
        if (res.nextTrackId().equalsIgnoreCase(cur.trackId())) {
            activeResolved.remove(player.getUniqueId());
        }
        refreshPlayer(player, true);
        return true;
    }

    public void setBroadcast(@Nullable String trackId) {
        this.broadcastTrackId = (trackId == null || trackId.isBlank()) ? null : trackId.trim().toLowerCase(Locale.ROOT);
        for (Player p : Bukkit.getOnlinePlayers()) {
            refreshPlayer(p, true);
        }
    }

    public void refreshPlayerVolume(Player player) {
        var settings = repository.getSettings(player.getUniqueId());
        if (settings.muted()) {
            stopEngines(player);
            activeResolved.remove(player.getUniqueId());
            return;
        }
        float vol = settings.volumePercent() / 100.0f;
        soundEngine.updateVolume(player, vol);
        nbsEngine.updateVolume(player, vol);
        if (!activeResolved.containsKey(player.getUniqueId())) {
            refreshPlayer(player, true);
        }
    }

    public void handleQuit(UUID playerUuid) {
        personalTracks.remove(playerUuid);
        contextPlaylists.remove(playerUuid);
        activeResolved.remove(playerUuid);
        contextDebounce.remove(playerUuid);
        lastStableContextKey.remove(playerUuid);
        playbackRequestSeq.remove(playerUuid);
        Player p = Bukkit.getPlayer(playerUuid);
        if (p != null) {
            stopEngines(p);
        }
    }

    public void refreshPlayer(Player player, boolean immediate) {
        if (!config.enabled() || player == null || !player.isOnline()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        var settings = repository.getSettings(uuid);
        PersonalState personal = personalTracks.get(uuid);
        MusicModels.MusicContextMatch rawMatch = findHighestContextMatch(player);

        if (!immediate && rawMatch != null) {
            String prevStable = lastStableContextKey.get(uuid);
            if (!rawMatch.contextKey().equals(prevStable)) {
                long now = System.currentTimeMillis();
                DebounceState ds = contextDebounce.get(uuid);
                if (ds == null || !ds.candidateKey().equals(rawMatch.contextKey())) {
                    contextDebounce.put(uuid, new DebounceState(rawMatch.contextKey(), now));
                    return;
                }
                if (!isDebounceSatisfied(ds.firstSeenMs(), now, config.contextSwitchDebounceMs())) {
                    return;
                }
                contextDebounce.remove(uuid);
                lastStableContextKey.put(uuid, rawMatch.contextKey());
            }
        } else if (rawMatch != null) {
            contextDebounce.remove(uuid);
            lastStableContextKey.put(uuid, rawMatch.contextKey());
        } else {
            contextDebounce.remove(uuid);
            lastStableContextKey.remove(uuid);
            contextPlaylists.remove(uuid);
        }

        MusicModels.MusicContextMatch effectiveMatch = resolveContextPlaylistMatch(player, rawMatch);

        MusicModels.ResolvedPlayback resolved = resolveLayeredTrack(
                library,
                settings,
                personal != null ? personal.trackId() : null,
                effectiveMatch,
                broadcastTrackId,
                track -> canClientPlay(player, track)
        );

        MusicModels.ResolvedPlayback current = activeResolved.get(uuid);
        if (current != null
                && current.layer() == resolved.layer()
                && ((current.effectiveTrack() == null && resolved.effectiveTrack() == null)
                || (current.effectiveTrack() != null && resolved.effectiveTrack() != null
                && current.effectiveTrack().id().equals(resolved.effectiveTrack().id())))) {
            if (current.loop() != resolved.loop()) {
                activeResolved.put(uuid, resolved);
                soundEngine.setLoop(player, resolved.loop());
                nbsEngine.setLoop(player, resolved.loop());
            }
            return;
        }

        stopEngines(player);
        if (!resolved.isPlaying()) {
            activeResolved.remove(uuid);
            return;
        }

        long expectedSeq = requestSeqCounter.incrementAndGet();
        playbackRequestSeq.put(uuid, expectedSeq);
        activeResolved.put(uuid, resolved);
        float volMult = settings.volumePercent() / 100.0f;
        MusicModels.MusicTrack track = resolved.effectiveTrack();
        if (nbsEngine.supports(track)) {
            nbsEngine.start(player, track, volMult, resolved.loop(),
                    () -> isRequestSeqCurrent(expectedSeq, playbackRequestSeq.get(uuid)));
        } else {
            soundEngine.start(player, track, volMult, resolved.loop());
        }
        sendNowPlayingIfConfigured(player, settings, track);
    }

    /**
     * 若情境提供者回傳 {@code playlist:<id>}，為該玩家維護一份情境歌單佇列快照並展開成實際單曲；
     * 多曲歌單設 {@code loop = false} 以便播完自動輪播下一首，單曲歌單則設 {@code loop = true}。
     */
    private @Nullable MusicModels.MusicContextMatch resolveContextPlaylistMatch(
            Player player,
            @Nullable MusicModels.MusicContextMatch rawMatch
    ) {
        UUID uuid = player.getUniqueId();
        if (rawMatch == null || !MusicModels.isPlaylistReference(rawMatch.trackId())) {
            contextPlaylists.remove(uuid);
            return rawMatch;
        }
        String playlistId = MusicModels.extractPlaylistId(rawMatch.trackId());
        if (playlistId == null) {
            contextPlaylists.remove(uuid);
            return null;
        }
        MusicModels.MusicPlaylist playlist = library.getPlaylist(playlistId);
        if (playlist == null) {
            contextPlaylists.remove(uuid);
            return null;
        }
        ContextPlaylistState existing = contextPlaylists.get(uuid);
        if (existing == null
                || !existing.contextKey().equals(rawMatch.contextKey())
                || !existing.playlistId().equals(playlist.normalizedId())
                || existing.trackIds().isEmpty()) {
            List<String> validIds = new ArrayList<>();
            for (MusicModels.MusicTrack t : library.tracksInPlaylist(playlist.normalizedId())) {
                if (hasTrackPermission(player, t)) {
                    validIds.add(t.normalizedId());
                }
            }
            if (validIds.isEmpty()) {
                contextPlaylists.remove(uuid);
                return null;
            }
            // 情境綁定歌單預設隨機洗牌開播（若歌單顯式有設多首則洗牌）
            List<String> copy = new ArrayList<>(validIds);
            boolean shuffle = copy.size() > 1;
            if (shuffle) {
                Collections.shuffle(copy, ThreadLocalRandom.current());
            }
            existing = new ContextPlaylistState(rawMatch.contextKey(), playlist.normalizedId(), List.copyOf(copy), 0, shuffle);
            contextPlaylists.put(uuid, existing);
        }

        int idx = Math.clamp(existing.currentIndex(), 0, existing.trackIds().size() - 1);
        String currentTrackId = existing.trackIds().get(idx);
        boolean shouldLoopSingle = existing.trackIds().size() <= 1 && rawMatch.loop();
        return new MusicModels.MusicContextMatch(
                rawMatch.providerId(),
                rawMatch.contextKey(),
                currentTrackId,
                shouldLoopSingle
        );
    }

    private void pollContexts() {
        if (!config.enabled()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            refreshPlayer(p, false);
        }
    }

    /** 純邏輯判斷播完的曲目是否屬於目前個人層（含 fallback 降級曲目），供離線單元測試。 */
    public static boolean isFinishedTrackPersonal(
            @Nullable String personalTrackId,
            @Nullable MusicModels.ResolvedPlayback active,
            @Nullable String finishedTrackId
    ) {
        if (personalTrackId == null || finishedTrackId == null) {
            return false;
        }
        if (personalTrackId.equalsIgnoreCase(finishedTrackId)) {
            return true;
        }
        return active != null
                && active.layer() == MusicModels.MusicLayer.PERSONAL
                && active.effectiveTrack() != null
                && active.effectiveTrack().id().equalsIgnoreCase(finishedTrackId);
    }

    private void handleTrackFinished(UUID uuid, MusicModels.MusicTrack finished) {
        Player player = Bukkit.getPlayer(uuid);
        if (player == null || !player.isOnline()) return;
        PersonalState personal = personalTracks.get(uuid);
        MusicModels.ResolvedPlayback active = activeResolved.get(uuid);
        if (personal == null || !isFinishedTrackPersonal(personal.trackId(), active, finished != null ? finished.id() : null)) {
            // 情境歌單輪播：若目前正處於 CONTEXT 且有對應情境歌單快照，順延下一首
            if (active != null && active.layer() == MusicModels.MusicLayer.CONTEXT) {
                ContextPlaylistState ctxState = contextPlaylists.get(uuid);
                if (ctxState != null && !ctxState.trackIds().isEmpty()) {
                    MusicModels.PlaybackQueue pseudoQueue = new MusicModels.PlaybackQueue(
                            MusicModels.PlaybackSourceType.PLAYLIST,
                            ctxState.playlistId(),
                            ctxState.trackIds(),
                            ctxState.currentIndex(),
                            ctxState.shuffled()
                    );
                    QueueAdvanceResult res = advanceQueue(pseudoQueue, +1, true, id -> isTrackIdPlayableForPlayer(player, id));
                    if (res.found()) {
                        contextPlaylists.put(uuid, new ContextPlaylistState(
                                ctxState.contextKey(),
                                ctxState.playlistId(),
                                ctxState.trackIds(),
                                res.nextIndex(),
                                ctxState.shuffled()
                        ));
                    } else {
                        contextPlaylists.remove(uuid);
                    }
                }
            }
            activeResolved.remove(uuid);
            refreshPlayer(player, true);
            return;
        }

        var settings = repository.getSettings(uuid);
        if (settings.repeatMode() == MusicModels.RepeatMode.REPEAT_ONE) {
            activeResolved.remove(uuid);
            refreshPlayer(player, true);
            return;
        }
        if (personal.queue().hasSnapshot()) {
            // 決策 1A：OFF 下自動播完單輪後停止（不改寫 RepeatMode）；REPEAT_LIST 則繞回循環
            boolean wrap = (settings.repeatMode() == MusicModels.RepeatMode.REPEAT_LIST);
            stepPersonalQueue(player, personal, +1, wrap);
            return;
        }
        if (settings.repeatMode() == MusicModels.RepeatMode.REPEAT_LIST) {
            nextPersonal(player);
        } else {
            personalTracks.remove(uuid);
            activeResolved.remove(uuid);
            refreshPlayer(player, true);
        }
    }

    private @Nullable MusicModels.MusicContextMatch findHighestContextMatch(Player player) {
        for (MusicContextProvider provider : providers) {
            MusicModels.MusicContextMatch match = provider.match(player);
            if (match != null && match.trackId() != null && !match.trackId().isBlank()) {
                return match;
            }
        }
        return null;
    }

    private boolean isTrackIdPlayableForPlayer(Player player, String trackId) {
        MusicModels.MusicTrack track = library.get(trackId);
        if (track == null || !hasTrackPermission(player, track)) {
            return false;
        }
        return library.resolvePlayable(trackId, t -> canClientPlay(player, t)).track() != null;
    }

    private boolean hasTrackPermission(Player player, MusicModels.MusicTrack track) {
        return track.permission() == null || track.permission().isBlank() || player.hasPermission(track.permission());
    }

    private boolean canClientPlay(Player player, MusicModels.MusicTrack track) {
        if (!hasTrackPermission(player, track)) {
            return false;
        }
        boolean bedrock = InputValidator.isBedrockPlayer(player);
        ResourcePackManager rpm = plugin.getResourcePackManager();
        boolean javaLoaded = rpm != null && rpm.hasLoadedPack(player);
        boolean nbsExists = (track.type() != MusicModels.TrackType.NBS) || nbsEngine.canLoad(track);
        return isTrackPlayableForClient(track, bedrock, javaLoaded, config.bedrockPackAssumedLoaded(), nbsExists);
    }

    private void unmuteIfMuted(Player player) {
        var settings = repository.getSettings(player.getUniqueId());
        if (settings.muted()) {
            repository.updateSettings(settings.withMuted(false));
        }
    }

    private void stopEngines(Player player) {
        soundEngine.stop(player);
        nbsEngine.stop(player);
    }

    private void sendNowPlayingIfConfigured(Player player, MusicModels.PlayerMusicSettings settings, MusicModels.MusicTrack track) {
        MusicModels.NowPlayingMode mode = (settings.nowPlayingMode() != MusicModels.NowPlayingMode.NONE)
                ? settings.nowPlayingMode()
                : config.nowPlayingMode();
        if (mode == MusicModels.NowPlayingMode.NONE) {
            return;
        }
        var msg = BaseMenu.colorizeItemText("&d♪ 正在播放：&f" + track.title());
        switch (mode) {
            case ACTIONBAR -> player.sendActionBar(msg);
            case CHAT -> player.sendMessage(msg);
            case BOSSBAR -> player.sendActionBar(msg);
            default -> {
            }
        }
    }

    private static String stripColor(@Nullable String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }
}
