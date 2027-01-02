package com.kubryan.sfutilitybridge.chest;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.EnderChest;
import org.bukkit.block.Lockable;
import org.bukkit.block.ShulkerBox;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 允許開啟上方（或展開方向）被方塊／貓咪阻擋的原版容器：
 * <ul>
 *     <li>支援普通箱子、陷阱箱、銅箱（全 8 種氧化／上蠟階段，含單箱與大箱）、終界箱與 17 色界伏盒（全部 6 個朝向）。</li>
 *     <li>未被阻擋時不介入，完全交回原版處理；排除任何 Slimefun 方塊與旁觀者／靈魂出竅狀態。</li>
 *     <li>遵守原版蹲下手持物品放置方塊行為（蹲下且任一手非空時不強開；蹲下且雙手皆空或未蹲下右鍵則直接開啟）。</li>
 *     <li>嚴格檢查大箱兩半領地 {@link LandFlag#CONTAINER} 權限（防跨領地漏洞）與 {@link Lockable} 鎖頭；終界箱比照原版不擋個人存取。</li>
 *     <li>終界箱透過引用計數補播原版開關箱音效與 {@code Lidded} 開蓋／關蓋動畫，於關窗、離線、方塊破壞、重載或關服時自動復位。</li>
 * </ul>
 */
public final class BlockedChestOpenManager implements BridgeModule, Listener {

    /**
     * 支援解除阻擋的容器種類。
     */
    public enum ContainerKind {
        CHEST,
        TRAPPED_CHEST,
        COPPER_CHEST,
        ENDER_CHEST,
        SHULKER_BOX
    }

    /**
     * 透過 {@link #openVanillaContainer(Player, Block, ItemStack)} 嘗試開啟原版容器之結果。
     */
    public enum OpenResult {
        /** 已成功開啟容器介面。 */
        OPENED,
        /** 目標為受保護的原版容器，但因領地權限不足或已上鎖而拒絕開啟。 */
        DENIED,
        /** 目標非原版支援容器（例如 Slimefun 方塊、空氣或一般方塊），不應攔截事件。 */
        UNSUPPORTED
    }

    /**
     * 方塊三維座標鍵（用於終界箱開蓋引用計數追蹤）。
     */
    public record BlockKey(String world, int x, int y, int z) {
        public static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    /**
     * 終界箱開啟登錄結果：
     * <ul>
     *     <li>{@code openedNew}：該終界箱是否由 0 → 1 位觀看者（需觸發開蓋動畫與開箱音效）。</li>
     *     <li>{@code releasedPrevious}：若玩家先前正觀看另一顆終界箱，回傳其釋放結果供同步復位。</li>
     * </ul>
     */
    public record RegisterResult(boolean openedNew, @Nullable ReleaseResult releasedPrevious) {
    }

    /**
     * 終界箱觀看者離場結果：{@code becameEmpty} 為 {@code true} 代表觀看人數歸零，應關蓋並播放關箱音效。
     */
    public record ReleaseResult(BlockKey key, boolean becameEmpty) {
    }

    /**
     * 純邏輯終界箱觀看者引用計數器（可離線單元測試，無需 Bukkit 執行期）。
     */
    public static final class EnderChestLidTracker {
        private final Map<UUID, BlockKey> playerToBlock = new HashMap<>();
        private final Map<BlockKey, Set<UUID>> blockToViewers = new HashMap<>();

        public synchronized RegisterResult registerViewer(UUID playerId, BlockKey key) {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(key, "key");

            BlockKey existing = playerToBlock.get(playerId);
            if (key.equals(existing)) {
                return new RegisterResult(false, null);
            }

            ReleaseResult previous = null;
            if (existing != null) {
                previous = unregisterViewer(playerId);
            }

            playerToBlock.put(playerId, key);
            Set<UUID> viewers = blockToViewers.computeIfAbsent(key, ignored -> new HashSet<>());
            boolean openedNew = viewers.isEmpty();
            viewers.add(playerId);
            return new RegisterResult(openedNew, previous);
        }

        public synchronized @Nullable ReleaseResult unregisterViewer(UUID playerId) {
            if (playerId == null) {
                return null;
            }
            BlockKey key = playerToBlock.remove(playerId);
            if (key == null) {
                return null;
            }
            Set<UUID> viewers = blockToViewers.get(key);
            if (viewers == null) {
                return new ReleaseResult(key, true);
            }
            viewers.remove(playerId);
            if (viewers.isEmpty()) {
                blockToViewers.remove(key);
                return new ReleaseResult(key, true);
            }
            return new ReleaseResult(key, false);
        }

        public synchronized boolean removeBlock(BlockKey key) {
            if (key == null) {
                return false;
            }
            Set<UUID> viewers = blockToViewers.remove(key);
            if (viewers == null) {
                return false;
            }
            for (UUID viewer : viewers) {
                playerToBlock.remove(viewer, key);
            }
            return !viewers.isEmpty();
        }

        public synchronized List<BlockKey> clearAll() {
            if (blockToViewers.isEmpty()) {
                playerToBlock.clear();
                return Collections.emptyList();
            }
            List<BlockKey> activeKeys = new ArrayList<>(blockToViewers.keySet());
            blockToViewers.clear();
            playerToBlock.clear();
            return activeKeys;
        }

        public synchronized int activeBlockCount() {
            return blockToViewers.size();
        }

        public synchronized int viewerCount(BlockKey key) {
            Set<UUID> viewers = blockToViewers.get(key);
            return viewers == null ? 0 : viewers.size();
        }
    }

    private static final double SHULKER_EPSILON = 1.0E-6;

    private final SFUtilityBridge plugin;
    private final EnderChestLidTracker enderChestTracker = new EnderChestLidTracker();
    private volatile boolean enabled = true;

    public BlockedChestOpenManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    @Override
    public String id() {
        return "blocked-chest-open";
    }

    @Override
    public String displayName() {
        return "被擋箱子照常開啟";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        boolean next = plugin.getConfig().getBoolean("blocked-chest-open.enabled", true);
        this.enabled = next;
        if (!next) {
            closeAllTrackedEnderChests();
        }
    }

    public void shutdown() {
        closeAllTrackedEnderChests();
    }

    // ==================== 純邏輯工具（可離線 JUnit 5 測試，禁止呼叫 Paper Registry API） ====================

    /**
     * 以材質名稱判斷是否屬於本模組支援的容器類型（涵蓋普通箱、陷阱箱、全 8 種銅箱、終界箱、17 色界伏盒）。
     */
    public static @Nullable ContainerKind classifyMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return null;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        if (upper.startsWith("LEGACY_")) {
            return null;
        }
        return switch (upper) {
            case "CHEST" -> ContainerKind.CHEST;
            case "TRAPPED_CHEST" -> ContainerKind.TRAPPED_CHEST;
            case "ENDER_CHEST" -> ContainerKind.ENDER_CHEST;
            case "COPPER_CHEST" -> ContainerKind.COPPER_CHEST;
            case "SHULKER_BOX" -> ContainerKind.SHULKER_BOX;
            default -> {
                if (upper.endsWith("_COPPER_CHEST")) {
                    yield ContainerKind.COPPER_CHEST;
                }
                if (upper.endsWith("_SHULKER_BOX")) {
                    yield ContainerKind.SHULKER_BOX;
                }
                yield null;
            }
        };
    }

    /**
     * 比照原版判定：玩家蹲下且主手或副手持有任何物品時，優先讓位給貼箱放方塊／使用物品行為。
     */
    public static boolean shouldYieldToSneakItemUse(boolean sneaking, boolean mainHandHasItem, boolean offHandHasItem) {
        return sneaking && (mainHandHasItem || offHandHasItem);
    }

    /**
     * 計算界伏盒朝指定方向展開 0.5 格時，落於相鄰方塊局部座標 {@code [0, 1]} 內的碰撞盒邊界
     * {@code [minX, minY, minZ, maxX, maxY, maxZ]}（依原版內縮 {@code 1.0E-6} 避免相切誤判）。
     */
    public static double @Nullable [] shulkerExpansionBounds(@Nullable String facingName) {
        if (facingName == null || facingName.isBlank()) {
            return null;
        }
        double e = SHULKER_EPSILON;
        return switch (facingName.trim().toUpperCase(Locale.ROOT)) {
            case "UP" -> new double[]{e, e, e, 1.0 - e, 0.5 - e, 1.0 - e};
            case "DOWN" -> new double[]{e, 0.5 + e, e, 1.0 - e, 1.0 - e, 1.0 - e};
            case "NORTH" -> new double[]{e, e, 0.5 + e, 1.0 - e, 1.0 - e, 1.0 - e};
            case "SOUTH" -> new double[]{e, e, e, 1.0 - e, 1.0 - e, 0.5 - e};
            case "WEST" -> new double[]{0.5 + e, e, e, 1.0 - e, 1.0 - e, 1.0 - e};
            case "EAST" -> new double[]{e, e, e, 0.5 - e, 1.0 - e, 1.0 - e};
            default -> null;
        };
    }

    /**
     * 驗證 {@link Lockable} 鎖頭條件：
     * <ul>
     *     <li>未上鎖直接放行。</li>
     *     <li>已上鎖且有非空文字鑰匙時，僅當主手物品自訂名稱完全一致才放行。</li>
     *     <li>已上鎖但文字鑰匙為空（MC 1.21.2+ 進階 ItemPredicate 鎖）時保守拒絕，防止繞過上鎖容器。</li>
     * </ul>
     */
    public static boolean isLockSatisfied(boolean locked, @Nullable String lockKey, @Nullable String heldItemCustomName) {
        if (!locked) {
            return true;
        }
        if (lockKey == null || lockKey.isEmpty()) {
            return false;
        }
        return heldItemCustomName != null && lockKey.equals(heldItemCustomName);
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }

        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        ContainerKind kind = classifyMaterialName(clicked.getType().name());
        if (kind == null) {
            return;
        }

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        ItemStack offHand = player.getInventory().getItemInOffHand();
        if (shouldYieldToSneakItemUse(player.isSneaking(), isNonEmpty(mainHand), isNonEmpty(offHand))) {
            return;
        }

        if (isSlimefunBlock(clicked)) {
            return;
        }

        switch (kind) {
            case ENDER_CHEST -> handleBlockedEnderChest(event, player, clicked);
            case CHEST, TRAPPED_CHEST, COPPER_CHEST -> handleBlockedChest(event, player, clicked, mainHand);
            case SHULKER_BOX -> handleBlockedShulkerBox(event, player, clicked, mainHand);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player) {
            releaseEnderChestViewer(player.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        releaseEnderChestViewer(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() == Material.ENDER_CHEST) {
            enderChestTracker.removeBlock(BlockKey.of(block));
        }
    }

    // ==================== 供其他模組復用之原版容器開啟 API ====================

    /**
     * 檢查玩家對指定原版容器（含雙箱兩半）是否具備領地 {@link LandFlag#CONTAINER} 權限。
     * 供穿透標籤開箱在領地監聽器中判斷是否放行貼於箱子上的告示牌互動。
     */
    public boolean hasVanillaContainerAccess(Player player, Block block) {
        if (player == null || block == null || isSlimefunBlock(block)) {
            return false;
        }
        BlockState state = block.getState(false);
        if (state instanceof EnderChest) {
            return true;
        }
        if (state instanceof Chest chest) {
            List<Chest> halves = collectChestHalves(chest, chest.getInventory());
            for (Chest half : halves) {
                if (isSlimefunBlock(half.getBlock())) {
                    return false;
                }
            }
            return checkLandContainerAccess(player, halves);
        }
        if (state instanceof Container) {
            return hasLandContainerPermission(player, block.getLocation());
        }
        return false;
    }

    /**
     * 直接開啟原版容器（不論上方是否被方塊阻擋），嚴格套用 Slimefun 排除、領地 {@link LandFlag#CONTAINER}（大箱雙半）與 {@link Lockable} 鎖頭檢查。
     * 支援普通箱／陷阱箱／銅箱／大箱、終界箱（附帶引用計數開關蓋動畫與音效）、界伏盒、木桶、熔爐／高爐／煙燻爐、漏斗、發射器、投擲器、合成器等所有 {@link Container}。
     */
    public OpenResult openVanillaContainer(Player player, Block block, @Nullable ItemStack mainHand) {
        if (player == null || block == null || !player.isOnline()) {
            return OpenResult.UNSUPPORTED;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return OpenResult.UNSUPPORTED;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return OpenResult.UNSUPPORTED;
        }
        if (isSlimefunBlock(block)) {
            return OpenResult.UNSUPPORTED;
        }

        BlockState state = block.getState(false);
        if (state instanceof EnderChest enderChest) {
            return openEnderChestDirectly(player, block, enderChest) ? OpenResult.OPENED : OpenResult.UNSUPPORTED;
        }
        if (state instanceof Chest chest) {
            Inventory inventory = chest.getInventory();
            List<Chest> halves = collectChestHalves(chest, inventory);
            for (Chest half : halves) {
                if (isSlimefunBlock(half.getBlock())) {
                    return OpenResult.UNSUPPORTED;
                }
            }
            if (!checkLandContainerAccess(player, halves)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.land-deny-container",
                        "&c你沒有權限開啟此領地的容器。");
                return OpenResult.DENIED;
            }
            if (!checkLocks(player, halves, block.getLocation(), mainHand)) {
                return OpenResult.DENIED;
            }
            player.openInventory(inventory);
            return OpenResult.OPENED;
        }
        if (state instanceof ShulkerBox shulkerBox) {
            if (!hasLandContainerPermission(player, block.getLocation())) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.land-deny-container",
                        "&c你沒有權限開啟此領地的容器。");
                return OpenResult.DENIED;
            }
            if (!checkSingleLock(player, shulkerBox, block.getLocation(), mainHand)) {
                return OpenResult.DENIED;
            }
            player.openInventory(shulkerBox.getInventory());
            return OpenResult.OPENED;
        }
        if (state instanceof Container container) {
            if (!hasLandContainerPermission(player, block.getLocation())) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.land-deny-container",
                        "&c你沒有權限開啟此領地的容器。");
                return OpenResult.DENIED;
            }
            if (!checkSingleLock(player, container, block.getLocation(), mainHand)) {
                return OpenResult.DENIED;
            }
            player.openInventory(container.getInventory());
            return OpenResult.OPENED;
        }
        return OpenResult.UNSUPPORTED;
    }

    private boolean openEnderChestDirectly(Player player, Block block, EnderChest enderChest) {
        InventoryView opened = player.openInventory(player.getEnderChest());
        if (opened == null) {
            return false;
        }
        BlockKey key = BlockKey.of(block);
        RegisterResult reg = enderChestTracker.registerViewer(player.getUniqueId(), key);
        if (reg.releasedPrevious() != null && reg.releasedPrevious().becameEmpty()) {
            closeEnderChestAt(reg.releasedPrevious().key());
        }
        if (reg.openedNew()) {
            try {
                enderChest.open();
            } catch (Throwable ignored) {
            }
            playContainerSound(block.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN);
        }
        return true;
    }

    // ==================== 各類容器開啟處理 ====================

    private void handleBlockedEnderChest(PlayerInteractEvent event, Player player, Block clicked) {
        BlockState state = clicked.getState(false);
        if (!(state instanceof EnderChest enderChest)) {
            return;
        }
        if (!enderChest.isBlocked()) {
            return;
        }

        cancelVanillaInteract(event);

        InventoryView opened = player.openInventory(player.getEnderChest());
        if (opened == null) {
            return;
        }

        BlockKey key = BlockKey.of(clicked);
        RegisterResult reg = enderChestTracker.registerViewer(player.getUniqueId(), key);
        if (reg.releasedPrevious() != null && reg.releasedPrevious().becameEmpty()) {
            closeEnderChestAt(reg.releasedPrevious().key());
        }
        if (reg.openedNew()) {
            try {
                enderChest.open();
            } catch (Throwable ignored) {
            }
            playContainerSound(clicked.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN);
        }
    }

    private void handleBlockedChest(PlayerInteractEvent event, Player player, Block clicked, @Nullable ItemStack mainHand) {
        BlockState state = clicked.getState(false);
        if (!(state instanceof Chest chest)) {
            return;
        }

        Inventory inventory = chest.getInventory();
        List<Chest> halves = collectChestHalves(chest, inventory);

        // 大箱若另一半為 Slimefun 方塊，一律交由 Slimefun 處理
        for (Chest half : halves) {
            if (isSlimefunBlock(half.getBlock())) {
                return;
            }
        }

        // 只要大箱任一半被上方方塊或坐著的貓咪阻擋，原版整座都無法開啟
        boolean anyBlocked = false;
        for (Chest half : halves) {
            if (half.isBlocked()) {
                anyBlocked = true;
                break;
            }
        }
        if (!anyBlocked) {
            return;
        }

        // 雙半領地 CONTAINER 權限檢查（防堵「半個大箱在領地外、另一半在領地內」跨領地漏洞）
        if (!checkLandContainerAccess(player, halves)) {
            cancelVanillaInteract(event);
            BaseMenu.sendConfigMessage(plugin, player, "messages.land-deny-container",
                    "&c你沒有權限開啟此領地的容器。");
            return;
        }

        // 尊重容器鎖頭（任一半上鎖皆須驗證鑰匙）
        if (!checkLocks(player, halves, clicked.getLocation(), mainHand)) {
            cancelVanillaInteract(event);
            return;
        }

        cancelVanillaInteract(event);
        player.openInventory(inventory);
    }

    private void handleBlockedShulkerBox(PlayerInteractEvent event, Player player, Block clicked, @Nullable ItemStack mainHand) {
        BlockState state = clicked.getState(false);
        if (!(state instanceof ShulkerBox shulkerBox)) {
            return;
        }
        if (!isShulkerBoxBlocked(clicked)) {
            return;
        }

        if (!hasLandContainerPermission(player, clicked.getLocation())) {
            cancelVanillaInteract(event);
            BaseMenu.sendConfigMessage(plugin, player, "messages.land-deny-container",
                    "&c你沒有權限開啟此領地的容器。");
            return;
        }

        if (!checkSingleLock(player, shulkerBox, clicked.getLocation(), mainHand)) {
            cancelVanillaInteract(event);
            return;
        }

        cancelVanillaInteract(event);
        player.openInventory(shulkerBox.getInventory());
    }

    // ==================== 輔助檢核與動畫復位 ====================

    private static List<Chest> collectChestHalves(Chest primary, Inventory inventory) {
        InventoryHolder holder = inventory.getHolder(false);
        if (holder instanceof DoubleChest doubleChest) {
            List<Chest> halves = new ArrayList<>(2);
            InventoryHolder left = doubleChest.getLeftSide(false);
            InventoryHolder right = doubleChest.getRightSide(false);
            if (left instanceof Chest leftChest) {
                halves.add(leftChest);
            }
            if (right instanceof Chest rightChest) {
                halves.add(rightChest);
            }
            if (!halves.isEmpty()) {
                return halves;
            }
        }
        return List.of(primary);
    }

    private static boolean isShulkerBoxBlocked(Block shulkerBlock) {
        if (!(shulkerBlock.getBlockData() instanceof Directional directional)) {
            return false;
        }
        BlockFace facing = directional.getFacing();
        double[] bounds = shulkerExpansionBounds(facing.name());
        if (bounds == null) {
            return false;
        }
        Block neighbor = shulkerBlock.getRelative(facing);
        if (neighbor.getType().isAir()) {
            return false;
        }
        VoxelShape shape = neighbor.getCollisionShape();
        if (shape.getBoundingBoxes().isEmpty()) {
            return false;
        }
        BoundingBox expansion = new BoundingBox(bounds[0], bounds[1], bounds[2], bounds[3], bounds[4], bounds[5]);
        return shape.overlaps(expansion);
    }

    private boolean checkLandContainerAccess(Player player, List<Chest> halves) {
        for (Chest half : halves) {
            if (!hasLandContainerPermission(player, half.getBlock().getLocation())) {
                return false;
            }
        }
        return true;
    }

    private boolean hasLandContainerPermission(Player player, Location location) {
        ClaimManager claimManager = plugin.getClaimManager();
        if (claimManager == null || !claimManager.settings().isEnabled()) {
            return true;
        }
        Claim claim = claimManager.getClaimAt(location);
        if (claim == null) {
            return true;
        }
        return claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
    }

    private boolean checkLocks(Player player, List<Chest> halves, Location soundLoc, @Nullable ItemStack mainHand) {
        for (Chest half : halves) {
            if (!checkSingleLock(player, half, soundLoc, mainHand)) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private boolean checkSingleLock(Player player, Lockable lockable, Location soundLoc, @Nullable ItemStack mainHand) {
        if (!lockable.isLocked()) {
            return true;
        }
        String heldCustomName = extractPlainCustomName(mainHand);
        if (isLockSatisfied(true, lockable.getLock(), heldCustomName)) {
            return true;
        }
        playContainerSound(soundLoc, Sound.BLOCK_CHEST_LOCKED);
        player.sendActionBar(BaseMenu.colorizeItemText("&c此容器已上鎖！"));
        return false;
    }

    private static @Nullable String extractPlainCustomName(@Nullable ItemStack item) {
        if (!isNonEmpty(item)) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null || !meta.hasDisplayName()) {
            return null;
        }
        Component displayName = meta.displayName();
        if (displayName == null) {
            return null;
        }
        return PlainTextComponentSerializer.plainText().serialize(displayName);
    }

    private void releaseEnderChestViewer(UUID playerId) {
        ReleaseResult released = enderChestTracker.unregisterViewer(playerId);
        if (released != null && released.becameEmpty()) {
            closeEnderChestAt(released.key());
        }
    }

    private void closeAllTrackedEnderChests() {
        List<BlockKey> activeKeys = enderChestTracker.clearAll();
        for (BlockKey key : activeKeys) {
            closeEnderChestAt(key);
        }
    }

    private static void closeEnderChestAt(BlockKey key) {
        World world = Bukkit.getWorld(key.world());
        if (world == null || !world.isChunkLoaded(key.x() >> 4, key.z() >> 4)) {
            return;
        }
        Block block = world.getBlockAt(key.x(), key.y(), key.z());
        if (block.getType() != Material.ENDER_CHEST) {
            return;
        }
        if (block.getState(false) instanceof EnderChest enderChest) {
            try {
                enderChest.close();
            } catch (Throwable ignored) {
            }
            playContainerSound(block.getLocation(), Sound.BLOCK_ENDER_CHEST_CLOSE);
        }
    }

    private static void playContainerSound(Location blockLoc, Sound sound) {
        World world = blockLoc.getWorld();
        if (world == null) {
            return;
        }
        Location center = blockLoc.clone().add(0.5, 0.5, 0.5);
        float pitch = 0.9f + ThreadLocalRandom.current().nextFloat() * 0.1f;
        world.playSound(center, sound, SoundCategory.BLOCKS, 0.5f, pitch);
    }

    private static void cancelVanillaInteract(PlayerInteractEvent event) {
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
        event.setCancelled(true);
    }

    private static boolean isNonEmpty(@Nullable ItemStack item) {
        return item != null && !item.getType().isAir() && item.getAmount() > 0;
    }

    private static boolean isSlimefunBlock(Block block) {
        try {
            return Bukkit.getPluginManager().isPluginEnabled("Slimefun") && BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
