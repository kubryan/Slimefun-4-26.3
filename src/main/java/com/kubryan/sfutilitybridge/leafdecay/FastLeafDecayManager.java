package com.kubryan.sfutilitybridge.leafdecay;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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
    /** 標記為 Slimefun／ExoticGarden 結構果樹的 treeId（允許其連通的 persistent=true 樹冠樹葉在無原木時正常凋零） */
    private final Set<Integer> slimefunTreeIds = new HashSet<>();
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
        slimefunTreeIds.clear();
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

    /**
     * 玩家手動單格砍掉黏液科技／ExoticGarden 果樹最後一截原木（例如蹲下砍樹或使用伐木斧未觸發連鎖砍樹）時呼叫：
     * 若相鄰偵測到 Slimefun 果樹樹葉且附近已無原木，將整冠樹葉排入快速凋零，徹底避免浮空樹葉與浮空果實頭顱。
     */
    public void onManualLogBroken(Block brokenLog) {
        if (!config.enabled() || brokenLog == null) {
            return;
        }
        World world = brokenLog.getWorld();
        if (world == null) {
            return;
        }
        // 先確認 26 鄰格內是否接觸任何 Slimefun 果樹樹葉
        boolean touchesSfLeaf = false;
        for (int[] off : FULL_NEIGHBOR_OFFSETS) {
            int nx = brokenLog.getX() + off[0];
            int ny = brokenLog.getY() + off[1];
            int nz = brokenLog.getZ() + off[2];
            if (ny < world.getMinHeight() || ny >= world.getMaxHeight()) continue;
            if (!world.isChunkLoaded(nx >> 4, nz >> 4)) continue;
            if (isSlimefunTreeLeafBlock(world.getBlockAt(nx, ny, nz))) {
                touchesSfLeaf = true;
                break;
            }
        }
        if (!touchesSfLeaf) {
            return;
        }
        // 等 1 tick 確認原本方塊已變 AIR 且周圍無殘餘原木後再排程整冠樹葉
        Location loc = brokenLog.getLocation().clone();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!config.enabled()) return;
            Block check = loc.getBlock();
            if (!hasNearbyLog(check, 2)) {
                collectAndScheduleFromLogs(world, List.of(new IntPos(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ())));
            }
        }, 1L);
    }

    /**
     * 判斷某方塊是否為 Slimefun／ExoticGarden 果樹的可凋零樹葉方塊。
     */
    public boolean isSlimefunTreeLeafBlock(Block block) {
        if (block == null || !Tag.LEAVES.isTagged(block.getType())) {
            return false;
        }
        SlimefunItem sf = getSlimefunBlock(block);
        return sf != null && isDecayableSlimefunLeaf(sf);
    }

    /**
     * 判斷某方塊是否為懸掛於樹葉下方的 Slimefun／ExoticGarden 果實頭顱。
     */
    public static boolean isHangingSlimefunFruitMaterial(Material type) {
        return type == Material.PLAYER_HEAD || type == Material.PLAYER_WALL_HEAD;
    }

    private void collectAndScheduleFromLogs(World world, List<IntPos> logPositions) {
        FastLeafDecayConfig cfg = this.config;
        UUID worldId = world.getUID();
        int maxDepth = cfg.searchDepth();
        int maxLeaves = cfg.maxLeavesPerTree();
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();

        // 預掃描倒下原木 26 鄰格與半徑 2 格是否帶有 Slimefun／ExoticGarden 樹葉標記
        boolean isSlimefunSchematicTree = detectSlimefunTreeAroundLogs(world, logPositions);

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
                if (!isEligibleLeafCandidate(block, isSlimefunSchematicTree)) {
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
            scheduleCandidates(candidates, isSlimefunSchematicTree);
        }
    }

    private boolean detectSlimefunTreeAroundLogs(World world, List<IntPos> logPositions) {
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight();
        int sfDirect = 0;
        int vanillaDirect = 0;
        Set<IntPos> seen = new HashSet<>();
        for (IntPos pos : logPositions) {
            for (int[] off : FULL_NEIGHBOR_OFFSETS) {
                int nx = pos.x() + off[0];
                int ny = pos.y() + off[1];
                int nz = pos.z() + off[2];
                if (ny < minY || ny >= maxY) continue;
                if (!seen.add(new IntPos(nx, ny, nz))) continue;
                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) continue;
                Block nb = world.getBlockAt(nx, ny, nz);
                if (!Tag.LEAVES.isTagged(nb.getType())) continue;
                if (hasNearbyLog(nb, 1)) continue;
                if (isSlimefunTreeLeafBlock(nb)) {
                    sfDirect++;
                } else if (nb.getBlockData() instanceof Leaves ld && !ld.isPersistent()) {
                    vanillaDirect++;
                }
            }
        }
        return sfDirect > 0 && sfDirect > vanillaDirect;
    }

    private boolean isEligibleLeafCandidate(Block block) {
        return isEligibleLeafCandidate(block, false);
    }

    private boolean isEligibleLeafCandidate(Block block, boolean allowPersistentForSlimefunTree) {
        if (!Tag.LEAVES.isTagged(block.getType())) {
            return false;
        }
        if (!(block.getBlockData() instanceof Leaves leaves)) {
            return false;
        }
        SlimefunItem sfItem = getSlimefunBlock(block);
        if (sfItem != null) {
            // 原版樹快速凋零絕不誤蝕相鄰的 Slimefun／ExoticGarden 果樹樹葉
            return allowPersistentForSlimefunTree && isDecayableSlimefunLeaf(sfItem);
        }
        return !leaves.isPersistent() || allowPersistentForSlimefunTree;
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
        scheduleCandidates(candidates, false);
    }

    private void scheduleCandidates(List<LeafCoord> candidates, boolean isSlimefunTree) {
        FastLeafDecayConfig cfg = this.config;
        Collections.shuffle(candidates, ThreadLocalRandom.current());

        int minDelay = cfg.minDelayTicks();
        int maxDelay = cfg.maxDelayTicks();
        int span = (maxDelay - minDelay) + 1;
        ThreadLocalRandom random = ThreadLocalRandom.current();

        int treeId = nextTreeId++;
        treePendingCounts.put(treeId, candidates.size());
        treeSaplingDrops.put(treeId, 0);
        if (isSlimefunTree) {
            slimefunTreeIds.add(treeId);
        }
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
            slimefunTreeIds.remove(treeId);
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

        Integer treeId = leafTreeIds.get(coord);
        boolean isSlimefunTree = (treeId != null && slimefunTreeIds.contains(treeId));

        if (leaves.isPersistent()) {
            // 僅對 Slimefun／ExoticGarden 果樹（含同樹冠未掛 BlockStorage 的 persistent 樹葉）於周圍無原木時放行腐爛；
            // 普通原版建築／玩家手放樹葉仍維持 100% 保護！
            boolean allowedPersistent = (sfItem != null && isDecayableSlimefunLeaf(sfItem)) || isSlimefunTree;
            if (!allowedPersistent || hasNearbyLog(block, PERSISTENT_SAPLING_LOG_CHECK_RADIUS)) {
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

        // 先讀取目前已掉落樹苗數，再於結尾釋放追蹤（避免最後一片樹葉被 releaseLeafTracking 提前清零繞過上限）
        int droppedBefore = (treeId != null) ? treeSaplingDrops.getOrDefault(treeId, 0) : 0;

        if (!canDecayInRegion.test(block)) {
            releaseLeafTracking(coord);
            return;
        }

        LeavesDecayEvent event = new LeavesDecayEvent(block);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            releaseLeafTracking(coord);
            return;
        }

        // 若樹葉下方懸掛 ExoticGarden 果實頭顱（PLAYER_HEAD / PLAYER_WALL_HEAD），一併自然收穫並清除 BlockStorage 防浮空！
        dropHangingSlimefunFruitIfPresent(block);

        // 事件返回後重新確認方塊與 BlockStorage 狀態（避免 ExoticGarden 已在事件中處理後又重複掉落樹苗）
        if (!Tag.LEAVES.isTagged(block.getType())) {
            releaseLeafTracking(coord);
            return;
        }
        SlimefunItem postEventSf = getSlimefunBlock(block);
        if (postEventSf != null) {
            if (config.playBreakEffect()) {
                world.spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, block.getBlockData());
            }
            BlockStorage.clearBlockInfo(block);
            block.setType(Material.AIR);

            if (isSaplingTaggedSlimefunLeaf(postEventSf)
                    && postEventSf.getItem() != null
                    && slimefunSaplingDropChance > 0.0
                    && canDropAnotherSapling(droppedBefore, slimefunMaxSaplingsPerTree)
                    && ThreadLocalRandom.current().nextDouble() < slimefunSaplingDropChance) {
                if (treeId != null) {
                    treeSaplingDrops.put(treeId, droppedBefore + 1);
                }
                ItemStack saplingDrop = postEventSf.getItem().clone();
                saplingDrop.setAmount(1);
                world.dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), saplingDrop);
            }
            releaseLeafTracking(coord);
            return;
        }
        if (sfItem != null) {
            // 事件前有 Slimefun 資料、事件後已被其他外掛清除但方塊仍在 → 清除方塊避免浮空，不再二次掉落
            if (config.playBreakEffect()) {
                world.spawnParticle(Particle.BLOCK, block.getLocation().add(0.5, 0.5, 0.5), 8, 0.3, 0.3, 0.3, block.getBlockData());
            }
            block.setType(Material.AIR);
            releaseLeafTracking(coord);
            return;
        }

        if (config.playBreakEffect()) {
            block.breakNaturally(true);
        } else {
            block.breakNaturally();
        }
        releaseLeafTracking(coord);
    }

    /**
     * 純邏輯判定該 Slimefun 頭顱方塊是否屬於「樹葉正下方懸掛果實」（如 ExoticGarden 果實），
     * 嚴格排除所有 Slimefun 電容、貨運節點、通量收發器、區塊加載器、太陽能與具庫存／能源介面的機器！
     */
    public static boolean isHarvestableFruitDescriptor(
            String addonName,
            String className,
            String itemId,
            boolean hasBlockInventory,
            boolean isEnergyComponent
    ) {
        if (hasBlockInventory || isEnergyComponent) {
            return false;
        }
        if (itemId == null || itemId.isBlank()) {
            return false;
        }
        String upperId = itemId.toUpperCase(Locale.ROOT);
        if (upperId.startsWith("SFU_")) {
            return false;
        }
        if (addonName != null) {
            String lowerAddon = addonName.toLowerCase(Locale.ROOT);
            if (lowerAddon.equals("slimefun") || lowerAddon.equals("sfutilitybridge")) {
                return false;
            }
            if (lowerAddon.contains("exoticgarden") || lowerAddon.contains("garden") || lowerAddon.contains("fruit")) {
                return true;
            }
        }
        if (className != null) {
            String lowerClass = className.toLowerCase(Locale.ROOT);
            return lowerClass.contains("exoticgarden")
                    || lowerClass.contains(".fruit")
                    || lowerClass.contains("plant")
                    || lowerClass.contains("customfood");
        }
        return false;
    }

    public static boolean isHarvestableSlimefunFruit(Block below, SlimefunItem sfFruit) {
        if (below == null || sfFruit == null || sfFruit.getItem() == null) {
            return false;
        }
        if (!isHangingSlimefunFruitMaterial(below.getType())) {
            return false;
        }
        boolean hasInv = false;
        try {
            hasInv = BlockStorage.hasInventory(below);
        } catch (Throwable ignored) {
        }
        boolean isEnergy = sfFruit instanceof EnergyNetComponent;
        String addonName = (sfFruit.getAddon() != null) ? sfFruit.getAddon().getName() : null;
        return isHarvestableFruitDescriptor(addonName, sfFruit.getClass().getName(), sfFruit.getId(), hasInv, isEnergy);
    }

    private void dropHangingSlimefunFruitIfPresent(Block leafBlock) {
        Block below = leafBlock.getRelative(BlockFace.DOWN);
        if (!isHangingSlimefunFruitMaterial(below.getType())) {
            return;
        }
        if (!canDecayInRegion.test(below)) {
            return;
        }
        SlimefunItem sfFruit = getSlimefunBlock(below);
        if (!isHarvestableSlimefunFruit(below, sfFruit)) {
            return;
        }
        BlockStorage.clearBlockInfo(below);
        below.setType(Material.AIR);
        ItemStack drop = sfFruit.getItem().clone();
        drop.setAmount(1);
        below.getWorld().dropItemNaturally(below.getLocation().add(0.5, 0.5, 0.5), drop);
    }

    private record LeafCoord(UUID worldId, int x, int y, int z) {}

    private record IntPos(int x, int y, int z) {}

    private record BfsNode(int x, int y, int z, int depth) {}
}