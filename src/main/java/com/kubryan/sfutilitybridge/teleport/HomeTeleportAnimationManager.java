package com.kubryan.sfutilitybridge.teleport;

import com.destroystokyo.paper.event.player.PlayerStartSpectatingEntityEvent;
import com.destroystokyo.paper.event.player.PlayerStopSpectatingEntityEvent;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.command.MainCommand;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.BackService;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Home 無縫傳送鏡頭動畫管理器（科技錨點風）：
 * 歸航協議 3 秒倒數 -> 升空 -> 最高點淡出切換 -> 淡入 -> 俯衝降落 -> 狀態恢復。
 */
public class HomeTeleportAnimationManager implements Listener {

    private static final double EYE_HEIGHT_OFFSET = 1.62;
    private static final float APEX_PITCH = 78.0f;
    private static final double FADE_DRIFT_HEIGHT = 4.0;
    private static final int CHUNK_LOAD_TIMEOUT_TICKS = 60;

    private static final Set<String> BLOCKED_WAIT_COMMANDS = Set.of(
            "home", "ehome", "homes", "ehomes", "sethome", "esethome", "delhome", "edelhome",
            "warp", "ewarp", "warps", "ewarps",
            "tpa", "etpa", "tpahere", "etpahere", "tpaccept", "etpaccept", "tpyes", "etpyes", "tpdeny", "etpdeny",
            "back", "eback", "return", "ereturn",
            "rtp", "wild", "tpr",
            "spawn", "espawn",
            "sfu", "sfbridge", "linv"
    );

    private static final Particle.DustOptions CYAN_DUST =
            new Particle.DustOptions(Color.fromRGB(0, 220, 255), 1.05f);
    private static final Particle.DustOptions BRIGHT_CYAN_DUST =
            new Particle.DustOptions(Color.fromRGB(165, 250, 255), 1.35f);
    private static final Particle.DustOptions DEEP_CYAN_DUST =
            new Particle.DustOptions(Color.fromRGB(20, 145, 220), 1.15f);

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final NamespacedKey themeKey;
    private final NamespacedKey riftColorKey;
    private final NamespacedKey stepStyleKey;
    private final Map<UUID, HomeTeleportAnimationSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, CustomTeleportSession> activeCustomSessions = new ConcurrentHashMap<>();
    private final Set<UUID> internalTeleports = ConcurrentHashMap.newKeySet();
    private final Set<UUID> commandPendingActions = ConcurrentHashMap.newKeySet();
    private final DimensionalRiftAnimator dimensionalRiftAnimator;
    private final BlossomShadowAnimator blossomShadowAnimator;
    private final QuantumBeamAnimator quantumBeamAnimator;
    private final CinematicThemeAnimator cinematicThemeAnimator;
    private final Map<HomeTeleportAnimationSession.TeleportKind, Boolean> sourceEnabledMap =
            new java.util.EnumMap<>(HomeTeleportAnimationSession.TeleportKind.class);

    private BukkitTask tickTask;

    // 可配置參數
    private boolean featureEnabled;
    private boolean defaultPlayerEnabled;
    private TeleportAnimationTheme defaultTheme = TeleportAnimationTheme.TECH_ANCHOR;
    private double riftVisibleRadius = 32.0;
    private boolean applyToHomeCommand;
    private int waitDurationTicks;
    private double ascentHeight;
    private int ascentDurationTicks;
    private int fadeOutDurationTicks;
    private int fadeInDurationTicks;
    private int descentDurationTicks;
    private boolean cancelOnMoveDuringWait;
    private double waitMoveThresholdSquared;
    private boolean cancelOnDamageDuringWait;
    private boolean bedrockUseDirectSpectator;
    private int bedrockTeleportIntervalTicks;
    private double bedrockMaxAscentHeight;
    private boolean soundsEnabled;
    private boolean particlesEnabled;
    private double javaParticleDensity;
    private double bedrockParticleDensity;
    private boolean onlyVisibleToTeleportingPlayer;

    public HomeTeleportAnimationManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.playerToggleKey = new NamespacedKey(plugin, "home_tp_anim_enabled");
        this.themeKey = new NamespacedKey(plugin, "teleport_anim_theme");
        this.riftColorKey = new NamespacedKey(plugin, "teleport_rift_color");
        this.stepStyleKey = new NamespacedKey(plugin, "teleport_step_style");
        this.dimensionalRiftAnimator = new DimensionalRiftAnimator(plugin, this);
        this.blossomShadowAnimator = new BlossomShadowAnimator(plugin, this);
        this.quantumBeamAnimator = new QuantumBeamAnimator(plugin, this);
        this.cinematicThemeAnimator = new CinematicThemeAnimator(plugin, this);
        reload();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.featureEnabled = cfg.getBoolean("home-teleport-animation.enabled", true);
        this.defaultPlayerEnabled = cfg.getBoolean("home-teleport-animation.default-player-enabled", true);
        this.defaultTheme = TeleportAnimationTheme.fromId(
                cfg.getString("home-teleport-animation.default-theme", "TECH_ANCHOR"),
                TeleportAnimationTheme.TECH_ANCHOR
        );
        this.riftVisibleRadius = Math.clamp(cfg.getDouble("home-teleport-animation.rift-visible-radius", 32.0), 8.0, 64.0);
        this.applyToHomeCommand = cfg.getBoolean("home-teleport-animation.apply-to-home-command", true);

        sourceEnabledMap.clear();
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.HOME, cfg.getBoolean("home-teleport-animation.sources.home", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.WARP, cfg.getBoolean("home-teleport-animation.sources.warp", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.SPAWN, cfg.getBoolean("home-teleport-animation.sources.spawn", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.TPA, cfg.getBoolean("home-teleport-animation.sources.tpa", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.BACK, cfg.getBoolean("home-teleport-animation.sources.back", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.LAND, cfg.getBoolean("home-teleport-animation.sources.land", true));
        sourceEnabledMap.put(HomeTeleportAnimationSession.TeleportKind.RTP, cfg.getBoolean("home-teleport-animation.sources.rtp", true));
        this.waitDurationTicks = Math.max(20, cfg.getInt("home-teleport-animation.wait-duration-ticks", 60));
        this.ascentHeight = Math.clamp(cfg.getDouble("home-teleport-animation.ascent-height", 80.0), 20.0, 200.0);
        this.ascentDurationTicks = Math.max(10, cfg.getInt("home-teleport-animation.ascent-duration-ticks", 30));
        this.fadeOutDurationTicks = Math.max(6, cfg.getInt("home-teleport-animation.fade-out-duration-ticks", 10));
        this.fadeInDurationTicks = Math.max(6, cfg.getInt("home-teleport-animation.fade-in-duration-ticks", 10));
        this.descentDurationTicks = Math.max(10, cfg.getInt("home-teleport-animation.descent-duration-ticks", 30));
        this.cancelOnMoveDuringWait = cfg.getBoolean("home-teleport-animation.cancel-on-move-during-wait", true);
        double threshold = Math.max(0.15, cfg.getDouble("home-teleport-animation.wait-move-threshold", 0.6));
        this.waitMoveThresholdSquared = threshold * threshold;
        this.cancelOnDamageDuringWait = cfg.getBoolean("home-teleport-animation.cancel-on-damage-during-wait", true);
        this.bedrockUseDirectSpectator = cfg.getBoolean("home-teleport-animation.bedrock-use-direct-spectator", true);
        this.bedrockTeleportIntervalTicks = Math.clamp(cfg.getInt("home-teleport-animation.bedrock-teleport-interval-ticks", 3), 1, 5);
        this.bedrockMaxAscentHeight = Math.clamp(cfg.getDouble("home-teleport-animation.bedrock-max-ascent-height", 45.0), 15.0, 120.0);

        this.soundsEnabled = cfg.getBoolean("home-teleport-animation.effects.sounds", true);
        this.particlesEnabled = cfg.getBoolean("home-teleport-animation.effects.particles", true);
        this.javaParticleDensity = Math.clamp(cfg.getDouble("home-teleport-animation.effects.particle-density", 1.0), 0.1, 2.0);
        this.bedrockParticleDensity = Math.clamp(cfg.getDouble("home-teleport-animation.effects.bedrock-particle-density", 0.25), 0.1, 1.5);
        this.onlyVisibleToTeleportingPlayer = cfg.getBoolean("home-teleport-animation.effects.only-visible-to-teleporting-player", true);

        if (!featureEnabled) {
            abortAllSessions();
        }
    }

    public void shutdown() {
        stopTickTask();
        abortAllSessions();
        for (CustomTeleportSession cs : new ArrayList<>(activeCustomSessions.values())) {
            abortCustomSession(cs, null);
        }
        activeCustomSessions.clear();
        commandPendingActions.clear();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isApplyToHomeCommand() {
        return applyToHomeCommand;
    }

    public double getRiftVisibleRadius() {
        return riftVisibleRadius;
    }

    public boolean isSoundsEnabled() {
        return soundsEnabled;
    }

    public boolean isParticlesEnabled() {
        return particlesEnabled;
    }

    public boolean isSourceEnabled(HomeTeleportAnimationSession.TeleportKind kind) {
        if (kind == null) {
            return true;
        }
        return sourceEnabledMap.getOrDefault(kind, true);
    }

    public TeleportAnimationTheme getTheme(Player player) {
        if (player == null) {
            return defaultTheme;
        }
        var pdc = player.getPersistentDataContainer();
        String storedTheme = pdc.get(themeKey, PersistentDataType.STRING);
        if (storedTheme != null && !storedTheme.isBlank()) {
            return TeleportAnimationTheme.fromId(storedTheme, defaultTheme);
        }
        // 向下相容舊版開關鍵
        Byte legacy = pdc.get(playerToggleKey, PersistentDataType.BYTE);
        if (legacy != null) {
            return legacy == (byte) 1 ? defaultTheme : TeleportAnimationTheme.NONE;
        }
        return defaultPlayerEnabled ? defaultTheme : TeleportAnimationTheme.NONE;
    }

    public void setTheme(Player player, TeleportAnimationTheme theme) {
        if (player == null || theme == null) {
            return;
        }
        var pdc = player.getPersistentDataContainer();
        pdc.set(themeKey, PersistentDataType.STRING, theme.id());
        pdc.set(playerToggleKey, PersistentDataType.BYTE, theme == TeleportAnimationTheme.NONE ? (byte) 0 : (byte) 1);
    }

    public RiftColorPreset getRiftColor(Player player) {
        if (player == null) {
            return RiftColorPreset.GOLD_SPARK;
        }
        String raw = player.getPersistentDataContainer().get(riftColorKey, PersistentDataType.STRING);
        return RiftColorPreset.fromId(raw, RiftColorPreset.GOLD_SPARK);
    }

    public void setRiftColor(Player player, RiftColorPreset preset) {
        if (player == null || preset == null) {
            return;
        }
        player.getPersistentDataContainer().set(riftColorKey, PersistentDataType.STRING, preset.id());
    }

    public StepStylePreset getStepStyle(Player player) {
        if (player == null) {
            return StepStylePreset.BLOSSOM;
        }
        String raw = player.getPersistentDataContainer().get(stepStyleKey, PersistentDataType.STRING);
        return StepStylePreset.fromId(raw, StepStylePreset.BLOSSOM);
    }

    public void setStepStyle(Player player, StepStylePreset style) {
        if (player == null || style == null) {
            return;
        }
        player.getPersistentDataContainer().set(stepStyleKey, PersistentDataType.STRING, style.id());
    }

    public boolean isAnimationEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        return getTheme(player) != TeleportAnimationTheme.NONE;
    }

    public boolean toggleAnimationFor(Player player) {
        boolean current = isPlayerPreferenceEnabled(player);
        boolean next = !current;
        if (next) {
            TeleportAnimationTheme theme = getTheme(player);
            if (theme == TeleportAnimationTheme.NONE) {
                setTheme(player, defaultTheme == TeleportAnimationTheme.NONE
                        ? TeleportAnimationTheme.TECH_ANCHOR
                        : defaultTheme);
            } else {
                player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, (byte) 1);
            }
        } else {
            setTheme(player, TeleportAnimationTheme.NONE);
        }
        return next;
    }

    public boolean isPlayerPreferenceEnabled(Player player) {
        if (player == null) {
            return defaultPlayerEnabled;
        }
        return getTheme(player) != TeleportAnimationTheme.NONE;
    }

    public boolean isAnimating(Player player) {
        return player != null
                && (sessions.containsKey(player.getUniqueId()) || activeCustomSessions.containsKey(player.getUniqueId()));
    }

    /**
     * 原地 3 秒預覽目前或指定的傳送動畫主題（不傳送、不扣冷卻）。
     */
    public boolean startPreview(
            Player player,
            TeleportAnimationTheme theme,
            RiftColorPreset riftColor,
            StepStylePreset stepStyle
    ) {
        if (player == null || !player.isOnline() || isAnimating(player)) {
            return false;
        }
        if (theme == TeleportAnimationTheme.NONE) {
            player.sendMessage(BaseMenu.colorizeItemText("&7你目前選擇了「關閉傳送動畫」，請先挑選一個主題再預覽。"));
            return false;
        }
        if (theme == TeleportAnimationTheme.TECH_ANCHOR) {
            player.sendMessage(BaseMenu.colorizeItemText("&b[預覽] &f科技錨點（GTA 升空俯衝）&7需實際執行傳送（如 /home）體驗完整高空鏡頭！"));
            return true;
        }
        CustomTeleportSession session = new CustomTeleportSession(
                player.getUniqueId(),
                HomeTeleportAnimationSession.TeleportKind.HOME,
                "預覽",
                theme,
                riftColor,
                stepStyle,
                player.getLocation().clone(),
                null,
                true,
                null,
                null,
                null
        );
        activeCustomSessions.put(player.getUniqueId(), session);
        launchCustomAnimator(player, session);
        return true;
    }

    private void launchCustomAnimator(Player player, CustomTeleportSession session) {
        switch (session.theme()) {
            case DIMENSIONAL_RIFT -> dimensionalRiftAnimator.start(player, session);
            case BLOSSOM_SHADOW_STEP -> blossomShadowAnimator.start(player, session);
            case QUANTUM_BEAM -> quantumBeamAnimator.start(player, session);
            case THUNDER_STRIKE_TP, METEOR_FALL, FROST_CRYSTAL, ARCANE_CIRCLE, VOID_ECLIPSE, ABYSS_TIDE ->
                    cinematicThemeAnimator.start(player, session);
            default -> abortCustomSession(session, null);
        }
    }

    void completeCustomTeleportArrival(
            Player player,
            CustomTeleportSession session,
            java.util.function.Consumer<Location> onPostTeleportVisual
    ) {
        if (session.isFinished() || session.isTeleported()) {
            return;
        }
        Location dest = session.destination();
        if (dest == null || dest.getWorld() == null) {
            abortCustomSession(session, "&c目標世界無效，傳送已取消。");
            return;
        }
        session.markTeleported();
        Location safeDest = dest.clone();
        internalTeleport(player, safeDest);

        session.markFinished();
        activeCustomSessions.remove(session.playerUuid());

        if (session.onArrivalRecorder() != null) {
            try {
                session.onArrivalRecorder().run();
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "執行傳送抵達回呼時發生錯誤", ex);
            }
        }
        if (onPostTeleportVisual != null) {
            try {
                onPostTeleportVisual.accept(player.getLocation().clone());
            } catch (Throwable ignored) {
            }
        }

        HomeTeleportAnimationSession.TeleportKind kind = session.kind();
        if (session.resultFuture() != null && !session.resultFuture().isDone()) {
            session.resultFuture().complete(ServiceResult.ok(
                    kind.arrivedKey(),
                    kind.arrivedDefault(),
                    buildTargetPlaceholders(kind, session.targetDisplayName())
            ));
        }
    }

    void abortCustomSession(CustomTeleportSession session, @Nullable String cancelMessage) {
        if (session == null || session.isFinished()) {
            return;
        }
        session.markFinished();
        session.cancelTask();
        activeCustomSessions.remove(session.playerUuid());

        Player live = Bukkit.getPlayer(session.playerUuid());
        if (live != null && live.isOnline()) {
            QuantumBeamAnimator.clearTemporaryInvisibility(live, session);
            if (cancelMessage != null && !cancelMessage.isBlank()) {
                live.sendMessage(BaseMenu.colorizeItemText(cancelMessage));
            }
        }
        if (session.resultFuture() != null && !session.resultFuture().isDone()) {
            session.resultFuture().complete(ServiceResult.fail(
                    "messages.home-teleport-cancelled",
                    cancelMessage != null ? cancelMessage : "&e傳送已取消。"
            ));
        }
    }

    void finishPreviewSession(CustomTeleportSession session) {
        if (session == null || session.isFinished()) {
            return;
        }
        session.markFinished();
        session.cancelTask();
        activeCustomSessions.remove(session.playerUuid());
        Player live = Bukkit.getPlayer(session.playerUuid());
        if (live != null && live.isOnline()) {
            QuantumBeamAnimator.clearTemporaryInvisibility(live, session);
            live.sendActionBar(BaseMenu.colorizeItemText("&a✔ 傳送動畫預覽結束"));
        }
    }

    /**
     * 啟動一次 Home 歸航協議與無縫鏡頭動畫。
     */
    public CompletableFuture<ServiceResult> startHomeTeleport(
            Player player,
            String homeDisplayName,
            Location destinationLocation,
            @Nullable Runnable onArrivalRecorder
    ) {
        return startTeleport(
                player,
                HomeTeleportAnimationSession.TeleportKind.HOME,
                homeDisplayName,
                destinationLocation,
                onArrivalRecorder
        );
    }

    /**
     * 啟動一次無縫傳送鏡頭動畫（支援 Home / Warp / Land，並依類型套用專屬提示文案）。
     */
    public CompletableFuture<ServiceResult> startTeleport(
            Player player,
            HomeTeleportAnimationSession.TeleportKind kind,
            String targetDisplayName,
            Location destinationLocation,
            @Nullable Runnable onArrivalRecorder
    ) {
        HomeTeleportAnimationSession.TeleportKind safeKind =
                (kind != null) ? kind : HomeTeleportAnimationSession.TeleportKind.HOME;
        if (player == null || !player.isOnline()) {
            return CompletableFuture.completedFuture(ServiceResult.fail("messages.internal-error", "&c玩家已離線。"));
        }
        if (isAnimating(player)) {
            return CompletableFuture.completedFuture(ServiceResult.fail(
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行傳送，請稍候。"
            ));
        }
        if (player.isDead() || player.isSleeping()) {
            return CompletableFuture.completedFuture(ServiceResult.fail(
                    "messages.home-teleport-invalid-state",
                    "&c目前狀態無法啟動傳送協議。"
            ));
        }
        if (player.isInsideVehicle()) {
            return CompletableFuture.completedFuture(ServiceResult.fail(
                    "messages.home-teleport-in-vehicle",
                    "&c乘坐載具時無法啟動傳送協議，請先離開載具。"
            ));
        }
        if (destinationLocation == null
                || destinationLocation.getWorld() == null
                || Bukkit.getWorld(destinationLocation.getWorld().getUID()) == null) {
            return CompletableFuture.completedFuture(ServiceResult.fail(
                    "messages.home-invalid-world",
                    "&c目標 &f%home% &c所在的世界目前無法前往。",
                    buildTargetPlaceholders(safeKind, targetDisplayName)
            ));
        }
        if (plugin.getDungeonManager() != null
                && plugin.getDungeonManager().isDungeonWorld(destinationLocation.getWorld())
                && !player.hasPermission(com.kubryan.sfutilitybridge.dungeon.DungeonTeleportGuard.PERMISSION_BYPASS)) {
            return CompletableFuture.completedFuture(ServiceResult.fail(
                    "messages.dungeon-teleport-blocked",
                    "&c[地牢] 無法以傳送動畫進入地牢實例。"
            ));
        }
        if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
            player.teleport(destinationLocation);
            if (onArrivalRecorder != null) {
                onArrivalRecorder.run();
            }
            return CompletableFuture.completedFuture(ServiceResult.ok(
                    "messages.home-teleported",
                    "&a已離開地牢並傳送至目的地。"
            ));
        }

        player.closeInventory();

        // 若玩家正處於靈魂出竅狀態，先強制回魂並恢復真身位置與遊戲模式，再啟動無縫傳送動畫
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
        }

        Location origin = player.getLocation().clone();
        Location dest = destinationLocation.clone();
        CompletableFuture<Chunk> chunkFuture = dest.getWorld().getChunkAtAsync(dest.getBlockX() >> 4, dest.getBlockZ() >> 4);
        CompletableFuture<ServiceResult> resultFuture = new CompletableFuture<>();

        // 依玩家選擇的主題分派：非 TECH_ANCHOR 交給多主題演出引擎（次元裂隙／櫻花暗影瞬身／星艦量子分解）
        TeleportAnimationTheme theme = getTheme(player);
        if (theme != TeleportAnimationTheme.TECH_ANCHOR && theme != TeleportAnimationTheme.NONE) {
            CustomTeleportSession customSession = new CustomTeleportSession(
                    player.getUniqueId(),
                    safeKind,
                    targetDisplayName,
                    theme,
                    getRiftColor(player),
                    getStepStyle(player),
                    origin,
                    dest,
                    false,
                    chunkFuture,
                    resultFuture,
                    onArrivalRecorder
            );
            activeCustomSessions.put(player.getUniqueId(), customSession);
            launchCustomAnimator(player, customSession);
            return resultFuture;
        }

        boolean bedrock = InputValidator.isBedrockPlayer(player);

        double originApexY = computeSafeApexY(origin, bedrock);
        double destApexY = computeSafeApexY(dest, bedrock);

        HomeTeleportAnimationSession session = new HomeTeleportAnimationSession(
                player.getUniqueId(),
                safeKind,
                targetDisplayName,
                origin,
                dest,
                bedrock,
                originApexY,
                destApexY,
                resultFuture,
                onArrivalRecorder,
                chunkFuture
        );

        sessions.put(player.getUniqueId(), session);
        ensureTickTaskRunning();
        return resultFuture;
    }

    // =========================================================================
    // 主排程與狀態機
    // =========================================================================

    private void ensureTickTaskRunning() {
        if (tickTask == null || tickTask.isCancelled()) {
            tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllSessions, 0L, 1L);
        }
    }

    private void stopTickTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
    }

    private void tickAllSessions() {
        if (sessions.isEmpty()) {
            stopTickTask();
            return;
        }

        for (HomeTeleportAnimationSession session : new ArrayList<>(sessions.values())) {
            if (session.isFinished()) {
                sessions.remove(session.playerUuid());
                continue;
            }
            Player player = Bukkit.getPlayer(session.playerUuid());
            if (player == null || !player.isOnline()) {
                cleanupDisconnectedSession(session);
                continue;
            }

            switch (session.phase()) {
                case WAITING -> tickWaiting(player, session);
                case ASCENDING -> tickAscending(player, session);
                case FADING_OUT -> tickFadingOut(player, session);
                case SWITCHING -> tickSwitching(player, session);
                case FADING_IN -> tickFadingIn(player, session);
                case DESCENDING -> tickDescending(player, session);
            }
        }
    }

    private void tickWaiting(Player player, HomeTeleportAnimationSession session) {
        if (player.isDead() || player.isSleeping() || player.isInsideVehicle()) {
            cancelSession(player, session, "messages.home-teleport-invalid-state", "&c狀態變更，已中止歸航協議。");
            return;
        }

        if (cancelOnMoveDuringWait) {
            Location current = player.getLocation();
            Location origin = session.originLocation();
            if (current.getWorld() == null
                    || origin.getWorld() == null
                    || !current.getWorld().equals(origin.getWorld())
                    || current.distanceSquared(origin) > waitMoveThresholdSquared) {
                cancelSession(player, session, "messages.home-teleport-cancelled-move", "&e偵測到移動，已中止歸航協議。");
                return;
            }
        }

        int tick = session.phaseTick();
        int remaining = waitDurationTicks - tick;

        HomeTeleportAnimationSession.TeleportKind kind = session.kind();
        if (remaining > 0 && (remaining % 20 == 0 || tick == 0)) {
            int seconds = Math.max(1, (remaining + 19) / 20);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    kind.countdownKey(),
                    kind.countdownDefault(),
                    text -> text
                            .replace(kind.targetPlaceholder(), session.homeDisplayName())
                            .replace("%home%", session.homeDisplayName())
                            .replace("%seconds%", String.valueOf(seconds))
            );
            playCountdownBeep(player, seconds);
            spawnWaitingRing(player, session, tick, true);
        } else if (tick % (session.isBedrockPlayer() ? 4 : 2) == 0) {
            spawnWaitingRing(player, session, tick, false);
        }

        if (tick >= waitDurationTicks) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    kind.linkedKey(),
                    kind.linkedDefault(),
                    text -> text
                            .replace(kind.targetPlaceholder(), session.homeDisplayName())
                            .replace("%home%", session.homeDisplayName())
            );
            playLinkEstablishedSound(player);
            spawnLinkBurstAndBeam(player, session);
            beginAscent(player, session);
            return;
        }

        session.incrementPhaseTick();
    }

    private void beginAscent(Player player, HomeTeleportAnimationSession session) {
        dismountAll(player);

        Location liveOrigin = player.getLocation().clone();
        double liveOriginApexY = computeSafeApexY(liveOrigin, session.isBedrockPlayer());
        PotionEffect existingBlindness = player.getPotionEffect(PotionEffectType.BLINDNESS);
        PotionEffect existingDarkness = player.getPotionEffect(PotionEffectType.DARKNESS);

        session.capturePlayerState(
                liveOrigin,
                liveOriginApexY,
                player.getGameMode(),
                player.getAllowFlight(),
                player.isFlying(),
                player.getFlySpeed(),
                player.getWalkSpeed(),
                player.isInvulnerable(),
                player.getRemainingAir(),
                existingBlindness,
                existingDarkness
        );

        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0, 0, 0));
        player.setInvulnerable(true);
        player.setGameMode(GameMode.SPECTATOR);
        player.setFlySpeed(0.0f);

        Location eyeStart = liveOrigin.clone().add(0, EYE_HEIGHT_OFFSET, 0);
        if (shouldUseCameraEntity(session)) {
            spawnAndAttachCamera(player, session, eyeStart);
        } else {
            internalTeleport(player, liveOrigin);
        }

        playTakeoffSound(player);
        session.transitionTo(HomeTeleportAnimationSession.Phase.ASCENDING);
    }

    private void tickAscending(Player player, HomeTeleportAnimationSession session) {
        int tick = session.phaseTick();
        double progress = Math.min(1.0, (double) tick / ascentDurationTicks);
        double eased = easeInOutCubic(progress);

        Location takeoff = session.takeoffLocation();
        double startY = takeoff.getY() + (shouldUseCameraEntity(session) ? EYE_HEIGHT_OFFSET : 0.0);
        double targetY = session.originApexY();
        double y = lerp(startY, targetY, eased);
        float pitch = (float) lerp(session.startAscentPitch(), APEX_PITCH, easeOutCubic(progress));

        Location cameraLoc = new Location(takeoff.getWorld(), takeoff.getX(), y, takeoff.getZ(), takeoff.getYaw(), pitch);
        double nextY = lerp(startY, targetY, easeInOutCubic(Math.min(1.0, (double) (tick + 1) / ascentDurationTicks)));
        moveCamera(player, session, cameraLoc, tick, nextY - y);

        if (tick % (session.isBedrockPlayer() ? 4 : 2) == 0) {
            spawnAscentSpeedLines(player, session, cameraLoc, progress);
        }
        if (tick % 10 == 0 && tick > 0) {
            playAscentWindStep(player, progress);
        }

        if (tick >= ascentDurationTicks) {
            // 涵蓋淡出、最大區塊等待與淡入時間，確保區塊載入較慢時高空畫面不會提前亮起
            int maskDuration = fadeOutDurationTicks + CHUNK_LOAD_TIMEOUT_TICKS + fadeInDurationTicks + 20;
            applyFadeDarkness(player, session, maskDuration);
            sendFadeHoldTitle(player, session, fadeOutDurationTicks, CHUNK_LOAD_TIMEOUT_TICKS + 12, fadeInDurationTicks);
            playApexGatherSound(player);
            session.transitionTo(HomeTeleportAnimationSession.Phase.FADING_OUT);
            return;
        }

        session.incrementPhaseTick();
    }

    private void tickFadingOut(Player player, HomeTeleportAnimationSession session) {
        int tick = session.phaseTick();
        double progress = Math.min(1.0, (double) tick / fadeOutDurationTicks);

        Location takeoff = session.takeoffLocation();
        World world = takeoff.getWorld();
        double maxY = (world != null) ? (world.getMaxHeight() - 1.5) : (session.originApexY() + FADE_DRIFT_HEIGHT);
        double y = Math.min(maxY, session.originApexY() + (FADE_DRIFT_HEIGHT * progress));

        Location cameraLoc = new Location(world, takeoff.getX(), y, takeoff.getZ(), takeoff.getYaw(), APEX_PITCH);
        moveCamera(player, session, cameraLoc, tick, FADE_DRIFT_HEIGHT / fadeOutDurationTicks);

        if (tick % (session.isBedrockPlayer() ? 4 : 2) == 0) {
            spawnApexGatherRing(player, session, cameraLoc, progress);
        }

        if (tick >= fadeOutDurationTicks) {
            session.transitionTo(HomeTeleportAnimationSession.Phase.SWITCHING);
            return;
        }

        session.incrementPhaseTick();
    }

    private void tickSwitching(Player player, HomeTeleportAnimationSession session) {
        Location dest = session.destinationLocation();
        if (dest.getWorld() == null || Bukkit.getWorld(dest.getWorld().getUID()) == null) {
            abortSession(player, session, "messages.home-invalid-world", "&c家園 &f%home% &c所在的世界目前已失效。");
            return;
        }

        CompletableFuture<Chunk> chunkFuture = session.destinationChunkFuture();
        if (chunkFuture != null) {
            if (chunkFuture.isCompletedExceptionally()) {
                abortSession(player, session, "messages.home-invalid-world", "&c家園 &f%home% &c目的地區塊載入失敗。");
                return;
            }
            if (!chunkFuture.isDone() && session.phaseTick() < CHUNK_LOAD_TIMEOUT_TICKS) {
                session.incrementPhaseTick();
                return;
            }
        }

        // 畫面完全遮蔽後，切換鏡頭與玩家至 Home 上方（同世界與跨世界皆走同一路徑）
        // 目的地區塊已載入完成，重新計算安全高空點，確保地下室或礦洞目標也從地表上空俯衝降落
        session.setDestinationApexY(computeSafeApexY(dest, session.isBedrockPlayer()));
        detachAndRemoveCamera(player, session);

        double destSwitchY = Math.min(
                dest.getWorld().getMaxHeight() - 1.5,
                session.destinationApexY() + FADE_DRIFT_HEIGHT
        );
        Location destApex = new Location(
                dest.getWorld(),
                dest.getX(),
                destSwitchY,
                dest.getZ(),
                dest.getYaw(),
                APEX_PITCH
        );

        if (!internalTeleport(player, destApex)) {
            abortSession(player, session, "messages.home-invalid-world", "&c切換至家園 &f%home% &c上方時失敗，已安全返回原位。");
            return;
        }
        session.markSwitchedToDestination();

        if (shouldUseCameraEntity(session)) {
            spawnAndAttachCamera(player, session, destApex);
        }

        // 淡入前於 Home 地面點亮科技錨點落點粒子環
        spawnLandingAnchorRing(player, session, 0);
        session.transitionTo(HomeTeleportAnimationSession.Phase.FADING_IN);
    }

    private void tickFadingIn(Player player, HomeTeleportAnimationSession session) {
        int tick = session.phaseTick();
        double progress = Math.min(1.0, (double) tick / fadeInDurationTicks);

        if (tick == 2) {
            releaseDarknessAndFadeOutTitle(player, session, Math.max(4, fadeInDurationTicks - 2));
        }

        Location dest = session.destinationLocation();
        double maxY = dest.getWorld().getMaxHeight() - 1.5;
        double y = Math.min(maxY, session.destinationApexY() + (FADE_DRIFT_HEIGHT * (1.0 - progress)));
        Location cameraLoc = new Location(dest.getWorld(), dest.getX(), y, dest.getZ(), dest.getYaw(), APEX_PITCH);
        moveCamera(player, session, cameraLoc, tick, -FADE_DRIFT_HEIGHT / fadeInDurationTicks);

        if (tick % (session.isBedrockPlayer() ? 4 : 2) == 0) {
            spawnLandingAnchorRing(player, session, tick);
        }

        if (tick >= fadeInDurationTicks) {
            playDescentSound(player);
            session.transitionTo(HomeTeleportAnimationSession.Phase.DESCENDING);
            return;
        }

        session.incrementPhaseTick();
    }

    private void tickDescending(Player player, HomeTeleportAnimationSession session) {
        int tick = session.phaseTick();
        double progress = Math.min(1.0, (double) tick / descentDurationTicks);
        double eased = easeOutCubic(progress);

        Location dest = session.destinationLocation();
        double startY = session.destinationApexY();
        double endY = dest.getY() + (shouldUseCameraEntity(session) ? EYE_HEIGHT_OFFSET : 0.0);
        double y = lerp(startY, endY, eased);

        // 俯衝後半段平滑抬頭回到 Home 保存的原始朝向
        double pitchT = Math.clamp((progress - 0.35) / 0.65, 0.0, 1.0);
        float pitch = (float) lerp(APEX_PITCH, dest.getPitch(), easeInOutCubic(pitchT));
        float yaw = dest.getYaw();

        Location cameraLoc = new Location(dest.getWorld(), dest.getX(), y, dest.getZ(), yaw, pitch);
        double nextY = lerp(startY, endY, easeOutCubic(Math.min(1.0, (double) (tick + 1) / descentDurationTicks)));
        moveCamera(player, session, cameraLoc, tick, nextY - y);

        if (tick % (session.isBedrockPlayer() ? 4 : 2) == 0) {
            spawnLandingAnchorRing(player, session, tick + fadeInDurationTicks);
        }

        if (tick >= descentDurationTicks) {
            finishSessionSuccess(player, session);
            return;
        }

        session.incrementPhaseTick();
    }

    // =========================================================================
    // 完成、取消與狀態安全恢復
    // =========================================================================

    private void finishSessionSuccess(Player player, HomeTeleportAnimationSession session) {
        if (session.isFinished()) {
            return;
        }
        session.markFinished();
        sessions.remove(session.playerUuid());

        detachAndRemoveCamera(player, session);
        clearFadeVisuals(player, session);
        stopLoopingSounds(player);

        Location dest = session.destinationLocation();
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0, 0, 0));
        internalTeleport(player, dest);
        restorePlayerState(player, session);
        player.setNoDamageTicks(Math.max(player.getNoDamageTicks(), 40));

        if (session.onArrivalRecorder() != null) {
            try {
                session.onArrivalRecorder().run();
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "執行家園抵達回呼（Back／冷卻記錄）時發生錯誤", ex);
            }
        }

        playLandingSound(player);
        spawnLandingExpandWave(player, session);

        HomeTeleportAnimationSession.TeleportKind kind = session.kind();
        session.completeFuture(ServiceResult.ok(
                kind.arrivedKey(),
                kind.arrivedDefault(),
                buildTargetPlaceholders(kind, session.homeDisplayName())
        ));
    }

    private static Map<String, String> buildTargetPlaceholders(
            HomeTeleportAnimationSession.TeleportKind kind,
            String displayName
    ) {
        String key = kind.targetPlaceholder();
        if ("%home%".equals(key)) {
            return Map.of("%home%", displayName);
        }
        return Map.of(key, displayName, "%home%", displayName);
    }

    private void cancelSession(Player player, HomeTeleportAnimationSession session, String msgKey, String defaultMsg) {
        if (session.isFinished()) {
            return;
        }
        session.markFinished();
        sessions.remove(session.playerUuid());

        detachAndRemoveCamera(player, session);
        clearFadeVisuals(player, session);
        stopLoopingSounds(player);
        restorePlayerState(player, session);

        session.completeFuture(ServiceResult.fail(
                msgKey,
                defaultMsg,
                Map.of("%home%", session.homeDisplayName())
        ));
    }

    private void abortSession(Player player, HomeTeleportAnimationSession session, String msgKey, String defaultMsg) {
        if (session.isFinished()) {
            return;
        }
        // 若已完成高空切換並進入降落階段，直接安全落地並視為抵達，避免既抵達目的地又退費白嫖
        if (session.hasSwitchedToDestination()) {
            finishSessionSuccess(player, session);
            return;
        }
        session.markFinished();
        sessions.remove(session.playerUuid());

        detachAndRemoveCamera(player, session);
        clearFadeVisuals(player, session);
        stopLoopingSounds(player);

        Location safeReturn = resolveSafeReturnLocation(session);
        if (safeReturn != null) {
            internalTeleport(player, safeReturn);
        }
        restorePlayerState(player, session);

        session.completeFuture(ServiceResult.fail(
                msgKey,
                defaultMsg,
                Map.of("%home%", session.homeDisplayName())
        ));
    }

    private @Nullable Location resolveSafeReturnLocation(HomeTeleportAnimationSession session) {
        Location preferred = session.hasSwitchedToDestination()
                ? session.destinationLocation()
                : session.originLocation();
        if (preferred.getWorld() != null && Bukkit.getWorld(preferred.getWorld().getUID()) != null) {
            return preferred;
        }
        Location fallback = session.originLocation();
        if (fallback.getWorld() != null && Bukkit.getWorld(fallback.getWorld().getUID()) != null) {
            return fallback;
        }
        return null;
    }

    private void cleanupDisconnectedSession(HomeTeleportAnimationSession session) {
        if (session.isFinished()) {
            return;
        }
        session.markFinished();
        sessions.remove(session.playerUuid());

        ItemDisplay cam = session.cameraEntity();
        if (cam != null && !cam.isDead()) {
            cam.remove();
        }
        session.setCameraEntity(null);
        session.completeFuture(ServiceResult.fail("messages.internal-error", "&c傳送已因離線中止。"));
    }

    private void abortAllSessions() {
        for (HomeTeleportAnimationSession session : new ArrayList<>(sessions.values())) {
            Player player = Bukkit.getPlayer(session.playerUuid());
            if (player != null && player.isOnline()) {
                abortSession(player, session, "messages.home-teleport-cancelled-plugin", "&e傳送動畫已中止並恢復原位置。");
            } else {
                cleanupDisconnectedSession(session);
            }
        }
        sessions.clear();
    }

    private void restorePlayerState(Player player, HomeTeleportAnimationSession session) {
        if (!session.isStateCaptured() || !player.isOnline()) {
            return;
        }
        player.setGameMode(session.originalGameMode());
        player.setAllowFlight(session.originalAllowFlight());
        if (session.originalAllowFlight()) {
            player.setFlying(session.originalFlying());
        } else {
            player.setFlying(false);
        }
        player.setFlySpeed(session.originalFlySpeed());
        player.setWalkSpeed(session.originalWalkSpeed());
        player.setInvulnerable(session.originalInvulnerable());
        player.setRemainingAir(Math.max(player.getRemainingAir(), session.originalRemainingAir()));
        player.setFallDistance(0.0f);
        player.setVelocity(new Vector(0, 0, 0));

        PotionEffect prevBlindness = session.originalBlindness();
        if (prevBlindness != null) {
            player.addPotionEffect(prevBlindness);
        }
        PotionEffect prevDarkness = session.originalDarkness();
        if (prevDarkness != null) {
            player.addPotionEffect(prevDarkness);
        }
    }

    // =========================================================================
    // 鏡頭實體（Paper 26.3 ItemDisplay 原生平滑插值）與安全傳送操作
    // =========================================================================

    private boolean shouldUseCameraEntity(HomeTeleportAnimationSession session) {
        return !(session.isBedrockPlayer() && bedrockUseDirectSpectator);
    }

    private void spawnAndAttachCamera(Player player, HomeTeleportAnimationSession session, Location spawnLoc) {
        detachAndRemoveCamera(player, session);
        World world = spawnLoc.getWorld();
        if (world == null) {
            return;
        }

        ItemDisplay display = world.spawn(spawnLoc, ItemDisplay.class, entity -> {
            entity.setVisibleByDefault(false);
            entity.setGravity(false);
            entity.setInvulnerable(true);
            entity.setSilent(true);
            entity.setPersistent(false);
            entity.setItemStack(null);
            // 保留正常追蹤可視距離（空 ItemDisplay 本身完全不可見，設 0 會導致客戶端不追蹤鏡頭實體）
            entity.setViewRange(2.0f);
            entity.setTeleportDuration(2);
        });

        player.showEntity(plugin, display);
        session.setCameraEntity(display);
        player.setSpectatorTarget(display);

        // 補償 Paper 同 tick showEntity -> setSpectatorTarget 封包順序競態，
        // 確保客戶端收到 AddEntity 封包後必定成功切換至鏡頭實體視角
        UUID playerUuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player live = Bukkit.getPlayer(playerUuid);
            if (live == null || !live.isOnline() || session.isFinished()) {
                return;
            }
            if (session.cameraEntity() != display || display.isDead()) {
                return;
            }
            if (live.getGameMode() == GameMode.SPECTATOR) {
                live.setSpectatorTarget(null);
                live.setSpectatorTarget(display);
            }
        }, 1L);
    }

    private void moveCamera(Player player, HomeTeleportAnimationSession session, Location targetLoc, int phaseTick, double vyPerTick) {
        if (shouldUseCameraEntity(session)) {
            ItemDisplay cam = session.cameraEntity();
            if (cam == null || cam.isDead() || !cam.getWorld().equals(targetLoc.getWorld())) {
                spawnAndAttachCamera(player, session, targetLoc);
                return;
            }
            cam.teleport(targetLoc);
            if (!cam.equals(player.getSpectatorTarget())) {
                player.setSpectatorTarget(cam);
            }
        } else {
            // 基岩版透過 Geyser 轉譯：若每 tick（20Hz）都送 teleport 會導致手機端不斷重置插值與卡頓。
            // 改為每 N tick 校準位置一次，並以垂直速度平滑推進中間幀。
            if (phaseTick == 0 || (phaseTick % bedrockTeleportIntervalTicks) == 0) {
                internalTeleport(player, targetLoc);
            }
            player.setVelocity(new Vector(0.0, Math.clamp(vyPerTick, -3.5, 3.5), 0.0));
        }
    }

    private void detachAndRemoveCamera(Player player, HomeTeleportAnimationSession session) {
        ItemDisplay cam = session.cameraEntity();
        if (player != null && player.isOnline() && player.getGameMode() == GameMode.SPECTATOR) {
            if (cam != null && cam.equals(player.getSpectatorTarget())) {
                player.setSpectatorTarget(null);
            }
        }
        if (cam != null && !cam.isDead()) {
            cam.remove();
        }
        session.setCameraEntity(null);
    }

    private void dismountAll(Player player) {
        if (player.isInsideVehicle()) {
            player.leaveVehicle();
        }
        if (!player.getPassengers().isEmpty()) {
            player.eject();
        }
    }

    /**
     * 使用 TeleportCause.UNKNOWN 執行所有動畫內部中繼與落點傳送：
     * EssentialsX 的 EssentialsPlayerListener#onPlayerTeleport 僅監聽 PLUGIN 與 COMMAND，
     * 因此不會將升空過程、高空切換或中止恢復的中繼座標寫入玩家的 /back 位置。
     */
    private boolean internalTeleport(Player player, Location location) {
        dismountAll(player);
        UUID uuid = player.getUniqueId();
        internalTeleports.add(uuid);
        try {
            return player.teleport(location, PlayerTeleportEvent.TeleportCause.UNKNOWN);
        } finally {
            internalTeleports.remove(uuid);
        }
    }

    private double computeSafeApexY(Location base, boolean bedrock) {
        double effectiveAscent = bedrock ? Math.min(ascentHeight, bedrockMaxAscentHeight) : ascentHeight;
        World world = base.getWorld();
        if (world == null) {
            return base.getY() + effectiveAscent;
        }
        double worldHardCap = world.getMaxHeight() - FADE_DRIFT_HEIGHT - 2.0;
        double ceiling = worldHardCap;
        double referenceY = base.getY();

        if (world.getEnvironment() == World.Environment.NETHER && base.getY() < 124.0) {
            ceiling = Math.min(ceiling, 122.0 - FADE_DRIFT_HEIGHT);
        } else {
            // 非地獄維度：若玩家位於礦洞、地下室或室內，以地表最高方塊為基準升空，
            // 確保鏡頭必定穿透洞頂升至開闊天空，而非停留在地下岩層中。
            int bx = base.getBlockX();
            int bz = base.getBlockZ();
            if (world.isChunkLoaded(bx >> 4, bz >> 4)) {
                int highestBlockY = world.getHighestBlockYAt(bx, bz);
                if (highestBlockY + 1.0 > referenceY) {
                    referenceY = highestBlockY + 1.0;
                }
            }
        }

        double desired = referenceY + effectiveAscent;
        double minEyeCeiling = Math.min(worldHardCap, base.getY() + EYE_HEIGHT_OFFSET + 2.0);
        return Math.max(minEyeCeiling, Math.min(desired, ceiling));
    }

    // =========================================================================
    // 畫面淡出／淡入與科技錨點特效（粒子與音效）
    // =========================================================================

    private void applyFadeDarkness(Player player, HomeTeleportAnimationSession session, int durationTicks) {
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, durationTicks, 0, false, false, false));
        // 基岩版手機端套用 DARKNESS（伏守者動態脈衝霧效）容易造成 GPU 掉幀，僅對 Java 版疊加
        if (!session.isBedrockPlayer()) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, durationTicks, 0, false, false, false));
        }
    }

    private void releaseDarknessAndFadeOutTitle(Player player, HomeTeleportAnimationSession session, int fadeOutTicks) {
        if (!player.isOnline()) {
            return;
        }
        if (session.originalBlindness() == null) {
            player.removePotionEffect(PotionEffectType.BLINDNESS);
        }
        if (session.originalDarkness() == null) {
            player.removePotionEffect(PotionEffectType.DARKNESS);
        }
        Title fadeOutTitle = Title.title(
                Component.empty(),
                BaseMenu.colorizeItemText(session.kind().fadeDoneSubtitle()),
                Title.Times.times(
                        Duration.ZERO,
                        Duration.ofMillis(100L),
                        Duration.ofMillis(fadeOutTicks * 50L)
                )
        );
        player.showTitle(fadeOutTitle);
    }

    private void clearFadeVisuals(Player player, HomeTeleportAnimationSession session) {
        if (!player.isOnline()) {
            return;
        }
        if (session.originalBlindness() == null) {
            player.removePotionEffect(PotionEffectType.BLINDNESS);
        }
        if (session.originalDarkness() == null) {
            player.removePotionEffect(PotionEffectType.DARKNESS);
        }
        player.clearTitle();
    }

    private void sendFadeHoldTitle(Player player, HomeTeleportAnimationSession session, int fadeInTicks, int stayTicks, int fadeOutTicks) {
        Title title = Title.title(
                Component.empty(),
                BaseMenu.colorizeItemText(session.kind().fadeHoldSubtitle()),
                Title.Times.times(
                        Duration.ofMillis(fadeInTicks * 50L),
                        Duration.ofMillis(stayTicks * 50L),
                        Duration.ofMillis(fadeOutTicks * 50L)
                )
        );
        player.showTitle(title);
    }

    private double densityFor(HomeTeleportAnimationSession session) {
        return session.isBedrockPlayer() ? bedrockParticleDensity : javaParticleDensity;
    }

    private void spawnWaitingRing(Player player, HomeTeleportAnimationSession session, int tick, boolean pulse) {
        if (!particlesEnabled) {
            return;
        }
        Location center = player.getLocation();
        double progress = Math.min(1.0, (double) tick / waitDurationTicks);
        double radius = lerp(1.55, 0.72, progress);
        int points = Math.max(6, (int) Math.round((pulse ? 20 : 14) * densityFor(session)));
        double angleOffset = tick * 0.14;
        Particle.DustOptions dust = pulse ? BRIGHT_CYAN_DUST : CYAN_DUST;

        for (int i = 0; i < points; i++) {
            double angle = angleOffset + (2.0 * Math.PI * i / points);
            double x = center.getX() + Math.cos(angle) * radius;
            double z = center.getZ() + Math.sin(angle) * radius;
            emitDust(player, center.getWorld(), x, center.getY() + 0.12, z, dust);
            if (pulse && i % 4 == 0) {
                emitParticle(player, center.getWorld(), Particle.ELECTRIC_SPARK, x, center.getY() + 0.25, z, 0.0, 0.04, 0.0);
            }
        }
    }

    private void spawnLinkBurstAndBeam(Player player, HomeTeleportAnimationSession session) {
        if (!particlesEnabled) {
            return;
        }
        Location center = player.getLocation();
        double density = densityFor(session);

        // 粒子環向上爆開
        int ringPoints = Math.max(8, (int) Math.round(24 * density));
        for (int i = 0; i < ringPoints; i++) {
            double angle = (2.0 * Math.PI * i / ringPoints);
            double x = center.getX() + Math.cos(angle) * 0.85;
            double z = center.getZ() + Math.sin(angle) * 0.85;
            emitDust(player, center.getWorld(), x, center.getY() + 0.2, z, BRIGHT_CYAN_DUST);
            emitParticle(player, center.getWorld(), Particle.END_ROD, x, center.getY() + 0.3, z, 0.0, 0.25, 0.0);
        }

        // 細光柱向上延伸
        int beamSteps = Math.max(8, (int) Math.round(18 * density));
        for (int i = 0; i < beamSteps; i++) {
            double y = center.getY() + 0.4 + (i * 0.65);
            emitParticle(player, center.getWorld(), Particle.END_ROD, center.getX(), y, center.getZ(), 0.0, 0.0, 0.0);
            if (i % 2 == 0) {
                emitDust(player, center.getWorld(), center.getX(), y, center.getZ(), BRIGHT_CYAN_DUST);
            }
        }
    }

    private void spawnAscentSpeedLines(Player player, HomeTeleportAnimationSession session, Location cameraLoc, double progress) {
        if (!particlesEnabled) {
            return;
        }
        int pairs = Math.max(1, (int) Math.round(3 * densityFor(session)));
        double yawRad = Math.toRadians(cameraLoc.getYaw());
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);

        for (int i = 0; i < pairs; i++) {
            double side = (i % 2 == 0) ? 1.0 : -1.0;
            double lateral = (2.4 + (i * 0.55)) * side;
            double offsetY = 1.5 - (i * 1.1);
            double x = cameraLoc.getX() + rightX * lateral;
            double z = cameraLoc.getZ() + rightZ * lateral;
            double y = cameraLoc.getY() + offsetY;
            emitParticle(player, cameraLoc.getWorld(), Particle.END_ROD, x, y, z, 0.0, -0.35 - (0.35 * progress), 0.0);
        }
    }

    private void spawnApexGatherRing(Player player, HomeTeleportAnimationSession session, Location cameraLoc, double progress) {
        if (!particlesEnabled) {
            return;
        }
        double radius = lerp(2.8, 0.65, progress);
        int points = Math.max(6, (int) Math.round(14 * densityFor(session)));
        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i / points) + (progress * Math.PI);
            double x = cameraLoc.getX() + Math.cos(angle) * radius;
            double z = cameraLoc.getZ() + Math.sin(angle) * radius;
            emitDust(player, cameraLoc.getWorld(), x, cameraLoc.getY() - 2.2, z, DEEP_CYAN_DUST);
        }
    }

    private void spawnLandingAnchorRing(Player player, HomeTeleportAnimationSession session, int animTick) {
        if (!particlesEnabled) {
            return;
        }
        Location dest = session.destinationLocation();
        int points = Math.max(8, (int) Math.round(18 * densityFor(session)));
        double angleOffset = animTick * 0.12;
        for (int i = 0; i < points; i++) {
            double angle = angleOffset + (2.0 * Math.PI * i / points);
            double x = dest.getX() + Math.cos(angle) * 1.25;
            double z = dest.getZ() + Math.sin(angle) * 1.25;
            emitDust(player, dest.getWorld(), x, dest.getY() + 0.15, z, CYAN_DUST);
            if (i % 6 == 0) {
                emitParticle(player, dest.getWorld(), Particle.SOUL_FIRE_FLAME, x, dest.getY() + 0.2, z, 0.0, 0.03, 0.0);
            }
        }
    }

    private void spawnLandingExpandWave(Player player, HomeTeleportAnimationSession session) {
        if (!particlesEnabled) {
            return;
        }
        Location dest = session.destinationLocation();
        double density = densityFor(session);
        int steps = 5;
        for (int step = 0; step < steps; step++) {
            final int currentStep = step;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline() || dest.getWorld() == null) {
                    return;
                }
                double radius = 0.8 + (currentStep * 0.65);
                int points = Math.max(8, (int) Math.round(20 * density));
                Particle.DustOptions dust = (currentStep <= 1) ? BRIGHT_CYAN_DUST : CYAN_DUST;
                for (int i = 0; i < points; i++) {
                    double angle = (2.0 * Math.PI * i / points);
                    double x = dest.getX() + Math.cos(angle) * radius;
                    double z = dest.getZ() + Math.sin(angle) * radius;
                    emitDust(player, dest.getWorld(), x, dest.getY() + 0.15, z, dust);
                }
            }, step * 2L);
        }
    }

    private void emitDust(Player player, World world, double x, double y, double z, Particle.DustOptions dust) {
        if (world == null) {
            return;
        }
        if (onlyVisibleToTeleportingPlayer) {
            player.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, dust);
        } else {
            world.spawnParticle(Particle.DUST, x, y, z, 1, 0, 0, 0, 0, dust);
        }
    }

    private void emitParticle(Player player, World world, Particle particle, double x, double y, double z, double ox, double oy, double oz) {
        if (world == null) {
            return;
        }
        if (onlyVisibleToTeleportingPlayer) {
            player.spawnParticle(particle, x, y, z, 0, ox, oy, oz, 1.0);
        } else {
            world.spawnParticle(particle, x, y, z, 0, ox, oy, oz, 1.0);
        }
    }

    private void playCountdownBeep(Player player, int secondsLeft) {
        if (!soundsEnabled) {
            return;
        }
        float pitch = switch (secondsLeft) {
            case 3 -> 1.15f;
            case 2 -> 1.40f;
            default -> 1.65f;
        };
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BIT, 0.55f, pitch);
    }

    private void playLinkEstablishedSound(Player player) {
        if (!soundsEnabled) {
            return;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.55f);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.4f);
    }

    private void playTakeoffSound(Player player) {
        if (!soundsEnabled) {
            return;
        }
        player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 0.45f, 1.35f);
        player.playSound(player.getLocation(), Sound.ITEM_ELYTRA_FLYING, 0.4f, 1.0f);
    }

    private void playAscentWindStep(Player player, double progress) {
        if (!soundsEnabled) {
            return;
        }
        float vol = (float) lerp(0.25, 0.60, progress);
        float pitch = (float) lerp(1.1, 1.65, progress);
        player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, vol, pitch);
    }

    private void playApexGatherSound(Player player) {
        if (!soundsEnabled) {
            return;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_CONDUIT_ACTIVATE, 0.5f, 1.75f);
    }

    private void playDescentSound(Player player) {
        if (!soundsEnabled) {
            return;
        }
        player.playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_2, 0.5f, 1.25f);
    }

    private void playLandingSound(Player player) {
        if (!soundsEnabled) {
            return;
        }
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.55f);
    }

    private void stopLoopingSounds(Player player) {
        if (player.isOnline()) {
            player.stopSound(Sound.ITEM_ELYTRA_FLYING);
        }
    }

    // =========================================================================
    // 指令攔截（/home 套用歸航動畫）與安全防呆事件監聽
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        HomeTeleportAnimationSession session = sessions.get(player.getUniqueId());
        String raw = event.getMessage().trim();
        if (raw.isEmpty()) {
            return;
        }

        String withoutSlash = raw.startsWith("/") ? raw.substring(1).trim() : raw;
        if (withoutSlash.isEmpty()) {
            return;
        }
        String[] parts = withoutSlash.split("\\s+");
        String normalizedLabel = stripNamespace(parts[0]).toLowerCase(Locale.ROOT);

        // 1. 動畫執行期間攔截重入與衝突指令
        CustomTeleportSession customSession = activeCustomSessions.get(player.getUniqueId());
        if (customSession != null && !customSession.isPreviewOnly() && BLOCKED_WAIT_COMMANDS.contains(normalizedLabel)) {
            event.setCancelled(true);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行傳送，請稍候。"
            );
            return;
        }
        if (session != null) {
            boolean allowAdminReload = normalizedLabel.equals("sfbridge")
                    && parts.length >= 2
                    && parts[1].equalsIgnoreCase("reload")
                    && player.hasPermission(MainCommand.PERMISSION_ADMIN);
            if (!allowAdminReload && (session.isInFlight() || BLOCKED_WAIT_COMMANDS.contains(normalizedLabel))) {
                event.setCancelled(true);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.home-teleport-in-progress",
                        "&e你目前正在進行家園傳送，請稍候。"
                );
            }
            return;
        }

        // 1.5 無參數輸入 /home、/homes、/warp、/warps 時直接開啟 GUI（基岩版自動導向原生表單），
        // 有帶名稱（如 /home 家園名）時仍維持直接傳送；地牢世界內則放行交由 DungeonTeleportGuard 攔截。
        boolean inDungeon = plugin.getDungeonManager() != null
                && plugin.getDungeonManager().isDungeonWorld(player.getWorld());
        if (!inDungeon && parts.length == 1) {
            if (normalizedLabel.equals("homes") || normalizedLabel.equals("ehomes")
                    || isHomeTeleportCommandLabel(parts[0])) {
                HomeService hs = plugin.getServiceManager().getHomeService();
                if (hs != null && hs.isEnabled()) {
                    event.setCancelled(true);
                    new com.kubryan.sfutilitybridge.gui.HomeMenu(plugin, player).open();
                    return;
                }
            }
            if (normalizedLabel.equals("warps") || normalizedLabel.equals("ewarps")
                    || isWarpTeleportCommandLabel(parts[0])) {
                WarpService ws = plugin.getServiceManager().getWarpService();
                if (ws != null && ws.isEnabled()) {
                    event.setCancelled(true);
                    new com.kubryan.sfutilitybridge.gui.WarpMenu(plugin, player).open();
                    return;
                }
            }
        }

        // 2. 非動畫期間：若啟用指令動畫且玩家個人開關開啟，將 /home 與 /back 導向無縫傳送流程
        if (!applyToHomeCommand || !isAnimationEnabledFor(player)) {
            return;
        }

        if (isBackTeleportCommandLabel(parts[0]) && parts.length == 1) {
            if (!isSourceEnabled(HomeTeleportAnimationSession.TeleportKind.BACK)) {
                return;
            }
            BackService backService = plugin.getServiceManager().getBackService();
            if (backService != null && backService.isEnabled()) {
                event.setCancelled(true);
                executeCommandServiceTeleport(player, "back", () -> backService.teleportBack(player));
            }
            return;
        }

        if (isWarpTeleportCommandLabel(parts[0]) && parts.length == 2) {
            if (!isSourceEnabled(HomeTeleportAnimationSession.TeleportKind.WARP)) {
                return;
            }
            WarpService warpService = plugin.getServiceManager().getWarpService();
            if (warpService != null && warpService.isEnabled()) {
                String warpName = parts[1].trim();
                if (!warpName.isEmpty()) {
                    event.setCancelled(true);
                    executeCommandServiceTeleport(player, "warp-teleport", () -> warpService.teleportWarp(player, warpName));
                }
            }
            return;
        }

        if (isSpawnTeleportCommandLabel(parts[0]) && parts.length == 1) {
            if (!isSourceEnabled(HomeTeleportAnimationSession.TeleportKind.SPAWN)) {
                return;
            }
            Location spawnLoc = resolveServerSpawnLocation(player);
            if (spawnLoc != null) {
                event.setCancelled(true);
                String worldLabel = BaseMenu.formatWorldDisplay(plugin, spawnLoc.getWorld().getName(), true)
                        .replaceAll("&[0-9a-fk-orA-FK-OR]", "");
                executeCommandServiceTeleport(player, "home-teleport", () -> startTeleport(
                        player,
                        HomeTeleportAnimationSession.TeleportKind.SPAWN,
                        worldLabel,
                        spawnLoc,
                        null
                ));
            }
            return;
        }

        if (!isHomeTeleportCommandLabel(parts[0]) || !isSourceEnabled(HomeTeleportAnimationSession.TeleportKind.HOME)) {
            return;
        }
        // 僅處理無參數 (/home) 或單一家園名稱 (/home <name>)；含冒號的管理員語法 (/home player:home) 交還 Essentials
        if (parts.length > 2) {
            return;
        }

        HomeService homeService = plugin.getServiceManager().getHomeService();
        if (homeService == null || !homeService.isEnabled()) {
            return;
        }

        if (parts.length == 1) {
            List<HomeService.HomeEntry> entries = homeService.getHomeEntries(player);
            if (entries.size() != 1) {
                return;
            }
            event.setCancelled(true);
            String singleHome = entries.get(0).name();
            executeCommandServiceTeleport(player, "home-teleport", () -> homeService.teleportHome(player, singleHome));
            return;
        }

        String targetHome = parts[1].trim();
        if (targetHome.isEmpty() || targetHome.contains(":")) {
            return;
        }
        if (targetHome.equalsIgnoreCase("bed")) {
            boolean hasLiteralBedHome = homeService.getHomeEntries(player).stream()
                    .anyMatch(e -> e.name() != null && e.name().equalsIgnoreCase("bed"));
            if (!hasLiteralBedHome) {
                return;
            }
        }

        event.setCancelled(true);
        executeCommandServiceTeleport(player, "home-teleport", () -> homeService.teleportHome(player, targetHome));
    }

    private void sendHomeDisplayList(Player player, List<HomeService.HomeEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.home-list-empty", "&e你目前還沒有設定任何家園。");
            return;
        }
        net.kyori.adventure.text.TextComponent.Builder builder = net.kyori.adventure.text.Component.text()
                .append(BaseMenu.colorizeItemText("&e你的家園（&f" + entries.size() + "&e 個）："));
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                builder.append(BaseMenu.colorizeItemText("&7、"));
            }
            String name = entries.get(i).name();
            builder.append(
                    BaseMenu.colorizeItemText("&a" + name)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/home " + name))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    BaseMenu.colorizeItemText("&e點擊傳送至家園：&f" + name)
                            ))
            );
        }
        player.sendMessage(builder.build());
    }

    private void sendWarpDisplayList(Player player, List<WarpService.WarpEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.warp-list-empty", "&e目前沒有可用的傳送地標。");
            return;
        }
        net.kyori.adventure.text.TextComponent.Builder builder = net.kyori.adventure.text.Component.text()
                .append(BaseMenu.colorizeItemText("&e可用地標（&f" + entries.size() + "&e 個）："));
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                builder.append(BaseMenu.colorizeItemText("&7、"));
            }
            String name = entries.get(i).name();
            builder.append(
                    BaseMenu.colorizeItemText("&b" + name)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.runCommand("/warp " + name))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    BaseMenu.colorizeItemText("&e點擊傳送至地標：&f" + name)
                            ))
            );
        }
        player.sendMessage(builder.build());
    }

    private static String stripNamespace(String rawLabel) {
        int colon = rawLabel.indexOf(':');
        return (colon >= 0 && colon + 1 < rawLabel.length()) ? rawLabel.substring(colon + 1) : rawLabel;
    }

    private static boolean isHomeTeleportCommandLabel(String rawLabel) {
        String lower = rawLabel.toLowerCase(Locale.ROOT);
        int colon = lower.indexOf(':');
        if (colon >= 0) {
            String ns = lower.substring(0, colon);
            if (!ns.equals("essentials")) {
                return false;
            }
            lower = lower.substring(colon + 1);
        }
        return lower.equals("home") || lower.equals("ehome");
    }

    private static boolean isBackTeleportCommandLabel(String rawLabel) {
        String lower = rawLabel.toLowerCase(Locale.ROOT);
        int colon = lower.indexOf(':');
        if (colon >= 0) {
            String ns = lower.substring(0, colon);
            if (!ns.equals("essentials")) {
                return false;
            }
            lower = lower.substring(colon + 1);
        }
        return lower.equals("back") || lower.equals("eback") || lower.equals("return") || lower.equals("ereturn");
    }

    private static boolean isWarpTeleportCommandLabel(String rawLabel) {
        String lower = stripNamespace(rawLabel).toLowerCase(Locale.ROOT);
        return lower.equals("warp") || lower.equals("ewarp");
    }

    private static boolean isSpawnTeleportCommandLabel(String rawLabel) {
        String lower = stripNamespace(rawLabel).toLowerCase(Locale.ROOT);
        return lower.equals("spawn") || lower.equals("espawn");
    }

    private @Nullable Location resolveServerSpawnLocation(Player player) {
        try {
            org.bukkit.plugin.Plugin essSpawn = Bukkit.getPluginManager().getPlugin("EssentialsSpawn");
            if (essSpawn != null && essSpawn.isEnabled()) {
                var getSpawn = essSpawn.getClass().getMethod("getSpawn", String.class);
                Object locObj = getSpawn.invoke(essSpawn, "default");
                if (locObj instanceof Location loc && loc.getWorld() != null) {
                    return loc.clone();
                }
            }
        } catch (Throwable ignored) {
        }
        List<World> worlds = Bukkit.getWorlds();
        if (!worlds.isEmpty()) {
            return worlds.get(0).getSpawnLocation().clone();
        }
        return player.getWorld().getSpawnLocation().clone();
    }

    private void executeCommandServiceTeleport(
            Player player,
            String cooldownKey,
            java.util.function.Supplier<CompletableFuture<ServiceResult>> actionSupplier
    ) {
        long remaining = plugin.getCooldownManager().getRemainingSeconds(player, cooldownKey);
        if (remaining > 0L) {
            playGuiFeedbackSound(player, false);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.on-cooldown",
                    "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                    text -> text.replace("%seconds%", String.valueOf(remaining))
            );
            return;
        }

        UUID uuid = player.getUniqueId();
        if (!commandPendingActions.add(uuid)) {
            return;
        }

        CompletableFuture<ServiceResult> future;
        try {
            future = actionSupplier.get();
        } catch (Throwable ex) {
            commandPendingActions.remove(uuid);
            plugin.getLogger().log(Level.SEVERE, "透過指令啟動無縫傳送動畫時發生非預期錯誤", ex);
            return;
        }

        future.whenComplete((result, throwable) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    commandPendingActions.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "執行指令無縫傳送動畫時發生非預期錯誤", throwable);
                        playGuiFeedbackSound(player, false);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.internal-error",
                                "&c執行功能時發生內部錯誤，請聯繫管理員。"
                        );
                        return;
                    }
                    if (result == null) {
                        return;
                    }
                    boolean ok = result.status() == ServiceResult.Status.SUCCESS;
                    if (ok) {
                        plugin.getCooldownManager().applyCooldown(player, cooldownKey);
                    }
                    playGuiFeedbackSound(player, ok);
                    BaseMenu.sendResult(plugin, player, result);
                })
        );
    }

    private void playGuiFeedbackSound(Player player, boolean success) {
        boolean guiSounds = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
        if (!guiSounds) {
            return;
        }
        if (success) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        } else {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStopSpectating(PlayerStopSpectatingEntityEvent event) {
        HomeTeleportAnimationSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null && session.isInFlight()
                && session.cameraEntity() != null
                && session.cameraEntity().equals(event.getSpectatorTarget())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        CustomTeleportSession customSession = activeCustomSessions.get(player.getUniqueId());
        if (customSession != null) {
            if (!customSession.isPreviewOnly() && cancelOnDamageDuringWait) {
                abortCustomSession(customSession, "&c受到傷害，傳送已安全中止。");
            }
            return;
        }
        HomeTeleportAnimationSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        if (session.isInFlight()) {
            event.setCancelled(true);
        } else if (cancelOnDamageDuringWait) {
            cancelSession(player, session, "messages.home-teleport-cancelled-damage", "&c受到傷害，已中止歸航協議。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player player && isAnimating(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityMount(EntityMountEvent event) {
        if (event.getEntity() instanceof Player player && isAnimating(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        commandPendingActions.remove(player.getUniqueId());
        CustomTeleportSession customSession = activeCustomSessions.get(player.getUniqueId());
        if (customSession != null) {
            abortCustomSession(customSession, null);
        }
        HomeTeleportAnimationSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            return;
        }
        boolean arrivedBySwitch = session.hasSwitchedToDestination();
        if (session.isInFlight()) {
            detachAndRemoveCamera(player, session);
            clearFadeVisuals(player, session);
            Location safeReturn = resolveSafeReturnLocation(session);
            if (safeReturn != null) {
                internalTeleport(player, safeReturn);
            }
            restorePlayerState(player, session);
        }
        if (arrivedBySwitch) {
            // 已切換至目的地後斷線：落地並視為完成抵達，避免繞過冷卻與費用白嫖傳送
            if (!session.isFinished()) {
                session.markFinished();
                sessions.remove(session.playerUuid());
                if (session.onArrivalRecorder() != null) {
                    try {
                        session.onArrivalRecorder().run();
                    } catch (Exception ex) {
                        plugin.getLogger().log(Level.WARNING, "斷線落地執行抵達回呼時發生錯誤", ex);
                    }
                }
                HomeTeleportAnimationSession.TeleportKind kind = session.kind();
                session.completeFuture(ServiceResult.ok(
                        kind.arrivedKey(),
                        kind.arrivedDefault(),
                        buildTargetPlaceholders(kind, session.homeDisplayName())
                ));
            }
            return;
        }
        cleanupDisconnectedSession(session);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        CustomTeleportSession customSession = activeCustomSessions.get(player.getUniqueId());
        if (customSession != null) {
            abortCustomSession(customSession, null);
        }
        HomeTeleportAnimationSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            cancelSession(player, session, "messages.home-teleport-invalid-state", "&c角色死亡，已中止歸航協議。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStartSpectatingEntity(PlayerStartSpectatingEntityEvent event) {
        Player player = event.getPlayer();
        HomeTeleportAnimationSession session = sessions.get(player.getUniqueId());
        if (session == null || !session.isInFlight()) {
            return;
        }
        ItemDisplay cam = session.cameraEntity();
        if (cam == null || !event.getNewSpectatorTarget().equals(cam)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        HomeTeleportAnimationSession session = sessions.get(uuid);
        if (session == null || internalTeleports.contains(uuid)) {
            return;
        }
        // 動畫旁觀期間禁止透過旁觀者快捷選單瞬移至他人附近
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExternalTeleportCommitted(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        HomeTeleportAnimationSession session = sessions.get(uuid);
        if (session == null || internalTeleports.contains(uuid)) {
            return;
        }
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE) {
            return;
        }
        // 僅在外部傳送確定未被取消時結束動畫，防止高空提前解鎖無敵摔死
        cancelSession(player, session, "messages.home-teleport-cancelled-external", "&e偵測到外部傳送介入，已中止歸航協議。");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && isAnimating(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        HomeTeleportAnimationSession session = sessions.get(event.getPlayer().getUniqueId());
        if (session != null && session.isInFlight()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (isAnimating(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // 數學緩動工具
    // =========================================================================

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double easeInOutCubic(double t) {
        return t < 0.5 ? 4.0 * t * t * t : 1.0 - Math.pow(-2.0 * t + 2.0, 3) / 2.0;
    }

    private static double easeOutCubic(double t) {
        return 1.0 - Math.pow(1.0 - t, 3);
    }
}
