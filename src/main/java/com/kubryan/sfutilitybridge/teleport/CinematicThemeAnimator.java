package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

/**
 * 統一演出器：實作 6 種新主題（雷霆躍遷、隕星天降、霜結晶結、煉金魔法陣、虛空蝕界、潮汐漩渦）。
 * <ul>
 *     <li>純粒子與音效呈現、零 NMS、絕不破壞方塊或造成傷害。</li>
 *     <li>共用移動取消檢查、{@link TeleportParticleAudience} 可見度與 3 秒原地預覽模式。</li>
 * </ul>
 */
final class CinematicThemeAnimator {

    private static final int PREVIEW_TICKS = 60;
    private static final double MAX_MOVE_DIST_SQ = 1.2 * 1.2;

    private static final Particle.DustOptions ELECTRIC_BLUE = new Particle.DustOptions(Color.fromRGB(90, 215, 255), 1.15f);
    private static final Particle.DustOptions FROST_ICE = new Particle.DustOptions(Color.fromRGB(165, 240, 255), 1.15f);
    private static final Particle.DustOptions ARCANE_PURPLE = new Particle.DustOptions(Color.fromRGB(180, 95, 255), 1.1f);
    private static final Particle.DustOptions ARCANE_GOLD = new Particle.DustOptions(Color.fromRGB(255, 215, 85), 1.1f);
    private static final Particle.DustOptions VOID_DARK = new Particle.DustOptions(Color.fromRGB(85, 20, 130), 1.25f);
    private static final Particle.DustOptions TIDE_CYAN = new Particle.DustOptions(Color.fromRGB(40, 175, 235), 1.15f);

    private final SFUtilityBridge plugin;
    private final HomeTeleportAnimationManager manager;

    CinematicThemeAnimator(SFUtilityBridge plugin, HomeTeleportAnimationManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    static int originDurationTicks(TeleportAnimationTheme theme) {
        return switch (theme) {
            case THUNDER_STRIKE_TP -> 18; // ~0.9s + instant bolt arrival
            case METEOR_FALL -> 22;
            case FROST_CRYSTAL -> 22;
            case ARCANE_CIRCLE -> 26;
            case VOID_ECLIPSE -> 22;
            case ABYSS_TIDE -> 20;
            default -> 20;
        };
    }

    /**
     * 純 Java 幾何輔助：計算六芒星外圍頂點（每邊 3 等分採樣，用於煉金魔法陣與霜結晶結）。
     */
    static double[][] computeHexagramPoints(double radius, double rotationRad) {
        int samplesPerEdge = 4;
        double[][] pts = new double[6 * samplesPerEdge][2];
        int idx = 0;
        for (int tri = 0; tri < 2; tri++) {
            double offset = rotationRad + tri * (Math.PI / 3.0);
            for (int v = 0; v < 3; v++) {
                double a1 = offset + v * (Math.PI * 2.0 / 3.0);
                double a2 = offset + ((v + 1) % 3) * (Math.PI * 2.0 / 3.0);
                double x1 = Math.cos(a1) * radius;
                double z1 = Math.sin(a1) * radius;
                double x2 = Math.cos(a2) * radius;
                double z2 = Math.sin(a2) * radius;
                for (int s = 0; s < samplesPerEdge; s++) {
                    double frac = (double) s / samplesPerEdge;
                    pts[idx][0] = x1 + (x2 - x1) * frac;
                    pts[idx][1] = z1 + (z2 - z1) * frac;
                    idx++;
                }
            }
        }
        return pts;
    }

    /**
     * 純 Java 幾何輔助：計算螺旋座標偏移量。
     */
    static double[] computeSpiralOffset(double progress, double radius, double height, double angleOffsetRad) {
        double angle = progress * Math.PI * 4.0 + angleOffsetRad;
        return new double[]{
                Math.cos(angle) * radius,
                progress * height,
                Math.sin(angle) * radius
        };
    }

    void start(Player player, CustomTeleportSession session) {
        TeleportAnimationTheme theme = session.theme();
        Location origin = player.getLocation().clone();
        double visibleRadius = manager.getRiftVisibleRadius();
        int duration = originDurationTicks(theme);

        playStartSound(theme, origin, visibleRadius);
        if (session.isPreviewOnly()) {
            player.sendActionBar(BaseMenu.colorizeItemText("&b✦ 預覽中：&f" + theme.displayName() + " &73 秒後自動結束"));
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
                renderOriginFrame(theme, live.getLocation(), progress, t, visibleRadius);
                if (t == 28 && theme == TeleportAnimationTheme.THUNDER_STRIKE_TP) {
                    live.getWorld().strikeLightningEffect(live.getLocation());
                }
                return;
            }

            Location pLoc = live.getLocation();
            if (!pLoc.getWorld().equals(origin.getWorld()) || pLoc.distanceSquared(origin) > MAX_MOVE_DIST_SQ) {
                manager.abortCustomSession(session, "&e移動超過 1.2 格，傳送演出已安全中止。");
                return;
            }

            double progress = Math.min(1.0, (double) t / duration);
            renderOriginFrame(theme, pLoc, progress, t, visibleRadius);

            if (t >= duration) {
                var chunkFuture = session.chunkFuture();
                if (chunkFuture != null && !chunkFuture.isDone() && t < duration + 40) {
                    return;
                }
                session.cancelTask();
                if (theme == TeleportAnimationTheme.THUNDER_STRIKE_TP) {
                    origin.getWorld().strikeLightningEffect(pLoc);
                }
                manager.completeCustomTeleportArrival(live, session, arrivedLoc ->
                        playArrivalBurst(theme, arrivedLoc, visibleRadius));
            }
        }, 0L, 1L);

        session.setTask(task);
    }

    private void playStartSound(TeleportAnimationTheme theme, Location loc, double visibleRadius) {
        if (!manager.isSoundsEnabled() || loc.getWorld() == null) {
            return;
        }
        var viewers = TeleportParticleAudience.collectViewers(loc.getWorld(), loc, visibleRadius);
        switch (theme) {
            case THUNDER_STRIKE_TP -> TeleportParticleAudience.playSound(viewers, loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.45f, 1.7f);
            case METEOR_FALL -> TeleportParticleAudience.playSound(viewers, loc, Sound.ITEM_FIRECHARGE_USE, 0.85f, 0.85f);
            case FROST_CRYSTAL -> TeleportParticleAudience.playSound(viewers, loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.5f);
            case ARCANE_CIRCLE -> TeleportParticleAudience.playSound(viewers, loc, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.85f, 1.25f);
            case VOID_ECLIPSE -> TeleportParticleAudience.playSound(viewers, loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.65f);
            case ABYSS_TIDE -> TeleportParticleAudience.playSound(viewers, loc, Sound.AMBIENT_UNDERWATER_ENTER, 0.85f, 1.2f);
            default -> {}
        }
    }

    private void renderOriginFrame(TeleportAnimationTheme theme, Location base, double progress, int tick, double visibleRadius) {
        if (!manager.isParticlesEnabled() || base.getWorld() == null) {
            return;
        }
        var viewers = TeleportParticleAudience.collectViewers(base.getWorld(), base, visibleRadius);
        boolean includeBedrock = (tick % 2 == 0);
        switch (theme) {
            case THUNDER_STRIKE_TP -> {
                double r = 1.6 * (1.0 - progress * 0.45);
                for (int i = 0; i < 8; i++) {
                    double a = (Math.PI * 2.0 * i / 8.0) + tick * 0.25;
                    Location pt = base.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r);
                    TeleportParticleAudience.spawnDust(viewers, pt, ELECTRIC_BLUE, includeBedrock && i % 2 == 0);
                    if (i % 2 == 0) {
                        TeleportParticleAudience.spawnSimple(viewers, Particle.ELECTRIC_SPARK, pt.clone().add(0, progress * 1.4, 0), 1, 0.05, 0.1, 0.05, 0.02, includeBedrock);
                    }
                }
            }
            case METEOR_FALL -> {
                for (int arm = 0; arm < 2; arm++) {
                    double[] off = computeSpiralOffset(progress, 1.15 - progress * 0.5, 2.3, arm * Math.PI);
                    Location pt = base.clone().add(off[0], off[1], off[2]);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.FLAME, pt, 2, 0.05, 0.05, 0.05, 0.02, includeBedrock);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.CAMPFIRE_COSY_SMOKE, pt, 1, 0.05, 0.05, 0.05, 0.01, false);
                }
            }
            case FROST_CRYSTAL -> {
                if (tick % 2 == 0) {
                    double[][] hex = computeHexagramPoints(1.45, tick * 0.08);
                    for (int i = 0; i < hex.length; i += 2) {
                        Location pt = base.clone().add(hex[i][0], 0.12, hex[i][1]);
                        TeleportParticleAudience.spawnDust(viewers, pt, FROST_ICE, i % 4 == 0);
                    }
                }
                double[] sp = computeSpiralOffset(progress, 1.0, 2.1, tick * 0.2);
                TeleportParticleAudience.spawnSimple(viewers, Particle.SNOWFLAKE, base.clone().add(sp[0], sp[1], sp[2]), 2, 0.05, 0.05, 0.05, 0.01, includeBedrock);
            }
            case ARCANE_CIRCLE -> {
                if (tick % 2 == 0) {
                    double[][] outer = computeHexagramPoints(1.75, tick * 0.09);
                    for (int i = 0; i < outer.length; i += 2) {
                        Location pt = base.clone().add(outer[i][0], 0.12, outer[i][1]);
                        TeleportParticleAudience.spawnDust(viewers, pt, (i % 4 == 0) ? ARCANE_GOLD : ARCANE_PURPLE, i % 4 == 0);
                    }
                }
                for (int k = 0; k < 3; k++) {
                    double a = (Math.PI * 2.0 * k / 3.0) - tick * 0.12;
                    Location col = base.clone().add(Math.cos(a) * 1.4, progress * 2.2, Math.sin(a) * 1.4);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.ENCHANT, col, 2, 0.1, 0.1, 0.1, 0.05, includeBedrock);
                }
            }
            case VOID_ECLIPSE -> {
                double radius = 1.9 * (1.0 - progress * 0.72);
                for (int i = 0; i < 8; i++) {
                    double a = (Math.PI * 2.0 * i / 8.0) - tick * 0.35;
                    Location pt = base.clone().add(Math.cos(a) * radius, 0.2 + (i % 3) * 0.45, Math.sin(a) * radius);
                    TeleportParticleAudience.spawnDust(viewers, pt, VOID_DARK, includeBedrock && i % 2 == 0);
                    if (i % 2 == 0) {
                        TeleportParticleAudience.spawnSimple(viewers, Particle.REVERSE_PORTAL, pt, 1, 0.05, 0.05, 0.05, 0.04, includeBedrock);
                    }
                }
                TeleportParticleAudience.spawnSimple(viewers, Particle.DRAGON_BREATH, base.clone().add(0, 1.0, 0), 2, 0.25, 0.35, 0.25, 0.01, includeBedrock);
            }
            case ABYSS_TIDE -> {
                for (int arm = 0; arm < 2; arm++) {
                    double[] off = computeSpiralOffset(progress, 1.1, 2.2, arm * Math.PI);
                    Location pt = base.clone().add(off[0], off[1], off[2]);
                    TeleportParticleAudience.spawnDust(viewers, pt, TIDE_CYAN, includeBedrock);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.SPLASH, pt, 2, 0.08, 0.08, 0.08, 0.05, includeBedrock);
                }
            }
            default -> {}
        }
    }

    private void playArrivalBurst(TeleportAnimationTheme theme, Location arrived, double visibleRadius) {
        if (arrived.getWorld() == null) {
            return;
        }
        var viewers = TeleportParticleAudience.collectViewers(arrived.getWorld(), arrived, visibleRadius);
        Location mid = arrived.clone().add(0, 1.0, 0);
        switch (theme) {
            case THUNDER_STRIKE_TP -> {
                arrived.getWorld().strikeLightningEffect(arrived);
                if (manager.isParticlesEnabled()) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.ELECTRIC_SPARK, mid, 24, 0.6, 0.8, 0.6, 0.2, true);
                }
            }
            case METEOR_FALL -> {
                if (manager.isParticlesEnabled()) {
                    for (int i = 1; i <= 8; i++) {
                        Location trail = arrived.clone().add(i * 0.45, i * 0.9, i * 0.25);
                        TeleportParticleAudience.spawnSimple(viewers, Particle.FLAME, trail, 3, 0.1, 0.1, 0.1, 0.02, i % 2 == 0);
                    }
                    TeleportParticleAudience.spawnSimple(viewers, Particle.EXPLOSION_EMITTER, arrived.clone().add(0, 0.2, 0), 1, 0, 0, 0, 0, true);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.FLAME, mid, 20, 0.7, 0.4, 0.7, 0.12, true);
                }
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.playSound(viewers, arrived, Sound.ENTITY_GENERIC_EXPLODE, 0.75f, 1.25f);
                }
            }
            case FROST_CRYSTAL -> {
                if (manager.isParticlesEnabled()) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.SNOWFLAKE, mid, 28, 0.6, 0.7, 0.6, 0.1, true);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.END_ROD, mid, 10, 0.4, 0.5, 0.4, 0.05, true);
                }
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.playSound(viewers, arrived, Sound.BLOCK_GLASS_BREAK, 0.7f, 1.6f);
                }
            }
            case ARCANE_CIRCLE -> {
                if (manager.isParticlesEnabled()) {
                    double[][] hex = computeHexagramPoints(1.75, 0.0);
                    for (int i = 0; i < hex.length; i++) {
                        double[] pt = hex[i];
                        TeleportParticleAudience.spawnDust(viewers, arrived.clone().add(pt[0], 0.15, pt[1]), ARCANE_GOLD, i % 2 == 0);
                    }
                    TeleportParticleAudience.spawnSimple(viewers, Particle.END_ROD, mid, 16, 0.45, 0.7, 0.45, 0.08, true);
                }
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.playSound(viewers, arrived, Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.85f, 1.35f);
                }
            }
            case VOID_ECLIPSE -> {
                if (manager.isParticlesEnabled()) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.DRAGON_BREATH, mid, 24, 0.6, 0.7, 0.6, 0.08, true);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.PORTAL, mid, 24, 0.5, 0.7, 0.5, 0.35, true);
                }
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.playSound(viewers, arrived, Sound.ENTITY_ENDER_DRAGON_FLAP, 0.55f, 1.3f);
                }
            }
            case ABYSS_TIDE -> {
                if (manager.isParticlesEnabled()) {
                    TeleportParticleAudience.spawnSimple(viewers, Particle.SPLASH, mid, 30, 0.7, 0.6, 0.7, 0.2, true);
                    TeleportParticleAudience.spawnSimple(viewers, Particle.BUBBLE_POP, mid, 18, 0.6, 0.6, 0.6, 0.08, true);
                }
                if (manager.isSoundsEnabled()) {
                    TeleportParticleAudience.playSound(viewers, arrived, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 0.7f, 1.15f);
                }
            }
            default -> {}
        }
    }
}
