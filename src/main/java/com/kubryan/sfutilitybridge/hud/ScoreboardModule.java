package com.kubryan.sfutilitybridge.hud;

import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 第一版計分板固定模組定義（依顯示順序排列）。
 * 未來領地功能完成後，只需於此列舉新增領地模組即可自動納入設定介面與 PDC 保存。
 */
public enum ScoreboardModule {

    WORLD(
            "world",
            "world",
            "世界",
            Material.GRASS_BLOCK,
            true,
            "顯示目前所在世界名稱或別名"
    ),
    COORDINATES(
            "coordinates",
            "coordinates",
            "座標與方位",
            Material.COMPASS,
            true,
            "顯示目前 X、Y、Z 座標與面向方位"
    ),
    BIOME(
            "biome",
            "biome",
            "生態",
            Material.OAK_SAPLING,
            true,
            "顯示目前所在生態域名稱"
    ),
    GEO_RESOURCE(
            "geo_resource",
            "geo-resource",
            "Slimefun 地理資源",
            Material.GOLD_ORE,
            true,
            "顯示目前生態可開採的黏液科技地理資源"
    ),
    TIME_WEATHER(
            "time_weather",
            "time-weather",
            "遊戲時間與天氣",
            Material.CLOCK,
            false,
            "顯示目前世界時間與晴天／雨天／雷雨狀態"
    ),
    LIGHT_LEVEL(
            "light_level",
            "light-level",
            "光照等級",
            Material.TORCH,
            false,
            "顯示腳下格子的總光照與方塊光照等級"
    ),
    ONLINE_PLAYERS(
            "online_players",
            "online-players",
            "在線人數",
            Material.PLAYER_HEAD,
            false,
            "顯示伺服器目前在線人數與上限"
    ),
    EXPERIENCE_LEVEL(
            "experience_level",
            "experience-level",
            "經驗等級",
            Material.EXPERIENCE_BOTTLE,
            false,
            "顯示個人目前經驗等級與升級進度"
    ),
    INVENTORY_FREE_SLOTS(
            "inventory_free_slots",
            "inventory-free-slots",
            "背包空位",
            Material.CHEST,
            false,
            "顯示主背包與快捷欄（36 格）剩餘空位數"
    ),
    RTP_FREE_USES(
            "rtp_free_uses",
            "rtp-free-uses",
            "RTP 免費次數",
            Material.FIREWORK_ROCKET,
            false,
            "顯示隨機傳送剩餘免費次數"
    ),
    MATERIAL_PROGRESS(
            "material_progress",
            "material-progress",
            "材料規劃進度",
            Material.CRAFTING_TABLE,
            true,
            "釘選已保存材料規劃後，顯示目標、進度與最缺三種材料"
    ),
    SERVER_PERFORMANCE(
            "server_performance",
            "server-performance",
            "TPS 與延遲",
            Material.REDSTONE,
            true,
            "顯示伺服器 TPS 與個人連線延遲"
    );

    private final String id;
    private final String configKey;
    private final String displayName;
    private final Material icon;
    private final boolean fallbackDefaultEnabled;
    private final String description;

    ScoreboardModule(
            String id,
            String configKey,
            String displayName,
            Material icon,
            boolean fallbackDefaultEnabled,
            String description
    ) {
        this.id = id;
        this.configKey = configKey;
        this.displayName = displayName;
        this.icon = icon;
        this.fallbackDefaultEnabled = fallbackDefaultEnabled;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String configKey() {
        return configKey;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public boolean fallbackDefaultEnabled() {
        return fallbackDefaultEnabled;
    }

    public String description() {
        return description;
    }

    public static @Nullable ScoreboardModule fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ScoreboardModule module : values()) {
            if (module.id.equals(normalized)
                    || module.configKey.equals(normalized)
                    || module.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return module;
            }
        }
        return null;
    }
}