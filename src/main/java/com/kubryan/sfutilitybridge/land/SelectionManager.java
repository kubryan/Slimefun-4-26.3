package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地選區與專用圈地工具管理器（選單與工具共用同一份選區狀態）。
 */
public final class SelectionManager implements Listener {

    private static final long SELECTION_TIMEOUT_MS = 5L * 60L * 1000L; // 5 分鐘逾時
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    public record SelectionPoint(String worldName, UUID worldUuid, int x, int z, long createdAtMs) {
        public boolean isExpired(long nowMs) {
            return (nowMs - createdAtMs) > SELECTION_TIMEOUT_MS;
        }
    }

    private final SFUtilityBridge plugin;
    private final ClaimManager claimManager;
    private final BoundaryDisplayManager boundaryManager;
    private final NamespacedKey toolKey;

    private final Map<UUID, SelectionPoint> firstPoints = new ConcurrentHashMap<>();

    public SelectionManager(
            SFUtilityBridge plugin,
            ClaimManager claimManager,
            BoundaryDisplayManager boundaryManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimManager = Objects.requireNonNull(claimManager, "claimManager");
        this.boundaryManager = Objects.requireNonNull(boundaryManager, "boundaryManager");
        this.toolKey = new NamespacedKey(plugin, "land_selection_tool");
    }

    public @Nullable SelectionPoint getFirstPoint(UUID playerUuid) {
        SelectionPoint point = firstPoints.get(playerUuid);
        if (point == null) {
            return null;
        }
        if (point.isExpired(System.currentTimeMillis())) {
            firstPoints.remove(playerUuid);
            return null;
        }
        return point;
    }

    public boolean hasActiveSelection(UUID playerUuid) {
        return getFirstPoint(playerUuid) != null;
    }

    public ServiceResult cancelSelection(Player player) {
        if (player == null) {
            return ServiceResult.fail("messages.internal-error", "&c操作失敗。");
        }
        UUID uuid = player.getUniqueId();
        SelectionPoint removed = firstPoints.remove(uuid);
        boundaryManager.clear(uuid);
        if (removed == null) {
            return ServiceResult.fail("messages.land-selection-none", "&e你目前沒有進行中的領地選區。");
        }
        return ServiceResult.ok("messages.land-selection-cancelled", "&e已取消目前的領地選區。");
    }

    /**
     * 由領地選單呼叫：以玩家腳下座標作為選區點。
     */
    public ServiceResult selectAtPlayerFeet(Player player) {
        if (player == null || !player.isOnline()) {
            return ServiceResult.fail("messages.internal-error", "&c玩家已離線。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法設定領地選點，請先回魂！");
        }
        Block feet = player.getLocation().getBlock();
        return selectPoint(player, feet.getWorld(), feet.getX(), feet.getZ());
    }

    /**
     * 選單與圈地工具共用的核心選區流程。
     */
    public ServiceResult selectPoint(Player player, World world, int x, int z) {
        if (!claimManager.canUseLand(player)) {
            return ServiceResult.noPermission();
        }
        if (!claimManager.settings().isEnabled()) {
            return ServiceResult.fail("messages.land-disabled", "&c領地系統目前已停用。");
        }
        if (world == null || !claimManager.settings().isWorldAllowed(world.getName())) {
            return ServiceResult.fail("messages.land-world-not-allowed", "&c此世界不允許建立領地。");
        }

        UUID uuid = player.getUniqueId();
        SelectionPoint first = getFirstPoint(uuid);

        // 尚未設定第一點 -> 記錄第一點並顯示角落粒子
        if (first == null) {
            firstPoints.put(uuid, new SelectionPoint(world.getName(), world.getUID(), x, z, System.currentTimeMillis()));
            boundaryManager.showPoint(player, world.getName(), x, z);
            return ServiceResult.ok(
                    "messages.land-selection-first",
                    "&a已設定領地第一點 &f(%x%, %z%)&a，請前往對角位置再次點擊以建立領地。",
                    Map.of("%x%", String.valueOf(x), "%z%", String.valueOf(z))
            );
        }

        // 已有第一點但跨世界 -> 保留提示並取消跨世界建立
        if (!first.worldUuid().equals(world.getUID())) {
            firstPoints.remove(uuid);
            boundaryManager.clear(uuid);
            return ServiceResult.fail(
                    "messages.land-selection-cross-world",
                    "&c偵測到切換世界，已取消原本的領地選區，請重新設定第一點。"
            );
        }

        // 嘗試以兩點建立領地（驗證失敗時保留第一點供重試）
        ClaimManager.CreationResult result = claimManager.createClaim(player, world, first.x(), first.z(), x, z);
        if (result.success() && result.claim() != null) {
            firstPoints.remove(uuid);
            boundaryManager.showClaim(player, result.claim());
        }
        return result.message();
    }

    // =========================================================================
    // 專用圈地工具
    // =========================================================================

    public ItemStack createSelectionTool() {
        LandSettings settings = claimManager.settings();
        ItemStack item = new ItemStack(settings.selectionToolMaterial());
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(LEGACY.deserialize(settings.selectionToolName()).decoration(TextDecoration.ITALIC, false));
            List<Component> lore = new ArrayList<>();
            for (String line : settings.selectionToolLore()) {
                lore.add(LEGACY.deserialize(line).decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(lore);
            meta.setUnbreakable(true);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE, org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(toolKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }

    public boolean isSelectionTool(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(toolKey, PersistentDataType.BYTE);
    }

    public ServiceResult giveSelectionTool(Player player) {
        if (!claimManager.canUseLand(player)) {
            return ServiceResult.noPermission();
        }
        PlayerInventory inv = player.getInventory();
        for (ItemStack item : inv.getContents()) {
            if (isSelectionTool(item)) {
                return ServiceResult.fail("messages.land-tool-already-owned", "&e你身上已經有一把專用領地圈選工具了。");
            }
        }
        if (inv.firstEmpty() == -1) {
            return ServiceResult.fail("messages.land-tool-inventory-full", "&c背包已滿，請空出一格後再領取領地圈選工具。");
        }
        inv.addItem(createSelectionTool());
        return ServiceResult.ok("messages.land-tool-given", "&a已發放專用領地圈選工具，右鍵點擊方塊即可設定選區點。");
    }

    public void shutdown() {
        firstPoints.clear();
    }

    // =========================================================================
    // 事件監聽
    // =========================================================================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isSelectionTool(item)) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        // 在 LOWEST 階段立刻取消原本方塊互動，避免後續領地／Slimefun／收割／防爆監聽器雙重觸發
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (plugin.getHomeTeleportAnimationManager() != null
                && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null
                && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (plugin.getLinkedInventoryManager() != null
                && plugin.getLinkedInventoryManager().getSessionByTarget(player.getUniqueId()) != null) {
            return;
        }
        ServiceResult result = selectPoint(player, clicked.getWorld(), clicked.getX(), clicked.getZ());
        BaseMenu.sendResult(plugin, player, result);
    }

    /** 禁止使用免費無法破壞的領地圈選工具挖掘方塊 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSelectionToolBlockBreak(org.bukkit.event.block.BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (isSelectionTool(player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.land-tool-cannot-mine",
                    "&c領地圈選工具僅供圈選領地，無法用來挖掘方塊！"
            );
        }
    }

    /** 禁止使用領地圈選工具開始敲擊破壞方塊 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSelectionToolBlockDamage(org.bukkit.event.block.BlockDamageEvent event) {
        if (isSelectionTool(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    /** 禁止使用領地圈選工具攻擊生物或玩家 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSelectionToolEntityDamage(org.bukkit.event.entity.EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player
                && isSelectionTool(player.getInventory().getItemInMainHand())) {
            event.setCancelled(true);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.land-tool-cannot-attack",
                    "&c領地圈選工具僅供圈選領地，無法用來攻擊生物！"
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (firstPoints.remove(uuid) != null) {
            boundaryManager.clear(uuid);
            BaseMenu.sendConfigMessage(
                    plugin,
                    event.getPlayer(),
                    "messages.land-selection-cancelled-world",
                    "&e因切換世界，已自動取消進行中的領地選區。"
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        firstPoints.remove(uuid);
        boundaryManager.clear(uuid);
    }
}