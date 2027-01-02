package com.kubryan.sfutilitybridge.elevator;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 平滑實體電梯（Smooth Entity Elevator）核心資料模型與運行狀態。
 * <p>
 * 全類別零 Bukkit {@code Registry} / {@code Material} 靜態依賴，確保可於離線 JUnit 5 直接測試。
 */
public final class ElevatorModels {

    private ElevatorModels() {
    }

    // ==================== Slimefun 物品 ID ====================
    public static final String PULLEY_ID = "SFU_ELEVATOR_PULLEY";
    public static final String CALL_PANEL_ID = "SFU_ELEVATOR_CALL_PANEL";
    public static final String CABIN_KIT_ID = "SFU_ELEVATOR_CABIN_KIT";
    public static final String WRENCH_ID = "SFU_ELEVATOR_WRENCH";

    // ==================== 附加材質包（pack-v15）Item Model 路徑 ====================
    public static final String MODEL_PULLEY = "elevator/pulley";
    public static final String MODEL_PULLEY_DRUM = "elevator/pulley_drum";
    public static final String MODEL_CALL_PANEL = "elevator/call_panel";
    public static final String MODEL_CABIN_KIT = "elevator/cabin_kit";
    public static final String MODEL_WRENCH = "elevator/wrench";

    /** 電梯標準井道規格 */
    public enum ShaftSize {
        STANDARD_3X3("標準寬敞型 (3×3)", 3, 4, 2.6, 3.0),
        COMPACT_2X2("緊湊家用型 (2×2)", 2, 2, 1.7, 2.8);

        private final String displayName;
        private final int widthBlocks;
        private final int maxPassengers;
        private final double cabinWidth;
        private final double cabinHeight;

        ShaftSize(String displayName, int widthBlocks, int maxPassengers, double cabinWidth, double cabinHeight) {
            this.displayName = displayName;
            this.widthBlocks = widthBlocks;
            this.maxPassengers = maxPassengers;
            this.cabinWidth = cabinWidth;
            this.cabinHeight = cabinHeight;
        }

        public String displayName() { return displayName; }
        public int widthBlocks() { return widthBlocks; }
        public int maxPassengers() { return maxPassengers; }
        public double cabinWidth() { return cabinWidth; }
        public double cabinHeight() { return cabinHeight; }

        public ShaftSize toggle() {
            return this == STANDARD_3X3 ? COMPACT_2X2 : STANDARD_3X3;
        }

        public static ShaftSize parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return STANDARD_3X3;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return STANDARD_3X3;
            }
        }
    }

    /** 3 款 3D 主題轎廂風格（材質鍵值採純字串，避免測試期載入 Paper Registry） */
    public enum CabinTheme {
        WALNUT_BRASS(
                "胡桃木黃銅古典梯",
                "elevator/cabin_walnut_brass",
                "DARK_OAK_PLANKS",
                "DARK_OAK_SLAB",
                "STRIPPED_DARK_OAK_LOG",
                "RAW_GOLD_BLOCK",
                "TINTED_GLASS",
                "DARK_OAK_PLANKS",
                "LANTERN"
        ),
        PANORAMA_GLASS(
                "全景玻璃現代觀光梯",
                "elevator/cabin_panorama_glass",
                "SMOOTH_QUARTZ",
                "IRON_BLOCK",
                "LIGHT_GRAY_CONCRETE",
                "IRON_BARS",
                "LIGHT_BLUE_STAINED_GLASS",
                "LIGHT_BLUE_STAINED_GLASS",
                "SEA_LANTERN"
        ),
        COPPER_FREIGHT(
                "切製銅工業貨梯",
                "elevator/cabin_copper_freight",
                "POLISHED_DEEPSLATE",
                "WAXED_CUT_COPPER_SLAB",
                "WAXED_CUT_COPPER",
                "WAXED_CHISELED_COPPER",
                "IRON_BARS",
                "WAXED_COPPER_GRATE",
                "SHROOMLIGHT"
        );

        private final String displayName;
        private final String modelPath;
        private final String floorMaterialKey;
        private final String roofMaterialKey;
        private final String pillarMaterialKey;
        private final String trimMaterialKey;
        private final String wallMaterialKey;
        private final String doorMaterialKey;
        private final String lampMaterialKey;

        CabinTheme(
                String displayName,
                String modelPath,
                String floorMaterialKey,
                String roofMaterialKey,
                String pillarMaterialKey,
                String trimMaterialKey,
                String wallMaterialKey,
                String doorMaterialKey,
                String lampMaterialKey
        ) {
            this.displayName = displayName;
            this.modelPath = modelPath;
            this.floorMaterialKey = floorMaterialKey;
            this.roofMaterialKey = roofMaterialKey;
            this.pillarMaterialKey = pillarMaterialKey;
            this.trimMaterialKey = trimMaterialKey;
            this.wallMaterialKey = wallMaterialKey;
            this.doorMaterialKey = doorMaterialKey;
            this.lampMaterialKey = lampMaterialKey;
        }

        public String displayName() { return displayName; }
        public String modelPath() { return modelPath; }
        public String doorModelPath() { return modelPath.replace("cabin_", "door_"); }
        public String floorMaterialKey() { return floorMaterialKey; }
        public String roofMaterialKey() { return roofMaterialKey; }
        public String pillarMaterialKey() { return pillarMaterialKey; }
        public String trimMaterialKey() { return trimMaterialKey; }
        public String wallMaterialKey() { return wallMaterialKey; }
        public String doorMaterialKey() { return doorMaterialKey; }
        public String lampMaterialKey() { return lampMaterialKey; }

        public CabinTheme next() {
            CabinTheme[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static CabinTheme parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return WALNUT_BRASS;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return WALNUT_BRASS;
            }
        }
    }

    /** 三段式搭乘權限 */
    public enum AccessMode {
        PRIVATE("僅限擁有者"),
        SQUAD("同小隊共乘"),
        PUBLIC("公開訪客免費");

        private final String displayName;

        AccessMode(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() { return displayName; }

        public AccessMode next() {
            AccessMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static AccessMode parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return PUBLIC;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return PUBLIC;
            }
        }
    }

    /** 電梯開門朝向（樓層出入口相對於井道中心的方向） */
    public enum DoorFacing {
        NORTH("北 (-Z)", 0, -1, 180f),
        SOUTH("南 (+Z)", 0, 1, 0f),
        EAST("東 (+X)", 1, 0, -90f),
        WEST("西 (-X)", -1, 0, 90f);

        private final String displayName;
        private final int dirX;
        private final int dirZ;
        private final float yawDeg;

        DoorFacing(String displayName, int dirX, int dirZ, float yawDeg) {
            this.displayName = displayName;
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.yawDeg = yawDeg;
        }

        public String displayName() { return displayName; }
        public int dirX() { return dirX; }
        public int dirZ() { return dirZ; }
        public float yawDeg() { return yawDeg; }

        /** 門片左右滑動切線單位向量（相對於開門面右側） */
        public int slideX() {
            return switch (this) {
                case NORTH, SOUTH -> 1;
                case EAST, WEST -> 0;
            };
        }

        public int slideZ() {
            return switch (this) {
                case NORTH, SOUTH -> 0;
                case EAST, WEST -> 1;
            };
        }

        public DoorFacing next() {
            return switch (this) {
                case NORTH -> EAST;
                case EAST -> SOUTH;
                case SOUTH -> WEST;
                case WEST -> NORTH;
            };
        }

        public static DoorFacing fromDelta(double dx, double dz) {
            if (Math.abs(dx) >= Math.abs(dz)) {
                return dx >= 0 ? EAST : WEST;
            }
            return dz >= 0 ? SOUTH : NORTH;
        }

        public static DoorFacing parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) return SOUTH;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return SOUTH;
            }
        }
    }

    /** 電梯運行狀態機 */
    public enum ElevatorState {
        IDLE("停靠待機", "&a● 停靠中"),
        OPENING_DOOR("開門中", "&b◀▶ 開門中"),
        BOARDING("登車倒數", "&e⏳ 登車中"),
        CLOSING_DOOR("關門中", "&6▶◀ 關門中"),
        MOVING("運行中", "&b▲▼ 運行中"),
        SLEEPING("省電休眠", "&8○ 休眠中");

        private final String displayName;
        private final String badge;

        ElevatorState(String displayName, String badge) {
            this.displayName = displayName;
            this.badge = badge;
        }

        public String displayName() { return displayName; }
        public String badge() { return badge; }
    }

    /** 單一樓層綁定記錄 */
    public record ElevatorFloor(
            UUID floorId,
            UUID shaftId,
            int panelX,
            int panelY,
            int panelZ,
            double exitX,
            double exitY,
            double exitZ,
            float exitYaw,
            String floorName,
            int floorY,
            DoorFacing doorFacing
    ) {
        public ElevatorFloor {
            Objects.requireNonNull(floorId, "floorId");
            Objects.requireNonNull(shaftId, "shaftId");
            floorName = sanitizeFloorName(floorName, floorY);
            doorFacing = (doorFacing != null) ? doorFacing : DoorFacing.SOUTH;
        }

        public String panelBlockKey(String worldName) {
            return blockKey(worldName, panelX, panelY, panelZ);
        }

        public ElevatorFloor withFloorName(String newName) {
            return new ElevatorFloor(floorId, shaftId, panelX, panelY, panelZ,
                    exitX, exitY, exitZ, exitYaw, sanitizeFloorName(newName, floorY), floorY, doorFacing);
        }

        public ElevatorFloor withExit(double nx, double ny, double nz, float nyaw, DoorFacing newFacing) {
            return new ElevatorFloor(floorId, shaftId, panelX, panelY, panelZ,
                    nx, ny, nz, nyaw, floorName, (int) Math.floor(ny), newFacing);
        }

        public ElevatorFloor withDoorFacing(DoorFacing newFacing) {
            return new ElevatorFloor(floorId, shaftId, panelX, panelY, panelZ,
                    exitX, exitY, exitZ, exitYaw, floorName, floorY, newFacing);
        }

        public static String sanitizeFloorName(@Nullable String raw, int fallbackY) {
            if (raw == null || raw.isBlank()) {
                return "Y=" + fallbackY;
            }
            String trimmed = raw.trim();
            if (trimmed.length() > 24) {
                trimmed = trimmed.substring(0, 24);
            }
            return trimmed;
        }
    }

    /** 呼叫／搭乘排隊請求 */
    public record CallRequest(
            UUID pickupFloorId,
            @Nullable UUID destinationFloorId,
            @Nullable UUID callerUuid,
            long requestedAtMs
    ) {
    }

    /** 乘客半途斷線重登安全落地點 */
    public record PendingSafeReturn(
            UUID playerUuid,
            String worldName,
            double x,
            double y,
            double z,
            float yaw
    ) {
    }

    /** 單部電梯即時運行態（不持久化） */
    public static final class ShaftRuntime {
        private ElevatorState state = ElevatorState.IDLE;
        private double currentY;
        private DoorFacing activeDoorFacing = DoorFacing.SOUTH;
        private double doorOpenProgress = 1.0; // 1.0 = 全開（停靠待機預設開啟），0.0 = 全關
        private int phaseTicksRemaining = 0;
        private int phaseTotalTicks = 0;
        private boolean openDoorsAfterArrival = false;
        private boolean startBoardingAfterOpen = false;
        private boolean releasePassengersAfterOpen = false;

        private @Nullable UUID activeTargetFloorId;
        private @Nullable UUID pendingDestinationFloorId;
        private @Nullable UUID activeCallerUuid;
        private @Nullable UUID lastPassedFloorId;
        private float drumAngleRad = 0f;

        private double tripStartY;
        private double tripEndY;
        private double tripElapsedSec;
        private double tripTotalSec;
        private double tripNominalSpeed;
        private boolean tripOverclocked;
        private double tripEnergyAccumulator;
        private double tripMusicTravelBlocks;

        private final List<UUID> riderUuids = new ArrayList<>(4);
        private final Deque<CallRequest> callQueue = new ArrayDeque<>();
        private long lastNearbyPlayerMs = System.currentTimeMillis();

        public ElevatorState state() { return state; }
        public void setState(ElevatorState state) { this.state = state; }
        public double currentY() { return currentY; }
        public void setCurrentY(double currentY) { this.currentY = currentY; }
        public DoorFacing activeDoorFacing() { return activeDoorFacing; }
        public void setActiveDoorFacing(DoorFacing facing) { this.activeDoorFacing = (facing != null) ? facing : DoorFacing.SOUTH; }
        public double doorOpenProgress() { return doorOpenProgress; }
        public void setDoorOpenProgress(double progress) { this.doorOpenProgress = Math.max(0.0, Math.min(1.0, progress)); }
        public int phaseTicksRemaining() { return phaseTicksRemaining; }
        public void setPhaseTicksRemaining(int ticks) { this.phaseTicksRemaining = Math.max(0, ticks); }
        public int phaseTotalTicks() { return phaseTotalTicks; }
        public void setPhaseTotalTicks(int ticks) { this.phaseTotalTicks = Math.max(0, ticks); }
        public boolean openDoorsAfterArrival() { return openDoorsAfterArrival; }
        public void setOpenDoorsAfterArrival(boolean v) { this.openDoorsAfterArrival = v; }
        public boolean startBoardingAfterOpen() { return startBoardingAfterOpen; }
        public void setStartBoardingAfterOpen(boolean v) { this.startBoardingAfterOpen = v; }
        public boolean releasePassengersAfterOpen() { return releasePassengersAfterOpen; }
        public void setReleasePassengersAfterOpen(boolean v) { this.releasePassengersAfterOpen = v; }

        public @Nullable UUID activeTargetFloorId() { return activeTargetFloorId; }
        public void setActiveTargetFloorId(@Nullable UUID id) { this.activeTargetFloorId = id; }
        public @Nullable UUID pendingDestinationFloorId() { return pendingDestinationFloorId; }
        public void setPendingDestinationFloorId(@Nullable UUID id) { this.pendingDestinationFloorId = id; }
        public @Nullable UUID activeCallerUuid() { return activeCallerUuid; }
        public void setActiveCallerUuid(@Nullable UUID id) { this.activeCallerUuid = id; }
        public @Nullable UUID lastPassedFloorId() { return lastPassedFloorId; }
        public void setLastPassedFloorId(@Nullable UUID id) { this.lastPassedFloorId = id; }
        public float drumAngleRad() { return drumAngleRad; }
        public void setDrumAngleRad(float rad) { this.drumAngleRad = rad; }

        public double tripStartY() { return tripStartY; }
        public void setTripStartY(double y) { this.tripStartY = y; }
        public double tripEndY() { return tripEndY; }
        public void setTripEndY(double y) { this.tripEndY = y; }
        public double tripElapsedSec() { return tripElapsedSec; }
        public void setTripElapsedSec(double sec) { this.tripElapsedSec = sec; }
        public double tripTotalSec() { return tripTotalSec; }
        public void setTripTotalSec(double sec) { this.tripTotalSec = sec; }
        public double tripNominalSpeed() { return tripNominalSpeed; }
        public void setTripNominalSpeed(double speed) { this.tripNominalSpeed = speed; }
        public boolean tripOverclocked() { return tripOverclocked; }
        public void setTripOverclocked(boolean oc) { this.tripOverclocked = oc; }
        public double tripEnergyAccumulator() { return tripEnergyAccumulator; }
        public void setTripEnergyAccumulator(double acc) { this.tripEnergyAccumulator = acc; }
        public double tripMusicTravelBlocks() { return tripMusicTravelBlocks; }
        public void setTripMusicTravelBlocks(double blocks) { this.tripMusicTravelBlocks = blocks; }

        public List<UUID> riderUuids() { return riderUuids; }
        public Deque<CallRequest> callQueue() { return callQueue; }
        public long lastNearbyPlayerMs() { return lastNearbyPlayerMs; }
        public void markNearbyPlayer() { this.lastNearbyPlayerMs = System.currentTimeMillis(); }

        public boolean isBusy() {
            return state == ElevatorState.MOVING
                    || state == ElevatorState.BOARDING
                    || state == ElevatorState.CLOSING_DOOR
                    || state == ElevatorState.OPENING_DOOR;
        }
    }

    /** 單部電梯井道完整定義 */
    public static final class ElevatorShaft {
        private final UUID shaftId;
        private String name;
        private final String worldName;
        private final int pulleyX;
        private final int pulleyY;
        private final int pulleyZ;

        private ShaftSize shaftSize;
        private int shaftOffsetX;
        private int shaftOffsetZ;
        private CabinTheme theme;
        private final EnumSet<CabinTheme> unlockedThemes;
        private @Nullable UUID currentFloorId;
        private AccessMode accessMode;
        private final UUID ownerUuid;
        private @Nullable UUID squadId;
        private boolean musicEnabled;
        private @Nullable String musicPlaylist;
        private int musicMinBlocks;
        private boolean overclockEnabled;
        private final long createdAt;

        private final List<ElevatorFloor> floors = new ArrayList<>();
        private final ShaftRuntime runtime = new ShaftRuntime();

        public ElevatorShaft(
                UUID shaftId,
                String name,
                String worldName,
                int pulleyX,
                int pulleyY,
                int pulleyZ,
                ShaftSize shaftSize,
                int shaftOffsetX,
                int shaftOffsetZ,
                CabinTheme theme,
                Collection<CabinTheme> unlockedThemes,
                @Nullable UUID currentFloorId,
                AccessMode accessMode,
                UUID ownerUuid,
                @Nullable UUID squadId,
                boolean musicEnabled,
                @Nullable String musicPlaylist,
                int musicMinBlocks,
                boolean overclockEnabled,
                long createdAt
        ) {
            this.shaftId = Objects.requireNonNull(shaftId, "shaftId");
            this.name = (name == null || name.isBlank()) ? "實體電梯" : name.trim();
            this.worldName = Objects.requireNonNull(worldName, "worldName");
            this.pulleyX = pulleyX;
            this.pulleyY = pulleyY;
            this.pulleyZ = pulleyZ;
            this.shaftSize = (shaftSize != null) ? shaftSize : ShaftSize.STANDARD_3X3;
            this.shaftOffsetX = clampOffset(this.shaftSize, shaftOffsetX);
            this.shaftOffsetZ = clampOffset(this.shaftSize, shaftOffsetZ);
            this.theme = (theme != null) ? theme : CabinTheme.WALNUT_BRASS;
            this.unlockedThemes = EnumSet.of(CabinTheme.WALNUT_BRASS);
            if (unlockedThemes != null) {
                this.unlockedThemes.addAll(unlockedThemes);
            }
            this.unlockedThemes.add(this.theme);
            this.currentFloorId = currentFloorId;
            this.accessMode = (accessMode != null) ? accessMode : AccessMode.PUBLIC;
            this.ownerUuid = Objects.requireNonNull(ownerUuid, "ownerUuid");
            this.squadId = squadId;
            this.musicEnabled = musicEnabled;
            this.musicPlaylist = (musicPlaylist != null && !musicPlaylist.isBlank()) ? musicPlaylist.trim() : null;
            this.musicMinBlocks = Math.max(0, musicMinBlocks);
            this.overclockEnabled = overclockEnabled;
            this.createdAt = createdAt;
            this.runtime.setCurrentY(pulleyY - 4);
        }

        private static int clampOffset(ShaftSize size, int raw) {
            if (size == ShaftSize.STANDARD_3X3) return 0;
            return (raw < 0) ? -1 : 0;
        }

        public UUID shaftId() { return shaftId; }
        public String name() { return name; }
        public void setName(String name) {
            if (name != null && !name.isBlank()) {
                String t = name.trim();
                this.name = t.length() > 24 ? t.substring(0, 24) : t;
            }
        }
        public String worldName() { return worldName; }
        public int pulleyX() { return pulleyX; }
        public int pulleyY() { return pulleyY; }
        public int pulleyZ() { return pulleyZ; }
        public String pulleyBlockKey() { return blockKey(worldName, pulleyX, pulleyY, pulleyZ); }

        public ShaftSize shaftSize() { return shaftSize; }
        public void setShaftSize(ShaftSize size) {
            this.shaftSize = (size != null) ? size : ShaftSize.STANDARD_3X3;
            this.shaftOffsetX = clampOffset(this.shaftSize, this.shaftOffsetX);
            this.shaftOffsetZ = clampOffset(this.shaftSize, this.shaftOffsetZ);
        }
        public int shaftOffsetX() { return shaftOffsetX; }
        public int shaftOffsetZ() { return shaftOffsetZ; }
        public void setShaftOffset(int ox, int oz) {
            this.shaftOffsetX = clampOffset(this.shaftSize, ox);
            this.shaftOffsetZ = clampOffset(this.shaftSize, oz);
        }

        public CabinTheme theme() { return theme; }
        public void setTheme(CabinTheme theme) {
            if (theme != null) {
                this.theme = theme;
                this.unlockedThemes.add(theme);
            }
        }
        public Set<CabinTheme> unlockedThemes() { return unlockedThemes; }
        public boolean isThemeUnlocked(CabinTheme candidate) { return unlockedThemes.contains(candidate); }
        public void unlockTheme(CabinTheme candidate) { if (candidate != null) unlockedThemes.add(candidate); }

        public @Nullable UUID currentFloorId() { return currentFloorId; }
        public void setCurrentFloorId(@Nullable UUID id) { this.currentFloorId = id; }

        public AccessMode accessMode() { return accessMode; }
        public void setAccessMode(AccessMode mode) { if (mode != null) this.accessMode = mode; }

        public UUID ownerUuid() { return ownerUuid; }
        public @Nullable UUID squadId() { return squadId; }
        public void setSquadId(@Nullable UUID squadId) { this.squadId = squadId; }

        public boolean isMusicEnabled() { return musicEnabled; }
        public void setMusicEnabled(boolean enabled) { this.musicEnabled = enabled; }
        public @Nullable String musicPlaylist() { return musicPlaylist; }
        public void setMusicPlaylist(@Nullable String playlist) {
            this.musicPlaylist = (playlist != null && !playlist.isBlank()) ? playlist.trim() : null;
        }
        public int musicMinBlocks() { return musicMinBlocks; }
        public void setMusicMinBlocks(int blocks) { this.musicMinBlocks = Math.max(0, blocks); }

        public boolean isOverclockEnabled() { return overclockEnabled; }
        public void setOverclockEnabled(boolean enabled) { this.overclockEnabled = enabled; }
        public long createdAt() { return createdAt; }

        public List<ElevatorFloor> floors() { return floors; }
        public ShaftRuntime runtime() { return runtime; }

        public void sortFloorsDescending() {
            floors.sort(Comparator.comparingInt(ElevatorFloor::floorY).reversed());
        }

        public @Nullable ElevatorFloor findFloor(@Nullable UUID floorId) {
            if (floorId == null) return null;
            for (ElevatorFloor f : floors) {
                if (f.floorId().equals(floorId)) return f;
            }
            return null;
        }

        public @Nullable ElevatorFloor getCurrentFloor() {
            ElevatorFloor cur = findFloor(currentFloorId);
            if (cur != null) return cur;
            return floors.isEmpty() ? null : floors.get(floors.size() - 1);
        }

        public @Nullable ElevatorFloor findNearestFloor(double y) {
            ElevatorFloor best = null;
            double bestDist = Double.MAX_VALUE;
            for (ElevatorFloor f : floors) {
                double d = Math.abs(f.floorY() - y);
                if (d < bestDist) {
                    bestDist = d;
                    best = f;
                }
            }
            return best;
        }

        public void replaceFloor(ElevatorFloor updated) {
            for (int i = 0; i < floors.size(); i++) {
                if (floors.get(i).floorId().equals(updated.floorId())) {
                    floors.set(i, updated);
                    sortFloorsDescending();
                    return;
                }
            }
        }

        public boolean removeFloor(UUID floorId) {
            boolean removed = floors.removeIf(f -> f.floorId().equals(floorId));
            if (removed && floorId.equals(currentFloorId)) {
                currentFloorId = floors.isEmpty() ? null : floors.get(floors.size() - 1).floorId();
            }
            return removed;
        }

        public String encodeUnlockedThemes() {
            StringBuilder sb = new StringBuilder();
            for (CabinTheme t : unlockedThemes) {
                if (!sb.isEmpty()) sb.append(',');
                sb.append(t.name());
            }
            return sb.toString();
        }

        public static EnumSet<CabinTheme> decodeUnlockedThemes(@Nullable String raw) {
            EnumSet<CabinTheme> set = EnumSet.of(CabinTheme.WALNUT_BRASS);
            if (raw == null || raw.isBlank()) return set;
            for (String token : raw.split(",")) {
                if (token.isBlank()) continue;
                try {
                    set.add(CabinTheme.valueOf(token.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
            return set;
        }
    }

    public static String blockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + ":" + y + ":" + z;
    }
}
