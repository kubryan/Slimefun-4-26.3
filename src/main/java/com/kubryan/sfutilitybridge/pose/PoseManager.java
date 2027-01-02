package com.kubryan.sfutilitybridge.pose;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityToggleSwimEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 輕量互動動作系統（右鍵樓梯／半磚／地毯坐下 ＋ {@code /sit} ＋ {@code /crawl} 趴下）：
 * <ul>
 *     <li>座位使用非持久化隱形 Marker {@link ArmorStand}，離線／起身／方塊被破壞／關服皆自動徹底清除。</li>
 *     <li>趴下使用游泳姿態搭配僅對本人可見的頭頂假屏障，移動時即時更新並還原舊格，零殘留方塊。</li>
 * </ul>
 */
public final class PoseManager implements Listener {

    private final SFUtilityBridge plugin;

    /** playerUuid -> 座位實體與原始位置 */
    private final Map<UUID, SeatSession> seats = new ConcurrentHashMap<>();
    /** seatEntityUuid -> playerUuid */
    private final Map<UUID, UUID> seatEntityToPlayer = new ConcurrentHashMap<>();
    /** playerUuid -> 目前顯示假屏障的頭頂方塊位置 */
    private final Map<UUID, Location> crawlingBarriers = new ConcurrentHashMap<>();

    private boolean enabled;
    private boolean rightClickStairsSit;

    private record SeatSession(ArmorStand seat, Location blockLoc, Location returnLoc) {}

    public PoseManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("pose.enabled", true);
        this.rightClickStairsSit = plugin.getConfig().getBoolean("pose.right-click-sit", true);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void shutdown() {
        for (UUID uuid : new java.util.ArrayList<>(seats.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            standUp(uuid, p, false);
        }
        seats.clear();
        seatEntityToPlayer.clear();
        for (UUID uuid : new java.util.ArrayList<>(crawlingBarriers.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            stopCrawling(uuid, p);
        }
        crawlingBarriers.clear();
    }

    public boolean isSitting(Player player) {
        return player != null && seats.containsKey(player.getUniqueId());
    }

    public boolean isCrawling(Player player) {
        return player != null && crawlingBarriers.containsKey(player.getUniqueId());
    }

    // ==================== 坐下邏輯 ====================

    public void toggleSitInPlace(Player player) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e互動動作功能目前已停用。");
            return;
        }
        if (isSitting(player)) {
            standUp(player.getUniqueId(), player, true);
            return;
        }
        if (!player.isOnGround() || player.isInsideVehicle() || player.isSwimming() || player.isFlying()) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e請站在地面上再坐下！"));
            return;
        }
        if (isCrawling(player)) {
            stopCrawling(player.getUniqueId(), player);
        }
        Location loc = player.getLocation();
        spawnSeatAndMount(player, loc.clone().add(0, -0.05, 0), loc.getBlock().getRelative(BlockFace.DOWN).getLocation());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRightClickSeatBlock(PlayerInteractEvent event) {
        if (!enabled || !rightClickStairsSit || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() || player.isInsideVehicle() || isSitting(player)) {
            return;
        }
        if (!player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null || !block.getRelative(BlockFace.UP).isPassable()) {
            return;
        }

        double yOffset = resolveSeatHeightOffset(block);
        if (yOffset < 0) {
            return;
        }
        // 檢查同一格是否已有人坐著
        Location blockLoc = block.getLocation();
        for (SeatSession s : seats.values()) {
            if (s.blockLoc().equals(blockLoc)) {
                return;
            }
        }

        event.setCancelled(true);
        if (isCrawling(player)) {
            stopCrawling(player.getUniqueId(), player);
        }

        float yaw = player.getLocation().getYaw();
        if (block.getBlockData() instanceof Stairs stairs) {
            yaw = faceToSeatYaw(stairs.getFacing());
        }
        Location seatLoc = new Location(block.getWorld(), block.getX() + 0.5, block.getY() + yOffset, block.getZ() + 0.5, yaw, 0f);
        spawnSeatAndMount(player, seatLoc, blockLoc);
    }

    private void spawnSeatAndMount(Player player, Location seatLoc, Location blockLoc) {
        Location returnLoc = player.getLocation().clone();
        ArmorStand seat = seatLoc.getWorld().spawn(seatLoc, ArmorStand.class, stand -> {
            stand.setPersistent(false);
            stand.setMarker(true);
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setSmall(true);
        });
        seats.put(player.getUniqueId(), new SeatSession(seat, blockLoc, returnLoc));
        seatEntityToPlayer.put(seat.getUniqueId(), player.getUniqueId());
        seat.addPassenger(player);
        player.sendActionBar(BaseMenu.colorizeItemText("&a已坐下 &7（按 Shift 起身）"));
    }

    private void standUp(UUID playerUuid, Player player, boolean restorePos) {
        SeatSession session = seats.remove(playerUuid);
        if (session == null) {
            return;
        }
        seatEntityToPlayer.remove(session.seat().getUniqueId());
        if (session.seat().isValid()) {
            session.seat().eject();
            session.seat().remove();
        }
        if (restorePos && player != null && player.isOnline()) {
            Location safeUp = player.getLocation().clone().add(0, 0.45, 0);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.teleport(safeUp);
                }
            });
        }
    }

    private static double resolveSeatHeightOffset(Block block) {
        Material mat = block.getType();
        BlockData data = block.getBlockData();
        if (Tag.STAIRS.isTagged(mat) && data instanceof Stairs stairs && stairs.getHalf() == Bisected.Half.BOTTOM) {
            return 0.45;
        }
        if (Tag.SLABS.isTagged(mat) && data instanceof Slab slab && slab.getType() == Slab.Type.BOTTOM) {
            return 0.45;
        }
        if (Tag.WOOL_CARPETS.isTagged(mat)) {
            return 0.05;
        }
        return -1.0;
    }

    private static float faceToSeatYaw(BlockFace stairFacing) {
        return switch (stairFacing) {
            case NORTH -> 0f;
            case SOUTH -> 180f;
            case EAST -> 90f;
            case WEST -> -90f;
            default -> 0f;
        };
    }

    // ==================== 趴下邏輯（/crawl） ====================

    public void clearPose(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (isSitting(player)) {
            standUp(uuid, player, false);
        }
        if (isCrawling(player)) {
            stopCrawling(uuid, player);
        }
    }

    public void toggleCrawl(Player player) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e互動動作功能目前已停用。");
            return;
        }
        if (isCrawling(player)) {
            stopCrawling(player.getUniqueId(), player);
            player.sendActionBar(BaseMenu.colorizeItemText("&7已結束趴下狀態。"));
            return;
        }
        if (isSitting(player)) {
            standUp(player.getUniqueId(), player, false);
        }
        if (player.isFlying() || player.isInsideVehicle() || !player.isOnGround()) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e請站在地面上再使用趴下動作！"));
            return;
        }
        updateCrawlBarrier(player, player.getLocation());
        player.setSwimming(true);
        player.sendActionBar(BaseMenu.colorizeItemText("&b已進入趴下狀態 &7（按 Shift 或再次輸入 /crawl 起身）"));
    }

    private void updateCrawlBarrier(Player player, Location playerLoc) {
        Block above = playerLoc.getBlock().getRelative(BlockFace.UP);
        Location newLoc = above.getLocation();
        Location oldLoc = crawlingBarriers.get(player.getUniqueId());
        if (oldLoc != null && oldLoc.equals(newLoc)) {
            return;
        }
        if (oldLoc != null) {
            restoreRealBlock(player, oldLoc);
        }
        if (above.getType().isAir()) {
            player.sendBlockChange(newLoc, Material.BARRIER.createBlockData());
            crawlingBarriers.put(player.getUniqueId(), newLoc);
        } else {
            crawlingBarriers.put(player.getUniqueId(), newLoc);
        }
    }

    private void stopCrawling(UUID uuid, Player player) {
        Location oldLoc = crawlingBarriers.remove(uuid);
        if (player != null && player.isOnline()) {
            if (oldLoc != null) {
                restoreRealBlock(player, oldLoc);
            }
            player.setSwimming(false);
        }
    }

    private static void restoreRealBlock(Player player, Location loc) {
        if (loc.getWorld() != null && loc.getWorld().equals(player.getWorld())) {
            player.sendBlockChange(loc, loc.getBlock().getBlockData());
        }
    }

    // ==================== 清理與保護事件 ====================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDismount(EntityDismountEvent event) {
        UUID owner = seatEntityToPlayer.get(event.getDismounted().getUniqueId());
        if (owner != null) {
            Player p = (event.getEntity() instanceof Player pl) ? pl : Bukkit.getPlayer(owner);
            standUp(owner, p, true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onToggleSwim(EntityToggleSwimEvent event) {
        if (event.getEntity() instanceof Player player && !event.isSwimming() && isCrawling(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCrawlMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!isCrawling(player)) {
            return;
        }
        Location to = event.getTo();
        if (to == null) return;
        if (event.getFrom().getBlockX() != to.getBlockX()
                || event.getFrom().getBlockY() != to.getBlockY()
                || event.getFrom().getBlockZ() != to.getBlockZ()) {
            updateCrawlBarrier(player, to);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && isCrawling(event.getPlayer())) {
            stopCrawling(event.getPlayer().getUniqueId(), event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSeatBlockBreak(BlockBreakEvent event) {
        Location broken = event.getBlock().getLocation();
        for (Map.Entry<UUID, SeatSession> e : new java.util.ArrayList<>(seats.entrySet())) {
            if (e.getValue().blockLoc().equals(broken)) {
                standUp(e.getKey(), Bukkit.getPlayer(e.getKey()), false);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        standUp(uuid, event.getPlayer(), false);
        stopCrawling(uuid, event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        standUp(uuid, event.getEntity(), false);
        stopCrawling(uuid, event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (isCrawling(event.getPlayer())) {
            stopCrawling(uuid, event.getPlayer());
        }
    }
}
