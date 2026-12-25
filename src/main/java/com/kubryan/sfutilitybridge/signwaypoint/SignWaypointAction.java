package com.kubryan.sfutilitybridge.signwaypoint;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 快捷路牌（Sign Waypoint）支援的白名單動作枚舉。
 */
public enum SignWaypointAction {
    // ==================== 傳送類（全走 SFU 傳送動畫） ====================
    WARP(
            "warp",
            true,
            true,
            false,
            "&b",
            "地標傳送",
            "&7✦ 點擊傳送地標",
            "[/warp 商店街]",
            "傳送至指定公開地標（搭配個人傳送動畫）",
            Set.of("warp", "w", "ewarp")
    ),
    HOME(
            "home",
            true,
            false,
            true,
            "&a",
            "返回家園",
            "&7✦ 點擊返回家園",
            "[/home]",
            "傳送至點擊者自己的家園（可選填家園名稱）",
            Set.of("home", "h", "ehome")
    ),
    BACK(
            "back",
            true,
            false,
            false,
            "&d",
            "返回前位",
            "&7✦ 點擊回到上處",
            "[/back]",
            "傳送回點擊者上一個位置（含死亡點）",
            Set.of("back", "eback", "return", "ereturn")
    ),
    RTP(
            "rtp",
            true,
            false,
            false,
            "&e",
            "隨機傳送",
            "&7✦ 點擊荒野探索",
            "[/rtp]",
            "執行隨機傳送（套用原免費／鑽石次數規則）",
            Set.of("rtp", "wild", "tpr")
    ),
    LAND(
            "land",
            true,
            true,
            false,
            "&2",
            "領地傳送",
            "&7✦ 點擊前往領地",
            "[/land 我的領地]",
            "傳送至指定領地（相容 /land tp 名稱）",
            Set.of("land", "res", "claim", "landtp")
    ),
    SPAWN(
            "spawn",
            true,
            false,
            false,
            "&6",
            "主城重生",
            "&7✦ 點擊返回主城",
            "[/spawn]",
            "傳送至伺服器主城重生點（搭配傳送動畫）",
            Set.of("spawn", "espawn")
    ),

    // ==================== 實用介面類 ====================
    MENU(
            "menu",
            false,
            false,
            false,
            "&b",
            "實用終端",
            "&7✦ 點擊開啟選單",
            "[/menu]",
            "開啟 SFUtilityBridge 橋接終端主選單",
            Set.of("menu", "sfu", "sfmenu", "m")
    ),
    XPBANK(
            "xpbank",
            false,
            false,
            false,
            "&a",
            "經驗銀行",
            "&7✦ 點擊存取經驗",
            "[/xpbank]",
            "開啟隨身經驗銀行介面",
            Set.of("xpbank", "xp", "expbank")
    ),
    QUESTS(
            "quests",
            false,
            false,
            false,
            "&e",
            "開荒任務",
            "&7✦ 點擊查看任務",
            "[/quests]",
            "開啟 SFU 開荒任務書",
            Set.of("quests", "quest", "task", "tasks")
    ),
    MUSIC(
            "music",
            false,
            false,
            false,
            "&d",
            "音樂播放",
            "&7✦ 點擊開啟音樂",
            "[/music]",
            "開啟音樂播放器與 BGM 設定",
            Set.of("music", "bgm", "jukebox")
    ),
    FLUX(
            "flux",
            false,
            false,
            false,
            "&c",
            "通量監控",
            "&7✦ 點擊檢視電網",
            "[/flux]",
            "開啟通量無線電力遠端監控面板",
            Set.of("flux", "fluxnet", "fe")
    ),
    RANK(
            "rank",
            false,
            false,
            false,
            "&6",
            "榮譽排行",
            "&7✦ 點擊查看排行",
            "[/rank]",
            "開啟跨端榮譽排行榜",
            Set.of("rank", "toprank", "leaderboard")
    ),
    GUIDE(
            "guide",
            false,
            false,
            false,
            "&3",
            "黏液指南",
            "&7✦ 點擊開啟指南",
            "[/guide]",
            "開啟 Slimefun 黏液科技指南書（亦支援 /sf guide）",
            Set.of("guide", "sfguide", "slimefun")
    );

    private final String configKey;
    private final boolean teleport;
    private final boolean requiresArg;
    private final boolean supportsOptionalArg;
    private final String defaultHeaderColor;
    private final String defaultDisplayTitle;
    private final String defaultSubtitle;
    private final String exampleCommand;
    private final String description;
    private final Set<String> aliases;

    SignWaypointAction(
            String configKey,
            boolean teleport,
            boolean requiresArg,
            boolean supportsOptionalArg,
            String defaultHeaderColor,
            String defaultDisplayTitle,
            String defaultSubtitle,
            String exampleCommand,
            String description,
            Set<String> aliases
    ) {
        this.configKey = configKey;
        this.teleport = teleport;
        this.requiresArg = requiresArg;
        this.supportsOptionalArg = supportsOptionalArg;
        this.defaultHeaderColor = defaultHeaderColor;
        this.defaultDisplayTitle = defaultDisplayTitle;
        this.defaultSubtitle = defaultSubtitle;
        this.exampleCommand = exampleCommand;
        this.description = description;
        this.aliases = aliases;
    }

    public String configKey() {
        return configKey;
    }

    public boolean isTeleport() {
        return teleport;
    }

    public boolean requiresArg() {
        return requiresArg;
    }

    public boolean supportsOptionalArg() {
        return supportsOptionalArg;
    }

    public boolean acceptsArg() {
        return requiresArg || supportsOptionalArg;
    }

    public String defaultHeaderColor() {
        return defaultHeaderColor;
    }

    public String defaultDisplayTitle() {
        return defaultDisplayTitle;
    }

    public String defaultSubtitle() {
        return defaultSubtitle;
    }

    public String exampleCommand() {
        return exampleCommand;
    }

    public String description() {
        return description;
    }

    public Set<String> aliases() {
        return aliases;
    }

    public static List<String> defaultAllowedKeys() {
        return java.util.Arrays.stream(values()).map(SignWaypointAction::configKey).toList();
    }

    public static @Nullable SignWaypointAction fromConfigKey(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String norm = key.trim().toLowerCase(Locale.ROOT);
        for (SignWaypointAction action : values()) {
            if (action.configKey.equals(norm)) {
                return action;
            }
        }
        return null;
    }

    public static @Nullable SignWaypointAction matchCommandToken(@Nullable String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String norm = token.trim().toLowerCase(Locale.ROOT);
        if (norm.startsWith("/")) {
            norm = norm.substring(1);
        }
        for (SignWaypointAction action : values()) {
            if (action.aliases.contains(norm)) {
                return action;
            }
        }
        return null;
    }
}
