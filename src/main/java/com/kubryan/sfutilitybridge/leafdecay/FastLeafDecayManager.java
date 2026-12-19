package com.kubryan.sfutilitybridge.leafdecay;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * 整合進 TreeChopManager 砍樹完成流程的樹葉快速腐爛排程器。
 * 遵循 SFUtilityBridge Manager 生命週期：建構子接收主類別，提供 reload() 與 shutdown()。
 */
public final class FastLeafDecayManager {

    private static final int[][] CARDINAL_OFFSETS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private static final int[][] FULL_NEIGHBOR_OFFSETS = buildFullNeighborOffsets();
    private static final int DISTANCE_RETRY_DELAY_TICKS = 20;
    private static final int MAX_DISTANCE_RETRIES = 5;
    private static final int PERSISTENT_SAPLING_LOG_CHECK_RADIUS = 4;

    private final SFUtilityBridge plugin;
    private volatile FastLeafDecayConfig config;
    private volatile Predicate<Block> canDecayInRegion = block -> true;

    private final Set<LeafCoord> queuedCoords = new HashSet<>();
    private final Map<Long, List<LeafCoord>> scheduledBuckets = new HashMap<>();
    private final ArrayDeque<LeafCoord> readyQueue = new ArrayDeque<>();
    private final Map<LeafCoord, Integer> retryCounts = new HashMap<>();
    private final Map<LeafCoord, Integer> leafTreeIds = new HashMap<>();
    private final Map<Integer, Integer> treePendingCounts = new HashMap<>();
    private final Map<Integer, Integer> treeSaplingDrops = new HashMap<>();
    private int nextTreeId = 1;
    private volatile double slimefunSaplingDropChance;
    private volatile int slimefunMaxSaplingsPerTree;

    private BukkitTask tickTask;
    private long currentTick = 0L;

    public FastLeafDecayManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.config = FastLeafDecayConfig.fromConfig(plugin.getConfig());
        this.slimefunSaplingDropChance = loadSlimefunSaplingDropChance();
        this.slimefunMaxSaplingsPerTree = loadSlimefunMaxSaplingsPerTree();
    }

    /**
     * 供未來領地模組掛載保護檢查（回傳 false 時跳過腐爛）。
     */
    public void setRegionDecayChecker(Predicate<Block> checker) {
        this.canDecayInRegion = Objects.requireNonNull(checker, "checker");
    }

    public void reload() {
        FastLeafDecayConfig newConfig = FastLeafDecayConfig.fromConfig(plugin.getConfig());
        this.config = newConfig;
        this.slimefunSaplingDropChance = loadSlimefunSaplingDropChance();
        this.slimefunMaxSaplingsPerTree = loadSlimefunMaxSaplingsPerTree();
        if (!newConfig.enabled()) {
            shutdown();
        }
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        scheduledBuckets.clear();
        readyQueue.clear();
        queuedCoords.clear();
        retryCounts.clear();
        leafTreeIds.clear();
        treePendingCounts.clear();
        treeSaplingDrops.clear();
        currentTick = 0L;
    }

    private double loadSlimefunSaplingDropChance() {
        return Math.clamp(
                plugin.getConfig().getDouble("fast-leaf-decay.slimefun-sapling-drop-chance", 0.04),
                0.0,
                1.0
        );
    }

    private int loadSlimefunMaxSaplingsPerTree() {
        return Math.clamp(
                plugin.getConfig().getInt("fast-leaf-decay.slimefun-max-saplings-per-tree", 4),
                0,
                64
        );
    }

    /**
     * 由 TreeChopManager 在整棵樹原木移除完成時呼叫（傳入實際移除的原木 Block 集合）。
     */
    public void onTreeFelled(World world, Collection<Block> felledLogBlocks) {
        if (!config.enabled() || world == null || felledLogBlocks == null || felledLogBlocks.isEmpty()) {
            return;
        }
        List<IntPos> logPositions = new ArrayList<>(felledLogBlocks.size());
        for (Block block : felledLogBlocks) {
            if (block != null && world.equals(block.getWorld())) {
                logPositions.add(new IntPos(block.getX(), block.getY(), block.getZ()));
            }
        }
        if (!logPositions.isEmpty()) {
            collectAndScheduleFromLogs(world, logPositions);
        }
    }

    /**
     * Location 多載：若保存的是原木 Location 集合，可直接呼叫此方法。
     */
    public void onTreeFelledLocations(World world, Collection<Location> felledLogLocations) {
        if (!config.enabled() || world == null || felledLogLocations == null || felledLogLocations.isEmpty()) {
            return;
        }
        List<IntPos> logPositions = new ArrayList<>(felledLogLocations.size());
        for (Location loc : felledLogLocations) {
            if (loc != null && world.equals(loc.getWorld())) {
                logPositions.add(new IntPos(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
            }
        }
        if (!logPositions.isEmpty()) {
            collectAndScheduleFromLogs(world, logPositions);
        }
    }

    /**
     * 若呼叫端已收集好樹葉集合，可直接入列不重複 BFS。
     */
    public void enqueueLeaves(World world, Collection<Block> leafBlocks) {
        if (!config.enabled() || world == null || leafBlocks == null || leafBlocks.isEmpty()) {
            return;
        }
        UUID worldId = world.getUID();
        int maxLeaves = config.maxLeavesPerTree();
        List<LeafCoord> candidates = new ArrayList<>(Math.min(leafBlocks.size(), maxLeaves));

        for (Block block : leafBlocks) {
            if (candidates.size() >= maxLeaves) {
                break;
            }
            if (block == null || !world.equals(block.getWorld())) {
                continue;
            }
            if (!world.isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
                continue;
            }
            if (!isEligibleLeafCandidate(block)) {
                continue;
            }
            LeafCoord coord = new LeafCoord(worldId, block.getX(), block.getY(), block.getZ());
            if (queuedCoords.add(coord)) {
                candidates.add(coord);
            }
        }

        if (!candidates.isEmpty()) {
            scheduleCandidates(candidates);
        }
    }

    public int getPendingCount() {
        return queuedCoords.size();
    }

    private void collectAndScheduleFromLogs(World world, List<IntPos> logPositions) {
        FastLeafDecayConfig cfg = this.config;
        UUID worldId = world.getUID();
        int maxDepth = cfg.searchDepth();
        int maxLeaves = cfg.maxLeavesPerTree();
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();

        Set<IntPos> visited = new HashSet<>(logPositions.size() * 4);
        ArrayDeque<BfsNode> queue = new ArrayDeque<>(logPositions.size() * 2);
        List<LeafCoord> candidates = new ArrayList<>();

        for (IntPos pos : logPositions) {
            if (visited.add(pos)) {
                queue.addLast(new BfsNode(pos.x(), pos.y(), pos.z(), 0));
            }
        }

        while (!queue.isEmpty() && candidates.size() < maxLeaves) {
            BfsNode current = queue.pollFirst();
            int nextDepth = current.depth() + 1;
            if (nextDepth > maxDepth) {
                continue;
            }

            // 從倒下原木出發的第一層使用 26 鄰格（補捉斜角樹冠）；後續樹葉擴散沿用 6 面以對齊原版距離傳播
            int[][] offsets = (current.depth() == 0) ? FULL_NEIGHBOR_OFFSETS : CARDINAL_OFFSETS;
            for (int[] offset : offsets) {
                int nx = current.x() + offset[0];
                int ny = current.y() + offset[1];
                int nz = current.z() + offset[2];

                if (ny < minY || ny >= maxY) {
                    continue;
                }

                IntPos nextPos = new IntPos(nx, ny, nz);
                if (!visited.add(nextPos)) {
                    continue;
                }

                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                    continue;
                }

                Block block = world.getBlockAt(nx, ny, nz);
                if (!isEligibleLeafCandidate(block)) {
                    continue;
                }

                LeafCoord coord = new LeafCoord(worldId, nx, ny, nz);
                if (queuedCoords.add(coord)) {
                    candidates.add(coord);
                    if (candidates.size() >= maxLeaves) {
                        break;
                    }
                }

                queue.addLast(new BfsNode(nx, ny, nz, nextDepth));
            }
        }

        if (!candidates.isEmpty()) {
            scheduleCandidates(candidates);
        }
    }

    private boolean isEligibleLeafCandidate(Block block) {
        if (!Tag.LEAVES.isTagged(block.getType())) {
            return false;
        }
        if (!(block.getBlockData() instanceof Leaves leaves)) {
            return false;
        }
        SlimefunItem sfItem = getSlimefunBlock(block);
        if (sfItem != null) {
            if (!isDecayableSlimefunLeaf(sfItem)) {
                return false;
            }
            // 原生 Slimefun 樹苗樹葉可能帶 persistent=true，改於執行腐爛時檢查附近是否已無原木
            return !leaves.isPersistent() || isSaplingTaggedSlimefunLeaf(sfItem);
        }
        return !leaves.isPersistent();
    }

    private boolean isDecayableSlimefunLeaf(SlimefunItem sfItem) {
        if (sfItem == null) {
            return false;
        }
        ItemStack item = sfItem.getItem();
        boolean isSaplingMat = item != null && Tag.SAPLINGS.isTagged(item.getType());
        return isDecayableSlimefunLeafId(sfItem.getId(), isSaplingMat);
    }

    private boolean isSaplingTaggedSlimefunLeaf(SlimefunItem sfItem) {
        if (sfItem == null) {
            return false;
        }
        ItemStack item = sfItem.getItem();
        boolean isSaplingMat = item != null && Tag.SAPLINGS.isTagged(item.getType());
        return isSaplingTaggedSlimefunLeafId(sfItem.getId(), isSaplingMat);
    }

    static boolean isDecayableSlimefunLeafId(String sfId, boolean isSaplingMaterial) {
        if (isSaplingMaterial) {
            return true;
        }
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        String upper = sfId.toUpperCase(Locale.ROOT);
        return upper.endsWith("_SAPLING")
                || upper.endsWith("_LEAVES")
                || upper.endsWith("_LEAF")
                || upper.endsWith("_BUSH")
                || upper.endsWith("_TREE");
    }

    static boolean isSaplingTaggedSlimefunLeafId(String sfId, boolean isSaplingMaterial) {
        if (isSaplingMaterial) {
            return true;
        }
        if (sfId == null || sfId.isBlank()) {
            return false;
        }
        return sfId.toUpperCase(Locale.ROOT).endsWith("_SAPLING");
    }

    static boolean shouldRetryDistance(int distance, int currentRetries, int maxRetries) {
        return distance < 7 && currentRetries < maxRetries;
    }

    static int[][] getFullNeighborOffsets() {
        return FULL_NEIGHBOR_OFFSETS;
    }

    private static int[][] buildFullNeighborOffsets() {
        int[][] offsets = new int[26][3];
        int idx = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    offsets[idx][0] = dx;
                    offsets[idx][1] = dy;
                    offsets[idx][2] = dz;
                    idx++;
                }
            }
        }
        return offsets;
    }

    private boolean hasNearbyLog(Block center, int radius) {
        World world = center.getWorld();
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                int y = cy + dy;
                if (y < minY || y >= maxY) {
                    continue;
                }
                for (int dz = -radius; dz <= radius; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                        continue;
                    }
                    if (Tag.LOGS.isTagged(world.getBlockAt(x, y, z).getType())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private SlimefunItem getSlimefunBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return null;
        }
        return BlockStorage.check(block);
    }

    private void scheduleCandidates(List<LeafCoord> candidates) {
        FastLeafDecayConfig cfg = this.config;
        Collections.shuffle(candidates, ThreadLocalRandom.current());

        int minDelay = cfg.minDelayTicks();
        int maxDelay = cfg.maxDelayTicks();
        int span = (maxDelay - minDelay) + 1;
        ThreadLocalRandom random = ThreadLocalRandom.current();

        int treeId = nextTreeId++;
        treePendingCounts.put(treeId, candidates.size());
        treeSaplingDrops.put(treeId, 0);
        for (LeafCoord coord : candidates) {
            leafTreeIds.put(coord, treeId);
            long targetTick = currentTick + minDelay + random.nextInt(span);
            scheduledBuckets.computeIfAbsent(targetTick, ignored -> new ArrayList<>()).add(coord);
        }

        ensureTaskRunning();
    }

    private void ensureTaskRunning() {
        if (tickTask != null) {
            return;
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void tick() {
        currentTick++;

        List<LeafCoord> dueLeaves = scheduledBuckets.remove(currentTick);
        if (dueLeaves != null) {
            readyQueue.addAll(dueLeaves);
        }

        int processed = 0;
        int limit = config.maxLeavesPerTick();
        while (processed < limit && !readyQueue.isEmpty()) {
            LeafCoord coord = readyQueue.pollFirst();
            queuedCoords.remove(coord);
            processLeafDecay(coord);
            processed++;
        }

        if (scheduledBuckets.isEmpty() && readyQueue.isEmpty()) {
            if (tickTask != null) {
                tickTask.cancel();
                tickTask = null;
            }
            currentTick = 0L;
        }
    }

    private void scheduleRetry(LeafCoord coord, int nextRetry) {
        retryCounts.put(coord, nextRetry);
        if (queuedCoords.add(coord)) {
            long targetTick = currentTick + DISTANCE_RETRY_DELAY_TICKS;
            scheduledBuckets.computeIfAbsent(targetTick, ignored -> new ArrayList<>()).add(coord);
        }
    }

    private void releaseLeafTracking(LeafCoord coord) {
        retryCounts.remove(coord);
        Integer treeId = leafTreeIds.remove(coord);
        if (treeId == null) {
            return;
        }
        int remaining = treePendingCounts.getOrDefault(treeId, 1) - 1;
        if (remaining <= 0) {
            treePendingCounts.remove(treeId);
            treeSaplingDrops.remove(treeId);
        } else {
            treePendingCounts.put(treeId, remaining);
        }
    }

    static boolean canDropAnotherSapling(int droppedSoFar, int maxPerTree) {
        return maxPerTree > 0 && droppedSoFar < maxPerTree;
    }

    private void processLeafDecay(LeafCoord coord) {
        World world = Bukkit.getWorld(coord.worldId());
        if (world == null) {
            releaseLeafTracking(coord);
            return;
        }
        if (!world.isChunkLoaded(coord.x() >> 4, coord.z() >> 4)) {
            releaseLeafTracking(coord);
            return;
        }

        Block block = world.getBlockAt(coord.x(), coord.y(), coord.z());
        if (!Tag.LEAVES.isTagged(block.getType())) {
            releaseLeafTracking(coord);
            return;
        }
        if (!(block.getBlockData() instanceof Leaves leaves)) {
            releaseLeafTracking(coord);
            return;
        }

        SlimefunItem sfItem = getSlimefunBlock(block);
        if (sfItem != null && !isDecayableSlimefunLeaf(sfItem)) {
            releaseLeafTracking(coord);
            return;
        }

        if (leaves.isPersistent()) {
            // 僅對 Slimefun 樹苗樹葉（如 ExoticGarden 果樹）於周圍無原木時放行腐爛；保留玩家手放樹葉
            if (sfItem == null || !isSaplingTaggedSlimefunLeaf(sfItem)
                    || hasNearbyLog(block, PERSISTENT_SAPLING_LOG_CHECK_RADIUS)) {
                releaseLeafTracking(coord);
                return;
            }
        } else if (leaves.getDistance() < 7) {
            int retries = retryCounts.getOrDefault(coord, 0);
            if (shouldRetryDistance(leaves.getDistance(), retries, MAX_DISTANCE_RETRIES)) {
                scheduleRetry(coord, retries + 1);
                return;
            }
            releaseLeafTracking(coord);
            return;
        }

        Integer treeId = leafTreeIds.get(coord);
        releaseLeafTracking(coord);
        if (!canDecayInRegion.test(block)) {
            return;
        }

        LeavesDecayEvent event = new LeavesDecayEvent(block);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        // 事件返回後重新確認方塊與 BlockStorage 狀態（避免 ExoticGarden 已在事件中處理後又重複掉落樹苗）
        if (!Tag.LEAVES.isTagged(block.getType())) {
            return;
        }
        SlimefunItem postEventSf = getSlimefunBlock(block);
        if (postEventSf != null) {
            if (config.playBreakEffect()) {
                world.playEffect(block.getLocation(), Effect.STEP_SOUND, block.getType());
            }
            BlockStorage.clearBlockInfo(block);
            block.setType(Material.AIR);

            int dropped = (treeId != null) ? treeSaplingDrops.getOrDefault(treeId, 0) : 0;
            if (isSaplingTaggedSlimefunLeaf(postEventSf)
                    && postEventSf.getItem() != null
                    && slimefunSaplingDropChance > 0.0
                    && canDropAnotherSapling(dropped, slimefunMaxSaplingsPerTree)
                    && ThreadLocalRandom.current().nextDouble() < slimefunSaplingDropChance) {
                if (treeId != null && treePendingCounts.containsKey(treeId)) {
                    treeSaplingDrops.put(treeId, dropped + 1);
                }
                ItemStack saplingDrop = postEventSf.getItem().clone();
                saplingDrop.setAmount(1);
                world.dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), saplingDrop);
            }
            return;
        }
        if (sfItem != null) {
            // 事件前有 Slimefun 資料、事件後已被其他外掛清除但方塊仍在 → 清除方塊避免浮空，不再二次掉落
            if (config.playBreakEffect()) {
                world.playEffect(block.getLocation(), Effect.STEP_SOUND, block.getType());
            }
            block.setType(Material.AIR);
            return;
        }

        if (config.playBreakEffect()) {
            block.breakNaturally(true);
        } else {
            block.breakNaturally();
        }
    }

    private record LeafCoord(UUID worldId, int x, int y, int z) {}

    private record IntPos(int x, int y, int z) {}

    private record BfsNode(int x, int y, int z, int depth) {}
}