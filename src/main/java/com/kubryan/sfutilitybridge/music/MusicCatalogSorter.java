package com.kubryan.sfutilitybridge.music;

import org.jetbrains.annotations.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 音樂選單共用排序與中文分類顯示工具（純邏輯，供 Java {@link MusicMenu} 與基岩版表單共用）。
 * <p>
 * 預設將紅石音符盒（NBS）曲目排在原版唱片之前，並依「分類 → 同歌手集中 → 曲名」整齊歸位，
 * 避免新增曲目或熱重載後選單順序凌亂。
 */
public final class MusicCatalogSorter {

    public enum SortMode {
        CATEGORY_ARTIST("分類＋歌手"),
        ARTIST("依歌手"),
        TITLE("依曲名");

        private final String displayName;

        SortMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        public SortMode next() {
            return switch (this) {
                case CATEGORY_ARTIST -> ARTIST;
                case ARTIST -> TITLE;
                case TITLE -> CATEGORY_ARTIST;
            };
        }
    }

    private static final List<String> CATEGORY_ORDER = List.of(
            "cpop",
            "jpop",
            "eastern",
            "daytime",
            "chill",
            "night",
            "jazz",
            "classical",
            "adventure",
            "misc",
            "disc"
    );

    private static final Map<String, String> CATEGORY_LABELS = new LinkedHashMap<>();

    static {
        CATEGORY_LABELS.put("cpop", "華語流行");
        CATEGORY_LABELS.put("jpop", "日系流行");
        CATEGORY_LABELS.put("eastern", "東方古風");
        CATEGORY_LABELS.put("daytime", "白晝觀光");
        CATEGORY_LABELS.put("chill", "水岸休閒");
        CATEGORY_LABELS.put("night", "靜夜薄暮");
        CATEGORY_LABELS.put("jazz", "爵士微醺");
        CATEGORY_LABELS.put("classical", "古典鋼琴");
        CATEGORY_LABELS.put("adventure", "冒險異界");
        CATEGORY_LABELS.put("misc", "其他曲目");
        CATEGORY_LABELS.put("disc", "原版唱片");
    }

    private MusicCatalogSorter() {
    }

    public static String categoryDisplayName(@Nullable String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            return "未分類";
        }
        String norm = rawCategory.trim().toLowerCase(Locale.ROOT);
        return CATEGORY_LABELS.getOrDefault(norm, rawCategory.trim());
    }

    public static String typeDisplayName(@Nullable MusicModels.TrackType type) {
        if (type == null) {
            return "未知";
        }
        return switch (type) {
            case NBS -> "紅石音符盒";
            case OGG_PACK -> "材質包音檔";
            case VANILLA -> "原版唱片";
        };
    }

    /**
     * 取得曲目的有效顯示分類（原版唱片統一歸至最後的 {@code disc} 群組，避免插隊混進紅石曲庫）。
     */
    public static String effectiveCategory(MusicModels.MusicTrack track) {
        if (track.type() == MusicModels.TrackType.VANILLA) {
            return "disc";
        }
        String cat = track.category();
        return (cat == null || cat.isBlank()) ? "misc" : cat.trim().toLowerCase(Locale.ROOT);
    }

    public static int categoryOrder(@Nullable String category) {
        if (category == null || category.isBlank()) {
            return CATEGORY_ORDER.size();
        }
        int idx = CATEGORY_ORDER.indexOf(category.trim().toLowerCase(Locale.ROOT));
        return (idx >= 0) ? idx : CATEGORY_ORDER.size() - 1;
    }

    public static List<String> sortCategories(Collection<String> rawCategories) {
        if (rawCategories == null || rawCategories.isEmpty()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String c : rawCategories) {
            if (c != null && !c.isBlank()) {
                String norm = c.trim().toLowerCase(Locale.ROOT);
                if (!list.contains(norm)) {
                    list.add(norm);
                }
            }
        }
        list.sort(Comparator.comparingInt(MusicCatalogSorter::categoryOrder).thenComparing(String::compareToIgnoreCase));
        return List.copyOf(list);
    }

    /**
     * 從曲目集合中推導排序後的有效分類清單（將原版唱片統一歸至 {@code disc}）。
     */
    public static List<String> extractSortedCategories(Collection<MusicModels.MusicTrack> tracks) {
        if (tracks == null || tracks.isEmpty()) {
            return List.of();
        }
        List<String> cats = new ArrayList<>();
        for (MusicModels.MusicTrack t : tracks) {
            String c = effectiveCategory(t);
            if (!cats.contains(c)) {
                cats.add(c);
            }
        }
        return sortCategories(cats);
    }

    public static List<MusicModels.MusicTrack> sortTracks(
            Collection<MusicModels.MusicTrack> tracks,
            @Nullable SortMode mode
    ) {
        if (tracks == null || tracks.isEmpty()) {
            return List.of();
        }
        SortMode effectiveMode = (mode != null) ? mode : SortMode.CATEGORY_ARTIST;
        Collator zhCollator = Collator.getInstance(Locale.TRADITIONAL_CHINESE);
        zhCollator.setStrength(Collator.PRIMARY);

        List<MusicModels.MusicTrack> copy = new ArrayList<>(tracks);
        Comparator<MusicModels.MusicTrack> byTypePriority = Comparator.comparingInt(MusicCatalogSorter::typeOrder);
        Comparator<MusicModels.MusicTrack> byCategory = Comparator.comparingInt(t -> categoryOrder(effectiveCategory(t)));
        Comparator<MusicModels.MusicTrack> byArtist = (a, b) -> compareArtist(a.artist(), b.artist(), zhCollator);
        Comparator<MusicModels.MusicTrack> byTitle = (a, b) -> zhCollator.compare(cleanTitle(a.title()), cleanTitle(b.title()));
        Comparator<MusicModels.MusicTrack> byId = Comparator.comparing(MusicModels.MusicTrack::normalizedId);

        Comparator<MusicModels.MusicTrack> cmp = switch (effectiveMode) {
            case CATEGORY_ARTIST -> byCategory.thenComparing(byTypePriority).thenComparing(byArtist).thenComparing(byTitle).thenComparing(byId);
            case ARTIST -> byTypePriority.thenComparing(byArtist).thenComparing(byTitle).thenComparing(byId);
            case TITLE -> byTypePriority.thenComparing(byTitle).thenComparing(byArtist).thenComparing(byId);
        };
        copy.sort(cmp);
        return List.copyOf(copy);
    }

    /**
     * 排序精選歌單：將個人匯入的 {@code yt_favorites} 與 {@code jaychou} 置頂、
     * 其餘紅石主題歌單保留定義順序、{@code vanilla_classics} 原版保底歌單排在最後。
     */
    public static List<MusicModels.MusicPlaylist> sortPlaylists(Collection<MusicModels.MusicPlaylist> playlists) {
        if (playlists == null || playlists.isEmpty()) {
            return List.of();
        }
        List<MusicModels.MusicPlaylist> copy = new ArrayList<>(playlists);
        Map<String, Integer> originalIndex = new LinkedHashMap<>();
        for (int i = 0; i < copy.size(); i++) {
            originalIndex.put(copy.get(i).normalizedId(), i);
        }
        copy.sort(Comparator
                .comparingInt(MusicCatalogSorter::playlistPriority)
                .thenComparingInt(pl -> originalIndex.getOrDefault(pl.normalizedId(), Integer.MAX_VALUE)));
        return List.copyOf(copy);
    }

    private static int playlistPriority(MusicModels.MusicPlaylist pl) {
        String id = pl.normalizedId();
        if ("yt_favorites".equals(id)) return 0;
        if ("custom_mp3_picks".equals(id)) return 1;
        if ("jaychou".equals(id)) return 2;
        if ("vanilla_classics".equals(id)) return 100;
        return 10;
    }

    private static int typeOrder(MusicModels.MusicTrack track) {
        if (track.type() == MusicModels.TrackType.NBS) return 0;
        if (track.type() == MusicModels.TrackType.OGG_PACK) return 1;
        return 2; // VANILLA 永遠排在紅石曲目之後
    }

    private static int compareArtist(@Nullable String a, @Nullable String b, Collator collator) {
        String na = (a == null) ? "" : a.trim();
        String nb = (b == null) ? "" : b.trim();
        if (na.isEmpty() && nb.isEmpty()) return 0;
        if (na.isEmpty()) return 1;
        if (nb.isEmpty()) return -1;
        int pa = featuredArtistRank(na);
        int pb = featuredArtistRank(nb);
        if (pa != pb) {
            return Integer.compare(pa, pb);
        }
        return collator.compare(na, nb);
    }

    private static int featuredArtistRank(String artist) {
        if ("周杰倫".equals(artist)) return 0;
        if ("林俊傑".equals(artist)) return 1;
        return 10;
    }

    public static String cleanTitle(@Nullable String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "").trim();
    }
}
