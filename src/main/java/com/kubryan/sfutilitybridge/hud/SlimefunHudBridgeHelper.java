package com.kubryan.sfutilitybridge.hud;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 黏液科技與 51 插件 HUD／側邊欄純邏輯輔助工具（零 Bukkit Registry 靜態依賴，便於離線 JUnit 5 驗證）：
 * <ul>
 *     <li>側邊欄動態 GEO 地理資源摘要格式化（自動涵蓋 Slimefun 核心與所有擴充註冊之地理資源）</li>
 *     <li>蓬鬆桶／無盡儲存／網路量子儲存／黏液多格箱 HUD 儲量格式化</li>
 *     <li>電動刷怪籠（ElectricSpawners）辨識與生物名稱解析</li>
 *     <li>SFU 專屬高階機器 HUD 優先路由判斷（避免被 generic EnergyNetComponent 或 yield-to-slimehud 吃掉）</li>
 * </ul>
 */
public final class SlimefunHudBridgeHelper {

    public record GeoResourceEntry(String keyPath, String displayName, int supply) {
    }

    private static final Map<String, String> GEO_NAME_TRANSLATIONS = Map.ofEntries(
            Map.entry("oil", "石油"),
            Map.entry("salt", "海鹽"),
            Map.entry("nether_ice", "下界冰"),
            Map.entry("nether ice", "下界冰"),
            Map.entry("uranium", "鈾礦"),
            Map.entry("ancient_debris", "遠古遺骸"),
            Map.entry("void_bit", "虛空碎片"),
            Map.entry("monazite", "獨居石"),
            Map.entry("liquid_nitrogen", "液態氮"),
            Map.entry("helium", "氦氣"),
            Map.entry("methane", "甲烷"),
            Map.entry("oxygen", "氧氣"),
            Map.entry("water", "水"),
            Map.entry("ice", "冰")
    );

    private static final Map<String, String> SPAWNER_MOB_CN = Map.ofEntries(
            Map.entry("ZOMBIE", "殭屍"),
            Map.entry("SKELETON", "骷髏"),
            Map.entry("CREEPER", "苦力怕"),
            Map.entry("SPIDER", "蜘蛛"),
            Map.entry("CAVE_SPIDER", "洞穴蜘蛛"),
            Map.entry("ENDERMAN", "終界使者"),
            Map.entry("BLAZE", "烈焰使者"),
            Map.entry("MAGMA_CUBE", "岩漿立方怪"),
            Map.entry("SLIME", "史萊姆"),
            Map.entry("WITCH", "女巫"),
            Map.entry("WITHER_SKELETON", "凋零骷髏"),
            Map.entry("PIGLIN", "豬布林"),
            Map.entry("ZOMBIFIED_PIGLIN", "殭屍化豬布林"),
            Map.entry("GHAST", "地獄幽靈"),
            Map.entry("GUARDIAN", "深海守衛"),
            Map.entry("DROWNED", "沉屍"),
            Map.entry("PHANTOM", "夜魅"),
            Map.entry("IRON_GOLEM", "鐵魔像"),
            Map.entry("COW", "牛"),
            Map.entry("PIG", "豬"),
            Map.entry("SHEEP", "綿羊"),
            Map.entry("CHICKEN", "雞"),
            Map.entry("VILLAGER", "村民"),
            Map.entry("SHULKER", "界伏蚌"),
            Map.entry("SILVERFISH", "蠹魚"),
            Map.entry("BREEZE", "旋風使者"),
            Map.entry("BOGGED", "沼骸")
    );

    private SlimefunHudBridgeHelper() {
    }

    /**
     * 清理並正規化 GEO 資源顯示名稱：去除 § / & 色碼，若原名已含中文則保留，否則嘗試對照常用中譯。
     */
    public static String normalizeGeoResourceName(@Nullable String rawName, @Nullable String keyPath) {
        String stripped = stripColorCodes(rawName).trim();
        if (!stripped.isEmpty() && containsCjk(stripped)) {
            return stripped;
        }
        String lowerName = stripped.toLowerCase(Locale.ROOT);
        if (GEO_NAME_TRANSLATIONS.containsKey(lowerName)) {
            return GEO_NAME_TRANSLATIONS.get(lowerName);
        }
        if (keyPath != null && !keyPath.isBlank()) {
            String lowerKey = keyPath.trim().toLowerCase(Locale.ROOT);
            if (GEO_NAME_TRANSLATIONS.containsKey(lowerKey)) {
                return GEO_NAME_TRANSLATIONS.get(lowerKey);
            }
        }
        return !stripped.isEmpty() ? stripped : (keyPath != null ? keyPath : "未知資源");
    }

    /**
     * 將動態掃描自 Slimefun Registry 的當下生態域 GEO 資源列表格式化成精簡側邊欄摘要。
     * 按產量由高到低排序、去重，最多顯示 {@code maxVisible} 種，超出部分以 {@code +N} 表示。
     */
    public static String formatSidebarGeoSummary(List<GeoResourceEntry> entries, int maxVisible) {
        if (entries == null || entries.isEmpty()) {
            return "無地理資源";
        }
        int limit = Math.max(1, maxVisible);
        List<GeoResourceEntry> sorted = new ArrayList<>();
        for (GeoResourceEntry e : entries) {
            if (e != null && e.supply() > 0) {
                sorted.add(e);
            }
        }
        if (sorted.isEmpty()) {
            return "無地理資源";
        }
        sorted.sort(Comparator.comparingInt(GeoResourceEntry::supply).reversed()
                .thenComparing(GeoResourceEntry::displayName));

        Map<String, Integer> dedup = new LinkedHashMap<>();
        for (GeoResourceEntry e : sorted) {
            String name = normalizeGeoResourceName(e.displayName(), e.keyPath());
            dedup.merge(name, e.supply(), Math::max);
        }

        List<String> names = new ArrayList<>(dedup.keySet());
        if (names.size() <= limit) {
            return String.join(" / ", names);
        }
        List<String> shown = names.subList(0, limit);
        int extra = names.size() - limit;
        return String.join(" / ", shown) + " +" + extra;
    }

    /**
     * 精簡格式化大額數量（適配蓬鬆無底桶、無盡儲存單元、Networks 量子儲存）。
     */
    public static String formatCompactCount(long value) {
        long safe = Math.max(0L, value);
        if (safe >= 1_000_000_000L) {
            return String.format(Locale.ROOT, "%.2fB", safe / 1_000_000_000.0);
        }
        if (safe >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.2fM", safe / 1_000_000.0);
        }
        if (safe >= 10_000L) {
            return String.format(Locale.ROOT, "%.1fK", safe / 1_000.0);
        }
        return String.format(Locale.ROOT, "%,d", safe);
    }

    /**
     * 格式化大容量單品儲物桶（蓬鬆木桶／無盡儲存／網路量子儲存）的 Jade HUD 狀態後綴。
     */
    public static String formatBulkStorageHudSuffix(
            String sourceLabel,
            @Nullable String storedItemPlainName,
            long storedAmount,
            long capacity
    ) {
        String tag = (sourceLabel != null && !sourceLabel.isBlank()) ? sourceLabel : "大容量儲桶";
        String capStr = capacity > 0L ? formatCompactCount(capacity) : "∞";
        if (storedAmount <= 0L || storedItemPlainName == null || storedItemPlainName.isBlank()) {
            return " &8| &d" + tag + " &8| &7空桶 &8(容量 &f" + capStr + "&8)";
        }
        String trimmedName = storedItemPlainName.length() > 14
                ? storedItemPlainName.substring(0, 13) + "…"
                : storedItemPlainName;
        return " &8| &d" + tag + " &8| &f" + trimmedName + " &e" + formatCompactCount(storedAmount) + "&7/&f" + capStr;
    }

    /**
     * 格式化 SimpleStorage / Slimefun 多格儲物箱的 Jade HUD 狀態後綴。
     */
    public static String formatMultiChestHudSuffix(String sourceLabel, int usedSlots, int totalSlots, long totalItems) {
        String tag = (sourceLabel != null && !sourceLabel.isBlank()) ? sourceLabel : "黏液儲物箱";
        return " &8| &d" + tag + " &8| &e" + Math.max(0, usedSlots) + "&7/" + Math.max(1, totalSlots)
                + " 格 &8(&f" + formatCompactCount(totalItems) + " 件&8)";
    }

    /**
     * 判斷是否為 ElectricSpawners（電動刷怪籠）方塊。
     */
    public static boolean isElectricSpawnerItem(@Nullable String sfId, @Nullable String className) {
        if (sfId != null) {
            String upper = sfId.trim().toUpperCase(Locale.ROOT);
            if (upper.startsWith("ELECTRIC_SPAWNER") || upper.equals("POWERED_SPAWNER")) {
                return true;
            }
        }
        if (className != null) {
            String lower = className.toLowerCase(Locale.ROOT);
            return lower.contains("electricspawner") || lower.contains("poweredspawner");
        }
        return false;
    }

    /**
     * 由 ElectricSpawner ID 解析刷怪生物顯示名稱（如 {@code ELECTRIC_SPAWNER_ZOMBIE} → {@code 殭屍}）。
     */
    public static @Nullable String extractElectricSpawnerMobLabel(@Nullable String sfId) {
        if (sfId == null || sfId.isBlank()) {
            return null;
        }
        String upper = sfId.trim().toUpperCase(Locale.ROOT);
        String prefix = "ELECTRIC_SPAWNER_";
        if (!upper.startsWith(prefix) || upper.length() <= prefix.length()) {
            return null;
        }
        String rawMob = upper.substring(prefix.length());
        // 去掉尾端等級數字（如 _2 / _3）
        rawMob = rawMob.replaceFirst("_\\d+$", "");
        String cn = SPAWNER_MOB_CN.get(rawMob);
        if (cn != null) {
            return cn;
        }
        String[] parts = rawMob.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (!p.isEmpty()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    /**
     * 判斷指定 Slimefun ID 是否為 SFU 具備專屬進階 HUD 的自家核心機器。
     * 這類機器即使實作了 {@code EnergyNetComponent} 或伺服器裝有 SlimeHUD，仍應由 SFU 優先顯示進階狀態。
     */
    public static boolean isSfuDedicatedMachineId(@Nullable String sfId) {
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String id = sfId.trim().toUpperCase(Locale.ROOT);
        return id.startsWith("SFU_FLUX_")
                || id.equals("SFU_SOUL_FORGE_CORE")
                || id.startsWith("SFU_CHUNK_LOADER")
                || id.equals("SFU_ADVANCED_CHUNK_LOADER")
                || id.equals("SFU_CRUSHING_MILL_CORE")
                || id.startsWith("SFU_MM_")
                || id.startsWith("SFU_KINETIC_")
                || id.equals("SFU_WINDMILL_CORE")
                || id.equals("SFU_WATERWHEEL_CORE")
                || id.startsWith("SFU_CABLEWAY_")
                || id.startsWith("SFU_CHUNK_DESTROYER")
                || id.equals("SFU_FARM_MANAGER")
                || id.startsWith("SFU_AGRO_")
                || id.equals("SFU_CROP_HARVESTER")
                || id.equals("SFU_TREE_FORESTER")
                || id.equals("SFU_FORESTRY_MANAGER")
                || id.equals("SFU_RANCH_COLLECTOR")
                || id.equals("SFU_GREENHOUSE_SPRINKLER")
                || id.equals("SFU_AUTO_FISHER")
                || id.equals("SFU_LIVESTOCK_MANAGER")
                || id.equals("SFU_BREEDING_MANAGER");
    }

    public static String stripColorCodes(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replaceAll("(?i)[§&][0-9A-FK-ORX]", "");
    }

    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            Character.UnicodeBlock block = Character.UnicodeBlock.of(text.charAt(i));
            if (block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                    || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                    || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS) {
                return true;
            }
        }
        return false;
    }
}
