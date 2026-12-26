package com.kubryan.sfutilitybridge.crusher;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingMillRecord;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.CrushingTheme;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillFacing;
import com.kubryan.sfutilitybridge.crusher.CrushingMillModels.MillStatus;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 巨型雙齒輪粉碎磨坊 3D 渲染器：
 * <ul>
 *     <li>在機座中央 3×3 開放空間內懸浮兩顆反向咬合旋轉的巨型滾筒齒輪（每輪 1 軸心＋8 內環塊＋8 立體外齒牙，合計 34 個非持久化 {@link BlockDisplay}）。</li>
 *     <li>右輪相位錯開 {@code PI / 8}，左輪順時針（{@code -theta}）、右輪逆時針（{@code +theta}），使雙輪內側齒牙精準咬合並向下捲入原料。</li>
 *     <li>粉碎期間於雙輪夾縫中央動態展示正在被捲碎的 3D {@link ItemDisplay}、主題火花碎屑粒子與節流機械碾壓聲。</li>
 *     <li>48 格內無在線玩家時自動收起所有展示實體，零掉 TPS 且絕無開關服幽靈殘留。</li>
 * </ul>
 */
public final class CrushingMillRenderer {

    private static final int TEETH_COUNT = 8;
    private static final double WHEEL_HALF_SEP = 1.12;
    private static final double WHEEL_Y_OFFSET = 1.80;
    private static final float WHEEL_DRUM_DEPTH = 1.72f;
    private static final float RIM_RADIUS = 0.72f;
    private static final float TOOTH_RADIUS = 0.98f;

    private final SFUtilityBridge plugin;
    private final NamespacedKey tagKey;
    private final Map<String, ActiveVisual> activeVisuals = new HashMap<>();

    public CrushingMillRenderer(SFUtilityBridge plugin, NamespacedKey tagKey) {
        this.plugin = plugin;
        this.tagKey = tagKey;
    }

    private record WheelPart(
            BlockDisplay entity,
            boolean leftWheel,
            float localAngle,
            float radius,
            float sx,
            float sy,
            float sz,
            float baseRollOffset
    ) {
    }

    private static final class ActiveVisual {
        final CrushingTheme theme;
        final MillFacing facing;
        final List<WheelPart> parts;
        final ItemDisplay activeItemDisplay;
        long effectTickCounter = 0L;

        ActiveVisual(CrushingTheme theme, MillFacing facing, List<WheelPart> parts, ItemDisplay activeItemDisplay) {
            this.theme = theme;
            this.facing = facing;
            this.parts = parts;
            this.activeItemDisplay = activeItemDisplay;
        }

        boolean isValid() {
            if (activeItemDisplay == null || !activeItemDisplay.isValid()) return false;
            for (WheelPart p : parts) {
                if (p.entity == null || !p.entity.isValid()) return false;
            }
            return true;
        }

        void removeAll() {
            for (WheelPart p : parts) {
                if (p.entity != null && p.entity.isValid()) {
                    p.entity.remove();
                }
            }
            if (activeItemDisplay != null && activeItemDisplay.isValid()) {
                activeItemDisplay.remove();
            }
        }
    }

    public void updateVisual(CrushingMillRecord rec, World world, boolean hasNearbyViewer, boolean allowAmbientEffects) {
        String key = rec.blockKey();
        if (!hasNearbyViewer || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
            despawn(key);
            return;
        }

        ActiveVisual vis = activeVisuals.get(key);
        if (vis == null || !vis.isValid() || vis.theme != rec.theme() || vis.facing != rec.facing()) {
            despawn(key);
            vis = spawnVisual(rec, world);
            if (vis == null) return;
            activeVisuals.put(key, vis);
        }

        boolean crushing = rec.status() == MillStatus.CRUSHING || rec.activeVisualItem() != null;
        boolean idlePowered = rec.isEnabled()
                && rec.status() != MillStatus.DISABLED
                && rec.status() != MillStatus.INVALID_RIG
                && rec.status() != MillStatus.NO_POWER;
        boolean overclock = rec.hasUpgrade(CrushingMillModels.CrushingUpgradeType.OVERCLOCK);

        float step = CrushingRecipeCatalog.computeAngularStepRadPer2Ticks(crushing, idlePowered, overclock);
        if (step > 0.0f) {
            rec.advanceAngle(step);
        }

        float theta = rec.currentAngleRad();
        boolean alongX = rec.facing().wheelsAlongX();

        for (WheelPart part : vis.parts) {
            // 左輪負角（順時針）、右輪正角（逆時針）且錯開 PI/8 完美咬合，內側齒牙同時向下捲入
            float wheelAngle = part.leftWheel ? -theta : (theta + (float) (Math.PI / TEETH_COUNT));
            float totalAngle = wheelAngle + part.localAngle;
            Transformation tx = buildPartTransformation(
                    alongX,
                    part.leftWheel,
                    totalAngle,
                    part.radius,
                    part.sx,
                    part.sy,
                    part.sz,
                    part.baseRollOffset
            );
            part.entity.setInterpolationDelay(0);
            part.entity.setInterpolationDuration(step > 0.0f ? 2 : 0);
            part.entity.setTransformation(tx);
        }

        // 更新雙齒輪夾縫中的「正在被捲碎之 3D 物品縮影」
        ItemStack activeItem = rec.activeVisualItem();
        if (activeItem != null && crushing) {
            vis.activeItemDisplay.setItemStack(activeItem);
            float pulse = 0.52f + 0.14f * (float) Math.sin(theta * 3.0);
            float bobY = -0.10f * (float) Math.abs(Math.sin(theta * 2.0));
            Quaternionf itemRot = new Quaternionf().rotateY(theta * 1.5f).rotateX(theta * 0.7f);
            vis.activeItemDisplay.setInterpolationDelay(0);
            vis.activeItemDisplay.setInterpolationDuration(2);
            vis.activeItemDisplay.setTransformation(new Transformation(
                    new Vector3f(0.0f, bobY, 0.0f),
                    itemRot,
                    new Vector3f(pulse, pulse, pulse),
                    new Quaternionf()
            ));
        } else {
            vis.activeItemDisplay.setItemStack(null);
        }

        // 粉碎中火花／主題粒子＋節流機械碾壓音效
        vis.effectTickCounter++;
        if (allowAmbientEffects && crushing) {
            Location gapLoc = new Location(world, rec.x() + 0.5, rec.y() + WHEEL_Y_OFFSET + 0.05, rec.z() + 0.5);
            if (vis.effectTickCounter % 2 == 0) {
                world.spawnParticle(rec.theme().sparkParticle(), gapLoc, 3, 0.35, 0.18, 0.35, 0.03);
                world.spawnParticle(Particle.CRIT, gapLoc, 2, 0.28, 0.12, 0.28, 0.05);
            }
            if (rec.isSoundEnabled() && vis.effectTickCounter % 7 == 0) {
                float pitch = overclock ? 1.15f : 0.78f;
                pitch += (ThreadLocalRandom.current().nextFloat() - 0.5f) * 0.12f;
                world.playSound(gapLoc, Sound.BLOCK_GRINDSTONE_USE, 0.28f, pitch);
            }
        }
    }

    private ActiveVisual spawnVisual(CrushingMillRecord rec, World world) {
        CrushingTheme theme = rec.theme();
        MillFacing facing = rec.facing();
        boolean alongX = facing.wheelsAlongX();

        Location anchor = new Location(world, rec.x() + 0.5, rec.y() + WHEEL_Y_OFFSET, rec.z() + 0.5);
        List<WheelPart> parts = new ArrayList<>(34);

        try {
            for (boolean left : new boolean[]{true, false}) {
                // 1. 中心重型輪轂長軸
                BlockDisplay hub = spawnTaggedBlock(world, anchor, theme.hubMaterial());
                parts.add(new WheelPart(hub, left, 0f, 0f, 0.58f, 0.58f, WHEEL_DRUM_DEPTH + 0.24f, 0f));

                // 2. 8 塊內環厚實滾筒
                for (int i = 0; i < TEETH_COUNT; i++) {
                    float a = (float) (i * (Math.PI * 2.0 / TEETH_COUNT));
                    BlockDisplay rim = spawnTaggedBlock(world, anchor, (i % 2 == 0) ? theme.rimMaterial() : theme.innerMaterial());
                    parts.add(new WheelPart(rim, left, a, RIM_RADIUS, 0.48f, 0.52f, WHEEL_DRUM_DEPTH, 0f));
                }

                // 3. 8 枚立體凸出咬合齒牙
                for (int i = 0; i < TEETH_COUNT; i++) {
                    float a = (float) (i * (Math.PI * 2.0 / TEETH_COUNT));
                    BlockDisplay tooth = spawnTaggedBlock(world, anchor, theme.toothMaterial());
                    parts.add(new WheelPart(tooth, left, a, TOOTH_RADIUS, 0.34f, 0.30f, WHEEL_DRUM_DEPTH - 0.12f, 0f));
                }
            }

            ItemDisplay itemDisp = world.spawn(anchor.clone().add(0, 0.15, 0), ItemDisplay.class, d -> {
                d.setPersistent(false);
                d.setInvulnerable(true);
                d.setGravity(false);
                d.setViewRange(0.85f);
                d.setBillboard(Display.Billboard.FIXED);
                d.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
            });

            ActiveVisual vis = new ActiveVisual(theme, facing, parts, itemDisp);
            // 立即初始化一次正確變換，防止首幀閃在原點
            float theta = rec.currentAngleRad();
            for (WheelPart part : parts) {
                float wheelAngle = part.leftWheel ? -theta : (theta + (float) (Math.PI / TEETH_COUNT));
                part.entity.setTransformation(buildPartTransformation(
                        alongX, part.leftWheel, wheelAngle + part.localAngle,
                        part.radius, part.sx, part.sy, part.sz, part.baseRollOffset
                ));
            }
            return vis;
        } catch (Throwable ex) {
            for (WheelPart p : parts) {
                if (p.entity != null && p.entity.isValid()) p.entity.remove();
            }
            plugin.getLogger().warning("[CrushingMill] 建立 3D 雙齒輪展示實體失敗：" + ex.getMessage());
            return null;
        }
    }

    private BlockDisplay spawnTaggedBlock(World world, Location anchor, org.bukkit.Material mat) {
        return world.spawn(anchor, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setGravity(false);
            d.setViewRange(0.95f);
            d.setShadowRadius(0.0f);
            d.setShadowStrength(0.0f);
            d.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /**
     * 計算單一齒輪構件相對於機座雙輪中點 {@code anchor} 的 3D 變換（以構件中心旋轉再平移至對應輪心與圓周位置）。
     */
    private static Transformation buildPartTransformation(
            boolean alongX,
            boolean leftWheel,
            float angle,
            float radius,
            float sx,
            float sy,
            float sz,
            float rollOffset
    ) {
        float wheelOffset = (float) (leftWheel ? -WHEEL_HALF_SEP : WHEEL_HALF_SEP);
        float c = (float) Math.cos(angle);
        float s = (float) Math.sin(angle);

        if (alongX) {
            // 雙輪沿 X 軸左右排列，繞 Z 軸旋轉
            float cx = wheelOffset + radius * c;
            float cy = radius * s;
            float cz = 0.0f;

            Quaternionf rot = new Quaternionf(new AxisAngle4f(angle + rollOffset, 0f, 0f, 1f));
            Vector3f half = new Vector3f(-sx * 0.5f, -sy * 0.5f, -sz * 0.5f).rotate(rot);
            Vector3f trans = new Vector3f(cx + half.x, cy + half.y, cz + half.z);
            return new Transformation(trans, rot, new Vector3f(sx, sy, sz), new Quaternionf());
        } else {
            // 雙輪沿 Z 軸前後排列，繞 X 軸旋轉（交換 X/Z 軸尺寸）
            float cx = 0.0f;
            float cy = radius * s;
            float cz = wheelOffset + radius * c;

            // 繞 X 軸旋轉時，(0, 0, +1) 旋轉 -angle 會往 +Y，旋轉 +angle 往 -Y；取 -angle 讓 sin(angle) 與方向一致
            Quaternionf rot = new Quaternionf(new AxisAngle4f(-(angle + rollOffset), 1f, 0f, 0f));
            Vector3f half = new Vector3f(-sz * 0.5f, -sy * 0.5f, -sx * 0.5f).rotate(rot);
            Vector3f trans = new Vector3f(cx + half.x, cy + half.y, cz + half.z);
            return new Transformation(trans, rot, new Vector3f(sz, sy, sx), new Quaternionf());
        }
    }

    public void despawn(String blockKey) {
        ActiveVisual vis = activeVisuals.remove(blockKey);
        if (vis != null) {
            vis.removeAll();
        }
    }

    public void despawnAll() {
        for (ActiveVisual vis : activeVisuals.values()) {
            vis.removeAll();
        }
        activeVisuals.clear();
    }

    public int sweepTaggedEntitiesInAllWorlds() {
        int removed = 0;
        despawnAll();
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClasses(BlockDisplay.class, ItemDisplay.class)) {
                if (entity.getPersistentDataContainer().has(tagKey, PersistentDataType.BYTE)) {
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }
}
