package com.kubryan.sfutilitybridge.portal;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrameBounds;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.WaterMob;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 科技傳送門零延遲秒傳服務（5A）、寵物／拴繩和平生物連帶（1B）與跨世界隔離（3A）。
 */
public final class PortalTeleportService {

    /**
     * 純 Java 防鬼打牆狀態追蹤器（便於 JUnit 5 單元測試）：
     * 傳送落地後同時施加時間冷卻與「須先完全離開目標門洞」鎖定，徹底消除雙向無限循環。
     */
    public static final class CooldownTracker {
        private final Map<UUID, Long> cooldownUntilMillis = new ConcurrentHashMap<>();
        private final Map<UUID, String> lockedInsideNodeId = new ConcurrentHashMap<>();
        private final Map<UUID, Long> lastWarnMillis = new ConcurrentHashMap<>();

        public void recordTeleportArrival(UUID playerId, String destinationNodeId, long nowMillis, int cooldownSeconds) {
            if (playerId == null) return;
            long until = nowMillis + Math.max(0, cooldownSeconds) * 1000L;
            cooldownUntilMillis.put(playerId, until);
            if (destinationNodeId != null) {
                lockedInsideNodeId.put(playerId, destinationNodeId);
            }
        }

        /**
         * 每輪掃描更新玩家所在門洞狀態；僅當玩家已離開鎖定門洞且超過冷卻時間時才允許觸發傳送。
         */
        public boolean canTrigger(UUID playerId, @Nullable String currentNodeId, long nowMillis) {
            if (playerId == null) return false;
            String locked = lockedInsideNodeId.get(playerId);
            if (locked != null && !locked.equals(currentNodeId)) {
                // 玩家已離開前次抵達的門洞，解除門洞滯留鎖
                lockedInsideNodeId.remove(playerId);
                locked = null;
            }
            if (currentNodeId == null) {
                return false;
            }
            if (locked != null) {
                return false;
            }
            long until = cooldownUntilMillis.getOrDefault(playerId, 0L);
            return nowMillis >= until;
        }

        public boolean shouldSendWarn(UUID playerId, long nowMillis, long minIntervalMillis) {
            Long last = lastWarnMillis.get(playerId);
            if (last != null && nowMillis - last < minIntervalMillis) {
                return false;
            }
            lastWarnMillis.put(playerId, nowMillis);
            return true;
        }

        public void clear(UUID playerId) {
            if (playerId == null) return;
            cooldownUntilMillis.remove(playerId);
            lockedInsideNodeId.remove(playerId);
            lastWarnMillis.remove(playerId);
        }

        public void clearAll() {
            cooldownUntilMillis.clear();
            lockedInsideNodeId.clear();
            lastWarnMillis.clear();
        }
    }

    /** 純邏輯和平生物白名單判斷（嚴格排除敵對怪、Boss 與菁英詞綴怪）。 */
    public static boolean isPeacefulLeashCandidate(
            boolean isEnemy,
            boolean isBoss,
            boolean isEliteTagged,
            boolean isWhitelistedPeacefulType
    ) {
        if (isEnemy || isBoss || isEliteTagged) {
            return false;
        }
        return isWhitelistedPeacefulType;
    }

    private final SFUtilityBridge plugin;
    private final PortalModule module;
    private final CooldownTracker cooldownTracker = new CooldownTracker();
    private final Set<UUID> pendingTeleports = ConcurrentHashMap.newKeySet();

    private BukkitTask scanTask;

    public PortalTeleportService(SFUtilityBridge plugin, PortalModule module) {
        this.plugin = plugin;
        this.module = module;
    }

    public CooldownTracker getCooldownTracker() {
        return cooldownTracker;
    }

    public void start() {
        stop();
        int interval = Math.max(1, module.getConfig().getCheckIntervalTicks());
        this.scanTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickScanPlayers, interval, interval);
    }

    public void stop() {
        if (scanTask != null) {
            scanTask.cancel();
            scanTask = null;
        }
        pendingTeleports.clear();
        cooldownTracker.clearAll();
    }

    private void tickScanPlayers() {
        if (!module.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID pid = player.getUniqueId();
            if (pendingTeleports.contains(pid) || player.isDead() || !player.isValid()) {
                continue;
            }
            World world = player.getWorld();
            if (!module.isWorldAllowed(world)) {
                cooldownTracker.canTrigger(pid, null, now);
                continue;
            }

            Location loc = player.getLocation();
            PortalNode matchedNode = findNodeAtLocation(world.getName(), loc);
            String matchedId = matchedNode != null ? matchedNode.id() : null;

            if (!cooldownTracker.canTrigger(pid, matchedId, now)) {
                continue;
            }

            if (!matchedNode.isBound()) {
                if (cooldownTracker.shouldSendWarn(pid, now, 2500L)) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&e[傳送門] 此傳送門尚未綁定頻率。"));
                }
                continue;
            }

            Optional<PortalNode> peerOpt = module.getRepository().getPeerNode(matchedNode.id());
            Optional<PortalFrequency> freqOpt = module.getRepository().getFrequency(matchedNode.frequencyId());
            if (peerOpt.isEmpty() || freqOpt.isEmpty()) {
                if (cooldownTracker.shouldSendWarn(pid, now, 2500L)) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&e[傳送門] 此頻率尚未配對另一端（1/2）。"));
                }
                continue;
            }

            PortalNode destination = peerOpt.get();
            World destWorld = Bukkit.getWorld(destination.world());
            if (destWorld == null || !module.isWorldAllowed(destWorld)) {
                if (cooldownTracker.shouldSendWarn(pid, now, 2500L)) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&c[傳送門] 目標世界未載入或已封鎖跨界傳送。"));
                }
                continue;
            }

            executeTeleport(player, matchedNode, destination, freqOpt.get());
        }
    }

    private @Nullable PortalNode findNodeAtLocation(String worldName, Location loc) {
        double px = loc.getX();
        double py = loc.getY() + 0.5; // 使用腰部高度判斷避免腳邊擦邊誤觸
        double pz = loc.getZ();

        for (PortalNode node : module.getRepository().getAllNodes()) {
            if (!worldName.equals(node.world())) {
                continue;
            }
            Optional<PortalFrameBounds> boundsOpt = module.getCachedBounds(node.id());
            if (boundsOpt.isEmpty()) {
                continue;
            }
            PortalFrameBounds b = boundsOpt.get();
            if (isInsidePortalAabb(px, py, pz, b)) {
                return node;
            }
        }
        return null;
    }

    static boolean isInsidePortalAabb(double px, double py, double pz, PortalFrameBounds b) {
        double axisCoord = (b.axis() == PortalAxis.X) ? px : pz;
        double normalCoord = (b.axis() == PortalAxis.X) ? pz : px;
        return normalCoord >= b.fixedNormal() + 0.1 && normalCoord <= b.fixedNormal() + 0.9
                && axisCoord >= b.innerMinAxis() && axisCoord <= b.innerMaxAxis() + 1.0
                && py >= b.innerMinY() && py <= b.innerMaxY() + 1.0;
    }

    private void executeTeleport(Player player, PortalNode source, PortalNode destination, PortalFrequency freq) {
        UUID pid = player.getUniqueId();
        World destWorld = Bukkit.getWorld(destination.world());
        if (destWorld == null) {
            return;
        }
        pendingTeleports.add(pid);

        int cx = destination.x() >> 4;
        int cz = destination.z() >> 4;
        destWorld.getChunkAtAsync(cx, cz).whenComplete((chunk, ex) -> Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (!player.isOnline() || player.isDead()) {
                    return;
                }
                if (ex != null) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&c[傳送門] 載入目標區塊失敗，請稍後再試。"));
                    return;
                }
                // 再次確認目標節點仍存在且有效配對
                Optional<PortalNode> freshDestOpt = module.getRepository().getNodeById(destination.id());
                if (freshDestOpt.isEmpty() || !source.frequencyId().equals(freshDestOpt.get().frequencyId())) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&e[傳送門] 目標傳送門已變更或拆除。"));
                    return;
                }
                PortalNode freshDest = freshDestOpt.get();
                Optional<PortalFrameBounds> destBoundsOpt = module.resolveOrCacheBounds(freshDest);
                if (destBoundsOpt.isEmpty()) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&c[傳送門] 目標門框結構已損毀，無法安全傳送。"));
                    return;
                }

                PortalFrameBounds destBounds = destBoundsOpt.get();
                Location safeExit = findSafeExitLocation(destWorld, destBounds);
                if (safeExit == null) {
                    long now = System.currentTimeMillis();
                    if (cooldownTracker.shouldSendWarn(pid, now, 2500L)) {
                        player.sendActionBar(BaseMenu.colorizeItemText("&c[傳送門] 目標門前 2 格被方塊堵住或不安全，已取消傳送。"));
                    }
                    cooldownTracker.recordTeleportArrival(pid, source.id(), now, 1);
                    return;
                }

                // 傳送前先收集符合條件的寵物與拴繩和平生物
                List<Entity> petsToBring = new ArrayList<>();
                List<LivingEntity> leashedToBring = new ArrayList<>();
                collectCompanions(player, petsToBring, leashedToBring);

                // 先於出發點播放粒子與音效
                Location originLoc = player.getLocation();
                Particle.DustOptions dust = new Particle.DustOptions(freq.color().getDustColor(), 1.2f);
                originLoc.getWorld().spawnParticle(Particle.DUST, originLoc.clone().add(0, 1, 0), 16, 0.35, 0.6, 0.35, 0.0, dust);
                originLoc.getWorld().playSound(originLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.65f, 1.35f);

                // 暫時解開拴繩避免跨世界斷繩掉落物品，傳送完成後下一 tick 自動重掛
                for (LivingEntity mob : leashedToBring) {
                    mob.setLeashHolder(null);
                }

                cooldownTracker.recordTeleportArrival(pid, freshDest.id(), System.currentTimeMillis(), module.getConfig().getCooldownSeconds());

                player.teleport(safeExit);
                if (plugin.getLivingAtlasManager() != null) {
                    plugin.getLivingAtlasManager().recordPortalUse(freq, source, player);
                }
                destWorld.spawnParticle(Particle.DUST, safeExit.clone().add(0, 1, 0), 20, 0.35, 0.6, 0.35, 0.0, dust);
                destWorld.playSound(safeExit, Sound.BLOCK_BEACON_ACTIVATE, 0.55f, 1.6f);
                player.sendActionBar(BaseMenu.colorizeItemText("&b✦ 已傳送至頻率「&f" + freq.name() + "&b」"));

                for (Entity pet : petsToBring) {
                    if (pet.isValid() && !pet.isDead()) {
                        pet.teleport(safeExit);
                    }
                }
                for (LivingEntity mob : leashedToBring) {
                    if (mob.isValid() && !mob.isDead()) {
                        mob.teleport(safeExit);
                    }
                }
                if (!leashedToBring.isEmpty()) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (!player.isOnline() || player.isDead()) {
                            return;
                        }
                        for (LivingEntity mob : leashedToBring) {
                            if (mob.isValid() && !mob.isDead() && !mob.isLeashed()) {
                                mob.setLeashHolder(player);
                            }
                        }
                    }, 1L);
                }
            } finally {
                pendingTeleports.remove(pid);
            }
        }));
    }

    private void collectCompanions(Player player, List<Entity> petsOut, List<LivingEntity> leashedOut) {
        PortalConfig cfg = module.getConfig();
        double radius = cfg.getCompanionRadius();
        if (radius <= 0.0 || (!cfg.isBringTamedPets() && !cfg.isBringLeashedPeacefulMobs())) {
            return;
        }
        UUID pid = player.getUniqueId();
        for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead()) {
                continue;
            }
            if (isEliteTagged(living)) {
                continue;
            }
            // 1. 已馴服且未坐下的寵物
            if (cfg.isBringTamedPets() && living instanceof Tameable tameable
                    && tameable.isTamed() && pid.equals(tameable.getOwnerUniqueId())) {
                if (living instanceof org.bukkit.entity.Sittable sittable && sittable.isSitting()) {
                    continue;
                }
                petsOut.add(living);
                continue;
            }
            // 2. 正被此玩家拴繩牽著的和平／中立生物（嚴格過濾敵對怪與 Boss）
            if (cfg.isBringLeashedPeacefulMobs() && living.isLeashed()
                    && player.equals(living.getLeashHolder())) {
                boolean isEnemy = living instanceof Enemy;
                boolean isBoss = living instanceof Boss;
                boolean isWhitelisted = living instanceof Animals
                        || living instanceof AbstractVillager
                        || living instanceof Allay
                        || living instanceof IronGolem
                        || living instanceof Snowman
                        || living instanceof WaterMob;
                if (isPeacefulLeashCandidate(isEnemy, isBoss, false, isWhitelisted)) {
                    leashedOut.add(living);
                }
            }
        }
    }

    private boolean isEliteTagged(Entity entity) {
        var pdc = entity.getPersistentDataContainer();
        for (var key : pdc.getKeys()) {
            if (key.getKey().startsWith("sfu_elite")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 檢查目標門前 2 格落地安全性（無熔岩、無窒息、腳下具實心支撐），並將朝向調整為面向門外。
     */
    private @Nullable Location findSafeExitLocation(World world, PortalFrameBounds b) {
        double centerAxis = (b.innerMinAxis() + b.innerMaxAxis() + 1) * 0.5;
        int feetY = b.innerMinY();

        int[] normalOffsets = {1, 2, -1, -2};
        for (int offset : normalOffsets) {
            int nx = (b.axis() == PortalAxis.X) ? (int) Math.floor(centerAxis) : (b.fixedNormal() + offset);
            int nz = (b.axis() == PortalAxis.X) ? (b.fixedNormal() + offset) : (int) Math.floor(centerAxis);
            if (!isSafeStandingColumn(world, nx, feetY, nz)) {
                continue;
            }
            double ex = (b.axis() == PortalAxis.X) ? centerAxis : (nx + 0.5);
            double ez = (b.axis() == PortalAxis.X) ? (nz + 0.5) : centerAxis;
            float yaw = facingYaw(b.axis(), offset > 0 ? 1 : -1);
            return new Location(world, ex, feetY, ez, yaw, 0.0f);
        }
        return null;
    }

    private static float facingYaw(PortalAxis axis, int dirSign) {
        if (axis == PortalAxis.X) {
            // 法線 Z：+Z 朝南 (0), -Z 朝北 (180)
            return dirSign > 0 ? 0.0f : 180.0f;
        }
        // 法線 X：+X 朝東 (-90), -X 朝西 (90)
        return dirSign > 0 ? -90.0f : 90.0f;
    }

    private static boolean isSafeStandingColumn(World world, int x, int feetY, int z) {
        if (feetY <= world.getMinHeight() || feetY + 1 >= world.getMaxHeight()) {
            return false;
        }
        Block floor = world.getBlockAt(x, feetY - 1, z);
        Block feet = world.getBlockAt(x, feetY, z);
        Block head = world.getBlockAt(x, feetY + 1, z);
        if (!floor.getType().isSolid() || floor.getType() == Material.MAGMA_BLOCK || floor.getType() == Material.CACTUS) {
            return false;
        }
        return isPassableSafe(feet.getType()) && isPassableSafe(head.getType());
    }

    private static boolean isPassableSafe(Material mat) {
        if (mat == Material.LAVA || mat == Material.FIRE || mat == Material.SOUL_FIRE
                || mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE
                || mat == Material.POWDER_SNOW || mat == Material.CACTUS
                || mat == Material.WITHER_ROSE || mat == Material.SWEET_BERRY_BUSH) {
            return false;
        }
        return mat.isAir() || !mat.isSolid();
    }
}
