package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.furniture.FurnitureManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameRenderer.HoloButtonHit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * 胡桃木棋盤桌互動事件監聽器：
 * <ul>
 *     <li>承接 Java 右鍵與手機基岩左鍵點擊全息懸浮 {@code Interaction} 按鈕。</li>
 *     <li>提供點擊空氣時的 3D 射線相交備援，確保任意客戶端準心對準全息投影按鈕皆能可靠觸發。</li>
 *     <li>監聽離線與跨世界事件，防止對局卡死。</li>
 * </ul>
 */
public final class BoardGameListener implements Listener {

    private final FurnitureManager furnitureManager;

    public BoardGameListener(FurnitureManager furnitureManager) {
        this.furnitureManager = furnitureManager;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onRightClickHoloButton(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        BoardGameManager mgr = furnitureManager.getBoardGameManager();
        if (mgr == null || !mgr.isEnabled()) {
            return;
        }
        Entity clicked = event.getRightClicked();
        HoloButtonHit hit = mgr.getRenderer().resolveButtonHit(clicked);
        if (hit == null) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (furnitureManager.checkDebounce(player)) {
            mgr.handleHoloButtonClick(player, hit.instanceId(), hit.actionId());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onLeftClickHoloButton(EntityDamageByEntityEvent event) {
        BoardGameManager mgr = furnitureManager.getBoardGameManager();
        if (mgr == null || !mgr.isEnabled()) {
            return;
        }
        HoloButtonHit hit = mgr.getRenderer().resolveButtonHit(event.getEntity());
        if (hit == null) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        if (furnitureManager.checkDebounce(player)) {
            mgr.handleHoloButtonClick(player, hit.instanceId(), hit.actionId());
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = false)
    public void onClickAirHoloFallback(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.LEFT_CLICK_AIR) {
            return;
        }
        BoardGameManager mgr = furnitureManager.getBoardGameManager();
        if (mgr == null || !mgr.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (furnitureManager.getSlimefunRegistry().isWrenchItem(player.getInventory().getItemInMainHand())) {
            return;
        }
        if (!furnitureManager.checkDebounce(player)) {
            return;
        }
        if (mgr.handleAirClickFallback(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        BoardGameManager mgr = furnitureManager.getBoardGameManager();
        if (mgr != null) {
            mgr.handlePlayerLeaveOrWorldChange(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        BoardGameManager mgr = furnitureManager.getBoardGameManager();
        if (mgr != null) {
            mgr.handlePlayerLeaveOrWorldChange(event.getPlayer());
        }
    }
}
