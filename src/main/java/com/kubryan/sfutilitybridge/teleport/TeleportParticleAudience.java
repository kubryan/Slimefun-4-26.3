package com.kubryan.sfutilitybridge.teleport;

import com.kubryan.sfutilitybridge.input.InputValidator;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 多主題傳送動畫的共用粒子／音效發送工具：
 * <ul>
 *     <li>起點與終點周圍指定半徑內（預設 32 格）所有玩家皆可見特效與聽見音效。</li>
 *     <li>對基岩版觀察者自動套用精簡密度（skipFactor），確保手機端流暢不掉幀。</li>
 * </ul>
 */
final class TeleportParticleAudience {

    private TeleportParticleAudience() {}

    record Viewers(List<Player> javaViewers, List<Player> bedrockViewers) {}

    static Viewers collectViewers(@Nullable World world, Location center, double visibleRadius) {
        if (world == null || center == null) {
            return new Viewers(List.of(), List.of());
        }
        double radiusSq = visibleRadius * visibleRadius;
        List<Player> java = new ArrayList<>();
        List<Player> bedrock = new ArrayList<>();
        for (Player p : world.getPlayers()) {
            if (!p.isOnline()) continue;
            if (p.getLocation().distanceSquared(center) <= radiusSq) {
                if (InputValidator.isBedrockPlayer(p)) {
                    bedrock.add(p);
                } else {
                    java.add(p);
                }
            }
        }
        return new Viewers(java, bedrock);
    }

    static void spawnDust(
            Viewers viewers,
            Location loc,
            Particle.DustOptions dust,
            boolean includeBedrock
    ) {
        for (Player p : viewers.javaViewers()) {
            p.spawnParticle(Particle.DUST, loc, 1, 0, 0, 0, 0, dust);
        }
        if (includeBedrock) {
            for (Player p : viewers.bedrockViewers()) {
                p.spawnParticle(Particle.DUST, loc, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    static void spawnDirectional(
            Viewers viewers,
            Particle particle,
            Location loc,
            double vx,
            double vy,
            double vz,
            double speed,
            boolean includeBedrock
    ) {
        Object data = defaultDataFor(particle);
        for (Player p : viewers.javaViewers()) {
            try {
                if (data != null) {
                    p.spawnParticle(particle, loc, 0, vx, vy, vz, speed, data);
                } else {
                    p.spawnParticle(particle, loc, 0, vx, vy, vz, speed);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (includeBedrock) {
            for (Player p : viewers.bedrockViewers()) {
                try {
                    if (data != null) {
                        p.spawnParticle(particle, loc, 0, vx, vy, vz, speed, data);
                    } else {
                        p.spawnParticle(particle, loc, 0, vx, vy, vz, speed);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    static void spawnSimple(
            Viewers viewers,
            Particle particle,
            Location loc,
            int count,
            double ox,
            double oy,
            double oz,
            double extra,
            boolean includeBedrock
    ) {
        Object data = defaultDataFor(particle);
        for (Player p : viewers.javaViewers()) {
            try {
                if (data != null) {
                    p.spawnParticle(particle, loc, count, ox, oy, oz, extra, data);
                } else {
                    p.spawnParticle(particle, loc, count, ox, oy, oz, extra);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (includeBedrock) {
            int brCount = Math.max(1, count / 2);
            for (Player p : viewers.bedrockViewers()) {
                try {
                    if (data != null) {
                        p.spawnParticle(particle, loc, brCount, ox, oy, oz, extra, data);
                    } else {
                        p.spawnParticle(particle, loc, brCount, ox, oy, oz, extra);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private static @Nullable Object defaultDataFor(Particle particle) {
        Class<?> dataType = particle.getDataType();
        if (dataType == Float.class) {
            return 1.0f;
        }
        if (dataType == Integer.class) {
            return 0;
        }
        return null;
    }

    static void playSound(Viewers viewers, Location loc, Sound sound, float volume, float pitch) {
        for (Player p : viewers.javaViewers()) {
            p.playSound(loc, sound, volume, pitch);
        }
        for (Player p : viewers.bedrockViewers()) {
            p.playSound(loc, sound, volume, pitch);
        }
    }
}
