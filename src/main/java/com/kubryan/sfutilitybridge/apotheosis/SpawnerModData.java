package com.kubryan.sfutilitybridge.apotheosis;

import org.bukkit.entity.EntityType;

import java.util.UUID;

/**
 * 刷怪籠改造狀態純資料模型（含上下限驗證與純 Java 改造運算，便於 JUnit 5 單元測試）。
 */
public record SpawnerModData(
        String spawnerId,
        EntityType entityType,
        int minDelay,
        int maxDelay,
        int spawnCount,
        int spawnRange,
        int maxNearbyEntities,
        boolean silent,
        boolean redstoneControlled,
        boolean noDespawn,
        int speedUpCount,
        int slowDownCount,
        int countUpCount,
        int rangeUpCount
) {

    public static final int DEFAULT_MIN_DELAY = 200;
    public static final int DEFAULT_MAX_DELAY = 800;
    public static final int DEFAULT_SPAWN_COUNT = 4;
    public static final int DEFAULT_SPAWN_RANGE = 4;
    public static final int MIN_DELAY_FLOOR = 40;
    public static final int MAX_DELAY_FLOOR = 80;
    public static final int DELAY_CEILING = 2400;

    public static SpawnerModData createDefault(EntityType type, int maxNearbyCap) {
        return new SpawnerModData(
                UUID.randomUUID().toString(),
                type != null ? type : EntityType.ZOMBIE,
                DEFAULT_MIN_DELAY,
                DEFAULT_MAX_DELAY,
                DEFAULT_SPAWN_COUNT,
                DEFAULT_SPAWN_RANGE,
                Math.min(6, Math.max(1, maxNearbyCap)),
                false,
                false,
                false,
                0,
                0,
                0,
                0
        );
    }

    public boolean isModified() {
        return silent || redstoneControlled || noDespawn
                || speedUpCount > 0 || slowDownCount > 0
                || countUpCount > 0 || rangeUpCount > 0;
    }

    public SpawnerModData applySpeedUp(ApotheosisConfig cfg) {
        if (speedUpCount >= cfg.getSpawnerMaxSpeedUp()) {
            return null;
        }
        int nextMin = Math.max(MIN_DELAY_FLOOR, minDelay - 20);
        int nextMax = Math.max(Math.max(nextMin, MAX_DELAY_FLOOR), maxDelay - 60);
        return new SpawnerModData(
                spawnerId, entityType, nextMin, nextMax, spawnCount, spawnRange,
                Math.min(maxNearbyEntities, cfg.getSpawnerMaxNearbyEntities()),
                silent, redstoneControlled, noDespawn,
                speedUpCount + 1, slowDownCount, countUpCount, rangeUpCount
        );
    }

    public SpawnerModData applySlowDown(ApotheosisConfig cfg) {
        if (slowDownCount >= cfg.getSpawnerMaxSlowDown()) {
            return null;
        }
        int nextMin = Math.min(DELAY_CEILING, minDelay + 20);
        int nextMax = Math.min(DELAY_CEILING, Math.max(nextMin, maxDelay + 60));
        return new SpawnerModData(
                spawnerId, entityType, nextMin, nextMax, spawnCount, spawnRange,
                Math.min(maxNearbyEntities, cfg.getSpawnerMaxNearbyEntities()),
                silent, redstoneControlled, noDespawn,
                speedUpCount, slowDownCount + 1, countUpCount, rangeUpCount
        );
    }

    public SpawnerModData applyCountUp(ApotheosisConfig cfg) {
        if (countUpCount >= cfg.getSpawnerMaxCountUp()) {
            return null;
        }
        int cap = cfg.getSpawnerMaxNearbyEntities();
        return new SpawnerModData(
                spawnerId, entityType, minDelay, maxDelay,
                Math.min(cap, spawnCount + 1), spawnRange,
                Math.min(cap, Math.max(maxNearbyEntities, spawnCount + 2)),
                silent, redstoneControlled, noDespawn,
                speedUpCount, slowDownCount, countUpCount + 1, rangeUpCount
        );
    }

    public SpawnerModData applyRangeUp(ApotheosisConfig cfg) {
        if (rangeUpCount >= cfg.getSpawnerMaxRangeUp()) {
            return null;
        }
        return new SpawnerModData(
                spawnerId, entityType, minDelay, maxDelay, spawnCount,
                Math.min(12, spawnRange + 1),
                Math.min(maxNearbyEntities, cfg.getSpawnerMaxNearbyEntities()),
                silent, redstoneControlled, noDespawn,
                speedUpCount, slowDownCount, countUpCount, rangeUpCount + 1
        );
    }

    public SpawnerModData withSilent(boolean value) {
        return new SpawnerModData(
                spawnerId, entityType, minDelay, maxDelay, spawnCount, spawnRange, maxNearbyEntities,
                value, redstoneControlled, noDespawn, speedUpCount, slowDownCount, countUpCount, rangeUpCount
        );
    }

    public SpawnerModData withRedstoneControlled(boolean value) {
        return new SpawnerModData(
                spawnerId, entityType, minDelay, maxDelay, spawnCount, spawnRange, maxNearbyEntities,
                silent, value, noDespawn, speedUpCount, slowDownCount, countUpCount, rangeUpCount
        );
    }

    public SpawnerModData withNoDespawn(boolean value) {
        return new SpawnerModData(
                spawnerId, entityType, minDelay, maxDelay, spawnCount, spawnRange, maxNearbyEntities,
                silent, redstoneControlled, value, speedUpCount, slowDownCount, countUpCount, rangeUpCount
        );
    }

    public SpawnerModData withEntityType(EntityType nextType) {
        return new SpawnerModData(
                spawnerId, nextType, minDelay, maxDelay, spawnCount, spawnRange, maxNearbyEntities,
                silent, redstoneControlled, noDespawn, speedUpCount, slowDownCount, countUpCount, rangeUpCount
        );
    }

    public String serialize() {
        return String.join("|",
                spawnerId,
                entityType.name(),
                String.valueOf(minDelay),
                String.valueOf(maxDelay),
                String.valueOf(spawnCount),
                String.valueOf(spawnRange),
                String.valueOf(maxNearbyEntities),
                silent ? "1" : "0",
                redstoneControlled ? "1" : "0",
                noDespawn ? "1" : "0",
                String.valueOf(speedUpCount),
                String.valueOf(slowDownCount),
                String.valueOf(countUpCount),
                String.valueOf(rangeUpCount)
        );
    }

    public static SpawnerModData deserialize(String raw, int maxNearbyCap) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] p = raw.split("\\|");
        if (p.length < 14) {
            return null;
        }
        try {
            EntityType type = EntityType.valueOf(p[1]);
            int minD = Math.clamp(Integer.parseInt(p[2]), MIN_DELAY_FLOOR, DELAY_CEILING);
            int maxD = Math.clamp(Integer.parseInt(p[3]), minD, DELAY_CEILING);
            int sc = Math.clamp(Integer.parseInt(p[4]), 1, maxNearbyCap);
            int sr = Math.clamp(Integer.parseInt(p[5]), 1, 12);
            int mne = Math.clamp(Integer.parseInt(p[6]), 1, maxNearbyCap);
            return new SpawnerModData(
                    p[0],
                    type,
                    minD,
                    maxD,
                    sc,
                    sr,
                    mne,
                    "1".equals(p[7]),
                    "1".equals(p[8]),
                    "1".equals(p[9]),
                    Math.max(0, Integer.parseInt(p[10])),
                    Math.max(0, Integer.parseInt(p[11])),
                    Math.max(0, Integer.parseInt(p[12])),
                    Math.max(0, Integer.parseInt(p[13]))
            );
        } catch (Exception ignored) {
            return null;
        }
    }
}
