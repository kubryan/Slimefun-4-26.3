package com.kubryan.sfutilitybridge.storage;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 對標 AE2 模組 {@code StorageService} + {@code CompositeStorage$InventoryCache} + {@code TickRateModulation} 的網路級共享快取：
 * <ul>
 *     <li>同一「容器連接方塊」下所有開啟的實體／無線終端與材料規劃器共用一份 {@link StorageKeyCounter}。</li>
 *     <li>每個容器端點獨立保存上次快照與 {@code dirty} 標記；同步時<b>只重讀髒容器或到期容器並套用 Delta</b>，乾淨箱子完全不碰。</li>
 *     <li>未觸發 Bukkit 事件的外部容器（黏液木桶／量子儲存／外部插件）採用 AE2 式自適應退避輪詢（有變動加快、閒置放慢）。</li>
 *     <li>支援 {@link #recordDirectDelta}：終端取物／存入即時套用差值，不弄髒整網。</li>
 * </ul>
 */
final class SharedStorageNetworkCache {

    private static final long TOPOLOGY_FALLBACK_RESCAN_MS = 10_000L;
    private static final long VANILLA_MIN_PROBE_MS = 2_000L;
    private static final long VANILLA_MAX_PROBE_MS = 8_000L;
    private static final long SLIMEFUN_MIN_PROBE_MS = 750L;
    private static final long SLIMEFUN_MAX_PROBE_MS = 3_000L;
    private static final long ACCESS_VERIFY_TTL_MS = 2_000L;
    static final long IDLE_EVICT_MS = 60_000L;

    static final class EndpointCacheEntry {
        final String canonicalKey;
        StorageEndpoint endpoint;
        List<String> blockKeys;
        boolean dirty = true;
        int usedSlots = 0;
        int totalSlots = 0;
        long lastProbeMs = 0L;
        long probeIntervalMs;

        EndpointCacheEntry(String canonicalKey, StorageEndpoint endpoint, List<String> blockKeys) {
            this.canonicalKey = canonicalKey;
            this.endpoint = endpoint;
            this.blockKeys = blockKeys;
            this.totalSlots = endpoint.totalSlots();
            this.probeIntervalMs = minProbeIntervalFor(endpoint.kind());
        }

        static long minProbeIntervalFor(StorageEndpoint.EndpointKind kind) {
            return (kind == StorageEndpoint.EndpointKind.VANILLA_INVENTORY)
                    ? VANILLA_MIN_PROBE_MS
                    : SLIMEFUN_MIN_PROBE_MS;
        }

        static long maxProbeIntervalFor(StorageEndpoint.EndpointKind kind) {
            return (kind == StorageEndpoint.EndpointKind.VANILLA_INVENTORY)
                    ? VANILLA_MAX_PROBE_MS
                    : SLIMEFUN_MAX_PROBE_MS;
        }
    }

    private record AccessCheckStamp(long topologyVersion, long checkedAtMs, boolean fullAccess) {
    }

    final String connectorKey;
    final Block connectorBlock;
    final String worldName;
    final StorageKeyCounter<StorageItemKey, StorageEndpoint> keyCounter = new StorageKeyCounter<>();

    private final LinkedHashMap<String, EndpointCacheEntry> entriesByCanonicalKey = new LinkedHashMap<>();
    private final Map<String, EndpointCacheEntry> entryByBlockKey = new HashMap<>();
    private final Set<String> topologyBlockKeys = new HashSet<>();
    private final Set<Long> trackedChunkKeys = new HashSet<>();
    private final Map<UUID, AccessCheckStamp> playerAccessCache = new HashMap<>();

    private List<StorageEndpoint> cachedEndpointList = List.of();
    private StorageNetworkManager.StorageNetwork cachedNetworkView;
    private long topologyVersion = 0L;
    private boolean topologyDirty = true;
    private long lastTopologyScanMs = 0L;
    private long lastAccessedMs = System.currentTimeMillis();
    private int containerCount = 0;
    private int bulkContainerCount = 0;
    private int slimefunChestCount = 0;
    private int usedSlots = 0;
    private int totalSlots = 0;

    SharedStorageNetworkCache(String connectorKey, Block connectorBlock) {
        this.connectorKey = connectorKey;
        this.connectorBlock = connectorBlock;
        this.worldName = connectorBlock.getWorld().getName();
    }

    long lastAccessedMs() {
        return lastAccessedMs;
    }

    void touch(long now) {
        this.lastAccessedMs = now;
    }

    Set<String> topologyBlockKeys() {
        return topologyBlockKeys;
    }

    boolean tracksChunk(String world, int chunkX, int chunkZ) {
        return worldName.equals(world) && trackedChunkKeys.contains(packChunkKey(chunkX, chunkZ));
    }

    void markBlockDirty(String blockKey) {
        EndpointCacheEntry entry = entryByBlockKey.get(blockKey);
        if (entry != null) {
            entry.dirty = true;
            entry.probeIntervalMs = EndpointCacheEntry.minProbeIntervalFor(entry.endpoint.kind());
        }
    }

    void markEndpointDirty(StorageEndpoint endpoint) {
        for (EndpointCacheEntry entry : entriesByCanonicalKey.values()) {
            if (entry.endpoint == endpoint) {
                entry.dirty = true;
                entry.probeIntervalMs = EndpointCacheEntry.minProbeIntervalFor(entry.endpoint.kind());
                return;
            }
        }
    }

    void markTopologyDirty() {
        this.topologyDirty = true;
    }

    /**
     * 確認玩家對本共享快取內「全部容器端點」皆具領地 {@code CONTAINER} 權限（以短 TTL 快取避免重複查領地）。
     * 若網路橫跨他人領地邊界導致玩家僅能存取部分箱子，回傳 {@code false} 交由呼叫端退回玩家專屬掃描以保證零越權。
     */
    boolean hasFullAccess(StorageNetworkManager manager, Player viewer, long now) {
        if (viewer == null) {
            return true;
        }
        if (!manager.canAccessLocation(viewer, connectorBlock.getLocation())) {
            playerAccessCache.remove(viewer.getUniqueId());
            return false;
        }
        AccessCheckStamp stamp = playerAccessCache.get(viewer.getUniqueId());
        if (stamp != null
                && stamp.topologyVersion == topologyVersion
                && (now - stamp.checkedAtMs) < ACCESS_VERIFY_TTL_MS) {
            return stamp.fullAccess;
        }
        boolean allowed = true;
        for (StorageEndpoint ep : cachedEndpointList) {
            if (!manager.canAccessEndpointPublic(viewer, ep)) {
                allowed = false;
                break;
            }
        }
        playerAccessCache.put(viewer.getUniqueId(), new AccessCheckStamp(topologyVersion, now, allowed));
        return allowed;
    }

    /**
     * 執行 AE2 式增量同步：
     * <ol>
     *     <li>僅於拓撲髒掉或保底週期到期時才重新 BFS 拓撲，且保留既有容器的快照與槽位提示。</li>
     *     <li>僅重讀被事件標髒（{@code dirty}）或自適應輪詢到期的單一容器，並將 Delta 套進 {@link #keyCounter}。</li>
     * </ol>
     */
    boolean sync(StorageNetworkManager manager, boolean forceTopology, boolean forceFullProbe) {
        long now = System.currentTimeMillis();
        lastAccessedMs = now;

        if (!manager.isConnectorAlive(connectorBlock)) {
            return false;
        }

        if (forceTopology || topologyDirty || (now - lastTopologyScanMs) >= TOPOLOGY_FALLBACK_RESCAN_MS) {
            if (!refreshTopology(manager, now)) {
                return false;
            }
        }

        Map<StorageItemKey, Long> tempSnapshot = new LinkedHashMap<>();
        int sumUsed = 0;
        int sumTotal = 0;
        boolean anyInvalidated = false;

        for (EndpointCacheEntry entry : entriesByCanonicalKey.values()) {
            boolean shouldProbe = forceFullProbe
                    || entry.dirty
                    || (now - entry.lastProbeMs) >= entry.probeIntervalMs;
            if (shouldProbe) {
                if (!entry.endpoint.isStillValid()) {
                    keyCounter.removeEndpoint(entry.endpoint);
                    entry.usedSlots = 0;
                    entry.dirty = true;
                    topologyDirty = true;
                    anyInvalidated = true;
                    continue;
                }
                tempSnapshot.clear();
                int used = entry.endpoint.collectKeySnapshot(tempSnapshot);
                boolean changed = keyCounter.applyEndpointDiff(entry.endpoint, tempSnapshot);
                entry.usedSlots = used;
                entry.totalSlots = entry.endpoint.totalSlots();
                entry.dirty = false;
                entry.lastProbeMs = now;
                long minInterval = EndpointCacheEntry.minProbeIntervalFor(entry.endpoint.kind());
                long maxInterval = EndpointCacheEntry.maxProbeIntervalFor(entry.endpoint.kind());
                // AE2 TickRateModulation 式自適應退避：有變動縮回最快間隔，無變動逐步拉長間隔
                entry.probeIntervalMs = changed
                        ? minInterval
                        : Math.min(maxInterval, Math.max(minInterval, entry.probeIntervalMs * 2L));
            }
            sumUsed += entry.usedSlots;
            sumTotal += entry.totalSlots;
        }

        this.usedSlots = sumUsed;
        this.totalSlots = sumTotal;
        this.cachedNetworkView = new StorageNetworkManager.StorageNetwork(
                connectorBlock,
                cachedEndpointList,
                containerCount,
                usedSlots,
                totalSlots,
                bulkContainerCount,
                slimefunChestCount
        );

        if (anyInvalidated && !forceTopology) {
            // 若偵測到容器剛被破壞，下次同步自動刷新拓撲
            topologyDirty = true;
        }
        return true;
    }

    private boolean refreshTopology(StorageNetworkManager manager, long now) {
        StorageNetworkManager.TopologyScanResult scan = manager.scanTopologyForSharedCache(connectorBlock);
        if (scan == null) {
            return false;
        }

        LinkedHashMap<String, EndpointCacheEntry> nextEntries = new LinkedHashMap<>(scan.containers().size());
        Map<String, EndpointCacheEntry> nextByBlock = new HashMap<>();
        List<StorageEndpoint> nextEndpoints = new ArrayList<>(scan.containers().size());
        Set<StorageEndpoint> activeEndpointSet = Collections.newSetFromMap(new IdentityHashMap<>());

        int nextBulk = 0;
        int nextSfChest = 0;
        Set<Long> nextChunks = new HashSet<>();
        nextChunks.add(packChunkKey(connectorBlock.getX() >> 4, connectorBlock.getZ() >> 4));

        for (StorageNetworkManager.ScannedContainer scanned : scan.containers()) {
            String canonical = scanned.canonicalKey();
            StorageEndpoint freshEp = scanned.endpoint();
            List<String> epBlockKeys = resolveEndpointBlockKeys(freshEp, scanned.sourceBlock());

            EndpointCacheEntry existing = entriesByCanonicalKey.get(canonical);
            EndpointCacheEntry kept;
            if (existing != null
                    && existing.endpoint.kind() == freshEp.kind()
                    && existing.endpoint.isStillValid()) {
                // 保留既有端點物件與槽位提示快取（對標 AE2 保持既有 InventoryCache 不重建）
                existing.blockKeys = epBlockKeys;
                kept = existing;
            } else {
                if (existing != null) {
                    keyCounter.removeEndpoint(existing.endpoint);
                }
                kept = new EndpointCacheEntry(canonical, freshEp, epBlockKeys);
            }

            nextEntries.put(canonical, kept);
            nextEndpoints.add(kept.endpoint);
            activeEndpointSet.add(kept.endpoint);
            for (String bk : epBlockKeys) {
                nextByBlock.put(bk, kept);
            }
            addEndpointChunks(kept.endpoint, nextChunks);

            if (kept.endpoint.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) {
                nextBulk++;
            } else if (kept.endpoint.kind() == StorageEndpoint.EndpointKind.SLIMEFUN_CHEST) {
                nextSfChest++;
            }
        }

        // 移除已脫離網路的舊端點快照
        keyCounter.retainOnlyEndpoints(activeEndpointSet);

        Set<String> oldBlockKeys = new HashSet<>(this.topologyBlockKeys);
        this.entriesByCanonicalKey.clear();
        this.entriesByCanonicalKey.putAll(nextEntries);
        this.entryByBlockKey.clear();
        this.entryByBlockKey.putAll(nextByBlock);
        this.topologyBlockKeys.clear();
        this.topologyBlockKeys.addAll(scan.topologyBlockKeys());
        this.topologyBlockKeys.addAll(nextByBlock.keySet());
        this.trackedChunkKeys.clear();
        this.trackedChunkKeys.addAll(nextChunks);

        this.cachedEndpointList = Collections.unmodifiableList(nextEndpoints);
        this.containerCount = scan.containerCount();
        this.bulkContainerCount = nextBulk;
        this.slimefunChestCount = nextSfChest;
        this.topologyDirty = false;
        this.lastTopologyScanMs = now;
        this.topologyVersion++;
        this.playerAccessCache.clear();

        manager.updateReverseBlockIndex(this, oldBlockKeys, this.topologyBlockKeys);
        return true;
    }

    StorageNetworkManager.StorageNetwork networkView() {
        if (cachedNetworkView == null) {
            cachedNetworkView = new StorageNetworkManager.StorageNetwork(
                    connectorBlock,
                    cachedEndpointList,
                    containerCount,
                    usedSlots,
                    totalSlots,
                    bulkContainerCount,
                    slimefunChestCount
            );
        }
        return cachedNetworkView;
    }

    void recordDirectDelta(StorageEndpoint endpoint, StorageItemKey key, long delta) {
        if (endpoint == null || key == null || delta == 0L) {
            return;
        }
        lastAccessedMs = System.currentTimeMillis();
        keyCounter.applyDirectDelta(endpoint, key, delta);
    }

    @Nullable List<StorageEndpoint> getHintedEndpoints(StorageItemKey key) {
        return keyCounter.getEndpointsForKey(key);
    }

    private static List<String> resolveEndpointBlockKeys(StorageEndpoint ep, Block sourceBlock) {
        List<String> keys = new ArrayList<>(2);
        if (ep instanceof VanillaInventoryEndpoint ve) {
            for (Location loc : ve.accessCheckLocations()) {
                if (loc != null && loc.getWorld() != null) {
                    keys.add(StorageNetworkManager.locationBlockKey(loc));
                }
            }
        }
        if (keys.isEmpty()) {
            Location loc = ep.location();
            if (loc != null && loc.getWorld() != null) {
                keys.add(StorageNetworkManager.locationBlockKey(loc));
            } else if (sourceBlock != null && sourceBlock.getWorld() != null) {
                keys.add(StorageNetworkManager.blockKeyPublic(sourceBlock));
            }
        }
        return keys;
    }

    private static void addEndpointChunks(StorageEndpoint ep, Set<Long> out) {
        if (ep instanceof VanillaInventoryEndpoint ve) {
            for (Location loc : ve.accessCheckLocations()) {
                if (loc != null) {
                    out.add(packChunkKey(loc.getBlockX() >> 4, loc.getBlockZ() >> 4));
                }
            }
            return;
        }
        Location loc = ep.location();
        if (loc != null) {
            out.add(packChunkKey(loc.getBlockX() >> 4, loc.getBlockZ() >> 4));
        }
    }

    private static long packChunkKey(int chunkX, int chunkZ) {
        return (((long) chunkX) << 32) | (chunkZ & 0xffffffffL);
    }
}
