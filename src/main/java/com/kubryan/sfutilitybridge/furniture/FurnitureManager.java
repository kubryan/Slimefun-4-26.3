package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.DisplaySlotSpec;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.RecipeIngredient;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.DisplaySlotEntry;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.music.MusicLibrary;
import com.kubryan.sfutilitybridge.music.MusicModels;
import com.kubryan.sfutilitybridge.music.MusicModule;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 傢俱系統核心協調器（實作 {@link BridgeModule} 支援分模組熱重載）。
 * <p>
 * 統籌：定義管理、資料庫持久化、領地／Slimefun 保護驗證、放置／互動／編輯／微耗變體切換／安全收回、
 * 48 格視距休眠與分批生成佇列、壁爐／落地鐘／留聲機氛圍特效以及雙端 UI 分派。
 */
public final class FurnitureManager implements BridgeModule {

    public static final String PERM_USE = "sfutilitybridge.furniture.use";
    public static final String PERM_ADMIN = "sfutilitybridge.furniture.admin";
    public static final String PERM_BYPASS = "sfutilitybridge.furniture.bypass";

    private final SFUtilityBridge plugin;
    private final FurnitureRegistry registry;
    private final FurnitureRepository repository;
    private final FurnitureRenderer renderer;
    private final FurnitureSeatManager seatManager;
    private final FurnitureSlimefunRegistry slimefunRegistry;
    private final FurnitureMusicContextProvider musicContextProvider;
    private final BoardGameManager boardGameManager;

    private final Map<UUID, FurnitureInstance> instancesById = new ConcurrentHashMap<>();
    private final Map<BlockKey, UUID> cellToInstanceId = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> chunkIndex = new ConcurrentHashMap<>();
    private final Set<UUID> layoutModePlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> interactDebounceMs = new ConcurrentHashMap<>();
    private final Queue<UUID> pendingSpawnQueue = new ArrayDeque<>();
    private final Set<UUID> pendingSpawnSet = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> lastChimedHourByWorld = new ConcurrentHashMap<>();

    // 設定值
    private volatile boolean enabled = true;
    private volatile int maxPerChunk = FurniturePolicy.DEFAULT_MAX_PER_CHUNK;
    private volatile int renderDistance = 48;
    private volatile int spawnBatchPerTick = 8;
    private volatile float maxOffset = FurniturePolicy.DEFAULT_MAX_OFFSET;
    private volatile float nudgeStep = FurniturePolicy.DEFAULT_NUDGE_STEP;
    private volatile float rotateStepDegrees = FurniturePolicy.DEFAULT_ROTATE_STEP_DEGREES;
    private volatile boolean variantCostEnabled = true;
    private volatile int musicDefaultRadius = 16;
    private volatile int musicMaxRadius = 32;

    private BukkitTask visibilityTask;
    private BukkitTask batchSpawnTask;
    private BukkitTask ambienceTask;
    private boolean started = false;

    public FurnitureManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.registry = new FurnitureRegistry();
        this.repository = new FurnitureRepository(plugin);
        this.renderer = new FurnitureRenderer(plugin);
        this.seatManager = new FurnitureSeatManager(plugin);
        this.slimefunRegistry = new FurnitureSlimefunRegistry(plugin, registry);
        this.musicContextProvider = new FurnitureMusicContextProvider(this);
        this.boardGameManager = new BoardGameManager(plugin, this);
        reloadConfigSettings();
    }

    @Override
    public String id() {
        return "furniture";
    }

    @Override
    public String displayName() {
        return "傢俱裝潢系統";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public FurnitureRegistry getRegistry() {
        return registry;
    }

    public FurnitureRenderer getRenderer() {
        return renderer;
    }

    public FurnitureSeatManager getSeatManager() {
        return seatManager;
    }

    public FurnitureSlimefunRegistry getSlimefunRegistry() {
        return slimefunRegistry;
    }

    public FurnitureMusicContextProvider getMusicContextProvider() {
        return musicContextProvider;
    }

    public BoardGameManager getBoardGameManager() {
        return boardGameManager;
    }

    public int getMaxPerChunk() {
        return maxPerChunk;
    }

    public float getMaxOffset() {
        return maxOffset;
    }

    public float getNudgeStep() {
        return nudgeStep;
    }

    public float getRotateStepDegrees() {
        return rotateStepDegrees;
    }

    public boolean isVariantCostEnabled() {
        return variantCostEnabled;
    }

    public int getMusicMaxRadius() {
        return musicMaxRadius;
    }

    public int getTotalPlacedCount() {
        return instancesById.size();
    }

    public int getSpawnedCount() {
        return renderer.spawnedInstanceCount();
    }

    public boolean isUsingDatabase() {
        return repository.isUsingDatabase();
    }

    public void registerSlimefunItems() {
        if (!enabled) {
            return;
        }
        slimefunRegistry.registerAll();
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;
        reloadConfigSettings();
        if (!enabled) {
            return;
        }

        // 先清除任何崩潰殘留實體
        renderer.sweepOrphanedEntitiesInAllWorlds();

        // 載入持久化資料並建立空間索引
        List<FurnitureInstance> loaded = repository.initializeAndLoadAll();
        for (FurnitureInstance inst : loaded) {
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def == null) {
                continue;
            }
            recomputeInstanceCells(inst, def);
            indexInstance(inst);
        }

        // 註冊留聲機音樂情境提供者
        MusicModule musicModule = plugin.getMusicModule();
        if (musicModule != null) {
            musicModule.registerContextProvider(musicContextProvider);
        }

        // 啟動客廳棋盤桌協調器
        boardGameManager.start();

        // 延遲 10 tick 開始視距與排程，確保世界與區塊就緒
        startSchedulers();
        plugin.getLogger().info("[Furniture] 已載入 " + instancesById.size() + " 件已放置傢俱（"
                + (repository.isUsingDatabase() ? "Database" : "YAML 備援") + "），內建＋自訂規格共 "
                + registry.catalogDefinitions().size() + " 款。");
    }

    @Override
    public void reload() {
        reloadConfigSettings();
        if (!enabled) {
            boardGameManager.getRenderer().despawnAll();
            renderer.despawnAll();
            seatManager.shutdown();
            return;
        }
        // 重新套用已生成傢俱的外觀（例如調整了 YAML model-overrides）
        for (FurnitureInstance inst : instancesById.values()) {
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def != null && renderer.isSpawned(inst.instanceId())) {
                renderer.spawnOrRefresh(inst, def);
                if (def.boardGameTable()) {
                    boardGameManager.onTableTransformed(inst);
                }
            }
        }
    }

    public void shutdown() {
        cancelSchedulers();
        boardGameManager.shutdown();
        seatManager.shutdown();
        layoutModePlayers.clear();
        interactDebounceMs.clear();
        pendingSpawnQueue.clear();
        pendingSpawnSet.clear();
        renderer.despawnAll();
        renderer.sweepOrphanedEntitiesInAllWorlds();
        repository.flushAllSync(instancesById.values());
        started = false;
    }

    private void reloadConfigSettings() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("furniture");
        this.enabled = sec == null || sec.getBoolean("enabled", true);
        this.maxPerChunk = sec != null ? Math.max(1, sec.getInt("max-per-chunk", FurniturePolicy.DEFAULT_MAX_PER_CHUNK))
                : FurniturePolicy.DEFAULT_MAX_PER_CHUNK;
        this.renderDistance = sec != null ? Math.max(16, Math.min(128, sec.getInt("render-distance", 48))) : 48;
        this.spawnBatchPerTick = sec != null ? Math.max(1, Math.min(32, sec.getInt("spawn-batch-per-tick", 8))) : 8;
        this.maxOffset = sec != null ? (float) Math.max(0.0625, Math.min(0.45, sec.getDouble("max-offset", FurniturePolicy.DEFAULT_MAX_OFFSET)))
                : FurniturePolicy.DEFAULT_MAX_OFFSET;
        this.nudgeStep = sec != null ? (float) Math.max(0.015625, Math.min(0.25, sec.getDouble("nudge-step", FurniturePolicy.DEFAULT_NUDGE_STEP)))
                : FurniturePolicy.DEFAULT_NUDGE_STEP;
        this.rotateStepDegrees = sec != null ? (float) Math.max(5.0, Math.min(90.0, sec.getDouble("rotate-step-degrees", FurniturePolicy.DEFAULT_ROTATE_STEP_DEGREES)))
                : FurniturePolicy.DEFAULT_ROTATE_STEP_DEGREES;
        this.variantCostEnabled = sec == null || sec.getBoolean("variant-cost-enabled", true);
        this.musicDefaultRadius = sec != null ? Math.max(4, Math.min(32, sec.getInt("music-default-radius", 16))) : 16;
        this.musicMaxRadius = sec != null ? Math.max(8, Math.min(48, sec.getInt("music-max-radius", 32))) : 32;
        this.registry.reloadFromSection(sec);
        if (this.boardGameManager != null) {
            this.boardGameManager.reloadConfigSettings();
        }
    }

    // ==================== 空間索引與查詢 ====================

    private void recomputeInstanceCells(FurnitureInstance inst, FurnitureDefinition def) {
        List<BlockKey> cells = FurniturePolicy.computeOccupiedCells(inst.anchor(), def.footprintCells(), inst.yawDegrees());
        inst.setOccupiedCells(cells);
        inst.setLightCell(FurniturePolicy.computeLightCell(inst.anchor(), def.lightCellOffset(), inst.yawDegrees()));
    }

    private void indexInstance(FurnitureInstance inst) {
        instancesById.put(inst.instanceId(), inst);
        for (BlockKey cell : inst.occupiedCells()) {
            cellToInstanceId.put(cell, inst.instanceId());
        }
        if (inst.lightCell() != null) {
            cellToInstanceId.put(inst.lightCell(), inst.instanceId());
        }
        chunkIndex.computeIfAbsent(inst.anchor().chunkKey(), k -> ConcurrentHashMap.newKeySet())
                .add(inst.instanceId());
    }

    private void unindexInstance(FurnitureInstance inst) {
        instancesById.remove(inst.instanceId());
        for (BlockKey cell : inst.occupiedCells()) {
            cellToInstanceId.remove(cell, inst.instanceId());
        }
        if (inst.lightCell() != null) {
            cellToInstanceId.remove(inst.lightCell(), inst.instanceId());
        }
        Set<UUID> set = chunkIndex.get(inst.anchor().chunkKey());
        if (set != null) {
            set.remove(inst.instanceId());
            if (set.isEmpty()) {
                chunkIndex.remove(inst.anchor().chunkKey(), set);
            }
        }
    }

    @Nullable
    public FurnitureInstance getById(@Nullable UUID instanceId) {
        return instanceId == null ? null : instancesById.get(instanceId);
    }

    @Nullable
    public FurnitureInstance getAtBlock(@Nullable Block block) {
        if (block == null) {
            return null;
        }
        BlockKey key = new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        UUID id = cellToInstanceId.get(key);
        return id != null ? instancesById.get(id) : null;
    }

    /** 依玩家準星於 5.5 格內搜尋最近的傢俱（方便 /furniture edit 鎖定無碰撞飾品）。 */
    @Nullable
    public FurnitureInstance findLookedAtFurniture(Player player) {
        if (player == null || !player.isOnline()) {
            return null;
        }
        Location eye = player.getEyeLocation();
        org.bukkit.util.Vector dir = eye.getDirection().normalize();
        World world = eye.getWorld();
        if (world == null) {
            return null;
        }
        for (double dist = 0.5; dist <= 5.5; dist += 0.25) {
            Location probe = eye.clone().add(dir.clone().multiply(dist));
            BlockKey key = new BlockKey(world.getName(), probe.getBlockX(), probe.getBlockY(), probe.getBlockZ());
            UUID id = cellToInstanceId.get(key);
            if (id != null) {
                FurnitureInstance found = instancesById.get(id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    public int countInChunk(String chunkKey) {
        Set<UUID> set = chunkIndex.get(chunkKey);
        return set == null ? 0 : set.size();
    }

    // ==================== 佈置模式管理 ====================

    public boolean isLayoutMode(Player player) {
        return player != null && layoutModePlayers.contains(player.getUniqueId());
    }

    public boolean toggleLayoutMode(Player player) {
        if (player == null) {
            return false;
        }
        UUID uid = player.getUniqueId();
        if (layoutModePlayers.remove(uid)) {
            player.sendMessage(BaseMenu.colorizeItemText("&7[傢俱] 已關閉「&f佈置模式&7」，點擊傢俱恢復日常互動。"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
            return false;
        }
        layoutModePlayers.add(uid);
        player.sendMessage(BaseMenu.colorizeItemText("&a[傢俱] 已開啟「&e佈置模式&a」▸ 點擊任意有權限的傢俱將直接開啟編輯面板！"));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
        return true;
    }

    public void clearPlayerTransientState(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        layoutModePlayers.remove(playerUuid);
        interactDebounceMs.remove(playerUuid);
    }

    public boolean checkDebounce(Player player) {
        long now = System.currentTimeMillis();
        Long prev = interactDebounceMs.put(player.getUniqueId(), now);
        return prev == null || (now - prev) >= 160L;
    }

    // ==================== 權限與狀態驗證（全伺服器端） ====================

    public boolean canUseSystem(Player player) {
        if (!enabled || player == null || !player.isOnline()) {
            return false;
        }
        if (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.ADVENTURE) {
            return false;
        }
        SoulProjectionManager soul = plugin.getSoulProjectionManager();
        if (soul != null && soul.isProjecting(player)) {
            return false;
        }
        return player.hasPermission(PERM_USE);
    }

    public boolean isReachable(Player player, FurnitureInstance inst) {
        if (player == null || inst == null || !player.isOnline()) {
            return false;
        }
        World w = Bukkit.getWorld(inst.anchor().world());
        if (w == null || !w.equals(player.getWorld())) {
            return false;
        }
        if (!w.isChunkLoaded(inst.anchor().x() >> 4, inst.anchor().z() >> 4)) {
            return false;
        }
        Location center = new Location(w, inst.anchor().x() + 0.5, inst.anchor().y() + 0.5, inst.anchor().z() + 0.5);
        return player.getEyeLocation().distanceSquared(center) <= FurniturePolicy.MAX_INTERACT_DISTANCE_SQUARED;
    }

    /** 驗證領地與 Slimefun 保護權限（PLACE/DESTROY/CONTAINER/USE 精細分流）。 */
    public boolean checkRegionPermission(Player player, Block block, LandFlag flag, boolean silent) {
        if (player == null || block == null) {
            return false;
        }
        if (player.hasPermission(PERM_BYPASS)) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                boolean allowed;
                if (flag == LandFlag.PLACE || flag == LandFlag.DESTROY) {
                    allowed = LandProtectionListener.canBreakOrPlace(cm, player, claim, flag);
                } else {
                    allowed = cm.flagResolver().isAllowed(player, claim, flag);
                }
                if (!allowed) {
                    if (!silent) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c[傢俱] 你在此領地沒有對應權限（" + flag.name() + "）。"));
                    }
                    return false;
                }
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            try {
                Interaction sfInteraction = switch (flag) {
                    case DESTROY -> Interaction.BREAK_BLOCK;
                    case PLACE -> Interaction.PLACE_BLOCK;
                    default -> Interaction.INTERACT_BLOCK;
                };
                if (!Slimefun.getProtectionManager().hasPermission(player, block, sfInteraction)) {
                    if (!silent) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c[傢俱] 你在此區域沒有操作權限。"));
                    }
                    return false;
                }
            } catch (Throwable ignored) {
                // 軟降級
            }
        }
        return true;
    }

    private boolean isSlimefunBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean hasUnlockedResearch(Player player, String slimefunId) {
        if (player.getGameMode() == GameMode.CREATIVE || player.hasPermission(PERM_BYPASS)) {
            return true;
        }
        try {
            SlimefunItem item = SlimefunItem.getById(slimefunId);
            if (item == null) {
                return true;
            }
            return item.canUse(player, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    // ==================== 放置傢俱 ====================

    public ServiceResult placeFurniture(Player player, ItemStack handItem, Block clicked, BlockFace face) {
        if (!canUseSystem(player)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = slimefunRegistry.resolveFurnitureDefinition(handItem);
        if (def == null) {
            return ServiceResult.fail("furniture.invalid-item", "&c這不是有效的傢俱物品。");
        }
        if (!hasUnlockedResearch(player, def.slimefunId())) {
            return ServiceResult.fail("furniture.research-locked", "&c請先於 Slimefun 指南解鎖「木工與室內裝潢」研究。");
        }
        Block target = resolvePlacementBlock(clicked, face);
        if (target == null) {
            return ServiceResult.fail("furniture.invalid-target", "&c無法在此位置放置傢俱。");
        }

        float yaw = FurniturePolicy.snapPlacementYawFacingPlayer(player.getLocation().getYaw());
        BlockKey anchor = new BlockKey(target.getWorld().getName(), target.getX(), target.getY(), target.getZ());

        // 檢查單區塊上限
        int currentInChunk = countInChunk(anchor.chunkKey());
        if (!player.hasPermission(PERM_BYPASS) && FurniturePolicy.exceedsChunkLimit(currentInChunk, maxPerChunk)) {
            return ServiceResult.fail("furniture.chunk-limit",
                    "&c此區塊已達傢俱數量上限（&f" + maxPerChunk + "&c 件），請移至鄰近區塊擺放。");
        }

        // 計算全部佔用格並逐格檢查保護與可替換性
        List<BlockKey> occupied = FurniturePolicy.computeOccupiedCells(anchor, def.footprintCells(), yaw);
        BlockKey lightCell = FurniturePolicy.computeLightCell(anchor, def.lightCellOffset(), yaw);
        List<BlockKey> allCheckCells = new ArrayList<>(occupied);
        if (lightCell != null && !allCheckCells.contains(lightCell)) {
            allCheckCells.add(lightCell);
        }

        World world = target.getWorld();
        for (BlockKey cell : allCheckCells) {
            if (cell.y() < world.getMinHeight() || cell.y() >= world.getMaxHeight()) {
                return ServiceResult.fail("furniture.out-of-bounds", "&c放置位置超出世界高度範圍。");
            }
            if (cellToInstanceId.containsKey(cell)) {
                return ServiceResult.fail("furniture.occupied", "&c此處空間已有其他傢俱，請換個位置擺放。");
            }
            Block b = world.getBlockAt(cell.x(), cell.y(), cell.z());
            if ((!b.isReplaceable() && b.getType() != Material.WATER) || isSlimefunBlock(b)) {
                return ServiceResult.fail("furniture.blocked", "&c空間不足（被方塊阻擋），請清出足夠空間再放置。");
            }
            if (!checkRegionPermission(player, b, LandFlag.PLACE, false)) {
                return ServiceResult.noPermission();
            }
        }

        // 讀取物品上保留的自訂木種與配色
        FurnitureWoodType wood = slimefunRegistry.readWoodVariant(handItem, def);
        FurnitureDyeColor dye = slimefunRegistry.readDyeVariant(handItem, def);

        // 非創造模式扣除 1 個物品
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (handItem.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                handItem.setAmount(handItem.getAmount() - 1);
            }
        }

        FurnitureInstance inst = new FurnitureInstance(
                UUID.randomUUID(),
                anchor,
                def.id(),
                player.getUniqueId(),
                yaw,
                0f, 0f, 0f,
                wood,
                dye,
                def.defaultActive(),
                null,
                musicDefaultRadius,
                Map.of(),
                System.currentTimeMillis()
        );
        inst.setOccupiedCells(occupied);
        inst.setLightCell(lightCell);

        indexInstance(inst);
        renderer.applyWorldBlocks(inst, def);
        renderer.spawnOrRefresh(inst, def);
        if (def.boardGameTable()) {
            boardGameManager.onTableSpawnedOrVisible(inst);
        }
        repository.saveAsync(inst, instancesById.values());

        world.playSound(target.getLocation().toCenterLocation(), Sound.BLOCK_WOOD_PLACE, 0.9f, 1.05f);
        return ServiceResult.ok("furniture.placed", "&a[傢俱] 已放置「&f" + def.displayName() + "&a」。");
    }

    @Nullable
    private Block resolvePlacementBlock(Block clicked, BlockFace face) {
        if (clicked == null) {
            return null;
        }
        if (clicked.isReplaceable() || clicked.getType() == Material.WATER) {
            return clicked;
        }
        if (face == null || face == BlockFace.SELF) {
            return null;
        }
        return clicked.getRelative(face);
    }

    // ==================== 互動入口分派（主互動 vs 佈置編輯） ====================

    public void handleClickFurniture(Player player, FurnitureInstance inst, boolean forceEdit) {
        handleClickFurniture(player, inst, forceEdit, null);
    }

    public void handleClickFurniture(
            Player player,
            FurnitureInstance inst,
            boolean forceEdit,
            @Nullable Location clickPoint
    ) {
        if (!canUseSystem(player) || inst == null || !isReachable(player, inst)) {
            return;
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null) {
            return;
        }
        boolean wrench = slimefunRegistry.isWrenchItem(player.getInventory().getItemInMainHand());
        if (forceEdit || wrench || isLayoutMode(player)) {
            openEditor(player, inst);
            return;
        }
        handlePrimaryInteraction(player, inst, def, clickPoint);
    }

    private void handlePrimaryInteraction(
            Player player,
            FurnitureInstance inst,
            FurnitureDefinition def,
            @Nullable Location clickPoint
    ) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());

        // 0. 胡桃木棋盤桌 → 一律公開社交（對弈、全息投影與旁觀加油皆不受領地建築權限阻擋）
        if (def.boardGameTable()) {
            boardGameManager.handleTableBlockClick(player, inst);
            return;
        }

        // 1. 木工傢俱工作台 → 開啟分類合成介面
        if (def.workbench()) {
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            openWorkbenchUI(player, FurnitureCategory.LIVING_ROOM);
            return;
        }

        // 2. 花盆 → 若手持合法植物快速插花，否則開啟花盆管理
        if (def.flowerPot()) {
            ItemStack main = player.getInventory().getItemInMainHand();
            if (inst.getDisplayItem(0) == null && !main.getType().isAir()
                    && FurniturePolicy.isValidFlowerPotPlant(main.getType().name())) {
                ServiceResult res = putDisplayItemFromHand(player, inst, 0);
                sendResult(player, res);
                return;
            }
            openDisplaySlotUI(player, inst);
            return;
        }

        // 3. 燈具開關或壁爐點火／熄滅
        if (def.isLightToggleable() || def.fireplace()) {
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            toggleActiveState(player, inst, def);
            return;
        }

        // 4. 古典落地鐘 → 報時
        if (def.clock()) {
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            String formatted = FurniturePolicy.formatMinecraftTime(world.getTime());
            player.sendMessage(BaseMenu.colorizeItemText("&6[古典落地鐘] &f現在遊戲時間：&e" + formatted));
            player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 0.5f, 1.35f);
            return;
        }

        // 5. 復古留聲機 → 開啟選曲／播放面板
        if (def.musicPlayer()) {
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            openGramophoneMusicUI(player, inst);
            return;
        }

        // 6. 同時具備座位與展示格（例如野餐桌）：手持物品開展示格，空手直接入座
        if (def.isSeat() && def.hasDisplaySlots()) {
            ItemStack main = player.getInventory().getItemInMainHand();
            if (!main.getType().isAir()) {
                openDisplaySlotUI(player, inst);
                return;
            }
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            seatManager.sitPlayer(player, inst, def, clickPoint);
            return;
        }

        // 7. 純座椅
        if (def.isSeat()) {
            if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
                return;
            }
            seatManager.sitPlayer(player, inst, def, clickPoint);
            return;
        }

        // 8. 展示架／桌面展示
        if (def.hasDisplaySlots()) {
            openDisplaySlotUI(player, inst);
            return;
        }

        // 9. 純裝飾（如地毯）→ 提示可開啟佈置模式或直接進入編輯（有權限時）
        if (checkRegionPermission(player, anchorBlock, LandFlag.PLACE, true)) {
            openEditor(player, inst);
        } else {
            player.sendMessage(BaseMenu.colorizeItemText("&7[傢俱] 這是一件裝飾品「&f" + def.displayName() + "&7」。"));
        }
    }

    public ServiceResult toggleActiveState(Player player, FurnitureInstance inst, FurnitureDefinition def) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return ServiceResult.fail("furniture.world-missing", "&c所在世界無效。");
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
            return ServiceResult.noPermission();
        }
        boolean next = !inst.active();
        inst.setActive(next);
        renderer.updateLightBlockState(inst, def);
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());

        Location center = anchorBlock.getLocation().toCenterLocation();
        if (def.fireplace()) {
            world.playSound(center, next ? Sound.ITEM_FLINTANDSTEEL_USE : Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 1.0f);
            return ServiceResult.ok("furniture.fireplace-toggled",
                    next ? "&6[壁爐] 已點燃爐火（真實光照 14）。" : "&7[壁爐] 已熄滅爐火。");
        }
        if (def.musicPlayer()) {
            refreshNearbyMusicListeners(inst);
            world.playSound(center, Sound.UI_BUTTON_CLICK, 0.7f, next ? 1.25f : 0.85f);
            return ServiceResult.ok("furniture.music-toggled",
                    next ? "&a[留聲機] 已開始播放音樂（半徑 " + inst.musicRadius() + " 格）。" : "&7[留聲機] 已暫停播放。");
        }
        world.playSound(center, Sound.BLOCK_LEVER_CLICK, 0.6f, next ? 1.2f : 0.8f);
        return ServiceResult.ok("furniture.light-toggled",
                next ? "&e[照明] 已開啟「&f" + def.displayName() + "&e」（亮度 " + def.lightLevel() + "）。"
                        : "&7[照明] 已關閉「&f" + def.displayName() + "&7」。");
    }

    // ==================== 編輯與微耗變體切換 ====================

    public ServiceResult rotateFurniture(Player player, FurnitureInstance inst, float deltaDegrees) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null) {
            return ServiceResult.fail("furniture.unknown", "&c未知的傢俱規格。");
        }
        float newYaw = FurniturePolicy.rotateBy(inst.yawDegrees(), deltaDegrees, rotateStepDegrees);

        // 若多格傢俱跨越 90° 象限導致佔位格改變，驗證新佔位格不衝突
        List<BlockKey> newCells = FurniturePolicy.computeOccupiedCells(inst.anchor(), def.footprintCells(), newYaw);
        BlockKey newLight = FurniturePolicy.computeLightCell(inst.anchor(), def.lightCellOffset(), newYaw);
        if (!newCells.equals(inst.occupiedCells())) {
            World world = Bukkit.getWorld(inst.anchor().world());
            if (world == null) {
                return ServiceResult.fail("furniture.world-missing", "&c世界未載入。");
            }
            for (BlockKey cell : newCells) {
                if (inst.occupiedCells().contains(cell)) {
                    continue;
                }
                if (cellToInstanceId.containsKey(cell)) {
                    return ServiceResult.fail("furniture.rotate-blocked", "&c旋轉後會與其他傢俱重疊，已取消旋轉。");
                }
                Block b = world.getBlockAt(cell.x(), cell.y(), cell.z());
                if ((!b.isReplaceable() && b.getType() != Material.WATER) || isSlimefunBlock(b)) {
                    return ServiceResult.fail("furniture.rotate-blocked", "&c旋轉方向被方塊阻擋，已取消旋轉。");
                }
                if (!checkRegionPermission(player, b, LandFlag.PLACE, false)) {
                    return ServiceResult.noPermission();
                }
            }
            seatManager.ejectAllOnFurniture(inst.instanceId());
            renderer.clearWorldBlocks(inst, def);
            unindexInstance(inst);
            inst.setYawDegrees(newYaw);
            inst.setOccupiedCells(newCells);
            inst.setLightCell(newLight);
            indexInstance(inst);
            renderer.applyWorldBlocks(inst, def);
        } else {
            seatManager.ejectAllOnFurniture(inst.instanceId());
            inst.setYawDegrees(newYaw);
        }

        renderer.spawnOrRefresh(inst, def);
        if (def.boardGameTable()) {
            boardGameManager.onTableTransformed(inst);
        }
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        return ServiceResult.ok("furniture.rotated",
                "&a[傢俱] 已旋轉朝向至 &f" + Math.round(inst.yawDegrees()) + "°&a。");
    }

    public ServiceResult resetYaw(Player player, FurnitureInstance inst) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        float delta = -inst.yawDegrees();
        return rotateFurniture(player, inst, delta);
    }

    public ServiceResult nudgeFurniture(Player player, FurnitureInstance inst, float dx, float dy, float dz) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null) {
            return ServiceResult.fail("furniture.unknown", "&c未知的傢俱規格。");
        }
        float nx = FurniturePolicy.clampOffset(inst.offsetX() + dx, maxOffset);
        float ny = FurniturePolicy.clampOffset(inst.offsetY() + dy, maxOffset);
        float nz = FurniturePolicy.clampOffset(inst.offsetZ() + dz, maxOffset);
        seatManager.ejectAllOnFurniture(inst.instanceId());
        inst.setOffsets(nx, ny, nz);
        renderer.spawnOrRefresh(inst, def);
        if (def.boardGameTable()) {
            boardGameManager.onTableTransformed(inst);
        }
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.45f, 1.15f);
        return ServiceResult.ok("furniture.nudged",
                String.format("&a[傢俱] 已微調偏移至 (&f%.3f, %.3f, %.3f&a)。", nx, ny, nz));
    }

    public ServiceResult resetOffset(Player player, FurnitureInstance inst) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null) {
            return ServiceResult.fail("furniture.unknown", "&c未知的傢俱規格。");
        }
        seatManager.ejectAllOnFurniture(inst.instanceId());
        inst.setOffsets(0f, 0f, 0f);
        renderer.spawnOrRefresh(inst, def);
        if (def.boardGameTable()) {
            boardGameManager.onTableTransformed(inst);
        }
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.0f);
        return ServiceResult.ok("furniture.offset-reset", "&a[傢俱] 已重設為格線對齊中心。");
    }

    /** 切換木種：非創造模式下消耗 1 個對應原版木板，不足不扣料。 */
    public ServiceResult changeWoodType(Player player, FurnitureInstance inst, FurnitureWoodType targetWood) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null || !def.supportsWood()) {
            return ServiceResult.fail("furniture.no-wood", "&e這件傢俱不支援木種切換。");
        }
        if (inst.woodType() == targetWood) {
            return ServiceResult.ok("furniture.wood-same", "&7目前已經是「&f" + targetWood.displayName() + "&7」。");
        }
        if (variantCostEnabled && player.getGameMode() != GameMode.CREATIVE) {
            Material plankMat = FurnitureRenderer.resolveMaterialOrFallback(targetWood.planksMaterial(), Material.OAK_PLANKS);
            if (!consumeVanillaMaterial(player.getInventory(), plankMat, 1)) {
                return ServiceResult.fail("furniture.wood-missing",
                        "&c切換為「&f" + targetWood.displayName() + "&c」需要背包中有 1 個對應木板（" + targetWood.displayName() + "木板）。");
            }
        }
        inst.setWoodType(targetWood);
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.7f, 1.25f);
        return ServiceResult.ok("furniture.wood-changed", "&a[傢俱] 已切換木種為「&f" + targetWood.displayName() + "&a」。");
    }

    /** 切換配色：非創造模式下消耗 1 個對應原版染料，不足不扣料。 */
    public ServiceResult changeDyeColor(Player player, FurnitureInstance inst, FurnitureDyeColor targetDye) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null || !def.supportsDye()) {
            return ServiceResult.fail("furniture.no-dye", "&e這件傢俱不支援換色。");
        }
        if (inst.dyeColor() == targetDye) {
            return ServiceResult.ok("furniture.dye-same", "&7目前已經是「&f" + targetDye.displayName() + "&7」。");
        }
        if (variantCostEnabled && player.getGameMode() != GameMode.CREATIVE) {
            Material dyeMat = FurnitureRenderer.resolveMaterialOrFallback(targetDye.dyeMaterial(), Material.WHITE_DYE);
            if (!consumeVanillaMaterial(player.getInventory(), dyeMat, 1)) {
                return ServiceResult.fail("furniture.dye-missing",
                        "&c切換為「&f" + targetDye.displayName() + "&c」需要背包中有 1 個對應染料。");
            }
        }
        inst.setDyeColor(targetDye);
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.ITEM_DYE_USE, 0.8f, 1.15f);
        return ServiceResult.ok("furniture.dye-changed", "&a[傢俱] 已切換配色為「&f" + targetDye.displayName() + "&a」。");
    }

    // ==================== 展示格與花盆（防複製） ====================

    public ServiceResult putDisplayItemFromHand(Player player, FurnitureInstance inst, int slotIndex) {
        if (!canUseSystem(player) || !isReachable(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null || !def.hasDisplaySlots() || slotIndex < 0 || slotIndex >= def.displaySlots().size()) {
            return ServiceResult.fail("furniture.invalid-slot", "&c無效的展示格。");
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return ServiceResult.fail("furniture.world-missing", "&c世界未載入。");
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.CONTAINER, false)) {
            return ServiceResult.noPermission();
        }
        if (inst.getDisplayItem(slotIndex) != null) {
            return ServiceResult.fail("furniture.slot-full", "&e此展示格已有物品，請先取下再放置新物品。");
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            return ServiceResult.fail("furniture.hand-empty", "&e請將想擺放的物品拿在主手後再點擊放入。");
        }
        if (def.flowerPot() && !FurniturePolicy.isValidFlowerPotPlant(hand.getType().name())) {
            return ServiceResult.fail("furniture.flower-only", "&c花盆僅可放入原版花朵、樹苗、蕨類、蘑菇或竹子等植物！");
        }
        String b64 = renderer.serializeItem(hand);
        if (b64 == null) {
            return ServiceResult.fail("furniture.serialize-failed", "&c無法序列化此物品。");
        }

        // 先扣除主手 1 個物品再寫入展示格（防複製）
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (hand.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                hand.setAmount(hand.getAmount() - 1);
            }
        }
        DisplaySlotSpec spec = def.displaySlots().get(slotIndex);
        inst.putDisplayItem(slotIndex, new DisplaySlotEntry(b64, spec.defaultFlat()));
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.8f, 1.1f);
        return ServiceResult.ok("furniture.display-put", "&a[傢俱] 已將物品擺放至「&f" + spec.label() + "&a」。");
    }

    public ServiceResult takeDisplayItem(Player player, FurnitureInstance inst, int slotIndex) {
        if (!canUseSystem(player) || !isReachable(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null || !def.hasDisplaySlots() || slotIndex < 0 || slotIndex >= def.displaySlots().size()) {
            return ServiceResult.fail("furniture.invalid-slot", "&c無效的展示格。");
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return ServiceResult.fail("furniture.world-missing", "&c世界未載入。");
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.CONTAINER, false)) {
            return ServiceResult.noPermission();
        }

        // 防複製：先移除紀錄再退還物品
        DisplaySlotEntry removed = inst.removeDisplayItem(slotIndex);
        if (removed == null) {
            return ServiceResult.fail("furniture.slot-empty", "&7此展示格目前為空。");
        }
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());

        ItemStack item = renderer.deserializeItem(removed.itemBase64());
        if (item != null) {
            giveOrDrop(player, item);
        }
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, 0.8f, 1.0f);
        return ServiceResult.ok("furniture.display-taken", "&a[傢俱] 已取回展示物品。");
    }

    public ServiceResult toggleDisplaySlotPose(Player player, FurnitureInstance inst, int slotIndex) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null || def.flowerPot() || !def.hasDisplaySlots()) {
            return ServiceResult.fail("furniture.no-pose", "&e此傢俱不支援切換展示姿勢。");
        }
        DisplaySlotEntry cur = inst.getDisplayItem(slotIndex);
        if (cur == null) {
            return ServiceResult.fail("furniture.slot-empty", "&e請先放入物品再切換直立／平放姿勢。");
        }
        boolean nextFlat = !cur.flatPose();
        inst.putDisplayItem(slotIndex, new DisplaySlotEntry(cur.itemBase64(), nextFlat));
        renderer.spawnOrRefresh(inst, def);
        repository.saveAsync(inst, instancesById.values());
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_FRAME_ROTATE_ITEM, 0.7f, 1.2f);
        return ServiceResult.ok("furniture.display-pose",
                "&a[傢俱] 已切換為「&f" + (nextFlat ? "平放桌面" : "直立陳列") + "&a」。");
    }

    // ==================== 留聲機曲庫控制 ====================

    public ServiceResult setGramophoneTrack(Player player, FurnitureInstance inst, String trackId) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return ServiceResult.fail("furniture.world-missing", "&c世界未載入。");
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.USE, false)) {
            return ServiceResult.noPermission();
        }
        inst.setMusicTrackId(trackId);
        inst.setActive(trackId != null && !trackId.isBlank());
        repository.saveAsync(inst, instancesById.values());
        refreshNearbyMusicListeners(inst);
        if (inst.active()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.3f);
            return ServiceResult.ok("furniture.music-selected", "&a[留聲機] 已切換曲目並開始播放！");
        }
        return ServiceResult.ok("furniture.music-stopped", "&7[留聲機] 已停止播放音樂。");
    }

    public ServiceResult adjustGramophoneRadius(Player player, FurnitureInstance inst, int delta) {
        if (!canEditFurniture(player, inst)) {
            return ServiceResult.noPermission();
        }
        int next = Math.max(6, Math.min(musicMaxRadius, inst.musicRadius() + delta));
        inst.setMusicRadius(next);
        repository.saveAsync(inst, instancesById.values());
        refreshNearbyMusicListeners(inst);
        return ServiceResult.ok("furniture.music-radius", "&a[留聲機] 播放半徑已調整為 &f" + next + " &a格。");
    }

    @Nullable
    public FurnitureInstance findNearestActiveGramophone(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return null;
        }
        String worldName = loc.getWorld().getName();
        FurnitureInstance best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (FurnitureInstance inst : instancesById.values()) {
            if (!inst.active() || inst.musicTrackId() == null || inst.musicTrackId().isBlank()) {
                continue;
            }
            if (!worldName.equals(inst.anchor().world())) {
                continue;
            }
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def == null || !def.musicPlayer()) {
                continue;
            }
            double dx = (inst.anchor().x() + 0.5) - loc.getX();
            double dy = (inst.anchor().y() + 0.5) - loc.getY();
            double dz = (inst.anchor().z() + 0.5) - loc.getZ();
            double distSq = dx * dx + dy * dy + dz * dz;
            double maxSq = (double) inst.musicRadius() * inst.musicRadius();
            if (distSq <= maxSq && distSq < bestDistSq) {
                bestDistSq = distSq;
                best = inst;
            }
        }
        return best;
    }

    public void refreshNearbyMusicListeners(FurnitureInstance inst) {
        MusicModule musicModule = plugin.getMusicModule();
        if (musicModule == null || !musicModule.isEnabled()) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Location center = new Location(world, inst.anchor().x() + 0.5, inst.anchor().y() + 0.5, inst.anchor().z() + 0.5);
        double notifyRangeSq = Math.pow(musicMaxRadius + 8, 2);
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(center) <= notifyRangeSq) {
                musicModule.getCoordinator().refreshPlayer(p, true);
            }
        }
    }

    // ==================== 安全收回傢俱（先刪紀錄再發物防複製） ====================

    public ServiceResult pickupFurniture(Player player, FurnitureInstance inst) {
        if (!canUseSystem(player) || inst == null || !isReachable(player, inst)) {
            return ServiceResult.noPermission();
        }
        FurnitureDefinition def = registry.getById(inst.definitionId());
        if (def == null) {
            return ServiceResult.fail("furniture.unknown", "&c未知的傢俱規格。");
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return ServiceResult.fail("furniture.world-missing", "&c世界未載入。");
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.DESTROY, false)) {
            return ServiceResult.noPermission();
        }

        // 防重入防複製：必須確認實例仍存在於 instancesById 中才執行退還
        if (instancesById.get(inst.instanceId()) != inst) {
            return ServiceResult.fail("furniture.already-removed", "&7此傢俱已被收回。");
        }

        // 1. 讓所有乘客安全起身、中止進行中的棋盤桌對局並關閉相關編輯選單
        seatManager.ejectAllOnFurniture(inst.instanceId());
        if (def.boardGameTable()) {
            boardGameManager.onTableRemoved(inst.instanceId());
        }
        closeMenusForInstance(inst.instanceId());

        // 2. 先移除索引、銷毀實體、清除佔位方塊與 DB 紀錄
        unindexInstance(inst);
        renderer.despawn(inst.instanceId());
        renderer.clearWorldBlocks(inst, def);
        repository.deleteAsync(inst.instanceId(), instancesById.values());
        if (def.musicPlayer()) {
            refreshNearbyMusicListeners(inst);
        }

        // 3. 退還所有展示格／花盆內物品
        for (DisplaySlotEntry entry : inst.displayItemsView().values()) {
            ItemStack item = renderer.deserializeItem(entry.itemBase64());
            if (item != null) {
                giveOrDrop(player, item);
            }
        }

        // 4. 發放保留木種／配色 PDC 的傢俱物品
        ItemStack returnedFurniture = slimefunRegistry.createFurnitureItemStack(
                def, inst.woodType(), inst.dyeColor(), 1);
        if (returnedFurniture != null) {
            giveOrDrop(player, returnedFurniture);
        }

        world.playSound(anchorBlock.getLocation().toCenterLocation(), Sound.BLOCK_WOOD_BREAK, 0.8f, 1.0f);
        return ServiceResult.ok("furniture.picked-up",
                "&a[傢俱] 已收回「&f" + def.displayName() + "&a」（已保留自訂外觀並退還展示物品）。");
    }

    private void closeMenusForInstance(UUID instanceId) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            InventoryHolder holder = p.getOpenInventory().getTopInventory().getHolder();
            if (holder instanceof FurnitureEditMenu editMenu && instanceId.equals(editMenu.getInstanceId())) {
                p.closeInventory();
            } else if (holder instanceof FurnitureDisplaySlotMenu dispMenu && instanceId.equals(dispMenu.getInstanceId())) {
                p.closeInventory();
            }
        }
    }

    // ==================== 木工工作台一鍵製作（防吃物原子扣料） ====================

    public ServiceResult craftFromWorkbench(Player player, FurnitureDefinition def) {
        if (!canUseSystem(player) || def == null || def.workbench()) {
            return ServiceResult.noPermission();
        }
        if (!hasUnlockedResearch(player, def.slimefunId())) {
            return ServiceResult.fail("furniture.research-locked", "&c請先於 Slimefun 指南解鎖「木工與室內裝潢」研究。");
        }
        if (player.getGameMode() != GameMode.CREATIVE) {
            // 先完整檢核所有材料是否足夠（不足絕不扣料）
            for (RecipeIngredient ing : def.recipeIngredients()) {
                int have = countIngredient(player.getInventory(), ing);
                if (have < ing.amount()) {
                    return ServiceResult.fail("furniture.craft-missing",
                            "&c材料不足：缺少「&f" + ing.displayLabel() + "&c」（需要 " + ing.amount() + "，目前 " + have + "）。");
                }
            }
            // 全部足夠後再扣料
            for (RecipeIngredient ing : def.recipeIngredients()) {
                consumeIngredient(player.getInventory(), ing);
            }
        }
        ItemStack result = slimefunRegistry.createFurnitureItemStack(def, null, null, 1);
        if (result == null) {
            return ServiceResult.fail("furniture.craft-error", "&c建立傢俱物品失敗，請聯絡管理員。");
        }
        giveOrDrop(player, result);
        player.playSound(player.getLocation(), Sound.BLOCK_WOOD_PLACE, 0.8f, 1.3f);
        return ServiceResult.ok("furniture.crafted", "&a[木工台] 成功製作「&f" + def.displayName() + "&a」！已放入背包。");
    }

    public int countIngredient(PlayerInventory inv, RecipeIngredient ing) {
        int total = 0;
        for (ItemStack item : inv.getStorageContents()) {
            if (matchesIngredient(item, ing)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private void consumeIngredient(PlayerInventory inv, RecipeIngredient ing) {
        int remaining = ing.amount();
        ItemStack[] contents = inv.getStorageContents();
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (!matchesIngredient(item, ing)) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            if (item.getAmount() <= take) {
                contents[i] = null;
            } else {
                item.setAmount(item.getAmount() - take);
            }
            remaining -= take;
        }
        inv.setStorageContents(contents);
    }

    private boolean matchesIngredient(@Nullable ItemStack item, RecipeIngredient ing) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (ing.slimefunItem()) {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && ing.key().equalsIgnoreCase(sf.getId());
        }
        // 原版材料不允許誤吃 Slimefun 自訂物品
        if (SlimefunItem.getByItem(item) != null) {
            return false;
        }
        Material mat = FurnitureRenderer.resolveMaterialOrFallback(ing.key(), null);
        return mat != null && item.getType() == mat;
    }

    private boolean consumeVanillaMaterial(PlayerInventory inv, Material mat, int amount) {
        int have = 0;
        ItemStack[] contents = inv.getStorageContents();
        for (ItemStack item : contents) {
            if (item != null && item.getType() == mat && SlimefunItem.getByItem(item) == null) {
                have += item.getAmount();
            }
        }
        if (have < amount) {
            return false;
        }
        int remaining = amount;
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != mat || SlimefunItem.getByItem(item) != null) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            if (item.getAmount() <= take) {
                contents[i] = null;
            } else {
                item.setAmount(item.getAmount() - take);
            }
            remaining -= take;
        }
        inv.setStorageContents(contents);
        return true;
    }

    // ==================== 雙端 UI 開啟輔助 ====================

    public void openCatalogUI(Player player, @Nullable FurnitureCategory category) {
        if (!canUseSystem(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有使用傢俱系統的權限。"));
            return;
        }
        FurnitureCategory cat = category != null ? category : FurnitureCategory.LIVING_ROOM;
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openFurnitureCatalogForm(player, cat, false);
            return;
        }
        new FurnitureWorkbenchMenu(plugin, this, player, cat, false).open();
    }

    public void openWorkbenchUI(Player player, @Nullable FurnitureCategory category) {
        if (!canUseSystem(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有使用傢俱系統的權限。"));
            return;
        }
        FurnitureCategory cat = category != null ? category : FurnitureCategory.LIVING_ROOM;
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openFurnitureCatalogForm(player, cat, true);
            return;
        }
        new FurnitureWorkbenchMenu(plugin, this, player, cat, true).open();
    }

    public void openEditor(Player player, FurnitureInstance inst) {
        if (!canEditFurniture(player, inst)) {
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openFurnitureEditForm(player, inst.instanceId());
            return;
        }
        new FurnitureEditMenu(plugin, this, player, inst.instanceId(), FurnitureEditMenu.Page.MAIN).open();
    }

    public void openDisplaySlotUI(Player player, FurnitureInstance inst) {
        if (!canUseSystem(player) || !isReachable(player, inst)) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        if (!checkRegionPermission(player, anchorBlock, LandFlag.CONTAINER, false)) {
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openFurnitureDisplayForm(player, inst.instanceId());
            return;
        }
        new FurnitureDisplaySlotMenu(plugin, this, player, inst.instanceId()).open();
    }

    public void openGramophoneMusicUI(Player player, FurnitureInstance inst) {
        if (!canUseSystem(player) || !isReachable(player, inst)) {
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openFurnitureMusicForm(player, inst.instanceId());
            return;
        }
        new FurnitureEditMenu(plugin, this, player, inst.instanceId(), FurnitureEditMenu.Page.MUSIC).open();
    }

    public boolean canEditFurniture(Player player, @Nullable FurnitureInstance inst) {
        if (!canUseSystem(player) || inst == null || !isReachable(player, inst)) {
            return false;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return false;
        }
        Block anchorBlock = world.getBlockAt(inst.anchor().x(), inst.anchor().y(), inst.anchor().z());
        return checkRegionPermission(player, anchorBlock, LandFlag.PLACE, false);
    }

    public List<MusicModels.MusicTrack> listAvailableMusicTracks() {
        MusicModule musicModule = plugin.getMusicModule();
        if (musicModule == null || !musicModule.isEnabled()) {
            return Collections.emptyList();
        }
        MusicLibrary lib = musicModule.getLibrary();
        if (lib == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(lib.all());
    }

    // ==================== 區塊生命週期與視距排程 ====================

    public void handleChunkLoad(Chunk chunk) {
        if (!enabled || chunk == null) {
            return;
        }
        renderer.sweepOrphanedInChunk(chunk);
        String key = chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
        Set<UUID> ids = chunkIndex.get(key);
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (UUID id : ids) {
            FurnitureInstance inst = instancesById.get(id);
            if (inst == null) {
                continue;
            }
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def != null) {
                renderer.applyWorldBlocks(inst, def);
                enqueueSpawnIfNearPlayer(inst);
            }
        }
    }

    public void handleChunkUnload(Chunk chunk) {
        if (chunk == null) {
            return;
        }
        String key = chunk.getWorld().getName() + ":" + chunk.getX() + ":" + chunk.getZ();
        Set<UUID> ids = chunkIndex.get(key);
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (UUID id : ids) {
            seatManager.ejectAllOnFurniture(id);
            boardGameManager.onTableDespawned(id);
            renderer.despawn(id);
        }
    }

    private void startSchedulers() {
        cancelSchedulers();
        // 1. 每秒視距裁剪（48 格內無玩家自動休眠，靠近則加入分批佇列）
        this.visibilityTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickVisibilityCulling, 10L, 20L);
        // 2. 每 tick 分批生成（避免進入大型裝潢區瞬間卡頓）
        this.batchSpawnTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickBatchSpawn, 12L, 1L);
        // 3. 每 10 tick 播放壁爐火焰粒子／留聲機音符／落地鐘整點鐘聲
        this.ambienceTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAmbience, 20L, 10L);
    }

    private void cancelSchedulers() {
        if (visibilityTask != null) {
            visibilityTask.cancel();
            visibilityTask = null;
        }
        if (batchSpawnTask != null) {
            batchSpawnTask.cancel();
            batchSpawnTask = null;
        }
        if (ambienceTask != null) {
            ambienceTask.cancel();
            ambienceTask = null;
        }
    }

    private void tickVisibilityCulling() {
        if (!enabled || instancesById.isEmpty()) {
            return;
        }
        Map<String, List<Location>> playerLocsByWorld = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Location l = p.getLocation();
            if (l.getWorld() != null) {
                playerLocsByWorld.computeIfAbsent(l.getWorld().getName(), k -> new ArrayList<>()).add(l);
            }
        }
        double maxDistSq = (double) renderDistance * renderDistance;
        for (FurnitureInstance inst : instancesById.values()) {
            List<Location> players = playerLocsByWorld.get(inst.anchor().world());
            boolean near = false;
            if (players != null && !players.isEmpty()) {
                double fx = inst.anchor().x() + 0.5;
                double fy = inst.anchor().y() + 0.5;
                double fz = inst.anchor().z() + 0.5;
                for (Location pl : players) {
                    double dx = pl.getX() - fx;
                    double dy = pl.getY() - fy;
                    double dz = pl.getZ() - fz;
                    if (dx * dx + dy * dy + dz * dz <= maxDistSq) {
                        near = true;
                        break;
                    }
                }
            }
            if (near) {
                if (!renderer.isSpawned(inst.instanceId())) {
                    enqueueSpawn(inst.instanceId());
                } else {
                    FurnitureDefinition def = registry.getById(inst.definitionId());
                    if (def != null && def.boardGameTable() && !boardGameManager.getRenderer().isRendered(inst.instanceId())) {
                        boardGameManager.onTableSpawnedOrVisible(inst);
                    }
                }
            } else if (renderer.isSpawned(inst.instanceId())) {
                boardGameManager.onTableDespawned(inst.instanceId());
                renderer.despawn(inst.instanceId());
            }
        }
    }

    private void enqueueSpawnIfNearPlayer(FurnitureInstance inst) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null || world.getPlayers().isEmpty()) {
            return;
        }
        double maxDistSq = (double) renderDistance * renderDistance;
        double fx = inst.anchor().x() + 0.5;
        double fy = inst.anchor().y() + 0.5;
        double fz = inst.anchor().z() + 0.5;
        for (Player p : world.getPlayers()) {
            Location pl = p.getLocation();
            double dx = pl.getX() - fx;
            double dy = pl.getY() - fy;
            double dz = pl.getZ() - fz;
            if (dx * dx + dy * dy + dz * dz <= maxDistSq) {
                enqueueSpawn(inst.instanceId());
                return;
            }
        }
    }

    private void enqueueSpawn(UUID id) {
        if (pendingSpawnSet.add(id)) {
            pendingSpawnQueue.offer(id);
        }
    }

    private void tickBatchSpawn() {
        if (!enabled || pendingSpawnQueue.isEmpty()) {
            return;
        }
        int budget = spawnBatchPerTick;
        while (budget > 0 && !pendingSpawnQueue.isEmpty()) {
            UUID id = pendingSpawnQueue.poll();
            pendingSpawnSet.remove(id);
            FurnitureInstance inst = instancesById.get(id);
            if (inst == null || renderer.isSpawned(id)) {
                continue;
            }
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def == null) {
                continue;
            }
            renderer.spawnOrRefresh(inst, def);
            if (def.boardGameTable()) {
                boardGameManager.onTableSpawnedOrVisible(inst);
            }
            budget--;
        }
    }

    private void tickAmbience() {
        if (!enabled || instancesById.isEmpty()) {
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (FurnitureInstance inst : instancesById.values()) {
            if (!renderer.isSpawned(inst.instanceId())) {
                continue;
            }
            FurnitureDefinition def = registry.getById(inst.definitionId());
            if (def == null) {
                continue;
            }
            World world = Bukkit.getWorld(inst.anchor().world());
            if (world == null) {
                continue;
            }
            double cx = inst.anchor().x() + 0.5 + inst.offsetX();
            double cy = inst.anchor().y() + inst.offsetY();
            double cz = inst.anchor().z() + 0.5 + inst.offsetZ();

            if (def.fireplace() && inst.active()) {
                world.spawnParticle(Particle.FLAME, cx, cy + 0.48, cz, 2, 0.14, 0.10, 0.14, 0.008);
                world.spawnParticle(Particle.SMOKE, cx, cy + 0.72, cz, 1, 0.10, 0.10, 0.10, 0.01);
                if (rng.nextInt(10) == 0) {
                    world.playSound(new Location(world, cx, cy + 0.5, cz),
                            Sound.BLOCK_CAMPFIRE_CRACKLE, 0.45f, 0.9f + rng.nextFloat() * 0.2f);
                }
            } else if (def.musicPlayer() && inst.active() && inst.musicTrackId() != null) {
                if (rng.nextInt(2) == 0) {
                    world.spawnParticle(Particle.NOTE, cx, cy + 1.08, cz, 1, 0.25, 0.12, 0.25, 1.0);
                }
            } else if (def.clock()) {
                long hour = Math.floorMod(world.getTime(), 24000L) / 1000L;
                String clockKey = world.getName() + ":" + inst.instanceId();
                Long prev = lastChimedHourByWorld.put(clockKey, hour);
                if (prev != null && prev != hour) {
                    world.playSound(new Location(world, cx, cy + 1.2, cz), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.45f, 1.0f);
                }
            } else if ("wall_sconce".equals(def.id()) && inst.active() && rng.nextInt(4) == 0) {
                world.spawnParticle(Particle.FLAME, cx, cy + 0.68, cz, 1, 0.04, 0.04, 0.04, 0.002);
            }
        }
    }

    // ==================== 通用工具 ====================

    public static void giveOrDrop(Player player, ItemStack item) {
        if (player == null || item == null || item.getType().isAir()) {
            return;
        }
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        if (!leftover.isEmpty()) {
            Location dropLoc = player.getLocation();
            for (ItemStack rem : leftover.values()) {
                player.getWorld().dropItemNaturally(dropLoc, rem);
            }
        }
    }

    public static void sendResult(Player player, ServiceResult result) {
        if (player == null || result == null) {
            return;
        }
        String msg = result.defaultMessage();
        if (msg != null && !msg.isBlank()) {
            player.sendMessage(BaseMenu.colorizeItemText(msg));
        }
    }

    public Collection<FurnitureInstance> allInstancesView() {
        return Collections.unmodifiableCollection(instancesById.values());
    }
}
