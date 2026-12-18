package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 主題 2：次元裂隙（奇異博士傳送門）演出器。
 * <ul>
 *     <li>面前 2.2 格（遇牆安全縮短至 1.2～2.0 格）展開旋轉切線火花圓環。</li>
 *     <li>半互動混合：開門 0.5 秒（10 ticks）後主動走入立即傳送；站立不動則於 2.5 秒（50 ticks）自動吸入。</li>
 *     <li>僅發起者可穿過（旁觀玩家可見特效但不會被吸走）；抵達後於身後 1.0 格展開出門裂隙並於 0.8 秒內收合。</li>
 * </ul>
 */
final class DimensionalRiftAnimator {

    private static final int OPEN_TICKS = 10;
    private static final int AUTO_PULL_TICK = 50;
    private static final int PREVIEW_TOTAL_TICKS = 60;
    private static final int EXIT_CLOSE_TICKS = 16;

    private final SFUtilityBridge plugin;
    private final HomeTeleportAnimationManager manager;

    DimensionalRiftAnimator(SFUtilityBridge plugin, HomeTeleportAnimationManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    void start(Player player, CustomTeleportSession session) {
        Location origin = player.getLocation().clone();
        RiftPortalGeometry.Basis basis = RiftPortalGeometry.basisFromYaw(origin.getYaw());
        Location portalCenter = computeSafePortalCenter(origin, basis);
        RiftPortalGeometry.Vec3 portalVec = new RiftPortalGeometry.Vec3(
                portalCenter.getX(), portalCenter.getY(), portalCenter.getZ()
        );
        RiftColorPreset color = session.riftColor();
        double visibleRadius = manager.getRiftVisibleRadius();

        TeleportParticleAudience.Viewers initialViewers =
                TeleportParticleAudience.collectViewers(portalCenter.getWorld(), portalCenter, visibleRadius);
        if (manager.isSoundsEnabled()) {
            TeleportParticleAudience.playSound(initialViewers, portalCenter, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.35f);
            TeleportParticleAudience.playSound(initialViewers, portalCenter, Sound.ITEM_FIRECHARGE_USE, 0.55f, 1.15f);
        }

        if (session.isPreviewOnly()) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&6✦ 預覽中：&e次元裂隙（" + color.displayName() + "） &73 秒後自動關閉"));
        }

        final int[] tick = {0};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (session.isFinished()) {
                session.cancelTask();
                return;
            }
            Player live = Bukkit.getPlayer(session.playerUuid());
            if (live == null || !live.isOnline() || live.isDead()) {
                manager.abortCustomSession(session, "&e傳送已取消。");
                return;
            }

            int t = tick[0]++;
            double radius;
            if (session.isPreviewOnly()) {
                if (t >= PREVIEW_TOTAL_TICKS) {
                    manager.finishPreviewSession(session);
                    return;
                }
                if (t <= OPEN_TICKS) {
                    radius = RiftPortalGeometry.interpolateOpenRadius((double) t / OPEN_TICKS);
                } else if (t >= PREVIEW_TOTAL_TICKS - 12) {
                    radius = RiftPortalGeometry.interpolateCloseRadius((double) (t - (PREVIEW_TOTAL_TICKS - 12)) / 12.0);
                } else {
                    radius = RiftPortalGeometry.MAX_RADIUS;
                }
                renderPortalFrame(portalCenter, basis, radius, t, color, visibleRadius);
                return;
            }

            // 檢查玩家是否走離傳送門超過 6 格
            Location pLoc = live.getLocation();
            if (!pLoc.getWorld().equals(portalCenter.getWorld())) {
                manager.abortCustomSession(session, "&e已離開傳送門所在世界，傳送已取消。");
                return;
            }
            RiftPortalGeometry.Vec3 playerCenter = new RiftPortalGeometry.Vec3(
                    pLoc.getX(), pLoc.getY() + 0.95, pLoc.getZ()
            );
            if (RiftPortalGeometry.isTooFarFromPortal(playerCenter, portalVec)) {
                manager.abortCustomSession(session, "&e你已遠離次元裂隙，傳送自動取消。");
                spawnClosingBurst(portalCenter, basis, color, visibleRadius);
                return;
            }

            radius = (t <= OPEN_TICKS)
                    ? RiftPortalGeometry.interpolateOpenRadius((double) t / OPEN_TICKS)
                    : RiftPortalGeometry.MAX_RADIUS;
            renderPortalFrame(portalCenter, basis, radius, t, color, visibleRadius);

            if (manager.isSoundsEnabled() && t % 18 == 8) {
                TeleportParticleAudience.Viewers v =
                        TeleportParticleAudience.collectViewers(portalCenter.getWorld(), portalCenter, visibleRadius);
                TeleportParticleAudience.playSound(v, portalCenter, Sound.BLOCK_PORTAL_AMBIENT, 0.35f, 1.45f);
            }

            // ActionBar 半互動提示
            if (t >= OPEN_TICKS && t < AUTO_PULL_TICK && t % 5 == 0) {
                double remainSec = Math.max(0.1, (AUTO_PULL_TICK - t) / 20.0);
                live.sendActionBar(BaseMenu.colorizeItemText(
                        "&6✦ 次元裂隙已開啟！&e往前走入立即傳送 &7（或 &f"
                                + String.format(java.util.Locale.ROOT, "%.1f", remainSec) + "s &7後自動吸入）"));
            }

            boolean walkedIn = (t >= OPEN_TICKS) && RiftPortalGeometry.isPlayerInsidePortal(playerCenter, portalVec, basis);
            boolean autoPull = (t >= AUTO_PULL_TICK);
            if (walkedIn || autoPull) {
                // 等待目標 Chunk 預載完成（最多寬容多等 40 ticks）
                var chunkFuture = session.chunkFuture();
                if (chunkFuture != null && !chunkFuture.isDone() && t < AUTO_PULL_TICK + 40) {
                    return;
                }
                triggerTransit(live, session, portalCenter, basis, color, visibleRadius);
            }
        }, 0L, 1L);

        session.setTask(task);
    }

    private void triggerTransit(
            Player player,
            CustomTeleportSession session,
            Location originPortalCenter,
            RiftPortalGeometry.Basis originBasis,
            RiftColorPreset color,
            double visibleRadius
    ) {
        session.cancelTask();
        // 起點裂隙快速收合特效
        spawnClosingBurst(originPortalCenter, originBasis, color, visibleRadius);

        // 極短黑幕轉場（0.25s）
        player.showTitle(Title.title(
                BaseMenu.colorizeItemText("&0"),
                BaseMenu.colorizeItemText("&6✦ 穿越次元裂隙..."),
                Title.Times.times(Duration.ofMillis(80), Duration.ofMillis(180), Duration.ofMillis(180))
        ));

        manager.completeCustomTeleportArrival(player, session, arrivedLoc -> {
            // 在目的地玩家身後 1.0 格展開出門裂隙並於 0.8 秒內收合
            RiftPortalGeometry.Basis exitBasis = RiftPortalGeometry.basisFromYaw(arrivedLoc.getYaw());
            Location exitCenter = arrivedLoc.clone().add(
                    -exitBasis.forward().x() * 1.0,
                    RiftPortalGeometry.PORTAL_CENTER_Y_OFFSET,
                    -exitBasis.forward().z() * 1.0
            );
            TeleportParticleAudience.Viewers viewers =
                    TeleportParticleAudience.collectViewers(exitCenter.getWorld(), exitCenter, visibleRadius);
            if (manager.isSoundsEnabled()) {
                TeleportParticleAudience.playSound(viewers, exitCenter, Sound.ENTITY_ENDERMAN_TELEPORT, 0.85f, 1.15f);
                TeleportParticleAudience.playSound(viewers, exitCenter, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.55f, 1.4f);
            }
            spawnClosingBurst(exitCenter, exitBasis, color, visibleRadius);
        });
    }

    private void spawnClosingBurst(
            Location portalCenter,
            RiftPortalGeometry.Basis basis,
            RiftColorPreset color,
            double visibleRadius
    ) {
        final int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int s = step[0]++;
            if (s >= EXIT_CLOSE_TICKS || portalCenter.getWorld() == null) {
                task.cancel();
                return;
            }
            double r = RiftPortalGeometry.interpolateCloseRadius((double) s / EXIT_CLOSE_TICKS);
            renderPortalFrame(portalCenter, basis, r, s + 40, color, visibleRadius);
        }, 0L, 1L);
    }

    private void renderPortalFrame(
            Location center,
            RiftPortalGeometry.Basis basis,
            double radius,
            int tick,
            RiftColorPreset color,
            double visibleRadius
    ) {
        if (!manager.isParticlesEnabled() || center.getWorld() == null) {
            return;
        }
        TeleportParticleAudience.Viewers viewers =
                TeleportParticleAudience.collectViewers(center.getWorld(), center, visibleRadius);
        if (viewers.javaViewers().isEmpty() && viewers.bedrockViewers().isEmpty()) {
            return;
        }

        var primaryDust = color.primaryDust(1.15f);
        var secondaryDust = color.secondaryDust(0.95f);
        double spin = tick * 0.28;
        int ringPoints = 22;

        for (int i = 0; i < ringPoints; i++) {
            double angle = spin + (2.0 * Math.PI * i / ringPoints);
            RiftPortalGeometry.Vec3 off = RiftPortalGeometry.ringOffset(basis, radius, angle);
            Location pt = center.clone().add(off.x(), off.y(), off.z());
            // 基岩版每隔一點顯示一次（約 50% 精簡密度），流暢且仍保有完整火環
            boolean forBedrock = (i % 2 == 0);
            TeleportParticleAudience.spawnDust(viewers, pt, (i % 3 == 0) ? secondaryDust : primaryDust, forBedrock);

            // 每隔 5 個點噴射真實切線火花（奇異博士懸戒旋轉飛散感）
            if (i % 5 == (tick % 5)) {
                RiftPortalGeometry.Vec3 tan = RiftPortalGeometry.ringTangent(basis, angle);
                TeleportParticleAudience.spawnDirectional(
                        viewers,
                        color.sparkParticle(),
                        pt,
                        tan.x() * 0.85,
                        tan.y() * 0.85,
                        tan.z() * 0.85,
                        0.16,
                        forBedrock
                );
            }
        }

        // 門核內部螺旋微光粒子
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int k = 0; k < 4; k++) {
            double innerR = radius * Math.sqrt(rng.nextDouble()) * 0.78;
            double a = rng.nextDouble() * Math.PI * 2.0;
            RiftPortalGeometry.Vec3 off = RiftPortalGeometry.ringOffset(basis, innerR, a);
            Location pt = center.clone().add(off.x(), off.y(), off.z());
            TeleportParticleAudience.spawnSimple(viewers, color.coreParticle(), pt, 1, 0.02, 0.02, 0.02, 0.01, k < 2);
        }
    }

    private Location computeSafePortalCenter(Location origin, RiftPortalGeometry.Basis basis) {
        World world = origin.getWorld();
        double chosenDist = RiftPortalGeometry.DEFAULT_FORWARD_DISTANCE;
        if (world != null) {
            // 若正前方 2.2 格遇實心方塊阻擋，自動回退至 1.2～2.0 格安全距離
            for (double d = RiftPortalGeometry.DEFAULT_FORWARD_DISTANCE;
                 d >= RiftPortalGeometry.MIN_FORWARD_DISTANCE;
                 d -= 0.25) {
                Location candidate = origin.clone().add(
                        basis.forward().x() * d,
                        RiftPortalGeometry.PORTAL_CENTER_Y_OFFSET,
                        basis.forward().z() * d
                );
                Block b = candidate.getBlock();
                if (!b.getType().isSolid()) {
                    chosenDist = d;
                    break;
                }
                chosenDist = RiftPortalGeometry.MIN_FORWARD_DISTANCE;
            }
        }
        return origin.clone().add(
                basis.forward().x() * chosenDist,
                RiftPortalGeometry.PORTAL_CENTER_Y_OFFSET,
                basis.forward().z() * chosenDist
        );
    }
}
