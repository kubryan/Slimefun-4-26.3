package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.config.CommentPreservingYamlMerger;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.music.provider.BiomeMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.DynamicEnvironmentMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.EnvironmentMusicProvider;
import com.kubryan.sfutilitybridge.music.provider.WorldMusicProvider;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;

/**
 * 音樂系統統一門面模組（{@link BridgeModule} id = {@code "music"}）。
 * <p>
 * 內建多層情境提供者：
 * <ul>
 *     <li>{@link DynamicEnvironmentMusicProvider}（130：釣魚／雷雨／下雨）</li>
 *     <li>{@link BiomeMusicProvider}（120：生態域專屬 BGM）</li>
 *     <li>{@link EnvironmentMusicProvider}（100：主世界日夜）</li>
 *     <li>{@link WorldMusicProvider}（10：世界預設）</li>
 * </ul>
 * 另支援從建置期本地打包進 JAR 的 {@code bundled-music/} 與 {@code gameplay/music-local.yml} 執行增量補齊與疊加載入。
 */
public final class MusicModule implements BridgeModule, Listener {

    public static final String BUNDLED_MUSIC_INDEX = "bundled-music/index.txt";
    public static final String BUNDLED_MUSIC_PREFIX = "bundled-music/";
    public static final String LOCAL_MUSIC_CONFIG_PATH = "gameplay/music-local.yml";

    private final SFUtilityBridge plugin;
    private final MusicLibrary library;
    private final MusicRepository repository;
    private final SoundTrackEngine soundEngine;
    private final NbsPlaybackEngine nbsEngine;
    private final MusicPlaybackCoordinator coordinator;
    private volatile MusicConfig config;

    public MusicModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        ensureMusicFolder();
        extractBundledMusicFiles();
        this.config = loadEffectiveConfig();
        this.library = new MusicLibrary();
        this.library.reload(config.tracks(), config.playlists());
        this.repository = new MusicRepository(plugin);
        this.repository.setDefaultNowPlayingMode(config.nowPlayingMode());
        this.soundEngine = new SoundTrackEngine(plugin);
        this.nbsEngine = new NbsPlaybackEngine(plugin);
        this.coordinator = new MusicPlaybackCoordinator(plugin, library, repository, soundEngine, nbsEngine, config);
        this.coordinator.registerProvider(new DynamicEnvironmentMusicProvider(() -> this.config));
        this.coordinator.registerProvider(new BiomeMusicProvider(() -> this.config));
        this.coordinator.registerProvider(new EnvironmentMusicProvider(() -> this.config));
        this.coordinator.registerProvider(new WorldMusicProvider(() -> this.config));
    }

    private void ensureMusicFolder() {
        File dir = new File(plugin.getDataFolder(), "music");
        if (!dir.exists()) {
            dir.mkdirs();
        }
    }

    /**
     * 增量釋放建置期打包進 JAR 的本地 {@code .nbs} 樂譜至 {@code plugins/SFUtilityBridge/music/}
     * （僅補齊不存在的新檔，不覆蓋服主已手動修改的同名檔案）。
     */
    private void extractBundledMusicFiles() {
        try (InputStream indexStream = plugin.getResource(BUNDLED_MUSIC_INDEX)) {
            if (indexStream == null) {
                return;
            }
            Path musicDir = plugin.getDataFolder().toPath().resolve("music").normalize();
            Files.createDirectories(musicDir);
            int extracted = 0;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(indexStream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String fileName = line.trim();
                    if (fileName.isEmpty() || fileName.startsWith("#")) {
                        continue;
                    }
                    String safeName = Path.of(fileName).getFileName().toString();
                    if (!safeName.equals(fileName)) {
                        continue;
                    }
                    Path target = musicDir.resolve(safeName).normalize();
                    if (!target.startsWith(musicDir) || Files.exists(target)) {
                        continue;
                    }
                    try (InputStream songStream = plugin.getResource(BUNDLED_MUSIC_PREFIX + safeName)) {
                        if (songStream != null) {
                            Files.copy(songStream, target, StandardCopyOption.REPLACE_EXISTING);
                            extracted++;
                        }
                    }
                }
            }
            if (extracted > 0) {
                plugin.getLogger().info("[Music] 已自動釋放 " + extracted + " 首新增內建紅石樂譜至 plugins/SFUtilityBridge/music/。");
            }
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[Music] 釋放內建紅石樂譜時發生錯誤", ex);
        }
    }

    /**
     * 同步並載入選用的本地覆寫設定檔 {@code gameplay/music-local.yml}（若存在則疊加於 {@code gameplay/music.yml} 之上）。
     * <ul>
     *     <li>若 JAR 內含打包版本且伺服器端尚無該檔 → 自動釋出。</li>
     *     <li>若伺服器端已存在該檔且 JAR 內含打包版本 → 使用 {@link CommentPreservingYamlMerger} 增量補齊新曲目／歌單／情境鍵值，保留服主手改值。</li>
     * </ul>
     */
    private MusicConfig loadEffectiveConfig() {
        File localFile = new File(plugin.getDataFolder(), LOCAL_MUSIC_CONFIG_PATH);
        String bundledLocalYaml = readResourceText(LOCAL_MUSIC_CONFIG_PATH);
        if (bundledLocalYaml != null) {
            try {
                if (!localFile.exists()) {
                    if (localFile.getParentFile() != null) {
                        localFile.getParentFile().mkdirs();
                    }
                    Files.writeString(localFile.toPath(), bundledLocalYaml, StandardCharsets.UTF_8);
                    plugin.getLogger().info("[Music] 已自動釋出本地曲庫擴充設定：" + LOCAL_MUSIC_CONFIG_PATH);
                } else {
                    int added = CommentPreservingYamlMerger.mergeMissingKeys(localFile, bundledLocalYaml);
                    if (added > 0) {
                        plugin.getLogger().info("[Music] 已增量補齊 " + LOCAL_MUSIC_CONFIG_PATH + " 新增的 " + added + " 項設定鍵值（保留既有自訂值）。");
                    }
                }
            } catch (IOException ex) {
                plugin.getLogger().log(Level.WARNING, "[Music] 同步本地曲庫設定 " + LOCAL_MUSIC_CONFIG_PATH + " 失敗", ex);
            }
        }

        YamlConfiguration localOverlay = null;
        if (localFile.isFile()) {
            localOverlay = YamlConfiguration.loadConfiguration(localFile);
        }
        return MusicConfig.from(plugin.getConfig(), localOverlay, plugin.getLogger());
    }

    private @Nullable String readResourceText(String resourcePath) {
        try (InputStream in = plugin.getResource(resourcePath)) {
            if (in == null) {
                return null;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "[Music] 讀取內建資源失敗：" + resourcePath, ex);
            return null;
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
        nbsEngine.preloadAsync(library.all());
    }

    @Override
    public void reload() {
        extractBundledMusicFiles();
        this.config = loadEffectiveConfig();
        this.library.reload(config.tracks(), config.playlists());
        this.repository.setDefaultNowPlayingMode(config.nowPlayingMode());
        validateLibraryAndLog();
        coordinator.reload(config);
        nbsEngine.preloadAsync(library.all());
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
        List<String> playlistWarnings = library.validatePlaylists();
        for (String w : playlistWarnings) {
            plugin.getLogger().warning("[Music] " + w);
        }
        plugin.getLogger().info("[Music] 已載入 " + library.all().size() + " 首曲目、"
                + library.allPlaylists().size() + " 組歌單（偏好儲存："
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
