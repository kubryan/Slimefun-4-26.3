package com.kubryan.sfutilitybridge.planner;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.slimefun.RecipeEquivalenceManager;
import com.kubryan.sfutilitybridge.storage.StorageEndpoint;
import com.kubryan.sfutilitybridge.storage.StorageNetworkManager;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 製作材料規劃器核心服務（Java 與基岩版完全共用）：
 * - 動態索引 Slimefun 全部已註冊物品與 ItemGroup（不因研究未解鎖而隱藏）
 * - 支援物品顯示名稱（去色碼）與 Slimefun ID 搜尋
 * - 提供玩家研究解鎖狀態查詢
 * - 透過 PDC 保存手動規劃（上限 16 筆）與搜尋歷史（上限 12 筆）
 */
public final class MaterialPlannerManager {

    public static final int MAX_SAVED_PLANS = 16;
    public static final int MAX_SEARCH_HISTORY = 12;
    public static final int MAX_WEB_CART_ITEMS = 12;
    public static final String DEFAULT_WEB_BASE_URL = "https://kubryan.github.io/Slimefun-4-26.3/";

    private final SFUtilityBridge plugin;
    private final NamespacedKey savedPlansKey;
    private final NamespacedKey searchHistoryKey;
    private final NamespacedKey pinnedPlanIdKey;
    private final NamespacedKey webCartKey;
    private final Map<UUID, CachedProgress> hudProgressCache = new ConcurrentHashMap<>();

    private boolean featureEnabled;
    private String webBaseUrl = "";
    private boolean startupDriftChecked;
    private int cachedRegistrySize = -1;
    private List<IndexedItem> indexedItems = List.of();
    private List<CategoryEntry> indexedCategories = List.of();

    public record IndexedItem(
            SlimefunItem item,
            String id,
            String displayName,
            String searchLower,
            String groupKey
    ) {}

    public record CategoryEntry(
            String key,
            ItemGroup group,
            String displayName,
            ItemStack icon,
            List<IndexedItem> items
    ) {
        public ItemStack resolveIconFor(Player viewer) {
            if (group != null && viewer != null) {
                try {
                    ItemStack localized = group.getItem(viewer);
                    if (localized != null && !localized.getType().isAir()) {
                        return localized.clone();
                    }
                } catch (Throwable ignored) {
                }
            }
            return icon != null ? icon.clone() : new ItemStack(Material.CHEST);
        }

        public String resolveDisplayNameFor(Player viewer) {
            if (group != null && viewer != null) {
                try {
                    String localizedName = MaterialKey.stripColors(group.getDisplayName(viewer));
                    if (!localizedName.isEmpty()) {
                        return localizedName;
                    }
                    ItemStack localized = group.getItem(viewer);
                    String fromItem = MaterialKey.plainDisplayNameOf(localized);
                    if (!fromItem.isEmpty()) {
                        return fromItem;
                    }
                } catch (Throwable ignored) {
                }
            }
            return displayName;
        }
    }

    public record ProgressSnapshot(
            PlannerModels.SavedPlan plan,
            PlannerModels.PlanResult result,
            int percent,
            List<PlannerModels.MaterialLine> topMissing,
            boolean hasUnresolvable,
            boolean completed
    ) {}

    private record CachedProgress(String planId, int inventoryHash, long computedAtMs, ProgressSnapshot snapshot) {}

    /**
     * 整合玩家主背包與（若攜帶已綁定無線終端）簡易儲物網路（含蓬鬆桶／無盡儲存／量子儲存）之庫存快照。
     */
    public record CombinedInventoryScan(
            Map<MaterialKey, Long> totalCounts,
            Map<MaterialKey, Long> backpackCounts,
            Map<MaterialKey, Long> storageCounts,
            @Nullable StorageNetworkManager.StorageNetwork network
    ) {
        public boolean hasStorageConnected() {
            return network != null;
        }
    }

    /** 一鍵從儲物網路領料結果摘要 */
    public record WithdrawSummary(boolean connected, int itemTypesPulled, int totalItemsPulled, boolean bagFull) {}

    public MaterialPlannerManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.savedPlansKey = new NamespacedKey(plugin, "planner_saved_plans");
        this.searchHistoryKey = new NamespacedKey(plugin, "planner_search_history");
        this.pinnedPlanIdKey = new NamespacedKey(plugin, "planner_pinned_plan_id");
        this.webCartKey = new NamespacedKey(plugin, "planner_web_cart");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("material-planner.enabled", true);
        this.webBaseUrl = normalizeWebBaseUrl(plugin.getConfig().getString("material-planner.web-url", DEFAULT_WEB_BASE_URL));
        this.startupDriftChecked = false;
        this.cachedRegistrySize = -1;
        this.hudProgressCache.clear();
        if (this.featureEnabled && !this.webBaseUrl.isEmpty() && plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (isWebExportEnabled() && !startupDriftChecked) {
                    ensureIndexFresh();
                }
            }, 40L);
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled && Bukkit.getPluginManager().isPluginEnabled("Slimefun");
    }

    public boolean isWebExportEnabled() {
        return isFeatureEnabled() && !webBaseUrl.isEmpty();
    }

    public String getWebBaseUrl() {
        return webBaseUrl;
    }

    /**
     * 正規化網頁圖鑑網址前綴：僅接受 http:// 或 https://，自動補齊結尾斜線；空值或非法網址一律回傳空字串（停用）。
     */
    public static String normalizeWebBaseUrl(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            return "";
        }
        int hashIdx = trimmed.indexOf('#');
        if (hashIdx >= 0) {
            trimmed = trimmed.substring(0, hashIdx);
        }
        int queryIdx = trimmed.indexOf('?');
        if (queryIdx >= 0) {
            trimmed = trimmed.substring(0, queryIdx);
        }
        return trimmed.endsWith("/") ? trimmed : trimmed + "/";
    }

    /**
     * 延遲建置或自動刷新 Slimefun 全物品與分類索引（確保所有擴充插件皆已註冊完成）。
     */
    private void ensureIndexFresh() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            indexedItems = List.of();
            indexedCategories = List.of();
            return;
        }
        List<SlimefunItem> all = Slimefun.getRegistry().getAllSlimefunItems();
        if (all.size() == cachedRegistrySize && !indexedItems.isEmpty()) {
            if (isWebExportEnabled() && !startupDriftChecked) {
                startupDriftChecked = true;
                PlannerWebExporter.warnIfCatalogIdsDrifted(plugin, indexedItems);
            }
            return;
        }

        List<IndexedItem> items = new ArrayList<>(all.size());
        Map<String, List<IndexedItem>> byGroup = new LinkedHashMap<>();
        Map<String, ItemGroup> groupRef = new LinkedHashMap<>();

        for (SlimefunItem sf : all) {
            if (sf == null || sf.isDisabled() || sf.getItem() == null || sf.getItem().getType().isAir()) {
                continue;
            }
            String id = sf.getId();
            String plainName = MaterialKey.stripColors(sf.getItemName());
            if (plainName.isEmpty()) {
                plainName = id;
            }
            ItemGroup group = sf.getItemGroup();
            String gKey = (group != null && group.getKey() != null) ? group.getKey().toString() : "slimefun:other";
            String searchLower = (plainName + " " + id).toLowerCase(Locale.ROOT);

            IndexedItem entry = new IndexedItem(sf, id, plainName, searchLower, gKey);
            items.add(entry);
            byGroup.computeIfAbsent(gKey, k -> new ArrayList<>()).add(entry);
            if (group != null) {
                groupRef.putIfAbsent(gKey, group);
            }
        }

        items.sort(Comparator.comparing(IndexedItem::displayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(IndexedItem::id, String.CASE_INSENSITIVE_ORDER));

        List<CategoryEntry> categories = new ArrayList<>(byGroup.size());
        for (Map.Entry<String, List<IndexedItem>> e : byGroup.entrySet()) {
            String gKey = e.getKey();
            List<IndexedItem> groupItems = e.getValue();
            ItemGroup group = groupRef.get(gKey);
            String gName;
            ItemStack gIcon;
            if (group != null) {
                gIcon = resolveGroupIconFallback(group, groupItems);
                gName = MaterialKey.plainDisplayNameOf(gIcon);
                if (gName.isEmpty() || gName.equalsIgnoreCase("Book") || gName.equalsIgnoreCase("Chest")) {
                    gName = group.getKey().getKey();
                }
            } else {
                gIcon = !groupItems.isEmpty() ? groupItems.get(0).item().getItem().clone() : new ItemStack(Material.CHEST);
                gName = "其他物品";
            }
            categories.add(new CategoryEntry(gKey, group, gName, gIcon, Collections.unmodifiableList(groupItems)));
        }
        categories.sort(Comparator.comparing(CategoryEntry::displayName, String.CASE_INSENSITIVE_ORDER));

        this.indexedItems = Collections.unmodifiableList(items);
        this.indexedCategories = Collections.unmodifiableList(categories);
        this.cachedRegistrySize = all.size();
        if (isWebExportEnabled() && !startupDriftChecked) {
            startupDriftChecked = true;
            PlannerWebExporter.warnIfCatalogIdsDrifted(plugin, this.indexedItems);
        }
    }

    private static ItemStack resolveGroupIconFallback(ItemGroup group, List<IndexedItem> groupItems) {
        // 1. 透過反射讀取 ItemGroup.item 原始圖示（不依賴 Player 物件）
        try {
            Class<?> cls = group.getClass();
            while (cls != null && cls != Object.class) {
                try {
                    java.lang.reflect.Field f = cls.getDeclaredField("item");
                    f.setAccessible(true);
                    Object val = f.get(group);
                    if (val instanceof ItemStack stack && !stack.getType().isAir()) {
                        return stack.clone();
                    }
                    break;
                } catch (NoSuchFieldException ignored) {
                    cls = cls.getSuperclass();
                }
            }
        } catch (Throwable ignored) {
        }
        // 2. 退回使用該分類第一個 Slimefun 物品當代表圖示
        if (groupItems != null && !groupItems.isEmpty()) {
            ItemStack first = groupItems.get(0).item().getItem();
            if (first != null && !first.getType().isAir()) {
                return first.clone();
            }
        }
        return new ItemStack(Material.CHEST);
    }

    public List<CategoryEntry> getCategories() {
        ensureIndexFresh();
        return indexedCategories;
    }

    public List<IndexedItem> searchItems(String rawQuery) {
        ensureIndexFresh();
        if (rawQuery == null || rawQuery.isBlank()) {
            return indexedItems;
        }
        String q = rawQuery.trim().toLowerCase(Locale.ROOT);
        List<IndexedItem> exact = new ArrayList<>();
        List<IndexedItem> partial = new ArrayList<>();
        for (IndexedItem entry : indexedItems) {
            if (entry.id().equalsIgnoreCase(q) || entry.displayName().equalsIgnoreCase(q)) {
                exact.add(entry);
            } else if (entry.searchLower().contains(q)) {
                partial.add(entry);
            }
        }
        exact.addAll(partial);
        return exact;
    }

    public PlannerModels.ResearchStatus resolveResearchStatus(Player player, SlimefunItem item) {
        if (item == null) {
            return PlannerModels.ResearchStatus.NONE;
        }
        Research research = item.getResearch();
        if (research == null || !research.isEnabled()) {
            return PlannerModels.ResearchStatus.NONE;
        }
        if (player == null) {
            return PlannerModels.ResearchStatus.LOCKED;
        }
        Optional<PlayerProfile> profileOpt = PlayerProfile.find(player);
        if (profileOpt.isPresent() && profileOpt.get().hasUnlocked(research)) {
            return PlannerModels.ResearchStatus.UNLOCKED;
        }
        return PlannerModels.ResearchStatus.LOCKED;
    }

    public PlannerModels.PlanResult calculatePlan(Player player, SlimefunItem target, int amount, PlannerModels.PlanMode mode) {
        return calculatePlanWithScan(player, target, amount, mode).result();
    }

    public record PlanWithScan(PlannerModels.PlanResult result, CombinedInventoryScan scan) {}

    public PlanWithScan calculatePlanWithScan(Player player, SlimefunItem target, int amount, PlannerModels.PlanMode mode) {
        CombinedInventoryScan scan = scanPlayerAndStorageInventory(player);
        PlannerModels.PlanResult result = RecipeCalculator.calculate(
                target,
                amount,
                mode,
                scan.totalCounts(),
                sf -> resolveResearchStatus(player, sf),
                this::resolveEquivalentKeys
        );
        return new PlanWithScan(result, scan);
    }

    /**
     * 同時掃描玩家主背包（0..35）與玩家背包中第一個有效綁定無線終端所連線之簡易儲物網路
     * （完整涵蓋原版箱、蓬鬆大木桶、無盡儲存單元、Networks 量子儲存與黏液多格箱）。
     */
    public CombinedInventoryScan scanPlayerAndStorageInventory(@Nullable Player player) {
        Map<MaterialKey, Long> backpack = RecipeCalculator.scanPlayerInventory(player);
        Map<MaterialKey, Long> storage = new HashMap<>();
        StorageNetworkManager.StorageNetwork network = null;

        StorageNetworkManager storageMgr = plugin.getStorageNetworkManager();
        if (player != null && storageMgr != null && storageMgr.isEnabled()) {
            network = storageMgr.resolvePlayerWirelessNetwork(player);
            if (network != null) {
                Map<ItemStack, Long> rawTotals = new LinkedHashMap<>();
                for (StorageEndpoint ep : network.endpoints()) {
                    ep.collectItems(rawTotals);
                }
                for (Map.Entry<ItemStack, Long> entry : rawTotals.entrySet()) {
                    ItemStack st = entry.getKey();
                    long amt = entry.getValue() != null ? entry.getValue() : 0L;
                    if (st == null || amt <= 0L) continue;
                    MaterialKey key = MaterialKey.fromItemStack(st);
                    if (key != null) {
                        storage.merge(key, amt, Long::sum);
                    }
                }
            }
        }

        Map<MaterialKey, Long> combined = new HashMap<>(backpack);
        for (Map.Entry<MaterialKey, Long> e : storage.entrySet()) {
            combined.merge(e.getKey(), e.getValue(), Long::sum);
        }
        return new CombinedInventoryScan(combined, backpack, storage, network);
    }

    /**
     * 將指定 {@link MaterialKey} 轉換為 {@link RecipeEquivalenceManager} 同群組之所有等價 {@link MaterialKey}。
     */
    public List<MaterialKey> resolveEquivalentKeys(@Nullable MaterialKey key) {
        RecipeEquivalenceManager eq = plugin.getRecipeEquivalenceManager();
        if (key == null || eq == null || !eq.isFeatureEnabled()) {
            return List.of();
        }
        String token = key.isSlimefun()
                ? "SF:" + key.getSlimefunId().toUpperCase(Locale.ROOT)
                : (key.getVanillaMaterial() != null ? "VANILLA:" + key.getVanillaMaterial().name() : null);
        Set<String> tokens = eq.getEquivalentTokens(token);
        if (tokens.isEmpty()) {
            return List.of();
        }
        List<MaterialKey> out = new ArrayList<>(tokens.size());
        for (String t : tokens) {
            if (t.startsWith("SF:")) {
                out.add(MaterialKey.slimefun(t.substring(3)));
            } else if (t.startsWith("VANILLA:")) {
                Material mat = Material.matchMaterial(t.substring(8));
                if (mat != null) {
                    out.add(MaterialKey.vanilla(mat));
                }
            }
        }
        return out;
    }

    /**
     * 一鍵從玩家已綁定無線終端的簡易儲物網路提取目前背包尚缺的材料（遵守背包空位上限與原版↔黏液等價，零吞物）。
     */
    public WithdrawSummary withdrawNeededFromStorage(Player player, PlannerModels.PlanResult result) {
        StorageNetworkManager storageMgr = plugin.getStorageNetworkManager();
        if (player == null || result == null || storageMgr == null || !storageMgr.isEnabled()) {
            return new WithdrawSummary(false, 0, 0, false);
        }
        StorageNetworkManager.StorageNetwork network = storageMgr.resolvePlayerWirelessNetwork(player);
        if (network == null) {
            return new WithdrawSummary(false, 0, 0, false);
        }

        Map<MaterialKey, Long> backpackWorking = new HashMap<>(RecipeCalculator.scanPlayerInventory(player));
        Map<ItemStack, Long> rawStorage = new LinkedHashMap<>();
        Map<ItemStack, List<StorageEndpoint>> endpointIndex = new HashMap<>();
        Map<ItemStack, Long> epTemp = new LinkedHashMap<>();
        for (StorageEndpoint ep : network.endpoints()) {
            epTemp.clear();
            ep.collectItems(epTemp);
            for (Map.Entry<ItemStack, Long> entry : epTemp.entrySet()) {
                long amt = entry.getValue() != null ? entry.getValue() : 0L;
                if (amt <= 0L) continue;
                rawStorage.merge(entry.getKey(), amt, Long::sum);
                endpointIndex.computeIfAbsent(entry.getKey(), k -> new ArrayList<>(2)).add(ep);
            }
        }
        // 建立 MaterialKey -> 可提取真實範本清單
        Map<MaterialKey, List<ItemStack>> templatesByKey = new HashMap<>();
        for (Map.Entry<ItemStack, Long> e : rawStorage.entrySet()) {
            if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0L) continue;
            MaterialKey mk = MaterialKey.fromItemStack(e.getKey());
            if (mk != null) {
                templatesByKey.computeIfAbsent(mk, k -> new ArrayList<>()).add(e.getKey());
            }
        }

        int typesPulled = 0;
        int totalPulled = 0;
        boolean bagFull = false;

        for (PlannerModels.MaterialLine line : result.materials()) {
            long alreadyInBag = PlannerAddonCompat.deductAvailableWithEquivalence(
                    line.key(), line.required(), backpackWorking, this::resolveEquivalentKeys);
            long need = Math.max(0L, line.required() - alreadyInBag);
            if (need <= 0L) continue;

            // 先試精確鍵，再試等價鍵
            List<MaterialKey> lookupKeys = new ArrayList<>();
            lookupKeys.add(line.key());
            for (MaterialKey alt : resolveEquivalentKeys(line.key())) {
                if (!alt.equals(line.key())) lookupKeys.add(alt);
            }

            int pulledForThisLine = 0;
            for (MaterialKey candidateKey : lookupKeys) {
                if (need <= 0L) break;
                List<ItemStack> templates = templatesByKey.get(candidateKey);
                if (templates == null || templates.isEmpty()) continue;

                for (ItemStack tpl : templates) {
                    if (need <= 0L) break;
                    int freeCap = computeBackpackFreeSpaceFor(player.getInventory(), tpl);
                    if (freeCap <= 0) {
                        bagFull = true;
                        break;
                    }
                    int want = (int) Math.min(need, freeCap);
                    if (want <= 0) continue;

                    List<ItemStack> extracted = storageMgr.extractItems(network, tpl, want, endpointIndex.get(tpl));
                    for (ItemStack stack : extracted) {
                        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) continue;
                        int before = stack.getAmount();
                        Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
                        int leftoverAmt = 0;
                        for (ItemStack left : overflow.values()) {
                            leftoverAmt += left.getAmount();
                            // 無法塞入背包的餘料立即安全歸還儲物網路，絕不掉地上或遺失
                            storageMgr.insertItem(network, left);
                            bagFull = true;
                        }
                        int accepted = Math.max(0, before - leftoverAmt);
                        pulledForThisLine += accepted;
                        totalPulled += accepted;
                        need -= accepted;
                    }
                }
            }
            if (pulledForThisLine > 0) {
                typesPulled++;
            }
        }
        hudProgressCache.remove(player.getUniqueId());
        return new WithdrawSummary(true, typesPulled, totalPulled, bagFull);
    }

    private static int computeBackpackFreeSpaceFor(Inventory inv, ItemStack template) {
        int maxStack = Math.max(1, template.getMaxStackSize());
        int free = 0;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack cur = inv.getItem(slot);
            if (cur == null || cur.getType().isAir()) {
                free += maxStack;
            } else if (cur.isSimilar(template) && cur.getAmount() < maxStack) {
                free += (maxStack - cur.getAmount());
            }
        }
        return free;
    }

    // ==================== 搜尋歷史（PDC 保存，上限 12 筆） ====================

    public List<String> getSearchHistory(Player player) {
        if (player == null) {
            return List.of();
        }
        String raw = player.getPersistentDataContainer().get(searchHistoryKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (!t.isEmpty()) {
                list.add(t);
            }
        }
        return list;
    }

    public void recordSearchHistory(Player player, String keyword) {
        if (player == null || keyword == null || keyword.isBlank()) {
            return;
        }
        String clean = keyword.replace("\n", " ").replace("\r", " ").trim();
        if (clean.isEmpty()) {
            return;
        }
        List<String> history = new ArrayList<>(getSearchHistory(player));
        history.removeIf(existing -> existing.equalsIgnoreCase(clean));
        history.add(0, clean);
        if (history.size() > MAX_SEARCH_HISTORY) {
            history = new ArrayList<>(history.subList(0, MAX_SEARCH_HISTORY));
        }
        player.getPersistentDataContainer().set(searchHistoryKey, PersistentDataType.STRING, String.join("\n", history));
    }

    public void clearSearchHistory(Player player) {
        if (player == null) {
            return;
        }
        player.getPersistentDataContainer().remove(searchHistoryKey);
    }

    // ==================== 手動保存規劃（PDC 保存，上限 16 筆） ====================

    public List<PlannerModels.SavedPlan> getSavedPlans(Player player) {
        if (player == null) {
            return List.of();
        }
        String raw = player.getPersistentDataContainer().get(savedPlansKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<PlannerModels.SavedPlan> plans = new ArrayList<>();
        for (String line : raw.split("\n")) {
            String[] parts = line.split("\\|");
            if (parts.length < 5) {
                continue;
            }
            try {
                String planId = parts[0];
                String targetId = parts[1];
                int amount = Math.clamp(Integer.parseInt(parts[2]), 1, RecipeCalculator.MAX_TARGET_AMOUNT);
                PlannerModels.PlanMode mode = "DIRECT".equalsIgnoreCase(parts[3])
                        ? PlannerModels.PlanMode.DIRECT
                        : PlannerModels.PlanMode.BASE;
                long savedAt = Long.parseLong(parts[4]);
                plans.add(new PlannerModels.SavedPlan(planId, targetId, amount, mode, savedAt));
            } catch (NumberFormatException ignored) {
            }
        }
        return plans;
    }

    /**
     * 手動保存規劃：若已存在相同目標與模式則更新數量與時間，否則新增（上限 16 筆）。
     * 回傳 true 代表保存成功，false 代表已達上限。
     */
    public boolean savePlan(Player player, String targetId, int amount, PlannerModels.PlanMode mode) {
        if (player == null || targetId == null || targetId.isBlank()) {
            return false;
        }
        List<PlannerModels.SavedPlan> plans = new ArrayList<>(getSavedPlans(player));
        long now = System.currentTimeMillis();
        int safeAmount = Math.clamp(amount, 1, RecipeCalculator.MAX_TARGET_AMOUNT);

        for (int i = 0; i < plans.size(); i++) {
            PlannerModels.SavedPlan existing = plans.get(i);
            if (existing.targetId().equalsIgnoreCase(targetId) && existing.mode() == mode) {
                plans.set(i, new PlannerModels.SavedPlan(existing.planId(), targetId, safeAmount, mode, now));
                writeSavedPlans(player, plans);
                return true;
            }
        }

        if (plans.size() >= MAX_SAVED_PLANS) {
            return false;
        }

        String id = UUID.randomUUID().toString().substring(0, 8);
        plans.add(0, new PlannerModels.SavedPlan(id, targetId, safeAmount, mode, now));
        writeSavedPlans(player, plans);
        return true;
    }

    public boolean deleteSavedPlan(Player player, String planId) {
        if (player == null || planId == null) {
            return false;
        }
        List<PlannerModels.SavedPlan> plans = new ArrayList<>(getSavedPlans(player));
        boolean removed = plans.removeIf(p -> p.planId().equals(planId));
        if (removed) {
            writeSavedPlans(player, plans);
            if (planId.equals(getPinnedPlanId(player))) {
                unpinPlan(player);
            }
        }
        return removed;
    }

    // ==================== Scoreboard 材料進度釘選與追蹤 ====================

    public String getPinnedPlanId(Player player) {
        if (player == null) {
            return null;
        }
        String id = player.getPersistentDataContainer().get(pinnedPlanIdKey, PersistentDataType.STRING);
        return (id == null || id.isBlank()) ? null : id.trim();
    }

    public PlannerModels.SavedPlan getPinnedPlan(Player player) {
        String pinnedId = getPinnedPlanId(player);
        if (pinnedId == null) {
            return null;
        }
        for (PlannerModels.SavedPlan plan : getSavedPlans(player)) {
            if (plan.planId().equals(pinnedId)) {
                return plan;
            }
        }
        return null;
    }

    public void pinPlan(Player player, String planId) {
        if (player == null || planId == null || planId.isBlank()) {
            return;
        }
        player.getPersistentDataContainer().set(pinnedPlanIdKey, PersistentDataType.STRING, planId.trim());
        hudProgressCache.remove(player.getUniqueId());
    }

    /**
     * 若尚未保存則先手動保存該規劃，再立即釘選至側邊欄追蹤。回傳新／既有的 planId（若達保存上限回傳 null）。
     */
    public String saveAndPinPlan(Player player, String targetId, int amount, PlannerModels.PlanMode mode) {
        if (!savePlan(player, targetId, amount, mode)) {
            return null;
        }
        for (PlannerModels.SavedPlan p : getSavedPlans(player)) {
            if (p.targetId().equalsIgnoreCase(targetId) && p.mode() == mode) {
                pinPlan(player, p.planId());
                return p.planId();
            }
        }
        return null;
    }

    public void unpinPlan(Player player) {
        if (player == null) {
            return;
        }
        player.getPersistentDataContainer().remove(pinnedPlanIdKey);
        hudProgressCache.remove(player.getUniqueId());
    }

    public void clearPlayerCache(UUID uuid) {
        if (uuid != null) {
            hudProgressCache.remove(uuid);
        }
    }

    /**
     * 供 SidebarInfoManager 呼叫：使用輕量背包雜湊快取避免重複拆配方；
     * 若追蹤目標失效或已全部收集完成，會自動安全取消追蹤並通知玩家一次（保留已保存規劃）。
     */
    public ProgressSnapshot evaluatePinnedProgressForHud(Player player) {
        if (!isFeatureEnabled() || player == null || !player.isOnline()) {
            return null;
        }
        String pinnedId = getPinnedPlanId(player);
        if (pinnedId == null) {
            hudProgressCache.remove(player.getUniqueId());
            return null;
        }

        PlannerModels.SavedPlan pinned = getPinnedPlan(player);
        if (pinned == null) {
            unpinPlan(player);
            return null;
        }

        SlimefunItem target = SlimefunItem.getById(pinned.targetId());
        if (target == null || target.isDisabled()) {
            unpinPlan(player);
            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                    "&e[材料進度] 追蹤的規劃目標「&f" + pinned.targetId() + "&e」已失效，已自動取消側邊欄追蹤。"
            ));
            return null;
        }

        int invHash = computeInventoryHash(player);
        long now = System.currentTimeMillis();
        CachedProgress cached = hudProgressCache.get(player.getUniqueId());
        // 背包雜湊相同且距上次計算不足 2 秒（涵蓋無線儲物網路即時變動刷新）時直接命中快取
        if (cached != null && cached.planId().equals(pinnedId)
                && cached.inventoryHash() == invHash
                && (now - cached.computedAtMs()) < 2000L) {
            return cached.snapshot();
        }

        PlannerModels.PlanResult result = calculatePlan(player, target, pinned.targetAmount(), pinned.mode());
        ProgressSnapshot snapshot = buildProgressSnapshot(pinned, result);

        if (snapshot.completed()) {
            // 收集完成：自動取消追蹤但保留已保存規劃，並通知一次
            unpinPlan(player);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.35f);
            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                    "&a&l✔ [材料規劃完成] &f「&6" + result.targetName() + " &e×" + result.targetAmount()
                            + "&f」所需材料已全部收集齊全！已自動取消側邊欄追蹤（規劃仍保留於清單中）。"
            ));
            return null;
        }

        hudProgressCache.put(player.getUniqueId(), new CachedProgress(pinnedId, invHash, now, snapshot));
        return snapshot;
    }

    public static ProgressSnapshot buildProgressSnapshot(PlannerModels.SavedPlan plan, PlannerModels.PlanResult result) {
        boolean hasUnresolvable = result.targetUnresolvable();
        long totalRequired = 0L;
        long totalSatisfied = 0L;
        List<PlannerModels.MaterialLine> topMissing = new ArrayList<>(3);

        for (PlannerModels.MaterialLine line : result.materials()) {
            if (line.unresolvable()) {
                hasUnresolvable = true;
            }
            totalRequired += line.required();
            totalSatisfied += Math.min(line.required(), line.owned());
            if (line.missing() > 0 && topMissing.size() < 3) {
                topMissing.add(line);
            }
        }

        boolean allZeroMissing = topMissing.isEmpty() && !result.targetUnresolvable();
        boolean completed = allZeroMissing && !hasUnresolvable;

        int percent;
        if (result.targetUnresolvable()) {
            percent = 0;
        } else if (totalRequired <= 0L) {
            percent = hasUnresolvable ? 99 : 100;
        } else {
            int raw = (int) Math.floor((totalSatisfied * 100.0) / totalRequired);
            percent = Math.clamp(raw, 0, completed ? 100 : 99);
        }

        return new ProgressSnapshot(
                plan,
                result,
                percent,
                Collections.unmodifiableList(topMissing),
                hasUnresolvable,
                completed
        );
    }

    private static int computeInventoryHash(Player player) {
        Inventory inv = player.getInventory();
        int h = 1;
        for (int slot = 0; slot < 36; slot++) {
            ItemStack s = inv.getItem(slot);
            if (s == null || s.getType().isAir()) {
                h = 31 * h;
            } else {
                h = 31 * h + s.getType().ordinal();
                h = 31 * h + s.getAmount();
                if (s.hasItemMeta() && s.getItemMeta().hasDisplayName()) {
                    h = 31 * h + s.getItemMeta().displayName().hashCode();
                }
            }
        }
        return h;
    }

    private void writeSavedPlans(Player player, List<PlannerModels.SavedPlan> plans) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (plans.isEmpty()) {
            pdc.remove(savedPlansKey);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (PlannerModels.SavedPlan p : plans) {
            if (!sb.isEmpty()) sb.append('\n');
            sb.append(p.planId()).append('|')
                    .append(p.targetId()).append('|')
                    .append(p.targetAmount()).append('|')
                    .append(p.mode().name()).append('|')
                    .append(p.savedAtMs());
        }
        pdc.set(savedPlansKey, PersistentDataType.STRING, sb.toString());
    }

    // ==================== 網頁規劃購物車（PDC 保存，上限 12 項，Java 與基岩共用） ====================

    public List<PlannerModels.WebCartEntry> getWebCart(Player player) {
        if (player == null) {
            return List.of();
        }
        String raw = player.getPersistentDataContainer().get(webCartKey, PersistentDataType.STRING);
        return parseWebCartRaw(raw);
    }

    public Optional<PlannerModels.WebCartEntry> findWebCartEntry(Player player, String targetId) {
        if (player == null || targetId == null || targetId.isBlank()) {
            return Optional.empty();
        }
        for (PlannerModels.WebCartEntry entry : getWebCart(player)) {
            if (entry.targetId().equalsIgnoreCase(targetId)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    public PlannerModels.CartUpsertResult upsertWebCartItem(
            Player player,
            String targetId,
            int amount,
            PlannerModels.PlanMode mode
    ) {
        if (player == null || targetId == null || targetId.isBlank()) {
            return PlannerModels.CartUpsertResult.INVALID;
        }
        List<PlannerModels.WebCartEntry> cart = new ArrayList<>(getWebCart(player));
        PlannerModels.CartUpsertResult result = applyWebCartUpsert(
                cart, targetId, amount, mode, System.currentTimeMillis()
        );
        if (result == PlannerModels.CartUpsertResult.ADDED || result == PlannerModels.CartUpsertResult.UPDATED) {
            writeWebCart(player, cart);
        }
        return result;
    }

    public boolean removeWebCartItem(Player player, String targetId) {
        if (player == null || targetId == null || targetId.isBlank()) {
            return false;
        }
        List<PlannerModels.WebCartEntry> cart = new ArrayList<>(getWebCart(player));
        boolean removed = cart.removeIf(e -> e.targetId().equalsIgnoreCase(targetId));
        if (removed) {
            writeWebCart(player, cart);
        }
        return removed;
    }

    public void clearWebCart(Player player) {
        if (player == null) {
            return;
        }
        player.getPersistentDataContainer().remove(webCartKey);
    }

    static PlannerModels.CartUpsertResult applyWebCartUpsert(
            List<PlannerModels.WebCartEntry> mutableCart,
            String targetId,
            int amount,
            PlannerModels.PlanMode mode,
            long nowMs
    ) {
        if (mutableCart == null || targetId == null || targetId.isBlank()) {
            return PlannerModels.CartUpsertResult.INVALID;
        }
        String cleanId = targetId.replace("|", "").replace("\n", "").replace("\r", "").trim();
        if (cleanId.isEmpty()) {
            return PlannerModels.CartUpsertResult.INVALID;
        }
        int safeAmount = Math.clamp(amount, RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
        PlannerModels.PlanMode safeMode = mode != null ? mode : PlannerModels.PlanMode.BASE;

        for (int i = 0; i < mutableCart.size(); i++) {
            if (mutableCart.get(i).targetId().equalsIgnoreCase(cleanId)) {
                mutableCart.remove(i);
                mutableCart.add(0, new PlannerModels.WebCartEntry(cleanId, safeAmount, safeMode, nowMs));
                return PlannerModels.CartUpsertResult.UPDATED;
            }
        }
        if (mutableCart.size() >= MAX_WEB_CART_ITEMS) {
            return PlannerModels.CartUpsertResult.FULL;
        }
        mutableCart.add(0, new PlannerModels.WebCartEntry(cleanId, safeAmount, safeMode, nowMs));
        return PlannerModels.CartUpsertResult.ADDED;
    }

    static List<PlannerModels.WebCartEntry> parseWebCartRaw(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<PlannerModels.WebCartEntry> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (out.size() >= MAX_WEB_CART_ITEMS) {
                break;
            }
            String[] parts = line.split("\\|");
            if (parts.length < 4) {
                continue;
            }
            try {
                String targetId = parts[0].trim();
                if (targetId.isEmpty()) {
                    continue;
                }
                int amount = Math.clamp(Integer.parseInt(parts[1]), RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
                PlannerModels.PlanMode mode = "DIRECT".equalsIgnoreCase(parts[2])
                        ? PlannerModels.PlanMode.DIRECT
                        : PlannerModels.PlanMode.BASE;
                long addedAt = Long.parseLong(parts[3]);
                out.add(new PlannerModels.WebCartEntry(targetId, amount, mode, addedAt));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String serializeWebCart(List<PlannerModels.WebCartEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (PlannerModels.WebCartEntry e : entries) {
            if (!sb.isEmpty()) sb.append('\n');
            sb.append(e.targetId()).append('|')
                    .append(e.targetAmount()).append('|')
                    .append(e.mode().name()).append('|')
                    .append(e.addedAtMs());
        }
        return sb.toString();
    }

    private void writeWebCart(Player player, List<PlannerModels.WebCartEntry> entries) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (entries.isEmpty()) {
            pdc.remove(webCartKey);
            return;
        }
        pdc.set(webCartKey, PersistentDataType.STRING, serializeWebCart(entries));
    }
}
