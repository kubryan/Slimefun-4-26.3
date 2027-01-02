package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance;
import com.kubryan.sfutilitybridge.furniture.FurnitureManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.ConfirmMode;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GameOutcome;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.MoveResult;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.StreakUpdateResult;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TablePhase;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TableStreakRecord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameTableSession.PendingCellConfirm;
import com.kubryan.sfutilitybridge.furniture.boardgame.TabletopRayMath.HoloButtonBounds;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 客廳胡桃木棋盤桌核心協調器：
 * <ul>
 *     <li>統籌牌桌狀態機、全息投影按鈕分派、視線射線桌面直點、骨牌翻轉動畫與桌靈 AI 排程。</li>
 *     <li>維護回合逾時、離席距離保護、一人一桌鎖、旁觀加油粒子與分遊戲連勝牌坊／個人趣味統計。</li>
 * </ul>
 */
public final class BoardGameManager {

    private static final long DOUBLE_CLICK_WINDOW_MS = 3500L;
    private static final long RESIGN_CONFIRM_WINDOW_MS = 4000L;
    private static final long AI_THINK_DELAY_MS = 550L;

    private final SFUtilityBridge plugin;
    private final FurnitureManager furnitureManager;
    private final BoardGameRepository repository;
    private final BoardGameRenderer renderer;

    private final Map<UUID, BoardGameTableSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerActiveTable = new ConcurrentHashMap<>();
    private final Map<UUID, ConfirmMode> playerConfirmPrefs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cheerCooldowns = new ConcurrentHashMap<>();
    private final Map<String, TableStreakRecord> streaksByKey = new ConcurrentHashMap<>();
    private final Map<String, PlayerGameStats> statsByKey = new ConcurrentHashMap<>();

    // 設定值
    private volatile boolean enabled = true;
    private volatile int turnTimeoutSeconds = 60;
    private volatile double awayDistanceBlocks = 12.0;
    private volatile int awayTimeoutSeconds = 20;
    private volatile int waitingTimeoutSeconds = 30;
    private volatile int finishDisplaySeconds = 8;
    private volatile int memoryMismatchDelayTicks = 24;
    private volatile int reversiFlipStepTicks = 2;
    private volatile long cheerCooldownMs = 2000L;
    private volatile int plaqueRotateSeconds = 6;
    private volatile int minMovesGomoku = 10;
    private volatile int minMovesReversi = 10;
    private volatile int minPairsMemory = 4;

    private BukkitTask runtimeTickTask;
    private long tickCounter = 0L;
    private boolean started = false;

    public BoardGameManager(SFUtilityBridge plugin, FurnitureManager furnitureManager) {
        this.plugin = plugin;
        this.furnitureManager = furnitureManager;
        this.repository = new BoardGameRepository(plugin);
        this.renderer = new BoardGameRenderer(plugin);
        reloadConfigSettings();
    }

    public boolean isEnabled() {
        return enabled && furnitureManager.isEnabled();
    }

    public BoardGameRenderer getRenderer() {
        return renderer;
    }

    public void start() {
        if (started) {
            return;
        }
        started = true;
        reloadConfigSettings();
        renderer.sweepOrphanedEntitiesInAllWorlds();

        BoardGameRepository.LoadedData loaded = repository.initializeAndLoadAll();
        streaksByKey.clear();
        for (TableStreakRecord rec : loaded.streaks()) {
            streaksByKey.put(streakKey(rec.instanceId(), rec.gameType()), rec);
        }
        statsByKey.clear();
        for (PlayerGameStats st : loaded.stats()) {
            statsByKey.put(statsKey(st.playerUuid(), st.gameType()), st);
        }

        startScheduler();
    }

    public void reloadConfigSettings() {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("furniture.board-games");
        this.enabled = sec == null || sec.getBoolean("enabled", true);
        this.turnTimeoutSeconds = sec != null ? Math.max(15, Math.min(300, sec.getInt("turn-timeout-seconds", 60))) : 60;
        this.awayDistanceBlocks = sec != null ? Math.max(5.0, Math.min(48.0, sec.getDouble("away-distance-blocks", 12.0))) : 12.0;
        this.awayTimeoutSeconds = sec != null ? Math.max(5, Math.min(120, sec.getInt("away-timeout-seconds", 20))) : 20;
        this.waitingTimeoutSeconds = sec != null ? Math.max(10, Math.min(120, sec.getInt("waiting-timeout-seconds", 30))) : 30;
        this.finishDisplaySeconds = sec != null ? Math.max(3, Math.min(30, sec.getInt("finish-display-seconds", 8))) : 8;
        this.memoryMismatchDelayTicks = sec != null ? Math.max(10, Math.min(80, sec.getInt("memory-mismatch-delay-ticks", 24))) : 24;
        this.reversiFlipStepTicks = sec != null ? Math.max(1, Math.min(6, sec.getInt("reversi-flip-step-ticks", 2))) : 2;
        this.cheerCooldownMs = sec != null ? Math.max(500L, sec.getLong("cheer-cooldown-ms", 2000L)) : 2000L;
        this.plaqueRotateSeconds = sec != null ? Math.max(3, Math.min(30, sec.getInt("plaque-rotate-seconds", 6))) : 6;

        int maxTables = sec != null ? sec.getInt("max-active-tables-rendered", 24) : 24;
        int maxEntities = sec != null ? sec.getInt("max-game-entities-global", 1600) : 1600;
        renderer.configureLimits(maxTables, maxEntities);

        ConfigurationSection minSec = sec != null ? sec.getConfigurationSection("min-moves-for-streak") : null;
        this.minMovesGomoku = minSec != null ? Math.max(1, minSec.getInt("gomoku", 10)) : 10;
        this.minMovesReversi = minSec != null ? Math.max(1, minSec.getInt("reversi", 10)) : 10;
        this.minPairsMemory = minSec != null ? Math.max(1, minSec.getInt("memory", 4)) : 4;

        if (!enabled) {
            renderer.despawnAll();
        }
    }

    public void shutdown() {
        if (runtimeTickTask != null) {
            runtimeTickTask.cancel();
            runtimeTickTask = null;
        }
        renderer.despawnAll();
        renderer.sweepOrphanedEntitiesInAllWorlds();
        sessions.clear();
        playerActiveTable.clear();
        cheerCooldowns.clear();
        repository.flushAllSync(streaksByKey.values(), statsByKey.values());
        started = false;
    }

    // ==================== 家具生命週期同步鉤子 ====================

    public void onTableSpawnedOrVisible(FurnitureInstance inst) {
        if (!isEnabled() || !isBoardGameTable(inst)) {
            return;
        }
        BoardGameTableSession session = getOrCreateSession(inst.instanceId());
        TableStreakRecord rec = getTableStreak(inst.instanceId(), session.plaqueDisplayGame());
        renderer.syncFull(inst, session, rec, remainingPhaseSeconds(session, System.currentTimeMillis()));
    }

    public void onTableDespawned(UUID instanceId) {
        renderer.despawn(instanceId);
    }

    public void onTableTransformed(FurnitureInstance inst) {
        if (!isEnabled() || !isBoardGameTable(inst)) {
            return;
        }
        BoardGameTableSession session = getOrCreateSession(inst.instanceId());
        TableStreakRecord rec = getTableStreak(inst.instanceId(), session.plaqueDisplayGame());
        renderer.respawnAfterTransform(inst, session, rec, remainingPhaseSeconds(session, System.currentTimeMillis()));
    }

    /** 屋主收回或移除棋盤桌時安全中止對局、清除實體與本桌連勝紀錄。 */
    public void onTableRemoved(UUID instanceId) {
        BoardGameTableSession session = sessions.remove(instanceId);
        if (session != null) {
            if (session.phase() == TablePhase.PLAYING || session.phase() == TablePhase.WAITING_OPPONENT) {
                notifyParticipants(session, "&e[棋盤桌] 屋主已收回棋盤桌，本局自動中止（不影響戰績）。");
            }
            releasePlayersFromSession(session);
        }
        renderer.despawn(instanceId);
        for (BoardGameType type : BoardGameType.values()) {
            streaksByKey.remove(streakKey(instanceId, type));
        }
        repository.deleteTableStreaksAsync(instanceId, streaksByKey.values(), statsByKey.values());
    }

    public void handlePlayerLeaveOrWorldChange(Player player) {
        if (player == null) {
            return;
        }
        UUID playerUuid = player.getUniqueId();
        UUID tableId = playerActiveTable.remove(playerUuid);
        cheerCooldowns.remove(playerUuid);
        if (tableId == null) {
            return;
        }
        BoardGameTableSession session = sessions.get(tableId);
        FurnitureInstance inst = furnitureManager.getById(tableId);
        if (session == null) {
            return;
        }
        if (session.phase() == TablePhase.WAITING_OPPONENT && playerUuid.equals(session.seat0Uuid())) {
            session.resetToIdle(System.currentTimeMillis());
            if (inst != null) {
                syncSessionView(inst, session);
            }
            return;
        }
        if (session.phase() == TablePhase.PLAYING && session.isParticipant(playerUuid)) {
            int seat = session.seatOf(playerUuid);
            if (session.soloMode()) {
                session.resetToIdle(System.currentTimeMillis());
                if (inst != null) {
                    syncSessionView(inst, session);
                }
            } else {
                int winnerSeat = 1 - seat;
                concludeByForfeit(inst, session, winnerSeat, player.getName() + " 離席判負");
            }
        }
    }

    // ==================== 玩家互動入口（公開社交零門檻） ====================

    /** 玩家直接點擊 2×2 棋盤桌方塊時觸發。 */
    public void handleTableBlockClick(Player player, FurnitureInstance inst) {
        if (!isEnabled() || player == null || inst == null) {
            return;
        }
        BoardGameTableSession session = getOrCreateSession(inst.instanceId());
        long now = System.currentTimeMillis();

        // 若該桌未在對局中：先檢查準心是否也指向某個全息按鈕，否則提示點擊上方投影（基岩可開備援表單）
        if (session.phase() != TablePhase.PLAYING) {
            String holoHit = raycastPlayerHoloButton(player, inst);
            if (holoHit != null) {
                handleHoloButtonClick(player, inst.instanceId(), holoHit);
                return;
            }
            if (session.phase() == TablePhase.WAITING_OPPONENT && !player.getUniqueId().equals(session.seat0Uuid())) {
                handleHoloButtonClick(player, inst.instanceId(), "join:pvp");
                return;
            }
            if (isBedrockPlayer(player)) {
                BedrockFormManager bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.isAvailableFor(player)) {
                    bfm.openBoardGameFallbackForm(player, inst.instanceId());
                    return;
                }
            }
            player.sendActionBar(BaseMenu.colorizeItemText("&e✦ 請抬頭點擊桌面上方的全息懸浮投影選擇遊戲或開局！"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.25f);
            return;
        }

        // 對局進行中：非參賽路人點擊桌邊 → 丟粒子加油！
        if (!session.isParticipant(player.getUniqueId())) {
            triggerSpectatorCheer(player, inst, session, now);
            return;
        }

        // 參賽者：透過視線射線精準求交桌面棋盤格
        BoardGameEngine engine = session.engine();
        if (engine == null) {
            return;
        }
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection();
        GridCoord coord = TabletopRayMath.raycastBoardCell(
                eye.getX(), eye.getY(), eye.getZ(),
                dir.getX(), dir.getY(), dir.getZ(),
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                engine.rows(), engine.cols()
        );
        if (coord == null) {
            player.sendActionBar(BaseMenu.colorizeItemText("&7請將準心對準棋盤格線區域再點擊落子"));
            return;
        }

        int seat = session.seatOf(player.getUniqueId());
        if (seat != engine.currentTurnSeat()) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e目前輪到 &f" + session.seatName(engine.currentTurnSeat()) + " &e行動，請稍候…"));
            return;
        }

        // 防誤觸雙擊確認判定（記憶翻牌格距寬 0.43，預設單擊；五子棋／黑白棋依玩家確認模式）
        ConfirmMode mode = getConfirmMode(player);
        boolean requireDoubleClick = (mode == ConfirmMode.DOUBLE_CLICK_CONFIRM)
                && (engine.type() != BoardGameType.MEMORY_MATCH);
        if (requireDoubleClick) {
            PendingCellConfirm prev = session.getPendingConfirm(player.getUniqueId(), now);
            if (prev == null || !prev.coord().equals(coord)) {
                session.setPendingConfirm(player.getUniqueId(), coord, now + DOUBLE_CLICK_WINDOW_MS);
                renderer.updateCursorMarker(inst, session, coord, true);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e◎ 已預選 &f" + coord.label() + " &7｜ 請再點一次同格確認落子"));
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.45f, 1.45f);
                return;
            }
            session.clearPendingConfirm(player.getUniqueId());
        }

        executePlayerMove(player, inst, session, seat, coord.row(), coord.col());
    }

    /** 玩家點擊任一全息懸浮投影按鈕（Interaction 實體或射線備援）。 */
    public void handleHoloButtonClick(Player player, UUID instanceId, String actionId) {
        if (!isEnabled() || player == null || instanceId == null || actionId == null) {
            return;
        }
        FurnitureInstance inst = furnitureManager.getById(instanceId);
        if (inst == null || !isBoardGameTable(inst) || !furnitureManager.isReachable(player, inst)) {
            return;
        }
        BoardGameTableSession session = getOrCreateSession(instanceId);
        long now = System.currentTimeMillis();

        switch (actionId) {
            case "select:gomoku" -> switchLobbyGame(player, inst, session, BoardGameType.GOMOKU);
            case "select:reversi" -> switchLobbyGame(player, inst, session, BoardGameType.REVERSI);
            case "select:memory" -> switchLobbyGame(player, inst, session, BoardGameType.MEMORY_MATCH);
            case "start:pvp" -> startPvpLobby(player, inst, session, now);
            case "start:solo_ai" -> startSoloOrAiMatch(player, inst, session, now);
            case "join:pvp" -> joinWaitingLobby(player, inst, session, now);
            case "cancel:wait" -> cancelWaitingLobby(player, inst, session, now);
            case "toggle:confirm" -> toggleConfirmMode(player);
            case "open:stats" -> showPlayerStats(player);
            case "action:resign" -> handleResignButton(player, inst, session, now);
            case "action:rematch" -> handleRematchButton(player, inst, session, now);
            case "action:lobby" -> handleLobbyOrFormButton(player, inst, session, now);
            default -> {
            }
        }
    }

    /** 空手點擊空氣時的視線射線備援（讓任何基岩版本對準全息按鈕點擊都 100% 命中）。 */
    public boolean handleAirClickFallback(Player player) {
        if (!isEnabled() || player == null || sessions.isEmpty()) {
            return false;
        }
        Location eye = player.getEyeLocation();
        if (eye.getWorld() == null) {
            return false;
        }
        String worldName = eye.getWorld().getName();
        for (UUID instId : new ArrayList<>(sessions.keySet())) {
            if (!renderer.isRendered(instId)) {
                continue;
            }
            FurnitureInstance inst = furnitureManager.getById(instId);
            if (inst == null || !worldName.equals(inst.anchor().world())) {
                continue;
            }
            double dx = (inst.anchor().x() + 0.5) - eye.getX();
            double dy = (inst.anchor().y() + 1.4) - eye.getY();
            double dz = (inst.anchor().z() + 0.5) - eye.getZ();
            if (dx * dx + dy * dy + dz * dz > 42.0) {
                continue;
            }
            String hit = raycastPlayerHoloButton(player, inst);
            if (hit != null) {
                handleHoloButtonClick(player, instId, hit);
                return true;
            }
        }
        return false;
    }

    /** 供基岩備援表單呼叫：直接套用表單選擇的座標落子。 */
    public void submitMoveFromBedrockForm(Player player, UUID instanceId, int row, int col) {
        FurnitureInstance inst = furnitureManager.getById(instanceId);
        BoardGameTableSession session = sessions.get(instanceId);
        if (inst == null || session == null || session.phase() != TablePhase.PLAYING) {
            return;
        }
        int seat = session.seatOf(player.getUniqueId());
        if (seat < 0) {
            return;
        }
        executePlayerMove(player, inst, session, seat, row, col);
    }

    // ==================== 遊戲流程控制 ====================

    private void switchLobbyGame(Player player, FurnitureInstance inst, BoardGameTableSession session, BoardGameType type) {
        if (session.phase() != TablePhase.IDLE) {
            if (session.phase() == TablePhase.WAITING_OPPONENT && player.getUniqueId().equals(session.seat0Uuid())) {
                session.setSelectedGame(type);
                syncSessionView(inst, session);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
            } else {
                player.sendActionBar(BaseMenu.colorizeItemText("&e目前已有對局或等待中，無法切換遊戲"));
            }
            return;
        }
        session.setSelectedGame(type);
        syncSessionView(inst, session);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
        player.sendActionBar(BaseMenu.colorizeItemText("&a已切換至：&e&l" + type.displayName()));
    }

    private void startPvpLobby(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.IDLE) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e這張棋盤桌目前已有玩家使用中"));
            return;
        }
        if (!claimPlayerTableSlot(player, inst.instanceId())) {
            return;
        }
        session.enterWaiting(player.getUniqueId(), player.getName(), now);
        syncSessionView(inst, session);
        playTableSound(inst, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.2f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[棋盤桌] &a已開啟「&e" + session.selectedGame().displayName()
                        + "&a」雙人對局大廳！請隊友點擊桌面上方全息按鈕加入（" + waitingTimeoutSeconds + " 秒）。"));
    }

    private void joinWaitingLobby(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.WAITING_OPPONENT) {
            return;
        }
        if (player.getUniqueId().equals(session.seat0Uuid())) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e你已是房主，正等待第二位隊友點擊加入…"));
            return;
        }
        if (!claimPlayerTableSlot(player, inst.instanceId())) {
            return;
        }
        BoardGameEngine engine = createEngine(session.selectedGame(), false, false);
        session.startPlaying(
                engine,
                session.seat0Uuid(), session.seat0Name(),
                player.getUniqueId(), player.getName(),
                false, false, now
        );
        syncSessionView(inst, session);
        playTableSound(inst, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
        notifyParticipants(session, "&6[棋盤桌] &a對局開始！&f" + session.seat0Name() + " &7vs &f" + session.seat1Name()
                + " &7（&e" + engine.type().displayName() + "&7）— 直接對準實體桌面點擊落子！");
    }

    private void cancelWaitingLobby(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.WAITING_OPPONENT) {
            return;
        }
        if (!player.getUniqueId().equals(session.seat0Uuid())) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c僅房主可取消等待"));
            return;
        }
        releasePlayersFromSession(session);
        session.resetToIdle(now);
        syncSessionView(inst, session);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 0.85f);
    }

    private void startSoloOrAiMatch(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.IDLE) {
            player.sendActionBar(BaseMenu.colorizeItemText("&e這張棋盤桌目前已有玩家使用中"));
            return;
        }
        if (!claimPlayerTableSlot(player, inst.instanceId())) {
            return;
        }
        BoardGameType type = session.selectedGame();
        boolean isSolo = type.supportsSolo();
        boolean isVsAi = type.supportsAi();
        BoardGameEngine engine = createEngine(type, isSolo, isVsAi);
        session.startPlaying(
                engine,
                player.getUniqueId(), player.getName(),
                null, isVsAi ? "桌靈 AI" : "",
                isVsAi, isSolo, now
        );
        syncSessionView(inst, session);
        playTableSound(inst, Sound.BLOCK_NOTE_BLOCK_PLING, 0.75f, 1.35f);
        String modeDesc = isSolo ? "單人計步挑戰" : "桌靈 AI 陪玩（不計 PvP 連勝）";
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[棋盤桌] &a已開始「&e" + type.displayName() + "&a」" + modeDesc + "！直接點擊桌面即可遊玩。"));
    }

    private void handleResignButton(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.PLAYING || !session.isParticipant(player.getUniqueId())) {
            player.sendActionBar(BaseMenu.colorizeItemText("&7僅對局參賽者可點選投降"));
            return;
        }
        if (!session.consumeOrArmResignConfirm(player.getUniqueId(), now, RESIGN_CONFIRM_WINDOW_MS)) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c⚠ 再點一次【投降】確認認輸（4 秒內有效）"));
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 0.8f);
            return;
        }
        if (session.soloMode()) {
            releasePlayersFromSession(session);
            session.resetToIdle(now);
            syncSessionView(inst, session);
            player.sendMessage(BaseMenu.colorizeItemText("&7[棋盤桌] 已放棄本次單人挑戰，返回大廳。"));
            return;
        }
        int seat = session.seatOf(player.getUniqueId());
        concludeByForfeit(inst, session, 1 - seat, player.getName() + " 認輸投降");
    }

    private void handleRematchButton(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() != TablePhase.FINISHED) {
            return;
        }
        BoardGameType game = session.selectedGame();
        boolean wasSolo = session.soloMode();
        boolean wasAi = session.vsAi();
        UUID prev0 = session.seat0Uuid();
        UUID prev1 = session.seat1Uuid();

        releasePlayersFromSession(session);
        session.resetToIdle(now);

        if (wasSolo || wasAi) {
            startSoloOrAiMatch(player, inst, session, now);
            return;
        }
        // PvP 再來一局：若雙方皆在線且距離桌邊合理，直接交換先手開新局；否則開新等待房
        Player p0 = prev0 != null ? Bukkit.getPlayer(prev0) : null;
        Player p1 = prev1 != null ? Bukkit.getPlayer(prev1) : null;
        if (p0 != null && p0.isOnline() && p1 != null && p1.isOnline()
                && distanceSqToTable(p0, inst) <= awayDistanceBlocks * awayDistanceBlocks
                && distanceSqToTable(p1, inst) <= awayDistanceBlocks * awayDistanceBlocks
                && !playerActiveTable.containsKey(p0.getUniqueId())
                && !playerActiveTable.containsKey(p1.getUniqueId())) {
            playerActiveTable.put(p0.getUniqueId(), inst.instanceId());
            playerActiveTable.put(p1.getUniqueId(), inst.instanceId());
            BoardGameEngine engine = createEngine(game, false, false);
            // 交換前後手增加公平性
            session.startPlaying(engine, p1.getUniqueId(), p1.getName(), p0.getUniqueId(), p0.getName(), false, false, now);
            syncSessionView(inst, session);
            playTableSound(inst, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.45f);
            notifyParticipants(session, "&6[棋盤桌] &a再來一局！本局由 &f" + p1.getName() + " &a先手。");
            return;
        }
        startPvpLobby(player, inst, session, now);
    }

    private void handleLobbyOrFormButton(Player player, FurnitureInstance inst, BoardGameTableSession session, long now) {
        if (session.phase() == TablePhase.FINISHED) {
            releasePlayersFromSession(session);
            session.resetToIdle(now);
            syncSessionView(inst, session);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.1f);
            return;
        }
        // 對局中點擊 [規則／表單]：基岩開啟備援表單，Java 顯示簡潔操作與規則說明
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openBoardGameFallbackForm(player, inst.instanceId());
            return;
        }
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[胡桃木棋盤桌] &f直接將準心對準 2×2 桌面格子點擊即可落子／翻牌；"
                        + "路過隊友點桌邊可丟粒子加油；手持扳手或潛行點擊可編輯／收回桌子。"));
    }

    // ==================== 落子執行、翻轉動畫與結算 ====================

    private void executePlayerMove(
            @Nullable Player actor,
            FurnitureInstance inst,
            BoardGameTableSession session,
            int seat,
            int row,
            int col
    ) {
        BoardGameEngine engine = session.engine();
        if (engine == null || session.phase() != TablePhase.PLAYING) {
            return;
        }
        long now = System.currentTimeMillis();
        MoveResult result = engine.applyMove(seat, row, col);
        if (!result.accepted()) {
            if (actor != null) {
                actor.sendActionBar(BaseMenu.colorizeItemText("&c" + result.message()));
                actor.playSound(actor.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.45f, 1.1f);
            }
            return;
        }

        // 音效與特效演出
        if (engine.type() == BoardGameType.GOMOKU) {
            playTableSound(inst, Sound.BLOCK_WOOD_PLACE, 0.85f, seat == 0 ? 0.95f : 1.18f);
        } else if (engine.type() == BoardGameType.REVERSI) {
            playTableSound(inst, Sound.BLOCK_WOOD_PLACE, 0.85f, 1.05f);
            scheduleReversiDominoFlips(inst, session, result.flippedCoords(), seat == 0 ? CellState.BLACK : CellState.WHITE);
        } else if (engine.type() == BoardGameType.MEMORY_MATCH) {
            if (result.matchedPair()) {
                playTableSound(inst, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.35f);
                spawnCelebrationParticles(inst, Particle.HAPPY_VILLAGER, 10);
            } else {
                playTableSound(inst, Sound.ITEM_BOOK_PAGE_TURN, 0.85f, 1.1f);
            }
        }

        if (result.turnPassed()) {
            notifyParticipants(session, "&e[黑白棋] &f" + result.message());
        }

        if (result.pendingHide()) {
            session.setPendingHideReadyAtMs(now + memoryMismatchDelayTicks * 50L);
        }

        syncSessionView(inst, session);

        if (result.outcome().isFinished()) {
            concludeByOutcome(inst, session, result.outcome(), result.message());
            return;
        }

        session.markTurnStarted(now);
        if (session.vsAi() && engine.currentTurnSeat() == 1) {
            session.setAiMoveReadyAtMs(now + AI_THINK_DELAY_MS);
        }
    }

    private void scheduleReversiDominoFlips(
            FurnitureInstance inst,
            BoardGameTableSession session,
            List<GridCoord> flippedCoords,
            CellState targetColor
    ) {
        if (flippedCoords == null || flippedCoords.isEmpty()) {
            return;
        }
        int step = reversiFlipStepTicks;
        for (int i = 0; i < flippedCoords.size(); i++) {
            final GridCoord coord = flippedCoords.get(i);
            final int idx = i;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (session.phase() != TablePhase.PLAYING && session.phase() != TablePhase.FINISHED) {
                    return;
                }
                if (!renderer.isRendered(inst.instanceId())) {
                    return;
                }
                renderer.animateReversiFlipCell(inst, coord, targetColor);
                float pitch = Math.min(1.9f, 1.0f + idx * 0.08f);
                playTableSound(inst, Sound.BLOCK_BAMBOO_PLACE, 0.55f, pitch);
            }, (long) (i + 1) * step);
        }
    }

    private void concludeByOutcome(
            FurnitureInstance inst,
            BoardGameTableSession session,
            GameOutcome outcome,
            String detailMessage
    ) {
        long now = System.currentTimeMillis();
        BoardGameEngine engine = session.engine();
        if (engine == null) {
            return;
        }
        BoardGameType type = engine.type();

        if (outcome == GameOutcome.SOLO_COMPLETE) {
            int totalMoves = engine.moveCount();
            UUID p0 = session.seat0Uuid();
            if (p0 != null) {
                PlayerGameStats prev = getPlayerStats(p0, session.seat0Name(), type);
                PlayerGameStats updated = BoardGameStreakPolicy.applySoloMemoryComplete(
                        prev, p0, session.seat0Name(), totalMoves, now);
                savePlayerStats(updated);
                boolean newBest = prev.soloBestMoves() <= 0 || totalMoves < prev.soloBestMoves();
                String msg = "&6[記憶翻牌] &a單人挑戰完成！共使用 &e" + totalMoves + " 步"
                        + (newBest ? " &6✦ 刷新個人最佳紀錄！" : " &7（個人最佳：" + updated.soloBestMoves() + " 步）");
                notifyParticipants(session, msg);
            }
            session.enterFinished("單人通關 · " + totalMoves + " 步！", now);
            finishCelebration(inst, session);
            return;
        }

        if (outcome == GameOutcome.DRAW) {
            boolean eligible = engine.isStreakEligible(minMovesThresholdFor(type));
            if (eligible && !session.vsAi() && session.seat0Uuid() != null && session.seat1Uuid() != null) {
                savePlayerStats(BoardGameStreakPolicy.applyPvpDraw(
                        getPlayerStats(session.seat0Uuid(), session.seat0Name(), type),
                        session.seat0Uuid(), session.seat0Name(), type, true, now));
                savePlayerStats(BoardGameStreakPolicy.applyPvpDraw(
                        getPlayerStats(session.seat1Uuid(), session.seat1Name(), type),
                        session.seat1Uuid(), session.seat1Name(), type, true, now));
            }
            session.enterFinished("平手和局！" + (detailMessage.isBlank() ? "" : " (" + detailMessage + ")"), now);
            notifyParticipants(session, "&6[棋盤桌] &e本局握手言和！（" + detailMessage + "）");
            finishCelebration(inst, session);
            return;
        }

        int winnerSeat = (outcome == GameOutcome.SEAT_0_WIN) ? 0 : 1;
        settleWinner(inst, session, winnerSeat, detailMessage, now);
    }

    private void concludeByForfeit(
            @Nullable FurnitureInstance inst,
            BoardGameTableSession session,
            int winnerSeat,
            String reason
    ) {
        long now = System.currentTimeMillis();
        settleWinner(inst, session, winnerSeat, reason, now);
    }

    private void settleWinner(
            @Nullable FurnitureInstance inst,
            BoardGameTableSession session,
            int winnerSeat,
            String reason,
            long now
    ) {
        BoardGameEngine engine = session.engine();
        BoardGameType type = engine != null ? engine.type() : session.selectedGame();
        String winnerName = session.seatName(winnerSeat);

        boolean eligible = engine != null && engine.isStreakEligible(minMovesThresholdFor(type));
        String extraBanner = "";

        if (!session.vsAi() && !session.soloMode()) {
            UUID winUuid = (winnerSeat == 0) ? session.seat0Uuid() : session.seat1Uuid();
            UUID loseUuid = (winnerSeat == 0) ? session.seat1Uuid() : session.seat0Uuid();
            String loseName = session.seatName(1 - winnerSeat);

            if (winUuid != null && loseUuid != null) {
                TableStreakRecord curTable = getTableStreak(session.instanceId(), type);
                PlayerGameStats winPrev = getPlayerStats(winUuid, winnerName, type);
                PlayerGameStats losePrev = getPlayerStats(loseUuid, loseName, type);

                StreakUpdateResult res = BoardGameStreakPolicy.applyPvpWin(
                        curTable, winPrev, losePrev,
                        winUuid, winnerName, loseUuid, loseName,
                        type, eligible, now
                );
                if (res.countedForStreak()) {
                    saveTableStreak(res.tableStreak());
                    savePlayerStats(res.winnerStats());
                    savePlayerStats(res.loserStats());
                    extraBanner = " · " + res.tableStreak().currentStreak() + " 連勝";
                    if (res.brokeTableRecord()) {
                        notifyParticipants(session, "&6♛ [連勝牌坊] &e&l" + winnerName
                                + " &a以 &e" + res.tableStreak().currentStreak()
                                + " 連勝 &a刷新本桌「" + type.displayName() + "」歷史最高紀錄！");
                    }
                } else {
                    notifyParticipants(session, "&7[棋盤桌] 本局未達防洗榜門檻（需滿 "
                            + minMovesThresholdFor(type) + " " + (type == BoardGameType.MEMORY_MATCH ? "對" : "手")
                            + "），不計入連勝牌坊與勝負紀錄。");
                }
            }
        }

        session.enterFinished(winnerName + " 獲勝" + extraBanner + "！", now);
        notifyParticipants(session, "&6[棋盤桌] &a&l" + winnerName + " &e獲勝！（" + reason + "）");
        if (inst != null) {
            finishCelebration(inst, session);
        } else {
            releasePlayersFromSession(session);
        }
    }

    private void finishCelebration(FurnitureInstance inst, BoardGameTableSession session) {
        releasePlayersFromSession(session);
        syncSessionView(inst, session);
        playTableSound(inst, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.15f);
        spawnCelebrationParticles(inst, Particle.FIREWORK, 16);
        spawnCelebrationParticles(inst, Particle.HAPPY_VILLAGER, 14);
    }

    // ==================== 旁觀加油、個人偏好與戰績查閱 ====================

    private void triggerSpectatorCheer(
            Player spectator,
            FurnitureInstance inst,
            BoardGameTableSession session,
            long now
    ) {
        Long last = cheerCooldowns.get(spectator.getUniqueId());
        if (last != null && (now - last) < cheerCooldownMs) {
            return;
        }
        cheerCooldowns.put(spectator.getUniqueId(), now);

        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        double[] center = TabletopRayMath.localToWorld(
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                TabletopRayMath.BOARD_CENTER_LOCAL_X, TabletopRayMath.BOARD_SURFACE_LOCAL_Y + 0.35f,
                TabletopRayMath.BOARD_CENTER_LOCAL_Z
        );
        Location loc = new Location(world, center[0], center[1], center[2]);
        boolean reduceForBedrock = hasNearbyBedrockPlayer(world, loc);
        int count = reduceForBedrock ? 5 : 10;
        Particle particle = ThreadLocalRandom.current().nextBoolean() ? Particle.HEART : Particle.HAPPY_VILLAGER;
        world.spawnParticle(particle, loc, count, 0.65, 0.25, 0.65, 0.04);
        world.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55f, 1.5f);

        String cheerText = "&d✦ &f" + spectator.getName() + " &d為這場「" + session.selectedGame().displayName() + "」加油打氣！";
        spectator.sendActionBar(BaseMenu.colorizeItemText(cheerText));
        sendActionBarToParticipants(session, cheerText);
    }

    public ConfirmMode getConfirmMode(Player player) {
        if (player == null) {
            return ConfirmMode.SINGLE_CLICK;
        }
        ConfirmMode saved = playerConfirmPrefs.get(player.getUniqueId());
        if (saved != null) {
            return saved;
        }
        return isBedrockPlayer(player) ? ConfirmMode.DOUBLE_CLICK_CONFIRM : ConfirmMode.SINGLE_CLICK;
    }

    public ConfirmMode toggleConfirmMode(Player player) {
        ConfirmMode next = getConfirmMode(player).toggled();
        playerConfirmPrefs.put(player.getUniqueId(), next);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&6[棋盤桌] &a你的落子確認模式已切換為：&e&l" + next.displayName()));
        return next;
    }

    public void showPlayerStats(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player)) {
            bfm.openBoardGameStatsForm(player);
            return;
        }
        Map<BoardGameType, PlayerGameStats> all = getAllStatsForPlayer(player.getUniqueId(), player.getName());
        player.sendMessage(BaseMenu.colorizeItemText("&8&m──────────&r &6&l✦ 我的客廳桌遊趣味統計 ✦ &8&m──────────"));
        for (BoardGameType type : BoardGameType.values()) {
            PlayerGameStats st = all.get(type);
            String extra = (type == BoardGameType.MEMORY_MATCH && st.soloBestMoves() > 0)
                    ? " &8｜ &b單人最佳 " + st.soloBestMoves() + " 步"
                    : "";
            player.sendMessage(BaseMenu.colorizeItemText(
                    " &e▪ " + type.displayName() + "&7：&a" + st.wins() + "勝 &c" + st.losses()
                            + "敗 &7" + st.draws() + "和 &8｜ &6最高 " + st.bestStreak() + " 連勝" + extra));
        }
        player.sendMessage(BaseMenu.colorizeItemText(
                " &7目前落子手感：&f" + getConfirmMode(player).displayName()));
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
    }

    public Map<BoardGameType, PlayerGameStats> getAllStatsForPlayer(UUID playerUuid, String playerName) {
        Map<BoardGameType, PlayerGameStats> map = new EnumMap<>(BoardGameType.class);
        for (BoardGameType type : BoardGameType.values()) {
            map.put(type, getPlayerStats(playerUuid, playerName, type));
        }
        return map;
    }

    public @Nullable BoardGameTableSession getSession(UUID instanceId) {
        return sessions.get(instanceId);
    }

    // ==================== 2-tick 排程：準心預覽、逾時、離席、翻牌與 AI ====================

    private void startScheduler() {
        if (runtimeTickTask != null) {
            runtimeTickTask.cancel();
        }
        this.runtimeTickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickRuntime, 4L, 2L);
    }

    private void tickRuntime() {
        if (!isEnabled() || sessions.isEmpty()) {
            return;
        }
        tickCounter++;
        long now = System.currentTimeMillis();
        boolean everySecond = (tickCounter % 10L == 0L);

        for (Map.Entry<UUID, BoardGameTableSession> entry : new ArrayList<>(sessions.entrySet())) {
            UUID instId = entry.getKey();
            BoardGameTableSession session = entry.getValue();
            FurnitureInstance inst = furnitureManager.getById(instId);
            if (inst == null || !isBoardGameTable(inst)) {
                sessions.remove(instId);
                renderer.despawn(instId);
                continue;
            }
            if (!renderer.isRendered(instId)) {
                continue;
            }

            switch (session.phase()) {
                case IDLE -> tickIdleTable(inst, session, now, everySecond);
                case WAITING_OPPONENT -> tickWaitingTable(inst, session, now, everySecond);
                case PLAYING -> tickPlayingTable(inst, session, now, everySecond);
                case FINISHED -> tickFinishedTable(inst, session, now, everySecond);
            }
        }
    }

    private void tickIdleTable(FurnitureInstance inst, BoardGameTableSession session, long now, boolean everySecond) {
        if (!everySecond) {
            return;
        }
        if ((now - session.lastPlaqueRotateMs()) >= plaqueRotateSeconds * 1000L) {
            BoardGameType next = session.plaqueDisplayGame().next();
            session.setPlaqueDisplayGame(next, now);
            renderer.refreshHudTextOnly(inst, session, getTableStreak(inst.instanceId(), next), 0);
        }
    }

    private void tickWaitingTable(FurnitureInstance inst, BoardGameTableSession session, long now, boolean everySecond) {
        if (!everySecond) {
            return;
        }
        int left = remainingPhaseSeconds(session, now);
        if (left <= 0) {
            notifyParticipants(session, "&7[棋盤桌] 等待對手加入逾時，已返回待機大廳。");
            releasePlayersFromSession(session);
            session.resetToIdle(now);
            syncSessionView(inst, session);
            return;
        }
        renderer.refreshHudTextOnly(inst, session, getTableStreak(inst.instanceId(), session.plaqueDisplayGame()), left);
    }

    private void tickPlayingTable(FurnitureInstance inst, BoardGameTableSession session, long now, boolean everySecond) {
        BoardGameEngine engine = session.engine();
        if (engine == null) {
            session.resetToIdle(now);
            syncSessionView(inst, session);
            return;
        }

        // 1. 記憶翻牌配對失敗自動蓋回
        if (session.pendingHideReadyAtMs() > 0L && now >= session.pendingHideReadyAtMs()) {
            session.setPendingHideReadyAtMs(0L);
            if (engine.resolvePendingHide()) {
                session.markTurnStarted(now);
                playTableSound(inst, Sound.BLOCK_WOOD_STEP, 0.6f, 0.9f);
                syncSessionView(inst, session);
            }
            return;
        }

        // 2. 桌靈 AI 自動落子
        if (session.vsAi() && engine.currentTurnSeat() == 1
                && session.aiMoveReadyAtMs() > 0L && now >= session.aiMoveReadyAtMs()) {
            session.setAiMoveReadyAtMs(0L);
            Optional<GridCoord> aiMove = engine.computeAiMove(1);
            if (aiMove.isPresent()) {
                executePlayerMove(null, inst, session, 1, aiMove.get().row(), aiMove.get().col());
            }
            return;
        }

        // 3. 即時準心預覽光框（僅針對目前輪到行動的真人玩家）
        UUID activeUuid = (engine.currentTurnSeat() == 0) ? session.seat0Uuid() : session.seat1Uuid();
        Player activePlayer = activeUuid != null ? Bukkit.getPlayer(activeUuid) : null;
        if (activePlayer != null && activePlayer.isOnline() && activePlayer.getWorld().getName().equals(inst.anchor().world())) {
            PendingCellConfirm locked = session.getPendingConfirm(activeUuid, now);
            if (locked != null) {
                renderer.updateCursorMarker(inst, session, locked.coord(), true);
            } else {
                Location eye = activePlayer.getEyeLocation();
                Vector dir = eye.getDirection();
                GridCoord hover = TabletopRayMath.raycastBoardCell(
                        eye.getX(), eye.getY(), eye.getZ(),
                        dir.getX(), dir.getY(), dir.getZ(),
                        inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                        inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                        engine.rows(), engine.cols()
                );
                renderer.updateCursorMarker(inst, session, hover, false);
            }
        } else {
            renderer.updateCursorMarker(inst, session, null, false);
        }

        if (!everySecond) {
            return;
        }

        // 4. 離席距離檢查（超過 12 格達 20 秒判負）
        if (checkAwayTimeout(inst, session, 0, now) || checkAwayTimeout(inst, session, 1, now)) {
            return;
        }

        // 5. 單回合 60 秒逾時檢查
        int leftSec = remainingPhaseSeconds(session, now);
        if (leftSec <= 0) {
            if (session.soloMode()) {
                notifyParticipants(session, "&e[棋盤桌] 單人挑戰逾時未操作，已自動返回大廳。");
                releasePlayersFromSession(session);
                session.resetToIdle(now);
                syncSessionView(inst, session);
            } else {
                int loserSeat = engine.currentTurnSeat();
                concludeByForfeit(inst, session, 1 - loserSeat, session.seatName(loserSeat) + " 回合逾時判負");
            }
            return;
        }
        if (leftSec <= 10 && leftSec != session.lastTurnWarnSecond() && activePlayer != null) {
            session.setLastTurnWarnSecond(leftSec);
            activePlayer.sendActionBar(BaseMenu.colorizeItemText("&c⏰ 輪到你行動！剩餘 " + leftSec + " 秒"));
            if (leftSec <= 5 || leftSec % 2 == 0) {
                activePlayer.playSound(activePlayer.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.55f, 1.3f);
            }
        }
        renderer.refreshHudTextOnly(inst, session, getTableStreak(inst.instanceId(), session.plaqueDisplayGame()), leftSec);
    }

    private void tickFinishedTable(FurnitureInstance inst, BoardGameTableSession session, long now, boolean everySecond) {
        if (!everySecond) {
            return;
        }
        if ((now - session.phaseEnteredAtMs()) >= finishDisplaySeconds * 1000L) {
            session.resetToIdle(now);
            syncSessionView(inst, session);
        }
    }

    private boolean checkAwayTimeout(FurnitureInstance inst, BoardGameTableSession session, int seat, long now) {
        UUID uuid = (seat == 0) ? session.seat0Uuid() : session.seat1Uuid();
        if (uuid == null) {
            return false;
        }
        Player p = Bukkit.getPlayer(uuid);
        boolean away = (p == null || !p.isOnline()
                || distanceSqToTable(p, inst) > awayDistanceBlocks * awayDistanceBlocks);
        if (!away) {
            if (seat == 0) {
                session.setSeat0AwaySinceMs(0L);
            } else {
                session.setSeat1AwaySinceMs(0L);
            }
            return false;
        }
        long since = (seat == 0) ? session.seat0AwaySinceMs() : session.seat1AwaySinceMs();
        if (since == 0L) {
            if (seat == 0) {
                session.setSeat0AwaySinceMs(now);
            } else {
                session.setSeat1AwaySinceMs(now);
            }
            since = now;
        }
        int elapsedSec = (int) ((now - since) / 1000L);
        int leftSec = awayTimeoutSeconds - elapsedSec;
        if (leftSec <= 0) {
            if (session.soloMode()) {
                releasePlayersFromSession(session);
                session.resetToIdle(now);
                syncSessionView(inst, session);
            } else {
                concludeByForfeit(inst, session, 1 - seat, session.seatName(seat) + " 離開桌邊過遠逾時");
            }
            return true;
        }
        int prevWarn = (seat == 0) ? session.lastSeat0AwayWarnSec() : session.lastSeat1AwayWarnSec();
        if (p != null && leftSec != prevWarn && (leftSec <= 10 || leftSec % 5 == 0)) {
            if (seat == 0) {
                session.setLastSeat0AwayWarnSec(leftSec);
            } else {
                session.setLastSeat1AwayWarnSec(leftSec);
            }
            p.sendActionBar(BaseMenu.colorizeItemText("&c⚠ 你已離開棋盤桌！請於 " + leftSec + " 秒內回到桌邊"));
        }
        return false;
    }

    // ==================== 內部輔助方法 ====================

    private BoardGameTableSession getOrCreateSession(UUID instanceId) {
        return sessions.computeIfAbsent(instanceId, BoardGameTableSession::new);
    }

    private void syncSessionView(FurnitureInstance inst, BoardGameTableSession session) {
        TableStreakRecord rec = getTableStreak(inst.instanceId(), session.plaqueDisplayGame());
        int left = remainingPhaseSeconds(session, System.currentTimeMillis());
        if (session.phase() == TablePhase.IDLE || session.phase() == TablePhase.WAITING_OPPONENT) {
            renderer.syncFull(inst, session, rec, left);
            renderer.refreshHoloOnly(inst, session, rec, left);
        } else {
            renderer.syncFull(inst, session, rec, left);
        }
    }

    private int remainingPhaseSeconds(BoardGameTableSession session, long now) {
        return switch (session.phase()) {
            case WAITING_OPPONENT -> (int) Math.max(0L, waitingTimeoutSeconds - ((now - session.phaseEnteredAtMs()) / 1000L));
            case PLAYING -> (int) Math.max(0L, turnTimeoutSeconds - ((now - session.turnStartedAtMs()) / 1000L));
            case FINISHED -> (int) Math.max(0L, finishDisplaySeconds - ((now - session.phaseEnteredAtMs()) / 1000L));
            case IDLE -> 0;
        };
    }

    private boolean claimPlayerTableSlot(Player player, UUID targetTableId) {
        UUID existing = playerActiveTable.get(player.getUniqueId());
        if (existing != null && !existing.equals(targetTableId)) {
            BoardGameTableSession other = sessions.get(existing);
            if (other != null && other.isParticipant(player.getUniqueId())
                    && (other.phase() == TablePhase.PLAYING || other.phase() == TablePhase.WAITING_OPPONENT)) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[棋盤桌] 你目前正在另一張棋盤桌對局或等待中，請先結束原局。"));
                return false;
            }
            playerActiveTable.remove(player.getUniqueId());
        }
        playerActiveTable.put(player.getUniqueId(), targetTableId);
        return true;
    }

    private void releasePlayersFromSession(BoardGameTableSession session) {
        if (session.seat0Uuid() != null) {
            playerActiveTable.remove(session.seat0Uuid(), session.instanceId());
        }
        if (session.seat1Uuid() != null) {
            playerActiveTable.remove(session.seat1Uuid(), session.instanceId());
        }
    }

    private BoardGameEngine createEngine(BoardGameType type, boolean soloMode, boolean vsAi) {
        return switch (type) {
            case GOMOKU -> new GomokuEngine(vsAi);
            case REVERSI -> new ReversiEngine(vsAi);
            case MEMORY_MATCH -> new MemoryMatchEngine(soloMode);
        };
    }

    private int minMovesThresholdFor(BoardGameType type) {
        return switch (type) {
            case GOMOKU -> minMovesGomoku;
            case REVERSI -> minMovesReversi;
            case MEMORY_MATCH -> minPairsMemory;
        };
    }

    private boolean isBoardGameTable(FurnitureInstance inst) {
        FurnitureDefinition def = furnitureManager.getRegistry().getById(inst.definitionId());
        return def != null && def.boardGameTable();
    }

    private @Nullable String raycastPlayerHoloButton(Player player, FurnitureInstance inst) {
        List<HoloButtonBounds> bounds = renderer.getHoloButtonBounds(inst.instanceId());
        if (bounds.isEmpty()) {
            return null;
        }
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection();
        return TabletopRayMath.raycastHoloButton(
                eye.getX(), eye.getY(), eye.getZ(),
                dir.getX(), dir.getY(), dir.getZ(),
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                bounds
        );
    }

    private TableStreakRecord getTableStreak(UUID instanceId, BoardGameType type) {
        return streaksByKey.getOrDefault(streakKey(instanceId, type), TableStreakRecord.empty(instanceId, type));
    }

    private void saveTableStreak(TableStreakRecord record) {
        streaksByKey.put(streakKey(record.instanceId(), record.gameType()), record);
        repository.saveStreakAsync(record, streaksByKey.values(), statsByKey.values());
    }

    private PlayerGameStats getPlayerStats(UUID playerUuid, String playerName, BoardGameType type) {
        return statsByKey.getOrDefault(statsKey(playerUuid, type), PlayerGameStats.empty(playerUuid, playerName, type));
    }

    private void savePlayerStats(PlayerGameStats stats) {
        statsByKey.put(statsKey(stats.playerUuid(), stats.gameType()), stats);
        repository.savePlayerStatsAsync(stats, streaksByKey.values(), statsByKey.values());
    }

    private static String streakKey(UUID instanceId, BoardGameType type) {
        return instanceId + ":" + type.id();
    }

    private static String statsKey(UUID playerUuid, BoardGameType type) {
        return playerUuid + ":" + type.id();
    }

    private boolean isBedrockPlayer(Player player) {
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isBedrockPlayer(player)) {
            return true;
        }
        return InputValidator.isBedrockPlayer(player);
    }

    private boolean hasNearbyBedrockPlayer(World world, Location center) {
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(center) <= 256.0 && isBedrockPlayer(p)) {
                return true;
            }
        }
        return false;
    }

    private static double distanceSqToTable(Player player, FurnitureInstance inst) {
        if (player == null || player.getWorld() == null
                || !player.getWorld().getName().equals(inst.anchor().world())) {
            return Double.MAX_VALUE;
        }
        Location l = player.getLocation();
        double dx = l.getX() - (inst.anchor().x() + 0.5);
        double dy = l.getY() - (inst.anchor().y() + 0.5);
        double dz = l.getZ() - (inst.anchor().z() + 0.5);
        return dx * dx + dy * dy + dz * dz;
    }

    private static void playTableSound(FurnitureInstance inst, Sound sound, float volume, float pitch) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Location center = new Location(world, inst.anchor().x() + 0.5, inst.anchor().y() + 0.9, inst.anchor().z() + 0.5);
        world.playSound(center, sound, volume, pitch);
    }

    private void spawnCelebrationParticles(FurnitureInstance inst, Particle particle, int count) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        double[] center = TabletopRayMath.localToWorld(
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                TabletopRayMath.BOARD_CENTER_LOCAL_X, TabletopRayMath.BOARD_SURFACE_LOCAL_Y + 0.35f,
                TabletopRayMath.BOARD_CENTER_LOCAL_Z
        );
        Location loc = new Location(world, center[0], center[1], center[2]);
        int finalCount = hasNearbyBedrockPlayer(world, loc) ? Math.max(4, count / 2) : count;
        world.spawnParticle(particle, loc, finalCount, 0.70, 0.35, 0.70, 0.06);
    }

    private static void notifyParticipants(BoardGameTableSession session, String legacyMsg) {
        if (session.seat0Uuid() != null) {
            Player p0 = Bukkit.getPlayer(session.seat0Uuid());
            if (p0 != null && p0.isOnline()) {
                p0.sendMessage(BaseMenu.colorizeItemText(legacyMsg));
            }
        }
        if (session.seat1Uuid() != null) {
            Player p1 = Bukkit.getPlayer(session.seat1Uuid());
            if (p1 != null && p1.isOnline()) {
                p1.sendMessage(BaseMenu.colorizeItemText(legacyMsg));
            }
        }
    }

    private static void sendActionBarToParticipants(BoardGameTableSession session, String legacyMsg) {
        if (session.seat0Uuid() != null) {
            Player p0 = Bukkit.getPlayer(session.seat0Uuid());
            if (p0 != null && p0.isOnline()) {
                p0.sendActionBar(BaseMenu.colorizeItemText(legacyMsg));
            }
        }
        if (session.seat1Uuid() != null) {
            Player p1 = Bukkit.getPlayer(session.seat1Uuid());
            if (p1 != null && p1.isOnline()) {
                p1.sendActionBar(BaseMenu.colorizeItemText(legacyMsg));
            }
        }
    }
}
