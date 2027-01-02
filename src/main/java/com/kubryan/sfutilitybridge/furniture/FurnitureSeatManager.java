package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.pose.PoseManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.Nullable;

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
 *     <li>下座優先沿用原版平滑下馬落點，僅在確實卡進 {@code BARRIER} 或實心方塊時補救並保留目前視角。</li>
 * </ul>
 */
public final class FurnitureSeatManager implements Listener {

    private record SeatKey(UUID instanceId, int seatIndex) {
    }

    private record SeatSession(
            UUID playerUuid,
            SeatKey seatKey,
            ArmorStand seatEntity,
            Location safeReturnLocation,
            int anchorY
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
        return sitPlayer(player, inst, def, null);
    }

    /**
     * 讓玩家入座至傢俱上的空座位（支援已坐於其他傢俱座位時直接切換）：
     * 若提供實際點擊座標 {@code preferredClickPoint}，優先選擇距離點擊位置最近的空位
     * （例如雙人沙發點擊 1 號位即坐 1 號位；已坐於 1 號位點擊 2 號位即可直接換位），
     * 未提供時才以玩家目前位置作為基準。
     */
    public boolean sitPlayer(
            Player player,
            FurnitureInstance inst,
            FurnitureDefinition def,
            @Nullable Location preferredClickPoint
    ) {
        if (player == null || !player.isOnline() || !def.isSeat()) {
            return false;
        }
        SeatSession currentSession = byPlayer.get(player.getUniqueId());
        if (currentSession != null && !currentSession.seatEntity().isValid()) {
            cleanupSession(currentSession, false, true);
            currentSession = null;
        }
        // 若玩家正在騎乘非傢俱載具（例如馬匹、礦車、纜車、船），不允許直接搶座
        if (player.isInsideVehicle()) {
            Entity vehicle = player.getVehicle();
            if (currentSession == null || !currentSession.seatEntity().equals(vehicle)) {
                return false;
            }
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

        List<LocalVec3> offsets = def.seatOffsets();
        Location playerLoc = player.getLocation();
        boolean hasExplicitClick = preferredClickPoint != null
                && preferredClickPoint.getWorld() != null
                && preferredClickPoint.getWorld().equals(world);
        Location targetLoc = hasExplicitClick ? preferredClickPoint : playerLoc;
        boolean usesBarrier = def.placementType().usesBarrier();
        SeatKey currentSeatKey = currentSession != null ? currentSession.seatKey() : null;

        // 預先計算所有座位的世界位置，便於判定是否點到自己目前坐著的同一個位子
        Location[] seatLocations = new Location[offsets.size()];
        for (int i = 0; i < offsets.size(); i++) {
            LocalVec3 local = offsets.get(i);
            LocalVec3 worldOff = FurniturePolicy.transformLocalPoint(
                    local.x(), local.y(), local.z(),
                    inst.yawDegrees(),
                    inst.offsetX(), inst.offsetY(), inst.offsetZ()
            );
            double seatX = inst.anchor().x() + 0.5 + worldOff.x();
            double seatY = FurniturePolicy.computeSeatSpawnY(inst.anchor().y(), worldOff.y(), usesBarrier);
            double seatZ = inst.anchor().z() + 0.5 + worldOff.z();
            seatLocations[i] = new Location(world, seatX, seatY, seatZ, inst.yawDegrees(), 0f);
        }

        // 若玩家正在此傢俱上，且明確點擊到自己目前坐著的那一格，保持不動（不誤跳到隔壁或彈出錯誤）
        if (currentSeatKey != null && currentSeatKey.instanceId().equals(inst.instanceId())) {
            if (offsets.size() <= 1) {
                return false;
            }
            if (hasExplicitClick) {
                int nearestClickedIdx = -1;
                double nearestTargetSq = Double.MAX_VALUE;
                double nearestPlayerSq = Double.MAX_VALUE;
                for (int i = 0; i < seatLocations.length; i++) {
                    double tSq = seatLocations[i].distanceSquared(targetLoc);
                    double pSq = seatLocations[i].distanceSquared(playerLoc);
                    if (nearestClickedIdx < 0 || FurniturePolicy.isBetterSeatCandidate(
                            tSq, pSq, nearestTargetSq, nearestPlayerSq)) {
                        nearestTargetSq = tSq;
                        nearestPlayerSq = pSq;
                        nearestClickedIdx = i;
                    }
                }
                if (nearestClickedIdx == currentSeatKey.seatIndex()) {
                    return false;
                }
            }
        }

        // 尋找距離點擊位置最近（未提供時為距離玩家最近）且上方空間安全的空座位
        int bestIndex = -1;
        double bestTargetDistSq = Double.MAX_VALUE;
        double bestPlayerDistSq = Double.MAX_VALUE;
        Location bestLoc = null;
        boolean hasFreeSeat = false;
        boolean blockedByObstacle = false;

        for (int i = 0; i < offsets.size(); i++) {
            SeatKey key = new SeatKey(inst.instanceId(), i);
            if (key.equals(currentSeatKey)) {
                continue;
            }
            SeatSession existing = bySeatKey.get(key);
            if (existing != null && existing.seatEntity().isValid() && !existing.seatEntity().getPassengers().isEmpty()) {
                continue;
            }
            hasFreeSeat = true;
            Location candidate = seatLocations[i];
            double eyeY = FurniturePolicy.estimateSeatedEyeY(candidate.getY());
            if (isEyeBoxSuffocating(world, candidate.getX(), eyeY, candidate.getZ())) {
                blockedByObstacle = true;
                continue;
            }
            double targetDistSq = candidate.distanceSquared(targetLoc);
            double playerDistSq = candidate.distanceSquared(playerLoc);
            if (bestIndex < 0 || FurniturePolicy.isBetterSeatCandidate(
                    targetDistSq, playerDistSq, bestTargetDistSq, bestPlayerDistSq)) {
                bestTargetDistSq = targetDistSq;
                bestPlayerDistSq = playerDistSq;
                bestIndex = i;
                bestLoc = candidate;
            }
        }

        if (bestIndex < 0 || bestLoc == null) {
            if (hasFreeSeat && blockedByObstacle) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 座位上方或周圍被方塊阻擋，無法安全入座。"));
            } else {
                player.sendMessage(BaseMenu.colorizeItemText("&e[傢俱] 這張「&f" + def.displayName() + "&e」的座位已經坐滿了！"));
            }
            return false;
        }

        // 切換座位時保留原本的安全站立點（避免把坐在舊椅子 BARRIER 內的座標誤存為返回點）；
        // 若連續跨椅移動超過 8 格，改於新座位旁尋找安全落腳點。
        Location safeReturn = resolveSafeReturnLocation(world, inst, bestLoc, playerLoc, currentSession);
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

        // 靜默移除舊座位（ensureSafeDismount=false，避免拉離新座位）
        if (currentSession != null) {
            cleanupSession(currentSession, false, true);
        }

        SeatKey seatKey = new SeatKey(inst.instanceId(), bestIndex);
        SeatSession session = new SeatSession(player.getUniqueId(), seatKey, seat, safeReturn, inst.anchor().y());
        byPlayer.put(player.getUniqueId(), session);
        bySeatKey.put(seatKey, session);
        seatEntityToPlayer.put(seat.getUniqueId(), player.getUniqueId());

        if (!seat.addPassenger(player)) {
            cleanupSession(session, false, true);
            return false;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_WOOL_STEP, 0.5f, 1.2f);
        return true;
    }

    private Location resolveSafeReturnLocation(
            World world,
            FurnitureInstance newInst,
            Location newSeatLoc,
            Location playerLoc,
            @Nullable SeatSession previousSession
    ) {
        if (previousSession == null) {
            return playerLoc.clone();
        }
        Location prevReturn = previousSession.safeReturnLocation();
        if (prevReturn != null
                && prevReturn.getWorld() != null
                && prevReturn.getWorld().equals(world)
                && prevReturn.distanceSquared(newSeatLoc) <= 64.0) {
            return prevReturn.clone();
        }
        int baseX = (int) Math.floor(newSeatLoc.getX());
        int baseY = newInst.anchor().y();
        int baseZ = (int) Math.floor(newSeatLoc.getZ());
        BlockFace[] cardinals = {BlockFace.SOUTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.WEST};
        for (BlockFace face : cardinals) {
            int nx = baseX + face.getModX();
            int nz = baseZ + face.getModZ();
            Block feet = world.getBlockAt(nx, baseY, nz);
            Block head = world.getBlockAt(nx, baseY + 1, nz);
            Block ground = world.getBlockAt(nx, baseY - 1, nz);
            if (feet.isPassable() && head.isPassable()
                    && !feet.isLiquid() && !head.isLiquid()
                    && !ground.isPassable() && !ground.isLiquid()) {
                return new Location(world, nx + 0.5, baseY, nz + 0.5, newInst.yawDegrees(), 0f);
            }
        }
        return new Location(world, newSeatLoc.getX(), baseY + 1.05, newSeatLoc.getZ(), newInst.yawDegrees(), 0f);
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
            cleanupSession(s, true, true);
        }
    }

    public void shutdown() {
        for (SeatSession session : new ArrayList<>(byPlayer.values())) {
            cleanupSession(session, false, true);
        }
        byPlayer.clear();
        bySeatKey.clear();
        seatEntityToPlayer.clear();
    }

    private void cleanupSession(SeatSession session, boolean ensureSafeDismount, boolean removeSeatImmediately) {
        if (session == null) {
            return;
        }
        byPlayer.remove(session.playerUuid());
        bySeatKey.remove(session.seatKey());
        ArmorStand seat = session.seatEntity();
        Location seatLoc = (seat != null && seat.isValid()) ? seat.getLocation().clone() : null;
        if (seat != null) {
            seatEntityToPlayer.remove(seat.getUniqueId());
            if (removeSeatImmediately && seat.isValid()) {
                seat.eject();
                seat.remove();
            }
        }
        if (ensureSafeDismount || (!removeSeatImmediately && seat != null)) {
            Player player = Bukkit.getPlayer(session.playerUuid());
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!removeSeatImmediately && seat != null && seat.isValid()) {
                    seat.remove();
                }
                if (!ensureSafeDismount || player == null || !player.isOnline() || isSittingOnFurniture(player)) {
                    return;
                }
                // 原版下座已將玩家平滑放在鄰近安全空位時不額外 teleport，避免瞬移／拉回感；
                // 僅在確實卡進 BARRIER 或實心方塊時補救移至最近安全落腳點，且保留目前視角。
                if (!isPlayerStuckInSolidBlock(player)) {
                    return;
                }
                Location rescue = resolveSafeRescueLocation(player, session, seatLoc);
                if (rescue != null) {
                    player.teleport(rescue);
                }
            });
        }
    }

    private static boolean isPlayerStuckInSolidBlock(Player player) {
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        final double halfWidth = 0.28;
        int minX = (int) Math.floor(loc.getX() - halfWidth);
        int maxX = (int) Math.floor(loc.getX() + halfWidth);
        int minY = (int) Math.floor(loc.getY() + 0.05);
        int maxY = (int) Math.floor(loc.getY() + 1.75);
        int minZ = (int) Math.floor(loc.getZ() - halfWidth);
        int maxZ = (int) Math.floor(loc.getZ() + halfWidth);
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    if (isFullSuffocatingBlock(world.getBlockAt(bx, by, bz))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    @Nullable
    private Location resolveSafeRescueLocation(Player player, SeatSession session, @Nullable Location seatLoc) {
        Location current = player.getLocation();
        World world = current.getWorld();
        if (world == null) {
            return null;
        }
        float yaw = current.getYaw();
        float pitch = current.getPitch();

        // 1. 優先尋找座位正前方與四周緊鄰的安全地面，維持原位起身手感
        Location center = (seatLoc != null && world.equals(seatLoc.getWorld())) ? seatLoc : current;
        int baseX = (int) Math.floor(center.getX());
        int baseY = session.anchorY();
        int baseZ = (int) Math.floor(center.getZ());
        BlockFace[] cardinals = {BlockFace.SOUTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.WEST};
        Location nearestAdjacent = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (BlockFace face : cardinals) {
            int nx = baseX + face.getModX();
            int nz = baseZ + face.getModZ();
            Block feet = world.getBlockAt(nx, baseY, nz);
            Block head = world.getBlockAt(nx, baseY + 1, nz);
            Block ground = world.getBlockAt(nx, baseY - 1, nz);
            if (feet.isPassable() && head.isPassable()
                    && !feet.isLiquid() && !head.isLiquid()
                    && !ground.isPassable() && !ground.isLiquid()) {
                Location cand = new Location(world, nx + 0.5, baseY, nz + 0.5, yaw, pitch);
                double dSq = cand.distanceSquared(current);
                if (dSq < nearestDistSq) {
                    nearestDistSq = dSq;
                    nearestAdjacent = cand;
                }
            }
        }
        if (nearestAdjacent != null) {
            return nearestAdjacent;
        }

        // 2. 四周皆受阻時，若座位正上方兩格淨空則站上椅頂
        Block aboveFeet = world.getBlockAt(baseX, baseY + 1, baseZ);
        Block aboveHead = world.getBlockAt(baseX, baseY + 2, baseZ);
        if (aboveFeet.isPassable() && aboveHead.isPassable() && !aboveFeet.isLiquid() && !aboveHead.isLiquid()) {
            return new Location(world, center.getX(), baseY + 1.0, center.getZ(), yaw, pitch);
        }

        // 3. 最後保底：使用入座前安全點，但保留玩家目前視角不拉扯鏡頭
        Location saved = session.safeReturnLocation();
        if (saved != null && saved.getWorld() != null && saved.getWorld().equals(world)) {
            Location copy = saved.clone();
            copy.setYaw(yaw);
            copy.setPitch(pitch);
            return copy;
        }
        return new Location(world, center.getX(), Math.max(current.getY() + 0.65, baseY + 1.05), center.getZ(), yaw, pitch);
    }

    /** 防止玩家入座傢俱時因微調角度、基岩端高度誤差或鄰近傢俱 BARRIER 觸發誤窒息扣血。 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSeatedSuffocation(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.SUFFOCATION) {
            return;
        }
        if (!(event.getEntity() instanceof Player player) || !isSittingOnFurniture(player)) {
            return;
        }
        if (isEyeTouchingFurnitureBarrier(player.getEyeLocation())) {
            event.setCancelled(true);
        }
    }

    private static boolean isEyeBoxSuffocating(World world, double seatX, double eyeY, double seatZ) {
        // 對應原版 Entity.isInWall()：玩家寬度 0.6 * 0.8 / 2 = 0.24
        final double halfWidth = 0.24;
        int minX = (int) Math.floor(seatX - halfWidth);
        int maxX = (int) Math.floor(seatX + halfWidth);
        int minZ = (int) Math.floor(seatZ - halfWidth);
        int maxZ = (int) Math.floor(seatZ + halfWidth);
        int blockY = (int) Math.floor(eyeY);
        for (int bx = minX; bx <= maxX; bx++) {
            for (int bz = minZ; bz <= maxZ; bz++) {
                Block block = world.getBlockAt(bx, blockY, bz);
                if (isFullSuffocatingBlock(block)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isFullSuffocatingBlock(Block block) {
        Material type = block.getType();
        if (type.isAir() || block.isPassable()) {
            return false;
        }
        if (type == Material.BARRIER) {
            return true;
        }
        return type.isOccluding();
    }

    private boolean isEyeTouchingFurnitureBarrier(Location eyeLoc) {
        FurnitureManager fm = plugin.getFurnitureManager();
        if (fm == null || eyeLoc == null || eyeLoc.getWorld() == null) {
            return false;
        }
        World world = eyeLoc.getWorld();
        final double halfWidth = 0.30;
        int minX = (int) Math.floor(eyeLoc.getX() - halfWidth);
        int maxX = (int) Math.floor(eyeLoc.getX() + halfWidth);
        int minY = (int) Math.floor(eyeLoc.getY() - 0.15);
        int maxY = (int) Math.floor(eyeLoc.getY() + 0.15);
        int minZ = (int) Math.floor(eyeLoc.getZ() - halfWidth);
        int maxZ = (int) Math.floor(eyeLoc.getZ() + halfWidth);
        for (int bx = minX; bx <= maxX; bx++) {
            for (int by = minY; by <= maxY; by++) {
                for (int bz = minZ; bz <= maxZ; bz++) {
                    Block block = world.getBlockAt(bx, by, bz);
                    if (block.getType() == Material.BARRIER && fm.getAtBlock(block) != null) {
                        return true;
                    }
                }
            }
        }
        return false;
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
            // 保留 ArmorStand 至本 tick 原版下馬計算完成，於下一個 tick 清除實體並僅於卡方塊時補救
            cleanupSession(session, true, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        SeatSession session = byPlayer.get(event.getPlayer().getUniqueId());
        if (session != null) {
            cleanupSession(session, false, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        SeatSession session = byPlayer.get(event.getEntity().getUniqueId());
        if (session != null) {
            cleanupSession(session, false, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        SeatSession session = byPlayer.get(event.getPlayer().getUniqueId());
        if (session != null && event.getCause() != PlayerTeleportEvent.TeleportCause.UNKNOWN) {
            cleanupSession(session, false, true);
        }
    }
}
