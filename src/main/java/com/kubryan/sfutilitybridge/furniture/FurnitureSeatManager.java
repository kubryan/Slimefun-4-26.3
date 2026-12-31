package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.pose.PoseManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 傢俱單人／雙人座椅乘坐管理器：
 * <ul>
 *     <li>採非持久化無碰撞隱形 {@code Marker ArmorStand}，雙端（Java + 基岩）穩定入座。</li>
 *     <li>與 {@link PoseManager}、{@link SoulProjectionManager} 互斥檢查，避免雙重騎乘衝突。</li>
 *     <li>下座時延遲 1 tick 傳回安全落腳點，避免卡進 {@code BARRIER} 碰撞箱。</li>
 * </ul>
 */
public final class FurnitureSeatManager implements Listener {

    private record SeatKey(UUID instanceId, int seatIndex) {
    }

    private record SeatSession(
            UUID playerUuid,
            SeatKey seatKey,
            ArmorStand seatEntity,
            Location safeReturnLocation
    ) {
    }

    private final SFUtilityBridge plugin;
    private final Map<UUID, SeatSession> byPlayer = new ConcurrentHashMap<>();
    private final Map<SeatKey, SeatSession> bySeatKey = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> seatEntityToPlayer = new ConcurrentHashMap<>();

    public FurnitureSeatManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public boolean isSittingOnFurniture(Player player) {
        return player != null && byPlayer.containsKey(player.getUniqueId());
    }

    /**
     * 讓玩家入座至傢俱上距離最近的空座位。
     */
    public boolean sitPlayer(Player player, FurnitureInstance inst, FurnitureDefinition def) {
        if (player == null || !player.isOnline() || !def.isSeat()) {
            return false;
        }
        if (player.isInsideVehicle() || isSittingOnFurniture(player)) {
            return false;
        }
        PoseManager pose = plugin.getPoseManager();
        if (pose != null && (pose.isSitting(player) || pose.isCrawling(player))) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 請先取消目前坐姿或趴下狀態再入座。"));
            return false;
        }
        SoulProjectionManager soul = plugin.getSoulProjectionManager();
        if (soul != null && soul.isProjecting(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[傢俱] 靈魂出竅期間無法入座。"));
            return false;
        }

        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null || !world.equals(player.getWorld())) {
            return false;
        }

        // 尋找距離玩家最近的空座位
        List<LocalVec3> offsets = def.seatOffsets();
        int bestIndex = -1;
        double bestDistSq = Double.MAX_VALUE;
        Location bestLoc = null;
        Location playerLoc = player.getLocation();

        for (int i = 0; i < offsets.size(); i++) {
            SeatKey key = new SeatKey(inst.instanceId(), i);
            SeatSession existing = bySeatKey.get(key);
            if (existing != null && existing.seatEntity().isValid() && !existing.seatEntity().getPassengers().isEmpty()) {
                continue;
            }
            LocalVec3 local = offsets.get(i);
            LocalVec3 worldOff = FurniturePolicy.transformLocalPoint(
                    local.x(), local.y(), local.z(),
                    inst.yawDegrees(),
                    inst.offsetX(), inst.offsetY(), inst.offsetZ()
            );
            Location candidate = new Location(
                    world,
                    inst.anchor().x() + 0.5 + worldOff.x(),
                    inst.anchor().y() + worldOff.y() - 0.52,
                    inst.anchor().z() + 0.5 + worldOff.z(),
                    inst.yawDegrees(),
                    0f
            );
            double distSq = candidate.distanceSquared(playerLoc);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                bestIndex = i;
                bestLoc = candidate;
            }
        }

        if (bestIndex < 0 || bestLoc == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 這張「&f" + def.displayName() + "&e」的座位已經坐滿了！"));
            return false;
        }

        Location safeReturn = player.getLocation().clone();
        final Location spawnLoc = bestLoc;
        ArmorStand seat = world.spawn(spawnLoc, ArmorStand.class, stand -> {
            stand.setPersistent(false);
            stand.setMarker(true);
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setSmall(true);
            stand.setBasePlate(false);
            stand.setArms(false);
            stand.setCanPickupItems(false);
            stand.setRotation(inst.yawDegrees(), 0f);
        });

        SeatKey seatKey = new SeatKey(inst.instanceId(), bestIndex);
        SeatSession session = new SeatSession(player.getUniqueId(), seatKey, seat, safeReturn);
        byPlayer.put(player.getUniqueId(), session);
        bySeatKey.put(seatKey, session);
        seatEntityToPlayer.put(seat.getUniqueId(), player.getUniqueId());

        if (!seat.addPassenger(player)) {
            cleanupSession(session, false);
            return false;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_WOOL_STEP, 0.5f, 1.2f);
        return true;
    }

    /** 傢俱被收回、旋轉或微調移動時，安全讓該傢俱上所有玩家起身。 */
    public void ejectAllOnFurniture(UUID instanceId) {
        if (instanceId == null) {
            return;
        }
        List<SeatSession> targets = new ArrayList<>();
        for (SeatSession session : byPlayer.values()) {
            if (instanceId.equals(session.seatKey().instanceId())) {
                targets.add(session);
            }
        }
        for (SeatSession s : targets) {
            cleanupSession(s, true);
        }
    }

    public void shutdown() {
        for (SeatSession session : new ArrayList<>(byPlayer.values())) {
            cleanupSession(session, false);
        }
        byPlayer.clear();
        bySeatKey.clear();
        seatEntityToPlayer.clear();
    }

    private void cleanupSession(SeatSession session, boolean teleportBack) {
        if (session == null) {
            return;
        }
        byPlayer.remove(session.playerUuid());
        bySeatKey.remove(session.seatKey());
        ArmorStand seat = session.seatEntity();
        if (seat != null) {
            seatEntityToPlayer.remove(seat.getUniqueId());
            if (seat.isValid()) {
                seat.eject();
                seat.remove();
            }
        }
        if (teleportBack) {
            Player player = Bukkit.getPlayer(session.playerUuid());
            if (player != null && player.isOnline()) {
                Location target = session.safeReturnLocation();
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    if (target != null && target.getWorld() != null && target.getWorld().equals(player.getWorld())) {
                        player.teleport(target);
                    } else {
                        player.teleport(player.getLocation().clone().add(0, 0.55, 0));
                    }
                }, 1L);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDismount(EntityDismountEvent event) {
        Entity dismounted = event.getDismounted();
        UUID owner = seatEntityToPlayer.get(dismounted.getUniqueId());
        if (owner == null) {
            return;
        }
        SeatSession session = byPlayer.get(owner);
        if (session != null) {
            cleanupSession(session, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        SeatSession session = byPlayer.get(event.getPlayer().getUniqueId());
        if (session != null) {
            cleanupSession(session, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        SeatSession session = byPlayer.get(event.getEntity().getUniqueId());
        if (session != null) {
            cleanupSession(session, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        SeatSession session = byPlayer.get(event.getPlayer().getUniqueId());
        if (session != null && event.getCause() != PlayerTeleportEvent.TeleportCause.UNKNOWN) {
            cleanupSession(session, false);
        }
    }
}
