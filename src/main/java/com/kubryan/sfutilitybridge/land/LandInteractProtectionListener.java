package com.kubryan.sfutilitybridge.land;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.Objects;

/**
 * 領地互動、裝飾、載具與掉落物保護監聽器（15 支事件）。
 */
final class LandInteractProtectionListener implements Listener {

    private final LandProtectionSupport support;
    private final ClaimManager claimManager;

    LandInteractProtectionListener(LandProtectionSupport support) {
        this.support = support;
        this.claimManager = support.claimManager;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Action action = event.getAction();
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(block.getLocation());
        if (claim == null) {
            return;
        }

        Player player = event.getPlayer();
        Material type = block.getType();
        FlagResolver resolver = claimManager.flagResolver();

        // 左鍵龍蛋瞬移防堵
        if (action == Action.LEFT_CLICK_BLOCK) {
            if (type == Material.DRAGON_EGG && !support.canBreakOrPlace(player, claim, LandFlag.DESTROY)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-break", "&c你沒有權限移動此領地內的龍蛋。");
            }
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) {
            return;
        }

        if (handleCommonBlockInteract(event, player, claim, block, type, action, resolver)) {
            return;
        }

        // 右鍵工具改動方塊（斧頭剝皮／刮銅、鋤頭翻土、鏟子草徑／滅營火、打火石、蜂蠟、剪刀、骨粉）
        if (action == Action.RIGHT_CLICK_BLOCK && LandProtectionSupport.isWorldModifyingHandItem(event.getItem())) {
            if (!support.canBreakOrPlace(player, claim, LandFlag.PLACE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-place", "&c你沒有權限修改此領地的方塊。");
            }
        }
    }

    private boolean handleCommonBlockInteract(
            PlayerInteractEvent event,
            Player player,
            Claim claim,
            Block block,
            Material type,
            Action action,
            FlagResolver resolver
    ) {
        // 0. Slimefun 放置機器／方塊（涵蓋頭顱型發電機、電容、Networks 節點、無線收發器等）
        if (action == Action.RIGHT_CLICK_BLOCK && LandProtectionSupport.isSlimefunBlock(block)) {
            // 空中纜車公開／小隊路線之車站與月台候車終端允許具搭乘權限訪客直接操作
            if (support.plugin.getCablewayManager() != null
                    && support.plugin.getCablewayManager().shouldBypassLandUseProtection(block, player)) {
                return true;
            }
            // 平滑實體電梯公開／小隊權限允許具搭乘權限訪客直接操作樓層呼叫面板
            if (support.plugin.getElevatorManager() != null
                    && support.plugin.getElevatorManager().shouldBypassLandUseProtection(block, player)) {
                return true;
            }
            if (!resolver.isAllowed(player, claim, LandFlag.SF_MACHINE_USE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-sf-use", "&c你沒有權限操作此領地內的黏液科技機器。");
            }
            return true;
        }

        // 1. 床
        if (Tag.BEDS.isTagged(type)) {
            if (!resolver.isAllowed(player, claim, LandFlag.BED)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-bed", "&c你沒有權限使用此領地的床。");
            }
            return true;
        }

        // 2. 容器（箱子、木桶、熔爐、漏斗、界伏盒等）
        if (block.getState() instanceof InventoryHolder) {
            if (!resolver.isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-container", "&c你沒有權限開啟此領地的容器。");
            }
            return true;
        }

        // 3. 細項機關 Flag（門、按鈕、拉桿、鐵砧、烽火台），未單獨設定時回退至 USE
        if (Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type)) {
            if (!support.canUseSubFlag(player, claim, LandFlag.DOOR)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-door", "&c你沒有權限開關此領地的門與柵欄門。");
            }
            return true;
        }
        if (Tag.BUTTONS.isTagged(type)) {
            if (!support.canUseSubFlag(player, claim, LandFlag.BUTTON)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-button", "&c你沒有權限操作此領地的按鈕。");
            }
            return true;
        }
        if (Tag.PRESSURE_PLATES.isTagged(type)) {
            if (!support.canUseSubFlag(player, claim, LandFlag.PRESSURE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-pressure", "&c你沒有權限觸發此領地的壓力板。");
            }
            return true;
        }
        if (type == Material.LEVER) {
            if (!support.canUseSubFlag(player, claim, LandFlag.LEVER)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-lever", "&c你沒有權限操作此領地的拉桿。");
            }
            return true;
        }
        if (type == Material.REPEATER || type == Material.COMPARATOR) {
            if (!support.canUseSubFlag(player, claim, LandFlag.DIODE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-diode", "&c你沒有權限調整此領地的紅石中繼器或比較器。");
            }
            return true;
        }
        if (Tag.ANVIL.isTagged(type)) {
            if (!support.canUseSubFlag(player, claim, LandFlag.ANVIL)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-anvil", "&c你沒有權限使用此領地的鐵砧。");
            }
            return true;
        }
        if (type == Material.BEACON) {
            if (!support.canUseSubFlag(player, claim, LandFlag.BEACON)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-beacon", "&c你沒有權限操作此領地的烽火台。");
            }
            return true;
        }

        // 4. 其他一般互動方塊（工作台、TNT、蛋糕、莓果、蜂箱、告示牌等）
        if (support.isUsableBlock(type) || Tag.SIGNS.isTagged(type) || Tag.ALL_HANGING_SIGNS.isTagged(type)) {
            if ((Tag.SIGNS.isTagged(type) || Tag.ALL_HANGING_SIGNS.isTagged(type))
                    && support.plugin.getSignWaypointManager() != null
                    && support.plugin.getSignWaypointManager().shouldBypassLandUseProtection(block, player)) {
                return true;
            }
            if (Tag.SIGNS.isTagged(type)
                    && support.plugin.getPassThroughLabelManager() != null
                    && support.plugin.getPassThroughLabelManager().shouldBypassLandSignProtection(block, player)) {
                return true;
            }
            if (!resolver.isAllowed(player, claim, LandFlag.USE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-use", "&c你沒有權限與此領地的方塊互動。");
            }
            return true;
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE)) {
                event.setCancelled(true);
            }
            return;
        }
        if (event instanceof HangingBreakByEntityEvent byEntity) {
            Entity remover = byEntity.getRemover();
            if (remover instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                remover = shooter;
            }
            if (remover instanceof Player player) {
                if (!support.canBreakOrPlace(player, claim, LandFlag.DESTROY)) {
                    event.setCancelled(true);
                    support.notifyDenied(player, "messages.land-deny-break", "&c你沒有權限在此領地破壞裝飾與展示框。");
                }
            } else if (!resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        if (support.plugin.getCablewayManager() != null
                && support.plugin.getCablewayManager().isCablewayEntity(event.getRightClicked())) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getRightClicked().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(event.getPlayer(), claim, LandFlag.CONTAINER)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-container", "&c你沒有權限拿取或更動此領地的盔甲座裝備。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity target = event.getRightClicked();
        if (support.plugin.getCablewayManager() != null
                && support.plugin.getCablewayManager().isCablewayEntity(target)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(target.getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (target instanceof ItemFrame || target instanceof ArmorStand) {
            if (target instanceof ItemFrame frame
                    && support.plugin.getPassThroughLabelManager() != null
                    && support.plugin.getPassThroughLabelManager().shouldBypassLandItemFrameProtection(frame, player)) {
                return;
            }
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-container", "&c你沒有權限操作此領地的展示框或盔甲座。");
            }
            return;
        }
        if (target instanceof AbstractVillager) {
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.TRADE)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-trade", "&c你沒有權限與此領地內的村民交易。");
            }
            return;
        }
        if (target instanceof InventoryHolder) {
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-container", "&c你沒有權限開啟此領地內的容器載具或背包。");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (!claimManager.settings().isEnabled() || event.getPlayer() == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !support.canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地放置實體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (!claimManager.settings().isEnabled() || event.getPlayer() == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !support.canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地放置畫作或展示框。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getVehicle().getLocation());
        if (claim == null) {
            return;
        }
        Player attacker = support.resolvePlayerAttacker(event.getAttacker());
        if (attacker != null && !support.canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            support.notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getVehicle().getLocation());
        if (claim == null) {
            return;
        }
        Player attacker = support.resolvePlayerAttacker(event.getAttacker());
        if (attacker != null && !support.canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            support.notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()
                && Objects.equals(from.getWorld(), to.getWorld())) {
            return;
        }
        Claim toClaim = claimManager.getClaimAt(to);
        if (toClaim == null) {
            return;
        }
        Claim fromClaim = claimManager.getClaimAt(from);
        if (support.isSameClaim(fromClaim, toClaim)) {
            return;
        }
        Vehicle vehicle = event.getVehicle();
        for (Entity passenger : vehicle.getPassengers()) {
            if (passenger instanceof Player player
                    && !claimManager.flagResolver().isAllowed(player, toClaim, LandFlag.MOVE)) {
                vehicle.eject();
                player.teleport(from);
                support.notifyDenied(player, "messages.land-deny-move", "&c你沒有權限騎乘載具進入領地 &f" + toClaim.name() + "&c。");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerLeash(PlayerLeashEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !support.canUseSubFlag(event.getPlayer(), claim, LandFlag.LEASH)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-leash", "&c你沒有權限牽走此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerShear(PlayerShearEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !support.canUseSubFlag(event.getPlayer(), claim, LandFlag.SHEAR)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-shear", "&c你沒有權限修剪此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityMount(EntityMountEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        // 平滑實體電梯公開／小隊乘位放行，避免領地未開 RIDING 旗標阻擋訪客搭梯
        if (support.plugin.getElevatorManager() != null
                && support.plugin.getElevatorManager().shouldBypassLandRidingProtection(event.getMount(), player)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getMount().getLocation());
        if (claim != null && !support.canUseSubFlag(player, claim, LandFlag.RIDING)) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-riding", "&c你沒有權限騎乘此領地內的生物或載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity caught = event.getCaught();
        if (caught == null || caught instanceof Item) {
            return;
        }
        Claim claim = claimManager.getClaimAt(caught.getLocation());
        if (claim != null && !support.canUseSubFlag(event.getPlayer(), claim, LandFlag.HOOK)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-hook", "&c你沒有權限用釣竿勾拉此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onItemPickup(EntityPickupItemEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getItem().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.ITEM_PICKUP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onItemDrop(PlayerDropItemEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.ITEM_DROP)) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-drop", "&c此領地禁止丟棄物品。");
        }
    }
}
