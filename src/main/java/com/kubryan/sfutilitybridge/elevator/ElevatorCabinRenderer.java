package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewaySlimefunRegistry;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.DoorFacing;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorState;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平滑實體電梯 3D 雙端渲染、對應風格 3D 帶窗雙開滑門（精準適配 3×3 與 2×2）、
 * 動態旋轉頂部捲揚滾筒、井道雙側金屬導軌、壁掛數位樓層螢幕與主題環境粒子管理器。
 */
public final class ElevatorCabinRenderer {

    /** 1 model unit = 0.10 格（模型寬 26 units = 2.60 格、高 30 units = 3.00 格） */
    private static final float MODEL_SCALE_3X3_XZ = 1.6f;
    private static final float MODEL_SCALE_3X3_Y = 1.6f;
    /** 2×2 緊湊型等比縮放至 1.70 × 2.80 × 1.70 格 */
    private static final float MODEL_SCALE_2X2_XZ = 1.6f * (1.7f / 2.6f);
    private static final float MODEL_SCALE_2X2_Y = 1.6f * (2.8f / 3.0f);
    private static final double FLOOR_THICKNESS = 0.16;

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final NamespacedKey seatShaftKey;
    private final NamespacedKey anchorShaftKey;

    private final Map<UUID, ShaftVisual> visuals = new ConcurrentHashMap<>();
    private volatile @Nullable java.util.function.Consumer<UUID> onBeforeProgrammaticEject;
    private volatile @Nullable java.util.function.Consumer<UUID> onAfterProgrammaticEject;

    public ElevatorCabinRenderer(
            SFUtilityBridge plugin,
            NamespacedKey entityTagKey,
            NamespacedKey seatShaftKey,
            NamespacedKey anchorShaftKey
    ) {
        this.plugin = plugin;
        this.entityTagKey = entityTagKey;
        this.seatShaftKey = seatShaftKey;
        this.anchorShaftKey = anchorShaftKey;
    }

    public void setProgrammaticEjectHooks(
            @Nullable java.util.function.Consumer<UUID> before,
            @Nullable java.util.function.Consumer<UUID> after
    ) {
        this.onBeforeProgrammaticEject = before;
        this.onAfterProgrammaticEject = after;
    }

    /** 單組雙開滑門（同時持有一組 Java 3D 帶窗門片 ItemDisplay 與一組基岩／無包降級 BlockDisplay） */
    private record DualDoorPair(
            @Nullable ItemDisplay modelLeft,
            @Nullable ItemDisplay modelRight,
            BlockDisplay fallbackLeft,
            BlockDisplay fallbackRight,
            DoorFacing facing
    ) {
        boolean isValid() {
            if (fallbackLeft == null || !fallbackLeft.isValid() || fallbackLeft.isDead()) return false;
            if (fallbackRight == null || !fallbackRight.isValid() || fallbackRight.isDead()) return false;
            if (modelLeft != null && (!modelLeft.isValid() || modelLeft.isDead())) return false;
            if (modelRight != null && (!modelRight.isValid() || modelRight.isDead())) return false;
            return true;
        }

        void teleport(Location loc) {
            if (modelLeft != null && modelLeft.isValid()) modelLeft.teleport(loc);
            if (modelRight != null && modelRight.isValid()) modelRight.teleport(loc);
            if (fallbackLeft != null && fallbackLeft.isValid()) fallbackLeft.teleport(loc);
            if (fallbackRight != null && fallbackRight.isValid()) fallbackRight.teleport(loc);
        }

        void remove() {
            if (modelLeft != null && modelLeft.isValid()) modelLeft.remove();
            if (modelRight != null && modelRight.isValid()) modelRight.remove();
            if (fallbackLeft != null && fallbackLeft.isValid()) fallbackLeft.remove();
            if (fallbackRight != null && fallbackRight.isValid()) fallbackRight.remove();
        }
    }

    /** 依 3×3 與 2×2 井道規格精確計算門洞寬高與內外門法向距離 */
    private record DoorMetrics(
            float openingHalfSpan,
            float doorHeight,
            float doorBottomY,
            float innerNormalOffset,
            float outerNormalOffset
    ) {
        static DoorMetrics of(ShaftSize size) {
            if (size == ShaftSize.COMPACT_2X2) {
                // 2×2 門洞：寬 1.44 格 (half=0.72)、高 2.33 格，嚴防門片展開穿出 2×2 井道牆！
                return new DoorMetrics(0.72f, 2.33f, (float) FLOOR_THICKNESS, 0.77f, 0.98f);
            }
            // 3×3 門洞：寬 2.20 格 (half=1.10)、高 2.50 格，緊密貼合 3D 門柱與拱頂門眉
            return new DoorMetrics(1.10f, 2.50f, (float) FLOOR_THICKNESS, 1.19f, 1.45f);
        }
    }

    private static final class ShaftVisual {
        final CabinTheme theme;
        final ShaftSize shaftSize;
        final int offsetX;
        final int offsetZ;
        final DoorFacing innerDoorFacing;
        final int floorCountSnapshot;

        final List<BlockDisplay> shellParts = new ArrayList<>();
        final List<BlockDisplay> guideRails = new ArrayList<>();
        @Nullable ItemDisplay modelDisplay;
        @Nullable ItemDisplay pulleyBlockSkin;
        @Nullable ItemDisplay pulleyDrumModel;
        @Nullable BlockDisplay pulleyDrumFallback;
        @Nullable BlockDisplay cableDisplay;
        @Nullable BlockDisplay statusLampDisplay;
        @Nullable TextDisplay indicatorDisplay;
        @Nullable Interaction cabinAnchor;
        @Nullable DualDoorPair innerDoors;
        final Map<UUID, DualDoorPair> outerFloorDoors = new HashMap<>();
        final Map<UUID, ItemDisplay> panelBlockSkins = new HashMap<>();
        final Map<UUID, TextDisplay> floorWallIndicators = new HashMap<>();
        final List<ArmorStand> seats = new ArrayList<>();

        String lastIndicatorText = "";
        Material lastStatusLampMat = null;
        double lastInnerDoorOpen = -1.0;
        final Map<UUID, Double> lastOuterDoorOpen = new HashMap<>();
        final Map<UUID, String> lastWallText = new HashMap<>();

        ShaftVisual(CabinTheme theme, ShaftSize shaftSize, int offsetX, int offsetZ, DoorFacing innerDoorFacing, int floorCount) {
            this.theme = theme;
            this.shaftSize = shaftSize;
            this.offsetX = offsetX;
            this.offsetZ = offsetZ;
            this.innerDoorFacing = innerDoorFacing;
            this.floorCountSnapshot = floorCount;
        }

        boolean isValid() {
            if (shellParts.isEmpty()) return false;
            if (cableDisplay == null || !cableDisplay.isValid() || cableDisplay.isDead()) return false;
            if (innerDoors == null || !innerDoors.isValid()) return false;
            for (BlockDisplay bd : shellParts) {
                if (bd == null || !bd.isValid() || bd.isDead()) return false;
            }
            for (DualDoorPair dp : outerFloorDoors.values()) {
                if (!dp.isValid()) return false;
            }
            return true;
        }

        void removeSeats() {
            for (ArmorStand as : seats) {
                if (as != null && as.isValid()) {
                    as.eject();
                    as.remove();
                }
            }
            seats.clear();
        }

        void removeAll() {
            removeSeats();
            if (modelDisplay != null && modelDisplay.isValid()) modelDisplay.remove();
            modelDisplay = null;
            if (pulleyBlockSkin != null && pulleyBlockSkin.isValid()) pulleyBlockSkin.remove();
            pulleyBlockSkin = null;
            if (pulleyDrumModel != null && pulleyDrumModel.isValid()) pulleyDrumModel.remove();
            pulleyDrumModel = null;
            if (pulleyDrumFallback != null && pulleyDrumFallback.isValid()) pulleyDrumFallback.remove();
            pulleyDrumFallback = null;
            if (cableDisplay != null && cableDisplay.isValid()) cableDisplay.remove();
            cableDisplay = null;
            if (statusLampDisplay != null && statusLampDisplay.isValid()) statusLampDisplay.remove();
            statusLampDisplay = null;
            if (indicatorDisplay != null && indicatorDisplay.isValid()) indicatorDisplay.remove();
            indicatorDisplay = null;
            if (cabinAnchor != null && cabinAnchor.isValid()) cabinAnchor.remove();
            cabinAnchor = null;
            if (innerDoors != null) innerDoors.remove();
            innerDoors = null;
            for (BlockDisplay bd : shellParts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            shellParts.clear();
            for (BlockDisplay rail : guideRails) {
                if (rail != null && rail.isValid()) rail.remove();
            }
            guideRails.clear();
            for (DualDoorPair dp : outerFloorDoors.values()) {
                dp.remove();
            }
            outerFloorDoors.clear();
            for (ItemDisplay ps : panelBlockSkins.values()) {
                if (ps != null && ps.isValid()) ps.remove();
            }
            panelBlockSkins.clear();
            for (TextDisplay td : floorWallIndicators.values()) {
                if (td != null && td.isValid()) td.remove();
            }
            floorWallIndicators.clear();
        }
    }

    // ==================== 渲染同步、移動、動態滾筒與主題特效 ====================

    public void updateVisual(ElevatorShaft shaft, boolean forceRebuild) {
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null) return;
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        int chunkX = ((int) Math.floor(cx)) >> 4;
        int chunkZ = ((int) Math.floor(cz)) >> 4;
        if (!world.isChunkLoaded(chunkX, chunkZ)) {
            if (shaft.runtime().riderUuids().isEmpty()) {
                despawn(shaft.shaftId());
            }
            return;
        }

        ShaftVisual vis = visuals.get(shaft.shaftId());
        DoorFacing desiredFacing = shaft.runtime().activeDoorFacing();
        boolean needRebuild = forceRebuild
                || vis == null
                || !vis.isValid()
                || vis.theme != shaft.theme()
                || vis.shaftSize != shaft.shaftSize()
                || vis.offsetX != shaft.shaftOffsetX()
                || vis.offsetZ != shaft.shaftOffsetZ()
                || vis.innerDoorFacing != desiredFacing
                || vis.floorCountSnapshot != shaft.floors().size();

        if (needRebuild) {
            List<Player> carried = collectSeatedPlayers(vis);
            for (Player p : carried) {
                if (onBeforeProgrammaticEject != null) onBeforeProgrammaticEject.accept(p.getUniqueId());
            }
            try {
                if (vis != null) vis.removeAll();
                vis = spawnShaftVisual(world, shaft, cx, cz);
                visuals.put(shaft.shaftId(), vis);
                if (!carried.isEmpty()) {
                    ensureSeatsSpawnedInternal(world, shaft, vis, cx, cz);
                    for (Player p : carried) {
                        seatPlayerInternal(vis, p);
                    }
                }
            } finally {
                for (Player p : carried) {
                    if (onAfterProgrammaticEject != null) onAfterProgrammaticEject.accept(p.getUniqueId());
                }
            }
        } else {
            moveCabinDisplays(world, shaft, vis, cx, cz);
        }

        updateDoorsAndIndicators(shaft, vis, false);
    }

    /** 頂部捲揚機 3D 黃銅滾筒隨運行方向與 2× 超頻即時平滑旋轉 */
    public void spinPulleyDrum(ElevatorShaft shaft, boolean movingUp, boolean overclocked) {
        ShaftVisual vis = visuals.get(shaft.shaftId());
        if (vis == null) return;
        float step = (overclocked ? 0.80f : 0.40f) * (movingUp ? 1.0f : -1.0f);
        float nextAngle = (shaft.runtime().drumAngleRad() + step) % (float) (Math.PI * 2.0);
        shaft.runtime().setDrumAngleRad(nextAngle);

        float drumScale = (shaft.shaftSize() == ShaftSize.COMPACT_2X2) ? 0.82f : 1.12f;
        Quaternionf rot = new Quaternionf().rotateX(nextAngle);

        if (vis.pulleyDrumModel != null && vis.pulleyDrumModel.isValid()) {
            vis.pulleyDrumModel.setInterpolationDelay(0);
            vis.pulleyDrumModel.setInterpolationDuration(2);
            vis.pulleyDrumModel.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    rot,
                    new Vector3f(drumScale, drumScale, drumScale),
                    new Quaternionf()
            ));
        }
        if (vis.pulleyDrumFallback != null && vis.pulleyDrumFallback.isValid()) {
            float fbW = drumScale * 0.72f;
            float fbD = drumScale * 0.42f;
            vis.pulleyDrumFallback.setInterpolationDelay(0);
            vis.pulleyDrumFallback.setInterpolationDuration(2);
            vis.pulleyDrumFallback.setTransformation(new Transformation(
                    new Vector3f(-fbW / 2f, -fbD / 2f, -fbD / 2f),
                    rot,
                    new Vector3f(fbW, fbD, fbD),
                    new Quaternionf()
            ));
        }
    }

    /** 運行期間之主題氛圍粒子與頂部 2× 超頻電弧特效（每 4 ticks 節流呼叫） */
    public void spawnRideEffects(ElevatorShaft shaft) {
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null) return;
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        double cabinY = shaft.runtime().currentY();
        double spread = (shaft.shaftSize() == ShaftSize.COMPACT_2X2) ? 0.55 : 0.95;

        switch (shaft.theme()) {
            case WALNUT_BRASS -> world.spawnParticle(
                    Particle.WAX_ON, cx, cabinY + 2.2, cz, 2, spread * 0.6, 0.3, spread * 0.6, 0.01);
            case PANORAMA_GLASS -> world.spawnParticle(
                    Particle.END_ROD, cx, cabinY + 1.2, cz, 2, spread, 0.7, spread, 0.01);
            case COPPER_FREIGHT -> world.spawnParticle(
                    Particle.CLOUD, cx, cabinY + 0.3, cz, 1, spread * 0.7, 0.15, spread * 0.7, 0.008);
        }

        // 2× 電力超頻：捲揚機滾筒周圍冒出通量青藍電弧火花
        if (shaft.runtime().tripOverclocked()) {
            world.spawnParticle(Particle.ELECTRIC_SPARK, cx, shaft.pulleyY() - 0.35, cz, 3, 0.45, 0.25, 0.45, 0.02);
        }
    }

    /** 每 tick 精細推進乘客座位（確保 Java 與 Geyser 基岩版絲滑不抖動） */
    @SuppressWarnings("removal")
    public void tickSeats(ElevatorShaft shaft) {
        ShaftVisual vis = visuals.get(shaft.shaftId());
        if (vis == null || vis.seats.isEmpty()) return;
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null) return;
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        double seatY = shaft.runtime().currentY() + FLOOR_THICKNESS;
        double[][] offsets = ElevatorMotionMath.seatOffsets(shaft.shaftSize());
        float yaw = shaft.runtime().activeDoorFacing().yawDeg();
        int count = Math.min(vis.seats.size(), offsets.length);
        for (int i = 0; i < count; i++) {
            ArmorStand seat = vis.seats.get(i);
            if (seat != null && seat.isValid()) {
                Location target = new Location(world, cx + offsets[i][0], seatY, cz + offsets[i][1], yaw, 0f);
                seat.teleport(target, TeleportFlag.EntityState.RETAIN_PASSENGERS);
            }
        }
    }

    public void syncDoorAnimation(ElevatorShaft shaft, boolean smoothTransition) {
        ShaftVisual vis = visuals.get(shaft.shaftId());
        if (vis == null || !vis.isValid()) return;
        updateDoorsAndIndicators(shaft, vis, smoothTransition);
    }

    public void refreshAllIndicators(ElevatorShaft shaft) {
        ShaftVisual vis = visuals.get(shaft.shaftId());
        if (vis == null || !vis.isValid()) return;
        updateIndicatorsOnly(shaft, vis);
    }

    public boolean seatPlayer(ElevatorShaft shaft, Player player) {
        updateVisual(shaft, false);
        ShaftVisual vis = visuals.get(shaft.shaftId());
        World world = Bukkit.getWorld(shaft.worldName());
        if (vis == null || world == null) return false;
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        ensureSeatsSpawnedInternal(world, shaft, vis, cx, cz);
        return seatPlayerInternal(vis, player);
    }

    public void ejectPlayer(UUID shaftId, Player player) {
        ShaftVisual vis = visuals.get(shaftId);
        if (vis == null) return;
        if (onBeforeProgrammaticEject != null) onBeforeProgrammaticEject.accept(player.getUniqueId());
        try {
            for (ArmorStand seat : vis.seats) {
                if (seat != null && seat.isValid() && seat.getPassengers().contains(player)) {
                    seat.removePassenger(player);
                }
            }
        } finally {
            if (onAfterProgrammaticEject != null) onAfterProgrammaticEject.accept(player.getUniqueId());
        }
    }

    public void clearSeats(UUID shaftId) {
        ShaftVisual vis = visuals.get(shaftId);
        if (vis == null || vis.seats.isEmpty()) return;
        List<Player> seated = collectSeatedPlayers(vis);
        for (Player p : seated) {
            if (onBeforeProgrammaticEject != null) onBeforeProgrammaticEject.accept(p.getUniqueId());
        }
        try {
            vis.removeSeats();
        } finally {
            for (Player p : seated) {
                if (onAfterProgrammaticEject != null) onAfterProgrammaticEject.accept(p.getUniqueId());
            }
        }
    }

    public boolean isElevatorEntity(@Nullable Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE);
    }

    public @Nullable UUID getSeatShaftId(@Nullable Entity entity) {
        if (!(entity instanceof ArmorStand)) return null;
        return parseUuid(entity.getPersistentDataContainer().get(seatShaftKey, PersistentDataType.STRING));
    }

    public @Nullable UUID getAnchorShaftId(@Nullable Entity entity) {
        if (entity == null) return null;
        return parseUuid(entity.getPersistentDataContainer().get(anchorShaftKey, PersistentDataType.STRING));
    }

    public boolean isVisualActive(UUID shaftId) {
        ShaftVisual vis = visuals.get(shaftId);
        return vis != null && vis.isValid();
    }

    public void despawn(UUID shaftId) {
        ShaftVisual vis = visuals.remove(shaftId);
        if (vis != null) {
            List<Player> seated = collectSeatedPlayers(vis);
            for (Player p : seated) {
                if (onBeforeProgrammaticEject != null) onBeforeProgrammaticEject.accept(p.getUniqueId());
            }
            try {
                vis.removeAll();
            } finally {
                for (Player p : seated) {
                    if (onAfterProgrammaticEject != null) onAfterProgrammaticEject.accept(p.getUniqueId());
                }
            }
        }
    }

    public void despawnAll() {
        for (UUID id : new ArrayList<>(visuals.keySet())) {
            despawn(id);
        }
    }

    public void syncVisibilityForPlayer(@Nullable Player player) {
        if (player == null || !player.isOnline()) return;
        for (ShaftVisual vis : visuals.values()) {
            if (vis != null && vis.isValid()) {
                syncShaftVisibility(player, vis);
            }
        }
    }

    // ==================== 實體建構 ====================

    private ShaftVisual spawnShaftVisual(World world, ElevatorShaft shaft, double cx, double cz) {
        CabinTheme theme = shaft.theme();
        ShaftSize size = shaft.shaftSize();
        DoorFacing doorFacing = shaft.runtime().activeDoorFacing();
        double cabinY = shaft.runtime().currentY();

        ShaftVisual vis = new ShaftVisual(theme, size, shaft.shaftOffsetX(), shaft.shaftOffsetZ(),
                doorFacing, shaft.floors().size());
        Location anchor = new Location(world, cx, cabinY, cz, 0f, 0f);

        float w = (float) size.cabinWidth();
        float hw = w / 2.0f;
        float h = (float) size.cabinHeight();

        // 1. Java 3D 單實體高精細轎廂（已載入 pack-v15 玩家顯示，基岩與無包自動降級 BlockDisplay）
        vis.modelDisplay = spawnCabinModelDisplay(world, cx, cabinY + h / 2.0, cz, doorFacing.yawDeg(), theme.modelPath(), size);

        // 1B. 頂部捲揚機方塊 3D 貼皮外殼（對已載包 Java 玩家覆蓋立體捲揚機模型，基岩自然顯示底層方塊）
        Location pulleySkinLoc = new Location(world, shaft.pulleyX() + 0.5, shaft.pulleyY() + 0.5, shaft.pulleyZ() + 0.5, 0f, 0f);
        vis.pulleyBlockSkin = spawnRawModelDisplay(world, pulleySkinLoc, ElevatorModels.MODEL_PULLEY, 2.02f, 2.02f, 2.02f, 1.4f);

        // 2. 基岩／無包降級複合 BlockDisplay 外殼
        Material floorMat = resolveMaterial(theme.floorMaterialKey(), Material.DARK_OAK_PLANKS);
        Material roofMat = resolveMaterial(theme.roofMaterialKey(), Material.DARK_OAK_SLAB);
        Material pillarMat = resolveMaterial(theme.pillarMaterialKey(), Material.STRIPPED_DARK_OAK_LOG);
        Material trimMat = resolveMaterial(theme.trimMaterialKey(), Material.GOLD_BLOCK);
        Material wallMat = resolveMaterial(theme.wallMaterialKey(), Material.GLASS);
        Material doorMat = resolveMaterial(theme.doorMaterialKey(), Material.DARK_OAK_PLANKS);
        Material lampMat = resolveMaterial(theme.lampMaterialKey(), Material.LANTERN);

        vis.shellParts.add(spawnCabinPart(world, anchor, floorMat, -hw, 0.0f, -hw, w, (float) FLOOR_THICKNESS, w));
        vis.shellParts.add(spawnCabinPart(world, anchor, roofMat, -hw, h - 0.16f, -hw, w, 0.16f, w));
        vis.shellParts.add(spawnCabinPart(world, anchor, trimMat, -hw - 0.02f, 0.14f, -hw - 0.02f, w + 0.04f, 0.07f, w + 0.04f));
        vis.shellParts.add(spawnCabinPart(world, anchor, trimMat, -hw - 0.02f, h - 0.22f, -hw - 0.02f, w + 0.04f, 0.07f, w + 0.04f));

        float pThick = 0.16f;
        float pHeight = h - 0.32f;
        float[] px = {-hw, hw - pThick};
        float[] pz = {-hw, hw - pThick};
        for (float x : px) {
            for (float z : pz) {
                vis.shellParts.add(spawnCabinPart(world, anchor, pillarMat, x, 0.16f, z, pThick, pHeight, pThick));
            }
        }

        float wallT = 0.07f;
        float innerSpan = w - 2 * pThick;
        float wallH = h - 0.42f;
        for (DoorFacing side : DoorFacing.values()) {
            if (side == doorFacing) continue;
            switch (side) {
                case NORTH -> vis.shellParts.add(spawnCabinPart(world, anchor, wallMat, -hw + pThick, 0.21f, -hw + 0.03f, innerSpan, wallH, wallT));
                case SOUTH -> vis.shellParts.add(spawnCabinPart(world, anchor, wallMat, -hw + pThick, 0.21f, hw - 0.03f - wallT, innerSpan, wallH, wallT));
                case WEST -> vis.shellParts.add(spawnCabinPart(world, anchor, wallMat, -hw + 0.03f, 0.21f, -hw + pThick, wallT, wallH, innerSpan));
                case EAST -> vis.shellParts.add(spawnCabinPart(world, anchor, wallMat, hw - 0.03f - wallT, 0.21f, -hw + pThick, wallT, wallH, innerSpan));
            }
        }
        vis.shellParts.add(spawnCabinPart(world, anchor, lampMat, -0.22f, h - 0.42f, -0.22f, 0.44f, 0.26f, 0.44f));

        // 3. 轎廂 3D 帶窗雙開滑動內門（Java 3D 門片＋基岩 BlockDisplay 雙軌並存，精準適配 3×3／2×2）
        vis.innerDoors = spawnDualDoorPair(world, anchor, theme, doorMat, doorFacing);

        // 4. 頂部動態旋轉 3D 捲揚滾筒（掛於捲揚機下方，運行時即時正反轉！）
        Location drumLoc = new Location(world, cx, shaft.pulleyY() - 0.35, cz, 0f, 0f);
        float drumScale = (size == ShaftSize.COMPACT_2X2) ? 0.82f : 1.12f;
        vis.pulleyDrumModel = spawnRawModelDisplay(world, drumLoc, ElevatorModels.MODEL_PULLEY_DRUM, drumScale, drumScale, drumScale, 1.4f);
        float fbW = drumScale * 0.72f;
        float fbD = drumScale * 0.42f;
        vis.pulleyDrumFallback = world.spawn(drumLoc, BlockDisplay.class, d -> {
            d.setBlock(Material.RAW_GOLD_BLOCK.createBlockData());
            d.setTransformation(new Transformation(
                    new Vector3f(-fbW / 2f, -fbD / 2f, -fbD / 2f),
                    new Quaternionf(),
                    new Vector3f(fbW, fbD, fbD),
                    new Quaternionf()
            ));
            d.setInterpolationDuration(2);
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setViewRange(1.4f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });

        // 5. 頂部動態伸縮鋼索（從捲揚滾筒中心直連轎廂頂部掛座）
        Material cableMat = CablewaySlimefunRegistry.chainMaterial();
        double cableTopY = shaft.pulleyY() - 0.35;
        double cabinTopY = cabinY + h;
        float cableLen = (float) Math.max(0.08, cableTopY - cabinTopY);
        vis.cableDisplay = world.spawn(new Location(world, cx, cabinTopY, cz), BlockDisplay.class, d -> {
            d.setBlock(cableMat.createBlockData());
            d.setTransformation(new Transformation(
                    new Vector3f(-0.08f, 0f, -0.08f),
                    new Quaternionf(),
                    new Vector3f(0.16f, cableLen, 0.16f),
                    new Quaternionf()
            ));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setViewRange(1.4f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });

        // 6. 井道雙側金屬垂直導軌（自動避開主要開門方向，建築級機械質感）
        spawnShaftGuideRails(world, shaft, vis, cx, cz, hw, doorFacing);

        // 7. 門楣狀態指示燈條（綠＝開門待機／黃＝登車關門／青＝運行超頻）
        vis.statusLampDisplay = spawnStatusLamp(world, cx, cabinY, cz, h, hw, doorFacing);

        // 8. 轎廂門楣數位樓層指示牌
        Location indicatorLoc = computeIndicatorLocation(world, cx, cabinY, cz, h, hw, doorFacing);
        vis.indicatorDisplay = spawnDigitalDisplay(world, indicatorLoc, 0.78f);

        // 9. 轎廂內部互動錨點
        Location interactLoc = new Location(world, cx, cabinY + 0.2, cz);
        String shaftIdStr = shaft.shaftId().toString();
        vis.cabinAnchor = world.spawn(interactLoc, Interaction.class, ia -> {
            ia.setInteractionWidth(size == ShaftSize.STANDARD_3X3 ? 1.5f : 1.0f);
            ia.setInteractionHeight(2.0f);
            ia.setResponsive(true);
            ia.setPersistent(false);
            ia.setInvulnerable(true);
            ia.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
            ia.getPersistentDataContainer().set(anchorShaftKey, PersistentDataType.STRING, shaftIdStr);
        });

        // 10. 各樓層井道口同步 3D 帶窗外門＋樓層面板 3D 立體貼皮＋壁面發光數位樓層顯示器
        for (ElevatorFloor floor : shaft.floors()) {
            Location floorAnchor = new Location(world, cx, floor.floorY(), cz, 0f, 0f);
            vis.outerFloorDoors.put(floor.floorId(),
                    spawnDualDoorPair(world, floorAnchor, theme, doorMat, floor.doorFacing()));

            DoorFacing pf = floor.doorFacing();
            Location panelSkinLoc = new Location(
                    world,
                    floor.panelX() + 0.5 + pf.dirX() * 0.34,
                    floor.panelY() + 0.5,
                    floor.panelZ() + 0.5 + pf.dirZ() * 0.34,
                    pf.yawDeg(),
                    0f
            );
            vis.panelBlockSkins.put(floor.floorId(),
                    spawnRawModelDisplay(world, panelSkinLoc, ElevatorModels.MODEL_CALL_PANEL, 1.38f, 1.38f, 1.38f, 1.15f));

            Location wallLedLoc = new Location(world, floor.panelX() + 0.5, floor.panelY() + 1.12, floor.panelZ() + 0.5);
            vis.floorWallIndicators.put(floor.floorId(), spawnDigitalDisplay(world, wallLedLoc, 0.68f));
        }

        for (Player p : world.getPlayers()) {
            syncShaftVisibility(p, vis);
        }

        return vis;
    }

    private void spawnShaftGuideRails(
            World world, ElevatorShaft shaft, ShaftVisual vis, double cx, double cz, float hw, DoorFacing primaryFacing
    ) {
        int lowestY = shaft.pulleyY() - 8;
        for (ElevatorFloor f : shaft.floors()) {
            lowestY = Math.min(lowestY, f.floorY());
        }
        float railH = Math.max(2.0f, (float) (shaft.pulleyY() - lowestY));
        Material railMat = (shaft.theme() == CabinTheme.COPPER_FREIGHT) ? Material.WAXED_CUT_COPPER : Material.IRON_BLOCK;
        double railOffset = hw + 0.08;
        // 放置於與主要開門方向垂直的左右兩側，絕不擋住出入口
        double sx = primaryFacing.slideX();
        double sz = primaryFacing.slideZ();
        for (double sign : new double[]{-1.0, 1.0}) {
            Location railLoc = new Location(world, cx + sx * sign * railOffset, lowestY, cz + sz * sign * railOffset);
            BlockDisplay rail = world.spawn(railLoc, BlockDisplay.class, d -> {
                d.setBlock(railMat.createBlockData());
                d.setTransformation(new Transformation(
                        new Vector3f(-0.045f, 0f, -0.045f),
                        new Quaternionf(),
                        new Vector3f(0.09f, railH, 0.09f),
                        new Quaternionf()
                ));
                d.setPersistent(false);
                d.setInvulnerable(true);
                d.setViewRange(1.2f);
                d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
            });
            vis.guideRails.add(rail);
        }
    }

    private BlockDisplay spawnStatusLamp(
            World world, double cx, double cabinY, double cz, float h, float hw, DoorFacing facing
    ) {
        Location loc = computeStatusLampLocation(world, cx, cabinY, cz, h, hw, facing);
        boolean ns = (facing == DoorFacing.NORTH || facing == DoorFacing.SOUTH);
        float sx = ns ? 0.52f : 0.08f;
        float sz = ns ? 0.08f : 0.52f;
        return world.spawn(loc, BlockDisplay.class, d -> {
            d.setBlock(Material.EMERALD_BLOCK.createBlockData());
            d.setTransformation(new Transformation(
                    new Vector3f(-sx / 2f, 0f, -sz / 2f),
                    new Quaternionf(),
                    new Vector3f(sx, 0.09f, sz),
                    new Quaternionf()
            ));
            d.setTeleportDuration(2);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setViewRange(1.1f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private TextDisplay spawnDigitalDisplay(World world, Location loc, float scale) {
        return world.spawn(loc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setInvulnerable(true);
            td.setBillboard(Display.Billboard.CENTER);
            td.setTeleportDuration(2);
            td.setBackgroundColor(Color.fromARGB(185, 14, 18, 26));
            td.setViewRange(0.95f);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(scale, scale, scale),
                    new Quaternionf()
            ));
            td.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private DualDoorPair spawnDualDoorPair(
            World world, Location anchor, CabinTheme theme, Material fallbackMat, DoorFacing facing
    ) {
        ItemDisplay mLeft = spawnRawModelDisplay(world, anchor, theme.doorModelPath(), 1f, 1f, 1f, 1.25f);
        ItemDisplay mRight = spawnRawModelDisplay(world, anchor, theme.doorModelPath(), 1f, 1f, 1f, 1.25f);
        BlockDisplay fbLeft = spawnFallbackDoorLeaf(world, anchor, fallbackMat);
        BlockDisplay fbRight = spawnFallbackDoorLeaf(world, anchor, fallbackMat);
        return new DualDoorPair(mLeft, mRight, fbLeft, fbRight, facing);
    }

    private void moveCabinDisplays(World world, ElevatorShaft shaft, ShaftVisual vis, double cx, double cz) {
        double cabinY = shaft.runtime().currentY();
        float h = (float) shaft.shaftSize().cabinHeight();
        float hw = (float) (shaft.shaftSize().cabinWidth() / 2.0);
        DoorFacing facing = shaft.runtime().activeDoorFacing();
        Location anchor = new Location(world, cx, cabinY, cz, 0f, 0f);

        for (BlockDisplay part : vis.shellParts) {
            if (part != null && part.isValid()) part.teleport(anchor);
        }
        if (vis.innerDoors != null) {
            vis.innerDoors.teleport(anchor);
        }
        if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
            vis.modelDisplay.teleport(new Location(world, cx, cabinY + h / 2.0, cz, facing.yawDeg(), 0f));
        }
        if (vis.cableDisplay != null && vis.cableDisplay.isValid()) {
            double cabinTopY = cabinY + h;
            double cableTopY = shaft.pulleyY() - 0.35;
            float cableLen = (float) Math.max(0.08, cableTopY - cabinTopY);
            vis.cableDisplay.teleport(new Location(world, cx, cabinTopY, cz));
            vis.cableDisplay.setInterpolationDelay(0);
            vis.cableDisplay.setInterpolationDuration(2);
            vis.cableDisplay.setTransformation(new Transformation(
                    new Vector3f(-0.08f, 0f, -0.08f),
                    new Quaternionf(),
                    new Vector3f(0.16f, cableLen, 0.16f),
                    new Quaternionf()
            ));
        }
        if (vis.statusLampDisplay != null && vis.statusLampDisplay.isValid()) {
            vis.statusLampDisplay.teleport(computeStatusLampLocation(world, cx, cabinY, cz, h, hw, facing));
        }
        if (vis.indicatorDisplay != null && vis.indicatorDisplay.isValid()) {
            vis.indicatorDisplay.teleport(computeIndicatorLocation(world, cx, cabinY, cz, h, hw, facing));
        }
        if (vis.cabinAnchor != null && vis.cabinAnchor.isValid()) {
            vis.cabinAnchor.teleport(new Location(world, cx, cabinY + 0.2, cz));
        }
    }

    private void updateDoorsAndIndicators(ElevatorShaft shaft, ShaftVisual vis, boolean smoothTransition) {
        double innerOpen = shaft.runtime().doorOpenProgress();
        int interpTicks = smoothTransition ? 8 : 2;
        DoorMetrics metrics = DoorMetrics.of(shaft.shaftSize());

        // 1. 更新轎廂內滑門（3D 帶窗門片＋基岩降級門片同步）
        if (vis.innerDoors != null && Math.abs(innerOpen - vis.lastInnerDoorOpen) > 0.005) {
            applyDualSlidingDoorPair(vis.innerDoors, metrics, true, innerOpen, interpTicks);
            vis.lastInnerDoorOpen = innerOpen;
        }

        // 2. 更新各樓層井道口外滑門（僅在轎廂停靠於該層且非運行時開啟）
        UUID openFloorId = (shaft.runtime().state() != ElevatorState.MOVING) ? shaft.currentFloorId() : null;
        for (Map.Entry<UUID, DualDoorPair> e : vis.outerFloorDoors.entrySet()) {
            UUID fid = e.getKey();
            DualDoorPair dp = e.getValue();
            double targetOpen = (fid.equals(openFloorId)) ? innerOpen : 0.0;
            Double prev = vis.lastOuterDoorOpen.get(fid);
            if (prev == null || Math.abs(targetOpen - prev) > 0.005) {
                applyDualSlidingDoorPair(dp, metrics, false, targetOpen, interpTicks);
                vis.lastOuterDoorOpen.put(fid, targetOpen);
            }
        }

        updateIndicatorsOnly(shaft, vis);
    }

    private void updateIndicatorsOnly(ElevatorShaft shaft, ShaftVisual vis) {
        // 門楣狀態燈色（綠＝開門待機／黃＝登車關門／青藍＝運行中或超頻）
        if (vis.statusLampDisplay != null && vis.statusLampDisplay.isValid()) {
            Material lampMat = switch (shaft.runtime().state()) {
                case MOVING -> shaft.runtime().tripOverclocked() ? Material.DIAMOND_BLOCK : Material.SEA_LANTERN;
                case BOARDING, CLOSING_DOOR -> Material.GOLD_BLOCK;
                case OPENING_DOOR, IDLE -> Material.EMERALD_BLOCK;
                case SLEEPING -> Material.GRAY_CONCRETE;
            };
            if (lampMat != vis.lastStatusLampMat) {
                vis.statusLampDisplay.setBlock(lampMat.createBlockData());
                vis.lastStatusLampMat = lampMat;
            }
        }

        // 轎廂門楣數位指示牌
        if (vis.indicatorDisplay != null && vis.indicatorDisplay.isValid()) {
            String text = formatCabinIndicatorText(shaft);
            if (!text.equals(vis.lastIndicatorText)) {
                vis.indicatorDisplay.text(BaseMenu.colorizeItemText(text));
                vis.lastIndicatorText = text;
            }
        }

        // 各樓層壁掛數位樓層螢幕（不開選單就能看到電梯即時動向！）
        for (Map.Entry<UUID, TextDisplay> e : vis.floorWallIndicators.entrySet()) {
            UUID fid = e.getKey();
            TextDisplay td = e.getValue();
            if (td == null || !td.isValid()) continue;
            String wallText = formatWallPanelText(shaft, fid);
            if (!wallText.equals(vis.lastWallText.get(fid))) {
                td.text(BaseMenu.colorizeItemText(wallText));
                vis.lastWallText.put(fid, wallText);
            }
        }
    }

    /**
     * 同時驅動 Java 3D 帶窗門片（ItemDisplay）與基岩降級門片（BlockDisplay），
     * 精準對齊 3×3（寬 2.20×高 2.50）與 2×2（寬 1.44×高 2.33）門洞，且左右門把手皆精準朝向中央接縫！
     */
    private static void applyDualSlidingDoorPair(
            DualDoorPair pair,
            DoorMetrics m,
            boolean isInnerDoor,
            double openProgress,
            int interpTicks
    ) {
        float open = (float) ElevatorMotionMath.smoothstep(openProgress);
        float normalOffset = isInnerDoor ? m.innerNormalOffset() : m.outerNormalOffset();
        float halfSpan = m.openingHalfSpan();
        float doorH = m.doorHeight();
        float doorBottomY = m.doorBottomY();
        float doorCenterY = doorBottomY + doorH / 2.0f;

        // 閉合時每扇寬 halfSpan；開門時優雅滑退收進門框袋（縮至 16% 寬度，絕不突出井道外壁）
        float leafWidth = halfSpan * (1.0f - 0.84f * open);
        float leftMin = -halfSpan;
        float leftCenter = leftMin + leafWidth / 2.0f;
        float rightMin = halfSpan - leafWidth;
        float rightCenter = rightMin + leafWidth / 2.0f;

        // A. Java 3D 帶窗門片（ItemDisplay，單位尺寸 16×16×1.6 = 1×1×0.1 格）
        if (pair.modelLeft != null && pair.modelLeft.isValid() && pair.modelRight != null && pair.modelRight.isValid()) {
            float baseYawRad = (pair.facing == DoorFacing.EAST || pair.facing == DoorFacing.WEST)
                    ? (float) (Math.PI / 2.0) : 0f;
            Quaternionf leftRot = new Quaternionf().rotateY(baseYawRad);
            // 右門片再旋轉 180°，使門把／LED 感應條在左右兩扇門中央接縫完全對稱！
            Quaternionf rightRot = new Quaternionf().rotateY(baseYawRad + (float) Math.PI);

            Vector3f leftTrans = worldDoorCenter(pair.facing, normalOffset, doorCenterY, leftCenter);
            Vector3f rightTrans = worldDoorCenter(pair.facing, normalOffset, doorCenterY, rightCenter);
            Vector3f scale = new Vector3f(leafWidth, doorH, 1.0f);

            pair.modelLeft.setInterpolationDelay(0);
            pair.modelLeft.setInterpolationDuration(interpTicks);
            pair.modelLeft.setTransformation(new Transformation(leftTrans, leftRot, scale, new Quaternionf()));

            pair.modelRight.setInterpolationDelay(0);
            pair.modelRight.setInterpolationDuration(interpTicks);
            pair.modelRight.setTransformation(new Transformation(rightTrans, rightRot, scale, new Quaternionf()));
        }

        // B. 基岩／無包降級門片（BlockDisplay）
        if (pair.fallbackLeft != null && pair.fallbackLeft.isValid()
                && pair.fallbackRight != null && pair.fallbackRight.isValid()) {
            float thick = 0.08f;
            Transformation fbL = buildFallbackDoorTransform(pair.facing, normalOffset - thick / 2f, thick, doorBottomY, doorH, leftMin, leafWidth);
            Transformation fbR = buildFallbackDoorTransform(pair.facing, normalOffset - thick / 2f, thick, doorBottomY, doorH, rightMin, leafWidth);

            pair.fallbackLeft.setInterpolationDelay(0);
            pair.fallbackLeft.setInterpolationDuration(interpTicks);
            pair.fallbackLeft.setTransformation(fbL);

            pair.fallbackRight.setInterpolationDelay(0);
            pair.fallbackRight.setInterpolationDuration(interpTicks);
            pair.fallbackRight.setTransformation(fbR);
        }
    }

    private static Vector3f worldDoorCenter(DoorFacing facing, float normalOffset, float centerY, float alongCenter) {
        return switch (facing) {
            case SOUTH -> new Vector3f(alongCenter, centerY, normalOffset);
            case NORTH -> new Vector3f(alongCenter, centerY, -normalOffset);
            case EAST -> new Vector3f(normalOffset, centerY, alongCenter);
            case WEST -> new Vector3f(-normalOffset, centerY, alongCenter);
        };
    }

    private static Transformation buildFallbackDoorTransform(
            DoorFacing facing, float normalMin, float thick, float doorY, float doorH, float alongMin, float alongSpan
    ) {
        return switch (facing) {
            case SOUTH -> new Transformation(new Vector3f(alongMin, doorY, normalMin), new Quaternionf(), new Vector3f(alongSpan, doorH, thick), new Quaternionf());
            case NORTH -> new Transformation(new Vector3f(alongMin, doorY, -normalMin - thick), new Quaternionf(), new Vector3f(alongSpan, doorH, thick), new Quaternionf());
            case EAST -> new Transformation(new Vector3f(normalMin, doorY, alongMin), new Quaternionf(), new Vector3f(thick, doorH, alongSpan), new Quaternionf());
            case WEST -> new Transformation(new Vector3f(-normalMin - thick, doorY, alongMin), new Quaternionf(), new Vector3f(thick, doorH, alongSpan), new Quaternionf());
        };
    }

    private static Location computeStatusLampLocation(
            World world, double cx, double cabinY, double cz, float h, float hw, DoorFacing facing
    ) {
        double push = hw + 0.08;
        return new Location(world, cx + facing.dirX() * push, cabinY + h - 0.14, cz + facing.dirZ() * push);
    }

    private static Location computeIndicatorLocation(
            World world, double cx, double cabinY, double cz, float h, float hw, DoorFacing facing
    ) {
        double push = hw + 0.18;
        return new Location(world, cx + facing.dirX() * push, cabinY + h + 0.28, cz + facing.dirZ() * push);
    }

    private static String formatCabinIndicatorText(ElevatorShaft shaft) {
        ElevatorFloor passed = shaft.findFloor(shaft.runtime().lastPassedFloorId());
        ElevatorFloor cur = (passed != null) ? passed : shaft.getCurrentFloor();
        String curLabel = (cur != null) ? cur.floorName() : ("Y=" + (int) Math.round(shaft.runtime().currentY()));
        ElevatorState st = shaft.runtime().state();
        if (st == ElevatorState.MOVING) {
            String arrow = (shaft.runtime().tripEndY() >= shaft.runtime().tripStartY()) ? "&b▲ " : "&e▼ ";
            ElevatorFloor target = shaft.findFloor(shaft.runtime().activeTargetFloorId());
            String dest = (target != null) ? target.floorName() : curLabel;
            return arrow + "&f" + curLabel + " &8→ &f" + dest + (shaft.runtime().tripOverclocked() ? " &6⚡" : "");
        }
        if (st == ElevatorState.BOARDING) {
            int sec = Math.max(1, (int) Math.ceil(shaft.runtime().phaseTicksRemaining() / 20.0));
            return "&e⏳ 登車 " + sec + "s &7(" + curLabel + ")";
        }
        if (st == ElevatorState.OPENING_DOOR) return "&a◀▶ &f" + curLabel;
        if (st == ElevatorState.CLOSING_DOOR) return "&6▶◀ &f" + curLabel;
        return "&a● &f" + curLabel;
    }

    private static String formatWallPanelText(ElevatorShaft shaft, UUID panelFloorId) {
        ElevatorFloor thisFloor = shaft.findFloor(panelFloorId);
        String floorTag = (thisFloor != null) ? thisFloor.floorName() : "?";
        ElevatorState st = shaft.runtime().state();
        boolean isHere = panelFloorId.equals(shaft.currentFloorId());

        if (st == ElevatorState.MOVING) {
            ElevatorFloor passed = shaft.findFloor(shaft.runtime().lastPassedFloorId());
            ElevatorFloor nearest = (passed != null) ? passed : shaft.findNearestFloor(shaft.runtime().currentY());
            String nowName = (nearest != null) ? nearest.floorName() : "?";
            String arrow = (shaft.runtime().tripEndY() >= shaft.runtime().tripStartY()) ? "&b▲ " : "&e▼ ";
            String oc = shaft.runtime().tripOverclocked() ? " &6⚡" : "";
            return "&7[" + floorTag + "]\n" + arrow + "&f&l" + nowName + oc;
        }
        if (isHere && st == ElevatorState.BOARDING) {
            int sec = Math.max(1, (int) Math.ceil(shaft.runtime().phaseTicksRemaining() / 20.0));
            return "&7[" + floorTag + "]\n&e⏳ 登車 " + sec + "s";
        }
        if (isHere && st == ElevatorState.OPENING_DOOR) {
            return "&7[" + floorTag + "]\n&a◀▶ 開門中";
        }
        if (isHere && st == ElevatorState.CLOSING_DOOR) {
            return "&7[" + floorTag + "]\n&6▶◀ 關門中";
        }
        ElevatorFloor cur = shaft.getCurrentFloor();
        String curName = (cur != null) ? cur.floorName() : "-";
        return "&7[" + floorTag + "]\n" + (isHere ? "&a● 本層停靠" : "&7● 位於 &f" + curName);
    }

    private void ensureSeatsSpawnedInternal(World world, ElevatorShaft shaft, ShaftVisual vis, double cx, double cz) {
        double[][] offsets = ElevatorMotionMath.seatOffsets(shaft.shaftSize());
        boolean valid = vis.seats.size() == offsets.length;
        if (valid) {
            for (ArmorStand as : vis.seats) {
                if (as == null || !as.isValid() || as.isDead()) {
                    valid = false;
                    break;
                }
            }
        }
        if (valid) return;

        vis.removeSeats();
        double seatY = shaft.runtime().currentY() + FLOOR_THICKNESS;
        float yaw = shaft.runtime().activeDoorFacing().yawDeg();
        String shaftIdStr = shaft.shaftId().toString();
        for (double[] off : offsets) {
            Location seatLoc = new Location(world, cx + off[0], seatY, cz + off[1], yaw, 0f);
            ArmorStand seat = world.spawn(seatLoc, ArmorStand.class, as -> {
                as.setInvisible(true);
                as.setGravity(false);
                as.setInvulnerable(true);
                as.setSilent(true);
                as.setSmall(true);
                as.setBasePlate(false);
                as.setPersistent(false);
                as.setCanPickupItems(false);
                lockAllEquipmentSlots(as);
                as.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
                as.getPersistentDataContainer().set(seatShaftKey, PersistentDataType.STRING, shaftIdStr);
            });
            vis.seats.add(seat);
        }
    }

    private BlockDisplay spawnCabinPart(
            World world, Location anchor, Material mat,
            float lx, float ly, float lz, float sx, float sy, float sz
    ) {
        Transformation tf = new Transformation(new Vector3f(lx, ly, lz), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf());
        return world.spawn(anchor, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setTransformation(tf);
            d.setTeleportDuration(2);
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setViewRange(1.3f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private BlockDisplay spawnFallbackDoorLeaf(World world, Location anchor, Material mat) {
        return world.spawn(anchor, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setTeleportDuration(2);
            d.setInterpolationDuration(8);
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setViewRange(1.25f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private ItemDisplay spawnCabinModelDisplay(
            World world, double x, double y, double z, float yawDeg, String modelPath, ShaftSize size
    ) {
        float scaleXZ = (size == ShaftSize.COMPACT_2X2) ? MODEL_SCALE_2X2_XZ : MODEL_SCALE_3X3_XZ;
        float scaleY = (size == ShaftSize.COMPACT_2X2) ? MODEL_SCALE_2X2_Y : MODEL_SCALE_3X3_Y;
        return spawnRawModelDisplay(world, new Location(world, x, y, z, yawDeg, 0f), modelPath, scaleXZ, scaleY, scaleXZ, 1.35f);
    }

    private ItemDisplay spawnRawModelDisplay(
            World world, Location loc, String modelPath, float sx, float sy, float sz, float viewRange
    ) {
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setItemStack(stack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(new Vector3f(0f, 0f, 0f), new Quaternionf(), new Vector3f(sx, sy, sz), new Quaternionf()));
            d.setTeleportDuration(2);
            d.setInterpolationDuration(2);
            d.setViewRange(viewRange);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private void syncShaftVisibility(Player player, ShaftVisual vis) {
        if (player == null || !player.isOnline()) return;
        if (vis.cableDisplay == null || !vis.cableDisplay.isValid()) return;
        if (!vis.cableDisplay.getWorld().equals(player.getWorld())) return;

        boolean use3d = shouldUse3dModel(player) && vis.modelDisplay != null && vis.modelDisplay.isValid();
        if (use3d) {
            player.showEntity(plugin, vis.modelDisplay);
            if (vis.pulleyBlockSkin != null && vis.pulleyBlockSkin.isValid()) player.showEntity(plugin, vis.pulleyBlockSkin);
            for (ItemDisplay ps : vis.panelBlockSkins.values()) {
                if (ps != null && ps.isValid()) player.showEntity(plugin, ps);
            }
            if (vis.pulleyDrumModel != null && vis.pulleyDrumModel.isValid()) player.showEntity(plugin, vis.pulleyDrumModel);
            if (vis.pulleyDrumFallback != null && vis.pulleyDrumFallback.isValid()) player.hideEntity(plugin, vis.pulleyDrumFallback);
            for (BlockDisplay bd : vis.shellParts) {
                if (bd != null && bd.isValid()) player.hideEntity(plugin, bd);
            }
            syncDoorPairVisibility(player, vis.innerDoors, true);
            for (DualDoorPair dp : vis.outerFloorDoors.values()) {
                syncDoorPairVisibility(player, dp, true);
            }
        } else {
            if (vis.modelDisplay != null && vis.modelDisplay.isValid()) player.hideEntity(plugin, vis.modelDisplay);
            if (vis.pulleyBlockSkin != null && vis.pulleyBlockSkin.isValid()) player.hideEntity(plugin, vis.pulleyBlockSkin);
            for (ItemDisplay ps : vis.panelBlockSkins.values()) {
                if (ps != null && ps.isValid()) player.hideEntity(plugin, ps);
            }
            if (vis.pulleyDrumModel != null && vis.pulleyDrumModel.isValid()) player.hideEntity(plugin, vis.pulleyDrumModel);
            if (vis.pulleyDrumFallback != null && vis.pulleyDrumFallback.isValid()) player.showEntity(plugin, vis.pulleyDrumFallback);
            for (BlockDisplay bd : vis.shellParts) {
                if (bd != null && bd.isValid()) player.showEntity(plugin, bd);
            }
            syncDoorPairVisibility(player, vis.innerDoors, false);
            for (DualDoorPair dp : vis.outerFloorDoors.values()) {
                syncDoorPairVisibility(player, dp, false);
            }
        }
    }

    private void syncDoorPairVisibility(Player player, @Nullable DualDoorPair pair, boolean use3d) {
        if (pair == null) return;
        if (use3d && pair.modelLeft != null && pair.modelLeft.isValid() && pair.modelRight != null && pair.modelRight.isValid()) {
            player.showEntity(plugin, pair.modelLeft);
            player.showEntity(plugin, pair.modelRight);
            if (pair.fallbackLeft != null && pair.fallbackLeft.isValid()) player.hideEntity(plugin, pair.fallbackLeft);
            if (pair.fallbackRight != null && pair.fallbackRight.isValid()) player.hideEntity(plugin, pair.fallbackRight);
        } else {
            if (pair.modelLeft != null && pair.modelLeft.isValid()) player.hideEntity(plugin, pair.modelLeft);
            if (pair.modelRight != null && pair.modelRight.isValid()) player.hideEntity(plugin, pair.modelRight);
            if (pair.fallbackLeft != null && pair.fallbackLeft.isValid()) player.showEntity(plugin, pair.fallbackLeft);
            if (pair.fallbackRight != null && pair.fallbackRight.isValid()) player.showEntity(plugin, pair.fallbackRight);
        }
    }

    private boolean shouldUse3dModel(Player player) {
        if (player == null || InputValidator.isBedrockPlayer(player)) {
            return false;
        }
        ResourcePackManager rpm = plugin.getResourcePackManager();
        return rpm != null && rpm.hasLoadedPack(player);
    }

    private static boolean seatPlayerInternal(ShaftVisual vis, Player player) {
        for (ArmorStand seat : vis.seats) {
            if (seat != null && seat.isValid() && seat.getPassengers().isEmpty()) {
                return seat.addPassenger(player);
            }
        }
        return false;
    }

    private static List<Player> collectSeatedPlayers(@Nullable ShaftVisual vis) {
        List<Player> out = new ArrayList<>();
        if (vis == null) return out;
        for (ArmorStand seat : vis.seats) {
            if (seat != null && seat.isValid()) {
                for (Entity passenger : seat.getPassengers()) {
                    if (passenger instanceof Player p && p.isOnline()) {
                        out.add(p);
                    }
                }
            }
        }
        return out;
    }

    private static void lockAllEquipmentSlots(ArmorStand as) {
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND
        }) {
            as.addEquipmentLock(slot, ArmorStand.LockType.ADDING_OR_CHANGING);
            as.addEquipmentLock(slot, ArmorStand.LockType.REMOVING_OR_CHANGING);
        }
    }

    private static Material resolveMaterial(String key, Material fallback) {
        if (key == null || key.isBlank()) return fallback;
        Material m = Material.matchMaterial(key);
        return (m != null) ? m : fallback;
    }

    private static @Nullable UUID parseUuid(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
