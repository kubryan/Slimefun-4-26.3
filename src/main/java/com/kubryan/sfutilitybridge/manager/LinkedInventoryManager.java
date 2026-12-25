package com.kubryan.sfutilitybridge.manager;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.LinkedInventoryMenu;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * 雙向綁定帳號跨線上／離線背包管理器。
 * 直接沿用 ResearchSyncManager (research-links.yml) 的雙向綁定資料表。
 */
public class LinkedInventoryManager implements Listener {

    public static final int TOTAL_PLAYER_SLOTS = 41;
    private static final LegacyComponentSerializer AMPERSAND = LegacyComponentSerializer.legacyAmpersand();

    private final SFUtilityBridge plugin;
    private final ResearchSyncManager researchSyncManager;
    private final File snapshotDir;
    private final LinkedInventoryRepository repository;

    /** key = targetUuid */
    private final Map<UUID, EditSession> sessionsByTarget = new ConcurrentHashMap<>();
    /** key = viewerUuid */
    private final Map<UUID, EditSession> sessionsByViewer = new ConcurrentHashMap<>();

    public static final class EditSession {
        private final UUID viewerUuid;
        private final UUID targetUuid;
        private final String targetName;
        private final LinkedInventoryMenu menu;
        private boolean onlineMode;
        private boolean aborted;
        private boolean modifiedOffline;
        private boolean pendingSync;

        public EditSession(UUID viewerUuid, UUID targetUuid, String targetName, LinkedInventoryMenu menu, boolean onlineMode) {
            this.viewerUuid = viewerUuid;
            this.targetUuid = targetUuid;
            this.targetName = targetName;
            this.menu = menu;
            this.onlineMode = onlineMode;
        }

        public UUID getViewerUuid() { return viewerUuid; }
        public UUID getTargetUuid() { return targetUuid; }
        public String getTargetName() { return targetName; }
        public LinkedInventoryMenu getMenu() { return menu; }
        public boolean isOnlineMode() { return onlineMode; }
        public void setOnlineMode(boolean onlineMode) { this.onlineMode = onlineMode; }
        public boolean isAborted() { return aborted; }
        public void setAborted(boolean aborted) { this.aborted = aborted; }
        public boolean isModifiedOffline() { return modifiedOffline; }
        public void setModifiedOffline(boolean modifiedOffline) { this.modifiedOffline = modifiedOffline; }
        public boolean isPendingSync() { return pendingSync; }
        public void setPendingSync(boolean pendingSync) { this.pendingSync = pendingSync; }
    }

    public LinkedInventoryManager(SFUtilityBridge plugin, ResearchSyncManager researchSyncManager) {
        this.plugin = plugin;
        this.researchSyncManager = researchSyncManager;
        this.snapshotDir = new File(plugin.getDataFolder(), "linked-inventories");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new LinkedInventoryRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        if ((this.repository == null || !this.repository.isReady()) && !snapshotDir.exists()) {
            snapshotDir.mkdirs();
        }
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("linked-inventory.enabled", true);
    }

    public boolean isOfflineEnabled() {
        return plugin.getConfig().getBoolean("linked-inventory.allow-offline", true);
    }

    public boolean isBlockedItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        return plugin.getConfig().getBoolean("linked-inventory.block-soulbound", true)
                && SlimefunUtils.isSoulbound(item);
    }

    /**
     * 開啟綁定對象的背包（自動判定線上即時同步或離線快照模式）。
     */
    public boolean openPartnerInventory(Player viewer) {
        if (!isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, viewer, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(viewer)) {
            BaseMenu.sendConfigMessage(plugin, viewer, "messages.soul-action-blocked", "&e靈魂出竅期間無法存取跨帳號背包，請先回魂！");
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkOpt = researchSyncManager.getLinkedAccount(viewer.getUniqueId());
        if (linkOpt.isEmpty()) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    viewer,
                    "messages.research-sync-not-linked",
                    "&c你尚未綁定任何同步帳號，請先透過配對碼完成雙向綁定。"
            );
            return false;
        }

        UUID targetUuid = linkOpt.get().partnerUuid();
        if (!researchSyncManager.areLinked(viewer.getUniqueId(), targetUuid)) {
            sendMsg(viewer, "&c綁定狀態異常，請解除綁定後重新配對。");
            return false;
        }

        if (sessionsByTarget.containsKey(targetUuid) || sessionsByViewer.containsKey(viewer.getUniqueId())) {
            sendMsg(viewer, "&e該背包目前正在存取中，請稍候再試。");
            return false;
        }

        // 避免 A 開 B 同時 B 又反開 A 造成雙向互鎖
        if (sessionsByTarget.containsKey(viewer.getUniqueId())) {
            sendMsg(viewer, "&e你的綁定帳號目前正在存取你的背包，請稍候再操作。");
            return false;
        }

        if (viewer.isDead()) {
            sendMsg(viewer, "&c你目前處於死亡狀態，無法存取綁定背包。");
            return false;
        }

        Player onlineTarget = Bukkit.getPlayer(targetUuid);
        String targetName = researchSyncManager.getPartnerName(viewer.getUniqueId());
        ItemStack[] contents;
        boolean onlineMode;

        if (onlineTarget != null && onlineTarget.isOnline()) {
            if (onlineTarget.isDead()) {
                sendMsg(viewer, "&c對方目前處於死亡狀態，無法存取背包。");
                return false;
            }
            // 先歸還游標物品並關閉對方可能開啟的箱子／合成台，確保所有物品都回到背包後再讀取
            returnCursorToViewer(onlineTarget);
            onlineTarget.closeInventory();
            contents = extractPlayerContents(onlineTarget.getInventory());
            onlineMode = true;
        } else {
            if (!isOfflineEnabled()) {
                sendMsg(viewer, "&c目前僅允許存取在線的綁定帳號背包。");
                return false;
            }
            YamlConfiguration offlineCfg = loadOfflineSnapshotConfig(targetUuid);
            if (offlineCfg == null) {
                sendMsg(viewer, "&e尚未建立 &f" + targetName + " &e的離線背包快取，請對方至少上線一次即可啟用離線存取。");
                return false;
            }
            if (offlineCfg.getBoolean("dead", false)) {
                sendMsg(viewer, "&c" + targetName + " &c上次離線時處於死亡狀態，請待對方上線並重生後再存取其背包。");
                return false;
            }
            contents = readSlotsFromConfig(offlineCfg);
            onlineMode = false;
        }

        LinkedInventoryMenu menu = new LinkedInventoryMenu(plugin, this, targetUuid, targetName, onlineMode);
        EditSession session = new EditSession(viewer.getUniqueId(), targetUuid, targetName, menu, onlineMode);

        sessionsByTarget.put(targetUuid, session);
        sessionsByViewer.put(viewer.getUniqueId(), session);

        menu.loadPlayerContents(contents);
        viewer.openInventory(menu.getInventory());

        // 若開窗被其他插件取消，立即釋放鎖定避免對方背包被永久鎖死
        if (!viewer.getOpenInventory().getTopInventory().equals(menu.getInventory())) {
            sessionsByTarget.remove(targetUuid, session);
            sessionsByViewer.remove(viewer.getUniqueId(), session);
            return false;
        }

        playSound(viewer, Sound.BLOCK_CHEST_OPEN, 1.0f);

        if (onlineMode && onlineTarget != null) {
            sendActionBar(onlineTarget, "&e[背包同步] &f" + viewer.getName() + " &7正在存取你的背包（暫時鎖定編輯）");
        }
        return true;
    }

    /**
     * 將介面中的 41 格物品同步回目標背包（線上）或離線快照檔（離線）。
     */
    public void syncFromGui(EditSession session) {
        if (session == null || session.isAborted()) {
            return;
        }
        session.setPendingSync(false);
        ItemStack[] updated = session.getMenu().extractPlayerContents();

        if (session.isOnlineMode()) {
            Player target = Bukkit.getPlayer(session.getTargetUuid());
            if (target != null && target.isOnline() && !target.isDead()) {
                applyPlayerContents(target.getInventory(), updated);
                target.updateInventory();
            } else if (target == null || !target.isDead()) {
                session.setOnlineMode(false);
                session.setModifiedOffline(true);
                saveOfflineSnapshot(session.getTargetUuid(), updated, true, false);
            }
        } else {
            session.setModifiedOffline(true);
            saveOfflineSnapshot(session.getTargetUuid(), updated, true, false);
        }
    }

    /**
     * 安全關閉指定玩家相關的所有進行中會話（解除綁定或伺服器關機時呼叫）。
     */
    public void forceCloseForPlayer(UUID uuid, String reason) {
        EditSession asViewer = sessionsByViewer.get(uuid);
        if (asViewer != null) {
            closeSessionCleanly(asViewer, reason);
        }
        EditSession asTarget = sessionsByTarget.get(uuid);
        if (asTarget != null) {
            closeSessionCleanly(asTarget, reason);
        }
    }

    private void closeSessionCleanly(EditSession session, String reason) {
        sessionsByTarget.remove(session.getTargetUuid(), session);
        sessionsByViewer.remove(session.getViewerUuid(), session);

        Player viewer = Bukkit.getPlayer(session.getViewerUuid());
        if (viewer != null && viewer.isOnline()) {
            returnCursorToViewer(viewer);
            syncFromGui(session);
            if (reason != null && !reason.isBlank()) {
                sendMsg(viewer, reason);
            }
            if (viewer.getOpenInventory().getTopInventory().equals(session.getMenu().getInventory())) {
                viewer.closeInventory();
            }
        } else {
            syncFromGui(session);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetInteract(PlayerInteractEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetInteractEntity(PlayerInteractEntityEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetBlockPlace(BlockPlaceEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetConsume(PlayerItemConsumeEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetProjectile(ProjectileLaunchEvent event) {
        if (event.getEntity().getShooter() instanceof Player player && isTargetLocked(player)) {
            event.setCancelled(true);
            sendLockedHint(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && isTargetLocked(player)) {
            event.setCancelled(true);
            sendLockedHint(player);
        }
    }

    /**
     * 供 /sfbridge reload 於重建資料庫連線前呼叫：僅保存並關閉進行中的跨帳號背包會話。
     */
    public void closeAllSessionsForReload() {
        for (EditSession session : new ArrayList<>(sessionsByTarget.values())) {
            closeSessionCleanly(session, "&e插件已重新載入，已自動保存並關閉跨帳號背包。");
        }
    }

    /**
     * 插件停用（onDisable）時務必呼叫，避免關機遺失物品。
     */
    public void shutdown() {
        for (EditSession session : new ArrayList<>(sessionsByTarget.values())) {
            closeSessionCleanly(session, "&e伺服器正在關閉，已自動保存並關閉跨帳號背包。");
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.isDead()) {
                saveOfflineSnapshot(online.getUniqueId(), extractPlayerContents(online.getInventory()), false);
            }
        }
    }

    public EditSession getSessionByViewer(UUID viewerUuid) {
        return sessionsByViewer.get(viewerUuid);
    }

    public EditSession getSessionByTarget(UUID targetUuid) {
        return sessionsByTarget.get(targetUuid);
    }

    // =========================================================================
    // 玩家進出與上下線無縫熱切換
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        researchSyncManager.updateKnownName(player);

        // 情況 1：玩家上線時，綁定帳號正開著他的離線背包
        EditSession active = sessionsByTarget.get(uuid);
        if (active != null && !active.isAborted()) {
            if (player.isDead()) {
                closeSessionCleanly(active, "&c[背包同步] &f" + player.getName() + " &c上線時處於死亡狀態，已保存並關閉離線背包。");
                return;
            }
            ItemStack[] latestFromGui = active.getMenu().extractPlayerContents();
            applyPlayerContents(player.getInventory(), latestFromGui);
            player.updateInventory();
            saveOfflineSnapshot(uuid, latestFromGui, false);

            active.setOnlineMode(true);
            active.setModifiedOffline(false);
            active.getMenu().updateStatusHeader(true);

            Player viewer = Bukkit.getPlayer(active.getViewerUuid());
            if (viewer != null && viewer.isOnline()) {
                sendMsg(viewer, "&a[背包同步] &f" + player.getName() + " &7已上線，已自動無縫切換為「線上即時同步」模式。");
            }
            sendActionBar(player, "&e[背包同步] &7綁定帳號正在存取你的背包，已同步最新物品");
            return;
        }

        // 若上線時處於死亡畫面，不覆蓋背包也不覆蓋離線快照
        if (player.isDead()) {
            return;
        }

        // 若未啟用功能或玩家未綁定雙向帳號，略過離線快照同步 DB 查詢，避免無謂阻塞主執行緒
        if (!isFeatureEnabled() || plugin.getAccountLinkManager() == null || !plugin.getAccountLinkManager().isLinked(uuid)) {
            return;
        }

        // 情況 2：離線期間曾被綁定帳號修改（dirty == true）-> 寫回背包並清除 dirty
        YamlConfiguration offlineCfg = loadOfflineSnapshotConfig(uuid);
        if (offlineCfg != null && offlineCfg.getBoolean("dirty", false)) {
            ItemStack[] snapshot = readSlotsFromConfig(offlineCfg);
            applyPlayerContents(player.getInventory(), snapshot);
            player.updateInventory();
            saveOfflineSnapshot(uuid, snapshot, false);
            sendMsg(player, "&a[背包同步] &7你離線期間綁定帳號曾存取你的背包，已自動同步最新物品。");
            return;
        }

        // 情況 3：非 dirty 狀態（初次上線或上次異常崩潰未觸發 Quit）-> 刷新離線快照
        saveOfflineSnapshot(uuid, extractPlayerContents(player.getInventory()), false);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // 若離線者正在瀏覽對象背包：先歸還游標物品並強制落盤
        EditSession asViewer = sessionsByViewer.remove(uuid);
        if (asViewer != null) {
            sessionsByTarget.remove(asViewer.getTargetUuid(), asViewer);
            returnCursorToViewer(player);
            syncFromGui(asViewer);
            Player target = Bukkit.getPlayer(asViewer.getTargetUuid());
            if (target != null && target.isOnline()) {
                sendActionBar(target, "&a[背包同步] &f" + player.getName() + " &7已結束存取你的背包");
            }
        }

        // 若離線者正被對象存取背包：先寫回最後狀態，再無縫切換為離線模式
        EditSession asTarget = sessionsByTarget.get(uuid);
        if (asTarget != null && !asTarget.isAborted()) {
            if (player.isDead()) {
                // 死亡時應已由 onPlayerDeathReconcile 結束會話；此處作為防禦保底，避免覆寫死後空快照
                asTarget.setAborted(true);
                sessionsByTarget.remove(uuid, asTarget);
                sessionsByViewer.remove(asTarget.getViewerUuid(), asTarget);
                Player viewer = Bukkit.getPlayer(asTarget.getViewerUuid());
                if (viewer != null && viewer.isOnline()
                        && viewer.getOpenInventory().getTopInventory().equals(asTarget.getMenu().getInventory())) {
                    returnCursorToViewer(viewer);
                    viewer.closeInventory();
                }
                return;
            }
            ItemStack[] latest = asTarget.getMenu().extractPlayerContents();
            applyPlayerContents(player.getInventory(), latest);
            saveOfflineSnapshot(uuid, latest, false, false);

            asTarget.setOnlineMode(false);
            asTarget.setModifiedOffline(false);
            asTarget.getMenu().updateStatusHeader(false);

            Player viewer = Bukkit.getPlayer(asTarget.getViewerUuid());
            if (viewer != null && viewer.isOnline()) {
                sendMsg(viewer, "&e[背包同步] &f" + player.getName() + " &7已離線，已自動無縫切換為「離線存取」模式。");
            }
            return;
        }

        // 一般登出：若未啟用功能或未綁定帳號，略過同步 DB 寫入；若已死亡則保留 onPlayerDeathSnapshot 寫入的 dead=true 快照
        if (!player.isDead() && isFeatureEnabled()
                && plugin.getAccountLinkManager() != null && plugin.getAccountLinkManager().isLinked(uuid)) {
            saveOfflineSnapshot(uuid, extractPlayerContents(player.getInventory()), false, false);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (!isFeatureEnabled() || plugin.getAccountLinkManager() == null || !plugin.getAccountLinkManager().isLinked(uuid)) {
            return;
        }
        // 延後 1 tick 以確保 Slimefun 靈魂綁定等重生還原邏輯完成後再刷新快照
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead()) {
                return;
            }
            YamlConfiguration offlineCfg = loadOfflineSnapshotConfig(uuid);
            if (offlineCfg != null && offlineCfg.getBoolean("dirty", false) && !offlineCfg.getBoolean("dead", false)) {
                ItemStack[] snapshot = readSlotsFromConfig(offlineCfg);
                applyPlayerContents(player.getInventory(), snapshot);
                player.updateInventory();
                saveOfflineSnapshot(uuid, snapshot, false, false);
                sendMsg(player, "&a[背包同步] &7你離線期間綁定帳號曾存取你的背包，已自動同步最新物品。");
                return;
            }
            saveOfflineSnapshot(uuid, extractPlayerContents(player.getInventory()), false, false);
        });
    }

    // =========================================================================
    // 死亡防 Dupe 與線上目標鎖定保護
    // =========================================================================

    /**
     * 在 LOWEST 階段於其他外掛讀取 drops 前完成同 Tick 編輯對帳，徹底消除 1-Tick 複製與吞物競態。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerDeathReconcile(PlayerDeathEvent event) {
        Player deadPlayer = event.getEntity();
        UUID deadUuid = deadPlayer.getUniqueId();

        // 情況 A：目標玩家在被編輯期間死亡
        EditSession asTarget = sessionsByTarget.remove(deadUuid);
        if (asTarget != null) {
            sessionsByViewer.remove(asTarget.getViewerUuid(), asTarget);
            boolean needReconcile = asTarget.isOnlineMode() && !asTarget.isAborted() && asTarget.isPendingSync();
            asTarget.setPendingSync(false);
            asTarget.setAborted(true);

            if (needReconcile) {
                ItemStack[] latestFromGui = asTarget.getMenu().extractPlayerContents();
                applyPlayerContents(deadPlayer.getInventory(), latestFromGui);
                if (!event.getKeepInventory()) {
                    rebuildDeathDrops(event, latestFromGui);
                }
            }

            Player viewer = Bukkit.getPlayer(asTarget.getViewerUuid());
            if (viewer != null && viewer.isOnline()) {
                returnCursorToViewer(viewer);
                sendMsg(viewer, "&c[背包同步] &f" + asTarget.getTargetName() + " &c已死亡，已立即同步並中止存取以防止物品異常。");
                if (viewer.getOpenInventory().getTopInventory().equals(asTarget.getMenu().getInventory())) {
                    viewer.closeInventory();
                }
            }
        }

        // 情況 B：操作者本身在開啟他人背包期間死亡
        EditSession asViewer = sessionsByViewer.remove(deadUuid);
        if (asViewer != null) {
            sessionsByTarget.remove(asViewer.getTargetUuid(), asViewer);
            if (!asViewer.isAborted()) {
                syncFromGui(asViewer);
                asViewer.setAborted(true);

                ItemStack cursor = deadPlayer.getItemOnCursor();
                if (cursor != null && !cursor.getType().isAir()) {
                    deadPlayer.setItemOnCursor(null);
                    if (event.getKeepInventory()) {
                        Map<Integer, ItemStack> overflow = deadPlayer.getInventory().addItem(cursor);
                        for (ItemStack drop : overflow.values()) {
                            deadPlayer.getWorld().dropItemNaturally(deadPlayer.getLocation(), drop);
                        }
                    } else if (!cursor.containsEnchantment(Enchantment.VANISHING_CURSE)) {
                        event.getDrops().add(cursor);
                    }
                }
            }
            if (deadPlayer.getOpenInventory().getTopInventory().equals(asViewer.getMenu().getInventory())) {
                deadPlayer.closeInventory();
            }
            Player target = Bukkit.getPlayer(asViewer.getTargetUuid());
            if (target != null && target.isOnline()) {
                sendActionBar(target, "&a[背包同步] &f" + deadPlayer.getName() + " &7已結束存取你的背包");
            }
        }
    }

    /**
     * 在 MONITOR 階段確認玩家確實死亡後，立即刷新離線快照並標記 dead=true，
     * 徹底杜絕「死亡畫面直接斷線 → 綁定帳號領取舊快照」的 100% 刷物漏洞。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeathSnapshot(PlayerDeathEvent event) {
        Player deadPlayer = event.getEntity();
        UUID deadUuid = deadPlayer.getUniqueId();
        ItemStack[] postDeathSnapshot = event.getKeepInventory()
                ? extractPlayerContents(deadPlayer.getInventory())
                : new ItemStack[TOTAL_PLAYER_SLOTS];
        saveOfflineSnapshot(deadUuid, postDeathSnapshot, false, true);
    }

    private void rebuildDeathDrops(PlayerDeathEvent event, ItemStack[] contents) {
        event.getDrops().clear();
        for (ItemStack item : contents) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (item.containsEnchantment(Enchantment.VANISHING_CURSE)) {
                continue;
            }
            event.getDrops().add(item.clone());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && isTargetLocked(player)) {
            event.setCancelled(true);
            sendLockedHint(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player && isTargetLocked(player)) {
            event.setCancelled(true);
            sendLockedHint(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetDropItem(PlayerDropItemEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetSwapHand(PlayerSwapHandItemsEvent event) {
        if (isTargetLocked(event.getPlayer())) {
            event.setCancelled(true);
            sendLockedHint(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTargetPickupItem(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isTargetLocked(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onMenuClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player viewer)) {
            return;
        }
        Inventory top = event.getInventory();
        if (!(top.getHolder() instanceof LinkedInventoryMenu)) {
            return;
        }

        EditSession session = sessionsByViewer.remove(viewer.getUniqueId());
        if (session == null) {
            return;
        }
        sessionsByTarget.remove(session.getTargetUuid(), session);

        if (!session.isAborted()) {
            syncFromGui(session);
            playSound(viewer, Sound.BLOCK_CHEST_CLOSE, 1.0f);

            if (session.isOnlineMode()) {
                Player target = Bukkit.getPlayer(session.getTargetUuid());
                if (target != null && target.isOnline()) {
                    sendActionBar(target, "&a[背包同步] &f" + viewer.getName() + " &7已關閉你的背包，恢復正常操作");
                }
            } else if (session.isModifiedOffline()) {
                sendMsg(viewer, "&a[背包同步] &7已保存對 &f" + session.getTargetName() + " &7的離線背包變更，對方下次上線時將自動套用。");
            }
        }
    }

    // =========================================================================
    // 物品轉換與快照 I/O
    // =========================================================================

    private boolean isTargetLocked(Player player) {
        EditSession session = sessionsByTarget.get(player.getUniqueId());
        return session != null && session.isOnlineMode() && !session.isAborted();
    }

    private void sendLockedHint(Player target) {
        sendActionBar(target, "&c[背包同步] 你的綁定帳號正在存取你的背包，請稍候再操作物品");
    }

    private void returnCursorToViewer(Player viewer) {
        ItemStack cursor = viewer.getItemOnCursor();
        if (cursor == null || cursor.getType().isAir()) {
            return;
        }
        viewer.setItemOnCursor(null);
        Map<Integer, ItemStack> overflow = viewer.getInventory().addItem(cursor);
        for (ItemStack drop : overflow.values()) {
            viewer.getWorld().dropItemNaturally(viewer.getLocation(), drop);
        }
    }

    public static ItemStack[] extractPlayerContents(PlayerInventory inv) {
        ItemStack[] out = new ItemStack[TOTAL_PLAYER_SLOTS];
        for (int i = 0; i < 36; i++) {
            out[i] = cloneOrNull(inv.getItem(i));
        }
        ItemStack[] armor = inv.getArmorContents();
        for (int i = 0; i < 4 && i < armor.length; i++) {
            out[36 + i] = cloneOrNull(armor[i]);
        }
        out[40] = cloneOrNull(inv.getItemInOffHand());
        return out;
    }

    public static void applyPlayerContents(PlayerInventory inv, ItemStack[] contents) {
        for (int i = 0; i < 36; i++) {
            inv.setItem(i, cloneOrNull(contents[i]));
        }
        ItemStack[] armor = new ItemStack[4];
        for (int i = 0; i < 4; i++) {
            armor[i] = cloneOrNull(contents[36 + i]);
        }
        inv.setArmorContents(armor);
        inv.setItemInOffHand(cloneOrNull(contents[40]));
    }

    private File getSnapshotFile(UUID uuid) {
        return new File(snapshotDir, uuid + ".yml");
    }

    private synchronized YamlConfiguration loadOfflineSnapshotConfig(UUID uuid) {
        if (repository != null && repository.isReady()) {
            Optional<LinkedInventoryRepository.SnapshotRecord> record = repository.findSync(uuid);
            if (record.isPresent()) {
                YamlConfiguration cfg = new YamlConfiguration();
                try {
                    cfg.loadFromString(record.get().payload());
                    cfg.set("dirty", record.get().dirty());
                    return cfg;
                } catch (Exception ex) {
                    plugin.getLogger().log(Level.WARNING, "解析資料庫離線背包快照失敗: " + uuid, ex);
                }
            }
            File legacy = getSnapshotFile(uuid);
            if (legacy.exists()) {
                YamlConfiguration legacyCfg = YamlConfiguration.loadConfiguration(legacy);
                boolean dirty = legacyCfg.getBoolean("dirty", false);
                repository.upsertSync(uuid, dirty, legacyCfg.saveToString(), System.currentTimeMillis());
                AbstractRepository.archiveMigratedFile(legacy, plugin.getLogger());
                return legacyCfg;
            }
            return null;
        }
        File file = getSnapshotFile(uuid);
        if (!file.exists()) {
            return null;
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    private synchronized ItemStack[] loadOfflineSnapshot(UUID uuid) {
        YamlConfiguration cfg = loadOfflineSnapshotConfig(uuid);
        return (cfg != null) ? readSlotsFromConfig(cfg) : null;
    }

    private ItemStack[] readSlotsFromConfig(YamlConfiguration config) {
        ItemStack[] items = new ItemStack[TOTAL_PLAYER_SLOTS];
        for (int i = 0; i < TOTAL_PLAYER_SLOTS; i++) {
            items[i] = cloneOrNull(config.getItemStack("slots." + i));
        }
        return items;
    }

    private synchronized void saveOfflineSnapshot(UUID uuid, ItemStack[] items, boolean dirty) {
        saveOfflineSnapshot(uuid, items, dirty, false);
    }

    private synchronized void saveOfflineSnapshot(UUID uuid, ItemStack[] items, boolean dirty, boolean dead) {
        long now = System.currentTimeMillis();
        YamlConfiguration config = new YamlConfiguration();
        config.set("uuid", uuid.toString());
        config.set("updated-at", now);
        config.set("dirty", dirty);
        config.set("dead", dead);
        for (int i = 0; i < TOTAL_PLAYER_SLOTS; i++) {
            config.set("slots." + i, cloneOrNull(items[i]));
        }
        if (repository != null && repository.isReady()) {
            try {
                repository.upsertSync(uuid, dirty, config.saveToString(), now);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.SEVERE, "無法儲存玩家離線背包快照至資料庫: " + uuid, ex);
            }
            return;
        }
        try {
            if (!snapshotDir.exists()) {
                snapshotDir.mkdirs();
            }
            config.save(getSnapshotFile(uuid));
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "無法儲存玩家離線背包快照: " + uuid, ex);
        }
    }

    private static ItemStack cloneOrNull(ItemStack item) {
        return (item == null || item.getType().isAir()) ? null : item.clone();
    }

    private void playSound(Player player, Sound sound, float pitch) {
        boolean soundsEnabled = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
        if (player != null && soundsEnabled) {
            player.playSound(player.getLocation(), sound, 0.8f, pitch);
        }
    }

    public static void sendMsg(Player player, String legacy) {
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', legacy));
    }

    public static void sendActionBar(Player player, String legacy) {
        player.sendActionBar(AMPERSAND.deserialize(legacy));
    }
}