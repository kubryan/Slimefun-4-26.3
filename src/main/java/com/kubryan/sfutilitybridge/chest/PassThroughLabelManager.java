package com.kubryan.sfutilitybridge.chest;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.decor.DecorToolManager;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointManager;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 穿透標籤開箱（Pass-Through Labels）管理器：
 * <ul>
 *     <li>未蹲下右鍵貼在原版容器上的牆面告示牌（{@link WallSign}）或展示框／螢光展示框（{@link ItemFrame}），直接開啟後方容器。</li>
 *     <li>蹲下右鍵保留所有原版與既有機制（編輯告示牌、上色／上蠟、旋轉展示框、裝飾編輯器）。</li>
 *     <li>空展示框且玩家手持物品時不攔截，方便直接放入展示標籤物品。</li>
 *     <li>完整避讓快捷路牌（SignWaypoint）、裝飾調整工具（DecorTool）、旁觀者與靈魂出竅；並複用 {@link BlockedChestOpenManager} 的領地／大箱雙半／鎖頭／Slimefun 檢核。</li>
 * </ul>
 */
public final class PassThroughLabelManager implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private volatile boolean enabled = true;
    private volatile boolean signsEnabled = true;
    private volatile boolean itemFramesEnabled = true;

    public PassThroughLabelManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_pass_through_labels");
        reload();
    }

    @Override
    public String id() {
        return "pass-through-labels";
    }

    @Override
    public String displayName() {
        return "穿透標籤開箱";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("pass-through-labels.enabled", true);
        this.signsEnabled = plugin.getConfig().getBoolean("pass-through-labels.signs", true);
        this.itemFramesEnabled = plugin.getConfig().getBoolean("pass-through-labels.item-frames", true);
    }

    public boolean isEnabledFor(@Nullable Player player) {
        if (!enabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggle(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    /**
     * 供 {@code LandInteractProtectionListener} 呼叫：
     * 當訪客擁有後方容器的 {@code CONTAINER} 權限（但無告示牌 {@code USE} 權限）且將透過穿透標籤開箱時，
     * 放行告示牌的領地 {@code USE} 攔截，交由本管理器安全開啟容器並取消告示牌編輯。
     */
    public boolean shouldBypassLandSignProtection(@Nullable Block block, @Nullable Player player) {
        if (block == null || player == null) {
            return false;
        }
        if (!(block.getBlockData() instanceof WallSign wallSign)) {
            return false;
        }
        Block behind = block.getRelative(wallSign.getFacing().getOppositeFace());
        boolean allowed = PassThroughLabelLogic.shouldPassThroughSign(
                enabled,
                isEnabledFor(player),
                signsEnabled,
                player.isSneaking(),
                isSpectatorOrSoul(player),
                isSignWaypoint(block),
                isHoldingDecorTool(player),
                PassThroughLabelLogic.isSupportedVanillaContainer(behind.getType().name())
        );
        if (!allowed) {
            return false;
        }
        BlockedChestOpenManager opener = plugin.getBlockedChestOpenManager();
        return opener != null && opener.hasVanillaContainerAccess(player, behind);
    }

    /**
     * 供 {@code LandInteractProtectionListener} 呼叫：
     * 當展示框位於另一領地邊界、或後方容器在跨領地位置時，若將穿透開箱且玩家對後方容器有 {@code CONTAINER} 權限，
     * 放行展示框格位的領地攔截並由本管理器開啟後方容器。
     */
    public boolean shouldBypassLandItemFrameProtection(@Nullable ItemFrame frame, @Nullable Player player) {
        if (frame == null || player == null) {
            return false;
        }
        Block behind = frame.getLocation().getBlock().getRelative(frame.getAttachedFace());
        boolean frameHasItem = isNonEmpty(frame.getItem());
        boolean playerHoldingItem = isNonEmpty(player.getInventory().getItemInMainHand())
                || isNonEmpty(player.getInventory().getItemInOffHand());
        boolean allowed = PassThroughLabelLogic.shouldPassThroughItemFrame(
                enabled,
                isEnabledFor(player),
                itemFramesEnabled,
                player.isSneaking(),
                isSpectatorOrSoul(player),
                isHoldingDecorTool(player),
                frameHasItem,
                playerHoldingItem,
                PassThroughLabelLogic.isSupportedVanillaContainer(behind.getType().name())
        );
        if (!allowed) {
            return false;
        }
        BlockedChestOpenManager opener = plugin.getBlockedChestOpenManager();
        return opener != null && opener.hasVanillaContainerAccess(player, behind);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onWallSignInteract(PlayerInteractEvent event) {
        if (!enabled || !signsEnabled || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || !(clicked.getBlockData() instanceof WallSign wallSign)) {
            return;
        }
        Player player = event.getPlayer();
        Block behind = clicked.getRelative(wallSign.getFacing().getOppositeFace());
        boolean shouldPass = PassThroughLabelLogic.shouldPassThroughSign(
                enabled,
                isEnabledFor(player),
                signsEnabled,
                player.isSneaking(),
                isSpectatorOrSoul(player),
                isSignWaypoint(clicked),
                isHoldingDecorTool(player),
                PassThroughLabelLogic.isSupportedVanillaContainer(behind.getType().name())
        );
        if (!shouldPass) {
            return;
        }

        // 副手觸發時直接取消，避免同一點擊造成重複開啟或觸發副手物品
        if (event.getHand() != EquipmentSlot.HAND) {
            event.setCancelled(true);
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
            return;
        }

        BlockedChestOpenManager opener = plugin.getBlockedChestOpenManager();
        if (opener == null) {
            return;
        }
        BlockedChestOpenManager.OpenResult result =
                opener.openVanillaContainer(player, behind, player.getInventory().getItemInMainHand());
        if (result == BlockedChestOpenManager.OpenResult.OPENED
                || result == BlockedChestOpenManager.OpenResult.DENIED) {
            event.setCancelled(true);
            event.setUseInteractedBlock(Event.Result.DENY);
            event.setUseItemInHand(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onItemFrameInteract(PlayerInteractEntityEvent event) {
        if (!enabled || !itemFramesEnabled) {
            return;
        }
        if (!(event.getRightClicked() instanceof ItemFrame frame)) {
            return;
        }
        Player player = event.getPlayer();
        Block behind = frame.getLocation().getBlock().getRelative(frame.getAttachedFace());
        boolean frameHasItem = isNonEmpty(frame.getItem());
        boolean playerHoldingItem = isNonEmpty(player.getInventory().getItemInMainHand())
                || isNonEmpty(player.getInventory().getItemInOffHand());

        boolean shouldPass = PassThroughLabelLogic.shouldPassThroughItemFrame(
                enabled,
                isEnabledFor(player),
                itemFramesEnabled,
                player.isSneaking(),
                isSpectatorOrSoul(player),
                isHoldingDecorTool(player),
                frameHasItem,
                playerHoldingItem,
                PassThroughLabelLogic.isSupportedVanillaContainer(behind.getType().name())
        );
        if (!shouldPass) {
            return;
        }

        if (event.getHand() != EquipmentSlot.HAND) {
            event.setCancelled(true);
            return;
        }

        BlockedChestOpenManager opener = plugin.getBlockedChestOpenManager();
        if (opener == null) {
            return;
        }
        BlockedChestOpenManager.OpenResult result =
                opener.openVanillaContainer(player, behind, player.getInventory().getItemInMainHand());
        if (result == BlockedChestOpenManager.OpenResult.OPENED
                || result == BlockedChestOpenManager.OpenResult.DENIED) {
            event.setCancelled(true);
        }
    }

    private boolean isSpectatorOrSoul(Player player) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return true;
        }
        return plugin.getSoulProjectionManager() != null
                && plugin.getSoulProjectionManager().isProjecting(player);
    }

    private boolean isHoldingDecorTool(Player player) {
        return DecorToolManager.isDecorTool(player.getInventory().getItemInMainHand())
                || DecorToolManager.isDecorTool(player.getInventory().getItemInOffHand());
    }

    private boolean isSignWaypoint(Block block) {
        SignWaypointManager swm = plugin.getSignWaypointManager();
        if (swm == null || !swm.isFeatureEnabled()) {
            return false;
        }
        BlockState state = block.getState(false);
        if (!(state instanceof Sign sign)) {
            return false;
        }
        return swm.storage().hasAnyWaypoint(sign) || swm.storage().isAnyHelpSign(sign);
    }

    private static boolean isNonEmpty(@Nullable ItemStack item) {
        return item != null && item.getType() != Material.AIR && item.getAmount() > 0;
    }
}
