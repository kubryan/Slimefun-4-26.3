package com.kubryan.sfutilitybridge.music;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Java 54 格音樂播放器選單：
 * 支援智慧排序（預設「分類＋歌手」，紅石優先）、中文分類篩選、28 格分頁、歌單瀏覽／連播、我的收藏連播與單擊收藏模式。
 */
public final class MusicMenu extends BaseMenu {

    public enum ViewMode {
        ALL,
        FAVORITES,
        CATEGORY,
        PLAYLIST_INDEX,
        PLAYLIST_DETAIL
    }

    private static final int SIZE = 54;
    public static final int PAGE_SIZE = 28;
    public static final String DEFAULT_PLAIN_TITLE = "&8&lSFU 終端 &7| &d&l音樂播放器";
    public static final Key MUSIC_UI_FONT = Key.key("sfutilitybridge", "music_ui");
    public static final String GLYPH_SHIFT_LEFT_8 = "\uF808";
    public static final String GLYPH_BG = "\uE100";
    public static final String GLYPH_SHIFT_REWIND_TITLE = "\uF829";
    public static final String MODEL_EMPTY = "sfutilitybridge:music/empty";
    private static final String MODEL_PREFIX = "sfutilitybridge:music/";
    private static final int[] TRACK_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final MusicModule module;
    private final boolean packLoaded;
    private ViewMode viewMode = ViewMode.ALL;
    private @Nullable String selectedCategory = null;
    private @Nullable String selectedPlaylistId = null;
    private MusicCatalogSorter.SortMode sortMode = MusicCatalogSorter.SortMode.CATEGORY_ARTIST;
    private int page = 0;
    private boolean favoriteToggleMode = false;
    private final Map<Integer, java.util.function.Consumer<InventoryClickEvent>> actions = new HashMap<>();

    public MusicMenu(SFUtilityBridge plugin, Player viewer, MusicModule module) {
        this(plugin, viewer, module, isJavaVisualPackLoaded(plugin.getResourcePackManager(), viewer, module.config()));
    }

    private MusicMenu(SFUtilityBridge plugin, Player viewer, MusicModule module, boolean packLoaded) {
        super(plugin, viewer, buildMenuTitle(packLoaded, resolveRawTitle(plugin)), SIZE);
        this.module = module;
        this.packLoaded = packLoaded;
    }

    /** 嚴格以本插件專屬附加包狀態（或手動測試覆寫）判定是否啟用復古木質純視覺資源包，防止黏液科技主包誤判產生亂碼。 */
    public static boolean isJavaVisualPackLoaded(
            @Nullable ResourcePackManager rpm,
            @Nullable Player viewer,
            @Nullable MusicConfig config
    ) {
        if (config != null && config.javaUiPackAssumedLoaded()) {
            return true;
        }
        return rpm != null && viewer != null && rpm.hasLoadedPack(viewer);
    }

    /**
     * 純邏輯標題組裝（供 JUnit 5 離線驗證 QA 護欄 5）：
     * {@code packLoaded == false} 時保證不含任何私人用區 Unicode（{@code \uE100} / {@code \uF808}）。
     */
    public static Component buildMenuTitle(boolean packLoaded, String fallbackRawTitle) {
        String safeFallback = (fallbackRawTitle == null || fallbackRawTitle.isBlank())
                ? DEFAULT_PLAIN_TITLE
                : fallbackRawTitle;
        if (!packLoaded) {
            return colorizeTitle(safeFallback);
        }
        String cleanLabel = stripLegacyColor(safeFallback).trim();
        if (cleanLabel.isEmpty()) {
            cleanLabel = "♪ 音樂播放器";
        }
        Component bg = Component.text(GLYPH_SHIFT_LEFT_8 + GLYPH_BG + GLYPH_SHIFT_REWIND_TITLE)
                .font(MUSIC_UI_FONT)
                .color(NamedTextColor.WHITE)
                .shadowColor(ShadowColor.none());
        Component label = Component.text(cleanLabel)
                .font(Key.key("minecraft", "default"))
                .color(TextColor.color(0xEFE3C8))
                .shadowColor(ShadowColor.shadowColor(0xFF362013));
        return Component.empty().append(bg).append(label);
    }

    /**
     * 純邏輯 {@code item_model} 降級解析（供 JUnit 5 離線驗證 QA 護欄 5）：
     * {@code packLoaded == false} 時一律回傳 {@code null}，退回原版 Material 圖示。
     */
    public static @Nullable String resolveItemModelKey(boolean packLoaded, @Nullable String modelKey) {
        if (!packLoaded || modelKey == null || modelKey.isBlank()) {
            return null;
        }
        return modelKey.trim().toLowerCase(Locale.ROOT);
    }

    private static String resolveRawTitle(SFUtilityBridge plugin) {
        ConfigurationSection menuSection = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiSection("gui.music-menu")
                : plugin.getConfig().getConfigurationSection("gui.music-menu");
        return (menuSection != null)
                ? menuSection.getString("title", DEFAULT_PLAIN_TITLE)
                : DEFAULT_PLAIN_TITLE;
    }

    private static String stripLegacyColor(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }

    /** 純邏輯總頁數計算（供 JUnit 5 離線測試驗證 28/29 邊界）。 */
    public static int computeTotalPages(int itemCount, int pageSize) {
        if (itemCount <= 0 || pageSize <= 0) {
            return 1;
        }
        return (itemCount + pageSize - 1) / pageSize;
    }

    /** 純邏輯頁碼夾限（確保切換視圖或曲目變動後不越界）。 */
    public static int clampPage(int page, int totalPages) {
        return Math.clamp(page, 0, Math.max(0, totalPages - 1));
    }

    @Override
    protected void setupItems() {
        render();
    }

    private void switchView(ViewMode nextMode) {
        this.viewMode = nextMode;
        this.page = 0;
    }

    private void render() {
        inventory.clear();
        actions.clear();
        fillBorder();

        var settings = module.getRepository().getSettings(viewer.getUniqueId());
        var pb = module.getCoordinator().getActivePlayback(viewer.getUniqueId());
        var lib = module.getLibrary();

        List<MusicModels.MusicTrack> allVisibleTracks = lib.all().stream().filter(this::canViewTrack).toList();
        List<String> sortedCategories = MusicCatalogSorter.extractSortedCategories(allVisibleTracks);
        List<MusicModels.MusicPlaylist> accessiblePlaylists = getAccessiblePlaylists();
        List<MusicModels.MusicTrack> currentTracks = resolveCurrentTracks(settings, allVisibleTracks);

        int totalItems = (viewMode == ViewMode.PLAYLIST_INDEX) ? accessiblePlaylists.size() : currentTracks.size();
        int totalPages = computeTotalPages(totalItems, PAGE_SIZE);
        page = clampPage(page, totalPages);

        // 槽位 0：歌單詳情時返回歌單清單；其他曲目視圖提供排序切換
        if (viewMode == ViewMode.PLAYLIST_DETAIL) {
            placeItem(0, Material.ARROW, MODEL_PREFIX + "btn_back", "&7◀ 返回歌單清單", List.of("&7回到精選歌單總覽"), false, e -> {
                playClick();
                switchView(ViewMode.PLAYLIST_INDEX);
                render();
            });
        } else if (viewMode != ViewMode.PLAYLIST_INDEX) {
            placeItem(0, Material.HOPPER, MODEL_PREFIX + "btn_sort", "&b排序：&e" + sortMode.displayName(),
                    List.of(
                            "&7預設會將紅石曲目優先排列，同歌手整齊歸位",
                            "&8目前順序：分類＋歌手 → 依歌手 → 依曲名",
                            "",
                            "&a▸ 點擊切換排序方式"
                    ), false, e -> {
                        playClick();
                        sortMode = sortMode.next();
                        page = 0;
                        render();
                    });
        }

        // 頂排（1-8）：導覽、目前狀態與清單連播
        placeItem(1, Material.NETHER_STAR, MODEL_PREFIX + "tab_all",
                (viewMode == ViewMode.ALL ? "&a&l▶ " : "&f") + "全部曲目",
                List.of("&7顯示所有曲庫曲目（共 &e" + allVisibleTracks.size() + " &7首）",
                        "&8目前排序：" + sortMode.displayName()),
                viewMode == ViewMode.ALL, e -> {
                    playClick();
                    selectedCategory = null;
                    switchView(ViewMode.ALL);
                    render();
                });

        placeItem(2, Material.GOLD_INGOT, MODEL_PREFIX + "tab_favorites",
                (viewMode == ViewMode.FAVORITES ? "&e&l▶ " : "&f") + "我的收藏",
                List.of("&7目前收藏：&e" + settings.favorites().size() + " &7首", "&8點擊檢視並支援整份連播"),
                viewMode == ViewMode.FAVORITES, e -> {
                    playClick();
                    switchView(ViewMode.FAVORITES);
                    render();
                });

        placeItem(3, Material.BOOKSHELF, MODEL_PREFIX + "tab_playlists",
                ((viewMode == ViewMode.PLAYLIST_INDEX || viewMode == ViewMode.PLAYLIST_DETAIL) ? "&6&l▶ " : "&f") + "精選歌單",
                List.of("&7目前可用歌單：&e" + accessiblePlaylists.size() + " &7組", "&8點擊瀏覽主題歌單並支援順序／隨機連播"),
                viewMode == ViewMode.PLAYLIST_INDEX || viewMode == ViewMode.PLAYLIST_DETAIL, e -> {
                    playClick();
                    switchView(ViewMode.PLAYLIST_INDEX);
                    render();
                });

        List<String> statusLore = new ArrayList<>();
        if (pb.isPlaying() && pb.effectiveTrack() != null) {
            statusLore.add("&7目前曲目：&f" + pb.effectiveTrack().title());
            statusLore.add("&7來源層：&b" + pb.layer().displayName() + (pb.fallbackUsed() ? " &8（已智慧降級）" : ""));
        } else {
            statusLore.add("&7目前曲目：&8無播放中");
        }
        statusLore.add("&7個人佇列：&f" + module.getCoordinator().describePersonalSource(viewer.getUniqueId()));
        statusLore.add("&7音量：&e" + (settings.muted() ? "靜音" : settings.volumePercent() + "%")
                + " &8| &7循環：&f" + settings.repeatMode().displayName());
        statusLore.add("&7目前頁碼：&f" + (page + 1) + " / " + totalPages
                + (viewMode != ViewMode.PLAYLIST_INDEX && viewMode != ViewMode.PLAYLIST_DETAIL
                ? " &8| &7排序：&b" + sortMode.displayName() : ""));
        placeItem(4, Material.JUKEBOX, MODEL_PREFIX + "status_gramophone", "&d&l目前播放狀態", statusLore, pb.isPlaying(), null);

        // 槽位 5 與 7：在 FAVORITES 或 PLAYLIST_DETAIL 且非空時顯示順序／隨機連播
        boolean canPlayList = (viewMode == ViewMode.FAVORITES || viewMode == ViewMode.PLAYLIST_DETAIL) && !currentTracks.isEmpty();
        if (canPlayList) {
            placeItem(5, Material.EMERALD, MODEL_PREFIX + "btn_play_seq", "&a&l▶ 順序連播目前清單",
                    List.of("&7依清單順序連續播放全部 &e" + currentTracks.size() + " &7首"), false, e -> {
                        playClick();
                        if (viewMode == ViewMode.FAVORITES) {
                            module.getCoordinator().playFavorites(viewer, null, false);
                        } else if (selectedPlaylistId != null) {
                            module.getCoordinator().playPlaylist(viewer, selectedPlaylistId, null, false);
                        }
                        render();
                    });
            placeItem(7, Material.AMETHYST_SHARD, MODEL_PREFIX + "btn_play_shuffle", "&d&l✦ 隨機連播目前清單",
                    List.of("&7建立不重複洗牌佇列隨機播放 &e" + currentTracks.size() + " &7首"), false, e -> {
                        playClick();
                        if (viewMode == ViewMode.FAVORITES) {
                            module.getCoordinator().playFavorites(viewer, null, true);
                        } else if (selectedPlaylistId != null) {
                            module.getCoordinator().playPlaylist(viewer, selectedPlaylistId, null, true);
                        }
                        render();
                    });
        }

        // 槽位 6：中文分類篩選輪切（左鍵下一分類，右鍵重置回全部）
        if (!sortedCategories.isEmpty()) {
            String activeCatLabel = (viewMode == ViewMode.CATEGORY && selectedCategory != null)
                    ? MusicCatalogSorter.categoryDisplayName(selectedCategory)
                    : "全部";
            List<String> catLore = new ArrayList<>();
            catLore.add("&7左鍵：輪切下一個分類 ｜ 右鍵：回到全部");
            catLore.add("");
            for (String cat : sortedCategories) {
                long cnt = allVisibleTracks.stream()
                        .filter(t -> MusicCatalogSorter.effectiveCategory(t).equalsIgnoreCase(cat))
                        .count();
                boolean isSel = (viewMode == ViewMode.CATEGORY && cat.equalsIgnoreCase(selectedCategory));
                catLore.add((isSel ? "&a▶ " : "&8• ")
                        + (isSel ? "&e" : "&7") + MusicCatalogSorter.categoryDisplayName(cat)
                        + " &8(" + cnt + " 首)");
            }
            placeItem(6, Material.MUSIC_DISC_STRAD, MODEL_PREFIX + "tab_category",
                    (viewMode == ViewMode.CATEGORY ? "&a&l▶ " : "&f") + "分類篩選：&e" + activeCatLabel,
                    catLore,
                    viewMode == ViewMode.CATEGORY, e -> {
                        playClick();
                        if (e.isRightClick()) {
                            selectedCategory = null;
                            switchView(ViewMode.ALL);
                        } else if (viewMode != ViewMode.CATEGORY || selectedCategory == null) {
                            selectedCategory = sortedCategories.get(0);
                            switchView(ViewMode.CATEGORY);
                        } else {
                            int idx = sortedCategories.indexOf(selectedCategory);
                            selectedCategory = sortedCategories.get((idx + 1) % sortedCategories.size());
                            switchView(ViewMode.CATEGORY);
                        }
                        render();
                    });
        }

        // 槽位 8：單擊「收藏模式」切換（相容觸控／基岩玩家，不依賴右鍵）
        if (viewMode != ViewMode.PLAYLIST_INDEX) {
            placeItem(8, favoriteToggleMode ? Material.GLOWSTONE_DUST : Material.NETHER_WART,
                    MODEL_PREFIX + (favoriteToggleMode ? "btn_fav_mode_on" : "btn_fav_mode_off"),
                    favoriteToggleMode ? "&e&l★ 收藏模式：開啟" : "&7☆ 收藏模式：關閉",
                    List.of(
                            favoriteToggleMode ? "&e目前左鍵曲目會切換收藏狀態" : "&7目前左鍵曲目會直接播放",
                            "&8（Java 玩家亦可直接右鍵收藏）",
                            "&a▸ 點擊切換單擊行為"
                    ), favoriteToggleMode, e -> {
                        playClick();
                        favoriteToggleMode = !favoriteToggleMode;
                        render();
                    });
        }

        // 中央 28 格內容渲染
        int start = page * PAGE_SIZE;
        if (viewMode == ViewMode.PLAYLIST_INDEX) {
            renderPlaylistIndex(accessiblePlaylists, start);
        } else {
            renderTrackGrid(currentTracks, settings, pb, start);
        }

        // 側邊分頁按鈕（僅多頁時顯示）
        if (totalPages > 1) {
            if (page > 0) {
                placeItem(27, Material.SPECTRAL_ARROW, MODEL_PREFIX + "btn_page_prev", "&e◀ 上一頁",
                        List.of("&7前往第 " + page + " / " + totalPages + " 頁"), false, e -> {
                            playClick();
                            page = Math.max(0, page - 1);
                            render();
                        });
            }
            if (page + 1 < totalPages) {
                placeItem(35, Material.ARROW, MODEL_PREFIX + "btn_page_next", "&e下一頁 ▶",
                        List.of("&7前往第 " + (page + 2) + " / " + totalPages + " 頁"), false, e -> {
                            playClick();
                            page = Math.min(totalPages - 1, page + 1);
                            render();
                        });
            }
        }

        // 底部播放控制列（45–53）
        renderControlBar(settings);
    }

    private void renderPlaylistIndex(List<MusicModels.MusicPlaylist> playlists, int start) {
        if (playlists.isEmpty()) {
            placeItem(22, Material.PAPER, "&7目前沒有可用歌單",
                    List.of("&8請於 gameplay/music.yml 或 music-local.yml 新增 playlists"), false, null);
            return;
        }
        for (int i = 0; i < TRACK_SLOTS.length && (start + i) < playlists.size(); i++) {
            MusicModels.MusicPlaylist pl = playlists.get(start + i);
            int validCount = countAccessibleTracks(module.getLibrary().tracksInPlaylist(pl.normalizedId()));
            List<String> lore = new ArrayList<>();
            if (pl.description() != null) {
                lore.add("&7" + pl.description());
            }
            lore.add("&7收錄曲數：&e" + validCount + " &7首");
            lore.add("&7預設順序：&f" + (pl.shuffleDefault() ? "隨機洗牌" : "順序連播"));
            lore.add("");
            lore.add("&a▸ 點擊進入歌單瀏覽與播放");
            placeItem(TRACK_SLOTS[i], pl.icon(), pl.iconModel(), "&6♪ " + pl.title(), lore, false, e -> {
                playClick();
                selectedPlaylistId = pl.normalizedId();
                switchView(ViewMode.PLAYLIST_DETAIL);
                render();
            });
        }
    }

    private void renderTrackGrid(
            List<MusicModels.MusicTrack> tracks,
            MusicModels.PlayerMusicSettings settings,
            MusicModels.ResolvedPlayback pb,
            int start
    ) {
        if (tracks.isEmpty()) {
            String emptyHint = switch (viewMode) {
                case FAVORITES -> "&8右鍵曲目或開啟「收藏模式」點擊即可加入收藏";
                case PLAYLIST_DETAIL -> "&8此歌單內目前沒有可播放的曲目";
                default -> "&8請確認曲庫設定與樂譜檔案";
            };
            placeItem(22, Material.PAPER, "&7目前清單沒有曲目", List.of(emptyHint), false, null);
            return;
        }

        for (int i = 0; i < TRACK_SLOTS.length && (start + i) < tracks.size(); i++) {
            MusicModels.MusicTrack t = tracks.get(start + i);
            boolean playing = pb.isPlaying() && pb.effectiveTrack() != null && pb.effectiveTrack().id().equalsIgnoreCase(t.id());
            boolean fav = settings.favorites().contains(t.normalizedId());
            List<String> lore = new ArrayList<>();
            if (t.artist() != null && !t.artist().isBlank()) {
                lore.add("&7歌手／作者：&f" + t.artist());
            }
            String catName = MusicCatalogSorter.categoryDisplayName(MusicCatalogSorter.effectiveCategory(t));
            String typeName = MusicCatalogSorter.typeDisplayName(t.type());
            lore.add("&7分類：&b" + catName + " &8| &7類型：&e" + typeName);
            if (t.durationSeconds() > 0) {
                lore.add("&7長度：&f" + formatDuration(t.durationSeconds()));
            }
            lore.add(fav ? "&e★ 已收藏" : "&8☆ 未收藏");
            lore.add("");
            if (favoriteToggleMode) {
                lore.add("&e▸ 左鍵：加入／移除收藏（收藏模式中）");
            } else {
                String playLabel = switch (viewMode) {
                    case PLAYLIST_DETAIL -> "&a▸ 左鍵：從此曲開始連播歌單";
                    case FAVORITES -> "&a▸ 左鍵：從此曲開始連播收藏";
                    default -> "&a▸ 左鍵：播放此曲";
                };
                lore.add(playLabel);
                lore.add(viewMode == ViewMode.FAVORITES ? "&e▸ 右鍵：從收藏移除" : "&e▸ 右鍵：加入／移除收藏");
            }
            placeItem(TRACK_SLOTS[i], t.icon(), t.iconModel(), (playing ? "&a♪ " : "") + t.title() + (fav ? " &e★" : ""), lore, playing, e -> {
                playClick();
                if (e.isRightClick() || favoriteToggleMode) {
                    module.toggleFavorite(viewer, t.id());
                    render();
                } else {
                    switch (viewMode) {
                        case PLAYLIST_DETAIL -> {
                            if (selectedPlaylistId != null) {
                                module.getCoordinator().playPlaylist(viewer, selectedPlaylistId, t.id(), false);
                            }
                        }
                        case FAVORITES -> module.getCoordinator().playFavorites(viewer, t.id(), false);
                        case CATEGORY -> module.getCoordinator().playPersonal(viewer, t.id(), selectedCategory);
                        default -> module.getCoordinator().playPersonal(viewer, t.id(), null);
                    }
                    render();
                }
            });
        }
    }

    private void renderControlBar(MusicModels.PlayerMusicSettings settings) {
        placeItem(45, Material.SPECTRAL_ARROW, MODEL_PREFIX + "btn_prev", "&e◀ 上一首", List.of(), false, e -> {
            playClick();
            module.getCoordinator().prevPersonal(viewer);
            render();
        });
        placeItem(46, Material.RED_CONCRETE, MODEL_PREFIX + "btn_stop", "&c■ 停止個人播放", List.of("&7回到區域 BGM 或全服廣播層"), false, e -> {
            playClick();
            module.getCoordinator().stopPersonal(viewer);
            render();
        });
        placeItem(47, Material.ARROW, MODEL_PREFIX + "btn_next", "&e下一首 ▶", List.of(), false, e -> {
            playClick();
            module.getCoordinator().nextPersonal(viewer);
            render();
        });
        String repeatModel = switch (settings.repeatMode()) {
            case OFF -> MODEL_PREFIX + "btn_repeat_off";
            case REPEAT_ONE -> MODEL_PREFIX + "btn_repeat_one";
            case REPEAT_LIST -> MODEL_PREFIX + "btn_repeat_list";
        };
        placeItem(48, Material.REPEATER, repeatModel, "&b循環：" + settings.repeatMode().displayName(),
                List.of("&e▸ 點擊切換：播完即停（單輪） → 單曲 → 列表"), false, e -> {
                    playClick();
                    module.getRepository().updateSettings(settings.withRepeatMode(settings.repeatMode().next()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(49, settings.muted() ? Material.GRAY_DYE : Material.NOTE_BLOCK,
                MODEL_PREFIX + (settings.muted() ? "btn_vol_muted" : "btn_vol_on"),
                settings.muted() ? "&c🔇 靜音中" : "&a🔊 音量：" + settings.volumePercent() + "%",
                List.of("&7左鍵：音量 -10% ｜ 右鍵：音量 +10%", "&eShift 點擊：切換靜音"), !settings.muted(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    if (e.isShiftClick()) {
                        module.getRepository().updateSettings(cur.withMuted(!cur.muted()));
                    } else if (e.isRightClick()) {
                        int v = Math.min(100, cur.volumePercent() + 10);
                        module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(false));
                    } else {
                        int v = Math.max(0, cur.volumePercent() - 10);
                        module.getRepository().updateSettings(cur.withVolumePercent(v).withMuted(v == 0));
                    }
                    module.getCoordinator().refreshPlayerVolume(viewer);
                    render();
                });
        placeItem(50, settings.contextEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                MODEL_PREFIX + (settings.contextEnabled() ? "btn_context_on" : "btn_context_off"),
                "&b區域 BGM：" + (settings.contextEnabled() ? "&a開啟" : "&c關閉"),
                List.of("&e▸ 點擊切換是否接收生態域／世界／區域音樂"), settings.contextEnabled(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    module.getRepository().updateSettings(cur.withContextEnabled(!cur.contextEnabled()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(51, settings.broadcastEnabled() ? Material.BELL : Material.GRAY_DYE,
                MODEL_PREFIX + (settings.broadcastEnabled() ? "btn_broadcast_on" : "btn_broadcast_off"),
                "&6全服廣播：" + (settings.broadcastEnabled() ? "&a接收" : "&c靜音"),
                List.of("&e▸ 點擊切換是否接收管理員全服廣播音樂"), settings.broadcastEnabled(), e -> {
                    playClick();
                    var cur = module.getRepository().getSettings(viewer.getUniqueId());
                    module.getRepository().updateSettings(cur.withBroadcastEnabled(!cur.broadcastEnabled()));
                    module.getCoordinator().refreshPlayer(viewer, true);
                    render();
                });
        placeItem(53, Material.OAK_DOOR, MODEL_PREFIX + "btn_back", "&7◀ 返回主選單", List.of(), false, e -> {
            playClick();
            new MainMenu(plugin, viewer, MainMenu.Category.LIFESTYLE).open();
        });
    }

    private List<MusicModels.MusicPlaylist> getAccessiblePlaylists() {
        List<MusicModels.MusicPlaylist> raw = new ArrayList<>();
        for (MusicModels.MusicPlaylist pl : module.getLibrary().allPlaylists()) {
            if (pl.permission() == null || viewer.hasPermission(pl.permission())) {
                raw.add(pl);
            }
        }
        return MusicCatalogSorter.sortPlaylists(raw);
    }

    private List<MusicModels.MusicTrack> resolveCurrentTracks(
            MusicModels.PlayerMusicSettings settings,
            List<MusicModels.MusicTrack> allVisibleTracks
    ) {
        return switch (viewMode) {
            case FAVORITES -> {
                List<MusicModels.MusicTrack> list = new ArrayList<>();
                for (String favId : settings.favorites()) {
                    MusicModels.MusicTrack t = module.getLibrary().get(favId);
                    if (t != null && canViewTrack(t)) {
                        list.add(t);
                    }
                }
                yield MusicCatalogSorter.sortTracks(list, sortMode);
            }
            case CATEGORY -> {
                List<MusicModels.MusicTrack> filtered = allVisibleTracks.stream()
                        .filter(t -> selectedCategory == null
                                || MusicCatalogSorter.effectiveCategory(t).equalsIgnoreCase(selectedCategory))
                        .toList();
                yield MusicCatalogSorter.sortTracks(filtered, sortMode);
            }
            case PLAYLIST_DETAIL -> {
                // 歌單內保持歌單本身精排順序
                if (selectedPlaylistId == null) yield List.of();
                yield module.getLibrary().tracksInPlaylist(selectedPlaylistId).stream()
                        .filter(this::canViewTrack).toList();
            }
            default -> MusicCatalogSorter.sortTracks(allVisibleTracks, sortMode);
        };
    }

    private boolean canViewTrack(MusicModels.MusicTrack track) {
        return track.permission() == null || track.permission().isBlank() || viewer.hasPermission(track.permission());
    }

    private int countAccessibleTracks(List<MusicModels.MusicTrack> tracks) {
        int c = 0;
        for (MusicModels.MusicTrack t : tracks) {
            if (canViewTrack(t)) c++;
        }
        return c;
    }

    private void fillBorder() {
        ItemStack pane = new ItemStack(packLoaded ? Material.PAPER : Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            if (packLoaded) {
                applyItemModel(meta, MODEL_EMPTY);
                meta.setHideTooltip(true);
            }
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < SIZE; i++) {
            int r = i / 9;
            int c = i % 9;
            if (r == 0 || r == 5 || c == 0 || c == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    private void placeItem(int slot, Material mat, String name, List<String> loreLines, boolean glint,
                           @Nullable java.util.function.Consumer<InventoryClickEvent> handler) {
        placeItem(slot, mat, null, name, loreLines, glint, handler);
    }

    private void placeItem(int slot, Material mat, @Nullable String iconModelKey, String name, List<String> loreLines, boolean glint,
                           @Nullable java.util.function.Consumer<InventoryClickEvent> handler) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) lore.add(colorizeItemText(line));
            meta.lore(lore);
            if (glint) meta.setEnchantmentGlintOverride(true);
            applyItemModel(meta, iconModelKey);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (handler != null) {
            actions.put(slot, handler);
        }
    }

    private void applyItemModel(ItemMeta meta, @Nullable String iconModelKey) {
        String resolved = resolveItemModelKey(packLoaded, iconModelKey);
        if (resolved == null) {
            return;
        }
        NamespacedKey key = NamespacedKey.fromString(resolved);
        if (key != null) {
            meta.setItemModel(key);
        }
    }

    private static String formatDuration(int sec) {
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }

    private void playClick() {
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.1f);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        var handler = actions.get(event.getRawSlot());
        if (handler != null) {
            handler.accept(event);
        }
    }
}
