package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 區塊加載器與進階區塊加載器核心管理器：
 * <ul>
 *     <li>一般區塊加載器：固定載入 1×1（1 區塊）</li>
 *     <li>進階區塊加載器：可於管理介面切換 1×1（1 區塊）／ 3×3（9 區塊）／ 5×5（25 區塊）</li>
 *     <li>支援主人自行開關「總開關」與「離線持續運作」</li>
 *     <li>支援煤炭、終界珍珠、原版食物等燃料（耗盡自動停機卸載區塊票券）</li>
 *     <li>使用 Paper/Bukkit 原生 {@link World#addPluginChunkTicket} 並以參考集合防止重疊覆蓋</li>
 * </ul>
 */
public class ChunkLoaderManager implements Listener {

    public static final String BASIC_LOADER_ID = "SFU_CHUNK_LOADER";
    public static final String ADVANCED_LOADER_ID = "SFU_ADVANCED_CHUNK_LOADER";

    private final SFUtilityBridge plugin;
    private final ChunkLoaderRepository repository;

    private final Map<String, ChunkLoaderRecord> loaders = new HashMap<>();
    /** 目前實際持有中的 plugin chunk tickets：worldName -> Set<chunkKey(x,z)> */
    private final Map<String, Set<Long>> activeTickets = new HashMap<>();
    private final Map<Material, Integer> configuredFuels = new EnumMap<>(Material.class);

    private BukkitTask tickTask;
    private boolean dirty = false;
    private int ticksSinceSave = 0;

    private boolean featureEnabled;
    private int maxBasicPerPlayer;
    private int maxAdvancedPerPlayer;
    private long maxFuelSeconds;
    private double burnMultiplierRadius0;
    private double burnMultiplierRadius1;
    private double burnMultiplierRadius2;
    private int defaultFoodFuelSeconds;

    public enum RuntimeState {
        ACTIVE("&a● 運作載入中"),
        PAUSED("&7● 已手動暫停"),
        OWNER_OFFLINE("&e● 主人離線休眠（不耗燃料）"),
        OUT_OF_FUEL("&c● 燃料已耗盡");

        private final String display;

        RuntimeState(String display) {
            this.display = display;
        }

        public String getDisplay() {
            return display;
        }
    }

    public ChunkLoaderManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new ChunkLoaderRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
        reload();
    }

    public void start() {
        loaders.clear();
        for (ChunkLoaderRecord record : repository.loadAllSync()) {
            loaders.put(record.getBlockKey(), record);
        }
        reconcileTickets();

        if (tickTask != null) {
            tickTask.cancel();
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOneSecond, 20L, 20L);
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("chunk-loader.enabled", true);
        this.maxBasicPerPlayer = Math.max(1, plugin.getConfig().getInt("chunk-loader.max-basic-per-player", 4));
        this.maxAdvancedPerPlayer = Math.max(1, plugin.getConfig().getInt("chunk-loader.max-advanced-per-player", 2));
        this.maxFuelSeconds = Math.max(3600L, plugin.getConfig().getLong("chunk-loader.max-fuel-seconds", 604800L));
        this.burnMultiplierRadius0 = Math.max(0.1, plugin.getConfig().getDouble("chunk-loader.burn-multiplier.radius-0", 1.0));
        this.burnMultiplierRadius1 = Math.max(0.1, plugin.getConfig().getDouble("chunk-loader.burn-multiplier.radius-1", 3.0));
        this.burnMultiplierRadius2 = Math.max(0.1, plugin.getConfig().getDouble("chunk-loader.burn-multiplier.radius-2", 6.0));
        this.defaultFoodFuelSeconds = Math.max(0, plugin.getConfig().getInt("chunk-loader.default-food-fuel-seconds", 60));

        loadFuelTable();
        reconcileTickets();
    }

    private void loadFuelTable() {
        configuredFuels.clear();
        // 內建預設燃料（秒數）
        configuredFuels.put(Material.COAL, 180);
        configuredFuels.put(Material.CHARCOAL, 180);
        configuredFuels.put(Material.COAL_BLOCK, 1800);
        configuredFuels.put(Material.DRIED_KELP_BLOCK, 600);
        configuredFuels.put(Material.BLAZE_POWDER, 300);
        configuredFuels.put(Material.BLAZE_ROD, 600);
        configuredFuels.put(Material.AMETHYST_SHARD, 300);
        configuredFuels.put(Material.ENDER_PEARL, 900);
        configuredFuels.put(Material.ENDER_EYE, 1800);
        configuredFuels.put(Material.NETHER_STAR, 28800);
        configuredFuels.put(Material.BREAD, 120);
        configuredFuels.put(Material.BAKED_POTATO, 120);
        configuredFuels.put(Material.COOKED_BEEF, 150);
        configuredFuels.put(Material.COOKED_PORKCHOP, 150);
        configuredFuels.put(Material.COOKED_MUTTON, 130);
        configuredFuels.put(Material.COOKED_CHICKEN, 120);
        configuredFuels.put(Material.COOKED_SALMON, 120);
        configuredFuels.put(Material.COOKED_COD, 120);
        configuredFuels.put(Material.PUMPKIN_PIE, 150);
        configuredFuels.put(Material.GOLDEN_CARROT, 300);
        configuredFuels.put(Material.GOLDEN_APPLE, 1200);
        configuredFuels.put(Material.ENCHANTED_GOLDEN_APPLE, 7200);

        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("chunk-loader.fuels");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                Material mat = Material.matchMaterial(key.trim().toUpperCase(Locale.ROOT));
                int seconds = sec.getInt(key, 0);
                if (mat != null && !mat.isAir()) {
                    if (seconds > 0) {
                        configuredFuels.put(mat, seconds);
                    } else {
                        configuredFuels.remove(mat);
                    }
                }
            }
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public long getMaxFuelSeconds() {
        return maxFuelSeconds;
    }

    public double getBurnMultiplier(int radius) {
        return switch (radius) {
            case 2 -> burnMultiplierRadius2;
            case 1 -> burnMultiplierRadius1;
            default -> burnMultiplierRadius0;
        };
    }

    /**
     * 計算單個物品可提供的燃料秒數（回傳 0 代表不支援作為燃料）。
     * 自動排除 Slimefun 自訂物品，防止誤燒珍貴黏液食物／道具。
     */
    public int getFuelSecondsPerItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return 0;
        }
        try {
            if (SlimefunItem.getByItem(stack) != null) {
                return 0;
            }
        } catch (Throwable ignored) {
        }
        Material mat = stack.getType();
        Integer explicit = configuredFuels.get(mat);
        if (explicit != null && explicit > 0) {
            return explicit;
        }
        if (defaultFoodFuelSeconds > 0 && mat.isEdible()) {
            return defaultFoodFuelSeconds;
        }
        return 0;
    }

    public RuntimeState getRuntimeState(ChunkLoaderRecord record) {
        if (!featureEnabled || !record.isEnabled()) {
            return RuntimeState.PAUSED;
        }
        if (record.getFuelSeconds() <= 0.0) {
            return RuntimeState.OUT_OF_FUEL;
        }
        if (!record.isKeepLoadedOffline() && !isOwnerOnline(record.getOwnerUuid())) {
            return RuntimeState.OWNER_OFFLINE;
        }
        return RuntimeState.ACTIVE;
    }

    private boolean isOwnerOnline(UUID ownerUuid) {
        Player p = Bukkit.getPlayer(ownerUuid);
        return p != null && p.isOnline();
    }

    private void tickOneSecond() {
        if (!featureEnabled || loaders.isEmpty()) {
            return;
        }

        boolean needsReconcile = false;
        for (ChunkLoaderRecord record : loaders.values()) {
            if (!record.isEnabled()) {
                continue;
            }
            if (!record.isKeepLoadedOffline() && !isOwnerOnline(record.getOwnerUuid())) {
                continue;
            }

            if (record.getFuelSeconds() <= 0.0) {
                if (tryAutoConsumeOne(record)) {
                    dirty = true;
                    needsReconcile = true;
                }
                continue;
            }

            double burn = getBurnMultiplier(record.getRadius());
            double next = record.getFuelSeconds() - burn;
            if (next <= 0.0) {
                record.setFuelSeconds(0.0);
                // 時間耗盡瞬間自動從緩存區補充 1 個燃料，無縫維持區塊票券
                if (!tryAutoConsumeOne(record)) {
                    needsReconcile = true;
                }
            } else {
                record.setFuelSeconds(next);
                // 快耗盡（<= 5 秒消耗量）時提前補吃 1 個燃料，確保畫面平順
                if (next <= burn * 5.0) {
                    tryAutoConsumeOne(record);
                }
            }
            dirty = true;
        }

        if (needsReconcile) {
            reconcileTickets();
        }

        ticksSinceSave++;
        if (dirty && ticksSinceSave >= 30) {
            ticksSinceSave = 0;
            dirty = false;
            repository.replaceAllAsync(loaders.values());
        }
    }

    /**
     * 根據目前所有加載器的即時狀態，精準同步各世界的 plugin chunk tickets。
     */
    public void reconcileTickets() {
        Map<String, Set<Long>> desired = new HashMap<>();

        if (featureEnabled) {
            for (ChunkLoaderRecord record : loaders.values()) {
                if (getRuntimeState(record) != RuntimeState.ACTIVE) {
                    continue;
                }
                World world = Bukkit.getWorld(record.getWorldName());
                if (world == null) {
                    continue;
                }
                Set<Long> worldSet = desired.computeIfAbsent(record.getWorldName(), k -> new HashSet<>());
                int cx = record.getChunkX();
                int cz = record.getChunkZ();
                int r = record.getRadius();
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        worldSet.add(packChunkKey(cx + dx, cz + dz));
                    }
                }
            }
        }

        // 移除不再需要的 tickets
        Set<String> allWorlds = new HashSet<>(activeTickets.keySet());
        allWorlds.addAll(desired.keySet());

        for (String worldName : allWorlds) {
            World world = Bukkit.getWorld(worldName);
            Set<Long> currentSet = activeTickets.computeIfAbsent(worldName, k -> new HashSet<>());
            Set<Long> targetSet = desired.getOrDefault(worldName, Set.of());

            if (world == null) {
                currentSet.clear();
                continue;
            }

            // 卸載多餘的
            Set<Long> toRemove = new HashSet<>(currentSet);
            toRemove.removeAll(targetSet);
            for (long packed : toRemove) {
                world.removePluginChunkTicket(unpackChunkX(packed), unpackChunkZ(packed), plugin);
                currentSet.remove(packed);
            }

            // 加入新增的
            for (long packed : targetSet) {
                if (currentSet.add(packed)) {
                    world.addPluginChunkTicket(unpackChunkX(packed), unpackChunkZ(packed), plugin);
                }
            }
        }
    }

    public boolean canPlaceLoader(Player player, Block block, boolean advanced) {
        if (!featureEnabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-disabled",
                    "&c區塊加載器功能目前已停用。");
            return false;
        }
        if (!canManageAtLocation(player, block.getLocation(), null)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-no-land-permission",
                    "&c你在此領地沒有建築權限，無法放置區塊加載器。");
            return false;
        }
        if (!player.hasPermission("sfutilitybridge.chunkloader.bypass")) {
            int limit = advanced ? maxAdvancedPerPlayer : maxBasicPerPlayer;
            int currentCount = countPlayerLoaders(player.getUniqueId(), advanced);
            if (currentCount >= limit) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-limit-reached",
                        "&c你已達到「%type%」放置上限（%current%/%max%）。",
                        s -> s.replace("%type%", advanced ? "進階區塊加載器" : "區塊加載器")
                                .replace("%current%", String.valueOf(currentCount))
                                .replace("%max%", String.valueOf(limit)));
                return false;
            }
        }
        return true;
    }

    public void registerPlacedLoader(Player player, Block block, boolean advanced) {
        String key = ChunkLoaderRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ChunkLoaderRecord record = new ChunkLoaderRecord(
                key,
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                player.getUniqueId(),
                player.getName(),
                advanced,
                0,
                true,
                false,
                0.0
        );
        loaders.put(key, record);
        saveNowAsync();
        BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-placed",
                "&a已放置 &e%type%&a！請右鍵開啟管理介面並投入燃料（煤炭、終界珍珠或原版食物）即可啟動載入。",
                s -> s.replace("%type%", advanced ? "進階區塊加載器" : "區塊加載器"));
    }

    public void unregisterBrokenLoader(Block block) {
        if (block == null) {
            return;
        }
        String key = ChunkLoaderRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        ChunkLoaderRecord removed = loaders.remove(key);
        if (removed != null) {
            dropFuelBuffer(removed, block.getLocation());
            reconcileTickets();
            saveNowAsync();
        }
    }

    public ChunkLoaderRecord getLoaderAt(Block block) {
        if (block == null) {
            return null;
        }
        return loaders.get(ChunkLoaderRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public int countPlayerLoaders(UUID ownerUuid, boolean advanced) {
        int count = 0;
        for (ChunkLoaderRecord r : loaders.values()) {
            if (r.getOwnerUuid().equals(ownerUuid) && r.isAdvanced() == advanced) {
                count++;
            }
        }
        return count;
    }

    public boolean canManageLoader(Player player, ChunkLoaderRecord record) {
        if (player == null || record == null) {
            return false;
        }
        if (player.getUniqueId().equals(record.getOwnerUuid()) || player.hasPermission("sfutilitybridge.admin")) {
            return true;
        }
        Location loc = record.toLocation();
        return loc != null && canManageAtLocation(player, loc, record);
    }

    private boolean canManageAtLocation(Player player, Location loc, ChunkLoaderRecord record) {
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager == null || !claimManager.settings().isEnabled()) {
            return record == null || player.getUniqueId().equals(record.getOwnerUuid());
        }
        Claim claim = claimManager.getClaimAt(loc);
        if (claim == null) {
            return record == null || player.getUniqueId().equals(record.getOwnerUuid());
        }
        return claimManager.flagResolver().isAllowed(player, claim, LandFlag.BUILD);
    }

    public void openManagementMenu(Player player, Block block) {
        if (!featureEnabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-disabled",
                    "&c區塊加載器功能目前已停用。");
            return;
        }
        ChunkLoaderRecord record = getLoaderAt(block);
        if (record == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-data-missing",
                    "&c找不到此區塊加載器的資料，請破壞後重新放置。");
            return;
        }
        if (!canManageLoader(player, record)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.chunk-loader-not-owner",
                    "&c只有加載器主人（%owner%）或領地受信任成員可以管理此區塊加載器。",
                    s -> s.replace("%owner%", record.getOwnerName()));
            return;
        }
        if (player.getUniqueId().equals(record.getOwnerUuid())) {
            record.setOwnerName(player.getName());
        }
        new ChunkLoaderMenu(plugin, this, player, record).open();
    }

    /**
     * 嘗試從燃料緩存區自動消耗 1 個支援燃料補充運轉時間。
     * 回傳 true 代表成功補充。
     */
    public boolean tryAutoConsumeOne(ChunkLoaderRecord record) {
        if (record == null) {
            return false;
        }
        double current = record.getFuelSeconds();
        if (current >= maxFuelSeconds) {
            return false;
        }
        ItemStack[] buffer = record.getFuelBuffer();
        for (int i = 0; i < buffer.length; i++) {
            ItemStack stack = buffer[i];
            int sec = getFuelSecondsPerItem(stack);
            if (sec <= 0) {
                continue;
            }
            if (current + sec > maxFuelSeconds && current > 0.0) {
                continue;
            }
            double added = Math.min(sec, maxFuelSeconds - current);
            if (added <= 0.0) {
                continue;
            }
            int remain = stack.getAmount() - 1;
            if (remain <= 0) {
                buffer[i] = null;
            } else {
                stack.setAmount(remain);
            }
            record.setFuelSeconds(current + added);
            return true;
        }
        return false;
    }

    /**
     * 將指定物品最多 {@code maxAmount} 個放入燃料緩存區，回傳實際放入數量（不更動 {@code source}）。
     * 優先疊加到既有同類物品格，再填入空格；若加載器原本已耗盡燃料則立即自動補充 1 個。
     */
    public int insertFuelIntoBuffer(ChunkLoaderRecord record, ItemStack source, int maxAmount) {
        if (record == null || source == null || source.getType().isAir() || maxAmount <= 0) {
            return 0;
        }
        if (getFuelSecondsPerItem(source) <= 0) {
            return 0;
        }
        int remaining = Math.min(maxAmount, source.getAmount());
        int inserted = 0;
        ItemStack[] buffer = record.getFuelBuffer();
        int maxStack = Math.max(1, source.getMaxStackSize());

        // 第一輪：疊加至既有相同物品格
        for (int i = 0; i < buffer.length && remaining > 0; i++) {
            ItemStack slotItem = buffer[i];
            if (slotItem == null || slotItem.getType().isAir() || !slotItem.isSimilar(source)) {
                continue;
            }
            int space = maxStack - slotItem.getAmount();
            if (space <= 0) {
                continue;
            }
            int add = Math.min(space, remaining);
            slotItem.setAmount(slotItem.getAmount() + add);
            remaining -= add;
            inserted += add;
        }

        // 第二輪：填入空格
        for (int i = 0; i < buffer.length && remaining > 0; i++) {
            ItemStack slotItem = buffer[i];
            if (slotItem != null && !slotItem.getType().isAir() && slotItem.getAmount() > 0) {
                continue;
            }
            int add = Math.min(maxStack, remaining);
            ItemStack placed = source.clone();
            placed.setAmount(add);
            buffer[i] = placed;
            remaining -= add;
            inserted += add;
        }

        if (inserted > 0) {
            onFuelBufferChanged(record);
        }
        return inserted;
    }

    /**
     * 從燃料緩存區指定格位取出最多 {@code maxAmount} 個回到玩家背包（背包滿則保留在緩存區，絕不吞物品）。
     */
    public int takeFuelFromBuffer(ChunkLoaderRecord record, int bufferSlot, Player player, int maxAmount) {
        if (record == null || player == null || maxAmount <= 0) {
            return 0;
        }
        ItemStack slotItem = record.getFuelBufferItem(bufferSlot);
        if (slotItem == null || slotItem.getType().isAir() || slotItem.getAmount() <= 0) {
            return 0;
        }
        int want = Math.min(maxAmount, slotItem.getAmount());
        ItemStack toGive = slotItem.clone();
        toGive.setAmount(want);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(toGive);
        int notFit = 0;
        for (ItemStack leftover : leftovers.values()) {
            if (leftover != null && !leftover.getType().isAir()) {
                notFit += leftover.getAmount();
            }
        }
        int moved = want - notFit;
        if (moved <= 0) {
            return 0;
        }
        int remain = slotItem.getAmount() - moved;
        if (remain <= 0) {
            record.setFuelBufferItem(bufferSlot, null);
        } else {
            slotItem.setAmount(remain);
        }
        saveNowAsync();
        return moved;
    }

    public void onFuelBufferChanged(ChunkLoaderRecord record) {
        if (record == null) {
            return;
        }
        if (record.isEnabled()
                && record.getFuelSeconds() <= 0.0
                && (record.isKeepLoadedOffline() || isOwnerOnline(record.getOwnerUuid()))) {
            tryAutoConsumeOne(record);
        }
        reconcileTickets();
        saveNowAsync();
    }

    /**
     * 將燃料緩存區內尚未消耗的物品全部自然掉落在指定座標，並清空緩存區。
     */
    public void dropFuelBuffer(ChunkLoaderRecord record, Location location) {
        if (record == null || location == null || location.getWorld() == null) {
            return;
        }
        World world = location.getWorld();
        Location dropLoc = location.clone().add(0.5, 0.5, 0.5);
        ItemStack[] buffer = record.getFuelBuffer();
        for (int i = 0; i < buffer.length; i++) {
            ItemStack item = buffer[i];
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                world.dropItemNaturally(dropLoc, item.clone());
                buffer[i] = null;
            }
        }
    }

    /**
     * 投入燃料，回傳實際增加的秒數（若已達上限或非有效燃料則回傳 0）。
     */
    public double addFuelSeconds(ChunkLoaderRecord record, double secondsToAdd) {
        if (record == null || secondsToAdd <= 0) {
            return 0;
        }
        double current = record.getFuelSeconds();
        if (current >= maxFuelSeconds) {
            return 0;
        }
        double added = Math.min(secondsToAdd, maxFuelSeconds - current);
        record.setFuelSeconds(current + added);
        reconcileTickets();
        saveNowAsync();
        return added;
    }

    public void markModifiedAndReconcile() {
        reconcileTickets();
        saveNowAsync();
    }

    public void saveNowAsync() {
        dirty = false;
        ticksSinceSave = 0;
        repository.replaceAllAsync(loaders.values());
    }

    /**
     * 顯示該區塊加載器覆蓋範圍的外框粒子特效（持續 10 秒，僅該玩家可見）。
     */
    public void showBoundaryPreview(Player player, ChunkLoaderRecord record) {
        if (player == null || record == null) {
            return;
        }
        World world = Bukkit.getWorld(record.getWorldName());
        if (world == null || !world.equals(player.getWorld())) {
            return;
        }
        int r = record.getRadius();
        int minX = (record.getChunkX() - r) << 4;
        int maxX = ((record.getChunkX() + r + 1) << 4);
        int minZ = (record.getChunkZ() - r) << 4;
        int maxZ = ((record.getChunkZ() + r + 1) << 4);
        double baseY = Math.max(world.getMinHeight() + 1, Math.min(world.getMaxHeight() - 2, player.getLocation().getY() + 1.0));
        Particle.DustOptions dust = new Particle.DustOptions(record.isAdvanced() ? Color.fromRGB(180, 80, 255) : Color.fromRGB(60, 220, 255), 1.4f);

        final int[] count = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!player.isOnline() || !player.getWorld().equals(world) || count[0]++ >= 20) {
                task.cancel();
                return;
            }
            int step = r >= 2 ? 4 : 2;
            for (int x = minX; x <= maxX; x += step) {
                player.spawnParticle(Particle.DUST, x + 0.0, baseY, minZ + 0.0, 1, 0, 0, 0, 0, dust);
                player.spawnParticle(Particle.DUST, x + 0.0, baseY, maxZ + 0.0, 1, 0, 0, 0, 0, dust);
            }
            for (int z = minZ; z <= maxZ; z += step) {
                player.spawnParticle(Particle.DUST, minX + 0.0, baseY, z + 0.0, 1, 0, 0, 0, 0, dust);
                player.spawnParticle(Particle.DUST, maxX + 0.0, baseY, z + 0.0, 1, 0, 0, 0, 0, dust);
            }
        }, 0L, 10L);
    }

    public static String formatDuration(double rawSeconds) {
        long total = Math.max(0L, (long) Math.floor(rawSeconds));
        long days = total / 86400L;
        long hours = (total % 86400L) / 3600L;
        long minutes = (total % 3600L) / 60L;
        long seconds = total % 60L;
        if (days > 0) {
            return days + "天 " + hours + "時 " + minutes + "分";
        }
        if (hours > 0) {
            return hours + "時 " + minutes + "分 " + seconds + "秒";
        }
        if (minutes > 0) {
            return minutes + "分 " + seconds + "秒";
        }
        return seconds + "秒";
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, this::reconcileTickets, 5L);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, this::reconcileTickets, 2L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        cleanupExplodedBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        cleanupExplodedBlocks(event.blockList());
    }

    private void cleanupExplodedBlocks(List<Block> blocks) {
        boolean removed = false;
        for (Block block : blocks) {
            String key = ChunkLoaderRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
            ChunkLoaderRecord rec = loaders.remove(key);
            if (rec != null) {
                dropFuelBuffer(rec, block.getLocation());
                removed = true;
            }
        }
        if (removed) {
            reconcileTickets();
            saveNowAsync();
        }
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        for (World world : Bukkit.getWorlds()) {
            try {
                world.removePluginChunkTickets(plugin);
            } catch (Throwable ignored) {
            }
        }
        activeTickets.clear();
        repository.replaceAllSync(loaders.values());
    }

    private static long packChunkKey(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
    }

    private static int unpackChunkX(long packed) {
        return (int) (packed >> 32);
    }

    private static int unpackChunkZ(long packed) {
        return (int) packed;
    }
}
