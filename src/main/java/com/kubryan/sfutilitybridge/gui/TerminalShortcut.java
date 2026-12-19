package com.kubryan.sfutilitybridge.gui;

import org.bukkit.Material;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 終端底部 8 個自訂捷徑槽位（Slot 45～48、50～53；49 固定為關閉終端）之候選功能定義與純邏輯工具。
 */
public enum TerminalShortcut {
    EMPTY("empty", "", Material.GRAY_STAINED_GLASS_PANE, "&8[留空槽位]", "不放置任何快捷按鈕"),

    HOME("home", "home", Material.RED_BED, "&a&l家園系統", "快速開啟個人家園清單"),
    BACK("back", "back", Material.RECOVERY_COMPASS, "&d&l返回上個位置", "立即回到上次傳送或死亡地點"),
    SOUL_PROJECTION("soul", "soul-projection", Material.SOUL_LANTERN, "&b&l靈魂出竅", "切換靈魂出竅或立即回魂"),
    STATS_OVERVIEW("stats", "stats-overview", Material.NETHER_STAR, "&6&l角色總屬性", "檢視詞綴、寶石與特殊附魔總加成"),
    WORLD_TIER("tier", "world-tier", Material.AMETHYST_SHARD, "&b&l個人世界階級", "自由切換 T0～T4 難度與掉落加成"),
    SF_GUIDE("sf_guide", "sf-guide", Material.KNOWLEDGE_BOOK, "&a&l黏液指南書", "免攜帶實體書，一鍵開啟指南書"),
    QUICK_SORT("quick_sort", "quick-sort-now", Material.HOPPER, "&e&l一鍵整理背包", "立即整理主背包（9～35 格）"),
    ENCHANT_CODEX("enchant_codex", "enchant-codex", Material.ENCHANTED_BOOK, "&d&l特殊附魔圖鑑", "查詢 30 種特殊附魔效果與互斥"),

    ELITE_CODEX("elite_codex", "elite-codex", Material.WITHER_SKELETON_SKULL, "&c&l菁英詞條圖鑑", "查詢 30 種菁英怪詞條與反制"),
    TELEPORT("teleport", "teleport", Material.ENDER_PEARL, "&b&l玩家傳送 TPA", "開啟玩家傳送請求與管理介面"),
    WARP("warp", "warp", Material.LODESTONE, "&3&l公開地標", "開啟伺服器公開地標傳送選單"),
    RTP("rtp", "rtp", Material.COMPASS, "&a&l隨機傳送 RTP", "安全隨機傳送至野外探索"),
    WAYPOINTS("waypoints", "waypoints", Material.MAP, "&e&l個人路徑點", "管理與傳送個人紀錄座標"),
    LAND("land", "land", Material.GOLDEN_SHOVEL, "&6&l領地管理", "管理領地圈選、權限與 Flag"),
    ACCESSORY("accessory", "accessory-hub", Material.TOTEM_OF_UNDYING, "&d&l飾品欄 /acc", "開啟護符／戰鬥／探索三大飾品頁"),
    MCMMO("mcmmo", "mcmmo-skills", Material.DIAMOND_PICKAXE, "&b&lmcMMO 技能", "檢視 mcMMO 技能等級與排行"),
    FISHING("fishing", "fishing-codex", Material.FISHING_ROD, "&3&l生態釣魚圖鑑", "檢視 36 種生態魚圖鑑與紀錄"),
    QUESTS("quests", "quests", Material.WRITABLE_BOOK, "&6&l開荒任務書", "查看任務進度與領取獎勵"),
    DUNGEON("dungeon", "dungeon-menu", Material.RESPAWN_ANCHOR, "&5&l虛空地牢", "開啟地牢實例組隊與挑戰介面"),
    PREFERENCES("prefs", "preferences-hub", Material.COMPARATOR, "&b&l個人總控面板", "集中管理所有個人功能開關"),
    AUTO_SORT("auto_sort", "auto-sort", Material.CHEST, "&e&l自動整理設定", "調整背包自動整理分類規則"),
    TRASH_FILTER("trash", "trash-filter", Material.LAVA_BUCKET, "&c&l雜物過濾器", "管理自動拾取過濾清單"),
    CONVENIENCE_GUIDE("guide", "convenience-guide", Material.BOOK, "&b&l便利功能指南", "查看本服特色玩法與教學");

    /** 對應終端底部實際 GUI 槽位（Slot 49 固定為關閉終端，不可更改）。 */
    public static final int[] SHORTCUT_GUI_SLOTS = {45, 46, 47, 48, 50, 51, 52, 53};
    public static final int SLOT_COUNT = SHORTCUT_GUI_SLOTS.length;

    public static final TerminalShortcut[] DEFAULT_LAYOUT = {
            HOME, BACK, SOUL_PROJECTION, STATS_OVERVIEW,
            WORLD_TIER, SF_GUIDE, QUICK_SORT, ENCHANT_CODEX
    };

    private static final Map<String, TerminalShortcut> BY_ID = new HashMap<>();

    static {
        for (TerminalShortcut s : values()) {
            BY_ID.put(s.id, s);
        }
    }

    private final String id;
    private final String actionKey;
    private final Material icon;
    private final String displayName;
    private final String description;

    TerminalShortcut(String id, String actionKey, Material icon, String displayName, String description) {
        this.id = id;
        this.actionKey = actionKey;
        this.icon = icon;
        this.displayName = displayName;
        this.description = description;
    }

    public String getId() {
        return id;
    }

    public String getActionKey() {
        return actionKey;
    }

    public Material getIcon() {
        return icon;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public boolean isEmpty() {
        return this == EMPTY;
    }

    public static TerminalShortcut fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return EMPTY;
        }
        return BY_ID.getOrDefault(raw.trim().toLowerCase(Locale.ROOT), EMPTY);
    }

    public static TerminalShortcut[] copyDefaultLayout() {
        return Arrays.copyOf(DEFAULT_LAYOUT, SLOT_COUNT);
    }

    public static List<TerminalShortcut> selectableCandidates() {
        return Arrays.stream(values()).filter(s -> s != EMPTY).toList();
    }

    public static int guiSlotToIndex(int rawSlot) {
        for (int i = 0; i < SHORTCUT_GUI_SLOTS.length; i++) {
            if (SHORTCUT_GUI_SLOTS[i] == rawSlot) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 指派新功能到指定槽位；若該非空功能已存在於其他槽位，則自動將兩格互換防重複。
     *
     * @return 若發生互換回傳原所在槽位索引（0..7），否則回傳 -1。
     */
    public static int assignWithSwap(TerminalShortcut[] layout, int targetIndex, TerminalShortcut chosen) {
        if (layout == null || layout.length != SLOT_COUNT || targetIndex < 0 || targetIndex >= SLOT_COUNT) {
            return -1;
        }
        TerminalShortcut next = (chosen != null) ? chosen : EMPTY;
        if (next == EMPTY) {
            layout[targetIndex] = EMPTY;
            return -1;
        }
        for (int i = 0; i < layout.length; i++) {
            if (i != targetIndex && layout[i] == next) {
                TerminalShortcut previous = layout[targetIndex];
                layout[targetIndex] = next;
                layout[i] = (previous != null) ? previous : EMPTY;
                return i;
            }
        }
        layout[targetIndex] = next;
        return -1;
    }

    public static String encode(TerminalShortcut[] layout) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (i > 0) {
                sb.append(',');
            }
            TerminalShortcut s = (layout != null && i < layout.length && layout[i] != null) ? layout[i] : EMPTY;
            sb.append(s.id);
        }
        return sb.toString();
    }

    public static TerminalShortcut[] decode(String raw) {
        if (raw == null || raw.isBlank()) {
            return copyDefaultLayout();
        }
        String[] parts = raw.split(",", -1);
        TerminalShortcut[] out = copyDefaultLayout();
        for (int i = 0; i < SLOT_COUNT && i < parts.length; i++) {
            String token = parts[i].trim().toLowerCase(Locale.ROOT);
            if ("empty".equals(token) || token.isEmpty()) {
                out[i] = EMPTY;
            } else {
                TerminalShortcut parsed = BY_ID.get(token);
                if (parsed != null) {
                    out[i] = parsed;
                }
            }
        }
        return out;
    }
}
