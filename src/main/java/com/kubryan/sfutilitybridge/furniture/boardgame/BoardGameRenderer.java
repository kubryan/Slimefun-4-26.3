package com.kubryan.sfutilitybridge.furniture.boardgame;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureDefinition.LocalVec3;
import com.kubryan.sfutilitybridge.furniture.FurnitureInstance;
import com.kubryan.sfutilitybridge.furniture.FurnitureRenderer;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.CellState;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TablePhase;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TableStreakRecord;
import com.kubryan.sfutilitybridge.furniture.boardgame.TabletopRayMath.HoloButtonBounds;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客廳棋盤桌 3D 實體渲染引擎：
 * <ul>
 *     <li>管理全息懸浮大廳投影（{@link TextDisplay}＋{@link Interaction}＋射線碰撞清單）。</li>
 *     <li>管理三款遊戲的盤面格線、增量棋子／立體翻牌物品、最後一手金框、黑白棋合法微光點與準心預覽光框。</li>
 *     <li>管理桌旁分遊戲連勝牌坊浮字，所有實體皆 {@code setPersistent(false)} 並標記專屬 PDC 防孤兒殘留。</li>
 * </ul>
 */
public final class BoardGameRenderer {

    private static final Color HOLO_BG_NORMAL = Color.fromARGB(175, 28, 21, 16);
    private static final Color HOLO_BG_SELECTED = Color.fromARGB(205, 86, 62, 24);
    private static final Color HOLO_BG_ACCENT = Color.fromARGB(200, 26, 78, 52);
    private static final Color HOLO_BG_DANGER = Color.fromARGB(190, 96, 32, 28);
    private static final Color HOLO_BG_HEADER = Color.fromARGB(185, 38, 28, 20);
    private static final Color PLAQUE_BG = Color.fromARGB(165, 24, 18, 14);

    public record HoloButtonHit(UUID instanceId, String actionId) {
    }

    private static final class TableRenderState {
        TablePhase renderedPhase;
        BoardGameType renderedGridGame;
        final List<Entity> holoEntities = new ArrayList<>();
        final List<HoloButtonBounds> holoBounds = new ArrayList<>();
        final Map<String, TextDisplay> holoButtonDisplays = new HashMap<>();
        @Nullable TextDisplay statusBanner;
        @Nullable TextDisplay streakPlaque;
        final List<Entity> gridEntities = new ArrayList<>();
        final Map<GridCoord, Entity> pieceEntities = new HashMap<>();
        final Map<GridCoord, String> pieceVisualKeys = new HashMap<>();
        final List<Entity> legalHintEntities = new ArrayList<>();
        @Nullable BlockDisplay lastMoveMarker;
        @Nullable BlockDisplay cursorMarker;
        @Nullable GridCoord lastCursorCoord;
        boolean lastCursorLocked;
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey entityTagKey;
    private final NamespacedKey instanceIdKey;
    private final NamespacedKey buttonActionKey;

    private final Map<UUID, TableRenderState> tables = new ConcurrentHashMap<>();
    private final Map<UUID, HoloButtonHit> interactionEntityIndex = new ConcurrentHashMap<>();

    private volatile int maxActiveTablesRendered = 24;
    private volatile int maxGameEntitiesGlobal = 1600;

    public BoardGameRenderer(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.entityTagKey = new NamespacedKey(plugin, "board_game_entity");
        this.instanceIdKey = new NamespacedKey(plugin, "board_game_instance_id");
        this.buttonActionKey = new NamespacedKey(plugin, "board_game_button_action");
    }

    public void configureLimits(int maxTables, int maxEntities) {
        this.maxActiveTablesRendered = Math.max(4, maxTables);
        this.maxGameEntitiesGlobal = Math.max(200, maxEntities);
    }

    public boolean isRendered(UUID instanceId) {
        return tables.containsKey(instanceId);
    }

    public int renderedTableCount() {
        return tables.size();
    }

    public int totalTrackedEntityCount() {
        int sum = 0;
        for (TableRenderState st : tables.values()) {
            sum += st.holoEntities.size() + st.gridEntities.size() + st.pieceEntities.size()
                    + st.legalHintEntities.size()
                    + (st.statusBanner != null ? 1 : 0)
                    + (st.streakPlaque != null ? 1 : 0)
                    + (st.lastMoveMarker != null ? 1 : 0)
                    + (st.cursorMarker != null ? 1 : 0);
        }
        return sum;
    }

    public boolean isBoardGameEntity(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        return interactionEntityIndex.containsKey(entity.getUniqueId())
                || entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE);
    }

    public @Nullable HoloButtonHit resolveButtonHit(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        HoloButtonHit cached = interactionEntityIndex.get(entity.getUniqueId());
        if (cached != null) {
            return cached;
        }
        String instRaw = entity.getPersistentDataContainer().get(instanceIdKey, PersistentDataType.STRING);
        String action = entity.getPersistentDataContainer().get(buttonActionKey, PersistentDataType.STRING);
        if (instRaw == null || action == null || action.isBlank()) {
            return null;
        }
        try {
            return new HoloButtonHit(UUID.fromString(instRaw), action);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public List<HoloButtonBounds> getHoloButtonBounds(UUID instanceId) {
        TableRenderState st = tables.get(instanceId);
        return st != null ? List.copyOf(st.holoBounds) : List.of();
    }

    /** 完整同步指定牌桌的所有動態視覺（全息投影、格線、棋子增量、牌坊與戰況條）。 */
    public void syncFull(
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableStreakRecord streakRecord,
            int remainingTurnSeconds
    ) {
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null || !world.isChunkLoaded(inst.anchor().x() >> 4, inst.anchor().z() >> 4)) {
            despawn(inst.instanceId());
            return;
        }
        boolean alreadyTracked = tables.containsKey(inst.instanceId());
        if (!alreadyTracked) {
            if (tables.size() >= maxActiveTablesRendered || totalTrackedEntityCount() >= maxGameEntitiesGlobal) {
                return;
            }
        }

        TableRenderState st = tables.computeIfAbsent(inst.instanceId(), k -> new TableRenderState());
        Location origin = tableOrigin(world, inst);
        Quaternionf qYaw = tableYawQuaternion(inst);

        // 1. 桌旁連勝牌坊（始終存在）
        syncStreakPlaque(world, origin, inst, session, streakRecord, st);

        // 2. 階段切換時重建對應全息投影（大廳 vs 對局中控鈕）
        boolean needRebuildHolo = st.renderedPhase != session.phase()
                || st.holoEntities.isEmpty()
                || !areAllValid(st.holoEntities);
        if (needRebuildHolo) {
            rebuildHoloProjection(world, origin, inst, session, st);
            st.renderedPhase = session.phase();
        } else {
            refreshHoloLabels(session, st, remainingTurnSeconds);
        }

        // 3. 棋盤格線與棋子／卡牌內容
        if (session.phase() == TablePhase.PLAYING || session.phase() == TablePhase.FINISHED) {
            BoardGameEngine engine = session.engine();
            if (engine != null) {
                BoardGameSnapshot snap = engine.snapshot();
                if (st.renderedGridGame != snap.type() || st.gridEntities.isEmpty() || !areAllValid(st.gridEntities)) {
                    clearGridAndPieces(st);
                    spawnBoardGrid(world, origin, inst, qYaw, snap.type(), st);
                    st.renderedGridGame = snap.type();
                }
                syncPiecesDiff(world, origin, inst, qYaw, snap, st);
                syncLastMoveMarker(world, origin, inst, qYaw, snap, st);
                syncLegalHints(world, origin, inst, qYaw, snap, st);
            }
        } else {
            if (st.renderedGridGame != null || !st.gridEntities.isEmpty() || !st.pieceEntities.isEmpty()) {
                clearGridAndPieces(st);
                st.renderedGridGame = null;
            }
            clearCursorMarker(st);
        }
    }

    /** 強制重建全息投影（例如在大廳切換選中遊戲或更改等待狀態時）。 */
    public void refreshHoloOnly(
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableStreakRecord streakRecord,
            int remainingTurnSeconds
    ) {
        TableRenderState st = tables.get(inst.instanceId());
        if (st == null) {
            syncFull(inst, session, streakRecord, remainingTurnSeconds);
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null || !world.isChunkLoaded(inst.anchor().x() >> 4, inst.anchor().z() >> 4)) {
            return;
        }
        Location origin = tableOrigin(world, inst);
        syncStreakPlaque(world, origin, inst, session, streakRecord, st);
        rebuildHoloProjection(world, origin, inst, session, st);
        st.renderedPhase = session.phase();
        refreshHoloLabels(session, st, remainingTurnSeconds);
    }

    /** 僅刷新高處戰況浮字與桌旁連勝牌坊（每秒低成本呼叫）。 */
    public void refreshHudTextOnly(
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableStreakRecord streakRecord,
            int remainingTurnSeconds
    ) {
        TableRenderState st = tables.get(inst.instanceId());
        if (st == null) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Location origin = tableOrigin(world, inst);
        syncStreakPlaque(world, origin, inst, session, streakRecord, st);
        refreshHoloLabels(session, st, remainingTurnSeconds);
    }

    /** 僅更新桌面即時準心光框／雙擊鎖定預覽（每 2 ticks 輕量呼叫）。 */
    public void updateCursorMarker(
            FurnitureInstance inst,
            BoardGameTableSession session,
            @Nullable GridCoord coord,
            boolean lockedPreview
    ) {
        TableRenderState st = tables.get(inst.instanceId());
        if (st == null) {
            return;
        }
        if (coord == null || session.engine() == null || session.phase() != TablePhase.PLAYING) {
            clearCursorMarker(st);
            return;
        }
        if (coord.equals(st.lastCursorCoord) && lockedPreview == st.lastCursorLocked
                && st.cursorMarker != null && st.cursorMarker.isValid()) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        BoardGameEngine engine = session.engine();
        Location origin = tableOrigin(world, inst);
        Quaternionf qYaw = tableYawQuaternion(inst);
        LocalVec3 cellCenter = TabletopRayMath.cellCenterLocal(coord.row(), coord.col(), engine.rows(), engine.cols());
        float cellSize = TabletopRayMath.BOARD_PLAYABLE_SPAN / engine.cols();
        float sx = cellSize * 0.88f;
        float sy = lockedPreview ? 0.055f : 0.022f;
        float sz = cellSize * 0.88f;
        Material mat = lockedPreview ? Material.GOLD_BLOCK : Material.LIME_STAINED_GLASS;

        clearCursorMarker(st);
        BlockDisplay marker = spawnLocalBlock(
                world, origin, inst, qYaw,
                mat, cellCenter.x(), TabletopRayMath.BOARD_SURFACE_LOCAL_Y + sy * 0.5f + 0.004f, cellCenter.z(),
                sx, sy, sz, true
        );
        st.cursorMarker = marker;
        st.lastCursorCoord = coord;
        st.lastCursorLocked = lockedPreview;
    }

    /** 黑白棋骨牌翻轉動畫：將指定單格棋子瞬間彈跳並切換至目標陣營顏色。 */
    public void animateReversiFlipCell(
            FurnitureInstance inst,
            GridCoord coord,
            CellState newState
    ) {
        TableRenderState st = tables.get(inst.instanceId());
        if (st == null) {
            return;
        }
        World world = Bukkit.getWorld(inst.anchor().world());
        if (world == null) {
            return;
        }
        Entity old = st.pieceEntities.remove(coord);
        if (old != null && old.isValid()) {
            old.remove();
        }
        Location origin = tableOrigin(world, inst);
        Quaternionf qYaw = tableYawQuaternion(inst);
        LocalVec3 center = TabletopRayMath.cellCenterLocal(coord.row(), coord.col(), ReversiEngine.SIZE, ReversiEngine.SIZE);
        Material mat = (newState == CellState.BLACK) ? Material.POLISHED_BLACKSTONE : Material.SMOOTH_QUARTZ;
        float size = 0.165f;
        float height = 0.048f;
        // 先於略高位置生成並下壓回落，營造彈跳翻牌視覺
        BlockDisplay spawned = spawnLocalBlock(
                world, origin, inst, qYaw,
                mat, center.x(), TabletopRayMath.BOARD_SURFACE_LOCAL_Y + 0.095f, center.z(),
                size, height, size, false
        );
        if (spawned != null) {
            st.pieceEntities.put(coord, spawned);
            st.pieceVisualKeys.put(coord, "REVERSI:" + newState.name());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!spawned.isValid()) {
                    return;
                }
                Transformation target = computeBlockTransformation(
                        inst, qYaw,
                        center.x(), TabletopRayMath.BOARD_SURFACE_LOCAL_Y + height * 0.5f + 0.004f, center.z(),
                        size, height, size
                );
                spawned.setInterpolationDelay(0);
                spawned.setInterpolationDuration(3);
                spawned.setTransformation(target);
            }, 1L);
        }
    }

    /** 桌體旋轉／微調後完整重繪所有桌遊動態實體。 */
    public void respawnAfterTransform(
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableStreakRecord streakRecord,
            int remainingTurnSeconds
    ) {
        despawn(inst.instanceId());
        syncFull(inst, session, streakRecord, remainingTurnSeconds);
    }

    public void despawn(UUID instanceId) {
        TableRenderState st = tables.remove(instanceId);
        if (st == null) {
            return;
        }
        clearHolo(st);
        clearGridAndPieces(st);
        clearCursorMarker(st);
        if (st.statusBanner != null && st.statusBanner.isValid()) {
            st.statusBanner.remove();
        }
        if (st.streakPlaque != null && st.streakPlaque.isValid()) {
            st.streakPlaque.remove();
        }
    }

    public void despawnAll() {
        for (UUID id : new ArrayList<>(tables.keySet())) {
            despawn(id);
        }
        tables.clear();
        interactionEntityIndex.clear();
    }

    public int sweepOrphanedEntitiesInAllWorlds() {
        int removed = 0;
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity.getPersistentDataContainer().has(entityTagKey, PersistentDataType.BYTE)) {
                    interactionEntityIndex.remove(entity.getUniqueId());
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }

    // ==================== 全息懸浮投影建立與更新 ====================

    private void rebuildHoloProjection(
            World world,
            Location origin,
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableRenderState st
    ) {
        clearHolo(st);
        if (st.statusBanner != null && st.statusBanner.isValid()) {
            st.statusBanner.remove();
            st.statusBanner = null;
        }

        TablePhase phase = session.phase();
        if (phase == TablePhase.IDLE || phase == TablePhase.WAITING_OPPONENT) {
            // 標題卡片
            String subtitle = (phase == TablePhase.WAITING_OPPONENT)
                    ? "&e等待對手加入：&f" + session.seat0Name() + " &7(" + session.selectedGame().displayName() + ")"
                    : "&7目前選擇：&e" + session.selectedGame().displayName() + " &8｜ &7準心對準按鈕點擊操作";
            TextDisplay header = spawnHoloText(
                    world, origin, inst,
                    0.50f, 2.08f, 0.50f,
                    "&6&l✦ 胡桃木客廳棋盤桌 ✦\n" + subtitle,
                    HOLO_BG_HEADER, 0.72f
            );
            if (header != null) {
                st.holoEntities.add(header);
                st.statusBanner = header;
            }

            // 第一排：三款遊戲切換鈕
            BoardGameType sel = session.selectedGame();
            spawnHoloButton(world, origin, inst, st, "select:gomoku", -0.14f, 1.78f, 0.50f,
                    (sel == BoardGameType.GOMOKU ? "&e&l▶ 五子棋 9×9" : "&f五子棋 9×9"),
                    sel == BoardGameType.GOMOKU ? HOLO_BG_SELECTED : HOLO_BG_NORMAL, 0.55f, 0.24f);
            spawnHoloButton(world, origin, inst, st, "select:reversi", 0.50f, 1.78f, 0.50f,
                    (sel == BoardGameType.REVERSI ? "&e&l▶ 黑白棋 8×8" : "&f黑白棋 8×8"),
                    sel == BoardGameType.REVERSI ? HOLO_BG_SELECTED : HOLO_BG_NORMAL, 0.55f, 0.24f);
            spawnHoloButton(world, origin, inst, st, "select:memory", 1.14f, 1.78f, 0.50f,
                    (sel == BoardGameType.MEMORY_MATCH ? "&e&l▶ 記憶翻牌" : "&f記憶翻牌"),
                    sel == BoardGameType.MEMORY_MATCH ? HOLO_BG_SELECTED : HOLO_BG_NORMAL, 0.55f, 0.24f);

            // 第二排：開局／加入鈕
            if (phase == TablePhase.IDLE) {
                spawnHoloButton(world, origin, inst, st, "start:pvp", 0.14f, 1.50f, 0.50f,
                        "&a&l▶ 雙人對弈", HOLO_BG_ACCENT, 0.62f, 0.25f);
                String soloLabel = (sel == BoardGameType.MEMORY_MATCH) ? "&b&l★ 單人計步挑戰" : "&b&l★ 桌靈 AI 陪玩";
                spawnHoloButton(world, origin, inst, st, "start:solo_ai", 0.86f, 1.50f, 0.50f,
                        soloLabel, HOLO_BG_NORMAL, 0.62f, 0.25f);
            } else {
                spawnHoloButton(world, origin, inst, st, "join:pvp", 0.14f, 1.50f, 0.50f,
                        "&a&l✔ 加入 " + session.seat0Name() + " 的對局", HOLO_BG_ACCENT, 0.72f, 0.26f);
                spawnHoloButton(world, origin, inst, st, "cancel:wait", 0.88f, 1.50f, 0.50f,
                        "&c&l✖ 取消等待", HOLO_BG_DANGER, 0.52f, 0.25f);
            }

            // 第三排：個人便利（切換單雙擊 & 我的戰績）
            spawnHoloButton(world, origin, inst, st, "toggle:confirm", 0.14f, 1.24f, 0.50f,
                    "&e⚙ 切換單／雙擊落子", HOLO_BG_NORMAL, 0.62f, 0.22f);
            spawnHoloButton(world, origin, inst, st, "open:stats", 0.86f, 1.24f, 0.50f,
                    "&d✦ 我的桌遊戰績", HOLO_BG_NORMAL, 0.62f, 0.22f);
            return;
        }

        // PLAYING / FINISHED：大廳投影收起不擋視線，僅留高處戰況浮字與桌邊兩角小控鈕
        TextDisplay banner = spawnHoloText(
                world, origin, inst,
                0.50f, 1.98f, 0.50f,
                buildMatchBannerText(session, 60),
                HOLO_BG_HEADER, 0.74f
        );
        if (banner != null) {
            st.statusBanner = banner;
        }

        if (phase == TablePhase.PLAYING) {
            spawnHoloButton(world, origin, inst, st, "action:resign", -0.36f, 1.12f, -0.36f,
                    "&c&l[投降]", HOLO_BG_DANGER, 0.44f, 0.22f);
            spawnHoloButton(world, origin, inst, st, "action:lobby", -0.36f, 1.12f, 1.36f,
                    "&7[規則／表單]", HOLO_BG_NORMAL, 0.48f, 0.22f);
        } else {
            spawnHoloButton(world, origin, inst, st, "action:rematch", -0.36f, 1.14f, -0.36f,
                    "&a&l[▶ 再來一局]", HOLO_BG_ACCENT, 0.54f, 0.24f);
            spawnHoloButton(world, origin, inst, st, "action:lobby", -0.36f, 1.14f, 1.36f,
                    "&e&l[⌂ 返回大廳]", HOLO_BG_SELECTED, 0.54f, 0.24f);
        }
    }

    private void refreshHoloLabels(BoardGameTableSession session, TableRenderState st, int remainingTurnSeconds) {
        if (st.statusBanner == null || !st.statusBanner.isValid()) {
            return;
        }
        if (session.phase() == TablePhase.PLAYING || session.phase() == TablePhase.FINISHED) {
            st.statusBanner.text(BaseMenu.colorizeItemText(buildMatchBannerText(session, remainingTurnSeconds)));
        } else if (session.phase() == TablePhase.WAITING_OPPONENT) {
            String text = "&6&l✦ 胡桃木客廳棋盤桌 ✦\n&e等待對手加入：&f" + session.seat0Name()
                    + " &7(" + session.selectedGame().displayName() + " · " + Math.max(0, remainingTurnSeconds) + "s)";
            st.statusBanner.text(BaseMenu.colorizeItemText(text));
        }
    }

    private String buildMatchBannerText(BoardGameTableSession session, int remainingTurnSeconds) {
        BoardGameEngine engine = session.engine();
        if (engine == null) {
            return "&6&l" + session.selectedGame().displayName();
        }
        BoardGameSnapshot snap = engine.snapshot();
        if (session.phase() == TablePhase.FINISHED) {
            return "&6&l" + snap.type().displayName() + " &7｜ &e&l" + session.finishSummary();
        }
        String timerColor = remainingTurnSeconds <= 10 ? "&c&l" : "&e";
        if (snap.soloMode()) {
            return "&6&l" + snap.type().displayName() + "（單人挑戰）\n"
                    + "&f" + session.seat0Name() + " &7｜ 已配對 &a" + snap.seat0Score() + "/8 &7｜ 步數 &b" + snap.moveCount()
                    + " &7｜ " + timerColor + Math.max(0, remainingTurnSeconds) + "s";
        }
        String p0Badge = snap.currentTurnSeat() == 0 ? "&e▶ " : "&7";
        String p1Badge = snap.currentTurnSeat() == 1 ? "&e▶ " : "&7";
        String icon0 = snap.type() == BoardGameType.MEMORY_MATCH ? "&a★" : "&8●";
        String icon1 = snap.type() == BoardGameType.MEMORY_MATCH ? "&b★" : "&f○";
        return "&6&l" + snap.type().displayName() + " &7｜ 剩餘 " + timerColor + Math.max(0, remainingTurnSeconds) + "s\n"
                + p0Badge + icon0 + " " + session.seatName(0) + " &7(" + snap.seat0Score() + ") "
                + "&8vs "
                + p1Badge + icon1 + " " + session.seatName(1) + " &7(" + snap.seat1Score() + ")";
    }

    private void syncStreakPlaque(
            World world,
            Location origin,
            FurnitureInstance inst,
            BoardGameTableSession session,
            TableStreakRecord rec,
            TableRenderState st
    ) {
        BoardGameType g = session.plaqueDisplayGame();
        StringBuilder sb = new StringBuilder();
        sb.append("&6&l♛ 本桌連勝牌坊 &7(").append(g.displayName()).append(")\n");
        if (rec != null && rec.hasCurrentKing()) {
            sb.append("&e目前霸主：&f").append(rec.currentKingName())
                    .append(" &6(").append(rec.currentStreak()).append(" 連勝)\n");
        } else {
            sb.append("&7目前霸主：&8虛位以待\n");
        }
        if (rec != null && rec.hasBestRecord()) {
            sb.append("&7歷史最高：&b").append(rec.bestKingName())
                    .append(" &7(").append(rec.bestStreak()).append(" 連勝)");
        } else {
            sb.append("&8尚無 PvP 連勝紀錄");
        }

        if (st.streakPlaque != null && st.streakPlaque.isValid()) {
            st.streakPlaque.text(BaseMenu.colorizeItemText(sb.toString()));
            return;
        }
        st.streakPlaque = spawnHoloText(world, origin, inst, 1.38f, 1.44f, -0.36f, sb.toString(), PLAQUE_BG, 0.54f);
    }

    private void spawnHoloButton(
            World world,
            Location origin,
            FurnitureInstance inst,
            TableRenderState st,
            String actionId,
            float localX,
            float localY,
            float localZ,
            String label,
            Color bg,
            float hitWidth,
            float hitHeight
    ) {
        TextDisplay td = spawnHoloText(world, origin, inst, localX, localY, localZ, label, bg, 0.66f);
        if (td != null) {
            st.holoEntities.add(td);
            st.holoButtonDisplays.put(actionId, td);
        }
        double[] worldPos = TabletopRayMath.localToWorld(
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                localX, localY - hitHeight * 0.45f, localZ
        );
        Location hitLoc = new Location(world, worldPos[0], worldPos[1], worldPos[2]);
        Interaction box = world.spawn(hitLoc, Interaction.class, inter -> {
            tagEntity(inter, inst.instanceId(), actionId);
            inter.setInteractionWidth(hitWidth);
            inter.setInteractionHeight(hitHeight);
            inter.setResponsive(true);
        });
        st.holoEntities.add(box);
        interactionEntityIndex.put(box.getUniqueId(), new HoloButtonHit(inst.instanceId(), actionId));
        st.holoBounds.add(new HoloButtonBounds(actionId, localX, localY, localZ, Math.max(0.20f, hitWidth * 0.45f)));
    }

    private @Nullable TextDisplay spawnHoloText(
            World world,
            Location origin,
            FurnitureInstance inst,
            float localX,
            float localY,
            float localZ,
            String legacyText,
            Color bgColor,
            float scale
    ) {
        double[] pos = TabletopRayMath.localToWorld(
                inst.anchor().x(), inst.anchor().y(), inst.anchor().z(),
                inst.yawDegrees(), inst.offsetX(), inst.offsetY(), inst.offsetZ(),
                localX, localY, localZ
        );
        Location loc = new Location(world, pos[0], pos[1], pos[2]);
        return world.spawn(loc, TextDisplay.class, td -> {
            tagEntity(td, inst.instanceId(), null);
            td.text(BaseMenu.colorizeItemText(legacyText));
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setBackgroundColor(bgColor);
            td.setShadowed(true);
            td.setSeeThrough(false);
            td.setLineWidth(240);
            td.setBrightness(new Display.Brightness(15, 15));
            td.setViewRange(0.75f);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new Quaternionf(),
                    new Vector3f(scale, scale, scale),
                    new Quaternionf()
            ));
        });
    }

    // ==================== 棋盤格線、棋子增量、金框與合法提示 ====================

    private void spawnBoardGrid(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            BoardGameType type,
            TableRenderState st
    ) {
        float span = TabletopRayMath.BOARD_PLAYABLE_SPAN;
        float startX = TabletopRayMath.BOARD_CENTER_LOCAL_X - span * 0.5f;
        float startZ = TabletopRayMath.BOARD_CENTER_LOCAL_Z - span * 0.5f;
        float y = TabletopRayMath.BOARD_SURFACE_LOCAL_Y;

        if (type == BoardGameType.REVERSI) {
            // 經典深綠毛氈底面
            BlockDisplay felt = spawnLocalBlock(world, origin, inst, qYaw,
                    Material.GREEN_WOOL,
                    TabletopRayMath.BOARD_CENTER_LOCAL_X, y - 0.002f, TabletopRayMath.BOARD_CENTER_LOCAL_Z,
                    span + 0.02f, 0.012f, span + 0.02f, false);
            if (felt != null) {
                st.gridEntities.add(felt);
            }
        }

        int lines = switch (type) {
            case GOMOKU -> 9;
            case REVERSI -> 9;
            case MEMORY_MATCH -> 5;
        };
        Material lineMat = switch (type) {
            case GOMOKU -> Material.DARK_OAK_PLANKS;
            case REVERSI -> Material.SPRUCE_PLANKS;
            case MEMORY_MATCH -> Material.DARK_OAK_LOG;
        };
        float thickness = (type == BoardGameType.MEMORY_MATCH) ? 0.018f : 0.012f;

        for (int i = 0; i < lines; i++) {
            float frac = (type == BoardGameType.GOMOKU)
                    ? ((i + 0.5f) / GomokuEngine.SIZE)
                    : ((float) i / (lines - 1));
            float posX = startX + frac * span;
            float posZ = startZ + frac * span;

            BlockDisplay vLine = spawnLocalBlock(world, origin, inst, qYaw, lineMat,
                    posX, y + 0.003f, TabletopRayMath.BOARD_CENTER_LOCAL_Z,
                    thickness, 0.008f, span, false);
            if (vLine != null) {
                st.gridEntities.add(vLine);
            }
            BlockDisplay hLine = spawnLocalBlock(world, origin, inst, qYaw, lineMat,
                    TabletopRayMath.BOARD_CENTER_LOCAL_X, y + 0.003f, posZ,
                    span, 0.008f, thickness, false);
            if (hLine != null) {
                st.gridEntities.add(hLine);
            }
        }

        // 九路五子棋 5 顆星位點（(2,2),(2,6),(4,4),(6,2),(6,6)）
        if (type == BoardGameType.GOMOKU) {
            int[][] stars = {{2, 2}, {2, 6}, {4, 4}, {6, 2}, {6, 6}};
            for (int[] s : stars) {
                LocalVec3 c = TabletopRayMath.cellCenterLocal(s[0], s[1], GomokuEngine.SIZE, GomokuEngine.SIZE);
                BlockDisplay dot = spawnLocalBlock(world, origin, inst, qYaw, Material.BLACK_CONCRETE,
                        c.x(), y + 0.006f, c.z(), 0.036f, 0.008f, 0.036f, false);
                if (dot != null) {
                    st.gridEntities.add(dot);
                }
            }
        }
    }

    private void syncPiecesDiff(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            BoardGameSnapshot snap,
            TableRenderState st
    ) {
        for (int r = 0; r < snap.rows(); r++) {
            for (int c = 0; c < snap.cols(); c++) {
                GridCoord coord = new GridCoord(r, c);
                CellState cell = snap.cellAt(r, c);
                String cardKey = snap.cardKeyAt(r, c);
                String desiredKey = buildVisualKey(snap.type(), cell, cardKey);

                String prevKey = st.pieceVisualKeys.get(coord);
                Entity prevEntity = st.pieceEntities.get(coord);
                if (desiredKey == null) {
                    if (prevEntity != null) {
                        if (prevEntity.isValid()) {
                            prevEntity.remove();
                        }
                        st.pieceEntities.remove(coord);
                        st.pieceVisualKeys.remove(coord);
                    }
                    continue;
                }
                if (desiredKey.equals(prevKey) && prevEntity != null && prevEntity.isValid()) {
                    continue;
                }
                if (prevEntity != null && prevEntity.isValid()) {
                    prevEntity.remove();
                }

                Entity spawned = spawnPieceEntity(world, origin, inst, qYaw, snap, coord, cell, cardKey);
                if (spawned != null) {
                    st.pieceEntities.put(coord, spawned);
                    st.pieceVisualKeys.put(coord, desiredKey);
                }
            }
        }
    }

    private @Nullable Entity spawnPieceEntity(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            BoardGameSnapshot snap,
            GridCoord coord,
            CellState cell,
            @Nullable String cardKey
    ) {
        LocalVec3 center = TabletopRayMath.cellCenterLocal(coord.row(), coord.col(), snap.rows(), snap.cols());
        float y = TabletopRayMath.BOARD_SURFACE_LOCAL_Y;

        if (snap.type() == BoardGameType.GOMOKU || snap.type() == BoardGameType.REVERSI) {
            Material mat = (cell == CellState.BLACK) ? Material.POLISHED_BLACKSTONE : Material.SMOOTH_QUARTZ;
            float size = (snap.type() == BoardGameType.GOMOKU) ? 0.145f : 0.165f;
            float height = 0.048f;
            return spawnLocalBlock(world, origin, inst, qYaw, mat,
                    center.x(), y + height * 0.5f + 0.004f, center.z(),
                    size, height, size, false);
        }

        // MEMORY_MATCH 4×4
        if (cell == CellState.CARD_HIDDEN) {
            return spawnLocalBlock(world, origin, inst, qYaw, Material.SPRUCE_PLANKS,
                    center.x(), y + 0.022f, center.z(),
                    0.34f, 0.036f, 0.34f, false);
        }

        // CARD_REVEALED 或 CARD_MATCHED：升起立體 ItemDisplay 展示 Slimefun／原版特色物品
        Material itemMat = FurnitureRenderer.resolveMaterialOrFallback(cardKey, Material.SLIME_BALL);
        ItemStack stack = new ItemStack(itemMat);
        float itemScale = (cell == CellState.CARD_MATCHED) ? 0.30f : 0.34f;
        float liftY = (cell == CellState.CARD_MATCHED) ? 0.16f : 0.22f;

        Vector3f localCenter = new Vector3f(center.x(), y + liftY, center.z());
        qYaw.transform(localCenter);
        localCenter.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

        Quaternionf qPose = new Quaternionf(qYaw);
        if (cell == CellState.CARD_MATCHED) {
            qPose.rotateX((float) Math.toRadians(65.0));
        } else {
            qPose.rotateY((float) Math.toRadians(20.0));
        }

        return world.spawn(origin, ItemDisplay.class, d -> {
            tagEntity(d, inst.instanceId(), null);
            d.setItemStack(stack);
            d.setTransformation(new Transformation(
                    localCenter,
                    qPose,
                    new Vector3f(itemScale, itemScale, itemScale),
                    new Quaternionf()
            ));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(0.75f);
        });
    }

    private void syncLastMoveMarker(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            BoardGameSnapshot snap,
            TableRenderState st
    ) {
        if (st.lastMoveMarker != null && st.lastMoveMarker.isValid()) {
            st.lastMoveMarker.remove();
            st.lastMoveMarker = null;
        }
        GridCoord last = snap.lastMove();
        if (last == null || snap.type() == BoardGameType.MEMORY_MATCH) {
            return;
        }
        LocalVec3 c = TabletopRayMath.cellCenterLocal(last.row(), last.col(), snap.rows(), snap.cols());
        float frameSize = (snap.type() == BoardGameType.GOMOKU) ? 0.175f : 0.195f;
        st.lastMoveMarker = spawnLocalBlock(world, origin, inst, qYaw, Material.GOLD_BLOCK,
                c.x(), TabletopRayMath.BOARD_SURFACE_LOCAL_Y + 0.010f, c.z(),
                frameSize, 0.014f, frameSize, true);
    }

    private void syncLegalHints(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            BoardGameSnapshot snap,
            TableRenderState st
    ) {
        for (Entity e : st.legalHintEntities) {
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        st.legalHintEntities.clear();

        if (snap.type() != BoardGameType.REVERSI || snap.outcome().isFinished()) {
            return;
        }
        Set<GridCoord> legal = snap.legalMoves();
        if (legal == null || legal.isEmpty()) {
            return;
        }
        for (GridCoord coord : legal) {
            LocalVec3 c = TabletopRayMath.cellCenterLocal(coord.row(), coord.col(), snap.rows(), snap.cols());
            BlockDisplay dot = spawnLocalBlock(world, origin, inst, qYaw, Material.LIME_CONCRETE,
                    c.x(), TabletopRayMath.BOARD_SURFACE_LOCAL_Y + 0.012f, c.z(),
                    0.055f, 0.014f, 0.055f, true);
            if (dot != null) {
                st.legalHintEntities.add(dot);
            }
        }
    }

    private static @Nullable String buildVisualKey(BoardGameType type, CellState cell, @Nullable String cardKey) {
        if (cell == CellState.EMPTY) {
            return null;
        }
        if (type == BoardGameType.MEMORY_MATCH) {
            return "MEM:" + cell.name() + ":" + (cardKey == null ? "" : cardKey);
        }
        return type.name() + ":" + cell.name();
    }

    // ==================== 幾何與實體輔助 ====================

    private @Nullable BlockDisplay spawnLocalBlock(
            World world,
            Location origin,
            FurnitureInstance inst,
            Quaternionf qYaw,
            Material material,
            float localX,
            float localY,
            float localZ,
            float sx,
            float sy,
            float sz,
            boolean bright
    ) {
        Material blockMat = material.isBlock() ? material : Material.OAK_PLANKS;
        Transformation tf = computeBlockTransformation(inst, qYaw, localX, localY, localZ, sx, sy, sz);
        return world.spawn(origin, BlockDisplay.class, d -> {
            tagEntity(d, inst.instanceId(), null);
            d.setBlock(blockMat.createBlockData());
            d.setTransformation(tf);
            if (bright) {
                d.setBrightness(new Display.Brightness(15, 15));
            }
            d.setViewRange(0.75f);
        });
    }

    private static Transformation computeBlockTransformation(
            FurnitureInstance inst,
            Quaternionf qYaw,
            float localX,
            float localY,
            float localZ,
            float sx,
            float sy,
            float sz
    ) {
        Vector3f center = new Vector3f(localX, localY, localZ);
        qYaw.transform(center);
        center.add(inst.offsetX(), inst.offsetY(), inst.offsetZ());

        Vector3f halfBox = new Vector3f(0.5f * sx, 0.5f * sy, 0.5f * sz);
        qYaw.transform(halfBox);
        Vector3f translation = new Vector3f(center).sub(halfBox);
        return new Transformation(translation, new Quaternionf(qYaw), new Vector3f(sx, sy, sz), new Quaternionf());
    }

    private static Location tableOrigin(World world, FurnitureInstance inst) {
        return new Location(world, inst.anchor().x() + 0.5, inst.anchor().y(), inst.anchor().z() + 0.5);
    }

    private static Quaternionf tableYawQuaternion(FurnitureInstance inst) {
        return new Quaternionf().rotateY((float) -Math.toRadians(inst.yawDegrees()));
    }

    private void tagEntity(Entity entity, UUID instanceId, @Nullable String buttonAction) {
        entity.setPersistent(false);
        entity.getPersistentDataContainer().set(entityTagKey, PersistentDataType.BYTE, (byte) 1);
        entity.getPersistentDataContainer().set(instanceIdKey, PersistentDataType.STRING, instanceId.toString());
        if (buttonAction != null && !buttonAction.isBlank()) {
            entity.getPersistentDataContainer().set(buttonActionKey, PersistentDataType.STRING, buttonAction);
        }
    }

    private void clearHolo(TableRenderState st) {
        for (Entity e : st.holoEntities) {
            if (e != null) {
                interactionEntityIndex.remove(e.getUniqueId());
                if (e.isValid()) {
                    e.remove();
                }
            }
        }
        st.holoEntities.clear();
        st.holoBounds.clear();
        st.holoButtonDisplays.clear();
    }

    private void clearGridAndPieces(TableRenderState st) {
        for (Entity e : st.gridEntities) {
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        st.gridEntities.clear();
        for (Entity e : st.pieceEntities.values()) {
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        st.pieceEntities.clear();
        st.pieceVisualKeys.clear();
        for (Entity e : st.legalHintEntities) {
            if (e != null && e.isValid()) {
                e.remove();
            }
        }
        st.legalHintEntities.clear();
        if (st.lastMoveMarker != null && st.lastMoveMarker.isValid()) {
            st.lastMoveMarker.remove();
            st.lastMoveMarker = null;
        }
    }

    private void clearCursorMarker(TableRenderState st) {
        if (st.cursorMarker != null && st.cursorMarker.isValid()) {
            st.cursorMarker.remove();
        }
        st.cursorMarker = null;
        st.lastCursorCoord = null;
    }

    private static boolean areAllValid(List<Entity> list) {
        for (Entity e : list) {
            if (e == null || !e.isValid() || e.isDead()) {
                return false;
            }
        }
        return true;
    }
}
