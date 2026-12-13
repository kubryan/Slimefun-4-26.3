package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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

    private final SFUtilityBridge plugin;
    /** playerUuid -> 正在準備錨定的藍圖（尚未點擊地面） */
    private final Map<UUID, AbstractSFUMultiblock> pendingPlacements = new ConcurrentHashMap<>();
    /** playerUuid -> 運作中的 3D 投影實例 */
    private final Map<UUID, ProjectionSession> activeSessions = new ConcurrentHashMap<>();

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
            org.bukkit.inventory.ItemStack rep = cell.matcher().representativeItem();
            Material previewMat = (rep != null) ? rep.getType() : null;
            if (previewMat == null || !previewMat.isBlock() || previewMat.isAir()) {
                previewMat = Material.RED_STAINED_GLASS;
            }

            BlockDisplay display = session.cellDisplays.get(i);
            if (display == null || !display.isValid()) {
                Location spawnLoc = worldBlock.getLocation();
                final Material matFinal = previewMat;
                display = world.spawn(spawnLoc, BlockDisplay.class, d -> {
                    d.setPersistent(false);
                    d.setVisibleByDefault(false);
                    d.setBlock(matFinal.createBlockData());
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
}
