package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 簡易儲物網路「儲存終端」與「合成終端」世界內 3D 外殼貼皮渲染器：
 * <ul>
 *     <li>對 Java 版玩家顯示 {@code storage/storage_terminal} 與 {@code storage/crafting_terminal} 立體終端模型（朝向放置者）。</li>
 *     <li>基岩版玩家自動隱藏實體，自然顯示底層方塊，不出現漂浮紙張。</li>
 *     <li>全數使用 {@code setPersistent(false)} 顯示實體，區塊卸載／重啟／拆除即自動清除，零鬼實體殘留。</li>
 * </ul>
 */
public final class StorageTerminalDisplayManager implements Listener {

    public static final String MODEL_STORAGE_TERMINAL = "storage/storage_terminal";
    public static final String MODEL_CRAFTING_TERMINAL = "storage/crafting_terminal";
    public static final String MODEL_WIRELESS_STORAGE = "storage/wireless_storage_terminal";
    public static final String MODEL_WIRELESS_CRAFTING = "storage/wireless_crafting_terminal";

    private static final String FACING_INFO_KEY = "sfu_terminal_facing";
    private static final Vector3f SHELL_SCALE = new Vector3f(1.006f, 1.006f, 1.006f);

    public record TerminalKey(String world, int x, int y, int z) {
        public static @Nullable TerminalKey of(@Nullable Block block) {
            if (block == null || block.getWorld() == null) return null;
            return new TerminalKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        public static @Nullable TerminalKey of(@Nullable Location loc) {
            if (loc == null || loc.getWorld() == null) return null;
            return new TerminalKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }

        int chunkX() { return x >> 4; }
        int chunkZ() { return z >> 4; }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey tagKey;
    private final Map<TerminalKey, ItemDisplay> spawned = new ConcurrentHashMap<>();

    public StorageTerminalDisplayManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.tagKey = new NamespacedKey(plugin, "sfu_storage_terminal_skin");
    }

    public void scheduleInitialWorldScan() {
        Bukkit.getScheduler().runTaskLater(plugin, this::scanAllLoadedWorlds, 40L);
    }

    public void reload() {
        despawnAll();
        scheduleInitialWorldScan();
    }

    public void shutdown() {
        despawnAll();
    }

    /** 放置或互動終端方塊時建立（或確保存在）3D 終端外觀貼皮。 */
    public void onTerminalPlaced(Block block, boolean craftingMode, BlockFace frontFace) {
        BlockFace normalized = normalizeHorizontalFace(frontFace);
        try {
            BlockStorage.addBlockInfo(block, FACING_INFO_KEY, normalized.name());
        } catch (Throwable ignored) {
        }
        spawnDisplay(block, craftingMode, normalized);
    }

    /** 右鍵互動舊版已放置終端時順便補上 3D 貼皮（若尚未生成）。 */
    public void ensureDisplayForBlock(Block block, boolean craftingMode, @Nullable Player viewer) {
        TerminalKey key = TerminalKey.of(block);
        if (key == null) return;
        ItemDisplay existing = spawned.get(key);
        if (existing != null && existing.isValid()) {
            if (viewer != null) {
                syncVisibilityForPlayer(viewer, existing);
            }
            return;
        }
        BlockFace face = readStoredFacing(block);
        if (face == null && viewer != null) {
            face = normalizeHorizontalFace(viewer.getFacing().getOppositeFace());
            try {
                BlockStorage.addBlockInfo(block, FACING_INFO_KEY, face.name());
            } catch (Throwable ignored) {
            }
        }
        spawnDisplay(block, craftingMode, face != null ? face : BlockFace.SOUTH);
    }

    public void removeDisplay(@Nullable Block block) {
        TerminalKey key = TerminalKey.of(block);
        if (key == null) return;
        despawnOne(key);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (isBedrockPlayer(player)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            for (ItemDisplay display : spawned.values()) {
                if (display != null && display.isValid()) {
                    player.showEntity(plugin, display);
                }
            }
        }, 10L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        scanChunkFromBlockStorage(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (TerminalKey key : List.copyOf(spawned.keySet())) {
            if (key.chunkX() == cx && key.chunkZ() == cz && key.world().equals(worldName)) {
                despawnOne(key);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            removeDisplay(block);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            removeDisplay(block);
        }
    }

    // ==================== 掃描與實體生命週期 ====================

    private void scanAllLoadedWorlds() {
        if (!plugin.isEnabled() || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        for (World world : Bukkit.getWorlds()) {
            scanWorldLoadedChunks(world);
        }
    }

    private void scanWorldLoadedChunks(World world) {
        Map<Location, ?> raw = getRawBlockStorageMap(world);
        if (raw == null || raw.isEmpty()) return;
        for (Location loc : List.copyOf(raw.keySet())) {
            if (loc == null || loc.getWorld() == null) continue;
            if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) continue;
            trySpawnIfTerminal(loc.getBlock());
        }
    }

    private void scanChunkFromBlockStorage(Chunk chunk) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) return;
        World world = chunk.getWorld();
        Map<Location, ?> raw = getRawBlockStorageMap(world);
        if (raw == null || raw.isEmpty()) return;
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (Location loc : List.copyOf(raw.keySet())) {
            if (loc == null || loc.getWorld() == null) continue;
            if ((loc.getBlockX() >> 4) == cx && (loc.getBlockZ() >> 4) == cz) {
                trySpawnIfTerminal(loc.getBlock());
            }
        }
    }

    private void trySpawnIfTerminal(Block block) {
        try {
            SlimefunItem sf = BlockStorage.check(block);
            if (sf == null) return;
            String id = sf.getId();
            if (StorageNodeType.STORAGE_TERMINAL_ID.equals(id)) {
                BlockFace face = readStoredFacing(block);
                spawnDisplay(block, false, face != null ? face : BlockFace.SOUTH);
            } else if (StorageNodeType.CRAFTING_TERMINAL_ID.equals(id)) {
                BlockFace face = readStoredFacing(block);
                spawnDisplay(block, true, face != null ? face : BlockFace.SOUTH);
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Map<Location, ?> getRawBlockStorageMap(World world) {
        try {
            BlockStorage storage = BlockStorage.getStorage(world);
            if (storage == null) return null;
            Method m = BlockStorage.class.getMethod("getRawStorage");
            Object res = m.invoke(storage);
            if (res instanceof Map<?, ?> map) {
                return (Map<Location, ?>) map;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void spawnDisplay(Block block, boolean craftingMode, BlockFace frontFace) {
        TerminalKey key = TerminalKey.of(block);
        if (key == null) return;
        despawnOne(key);

        World world = block.getWorld();
        Location center = new Location(world, key.x() + 0.5, key.y() + 0.5, key.z() + 0.5);
        String modelPath = craftingMode ? MODEL_CRAFTING_TERMINAL : MODEL_STORAGE_TERMINAL;
        ItemStack skinItem = buildModelItem(modelPath);
        Quaternionf rot = facingYawQuaternion(normalizeHorizontalFace(frontFace));

        ItemDisplay display = world.spawn(center, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setItemStack(skinItem);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setViewRange(0.75f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(0f, 0f, 0f), rot, SHELL_SCALE, new Quaternionf()));
            d.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        });

        spawned.put(key, display);
        for (Player online : Bukkit.getOnlinePlayers()) {
            syncVisibilityForPlayer(online, display);
        }
    }

    private void syncVisibilityForPlayer(Player player, ItemDisplay display) {
        if (player == null || !player.isOnline() || display == null || !display.isValid()) return;
        if (!isBedrockPlayer(player)) {
            player.showEntity(plugin, display);
        }
    }

    private boolean isBedrockPlayer(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        return bfm != null && bfm.isBedrockPlayer(player);
    }

    private void despawnOne(TerminalKey key) {
        ItemDisplay display = spawned.remove(key);
        if (display != null && display.isValid()) {
            display.remove();
        }
    }

    private void despawnAll() {
        for (TerminalKey key : List.copyOf(spawned.keySet())) {
            despawnOne(key);
        }
    }

    private static @Nullable BlockFace readStoredFacing(Block block) {
        try {
            String raw = BlockStorage.getLocationInfo(block.getLocation(), FACING_INFO_KEY);
            if (raw == null || raw.isBlank()) return null;
            return normalizeHorizontalFace(BlockFace.valueOf(raw.trim()));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static BlockFace normalizeHorizontalFace(@Nullable BlockFace face) {
        if (face == null) return BlockFace.SOUTH;
        return switch (face) {
            case NORTH, SOUTH, EAST, WEST -> face;
            default -> BlockFace.SOUTH;
        };
    }

    /**
     * Minecraft {@link ItemDisplay.ItemDisplayTransform#FIXED} 在客戶端渲染前會先對模型套用 180° Y 軸翻轉，
     * 使模型原本的 {@code south (+Z)} 正面於 {@code rad = 0} 時朝向 {@code NORTH (-Z)}，故旋轉角須補償 180°。
     */
    static Quaternionf facingYawQuaternion(BlockFace frontFace) {
        float rad = switch (frontFace) {
            case NORTH -> 0f;
            case SOUTH -> (float) Math.PI;
            case EAST -> (float) (-Math.PI * 0.5);
            case WEST -> (float) (Math.PI * 0.5);
            default -> (float) Math.PI;
        };
        return new Quaternionf(new AxisAngle4f(rad, 0f, 1f, 0f));
    }

    public static void applyItemModel(ItemStack stack, String modelPath) {
        if (stack == null || modelPath == null || modelPath.isBlank()) return;
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
    }

    private static ItemStack buildModelItem(String modelPath) {
        ItemStack stack = new ItemStack(Material.PAPER);
        applyItemModel(stack, modelPath);
        return stack;
    }
}
