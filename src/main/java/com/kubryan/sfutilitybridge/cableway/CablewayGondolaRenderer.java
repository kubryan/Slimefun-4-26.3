package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CarTheme;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath.SplineSample;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import io.papermc.paper.entity.TeleportFlag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 空中纜車「客運車廂（4 座位＋4 套主題外殼）」與「貨運吊籃」視覺與乘坐實體管理器：
 * <ul>
 *     <li>全部視覺外殼採無 AI、無碰撞、{@code setPersistent(false)} 之 {@code BlockDisplay}（含 {@code teleportDuration = 2} 絲滑插值）。</li>
 *     <li>客運車廂配 4 顆無重力隱形小型 {@code ArmorStand} 座位，以 {@link TeleportFlag.EntityState#RETAIN_PASSENGERS} 平順推進，Java／基岩皆穩定共乘。</li>
 *     <li>貨運吊籃微幅側移 0.35 格且略低掛載，與客運車廂同線交會時呈現逼真雙線錯車畫面。</li>
 *     <li>無人靠近視距（64 格 / 48 格）時自動收起視覺實體歸 0，極致節省伺服器資源。</li>
 * </ul>
 */
public final class CablewayGondolaRenderer {

    private static final double[][] SEAT_LOCAL_OFFSETS = {
            {-0.42, -2.35, -0.42},
            {0.42, -2.35, -0.42},
            {-0.42, -2.35, 0.42},
            {0.42, -2.35, 0.42}
    };

    /** 1 model unit = 0.10 格（16 model units = 1.6 格） */
    static final float MODEL_DISPLAY_SCALE = 1.6f;
    /** 客運 3D 模型中心 (y=8) 對應鋼索下方 1.30 格（model y=21.0 精準咬合鋼索 y=0.0，底板 y=-2.5 精準對齊座位 y=-2.35） */
    static final double PASSENGER_MODEL_Y_OFFSET = -1.30;
    /** 貨運 3D 模型中心 (y=8) 對應鋼索下方 1.05 格（model y=18.5 精準咬合鋼索 y=0.0） */
    static final double CARGO_MODEL_Y_OFFSET = -1.05;

    private static final Transformation GONDOLA_MODEL_TRANSFORM = new Transformation(
            new Vector3f(0f, 0f, 0f),
            new Quaternionf(),
            new Vector3f(MODEL_DISPLAY_SCALE, MODEL_DISPLAY_SCALE, MODEL_DISPLAY_SCALE),
            new Quaternionf()
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final NamespacedKey seatLineKey;
    private final NamespacedKey cargoLineKey;

    private final Map<UUID, PassengerVisual> passengerVisuals = new ConcurrentHashMap<>();
    private final Map<UUID, CargoVisual> cargoVisuals = new ConcurrentHashMap<>();
    private volatile @Nullable java.util.function.Consumer<UUID> onBeforeProgrammaticEject;
    private volatile @Nullable java.util.function.Consumer<UUID> onAfterProgrammaticEject;

    public void setProgrammaticEjectHooks(
            @Nullable java.util.function.Consumer<UUID> before,
            @Nullable java.util.function.Consumer<UUID> after
    ) {
        this.onBeforeProgrammaticEject = before;
        this.onAfterProgrammaticEject = after;
    }

    private record ShellPart(BlockDisplay display, float lx, float ly, float lz, float sx, float sy, float sz) {
    }

    private static final class PassengerVisual {
        final CarTheme theme;
        final List<ArmorStand> seats = new ArrayList<>(4);
        final List<ShellPart> parts = new ArrayList<>(9);
        @Nullable ItemDisplay modelDisplay;

        PassengerVisual(CarTheme theme) {
            this.theme = theme;
        }

        boolean isValid() {
            if (seats.size() != 4 || parts.isEmpty()) return false;
            if (modelDisplay == null || !modelDisplay.isValid() || modelDisplay.isDead()) return false;
            for (ArmorStand s : seats) {
                if (s == null || !s.isValid() || s.isDead()) return false;
            }
            for (ShellPart p : parts) {
                if (p.display == null || !p.display.isValid() || p.display.isDead()) return false;
            }
            return true;
        }

        void removeAll() {
            for (ArmorStand s : seats) {
                if (s != null && s.isValid()) {
                    s.eject();
                    s.remove();
                }
            }
            seats.clear();
            if (modelDisplay != null && modelDisplay.isValid()) {
                modelDisplay.remove();
            }
            modelDisplay = null;
            for (ShellPart p : parts) {
                if (p.display != null && p.display.isValid()) {
                    p.display.remove();
                }
            }
            parts.clear();
        }
    }

    private static final class CargoVisual {
        final List<ShellPart> parts = new ArrayList<>(4);
        @Nullable ItemDisplay modelDisplay;
        ArmorStand interactAnchor;
        boolean showingCargo;

        CargoVisual(boolean showingCargo) {
            this.showingCargo = showingCargo;
        }

        boolean isValid() {
            if (parts.isEmpty() || interactAnchor == null || !interactAnchor.isValid()) return false;
            if (modelDisplay == null || !modelDisplay.isValid() || modelDisplay.isDead()) return false;
            for (ShellPart p : parts) {
                if (p.display == null || !p.display.isValid() || p.display.isDead()) return false;
            }
            return true;
        }

        void removeAll() {
            if (interactAnchor != null && interactAnchor.isValid()) {
                interactAnchor.remove();
            }
            interactAnchor = null;
            if (modelDisplay != null && modelDisplay.isValid()) {
                modelDisplay.remove();
            }
            modelDisplay = null;
            for (ShellPart p : parts) {
                if (p.display != null && p.display.isValid()) {
                    p.display.remove();
                }
            }
            parts.clear();
        }
    }

    public CablewayGondolaRenderer(
            SFUtilityBridge plugin,
            NamespacedKey entityTagKey,
            NamespacedKey seatLineKey,
            NamespacedKey cargoLineKey
    ) {
        this.plugin = plugin;
        this.entityTagKey = entityTagKey;
        this.seatLineKey = seatLineKey;
        this.cargoLineKey = cargoLineKey;
    }

    // =========================================================================
    // 客運車廂生成、更新、入座與銷毀
    // =========================================================================

    public void updatePassengerCar(CablewayLine line, SplineSample sample, boolean spawnAmbientParticle) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null) return;
        int cx = ((int) Math.floor(sample.x())) >> 4;
        int cz = ((int) Math.floor(sample.z())) >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            if (line.passengerRuntime().riderUuids().isEmpty()) {
                despawnPassengerCar(line.lineId());
            }
            return;
        }

        PassengerVisual vis = passengerVisuals.get(line.lineId());
        if (vis == null || !vis.isValid() || vis.theme != line.carTheme()) {
            // 保留目前坐在舊座位上的玩家再重建外殼（例如站主即時切換主題時），透過 hook 旁路防誤跳事件
            List<Player> carried = collectSeatedPlayers(vis);
            for (Player p : carried) {
                if (onBeforeProgrammaticEject != null) onBeforeProgrammaticEject.accept(p.getUniqueId());
            }
            try {
                if (vis != null) {
                    vis.removeAll();
                }
                vis = spawnPassengerVisual(world, line, sample);
                passengerVisuals.put(line.lineId(), vis);
                for (Player p : carried) {
                    seatPlayerInternal(vis, p);
                }
            } finally {
                for (Player p : carried) {
                    if (onAfterProgrammaticEject != null) onAfterProgrammaticEject.accept(p.getUniqueId());
                }
            }
        } else {
            movePassengerVisual(world, vis, sample);
        }

        if (spawnAmbientParticle) {
            spawnThemeTrail(world, sample, line.carTheme());
        }
    }

    public boolean seatPlayer(CablewayLine line, Player player, SplineSample sample) {
        updatePassengerCar(line, sample, false);
        PassengerVisual vis = passengerVisuals.get(line.lineId());
        if (vis == null || !vis.isValid()) {
            return false;
        }
        return seatPlayerInternal(vis, player);
    }

    public void ejectPlayer(UUID lineId, Player player) {
        PassengerVisual vis = passengerVisuals.get(lineId);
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

    public boolean isCablewayEntity(@Nullable Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE);
    }

    public boolean isPlayerSeatedOnLine(UUID lineId, Player player) {
        PassengerVisual vis = passengerVisuals.get(lineId);
        if (vis == null) return false;
        for (ArmorStand seat : vis.seats) {
            if (seat != null && seat.isValid() && seat.getPassengers().contains(player)) {
                return true;
            }
        }
        return false;
    }

    public boolean isSeatOfLine(Entity entity, UUID lineId) {
        if (!(entity instanceof ArmorStand)) return false;
        String stored = entity.getPersistentDataContainer().get(seatLineKey, PersistentDataType.STRING);
        return lineId.toString().equals(stored);
    }

    public @Nullable UUID getSeatLineId(Entity entity) {
        if (!(entity instanceof ArmorStand)) return null;
        String raw = entity.getPersistentDataContainer().get(seatLineKey, PersistentDataType.STRING);
        return parseUuid(raw);
    }

    public @Nullable UUID getCargoLineId(Entity entity) {
        if (!(entity instanceof ArmorStand)) return null;
        String raw = entity.getPersistentDataContainer().get(cargoLineKey, PersistentDataType.STRING);
        return parseUuid(raw);
    }

    public void despawnPassengerCar(UUID lineId) {
        PassengerVisual vis = passengerVisuals.remove(lineId);
        if (vis != null) {
            vis.removeAll();
        }
    }

    private PassengerVisual spawnPassengerVisual(World world, CablewayLine line, SplineSample sample) {
        CarTheme theme = line.carTheme();
        PassengerVisual vis = new PassengerVisual(theme);
        String lineIdStr = line.lineId().toString();
        double yawRad = Math.toRadians(sample.yawDeg());

        // 4 顆無重力隱形小型座位 ArmorStand（全欄位鎖定裝備防止野外誤穿裝備）
        for (double[] off : SEAT_LOCAL_OFFSETS) {
            Location seatLoc = rotatedOffsetLoc(world, sample.x(), sample.y(), sample.z(), off[0], off[1], off[2], yawRad, sample.yawDeg());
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
                as.getPersistentDataContainer().set(seatLineKey, PersistentDataType.STRING, lineIdStr);
            });
            vis.seats.add(seat);
        }

        // 1. Java 附加材質包專屬單實體 3D 建模（對已載入材質包之 Java 玩家顯示）
        vis.modelDisplay = spawnModelDisplay(world, sample, PASSENGER_MODEL_Y_OFFSET, theme.modelPath(), 1.35f);

        // 2. 雙端降級外殼（9 部件 BlockDisplay，自動對基岩版與未載入材質包之 Java 玩家顯示）
        // 1. 吊臂（從鋼索 y=0 垂降至車頂 y=-0.85）
        vis.parts.add(spawnShellPart(world, sample, Material.IRON_BARS, -0.10f, -0.85f, -0.10f, 0.20f, 0.90f, 0.20f));
        // 2. 車頂
        vis.parts.add(spawnShellPart(world, sample, theme.roofMat(), -0.95f, -0.98f, -0.95f, 1.90f, 0.18f, 1.90f));
        // 3. 車廂底板
        vis.parts.add(spawnShellPart(world, sample, theme.floorMat(), -0.95f, -2.55f, -0.95f, 1.90f, 0.20f, 1.90f));
        // 4. 全景玻璃低護欄（開闊不擋視角）
        vis.parts.add(spawnShellPart(world, sample, theme.glassMat(), -0.88f, -2.35f, -0.88f, 1.76f, 0.72f, 1.76f));
        // 5-8. 四角車廂支柱
        float[] px = {-0.90f, 0.76f};
        float[] pz = {-0.90f, 0.76f};
        for (float x : px) {
            for (float z : pz) {
                vis.parts.add(spawnShellPart(world, sample, theme.pillarMat(), x, -2.35f, z, 0.14f, 1.40f, 0.14f));
            }
        }
        // 9. 車頂暖光燈飾
        vis.parts.add(spawnShellPart(world, sample, theme.lampMat(), -0.16f, -1.32f, -0.16f, 0.32f, 0.34f, 0.32f));

        for (Player p : world.getPlayers()) {
            syncPassengerVisibility(p, vis);
        }

        return vis;
    }

    @SuppressWarnings("removal")
    private void movePassengerVisual(World world, PassengerVisual vis, SplineSample sample) {
        double yawRad = Math.toRadians(sample.yawDeg());
        for (int i = 0; i < vis.seats.size(); i++) {
            ArmorStand seat = vis.seats.get(i);
            double[] off = SEAT_LOCAL_OFFSETS[i];
            Location target = rotatedOffsetLoc(world, sample.x(), sample.y(), sample.z(), off[0], off[1], off[2], yawRad, sample.yawDeg());
            seat.teleport(target, TeleportFlag.EntityState.RETAIN_PASSENGERS);
        }
        if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
            Location modelLoc = new Location(world, sample.x(), sample.y() + PASSENGER_MODEL_Y_OFFSET, sample.z(), sample.yawDeg(), 0f);
            vis.modelDisplay.teleport(modelLoc);
        }
        Location anchor = new Location(world, sample.x(), sample.y(), sample.z(), sample.yawDeg(), 0f);
        for (ShellPart part : vis.parts) {
            part.display.teleport(anchor);
        }
    }

    // =========================================================================
    // 貨運吊籃車廂（微幅側移 +0.35 格與客運錯車，無人觀看自動收起）
    // =========================================================================

    public void updateCargoBasket(CablewayLine line, SplineSample sample, boolean hasCargo) {
        World world = Bukkit.getWorld(line.worldName());
        if (world == null) return;
        int cx = ((int) Math.floor(sample.x())) >> 4;
        int cz = ((int) Math.floor(sample.z())) >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            despawnCargoBasket(line.lineId());
            return;
        }

        // 側向微移 0.35 格避免與客運重疊（forward=(-sin, cos)，與其正交的右向量為 (cos, sin)）
        double yawRad = Math.toRadians(sample.yawDeg());
        double lateralX = Math.cos(yawRad) * 0.35;
        double lateralZ = Math.sin(yawRad) * 0.35;
        SplineSample shifted = new SplineSample(
                sample.x() + lateralX,
                sample.y() - 0.35,
                sample.z() + lateralZ,
                sample.yawDeg(),
                sample.pitchDeg(),
                sample.spanIndex()
        );

        CargoVisual vis = cargoVisuals.get(line.lineId());
        if (vis == null || !vis.isValid()) {
            if (vis != null) vis.removeAll();
            vis = spawnCargoVisual(world, line, shifted, hasCargo);
            cargoVisuals.put(line.lineId(), vis);
        } else {
            if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
                Location modelLoc = new Location(world, shifted.x(), shifted.y() + CARGO_MODEL_Y_OFFSET, shifted.z(), shifted.yawDeg(), 0f);
                vis.modelDisplay.teleport(modelLoc);
            }
            Location anchor = new Location(world, shifted.x(), shifted.y(), shifted.z(), shifted.yawDeg(), 0f);
            for (ShellPart part : vis.parts) {
                part.display.teleport(anchor);
            }
            if (vis.showingCargo != hasCargo) {
                if (vis.modelDisplay != null && vis.modelDisplay.isValid()) {
                    vis.modelDisplay.setItemStack(buildModelItem(CablewayModels.cargoModelPath(hasCargo)));
                }
                if (vis.parts.size() > 2) {
                    vis.parts.get(2).display.setBlock((hasCargo ? Material.BARREL : Material.OAK_PLANKS).createBlockData());
                }
                vis.showingCargo = hasCargo;
            }
            vis.interactAnchor.teleport(new Location(world, shifted.x(), shifted.y() - 1.9, shifted.z()));
        }
    }

    public void despawnCargoBasket(UUID lineId) {
        CargoVisual vis = cargoVisuals.remove(lineId);
        if (vis != null) {
            vis.removeAll();
        }
    }

    private CargoVisual spawnCargoVisual(World world, CablewayLine line, SplineSample sample, boolean hasCargo) {
        CargoVisual vis = new CargoVisual(hasCargo);
        vis.modelDisplay = spawnModelDisplay(world, sample, CARGO_MODEL_Y_OFFSET, CablewayModels.cargoModelPath(hasCargo), 1.2f);
        vis.parts.add(spawnShellPart(world, sample, Material.IRON_BARS, -0.08f, -0.85f, -0.08f, 0.16f, 0.90f, 0.16f));
        vis.parts.add(spawnShellPart(world, sample, Material.DARK_OAK_SLAB, -0.62f, -1.00f, -0.62f, 1.24f, 0.16f, 1.24f));
        vis.parts.add(spawnShellPart(world, sample, hasCargo ? Material.BARREL : Material.OAK_PLANKS, -0.52f, -1.95f, -0.52f, 1.04f, 0.95f, 1.04f));
        vis.parts.add(spawnShellPart(world, sample, Material.IRON_BLOCK, -0.58f, -2.05f, -0.58f, 1.16f, 0.12f, 1.16f));

        String lineIdStr = line.lineId().toString();
        Location anchorLoc = new Location(world, sample.x(), sample.y() - 1.9, sample.z());
        vis.interactAnchor = world.spawn(anchorLoc, ArmorStand.class, as -> {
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
            as.getPersistentDataContainer().set(cargoLineKey, PersistentDataType.STRING, lineIdStr);
        });
        for (Player p : world.getPlayers()) {
            syncCargoVisibility(p, vis);
        }
        return vis;
    }

    /**
     * 依玩家端點類型與附加材質包載入狀態，動態切換「單實體 3D 建模（Java 已載包）」或「降級積木外殼（基岩／未載包）」。
     * 於玩家登入、切世界、完成載入或移除附加材質包時呼叫。
     */
    public void syncVisibilityForPlayer(@Nullable Player player) {
        if (player == null || !player.isOnline()) return;
        for (PassengerVisual vis : passengerVisuals.values()) {
            if (vis != null && vis.isValid()) {
                syncPassengerVisibility(player, vis);
            }
        }
        for (CargoVisual vis : cargoVisuals.values()) {
            if (vis != null && vis.isValid()) {
                syncCargoVisibility(player, vis);
            }
        }
    }

    private void syncPassengerVisibility(Player player, PassengerVisual vis) {
        if (player == null || !player.isOnline()) return;
        if (vis.modelDisplay == null || !vis.modelDisplay.isValid()) return;
        if (!vis.modelDisplay.getWorld().equals(player.getWorld())) return;
        boolean use3d = shouldUse3dModel(player);
        if (use3d) {
            player.showEntity(plugin, vis.modelDisplay);
            for (ShellPart p : vis.parts) {
                if (p.display != null && p.display.isValid()) {
                    player.hideEntity(plugin, p.display);
                }
            }
        } else {
            player.hideEntity(plugin, vis.modelDisplay);
            for (ShellPart p : vis.parts) {
                if (p.display != null && p.display.isValid()) {
                    player.showEntity(plugin, p.display);
                }
            }
        }
    }

    private void syncCargoVisibility(Player player, CargoVisual vis) {
        if (player == null || !player.isOnline()) return;
        if (vis.modelDisplay == null || !vis.modelDisplay.isValid()) return;
        if (!vis.modelDisplay.getWorld().equals(player.getWorld())) return;
        boolean use3d = shouldUse3dModel(player);
        if (use3d) {
            player.showEntity(plugin, vis.modelDisplay);
            for (ShellPart p : vis.parts) {
                if (p.display != null && p.display.isValid()) {
                    player.hideEntity(plugin, p.display);
                }
            }
        } else {
            player.hideEntity(plugin, vis.modelDisplay);
            for (ShellPart p : vis.parts) {
                if (p.display != null && p.display.isValid()) {
                    player.showEntity(plugin, p.display);
                }
            }
        }
    }

    private boolean shouldUse3dModel(Player player) {
        if (player == null || InputValidator.isBedrockPlayer(player)) {
            return false;
        }
        ResourcePackManager rpm = plugin.getResourcePackManager();
        return rpm != null && rpm.hasLoadedPack(player);
    }

    private ItemDisplay spawnModelDisplay(
            World world,
            SplineSample sample,
            double yOffset,
            String modelPath,
            float viewRange
    ) {
        Location loc = new Location(world, sample.x(), sample.y() + yOffset, sample.z(), sample.yawDeg(), 0f);
        ItemStack modelItem = buildModelItem(modelPath);
        return world.spawn(loc, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setItemStack(modelItem);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setBillboard(Display.Billboard.FIXED);
            d.setTransformation(GONDOLA_MODEL_TRANSFORM);
            d.setTeleportDuration(2);
            d.setViewRange(viewRange);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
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

    private static void lockAllEquipmentSlots(ArmorStand as) {
        for (EquipmentSlot slot : new EquipmentSlot[]{
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND
        }) {
            as.addEquipmentLock(slot, ArmorStand.LockType.ADDING_OR_CHANGING);
            as.addEquipmentLock(slot, ArmorStand.LockType.REMOVING_OR_CHANGING);
        }
    }

    public void despawnAllForLine(UUID lineId) {
        despawnPassengerCar(lineId);
        despawnCargoBasket(lineId);
    }

    public void despawnAll() {
        for (UUID id : new ArrayList<>(passengerVisuals.keySet())) {
            despawnPassengerCar(id);
        }
        for (UUID id : new ArrayList<>(cargoVisuals.keySet())) {
            despawnCargoBasket(id);
        }
    }

    private ShellPart spawnShellPart(
            World world,
            SplineSample sample,
            Material mat,
            float lx, float ly, float lz,
            float sx, float sy, float sz
    ) {
        Location loc = new Location(world, sample.x(), sample.y(), sample.z(), sample.yawDeg(), 0f);
        Transformation tf = new Transformation(
                new Vector3f(lx, ly, lz),
                new Quaternionf(),
                new Vector3f(sx, sy, sz),
                new Quaternionf()
        );
        BlockDisplay bd = world.spawn(loc, BlockDisplay.class, d -> {
            d.setBlock(mat.createBlockData());
            d.setTransformation(tf);
            d.setTeleportDuration(2);
            d.setPersistent(false);
            d.setVisibleByDefault(false);
            d.setInvulnerable(true);
            d.setViewRange(1.2f);
            d.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        });
        return new ShellPart(bd, lx, ly, lz, sx, sy, sz);
    }

    private static boolean seatPlayerInternal(PassengerVisual vis, Player player) {
        for (ArmorStand seat : vis.seats) {
            if (seat != null && seat.isValid() && seat.getPassengers().isEmpty()) {
                return seat.addPassenger(player);
            }
        }
        return false;
    }

    private static List<Player> collectSeatedPlayers(@Nullable PassengerVisual vis) {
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

    private static void spawnThemeTrail(World world, SplineSample sample, CarTheme theme) {
        Location loc = new Location(world, sample.x(), sample.y() - 1.5, sample.z());
        switch (theme) {
            case SAKURA_PAVILION -> world.spawnParticle(Particle.CHERRY_LEAVES, loc, 2, 0.5, 0.3, 0.5, 0.01);
            case TECH_MAGLEV -> world.spawnParticle(Particle.END_ROD, loc, 2, 0.4, 0.2, 0.4, 0.01);
            case GLASS_CAPSULE -> world.spawnParticle(Particle.SNOWFLAKE, loc, 1, 0.3, 0.2, 0.3, 0.01);
            case WOODEN_ALPINE -> world.spawnParticle(Particle.FLAME, sample.x(), sample.y() - 1.2, sample.z(), 1, 0.05, 0.05, 0.05, 0.005);
        }
    }

    private static Location rotatedOffsetLoc(
            World world, double cx, double cy, double cz,
            double lx, double ly, double lz, double yawRad, float yawDeg
    ) {
        double rx = lx * Math.cos(yawRad) - lz * Math.sin(yawRad);
        double rz = lx * Math.sin(yawRad) + lz * Math.cos(yawRad);
        return new Location(world, cx + rx, cy + ly, cz + rz, yawDeg, 0f);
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
