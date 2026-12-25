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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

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

        return buildCatalog(candidates, config, availablePlugins);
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

    private static @Nullable GourmetSource classifySlimefunItem(SlimefunItem sfItem, Set<String> availablePlugins) {
        // 1. 自家生態魚料理
        if (sfItem instanceof FishingSlimefunRegistry.EcologyFishDish) {
            return GourmetSource.FISHING;
        }
        // 判斷是否確實為食物
        if (!isEdibleSlimefunItem(sfItem)) {
            return null;
        }
        // 2. 外部擴充（僅依公開 Addon 名稱判斷，不碰外部原始碼）
        String addonName = (sfItem.getAddon() != null && sfItem.getAddon().getName() != null)
                ? sfItem.getAddon().getName().trim()
                : "";
        if (addonName.equalsIgnoreCase("ExoticGarden") && availablePlugins.contains("ExoticGarden")) {
            return GourmetSource.EXOTIC_GARDEN;
        }
        if (addonName.equalsIgnoreCase("Gastronomicon") && availablePlugins.contains("Gastronomicon")) {
            return GourmetSource.GASTRONOMICON;
        }
        // 3. Slimefun 本體內建食物
        if (addonName.equalsIgnoreCase("Slimefun") || isBuiltinSlimefunFoodClass(sfItem)) {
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

    private static boolean isEdibleSlimefunItem(SlimefunItem sfItem) {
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
