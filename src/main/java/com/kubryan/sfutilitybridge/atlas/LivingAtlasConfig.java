package com.kubryan.sfutilitybridge.atlas;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 活體拓荒圖誌（Living Atlas）設定模型，對應 {@code gameplay/living-atlas.yml}。
 */
public record LivingAtlasConfig(
        boolean enabled,
        int cellSizeBlocks,
        int minCellActivityThreshold,
        int sampleIntervalSeconds,
        int syncIntervalMinutes,
        int historyWeeks,
        int claimVisitCooldownMinutes,
        boolean showPublicCreators,
        Set<String> excludedWorlds,
        String webUrl,
        boolean tilesEnabled,
        int passiveTileChunkRadius,
        int maxTilesPerPush,
        int maxRenderRadiusBlocks,
        boolean localExportEnabled,
        String localExportFile,
        boolean githubEnabled,
        String githubRepo,
        String githubBranch,
        String githubPath,
        String githubToken,
        boolean httpEnabled,
        String httpBindHost,
        int httpPort,
        String httpPath,
        String httpCorsOrigin
) {
    public static final String DEFAULT_WEB_URL = "https://kubryan.github.io/Slimefun-4-26.3/#atlas";
    public static final String DEFAULT_GITHUB_REPO = "kubryan/Slimefun-4-26.3";
    public static final String DEFAULT_GITHUB_BRANCH = "atlas-data";
    public static final String DEFAULT_GITHUB_PATH = "atlas-snapshot.json";
    public static final String ENV_GITHUB_TOKEN = "SFU_ATLAS_GITHUB_TOKEN";

    public static LivingAtlasConfig fromConfig(FileConfiguration config) {
        ConfigurationSection root = config.getConfigurationSection("living-atlas");
        if (root == null) {
            return defaults();
        }

        boolean enabled = root.getBoolean("enabled", true);
        int cellSize = clamp(root.getInt("cell-size-blocks", 64), 16, 256);
        int minThreshold = clamp(root.getInt("min-cell-activity-threshold", 3), 1, 100);
        int sampleInterval = clamp(root.getInt("sample-interval-seconds", 15), 5, 120);
        int syncInterval = clamp(root.getInt("sync-interval-minutes", 30), 5, 1440);
        int historyWeeks = clamp(root.getInt("history-weeks", 12), 1, 52);
        int claimCooldown = clamp(root.getInt("claim-visit-cooldown-minutes", 30), 1, 1440);
        boolean showCreators = root.getBoolean("show-public-creators", true);

        Set<String> excluded = new LinkedHashSet<>();
        List<String> rawExcluded = root.getStringList("excluded-worlds");
        if (rawExcluded.isEmpty() && !root.contains("excluded-worlds")) {
            excluded.add("resource");
        } else {
            for (String w : rawExcluded) {
                if (w != null && !w.isBlank()) {
                    excluded.add(w.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        String webUrl = safeString(root.getString("web-url"), DEFAULT_WEB_URL);

        boolean tilesEnabled = root.getBoolean("hd-tiles.enabled", true);
        int passiveChunkRadius = clamp(root.getInt("hd-tiles.passive-chunk-radius", 2), 0, 5);
        int maxTilesPerPush = clamp(root.getInt("hd-tiles.max-tiles-per-push", 24), 4, 128);
        int maxRenderRadius = clamp(root.getInt("hd-tiles.max-render-radius-blocks", 4096), 128, 8192);

        boolean localEnabled = root.getBoolean("local-export.enabled", true);
        String localFile = safeString(root.getString("local-export.file"), "atlas/atlas-snapshot.json");

        boolean ghEnabled = root.getBoolean("github-push.enabled", false);
        String ghRepo = safeString(root.getString("github-push.repo"), DEFAULT_GITHUB_REPO);
        String ghBranch = safeString(root.getString("github-push.branch"), DEFAULT_GITHUB_BRANCH);
        String ghPath = safeString(root.getString("github-push.path"), DEFAULT_GITHUB_PATH);
        String ghToken = resolveGithubToken(root.getString("github-push.token", ""));

        boolean httpEnabled = root.getBoolean("http-endpoint.enabled", false);
        String httpHost = safeString(root.getString("http-endpoint.bind-host"), "127.0.0.1");
        int httpPort = clamp(root.getInt("http-endpoint.port", 8765), 1024, 65535);
        String httpPath = safeString(root.getString("http-endpoint.path"), "/api/atlas/snapshot");
        if (!httpPath.startsWith("/")) {
            httpPath = "/" + httpPath;
        }
        String httpCors = safeString(root.getString("http-endpoint.cors-origin"), "*");

        return new LivingAtlasConfig(
                enabled,
                cellSize,
                minThreshold,
                sampleInterval,
                syncInterval,
                historyWeeks,
                claimCooldown,
                showCreators,
                Collections.unmodifiableSet(excluded),
                webUrl,
                tilesEnabled,
                passiveChunkRadius,
                maxTilesPerPush,
                maxRenderRadius,
                localEnabled,
                localFile,
                ghEnabled,
                ghRepo,
                ghBranch,
                ghPath,
                ghToken,
                httpEnabled,
                httpHost,
                httpPort,
                httpPath,
                httpCors
        );
    }

    public static LivingAtlasConfig defaults() {
        return new LivingAtlasConfig(
                true,
                64,
                3,
                15,
                30,
                12,
                30,
                true,
                Set.of("resource"),
                DEFAULT_WEB_URL,
                true,
                2,
                24,
                4096,
                true,
                "atlas/atlas-snapshot.json",
                false,
                DEFAULT_GITHUB_REPO,
                DEFAULT_GITHUB_BRANCH,
                DEFAULT_GITHUB_PATH,
                resolveGithubToken(""),
                false,
                "127.0.0.1",
                8765,
                "/api/atlas/snapshot",
                "*"
        );
    }

    public boolean hasGithubToken() {
        return githubToken != null && !githubToken.isBlank();
    }

    public boolean isGithubPushReady() {
        return githubEnabled && hasGithubToken() && githubRepo.contains("/");
    }

    public String deriveGithubTilesBaseUrl() {
        return "https://raw.githubusercontent.com/" + githubRepo + "/" + githubBranch + "/tiles";
    }

    private static String resolveGithubToken(@Nullable String configValue) {
        if (configValue != null && !configValue.isBlank()) {
            return configValue.trim();
        }
        String env = System.getenv(ENV_GITHUB_TOKEN);
        return env != null ? env.trim() : "";
    }

    private static String safeString(@Nullable String raw, String fallback) {
        return (raw == null || raw.isBlank()) ? fallback : raw.trim();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
