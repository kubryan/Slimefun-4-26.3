package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.modular.ModularModels.AssemblyCoreKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineFacing;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineStatus;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineTheme;
import com.kubryan.sfutilitybridge.modular.ModularModels.MachineType;
import com.kubryan.sfutilitybridge.modular.ModularModels.ModularMachineRecord;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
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
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 模塊化工業機械 3D 實景渲染器（非持久化 {@link BlockDisplay} / {@link ItemDisplay}）：
 * <ul>
 *     <li>自動組裝線：懸吊式龍門滑軌＋雙關節機械臂依序俯衝中央工作台、焊接雷射粒子與懸浮加工品（魔法／祭壇核心自動切換奧術符文環）。</li>
 *     <li>工業煉金與發酵蒸餾槽：3×3 透明反應腔內 3D 動態變色升降液面＋頂部旋轉銅製冷凝盤管＋氣泡蒸氣粒子。</li>
 *     <li>48 格無在線玩家即自動回收全部展示實體，零 TPS 負擔、關服不留幽靈實體。</li>
 * </ul>
 */
public final class ModularDisplayRenderer {

    private final SFUtilityBridge plugin;
    private final NamespacedKey tagKey;
    private final Map<String, ActiveVisual> activeVisuals = new HashMap<>();

    public ModularDisplayRenderer(SFUtilityBridge plugin, NamespacedKey tagKey) {
        this.plugin = plugin;
        this.tagKey = tagKey;
    }

    private static final class ActiveVisual {
        final MachineType machineType;
        final MachineTheme theme;
        final MachineFacing facing;
        final List<BlockDisplay> parts;
        final @Nullable ItemDisplay activeItem;
        Material currentLiquidMaterial;
        long effectTicks = 0L;

        ActiveVisual(
                MachineType machineType,
                MachineTheme theme,
                MachineFacing facing,
                List<BlockDisplay> parts,
                @Nullable ItemDisplay activeItem,
                Material currentLiquidMaterial
        ) {
            this.machineType = machineType;
            this.theme = theme;
            this.facing = facing;
            this.parts = parts;
            this.activeItem = activeItem;
            this.currentLiquidMaterial = currentLiquidMaterial;
        }

        boolean isValid() {
            for (BlockDisplay bd : parts) {
                if (bd == null || !bd.isValid()) return false;
            }
            return activeItem == null || activeItem.isValid();
        }

        void removeAll() {
            for (BlockDisplay bd : parts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            if (activeItem != null && activeItem.isValid()) activeItem.remove();
        }
    }

    public void updateVisual(
            ModularMachineRecord rec,
            World world,
            boolean hasNearbyViewer,
            boolean allowAmbientEffects,
            @Nullable ItemStack activeOutputPreview,
            FluidType primaryFluid,
            double fluidFillRatio
    ) {
        String key = rec.blockKey();
        if (!hasNearbyViewer
                || rec.status() == MachineStatus.INVALID_STRUCTURE
                || rec.status() == MachineStatus.HATCH_CONFLICT
                || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
            despawn(key);
            return;
        }

        ActiveVisual vis = activeVisuals.get(key);
        if (vis == null || !vis.isValid() || vis.theme != rec.theme() || vis.facing != rec.facing() || vis.machineType != rec.machineType()) {
            despawn(key);
            vis = spawnVisual(rec, world, primaryFluid);
            if (vis == null) return;
            activeVisuals.put(key, vis);
        }

        boolean running = rec.status() == MachineStatus.RUNNING;
        float speed = running ? 0.14f : (rec.isEnabled() ? 0.03f : 0.0f);
        if (speed > 0.0f) {
            rec.advanceAnimPhase(speed);
        }
        float phase = rec.animPhase();

        double cx = rec.x() + 0.5 + rec.facing().worldOffsetX(0, 2);
        double cy = rec.y() + 0.5;
        double cz = rec.z() + 0.5 + rec.facing().worldOffsetZ(0, 2);

        if (rec.machineType() == MachineType.ASSEMBLY_LINE) {
            animateAssembly(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects, activeOutputPreview);
        } else {
            animateAlchemy(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects, primaryFluid, fluidFillRatio);
        }
    }

    private void animateAssembly(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects,
            @Nullable ItemStack preview
    ) {
        // parts: 0 = 龍門主樑, 1 = 機械臂上節, 2 = 機械臂焊頭, 3..6 = 四枚環繞節點/符文方塊
        float swingX = running ? (float) Math.sin(phase * 1.4f) * 0.55f : (float) Math.sin(phase) * 0.15f;
        float swingZ = running ? (float) Math.cos(phase * 0.9f) * 0.55f : (float) Math.cos(phase) * 0.15f;
        float plungeY = running ? (float) Math.abs(Math.sin(phase * 2.2f)) * 0.35f : 0.0f;

        if (vis.parts.size() >= 3) {
            // 龍門滑軌（高處橫樑）
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.25f, 1.32f, -0.14f),
                    new Vector3f(2.50f, 0.16f, 0.28f),
                    new Quaternionf(), 2);
            // 機械臂垂直伸縮臂
            applyTransform(vis.parts.get(1),
                    new Vector3f(swingX - 0.12f, 0.65f - plungeY, swingZ - 0.12f),
                    new Vector3f(0.24f, 0.70f + plungeY, 0.24f),
                    new Quaternionf(), 2);
            // 雷射焊頭（微旋）
            Quaternionf headRot = new Quaternionf(new AxisAngle4f(phase * 2.0f, 0f, 1f, 0f));
            applyTransform(vis.parts.get(2),
                    new Vector3f(swingX - 0.16f, 0.42f - plungeY, swingZ - 0.16f),
                    new Vector3f(0.32f, 0.24f, 0.32f),
                    headRot, 2);
        }

        boolean arcaneCore = rec.detectedCoreKind() == AssemblyCoreKind.MAGIC_WORKBENCH
                || rec.detectedCoreKind() == AssemblyCoreKind.ANCIENT_ALTAR;
        // 環繞四枚穩定器 / 奧術符文方塊
        for (int i = 3; i < vis.parts.size(); i++) {
            int idx = i - 3;
            float angle = phase * (arcaneCore ? 1.5f : 0.8f) + idx * (float) (Math.PI * 0.5);
            float rad = arcaneCore ? 1.05f : 0.85f;
            float ox = (float) Math.cos(angle) * rad;
            float oz = (float) Math.sin(angle) * rad;
            float oy = (arcaneCore ? 0.85f : 1.15f) + (float) Math.sin(phase * 2f + idx) * 0.12f;
            Quaternionf rot = new Quaternionf(new AxisAngle4f(angle * 2f, 0.3f, 1f, 0.2f));
            applyTransform(vis.parts.get(i),
                    new Vector3f(ox - 0.11f, oy - 0.11f, oz - 0.11f),
                    new Vector3f(0.22f, 0.22f, 0.22f),
                    rot, 2);
        }

        // 中央懸浮加工品
        if (vis.activeItem != null) {
            if (running && preview != null && !preview.getType().isAir()) {
                vis.activeItem.setItemStack(preview);
                Quaternionf spin = new Quaternionf(new AxisAngle4f(phase * 1.8f, 0f, 1f, 0f));
                vis.activeItem.setInterpolationDelay(0);
                vis.activeItem.setInterpolationDuration(2);
                vis.activeItem.setTransformation(new Transformation(
                        new Vector3f(0f, 0.25f + (float) Math.sin(phase * 2.5f) * 0.08f, 0f),
                        spin,
                        new Vector3f(0.55f, 0.55f, 0.55f),
                        new Quaternionf()
                ));
            } else {
                vis.activeItem.setItemStack(null);
            }
        }

        // 運作粒子與節流音效
        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 4L == 0L) {
            Location weldLoc = new Location(world, cx + swingX, cy + 0.35 - plungeY, cz + swingZ);
            if (arcaneCore) {
                world.spawnParticle(Particle.ENCHANT, weldLoc, 6, 0.35, 0.25, 0.35, 0.08);
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, weldLoc, 2, 0.18, 0.12, 0.18, 0.01);
            } else {
                world.spawnParticle(Particle.ELECTRIC_SPARK, weldLoc, 5, 0.12, 0.12, 0.12, 0.03);
                world.spawnParticle(Particle.CRIT, weldLoc, 2, 0.10, 0.10, 0.10, 0.02);
            }
            if (rec.isSoundEnabled() && vis.effectTicks % 24L == 0L) {
                Sound s = arcaneCore ? Sound.BLOCK_AMETHYST_BLOCK_CHIME : Sound.BLOCK_PISTON_EXTEND;
                world.playSound(weldLoc, s, 0.22f, arcaneCore ? 1.35f : 1.15f);
            }
        }
    }

    private void animateAlchemy(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects,
            FluidType primaryFluid,
            double fluidFillRatio
    ) {
        // parts: 0 = 3D 動態變色液面大塊, 1..4 = 頂部螺旋冷凝盤管葉片
        Material desiredLiquid = resolveLiquidMaterial(running, rec.activeColorRgb(), primaryFluid);
        if (!vis.parts.isEmpty() && desiredLiquid != vis.currentLiquidMaterial) {
            vis.parts.get(0).setBlock(Bukkit.createBlockData(desiredLiquid));
            vis.currentLiquidMaterial = desiredLiquid;
        }

        double progressRatio = (running && rec.targetSeconds() > 0)
                ? Math.clamp((double) rec.progressSeconds() / rec.targetSeconds(), 0.0, 1.0)
                : 0.0;
        float baseH;
        if (running) {
            baseH = 0.45f + (float) progressRatio * 1.15f + (float) Math.sin(phase * 2.4f) * 0.06f;
        } else if (fluidFillRatio > 0.0) {
            baseH = 0.20f + (float) Math.clamp(fluidFillRatio, 0.0, 1.0) * 0.85f;
        } else {
            baseH = 0.04f;
        }

        if (!vis.parts.isEmpty()) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.32f, -0.45f, -1.32f),
                    new Vector3f(2.64f, Math.max(0.04f, baseH), 2.64f),
                    new Quaternionf(), 2);
        }

        // 頂部螺旋銅冷凝盤管旋轉
        for (int i = 1; i < vis.parts.size(); i++) {
            int idx = i - 1;
            float angle = phase * (running ? 1.6f : 0.4f) + idx * (float) (Math.PI * 0.5);
            float rad = 0.68f;
            float ox = (float) Math.cos(angle) * rad;
            float oz = (float) Math.sin(angle) * rad;
            float oy = 1.22f + (float) Math.sin(angle * 2f) * 0.12f;
            Quaternionf rot = new Quaternionf(new AxisAngle4f(angle, 0f, 1f, 0f));
            applyTransform(vis.parts.get(i),
                    new Vector3f(ox - 0.14f, oy - 0.14f, oz - 0.14f),
                    new Vector3f(0.28f, 0.22f, 0.28f),
                    rot, 2);
        }

        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 4L == 0L) {
            double rx = cx + ThreadLocalRandom.current().nextDouble(-0.95, 0.95);
            double rz = cz + ThreadLocalRandom.current().nextDouble(-0.95, 0.95);
            Location bubbleLoc = new Location(world, rx, cy - 0.3 + baseH, rz);
            Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(rec.activeColorRgb() & 0xFFFFFF), 1.25f);
            world.spawnParticle(Particle.DUST, bubbleLoc, 4, 0.25, 0.15, 0.25, 0.0, dust);
            world.spawnParticle(Particle.BUBBLE_POP, bubbleLoc, 3, 0.35, 0.10, 0.35, 0.02);
            if (rec.isSoundEnabled() && vis.effectTicks % 28L == 0L) {
                world.playSound(bubbleLoc, Sound.BLOCK_BREWING_STAND_BREW, 0.26f, 1.05f);
            }
        }
    }

    private @Nullable ActiveVisual spawnVisual(ModularMachineRecord rec, World world, FluidType primaryFluid) {
        double cx = rec.x() + 0.5 + rec.facing().worldOffsetX(0, 2);
        double cy = rec.y() + 0.5;
        double cz = rec.z() + 0.5 + rec.facing().worldOffsetZ(0, 2);
        Location anchor = new Location(world, cx, cy, cz);

        List<BlockDisplay> parts = new ArrayList<>();
        ItemDisplay activeItem = null;
        Material liquidMat = primaryFluid != null ? primaryFluid.liquidDisplayBlock() : Material.BLUE_STAINED_GLASS;

        try {
            if (rec.machineType() == MachineType.ASSEMBLY_LINE) {
                parts.add(spawnPart(world, anchor, rec.theme().frameBlock()));
                parts.add(spawnPart(world, anchor, rec.theme().accentBlock()));
                parts.add(spawnPart(world, anchor, Material.SEA_LANTERN));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, rec.theme().accentBlock()));
                }
                activeItem = world.spawn(anchor, ItemDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setBillboard(Display.Billboard.FIXED);
                    d.setViewRange(0.75f);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
                });
            } else {
                parts.add(spawnPart(world, anchor, liquidMat));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, rec.theme().accentBlock()));
                }
            }
        } catch (Throwable ex) {
            for (BlockDisplay bd : parts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            if (activeItem != null && activeItem.isValid()) activeItem.remove();
            return null;
        }
        return new ActiveVisual(rec.machineType(), rec.theme(), rec.facing(), parts, activeItem, liquidMat);
    }

    private BlockDisplay spawnPart(World world, Location anchor, Material mat) {
        return world.spawn(anchor, BlockDisplay.class, bd -> {
            bd.setBlock(Bukkit.createBlockData(mat));
            bd.setPersistent(false);
            bd.setViewRange(0.85f);
            bd.setBrightness(new Display.Brightness(15, 15));
            bd.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private static void applyTransform(BlockDisplay bd, Vector3f translation, Vector3f scale, Quaternionf rot, int interpTicks) {
        bd.setInterpolationDelay(0);
        bd.setInterpolationDuration(interpTicks);
        bd.setTransformation(new Transformation(translation, rot, scale, new Quaternionf()));
    }

    private static Material resolveLiquidMaterial(boolean running, int rgb, FluidType primaryFluid) {
        if (!running) {
            return (primaryFluid != null && primaryFluid != FluidType.EMPTY)
                    ? primaryFluid.liquidDisplayBlock()
                    : Material.LIGHT_BLUE_STAINED_GLASS;
        }
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        if (r > 180 && g < 100 && b < 100) return Material.RED_STAINED_GLASS;
        if (r > 180 && g > 140 && b < 100) return Material.YELLOW_STAINED_GLASS;
        if (r > 180 && g > 80 && b < 80) return Material.ORANGE_STAINED_GLASS;
        if (r > 140 && b > 140 && g < 120) return Material.PURPLE_STAINED_GLASS;
        if (g > 150 && r < 120 && b < 120) return Material.LIME_STAINED_GLASS;
        if (g > 160 && b > 160 && r < 100) return Material.CYAN_STAINED_GLASS;
        if (b > 140 && r < 100) return Material.BLUE_STAINED_GLASS;
        if (r > 180 && b > 140) return Material.MAGENTA_STAINED_GLASS;
        return Material.LIGHT_BLUE_STAINED_GLASS;
    }

    public void despawn(String blockKey) {
        ActiveVisual vis = activeVisuals.remove(blockKey);
        if (vis != null) vis.removeAll();
    }

    public void despawnAll() {
        for (ActiveVisual vis : activeVisuals.values()) {
            vis.removeAll();
        }
        activeVisuals.clear();
    }

    public int sweepTaggedEntitiesInAllWorlds() {
        int removed = 0;
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e instanceof Display && e.getPersistentDataContainer().has(tagKey, PersistentDataType.BYTE)) {
                    e.remove();
                    removed++;
                }
            }
        }
        return removed;
    }
}
