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
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
 * 平滑實體電梯 3D 雙端渲染、伸縮鋼索與「轎廂內門＋樓層外門」雙重聯動平滑滑門管理器。
 * <ul>
 *     <li>所有實體一律設為 {@code setPersistent(false)} 並寫入 PDC 標記，確保開關服與區塊卸載零孤兒殘留。</li>
 *     <li>Java 載入 pack-v13（且 {@code use-3d-pack-models: true}）時顯示單實體精細 3D {@code ItemDisplay}；
 *     基岩版、無包 Java 與 Phase 2 過渡期自動降級為高質感複合 {@code BlockDisplay} 主題轎廂。</li>
 *     <li>轎廂內門與各樓層井道口外門均以純 {@code BlockDisplay} 左右對開補間動畫呈現，零實方塊改動、零 BARRIER 殘留。</li>
 *     <li>隱形乘位載具僅於登車至抵達期間生成，抵達卸客後立即清除。</li>
 * </ul>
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

    private volatile boolean use3dPackModels = false;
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

    public void setUse3dPackModels(boolean enabled) {
        this.use3dPackModels = enabled;
    }

    public boolean isUse3dPackModels() {
        return use3dPackModels;
    }

    public void setProgrammaticEjectHooks(
            @Nullable java.util.function.Consumer<UUID> before,
            @Nullable java.util.function.Consumer<UUID> after
    ) {
        this.onBeforeProgrammaticEject = before;
        this.onAfterProgrammaticEject = after;
    }

    private record DoorPair(BlockDisplay leftLeaf, BlockDisplay rightLeaf, DoorFacing facing, double y) {
        boolean isValid() {
            return leftLeaf != null && leftLeaf.isValid() && !leftLeaf.isDead()
                    && rightLeaf != null && rightLeaf.isValid() && !rightLeaf.isDead();
        }

        void remove() {
            if (leftLeaf != null && leftLeaf.isValid()) leftLeaf.remove();
            if (rightLeaf != null && rightLeaf.isValid()) rightLeaf.remove();
        }
    }

    private static final class ShaftVisual {
        final CabinTheme theme;
        final ShaftSize shaftSize;
        final int offsetX;
        final int offsetZ;
        DoorFacing innerDoorFacing;
        final int floorCountSnapshot;

        final List<BlockDisplay> shellParts = new ArrayList<>();
        @Nullable ItemDisplay modelDisplay;
        @Nullable BlockDisplay cableDisplay;
        @Nullable TextDisplay indicatorDisplay;
        @Nullable Interaction cabinAnchor;
        @Nullable BlockDisplay innerDoorLeft;
        @Nullable BlockDisplay innerDoorRight;
        final Map<UUID, DoorPair> outerFloorDoors = new HashMap<>();
        final List<ArmorStand> seats = new ArrayList<>();

        String lastIndicatorText = "";
        double lastInnerDoorOpen = -1.0;
        final Map<UUID, Double> lastOuterDoorOpen = new HashMap<>();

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
            if (innerDoorLeft == null || !innerDoorLeft.isValid() || innerDoorRight == null || !innerDoorRight.isValid()) return false;
            for (BlockDisplay bd : shellParts) {
                if (bd == null || !bd.isValid() || bd.isDead()) return false;
            }
            for (DoorPair dp : outerFloorDoors.values()) {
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
            if (cableDisplay != null && cableDisplay.isValid()) cableDisplay.remove();
            cableDisplay = null;
            if (indicatorDisplay != null && indicatorDisplay.isValid()) indicatorDisplay.remove();
            indicatorDisplay = null;
            if (cabinAnchor != null && cabinAnchor.isValid()) cabinAnchor.remove();
            cabinAnchor = null;
            if (innerDoorLeft != null && innerDoorLeft.isValid()) innerDoorLeft.remove();
            innerDoorLeft = null;
            if (innerDoorRight != null && innerDoorRight.isValid()) innerDoorRight.remove();
            innerDoorRight = null;
            for (BlockDisplay bd : shellParts) {
                if (bd != null && bd.isValid()) bd.remove();
            }
            shellParts.clear();
            for (DoorPair dp : outerFloorDoors.values()) {
                dp.remove();
            }
            outerFloorDoors.clear();
        }
    }

    // ==================== 渲染同步與移動 ====================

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

        updateDoorsAndIndicator(shaft, vis, false);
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

    /** 平滑更新滑門開合動畫（可指定 10-tick 0.5 秒平滑插值） */
    public void syncDoorAnimation(ElevatorShaft shaft, boolean smoothTransition) {
        ShaftVisual vis = visuals.get(shaft.shaftId());
        if (vis == null || !vis.isValid()) return;
        updateDoorsAndIndicator(shaft, vis, smoothTransition);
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

    /** 抵達卸客後立即清除隱形乘位載具（節省實體數） */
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

        // 1. Java 3D 單實體模型（僅於 use3dPackModels=true 且玩家已載入 pack-v13 時顯示）
        if (use3dPackModels) {
            vis.modelDisplay = spawnModelDisplay(world, cx, cabinY + h / 2.0, cz, doorFacing.yawDeg(), theme.modelPath(), size);
        }

        // 2. 複合 BlockDisplay 主題轎廂外殼（地板、頂板、飾條、四角柱、三面圍牆／玻璃、頂燈）
        Material floorMat = resolveMaterial(theme.floorMaterialKey(), Material.DARK_OAK_PLANKS);
        Material roofMat = resolveMaterial(theme.roofMaterialKey(), Material.DARK_OAK_SLAB);
        Material pillarMat = resolveMaterial(theme.pillarMaterialKey(), Material.STRIPPED_DARK_OAK_LOG);
        Material trimMat = resolveMaterial(theme.trimMaterialKey(), Material.GOLD_BLOCK);
        Material wallMat = resolveMaterial(theme.wallMaterialKey(), Material.GLASS);
        Material doorMat = resolveMaterial(theme.doorMaterialKey(), Material.DARK_OAK_PLANKS);
        Material lampMat = resolveMaterial(theme.lampMaterialKey(), Material.LANTERN);

        // 底板與頂板
        vis.shellParts.add(spawnCabinPart(world, anchor, floorMat, -hw, 0.0f, -hw, w, (float) FLOOR_THICKNESS, w));
        vis.shellParts.add(spawnCabinPart(world, anchor, roofMat, -hw, h - 0.16f, -hw, w, 0.16f, w));
        // 上下金屬／木質邊框飾條
        vis.shellParts.add(spawnCabinPart(world, anchor, trimMat, -hw - 0.02f, 0.14f, -hw - 0.02f, w + 0.04f, 0.07f, w + 0.04f));
        vis.shellParts.add(spawnCabinPart(world, anchor, trimMat, -hw - 0.02f, h - 0.22f, -hw - 0.02f, w + 0.04f, 0.07f, w + 0.04f));

        // 四角支柱
        float pThick = 0.16f;
        float pHeight = h - 0.32f;
        float[] px = {-hw, hw - pThick};
        float[] pz = {-hw, hw - pThick};
        for (float x : px) {
            for (float z : pz) {
                vis.shellParts.add(spawnCabinPart(world, anchor, pillarMat, x, 0.16f, z, pThick, pHeight, pThick));
            }
        }

        // 三面牆（避開目前開門面 doorFacing，留給內滑門）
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

        // 頂燈
        vis.shellParts.add(spawnCabinPart(world, anchor, lampMat, -0.22f, h - 0.42f, -0.22f, 0.44f, 0.26f, 0.44f));

        // 3. 轎廂雙開滑動內門（純 BlockDisplay，與開門朝向同步）
        vis.innerDoorLeft = spawnDoorLeaf(world, anchor, doorMat);
        vis.innerDoorRight = spawnDoorLeaf(world, anchor, doorMat);

        // 4. 頂部動態伸縮鋼索（連接捲揚機底面與轎廂頂面）
        Material cableMat = CablewaySlimefunRegistry.chainMaterial();
        double cableTopY = shaft.pulleyY();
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

        // 5. 輕量樓層指示牌（掛於轎廂門楣上方）
        Location indicatorLoc = computeIndicatorLocation(world, cx, cabinY, cz, h, hw, doorFacing);
        vis.indicatorDisplay = world.spawn(indicatorLoc, TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setInvulnerable(true);
            td.setBillboard(Display.Billboard.CENTER);
            td.setTeleportDuration(2);
            td.setBackgroundColor(Color.fromARGB(160, 20, 18, 24));
            td.setViewRange(0.9f);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(0.75f, 0.75f, 0.75f),
                    new Quaternionf()
            ));
            td.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });

        // 6. 轎廂內部互動錨點（單擊可直接開樓層選單／登車）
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

        // 7. 各樓層井道口同步外門（平時閉合遮擋井道口，轎廂到站時與內門同步 0.5 秒滑開）
        for (ElevatorFloor floor : shaft.floors()) {
            Location floorAnchor = new Location(world, cx, floor.floorY(), cz);
            BlockDisplay outerL = spawnDoorLeaf(world, floorAnchor, doorMat);
            BlockDisplay outerR = spawnDoorLeaf(world, floorAnchor, doorMat);
            vis.outerFloorDoors.put(floor.floorId(), new DoorPair(outerL, outerR, floor.doorFacing(), floor.floorY()));
        }

        // 套用雙端可見度分流
        for (Player p : world.getPlayers()) {
            syncShaftVisibility(p, vis);
        }

        return vis;
    }

    private void moveCabinDisplays(World world, ElevatorShaft shaft, ShaftVisual vis, double cx, double cz) {
        double cabinY = shaft.runtime().currentY();
        float h = (float) shaft.shaftSize().cabinHeight();
        float hw = (float) (shaft.shaftSize().cabinWidth() / 2.0);
        Location anchor = new Location(world, cx, cabinY, cz, 0f, 0f);

        for (BlockDisplay part : vis.shellParts) {
            if (part != null && part.isValid()) {
                part.teleport(anchor);
            }
        }
        if (vis.innerDoorLeft != null && vis.innerDoorLeft.isValid()) {
            vis.innerDoorLeft.teleport(anchor);
        }
        if (vis.innerDoorRight != null && vis.innerDoorRight.isValid()) {
            vis.innerDoorRight.teleport(anchor);
        }
        if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
            Location mLoc = new Location(world, cx, cabinY + h / 2.0, cz, shaft.runtime().activeDoorFacing().yawDeg(), 0f);
            vis.modelDisplay.teleport(mLoc);
        }
        if (vis.cableDisplay != null && vis.cableDisplay.isValid()) {
            double cabinTopY = cabinY + h;
            float cableLen = (float) Math.max(0.08, shaft.pulleyY() - cabinTopY);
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
        if (vis.indicatorDisplay != null && vis.indicatorDisplay.isValid()) {
            vis.indicatorDisplay.teleport(computeIndicatorLocation(world, cx, cabinY, cz, h, hw, shaft.runtime().activeDoorFacing()));
        }
        if (vis.cabinAnchor != null && vis.cabinAnchor.isValid()) {
            vis.cabinAnchor.teleport(new Location(world, cx, cabinY + 0.2, cz));
        }
    }

    private void updateDoorsAndIndicator(ElevatorShaft shaft, ShaftVisual vis, boolean smoothTransition) {
        double innerOpen = shaft.runtime().doorOpenProgress();
        int interpTicks = smoothTransition ? 8 : 2;
        float w = (float) shaft.shaftSize().cabinWidth();
        float h = (float) shaft.shaftSize().cabinHeight();

        // 更新轎廂內滑門
        if (Math.abs(innerOpen - vis.lastInnerDoorOpen) > 0.005) {
            applySlidingDoorPair(vis.innerDoorLeft, vis.innerDoorRight, vis.innerDoorFacing, w, h, true, innerOpen, interpTicks);
            vis.lastInnerDoorOpen = innerOpen;
        }

        // 更新各樓層井道口外滑門（僅在轎廂位於該層且非運行時同步開啟）
        UUID openFloorId = (shaft.runtime().state() != ElevatorState.MOVING) ? shaft.currentFloorId() : null;
        for (Map.Entry<UUID, DoorPair> e : vis.outerFloorDoors.entrySet()) {
            UUID fid = e.getKey();
            DoorPair dp = e.getValue();
            double targetOpen = (fid.equals(openFloorId)) ? innerOpen : 0.0;
            Double prev = vis.lastOuterDoorOpen.get(fid);
            if (prev == null || Math.abs(targetOpen - prev) > 0.005) {
                applySlidingDoorPair(dp.leftLeaf, dp.rightLeaf, dp.facing, w, h, false, targetOpen, interpTicks);
                vis.lastOuterDoorOpen.put(fid, targetOpen);
            }
        }

        // 更新樓層指示牌（僅於文字異動時呼叫，絕非每 tick）
        if (vis.indicatorDisplay != null && vis.indicatorDisplay.isValid()) {
            String text = formatIndicatorText(shaft);
            if (!text.equals(vis.lastIndicatorText)) {
                vis.indicatorDisplay.text(BaseMenu.colorizeItemText(text));
                vis.lastIndicatorText = text;
            }
        }
    }

    /**
     * 計算並套用單組左右對開滑動門片的 {@link Transformation}：
     * 開門時兩扇門片向門框兩側平滑收縮退讓，完全不穿透井道側牆。
     */
    private static void applySlidingDoorPair(
            @Nullable BlockDisplay left,
            @Nullable BlockDisplay right,
            DoorFacing facing,
            float cabinWidth,
            float cabinHeight,
            boolean isInnerDoor,
            double openProgress,
            int interpTicks
    ) {
        if (left == null || right == null || !left.isValid() || !right.isValid()) return;
        float open = (float) ElevatorMotionMath.smoothstep(openProgress);
        float hw = cabinWidth / 2.0f;
        float doorThick = 0.07f;
        float doorH = cabinHeight - 0.36f;
        float doorY = 0.18f;
        // 外門位於井道內緣再往外推 0.14 格，與內門留出真實雙層門縫感
        float normalOffset = isInnerDoor ? (hw - 0.04f - doorThick) : (hw + 0.10f);
        float openingHalfSpan = Math.max(0.45f, hw - 0.16f);

        // 每扇門片閉合時寬度 = openingHalfSpan；開門時向門框外緣縮減至 14% 寬度，呈現乾淨收納入牆視覺
        float leafWidth = openingHalfSpan * (1.0f - 0.86f * open);
        float leftMin = -openingHalfSpan;
        float rightMin = openingHalfSpan - leafWidth;

        Transformation leftTf = buildDoorLeafTransform(facing, normalOffset, doorThick, doorY, doorH, leftMin, leafWidth);
        Transformation rightTf = buildDoorLeafTransform(facing, normalOffset, doorThick, doorY, doorH, rightMin, leafWidth);

        left.setInterpolationDelay(0);
        left.setInterpolationDuration(interpTicks);
        left.setTransformation(leftTf);

        right.setInterpolationDelay(0);
        right.setInterpolationDuration(interpTicks);
        right.setTransformation(rightTf);
    }

    private static Transformation buildDoorLeafTransform(
            DoorFacing facing,
            float normalOffset,
            float doorThick,
            float doorY,
            float doorH,
            float alongMin,
            float alongSpan
    ) {
        return switch (facing) {
            case SOUTH -> new Transformation(
                    new Vector3f(alongMin, doorY, normalOffset),
                    new Quaternionf(),
                    new Vector3f(alongSpan, doorH, doorThick),
                    new Quaternionf()
            );
            case NORTH -> new Transformation(
                    new Vector3f(alongMin, doorY, -normalOffset - doorThick),
                    new Quaternionf(),
                    new Vector3f(alongSpan, doorH, doorThick),
                    new Quaternionf()
            );
            case EAST -> new Transformation(
                    new Vector3f(normalOffset, doorY, alongMin),
                    new Quaternionf(),
                    new Vector3f(doorThick, doorH, alongSpan),
                    new Quaternionf()
            );
            case WEST -> new Transformation(
                    new Vector3f(-normalOffset - doorThick, doorY, alongMin),
                    new Quaternionf(),
                    new Vector3f(doorThick, doorH, alongSpan),
                    new Quaternionf()
            );
        };
    }

    private static Location computeIndicatorLocation(
            World world, double cx, double cabinY, double cz, float h, float hw, DoorFacing facing
    ) {
        double push = hw + 0.12;
        return new Location(world, cx + facing.dirX() * push, cabinY + h + 0.22, cz + facing.dirZ() * push);
    }

    private static String formatIndicatorText(ElevatorShaft shaft) {
        ElevatorFloor cur = shaft.getCurrentFloor();
        String floorLabel = (cur != null) ? cur.floorName() : ("Y=" + (int) Math.round(shaft.runtime().currentY()));
        ElevatorState st = shaft.runtime().state();
        if (st == ElevatorState.MOVING) {
            String arrow = (shaft.runtime().tripEndY() >= shaft.runtime().tripStartY()) ? "&b▲ " : "&e▼ ";
            ElevatorFloor target = shaft.findFloor(shaft.runtime().activeTargetFloorId());
            String dest = (target != null) ? target.floorName() : floorLabel;
            return arrow + "&f" + dest + (shaft.runtime().tripOverclocked() ? " &6⚡" : "");
        }
        if (st == ElevatorState.BOARDING) {
            int sec = Math.max(1, (int) Math.ceil(shaft.runtime().phaseTicksRemaining() / 20.0));
            return "&e⏳ 登車 " + sec + "s &7(" + floorLabel + ")";
        }
        return "&a● &f" + floorLabel;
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
        Transformation tf = new Transformation(
                new Vector3f(lx, ly, lz),
                new Quaternionf(),
                new Vector3f(sx, sy, sz),
                new Quaternionf()
        );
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

    private BlockDisplay spawnDoorLeaf(World world, Location anchor, Material mat) {
        return world.spawn(anchor, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setTeleportDuration(2);
            d.setInterpolationDuration(8);
            d.setPersistent(false);
            d.setInvulnerable(true);
            d.setViewRange(1.2f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
    }

    private ItemDisplay spawnModelDisplay(
            World world, double x, double y, double z, float yawDeg, String modelPath, ShaftSize size
    ) {
        float scaleXZ = (size == ShaftSize.COMPACT_2X2) ? MODEL_SCALE_2X2_XZ : MODEL_SCALE_3X3_XZ;
        float scaleY = (size == ShaftSize.COMPACT_2X2) ? MODEL_SCALE_2X2_Y : MODEL_SCALE_3X3_Y;
        ItemStack stack = new ItemStack(Material.PAPER);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setItemModel(new NamespacedKey("sfutilitybridge", modelPath));
            stack.setItemMeta(meta);
        }
        return world.spawn(new Location(world, x, y, z, yawDeg, 0f), ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setItemStack(stack);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(scaleXZ, scaleY, scaleXZ),
                    new Quaternionf()
            ));
            d.setTeleportDuration(2);
            d.setViewRange(1.35f);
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
            for (BlockDisplay bd : vis.shellParts) {
                if (bd != null && bd.isValid()) player.hideEntity(plugin, bd);
            }
        } else {
            if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
                player.hideEntity(plugin, vis.modelDisplay);
            }
            for (BlockDisplay bd : vis.shellParts) {
                if (bd != null && bd.isValid()) player.showEntity(plugin, bd);
            }
        }
    }

    private boolean shouldUse3dModel(Player player) {
        if (!use3dPackModels || player == null || InputValidator.isBedrockPlayer(player)) {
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
