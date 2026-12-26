package com.kubryan.sfutilitybridge.gourmet;

import com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.DietCookie;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.FortuneCookie;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.Juice;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.MeatJerky;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.MonsterJerky;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 跨插件料理動態偵測橋接器（零 GPL 原始碼依賴）：
 * <ul>
 *     <li>僅讀取 Slimefun 公開 Registry、Addon 名稱、公開方法與物品 PDC 鍵值。</li>
 *     <li>嚴格不包含原版食物。</li>
 *     <li>依來源權重去重（FISHING &gt; EXOTIC_GARDEN &gt; GASTRONOMICON &gt; BREWERY_MENU &gt; SLIMEFUN）。</li>
 * </ul>
 */
public final class GourmetExternalBridge {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    public record Candidate(GourmetSource source, String itemId, String displayName, Material icon) {
    }

    private GourmetExternalBridge() {
    }

    /**
     * 掃描目前伺服器已載入的 Slimefun 物品與 YAML 手動補錄條目，產出正規化去重後的料理目錄。
     */
    public static Map<String, GourmetEntry> scanCatalog(GourmetCodexConfig config) {
        List<Candidate> candidates = new ArrayList<>();
        Set<String> availablePlugins = new java.util.HashSet<>();
        for (GourmetSource src : GourmetSource.values()) {
            String req = src.requiredPlugin();
            if (req != null && Bukkit.getPluginManager().isPluginEnabled(req)) {
                availablePlugins.add(req);
            }
        }

        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            for (SlimefunItem sfItem : Slimefun.getRegistry().getEnabledSlimefunItems()) {
                if (sfItem == null || sfItem.isDisabled()) {
                    continue;
                }
                GourmetSource classified = classifySlimefunItem(sfItem, availablePlugins);
                if (classified == null || !config.isSourceEnabled(classified)) {
                    continue;
                }
                String display = cleanDisplayName(sfItem);
                Material icon = (sfItem.getItem() != null && !sfItem.getItem().getType().isAir())
                        ? sfItem.getItem().getType()
                        : classified.icon();
                candidates.add(new Candidate(classified, sfItem.getId(), display, icon));
            }
        }

        // 自動掃描 BreweryMenu / Brewery 已註冊飲品配方（僅讀公開 YAML 設定檔，避免分頁預設為空）
        if (availablePlugins.contains("BreweryMenu") && config.isSourceEnabled(GourmetSource.BREWERY_MENU)) {
            scanBreweryMenuCandidates(candidates);
        }

        return buildCatalog(candidates, config, availablePlugins);
    }

    private static void scanBreweryMenuCandidates(List<Candidate> out) {
        Plugin brewMenu = Bukkit.getPluginManager().getPlugin("BreweryMenu");
        Plugin brewery = Bukkit.getPluginManager().getPlugin("Brewery");
        List<File> yamlCandidates = new ArrayList<>();
        if (brewMenu != null && brewMenu.getDataFolder() != null) {
            yamlCandidates.add(new File(brewMenu.getDataFolder(), "recipes.yml"));
            yamlCandidates.add(new File(brewMenu.getDataFolder(), "config.yml"));
        }
        if (brewery != null && brewery.getDataFolder() != null) {
            yamlCandidates.add(new File(brewery.getDataFolder(), "recipes.yml"));
            yamlCandidates.add(new File(brewery.getDataFolder(), "config.yml"));
        }
        for (File file : yamlCandidates) {
            if (!file.isFile()) {
                continue;
            }
            try {
                YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
                ConfigurationSection recipes = yml.getConfigurationSection("recipes");
                if (recipes == null) {
                    recipes = yml.getConfigurationSection("drinks");
                }
                if (recipes == null) {
                    continue;
                }
                for (String key : recipes.getKeys(false)) {
                    ConfigurationSection entry = recipes.getConfigurationSection(key);
                    String rawName = (entry != null) ? entry.getString("name", key) : key;
                    if (rawName == null || rawName.isBlank()) {
                        rawName = key;
                    }
                    // Brewery 常見格式 "劣質名/普通名/極品名"，取中間普通名或第一段
                    String[] tiers = rawName.split("/");
                    String picked = tiers.length >= 2 ? tiers[1] : tiers[0];
                    String cleanName = org.bukkit.ChatColor.stripColor(picked.replace('&', '§')).trim();
                    if (cleanName.isEmpty()) {
                        cleanName = key;
                    }
                    out.add(new Candidate(GourmetSource.BREWERY_MENU, normalizeToken(key), cleanName, Material.POTION));
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 純邏輯目錄建置（供 JUnit 5 驗證去重優先序、排除清單、補錄條目與未安裝插件隱藏）。
     */
    public static Map<String, GourmetEntry> buildCatalog(
            List<Candidate> candidates,
            GourmetCodexConfig config,
            Set<String> availablePlugins
    ) {
        // 先依來源權重由高到低排序，確保同 itemId 由最高優先來源取得
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparingInt((Candidate c) -> c.source().priority()).reversed());

        Map<String, GourmetEntry> byKey = new LinkedHashMap<>();
        Map<String, GourmetSource> claimedItemIds = new HashMap<>();

        for (Candidate c : sorted) {
            if (c == null || c.itemId() == null || c.itemId().isBlank()) {
                continue;
            }
            if (!isSourceAvailable(c.source(), config, availablePlugins)) {
                continue;
            }
            String normId = c.itemId().trim().toUpperCase(Locale.ROOT);
            String fullKey = GourmetEntry.buildKey(c.source(), normId);
            if (isExcluded(config.excludeIds(), normId, fullKey)) {
                continue;
            }
            if (claimedItemIds.containsKey(normId)) {
                continue;
            }
            claimedItemIds.put(normId, c.source());
            byKey.put(fullKey, new GourmetEntry(fullKey, c.source(), normId, c.displayName(), c.icon()));
        }

        // 套用手動補錄清單
        for (GourmetCodexConfig.IncludeSpec spec : config.includeEntries()) {
            if (!isSourceAvailable(spec.source(), config, availablePlugins)) {
                continue;
            }
            String normId = spec.itemId().trim().toUpperCase(Locale.ROOT);
            String fullKey = GourmetEntry.buildKey(spec.source(), normId);
            if (isExcluded(config.excludeIds(), normId, fullKey)) {
                continue;
            }
            if (!byKey.containsKey(fullKey)) {
                byKey.put(fullKey, new GourmetEntry(fullKey, spec.source(), normId, spec.displayName(), spec.material()));
            }
        }
        return byKey;
    }

    public static boolean isSourceAvailable(
            GourmetSource source,
            GourmetCodexConfig config,
            Set<String> availablePlugins
    ) {
        if (!config.isSourceEnabled(source)) {
            return false;
        }
        String req = source.requiredPlugin();
        return req == null || availablePlugins.contains(req);
    }

    private static boolean isExcluded(Set<String> excludes, String normId, String fullKey) {
        return excludes.contains(normId) || excludes.contains(fullKey);
    }

    /**
     * 純邏輯計算新解鎖的里程碑稱號（已解鎖者永久保留，絕不倒扣）。
     */
    public static List<GourmetCodexConfig.MilestoneTitle> computeNewlyUnlockedTitles(
            Set<String> alreadyUnlockedIds,
            int unlockedDishes,
            int totalDishes,
            List<GourmetCodexConfig.MilestoneTitle> milestones
    ) {
        if (totalDishes <= 0 || milestones == null || milestones.isEmpty()) {
            return List.of();
        }
        double percent = (unlockedDishes * 100.0) / totalDishes;
        List<GourmetCodexConfig.MilestoneTitle> newly = new ArrayList<>();
        for (GourmetCodexConfig.MilestoneTitle m : milestones) {
            if (alreadyUnlockedIds.contains(m.id())) {
                continue;
            }
            if (percent + 1e-9 >= m.percent()) {
                newly.add(m);
            }
        }
        return newly;
    }

    private static final Set<String> EXTRA_FOOD_ADDON_NAMES = Set.of(
            "wildernether",
            "galactifun",
            "alchimiavitae",
            "potionexpansion"
    );

    private static @Nullable GourmetSource classifySlimefunItem(SlimefunItem sfItem, Set<String> availablePlugins) {
        boolean isEcoFish = sfItem instanceof FishingSlimefunRegistry.EcologyFishDish;
        String addonName = (sfItem.getAddon() != null && sfItem.getAddon().getName() != null)
                ? sfItem.getAddon().getName().trim()
                : "";
        boolean edible = isEcoFish || isEdibleSlimefunItem(sfItem, addonName);
        return classifyAddonFoodSource(addonName, isEcoFish, edible, isBuiltinSlimefunFoodClass(sfItem), availablePlugins);
    }

    /**
     * 純邏輯來源分類（供 JUnit 5 離線測試驗證 Wildernether／Galactifun／AlchimiaVitae／PotionExpansion 納入）。
     */
    public static @Nullable GourmetSource classifyAddonFoodSource(
            @Nullable String addonName,
            boolean isEcologyFish,
            boolean isEdible,
            boolean isBuiltinSlimefunFood,
            Set<String> availablePlugins
    ) {
        if (isEcologyFish) {
            return GourmetSource.FISHING;
        }
        if (!isEdible) {
            return null;
        }
        String cleanAddon = addonName != null ? addonName.trim() : "";
        if (cleanAddon.equalsIgnoreCase("ExoticGarden") && availablePlugins.contains("ExoticGarden")) {
            return GourmetSource.EXOTIC_GARDEN;
        }
        if (cleanAddon.equalsIgnoreCase("Gastronomicon") && availablePlugins.contains("Gastronomicon")) {
            return GourmetSource.GASTRONOMICON;
        }
        if (cleanAddon.equalsIgnoreCase("Slimefun")
                || isBuiltinSlimefunFood
                || EXTRA_FOOD_ADDON_NAMES.contains(cleanAddon.toLowerCase(Locale.ROOT))) {
            return GourmetSource.SLIMEFUN;
        }
        return null;
    }

    private static boolean isBuiltinSlimefunFoodClass(SlimefunItem sfItem) {
        return sfItem instanceof MeatJerky
                || sfItem instanceof MonsterJerky
                || sfItem instanceof Juice
                || sfItem instanceof DietCookie
                || sfItem instanceof FortuneCookie;
    }

    private static boolean isEdibleSlimefunItem(SlimefunItem sfItem, String addonName) {
        if (isBuiltinSlimefunFoodClass(sfItem)) {
            return true;
        }
        // 公開方法反射探測（相容 ExoticGarden / Gastronomicon / 自訂擴充食物）
        for (String methodName : new String[]{"getFoodValue", "getHunger", "getFoodLevel"}) {
            try {
                Method m = sfItem.getClass().getMethod(methodName);
                if (m.getParameterCount() == 0 && m.invoke(sfItem) instanceof Number num && num.intValue() > 0) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        // Wildernether / Galactifun / AlchimiaVitae / PotionExpansion 之可食用／可飲用擴充料理與藥劑
        if (EXTRA_FOOD_ADDON_NAMES.contains(addonName.toLowerCase(Locale.ROOT))
                && sfItem.getItem() != null && !sfItem.getItem().getType().isAir()) {
            Material mat = sfItem.getItem().getType();
            if (mat.isEdible() || mat == Material.HONEY_BOTTLE || mat == Material.MILK_BUCKET) {
                return true;
            }
            if ((addonName.equalsIgnoreCase("PotionExpansion") || addonName.equalsIgnoreCase("AlchimiaVitae"))
                    && mat == Material.POTION) {
                return true;
            }
        }
        return false;
    }

    private static String cleanDisplayName(SlimefunItem sfItem) {
        String raw = sfItem.getItemName();
        if (raw == null || raw.isBlank()) {
            return sfItem.getId();
        }
        // 移除舊式 § 色碼以便純文字排序與表單顯示
        return org.bukkit.ChatColor.stripColor(raw.replace('&', '§')).trim();
    }

    /**
     * 安全嘗試從非 Slimefun 物品中辨識 BreweryMenu 飲品識別碼（僅讀公開 PDC，不碰 GPL 原始碼）。
     */
    public static @Nullable String tryExtractBreweryId(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        for (NamespacedKey key : pdc.getKeys()) {
            String ns = key.getNamespace().toLowerCase(Locale.ROOT);
            String k = key.getKey().toLowerCase(Locale.ROOT);
            if (ns.contains("brewery") || ns.contains("brewmenu") || k.contains("brew")) {
                String strVal = pdc.get(key, PersistentDataType.STRING);
                if (strVal != null && !strVal.isBlank()) {
                    return normalizeToken(strVal);
                }
            }
        }
        // 若物品無字串 PDC 但有顯示名稱，交由呼叫端與手動補錄清單比對
        if (meta.hasDisplayName()) {
            String plain = PLAIN.serialize(meta.displayName());
            if (!plain.isBlank()) {
                return normalizeToken(plain);
            }
        }
        return null;
    }

    public static String normalizeToken(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_\\u4E00-\\u9FFF]+", "_");
    }
}
