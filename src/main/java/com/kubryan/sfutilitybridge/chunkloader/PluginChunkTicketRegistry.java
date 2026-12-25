package com.kubryan.sfutilitybridge.chunkloader;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * 全插件共用引用計數型 {@code PluginChunkTicket} 註冊表：
 * <p>
 * Bukkit/Paper 的 {@code World#addPluginChunkTicket(cx, cz, plugin)} 以 {@code (Chunk, Plugin)} 為鍵而非引用計數。
 * 本註冊表統一協調 {@link ChunkLoaderManager} 與 {@code ChunkDestroyerManager} 等模組的區塊票據：
 * <ul>
 *     <li>同一區塊首個持有者申請時才呼叫 {@code addPluginChunkTicket}。</li>
 *     <li>所有持有者全數歸還後才呼叫 {@code removePluginChunkTicket}，杜絕不同模組互踢票據導致區塊意外卸載。</li>
 * </ul>
 */
public final class PluginChunkTicketRegistry {

    /** 可注入的底層票據執行介面（便於 JUnit 5 離線測試引用計數行為）。 */
    public interface TicketBackend {
        void addTicket(String worldName, int chunkX, int chunkZ);
        void removeTicket(String worldName, int chunkX, int chunkZ);
    }

    private final TicketBackend backend;
    /** worldName -> (packedChunkKey -> set of ownerKeys) */
    private final Map<String, Map<Long, Set<String>>> holders = new HashMap<>();

    public PluginChunkTicketRegistry(Plugin plugin) {
        this(new BukkitTicketBackend(plugin));
    }

    public PluginChunkTicketRegistry(TicketBackend backend) {
        this.backend = backend;
    }

    public static long packChunk(int chunkX, int chunkZ) {
        return (((long) chunkX) << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public static int unpackChunkX(long packed) {
        return (int) (packed >> 32);
    }

    public static int unpackChunkZ(long packed) {
        return (int) packed;
    }

    /**
     * 申請區塊票據；若此區塊原本無任何持有者，會向伺服器新增真實票據。
     *
     * @return 是否成功新增此持有者（若同一 ownerKey 已持有則回傳 {@code false}）
     */
    public synchronized boolean acquire(@Nullable String worldName, int chunkX, int chunkZ, String ownerKey) {
        if (worldName == null || worldName.isBlank() || ownerKey == null || ownerKey.isBlank()) {
            return false;
        }
        long packed = packChunk(chunkX, chunkZ);
        Map<Long, Set<String>> worldMap = holders.computeIfAbsent(worldName, k -> new HashMap<>());
        Set<String> set = worldMap.computeIfAbsent(packed, k -> new HashSet<>());
        boolean wasEmpty = set.isEmpty();
        boolean added = set.add(ownerKey);
        if (wasEmpty && added) {
            backend.addTicket(worldName, chunkX, chunkZ);
        }
        return added;
    }

    /**
     * 歸還區塊票據；僅當此區塊再無任何持有者時，才向伺服器撤銷真實票據。
     *
     * @return 是否實際移除了此持有者
     */
    public synchronized boolean release(@Nullable String worldName, int chunkX, int chunkZ, String ownerKey) {
        if (worldName == null || worldName.isBlank() || ownerKey == null || ownerKey.isBlank()) {
            return false;
        }
        Map<Long, Set<String>> worldMap = holders.get(worldName);
        if (worldMap == null) {
            return false;
        }
        long packed = packChunk(chunkX, chunkZ);
        Set<String> set = worldMap.get(packed);
        if (set == null || !set.remove(ownerKey)) {
            return false;
        }
        if (set.isEmpty()) {
            worldMap.remove(packed);
            if (worldMap.isEmpty()) {
                holders.remove(worldName);
            }
            backend.removeTicket(worldName, chunkX, chunkZ);
        }
        return true;
    }

    /**
     * 釋放指定前綴（例如 {@code "chunkloader:"} 或 {@code "chunkdestroyer:"}）所擁有的全部票據，
     * 不影響其他模組仍在同一區塊持有的票據。
     */
    public synchronized void releaseAllByPrefix(String ownerPrefix) {
        if (ownerPrefix == null || ownerPrefix.isBlank()) {
            return;
        }
        Iterator<Map.Entry<String, Map<Long, Set<String>>>> worldIt = holders.entrySet().iterator();
        while (worldIt.hasNext()) {
            Map.Entry<String, Map<Long, Set<String>>> worldEntry = worldIt.next();
            String worldName = worldEntry.getKey();
            Iterator<Map.Entry<Long, Set<String>>> chunkIt = worldEntry.getValue().entrySet().iterator();
            while (chunkIt.hasNext()) {
                Map.Entry<Long, Set<String>> chunkEntry = chunkIt.next();
                Set<String> set = chunkEntry.getValue();
                set.removeIf(k -> k.startsWith(ownerPrefix));
                if (set.isEmpty()) {
                    long packed = chunkEntry.getKey();
                    chunkIt.remove();
                    backend.removeTicket(worldName, unpackChunkX(packed), unpackChunkZ(packed));
                }
            }
            if (worldEntry.getValue().isEmpty()) {
                worldIt.remove();
            }
        }
    }

    /** 關服前統一撤銷全插件所有區塊票據。 */
    public synchronized void releaseAll() {
        for (Map.Entry<String, Map<Long, Set<String>>> worldEntry : new ArrayList<>(holders.entrySet())) {
            String worldName = worldEntry.getKey();
            for (long packed : new ArrayList<>(worldEntry.getValue().keySet())) {
                backend.removeTicket(worldName, unpackChunkX(packed), unpackChunkZ(packed));
            }
        }
        holders.clear();
    }

    public synchronized int getHolderCount(String worldName, int chunkX, int chunkZ) {
        Map<Long, Set<String>> worldMap = holders.get(worldName);
        if (worldMap == null) return 0;
        Set<String> set = worldMap.get(packChunk(chunkX, chunkZ));
        return set == null ? 0 : set.size();
    }

    private static final class BukkitTicketBackend implements TicketBackend {
        private final Plugin plugin;

        private BukkitTicketBackend(Plugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public void addTicket(String worldName, int chunkX, int chunkZ) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                world.addPluginChunkTicket(chunkX, chunkZ, plugin);
            }
        }

        @Override
        public void removeTicket(String worldName, int chunkX, int chunkZ) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                world.removePluginChunkTicket(chunkX, chunkZ, plugin);
            }
        }
    }
}
