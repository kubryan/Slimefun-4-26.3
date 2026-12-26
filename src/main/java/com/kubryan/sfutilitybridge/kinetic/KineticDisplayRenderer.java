package com.kubryan.sfutilitybridge.kinetic;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticFacing;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorRecord;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticGeneratorType;
import com.kubryan.sfutilitybridge.kinetic.KineticModels.KineticTheme;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 大型風車／水車 3D 絲滑旋轉渲染器（2-tick 客戶端插值 {@link BlockDisplay}）：
 * <ul>
 *     <li>全實體設為 {@code setPersistent(false)} 並附帶 PDC 專屬標籤，開服／關服／重載自動全清絕不殘留鬼實體。</li>
 *     <li>48 格內無在線玩家自動休眠不生實體，玩家走近即無縫重建旋轉，零掉 TPS。</li>
 *     <li>四元數本地座標旋轉支援 N/S/E/W 四朝向與 4+4 套免費外觀主題，並依轉子數動態縮放至 5m～15m／4m～10m。</li>
 * </ul>
 */
public final class KineticDisplayRenderer {

    private static final class PartHandle {
        final BlockDisplay display;
        final float armBaseAngle;
        final Vector3f localCenter;
        final Vector3f scale;
        final float extraLocalRoll;

        PartHandle(BlockDisplay display, float armBaseAngle, Vector3f localCenter, Vector3f scale, float extraLocalRoll) {
            this.display = display;
            this.armBaseAngle = armBaseAngle;
            this.localCenter = localCenter;
            this.scale = scale;
            this.extraLocalRoll = extraLocalRoll;
        }
    }

    private static final class WheelVisual {
        final KineticGeneratorType type;
        final KineticFacing facing;
        final KineticTheme theme;
        final int rotorCount;
        final BlockDisplay shaftDisplay;
        final List<PartHandle> rotatingParts = new ArrayList<>();
        float currentAngleRad = 0.0f;
        int effectTickCounter = 0;

        WheelVisual(KineticGeneratorType type, KineticFacing facing, KineticTheme theme, int rotorCount, BlockDisplay shaftDisplay) {
            this.type = type;
            this.facing = facing;
            this.theme = theme;
            this.rotorCount = rotorCount;
            this.shaftDisplay = shaftDisplay;
        }

        boolean isValid() {
            if (shaftDisplay == null || !shaftDisplay.isValid()) return false;
            for (PartHandle p : rotatingParts) {
                if (p.display == null || !p.display.isValid()) return false;
            }
            return !rotatingParts.isEmpty();
        }

        void removeAll() {
            if (shaftDisplay != null && shaftDisplay.isValid()) {
                shaftDisplay.remove();
            }
            for (PartHandle p : rotatingParts) {
                if (p.display != null && p.display.isValid()) {
                    p.display.remove();
                }
            }
            rotatingParts.clear();
        }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final Map<String, WheelVisual> visuals = new ConcurrentHashMap<>();

    public KineticDisplayRenderer(SFUtilityBridge plugin, NamespacedKey entityTagKey) {
        this.plugin = plugin;
        this.entityTagKey = entityTagKey;
    }

    public void updateVisual(KineticGeneratorRecord rec, float angularStepRad, boolean allowEffects) {
        World world = Bukkit.getWorld(rec.worldName());
        if (world == null || rec.rotorCount() <= 0) {
            despawn(rec.blockKey());
            return;
        }
        int cx = rec.x() >> 4;
        int cz = rec.z() >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            despawn(rec.blockKey());
            return;
        }

        WheelVisual vis = visuals.get(rec.blockKey());
        boolean needRebuild = (vis == null
                || !vis.isValid()
                || vis.facing != rec.facing()
                || vis.theme != rec.theme()
                || vis.rotorCount != rec.rotorCount());

        if (needRebuild) {
            float prevAngle = (vis != null) ? vis.currentAngleRad : 0.0f;
            if (vis != null) {
                vis.removeAll();
            }
            vis = spawnWheelVisual(world, rec);
            vis.currentAngleRad = prevAngle;
            visuals.put(rec.blockKey(), vis);
            applyRotationTransforms(vis, false);
        }

        if (angularStepRad > 1e-6f) {
            vis.currentAngleRad = (float) ((vis.currentAngleRad + angularStepRad) % (Math.PI * 2.0));
            applyRotationTransforms(vis, true);

            if (allowEffects) {
                vis.effectTickCounter++;
                spawnAmbientEffects(world, rec, vis);
            }
        }
    }

    public void despawn(String blockKey) {
        WheelVisual vis = visuals.remove(blockKey);
        if (vis != null) {
            vis.removeAll();
        }
    }

    public void despawnAll() {
        for (String key : new ArrayList<>(visuals.keySet())) {
            despawn(key);
        }
        visuals.clear();
    }

    public int sweepTaggedEntitiesInAllWorlds() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)) {
                    e.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    private WheelVisual spawnWheelVisual(World world, KineticGeneratorRecord rec) {
        KineticFacing facing = rec.facing();
        KineticTheme theme = rec.theme();
        double offset = rec.type().hubForwardOffset();
        Location hubLoc = new Location(
                world,
                rec.x() + 0.5 + facing.dx() * offset,
                rec.y() + 0.5,
                rec.z() + 0.5 + facing.dz() * offset
        );

        // 1. 靜態伸出主軸（從核心延伸至輪轂中心）
        Quaternionf baseRot = baseFacingQuaternion(facing);
        Vector3f shaftScale = new Vector3f(0.34f, 0.34f, (float) (offset + 0.25));
        Vector3f shaftLocalCenter = new Vector3f(0f, 0f, (float) (-offset * 0.45));
        BlockDisplay shaft = spawnPartDisplay(world, hubLoc, theme.hubMaterial(), buildCenteredTransform(baseRot, shaftLocalCenter, shaftScale, 0f), false);

        WheelVisual vis = new WheelVisual(rec.type(), facing, theme, rec.rotorCount(), shaft);

        // 2. 中心旋轉輪轂
        float hubSize = (rec.type() == KineticGeneratorType.WATERWHEEL) ? 0.85f : 0.78f;
        Vector3f hubScale = new Vector3f(hubSize, hubSize, 0.52f);
        BlockDisplay hubDisp = spawnPartDisplay(world, hubLoc, theme.hubMaterial(), buildCenteredTransform(baseRot, new Vector3f(0, 0, 0), hubScale, 0f), true);
        vis.rotatingParts.add(new PartHandle(hubDisp, 0f, new Vector3f(0f, 0f, 0f), hubScale, 0f));

        double radius = KineticPowerMath.computeWheelRadius(rec.type(), rec.rotorCount());
        int armCount = KineticPowerMath.computeVisualBladeArms(rec.type(), theme, rec.rotorCount());

        if (rec.type() == KineticGeneratorType.WINDMILL) {
            buildWindmillParts(world, hubLoc, baseRot, vis, theme, (float) radius, armCount);
        } else {
            buildWaterwheelParts(world, hubLoc, baseRot, vis, theme, (float) radius, armCount);
        }

        return vis;
    }

    private void buildWindmillParts(
            World world,
            Location hubLoc,
            Quaternionf baseRot,
            WheelVisual vis,
            KineticTheme theme,
            float radius,
            int armCount
    ) {
        boolean modern = (theme == KineticTheme.MODERN_TURBINE);
        float sailLen = Math.max(1.2f, radius - 0.55f);
        float sailWidth = modern
                ? Math.clamp(0.42f + radius * 0.04f, 0.45f, 0.75f)
                : Math.clamp(0.65f + radius * 0.14f, 0.70f, 1.65f);

        for (int i = 0; i < armCount; i++) {
            float armAngle = (float) (i * (Math.PI * 2.0 / armCount));

            // 1. 徑向主桁梁
            Vector3f sparScale = modern
                    ? new Vector3f(0.26f, radius, 0.18f)
                    : new Vector3f(0.24f, radius, 0.22f);
            Vector3f sparCenter = new Vector3f(0f, radius * 0.5f, 0f);
            BlockDisplay sparDisp = spawnPartDisplay(world, hubLoc, theme.spokeMaterial(),
                    buildCenteredTransform(baseRot, sparCenter, sparScale, 0f), true);
            vis.rotatingParts.add(new PartHandle(sparDisp, armAngle, sparCenter, sparScale, 0f));

            // 2. 風帆面板（現代風機置中修長流線；荷蘭／工業／櫻花側掛寬帆面）
            Vector3f sailScale = modern
                    ? new Vector3f(sailWidth, sailLen, 0.09f)
                    : new Vector3f(sailWidth, sailLen, 0.10f);
            Vector3f sailCenter = modern
                    ? new Vector3f(0.08f, 0.55f + sailLen * 0.5f, 0.04f)
                    : new Vector3f(sailWidth * 0.52f, 0.55f + sailLen * 0.5f, 0.05f);
            BlockDisplay sailDisp = spawnPartDisplay(world, hubLoc, theme.bladeMaterial(),
                    buildCenteredTransform(baseRot, sailCenter, sailScale, 0f), true);
            vis.rotatingParts.add(new PartHandle(sailDisp, armAngle, sailCenter, sailScale, 0f));

            // 3. 外端裝飾條／航標尖飾
            Vector3f tipScale = modern
                    ? new Vector3f(0.22f, 0.45f, 0.14f)
                    : new Vector3f(sailWidth + 0.18f, 0.18f, 0.16f);
            Vector3f tipCenter = modern
                    ? new Vector3f(0f, radius - 0.15f, 0.02f)
                    : new Vector3f(sailWidth * 0.48f, radius - 0.08f, 0.05f);
            BlockDisplay tipDisp = spawnPartDisplay(world, hubLoc, theme.trimMaterial(),
                    buildCenteredTransform(baseRot, tipCenter, tipScale, 0f), true);
            vis.rotatingParts.add(new PartHandle(tipDisp, armAngle, tipCenter, tipScale, 0f));
        }
    }

    private void buildWaterwheelParts(
            World world,
            Location hubLoc,
            Quaternionf baseRot,
            WheelVisual vis,
            KineticTheme theme,
            float radius,
            int armCount
    ) {
        float chordLen = (float) (2.0 * radius * Math.sin(Math.PI / armCount)) + 0.20f;
        float rimDist = radius * 0.86f;

        for (int i = 0; i < armCount; i++) {
            float armAngle = (float) (i * (Math.PI * 2.0 / armCount));

            // 1. 徑向輻條
            Vector3f spokeScale = new Vector3f(0.22f, radius * 0.92f, 0.28f);
            Vector3f spokeCenter = new Vector3f(0f, radius * 0.46f, 0f);
            BlockDisplay spokeDisp = spawnPartDisplay(world, hubLoc, theme.spokeMaterial(),
                    buildCenteredTransform(baseRot, spokeCenter, spokeScale, 0f), true);
            vis.rotatingParts.add(new PartHandle(spokeDisp, armAngle, spokeCenter, spokeScale, 0f));

            // 2. 外圓輪緣弧段（圍合成巨型木／銅／鐵輪框）
            Vector3f rimScale = new Vector3f(chordLen, 0.26f, 0.92f);
            Vector3f rimCenter = new Vector3f(0f, rimDist, 0f);
            BlockDisplay rimDisp = spawnPartDisplay(world, hubLoc, theme.trimMaterial(),
                    buildCenteredTransform(baseRot, rimCenter, rimScale, 0f), true);
            vis.rotatingParts.add(new PartHandle(rimDisp, armAngle, rimCenter, rimScale, 0f));

            // 3. 外緣立體水車斗（浸入水流撥水濺花）
            Vector3f bucketScale = new Vector3f(0.32f, 0.48f, 1.04f);
            Vector3f bucketCenter = new Vector3f(0f, radius - 0.14f, 0f);
            BlockDisplay bucketDisp = spawnPartDisplay(world, hubLoc, theme.bladeMaterial(),
                    buildCenteredTransform(baseRot, bucketCenter, bucketScale, 0.35f), true);
            vis.rotatingParts.add(new PartHandle(bucketDisp, armAngle, bucketCenter, bucketScale, 0.35f));
        }
    }

    private BlockDisplay spawnPartDisplay(
            World world,
            Location anchor,
            org.bukkit.Material mat,
            Transformation transform,
            boolean rotating
    ) {
        return world.spawn(anchor, BlockDisplay.class, bd -> {
            bd.setBlock(mat.createBlockData());
            bd.setTransformation(transform);
            bd.setPersistent(false);
            bd.setInvulnerable(true);
            bd.setViewRange(2.0f);
            if (rotating) {
                bd.setInterpolationDelay(0);
                bd.setInterpolationDuration(2);
            }
            bd.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private void applyRotationTransforms(WheelVisual vis, boolean interpolate) {
        Quaternionf baseRot = baseFacingQuaternion(vis.facing);
        for (PartHandle part : vis.rotatingParts) {
            float totalAngle = vis.currentAngleRad + part.armBaseAngle;
            Quaternionf armRot = new Quaternionf(baseRot).rotateZ(totalAngle);
            Transformation tf = buildCenteredTransform(armRot, part.localCenter, part.scale, part.extraLocalRoll);
            if (interpolate) {
                part.display.setInterpolationDelay(0);
                part.display.setInterpolationDuration(2);
            }
            part.display.setTransformation(tf);
        }
    }

    private static Transformation buildCenteredTransform(
            Quaternionf rot,
            Vector3f localCenter,
            Vector3f scale,
            float extraRollZ
    ) {
        Quaternionf finalRot = (Math.abs(extraRollZ) > 1e-4f)
                ? new Quaternionf(rot).rotateZ(extraRollZ)
                : new Quaternionf(rot);

        // 先算旋轉後的中心位置，再扣除縮放方塊自身一半偏移（BlockDisplay 原點在方塊左下角 (0,0,0)）
        Vector3f worldCenter = new Vector3f(localCenter);
        rot.transform(worldCenter);

        Vector3f halfScale = new Vector3f(scale.x * 0.5f, scale.y * 0.5f, scale.z * 0.5f);
        finalRot.transform(halfScale);

        Vector3f translation = worldCenter.sub(halfScale);
        return new Transformation(translation, finalRot, new Vector3f(scale), new Quaternionf());
    }

    private static Quaternionf baseFacingQuaternion(KineticFacing facing) {
        float yawRad = switch (facing) {
            case SOUTH -> 0.0f;
            case EAST -> (float) (Math.PI * 0.5);
            case NORTH -> (float) Math.PI;
            case WEST -> (float) (-Math.PI * 0.5);
        };
        return new Quaternionf().rotateY(yawRad);
    }

    private void spawnAmbientEffects(World world, KineticGeneratorRecord rec, WheelVisual vis) {
        KineticFacing f = rec.facing();
        double offset = rec.type().hubForwardOffset();
        double hx = rec.x() + 0.5 + f.dx() * offset;
        double hy = rec.y() + 0.5;
        double hz = rec.z() + 0.5 + f.dz() * offset;
        double radius = KineticPowerMath.computeWheelRadius(rec.type(), rec.rotorCount());
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        // 每 8 ticks（0.4 秒）刷輕量環境粒子
        if (vis.effectTickCounter % 4 == 0) {
            if (rec.type() == KineticGeneratorType.WATERWHEEL) {
                double splashY = hy - radius * 0.75;
                double lateral = (rng.nextDouble() - 0.5) * radius * 0.9;
                double px = hx + f.rightX() * lateral;
                double pz = hz + f.rightZ() * lateral;
                world.spawnParticle(Particle.SPLASH, px, splashY, pz, 5, 0.35, 0.15, 0.35, 0.05);
                world.spawnParticle(Particle.BUBBLE_POP, px, splashY + 0.2, pz, 2, 0.25, 0.1, 0.25, 0.02);
            } else {
                double ang = rng.nextDouble() * Math.PI * 2.0;
                double r = radius * (0.4 + rng.nextDouble() * 0.6);
                double px = hx + f.rightX() * Math.cos(ang) * r;
                double py = hy + Math.sin(ang) * r;
                double pz = hz + f.rightZ() * Math.cos(ang) * r;
                if (rec.theme() == KineticTheme.SAKURA_ZEN) {
                    world.spawnParticle(Particle.CHERRY_LEAVES, px, py, pz, 2, 0.25, 0.25, 0.25, 0.01);
                } else {
                    world.spawnParticle(Particle.CLOUD, px, py, pz, 1, 0.15, 0.15, 0.15, 0.01);
                }
            }
        }

        // 每 40 ticks（2 秒）播放柔和節流環境音（單機可於控制台一鍵靜音）
        if (rec.isSoundEnabled() && vis.effectTickCounter % 20 == 0) {
            Location soundLoc = new Location(world, hx, hy, hz);
            if (rec.type() == KineticGeneratorType.WATERWHEEL) {
                world.playSound(soundLoc, Sound.BLOCK_WATER_AMBIENT, SoundCategory.BLOCKS, 0.22f, 0.95f);
            } else {
                world.playSound(soundLoc, Sound.ITEM_ELYTRA_FLYING, SoundCategory.BLOCKS, 0.10f, 0.70f);
            }
        }
    }
}
