package com.kubryan.sfutilitybridge.furniture;

import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.GridOffset;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance.BlockKey;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 傢俱系統純邏輯規則與幾何數學工具（嚴禁呼叫 Paper Registry API，供單元測試直接覆蓋）。
 */
public final class FurniturePolicy {

    public static final float DEFAULT_MAX_OFFSET = 0.375f;
    public static final float DEFAULT_NUDGE_STEP = 0.0625f;
    public static final float DEFAULT_ROTATE_STEP_DEGREES = 15.0f;
    public static final int DEFAULT_MAX_PER_CHUNK = 24;
    public static final double MAX_INTERACT_DISTANCE_SQUARED = 36.0; // 6 格

    /**
     * 玩家騎乘 {@code Marker(true)} {@code ArmorStand} 時，座位實體高度為 0，
     * 玩家自身的載具附著點為 {@code -0.60}、眼高為 {@code +1.62}，
     * 故入座後的眼睛實際 Y 座標約為 {@code seatSpawnY + 1.02}。
     */
    public static final double MARKER_SEAT_EYE_HEIGHT_OFFSET = 1.02;

    /**
     * 佔位格放置實心 {@code BARRIER}（佔據 {@code [anchorY, anchorY + 1.0]}）時，
     * 座位生成 Y 至少維持在 {@code anchorY + 0.08}（使玩家眼高 ≥ {@code anchorY + 1.10}），
     * 確保即使向下微調或使用低矮自訂傢俱，頭部也不會陷入 {@code BARRIER} 導致窒息。
     */
    public static final double MIN_BARRIER_SAFE_SEAT_LOCAL_Y = 0.08;

    /** 花盆允許插入的原版植物材質名稱白名單（純字串，不觸發 Paper Tag 靜態初始化）。 */
    private static final Set<String> FLOWER_POT_PLANT_MATERIALS = Set.of(
            "DANDELION", "POPPY", "BLUE_ORCHID", "ALLIUM", "AZURE_BLUET",
            "RED_TULIP", "ORANGE_TULIP", "WHITE_TULIP", "PINK_TULIP",
            "OXEYE_DAISY", "CORNFLOWER", "LILY_OF_THE_VALLEY", "TORCHFLOWER",
            "WITHER_ROSE", "CLOSED_EYEBLOSSOM", "OPEN_EYEBLOSSOM",
            "OAK_SAPLING", "SPRUCE_SAPLING", "BIRCH_SAPLING", "JUNGLE_SAPLING",
            "ACACIA_SAPLING", "DARK_OAK_SAPLING", "CHERRY_SAPLING", "MANGROVE_PROPAGULE",
            "PALE_OAK_SAPLING", "AZALEA", "FLOWERING_AZALEA",
            "FERN", "DEAD_BUSH", "CACTUS", "BAMBOO",
            "RED_MUSHROOM", "BROWN_MUSHROOM", "CRIMSON_FUNGUS", "WARPED_FUNGUS",
            "CRIMSON_ROOTS", "WARPED_ROOTS", "SWEET_BERRY_BUSH",
            "SUNFLOWER", "LILAC", "ROSE_BUSH", "PEONY", "PITCHER_PLANT"
    );

    private FurniturePolicy() {
    }

    /** 將任意角度正規化至 [0, 360)。 */
    public static float normalizeYaw(float yawDegrees) {
        if (!Float.isFinite(yawDegrees)) {
            return 0f;
        }
        float mod = yawDegrees % 360f;
        if (mod < 0f) {
            mod += 360f;
        }
        return Math.abs(mod - 360f) < 1e-4f ? 0f : mod;
    }

    /** 依玩家視角朝向吸附至最近 90° 基準（讓傢俱正面面對玩家）。 */
    public static float snapPlacementYawFacingPlayer(float playerYaw) {
        // 玩家面向 playerYaw，傢俱正面應面對玩家，即 +180°
        return snapYaw(playerYaw + 180f, 90f);
    }

    /** 將角度吸附至指定步進（如 15°、45°、90°）。 */
    public static float snapYaw(float yawDegrees, float stepDegrees) {
        float step = stepDegrees > 0f ? stepDegrees : DEFAULT_ROTATE_STEP_DEGREES;
        float snapped = Math.round(yawDegrees / step) * step;
        return normalizeYaw(snapped);
    }

    /** 旋轉指定增量並吸附步進。 */
    public static float rotateBy(float currentYaw, float deltaDegrees, float stepDegrees) {
        return snapYaw(currentYaw + deltaDegrees, stepDegrees);
    }

    /** 將微調偏移夾緊於 [-maxAbs, +maxAbs]，防止穿出領地或脫離碰撞箱。 */
    public static float clampOffset(float value, float maxAbs) {
        if (!Float.isFinite(value)) {
            return 0f;
        }
        float limit = maxAbs > 0f ? maxAbs : DEFAULT_MAX_OFFSET;
        float clamped = Math.max(-limit, Math.min(limit, value));
        return Math.round(clamped * 10000f) / 10000f;
    }

    /** 將任意朝向歸類為最接近的 90° 象限（0, 90, 180, 270）供多格方塊佔位對齊。 */
    public static int nearestCardinalYaw(float yawDegrees) {
        float norm = normalizeYaw(yawDegrees);
        int quadrant = Math.round(norm / 90f) % 4;
        return quadrant * 90;
    }

    /**
     * 依基準朝向（0°/90°/180°/270°）旋轉局部格子偏移。
     * Minecraft yaw 約定：0° = +Z（南）、90° = -X（西）、180° = -Z（北）、270° = +X（東）。
     * 順時針繞 +Y 旋轉：x' = x*cos(θ) - z*sin(θ), z' = x*sin(θ) + z*cos(θ)。
     */
    public static GridOffset rotateGridOffset(GridOffset local, float yawDegrees) {
        if (local == null) {
            return new GridOffset(0, 0, 0);
        }
        int cardinal = nearestCardinalYaw(yawDegrees);
        return switch (cardinal) {
            case 90 -> new GridOffset(-local.dz(), local.dy(), local.dx());
            case 180 -> new GridOffset(-local.dx(), local.dy(), -local.dz());
            case 270 -> new GridOffset(local.dz(), local.dy(), -local.dx());
            default -> local;
        };
    }

    /** 計算多格傢俱於指定 anchor 與朝向實際佔用的全部世界方塊座標（去重保序）。 */
    public static List<BlockKey> computeOccupiedCells(BlockKey anchor, List<GridOffset> localCells, float yawDegrees) {
        Set<BlockKey> result = new LinkedHashSet<>();
        result.add(anchor);
        if (localCells != null) {
            for (GridOffset offset : localCells) {
                GridOffset rotated = rotateGridOffset(offset, yawDegrees);
                result.add(new BlockKey(
                        anchor.world(),
                        anchor.x() + rotated.dx(),
                        anchor.y() + rotated.dy(),
                        anchor.z() + rotated.dz()
                ));
            }
        }
        return new ArrayList<>(result);
    }

    /** 計算光源格的世界座標（若無定義則回傳 null）。 */
    public static BlockKey computeLightCell(BlockKey anchor, GridOffset lightOffset, float yawDegrees) {
        if (anchor == null || lightOffset == null) {
            return null;
        }
        GridOffset rotated = rotateGridOffset(lightOffset, yawDegrees);
        return new BlockKey(
                anchor.world(),
                anchor.x() + rotated.dx(),
                anchor.y() + rotated.dy(),
                anchor.z() + rotated.dz()
        );
    }

    /**
     * 將局部三維點（相對於主格底部中心）套用精細旋轉 yawDegrees 與微調偏移 (offsetX, offsetY, offsetZ)。
     * 與 JOML {@code rotateY(-Math.toRadians(yawDegrees))} 完全一致（對齊 Minecraft yaw 方向）。
     */
    public static LocalVec3 transformLocalPoint(
            float localX,
            float localY,
            float localZ,
            float yawDegrees,
            float offsetX,
            float offsetY,
            float offsetZ
    ) {
        double rad = Math.toRadians(normalizeYaw(yawDegrees));
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        // Minecraft yaw 順時針旋轉 (+Z -> -X -> -Z -> +X)
        float rx = (float) (localX * cos - localZ * sin) + offsetX;
        float ry = localY + offsetY;
        float rz = (float) (localX * sin + localZ * cos) + offsetZ;
        return new LocalVec3(rx, ry, rz);
    }

    /**
     * 計算 {@code Marker(true)} {@code ArmorStand} 座位實體的實際生成 Y 座標。
     * <p>
     * 注意：{@code Marker} 盔甲座本身高度為 {@code 0}（不同於非 Marker 小型盔甲座），
     * 不應額外扣除 {@code 0.52}，否則玩家入座後眼睛會落入 {@code anchorY + [0, 1]} 的 {@code BARRIER} 內造成窒息。
     */
    public static double computeSeatSpawnY(int anchorY, float worldSeatOffsetY, boolean usesBarrier) {
        double safeOffsetY = Double.isFinite(worldSeatOffsetY) ? worldSeatOffsetY : 0.0;
        if (usesBarrier) {
            safeOffsetY = Math.max(safeOffsetY, MIN_BARRIER_SAFE_SEAT_LOCAL_Y);
        }
        return anchorY + safeOffsetY;
    }

    /** 估算玩家騎乘於指定 {@code Marker} 座位 Y 座標時的眼睛高度 Y。 */
    public static double estimateSeatedEyeY(double seatSpawnY) {
        return seatSpawnY + MARKER_SEAT_EYE_HEIGHT_OFFSET;
    }

    /**
     * 判斷候選座位是否優於目前最佳座位：
     * 優先選擇距離「玩家實際點擊位置」較近的座位；若兩座位與點擊點近乎等距（如對稱雙側桌椅中線），
     * 再以距離玩家本人較近者作為平手決勝。
     */
    public static boolean isBetterSeatCandidate(
            double candidateTargetDistSq,
            double candidatePlayerDistSq,
            double bestTargetDistSq,
            double bestPlayerDistSq
    ) {
        final double tieEpsilon = 1e-3;
        if (candidateTargetDistSq + tieEpsilon < bestTargetDistSq) {
            return true;
        }
        if (Math.abs(candidateTargetDistSq - bestTargetDistSq) <= tieEpsilon) {
            return candidatePlayerDistSq < bestPlayerDistSq;
        }
        return false;
    }

    /** 檢查指定原版材質名稱是否可插入花盆。 */
    public static boolean isValidFlowerPotPlant(String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        return FLOWER_POT_PLANT_MATERIALS.contains(materialName.trim().toUpperCase(Locale.ROOT));
    }

    /** 將 Minecraft 遊戲時間（0..23999 tick）格式化為 HH:MM 與晝夜階段中文描述。 */
    public static String formatMinecraftTime(long worldTimeTicks) {
        long normalized = Math.floorMod(worldTimeTicks, 24000L);
        long totalMinutes = ((normalized + 6000L) % 24000L) * 60L / 1000L;
        int hour = (int) ((totalMinutes / 60L) % 24L);
        int minute = (int) (totalMinutes % 60L);
        String phase;
        if (normalized < 1000L) {
            phase = "清晨日出";
        } else if (normalized < 6000L) {
            phase = "上午";
        } else if (normalized < 12000L) {
            phase = "午後";
        } else if (normalized < 13000L) {
            phase = "黃昏日落";
        } else if (normalized < 22500L) {
            phase = "夜晚";
        } else {
            phase = "破曉";
        }
        return String.format(Locale.ROOT, "%02d:%02d（%s）", hour, minute, phase);
    }

    /** 檢查單區塊傢俱數量是否已達上限。 */
    public static boolean exceedsChunkLimit(int currentInChunk, int maxPerChunk) {
        return maxPerChunk > 0 && currentInChunk >= maxPerChunk;
    }
}
