package com.kubryan.sfutilitybridge.gourmet;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 美食料理圖鑑設定快照（對應 {@code gameplay/gourmet-codex.yml}）。
 */
public record GourmetCodexConfig(
        boolean enabled,
        boolean notifyOnNewDish,
        boolean announceOn100Percent,
        boolean showTitleInChat,
        boolean soundEnabled,
        Map<GourmetSource, Boolean> enabledSources,
        Set<String> excludeIds,
        List<IncludeSpec> includeEntries,
        List<MilestoneTitle> milestones
) {

    public record IncludeSpec(String itemId, GourmetSource source, String displayName, Material material) {
    }

    public record MilestoneTitle(String id, int percent, String title, String color) {
        public String formattedBadge() {
            return color + "[" + title + "]";
        }
    }

    public boolean isSourceEnabled(GourmetSource source) {
        return Boolean.TRUE.equals(enabledSources.getOrDefault(source, true));
    }

    public @Nullable MilestoneTitle findTitleById(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (MilestoneTitle m : milestones) {
            if (m.id().equalsIgnoreCase(id)) {
                return m;
            }
        }
        return null;
    }

    public static List<MilestoneTitle> defaultMilestones() {
        return List.of(
                new MilestoneTitle("taster", 10, "試吃學徒", "&a"),
                new MilestoneTitle("foodie", 25, "街頭饕客", "&b"),
                new MilestoneTitle("connoisseur", 50, "風味鑑定師", "&d"),
                new MilestoneTitle("critic", 75, "星級評審", "&6"),
                new MilestoneTitle("legend_gourmet", 100, "傳說美食家", "&6&l")
        );
    }

    public static GourmetCodexConfig from(FileConfiguration cfg) {
        String p = "gourmet-codex.";
        Map<GourmetSource, Boolean> sources = new EnumMap<>(GourmetSource.class);
        for (GourmetSource src : GourmetSource.values()) {
            sources.put(src, cfg.getBoolean(p + "sources." + src.configKey(), true));
        }

        Set<String> excludes = new HashSet<>();
        for (String raw : cfg.getStringList(p + "exclude-ids")) {
            if (raw != null && !raw.isBlank()) {
                excludes.add(raw.trim().toUpperCase(Locale.ROOT));
            }
        }

        List<IncludeSpec> includes = new ArrayList<>();
        List<Map<?, ?>> rawIncludes = cfg.getMapList(p + "include-entries");
        for (Map<?, ?> map : rawIncludes) {
            Object rawId = map.get("id");
            if (rawId == null || rawId.toString().isBlank()) {
                continue;
            }
            String id = rawId.toString().trim().toUpperCase(Locale.ROOT);
            GourmetSource src = GourmetSource.parse(map.get("source") != null ? map.get("source").toString() : "SLIMEFUN");
            if (src == null) {
                src = GourmetSource.SLIMEFUN;
            }
            String name = map.get("name") != null ? map.get("name").toString() : id;
            Material mat = src.icon();
            if (map.get("material") != null) {
                Material parsed = Material.matchMaterial(map.get("material").toString().trim());
                if (parsed != null && parsed.isItem()) {
                    mat = parsed;
                }
            }
            includes.add(new IncludeSpec(id, src, name, mat));
        }

        List<MilestoneTitle> milestones = new ArrayList<>();
        List<Map<?, ?>> rawMilestones = cfg.getMapList(p + "milestones");
        for (Map<?, ?> map : rawMilestones) {
            Object rawId = map.get("id");
            Object rawTitle = map.get("title");
            if (rawId == null || rawTitle == null) {
                continue;
            }
            int pct = 100;
            if (map.get("percent") instanceof Number num) {
                pct = Math.clamp(num.intValue(), 1, 100);
            }
            String color = map.get("color") != null ? map.get("color").toString() : "&e";
            milestones.add(new MilestoneTitle(rawId.toString().trim(), pct, rawTitle.toString().trim(), color));
        }
        if (milestones.isEmpty()) {
            milestones = defaultMilestones();
        }
        milestones.sort((a, b) -> Integer.compare(a.percent(), b.percent()));

        ConfigurationSection unusedCheck = cfg.getConfigurationSection(p + "sources");
        if (unusedCheck == null) {
            for (GourmetSource src : GourmetSource.values()) {
                sources.putIfAbsent(src, true);
            }
        }

        return new GourmetCodexConfig(
                cfg.getBoolean(p + "enabled", true),
                cfg.getBoolean(p + "notify-on-new-dish", true),
                cfg.getBoolean(p + "announce-on-100-percent", true),
                cfg.getBoolean(p + "show-title-in-chat", true),
                cfg.getBoolean(p + "sound-enabled", true),
                sources,
                excludes,
                includes,
                milestones
        );
    }
}
