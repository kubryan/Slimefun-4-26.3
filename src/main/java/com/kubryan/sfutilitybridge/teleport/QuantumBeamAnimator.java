package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 主題 4：星艦量子分解演出器（標準科幻約 2.2 秒）。
 * <ul>
 *     <li>起點分解（28 ticks = 1.4 秒）：雙道青白水平掃描光環上下掃描＋信標充能音效；
 *         過半後施加短暫隱形並以垂直上升光點粒子柱取代；不鎖視角，移動超過 1.2 格或受擊自動取消並還原隱形。</li>
 *     <li>終點重組（16 ticks = 0.8 秒）：抵達後解除隱形並由下而上發射凝聚掃描光環與光點粒子。</li>
 * </ul>
 */
final class QuantumBeamAnimator {

    private static final int ORIGIN_SCAN_TICKS = 28;
    private static final int DEMATERIALIZE_TICK = 16;
    private static final int ARRIVAL_REBUILD_TICKS = 16;
    private static final int PREVIEW_TICKS = 60;
    private static final double MAX_MOVE_DIST_SQ = 1.2 * 1.2;

    private static final Particle.DustOptions CYAN_RING =
            new Particle.DustOptions(Color.fromRGB(70, 235, 255), 1.05f);
    private static final Particle.DustOptions WHITE_RING =
            new Particle.DustOptions(Color.fromRGB(220, 252, 255), 1.2f);

    private final SFUtilityBridge plugin;
    private final HomeTeleportAnimationManager manager;

    QuantumBeamAnimator(SFUtilityBridge plugin, HomeTeleportAnimationManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    void start(Player player, CustomTeleportSession session) {
        Location origin = player.getLocation().clone();
        double visibleRadius = manager.getRiftVisibleRadius();

        TeleportParticleAudience.Viewers initViewers =
                TeleportParticleAudience.collectViewers(origin.getWorld(), origin, visibleRadius);
        if (manager.isSoundsEnabled()) {
            TeleportParticleAudience.playSound(initViewers, origin, Sound.BLOCK_BEACON_ACTIVATE, 0.75f, 1.35f);
        }

        if (session.isPreviewOnly()) {
            player.sendActionBar(BaseMenu.colorizeItemText("&b✦ 預覽中：&f星艦量子分解 &73 秒後自動結束"));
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
            if (session.isPreviewOnly()) {
                if (t >= PREVIEW_TICKS) {
                    manager.finishPreviewSession(session);
                    return;
                }
                double progress = (t % 30) / 30.0;
                renderScanRings(live.getLocation(), progress, true, visibleRadius);
                return;
            }

            // 檢查移動是否超過 1.2 格
            Location pLoc = live.getLocation();
            if (!pLoc.getWorld().equals(origin.getWorld())
                    || pLoc.distanceSquared(origin) > MAX_MOVE_DIST_SQ) {
                manager.abortCustomSession(session, "&e移動超過 1.2 格，量子分解已安全中止。");
                return;
            }

            double progress = Math.min(1.0, (double) t / ORIGIN_SCAN_TICKS);
            boolean risingBeam = (t >= DEMATERIALIZE_TICK);
            renderScanRings(pLoc, progress, risingBeam, visibleRadius);

            if (t == DEMATERIALIZE_TICK) {
                applyTemporaryInvisibility(live, session);
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.Viewers v =
                            TeleportParticleAudience.collectViewers(pLoc.getWorld(), pLoc, visibleRadius);
                    TeleportParticleAudience.playSound(v, pLoc, Sound.BLOCK_BEACON_AMBIENT, 0.65f, 1.8f);
                }
            }

            if (t % 5 == 0) {
                int pct = (int) Math.round(progress * 100.0);
                live.sendActionBar(BaseMenu.colorizeItemText("&b⚡ 量子分解中... &f" + pct + "%"));
            }

            if (t >= ORIGIN_SCAN_TICKS) {
                var chunkFuture = session.chunkFuture();
                if (chunkFuture != null && !chunkFuture.isDone() && t < ORIGIN_SCAN_TICKS + 40) {
                    return;
                }
                session.cancelTask();
                manager.completeCustomTeleportArrival(live, session, arrivedLoc -> {
                    clearTemporaryInvisibility(live, session);
                    TeleportParticleAudience.Viewers v =
                            TeleportParticleAudience.collectViewers(arrivedLoc.getWorld(), arrivedLoc, visibleRadius);
                    if (manager.isSoundsEnabled()) {
                        TeleportParticleAudience.playSound(v, arrivedLoc, Sound.BLOCK_BEACON_POWER_SELECT, 0.85f, 1.5f);
                    }
                    spawnArrivalReconstruction(arrivedLoc, visibleRadius);
                });
            }
        }, 0L, 1L);

        session.setTask(task);
    }

    static void applyTemporaryInvisibility(Player player, CustomTeleportSession session) {
        if (!session.isInvisibilityApplied()) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0, false, false, false));
            session.setInvisibilityApplied(true);
        }
    }

    static void clearTemporaryInvisibility(Player player, CustomTeleportSession session) {
        if (session.isInvisibilityApplied()) {
            player.removePotionEffect(PotionEffectType.INVISIBILITY);
            session.setInvisibilityApplied(false);
        }
    }

    private void renderScanRings(Location base, double progress, boolean risingColumn, double visibleRadius) {
        if (!manager.isParticlesEnabled() || base.getWorld() == null) {
            return;
        }
        TeleportParticleAudience.Viewers viewers =
                TeleportParticleAudience.collectViewers(base.getWorld(), base, visibleRadius);
        if (viewers.javaViewers().isEmpty() && viewers.bedrockViewers().isEmpty()) {
            return;
        }

        // 雙道水平掃描光環上下反向掃描
        double y1 = 0.1 + Math.sin(progress * Math.PI) * 1.95;
        double y2 = 2.05 - Math.sin(progress * Math.PI) * 1.95;
        double radius = 0.72;
        int points = 16;

        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i / points) + progress * 3.0;
            double dx = Math.cos(angle) * radius;
            double dz = Math.sin(angle) * radius;
            boolean forBedrock = (i % 2 == 0);
            TeleportParticleAudience.spawnDust(viewers, base.clone().add(dx, y1, dz), CYAN_RING, forBedrock);
            TeleportParticleAudience.spawnDust(viewers, base.clone().add(dx, y2, dz), WHITE_RING, forBedrock);
        }

        // 上升光點像素柱
        if (risingColumn) {
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            for (int k = 0; k < 5; k++) {
                double rx = (rng.nextDouble() - 0.5) * 0.85;
                double ry = rng.nextDouble() * 2.0;
                double rz = (rng.nextDouble() - 0.5) * 0.85;
                Location pt = base.clone().add(rx, ry, rz);
                TeleportParticleAudience.spawnDirectional(viewers, Particle.END_ROD, pt, 0.0, 0.45, 0.0, 0.14, k < 2);
                if (k == 0) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.ELECTRIC_SPARK, pt, 2, 0.15, 0.15, 0.15, 0.02, true);
                }
            }
        }
    }

    private void spawnArrivalReconstruction(Location dest, double visibleRadius) {
        if (!manager.isParticlesEnabled() || dest.getWorld() == null) {
            return;
        }
        final int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int s = step[0]++;
            if (s >= ARRIVAL_REBUILD_TICKS || dest.getWorld() == null) {
                task.cancel();
                return;
            }
            double progress = (double) s / ARRIVAL_REBUILD_TICKS;
            renderScanRings(dest, progress, true, visibleRadius);
        }, 0L, 1L);
    }
}
