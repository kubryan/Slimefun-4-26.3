package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 簡易儲物網路核心管理器（仿 Tom's Simple Storage，免電力、原版友善、支援領地保護與未來黏液儲物擴充）。
 */
public class StorageNetworkManager {

    private static final BlockFace[] CARDINAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final SFUtilityBridge plugin;
    private final List<StorageContainerAdapter> adapters = new ArrayList<>();
    private final VanillaContainerAdapter vanillaAdapter;
    private final SlimefunAddonStorageAdapter slimefunAddonAdapter;
    private final Map<UUID, SortMode> playerSortModes = new ConcurrentHashMap<>();
    private final Map<UUID, WithdrawMode> playerWithdrawModes = new ConcurrentHashMap<>();
    private final Map<UUID, CategoryFilter> playerCategoryFilters = new ConcurrentHashMap<>();
    /** AE2 風格網路級共享快取（主執行緒存取，以容器連接方塊座標為鍵） */
    private final Map<String, SharedStorageNetworkCache> sharedCaches = new HashMap<>();
    /** 反向索引：任一網路內方塊座標（含線纜與雙箱左右兩半） → 所屬共享快取集合 */
    private final Map<String, Set<SharedStorageNetworkCache>> blockToCaches = new HashMap<>();
    private long lastIdleEvictMs = 0L;

    private final NamespacedKey wirelessWorldKey;
    private final NamespacedKey wirelessXKey;
    private final NamespacedKey wirelessYKey;
    private final NamespacedKey wirelessZKey;
    private final NamespacedKey playerSortModeKey;
    private final NamespacedKey playerWithdrawModeKey;

    private boolean enabled;
    private int maxContainers;
    private int maxScanNodes;
    private int maxCableNodes;
    private boolean wirelessAllowCrossWorld;
    private double wirelessMaxRange;
    private boolean allowEmptyBulkFallback;

    public enum SortMode {
        NONE("不自動排序（原始順序）"),
        COUNT_DESC("數量由多到少"),
        COUNT_ASC("數量由少到多"),
        NAME_ASC("名稱 A-Z");

        private final String label;

        SortMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public SortMode next() {
            SortMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public static SortMode fromStoredName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return NONE;
            }
            try {
                return SortMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return NONE;
            }
        }
    }

    public enum WithdrawMode {
        STACK("1 組"),
        ONE("1 個"),
        HALF("半組");

        private final String label;

        WithdrawMode(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public WithdrawMode next() {
            WithdrawMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public static WithdrawMode fromStoredName(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return STACK;
            }
            try {
                return WithdrawMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return STACK;
            }
        }
    }

    public enum CategoryFilter {
        ALL("全部物品", Material.CHEST, "顯示儲物網路內的所有物品"),
        VANILLA_BLOCKS("原版方塊", Material.GRASS_BLOCK, "原版建築與地形方塊（不含黏液方塊）"),
        SLIMEFUN("Slimefun 物品", Material.SLIME_BALL, "所有黏液科技與附屬插件物品"),
        EQUIPMENT("裝備與工具", Material.DIAMOND_PICKAXE, "武器、工具、護甲、附魔書與常用裝備"),
        FOOD("食物與料理", Material.COOKED_BEEF, "可食用食物、藥水與各式美食料理");

        private final String label;
        private final Material icon;
        private final String description;

        CategoryFilter(String label, Material icon, String description) {
            this.label = label;
            this.icon = icon;
            this.description = description;
        }

        public String getLabel() {
            return label;
        }

        public Material getIcon() {
            return icon;
        }

        public String getDescription() {
            return description;
        }

        public CategoryFilter next() {
            CategoryFilter[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    public record BoundLocation(String worldName, int x, int y, int z) {
        public Location toLocation() {
            World world = Bukkit.getWorld(worldName);
            return world == null ? null : new Location(world, x, y, z);
        }

        public boolean isChunkLoaded() {
            World world = Bukkit.getWorld(worldName);
            return world != null && world.isChunkLoaded(x >> 4, z >> 4);
        }
    }

    public record StorageNetwork(
            Block connectorBlock,
            List<StorageEndpoint> endpoints,
            int containerCount,
            int usedSlots,
            int totalSlots,
            int bulkContainerCount,
            int slimefunChestCount
    ) {
        /** 相容舊版呼叫：回傳網路內原版容器清單 */
        public List<Inventory> inventories() {
            List<Inventory> invs = new ArrayList<>();
            for (StorageEndpoint ep : endpoints) {
                if (ep instanceof VanillaInventoryEndpoint ve && ve.inventory() != null) {
                    invs.add(ve.inventory());
                }
            }
            return invs;
        }
    }

    public record AggregatedItem(
            ItemStack template,
            long totalAmount,
            String displayName,
            String searchText,
            @Nullable StorageItemKey itemKey
    ) {
        public AggregatedItem(ItemStack template, long totalAmount, String displayName, String searchText) {
            this(template, totalAmount, displayName, searchText, null);
        }

        public AggregatedItem withAmount(long newAmount) {
            return new AggregatedItem(template, newAmount, displayName, searchText, itemKey);
        }

        public StorageItemKey resolvedKey() {
            return itemKey != null ? itemKey : StorageItemKey.of(template);
        }
    }

    /** 單一掃描容器項目（供共享拓撲快取建立端點與去重鍵使用） */
    record ScannedContainer(String canonicalKey, Block sourceBlock, StorageEndpoint endpoint) {
    }

    /** 網路拓撲 BFS 掃描結果 */
    record TopologyScanResult(List<ScannedContainer> containers, Set<String> topologyBlockKeys, int containerCount) {
    }

    /**
     * AE2 風格終端共享視圖：優先直接由 {@link SharedStorageNetworkCache} 之 {@link StorageKeyCounter} 建構，
     * 避免每次開窗或刷新重掃全部箱子。
     */
    public record CachedTerminalView(
            StorageNetwork network,
            @Nullable SharedStorageNetworkCache sharedCache,
            List<AggregatedItem> filteredItems,
            Map<CategoryFilter, Integer> categoryCounts,
            Map<ItemStack, List<StorageEndpoint>> itemEndpointIndex
    ) {
    }

    /**
     * 終端介面單次彙整結果：一次掃描同時產出當前分類清單、五分頁種類統計與「物品 → 所屬容器端點」索引，
     * 避免重複呼叫 {@code SlimefunItem.getByItem}、重複遍歷容器與無效排序。
     */
    public record TerminalAggregation(
            List<AggregatedItem> filteredItems,
            Map<CategoryFilter, Integer> categoryCounts,
            Map<ItemStack, List<StorageEndpoint>> itemEndpointIndex
    ) {
        public static TerminalAggregation empty() {
            Map<CategoryFilter, Integer> counts = new java.util.EnumMap<>(CategoryFilter.class);
            for (CategoryFilter filter : CategoryFilter.values()) {
                counts.put(filter, 0);
            }
            return new TerminalAggregation(List.of(), counts, Map.of());
        }
    }

    public StorageNetworkManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.wirelessWorldKey = new NamespacedKey(plugin, "storage_wireless_world");
        this.wirelessXKey = new NamespacedKey(plugin, "storage_wireless_x");
        this.wirelessYKey = new NamespacedKey(plugin, "storage_wireless_y");
        this.wirelessZKey = new NamespacedKey(plugin, "storage_wireless_z");
        this.playerSortModeKey = new NamespacedKey(plugin, "storage_terminal_sort_mode");
        this.playerWithdrawModeKey = new NamespacedKey(plugin, "storage_terminal_withdraw_mode");
        this.vanillaAdapter = new VanillaContainerAdapter();
        this.slimefunAddonAdapter = new SlimefunAddonStorageAdapter(plugin);
        // 註冊原版容器＋黏液科技＆擴充插件儲物適配器（蓬鬆木桶／無盡儲存／網路量子儲存／黏液多格箱）
        registerAdapter(vanillaAdapter);
        registerAdapter(slimefunAddonAdapter);
        reload();
        if (plugin != null && Bukkit.getServer() != null && Bukkit.getPluginManager() != null) {
            Bukkit.getPluginManager().registerEvents(new StorageDirtyEventListener(plugin, this), plugin);
        }
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("storage-network.enabled", true);
        this.maxContainers = Math.max(1, plugin.getConfig().getInt("storage-network.max-containers", 128));
        this.maxScanNodes = Math.max(16, plugin.getConfig().getInt("storage-network.max-scan-nodes", 512));
        this.maxCableNodes = Math.max(16, plugin.getConfig().getInt("storage-network.max-cable-nodes", 256));
        this.wirelessAllowCrossWorld = plugin.getConfig().getBoolean("storage-network.wireless-allow-cross-world", true);
        this.wirelessMaxRange = plugin.getConfig().getDouble("storage-network.wireless-max-range", -1.0);
        this.allowEmptyBulkFallback = plugin.getConfig().getBoolean(
                "storage-network.slimefun-integration.allow-empty-bulk-fallback", true);
        if (slimefunAddonAdapter != null) {
            slimefunAddonAdapter.reload();
        }
        clearSharedCaches();
    }

    boolean hasActiveSharedCaches() {
        return !sharedCaches.isEmpty();
    }

    public void clearSharedCaches() {
        sharedCaches.clear();
        blockToCaches.clear();
    }

    void markContainerBlockDirty(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null || blockToCaches.isEmpty()) {
            return;
        }
        String bKey = locationBlockKey(loc);
        Set<SharedStorageNetworkCache> caches = blockToCaches.get(bKey);
        if (caches == null || caches.isEmpty()) {
            return;
        }
        for (SharedStorageNetworkCache cache : caches) {
            cache.markBlockDirty(bKey);
        }
    }

    void onWorldBlockChanged(@Nullable Block block, boolean checkNeighbors) {
        if (block == null || block.getWorld() == null || blockToCaches.isEmpty()) {
            return;
        }
        markTopologyDirtyForBlockKey(blockKey(block));
        if (checkNeighbors) {
            for (BlockFace face : CARDINAL_FACES) {
                Block neighbor = block.getRelative(face);
                markTopologyDirtyForBlockKey(blockKey(neighbor));
            }
        }
    }

    private void markTopologyDirtyForBlockKey(String bKey) {
        Set<SharedStorageNetworkCache> caches = blockToCaches.get(bKey);
        if (caches == null || caches.isEmpty()) {
            return;
        }
        for (SharedStorageNetworkCache cache : caches) {
            cache.markTopologyDirty();
        }
    }

    void onChunkUnloaded(String worldName, int chunkX, int chunkZ) {
        if (sharedCaches.isEmpty()) {
            return;
        }
        for (SharedStorageNetworkCache cache : sharedCaches.values()) {
            if (cache.tracksChunk(worldName, chunkX, chunkZ)) {
                cache.markTopologyDirty();
            }
        }
    }

    void updateReverseBlockIndex(
            SharedStorageNetworkCache cache,
            Set<String> oldKeys,
            Set<String> newKeys
    ) {
        for (String oldKey : oldKeys) {
            if (newKeys.contains(oldKey)) continue;
            Set<SharedStorageNetworkCache> set = blockToCaches.get(oldKey);
            if (set != null) {
                set.remove(cache);
                if (set.isEmpty()) {
                    blockToCaches.remove(oldKey);
                }
            }
        }
        for (String newKey : newKeys) {
            blockToCaches.computeIfAbsent(newKey, k -> java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>(2)))
                    .add(cache);
        }
    }

    private void evictIdleSharedCachesIfNeeded(long now) {
        if (sharedCaches.isEmpty() || (now - lastIdleEvictMs) < 15_000L) {
            return;
        }
        lastIdleEvictMs = now;
        List<String> expiredKeys = null;
        for (Map.Entry<String, SharedStorageNetworkCache> e : sharedCaches.entrySet()) {
            if ((now - e.getValue().lastAccessedMs()) >= SharedStorageNetworkCache.IDLE_EVICT_MS) {
                if (expiredKeys == null) expiredKeys = new ArrayList<>();
                expiredKeys.add(e.getKey());
            }
        }
        if (expiredKeys == null) {
            return;
        }
        for (String key : expiredKeys) {
            SharedStorageNetworkCache removed = sharedCaches.remove(key);
            if (removed != null) {
                updateReverseBlockIndex(removed, removed.topologyBlockKeys(), Set.of());
            }
        }
    }

    /**
     * 供終端每次熱點擊驗證使用的 AE2 共享網路解析：
     * 僅於拓撲髒掉、保底週期到期或顯式強制重掃時才重跑 BFS，平時為 O(1) 領地＋連接方塊存活檢查。
     */
    public @Nullable StorageNetwork resolveActiveNetworkForPlayer(
            Block connectorBlock,
            Player viewer,
            boolean forceTopology
    ) {
        if (viewer == null || !canAccessLocation(viewer, connectorBlock.getLocation())) {
            return null;
        }
        if (!isConnectorAlive(connectorBlock)) {
            return null;
        }
        SharedStorageNetworkCache cache = getOrSyncSharedCache(connectorBlock, forceTopology, false);
        if (cache == null) {
            return null;
        }
        if (cache.hasFullAccess(this, viewer, System.currentTimeMillis())) {
            return cache.networkView();
        }
        return scanNetwork(connectorBlock, viewer);
    }

    /**
     * 取得或同步指定連接方塊之 AE2 風格共享快取（若連接方塊已失效則回傳 {@code null}）。
     */
    @Nullable SharedStorageNetworkCache getOrSyncSharedCache(
            Block connectorBlock,
            boolean forceTopology,
            boolean forceFullProbe
    ) {
        if (!isConnectorAlive(connectorBlock)) {
            return null;
        }
        long now = System.currentTimeMillis();
        evictIdleSharedCachesIfNeeded(now);
        String cKey = blockKey(connectorBlock);
        SharedStorageNetworkCache cache = sharedCaches.get(cKey);
        if (cache == null) {
            cache = new SharedStorageNetworkCache(cKey, connectorBlock);
            sharedCaches.put(cKey, cache);
        }
        if (!cache.sync(this, forceTopology, forceFullProbe)) {
            sharedCaches.remove(cKey);
            updateReverseBlockIndex(cache, cache.topologyBlockKeys(), Set.of());
            return null;
        }
        return cache;
    }

    /**
     * 終端專用 AE2 風格共享視圖解析：
     * <ul>
     *     <li>優先重用網路級共享 {@link SharedStorageNetworkCache}，僅重讀事件標髒或到期容器並套用 Delta。</li>
     *     <li>若網路橫跨領地邊界且玩家對部分容器無權限，自動降級回玩家專屬掃描以維持零越權。</li>
     * </ul>
     */
    public @Nullable CachedTerminalView resolveTerminalView(
            Block connectorBlock,
            Player viewer,
            String searchQuery,
            SortMode sortMode,
            CategoryFilter activeCategory,
            boolean skipSort,
            boolean forceTopology,
            boolean forceFullProbe
    ) {
        if (viewer == null || !canAccessLocation(viewer, connectorBlock.getLocation())) {
            return null;
        }
        SharedStorageNetworkCache cache = getOrSyncSharedCache(connectorBlock, forceTopology, forceFullProbe);
        if (cache == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (!cache.hasFullAccess(this, viewer, now)) {
            // 跨領地邊界降級路徑：維持逐格領地權限過濾
            StorageNetwork personalNet = scanNetwork(connectorBlock, viewer);
            if (personalNet == null) {
                return null;
            }
            TerminalAggregation agg = aggregateForTerminal(personalNet, searchQuery, sortMode, activeCategory, skipSort);
            return new CachedTerminalView(personalNet, null, agg.filteredItems(), agg.categoryCounts(), agg.itemEndpointIndex());
        }

        CategoryFilter effectiveFilter = (activeCategory == null) ? CategoryFilter.ALL : activeCategory;
        String normalizedQuery = (searchQuery == null) ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        boolean hasQuery = !normalizedQuery.isEmpty();
        boolean needsSort = !skipSort && sortMode != null && sortMode != SortMode.NONE;

        Map<CategoryFilter, Integer> counts = new java.util.EnumMap<>(CategoryFilter.class);
        for (CategoryFilter f : CategoryFilter.values()) {
            counts.put(f, 0);
        }

        List<AggregatedItem> filtered = new ArrayList<>(cache.keyCounter.keyCount());
        int[] counters = new int[5]; // 0=ALL, 1=VANILLA_BLOCKS, 2=SLIMEFUN, 3=EQUIPMENT, 4=FOOD

        cache.keyCounter.forEachTotal((key, amount) -> {
            if (hasQuery && !key.searchText().contains(normalizedQuery)) {
                return;
            }
            int mask = key.categoryMask();
            counters[0]++;
            if ((mask & StorageItemKey.BIT_VANILLA_BLOCK) != 0) counters[1]++;
            if ((mask & StorageItemKey.BIT_SLIMEFUN) != 0) counters[2]++;
            if ((mask & StorageItemKey.BIT_EQUIPMENT) != 0) counters[3]++;
            if ((mask & StorageItemKey.BIT_FOOD) != 0) counters[4]++;

            if (key.matchesCategory(effectiveFilter)) {
                String disp = (hasQuery || needsSort) ? key.displayName() : "";
                String search = hasQuery ? key.searchText() : "";
                filtered.add(new AggregatedItem(key.readOnlyTemplate(), amount, disp, search, key));
            }
        });

        counts.put(CategoryFilter.ALL, counters[0]);
        counts.put(CategoryFilter.VANILLA_BLOCKS, counters[1]);
        counts.put(CategoryFilter.SLIMEFUN, counters[2]);
        counts.put(CategoryFilter.EQUIPMENT, counters[3]);
        counts.put(CategoryFilter.FOOD, counters[4]);

        if (needsSort) {
            Comparator<AggregatedItem> comparator = switch (sortMode) {
                case COUNT_DESC -> Comparator.comparingLong(AggregatedItem::totalAmount).reversed()
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case COUNT_ASC -> Comparator.comparingLong(AggregatedItem::totalAmount)
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case NAME_ASC -> Comparator.comparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingLong(AggregatedItem::totalAmount).reversed());
                case NONE -> null;
            };
            if (comparator != null) {
                filtered.sort(comparator);
            }
        }

        return new CachedTerminalView(cache.networkView(), cache, filtered, counts, Map.of());
    }

    /**
     * 供共享快取使用的純拓撲 BFS 掃描（記錄所有連線方塊鍵，方便方塊放置／破壞事件精準標髒）。
     */
    @Nullable TopologyScanResult scanTopologyForSharedCache(Block connectorBlock) {
        if (!isConnectorAlive(connectorBlock)) {
            return null;
        }
        ArrayDeque<Block> queue = new ArrayDeque<>();
        Set<String> visitedBlocks = new HashSet<>();
        Set<String> topologyKeys = new HashSet<>();
        Set<String> seenContainerKeys = new HashSet<>();
        List<ScannedContainer> containers = new ArrayList<>();

        String rootKey = blockKey(connectorBlock);
        queue.add(connectorBlock);
        visitedBlocks.add(rootKey);
        topologyKeys.add(rootKey);

        int scannedNodes = 0;
        int containerCount = 0;

        while (!queue.isEmpty() && scannedNodes < maxScanNodes && containerCount < maxContainers) {
            Block current = queue.poll();
            scannedNodes++;

            for (BlockFace face : CARDINAL_FACES) {
                Block neighbor = current.getRelative(face);
                if (!isBlockChunkLoaded(neighbor)) {
                    continue;
                }
                String bKey = blockKey(neighbor);
                if (!visitedBlocks.add(bKey)) {
                    continue;
                }

                SlimefunItem sfItem = getSlimefunBlockItem(neighbor);
                if (sfItem != null && StorageNodeType.CABLE_ID.equals(sfItem.getId())) {
                    topologyKeys.add(bKey);
                    queue.add(neighbor);
                    continue;
                }

                StorageContainerAdapter.ResolvedContainer resolved = resolveContainerFast(neighbor, sfItem);
                if (resolved != null) {
                    topologyKeys.add(bKey);
                    String canonicalKey = resolved.canonicalKey();
                    if (seenContainerKeys.add(canonicalKey)) {
                        List<StorageEndpoint> found = resolved.endpoints();
                        if (!found.isEmpty()) {
                            int epIdx = 0;
                            for (StorageEndpoint ep : found) {
                                String uniqueKey = (found.size() == 1) ? canonicalKey : (canonicalKey + "#" + epIdx++);
                                containers.add(new ScannedContainer(uniqueKey, neighbor, ep));
                            }
                            containerCount++;
                            if (containerCount >= maxContainers) {
                                break;
                            }
                        }
                    }
                    queue.add(neighbor);
                }
            }
        }
        return new TopologyScanResult(containers, topologyKeys, containerCount);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 註冊新的容器適配器（擴充入口，未來支援黏液科技儲存方塊時使用）。
     */
    public void registerAdapter(StorageContainerAdapter adapter) {
        if (adapter == null) {
            return;
        }
        adapters.removeIf(existing -> existing.getAdapterId().equals(adapter.getAdapterId()));
        adapters.add(adapter);
    }

    public List<StorageContainerAdapter> getAdapters() {
        return List.copyOf(adapters);
    }

    public SlimefunAddonStorageAdapter getSlimefunAddonAdapter() {
        return slimefunAddonAdapter;
    }

    public SortMode getSortMode(Player player) {
        if (player == null) {
            return SortMode.NONE;
        }
        return playerSortModes.computeIfAbsent(player.getUniqueId(), uuid -> {
            try {
                String stored = player.getPersistentDataContainer().get(playerSortModeKey, PersistentDataType.STRING);
                return SortMode.fromStoredName(stored);
            } catch (Throwable ignored) {
                return SortMode.NONE;
            }
        });
    }

    public SortMode cycleSortMode(Player player) {
        SortMode next = getSortMode(player).next();
        playerSortModes.put(player.getUniqueId(), next);
        try {
            player.getPersistentDataContainer().set(playerSortModeKey, PersistentDataType.STRING, next.name());
        } catch (Throwable ignored) {
        }
        return next;
    }

    public WithdrawMode getWithdrawMode(Player player) {
        if (player == null) {
            return WithdrawMode.STACK;
        }
        return playerWithdrawModes.computeIfAbsent(player.getUniqueId(), uuid -> {
            try {
                String stored = player.getPersistentDataContainer().get(playerWithdrawModeKey, PersistentDataType.STRING);
                return WithdrawMode.fromStoredName(stored);
            } catch (Throwable ignored) {
                return WithdrawMode.STACK;
            }
        });
    }

    public WithdrawMode cycleWithdrawMode(Player player) {
        WithdrawMode next = getWithdrawMode(player).next();
        playerWithdrawModes.put(player.getUniqueId(), next);
        try {
            player.getPersistentDataContainer().set(playerWithdrawModeKey, PersistentDataType.STRING, next.name());
        } catch (Throwable ignored) {
        }
        return next;
    }

    void onPlayerQuit(UUID playerId) {
        if (playerId == null) return;
        playerSortModes.remove(playerId);
        playerWithdrawModes.remove(playerId);
        playerCategoryFilters.remove(playerId);
    }

    public CategoryFilter getCategoryFilter(Player player) {
        return playerCategoryFilters.getOrDefault(player.getUniqueId(), CategoryFilter.ALL);
    }

    public void setCategoryFilter(Player player, CategoryFilter filter) {
        if (player == null) {
            return;
        }
        playerCategoryFilters.put(player.getUniqueId(), filter == null ? CategoryFilter.ALL : filter);
    }

    public CategoryFilter cycleCategoryFilter(Player player) {
        CategoryFilter next = getCategoryFilter(player).next();
        playerCategoryFilters.put(player.getUniqueId(), next);
        return next;
    }

    /**
     * 檢查玩家對指定網路方塊是否有領地容器存取權限。
     */
    public boolean canAccessLocation(Player player, Location location) {
        if (player == null || location == null) {
            return false;
        }
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager == null || !claimManager.settings().isEnabled()) {
            return true;
        }
        Claim claim = claimManager.getClaimAt(location);
        if (claim == null) {
            return true;
        }
        return claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
    }

    /**
     * 取得某方塊的 SlimefunItem（若非 Slimefun 方塊或區塊未加載則回傳 null）。
     */
    public @Nullable SlimefunItem getSlimefunBlockItem(Block block) {
        if (block == null || !isBlockChunkLoaded(block)) {
            return null;
        }
        try {
            return BlockStorage.check(block);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 取得某方塊的 Slimefun ID（若非 Slimefun 方塊或區塊未加載則回傳 null）。
     */
    public String getSlimefunBlockId(Block block) {
        SlimefunItem item = getSlimefunBlockItem(block);
        return item != null ? item.getId() : null;
    }

    /**
     * O(1) 輕量檢查容器連接方塊是否仍在已載入區塊且未被破壞（供終端熱點擊驗證，免整網 BFS）。
     */
    public boolean isConnectorAlive(@Nullable Block connectorBlock) {
        return connectorBlock != null
                && isBlockChunkLoaded(connectorBlock)
                && StorageNodeType.CONNECTOR_ID.equals(getSlimefunBlockId(connectorBlock));
    }

    /**
     * 輕量檢查快取網路內各端點所在區塊是否仍保持載入。
     */
    public boolean areEndpointChunksLoaded(@Nullable StorageNetwork network) {
        if (network == null) {
            return false;
        }
        for (StorageEndpoint ep : network.endpoints()) {
            Location loc = ep.location();
            if (loc != null && loc.getWorld() != null
                    && !loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                return false;
            }
        }
        return true;
    }

    public boolean isBlockChunkLoaded(Block block) {
        if (block == null || block.getWorld() == null) {
            return false;
        }
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    /**
     * 從終端機或無線網路收發器出發，沿著相鄰的網路節點（線纜／終端／收發器）BFS 尋找連接的「容器連接方塊」。
     */
    public Block findConnectedConnector(Block startBlock) {
        if (startBlock == null || !isBlockChunkLoaded(startBlock)) {
            return null;
        }
        String startId = getSlimefunBlockId(startBlock);
        if (StorageNodeType.CONNECTOR_ID.equals(startId)) {
            return startBlock;
        }
        if (!StorageNodeType.isNetworkConductor(startId)) {
            return null;
        }

        ArrayDeque<Block> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        queue.add(startBlock);
        visited.add(blockKey(startBlock));

        int scanned = 0;
        while (!queue.isEmpty() && scanned < maxCableNodes) {
            Block current = queue.poll();
            scanned++;

            for (BlockFace face : CARDINAL_FACES) {
                Block neighbor = current.getRelative(face);
                if (!isBlockChunkLoaded(neighbor)) {
                    continue;
                }
                String key = blockKey(neighbor);
                if (!visited.add(key)) {
                    continue;
                }
                String sfId = getSlimefunBlockId(neighbor);
                if (StorageNodeType.CONNECTOR_ID.equals(sfId)) {
                    return neighbor;
                }
                if (StorageNodeType.isNetworkConductor(sfId)) {
                    queue.add(neighbor);
                }
            }
        }
        return null;
    }

    /**
     * 從「容器連接方塊」出發，BFS 掃描所有相鄰的庫存線纜與可支援容器（包含相連成排的箱子／木桶／界伏盒）。
     */
    public StorageNetwork scanNetwork(Block connectorBlock) {
        return scanNetwork(connectorBlock, null);
    }

    /**
     * 從「容器連接方塊」出發，BFS 掃描所有相鄰的庫存線纜與可支援容器。
     * 當 {@code accessor} 不為 null 時，逐格檢查領地容器權限，避免跨領地邊界存取他人箱子。
     */
    public StorageNetwork scanNetwork(Block connectorBlock, Player accessor) {
        if (connectorBlock == null || !isBlockChunkLoaded(connectorBlock)) {
            return null;
        }
        if (!StorageNodeType.CONNECTOR_ID.equals(getSlimefunBlockId(connectorBlock))) {
            return null;
        }
        if (accessor != null && !canAccessLocation(accessor, connectorBlock.getLocation())) {
            return null;
        }

        ArrayDeque<Block> queue = new ArrayDeque<>();
        Set<String> visitedBlocks = new HashSet<>();
        Set<String> seenContainerKeys = new HashSet<>();
        List<StorageEndpoint> endpoints = new ArrayList<>();

        queue.add(connectorBlock);
        visitedBlocks.add(blockKey(connectorBlock));

        int scannedNodes = 0;
        int containerCount = 0;

        while (!queue.isEmpty() && scannedNodes < maxScanNodes && containerCount < maxContainers) {
            Block current = queue.poll();
            scannedNodes++;

            for (BlockFace face : CARDINAL_FACES) {
                Block neighbor = current.getRelative(face);
                if (!isBlockChunkLoaded(neighbor)) {
                    continue;
                }
                String bKey = blockKey(neighbor);
                if (!visitedBlocks.add(bKey)) {
                    continue;
                }
                // 逐格檢查領地權限：不可穿越或讀取他人領地內的線纜與容器
                if (accessor != null && !canAccessLocation(accessor, neighbor.getLocation())) {
                    continue;
                }

                // 1. 單次查詢 Slimefun 方塊資訊：若為線纜直接向外延伸
                SlimefunItem sfItem = getSlimefunBlockItem(neighbor);
                if (sfItem != null && StorageNodeType.CABLE_ID.equals(sfItem.getId())) {
                    queue.add(neighbor);
                    continue;
                }

                // 2. 依是否為 Slimefun 方塊走專屬快路徑解析容器（避免對每個方塊重複呼叫 BlockStorage / getState）
                StorageContainerAdapter.ResolvedContainer resolved = resolveContainerFast(neighbor, sfItem);
                if (resolved != null) {
                    String canonicalKey = resolved.canonicalKey();
                    if (seenContainerKeys.add(canonicalKey)) {
                        List<StorageEndpoint> found = resolved.endpoints();
                        boolean allAllowed = true;
                        if (accessor != null) {
                            for (StorageEndpoint ep : found) {
                                if (!canAccessEndpoint(accessor, ep)) {
                                    allAllowed = false;
                                    break;
                                }
                            }
                        }
                        if (allAllowed && !found.isEmpty()) {
                            endpoints.addAll(found);
                            containerCount++;
                            if (containerCount >= maxContainers) {
                                break;
                            }
                        } else if (!allAllowed) {
                            continue;
                        }
                    }
                    queue.add(neighbor);
                }
            }
        }

        int usedSlots = 0;
        int totalSlots = 0;
        int bulkCount = 0;
        int sfChestCount = 0;
        for (StorageEndpoint ep : endpoints) {
            usedSlots += ep.usedSlots();
            totalSlots += ep.totalSlots();
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) {
                bulkCount++;
            } else if (ep.kind() == StorageEndpoint.EndpointKind.SLIMEFUN_CHEST) {
                sfChestCount++;
            }
        }

        return new StorageNetwork(connectorBlock, endpoints, containerCount, usedSlots, totalSlots, bulkCount, sfChestCount);
    }

    boolean canAccessEndpointPublic(Player player, StorageEndpoint ep) {
        return canAccessEndpoint(player, ep);
    }

    private boolean canAccessEndpoint(Player player, StorageEndpoint ep) {
        if (player == null || ep == null) {
            return true;
        }
        if (ep instanceof VanillaInventoryEndpoint ve) {
            for (Location loc : ve.accessCheckLocations()) {
                if (!canAccessLocation(player, loc)) {
                    return false;
                }
            }
            return true;
        }
        Location loc = ep.location();
        return loc == null || canAccessLocation(player, loc);
    }

    private boolean canAccessInventory(Player player, Inventory inv) {
        if (player == null || inv == null) {
            return true;
        }
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof DoubleChest dc) {
            Location leftLoc = (dc.getLeftSide() != null && dc.getLeftSide().getInventory() != null)
                    ? dc.getLeftSide().getInventory().getLocation() : null;
            Location rightLoc = (dc.getRightSide() != null && dc.getRightSide().getInventory() != null)
                    ? dc.getRightSide().getInventory().getLocation() : null;
            if (leftLoc != null && !canAccessLocation(player, leftLoc)) {
                return false;
            }
            if (rightLoc != null && !canAccessLocation(player, rightLoc)) {
                return false;
            }
            return true;
        }
        Location loc = inv.getLocation();
        return loc == null || canAccessLocation(player, loc);
    }

    private @Nullable StorageContainerAdapter.ResolvedContainer resolveContainerFast(
            Block block,
            @Nullable SlimefunItem knownSlimefunItem
    ) {
        for (StorageContainerAdapter adapter : adapters) {
            if (adapter == vanillaAdapter) {
                if (knownSlimefunItem != null) {
                    continue;
                }
                StorageContainerAdapter.ResolvedContainer resolved = vanillaAdapter.resolveKnownVanilla(block);
                if (resolved != null) {
                    return resolved;
                }
                continue;
            }
            if (adapter == slimefunAddonAdapter) {
                if (knownSlimefunItem == null) {
                    continue;
                }
                StorageContainerAdapter.ResolvedContainer resolved =
                        slimefunAddonAdapter.resolveKnownSlimefun(block, knownSlimefunItem);
                if (resolved != null) {
                    return resolved;
                }
                continue;
            }
            StorageContainerAdapter.ResolvedContainer resolved = adapter.resolve(block);
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    /**
     * 終端專用高效單趟彙整：同時收集物品數量、「物品 → 所在容器端點」索引、五分類計數與目前分類篩選清單；
     * 每種物品至多呼叫一次 {@code SlimefunItem.getByItem}，無搜尋且不需排序時略過昂貴的顯示名反序列化。
     */
    public TerminalAggregation aggregateForTerminal(
            StorageNetwork network,
            String searchQuery,
            SortMode sortMode,
            CategoryFilter activeCategory,
            boolean skipSort
    ) {
        if (network == null || network.endpoints().isEmpty()) {
            return TerminalAggregation.empty();
        }
        CategoryFilter effectiveFilter = (activeCategory == null) ? CategoryFilter.ALL : activeCategory;
        String normalizedQuery = (searchQuery == null) ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        boolean hasQuery = !normalizedQuery.isEmpty();
        boolean needsSort = !skipSort && sortMode != null && sortMode != SortMode.NONE;
        boolean needsDisplayName = hasQuery || needsSort;

        Map<ItemStack, Long> totals = new LinkedHashMap<>();
        Map<ItemStack, List<StorageEndpoint>> itemEndpointIndex = new HashMap<>();
        Map<ItemStack, Long> endpointTemp = new LinkedHashMap<>();
        for (StorageEndpoint ep : network.endpoints()) {
            endpointTemp.clear();
            ep.collectItems(endpointTemp);
            if (endpointTemp.isEmpty()) {
                continue;
            }
            for (Map.Entry<ItemStack, Long> e : endpointTemp.entrySet()) {
                long amt = e.getValue() != null ? e.getValue() : 0L;
                if (amt <= 0L) continue;
                ItemStack key = e.getKey();
                totals.merge(key, amt, Long::sum);
                itemEndpointIndex.computeIfAbsent(key, k -> new ArrayList<>(2)).add(ep);
            }
        }

        Map<CategoryFilter, Integer> counts = new java.util.EnumMap<>(CategoryFilter.class);
        for (CategoryFilter filter : CategoryFilter.values()) {
            counts.put(filter, 0);
        }
        if (totals.isEmpty()) {
            return new TerminalAggregation(List.of(), counts, itemEndpointIndex);
        }

        List<AggregatedItem> filtered = new ArrayList<>(totals.size());
        int allCount = 0;
        int vanillaBlockCount = 0;
        int slimefunCount = 0;
        int equipmentCount = 0;
        int foodCount = 0;

        for (Map.Entry<ItemStack, Long> entry : totals.entrySet()) {
            long count = entry.getValue();
            if (count <= 0L) {
                continue;
            }
            ItemStack template = entry.getKey();
            SlimefunItem sfItem = template.hasItemMeta() ? safeGetSlimefunItem(template) : null;

            String displayName = "";
            String searchText = "";
            if (needsDisplayName) {
                displayName = resolvePlainDisplayName(template);
                if (hasQuery) {
                    searchText = buildSearchText(template, displayName, sfItem);
                    if (!searchText.contains(normalizedQuery)) {
                        continue;
                    }
                }
            }

            Material mat = template.getType();
            boolean isBlock = mat.isBlock();
            boolean isEdible = mat.isEdible();
            boolean isSlimefun = sfItem != null;
            boolean isCustomFood = isSlimefun && isSlimefunFoodItem(sfItem);

            boolean inVanillaBlocks = matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.VANILLA_BLOCKS);
            boolean inSlimefun = matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.SLIMEFUN);
            boolean inEquipment = matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.EQUIPMENT);
            boolean inFood = matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.FOOD);

            allCount++;
            if (inVanillaBlocks) vanillaBlockCount++;
            if (inSlimefun) slimefunCount++;
            if (inEquipment) equipmentCount++;
            if (inFood) foodCount++;

            boolean matchesActive = switch (effectiveFilter) {
                case ALL -> true;
                case VANILLA_BLOCKS -> inVanillaBlocks;
                case SLIMEFUN -> inSlimefun;
                case EQUIPMENT -> inEquipment;
                case FOOD -> inFood;
            };
            if (matchesActive) {
                filtered.add(new AggregatedItem(template, count, displayName, searchText));
            }
        }

        counts.put(CategoryFilter.ALL, allCount);
        counts.put(CategoryFilter.VANILLA_BLOCKS, vanillaBlockCount);
        counts.put(CategoryFilter.SLIMEFUN, slimefunCount);
        counts.put(CategoryFilter.EQUIPMENT, equipmentCount);
        counts.put(CategoryFilter.FOOD, foodCount);

        if (needsSort) {
            Comparator<AggregatedItem> comparator = switch (sortMode) {
                case COUNT_DESC -> Comparator.comparingLong(AggregatedItem::totalAmount).reversed()
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case COUNT_ASC -> Comparator.comparingLong(AggregatedItem::totalAmount)
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case NAME_ASC -> Comparator.comparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingLong(AggregatedItem::totalAmount).reversed());
                case NONE -> null;
            };
            if (comparator != null) {
                filtered.sort(comparator);
            }
        }
        return new TerminalAggregation(filtered, counts, itemEndpointIndex);
    }

    /**
     * 彙整網路中所有物品，並依搜尋關鍵字與排序方式回傳清單（全部類別）。
     */
    public List<AggregatedItem> aggregateItems(StorageNetwork network, String searchQuery, SortMode sortMode) {
        return aggregateItems(network, searchQuery, sortMode, CategoryFilter.ALL);
    }

    /**
     * 彙整網路中所有物品，並依搜尋關鍵字、排序方式與分類頁籤回傳清單。
     */
    public List<AggregatedItem> aggregateItems(
            StorageNetwork network,
            String searchQuery,
            SortMode sortMode,
            CategoryFilter categoryFilter
    ) {
        if (network == null || network.endpoints().isEmpty()) {
            return List.of();
        }
        CategoryFilter effectiveFilter = (categoryFilter == null) ? CategoryFilter.ALL : categoryFilter;

        Map<ItemStack, Long> totals = new LinkedHashMap<>();
        for (StorageEndpoint ep : network.endpoints()) {
            ep.collectItems(totals);
        }

        String normalizedQuery = (searchQuery == null) ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<AggregatedItem> results = new ArrayList<>(totals.size());
        for (Map.Entry<ItemStack, Long> entry : totals.entrySet()) {
            ItemStack template = entry.getKey();
            if (effectiveFilter != CategoryFilter.ALL && !matchesCategory(template, effectiveFilter)) {
                continue;
            }
            long count = entry.getValue();
            if (count <= 0L) {
                continue;
            }
            String displayName = resolvePlainDisplayName(template);
            String searchText = buildSearchText(template, displayName);
            if (!normalizedQuery.isEmpty() && !searchText.contains(normalizedQuery)) {
                continue;
            }
            results.add(new AggregatedItem(template, count, displayName, searchText));
        }

        if (sortMode != null && sortMode != SortMode.NONE) {
            Comparator<AggregatedItem> comparator = switch (sortMode) {
                case COUNT_DESC -> Comparator.comparingLong(AggregatedItem::totalAmount).reversed()
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case COUNT_ASC -> Comparator.comparingLong(AggregatedItem::totalAmount)
                        .thenComparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER);
                case NAME_ASC -> Comparator.comparing(AggregatedItem::displayName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingLong(AggregatedItem::totalAmount).reversed());
                case NONE -> null;
            };
            if (comparator != null) {
                results.sort(comparator);
            }
        }
        return results;
    }

    /**
     * 開啟終端期間維持既有物品格位穩定（避免每拿一組就自動重排跳位，造成連續領取誤抓鄰格物品）：
     * <ul>
     *     <li>原本已鎖定於某格的物品只更新即時庫存數量，絕不因數量變化而移動格位。</li>
     *     <li>領空歸零的格位保留為 {@code null} 空位，不將後方物品左移塞到游標底下（點「刷新」或重開即自動補齊）。</li>
     *     <li>開啟期間新存入的新品項附加於尾端，並同步納入射鎖序列。</li>
     * </ul>
     */
    public static <K, E> List<E> applyLockedDisplayOrder(
            List<K> lockedKeys,
            List<E> freshItems,
            java.util.function.Function<E, K> keyExtractor,
            java.util.function.BiPredicate<K, K> keyEquals
    ) {
        List<E> remaining = new ArrayList<>(freshItems);
        List<E> ordered = new ArrayList<>(Math.max(lockedKeys.size(), freshItems.size()));

        for (K lockedKey : lockedKeys) {
            E matched = null;
            for (int i = 0; i < remaining.size(); i++) {
                E candidate = remaining.get(i);
                if (keyEquals.test(lockedKey, keyExtractor.apply(candidate))) {
                    matched = remaining.remove(i);
                    break;
                }
            }
            ordered.add(matched);
        }

        for (E newlyAdded : remaining) {
            ordered.add(newlyAdded);
            lockedKeys.add(keyExtractor.apply(newlyAdded));
        }
        return ordered;
    }

    /**
     * O(N) 雜湊索引版鎖定格位排序（供鍵值實作標準 {@code equals/hashCode} 者使用，如 {@link ItemStack#asOne()}）：
     * 行為與 {@link #applyLockedDisplayOrder} 完全一致，但複雜度由 O(N²) 降至 O(N)，避免大型倉庫每次刷新卡頓。
     */
    public static <K, E> List<E> applyLockedDisplayOrderByKey(
            List<K> lockedKeys,
            List<E> freshItems,
            java.util.function.Function<E, K> keyExtractor
    ) {
        Map<K, E> remainingByKey = new LinkedHashMap<>(Math.max(16, (int) (freshItems.size() / 0.75f) + 1));
        for (E item : freshItems) {
            K key = keyExtractor.apply(item);
            remainingByKey.putIfAbsent(key, item);
        }

        List<E> ordered = new ArrayList<>(Math.max(lockedKeys.size(), freshItems.size()));
        for (K lockedKey : lockedKeys) {
            ordered.add(remainingByKey.remove(lockedKey));
        }

        for (Map.Entry<K, E> newlyAdded : remainingByKey.entrySet()) {
            ordered.add(newlyAdded.getValue());
            lockedKeys.add(newlyAdded.getKey());
        }
        return ordered;
    }

    /**
     * 依「已符合搜尋條件」的完整清單統計各分類頁籤的物品種類數（避免重複掃描容器與重複查詢 SlimefunItem）。
     */
    public Map<CategoryFilter, Integer> countCategories(List<AggregatedItem> allMatchingItems) {
        Map<CategoryFilter, Integer> counts = new java.util.EnumMap<>(CategoryFilter.class);
        for (CategoryFilter filter : CategoryFilter.values()) {
            counts.put(filter, 0);
        }
        if (allMatchingItems == null || allMatchingItems.isEmpty()) {
            return counts;
        }
        counts.put(CategoryFilter.ALL, allMatchingItems.size());
        int vanillaBlocks = 0;
        int slimefun = 0;
        int equipment = 0;
        int food = 0;
        for (AggregatedItem entry : allMatchingItems) {
            ItemStack template = entry.template();
            if (template == null || template.getType().isAir()) continue;
            SlimefunItem sfItem = template.hasItemMeta() ? safeGetSlimefunItem(template) : null;
            Material mat = template.getType();
            boolean isBlock = mat.isBlock();
            boolean isEdible = mat.isEdible();
            boolean isSlimefun = sfItem != null;
            boolean isCustomFood = isSlimefun && isSlimefunFoodItem(sfItem);

            if (matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.VANILLA_BLOCKS)) {
                vanillaBlocks++;
            }
            if (matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.SLIMEFUN)) {
                slimefun++;
            }
            if (matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.EQUIPMENT)) {
                equipment++;
            }
            if (matchesCategory(mat, isBlock, isEdible, isSlimefun, isCustomFood, CategoryFilter.FOOD)) {
                food++;
            }
        }
        counts.put(CategoryFilter.VANILLA_BLOCKS, vanillaBlocks);
        counts.put(CategoryFilter.SLIMEFUN, slimefun);
        counts.put(CategoryFilter.EQUIPMENT, equipment);
        counts.put(CategoryFilter.FOOD, food);
        return counts;
    }

    private static @Nullable SlimefunItem safeGetSlimefunItem(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return null;
        }
        try {
            return SlimefunItem.getByItem(stack);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean matchesCategory(ItemStack stack, CategoryFilter filter) {
        if (filter == null || filter == CategoryFilter.ALL) {
            return true;
        }
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        SlimefunItem sfItem = null;
        try {
            sfItem = SlimefunItem.getByItem(stack);
        } catch (Throwable ignored) {
        }
        boolean isSlimefun = sfItem != null;
        boolean isCustomFood = isSlimefun && isSlimefunFoodItem(sfItem);
        Material mat = stack.getType();
        return matchesCategory(mat, mat.isBlock(), mat.isEdible(), isSlimefun, isCustomFood, filter);
    }

    public static boolean matchesCategory(
            Material material,
            boolean isBlock,
            boolean isEdible,
            boolean isSlimefun,
            boolean isCustomFood,
            CategoryFilter filter
    ) {
        if (filter == null || filter == CategoryFilter.ALL) {
            return true;
        }
        if (isAirMaterial(material)) {
            return false;
        }
        return switch (filter) {
            case ALL -> true;
            case VANILLA_BLOCKS -> !isSlimefun && isBlock && !isFoodMaterial(material, isEdible);
            case SLIMEFUN -> isSlimefun;
            case EQUIPMENT -> isEquipmentMaterial(material);
            case FOOD -> isCustomFood || isFoodMaterial(material, isEdible);
        };
    }

    private static boolean isAirMaterial(Material material) {
        return material == null
                || material == Material.AIR
                || material == Material.CAVE_AIR
                || material == Material.VOID_AIR;
    }

    static boolean isSlimefunFoodItem(SlimefunItem sfItem) {
        if (sfItem == null) {
            return false;
        }
        String className = sfItem.getClass().getName().toLowerCase(Locale.ROOT);
        if (className.contains("food") || className.contains("drink") || className.contains("consumable")) {
            return true;
        }
        String id = sfItem.getId();
        return id != null && (id.startsWith("SFU_DISH_") || id.startsWith("SFU_FISH_DISH_"));
    }

    public static boolean isEquipmentMaterial(Material material) {
        if (isAirMaterial(material)) {
            return false;
        }
        String name = material.name();
        if (name.endsWith("_SWORD")
                || name.endsWith("_AXE")
                || name.endsWith("_PICKAXE")
                || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE")
                || name.endsWith("_SPEAR")
                || name.endsWith("_HELMET")
                || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS")
                || name.endsWith("_BOOTS")
                || name.endsWith("_HORSE_ARMOR")
                || name.endsWith("_NAUTILUS_ARMOR")) {
            return true;
        }
        return switch (material) {
            case BOW, CROSSBOW, TRIDENT, MACE, SHIELD, ELYTRA, WOLF_ARMOR,
                 FISHING_ROD, CARROT_ON_A_STICK, WARPED_FUNGUS_ON_A_STICK,
                 FLINT_AND_STEEL, SHEARS, BRUSH, SPYGLASS, TOTEM_OF_UNDYING,
                 ENCHANTED_BOOK, GOAT_HORN, COMPASS, RECOVERY_COMPASS, CLOCK,
                 LEAD, NAME_TAG, SADDLE -> true;
            default -> false;
        };
    }

    public static boolean isFoodMaterial(Material material, boolean isEdible) {
        if (isAirMaterial(material)) {
            return false;
        }
        if (isEdible) {
            return true;
        }
        return switch (material) {
            case CAKE, POTION, SPLASH_POTION, LINGERING_POTION,
                 MILK_BUCKET, HONEY_BOTTLE, SUSPICIOUS_STEW,
                 MUSHROOM_STEW, RABBIT_STEW, BEETROOT_SOUP -> true;
            default -> false;
        };
    }

    /**
     * 直接從底層真實容器（原版箱／黏液多格箱／蓬鬆木桶／無盡儲存／量子儲存）扣除指定數量的物品，回傳實際成功取出的物品清單。
     */
    public List<ItemStack> extractItems(StorageNetwork network, ItemStack template, int requestedAmount) {
        return extractItems(network, template, requestedAmount, null);
    }

    /**
     * 索引加速版提取：優先只掃描已知含有該物品的 {@code hintedEndpoints}（通常僅 1~2 個容器），
     * 僅於不足時才回退掃描網路內其餘容器；若該網路存在共享快取則同步寫入精準 Delta，避免全網標髒。
     */
    public List<ItemStack> extractItems(
            StorageNetwork network,
            ItemStack template,
            int requestedAmount,
            @Nullable List<StorageEndpoint> hintedEndpoints
    ) {
        if (network == null || template == null || template.getType().isAir() || requestedAmount <= 0) {
            return List.of();
        }
        StorageItemKey key = StorageItemKey.of(template);
        if (key == null) {
            return List.of();
        }
        return extractItemsByKey(network, key, requestedAmount, hintedEndpoints);
    }

    /**
     * AE2 風格鍵值提取：直走 {@link StorageEndpoint#extractByKey}（啟用原版箱 O(1) 槽位提示免複製 54 格陣列），
     * 並自動與網路級 {@link SharedStorageNetworkCache} 同步增量。
     */
    public List<ItemStack> extractItemsByKey(
            StorageNetwork network,
            StorageItemKey key,
            int requestedAmount,
            @Nullable List<StorageEndpoint> hintedEndpoints
    ) {
        if (network == null || key == null || requestedAmount <= 0) {
            return List.of();
        }
        SharedStorageNetworkCache shared = getSharedCacheForNetwork(network);
        List<StorageEndpoint> effectiveHints = (hintedEndpoints != null && !hintedEndpoints.isEmpty())
                ? hintedEndpoints
                : (shared != null ? shared.getHintedEndpoints(key) : null);

        List<ItemStack> extracted = new ArrayList<>();
        extractFromEndpointsOrdered(
                network.endpoints(),
                effectiveHints,
                requestedAmount,
                ep -> ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL,
                (ep, want) -> {
                    int taken = ep.extractByKey(key, want, extracted);
                    if (taken > 0 && shared != null) {
                        shared.recordDirectDelta(ep, key, -taken);
                    }
                    return taken;
                }
        );
        return extracted;
    }

    private @Nullable SharedStorageNetworkCache getSharedCacheForNetwork(@Nullable StorageNetwork network) {
        if (network == null || network.connectorBlock() == null || sharedCaches.isEmpty()) {
            return null;
        }
        return sharedCaches.get(blockKey(network.connectorBlock()));
    }

    /**
     * 純邏輯雙階段索引提取演算法（生產與離線單元測試共用）：
     * 先依「普通容器由後往前 → 大容量桶由後往前」消耗提示端點，若尚有缺口再掃描其餘未訪端點，絕不重複提取同一端點。
     */
    public static <E> int extractFromEndpointsOrdered(
            List<E> allEndpoints,
            @Nullable List<E> hintedEndpoints,
            int requestedAmount,
            java.util.function.Predicate<E> isBulk,
            java.util.function.ToIntBiFunction<E, Integer> extractor
    ) {
        if (allEndpoints == null || allEndpoints.isEmpty() || requestedAmount <= 0) {
            return 0;
        }
        int remaining = requestedAmount;
        int totalTaken = 0;

        if (hintedEndpoints != null && !hintedEndpoints.isEmpty()) {
            Set<E> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>(hintedEndpoints.size()));
            for (int i = hintedEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
                E ep = hintedEndpoints.get(i);
                if (ep == null || isBulk.test(ep) || !visited.add(ep)) continue;
                int taken = extractor.applyAsInt(ep, remaining);
                remaining -= taken;
                totalTaken += taken;
            }
            for (int i = hintedEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
                E ep = hintedEndpoints.get(i);
                if (ep == null || !isBulk.test(ep) || !visited.add(ep)) continue;
                int taken = extractor.applyAsInt(ep, remaining);
                remaining -= taken;
                totalTaken += taken;
            }
            if (remaining <= 0) {
                return totalTaken;
            }
            // 僅於提示端點不足時，回退掃描網路內其餘容器（跳過已訪端點）
            for (int i = allEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
                E ep = allEndpoints.get(i);
                if (ep == null || isBulk.test(ep) || visited.contains(ep)) continue;
                int taken = extractor.applyAsInt(ep, remaining);
                remaining -= taken;
                totalTaken += taken;
            }
            for (int i = allEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
                E ep = allEndpoints.get(i);
                if (ep == null || !isBulk.test(ep) || visited.contains(ep)) continue;
                int taken = extractor.applyAsInt(ep, remaining);
                remaining -= taken;
                totalTaken += taken;
            }
            return totalTaken;
        }

        // 由後往前掃描：先消耗普通箱子的零散堆疊，再從大容量儲物桶提取
        for (int i = allEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
            E ep = allEndpoints.get(i);
            if (ep == null || isBulk.test(ep)) continue;
            int taken = extractor.applyAsInt(ep, remaining);
            remaining -= taken;
            totalTaken += taken;
        }
        for (int i = allEndpoints.size() - 1; i >= 0 && remaining > 0; i--) {
            E ep = allEndpoints.get(i);
            if (ep == null || !isBulk.test(ep)) continue;
            int taken = extractor.applyAsInt(ep, remaining);
            remaining -= taken;
            totalTaken += taken;
        }
        return totalTaken;
    }

    /**
     * 純邏輯計算批次合成可執行次數與各材料尚需自網路提取之額外數量（供合成終端 Shift+左鍵批次拉料使用，零 Bukkit Registry 依賴）。
     *
     * @param maxCrafts            受限於堆疊上限與背包空間的最大合成次數
     * @param perCraftRequired     每種材料每次合成所需份數（例如熔爐需要 8 個鵝卵石）
     * @param alreadyInGrid        3×3 合成格目前已擺放的各材料總量
     * @param networkExtracted     已自網路批次提取的各材料實際數量（供第二階段核算實際可合成次數）
     * @return 各材料尚需額外提取量，或由 {@link #computeActualBatchCrafts} 算出實際合成次數
     */
    public static <K> Map<K, Integer> computeAdditionalNeededForBatchCraft(
            int maxCrafts,
            Map<K, Integer> perCraftRequired,
            Map<K, Integer> alreadyInGrid
    ) {
        if (maxCrafts <= 0 || perCraftRequired == null || perCraftRequired.isEmpty()) {
            return Map.of();
        }
        Map<K, Integer> needed = new LinkedHashMap<>();
        for (Map.Entry<K, Integer> e : perCraftRequired.entrySet()) {
            int perCraft = e.getValue() != null ? e.getValue() : 0;
            if (perCraft <= 0) continue;
            int totalNeed = perCraft * maxCrafts;
            int inGrid = alreadyInGrid != null ? alreadyInGrid.getOrDefault(e.getKey(), 0) : 0;
            int extra = totalNeed - inGrid;
            if (extra > 0) {
                needed.put(e.getKey(), extra);
            }
        }
        return needed;
    }

    /**
     * 依合成格現有量＋網路實取量，計算實際可完整執行的批次合成次數（絕不超耗或少料）。
     */
    public static <K> int computeActualBatchCrafts(
            int maxCrafts,
            Map<K, Integer> perCraftRequired,
            Map<K, Integer> alreadyInGrid,
            Map<K, Integer> extractedFromNetwork
    ) {
        if (maxCrafts <= 0 || perCraftRequired == null || perCraftRequired.isEmpty()) {
            return 0;
        }
        int actual = maxCrafts;
        for (Map.Entry<K, Integer> e : perCraftRequired.entrySet()) {
            int perCraft = e.getValue() != null ? e.getValue() : 0;
            if (perCraft <= 0) continue;
            int inGrid = alreadyInGrid != null ? alreadyInGrid.getOrDefault(e.getKey(), 0) : 0;
            int extra = extractedFromNetwork != null ? extractedFromNetwork.getOrDefault(e.getKey(), 0) : 0;
            int possible = (inGrid + extra) / perCraft;
            if (possible < actual) {
                actual = possible;
            }
        }
        return Math.max(0, actual);
    }

    /**
     * 四階段安全寫入底層真實容器（強制絕不觸發桶內 Void Excess 靜默銷毀玩家物品）：
     * <ol>
     *     <li>階段 1：優先回填已存放同種物品且有剩餘安全容量的大容量桶（蓬鬆木桶／無盡儲存／量子儲存）。</li>
     *     <li>階段 2：合併進原版箱／黏液多格箱中既有未滿堆疊。</li>
     *     <li>階段 3：放入原版箱／黏液多格箱的空槽位。</li>
     *     <li>階段 4：若普通箱子皆已滿且開啟空桶備援，才放入完全空著的大容量桶。</li>
     * </ol>
     */
    public ItemStack insertItem(StorageNetwork network, ItemStack toInsert) {
        if (network == null || toInsert == null || toInsert.getType().isAir() || toInsert.getAmount() <= 0) {
            return toInsert;
        }

        SharedStorageNetworkCache shared = getSharedCacheForNetwork(network);
        StorageItemKey key = (shared != null) ? StorageItemKey.of(toInsert) : null;
        ItemStack remaining = toInsert.clone();
        List<StorageEndpoint> endpoints = network.endpoints();

        // 階段 1：優先存入已配對的非空大容量桶（安全截斷於剩餘容量，絕不銷毀溢出）
        for (StorageEndpoint ep : endpoints) {
            if (remaining == null || remaining.getAmount() <= 0) return null;
            if (ep.kind() != StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            if (!ep.matchesNonEmptyBulk(remaining)) continue;
            int before = remaining.getAmount();
            remaining = ep.insertIntoExisting(remaining);
            recordInsertDelta(shared, ep, key, before, remaining);
        }

        // 階段 2：合併進多格容器（原版箱／黏液多格箱）既有未滿堆疊
        for (StorageEndpoint ep : endpoints) {
            if (remaining == null || remaining.getAmount() <= 0) return null;
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            int before = remaining.getAmount();
            remaining = ep.insertIntoExisting(remaining);
            recordInsertDelta(shared, ep, key, before, remaining);
        }

        // 階段 3：放入多格容器空格
        for (StorageEndpoint ep : endpoints) {
            if (remaining == null || remaining.getAmount() <= 0) return null;
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            int before = remaining.getAmount();
            remaining = ep.insertIntoEmpty(remaining);
            recordInsertDelta(shared, ep, key, before, remaining);
        }

        // 階段 4：若所有多格箱皆滿，允許使用完全空著的大容量桶收容
        if (allowEmptyBulkFallback && remaining != null && remaining.getAmount() > 0) {
            for (StorageEndpoint ep : endpoints) {
                if (remaining == null || remaining.getAmount() <= 0) return null;
                if (ep.kind() != StorageEndpoint.EndpointKind.BULK_BARREL) continue;
                if (!ep.isEmptyBulk()) continue;
                int before = remaining.getAmount();
                remaining = ep.insertIntoEmpty(remaining);
                recordInsertDelta(shared, ep, key, before, remaining);
            }
        }

        return (remaining != null && remaining.getAmount() > 0) ? remaining : null;
    }

    private static void recordInsertDelta(
            @Nullable SharedStorageNetworkCache shared,
            StorageEndpoint ep,
            @Nullable StorageItemKey key,
            int before,
            @Nullable ItemStack after
    ) {
        if (shared == null || key == null) return;
        int afterAmt = (after == null || after.getType().isAir()) ? 0 : after.getAmount();
        int moved = before - afterAmt;
        if (moved > 0) {
            shared.recordDirectDelta(ep, key, moved);
        }
    }

    public static boolean isShulkerBoxItem(ItemStack item) {
        return item != null && !item.getType().isAir() && Tag.SHULKER_BOXES.isTagged(item.getType());
    }

    private static boolean canInsertIntoInventory(Inventory inv, ItemStack item) {
        if (inv == null || item == null || item.getType().isAir()) {
            return false;
        }
        // 原版與 Paper 嚴格禁止界伏盒放入界伏盒，直接跳過避免吃物品或損毀
        if (inv.getType() == InventoryType.SHULKER_BOX && isShulkerBoxItem(item)) {
            return false;
        }
        return true;
    }

    /**
     * 判斷物品是否受「一鍵存入」保護（不應誤存的貴重容器與隨身工具）。
     */
    private boolean isProtectedFromQuickDeposit(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return true;
        }
        if (isShulkerBoxItem(stack)) {
            return true;
        }
        if (plugin.getSelectionManager() != null && plugin.getSelectionManager().isSelectionTool(stack)) {
            return true;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null) {
                if (sf instanceof SlimefunBackpack) {
                    return true;
                }
                if (StorageNodeType.WIRELESS_STORAGE_TERMINAL_ID.equals(sf.getId())
                        || StorageNodeType.WIRELESS_CRAFTING_TERMINAL_ID.equals(sf.getId())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * 計算玩家主背包（含快捷欄 0..35）目前最多可再安全容納多少個 {@code template} 物品（不會掉地上）。
     */
    public static int computePlayerInventorySpace(Player player, ItemStack template) {
        if (player == null || template == null || template.getType().isAir()) {
            return 0;
        }
        Inventory pInv = player.getInventory();
        int maxStack = Math.max(1, Math.min(pInv.getMaxStackSize(), template.getMaxStackSize()));
        int space = 0;
        ItemStack[] storage = pInv.getStorageContents();
        for (ItemStack slotItem : storage) {
            if (slotItem == null || slotItem.getType().isAir()) {
                space += maxStack;
            } else if (slotItem.isSimilar(template) && slotItem.getAmount() < maxStack) {
                space += (maxStack - slotItem.getAmount());
            }
        }
        return space;
    }

    /**
     * 將玩家背包中「網路已有同類」的物品一鍵存入（不含快捷欄 0..8 與裝備，並保護貴重容器與隨身工具）。
     */
    public int depositMatchingFromInventory(Player player, StorageNetwork network) {
        if (player == null || network == null) {
            return 0;
        }
        SharedStorageNetworkCache shared = getSharedCacheForNetwork(network);
        Set<StorageItemKey> existingKeySet = new HashSet<>();
        if (shared != null) {
            shared.keyCounter.forEachTotal((k, amt) -> {
                if (amt > 0L) existingKeySet.add(k);
            });
        } else {
            Map<StorageItemKey, Long> existingTotals = new HashMap<>();
            for (StorageEndpoint ep : network.endpoints()) {
                ep.collectKeySnapshot(existingTotals);
            }
            existingKeySet.addAll(existingTotals.keySet());
        }
        if (existingKeySet.isEmpty()) {
            return 0;
        }

        int depositedTotal = 0;
        Inventory pInv = player.getInventory();
        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = pInv.getItem(slot);
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
                continue;
            }
            if (isProtectedFromQuickDeposit(stack)) {
                continue;
            }
            StorageItemKey key = StorageItemKey.of(stack);
            if (key == null || !existingKeySet.contains(key)) {
                continue;
            }
            int originalAmount = stack.getAmount();
            ItemStack leftover = insertItem(network, stack);
            int leftoverAmount = (leftover == null) ? 0 : leftover.getAmount();
            int moved = originalAmount - leftoverAmount;
            if (moved > 0) {
                pInv.setItem(slot, leftover);
                depositedTotal += moved;
            }
        }
        return depositedTotal;
    }

    /**
     * 將玩家主背包（9..35，不動快捷欄與裝備）全部一鍵存入網路（自動保護黏液背包、界伏盒、無線終端與圈地工具）。
     */
    public int depositBackpackToNetwork(Player player, StorageNetwork network) {
        if (player == null || network == null) {
            return 0;
        }
        int depositedTotal = 0;
        Inventory pInv = player.getInventory();
        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = pInv.getItem(slot);
            if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
                continue;
            }
            if (isProtectedFromQuickDeposit(stack)) {
                continue;
            }
            int originalAmount = stack.getAmount();
            ItemStack leftover = insertItem(network, stack);
            int leftoverAmount = (leftover == null) ? 0 : leftover.getAmount();
            int moved = originalAmount - leftoverAmount;
            if (moved > 0) {
                pInv.setItem(slot, leftover);
                depositedTotal += moved;
            }
        }
        return depositedTotal;
    }

    // ==================== 無線終端綁定與開啟 ====================

    public void bindWirelessTerminal(Player player, ItemStack terminalItem, Block transceiverBlock) {
        if (player == null || terminalItem == null || transceiverBlock == null) {
            return;
        }
        if (!canAccessLocation(player, transceiverBlock.getLocation())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                    "&c你在此領地沒有容器權限，無法綁定無線網路收發器。");
            return;
        }
        Block connector = findConnectedConnector(transceiverBlock);
        if (connector == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-transceiver-not-connected",
                    "&c此無線網路收發器尚未連接至「容器連接方塊」（可直接相鄰或透過庫存線纜連接）。");
            return;
        }

        ItemMeta meta = terminalItem.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String worldName = transceiverBlock.getWorld().getName();
        int x = transceiverBlock.getX();
        int y = transceiverBlock.getY();
        int z = transceiverBlock.getZ();

        pdc.set(wirelessWorldKey, PersistentDataType.STRING, worldName);
        pdc.set(wirelessXKey, PersistentDataType.INTEGER, x);
        pdc.set(wirelessYKey, PersistentDataType.INTEGER, y);
        pdc.set(wirelessZKey, PersistentDataType.INTEGER, z);

        // 更新 Lore 顯示綁定座標
        List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.removeIf(line -> PlainTextComponentSerializer.plainText().serialize(line).contains("已綁定收發器："));
        lore.add(BaseMenu.colorizeItemText("&a已綁定收發器：&f" + worldName + " &7(" + x + ", " + y + ", " + z + ")"));
        meta.lore(lore);
        terminalItem.setItemMeta(meta);

        BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-bound",
                "&a已成功綁定無線網路收發器！&7（%world% %x%, %y%, %z%）",
                s -> s.replace("%world%", worldName)
                        .replace("%x%", String.valueOf(x))
                        .replace("%y%", String.valueOf(y))
                        .replace("%z%", String.valueOf(z)));
    }

    public BoundLocation getBoundTransceiver(ItemStack terminalItem) {
        if (terminalItem == null || !terminalItem.hasItemMeta()) {
            return null;
        }
        PersistentDataContainer pdc = terminalItem.getItemMeta().getPersistentDataContainer();
        String worldName = pdc.get(wirelessWorldKey, PersistentDataType.STRING);
        Integer x = pdc.get(wirelessXKey, PersistentDataType.INTEGER);
        Integer y = pdc.get(wirelessYKey, PersistentDataType.INTEGER);
        Integer z = pdc.get(wirelessZKey, PersistentDataType.INTEGER);
        if (worldName == null || x == null || y == null || z == null) {
            return null;
        }
        return new BoundLocation(worldName, x, y, z);
    }

    /**
     * 靜默解析玩家背包中（0..35 與副手）第一個有效已綁定無線終端所連線之簡易儲物網路
     * （供材料規劃器自動扣抵庫存與一鍵領料使用；完整遵守區塊加載、跨世界、距離與領地 CONTAINER 權限）。
     */
    public @Nullable StorageNetwork resolvePlayerWirelessNetwork(@Nullable Player player) {
        if (!enabled || player == null || !player.isOnline()) {
            return null;
        }
        ItemStack[] candidates = new ItemStack[37];
        for (int i = 0; i < 36; i++) {
            candidates[i] = player.getInventory().getItem(i);
        }
        candidates[36] = player.getInventory().getItemInOffHand();

        for (ItemStack item : candidates) {
            if (item == null || item.getType().isAir()) continue;
            BoundLocation bound = getBoundTransceiver(item);
            if (bound == null) continue;

            World world = Bukkit.getWorld(bound.worldName());
            if (world == null) continue;
            if (!wirelessAllowCrossWorld && !player.getWorld().equals(world)) continue;
            if (wirelessMaxRange > 0 && player.getWorld().equals(world)) {
                double dist = player.getLocation().distance(new Location(world, bound.x() + 0.5, bound.y() + 0.5, bound.z() + 0.5));
                if (dist > wirelessMaxRange) continue;
            }
            if (!bound.isChunkLoaded()) continue;

            Block transceiverBlock = world.getBlockAt(bound.x(), bound.y(), bound.z());
            if (!StorageNodeType.WIRELESS_TRANSCEIVER_ID.equals(getSlimefunBlockId(transceiverBlock))) continue;
            if (!canAccessLocation(player, transceiverBlock.getLocation())) continue;

            Block connector = findConnectedConnector(transceiverBlock);
            if (connector == null || !canAccessLocation(player, connector.getLocation())) continue;

            // 優先走 AE2 共享網路快取，避免材料規劃器每次查詢或領料都全掃 128 個箱子
            SharedStorageNetworkCache shared = getOrSyncSharedCache(connector, false, false);
            if (shared != null && shared.hasFullAccess(this, player, System.currentTimeMillis())) {
                return shared.networkView();
            }
            StorageNetwork net = scanNetwork(connector, player);
            if (net != null) {
                return net;
            }
        }
        return null;
    }

    /**
     * 快速讀取某儲物網路的物品總表（若已命中 AE2 共享快取則零箱子掃描直接回傳，供材料規劃器使用）。
     */
    public Map<StorageItemKey, Long> snapshotKeyTotals(@Nullable StorageNetwork network) {
        if (network == null) {
            return Map.of();
        }
        SharedStorageNetworkCache shared = getSharedCacheForNetwork(network);
        Map<StorageItemKey, Long> out = new LinkedHashMap<>();
        if (shared != null) {
            shared.keyCounter.forEachTotal(out::put);
            return out;
        }
        for (StorageEndpoint ep : network.endpoints()) {
            ep.collectKeySnapshot(out);
        }
        return out;
    }

    /**
     * 從方塊終端開啟對應介面（儲存終端／合成終端）。
     */
    public void openBlockTerminal(Player player, Block terminalBlock, boolean craftingMode) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-disabled",
                    "&c簡易儲物網路功能目前已停用。");
            return;
        }
        if (!canAccessLocation(player, terminalBlock.getLocation())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                    "&c你在此領地沒有容器存取權限。");
            return;
        }
        Block connector = findConnectedConnector(terminalBlock);
        if (connector == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-connector",
                    "&c此終端尚未連接至「容器連接方塊」！請直接相鄰擺放或使用「庫存線纜」連接。");
            return;
        }
        if (!canAccessLocation(player, connector.getLocation())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                    "&c你對連接的容器網路沒有領地存取權限。");
            return;
        }
        openTerminalForConnector(player, connector, craftingMode, false);
    }

    /**
     * 從無線手持終端遠端開啟對應介面（檢查收發器區塊加載、收發器存在、連接方塊存在與區塊加載、距離與領地權限）。
     */
    public void openWirelessTerminal(Player player, ItemStack terminalItem, boolean craftingMode) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-disabled",
                    "&c簡易儲物網路功能目前已停用。");
            return;
        }
        BoundLocation bound = getBoundTransceiver(terminalItem);
        if (bound == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-unbound",
                    "&e此無線終端尚未綁定！請對已連接網路的「無線網路收發器」按 &fShift + 右鍵 &e進行綁定。");
            return;
        }
        World world = Bukkit.getWorld(bound.worldName());
        if (world == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-world-missing",
                    "&c綁定的世界已不存在，請重新綁定無線網路收發器。");
            return;
        }
        if (!wirelessAllowCrossWorld && !player.getWorld().equals(world)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-cross-world-denied",
                    "&c目前伺服器設定不允許跨世界使用無線終端。");
            return;
        }
        if (wirelessMaxRange > 0 && player.getWorld().equals(world)) {
            double dist = player.getLocation().distance(new Location(world, bound.x() + 0.5, bound.y() + 0.5, bound.z() + 0.5));
            if (dist > wirelessMaxRange) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-out-of-range",
                        "&c距離無線網路收發器過遠（目前 %dist% 格，上限 %max% 格）。",
                        s -> s.replace("%dist%", String.valueOf((int) Math.round(dist)))
                                .replace("%max%", String.valueOf((int) Math.round(wirelessMaxRange))));
                return;
            }
        }
        // 核心規定：必須確保無線收發器與容器連接方塊所在區塊皆已加載
        if (!bound.isChunkLoaded()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-chunk-unloaded",
                    "&c無線網路收發器所在區塊尚未加載，無法建立連線！請確保該區塊保持加載。");
            return;
        }

        Block transceiverBlock = world.getBlockAt(bound.x(), bound.y(), bound.z());
        if (!StorageNodeType.WIRELESS_TRANSCEIVER_ID.equals(getSlimefunBlockId(transceiverBlock))) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-transceiver-missing",
                    "&c原綁定位置的「無線網路收發器」已被移除，請重新綁定。");
            return;
        }
        if (!canAccessLocation(player, transceiverBlock.getLocation())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                    "&c你在此領地沒有容器存取權限，無法遠端連線。");
            return;
        }

        Block connector = findConnectedConnector(transceiverBlock);
        if (connector == null || !isBlockChunkLoaded(connector)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-wireless-connector-offline",
                    "&c無法連線至「容器連接方塊」（可能已斷開連線或連接方塊所在區塊未加載）。");
            return;
        }
        if (!canAccessLocation(player, connector.getLocation())) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.storage-no-land-permission",
                    "&c你對該容器連接方塊所在領地沒有存取權限。");
            return;
        }

        openTerminalForConnector(player, connector, craftingMode, true);
    }

    private void openTerminalForConnector(Player player, Block connector, boolean craftingMode, boolean wireless) {
        if (craftingMode) {
            new CraftingTerminalMenu(plugin, this, player, connector, wireless, 0, "").open();
        } else {
            new StorageTerminalMenu(plugin, this, player, connector, wireless, 0, "").open();
        }
    }

    /**
     * 安全給予玩家物品，背包滿時掉落在腳邊。
     */
    public static void giveOrDrop(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return;
        }
        HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        for (ItemStack drop : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    public static String resolvePlainDisplayName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).trim();
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        String mat = item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return mat;
    }

    private static String buildSearchText(ItemStack item, String displayName) {
        return buildSearchText(item, displayName, safeGetSlimefunItem(item));
    }

    private static String buildSearchText(ItemStack item, String displayName, @Nullable SlimefunItem sf) {
        StringBuilder sb = new StringBuilder();
        sb.append(displayName.toLowerCase(Locale.ROOT)).append(' ');
        sb.append(item.getType().name().toLowerCase(Locale.ROOT)).append(' ');
        sb.append(item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
        if (sf != null) {
            sb.append(' ').append(sf.getId().toLowerCase(Locale.ROOT));
            sb.append(' ').append(sf.getItemName().toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    static String blockKeyPublic(Block block) {
        return blockKey(block);
    }

    static String locationBlockKey(Location loc) {
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "unknown";
        return worldName + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    private static String blockKey(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + "," + block.getY() + "," + block.getZ();
    }
}
