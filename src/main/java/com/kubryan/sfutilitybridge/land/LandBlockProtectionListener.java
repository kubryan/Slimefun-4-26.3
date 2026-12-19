package com.kubryan.sfutilitybridge.land;

import com.destroystokyo.paper.event.block.AnvilDamagedEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowman;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.world.StructureGrowEvent;

/**
 * 領地方塊、環境與機關類保護監聽器（21 支事件）。
 */
final class LandBlockProtectionListener implements Listener {

    private final LandProtectionSupport support;
    private final ClaimManager claimManager;

    LandBlockProtectionListener(LandProtectionSupport support) {
        this.support = support;
        this.claimManager = support.claimManager;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Block block = event.getBlock();
        Claim claim = claimManager.getClaimAt(block.getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        boolean isSfBlock = LandProtectionSupport.isSlimefunBlock(block);
        LandFlag requiredFlag = isSfBlock ? LandFlag.SF_MACHINE_BREAK : LandFlag.DESTROY;
        if (!support.canBreakOrPlace(player, claim, requiredFlag)) {
            event.setCancelled(true);
            support.notifyDenied(
                    player,
                    isSfBlock ? "messages.land-deny-sf-break" : "messages.land-deny-break",
                    isSfBlock ? "&c你沒有權限破壞此領地內的黏液科技機器。" : "&c你沒有權限在此領地破壞方塊。"
            );
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Claim claim = claimManager.getClaimAt(event.getBlockPlaced().getLocation());
        if (claim != null && !support.canBreakOrPlace(player, claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            support.notifyDenied(player, "messages.land-deny-place", "&c你沒有權限在此領地放置方塊。");
            return;
        }
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (BlockState state : multi.getReplacedBlockStates()) {
                Claim stateClaim = claimManager.getClaimAt(state.getLocation());
                if (stateClaim != null && !support.canBreakOrPlace(player, stateClaim, LandFlag.PLACE)) {
                    event.setCancelled(true);
                    support.notifyDenied(player, "messages.land-deny-place", "&c你沒有權限在此領地放置方塊。");
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        event.blockList().removeIf(block -> {
            Claim claim = claimManager.getClaimAt(block.getLocation());
            return claim != null && !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        event.blockList().removeIf(block -> {
            Claim claim = claimManager.getClaimAt(block.getLocation());
            return claim != null && !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        if (event.getSource().getType() == Material.FIRE) {
            if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
                event.setCancelled(true);
            }
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.LEAF_DECAY)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockForm(BlockFormEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Material formed = event.getNewState().getType();
        if (formed != Material.ICE && formed != Material.FROSTED_ICE && formed != Material.SNOW) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ICE_FORM)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityBlockForm(EntityBlockFormEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Snowman)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SNOW_TRAIL)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAnvilDamaged(AnvilDamagedEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location loc = event.getInventory().getLocation();
        if (loc == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(loc);
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ANVIL_BREAK)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Material mat = event.getBlock().getType();
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        if (mat == Material.ICE || mat == Material.FROSTED_ICE || mat == Material.SNOW || mat == Material.SNOW_BLOCK) {
            if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ICE_MELT)) {
                event.setCancelled(true);
            }
            return;
        }
        if (mat == Material.FARMLAND
                || Tag.CORAL_BLOCKS.isTagged(mat)
                || Tag.CORALS.isTagged(mat)
                || Tag.WALL_CORALS.isTagged(mat)) {
            if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.DRY_UP)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim toClaim = claimManager.getClaimAt(event.getToBlock().getLocation());
        if (toClaim == null) {
            return;
        }
        Claim fromClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (support.isSameClaim(fromClaim, toClaim)) {
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(toClaim, LandFlag.FLUID_FLOW)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim pistonClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        for (Block moved : event.getBlocks()) {
            Claim movedClaim = claimManager.getClaimAt(moved.getLocation());
            if (movedClaim != null && !support.isSameClaim(pistonClaim, movedClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(movedClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
            Block dest = moved.getRelative(event.getDirection());
            Claim destClaim = claimManager.getClaimAt(dest.getLocation());
            if (destClaim != null && !support.isSameClaim(pistonClaim, destClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(destClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim pistonClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        for (Block moved : event.getBlocks()) {
            Claim movedClaim = claimManager.getClaimAt(moved.getLocation());
            if (movedClaim != null && !support.isSameClaim(pistonClaim, movedClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(movedClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
            Block dest = moved.getRelative(event.getDirection());
            Claim destClaim = claimManager.getClaimAt(dest.getLocation());
            if (destClaim != null && !support.isSameClaim(pistonClaim, destClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(destClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !support.canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地傾倒液體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !support.canBreakOrPlace(event.getPlayer(), claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-break", "&c你沒有權限在此領地舀取液體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEntity(PlayerBucketEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(event.getPlayer(), claim, LandFlag.USE)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-use", "&c你沒有權限捕撈此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player != null) {
            if (!support.canIgnite(player, claim)) {
                event.setCancelled(true);
                support.notifyDenied(player, "messages.land-deny-ignite", "&c你沒有權限在此領地點火。");
            }
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Block source = event.getBlock();
        if (!(source.getBlockData() instanceof Directional directional)) {
            return;
        }
        Block target = source.getRelative(directional.getFacing());
        Claim targetClaim = claimManager.getClaimAt(target.getLocation());
        if (targetClaim == null) {
            return;
        }
        Claim sourceClaim = claimManager.getClaimAt(source.getLocation());
        if (support.isSameClaim(sourceClaim, targetClaim)) {
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(targetClaim, LandFlag.FLUID_FLOW)
                || !claimManager.flagResolver().resolveEnvironmentFlag(targetClaim, LandFlag.EXPLOSION_DAMAGE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockFertilize(BlockFertilizeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        event.getBlocks().removeIf(state -> {
            Claim claim = claimManager.getClaimAt(state.getLocation());
            if (claim == null) {
                return false;
            }
            return player != null
                    ? !support.canBreakOrPlace(player, claim, LandFlag.PLACE)
                    : !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.PLACE);
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim originClaim = claimManager.getClaimAt(event.getLocation());
        Player player = event.getPlayer();
        event.getBlocks().removeIf(state -> {
            Claim stateClaim = claimManager.getClaimAt(state.getLocation());
            if (stateClaim == null || support.isSameClaim(originClaim, stateClaim)) {
                return false;
            }
            return player == null || !support.canBreakOrPlace(player, stateClaim, LandFlag.PLACE);
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !support.canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            support.notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限編輯此領地內的告示牌。");
        }
    }
}
