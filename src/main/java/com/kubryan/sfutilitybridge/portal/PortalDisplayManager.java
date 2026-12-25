package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.portal.PortalModels.BlockPos;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 科技傳送門門面視覺管理器（純 Paper 26.3 原生 {@link BlockDisplay}）：
 * <ul>
 *     <li>門洞實體方塊永遠維持 {@code AIR}，改由每格 1 個壓薄至 {@code 0.25} 格的染色玻璃 {@link BlockDisplay} 渲染。</li>
 *     <li>套用 {@code Display.Brightness(15, 15)} 夜間自發光、{@code persistent = false} 避免殘留幽靈實體。</li>
 *     <li>大型門洞（如 {@code 15×15 = 225} 格）自動分批生成（每 tick 最多 {@value #MAX_SPAWNS_PER_TICK} 個）防止卡頓。</li>
 *     <li>支援 16 色雙端即時原位換色，以及對基岩版玩家自動降密的邊框 {@code DUST} 環境粒子。</li>
 * </ul>
 */
public final class PortalDisplayManager implements Listener {

    public static final String PDC_DISPLAY_KEY = "sfu_portal_display";
    private static final float MEMBRANE_THICKNESS = 0.25f;
    private static final float MEMBRANE_OFFSET = (1.0f - MEMBRANE_THICKNESS) * 0.5f;
    private static final int MAX_SPAWNS_PER_TICK = 75;
    private static final int MAX_BORDER_PARTICLES_PER_NODE = 12;

    private final SFUtilityBridge plugin;
    private final PortalModule module;
    private final NamespacedKey displayPdcKey;

    /** nodeId -> 目前已生成的 BlockDisplay UUID 清單 */
    private final Map<String, List<UUID>> displaysByNodeId = new ConcurrentHashMap<>();
    /** 分批生成佇列（避免 15x15 同時生成 225 個實體造成主執行緒尖峰） */
    private final List<PendingSpawn> pendingSpawns = Collections.synchronizedList(new ArrayList<>());

    private BukkitTask batchSpawnTask;
    private BukkitTask particleTask;

    private record PendingSpawn(String nodeId, String worldName, PortalAxis axis, BlockPos pos, BlockData blockData) {
    }

    public PortalDisplayManager(SFUtilityBridge plugin, PortalModule module) {
        this.plugin = plugin;
        this.module = module;
        this.displayPdcKey = new NamespacedKey(plugin, PDC_DISPLAY_KEY);
    }

    public void start() {
        stopTasks();
        pendingSpawns.clear();
        clearAllDisplays();
        purgeOrphanedDisplaysInLoadedChunks();
        rebuildAllLoadedReadyNodes();

        this.batchSpawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::processSpawnQueue, 1L, 1L);
        this.particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAmbientParticles, 20L, 15L);
    }

    public void shutdown() {
        stopTasks();
        pendingSpawns.clear();
        clearAllDisplays();
        purgeOrphanedDisplaysInLoadedChunks();
    }

    private void stopTasks() {
        if (batchSpawnTask != null) {
            batchSpawnTask.cancel();
            batchSpawnTask = null;
        }
        if (particleTask != null) {
            particleTask.cancel();
            particleTask = null;
        }
    }

    /**
     * 同步單一節點的門面狀態：僅當該節點已綁定頻率且達 {@code 2/2} 就緒時才亮起壓薄門膜。
     */
    public void syncNodeDisplay(PortalNode node) {
        if (node == null) {
            return;
        }
        if (!module.isEnabled() || !node.isBound()) {
            removeNodeDisplays(node.id());
            return;
        }
        PortalRepository repo = module.getRepository();
        Optional<PortalFrequency> freqOpt = repo.getFrequency(node.frequencyId());
        List<PortalNode> pairedNodes = repo.getNodesByFrequency(node.frequencyId());
        if (freqOpt.isEmpty() || pairedNodes.size() < PortalModels.MAX_NODES_PER_FREQUENCY) {
            removeNodeDisplays(node.id());
            return;
        }

        World world = Bukkit.getWorld(node.world());
        if (world == null || !world.isChunkLoaded(node.x() >> 4, node.z() >> 4)) {
            removeNodeDisplays(node.id());
            return;
        }

        PortalFrameBounds bounds = module.resolveOrCacheBounds(node).orElse(null);
        if (bounds == null) {
            removeNodeDisplays(node.id());
            return;
        }

        // 先清除舊門膜與排隊任務再依最新尺寸與顏色分批建立
        removeNodeDisplays(node.id());
        BlockData blockData = freqOpt.get().color().getStainedGlass().createBlockData();
        List<BlockPos> coords = bounds.getInnerBlockCoords();
        List<PendingSpawn> batch = new ArrayList<>(coords.size());
        for (BlockPos pos : coords) {
            batch.add(new PendingSpawn(node.id(), node.world(), bounds.axis(), pos, blockData));
        }
        pendingSpawns.addAll(batch);
    }

    /**
     * 同時同步某個頻率下所有節點的門膜（配對變更／刪除頻率後呼叫）。
     */
    public void syncFrequencyDisplays(String frequencyId) {
        if (frequencyId == null || frequencyId.isBlank()) {
            return;
        }
        for (PortalNode node : module.getRepository().getNodesByFrequency(frequencyId)) {
            syncNodeDisplay(node);
        }
    }

    /**
     * 即時原位更換 16 色：不重新生成實體，直接更新已載入門面 {@link BlockDisplay#setBlock}。
     */
    public void updateColorForFrequency(String frequencyId, PortalColor newColor) {
        if (frequencyId == null || newColor == null) {
            return;
        }
        BlockData newData = newColor.getStainedGlass().createBlockData();
        for (PortalNode node : module.getRepository().getNodesByFrequency(frequencyId)) {
            List<UUID> uuids = displaysByNodeId.get(node.id());
            if (uuids != null && !uuids.isEmpty()) {
                for (UUID uuid : uuids) {
                    Entity entity = Bukkit.getEntity(uuid);
                    if (entity instanceof BlockDisplay bd && bd.isValid()) {
                        bd.setBlock(newData);
                    }
                }
            }
            // 若尚有排隊中的 PendingSpawn 也同步替換 BlockData
            synchronized (pendingSpawns) {
                for (int i = 0; i < pendingSpawns.size(); i++) {
                    PendingSpawn ps = pendingSpawns.get(i);
                    if (ps.nodeId().equals(node.id())) {
                        pendingSpawns.set(i, new PendingSpawn(ps.nodeId(), ps.worldName(), ps.axis(), ps.pos(), newData));
                    }
                }
            }
        }
    }

    public void removeNodeDisplays(String nodeId) {
        if (nodeId == null) {
            return;
        }
        synchronized (pendingSpawns) {
            pendingSpawns.removeIf(ps -> ps.nodeId().equals(nodeId));
        }
        List<UUID> uuids = displaysByNodeId.remove(nodeId);
        if (uuids == null) {
            return;
        }
        for (UUID uuid : uuids) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
    }

    public void clearAllDisplays() {
        for (List<UUID> uuids : displaysByNodeId.values()) {
            for (UUID uuid : uuids) {
                Entity entity = Bukkit.getEntity(uuid);
                if (entity != null && entity.isValid()) {
                    entity.remove();
                }
            }
        }
        displaysByNodeId.clear();
    }

    public void rebuildAllLoadedReadyNodes() {
        if (!module.isEnabled()) {
            return;
        }
        for (PortalNode node : module.getRepository().getAllNodes()) {
            if (!node.isBound()) {
                continue;
            }
            World world = Bukkit.getWorld(node.world());
            if (world != null && world.isChunkLoaded(node.x() >> 4, node.z() >> 4)) {
                syncNodeDisplay(node);
            }
        }
    }

    public void purgeOrphanedDisplaysInLoadedChunks() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(BlockDisplay.class)) {
                if (entity.getPersistentDataContainer().has(displayPdcKey, PersistentDataType.STRING)) {
                    entity.remove();
                }
            }
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!module.isEnabled()) {
            return;
        }
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();

        // 清理任何意外殘留於此區塊的標記實體
        for (Entity entity : chunk.getEntities()) {
            if (entity instanceof BlockDisplay
                    && entity.getPersistentDataContainer().has(displayPdcKey, PersistentDataType.STRING)) {
                entity.remove();
            }
        }

        // 重建核心位於此區塊內且處於 2/2 就緒狀態的門膜
        for (PortalNode node : module.getRepository().getAllNodes()) {
            if (worldName.equals(node.world()) && (node.x() >> 4) == cx && (node.z() >> 4) == cz) {
                if (node.isBound() && module.getRepository().getNodesByFrequency(node.frequencyId()).size() >= PortalModels.MAX_NODES_PER_FREQUENCY) {
                    syncNodeDisplay(node);
                }
            }
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (PortalNode node : module.getRepository().getAllNodes()) {
            if (worldName.equals(node.world()) && (node.x() >> 4) == cx && (node.z() >> 4) == cz) {
                removeNodeDisplays(node.id());
            }
        }
    }

    private void processSpawnQueue() {
        if (pendingSpawns.isEmpty() || !module.isEnabled()) {
            return;
        }
        int spawned = 0;
        List<PendingSpawn> toSpawn = new ArrayList<>(MAX_SPAWNS_PER_TICK);
        synchronized (pendingSpawns) {
            Iterator<PendingSpawn> it = pendingSpawns.iterator();
            while (it.hasNext() && spawned < MAX_SPAWNS_PER_TICK) {
                toSpawn.add(it.next());
                it.remove();
                spawned++;
            }
        }

        for (PendingSpawn req : toSpawn) {
            // 若節點在排隊期間已拆除或解除綁定則略過
            Optional<PortalNode> nodeOpt = module.getRepository().getNodeById(req.nodeId());
            if (nodeOpt.isEmpty() || !nodeOpt.get().isBound()) {
                continue;
            }
            World world = Bukkit.getWorld(req.worldName());
            if (world == null || !world.isChunkLoaded(req.pos().x() >> 4, req.pos().z() >> 4)) {
                continue;
            }
            Location spawnLoc = new Location(world, req.pos().x(), req.pos().y(), req.pos().z());
            Transformation transformation = buildTransformation(req.axis());
            BlockDisplay display = world.spawn(spawnLoc, BlockDisplay.class, bd -> {
                bd.setBlock(req.blockData());
                bd.setTransformation(transformation);
                bd.setBrightness(new Display.Brightness(15, 15));
                bd.setPersistent(false);
                bd.setShadowRadius(0.0f);
                bd.setShadowStrength(0.0f);
                bd.getPersistentDataContainer().set(displayPdcKey, PersistentDataType.STRING, req.nodeId());
            });
            displaysByNodeId.computeIfAbsent(req.nodeId(), k -> Collections.synchronizedList(new ArrayList<>()))
                    .add(display.getUniqueId());
        }
    }

    private static Transformation buildTransformation(PortalAxis axis) {
        Vector3f translation;
        Vector3f scale;
        if (axis == PortalAxis.X) {
            // 門面沿 X-Y 展開，法線為 Z 軸 → 僅壓薄 Z 軸至 0.25 格並置中，避免基岩版貼圖拉伸
            translation = new Vector3f(0.0f, 0.0f, MEMBRANE_OFFSET);
            scale = new Vector3f(1.0f, 1.0f, MEMBRANE_THICKNESS);
        } else {
            // 門面沿 Z-Y 展開，法線為 X 軸 → 僅壓薄 X 軸至 0.25 格並置中
            translation = new Vector3f(MEMBRANE_OFFSET, 0.0f, 0.0f);
            scale = new Vector3f(MEMBRANE_THICKNESS, 1.0f, 1.0f);
        }
        return new Transformation(translation, new AxisAngle4f(), scale, new AxisAngle4f());
    }

    private void tickAmbientParticles() {
        if (!module.isEnabled() || displaysByNodeId.isEmpty()) {
            return;
        }
        PortalConfig cfg = module.getConfig();
        double bedrockScale = cfg.getBedrockParticleScale();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (Map.Entry<String, List<UUID>> entry : displaysByNodeId.entrySet()) {
            String nodeId = entry.getKey();
            Optional<PortalNode> nodeOpt = module.getRepository().getNodeById(nodeId);
            if (nodeOpt.isEmpty() || !nodeOpt.get().isBound()) {
                continue;
            }
            PortalNode node = nodeOpt.get();
            Optional<PortalFrequency> freqOpt = module.getRepository().getFrequency(node.frequencyId());
            Optional<PortalFrameBounds> boundsOpt = module.getCachedBounds(nodeId);
            if (freqOpt.isEmpty() || boundsOpt.isEmpty()) {
                continue;
            }
            World world = Bukkit.getWorld(node.world());
            if (world == null || !world.isChunkLoaded(node.x() >> 4, node.z() >> 4)) {
                continue;
            }

            // 檢查附近是否有玩家，無人則不浪費粒子封包
            Location center = boundsCenter(world, boundsOpt.get());
            List<Player> nearby = new ArrayList<>();
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(center) <= 32.0 * 32.0) {
                    nearby.add(p);
                }
            }
            if (nearby.isEmpty()) {
                continue;
            }

            PortalFrameBounds b = boundsOpt.get();
            int perimeter = 2 * (b.innerWidth() + b.innerHeight());
            int count = Math.min(MAX_BORDER_PARTICLES_PER_NODE, Math.max(4, perimeter / 2));
            Particle.DustOptions dust = new Particle.DustOptions(freqOpt.get().color().getDustColor(), 0.9f);

            for (int i = 0; i < count; i++) {
                double px;
                double py;
                double pz;
                boolean horizontal = rng.nextBoolean();
                if (horizontal) {
                    double a = b.innerMinAxis() + rng.nextDouble() * b.innerWidth();
                    py = rng.nextBoolean() ? (b.innerMinY() + 0.15) : (b.innerMaxY() + 0.85);
                    px = (b.axis() == PortalAxis.X) ? a : (b.fixedNormal() + 0.5);
                    pz = (b.axis() == PortalAxis.X) ? (b.fixedNormal() + 0.5) : a;
                } else {
                    double a = rng.nextBoolean() ? (b.innerMinAxis() + 0.15) : (b.innerMaxAxis() + 0.85);
                    py = b.innerMinY() + rng.nextDouble() * b.innerHeight();
                    px = (b.axis() == PortalAxis.X) ? a : (b.fixedNormal() + 0.5);
                    pz = (b.axis() == PortalAxis.X) ? (b.fixedNormal() + 0.5) : a;
                }

                for (Player viewer : nearby) {
                    if (InputValidator.isBedrockPlayer(viewer) && rng.nextDouble() > bedrockScale) {
                        continue;
                    }
                    viewer.spawnParticle(Particle.DUST, px, py, pz, 1, 0.05, 0.05, 0.05, 0.0, dust);
                }
            }
        }
    }

    private static Location boundsCenter(World world, PortalFrameBounds b) {
        double midAxis = (b.innerMinAxis() + b.innerMaxAxis() + 1) * 0.5;
        double midY = (b.innerMinY() + b.innerMaxY() + 1) * 0.5;
        if (b.axis() == PortalAxis.X) {
            return new Location(world, midAxis, midY, b.fixedNormal() + 0.5);
        }
        return new Location(world, b.fixedNormal() + 0.5, midY, midAxis);
    }

    public int getActiveDisplayCount() {
        int total = 0;
        for (List<UUID> list : displaysByNodeId.values()) {
            total += list.size();
        }
        return total;
    }
}
