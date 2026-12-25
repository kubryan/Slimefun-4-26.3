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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 分層優先級調度器（{@code PERSONAL > CONTEXT > BROADCAST}）、智慧降級、防抖與自動續播。
 */
public final class MusicPlaybackCoordinator {

    private record PersonalState(String trackId, @Nullable String categoryFilter) {
    }

    private record DebounceState(String candidateKey, long firstSeenMs) {
    }

    private final SFUtilityBridge plugin;
    private final MusicLibrary library;
    private final MusicRepository repository;
    private final SoundTrackEngine soundEngine;
    private final NbsPlaybackEngine nbsEngine;

    private final List<MusicContextProvider> providers = new ArrayList<>();
    private final Map<UUID, PersonalState> personalTracks = new ConcurrentHashMap<>();
    private final Map<UUID, MusicModels.ResolvedPlayback> activeResolved = new ConcurrentHashMap<>();
    private final Map<UUID, DebounceState> contextDebounce = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastStableContextKey = new ConcurrentHashMap<>();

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
        contextDebounce.clear();
        lastStableContextKey.clear();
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

    public boolean playPersonal(Player player, String trackId, @Nullable String categoryFilter) {
        if (!config.enabled() || player == null) return false;
        MusicModels.MusicTrack track = library.get(trackId);
        if (track == null) return false;
        personalTracks.put(player.getUniqueId(), new PersonalState(track.normalizedId(), categoryFilter));
        // 若手動點歌前是靜音，貼心解除靜音
        var settings = repository.getSettings(player.getUniqueId());
        if (settings.muted()) {
            repository.updateSettings(settings.withMuted(false));
        }
        refreshPlayer(player, true);
        return true;
    }

    public void stopPersonal(Player player) {
        if (player == null) return;
        personalTracks.remove(player.getUniqueId());
        refreshPlayer(player, true);
    }

    public boolean nextPersonal(Player player) {
        PersonalState cur = personalTracks.get(player.getUniqueId());
        String cat = cur != null ? cur.categoryFilter() : null;
        String curId = cur != null ? cur.trackId() : null;
        MusicModels.MusicTrack next = library.nextTrack(curId, cat);
        return next != null && playPersonal(player, next.id(), cat);
    }

    public boolean prevPersonal(Player player) {
        PersonalState cur = personalTracks.get(player.getUniqueId());
        String cat = cur != null ? cur.categoryFilter() : null;
        String curId = cur != null ? cur.trackId() : null;
        MusicModels.MusicTrack prev = library.prevTrack(curId, cat);
        return prev != null && playPersonal(player, prev.id(), cat);
    }

    public void setBroadcast(@Nullable String trackId) {
        this.broadcastTrackId = (trackId == null || trackId.isBlank()) ? null : trackId.trim().toLowerCase();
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
        activeResolved.remove(playerUuid);
        contextDebounce.remove(playerUuid);
        lastStableContextKey.remove(playerUuid);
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
        MusicModels.MusicContextMatch match = findHighestContextMatch(player);

        if (!immediate && match != null) {
            String prevStable = lastStableContextKey.get(uuid);
            if (!match.contextKey().equals(prevStable)) {
                long now = System.currentTimeMillis();
                DebounceState ds = contextDebounce.get(uuid);
                if (ds == null || !ds.candidateKey().equals(match.contextKey())) {
                    contextDebounce.put(uuid, new DebounceState(match.contextKey(), now));
                    return;
                }
                if (!isDebounceSatisfied(ds.firstSeenMs(), now, config.contextSwitchDebounceMs())) {
                    return;
                }
                contextDebounce.remove(uuid);
                lastStableContextKey.put(uuid, match.contextKey());
            }
        } else if (match != null) {
            contextDebounce.remove(uuid);
            lastStableContextKey.put(uuid, match.contextKey());
        } else {
            contextDebounce.remove(uuid);
            lastStableContextKey.remove(uuid);
        }

        MusicModels.ResolvedPlayback resolved = resolveLayeredTrack(
                library,
                settings,
                personal != null ? personal.trackId() : null,
                match,
                broadcastTrackId,
                track -> canClientPlay(player, track)
        );

        MusicModels.ResolvedPlayback current = activeResolved.get(uuid);
        if (current != null
                && current.layer() == resolved.layer()
                && ((current.effectiveTrack() == null && resolved.effectiveTrack() == null)
                || (current.effectiveTrack() != null && resolved.effectiveTrack() != null
                && current.effectiveTrack().id().equals(resolved.effectiveTrack().id())))) {
            // 若玩家在曲目播放中切換 RepeatMode，即時同步更新引擎的 loop 狀態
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

        activeResolved.put(uuid, resolved);
        float volMult = settings.volumePercent() / 100.0f;
        MusicModels.MusicTrack track = resolved.effectiveTrack();
        if (nbsEngine.supports(track)) {
            nbsEngine.start(player, track, volMult, resolved.loop());
        } else {
            soundEngine.start(player, track, volMult, resolved.loop());
        }
        sendNowPlayingIfConfigured(player, settings, track);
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
            // 非個人曲目（單次廣播或單次情境），重新評估回到下層
            activeResolved.remove(uuid);
            refreshPlayer(player, true);
            return;
        }
        var settings = repository.getSettings(uuid);
        if (settings.repeatMode() == MusicModels.RepeatMode.REPEAT_ONE) {
            activeResolved.remove(uuid);
            refreshPlayer(player, true);
        } else if (settings.repeatMode() == MusicModels.RepeatMode.REPEAT_LIST) {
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

    private boolean canClientPlay(Player player, MusicModels.MusicTrack track) {
        if (track.permission() != null && !track.permission().isBlank() && !player.hasPermission(track.permission())) {
            return false;
        }
        boolean bedrock = InputValidator.isBedrockPlayer(player);
        ResourcePackManager rpm = plugin.getResourcePackManager();
        boolean javaLoaded = rpm != null && rpm.hasLoadedPack(player);
        boolean nbsExists = (track.type() != MusicModels.TrackType.NBS) || nbsEngine.canLoad(track);
        return isTrackPlayableForClient(track, bedrock, javaLoaded, config.bedrockPackAssumedLoaded(), nbsExists);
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
            case BOSSBAR -> player.sendActionBar(msg); // 輕量相容：避免額外常駐 BossBar 干擾既有 UI
            default -> {
            }
        }
    }
}
