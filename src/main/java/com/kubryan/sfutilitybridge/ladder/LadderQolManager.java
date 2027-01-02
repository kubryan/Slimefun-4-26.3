package com.kubryan.sfutilitybridge.ladder;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Ladder;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 梯子體驗升級（Ladder QoL）管理器：
 * <ul>
 *     <li>快速滑落：爬梯時視角向下（預設 {@code pitch >= 55°}）且未蹲下，平滑加速滑落並自動清除摔落距離。</li>
 *     <li>輕量加速上爬：爬梯時視角向上（預設 {@code pitch <= -45°}）且正在上升，溫和提升爬升速度（不觸發原版反作弊）。</li>
 *     <li>向下延伸鋪設：手持梯子右鍵既有梯子時，自動沿同朝向向下延伸鋪設 1 格（上限預設 32 格），支援水源格自動含水、背後實心支撐檢查與領地 {@link LandFlag#BUILD} 權限檢查。</li>
 * </ul>
 */
public final class LadderQolManager implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;

    private volatile boolean enabled = true;
    private volatile boolean fastSlideDown = true;
    private volatile double slideDownPitch = LadderQolLogic.DEFAULT_SLIDE_PITCH_MIN;
    private volatile double slideDownSpeed = LadderQolLogic.DEFAULT_SLIDE_SPEED;
    private volatile boolean fastClimbUp = true;
    private volatile double climbUpPitch = LadderQolLogic.DEFAULT_CLIMB_PITCH_MAX;
    private volatile double climbUpSpeed = LadderQolLogic.DEFAULT_CLIMB_SPEED;
    private volatile boolean extendDownward = true;
    private volatile int maxExtendDepth = LadderQolLogic.DEFAULT_MAX_EXTEND_DEPTH;

    public LadderQolManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_ladder_fast_climb");
        reload();
    }

    @Override
    public String id() {
        return "ladder-qol";
    }

    @Override
    public String displayName() {
        return "梯子速滑與向下延伸";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("ladder-qol.enabled", true);
        this.fastSlideDown = cfg.getBoolean("ladder-qol.fast-slide-down", true);
        this.slideDownPitch = cfg.getDouble("ladder-qol.slide-down-pitch", LadderQolLogic.DEFAULT_SLIDE_PITCH_MIN);
        this.slideDownSpeed = LadderQolLogic.clampSlideSpeed(
                cfg.getDouble("ladder-qol.slide-down-speed", LadderQolLogic.DEFAULT_SLIDE_SPEED));
        this.fastClimbUp = cfg.getBoolean("ladder-qol.fast-climb-up", true);
        this.climbUpPitch = cfg.getDouble("ladder-qol.climb-up-pitch", LadderQolLogic.DEFAULT_CLIMB_PITCH_MAX);
        this.climbUpSpeed = LadderQolLogic.clampClimbSpeed(
                cfg.getDouble("ladder-qol.climb-up-speed", LadderQolLogic.DEFAULT_CLIMB_SPEED));
        this.extendDownward = cfg.getBoolean("ladder-qol.extend-downward", true);
        this.maxExtendDepth = LadderQolLogic.clampMaxExtendDepth(
                cfg.getInt("ladder-qol.max-extend-depth", LadderQolLogic.DEFAULT_MAX_EXTEND_DEPTH));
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

    // ==================== 快速滑落與輕量加速上爬 ====================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!enabled || (!fastSlideDown && !fastClimbUp)) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Block feetBlock = to.getBlock();
        if (feetBlock.getType() != Material.LADDER) {
            return;
        }
        Player player = event.getPlayer();
        boolean specialState = player.isFlying()
                || player.isGliding()
                || player.isSwimming()
                || player.isInsideVehicle()
                || player.getGameMode() == GameMode.SPECTATOR
                || isSoulProjecting(player);

        double deltaY = to.getY() - event.getFrom().getY();
        boolean grounded = isGroundedAtLadderBottom(player, to);

        LadderQolLogic.LadderMoveDecision decision = LadderQolLogic.computeLadderMove(
                enabled,
                isEnabledFor(player),
                player.isSneaking(),
                specialState,
                true,
                grounded,
                to.getPitch(),
                deltaY,
                fastSlideDown,
                slideDownPitch,
                slideDownSpeed,
                fastClimbUp,
                climbUpPitch,
                climbUpSpeed
        );

        if (decision.action() == LadderQolLogic.LadderMoveAction.FAST_SLIDE_DOWN) {
            Vector vel = player.getVelocity();
            vel.setY(decision.targetYVelocity());
            player.setVelocity(vel);
            if (decision.clearFallDistance()) {
                player.setFallDistance(0f);
            }
        } else if (decision.action() == LadderQolLogic.LadderMoveAction.FAST_CLIMB_UP) {
            Vector vel = player.getVelocity();
            if (vel.getY() < decision.targetYVelocity()) {
                vel.setY(decision.targetYVelocity());
                player.setVelocity(vel);
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean isGroundedAtLadderBottom(Player player, Location loc) {
        if (player.isOnGround()) {
            return true;
        }
        // 若腳下非常接近實心方塊且下方並非梯子，提前停止滑落加速以避免撞地微彈
        double fracY = loc.getY() - Math.floor(loc.getY());
        if (fracY < 0.08) {
            Block below = loc.getBlock().getRelative(BlockFace.DOWN);
            return below.getType() != Material.LADDER && !below.isPassable();
        }
        return false;
    }

    // ==================== 向下延伸鋪設梯子（含水梯子支援） ====================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onLadderExtend(PlayerInteractEvent event) {
        if (!enabled || !extendDownward || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.LADDER) {
            return;
        }
        if (!(clicked.getBlockData() instanceof Ladder clickedLadder)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking()
                || player.getGameMode() == GameMode.SPECTATOR
                || player.getGameMode() == GameMode.ADVENTURE
                || isSoulProjecting(player)) {
            return;
        }

        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        ItemStack offHand = player.getInventory().getItemInOffHand();
        boolean mainIsLadder = mainHand.getType() == Material.LADDER && mainHand.getAmount() > 0;
        boolean offIsLadder = offHand.getType() == Material.LADDER && offHand.getAmount() > 0;

        // 僅在對應觸發手持有梯子時執行；主手已有梯子時忽略副手重複觸發
        if (hand == EquipmentSlot.HAND && !mainIsLadder) {
            return;
        }
        if (hand == EquipmentSlot.OFF_HAND && (mainIsLadder || !offIsLadder)) {
            return;
        }

        BlockFace facing = clickedLadder.getFacing();
        Ladder template = (Ladder) Material.LADDER.createBlockData();
        template.setFacing(facing);

        World world = clicked.getWorld();
        int minY = world.getMinHeight();
        List<LadderQolLogic.ColumnCell> cells = new ArrayList<>();
        for (int depth = 1; depth <= maxExtendDepth; depth++) {
            int y = clicked.getY() - depth;
            if (y < minY) {
                cells.add(new LadderQolLogic.ColumnCell(depth, LadderQolLogic.ColumnCellKind.BLOCKED, false, false));
                break;
            }
            Block candidate = world.getBlockAt(clicked.getX(), y, clicked.getZ());
            Material type = candidate.getType();
            if (type == Material.LADDER && candidate.getBlockData() instanceof Ladder l && l.getFacing() == facing) {
                cells.add(new LadderQolLogic.ColumnCell(depth, LadderQolLogic.ColumnCellKind.SAME_LADDER, true, true));
                continue;
            }
            if (type.isAir()) {
                boolean supported = template.isSupported(candidate);
                boolean canBuild = supported && canBuildAt(player, candidate.getLocation());
                cells.add(new LadderQolLogic.ColumnCell(depth, LadderQolLogic.ColumnCellKind.REPLACEABLE_AIR, supported, canBuild));
                break;
            }
            if (type == Material.WATER) {
                boolean isSource = candidate.getBlockData() instanceof Levelled lv && lv.getLevel() == 0;
                LadderQolLogic.ColumnCellKind kind = isSource
                        ? LadderQolLogic.ColumnCellKind.REPLACEABLE_WATER_SOURCE
                        : LadderQolLogic.ColumnCellKind.REPLACEABLE_AIR;
                boolean supported = template.isSupported(candidate);
                boolean canBuild = supported && canBuildAt(player, candidate.getLocation());
                cells.add(new LadderQolLogic.ColumnCell(depth, kind, supported, canBuild));
                break;
            }
            cells.add(new LadderQolLogic.ColumnCell(depth, LadderQolLogic.ColumnCellKind.BLOCKED, false, false));
            break;
        }

        LadderQolLogic.ExtendDecision decision = LadderQolLogic.findDownwardExtendTarget(cells, maxExtendDepth);
        switch (decision.outcome()) {
            case PLACE_DRY, PLACE_WATERLOGGED -> {
                event.setCancelled(true);
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.DENY);

                Block target = world.getBlockAt(clicked.getX(), clicked.getY() - decision.targetDepth(), clicked.getZ());
                Ladder placed = (Ladder) Material.LADDER.createBlockData();
                placed.setFacing(facing);
                placed.setWaterlogged(decision.outcome() == LadderQolLogic.ExtendOutcome.PLACE_WATERLOGGED);
                target.setBlockData(placed, true);

                if (player.getGameMode() != GameMode.CREATIVE) {
                    ItemStack used = hand == EquipmentSlot.HAND ? mainHand : offHand;
                    used.setAmount(used.getAmount() - 1);
                    if (hand == EquipmentSlot.HAND) {
                        player.getInventory().setItemInMainHand(used.getAmount() > 0 ? used : null);
                    } else {
                        player.getInventory().setItemInOffHand(used.getAmount() > 0 ? used : null);
                    }
                }
                if (hand == EquipmentSlot.HAND) {
                    player.swingMainHand();
                } else {
                    player.swingOffHand();
                }
                world.playSound(target.getLocation().add(0.5, 0.5, 0.5),
                        Sound.BLOCK_LADDER_PLACE, SoundCategory.BLOCKS, 1.0f, 1.0f);
            }
            case NO_BUILD_PERMISSION -> {
                event.setCancelled(true);
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.DENY);
                player.sendActionBar(BaseMenu.colorizeItemText("&c你沒有權限在該領地延伸放置梯子。"));
            }
            case NO_SUPPORT -> {
                event.setCancelled(true);
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.DENY);
                player.sendActionBar(BaseMenu.colorizeItemText("&e下方延伸處背後缺少可附著的實體方塊。"));
            }
            case MAX_DEPTH_REACHED -> {
                event.setCancelled(true);
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.DENY);
                player.sendActionBar(BaseMenu.colorizeItemText("&e已達向下延伸上限（" + maxExtendDepth + " 格）。"));
            }
            case BLOCKED -> {
                event.setCancelled(true);
                event.setUseInteractedBlock(Event.Result.DENY);
                event.setUseItemInHand(Event.Result.DENY);
                player.sendActionBar(BaseMenu.colorizeItemText("&7下方已觸底或被方塊阻擋。"));
            }
        }
    }

    private boolean canBuildAt(Player player, Location location) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(location);
        if (claim == null) {
            return true;
        }
        return LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.PLACE);
    }

    private boolean isSoulProjecting(Player player) {
        return plugin.getSoulProjectionManager() != null
                && plugin.getSoulProjectionManager().isProjecting(player);
    }
}
