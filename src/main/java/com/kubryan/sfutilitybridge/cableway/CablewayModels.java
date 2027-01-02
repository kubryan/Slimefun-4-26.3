package com.kubryan.sfutilitybridge.cableway;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 空中纜車與觀光交通網（Aerial Cableway）核心資料模型（100% 離線可測）。
 */
public final class CablewayModels {

    // ==================== 第 11 子分類「空中交通工坊」7 件套 Slimefun ID ====================
    public static final String STATION_ID = "SFU_CABLEWAY_STATION";
    public static final String PYLON_ID = "SFU_CABLEWAY_PYLON";
    public static final String CALL_PANEL_ID = "SFU_CABLEWAY_CALL_PANEL";
    public static final String LINKER_ID = "SFU_CABLEWAY_LINKER";
    public static final String CABLE_COIL_ID = "SFU_CABLEWAY_CABLE_COIL";
    public static final String GONDOLA_ITEM_ID = "SFU_CABLEWAY_GONDOLA";
    public static final String CARGO_BASKET_ITEM_ID = "SFU_CABLEWAY_CARGO_BASKET";

    // ==================== 附加材質包 3D 模型路徑（命名空間 sfutilitybridge） ====================
    public static final String MODEL_STATION = "cableway/station";
    public static final String MODEL_PYLON = "cableway/pylon";
    public static final String MODEL_CALL_PANEL = "cableway/call_panel";
    public static final String MODEL_LINKER = "cableway/linker";
    public static final String MODEL_CABLE_COIL = "cableway/cable_coil";
    public static final String MODEL_GONDOLA_ITEM = "cableway/gondola_item";
    public static final String MODEL_CARGO_BASKET_ITEM = "cableway/cargo_basket_item";
    public static final String MODEL_CARGO_EMPTY = "cableway/cargo_empty";
    public static final String MODEL_CARGO_LOADED = "cableway/cargo_loaded";

    public static String cargoModelPath(boolean hasCargo) {
        return hasCargo ? MODEL_CARGO_LOADED : MODEL_CARGO_EMPTY;
    }

    public static final int MAX_PASSENGERS_PER_CAR = 4;
    public static final int CARGO_SLOTS = 27;
    public static final int BLOCKS_PER_COIL = 16;

    private CablewayModels() {
    }

    public enum NodeType {
        STATION("停靠車站"),
        PYLON("中繼纜柱");

        private final String label;

        NodeType(String label) {
            this.label = label;
        }

        public String label() { return label; }

        public static NodeType parse(@Nullable String raw) {
            return "PYLON".equalsIgnoreCase(raw) ? PYLON : STATION;
        }
    }

    public enum DispatchMode {
        ON_DEMAND("按需叫車", "上車 3 秒倒數出發，無人自動待命省效能"),
        SHUTTLE_LOOP("循環班車", "定時自動往返／環線巡航，進站停靠 8 秒報站");

        private final String displayName;
        private final String description;

        DispatchMode(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public static DispatchMode parse(@Nullable String raw) {
            return "SHUTTLE_LOOP".equalsIgnoreCase(raw) ? SHUTTLE_LOOP : ON_DEMAND;
        }
    }

    public enum CableStyle {
        CATENARY("自然懸鏈線", "真實鋼索微下垂自然弧度"),
        STRAIGHT("筆直高張力", "極簡直線鋼索，極致省實體");

        private final String displayName;
        private final String description;

        CableStyle(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public static CableStyle parse(@Nullable String raw) {
            return "STRAIGHT".equalsIgnoreCase(raw) ? STRAIGHT : CATENARY;
        }
    }

    public enum AccessPolicy {
        PUBLIC("全服公開觀光", "所有玩家皆可自由搭乘"),
        SQUAD("小隊／領地專用", "僅建立者、統一小隊成員或領地信任好友可搭"),
        PRIVATE("僅建立者本人", "限路線建立者與管理員搭乘");

        private final String displayName;
        private final String description;

        AccessPolicy(String displayName, String description) {
            this.displayName = displayName;
            this.description = description;
        }

        public String displayName() { return displayName; }
        public String description() { return description; }

        public AccessPolicy next() {
            return switch (this) {
                case PUBLIC -> SQUAD;
                case SQUAD -> PRIVATE;
                case PRIVATE -> PUBLIC;
            };
        }

        public static AccessPolicy parse(@Nullable String raw) {
            if ("SQUAD".equalsIgnoreCase(raw)) return SQUAD;
            if ("PRIVATE".equalsIgnoreCase(raw)) return PRIVATE;
            return PUBLIC;
        }
    }

    public enum CarTheme {
        WOODEN_ALPINE(
                "經典原木雪山",
                "cableway/gondola_wooden_alpine",
                Material.SPRUCE_PLANKS,
                Material.SPRUCE_SLAB,
                Material.GLASS,
                Material.LANTERN,
                Material.DARK_OAK_FENCE
        ),
        GLASS_CAPSULE(
                "全景玻璃膠囊",
                "cableway/gondola_glass_capsule",
                Material.SMOOTH_QUARTZ,
                Material.LIGHT_BLUE_STAINED_GLASS,
                Material.GLASS,
                Material.SEA_LANTERN,
                Material.IRON_BARS
        ),
        TECH_MAGLEV(
                "科技磁浮飛梭",
                "cableway/gondola_tech_maglev",
                Material.POLISHED_DEEPSLATE,
                Material.CYAN_TERRACOTTA,
                Material.CYAN_STAINED_GLASS,
                Material.SOUL_LANTERN,
                Material.IRON_BARS
        ),
        SAKURA_PAVILION(
                "櫻花和風觀光轎",
                "cableway/gondola_sakura_pavilion",
                Material.CHERRY_PLANKS,
                Material.CHERRY_SLAB,
                Material.PINK_STAINED_GLASS,
                Material.LANTERN,
                Material.CHERRY_FENCE
        );

        private final String displayName;
        private final String modelPath;
        private final Material floorMat;
        private final Material roofMat;
        private final Material glassMat;
        private final Material lampMat;
        private final Material pillarMat;

        CarTheme(
                String displayName,
                String modelPath,
                Material floorMat,
                Material roofMat,
                Material glassMat,
                Material lampMat,
                Material pillarMat
        ) {
            this.displayName = displayName;
            this.modelPath = modelPath;
            this.floorMat = floorMat;
            this.roofMat = roofMat;
            this.glassMat = glassMat;
            this.lampMat = lampMat;
            this.pillarMat = pillarMat;
        }

        public String displayName() { return displayName; }
        public String modelPath() { return modelPath; }
        public Material floorMat() { return floorMat; }
        public Material roofMat() { return roofMat; }
        public Material glassMat() { return glassMat; }
        public Material lampMat() { return lampMat; }
        public Material pillarMat() { return pillarMat; }

        public CarTheme next() {
            CarTheme[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static CarTheme parse(@Nullable String raw) {
            if (raw != null) {
                for (CarTheme t : values()) {
                    if (t.name().equalsIgnoreCase(raw)) {
                        return t;
                    }
                }
            }
            return WOODEN_ALPINE;
        }
    }

    public enum CargoPhase {
        IDLE_EMPTY("&7⏸ 空車待命"),
        WAITING_POWER("&c⚡ 等待發車站充電"),
        IN_TRANSIT("&a📦 空中運送中"),
        WAITING_DEST_UNLOADED("&e⏳ 已抵終點（等待區塊載入）"),
        WAITING_DEST_FULL("&6⚠ 終點容器已滿等候中");

        private final String badge;

        CargoPhase(String badge) {
            this.badge = badge;
        }

        public String badge() { return badge; }

        public static CargoPhase parse(@Nullable String raw) {
            if (raw != null) {
                for (CargoPhase p : values()) {
                    if (p.name().equalsIgnoreCase(raw)) {
                        return p;
                    }
                }
            }
            return IDLE_EMPTY;
        }
    }

    public enum PassengerCarPhase {
        DOCKED_IDLE,
        BOARDING_COUNTDOWN,
        MOVING,
        DOCKED_SHUTTLE_WAIT
    }

    public static String toBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + ":" + y + ":" + z;
    }

    /**
     * 路線上的單一節點（車站核心或中繼纜柱）。
     */
    public record CablewayNode(
            String worldName,
            int x,
            int y,
            int z,
            NodeType type,
            String stationName
    ) {
        public String blockKey() {
            return toBlockKey(worldName, x, y, z);
        }

        public CablewayNode withStationName(String newName) {
            String safe = (newName == null || newName.isBlank()) ? stationName : newName.trim();
            return new CablewayNode(worldName, x, y, z, type, safe);
        }
    }

    /**
     * 貨運吊籃虛擬運行狀態（純記憶體推進＋定期落盤，中途 0 區塊加載）。
     */
    public static final class CargoRuntime {
        private CargoPhase phase = CargoPhase.IDLE_EMPTY;
        private double distance = 0.0;
        private int direction = 1; // +1: 起點->終點, -1: 終點->起點
        private double activeSpeed = 8.0;
        private int waitCooldownTicks = 0;
        private final ItemStack[] slots = new ItemStack[CARGO_SLOTS];

        public CargoPhase phase() { return phase; }
        public void setPhase(CargoPhase phase) { this.phase = phase; }

        public double distance() { return distance; }
        public void setDistance(double distance) { this.distance = Math.max(0.0, distance); }

        public int direction() { return direction; }
        public void setDirection(int direction) { this.direction = (direction >= 0) ? 1 : -1; }

        public double activeSpeed() { return activeSpeed; }
        public void setActiveSpeed(double activeSpeed) { this.activeSpeed = Math.max(1.0, activeSpeed); }

        public int waitCooldownTicks() { return waitCooldownTicks; }
        public void setWaitCooldownTicks(int ticks) { this.waitCooldownTicks = Math.max(0, ticks); }

        public ItemStack[] slots() { return slots; }

        public int countNonEmptyStacks() {
            int c = 0;
            for (ItemStack s : slots) {
                if (s != null && s.getType() != Material.AIR && s.getAmount() > 0) {
                    c++;
                }
            }
            return c;
        }

        public boolean isEmpty() {
            return countNonEmptyStacks() == 0;
        }
    }

    /**
     * 客運車廂即時運行狀態（非持久化，沒人靠近自動回收視覺實體）。
     */
    public static final class PassengerRuntime {
        private PassengerCarPhase phase = PassengerCarPhase.DOCKED_IDLE;
        private double distance = 0.0;
        private int direction = 1;
        private int currentStationNodeIndex = 0;
        private int targetStationNodeIndex = -1;
        private int countdownTicks = 0;
        private boolean overclockActive = false;
        private final List<UUID> riderUuids = new ArrayList<>(MAX_PASSENGERS_PER_CAR);

        public PassengerCarPhase phase() { return phase; }
        public void setPhase(PassengerCarPhase phase) { this.phase = phase; }

        public double distance() { return distance; }
        public void setDistance(double distance) { this.distance = Math.max(0.0, distance); }

        public int direction() { return direction; }
        public void setDirection(int direction) { this.direction = (direction >= 0) ? 1 : -1; }

        public int currentStationNodeIndex() { return currentStationNodeIndex; }
        public void setCurrentStationNodeIndex(int idx) { this.currentStationNodeIndex = idx; }

        public int targetStationNodeIndex() { return targetStationNodeIndex; }
        public void setTargetStationNodeIndex(int idx) { this.targetStationNodeIndex = idx; }

        public int countdownTicks() { return countdownTicks; }
        public void setCountdownTicks(int ticks) { this.countdownTicks = Math.max(0, ticks); }

        public boolean isOverclockActive() { return overclockActive; }
        public void setOverclockActive(boolean overclockActive) { this.overclockActive = overclockActive; }

        public List<UUID> riderUuids() { return riderUuids; }

        public boolean hasRoom() {
            return riderUuids.size() < MAX_PASSENGERS_PER_CAR;
        }
    }

    /**
     * 一條完整的空中纜車路線。
     */
    public static final class CablewayLine {
        private final UUID lineId;
        private String name;
        private final UUID ownerUuid;
        private final String worldName;
        private final List<CablewayNode> nodes = new ArrayList<>();
        private boolean loop;
        private DispatchMode dispatchMode = DispatchMode.ON_DEMAND;
        private CableStyle cableStyle = CableStyle.CATENARY;
        private CarTheme carTheme = CarTheme.WOODEN_ALPINE;
        private AccessPolicy accessPolicy = AccessPolicy.PUBLIC;
        private boolean passengerCarMounted = false;
        private boolean cargoBasketMounted = false;
        private boolean cargoAutoEnabled = true;
        private boolean cargoBidirectional = false;
        private boolean overclockEnabled = true;
        private int coilsSpent = 0;
        private @Nullable String bgmTrackId;

        /** 已綁定至此路線的月台候車終端：panelBlockKey -> 對應 station nodeIndex */
        private final Map<String, Integer> linkedCallPanels = new LinkedHashMap<>();

        private final transient PassengerRuntime passengerRuntime = new PassengerRuntime();
        private final CargoRuntime cargoRuntime = new CargoRuntime();
        private transient double cachedTotalArcLength = -1.0;
        private transient double[] cachedNodeCumulativeDist = null;
        private transient boolean dirty = false;

        public CablewayLine(UUID lineId, String name, UUID ownerUuid, String worldName, List<CablewayNode> initialNodes) {
            this.lineId = lineId;
            this.name = (name == null || name.isBlank()) ? "空中纜車線" : name.trim();
            this.ownerUuid = ownerUuid;
            this.worldName = worldName;
            if (initialNodes != null) {
                this.nodes.addAll(initialNodes);
            }
            recomputeGeometryCache();
        }

        public UUID lineId() { return lineId; }
        public String name() { return name; }
        public void setName(String name) { this.name = name.trim(); this.dirty = true; }
        public UUID ownerUuid() { return ownerUuid; }
        public String worldName() { return worldName; }
        public List<CablewayNode> nodes() { return nodes; }

        public boolean isLoop() { return loop; }
        public void setLoop(boolean loop) { this.loop = loop; recomputeGeometryCache(); this.dirty = true; }

        public DispatchMode dispatchMode() { return dispatchMode; }
        public void setDispatchMode(DispatchMode mode) { this.dispatchMode = mode; this.dirty = true; }

        public CableStyle cableStyle() { return cableStyle; }
        public void setCableStyle(CableStyle style) {
            double oldTotal = totalArcLength();
            this.cableStyle = style;
            recomputeGeometryCache();
            double newTotal = totalArcLength();
            // 同步調整客運／貨運距離，避免切換懸鏈線↔直線後停靠車廂漂移或環線越界
            if (passengerRuntime.phase() == PassengerCarPhase.MOVING && oldTotal > 1e-6) {
                passengerRuntime.setDistance(Math.clamp(passengerRuntime.distance() * (newTotal / oldTotal), 0.0, newTotal));
            } else {
                passengerRuntime.setDistance(distanceOfNode(passengerRuntime.currentStationNodeIndex()));
            }
            if (cargoRuntime.phase() == CargoPhase.IN_TRANSIT && oldTotal > 1e-6) {
                cargoRuntime.setDistance(Math.clamp(cargoRuntime.distance() * (newTotal / oldTotal), 0.0, newTotal));
            } else if (cargoRuntime.distance() > newTotal) {
                cargoRuntime.setDistance(newTotal);
            }
            this.dirty = true;
        }

        public CarTheme carTheme() { return carTheme; }
        public void setCarTheme(CarTheme theme) { this.carTheme = theme; this.dirty = true; }

        public AccessPolicy accessPolicy() { return accessPolicy; }
        public void setAccessPolicy(AccessPolicy policy) { this.accessPolicy = policy; this.dirty = true; }

        public boolean isPassengerCarMounted() { return passengerCarMounted; }
        public void setPassengerCarMounted(boolean mounted) { this.passengerCarMounted = mounted; this.dirty = true; }

        public boolean isCargoBasketMounted() { return cargoBasketMounted; }
        public void setCargoBasketMounted(boolean mounted) { this.cargoBasketMounted = mounted; this.dirty = true; }

        public boolean isCargoAutoEnabled() { return cargoAutoEnabled; }
        public void setCargoAutoEnabled(boolean enabled) { this.cargoAutoEnabled = enabled; this.dirty = true; }

        public boolean isCargoBidirectional() { return cargoBidirectional; }
        public void setCargoBidirectional(boolean bi) { this.cargoBidirectional = bi; this.dirty = true; }

        public boolean isOverclockEnabled() { return overclockEnabled; }
        public void setOverclockEnabled(boolean oc) { this.overclockEnabled = oc; this.dirty = true; }

        public int coilsSpent() { return coilsSpent; }
        public void setCoilsSpent(int coils) { this.coilsSpent = Math.max(0, coils); this.dirty = true; }

        public @Nullable String bgmTrackId() { return bgmTrackId; }
        public void setBgmTrackId(@Nullable String trackId) {
            this.bgmTrackId = (trackId == null || trackId.isBlank()) ? null : trackId.trim();
            this.dirty = true;
        }

        public Map<String, Integer> linkedCallPanels() { return linkedCallPanels; }
        public PassengerRuntime passengerRuntime() { return passengerRuntime; }
        public CargoRuntime cargoRuntime() { return cargoRuntime; }

        public void markDirty() { this.dirty = true; }
        public boolean isDirty() { return dirty; }
        public void clearDirty() { this.dirty = false; }

        public void recomputeGeometryCache() {
            this.cachedNodeCumulativeDist = CablewaySplineMath.computeNodeCumulativeDistances(nodes, loop, cableStyle);
            this.cachedTotalArcLength = (cachedNodeCumulativeDist.length > 0)
                    ? cachedNodeCumulativeDist[cachedNodeCumulativeDist.length - 1]
                    : 0.0;
        }

        public double totalArcLength() {
            if (cachedTotalArcLength < 0.0) {
                recomputeGeometryCache();
            }
            return cachedTotalArcLength;
        }

        public double distanceOfNode(int nodeIndex) {
            if (cachedNodeCumulativeDist == null) {
                recomputeGeometryCache();
            }
            if (nodeIndex < 0 || nodeIndex >= cachedNodeCumulativeDist.length) {
                return 0.0;
            }
            return cachedNodeCumulativeDist[nodeIndex];
        }

        public List<Integer> getStationIndices() {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < nodes.size(); i++) {
                if (nodes.get(i).type() == NodeType.STATION) {
                    out.add(i);
                }
            }
            return out;
        }

        public int firstStationIndex() {
            for (int i = 0; i < nodes.size(); i++) {
                if (nodes.get(i).type() == NodeType.STATION) return i;
            }
            return 0;
        }

        public int lastStationIndex() {
            for (int i = nodes.size() - 1; i >= 0; i--) {
                if (nodes.get(i).type() == NodeType.STATION) return i;
            }
            return Math.max(0, nodes.size() - 1);
        }

        public int indexOfBlockKey(String blockKey) {
            for (int i = 0; i < nodes.size(); i++) {
                if (nodes.get(i).blockKey().equals(blockKey)) {
                    return i;
                }
            }
            return -1;
        }
    }

    /** 半空斷線玩家的安全返站紀錄 */
    public record PendingSafeReturn(
            UUID playerUuid,
            String worldName,
            double x,
            double y,
            double z
    ) {
    }
}
