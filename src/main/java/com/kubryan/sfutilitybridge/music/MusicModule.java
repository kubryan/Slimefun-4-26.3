package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.music.provider.EnvironmentMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.WorldMusicProvider;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 音樂系統統一門面模組（{@link BridgeModule} id = {@code "music"}）。
 * Phase 1 已內建 {@link WorldMusicProvider}，並保留 {@link #registerContextProvider(MusicContextProvider)} 供未來擴充。
 */
public final class MusicModule implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final MusicLibrary library;
    private final MusicRepository repository;
    private final SoundTrackEngine soundEngine;
    private final NbsPlaybackEngine nbsEngine;
    private final MusicPlaybackCoordinator coordinator;
    private volatile MusicConfig config;

    public MusicModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = MusicConfig.from(plugin.getConfig());
        this.library = new MusicLibrary();
        this.library.reload(config.tracks());
        this.repository = new MusicRepository(plugin);
        this.repository.setDefaultNowPlayingMode(config.nowPlayingMode());
        this.soundEngine = new SoundTrackEngine(plugin);
        this.nbsEngine = new NbsPlaybackEngine(plugin);
        this.coordinator = new MusicPlaybackCoordinator(plugin, library, repository, soundEngine, nbsEngine, config);
        this.coordinator.registerProvider(new WorldMusicProvider(() -> this.config));
        this.coordinator.registerProvider(new EnvironmentMusicProvider(() -> this.config));
        ensureMusicFolder();
    }

    private void ensureMusicFolder() {
        File dir = new File(plugin.getDataFolder(), "music");
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    @Override
    public String id() {
        return "music";
    }

    @Override
    public String displayName() {
        return "音樂系統";
    }

    public MusicConfig config() {
        return config;
    }

    public MusicLibrary getLibrary() {
        return library;
    }

    public MusicRepository getRepository() {
        return repository;
    }

    public MusicPlaybackCoordinator getCoordinator() {
        return coordinator;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public void registerContextProvider(MusicContextProvider provider) {
        coordinator.registerProvider(provider);
    }

    public void initializeDatabase() {
        repository.initialize();
    }

    public void start() {
        validateLibraryAndLog();
        coordinator.start();
    }

    @Override
    public void reload() {
        this.config = MusicConfig.from(plugin.getConfig());
        this.library.reload(config.tracks());
        this.repository.setDefaultNowPlayingMode(config.nowPlayingMode());
        validateLibraryAndLog();
        coordinator.reload(config);
    }

    public void shutdown() {
        coordinator.shutdown();
        repository.shutdown();
    }

    private void validateLibraryAndLog() {
        List<String> warnings = library.validateFallbacks();
        for (String w : warnings) {
            plugin.getLogger().warning("[Music] " + w);
        }
        plugin.getLogger().info("[Music] 已載入 " + library.all().size() + " 首曲目（偏好儲存："
                + (repository.isUsingDatabase() ? "資料庫" : "YAML 備援") + "）。");
    }

    public void openMenu(Player player) {
        if (!config.enabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e音樂系統目前未啟用（gameplay/music.yml）。"));
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openMusicForm(player)) {
            return;
        }
        new MusicMenu(plugin, player, this).open();
    }

    public boolean toggleFavorite(Player player, String trackId) {
        var settings = repository.getSettings(player.getUniqueId());
        String norm = trackId.trim().toLowerCase();
        Set<String> next = new LinkedHashSet<>(settings.favorites());
        boolean added;
        if (next.contains(norm)) {
            next.remove(norm);
            added = false;
        } else {
            if (next.size() >= config.maxFavoritesPerPlayer()) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[音樂] 收藏上限已滿（" + config.maxFavoritesPerPlayer() + " 首），請先移除部分收藏。"));
                return false;
            }
            next.add(norm);
            added = true;
        }
        repository.updateSettings(settings.withFavorites(next));
        return added;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!config.enabled()) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                coordinator.refreshPlayer(player, true);
            }
        }, 25L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        if (!config.enabled()) return;
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                coordinator.refreshPlayer(player, false);
            }
        }, 10L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        coordinator.handleQuit(event.getPlayer().getUniqueId());
    }
}
