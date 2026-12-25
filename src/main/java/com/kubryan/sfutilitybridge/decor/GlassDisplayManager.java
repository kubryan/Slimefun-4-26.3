package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 展示玻璃封裝系統（穩定取代舊版活塞卡龍蛋技巧）：
 * <ul>
 *     <li>可將龍蛋（或透過 {@code /encase} 封裝任一手持物品）居中渲染於完整玻璃／遮光玻璃／染色玻璃內部。</li>
 *     <li>使用 {@code setPersistent(false)} 顯示實體＋YAML 持久化清單，重開機自動重建、絕無殘留鬼實體與複製風險。</li>
 *     <li>敲破玻璃或執行 {@code /encase remove} 即可無損取回原物品；防活塞推動與防爆炸。</li>
 *     <li>完美相容原地染色（將玻璃染成其他顏色時，內含龍蛋仍穩穩保留）。</li>
 * </ul>
 */
public final class GlassDisplayManager implements BridgeModule, Listener, CommandExecutor, TabCompleter {

    public record BlockKey(String world, int x, int y, int z) {
        public String encode() {
            return world + "," + x + "," + y + "," + z;
        }

        public static @Nullable BlockKey decode(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return null;
            int c3 = raw.lastIndexOf(',');
            if (c3 <= 0) return null;
            int c2 = raw.lastIndexOf(',', c3 - 1);
            if (c2 <= 0) return null;
            int c1 = raw.lastIndexOf(',', c2 - 1);
            if (c1 <= 0) return null;
            try {
                String world = raw.substring(0, c1);
                int x = Integer.parseInt(raw.substring(c1 + 1, c2));
                int y = Integer.parseInt(raw.substring(c2 + 1, c3));
                int z = Integer.parseInt(raw.substring(c3 + 1));
                return new BlockKey(world, x, y, z);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        public static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    public static final String BEDROCK_DISPLAY_TAG = "sfu_glass_display_bedrock";
    public static final double DEFAULT_BEDROCK_ITEM_Y_OFFSET = 0.25;
    private static final double MIN_BEDROCK_ITEM_Y_OFFSET = -1.5;
    private static final double MAX_BEDROCK_ITEM_Y_OFFSET = 1.5;

    private record DisplayRecord(BlockKey key, ItemStack item, @Nullable UUID ownerUuid) {
    }

    /**
     * 雙端分流實體對：Java 玩家僅見 {@code javaEntity}，基岩版玩家僅見鎖定於玻璃內的
     * {@code bedrockMount + bedrockItem}，完全不重疊且不需額外資源包即可渲染龍蛋與任意物品。
     */
    private record DisplayPair(Entity javaEntity, ArmorStand bedrockMount, Item bedrockItem) {
        boolean isValid() {
            return javaEntity != null && javaEntity.isValid()
                    && bedrockMount != null && bedrockMount.isValid()
                    && bedrockItem != null && bedrockItem.isValid();
        }

        void remove() {
            if (bedrockMount != null && bedrockMount.isValid()) {
                bedrockMount.eject();
            }
            if (bedrockItem != null && bedrockItem.isValid()) {
                bedrockItem.remove();
            }
            if (bedrockMount != null && bedrockMount.isValid()) {
                bedrockMount.remove();
            }
            if (javaEntity != null && javaEntity.isValid()) {
                javaEntity.remove();
            }
        }
    }

    private static final Transformation BLOCK_TRANSFORM = new Transformation(
            new Vector3f(0.11f, 0.11f, 0.11f),
            new AxisAngle4f(),
            new Vector3f(0.78f, 0.78f, 0.78f),
            new AxisAngle4f()
    );

    private static final Transformation ITEM_TRANSFORM = new Transformation(
            new Vector3f(0.5f, 0.5f, 0.5f),
            new AxisAngle4f(),
            new Vector3f(0.62f, 0.62f, 0.62f),
            new AxisAngle4f()
    );

    private final SFUtilityBridge plugin;
    private final File storageFile;
    private final Map<BlockKey, DisplayRecord> records = new ConcurrentHashMap<>();
    /** 區塊空間索引：world:cx:cz -> BlockKey 集合（O(1) 支援 ChunkLoad/ChunkUnload） */
    private final Map<String, Set<BlockKey>> chunkIndex = new ConcurrentHashMap<>();
    private final Map<BlockKey, DisplayPair> spawnedEntities = new ConcurrentHashMap<>();
    private final Set<UUID> bedrockItemUuids = ConcurrentHashMap.newKeySet();
    private final Object diskIoLock = new Object();
    private volatile boolean enabled = true;
    private volatile double bedrockItemYOffset = DEFAULT_BEDROCK_ITEM_Y_OFFSET;

    public GlassDisplayManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.storageFile = new File(plugin.getDataFolder(), "content/glass-displays.yml");
        reload();
    }

    @Override
    public String id() {
        return "glass-display";
    }

    @Override
    public String displayName() {
        return "展示玻璃封裝";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public static double clampBedrockYOffset(double raw) {
        if (Double.isNaN(raw) || Double.isInfinite(raw)) {
            return DEFAULT_BEDROCK_ITEM_Y_OFFSET;
        }
        return Math.max(MIN_BEDROCK_ITEM_Y_OFFSET, Math.min(MAX_BEDROCK_ITEM_Y_OFFSET, raw));
    }

    public static double bedrockMountY(int blockY, double yOffset) {
        return blockY + clampBedrockYOffset(yOffset);
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("glass-display.enabled", true);
        this.bedrockItemYOffset = clampBedrockYOffset(
                plugin.getConfig().getDouble("glass-display.bedrock-item-y-offset", DEFAULT_BEDROCK_ITEM_Y_OFFSET));
        if (!enabled) {
            despawnAll();
        } else if (plugin.isEnabled()) {
            respawnAllLoaded();
        }
    }

    public void start() {
        loadFromDisk();
        if (enabled) {
            Bukkit.getScheduler().runTaskLater(plugin, this::respawnAllLoaded, 10L);
        }
    }

    private static String chunkKeyOf(String world, int cx, int cz) {
        return world + ":" + cx + ":" + cz;
    }

    private static String chunkKeyOf(BlockKey key) {
        return chunkKeyOf(key.world(), key.x() >> 4, key.z() >> 4);
    }

    private void putRecord(DisplayRecord rec) {
        records.put(rec.key(), rec);
        chunkIndex.computeIfAbsent(chunkKeyOf(rec.key()), k -> ConcurrentHashMap.newKeySet()).add(rec.key());
    }

    private @Nullable DisplayRecord removeRecordOnly(BlockKey key) {
        DisplayRecord removed = records.remove(key);
        if (removed != null) {
            String ck = chunkKeyOf(key);
            Set<BlockKey> set = chunkIndex.get(ck);
            if (set != null) {
                set.remove(key);
                if (set.isEmpty()) {
                    chunkIndex.remove(ck, set);
                }
            }
        }
        return removed;
    }

    public void shutdown() {
        despawnAll();
        saveToDiskSync();
    }

    /**
     * 判斷是否為支援封裝展示的完整玻璃方塊（含普通玻璃、遮光玻璃與 16 色染色玻璃，不含玻璃片）。
     */
    public static boolean isEncasableGlass(@Nullable Material material) {
        if (material == null) return false;
        String name = material.name();
        return name.equals("GLASS") || name.equals("TINTED_GLASS") || name.endsWith("_STAINED_GLASS");
    }

    public boolean isEncased(Block block) {
        return block != null && records.containsKey(BlockKey.of(block));
    }

    public @Nullable ItemStack getEncasedItem(Block block) {
        if (!enabled || block == null) {
            return null;
        }
        DisplayRecord rec = records.get(BlockKey.of(block));
        return rec != null ? rec.item().clone() : null;
    }

    public boolean tryEncase(Player player, Block glassBlock, ItemStack heldItem, @Nullable EquipmentSlot deductHand) {
        if (!enabled || player == null || glassBlock == null || heldItem == null || heldItem.getType().isAir()) {
            return false;
        }
        if (!isEncasableGlass(glassBlock.getType())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[展示玻璃] 請對準完整玻璃、遮光玻璃或染色玻璃方塊！"));
            return false;
        }
        if (isSlimefunBlockSafe(glassBlock)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[展示玻璃] 無法封裝至 Slimefun 自訂方塊。"));
            return false;
        }
        if (!checkClaimPermission(player, glassBlock.getLocation(), LandFlag.PLACE)) {
            return false;
        }
        BlockKey key = BlockKey.of(glassBlock);
        if (records.containsKey(key)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[展示玻璃] 這塊玻璃裡面已經封裝了展示物品。"));
            return false;
        }
        if (heldItem.getType() == Material.GLASS_PANE || isEncasableGlass(heldItem.getType())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[展示玻璃] 不能把玻璃本身封裝進玻璃裡。"));
            return false;
        }

        ItemStack stored = heldItem.clone();
        stored.setAmount(1);
        DisplayRecord rec = new DisplayRecord(key, stored, player.getUniqueId());
        putRecord(rec);
        spawnDisplay(glassBlock.getWorld(), rec);
        saveToDisk();

        if (deductHand != null && player.getGameMode() != GameMode.CREATIVE) {
            int rem = heldItem.getAmount() - 1;
            if (rem <= 0) {
                if (deductHand == EquipmentSlot.HAND) player.getInventory().setItemInMainHand(null);
                else player.getInventory().setItemInOffHand(null);
            } else {
                heldItem.setAmount(rem);
            }
        }

        Location center = glassBlock.getLocation().add(0.5, 0.5, 0.5);
        glassBlock.getWorld().playSound(center, Sound.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.BLOCKS, 0.7f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText("&a[展示玻璃] 已將物品封裝進玻璃！敲破玻璃或輸入 &f/encase remove &a即可無損取回。"));
        return true;
    }

    public boolean tryExtract(Player player, Block glassBlock) {
        if (!enabled || player == null || glassBlock == null) {
            return false;
        }
        BlockKey key = BlockKey.of(glassBlock);
        if (!records.containsKey(key)) {
            player.sendMessage(BaseMenu.colorizeItemText("&7[展示玻璃] 這塊玻璃沒有封裝任何物品。"));
            return false;
        }
        if (!checkClaimPermission(player, glassBlock.getLocation(), LandFlag.DESTROY)) {
            return false;
        }
        DisplayRecord removed = removeRecordAndEntity(key);
        if (removed == null) {
            return false;
        }
        saveToDisk();
        Map<Integer, ItemStack> left = player.getInventory().addItem(removed.item().clone());
        for (ItemStack drop : left.values()) {
            glassBlock.getWorld().dropItemNaturally(glassBlock.getLocation().add(0.5, 0.5, 0.5), drop);
        }
        glassBlock.getWorld().playSound(glassBlock.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_GLASS_HIT, SoundCategory.BLOCKS, 0.65f, 1.2f);
        player.sendMessage(BaseMenu.colorizeItemText("&a[展示玻璃] 已無損取出玻璃內的展示物品。"));
        return true;
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        Block block = event.getClickedBlock();
        if (block == null || !isEncasableGlass(block.getType())) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        // 捷徑：蹲下＋右鍵玻璃手持龍蛋，一秒封裝（不與普通放置龍蛋衝突；手機／基岩版可用 /encase 免蹲下）
        if (player.isSneaking() && hand.getType() == Material.DRAGON_EGG) {
            event.setCancelled(true);
            tryEncase(player, block, hand, EquipmentSlot.HAND);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreakPermission(BlockBreakEvent event) {
        if (!enabled) return;
        Block block = event.getBlock();
        BlockKey key = BlockKey.of(block);
        if (!records.containsKey(key)) {
            return;
        }
        if (!checkClaimPermission(event.getPlayer(), block.getLocation(), LandFlag.DESTROY)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreakCommit(BlockBreakEvent event) {
        if (!enabled) return;
        Block block = event.getBlock();
        BlockKey key = BlockKey.of(block);
        if (!records.containsKey(key)) {
            return;
        }
        DisplayRecord removed = removeRecordAndEntity(key);
        if (removed != null) {
            saveToDisk();
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), removed.item().clone());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (enabled) event.blockList().removeIf(this::isEncased);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (enabled) event.blockList().removeIf(this::isEncased);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!enabled) return;
        for (Block b : event.getBlocks()) {
            if (isEncased(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!enabled) return;
        for (Block b : event.getBlocks()) {
            if (isEncased(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        if (!enabled || records.isEmpty()) return;
        Chunk chunk = event.getChunk();
        Set<BlockKey> keys = chunkIndex.get(chunkKeyOf(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
        if (keys == null || keys.isEmpty()) return;
        for (BlockKey key : keys) {
            DisplayRecord rec = records.get(key);
            if (rec == null) continue;
            DisplayPair existing = spawnedEntities.get(key);
            if (existing == null || !existing.isValid()) {
                spawnDisplay(chunk.getWorld(), rec);
            }
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (spawnedEntities.isEmpty()) return;
        Chunk chunk = event.getChunk();
        Set<BlockKey> keys = chunkIndex.get(chunkKeyOf(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
        if (keys == null || keys.isEmpty()) return;
        for (BlockKey key : keys) {
            despawnOne(key);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!enabled || spawnedEntities.isEmpty()) return;
        syncAllVisibilityForPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryPickupItem(InventoryPickupItemEvent event) {
        if (isBedrockDisplayItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (isBedrockDisplayItem(event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        if (isBedrockDisplayItem(event.getEntity()) || isBedrockDisplayItem(event.getTarget())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onItemDespawn(ItemDespawnEvent event) {
        if (isBedrockDisplayItem(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    private boolean isBedrockDisplayItem(@Nullable Item item) {
        if (item == null) return false;
        return bedrockItemUuids.contains(item.getUniqueId())
                || item.getScoreboardTags().contains(BEDROCK_DISPLAY_TAG);
    }

    // ==================== /encase 指令 ====================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e此指令僅供遊戲內玩家使用。"));
            return true;
        }
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e展示玻璃封裝功能目前未啟用（gameplay/decor-and-building.yml）。"));
            return true;
        }
        Block target = player.getTargetBlockExact(6);
        if (target == null || !isEncasableGlass(target.getType())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[展示玻璃] 請將準星對準 6 格內的完整玻璃／染色玻璃／遮光玻璃！"));
            return true;
        }
        if (args.length > 0 && (args[0].equalsIgnoreCase("remove") || args[0].equalsIgnoreCase("take"))) {
            tryExtract(player, target);
            return true;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[展示玻璃] 請先手持要封裝的物品（如龍蛋），或輸入 &f/encase remove &e取出。"));
            return true;
        }
        tryEncase(player, target, hand, EquipmentSlot.HAND);
        return true;
    }

    @Override
    public @NotNull List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 1) {
            String p = args[0].toLowerCase(Locale.ROOT);
            if ("remove".startsWith(p)) return List.of("remove");
        }
        return List.of();
    }

    // ==================== 顯示實體管理與 YAML 持久化 ====================

    private void respawnAllLoaded() {
        despawnAll();
        for (DisplayRecord rec : records.values()) {
            World world = Bukkit.getWorld(rec.key().world());
            if (world == null) continue;
            if (world.isChunkLoaded(rec.key().x() >> 4, rec.key().z() >> 4)) {
                spawnDisplay(world, rec);
            }
        }
    }

    private void spawnDisplay(World world, DisplayRecord rec) {
        despawnOne(rec.key());
        Location javaLoc = new Location(world, rec.key().x(), rec.key().y(), rec.key().z());
        ItemStack item = rec.item();
        Entity javaEntity;
        if (item.getType().isBlock() && !item.getType().isAir()) {
            javaEntity = world.spawn(javaLoc, BlockDisplay.class, d -> {
                d.setPersistent(false);
                d.setVisibleByDefault(false);
                d.setBlock(item.getType().createBlockData());
                d.setTransformation(BLOCK_TRANSFORM);
                d.setBrightness(new Display.Brightness(15, 15));
            });
        } else {
            javaEntity = world.spawn(javaLoc, ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setVisibleByDefault(false);
                d.setItemStack(item.clone());
                d.setTransformation(ITEM_TRANSFORM);
                d.setBrightness(new Display.Brightness(15, 15));
            });
        }

        // 基岩版專屬分身：以無碰撞 Marker ArmorStand 作為載具鎖定浮空 Item 實體於玻璃中心，
        // 避免被方塊擠出且不需任何資源包即可原生顯示龍蛋、方塊與任意物品。
        Location bedrockLoc = new Location(
                world,
                rec.key().x() + 0.5,
                bedrockMountY(rec.key().y(), bedrockItemYOffset),
                rec.key().z() + 0.5
        );
        ArmorStand bedrockMount = world.spawn(bedrockLoc, ArmorStand.class, stand -> {
            stand.setPersistent(false);
            stand.setVisibleByDefault(false);
            stand.setInvisible(true);
            stand.setMarker(true);
            stand.setGravity(false);
            stand.setSilent(true);
            stand.setInvulnerable(true);
            stand.setBasePlate(false);
            stand.setArms(false);
            stand.setSmall(true);
            stand.setCanPickupItems(false);
            stand.addScoreboardTag(BEDROCK_DISPLAY_TAG);
        });
        Item bedrockItem = world.dropItem(bedrockLoc, item.clone(), it -> {
            it.setPersistent(false);
            it.setVisibleByDefault(false);
            it.setGravity(false);
            it.setVelocity(new Vector(0, 0, 0));
            it.setCanPlayerPickup(false);
            it.setCanMobPickup(false);
            it.setPickupDelay(Integer.MAX_VALUE);
            it.setUnlimitedLifetime(true);
            it.setWillAge(false);
            it.setInvulnerable(true);
            it.addScoreboardTag(BEDROCK_DISPLAY_TAG);
        });
        bedrockMount.addPassenger(bedrockItem);

        DisplayPair pair = new DisplayPair(javaEntity, bedrockMount, bedrockItem);
        spawnedEntities.put(rec.key(), pair);
        bedrockItemUuids.add(bedrockItem.getUniqueId());
        syncVisibilityForOnlinePlayers(pair);
    }

    private void syncVisibilityForOnlinePlayers(DisplayPair pair) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            syncVisibilityForPlayer(player, pair);
        }
    }

    private void syncAllVisibilityForPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        for (DisplayPair pair : spawnedEntities.values()) {
            if (pair != null && pair.isValid()) {
                syncVisibilityForPlayer(player, pair);
            }
        }
    }

    private void syncVisibilityForPlayer(Player player, DisplayPair pair) {
        if (player == null || !player.isOnline() || pair == null || !pair.isValid()) {
            return;
        }
        if (isBedrockPlayer(player)) {
            // 先顯示乘客 Item 再顯示載具 ArmorStand，確保 Geyser 收到 SetPassengers 時乘客實體已就緒
            player.showEntity(plugin, pair.bedrockItem());
            player.showEntity(plugin, pair.bedrockMount());
        } else {
            player.showEntity(plugin, pair.javaEntity());
        }
    }

    private boolean isBedrockPlayer(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        return bfm != null && bfm.isBedrockPlayer(player);
    }

    private @Nullable DisplayRecord removeRecordAndEntity(BlockKey key) {
        despawnOne(key);
        return removeRecordOnly(key);
    }

    private void despawnOne(BlockKey key) {
        DisplayPair pair = spawnedEntities.remove(key);
        if (pair != null) {
            if (pair.bedrockItem() != null) {
                bedrockItemUuids.remove(pair.bedrockItem().getUniqueId());
            }
            pair.remove();
        }
    }

    private void despawnAll() {
        for (DisplayPair pair : spawnedEntities.values()) {
            if (pair != null) {
                pair.remove();
            }
        }
        spawnedEntities.clear();
        bedrockItemUuids.clear();
    }

    private void loadFromDisk() {
        records.clear();
        chunkIndex.clear();
        if (!storageFile.isFile()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection sec = yml.getConfigurationSection("displays");
        if (sec == null) return;
        for (String encodedKey : sec.getKeys(false)) {
            BlockKey key = BlockKey.decode(encodedKey);
            if (key == null) continue;
            ConfigurationSection entry = sec.getConfigurationSection(encodedKey);
            if (entry == null) continue;
            String b64 = entry.getString("item-b64");
            if (b64 == null || b64.isBlank()) continue;
            try {
                byte[] bytes = Base64.getDecoder().decode(b64);
                ItemStack[] decoded = ItemStack.deserializeItemsFromBytes(bytes);
                if (decoded.length == 0 || decoded[0] == null || decoded[0].getType().isAir()) continue;
                UUID owner = null;
                String rawOwner = entry.getString("owner");
                if (rawOwner != null && !rawOwner.isBlank()) {
                    try { owner = UUID.fromString(rawOwner); } catch (IllegalArgumentException ignored) {}
                }
                putRecord(new DisplayRecord(key, decoded[0], owner));
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[GlassDisplay] 反序列化展示玻璃失敗：" + encodedKey, ex);
            }
        }
        plugin.getLogger().info("[GlassDisplay] 已載入 " + records.size() + " 顆展示玻璃封裝紀錄。");
    }

    private String buildSerializedYamlString() {
        YamlConfiguration yml = new YamlConfiguration();
        for (Map.Entry<BlockKey, DisplayRecord> e : records.entrySet()) {
            String path = "displays." + e.getKey().encode();
            DisplayRecord rec = e.getValue();
            try {
                byte[] bytes = ItemStack.serializeItemsAsBytes(new ItemStack[]{rec.item()});
                yml.set(path + ".item-b64", Base64.getEncoder().encodeToString(bytes));
                if (rec.ownerUuid() != null) {
                    yml.set(path + ".owner", rec.ownerUuid().toString());
                }
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "[GlassDisplay] 序列化展示玻璃失敗：" + e.getKey().encode(), ex);
            }
        }
        return yml.saveToString();
    }

    private void writeYamlAtomically(String content) {
        synchronized (diskIoLock) {
            File parent = storageFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try {
                File tmp = new File(parent, storageFile.getName() + ".tmp");
                java.nio.file.Files.writeString(tmp.toPath(), content, java.nio.charset.StandardCharsets.UTF_8);
                java.nio.file.Files.move(
                        tmp.toPath(),
                        storageFile.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                );
            } catch (IOException ex) {
                plugin.getLogger().log(Level.WARNING, "[GlassDisplay] 寫入 glass-displays.yml 失敗", ex);
            }
        }
    }

    private void saveToDisk() {
        String content = buildSerializedYamlString();
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> writeYamlAtomically(content));
        } else {
            writeYamlAtomically(content);
        }
    }

    private void saveToDiskSync() {
        writeYamlAtomically(buildSerializedYamlString());
    }

    private boolean checkClaimPermission(Player player, Location loc, LandFlag flag) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(loc);
        if (claim == null) {
            return true;
        }
        if (!LandProtectionListener.canBreakOrPlace(cm, player, claim, flag)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[展示玻璃] 你沒有權限在此領地操作展示玻璃！"));
            return false;
        }
        return true;
    }

    private static boolean isSlimefunBlockSafe(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) return false;
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
