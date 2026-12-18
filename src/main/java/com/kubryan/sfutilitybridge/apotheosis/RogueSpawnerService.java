package com.kubryan.sfutilitybridge.apotheosis;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkPopulateEvent;
import org.bukkit.loot.LootTables;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 野外流氓刷怪籠服務（Phase C-3）：
 * <ul>
 *     <li>監聽 {@link ChunkPopulateEvent}（可於設定開啟 {@link ChunkLoadEvent#isNewChunk()} 備案），以限流佇列每 tick 至多處理 1～2 區塊。</li>
 *     <li>僅於 {@code rogue-spawner.worlds} 白名單世界生成（預設僅主世界，排除 Galactifun 星球）。</li>
 *     <li>低機率於地下洞穴放置：流氓刷怪籠＋哭泣黑曜石外框＋下方原版地城戰利品箱（由 {@link InstancedLootService} 自動個人化）。</li>
 *     <li>流氓籠生怪帶 {@code sfu_rogue_spawner_mob} 標記，絕不轉為菁英怪。</li>
 * </ul>
 */
public final class RogueSpawnerService implements Listener {

    private record PendingChunk(UUID worldId, int cx, int cz) {
    }

    private static final EntityType[] ROGUE_MOBS = {
            EntityType.ZOMBIE,
            EntityType.SKELETON,
            EntityType.SPIDER,
            EntityType.CAVE_SPIDER,
            EntityType.CREEPER
    };

    private final SFUtilityBridge plugin;
    private final ApotheosisConfig config;
    private final NamespacedKey rogueSpawnerKey;
    private final NamespacedKey rogueMobKey;

    private final Queue<PendingChunk> pendingQueue = new ConcurrentLinkedQueue<>();
    private BukkitTask drainTask;

    public RogueSpawnerService(SFUtilityBridge plugin, ApotheosisConfig config) {
        this.plugin = plugin;
        this.config = config;
        this.rogueSpawnerKey = new NamespacedKey(plugin, "sfu_rogue_spawner");
        this.rogueMobKey = new NamespacedKey(plugin, "sfu_rogue_spawner_mob");
    }

    public void start() {
        stopDrainTask();
        drainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::drainQueue, 20L, 1L);
    }

    public void shutdown() {
        stopDrainTask();
        pendingQueue.clear();
    }

    private void stopDrainTask() {
        if (drainTask != null) {
            drainTask.cancel();
            drainTask = null;
        }
    }

    public boolean isRogueSpawnerMob(Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(rogueMobKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkPopulate(ChunkPopulateEvent event) {
        if (!config.isRogueSpawnersEnabled() || config.isRogueUseChunkLoadFallback()) {
            return;
        }
        enqueueIfEligible(event.getWorld(), event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!config.isRogueSpawnersEnabled() || !config.isRogueUseChunkLoadFallback() || !event.isNewChunk()) {
            return;
        }
        enqueueIfEligible(event.getWorld(), event.getChunk());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRogueSpawnerSpawn(SpawnerSpawnEvent event) {
        CreatureSpawner spawner = event.getSpawner();
        if (spawner == null) {
            return;
        }
        if (spawner.getPersistentDataContainer().has(rogueSpawnerKey, PersistentDataType.BYTE)) {
            event.getEntity().getPersistentDataContainer().set(rogueMobKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    private void enqueueIfEligible(World world, Chunk chunk) {
        if (world == null || chunk == null || !config.isRogueWorldAllowed(world.getName())) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() >= config.getRogueSpawnerChance()) {
            return;
        }
        if (pendingQueue.size() < 256) {
            pendingQueue.offer(new PendingChunk(world.getUID(), chunk.getX(), chunk.getZ()));
        }
    }

    private void drainQueue() {
        if (!config.isRogueSpawnersEnabled() || pendingQueue.isEmpty()) {
            return;
        }
        int budget = config.getRogueMaxChunksPerTick();
        for (int i = 0; i < budget; i++) {
            PendingChunk next = pendingQueue.poll();
            if (next == null) {
                break;
            }
            World world = Bukkit.getWorld(next.worldId());
            if (world == null || !world.isChunkLoaded(next.cx(), next.cz())) {
                continue;
            }
            tryPlaceRogueStructure(world.getChunkAt(next.cx(), next.cz()));
        }
    }

    private void tryPlaceRogueStructure(Chunk chunk) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int bx = (chunk.getX() << 4) + 4 + rng.nextInt(8);
        int bz = (chunk.getZ() << 4) + 4 + rng.nextInt(8);
        World world = chunk.getWorld();

        // 優先在地下洞穴高度（Y = -20 ~ 36）尋找「上方 2 格空氣、下方實心方塊」的位置
        for (int y = 36; y >= -20; y--) {
            Block floor = world.getBlockAt(bx, y - 1, bz);
            Block spawnerBlock = world.getBlockAt(bx, y, bz);
            Block above = world.getBlockAt(bx, y + 1, bz);
            if (floor.getType().isSolid() && floor.getType() != Material.BEDROCK
                    && spawnerBlock.getType().isAir() && above.getType().isAir()) {

                // 下方置入原版地城戰利品箱（交由 InstancedLootService 個人化）
                floor.setType(Material.CHEST, false);
                if (floor.getState() instanceof Chest chest) {
                    chest.setLootTable(LootTables.SIMPLE_DUNGEON.getLootTable());
                    chest.setSeed(rng.nextLong());
                    chest.update(true, false);
                }

                // 中央放置流氓刷怪籠
                spawnerBlock.setType(Material.SPAWNER, false);
                if (spawnerBlock.getState() instanceof CreatureSpawner spawner) {
                    EntityType mob = ROGUE_MOBS[rng.nextInt(ROGUE_MOBS.length)];
                    spawner.setSpawnedType(mob);
                    spawner.setMinSpawnDelay(160);
                    spawner.setMaxSpawnDelay(400);
                    spawner.setSpawnCount(3);
                    spawner.setMaxNearbyEntities(8);
                    spawner.getPersistentDataContainer().set(rogueSpawnerKey, PersistentDataType.BYTE, (byte) 1);
                    spawner.update(true, false);
                }

                // 四角放置哭泣黑曜石作為辨識地標
                int[][] offsets = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
                for (int[] off : offsets) {
                    Block pillar = world.getBlockAt(bx + off[0], y, bz + off[1]);
                    if (pillar.getType().isAir() || pillar.getType() == Material.CAVE_AIR) {
                        pillar.setType(Material.CRYING_OBSIDIAN, false);
                    }
                }
                return;
            }
        }
    }
}
