package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 多方塊 3D 實體投影系統（Paper {@link BlockDisplay} + 紅框錯位高亮 + 基岩版粒子相容）：
 * <ul>
 *     <li>投影僅對開啟的玩家本人可見（{@code setVisibleByDefault(false)} + {@code player.showEntity}），不干擾他人。</li>
 *     <li>所有投影實體皆為非持久化（{@code setPersistent(false)}），玩家斷線、切換世界、走遠或關服自動徹底清除。</li>
 *     <li>正確放置的方塊自動隱藏投影；缺漏方塊以水藍框提示；放錯方塊以紅光＋紅粒子高亮標記；全部蓋完自動慶祝關閉！</li>
 * </ul>
 */
public final class MultiblockHologramManager implements Listener {

    private static final long MAX_DURATION_MS = 5 * 60 * 1000L;
    private static final double MAX_DISTANCE_SQ = 42.0 * 42.0;

    private static final Transformation GHOST_TRANSFORM = new Transformation(
            new Vector3f(0.14f, 0.14f, 0.14f),
            new AxisAngle4f(),
            new Vector3f(0.72f, 0.72f, 0.72f),
            new AxisAngle4f()
    );

    private static final Particle.DustOptions RED_DUST = new Particle.DustOptions(Color.fromRGB(255, 65, 65), 1.1f);
    private static final Particle.DustOptions CYAN_DUST = new Particle.DustOptions(Color.fromRGB(70, 220, 255), 0.9f);
    private static final Particle.DustOptions GOLD_DUST = new Particle.DustOptions(Color.fromRGB(255, 215, 60), 1.2f);
    private static final long PONDER_AUTO_STEP_MS = 1200L;

    static final String PONDER_CLICK_NAMESPACE = "sfutilitybridge";
    static final Key KEY_PONDER_PREV = Key.key(PONDER_CLICK_NAMESPACE, "ponder_prev");
    static final Key KEY_PONDER_TOGGLE = Key.key(PONDER_CLICK_NAMESPACE, "ponder_toggle");
    static final Key KEY_PONDER_NEXT = Key.key(PONDER_CLICK_NAMESPACE, "ponder_next");
    static final Key KEY_PONDER_ROTATE = Key.key(PONDER_CLICK_NAMESPACE, "ponder_rotate");
    static final Key KEY_PONDER_MODE = Key.key(PONDER_CLICK_NAMESPACE, "ponder_mode");
    static final Key KEY_PONDER_MENU = Key.key(PONDER_CLICK_NAMESPACE, "ponder_menu");
    static final Key KEY_PONDER_STOP = Key.key(PONDER_CLICK_NAMESPACE, "ponder_stop");

    private final SFUtilityBridge plugin;
    /** playerUuid -> 正在準備錨定的藍圖（尚未點擊地面） */
    private final Map<UUID, AbstractSFUMultiblock> pendingPlacements = new ConcurrentHashMap<>();
    /** playerUuid -> 運作中的 3D 投影實例 */
    private final Map<UUID, ProjectionSession> activeSessions = new ConcurrentHashMap<>();
    /** playerUuid -> 運作中的 Ponder 逐格組裝教學實例 */
    private final Map<UUID, PonderSession> activePonders = new ConcurrentHashMap<>();

    private static final class PonderSession {
        final UUID playerUuid;
        final PonderStep.PonderEntry entry;
        final List<MultiblockStructure.Cell> orderedCells;
        final Location anchorLocation;
        MultiblockRotation rotation;
        PonderStep.DisplayMode mode = PonderStep.DisplayMode.SINGLE_BLOCK;
        boolean playing = true;
        int stepIndex = 0;
        long nextStepAtMs;
        final long expiresAtMs;
        final Map<Integer, BlockDisplay> displays = new HashMap<>();

        PonderSession(UUID playerUuid, PonderStep.PonderEntry entry, Location anchorLocation, MultiblockRotation rotation) {
            this.playerUuid = playerUuid;
            this.entry = entry;
            this.orderedCells = PonderStep.buildOrderedSteps(entry.structure());
            this.anchorLocation = anchorLocation;
            this.rotation = rotation != null ? rotation : MultiblockRotation.NORTH;
            long now = System.currentTimeMillis();
            this.nextStepAtMs = now + PONDER_AUTO_STEP_MS;
            this.expiresAtMs = now + MAX_DURATION_MS;
        }

        void clearDisplays() {
            for (BlockDisplay d : displays.values()) {
                if (d != null && d.isValid()) {
                    d.remove();
                }
            }
            displays.clear();
        }

        PonderStep.StatusSnapshot snapshot() {
            int total = orderedCells.size();
            int safeIdx = PonderStep.clampStep(stepIndex, total);
            MultiblockStructure.Cell cur = total > 0 ? orderedCells.get(safeIdx) : null;
            int layerY = (cur != null) ? cur.layerY() : 0;
            return new PonderStep.StatusSnapshot(
                    entry.displayName(),
                    safeIdx,
                    total,
                    layerY,
                    entry.structure().getHeight(),
                    PonderStep.safeBlockLabel(cur),
                    playing,
                    mode,
                    rotation
            );
        }
    }

    private BukkitTask refreshTask;

    private static final class ProjectionSession {
        final UUID playerUuid;
        final AbstractSFUMultiblock multiblock;
        final Location anchorLocation;
        MultiblockRotation rotation;
        final long expiresAtMs;
        final Map<Integer, BlockDisplay> cellDisplays = new HashMap<>();

        ProjectionSession(UUID playerUuid, AbstractSFUMultiblock multiblock, Location anchorLocation, MultiblockRotation rotation) {
            this.playerUuid = playerUuid;
            this.multiblock = multiblock;
            this.anchorLocation = anchorLocation;
            this.rotation = rotation;
            this.expiresAtMs = System.currentTimeMillis() + MAX_DURATION_MS;
        }

        void clearDisplays() {
            for (BlockDisplay d : cellDisplays.values()) {
                if (d != null && d.isValid()) {
                    d.remove();
                }
            }
            cellDisplays.clear();
        }
    }

    public MultiblockHologramManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stopTask();
        this.refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSessions, 15L, 15L);
    }

    public void shutdown() {
        stopTask();
        for (ProjectionSession session : activeSessions.values()) {
            session.clearDisplays();
        }
        activeSessions.clear();
        for (PonderSession ps : activePonders.values()) {
            ps.clearDisplays();
        }
        activePonders.clear();
        pendingPlacements.clear();
    }

    private void stopTask() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    public boolean hasActiveProjection(Player player) {
        return player != null && activeSessions.containsKey(player.getUniqueId());
    }

    /**
     * 從藍圖選單呼叫：開始於玩家前方或點擊地面錨定 3D 實體投影。
     */
    public void beginProjection(Player player, AbstractSFUMultiblock multiblock) {
        if (player == null || multiblock == null) {
            return;
        }
        clearProjection(player);
        pendingPlacements.put(player.getUniqueId(), multiblock);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b&l[3D 藍圖投影] &f已選擇「&e" + com.kubryan.sfutilitybridge.planner.MaterialKey.stripColors(multiblock.getItemName())
                        + "&f」！請手持 &eSFU 多方塊診斷板手 &f右鍵地面錨定投影位置。"));
        player.sendMessage(BaseMenu.colorizeItemText(
                "&7（投影期間：&fShift + 左鍵 &7旋轉 90° &8| &fShift + 右鍵空氣 &7關閉投影）"));
    }

    public void startProjectionAt(Player player, AbstractSFUMultiblock multiblock, Block anchorBlock, MultiblockRotation rotation) {
        clearProjection(player);
        pendingPlacements.remove(player.getUniqueId());
        ProjectionSession session = new ProjectionSession(
                player.getUniqueId(),
                multiblock,
                anchorBlock.getLocation().toBlockLocation(),
                rotation != null ? rotation : MultiblockRotation.NORTH
        );
        activeSessions.put(player.getUniqueId(), session);
        renderSession(player, session);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.4f);
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&b已啟動 3D 投影（朝向：" + session.rotation.label() + "）&8｜Shift+左鍵旋轉｜Shift+右鍵關閉"));
    }

    public void clearProjection(Player player) {
        if (player == null) return;
        pendingPlacements.remove(player.getUniqueId());
        ProjectionSession old = activeSessions.remove(player.getUniqueId());
        if (old != null) {
            old.clearDisplays();
        }
        PonderSession oldPonder = activePonders.remove(player.getUniqueId());
        if (oldPonder != null) {
            oldPonder.clearDisplays();
        }
    }

    // ==================== Ponder 逐格組裝教學 API ====================

    public boolean hasActivePonder(Player player) {
        return player != null && activePonders.containsKey(player.getUniqueId());
    }

    public @org.jetbrains.annotations.Nullable PonderStep.StatusSnapshot getPonderStatus(Player player) {
        if (player == null) return null;
        PonderSession ps = activePonders.get(player.getUniqueId());
        return ps != null ? ps.snapshot() : null;
    }

    public void beginPonderInFront(Player player, PonderStep.PonderEntry entry) {
        if (player == null || entry == null) return;
        clearProjection(player);
        BlockFace facing = player.getFacing();
        MultiblockRotation rot = MultiblockRotation.fromBlockFace(facing.getOppositeFace());
        Location anchorLoc = resolvePonderAnchorLocation(player, entry.structure(), facing, rot);
        PonderSession session = new PonderSession(player.getUniqueId(), entry, anchorLoc, rot);
        activePonders.put(player.getUniqueId(), session);
        renderPonderSession(player, session);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.7f, 1.35f);
        sendPonderChatControls(player, session.entry.displayName());
    }

    /**
     * 計算 Ponder 投影的安全基準點：
     * 1. 補償結構觸發層高度差（minRelY = -triggerY），確保最底層永遠落在地面之上而非埋進土裡；
     * 2. 自動貼合前方 3 格的地形高低差（上坡上抬、微下坡貼地、懸空維持與腳同高）；
     * 3. 若多方塊最底層覆蓋到斜坡方塊，額外上抬避免半邊陷進地形。
     */
    private static Location resolvePonderAnchorLocation(
            Player player,
            MultiblockStructure structure,
            BlockFace facing,
            MultiblockRotation rotation
    ) {
        World world = player.getWorld();
        Block frontBlock = player.getLocation().getBlock().getRelative(facing, 3);
        int tx = frontBlock.getX();
        int tz = frontBlock.getZ();
        int startY = frontBlock.getY();

        int minRelY = computeMinRelY(structure);
        int baseY = resolveSurfaceBaseY(world, tx, startY, tz);

        // 若最底層有方塊仍落在實心地形內（例如 3×3 結構邊緣撞上 1 格斜坡），最多再上抬 3 格
        for (int lift = 0; lift < 3; lift++) {
            int candidateAnchorY = computePonderAnchorY(baseY, minRelY);
            Block candidateAnchor = world.getBlockAt(tx, candidateAnchorY, tz);
            if (!hasBottomLayerInSolidTerrain(structure, rotation, candidateAnchor, minRelY)) {
                break;
            }
            baseY++;
        }

        int finalAnchorY = Math.min(world.getMaxHeight() - 1, computePonderAnchorY(baseY, minRelY));
        return new Location(world, tx, finalAnchorY, tz);
    }

    private static int resolveSurfaceBaseY(World world, int x, int startY, int z) {
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight() - 1;
        int y = Math.max(minY, Math.min(maxY, startY));

        // 1. 若目標格在實心方塊（例如土／草方塊）內，向上搜尋至多 6 格找第一個非實心空位
        if (isSolidGround(world.getBlockAt(x, y, z))) {
            for (int up = 1; up <= 6 && (y + up) <= maxY; up++) {
                if (!isSolidGround(world.getBlockAt(x, y + up, z))) {
                    return y + up;
                }
            }
            return y + 1;
        }

        // 2. 若目標格為空氣且下方也為空氣（微下坡），向下搜尋至多 3 格貼齊地面；懸崖／空橋則保持與腳同高
        for (int down = 0; down <= 3 && (y - down - 1) >= minY; down++) {
            if (isSolidGround(world.getBlockAt(x, y - down - 1, z))) {
                return y - down;
            }
        }
        return y;
    }

    private static boolean hasBottomLayerInSolidTerrain(
            MultiblockStructure structure,
            MultiblockRotation rotation,
            Block candidateAnchor,
            int minRelY
    ) {
        for (MultiblockStructure.Cell cell : structure.getCells()) {
            if (cell.relY() != minRelY) {
                continue;
            }
            Block target = rotation.resolveWorldBlock(candidateAnchor, cell.relX(), cell.relY(), cell.relZ());
            if (isSolidGround(target) && !cell.matcher().matches(target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSolidGround(Block block) {
        return block != null && !block.isPassable() && block.getType().isSolid();
    }

    public static int computeMinRelY(MultiblockStructure structure) {
        if (structure == null || structure.getCells().isEmpty()) {
            return 0;
        }
        int min = Integer.MAX_VALUE;
        for (MultiblockStructure.Cell cell : structure.getCells()) {
            if (cell.relY() < min) {
                min = cell.relY();
            }
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    public static int computePonderAnchorY(int baseAirY, int minRelY) {
        return baseAirY + Math.max(0, -minRelY);
    }

    public void ponderPlayPause(Player player) {
        PonderSession ps = activePonders.get(player.getUniqueId());
        if (ps == null) return;
        ps.playing = !ps.playing;
        ps.nextStepAtMs = System.currentTimeMillis() + PONDER_AUTO_STEP_MS;
        renderPonderSession(player, ps);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, ps.playing ? 1.2f : 0.85f);
    }

    public void ponderNext(Player player) {
        PonderSession ps = activePonders.get(player.getUniqueId());
        if (ps == null || ps.orderedCells.isEmpty()) return;
        ps.playing = false;
        ps.stepIndex = (ps.stepIndex + 1) % ps.orderedCells.size();
        renderPonderSession(player, ps);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.3f);
    }

    public void ponderPrev(Player player) {
        PonderSession ps = activePonders.get(player.getUniqueId());
        if (ps == null || ps.orderedCells.isEmpty()) return;
        ps.playing = false;
        ps.stepIndex = (ps.stepIndex - 1 + ps.orderedCells.size()) % ps.orderedCells.size();
        renderPonderSession(player, ps);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.9f);
    }

    public void ponderRotate(Player player) {
        PonderSession ps = activePonders.get(player.getUniqueId());
        if (ps == null) return;
        MultiblockRotation[] rots = MultiblockRotation.values();
        ps.rotation = rots[(ps.rotation.ordinal() + 1) % rots.length];
        ps.clearDisplays();
        renderPonderSession(player, ps);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.15f);
    }

    public void ponderCycleMode(Player player) {
        PonderSession ps = activePonders.get(player.getUniqueId());
        if (ps == null) return;
        ps.mode = ps.mode.next();
        ps.clearDisplays();
        renderPonderSession(player, ps);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.1f);
    }

    /**
     * 發送 Ponder 聊天欄按鈕列：
     * 使用 Minecraft 1.21.6+ / Paper 26.x 原生 {@link ClickEvent#custom(Key)}（走 {@code ServerboundCustomClickActionPacket}），
     * 不再透過 {@code runCommand("/ponder ...")} 傳送聊天指令封包，徹底根除連續快速點擊「下一步」觸發伺服器
     * {@code disconnect.spam}（由於濫發消息而被踢出遊戲）的問題。
     */
    public void sendPonderChatControls(Player player, String title) {
        Component bar = BaseMenu.colorizeItemText("&b&l[Ponder] &f" + title + " &8｜ ")
                .append(Component.text("[◀上一步] ", NamedTextColor.YELLOW)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_PREV)))
                .append(Component.text("[⏯播放/暫停] ", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_TOGGLE)))
                .append(Component.text("[下一步▶] ", NamedTextColor.YELLOW)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_NEXT)))
                .append(Component.text("[↻旋轉] ", NamedTextColor.AQUA)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_ROTATE)))
                .append(Component.text("[模式] ", NamedTextColor.LIGHT_PURPLE)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_MODE)))
                .append(Component.text("[控制盤] ", NamedTextColor.WHITE)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_MENU)))
                .append(Component.text("[✖關閉]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.custom(KEY_PONDER_STOP)));
        player.sendMessage(bar);
    }

    /**
     * 接收 Ponder 聊天欄 {@link ClickEvent#custom(Key)} 原生自訂點擊封包（完全不計入聊天指令防刷額度）。
     */
    @EventHandler
    public void onPonderCustomClick(PlayerCustomClickEvent event) {
        Key id = event.getIdentifier();
        if (!PONDER_CLICK_NAMESPACE.equals(id.namespace())) {
            return;
        }
        String action = id.value();
        if (!action.startsWith("ponder_")) {
            return;
        }
        if (!(event.getCommonConnection() instanceof PlayerGameConnection gameConn)) {
            return;
        }
        Player player = gameConn.getPlayer();
        if (player == null || !player.isOnline()) {
            return;
        }
        Runnable task = () -> handlePonderCustomAction(player, action);
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    private void handlePonderCustomAction(Player player, String action) {
        if (!player.isOnline()) {
            return;
        }
        switch (action) {
            case "ponder_prev" -> ponderPrev(player);
            case "ponder_toggle" -> ponderPlayPause(player);
            case "ponder_next" -> ponderNext(player);
            case "ponder_rotate" -> ponderRotate(player);
            case "ponder_mode" -> ponderCycleMode(player);
            case "ponder_menu" -> {
                BedrockFormManager bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.isAvailableFor(player) && bfm.openPonderForm(player)) {
                    return;
                }
                new PonderMenu(plugin, player).open();
            }
            case "ponder_stop" -> {
                clearProjection(player);
                player.sendActionBar(BaseMenu.colorizeItemText("&7[Ponder] 已關閉多方塊投影教學。"));
            }
            default -> {
            }
        }
    }

    public boolean hasPendingPlacement(Player player) {
        return player != null && pendingPlacements.containsKey(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onWrenchInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (!MultiblockWrenchItem.isDiagnosticWrench(event.getItem())) {
            return;
        }

        UUID uuid = player.getUniqueId();
        Action action = event.getAction();

        // 1. 尚在等待錨定位置：右鍵方塊將投影固定於該方塊上方（對應結構觸發層）
        AbstractSFUMultiblock pending = pendingPlacements.get(uuid);
        if (pending != null && action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            event.setCancelled(true);
            Block clicked = event.getClickedBlock();
            int triggerYOffset = pending.getStructure().getTriggerY();
            Block anchor = clicked.getRelative(0, 1 + triggerYOffset, 0);
            MultiblockRotation rot = MultiblockRotation.fromBlockFace(player.getFacing().getOppositeFace());
            startProjectionAt(player, pending, anchor, rot);
            return;
        }

        // 若方塊點擊已被較早監聽器（例如板手結構診斷）處理並取消，不再重複介入
        if ((action == Action.RIGHT_CLICK_BLOCK || action == Action.LEFT_CLICK_BLOCK) && event.isCancelled()) {
            return;
        }

        // 2. 已有進行中的 3D 投影：Shift+左鍵旋轉 90°，Shift+右鍵空氣關閉投影
        ProjectionSession session = activeSessions.get(uuid);
        if (session != null && player.isSneaking()) {
            if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
                event.setCancelled(true);
                MultiblockRotation[] rots = MultiblockRotation.values();
                session.rotation = rots[(session.rotation.ordinal() + 1) % rots.length];
                session.clearDisplays();
                renderSession(player, session);
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.3f);
                player.sendActionBar(BaseMenu.colorizeItemText("&b已旋轉 3D 藍圖投影至朝向：&e" + session.rotation.label()));
            } else if (action == Action.RIGHT_CLICK_AIR) {
                event.setCancelled(true);
                clearProjection(player);
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.7f, 1.2f);
                player.sendActionBar(BaseMenu.colorizeItemText("&7已關閉 3D 多方塊藍圖投影。"));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clearProjection(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        clearProjection(event.getPlayer());
    }

    private void tickSessions() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, ProjectionSession>> it = activeSessions.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ProjectionSession> e = it.next();
            ProjectionSession session = e.getValue();
            Player player = Bukkit.getPlayer(session.playerUuid);
            if (player == null || !player.isOnline()
                    || now > session.expiresAtMs
                    || !player.getWorld().equals(session.anchorLocation.getWorld())
                    || player.getLocation().distanceSquared(session.anchorLocation) > MAX_DISTANCE_SQ) {
                session.clearDisplays();
                it.remove();
                continue;
            }

            int mismatches = renderSession(player, session);
            if (mismatches == 0) {
                session.clearDisplays();
                it.remove();
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.35f);
                player.sendActionBar(BaseMenu.colorizeItemText("&a&l✔ 多方塊結構已全部正確放置！3D 投影自動關閉。"));
            }
        }

        // 更新 Ponder 逐格組裝教學實例
        Iterator<Map.Entry<UUID, PonderSession>> pit = activePonders.entrySet().iterator();
        while (pit.hasNext()) {
            PonderSession ps = pit.next().getValue();
            Player player = Bukkit.getPlayer(ps.playerUuid);
            if (player == null || !player.isOnline()
                    || now > ps.expiresAtMs
                    || !player.getWorld().equals(ps.anchorLocation.getWorld())
                    || player.getLocation().distanceSquared(ps.anchorLocation) > MAX_DISTANCE_SQ) {
                ps.clearDisplays();
                pit.remove();
                continue;
            }
            if (ps.playing && !ps.orderedCells.isEmpty() && now >= ps.nextStepAtMs) {
                ps.stepIndex = (ps.stepIndex + 1) % ps.orderedCells.size();
                ps.nextStepAtMs = now + PONDER_AUTO_STEP_MS;
            }
            renderPonderSession(player, ps);
        }
    }

    private void renderPonderSession(Player player, PonderSession ps) {
        World world = ps.anchorLocation.getWorld();
        if (world == null || ps.orderedCells.isEmpty()) return;

        Block anchor = ps.anchorLocation.getBlock();
        int safeIdx = PonderStep.clampStep(ps.stepIndex, ps.orderedCells.size());
        MultiblockStructure.Cell activeCell = ps.orderedCells.get(safeIdx);
        int activeLayerY = activeCell.layerY();

        for (int i = 0; i < ps.orderedCells.size(); i++) {
            MultiblockStructure.Cell cell = ps.orderedCells.get(i);
            boolean visible = PonderStep.isCellVisible(i, cell.layerY(), safeIdx, activeLayerY, ps.mode);
            Block worldBlock = ps.rotation.resolveWorldBlock(anchor, cell.relX(), cell.relY(), cell.relZ());

            if (!visible || cell.matcher().matches(worldBlock)) {
                BlockDisplay existing = ps.displays.remove(i);
                if (existing != null && existing.isValid()) {
                    existing.remove();
                }
                continue;
            }

            boolean isCurrent = (i == safeIdx);
            boolean wrongPlaced = !worldBlock.getType().isAir();
            Color glow = wrongPlaced ? Color.RED : (isCurrent ? Color.YELLOW : Color.AQUA);
            BlockData previewData = resolvePreviewBlockData(cell.matcher(), Material.YELLOW_STAINED_GLASS);

            BlockDisplay display = ps.displays.get(i);
            if (display == null || !display.isValid()) {
                display = world.spawn(worldBlock.getLocation(), BlockDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setVisibleByDefault(false);
                    d.setBlock(previewData);
                    d.setTransformation(GHOST_TRANSFORM);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.setGlowing(true);
                    d.setGlowColorOverride(glow);
                });
                player.showEntity(plugin, display);
                ps.displays.put(i, display);
            } else {
                display.setGlowColorOverride(glow);
            }

            // 同步粒子回饋（基岩版清晰可見當前教學格／錯位紅格）
            Location center = worldBlock.getLocation().add(0.5, 0.5, 0.5);
            player.spawnParticle(Particle.DUST, center, isCurrent ? 3 : 1, 0.22, 0.22, 0.22,
                    wrongPlaced ? RED_DUST : (isCurrent ? GOLD_DUST : CYAN_DUST));
        }

        String playTag = ps.playing ? "&a▶自動" : "&e⏸暫停";
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&b🧱 Ponder &7[" + (safeIdx + 1) + "/" + ps.orderedCells.size() + "] &f第" + (activeLayerY + 1)
                        + "層 &8| &e放置：" + PonderStep.safeBlockLabel(activeCell)
                        + " &8| " + playTag + " &8| &7" + ps.mode.label()));
    }

    /**
     * 依目前世界方塊狀態更新每個格子對應的 {@link BlockDisplay}：
     * 已放對 → 移除投影；缺漏 → 水藍框投影；放錯 → 紅框高亮＋紅色粒子。
     */
    private int renderSession(Player player, ProjectionSession session) {
        World world = session.anchorLocation.getWorld();
        if (world == null) return 0;

        Block anchor = session.anchorLocation.getBlock();
        List<MultiblockStructure.Cell> cells = session.multiblock.getStructure().getCells();
        int mismatchCount = 0;

        for (int i = 0; i < cells.size(); i++) {
            MultiblockStructure.Cell cell = cells.get(i);
            Block worldBlock = session.rotation.resolveWorldBlock(anchor, cell.relX(), cell.relY(), cell.relZ());

            boolean matched = cell.matcher().matches(worldBlock);
            if (matched) {
                BlockDisplay existing = session.cellDisplays.remove(i);
                if (existing != null && existing.isValid()) {
                    existing.remove();
                }
                continue;
            }

            mismatchCount++;
            boolean wrongBlockPlaced = !worldBlock.getType().isAir();
            BlockData previewData = resolvePreviewBlockData(cell.matcher(), Material.RED_STAINED_GLASS);

            BlockDisplay display = session.cellDisplays.get(i);
            if (display == null || !display.isValid()) {
                Location spawnLoc = worldBlock.getLocation();
                display = world.spawn(spawnLoc, BlockDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setVisibleByDefault(false);
                    d.setBlock(previewData);
                    d.setTransformation(GHOST_TRANSFORM);
                    d.setBrightness(new Display.Brightness(15, 15));
                    d.setGlowing(true);
                    d.setGlowColorOverride(wrongBlockPlaced ? Color.RED : Color.AQUA);
                });
                player.showEntity(plugin, display);
                session.cellDisplays.put(i, display);
            } else {
                display.setGlowColorOverride(wrongBlockPlaced ? Color.RED : Color.AQUA);
            }

            // 同步補上粒子提示（讓基岩版 Geyser 玩家也能一眼看出錯位紅格與缺漏藍格）
            Location center = worldBlock.getLocation().add(0.5, 0.5, 0.5);
            player.spawnParticle(Particle.DUST, center, 2, 0.25, 0.25, 0.25, wrongBlockPlaced ? RED_DUST : CYAN_DUST);
        }

        return mismatchCount;
    }

    private static BlockData resolvePreviewBlockData(BlockMatcher matcher, Material fallback) {
        Material mat = (matcher != null) ? matcher.previewBlockMaterial() : null;
        if (mat == null || !mat.isBlock() || mat.isAir()) {
            mat = fallback;
        }
        BlockData data = mat.createBlockData();
        BlockFace desiredFacing = (matcher != null) ? matcher.previewBlockFacing() : null;
        if (desiredFacing != null && data instanceof Directional dir && dir.getFaces().contains(desiredFacing)) {
            dir.setFacing(desiredFacing);
        }
        return data;
    }
}
