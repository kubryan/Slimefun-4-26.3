package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 主題 3：櫻花忍術／暗影瞬身演出器（極速約 1.2 秒）。
 * <ul>
 *     <li>起點（8 ticks = 0.4 秒）：周身炸開旋轉花瓣／暗影漩渦，並於原地留下 0.8 秒微光殘影粒子輪廓後爆散。</li>
 *     <li>終點（16 ticks = 0.8 秒）：抵達瞬間向四周綻放旋風與輕響，不鎖視角、極快不拖時間。</li>
 * </ul>
 */
final class BlossomShadowAnimator {

    private static final int ORIGIN_CAST_TICKS = 8;
    private static final int AFTERIMAGE_TICKS = 16;
    private static final int ARRIVAL_BLOOM_TICKS = 16;
    private static final int PREVIEW_TICKS = 60;

    private final SFUtilityBridge plugin;
    private final HomeTeleportAnimationManager manager;

    BlossomShadowAnimator(SFUtilityBridge plugin, HomeTeleportAnimationManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    void start(Player player, CustomTeleportSession session) {
        StepStylePreset style = session.stepStyle();
        double visibleRadius = manager.getRiftVisibleRadius();
        Location originSnapshot = player.getLocation().clone();

        TeleportParticleAudience.Viewers initViewers =
                TeleportParticleAudience.collectViewers(originSnapshot.getWorld(), originSnapshot, visibleRadius);
        if (manager.isSoundsEnabled()) {
            TeleportParticleAudience.playSound(initViewers, originSnapshot, style.castSound(), 0.75f, 1.25f);
        }

        if (session.isPreviewOnly()) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&d✦ 預覽中：&f" + style.displayName() + " &73 秒後自動結束"));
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
                spawnSwirl(live.getLocation(), style, t, 1.15, visibleRadius);
                if (t == 15) {
                    spawnAfterimageSilhouette(originSnapshot, style, visibleRadius);
                }
                return;
            }

            spawnSwirl(live.getLocation(), style, t, 1.1, visibleRadius);

            if (t >= ORIGIN_CAST_TICKS) {
                var chunkFuture = session.chunkFuture();
                if (chunkFuture != null && !chunkFuture.isDone() && t < ORIGIN_CAST_TICKS + 40) {
                    return;
                }
                session.cancelTask();
                Location departedLoc = live.getLocation().clone();
                // 起點留下 0.8 秒微光殘影粒子輪廓
                spawnAfterimageSilhouette(departedLoc, style, visibleRadius);

                manager.completeCustomTeleportArrival(live, session, arrivedLoc -> {
                    TeleportParticleAudience.Viewers v =
                            TeleportParticleAudience.collectViewers(arrivedLoc.getWorld(), arrivedLoc, visibleRadius);
                    if (manager.isSoundsEnabled()) {
                        TeleportParticleAudience.playSound(v, arrivedLoc, style.arriveSound(), 0.85f, 1.15f);
                    }
                    spawnArrivalBloom(arrivedLoc, style, visibleRadius);
                });
            }
        }, 0L, 1L);

        session.setTask(task);
    }

    private void spawnSwirl(Location base, StepStylePreset style, int tick, double radius, double visibleRadius) {
        if (!manager.isParticlesEnabled() || base.getWorld() == null) {
            return;
        }
        TeleportParticleAudience.Viewers viewers =
                TeleportParticleAudience.collectViewers(base.getWorld(), base, visibleRadius);
        if (viewers.javaViewers().isEmpty() && viewers.bedrockViewers().isEmpty()) {
            return;
        }
        var pDust = style.primaryDust(1.1f);
        var sDust = style.secondaryDust(0.95f);

        for (int i = 0; i < 8; i++) {
            double angle = tick * 0.55 + (i * Math.PI / 4.0);
            double y = 0.2 + ((tick * 0.14 + i * 0.22) % 1.9);
            Location pt = base.clone().add(Math.cos(angle) * radius, y, Math.sin(angle) * radius);
            boolean forBedrock = (i % 2 == 0);
            TeleportParticleAudience.spawnDust(viewers, pt, (i % 2 == 0) ? pDust : sDust, forBedrock);
            if (i % 2 == 0) {
                TeleportParticleAudience.spawnSimple(viewers, style.mainParticle(), pt, 1, 0.08, 0.08, 0.08, 0.04, forBedrock);
            }
        }
    }

    /**
     * 在起點保留 0.8 秒（16 ticks）人形微光殘影粒子輪廓，最後一刻爆散消失。
     */
    private void spawnAfterimageSilhouette(Location origin, StepStylePreset style, double visibleRadius) {
        if (!manager.isParticlesEnabled() || origin.getWorld() == null) {
            return;
        }
        final int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int s = step[0]++;
            if (s >= AFTERIMAGE_TICKS || origin.getWorld() == null) {
                task.cancel();
                return;
            }
            TeleportParticleAudience.Viewers viewers =
                    TeleportParticleAudience.collectViewers(origin.getWorld(), origin, visibleRadius);
            if (viewers.javaViewers().isEmpty() && viewers.bedrockViewers().isEmpty()) {
                return;
            }
            var dust = style.secondaryDust(0.95f);
            if (s < AFTERIMAGE_TICKS - 2) {
                // 人形輪廓（腿部、軀幹、頭部）
                double[] heights = {0.35, 0.85, 1.25, 1.65};
                for (int i = 0; i < heights.length; i++) {
                    double spread = (i == 3) ? 0.15 : 0.24;
                    Location pt = origin.clone().add(
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * spread,
                            heights[i],
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * spread
                    );
                    TeleportParticleAudience.spawnDust(viewers, pt, dust, i % 2 == 0);
                }
            } else {
                // 最後 2 ticks 爆散消散
                Location mid = origin.clone().add(0, 1.0, 0);
                TeleportParticleAudience.spawnSimple(viewers, style.mainParticle(), mid, 14, 0.45, 0.55, 0.45, 0.12, true);
                if (style == StepStylePreset.SHADOW) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.SCULK_SOUL, mid, 6, 0.35, 0.45, 0.35, 0.06, true);
                }
            }
        }, 0L, 1L);
    }

    private void spawnArrivalBloom(Location dest, StepStylePreset style, double visibleRadius) {
        if (!manager.isParticlesEnabled() || dest.getWorld() == null) {
            return;
        }
        final int[] step = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            int s = step[0]++;
            if (s >= ARRIVAL_BLOOM_TICKS || dest.getWorld() == null) {
                task.cancel();
                return;
            }
            double expandingRadius = 0.35 + (s / (double) ARRIVAL_BLOOM_TICKS) * 1.85;
            spawnSwirl(dest, style, s + 20, expandingRadius, visibleRadius);
        }, 0L, 1L);
    }
}
