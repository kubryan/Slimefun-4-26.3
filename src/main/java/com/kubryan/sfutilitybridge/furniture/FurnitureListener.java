package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;
import java.util.UUID;

/**
 * 傢俱系統事件監聽器：
 * <ul>
 *     <li>統一處理 Java 與基岩（單擊／右鍵）對實心 {@code BARRIER} 傢俱與隱形錨點（燈具／地毯／壁掛）的互動與編輯。</li>
 *     <li>防護防線：攔截爆炸、活塞推拉、方塊覆蓋、液體沖毀、非授權實體破壞與副手誤放置，杜絕刷物與吃物。</li>
 *     <li>區塊載入／卸載同步實體生命週期。</li>
 * </ul>
 */
public final class FurnitureListener implements Listener {

    private final FurnitureManager manager;

    public FurnitureListener(FurnitureManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        Action action = event.getAction();
        if (action == Action.PHYSICAL) {
            return;
        }

        // 防止副手誤放置傢俱或扳手
        if (hand == EquipmentSlot.OFF_HAND) {
            ItemStack off = player.getInventory().getItemInOffHand();
            if (manager.getSlimefunRegistry().resolveFurnitureDefinition(off) != null
                    || manager.getSlimefunRegistry().isWrenchItem(off)) {
                event.setCancelled(true);
            }
            return;
        }
        if (hand != EquipmentSlot.HAND) {
            return;
        }

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        boolean holdingWrench = manager.getSlimefunRegistry().isWrenchItem(mainHand);

        // 1. 手持傢俱扳手點擊空氣 → 切換佈置模式
        if (holdingWrench && (action == Action.RIGHT_CLICK_AIR || action == Action.LEFT_CLICK_AIR)) {
            event.setCancelled(true);
            if (manager.checkDebounce(player)) {
                manager.toggleLayoutMode(player);
            }
            return;
        }

        // 2. 點擊方塊（含左鍵與右鍵，兼顧手機基岩單擊）
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        // 2a. 點擊到已放置傢俱佔位格
        FurnitureInstance existing = manager.getAtBlock(clicked);
        if (existing != null) {
            event.setCancelled(true);
            if (!manager.checkDebounce(player)) {
                return;
            }
            boolean forceEdit = holdingWrench || player.isSneaking() || manager.isLayoutMode(player);
            Location clickPoint = event.getInteractionPoint();
            if (clickPoint == null || clickPoint.getWorld() == null) {
                clickPoint = clicked.getLocation().toCenterLocation();
            }
            manager.handleClickFurniture(player, existing, forceEdit, clickPoint);
            return;
        }

        // 2b. 若手持傢俱物品右鍵可放置表面 → 執行放置
        if (action == Action.RIGHT_CLICK_BLOCK) {
            FurnitureDefinition def = manager.getSlimefunRegistry().resolveFurnitureDefinition(mainHand);
            if (def != null) {
                event.setCancelled(true);
                if (!manager.checkDebounce(player)) {
                    return;
                }
                ServiceResult res = manager.placeFurniture(player, mainHand, clicked, event.getBlockFace());
                FurnitureManager.sendResult(player, res);
            }
        }
    }

    /** 右鍵輕型燈具／無碰撞飾品的隱形互動錨點 ArmorStand。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onInteractAnchor(PlayerInteractAtEntityEvent event) {
        if (!manager.isEnabled() || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Entity entity = event.getRightClicked();
        if (!manager.getRenderer().isFurnitureEntity(entity)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        UUID instId = manager.getRenderer().getInstanceId(entity);
        FurnitureInstance inst = manager.getById(instId);
        if (inst == null || !manager.checkDebounce(player)) {
            return;
        }
        boolean forceEdit = manager.getSlimefunRegistry().isWrenchItem(player.getInventory().getItemInMainHand())
                || player.isSneaking()
                || manager.isLayoutMode(player);
        Location clickPoint = entity.getLocation().clone().add(event.getClickedPosition());
        manager.handleClickFurniture(player, inst, forceEdit, clickPoint);
    }

    /** 左鍵（含手機基岩單擊）輕型燈具／無碰撞飾品的互動錨點。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onDamageFurnitureEntity(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        if (!manager.getRenderer().isFurnitureEntity(victim)) {
            return;
        }
        event.setCancelled(true);
        if (!manager.isEnabled() || !(event.getDamager() instanceof Player player)) {
            return;
        }
        UUID instId = manager.getRenderer().getInstanceId(victim);
        FurnitureInstance inst = manager.getById(instId);
        if (inst == null || !manager.checkDebounce(player)) {
            return;
        }
        boolean forceEdit = manager.getSlimefunRegistry().isWrenchItem(player.getInventory().getItemInMainHand())
                || player.isSneaking()
                || manager.isLayoutMode(player);
        manager.handleClickFurniture(player, inst, forceEdit, victim.getLocation());
    }

    /** 阻止任何非玩家來源傷害或清除互動錨點。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onAnyDamageFurnitureEntity(EntityDamageEvent event) {
        if (manager.getRenderer().isFurnitureEntity(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    /** 阻止給隱形互動錨點 ArmorStand 穿戴裝備或拿取物品。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (manager.getRenderer().isFurnitureEntity(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    // ==================== 防破壞／防覆蓋／防爆炸／防活塞防線 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        FurnitureInstance inst = manager.getAtBlock(event.getBlock());
        if (inst == null) {
            return;
        }
        // 阻止原版直接敲碎 BARRIER，改走安全編輯／收回流程避免吃掉展示物
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (manager.checkDebounce(player)) {
            manager.openEditor(player, inst);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (manager.getAtBlock(event.getBlockPlaced()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Block target = event.getBlockClicked().getRelative(event.getBlockFace());
        if (manager.getAtBlock(target) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFromTo(BlockFromToEvent event) {
        if (manager.getAtBlock(event.getToBlock()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        Iterator<Block> it = event.blockList().iterator();
        while (it.hasNext()) {
            if (manager.getAtBlock(it.next()) != null) {
                it.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        Iterator<Block> it = event.blockList().iterator();
        while (it.hasNext()) {
            if (manager.getAtBlock(it.next()) != null) {
                it.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) {
            if (manager.getAtBlock(b) != null || manager.getAtBlock(b.getRelative(event.getDirection())) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block b : event.getBlocks()) {
            if (manager.getAtBlock(b) != null || manager.getAtBlock(b.getRelative(event.getDirection())) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // ==================== 區塊與玩家離線生命週期 ====================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkLoad(ChunkLoadEvent event) {
        manager.handleChunkLoad(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        manager.handleChunkUnload(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        manager.clearPlayerTransientState(event.getPlayer().getUniqueId());
    }
}
