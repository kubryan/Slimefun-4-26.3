package com.kubryan.sfutilitybridge.modular;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.modular.ModularModels.AssemblyCoreKind;
import com.kubryan.sfutilitybridge.modular.ModularModels.FluidType;
import com.kubryan.sfutilitybridge.modular.ModularModels.HatchKind;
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
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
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
 * 模塊化工業機械 3D 實景與 Mekanism 材質包裝甲覆膜渲染器（非持久化 {@link BlockDisplay} / {@link ItemDisplay}）：
 * <ul>
 *     <li>自動組裝線：懸吊式龍門滑軌＋雙關節機械臂＋焊接雷射粒子（魔法／祭壇核心自動切換奧術符文環）。</li>
 *     <li>工業煉金與發酵蒸餾槽：3×3 透明反應腔內 3D 動態變色升降液面＋頂部旋轉銅製冷凝盤管。</li>
 *     <li>工業電弧高爐（5×5×5）：3×3 熾熱熔融鐵水池（純電橘紅／岩漿助燃亮金白）＋三根電弧電極棒＋煙囪火星煙柱。</li>
 *     <li>Mekanism 整體化材質包覆膜：成型後僅對已載入 SFU 附加材質包之 Java 玩家（或開啟 {@code force-show-java}）顯示無縫裝甲框、動態狀態燈條與各倉室實位 I/O 面板貼皮，基岩版與未裝包玩家零紫黑方塊！</li>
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
        final List<ItemDisplay> shellParts;
        final List<ItemDisplay> statusLedParts;
        String hatchLayoutHash;
        String currentStatusModel;
        Material currentLiquidMaterial;
        long effectTicks = 0L;

        ActiveVisual(
                MachineType machineType,
                MachineTheme theme,
                MachineFacing facing,
                List<BlockDisplay> parts,
                @Nullable ItemDisplay activeItem,
                List<ItemDisplay> shellParts,
                List<ItemDisplay> statusLedParts,
                String hatchLayoutHash,
                String currentStatusModel,
                Material currentLiquidMaterial
        ) {
            this.machineType = machineType;
            this.theme = theme;
            this.facing = facing;
            this.parts = parts;
            this.activeItem = activeItem;
            this.shellParts = shellParts;
            this.statusLedParts = statusLedParts;
            this.hatchLayoutHash = hatchLayoutHash;
            this.currentStatusModel = currentStatusModel;
            this.currentLiquidMaterial = currentLiquidMaterial;
        }

        boolean isValid() {
            for (BlockDisplay bd : parts) {
                if (bd == null || !bd.isValid()) return false;
            }
            if (activeItem != null && !activeItem.isValid()) return false;
            for (ItemDisplay sd : shellParts) {
                if (sd == null || !sd.isValid()) return false;
            }
            return true;
        }

        void removeAll() {
            for (BlockDisplay bd : parts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            if (activeItem != null && activeItem.isValid()) activeItem.remove();
            for (ItemDisplay sd : shellParts) {
                if (sd != null && sd.isValid()) sd.remove();
            }
        }
    }

    /**
     * Mekanism 風格成型瞬間特效：沿 5×5×4（或高爐 5×5×5）外框 12 條稜線掃描發光粒子並播放低沉上電音效。
     */
    public void playFormationBurst(ModularMachineRecord rec, World world) {
        if (rec == null || world == null) return;
        Color color = switch (rec.machineType()) {
            case ASSEMBLY_LINE -> Color.fromRGB(0x38BDF8);
            case ALCHEMY_VAT -> Color.fromRGB(0xC084FC);
            case BLAST_FURNACE -> Color.fromRGB(0xF97316);
            case ORE_WASHER -> Color.fromRGB(0x06B6D4);
            case HYDROPONIC_GREENHOUSE -> Color.fromRGB(0x22C55E);
            case SOUL_SIMULATOR -> Color.fromRGB(0xA855F7);
        };
        Particle.DustOptions dust = new Particle.DustOptions(color, 1.5f);
        MachineFacing f = rec.facing();
        boolean fullFiveTall = rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE
                || rec.machineType() == MachineType.SOUL_SIMULATOR;
        int roofDy = fullFiveTall ? 3 : 2;

        // 掃描頂底外框與四角立柱
        for (int i = -2; i <= 2; i++) {
            spawnEdgeDust(world, rec, f, i, -1, 0, dust);
            spawnEdgeDust(world, rec, f, i, -1, 4, dust);
            spawnEdgeDust(world, rec, f, i, roofDy, 0, dust);
            spawnEdgeDust(world, rec, f, i, roofDy, 4, dust);
        }
        for (int d = 0; d <= 4; d++) {
            spawnEdgeDust(world, rec, f, -2, -1, d, dust);
            spawnEdgeDust(world, rec, f, 2, -1, d, dust);
            spawnEdgeDust(world, rec, f, -2, roofDy, d, dust);
            spawnEdgeDust(world, rec, f, 2, roofDy, d, dust);
        }
        for (int dy = -1; dy <= roofDy; dy++) {
            spawnEdgeDust(world, rec, f, -2, dy, 0, dust);
            spawnEdgeDust(world, rec, f, 2, dy, 0, dust);
            spawnEdgeDust(world, rec, f, -2, dy, 4, dust);
            spawnEdgeDust(world, rec, f, 2, dy, 4, dust);
        }
        if (rec.machineType() == MachineType.BLAST_FURNACE) {
            spawnEdgeDust(world, rec, f, 0, 3, 2, new Particle.DustOptions(Color.fromRGB(0xFEF08A), 1.8f));
        }

        Location center = new Location(world,
                rec.x() + 0.5 + f.worldOffsetX(0, 2),
                rec.y() + 1.0,
                rec.z() + 0.5 + f.worldOffsetZ(0, 2));
        world.playSound(center, Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 0.75f);
        world.playSound(center, Sound.BLOCK_ANVIL_USE, 0.35f, 1.35f);
    }

    private static void spawnEdgeDust(World w, ModularMachineRecord rec, MachineFacing f, int r, int dy, int d, Particle.DustOptions dust) {
        double x = rec.x() + 0.5 + f.worldOffsetX(r, d);
        double y = rec.y() + 0.5 + dy;
        double z = rec.z() + 0.5 + f.worldOffsetZ(r, d);
        w.spawnParticle(Particle.DUST, x, y, z, 2, 0.12, 0.12, 0.12, 0.0, dust);
    }

    public void updateVisual(
            ModularMachineRecord rec,
            World world,
            boolean hasNearbyViewer,
            boolean allowAmbientEffects,
            @Nullable ItemStack activeOutputPreview,
            FluidType primaryFluid,
            double fluidFillRatio,
            List<ModularHatchRecord> boundHatches,
            boolean shellEnabled,
            boolean forceShowJava,
            double visualRadiusSq
    ) {
        String key = rec.blockKey();
        if (!hasNearbyViewer
                || rec.status() == MachineStatus.INVALID_STRUCTURE
                || rec.status() == MachineStatus.HATCH_CONFLICT
                || !world.isChunkLoaded(rec.x() >> 4, rec.z() >> 4)) {
            despawn(key);
            return;
        }

        String hatchHash = buildHatchLayoutHash(boundHatches, shellEnabled);
        ActiveVisual vis = activeVisuals.get(key);
        if (vis == null || !vis.isValid()
                || vis.theme != rec.theme()
                || vis.facing != rec.facing()
                || vis.machineType != rec.machineType()
                || !vis.hatchLayoutHash.equals(hatchHash)) {
            despawn(key);
            vis = spawnVisual(rec, world, primaryFluid, boundHatches, shellEnabled, hatchHash);
            if (vis == null) return;
            activeVisuals.put(key, vis);
            syncShellVisibility(world, rec, vis, shellEnabled, forceShowJava, visualRadiusSq);
        }

        // 每 20 ticks 同步一次逐玩家材質包覆膜可見性（支援玩家中途載入材質包或進入範圍）
        if (vis.effectTicks % 10L == 0L && !vis.shellParts.isEmpty()) {
            syncShellVisibility(world, rec, vis, shellEnabled, forceShowJava, visualRadiusSq);
        }

        // 更新發光狀態燈條貼圖（綠運轉／藍待機／紅異常／金岩漿助燃）
        String desiredStatusModel = resolveStatusModelPath(rec);
        if (!desiredStatusModel.equals(vis.currentStatusModel) && !vis.statusLedParts.isEmpty()) {
            ItemStack ledStack = buildModelItem(desiredStatusModel);
            for (ItemDisplay led : vis.statusLedParts) {
                if (led.isValid()) led.setItemStack(ledStack);
            }
            vis.currentStatusModel = desiredStatusModel;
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

        switch (rec.machineType()) {
            case ASSEMBLY_LINE -> animateAssembly(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects, activeOutputPreview);
            case ALCHEMY_VAT -> animateAlchemy(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects, primaryFluid, fluidFillRatio);
            case BLAST_FURNACE -> animateBlastFurnace(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects);
            case ORE_WASHER -> animateOreWasher(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects, fluidFillRatio);
            case HYDROPONIC_GREENHOUSE -> animateGreenhouse(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects);
            case SOUL_SIMULATOR -> animateSoulSimulator(rec, vis, world, cx, cy, cz, phase, running, allowAmbientEffects);
        }
    }

    private void syncShellVisibility(
            World world,
            ModularMachineRecord rec,
            ActiveVisual vis,
            boolean shellEnabled,
            boolean forceShowJava,
            double visualRadiusSq
    ) {
        if (vis.shellParts.isEmpty()) return;
        var rpm = plugin.getResourcePackManager();
        double cx = rec.x() + 0.5 + rec.facing().worldOffsetX(0, 2);
        double cy = rec.y() + 0.5;
        double cz = rec.z() + 0.5 + rec.facing().worldOffsetZ(0, 2);

        for (Player p : world.getPlayers()) {
            Location pl = p.getLocation();
            double dx = pl.getX() - cx;
            double dy = pl.getY() - cy;
            double dz = pl.getZ() - cz;
            if (dx * dx + dy * dy + dz * dz > visualRadiusSq + 256.0) continue;

            boolean isBedrock = InputValidator.isBedrockPlayer(p);
            boolean hasPack = rpm != null && rpm.hasLoadedPack(p);
            boolean show = ModularModels.shouldShowResourcePackShell(shellEnabled, forceShowJava, isBedrock, hasPack);
            for (ItemDisplay sd : vis.shellParts) {
                if (!sd.isValid()) continue;
                if (show) {
                    p.showEntity(plugin, sd);
                } else {
                    p.hideEntity(plugin, sd);
                }
            }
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
        float swingX = running ? (float) Math.sin(phase * 1.4f) * 0.55f : (float) Math.sin(phase) * 0.15f;
        float swingZ = running ? (float) Math.cos(phase * 0.9f) * 0.55f : (float) Math.cos(phase) * 0.15f;
        float plungeY = running ? (float) Math.abs(Math.sin(phase * 2.2f)) * 0.35f : 0.0f;

        if (vis.parts.size() >= 3) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.25f, 1.32f, -0.14f),
                    new Vector3f(2.50f, 0.16f, 0.28f),
                    new Quaternionf(), 2);
            applyTransform(vis.parts.get(1),
                    new Vector3f(swingX - 0.12f, 0.65f - plungeY, swingZ - 0.12f),
                    new Vector3f(0.24f, 0.70f + plungeY, 0.24f),
                    new Quaternionf(), 2);
            Quaternionf headRot = new Quaternionf(new AxisAngle4f(phase * 2.0f, 0f, 1f, 0f));
            applyTransform(vis.parts.get(2),
                    new Vector3f(swingX - 0.16f, 0.42f - plungeY, swingZ - 0.16f),
                    new Vector3f(0.32f, 0.24f, 0.32f),
                    headRot, 2);
        }

        boolean arcaneCore = rec.detectedCoreKind() == AssemblyCoreKind.MAGIC_WORKBENCH
                || rec.detectedCoreKind() == AssemblyCoreKind.ANCIENT_ALTAR;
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

    private void animateBlastFurnace(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects
    ) {
        // parts: 0 = 熾熱熔融鐵水池, 1..3 = 三根垂降石墨電弧電極棒
        boolean boosted = running && rec.isActiveLavaBoosted();
        Material desiredMolten = boosted ? Material.YELLOW_STAINED_GLASS
                : (running ? Material.ORANGE_STAINED_GLASS : Material.RED_STAINED_GLASS);
        if (!vis.parts.isEmpty() && desiredMolten != vis.currentLiquidMaterial) {
            vis.parts.get(0).setBlock(Bukkit.createBlockData(desiredMolten));
            vis.currentLiquidMaterial = desiredMolten;
        }

        float poolH = running
                ? (boosted ? 0.72f : 0.56f) + (float) Math.sin(phase * 2.5f) * 0.07f
                : 0.22f;
        if (!vis.parts.isEmpty()) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.32f, -0.46f, -1.32f),
                    new Vector3f(2.64f, poolH, 2.64f),
                    new Quaternionf(), 2);
        }

        // 三根呈正三角形排列之電弧電極棒自爐頂垂降
        for (int i = 1; i < vis.parts.size(); i++) {
            int idx = i - 1;
            float angle = idx * (float) (Math.PI * 2.0 / 3.0) + (running ? phase * 0.25f : 0f);
            float rad = 0.62f;
            float ox = (float) Math.cos(angle) * rad;
            float oz = (float) Math.sin(angle) * rad;
            float plunge = running ? (float) Math.sin(phase * 3.0f + idx * 2.1f) * 0.16f : 0.0f;
            applyTransform(vis.parts.get(i),
                    new Vector3f(ox - 0.13f, 0.22f - plunge, oz - 0.13f),
                    new Vector3f(0.26f, 1.32f + plunge, 0.26f),
                    new Quaternionf(), 2);
        }

        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 4L == 0L) {
            Location coreLoc = new Location(world, cx, cy + poolH - 0.15, cz);
            world.spawnParticle(Particle.ELECTRIC_SPARK, coreLoc, boosted ? 10 : 5, 0.55, 0.25, 0.55, 0.05);
            world.spawnParticle(Particle.LAVA, coreLoc, boosted ? 4 : 2, 0.45, 0.15, 0.45, 0.02);

            // 高聳煙囪（Y+3.5）上升濃煙與岩漿助燃火柱
            Location chimneyTop = new Location(world, cx, cy + 3.25, cz);
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, chimneyTop, 2, 0.18, 0.08, 0.18, 0.03);
            if (boosted) {
                world.spawnParticle(Particle.FLAME, chimneyTop, 6, 0.22, 0.25, 0.22, 0.04);
            }
            if (rec.isSoundEnabled() && vis.effectTicks % 26L == 0L) {
                world.playSound(coreLoc, Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.35f, boosted ? 1.25f : 0.95f);
            }
        }
    }

    private void animateOreWasher(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects,
            double waterFillRatio
    ) {
        // parts: 0 = 底部旋轉水渦池, 1 = 中央主軸, 2..5 = 4 片高速離心篩網葉片
        float waterH = running ? 0.36f + (float) Math.sin(phase * 3.0f) * 0.04f
                : (waterFillRatio > 0 ? 0.20f : 0.05f);
        if (!vis.parts.isEmpty()) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.28f, -0.46f, -1.28f),
                    new Vector3f(2.56f, waterH, 2.56f),
                    new Quaternionf(), 2);
        }
        float spinAngle = running ? phase * 3.8f : phase * 0.3f;
        if (vis.parts.size() >= 2) {
            Quaternionf axisRot = new Quaternionf(new AxisAngle4f(spinAngle, 0f, 1f, 0f));
            applyTransform(vis.parts.get(1),
                    new Vector3f(-0.18f, -0.25f, -0.18f),
                    new Vector3f(0.36f, 1.55f, 0.36f),
                    axisRot, 2);
        }
        for (int i = 2; i < vis.parts.size(); i++) {
            int idx = i - 2;
            float angle = spinAngle + idx * (float) (Math.PI * 0.5);
            float rad = 0.72f;
            float ox = (float) Math.cos(angle) * rad;
            float oz = (float) Math.sin(angle) * rad;
            Quaternionf rot = new Quaternionf(new AxisAngle4f(-angle, 0f, 1f, 0f));
            applyTransform(vis.parts.get(i),
                    new Vector3f(ox - 0.14f, 0.05f, oz - 0.14f),
                    new Vector3f(0.28f, 1.05f, 0.28f),
                    rot, 2);
        }

        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 3L == 0L) {
            Location spray = new Location(world, cx, cy + 0.55, cz);
            world.spawnParticle(Particle.SPLASH, spray, 8, 0.75, 0.35, 0.75, 0.08);
            world.spawnParticle(Particle.BUBBLE_POP, spray, 4, 0.65, 0.20, 0.65, 0.03);
            if (rec.isSoundEnabled() && vis.effectTicks % 24L == 0L) {
                world.playSound(spray, Sound.BLOCK_WATER_AMBIENT, 0.32f, 1.25f);
            }
        }
    }

    private void animateGreenhouse(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects
    ) {
        // parts: 0..1 = 兩層不鏽鋼水培槽盤, 2..3 = 頂部植物全光譜 LED 燈管, 4..7 = 4 株呼吸律動植物冠層
        if (vis.parts.size() >= 4) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-1.22f, -0.35f, -1.22f),
                    new Vector3f(2.44f, 0.18f, 2.44f),
                    new Quaternionf(), 4);
            applyTransform(vis.parts.get(1),
                    new Vector3f(-1.05f, 0.78f, -1.05f),
                    new Vector3f(2.10f, 0.16f, 2.10f),
                    new Quaternionf(), 4);
            applyTransform(vis.parts.get(2),
                    new Vector3f(-1.15f, 2.18f, -0.55f),
                    new Vector3f(2.30f, 0.12f, 0.18f),
                    new Quaternionf(), 4);
            applyTransform(vis.parts.get(3),
                    new Vector3f(-1.15f, 2.18f, 0.37f),
                    new Vector3f(2.30f, 0.12f, 0.18f),
                    new Quaternionf(), 4);
        }
        float[][] plantPos = {{-0.55f, -0.55f}, {0.55f, -0.55f}, {-0.55f, 0.55f}, {0.55f, 0.55f}};
        float pulse = running ? 0.56f + (float) Math.sin(phase * 1.8f) * 0.10f : 0.42f;
        for (int i = 4; i < vis.parts.size() && (i - 4) < plantPos.length; i++) {
            int idx = i - 4;
            float px = plantPos[idx][0];
            float pz = plantPos[idx][1];
            float py = (idx < 2) ? -0.15f : 0.96f;
            float sz = pulse;
            applyTransform(vis.parts.get(i),
                    new Vector3f(px - sz * 0.5f, py, pz - sz * 0.5f),
                    new Vector3f(sz, sz * 1.15f, sz),
                    new Quaternionf(), 2);
        }

        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 5L == 0L) {
            Location center = new Location(world, cx, cy + 1.0, cz);
            world.spawnParticle(Particle.HAPPY_VILLAGER, center, rec.isActiveBoneMealBoosted() ? 6 : 3, 0.85, 0.75, 0.85, 0.02);
            world.spawnParticle(Particle.DRIPPING_WATER, new Location(world, cx, cy + 2.1, cz), 3, 0.80, 0.05, 0.80, 0.0);
        }
    }

    private void animateSoulSimulator(
            ModularMachineRecord rec,
            ActiveVisual vis,
            World world,
            double cx, double cy, double cz,
            float phase,
            boolean running,
            boolean allowAmbientEffects
    ) {
        // parts: 0 = 全息生物軀幹, 1 = 全息生物頭部, 2..5 = 上下兩組反向旋轉電磁拘束環節點
        Material desiredMobMat = ModularPhase2Bridge.hologramBlockForMob(rec.activeSoulEntityName());
        if (!vis.parts.isEmpty() && desiredMobMat != vis.currentLiquidMaterial) {
            vis.parts.get(0).setBlock(Bukkit.createBlockData(desiredMobMat));
            if (vis.parts.size() >= 2) {
                vis.parts.get(1).setBlock(Bukkit.createBlockData(desiredMobMat));
            }
            vis.currentLiquidMaterial = desiredMobMat;
        }

        float hoverY = 0.55f + (float) Math.sin(phase * 2.0f) * 0.14f;
        float mobYaw = running ? phase * 1.8f : phase * 0.45f;
        Quaternionf mobRot = new Quaternionf(new AxisAngle4f(mobYaw, 0f, 1f, 0f));
        boolean hasCore = rec.activeSoulEntityName() != null;
        float bodyScale = hasCore ? 0.58f : 0.24f;
        if (vis.parts.size() >= 2) {
            applyTransform(vis.parts.get(0),
                    new Vector3f(-bodyScale * 0.5f, hoverY - 0.15f, -bodyScale * 0.5f),
                    new Vector3f(bodyScale, bodyScale * 1.35f, bodyScale),
                    mobRot, 2);
            float headScale = bodyScale * 0.82f;
            applyTransform(vis.parts.get(1),
                    new Vector3f(-headScale * 0.5f, hoverY + bodyScale * 1.25f, -headScale * 0.5f),
                    new Vector3f(headScale, headScale, headScale),
                    mobRot, 2);
        }

        for (int i = 2; i < vis.parts.size(); i++) {
            int idx = i - 2;
            boolean upper = idx >= 2;
            float dir = upper ? -1.0f : 1.0f;
            float angle = phase * (running ? 2.4f : 0.5f) * dir + (idx % 2) * (float) Math.PI;
            float rad = 1.02f;
            float ox = (float) Math.cos(angle) * rad;
            float oz = (float) Math.sin(angle) * rad;
            float oy = upper ? 1.75f : 0.05f;
            Quaternionf coilRot = new Quaternionf(new AxisAngle4f(angle * 2f, 0f, 1f, 0f));
            applyTransform(vis.parts.get(i),
                    new Vector3f(ox - 0.14f, oy, oz - 0.14f),
                    new Vector3f(0.28f, 0.28f, 0.28f),
                    coilRot, 2);
        }

        vis.effectTicks++;
        if (running && allowAmbientEffects && vis.effectTicks % 4L == 0L) {
            Location core = new Location(world, cx, cy + hoverY + 0.35, cz);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, core, 4, 0.55, 0.55, 0.55, 0.02);
            world.spawnParticle(Particle.ELECTRIC_SPARK, core, 5, 0.65, 0.65, 0.65, 0.04);
            if (rec.isSoundEnabled() && vis.effectTicks % 30L == 0L) {
                world.playSound(core, Sound.BLOCK_BEACON_AMBIENT, 0.22f, 1.45f);
            }
        }
    }

    private @Nullable ActiveVisual spawnVisual(
            ModularMachineRecord rec,
            World world,
            FluidType primaryFluid,
            List<ModularHatchRecord> boundHatches,
            boolean shellEnabled,
            String hatchHash
    ) {
        double cx = rec.x() + 0.5 + rec.facing().worldOffsetX(0, 2);
        double cy = rec.y() + 0.5;
        double cz = rec.z() + 0.5 + rec.facing().worldOffsetZ(0, 2);
        Location anchor = new Location(world, cx, cy, cz);

        List<BlockDisplay> parts = new ArrayList<>();
        ItemDisplay activeItem = null;
        List<ItemDisplay> shellParts = new ArrayList<>();
        List<ItemDisplay> statusLedParts = new ArrayList<>();
        Material liquidMat = (rec.machineType() == MachineType.BLAST_FURNACE)
                ? Material.ORANGE_STAINED_GLASS
                : (primaryFluid != null ? primaryFluid.liquidDisplayBlock() : Material.BLUE_STAINED_GLASS);
        String statusModel = resolveStatusModelPath(rec);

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
            } else if (rec.machineType() == MachineType.ALCHEMY_VAT) {
                parts.add(spawnPart(world, anchor, liquidMat));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, rec.theme().accentBlock()));
                }
            } else if (rec.machineType() == MachineType.BLAST_FURNACE) {
                // BLAST_FURNACE：熔融鐵水池 + 3 根垂降電弧石墨電極棒
                parts.add(spawnPart(world, anchor, liquidMat));
                for (int i = 0; i < 3; i++) {
                    parts.add(spawnPart(world, anchor, rec.theme().frameBlock()));
                }
            } else if (rec.machineType() == MachineType.ORE_WASHER) {
                // ORE_WASHER：水渦池 + 主軸 + 4 片離心篩網
                parts.add(spawnPart(world, anchor, Material.LIGHT_BLUE_STAINED_GLASS));
                parts.add(spawnPart(world, anchor, rec.theme().frameBlock()));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, rec.theme().accentBlock()));
                }
            } else if (rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE) {
                // HYDROPONIC_GREENHOUSE：2 層栽培盤 + 2 條植物 LED 燈 + 4 株植物冠層
                parts.add(spawnPart(world, anchor, rec.theme().frameBlock()));
                parts.add(spawnPart(world, anchor, rec.theme().frameBlock()));
                parts.add(spawnPart(world, anchor, Material.MAGENTA_STAINED_GLASS));
                parts.add(spawnPart(world, anchor, Material.SEA_LANTERN));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, Material.AZALEA_LEAVES));
                }
            } else {
                // SOUL_SIMULATOR：全息生物軀幹＋頭部 + 4 顆電磁拘束線圈節點
                Material mobMat = ModularPhase2Bridge.hologramBlockForMob(rec.activeSoulEntityName());
                liquidMat = mobMat;
                parts.add(spawnPart(world, anchor, mobMat));
                parts.add(spawnPart(world, anchor, mobMat));
                for (int i = 0; i < 4; i++) {
                    parts.add(spawnPart(world, anchor, i < 2 ? Material.AMETHYST_BLOCK : Material.SEA_LANTERN));
                }
            }

            // Mekanism 混合無縫裝甲 3D 覆膜（僅對已載入 SFU 附加材質包之 Java 玩家顯示）
            if (shellEnabled) {
                spawnResourcePackArmorShell(world, rec, boundHatches, statusModel, shellParts, statusLedParts);
            }
        } catch (Throwable ex) {
            for (BlockDisplay bd : parts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            if (activeItem != null && activeItem.isValid()) activeItem.remove();
            for (ItemDisplay sd : shellParts) {
                if (sd != null && sd.isValid()) sd.remove();
            }
            return null;
        }
        return new ActiveVisual(
                rec.machineType(), rec.theme(), rec.facing(),
                parts, activeItem, shellParts, statusLedParts,
                hatchHash, statusModel, liquidMat
        );
    }

    private void spawnResourcePackArmorShell(
            World world,
            ModularMachineRecord rec,
            List<ModularHatchRecord> boundHatches,
            String statusModel,
            List<ItemDisplay> shellOut,
            List<ItemDisplay> ledOut
    ) {
        MachineFacing f = rec.facing();
        ItemStack pillarItem = buildModelItem("modular/frame_pillar");
        ItemStack beamItem = buildModelItem("modular/frame_beam");
        ItemStack ledItem = buildModelItem(statusModel);

        boolean fullFiveTall = rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE
                || rec.machineType() == MachineType.SOUL_SIMULATOR;
        float pillarHeight = fullFiveTall ? 5.016f : 4.016f;
        double pillarCenterOffsetY = fullFiveTall ? 1.5 : 1.0;

        // 1. 四角無縫工業裝甲立柱（單實體覆蓋 Y-1..Y+2 或 Y-1..Y+3，僅 4 個實體）
        int[][] corners = {{-2, 0}, {2, 0}, {-2, 4}, {2, 4}};
        for (int[] c : corners) {
            Location loc = new Location(world,
                    rec.x() + 0.5 + f.worldOffsetX(c[0], c[1]),
                    rec.y() + pillarCenterOffsetY,
                    rec.z() + 0.5 + f.worldOffsetZ(c[0], c[1]));
            shellOut.add(spawnHiddenShellItem(world, loc, pillarItem,
                    new Vector3f(1.016f, pillarHeight, 1.016f), new Quaternionf()));
        }

        // 2. 頂部與底部四面無縫裝甲飾條（沿外緣微凸包邊）
        Location center = new Location(world,
                rec.x() + 0.5 + f.worldOffsetX(0, 2),
                rec.y() + 0.5,
                rec.z() + 0.5 + f.worldOffsetZ(0, 2));
        float topRimY = fullFiveTall ? 3.42f : 2.42f;
        float[] rimYs = {-1.42f, topRimY};
        for (float ry : rimYs) {
            shellOut.add(spawnHiddenShellItem(world, center.clone().add(0, ry, -2.44), beamItem, new Vector3f(5.04f, 0.18f, 0.16f), new Quaternionf()));
            shellOut.add(spawnHiddenShellItem(world, center.clone().add(0, ry, 2.44), beamItem, new Vector3f(5.04f, 0.18f, 0.16f), new Quaternionf()));
            shellOut.add(spawnHiddenShellItem(world, center.clone().add(-2.44, ry, 0), beamItem, new Vector3f(0.16f, 0.18f, 5.04f), new Quaternionf()));
            shellOut.add(spawnHiddenShellItem(world, center.clone().add(2.44, ry, 0), beamItem, new Vector3f(0.16f, 0.18f, 5.04f), new Quaternionf()));
        }

        // 3. 四面動態發光狀態 LED 燈條（隨運轉／待機／錯誤／助燃加速即時換色）
        float ledY = fullFiveTall ? 3.18f : 2.18f;
        ItemDisplay ledN = spawnHiddenShellItem(world, center.clone().add(0, ledY, -2.51), ledItem, new Vector3f(3.05f, 0.14f, 0.06f), new Quaternionf());
        ItemDisplay ledS = spawnHiddenShellItem(world, center.clone().add(0, ledY, 2.51), ledItem, new Vector3f(3.05f, 0.14f, 0.06f), new Quaternionf());
        ItemDisplay ledW = spawnHiddenShellItem(world, center.clone().add(-2.51, ledY, 0), ledItem, new Vector3f(0.06f, 0.14f, 3.05f), new Quaternionf());
        ItemDisplay ledE = spawnHiddenShellItem(world, center.clone().add(2.51, ledY, 0), ledItem, new Vector3f(0.06f, 0.14f, 3.05f), new Quaternionf());
        for (ItemDisplay led : List.of(ledN, ledS, ledW, ledE)) {
            shellOut.add(led);
            ledOut.add(led);
        }

        // 4. 控制器專屬面板貼皮（依控制器正面朝向旋轉）
        String ctrlModel = switch (rec.machineType()) {
            case ASSEMBLY_LINE -> "modular/controller_assembly";
            case ALCHEMY_VAT -> "modular/controller_alchemy";
            case BLAST_FURNACE -> "modular/controller_blast_furnace";
            case ORE_WASHER -> "modular/controller_washer";
            case HYDROPONIC_GREENHOUSE -> "modular/controller_greenhouse";
            case SOUL_SIMULATOR -> "modular/controller_soul_simulator";
        };
        Quaternionf ctrlRot = facingYawQuaternion(f);
        Location ctrlLoc = new Location(world, rec.x() + 0.5, rec.y() + 0.5, rec.z() + 0.5);
        shellOut.add(spawnHiddenShellItem(world, ctrlLoc, buildModelItem(ctrlModel),
                new Vector3f(1.012f, 1.012f, 1.012f), ctrlRot));

        // 5. 每顆自由擺放之倉室依真實座標套上專屬 I/O 面板貼皮
        for (ModularHatchRecord h : boundHatches) {
            String hModel = switch (h.kind()) {
                case INPUT_BUS -> "modular/hatch_input";
                case OUTPUT_BUS -> "modular/hatch_output";
                case ENERGY_HATCH -> "modular/hatch_energy";
                case PARALLEL_HATCH -> "modular/hatch_parallel";
                case FLUID_HATCH -> "modular/hatch_fluid";
                case ME_INPUT_HATCH -> "modular/hatch_me_input";
                case ME_OUTPUT_HATCH -> "modular/hatch_me_output";
                case ME_PATTERN_HATCH -> "modular/hatch_me_pattern";
            };
            Location hLoc = new Location(world, h.x() + 0.5, h.y() + 0.5, h.z() + 0.5);
            shellOut.add(spawnHiddenShellItem(world, hLoc, buildModelItem(hModel),
                    new Vector3f(1.010f, 1.010f, 1.010f), new Quaternionf()));
        }
    }

    private ItemDisplay spawnHiddenShellItem(
            World world,
            Location loc,
            ItemStack item,
            Vector3f scale,
            Quaternionf rotation
    ) {
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setItemStack(item);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setViewRange(0.95f);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(0f, 0f, 0f), rotation, scale, new Quaternionf()));
            d.getPersistentDataContainer().set(tagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private static ItemStack buildModelItem(String modelPath) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static Quaternionf facingYawQuaternion(MachineFacing f) {
        float rad = switch (f) {
            case SOUTH -> 0f;
            case NORTH -> (float) Math.PI;
            case EAST -> (float) (Math.PI * 0.5);
            case WEST -> (float) (-Math.PI * 0.5);
        };
        return new Quaternionf(new AxisAngle4f(rad, 0f, 1f, 0f));
    }

    private static String resolveStatusModelPath(ModularMachineRecord rec) {
        if (rec.status() == MachineStatus.RUNNING
                && ((rec.machineType() == MachineType.BLAST_FURNACE && rec.isActiveLavaBoosted())
                || (rec.machineType() == MachineType.HYDROPONIC_GREENHOUSE && rec.isActiveBoneMealBoosted()))) {
            return "modular/status_boost";
        }
        return switch (rec.status()) {
            case RUNNING -> "modular/status_running";
            case NO_POWER, OUTPUT_FULL, MISSING_FLUID, INVALID_STRUCTURE, HATCH_CONFLICT -> "modular/status_error";
            default -> "modular/status_idle";
        };
    }

    private static String buildHatchLayoutHash(List<ModularHatchRecord> hatches, boolean shellEnabled) {
        if (!shellEnabled) return "OFF";
        StringBuilder sb = new StringBuilder("ON:");
        for (ModularHatchRecord h : hatches) {
            sb.append(h.blockKey()).append('=').append(h.kind().ordinal()).append(';');
        }
        return sb.toString();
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
