package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 自動化農牧系統 6 台機器（農場管理器、農田管理器、牧場採集機、林業管理器、溫室灑水器、自動漁網）
 * 世界內 3D 外殼貼皮渲染器：
 * <ul>
 *     <li>對 Java 版玩家顯示 {@code sfutilitybridge:agro/*} 精緻立體 3D 模型（朝向放置者）。</li>
 *     <li>基岩版玩家自動隱藏 {@code ItemDisplay} 實體（自然顯示底層方塊防浮空紙片），背包／指南則走 Geyser v2 物品貼圖映射。</li>
 *     <li>全數使用 {@code setPersistent(false)} 顯示實體，區塊卸載／重啟／拆除即自動清除，零鬼實體殘留。</li>
 * </ul>
 */
public final class AgroMachineDisplayManager implements Listener {

    public static final String MODEL_FARM_MANAGER = "agro/farm_manager";
    public static final String MODEL_CROP_HARVESTER = "agro/crop_harvester";
    public static final String MODEL_RANCH_COLLECTOR = "agro/ranch_collector";
    public static final String MODEL_TREE_FORESTER = "agro/tree_forester";
    public static final String MODEL_GREENHOUSE_SPRINKLER = "agro/greenhouse_sprinkler";
    public static final String MODEL_AUTO_FISHER = "agro/auto_fisher";

    private static final String FACING_INFO_KEY = "sfu_agro_facing";
    private static final Vector3f SHELL_SCALE = new Vector3f(1.006f, 1.006f, 1.006f);

    public record MachineKey(String world, int x, int y, int z) {
        public static @Nullable MachineKey of(@Nullable Block block) {
            if (block == null || block.getWorld() == null) return null;
            return new MachineKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        int chunkX() { return x >> 4; }
        int chunkZ() { return z >> 4; }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey tagKey;
    private final Map<MachineKey, ItemDisplay> spawned = new ConcurrentHashMap<>();

    public AgroMachineDisplayManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.tagKey = new NamespacedKey(plugin, "sfu_agro_machine_skin");
    }

    public static String modelPathFor(AgroMachineType type) {
        return switch (type) {
            case CROP_HARVESTER -> MODEL_CROP_HARVESTER;
            case RANCH_COLLECTOR -> MODEL_RANCH_COLLECTOR;
            case TREE_FORESTER -> MODEL_TREE_FORESTER;
            case GREENHOUSE_SPRINKLER -> MODEL_GREENHOUSE_SPRINKLER;
            case AUTO_FISHER -> MODEL_AUTO_FISHER;
        };
    }

    public void scheduleInitialWorldScan() {
        Bukkit.getScheduler().runTaskLater(plugin, this::scanAllLoadedMachines, 45L);
    }

    public void reload() {
        despawnAll();
        scheduleInitialWorldScan();
    }

    public void shutdown() {
        despawnAll();
    }

    /** 放置機器方塊時記錄朝向並建立世界內 3D 外觀貼皮。 */
    public void onMachinePlaced(Block block, String modelPath, BlockFace frontFace) {
        if (block == null || modelPath == null || modelPath.isBlank()) return;
        BlockFace normalized = normalizeHorizontalFace(frontFace);
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                BlockStorage.addBlockInfo(block, FACING_INFO_KEY, normalized.name());
            }
        } catch (Throwable ignored) {
        }
        spawnDisplay(block, modelPath, normalized);
    }

    /** 右鍵開啟既有機器介面時自動補齊 3D 貼皮（相容舊存檔機器）。 */
    public void ensureDisplayForBlock(Block block, String modelPath, @Nullable Player viewer) {
        MachineKey key = MachineKey.of(block);
        if (key == null || modelPath == null || modelPath.isBlank()) return;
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
                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    BlockStorage.addBlockInfo(block, FACING_INFO_KEY, face.name());
                }
            } catch (Throwable ignored) {
            }
        }
        spawnDisplay(block, modelPath, face != null ? face : BlockFace.SOUTH);
    }

    public void removeDisplay(@Nullable Block block) {
        MachineKey key = MachineKey.of(block);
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
        }, 12L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        scanMachinesInChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        for (MachineKey key : List.copyOf(spawned.keySet())) {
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

    private void scanAllLoadedMachines() {
        if (!plugin.isEnabled()) {
            return;
        }
        FarmManagerService farmService = plugin.getFarmManagerService();
        if (farmService != null) {
            for (FarmManagerRecord rec : farmService.getAllFarms()) {
                World world = Bukkit.getWorld(rec.getWorldName());
                if (world == null || !world.isChunkLoaded(rec.getX() >> 4, rec.getZ() >> 4)) continue;
                Block block = world.getBlockAt(rec.getX(), rec.getY(), rec.getZ());
                if (!block.getType().isAir()) {
                    BlockFace face = readStoredFacing(block);
                    spawnDisplay(block, MODEL_FARM_MANAGER, face != null ? face : BlockFace.SOUTH);
                }
            }
        }
        AgroMachineService agroService = plugin.getAgroMachineService();
        if (agroService != null) {
            for (AgroMachineRecord rec : agroService.getAllMachines()) {
                World world = Bukkit.getWorld(rec.getWorldName());
                if (world == null || !world.isChunkLoaded(rec.getX() >> 4, rec.getZ() >> 4)) continue;
                Block block = world.getBlockAt(rec.getX(), rec.getY(), rec.getZ());
                if (!block.getType().isAir()) {
                    BlockFace face = readStoredFacing(block);
                    spawnDisplay(block, modelPathFor(rec.getType()), face != null ? face : BlockFace.SOUTH);
                }
            }
        }
    }

    private void scanMachinesInChunk(Chunk chunk) {
        String worldName = chunk.getWorld().getName();
        int cx = chunk.getX();
        int cz = chunk.getZ();

        FarmManagerService farmService = plugin.getFarmManagerService();
        if (farmService != null) {
            for (FarmManagerRecord rec : farmService.getAllFarms()) {
                if (!worldName.equals(rec.getWorldName())) continue;
                if ((rec.getX() >> 4) != cx || (rec.getZ() >> 4) != cz) continue;
                Block block = chunk.getWorld().getBlockAt(rec.getX(), rec.getY(), rec.getZ());
                if (!block.getType().isAir()) {
                    BlockFace face = readStoredFacing(block);
                    spawnDisplay(block, MODEL_FARM_MANAGER, face != null ? face : BlockFace.SOUTH);
                }
            }
        }

        AgroMachineService agroService = plugin.getAgroMachineService();
        if (agroService != null) {
            for (AgroMachineRecord rec : agroService.getAllMachines()) {
                if (!worldName.equals(rec.getWorldName())) continue;
                if ((rec.getX() >> 4) != cx || (rec.getZ() >> 4) != cz) continue;
                Block block = chunk.getWorld().getBlockAt(rec.getX(), rec.getY(), rec.getZ());
                if (!block.getType().isAir()) {
                    BlockFace face = readStoredFacing(block);
                    spawnDisplay(block, modelPathFor(rec.getType()), face != null ? face : BlockFace.SOUTH);
                }
            }
        }
    }

    private void spawnDisplay(Block block, String modelPath, BlockFace frontFace) {
        MachineKey key = MachineKey.of(block);
        if (key == null) return;
        despawnOne(key);

        World world = block.getWorld();
        Location center = new Location(world, key.x() + 0.5, key.y() + 0.5, key.z() + 0.5);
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

    private void despawnOne(MachineKey key) {
        ItemDisplay display = spawned.remove(key);
        if (display != null && display.isValid()) {
            display.remove();
        }
    }

    private void despawnAll() {
        for (MachineKey key : List.copyOf(spawned.keySet())) {
            despawnOne(key);
        }
    }

    private static @Nullable BlockFace readStoredFacing(Block block) {
        try {
            if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                return null;
            }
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
     * Minecraft {@link ItemDisplay.ItemDisplayTransform#FIXED} 在客戶端渲染前會先對模型套用額外 180° Y 軸翻轉，
     * 使模型原本的 {@code south (+Z)} 正面在 {@code rad = 0} 時朝向 {@code NORTH (-Z)}。
     * 因此旋轉角須補償該 180°：{@code NORTH -> 0}、{@code SOUTH -> π}、{@code EAST -> -π/2}、{@code WEST -> +π/2}。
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
