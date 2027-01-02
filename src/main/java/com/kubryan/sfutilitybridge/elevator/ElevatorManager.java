package com.kubryan.sfutilitybridge.elevator;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.AccessMode;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CabinTheme;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.CallRequest;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.DoorFacing;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorFloor;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorShaft;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ElevatorState;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.PendingSafeReturn;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftRuntime;
import com.kubryan.sfutilitybridge.elevator.ElevatorModels.ShaftSize;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath.FloorValidationResult;
import com.kubryan.sfutilitybridge.elevator.ElevatorMotionMath.TripProfile;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平滑實體電梯核心狀態機、雙端互動路由、井道安全掃描與跨模組整合管理器。
 */
public final class ElevatorManager implements Listener, BridgeModule {

    public static final String USE_PERMISSION = "sfutilitybridge.elevator.use";
    public static final String ADMIN_PERMISSION = "sfutilitybridge.elevator.admin";

    private static final int DOOR_ANIM_TICKS = 10; // 0.5 秒平滑開關門
    private static final int CALL_QUEUE_LIMIT = 8;
    private static final long SHIFT_CONFIRM_WINDOW_MS = 2500L;
    private static final double AUTO_BOARD_RADIUS = 6.0;

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final NamespacedKey seatShaftKey;
    private final NamespacedKey anchorShaftKey;

    private final ElevatorRepository repository;
    private final ElevatorCabinRenderer renderer;
    private final ElevatorAudioService audioService;
    private final ElevatorSlimefunRegistry slimefunRegistry;

    // ==================== 設定快取 ====================
    private volatile boolean enabled = true;
    private volatile boolean use3dPackModels = true;
    private volatile boolean consumeCabinKitToUnlock = true;
    private volatile int maxShaftsPerClaim = 4;
    private volatile int maxActiveRidesGlobal = 20;
    private volatile int maxFloorsPerShaft = 16;
    private volatile int maxTravelHeight = 192;
    private volatile int minFloorGap = 3;
    private volatile int maxPanelHorizontalDistance = 4;
    private volatile double baseSpeed = 4.0;
    private volatile double overclockSpeed = 8.0;
    private volatile int fluxEnergyPerSecond = 16;
    private volatile int boardingCountdownSeconds = 2;
    private volatile int sleepDistanceBlocks = 48;
    private volatile int defaultMusicMinBlocks = 20;
    private volatile int musicPriority = 290;

    // ==================== 記憶體索引 ====================
    private record FloorRef(UUID shaftId, UUID floorId) {}

    private final Map<UUID, ElevatorShaft> shaftsById = new ConcurrentHashMap<>();
    private final Map<String, UUID> pulleyKeyToShaftId = new ConcurrentHashMap<>();
    private final Map<String, FloorRef> panelKeyToFloor = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> ridingPlayerToShaftId = new ConcurrentHashMap<>();
    private final Map<UUID, PendingSafeReturn> pendingReturns = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> wrenchSelectedShaft = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastShiftWarnMs = new ConcurrentHashMap<>();
    private final Set<UUID> programmaticEjects = ConcurrentHashMap.newKeySet();

    private @Nullable BukkitTask tickTask;
    private long tickCounter = 0L;

    public ElevatorManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.entityTagKey = new NamespacedKey("sfutilitybridge", "elevator_entity");
        this.seatShaftKey = new NamespacedKey("sfutilitybridge", "elevator_seat_shaft");
        this.anchorShaftKey = new NamespacedKey("sfutilitybridge", "elevator_anchor_shaft");
        this.repository = new ElevatorRepository(plugin, plugin.getDatabaseManager());
        this.renderer = new ElevatorCabinRenderer(plugin, entityTagKey, seatShaftKey, anchorShaftKey);
        this.renderer.setProgrammaticEjectHooks(programmaticEjects::add, programmaticEjects::remove);
        this.audioService = new ElevatorAudioService(plugin);
        this.slimefunRegistry = new ElevatorSlimefunRegistry(plugin, this);
        loadConfig();
    }

    // ==================== BridgeModule 與生命週期 ====================

    @Override
    public String id() { return "elevator"; }

    @Override
    public String displayName() { return "平滑實體電梯"; }

    public void initializeDatabase() {
        repository.initialize();
    }

    public void registerSlimefunItems() {
        slimefunRegistry.register();
    }

    public void start() {
        if (!enabled) return;
        sweepTaggedEntitiesInAllWorlds();
        loadFromRepository();
        startTickLoop();
    }

    @Override
    public void reload() {
        ejectAllPassengersSafely();
        renderer.despawnAll();
        loadConfig();
        if (!enabled) {
            stopTickLoop();
            return;
        }
        if (tickTask == null || tickTask.isCancelled()) {
            startTickLoop();
        }
        // 重載後喚醒周圍玩家附近的電梯視覺
        for (ElevatorShaft shaft : shaftsById.values()) {
            if (shaft.runtime().state() == ElevatorState.MOVING
                    || shaft.runtime().state() == ElevatorState.BOARDING
                    || shaft.runtime().state() == ElevatorState.CLOSING_DOOR
                    || shaft.runtime().state() == ElevatorState.OPENING_DOOR) {
                resetShaftToIdle(shaft);
            }
        }
    }

    public void shutdown() {
        stopTickLoop();
        ejectAllPassengersSafely();
        renderer.despawnAll();
        repository.saveAllSync(shaftsById.values(), pendingReturns);
        ridingPlayerToShaftId.clear();
        wrenchSelectedShaft.clear();
        lastShiftWarnMs.clear();
    }

    private void loadConfig() {
        FileConfiguration cfg = plugin.getConfig();
        String p = "elevator.";
        this.enabled = cfg.getBoolean(p + "enabled", true);
        this.use3dPackModels = cfg.getBoolean(p + "use-3d-pack-models", true);
        this.consumeCabinKitToUnlock = cfg.getBoolean(p + "consume-cabin-kit-to-unlock", true);
        this.maxShaftsPerClaim = Math.max(1, cfg.getInt(p + "max-shafts-per-claim", 4));
        this.maxActiveRidesGlobal = Math.max(1, cfg.getInt(p + "max-active-rides-global", 20));
        this.maxFloorsPerShaft = Math.max(2, cfg.getInt(p + "max-floors-per-shaft", 16));
        this.maxTravelHeight = Math.max(8, cfg.getInt(p + "max-travel-height", 192));
        this.minFloorGap = Math.max(3, cfg.getInt(p + "min-floor-gap", 3));
        this.maxPanelHorizontalDistance = Math.max(2, cfg.getInt(p + "max-panel-horizontal-distance", 4));
        this.baseSpeed = Math.max(1.0, cfg.getDouble(p + "base-speed-blocks-per-sec", 4.0));
        this.overclockSpeed = Math.max(baseSpeed, cfg.getDouble(p + "overclock-speed-blocks-per-sec", 8.0));
        this.fluxEnergyPerSecond = Math.max(0, cfg.getInt(p + "flux-energy-per-second", 16));
        this.boardingCountdownSeconds = Math.max(1, cfg.getInt(p + "boarding-countdown-seconds", 2));
        this.sleepDistanceBlocks = Math.max(16, cfg.getInt(p + "sleep-distance-blocks", 48));
        this.defaultMusicMinBlocks = Math.max(0, cfg.getInt(p + "default-music-min-blocks", 20));
        this.musicPriority = cfg.getInt(p + "music-priority", 290);
        this.audioService.setSoundsEnabled(cfg.getBoolean(p + "sounds.enabled", true));
        this.renderer.setUse3dPackModels(this.use3dPackModels);
    }

    private void loadFromRepository() {
        shaftsById.clear();
        pulleyKeyToShaftId.clear();
        panelKeyToFloor.clear();
        pendingReturns.clear();

        ElevatorRepository.LoadedData data = repository.loadAllSync();
        for (ElevatorShaft shaft : data.shafts()) {
            registerShaftInMemory(shaft);
            shaft.runtime().setState(ElevatorState.SLEEPING);
        }
        pendingReturns.putAll(data.pendingReturns());
        plugin.getLogger().info("[Elevator] 已載入 " + shaftsById.size() + " 部平滑實體電梯。");
    }

    private void registerShaftInMemory(ElevatorShaft shaft) {
        shaftsById.put(shaft.shaftId(), shaft);
        pulleyKeyToShaftId.put(shaft.pulleyBlockKey(), shaft.shaftId());
        for (ElevatorFloor f : shaft.floors()) {
            panelKeyToFloor.put(f.panelBlockKey(shaft.worldName()), new FloorRef(shaft.shaftId(), f.floorId()));
        }
    }

    public void saveAllAsync() {
        repository.saveAllAsync(shaftsById.values(), pendingReturns);
    }

    private void startTickLoop() {
        stopTickLoop();
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllShafts, 1L, 1L);
    }

    private void stopTickLoop() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    // ==================== Getters ====================

    public boolean isFeatureEnabled() { return enabled; }
    public boolean isUse3dPackModels() { return use3dPackModels; }
    public boolean isConsumeCabinKitToUnlock() { return consumeCabinKitToUnlock; }
    public double getBaseSpeed() { return baseSpeed; }
    public double getOverclockSpeed() { return overclockSpeed; }
    public int getFluxEnergyPerSecond() { return fluxEnergyPerSecond; }
    public int getBoardingCountdownSeconds() { return boardingCountdownSeconds; }
    public int getMusicPriority() { return musicPriority; }
    public int getMaxFloorsPerShaft() { return maxFloorsPerShaft; }
    public int getMaxShaftsPerClaim() { return maxShaftsPerClaim; }
    public Collection<ElevatorShaft> getAllShafts() { return shaftsById.values(); }
    public @Nullable ElevatorShaft getShaft(@Nullable UUID shaftId) { return (shaftId != null) ? shaftsById.get(shaftId) : null; }

    public @Nullable ElevatorShaft getRidingShaft(@Nullable Player player) {
        if (player == null) return null;
        UUID id = ridingPlayerToShaftId.get(player.getUniqueId());
        return (id != null) ? shaftsById.get(id) : null;
    }

    public void syncVisibilityForPlayer(@Nullable Player player) {
        renderer.syncVisibilityForPlayer(player);
    }

    public int cleanupOrphanEntities() {
        ejectAllPassengersSafely();
        renderer.despawnAll();
        int swept = sweepTaggedEntitiesInAllWorlds();
        for (ElevatorShaft shaft : shaftsById.values()) {
            resetShaftToIdle(shaft);
            shaft.runtime().setState(ElevatorState.SLEEPING);
        }
        return swept;
    }

    private int sweepTaggedEntitiesInAllWorlds() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)) {
                    entity.eject();
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    // ==================== 領地／小隊／靈魂／動作安全檢查 ====================

    public boolean isAdmin(Player player) {
        return player != null && (player.isOp() || player.hasPermission(ADMIN_PERMISSION) || player.hasPermission("sfutilitybridge.admin"));
    }

    public boolean hasUsePermission(Player player) {
        return player != null && (isAdmin(player) || player.hasPermission(USE_PERMISSION));
    }

    public boolean canBuildAt(Player player, Location loc) {
        if (isAdmin(player)) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) return true;
        Claim claim = cm.getClaimAt(loc);
        if (claim == null) return true;
        return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD);
    }

    public boolean canManageShaft(Player player, ElevatorShaft shaft) {
        if (player == null || shaft == null) return false;
        if (isAdmin(player) || shaft.ownerUuid().equals(player.getUniqueId())) return true;
        // 若領地管理員於自身領地內亦允許管理
        World w = Bukkit.getWorld(shaft.worldName());
        ClaimManager cm = plugin.getClaimManager();
        if (w != null && cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(shaft.worldName(), shaft.pulleyX(), shaft.pulleyZ());
            if (claim != null && cm.flagResolver().canManageClaim(player, claim)) {
                return true;
            }
        }
        return false;
    }

    public boolean canRideShaft(Player player, ElevatorShaft shaft) {
        if (player == null || shaft == null) return false;
        if (!hasUsePermission(player)) return false;
        boolean sameSquad = isSameSquad(shaft.ownerUuid(), player.getUniqueId());
        return ElevatorMotionMath.canRide(shaft.accessMode(), shaft.ownerUuid(), player.getUniqueId(), sameSquad, isAdmin(player));
    }

    private boolean isSameSquad(UUID ownerUuid, UUID playerUuid) {
        var sm = plugin.getSquadModule();
        if (sm == null || sm.getManager() == null || !sm.getManager().isEnabled()) return false;
        return sm.getManager().isSameSquad(ownerUuid, playerUuid);
    }

    private @Nullable UUID resolvePrimarySquadId(UUID playerUuid) {
        var sm = plugin.getSquadModule();
        if (sm == null || sm.getManager() == null || !sm.getManager().isEnabled()) return null;
        return sm.getManager().getPrimarySquadId(playerUuid).orElse(null);
    }

    /** 領地保護放行：允許具搭乘權限訪客點擊 PUBLIC / SQUAD 電梯呼叫面板 */
    public boolean shouldBypassLandUseProtection(Block block, Player player) {
        if (!enabled || block == null || player == null) return false;
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        FloorRef ref = panelKeyToFloor.get(key);
        if (ref != null) {
            ElevatorShaft shaft = shaftsById.get(ref.shaftId());
            return shaft != null && canRideShaft(player, shaft);
        }
        UUID shaftId = pulleyKeyToShaftId.get(key);
        if (shaftId != null) {
            ElevatorShaft shaft = shaftsById.get(shaftId);
            return shaft != null && (canManageShaft(player, shaft) || canRideShaft(player, shaft));
        }
        return false;
    }

    /** 領地保護放行：允許具搭乘權限訪客於領地內掛載電梯乘位（繞過 LandFlag.RIDING） */
    public boolean shouldBypassLandRidingProtection(Entity mount, Player player) {
        if (!enabled || mount == null || player == null) return false;
        UUID shaftId = renderer.getSeatShaftId(mount);
        if (shaftId == null) return false;
        ElevatorShaft shaft = shaftsById.get(shaftId);
        return shaft != null && canRideShaft(player, shaft);
    }

    private boolean isBlockedBySoulProjection(Player player) {
        var soul = plugin.getSoulProjectionManager();
        if (soul != null && soul.isProjecting(player)) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 靈魂出竅期間無法操作或搭乘電梯，請先回魂！"));
            return true;
        }
        return false;
    }

    private void preparePlayerForBoarding(Player player) {
        var pose = plugin.getPoseManager();
        if (pose != null) {
            pose.clearPose(player);
        }
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
    }

    // ==================== Slimefun 方塊放置／互動／拆除 ====================

    public boolean handlePulleyPlaced(Player player, Block block) {
        if (!enabled) return true;
        if (isBlockedBySoulProjection(player)) return false;
        if (!hasUsePermission(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限建置實體電梯。"));
            return false;
        }
        if (!canBuildAt(player, block.getLocation())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有此領地的建造權限。"));
            return false;
        }
        // 檢查單領地電梯上限
        ClaimManager cm = plugin.getClaimManager();
        if (!isAdmin(player) && cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                int count = countShaftsInClaim(claim);
                if (count >= maxShaftsPerClaim) {
                    audioService.playError(player);
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&c[電梯] 此領地已達電梯上限（&f" + count + " / " + maxShaftsPerClaim + " &c部）。"));
                    return false;
                }
            }
        }

        UUID shaftId = UUID.randomUUID();
        int[] initialCompactOffset = ElevatorMotionMath.resolveInitialOffsetFromYaw(player.getLocation().getYaw());
        ElevatorShaft shaft = new ElevatorShaft(
                shaftId,
                "實體電梯 #" + (shaftsById.size() + 1),
                block.getWorld().getName(),
                block.getX(), block.getY(), block.getZ(),
                ShaftSize.STANDARD_3X3,
                initialCompactOffset[0], initialCompactOffset[1],
                CabinTheme.WALNUT_BRASS,
                List.of(CabinTheme.WALNUT_BRASS),
                null,
                AccessMode.PUBLIC,
                player.getUniqueId(),
                resolvePrimarySquadId(player.getUniqueId()),
                false,
                null,
                defaultMusicMinBlocks,
                true,
                System.currentTimeMillis()
        );
        registerShaftInMemory(shaft);
        wrenchSelectedShaft.put(player.getUniqueId(), shaftId);
        saveAllAsync();

        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 已建立平滑實體電梯「&f" + shaft.name() + "&a」（預設 3×3 井道，最多 4 人）。\n"
                        + "&7請在各樓層門旁放置「&e樓層呼叫面板&7」，再手持「&a電梯調校扳手&7」點擊面板完成綁定！"));
        showShaftPreview(player, shaft);
        return true;
    }

    public boolean canBreakElevatorBlock(Player player, Block block) {
        if (!enabled || isAdmin(player)) return true;
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        UUID shaftId = pulleyKeyToShaftId.get(key);
        if (shaftId != null) {
            ElevatorShaft shaft = shaftsById.get(shaftId);
            if (shaft != null && !canManageShaft(player, shaft)) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 只有電梯擁有者或領地管理員可以拆除捲揚機主機。"));
                return false;
            }
            return true;
        }
        FloorRef ref = panelKeyToFloor.get(key);
        if (ref != null) {
            ElevatorShaft shaft = shaftsById.get(ref.shaftId());
            if (shaft != null && !canManageShaft(player, shaft)) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 只有電梯擁有者或領地管理員可以拆除已綁定的呼叫面板。"));
                return false;
            }
        }
        return true;
    }

    public void handlePulleyBroken(Block block, @Nullable Player actor) {
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        UUID shaftId = pulleyKeyToShaftId.remove(key);
        if (shaftId == null) return;
        dismantleShaftInternal(shaftId, actor, false);
    }

    public void handlePanelBroken(Block block, @Nullable Player actor) {
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        FloorRef ref = panelKeyToFloor.remove(key);
        if (ref == null) return;
        ElevatorShaft shaft = shaftsById.get(ref.shaftId());
        if (shaft == null) return;
        ElevatorFloor removed = shaft.findFloor(ref.floorId());
        if (shaft.removeFloor(ref.floorId())) {
            if (shaft.runtime().state() != ElevatorState.SLEEPING) {
                renderer.updateVisual(shaft, true);
            }
            saveAllAsync();
            if (actor != null && removed != null) {
                actor.sendMessage(BaseMenu.colorizeItemText(
                        "&e[電梯] 已解除並移除樓層「&f" + removed.floorName() + "&e」之綁定。"));
            }
        }
    }

    public void handlePulleyInteract(Player player, Block block) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        if (!hasUsePermission(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限使用實體電梯。"));
            return;
        }
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        UUID shaftId = pulleyKeyToShaftId.get(key);
        if (shaftId == null) {
            // 若是舊方塊尚未記錄，自動補建
            if (!handlePulleyPlaced(player, block)) return;
            shaftId = pulleyKeyToShaftId.get(key);
        }
        ElevatorShaft shaft = shaftsById.get(shaftId);
        if (shaft == null) return;

        if (ElevatorSlimefunRegistry.isHoldingWrench(player)) {
            if (!canManageShaft(player, shaft)) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限調校此電梯。"));
                return;
            }
            wrenchSelectedShaft.put(player.getUniqueId(), shaft.shaftId());
            showShaftPreview(player, shaft);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a[電梯] 已選取電梯「&f" + shaft.name() + "&a」（" + shaft.shaftSize().displayName()
                            + "，已綁定 " + shaft.floors().size() + " 層）。點擊樓層呼叫面板即可綁定，或點開下方選單管理。"));
            openManageUI(player, shaft, null);
            return;
        }

        if (ElevatorSlimefunRegistry.isHoldingCabinKit(player)) {
            if (!canManageShaft(player, shaft)) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 只有電梯擁有者或管理員可更換轎廂主題。"));
                return;
            }
            switchTheme(player, shaft, shaft.theme().next());
            return;
        }

        if (canManageShaft(player, shaft)) {
            openManageUI(player, shaft, null);
        } else if (canRideShaft(player, shaft)) {
            openFloorUI(player, shaft, shaft.getCurrentFloor());
        } else {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 此電梯設為「" + shaft.accessMode().displayName() + "」，你無權操作。"));
        }
    }

    public void handlePanelInteract(Player player, Block block) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        if (!hasUsePermission(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限使用實體電梯。"));
            return;
        }
        String key = ElevatorModels.blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        FloorRef ref = panelKeyToFloor.get(key);

        // 1. 手持調校扳手 → 綁定未綁定面板，或開啟該樓層管理選單
        if (ElevatorSlimefunRegistry.isHoldingWrench(player)) {
            if (ref == null) {
                bindPanelWithWrench(player, block);
            } else {
                ElevatorShaft shaft = shaftsById.get(ref.shaftId());
                if (shaft == null) {
                    panelKeyToFloor.remove(key);
                    bindPanelWithWrench(player, block);
                    return;
                }
                if (!canManageShaft(player, shaft)) {
                    audioService.playError(player);
                    player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限管理此電梯。"));
                    return;
                }
                wrenchSelectedShaft.put(player.getUniqueId(), shaft.shaftId());
                showShaftPreview(player, shaft);
                openManageUI(player, shaft, shaft.findFloor(ref.floorId()));
            }
            return;
        }

        // 2. 未綁定面板提示
        if (ref == null) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[電梯] 此樓層呼叫面板尚未綁定！請手持「&a電梯調校扳手&e」先點擊頂部捲揚機，再點擊此面板。"));
            return;
        }

        ElevatorShaft shaft = shaftsById.get(ref.shaftId());
        if (shaft == null) {
            panelKeyToFloor.remove(key);
            return;
        }
        ElevatorFloor floor = shaft.findFloor(ref.floorId());
        if (floor == null) {
            panelKeyToFloor.remove(key);
            return;
        }

        // 3. 手持轎廂主題套件 → 快速切換下一套主題
        if (ElevatorSlimefunRegistry.isHoldingCabinKit(player) && canManageShaft(player, shaft)) {
            switchTheme(player, shaft, shaft.theme().next());
            return;
        }

        if (!canRideShaft(player, shaft)) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 此電梯權限為「" + shaft.accessMode().displayName() + "」，你無權搭乘。"));
            return;
        }

        // 若該電梯正在本層登車倒數，允許隊友一鍵直接共乘上車！
        if (shaft.runtime().state() == ElevatorState.BOARDING
                && floor.floorId().equals(shaft.currentFloorId())
                && !ridingPlayerToShaftId.containsKey(player.getUniqueId())) {
            if (tryBoardPlayerDuringCountdown(player, shaft)) {
                return;
            }
        }

        openFloorUI(player, shaft, floor);
    }

    public void handleWrenchAirUse(Player player) {
        UUID prev = wrenchSelectedShaft.remove(player.getUniqueId());
        if (prev != null) {
            player.sendActionBar(BaseMenu.colorizeItemText("&7[電梯] 已清除調校扳手選取狀態。"));
        } else {
            openOverviewUI(player);
        }
    }

    private void bindPanelWithWrench(Player player, Block panelBlock) {
        UUID selectedId = wrenchSelectedShaft.get(player.getUniqueId());
        ElevatorShaft shaft = (selectedId != null) ? shaftsById.get(selectedId) : null;
        if (shaft == null) {
            // 自動尋找同世界水平 6 格內最近的一部自有捲揚機，降低多步驟門檻
            shaft = findNearestManagedPulley(player, panelBlock.getLocation(), maxPanelHorizontalDistance + 2);
        }
        if (shaft == null) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[電梯] 請先手持「電梯調校扳手」點擊頂部「電梯捲揚機主機」以選取目標電梯！"));
            return;
        }
        if (!shaft.worldName().equals(panelBlock.getWorld().getName())) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 樓層面板必須與捲揚機位於相同世界。"));
            return;
        }
        if (!canManageShaft(player, shaft) || !canBuildAt(player, panelBlock.getLocation())) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限將此面板綁定至該電梯。"));
            return;
        }

        // 自動偵測面板前方 1 格且腳下實心方塊之安全出口落腳點
        Location safeExit = detectSafeExitLocation(panelBlock, player, shaft);
        int candidateFloorY = safeExit.getBlockY();

        FloorValidationResult validation = ElevatorMotionMath.validateNewFloor(
                shaft.pulleyX(), shaft.pulleyY(), shaft.pulleyZ(),
                shaft.shaftSize(), shaft.shaftOffsetX(), shaft.shaftOffsetZ(),
                shaft.floors(),
                panelBlock.getX(), panelBlock.getY(), panelBlock.getZ(),
                candidateFloorY,
                maxFloorsPerShaft, maxTravelHeight, minFloorGap, maxPanelHorizontalDistance
        );
        if (!validation.isOk()) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 綁定失敗：" + validation.detail()));
            return;
        }

        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        DoorFacing doorFacing = ElevatorMotionMath.computeDoorFacing(cx, cz, safeExit.getX(), safeExit.getZ());

        String defaultName = suggestFloorName(shaft, candidateFloorY);
        ElevatorFloor floor = new ElevatorFloor(
                UUID.randomUUID(),
                shaft.shaftId(),
                panelBlock.getX(), panelBlock.getY(), panelBlock.getZ(),
                safeExit.getX(), safeExit.getY(), safeExit.getZ(),
                safeExit.getYaw(),
                defaultName,
                candidateFloorY,
                doorFacing
        );

        shaft.floors().add(floor);
        shaft.sortFloorsDescending();
        panelKeyToFloor.put(floor.panelBlockKey(shaft.worldName()), new FloorRef(shaft.shaftId(), floor.floorId()));

        // 若為第一層樓，立即停靠於該層
        if (shaft.floors().size() == 1) {
            shaft.setCurrentFloorId(floor.floorId());
            shaft.runtime().setCurrentY(floor.floorY());
            shaft.runtime().setActiveDoorFacing(floor.doorFacing());
            shaft.runtime().setDoorOpenProgress(1.0);
            shaft.runtime().setState(ElevatorState.IDLE);
        }
        renderer.updateVisual(shaft, true);
        saveAllAsync();

        audioService.playArrivalDing(panelBlock.getLocation().add(0.5, 0.5, 0.5));
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 已將樓層「&f" + floor.floorName() + "&a」(Y=" + floor.floorY()
                        + "，開門朝向：" + floor.doorFacing().displayName() + ") 綁定至「&f" + shaft.name() + "&a」！\n"
                        + "&7可隨時站到理想出口位開啟管理選單點「重設本層出口點」。"));
    }

    private Location detectSafeExitLocation(Block panelBlock, Player player, ElevatorShaft shaft) {
        // 優先測試玩家面向面板的站立側，再測試面板四個水平相鄰格
        World world = panelBlock.getWorld();
        BlockFace[] order = {
                player.getFacing().getOppositeFace(),
                BlockFace.SOUTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.WEST
        };
        for (BlockFace face : order) {
            if (face == BlockFace.UP || face == BlockFace.DOWN || face == BlockFace.SELF) continue;
            Block front = panelBlock.getRelative(face);
            // 往下掃 0..2 格找到有實心腳下支撐且頭頂 2 格可通行的位置
            for (int dy = 0; dy >= -2; dy--) {
                Block feet = world.getBlockAt(front.getX(), front.getY() + dy, front.getZ());
                Block head = feet.getRelative(BlockFace.UP);
                Block ground = feet.getRelative(BlockFace.DOWN);
                if (feet.isPassable() && head.isPassable() && !ground.isPassable()) {
                    float yaw = faceToYaw(face);
                    return new Location(world, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, yaw, 0f);
                }
            }
        }
        // 後備：直接使用玩家當前站立位置
        Location pLoc = player.getLocation();
        return new Location(world, pLoc.getBlockX() + 0.5, pLoc.getBlockY(), pLoc.getBlockZ() + 0.5, pLoc.getYaw(), 0f);
    }

    private static float faceToYaw(BlockFace face) {
        return switch (face) {
            case SOUTH -> 0f;
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> -90f;
            default -> 0f;
        };
    }

    private static String suggestFloorName(ElevatorShaft shaft, int floorY) {
        int index = shaft.floors().size() + 1;
        return index + "F";
    }

    // ==================== 呼叫、排隊、兩段式接送與管理操作 ====================

    /**
     * 玩家從 {@code sourceFloor} 呼叫並選擇目標樓層 {@code targetFloor}（{@code targetFloor == null} 代表純呼叫空車到本層）。
     */
    public void requestFloorTrip(
            Player player,
            ElevatorShaft shaft,
            ElevatorFloor sourceFloor,
            @Nullable ElevatorFloor targetFloor
    ) {
        if (!enabled || player == null || shaft == null || sourceFloor == null) return;
        if (isBlockedBySoulProjection(player)) return;
        if (!canRideShaft(player, shaft)) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限搭乘此電梯。"));
            return;
        }
        if (shaft.floors().size() < 2 && targetFloor != null) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 請至少綁定 2 個樓層後再使用搭乘功能。"));
            return;
        }
        UUID destId = (targetFloor != null && !targetFloor.floorId().equals(sourceFloor.floorId()))
                ? targetFloor.floorId()
                : null;

        ShaftRuntime rt = shaft.runtime();
        rt.markNearbyPlayer();

        // 若正於本層登車倒數且玩家點擊前往目前目的層，直接共乘上車
        if (rt.state() == ElevatorState.BOARDING && sourceFloor.floorId().equals(shaft.currentFloorId())) {
            tryBoardPlayerDuringCountdown(player, shaft);
            return;
        }

        // 若電梯忙碌中（運行／開關門／他層登車），加入簡易呼叫佇列
        if (rt.isBusy()) {
            if (rt.callQueue().size() >= CALL_QUEUE_LIMIT) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 呼叫佇列已滿，請稍候片刻再試。"));
                return;
            }
            // 避免同一呼叫者重複塞入相同起終點
            for (CallRequest q : rt.callQueue()) {
                if (q.pickupFloorId().equals(sourceFloor.floorId())
                        && java.util.Objects.equals(q.destinationFloorId(), destId)) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&e[電梯] 該樓層已在呼叫佇列中，請稍候。"));
                    return;
                }
            }
            rt.callQueue().addLast(new CallRequest(sourceFloor.floorId(), destId, player.getUniqueId(), System.currentTimeMillis()));
            ElevatorFloor curTarget = shaft.findFloor(rt.activeTargetFloorId());
            String busyHint = (curTarget != null) ? ("正前往「" + curTarget.floorName() + "」") : "運行中";
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[電梯] 目前" + busyHint + "，已將你的呼叫加入排隊（順位 #" + rt.callQueue().size() + "）！"));
            return;
        }

        // 電梯目前 IDLE 或 SLEEPING：立即啟動
        if (rt.state() == ElevatorState.SLEEPING) {
            rt.setState(ElevatorState.IDLE);
            renderer.updateVisual(shaft, false);
        }
        dispatchCallRequest(shaft, new CallRequest(sourceFloor.floorId(), destId, player.getUniqueId(), System.currentTimeMillis()));
    }

    private void dispatchCallRequest(ElevatorShaft shaft, CallRequest req) {
        ElevatorFloor pickup = shaft.findFloor(req.pickupFloorId());
        if (pickup == null) return;
        ShaftRuntime rt = shaft.runtime();
        ElevatorFloor cur = shaft.getCurrentFloor();
        boolean alreadyAtPickup = (cur != null && cur.floorId().equals(pickup.floorId())
                && Math.abs(rt.currentY() - pickup.floorY()) < 0.35);

        if (alreadyAtPickup) {
            if (req.destinationFloorId() == null) {
                // 已在本層且純叫車：確保門開啟並叮咚提示
                rt.setActiveDoorFacing(pickup.doorFacing());
                if (rt.doorOpenProgress() < 0.9) {
                    beginOpeningDoor(shaft, false, false);
                } else {
                    audioService.playArrivalDing(cabinCenterLocation(shaft));
                }
                return;
            }
            // 已在本層且已選目標層 → 直接進入 2 秒登車視窗並登車
            startBoardingWindow(shaft, pickup, req.destinationFloorId(), req.callerUuid());
        } else {
            // 不在本層 → 先空車開往 pickup 樓層，抵達後自動開門＋開啟 2 秒登車視窗（兩段式接送！）
            ElevatorFloor blockCheckFloor = pickup;
            Block blocker = scanShaftClearance(shaft, rt.currentY(), blockCheckFloor.floorY());
            if (blocker != null) {
                notifyShaftBlocked(shaft, req.callerUuid(), blocker);
                return;
            }
            rt.setActiveTargetFloorId(pickup.floorId());
            rt.setPendingDestinationFloorId(req.destinationFloorId());
            rt.setActiveCallerUuid(req.callerUuid());
            if (rt.doorOpenProgress() > 0.05) {
                beginClosingDoor(shaft);
            } else {
                beginMoving(shaft, pickup);
            }
            if (req.callerUuid() != null) {
                Player caller = Bukkit.getPlayer(req.callerUuid());
                if (caller != null && caller.isOnline()) {
                    ElevatorFloor dest = shaft.findFloor(req.destinationFloorId());
                    String destHint = (dest != null) ? ("，抵達後將開啟 " + boardingCountdownSeconds + " 秒登車前往「" + dest.floorName() + "」") : "";
                    caller.sendActionBar(BaseMenu.colorizeItemText(
                            "&b[電梯] 正在呼叫轎廂前來「&f" + pickup.floorName() + "&b」" + destHint));
                }
            }
        }
    }

    private void startBoardingWindow(
            ElevatorShaft shaft,
            ElevatorFloor pickupFloor,
            UUID destinationFloorId,
            @Nullable UUID callerUuid
    ) {
        ShaftRuntime rt = shaft.runtime();
        rt.setActiveDoorFacing(pickupFloor.doorFacing());
        rt.setDoorOpenProgress(1.0);
        rt.setActiveTargetFloorId(destinationFloorId);
        rt.setPendingDestinationFloorId(destinationFloorId);
        rt.setActiveCallerUuid(callerUuid);
        rt.setState(ElevatorState.BOARDING);
        int ticks = boardingCountdownSeconds * 20;
        rt.setPhaseTotalTicks(ticks);
        rt.setPhaseTicksRemaining(ticks);
        renderer.updateVisual(shaft, false);
        renderer.syncDoorAnimation(shaft, false);

        // 若發起人在本層 6 格內，立即自動登車
        if (callerUuid != null) {
            Player caller = Bukkit.getPlayer(callerUuid);
            if (caller != null && caller.isOnline()
                    && caller.getWorld().getName().equals(shaft.worldName())
                    && distanceToExit(caller.getLocation(), pickupFloor) <= AUTO_BOARD_RADIUS) {
                tryBoardPlayerDuringCountdown(caller, shaft);
            }
        }

        // 通知附近隊友／同層玩家可點擊共乘
        ElevatorFloor dest = shaft.findFloor(destinationFloorId);
        String destName = (dest != null) ? dest.floorName() : "?";
        World world = Bukkit.getWorld(shaft.worldName());
        if (world != null) {
            Location center = cabinCenterLocation(shaft);
            for (Player p : world.getPlayers()) {
                if (p.getLocation().distanceSquared(center) <= 64.0 && canRideShaft(p, shaft)) {
                    if (!rt.riderUuids().contains(p.getUniqueId())) {
                        p.sendActionBar(BaseMenu.colorizeItemText(
                                "&e[電梯] 即將於 " + boardingCountdownSeconds + " 秒後前往「&f" + destName
                                        + "&e」，點擊面板或轎廂即可共乘！"));
                    }
                }
            }
        }
    }

    public boolean tryBoardPlayerDuringCountdown(Player player, ElevatorShaft shaft) {
        if (isBlockedBySoulProjection(player)) return false;
        ShaftRuntime rt = shaft.runtime();
        if (rt.state() != ElevatorState.BOARDING) return false;
        if (rt.riderUuids().contains(player.getUniqueId())) return true;
        if (ridingPlayerToShaftId.containsKey(player.getUniqueId())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 你目前已在另一部電梯上。"));
            return false;
        }
        if (rt.riderUuids().size() >= shaft.shaftSize().maxPassengers()) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[電梯] 本班轎廂已滿員（最多 " + shaft.shaftSize().maxPassengers() + " 人），請等候下一班！"));
            return false;
        }
        preparePlayerForBoarding(player);
        if (!renderer.seatPlayer(shaft, player)) {
            return false;
        }
        rt.riderUuids().add(player.getUniqueId());
        ridingPlayerToShaftId.put(player.getUniqueId(), shaft.shaftId());
        ElevatorFloor dest = shaft.findFloor(rt.pendingDestinationFloorId());
        String destName = (dest != null) ? dest.floorName() : "?";
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&a[電梯] 已登車（" + rt.riderUuids().size() + "/" + shaft.shaftSize().maxPassengers()
                        + "）&7→ 即將前往「&f" + destName + "&7」"));
        return true;
    }

    // ==================== 狀態機主迴圈（每 tick） ====================

    private void tickAllShafts() {
        if (!enabled) return;
        tickCounter++;
        boolean updateDisplays = (tickCounter % 2 == 0);
        boolean checkSleep = (tickCounter % 20 == 0);

        for (ElevatorShaft shaft : shaftsById.values()) {
            tickShaft(shaft, updateDisplays, checkSleep);
        }
    }

    private void tickShaft(ElevatorShaft shaft, boolean updateDisplays, boolean checkSleep) {
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null) return;
        ShaftRuntime rt = shaft.runtime();

        // 每 20 ticks 掃描 48 格休眠護欄
        if (checkSleep) {
            boolean playerNear = hasPlayerNearby(world, shaft, sleepDistanceBlocks);
            if (playerNear) {
                rt.markNearbyPlayer();
                if (rt.state() == ElevatorState.SLEEPING) {
                    rt.setState(ElevatorState.IDLE);
                    renderer.updateVisual(shaft, false);
                }
            } else if (rt.state() == ElevatorState.IDLE && rt.callQueue().isEmpty() && rt.riderUuids().isEmpty()) {
                if (System.currentTimeMillis() - rt.lastNearbyPlayerMs() >= 5_000L) {
                    renderer.despawn(shaft.shaftId());
                    rt.setState(ElevatorState.SLEEPING);
                    return;
                }
            }
        }

        switch (rt.state()) {
            case SLEEPING -> {
                // 休眠中零實體、零更新
            }
            case IDLE -> {
                if (!rt.callQueue().isEmpty()) {
                    CallRequest next = rt.callQueue().pollFirst();
                    if (next != null) {
                        dispatchCallRequest(shaft, next);
                    }
                } else if (updateDisplays && !renderer.isVisualActive(shaft.shaftId())) {
                    renderer.updateVisual(shaft, false);
                }
            }
            case OPENING_DOOR -> tickOpeningDoor(shaft);
            case BOARDING -> tickBoarding(shaft, updateDisplays);
            case CLOSING_DOOR -> tickClosingDoor(shaft);
            case MOVING -> tickMoving(shaft, updateDisplays);
        }
    }

    private void beginOpeningDoor(ElevatorShaft shaft, boolean releasePassengers, boolean startBoardingAfter) {
        ShaftRuntime rt = shaft.runtime();
        rt.setState(ElevatorState.OPENING_DOOR);
        rt.setPhaseTotalTicks(DOOR_ANIM_TICKS);
        rt.setPhaseTicksRemaining(DOOR_ANIM_TICKS);
        rt.setReleasePassengersAfterOpen(releasePassengers);
        rt.setStartBoardingAfterOpen(startBoardingAfter);
        rt.setDoorOpenProgress(1.0); // 目標全開，以 8-tick 平滑補間滑開
        renderer.updateVisual(shaft, false);
        renderer.syncDoorAnimation(shaft, true);
        audioService.playDoorOpen(cabinCenterLocation(shaft));
    }

    private void tickOpeningDoor(ElevatorShaft shaft) {
        ShaftRuntime rt = shaft.runtime();
        int rem = rt.phaseTicksRemaining() - 1;
        rt.setPhaseTicksRemaining(rem);
        if (!rt.riderUuids().isEmpty()) {
            renderer.tickSeats(shaft);
        }
        if (rem > 0) return;

        // 開門完畢
        ElevatorFloor curFloor = shaft.getCurrentFloor();
        if (rt.releasePassengersAfterOpen()) {
            rt.setReleasePassengersAfterOpen(false);
            releaseAllRidersToFloor(shaft, curFloor);
        }

        if (rt.startBoardingAfterOpen() && curFloor != null && rt.pendingDestinationFloorId() != null) {
            rt.setStartBoardingAfterOpen(false);
            startBoardingWindow(shaft, curFloor, rt.pendingDestinationFloorId(), rt.activeCallerUuid());
            return;
        }
        rt.setStartBoardingAfterOpen(false);
        rt.setActiveTargetFloorId(null);
        rt.setPendingDestinationFloorId(null);
        rt.setActiveCallerUuid(null);
        rt.setState(ElevatorState.IDLE);
        renderer.updateVisual(shaft, false);
    }

    private void tickBoarding(ElevatorShaft shaft, boolean updateDisplays) {
        ShaftRuntime rt = shaft.runtime();
        pruneOfflineRiders(shaft);
        if (!rt.riderUuids().isEmpty()) {
            renderer.tickSeats(shaft);
        }
        int rem = rt.phaseTicksRemaining() - 1;
        rt.setPhaseTicksRemaining(rem);

        if (rem > 0) {
            if (rem % 20 == 0) {
                int secLeft = rem / 20;
                audioService.playBoardingTick(cabinCenterLocation(shaft), secLeft);
                if (updateDisplays) {
                    renderer.updateVisual(shaft, false);
                }
            }
            return;
        }

        // 登車倒數結束：檢查是否仍有人搭乘或有明確目標層
        UUID destId = rt.pendingDestinationFloorId();
        ElevatorFloor dest = shaft.findFloor(destId);
        ElevatorFloor cur = shaft.getCurrentFloor();
        if (dest == null || (cur != null && cur.floorId().equals(dest.floorId()))) {
            releaseAllRidersToFloor(shaft, cur);
            resetShaftToIdle(shaft);
            return;
        }
        // 若兩段式叫車抵達後沒有任何人上車（發起人離開），則取消第二段並留在該層
        if (rt.riderUuids().isEmpty()) {
            resetShaftToIdle(shaft);
            return;
        }

        // 出發前井道淨空掃描
        Block blocker = scanShaftClearance(shaft, rt.currentY(), dest.floorY());
        if (blocker != null) {
            notifyShaftBlocked(shaft, rt.activeCallerUuid(), blocker);
            releaseAllRidersToFloor(shaft, cur);
            resetShaftToIdle(shaft);
            return;
        }

        // 檢查全服同時運行上限
        if (countActiveMovingShafts() >= maxActiveRidesGlobal) {
            rt.setPhaseTicksRemaining(20);
            for (UUID rid : rt.riderUuids()) {
                Player p = Bukkit.getPlayer(rid);
                if (p != null && p.isOnline()) {
                    p.sendActionBar(BaseMenu.colorizeItemText("&e[電梯] 全服電梯運行繁忙中，將於 1 秒後自動發車..."));
                }
            }
            return;
        }

        rt.setActiveTargetFloorId(dest.floorId());
        rt.setPendingDestinationFloorId(null);
        beginClosingDoor(shaft);
    }

    private void beginClosingDoor(ElevatorShaft shaft) {
        ShaftRuntime rt = shaft.runtime();
        rt.setState(ElevatorState.CLOSING_DOOR);
        rt.setPhaseTotalTicks(DOOR_ANIM_TICKS);
        rt.setPhaseTicksRemaining(DOOR_ANIM_TICKS);
        rt.setDoorOpenProgress(0.0); // 目標全關，以 8-tick 平滑補間合攏
        renderer.syncDoorAnimation(shaft, true);
        audioService.playDoorClose(cabinCenterLocation(shaft));
    }

    private void tickClosingDoor(ElevatorShaft shaft) {
        ShaftRuntime rt = shaft.runtime();
        pruneOfflineRiders(shaft);
        if (!rt.riderUuids().isEmpty()) {
            renderer.tickSeats(shaft);
        }
        int rem = rt.phaseTicksRemaining() - 1;
        rt.setPhaseTicksRemaining(rem);
        if (rem > 0) return;

        ElevatorFloor target = shaft.findFloor(rt.activeTargetFloorId());
        if (target == null) {
            releaseAllRidersToFloor(shaft, shaft.getCurrentFloor());
            resetShaftToIdle(shaft);
            return;
        }
        beginMoving(shaft, target);
    }

    private void beginMoving(ElevatorShaft shaft, ElevatorFloor target) {
        ShaftRuntime rt = shaft.runtime();
        double startY = rt.currentY();
        double endY = target.floorY();
        double distance = Math.abs(endY - startY);

        boolean canOverclock = shaft.isOverclockEnabled()
                && fluxEnergyPerSecond > 0
                && getPulleyCharge(shaft) >= fluxEnergyPerSecond;
        double nominalSpeed = canOverclock ? overclockSpeed : baseSpeed;
        TripProfile profile = ElevatorMotionMath.buildTripProfile(distance, nominalSpeed);

        rt.setState(ElevatorState.MOVING);
        rt.setLastPassedFloorId(shaft.currentFloorId());
        rt.setTripStartY(startY);
        rt.setTripEndY(endY);
        rt.setTripElapsedSec(0.0);
        rt.setTripTotalSec(profile.totalSec());
        rt.setTripNominalSpeed(nominalSpeed);
        rt.setTripOverclocked(canOverclock);
        rt.setTripEnergyAccumulator(0.0);
        rt.setTripMusicTravelBlocks(rt.riderUuids().isEmpty() ? 0.0 : distance);

        audioService.playMotorStart(cabinCenterLocation(shaft), canOverclock);
        renderer.updateVisual(shaft, false);

        // 即時通知音樂協調器（繞過 1500ms 去抖動）
        for (UUID rid : rt.riderUuids()) {
            Player p = Bukkit.getPlayer(rid);
            if (p != null && p.isOnline()) {
                refreshMusicForPlayer(p);
                String speedBadge = canOverclock ? "&6⚡ 2× 超頻直達" : "&7基礎速度";
                p.sendActionBar(BaseMenu.colorizeItemText(
                        "&b[電梯] 正在前往「&f" + target.floorName() + "&b」&8(" + speedBadge + "&8)"));
            }
        }
    }

    private void tickMoving(ElevatorShaft shaft, boolean updateDisplays) {
        ShaftRuntime rt = shaft.runtime();
        pruneOfflineRiders(shaft);

        double dt = 0.05; // 1 tick = 0.05s
        double timeAdvance = dt;

        // 電力超頻每秒扣電；若中途電量耗盡，平滑降回基礎速（調整時間推進比例，零位置跳變）
        if (rt.tripOverclocked() && fluxEnergyPerSecond > 0) {
            double acc = rt.tripEnergyAccumulator() + dt * fluxEnergyPerSecond;
            int consumeNow = (int) Math.floor(acc);
            if (consumeNow > 0) {
                if (consumePulleyEnergy(shaft, consumeNow)) {
                    rt.setTripEnergyAccumulator(acc - consumeNow);
                } else {
                    rt.setTripOverclocked(false);
                    rt.setTripEnergyAccumulator(0.0);
                    Player owner = Bukkit.getPlayer(shaft.ownerUuid());
                    if (owner != null && owner.isOnline()) {
                        owner.sendActionBar(BaseMenu.colorizeItemText(
                                "&e[電梯] 「" + shaft.name() + "」捲揚機電力耗盡，已平滑降回基礎速度運行。"));
                    }
                }
            } else {
                rt.setTripEnergyAccumulator(acc);
            }
        }
        if (!rt.tripOverclocked() && rt.tripNominalSpeed() > baseSpeed + 0.01) {
            timeAdvance = dt * (baseSpeed / rt.tripNominalSpeed());
        }

        double nextElapsed = rt.tripElapsedSec() + timeAdvance;
        rt.setTripElapsedSec(nextElapsed);

        double prevY = rt.currentY();
        double dist = Math.abs(rt.tripEndY() - rt.tripStartY());
        TripProfile profile = ElevatorMotionMath.buildTripProfile(dist, rt.tripNominalSpeed());
        double newY = ElevatorMotionMath.sampleY(rt.tripStartY(), rt.tripEndY(), profile, nextElapsed);
        rt.setCurrentY(newY);

        boolean movingUp = rt.tripEndY() >= rt.tripStartY();

        // 偵測即時經過中間樓層：更新壁掛數位屏與轎廂指示牌＋輕脆過層微音＋ActionBar 跳層數
        checkIntermediateFloorPass(shaft, prevY, newY, movingUp);

        if (!rt.riderUuids().isEmpty()) {
            renderer.tickSeats(shaft);
        }
        if (updateDisplays) {
            renderer.updateVisual(shaft, false);
            renderer.spinPulleyDrum(shaft, movingUp, rt.tripOverclocked());
        }
        if (tickCounter % 4 == 0) {
            renderer.spawnRideEffects(shaft);
        }
        if (tickCounter % 12 == 0) {
            audioService.playMotorHum(cabinCenterLocation(shaft), rt.tripOverclocked());
        }

        // 抵達目標樓層
        if (nextElapsed >= rt.tripTotalSec()) {
            rt.setCurrentY(rt.tripEndY());
            UUID arrivedFloorId = rt.activeTargetFloorId();
            ElevatorFloor arrived = shaft.findFloor(arrivedFloorId);
            if (arrived != null) {
                shaft.setCurrentFloorId(arrived.floorId());
                rt.setLastPassedFloorId(arrived.floorId());
                rt.setActiveDoorFacing(arrived.doorFacing());
            }
            rt.setTripMusicTravelBlocks(0.0);
            if (!rt.riderUuids().isEmpty()) {
                renderer.tickSeats(shaft);
            }
            renderer.updateVisual(shaft, false);
            audioService.playArrivalDing(cabinCenterLocation(shaft));
            saveAllAsync();

            boolean hasRiders = !rt.riderUuids().isEmpty();
            boolean shouldBoardNext = !hasRiders && rt.pendingDestinationFloorId() != null;
            beginOpeningDoor(shaft, hasRiders, shouldBoardNext);
        }
    }

    // ==================== 乘客安全釋放、井道淨空掃描與電力 ====================

    private void releaseAllRidersToFloor(ElevatorShaft shaft, @Nullable ElevatorFloor floor) {
        ShaftRuntime rt = shaft.runtime();
        List<UUID> riders = new ArrayList<>(rt.riderUuids());
        rt.riderUuids().clear();
        rt.setTripMusicTravelBlocks(0.0);

        for (UUID rid : riders) {
            ridingPlayerToShaftId.remove(rid);
            lastShiftWarnMs.remove(rid);
            Player p = Bukkit.getPlayer(rid);
            if (p != null && p.isOnline()) {
                renderer.ejectPlayer(shaft.shaftId(), p);
                p.setFallDistance(0f);
                if (floor != null) {
                    World w = Bukkit.getWorld(shaft.worldName());
                    if (w != null) {
                        Location exit = new Location(w, floor.exitX(), floor.exitY(), floor.exitZ(), floor.exitYaw(), 0f);
                        p.teleport(exit);
                    }
                    p.sendActionBar(BaseMenu.colorizeItemText("&a[電梯] 已抵達「&f" + floor.floorName() + "&a」"));
                    p.showTitle(net.kyori.adventure.title.Title.title(
                            net.kyori.adventure.text.Component.empty(),
                            BaseMenu.colorizeItemText("&a● &7已抵達 &f&l" + floor.floorName()),
                            net.kyori.adventure.title.Title.Times.times(
                                    java.time.Duration.ofMillis(200),
                                    java.time.Duration.ofMillis(1100),
                                    java.time.Duration.ofMillis(400)
                            )
                    ));
                }
                refreshMusicForPlayer(p);
            }
        }
        renderer.clearSeats(shaft.shaftId());
    }

    private void checkIntermediateFloorPass(ElevatorShaft shaft, double prevY, double newY, boolean movingUp) {
        ShaftRuntime rt = shaft.runtime();
        double lo = Math.min(prevY, newY);
        double hi = Math.max(prevY, newY);
        for (ElevatorFloor f : shaft.floors()) {
            if (f.floorId().equals(rt.lastPassedFloorId()) || f.floorId().equals(rt.activeTargetFloorId())) {
                continue;
            }
            if (f.floorY() >= lo && f.floorY() <= hi) {
                rt.setLastPassedFloorId(f.floorId());
                renderer.refreshAllIndicators(shaft);
                audioService.playFloorPassChime(cabinCenterLocation(shaft));
                ElevatorFloor dest = shaft.findFloor(rt.activeTargetFloorId());
                String destName = (dest != null) ? dest.floorName() : "?";
                String arrow = movingUp ? "&b▲" : "&e▼";
                String oc = rt.tripOverclocked() ? " &6⚡" : "";
                for (UUID rid : rt.riderUuids()) {
                    Player p = Bukkit.getPlayer(rid);
                    if (p != null && p.isOnline()) {
                        p.sendActionBar(BaseMenu.colorizeItemText(
                                arrow + " &7經過 &f&l" + f.floorName() + " &8→ &7前往「&f" + destName + "&7」" + oc));
                    }
                }
                break;
            }
        }
    }

    private void ejectAllPassengersSafely() {
        for (ElevatorShaft shaft : shaftsById.values()) {
            ShaftRuntime rt = shaft.runtime();
            if (rt.riderUuids().isEmpty()) continue;
            ElevatorFloor nearest = shaft.findNearestFloor(rt.currentY());
            releaseAllRidersToFloor(shaft, nearest);
        }
    }

    private void resetShaftToIdle(ElevatorShaft shaft) {
        ShaftRuntime rt = shaft.runtime();
        rt.setState(ElevatorState.IDLE);
        rt.setPhaseTicksRemaining(0);
        rt.setActiveTargetFloorId(null);
        rt.setPendingDestinationFloorId(null);
        rt.setActiveCallerUuid(null);
        rt.setOpenDoorsAfterArrival(false);
        rt.setStartBoardingAfterOpen(false);
        rt.setReleasePassengersAfterOpen(false);
        rt.setTripMusicTravelBlocks(0.0);
        ElevatorFloor cur = shaft.getCurrentFloor();
        if (cur != null) {
            rt.setCurrentY(cur.floorY());
            rt.setActiveDoorFacing(cur.doorFacing());
            rt.setDoorOpenProgress(1.0);
        }
        renderer.clearSeats(shaft.shaftId());
    }

    private void pruneOfflineRiders(ElevatorShaft shaft) {
        shaft.runtime().riderUuids().removeIf(uid -> {
            Player p = Bukkit.getPlayer(uid);
            if (p == null || !p.isOnline() || !p.getWorld().getName().equals(shaft.worldName())) {
                ridingPlayerToShaftId.remove(uid);
                return true;
            }
            return false;
        });
    }

    /**
     * 井道淨空掃描：檢查起終點區間內整個 3×3 或 2×2 井道橫截面是否出現實心阻擋方塊（絕不破壞方塊）。
     */
    public @Nullable Block scanShaftClearance(ElevatorShaft shaft, double fromY, double toY) {
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null) return null;
        int minY = (int) Math.floor(Math.min(fromY, toY));
        int maxY = Math.min(shaft.pulleyY() - 1, (int) Math.ceil(Math.max(fromY, toY)) + 2);
        List<int[]> cols = ElevatorMotionMath.shaftFootprintColumns(
                shaft.pulleyX(), shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetX(), shaft.shaftOffsetZ());
        for (int y = minY; y <= maxY; y++) {
            for (int[] col : cols) {
                Block b = world.getBlockAt(col[0], y, col[1]);
                if (!b.isPassable()) {
                    return b;
                }
            }
        }
        return null;
    }

    private void notifyShaftBlocked(ElevatorShaft shaft, @Nullable UUID callerUuid, Block blocker) {
        String msg = "&c[電梯] 井道淨空受阻，已安全中止發車！阻擋方塊位於 &f("
                + blocker.getX() + ", " + blocker.getY() + ", " + blocker.getZ() + ") &7[" + blocker.getType().name() + "]";
        Set<UUID> targets = new java.util.HashSet<>(shaft.runtime().riderUuids());
        if (callerUuid != null) targets.add(callerUuid);
        for (UUID uid : targets) {
            Player p = Bukkit.getPlayer(uid);
            if (p != null && p.isOnline()) {
                audioService.playError(p);
                p.sendMessage(BaseMenu.colorizeItemText(msg));
            }
        }
    }

    public int getPulleyCharge(ElevatorShaft shaft) {
        World w = Bukkit.getWorld(shaft.worldName());
        if (w == null) return 0;
        Location loc = new Location(w, shaft.pulleyX(), shaft.pulleyY(), shaft.pulleyZ());
        if (!w.isChunkLoaded(shaft.pulleyX() >> 4, shaft.pulleyZ() >> 4)) return 0;
        SlimefunItem sf = BlockStorage.check(loc);
        if (sf instanceof EnergyNetComponent comp) {
            return comp.getCharge(loc);
        }
        return 0;
    }

    private boolean consumePulleyEnergy(ElevatorShaft shaft, int amount) {
        if (amount <= 0) return true;
        World w = Bukkit.getWorld(shaft.worldName());
        if (w == null) return false;
        Location loc = new Location(w, shaft.pulleyX(), shaft.pulleyY(), shaft.pulleyZ());
        SlimefunItem sf = BlockStorage.check(loc);
        if (sf instanceof EnergyNetComponent comp) {
            if (comp.getCharge(loc) >= amount) {
                comp.removeCharge(loc, amount);
                return true;
            }
        }
        return false;
    }

    // ==================== 管理面板動作（主題解鎖／尺寸象限／音樂／拆除） ====================

    public boolean switchTheme(Player player, ElevatorShaft shaft, CabinTheme targetTheme) {
        if (!canManageShaft(player, shaft)) {
            audioService.playError(player);
            return false;
        }
        if (shaft.theme() == targetTheme) {
            return true;
        }
        boolean alreadyUnlocked = shaft.isThemeUnlocked(targetTheme);
        if (consumeCabinKitToUnlock && !alreadyUnlocked && !isAdmin(player)) {
            if (!consumeOneCabinKit(player)) {
                audioService.playError(player);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[電梯] 首次解鎖「&f" + targetTheme.displayName()
                                + "&e」需消耗 1 個「&d轎廂主題套件 (SFU_ELEVATOR_CABIN_KIT)&e」（解鎖後此電梯永久免費切換）！"));
                return false;
            }
            shaft.unlockTheme(targetTheme);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a[電梯] 已消耗 1 個轎廂主題套件並永久解鎖「&f" + targetTheme.displayName() + "&a」！"));
        }
        shaft.setTheme(targetTheme);
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        player.sendActionBar(BaseMenu.colorizeItemText("&d[電梯] 轎廂外觀已切換為：&f" + targetTheme.displayName()));
        return true;
    }

    private boolean consumeOneCabinKit(Player player) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType().isAir()) continue;
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null && ElevatorModels.CABIN_KIT_ID.equals(sf.getId())) {
                if (item.getAmount() > 1) {
                    item.setAmount(item.getAmount() - 1);
                } else {
                    player.getInventory().setItem(i, null);
                }
                return true;
            }
        }
        return false;
    }

    public void toggleShaftSize(Player player, ElevatorShaft shaft) {
        if (!canManageShaft(player, shaft)) return;
        if (shaft.runtime().isBusy()) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 請待電梯停穩後再變更井道規格。"));
            return;
        }
        shaft.setShaftSize(shaft.shaftSize().toggle());
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        showShaftPreview(player, shaft);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 已將井道規格切換為：&f" + shaft.shaftSize().displayName()
                        + (shaft.shaftSize() == ShaftSize.COMPACT_2X2
                        ? " &7（目前象限：" + ElevatorMotionMath.describeQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ()) + "）"
                        : "")));
    }

    public void cycleCompactQuadrant(Player player, ElevatorShaft shaft) {
        if (!canManageShaft(player, shaft)) return;
        if (shaft.shaftSize() != ShaftSize.COMPACT_2X2) {
            player.sendMessage(BaseMenu.colorizeItemText("&7[電梯] 僅 2×2 緊湊井道需調整象限偏移。"));
            return;
        }
        if (shaft.runtime().isBusy()) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 請待電梯停穩後再微調象限。"));
            return;
        }
        int[] next = ElevatorMotionMath.nextCompactQuadrant(shaft.shaftOffsetX(), shaft.shaftOffsetZ());
        shaft.setShaftOffset(next[0], next[1]);
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        showShaftPreview(player, shaft);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 已切換 2×2 井道對齊至：&f" + ElevatorMotionMath.describeQuadrant(next[0], next[1])));
    }

    public void updateFloorExitToPlayer(Player player, ElevatorShaft shaft, ElevatorFloor floor) {
        if (!canManageShaft(player, shaft)) return;
        if (!player.getWorld().getName().equals(shaft.worldName())) {
            audioService.playError(player);
            return;
        }
        Location loc = player.getLocation();
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        double dist = Math.hypot(loc.getX() - cx, loc.getZ() - cz);
        if (dist > maxPanelHorizontalDistance + 2.5) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你目前位置距離井道中心過遠，請站到該樓層電梯門口再設定！"));
            return;
        }
        DoorFacing newFacing = ElevatorMotionMath.computeDoorFacing(cx, cz, loc.getX(), loc.getZ());
        ElevatorFloor updated = floor.withExit(loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), newFacing);
        shaft.replaceFloor(updated);
        if (updated.floorId().equals(shaft.currentFloorId())) {
            shaft.runtime().setCurrentY(updated.floorY());
            shaft.runtime().setActiveDoorFacing(updated.doorFacing());
        }
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 已將樓層「&f" + updated.floorName() + "&a」出口落腳點重設為你目前位置（開門朝向："
                        + updated.doorFacing().displayName() + "）。"));
    }

    public void cycleFloorDoorFacing(Player player, ElevatorShaft shaft, ElevatorFloor floor) {
        if (!canManageShaft(player, shaft)) return;
        ElevatorFloor updated = floor.withDoorFacing(floor.doorFacing().next());
        shaft.replaceFloor(updated);
        if (updated.floorId().equals(shaft.currentFloorId())) {
            shaft.runtime().setActiveDoorFacing(updated.doorFacing());
        }
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[電梯] 樓層「&f" + updated.floorName() + "&a」開門朝向已切換為：&f" + updated.doorFacing().displayName()));
    }

    public void unbindFloor(Player player, ElevatorShaft shaft, ElevatorFloor floor) {
        if (!canManageShaft(player, shaft)) return;
        if (shaft.runtime().isBusy()) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&e[電梯] 請待電梯停穩後再解除樓層綁定。"));
            return;
        }
        panelKeyToFloor.remove(floor.panelBlockKey(shaft.worldName()));
        shaft.removeFloor(floor.floorId());
        if (shaft.runtime().state() != ElevatorState.SLEEPING) {
            renderer.updateVisual(shaft, true);
        }
        saveAllAsync();
        player.sendMessage(BaseMenu.colorizeItemText(
                "&e[電梯] 已解除樓層「&f" + floor.floorName() + "&e」綁定（牆上呼叫面板方塊已保留）。"));
    }

    public void dismantleShaft(Player player, ElevatorShaft shaft) {
        if (!canManageShaft(player, shaft)) return;
        dismantleShaftInternal(shaft.shaftId(), player, true);
    }

    private void dismantleShaftInternal(UUID shaftId, @Nullable Player actor, boolean clearPulleyBlockStorage) {
        ElevatorShaft shaft = shaftsById.remove(shaftId);
        if (shaft == null) return;
        pulleyKeyToShaftId.remove(shaft.pulleyBlockKey());
        for (ElevatorFloor f : shaft.floors()) {
            panelKeyToFloor.remove(f.panelBlockKey(shaft.worldName()));
        }
        // 安全釋放任何運行中乘客
        releaseAllRidersToFloor(shaft, shaft.findNearestFloor(shaft.runtime().currentY()));
        renderer.despawn(shaftId);
        wrenchSelectedShaft.entrySet().removeIf(e -> shaftId.equals(e.getValue()));

        if (clearPulleyBlockStorage) {
            World w = Bukkit.getWorld(shaft.worldName());
            if (w != null) {
                Block b = w.getBlockAt(shaft.pulleyX(), shaft.pulleyY(), shaft.pulleyZ());
                SlimefunItem sf = BlockStorage.check(b);
                if (sf != null && ElevatorModels.PULLEY_ID.equals(sf.getId())) {
                    BlockStorage.clearBlockInfo(b);
                    b.setType(Material.AIR);
                    if (actor != null) {
                        ItemStack drop = sf.getItem().clone();
                        Map<Integer, ItemStack> overflow = actor.getInventory().addItem(drop);
                        overflow.values().forEach(it -> w.dropItemNaturally(actor.getLocation(), it));
                    }
                }
            }
        }

        saveAllAsync();
        if (actor != null) {
            actor.sendMessage(BaseMenu.colorizeItemText(
                    "&e[電梯] 已拆除電梯「&f" + shaft.name() + "&e」並自動解除全部 " + shaft.floors().size()
                            + " 層樓的面板綁定（牆上呼叫面板方塊已保留）。"));
        }
    }

    /** 顯示 3 秒井道粒子框線預覽（方便核對 3×3 / 2×2 象限與淨空） */
    public void showShaftPreview(Player player, ElevatorShaft shaft) {
        World world = Bukkit.getWorld(shaft.worldName());
        if (world == null || !player.getWorld().equals(world)) return;
        List<int[]> cols = ElevatorMotionMath.shaftFootprintColumns(
                shaft.pulleyX(), shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetX(), shaft.shaftOffsetZ());
        int minY = shaft.pulleyY() - 12;
        for (ElevatorFloor f : shaft.floors()) {
            minY = Math.min(minY, f.floorY());
        }
        final int bottomY = Math.max(world.getMinHeight() + 1, minY);
        final int topY = shaft.pulleyY();

        for (int pulse = 0; pulse < 3; pulse++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || !player.getWorld().equals(world)) return;
                for (int[] col : cols) {
                    for (int y = bottomY; y <= topY; y += 2) {
                        player.spawnParticle(Particle.END_ROD, col[0] + 0.5, y + 0.5, col[1] + 0.5, 1, 0, 0, 0, 0);
                    }
                }
            }, pulse * 15L);
        }
    }

    // ==================== 雙端 UI 開啟路由 ====================

    public void openOverviewUI(Player player) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openElevatorOverviewForm(player)) {
            return;
        }
        new ElevatorMenu(plugin, this, player, null, null, ElevatorMenu.ViewMode.OVERVIEW).open();
    }

    public void openFloorUI(Player player, ElevatorShaft shaft, @Nullable ElevatorFloor currentFloor) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openElevatorFloorForm(player, shaft.shaftId(),
                currentFloor != null ? currentFloor.floorId() : null)) {
            return;
        }
        new ElevatorMenu(plugin, this, player, shaft.shaftId(),
                currentFloor != null ? currentFloor.floorId() : null, ElevatorMenu.ViewMode.FLOOR_SELECT).open();
    }

    public void openManageUI(Player player, ElevatorShaft shaft, @Nullable ElevatorFloor focusFloor) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        if (plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().openElevatorManageForm(player, shaft.shaftId(),
                focusFloor != null ? focusFloor.floorId() : null)) {
            return;
        }
        new ElevatorMenu(plugin, this, player, shaft.shaftId(),
                focusFloor != null ? focusFloor.floorId() : null, ElevatorMenu.ViewMode.MANAGE).open();
    }

    public List<ElevatorShaft> getAccessibleShaftsFor(Player player) {
        List<ElevatorShaft> list = new ArrayList<>();
        for (ElevatorShaft s : shaftsById.values()) {
            if (canManageShaft(player, s) || canRideShaft(player, s)) {
                list.add(s);
            }
        }
        list.sort(Comparator.comparingLong(ElevatorShaft::createdAt).reversed());
        return list;
    }

    // ==================== 事件監聽器（雙擊 Shift 原地緩降、防破壞、斷線安全落地） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDismount(EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        UUID pid = player.getUniqueId();
        if (programmaticEjects.contains(pid)) return;

        UUID shaftId = renderer.getSeatShaftId(event.getDismounted());
        if (shaftId == null) return;
        ElevatorShaft shaft = shaftsById.get(shaftId);
        if (shaft == null) return;

        ShaftRuntime rt = shaft.runtime();
        if (rt.state() == ElevatorState.MOVING || rt.state() == ElevatorState.CLOSING_DOOR) {
            long now = System.currentTimeMillis();
            Long prev = lastShiftWarnMs.get(pid);
            if (prev == null || (now - prev) > SHIFT_CONFIRM_WINDOW_MS) {
                // 單次按 Shift：攔截離座並提醒 2.5 秒內雙擊可緊急原地脫離＋緩降
                event.setCancelled(true);
                lastShiftWarnMs.put(pid, now);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e[電梯] 運行中！若要緊急原地脫離請於 2.5 秒內&c再按一次 Shift&e（將給予 12 秒緩降）"));
                return;
            }
            // 2.5 秒內雙擊 Shift：允許原地脫離乘位並給予緩降（不傳回出發層）
            lastShiftWarnMs.remove(pid);
            ridingPlayerToShaftId.remove(pid);
            rt.riderUuids().remove(pid);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 12 * 20, 0, false, false, true));
            player.sendActionBar(BaseMenu.colorizeItemText("&e[電梯] 已原地脫離電梯乘位，並獲得 12 秒緩降保護！"));
            refreshMusicForPlayer(player);
            return;
        }

        // 登車倒數期間離開乘位：自動退至本層出口
        lastShiftWarnMs.remove(pid);
        ridingPlayerToShaftId.remove(pid);
        rt.riderUuids().remove(pid);
        refreshMusicForPlayer(player);
        ElevatorFloor cur = shaft.getCurrentFloor();
        if (cur != null) {
            World w = Bukkit.getWorld(shaft.worldName());
            if (w != null) {
                Location exit = new Location(w, cur.exitX(), cur.exitY(), cur.exitZ(), cur.exitYaw(), 0f);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) player.teleport(exit);
                });
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCabinAnchorInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        UUID shaftId = renderer.getAnchorShaftId(event.getRightClicked());
        if (shaftId == null) return;
        event.setCancelled(true);
        handleCabinAnchorClick(event.getPlayer(), shaftId);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCabinAnchorInteractAt(PlayerInteractAtEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        UUID shaftId = renderer.getAnchorShaftId(event.getRightClicked());
        if (shaftId == null) return;
        event.setCancelled(true);
        handleCabinAnchorClick(event.getPlayer(), shaftId);
    }

    private void handleCabinAnchorClick(Player player, UUID shaftId) {
        if (!enabled || isBlockedBySoulProjection(player)) return;
        ElevatorShaft shaft = shaftsById.get(shaftId);
        if (shaft == null) return;
        if (!canRideShaft(player, shaft)) {
            audioService.playError(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[電梯] 你沒有權限搭乘此電梯。"));
            return;
        }
        if (shaft.runtime().state() == ElevatorState.BOARDING
                && !ridingPlayerToShaftId.containsKey(player.getUniqueId())) {
            if (tryBoardPlayerDuringCountdown(player, shaft)) return;
        }
        openFloorUI(player, shaft, shaft.getCurrentFloor());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (renderer.isElevatorEntity(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (renderer.isElevatorEntity(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        wrenchSelectedShaft.remove(pid);
        lastShiftWarnMs.remove(pid);

        UUID shaftId = ridingPlayerToShaftId.remove(pid);
        if (shaftId == null) return;
        ElevatorShaft shaft = shaftsById.get(shaftId);
        if (shaft == null) return;
        shaft.runtime().riderUuids().remove(pid);
        renderer.ejectPlayer(shaftId, player);

        ElevatorFloor nearest = shaft.findNearestFloor(shaft.runtime().currentY());
        if (nearest != null) {
            pendingReturns.put(pid, new PendingSafeReturn(
                    pid, shaft.worldName(), nearest.exitX(), nearest.exitY(), nearest.exitZ(), nearest.exitYaw()));
            saveAllAsync();
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID pid = player.getUniqueId();
        PendingSafeReturn safe = pendingReturns.remove(pid);
        if (safe != null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) return;
                World w = Bukkit.getWorld(safe.worldName());
                if (w != null) {
                    player.setFallDistance(0f);
                    player.teleport(new Location(w, safe.x(), safe.y(), safe.z(), safe.yaw(), 0f));
                    player.sendMessage(BaseMenu.colorizeItemText("&a[電梯] 偵測到上次於搭乘中離線，已安全將你送回最近樓層出口。"));
                }
            }, 5L);
            saveAllAsync();
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                renderer.syncVisibilityForPlayer(player);
            }
        }, 10L);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        forceRemoveRider(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                renderer.syncVisibilityForPlayer(player);
            }
        }, 5L);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        forceRemoveRider(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (event.getTo() == null) return;
        UUID pid = event.getPlayer().getUniqueId();
        if (!ridingPlayerToShaftId.containsKey(pid) || programmaticEjects.contains(pid)) return;
        if (!event.getFrom().getWorld().equals(event.getTo().getWorld())
                || event.getFrom().distanceSquared(event.getTo()) >= 25.0) {
            forceRemoveRider(event.getPlayer());
        }
    }

    private void forceRemoveRider(Player player) {
        UUID pid = player.getUniqueId();
        UUID shaftId = ridingPlayerToShaftId.remove(pid);
        lastShiftWarnMs.remove(pid);
        if (shaftId == null) return;
        ElevatorShaft shaft = shaftsById.get(shaftId);
        if (shaft != null) {
            shaft.runtime().riderUuids().remove(pid);
        }
        renderer.ejectPlayer(shaftId, player);
        refreshMusicForPlayer(player);
    }

    // ==================== 內部工具 ====================

    private void refreshMusicForPlayer(Player player) {
        var music = plugin.getMusicModule();
        if (music != null && music.isEnabled() && music.getCoordinator() != null) {
            music.getCoordinator().refreshPlayer(player, true);
        }
    }

    private int countShaftsInClaim(Claim claim) {
        int count = 0;
        for (ElevatorShaft s : shaftsById.values()) {
            if (claim.contains(s.worldName(), s.pulleyX(), s.pulleyZ())) {
                count++;
            }
        }
        return count;
    }

    private int countActiveMovingShafts() {
        int count = 0;
        for (ElevatorShaft s : shaftsById.values()) {
            if (s.runtime().state() == ElevatorState.MOVING) count++;
        }
        return count;
    }

    private @Nullable ElevatorShaft findNearestManagedPulley(Player player, Location refLoc, int maxHorizDist) {
        ElevatorShaft best = null;
        double bestDistSq = (double) maxHorizDist * maxHorizDist;
        String worldName = refLoc.getWorld().getName();
        for (ElevatorShaft s : shaftsById.values()) {
            if (!s.worldName().equals(worldName) || !canManageShaft(player, s)) continue;
            double dx = (s.pulleyX() + 0.5) - refLoc.getX();
            double dz = (s.pulleyZ() + 0.5) - refLoc.getZ();
            double dSq = dx * dx + dz * dz;
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = s;
            }
        }
        return best;
    }

    private static boolean hasPlayerNearby(World world, ElevatorShaft shaft, int radius) {
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        double rSq = (double) radius * radius;
        for (Player p : world.getPlayers()) {
            Location l = p.getLocation();
            double dx = l.getX() - cx;
            double dz = l.getZ() - cz;
            if (dx * dx + dz * dz <= rSq) {
                return true;
            }
        }
        return false;
    }

    private static Location cabinCenterLocation(ElevatorShaft shaft) {
        World w = Bukkit.getWorld(shaft.worldName());
        double cx = ElevatorMotionMath.shaftCenterX(shaft.pulleyX(), shaft.shaftSize(), shaft.shaftOffsetX());
        double cz = ElevatorMotionMath.shaftCenterZ(shaft.pulleyZ(), shaft.shaftSize(), shaft.shaftOffsetZ());
        return new Location(w, cx, shaft.runtime().currentY() + 1.5, cz);
    }

    private static double distanceToExit(Location loc, ElevatorFloor floor) {
        double dx = loc.getX() - floor.exitX();
        double dy = loc.getY() - floor.exitY();
        double dz = loc.getZ() - floor.exitZ();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
