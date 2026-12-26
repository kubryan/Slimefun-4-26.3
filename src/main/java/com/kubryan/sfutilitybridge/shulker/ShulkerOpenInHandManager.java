package com.kubryan.sfutilitybridge.shulker;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cardboard.CardboardBoxPolicy;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 界伏盒免放置開啟系統：
 * <ul>
 *     <li>主手手持界伏盒右鍵空氣（含蹲下右鍵空氣與基岩備案指令 {@code /shulker}）開啟 27 格原版介面；右鍵方塊照原版放置、副手不觸發。</li>
 *     <li>開啟期間嚴格鎖定主手界伏盒格位（擋點擊、Shift、數字鍵、F 換副手、拖曳、Q 丟棄與滾輪切換），並禁止界伏盒巢狀放入（Slimefun 背包照常可放）。</li>
 *     <li>關閉、死亡（{@code EventPriority.LOWEST}，早於 TracesDeath 與掃地死亡標記）、斷線、傳送與關服皆原子寫回並清除會話，零複製、零吞物。</li>
 * </ul>
 */
public final class ShulkerOpenInHandManager implements BridgeModule, Listener, CommandExecutor {

    private static final int SHULKER_SIZE = 27;

    /** 專屬虛擬容器持有者，供其他監聽器識別避免干擾。 */
    public static final class ShulkerSessionHolder implements InventoryHolder {
        private final UUID ownerUuid;
        private Inventory inventory;

        ShulkerSessionHolder(UUID ownerUuid) {
            this.ownerUuid = ownerUuid;
        }

        public UUID ownerUuid() {
            return ownerUuid;
        }

        void bind(Inventory inv) {
            this.inventory = inv;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }
    }

    private record ShulkerSession(
            UUID playerUuid,
            int lockedHotbarSlot,
            Material shulkerMaterial,
            String sessionTag,
            Inventory inventory
    ) {
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final NamespacedKey sessionTagKey;
    private final Map<UUID, ShulkerSession> activeSessions = new ConcurrentHashMap<>();
    private volatile boolean enabled = true;

    public ShulkerOpenInHandManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_shulker_open_in_hand");
        this.sessionTagKey = new NamespacedKey(plugin, "sfu_shulker_session_tag");
        reload();
    }

    @Override
    public String id() {
        return "shulker-open-in-hand";
    }

    @Override
    public String displayName() {
        return "界伏盒免放置開啟";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("shulker-open-in-hand.enabled", true);
        if (!enabled) {
            flushAllSessions();
        }
    }

    public void shutdown() {
        flushAllSessions();
    }

    public boolean isEnabledFor(@Nullable Player player) {
        if (!enabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggle(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    public boolean hasOpenSession(@Nullable Player player) {
        return player != null && activeSessions.containsKey(player.getUniqueId());
    }

    // ==================== 純邏輯判定（可離線單元測試） ====================

    public static boolean isShulkerBoxMaterialName(@Nullable String materialName) {
        if (materialName == null || materialName.isBlank()) {
            return false;
        }
        String upper = materialName.trim().toUpperCase(Locale.ROOT);
        return upper.equals("SHULKER_BOX") || upper.endsWith("_SHULKER_BOX");
    }

    public static boolean isShulkerBox(@Nullable ItemStack stack) {
        return stack != null && !stack.getType().isAir() && isShulkerBoxMaterialName(stack.getType().name());
    }

    /**
     * 判定寫回時目標主手槽位物品是否仍為原本那顆界伏盒（材質相符且堆疊數為 1）。
     */
    public static boolean isValidWriteBackTarget(@Nullable String expectedMat, @Nullable String actualMat, int actualAmount) {
        return expectedMat != null
                && expectedMat.equals(actualMat)
                && isShulkerBoxMaterialName(actualMat)
                && actualAmount == 1;
    }

    // ==================== 開啟與寫回核心 ====================

    public boolean tryOpenMainHandShulker(Player player, boolean sendFeedback) {
        if (!enabled || player == null || !player.isOnline()) {
            return false;
        }
        if (player.getGameMode() == GameMode.ADVENTURE || player.getGameMode() == GameMode.SPECTATOR) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[界伏盒] 冒險／旁觀模式無法開啟手持界伏盒。"));
            }
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[界伏盒] 靈魂出竅期間無法開啟手持界伏盒！"));
            }
            return false;
        }
        if (!isEnabledFor(player)) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[界伏盒] 你已在個人總控面板關閉「界伏盒免放置開啟」。"));
            }
            return false;
        }
        if (activeSessions.containsKey(player.getUniqueId())) {
            return false;
        }

        int heldSlot = player.getInventory().getHeldItemSlot();
        ItemStack held = player.getInventory().getItem(heldSlot);
        if (!isShulkerBox(held) || held.getAmount() != 1) {
            if (sendFeedback) {
                player.sendMessage(BaseMenu.colorizeItemText("&e[界伏盒] 請在主手持有一顆單獨的界伏盒後再使用！"));
            }
            return false;
        }
        if (!(held.getItemMeta() instanceof BlockStateMeta bsm) || !(bsm.getBlockState() instanceof ShulkerBox shulkerState)) {
            return false;
        }

        Component title = (bsm.hasDisplayName() && bsm.displayName() != null)
                ? bsm.displayName()
                : Component.translatable(held.getType());

        ShulkerSessionHolder holder = new ShulkerSessionHolder(player.getUniqueId());
        Inventory gui = Bukkit.createInventory(holder, SHULKER_SIZE, title);
        holder.bind(gui);

        ItemStack[] contents = shulkerState.getInventory().getContents();
        for (int i = 0; i < Math.min(SHULKER_SIZE, contents.length); i++) {
            if (contents[i] != null && !contents[i].getType().isAir()) {
                gui.setItem(i, contents[i].clone());
            }
        }

        // 打上唯一暫存會話標籤，確保死亡寫回時只更新真正開啟的那一顆界伏盒，不誤覆寫其他同色界伏盒
        String sessionTag = UUID.randomUUID().toString();
        bsm.getPersistentDataContainer().set(sessionTagKey, PersistentDataType.STRING, sessionTag);
        held.setItemMeta(bsm);

        ShulkerSession session = new ShulkerSession(player.getUniqueId(), heldSlot, held.getType(), sessionTag, gui);
        activeSessions.put(player.getUniqueId(), session);
        player.playSound(player.getLocation(), Sound.BLOCK_SHULKER_BOX_OPEN, 0.7f, 1.0f);
        player.openInventory(gui);
        return true;
    }

    private void saveSession(Player player, boolean closeInventory, @Nullable List<ItemStack> deathDrops) {
        ShulkerSession session = activeSessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }

        ItemStack[] updatedContents = new ItemStack[SHULKER_SIZE];
        for (int i = 0; i < SHULKER_SIZE; i++) {
            ItemStack item = session.inventory().getItem(i);
            if (item != null && !item.getType().isAir() && !isShulkerBox(item)) {
                updatedContents[i] = item.clone();
            }
        }

        ItemStack held = player.getInventory().getItem(session.lockedHotbarSlot());
        boolean written = writeContentsIntoShulker(held, session.shulkerMaterial(), session.sessionTag(), sessionTagKey, updatedContents);

        // 若死亡事件已先建立 drops 清單且裡面持有不同複本，僅同步更新帶有相同 sessionTag 的那一顆界伏盒
        if (deathDrops != null) {
            for (int i = 0; i < deathDrops.size(); i++) {
                ItemStack drop = deathDrops.get(i);
                if (drop == held) {
                    if (written) {
                        break;
                    }
                    continue;
                }
                if (drop != null && hasMatchingSessionTag(drop, session.sessionTag(), sessionTagKey)) {
                    if (writeContentsIntoShulker(drop, session.shulkerMaterial(), session.sessionTag(), sessionTagKey, updatedContents)) {
                        written = true;
                        break;
                    }
                }
            }
        }

        // 防禦性兜底：若鎖定槽位異常遺失或被外力替換，將 GUI 內物品掉在腳下、絕不吞物
        if (!written) {
            for (ItemStack item : updatedContents) {
                if (item != null && !item.getType().isAir()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), item);
                }
            }
            player.sendMessage(BaseMenu.colorizeItemText("&e[界伏盒] 偵測到手持界伏盒狀態異常，已將箱內物品安全掉落至你腳下。"));
        }

        session.inventory().clear();
        if (closeInventory && player.getOpenInventory().getTopInventory().equals(session.inventory())) {
            player.closeInventory();
        }
        if (player.isOnline() && !player.isDead()) {
            player.playSound(player.getLocation(), Sound.BLOCK_SHULKER_BOX_CLOSE, 0.7f, 1.0f);
        }
    }

    private static boolean hasMatchingSessionTag(@Nullable ItemStack item, String expectedTag, NamespacedKey tagKey) {
        if (item == null || !item.hasItemMeta()) {
            return false;
        }
        String tag = item.getItemMeta().getPersistentDataContainer().get(tagKey, PersistentDataType.STRING);
        return expectedTag.equals(tag);
    }

    private static boolean writeContentsIntoShulker(
            @Nullable ItemStack target,
            Material expectedMaterial,
            String expectedTag,
            NamespacedKey tagKey,
            ItemStack[] contents
    ) {
        if (target == null || !isValidWriteBackTarget(expectedMaterial.name(), target.getType().name(), target.getAmount())) {
            return false;
        }
        if (!(target.getItemMeta() instanceof BlockStateMeta bsm) || !(bsm.getBlockState() instanceof ShulkerBox state)) {
            return false;
        }
        String actualTag = bsm.getPersistentDataContainer().get(tagKey, PersistentDataType.STRING);
        if (!expectedTag.equals(actualTag)) {
            return false;
        }
        state.getInventory().setContents(contents);
        bsm.setBlockState(state);
        bsm.getPersistentDataContainer().remove(tagKey);
        target.setItemMeta(bsm);
        return true;
    }

    private void flushAllSessions() {
        for (UUID uuid : List.copyOf(activeSessions.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                saveSession(player, true, null);
            } else {
                activeSessions.remove(uuid);
            }
        }
    }

    // ==================== /shulker 基岩備案指令 ====================

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e此指令僅供遊戲內玩家使用。"));
            return true;
        }
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e界伏盒免放置開啟功能目前已停用。"));
            return true;
        }
        tryOpenMainHandShulker(player, true);
        return true;
    }

    // ==================== 事件監聽與全向量防複製鎖定 ====================

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        // 只認右鍵空氣（含蹲下右鍵空氣作基岩備案）；右鍵方塊保留原版放置
        if (event.getAction() != Action.RIGHT_CLICK_AIR) {
            return;
        }
        Player player = event.getPlayer();
        if (!isEnabledFor(player)) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isShulkerBox(held)) {
            return;
        }
        if (tryOpenMainHandShulker(player, false)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        ShulkerSession session = activeSessions.get(player.getUniqueId());
        boolean isHandheldSession = session != null && top.equals(session.inventory());
        boolean isPlacedShulker = !isHandheldSession && top.getType() == InventoryType.SHULKER_BOX;

        if (!isHandheldSession && !isPlacedShulker) {
            return;
        }

        Inventory clicked = event.getClickedInventory();

        // 1. 手持模式：鎖定主手界伏盒槽位（點擊、數字鍵、換副手、雙擊收集）
        if (isHandheldSession) {
            int lockedSlot = session.lockedHotbarSlot();
            if (clicked != null && clicked.equals(player.getInventory()) && event.getSlot() == lockedSlot) {
                event.setCancelled(true);
                return;
            }
            if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() == lockedSlot) {
                event.setCancelled(true);
                return;
            }
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR && isBlockedInsideShulker(event.getCursor())) {
                event.setCancelled(true);
                return;
            }
        }

        // 2. 嚴格禁止把界伏盒、已打包紙箱、ME 儲存元件、野餐籃／維度之家等重型嵌套容器放入界伏盒（涵蓋手持與放置式界伏盒）
        ItemStack attemptedInsert = null;
        if (clicked != null && clicked.equals(top)) {
            if (isBlockedInsideShulker(event.getCursor())) {
                attemptedInsert = event.getCursor();
            } else if (event.getClick() == ClickType.NUMBER_KEY) {
                ItemStack hotbarItem = player.getInventory().getItem(event.getHotbarButton());
                if (isBlockedInsideShulker(hotbarItem)) {
                    attemptedInsert = hotbarItem;
                }
            } else if (event.getClick() == ClickType.SWAP_OFFHAND
                    && isBlockedInsideShulker(player.getInventory().getItemInOffHand())) {
                attemptedInsert = player.getInventory().getItemInOffHand();
            }
        } else if (clicked != null && clicked.equals(player.getInventory())) {
            if (event.isShiftClick() && isBlockedInsideShulker(event.getCurrentItem())) {
                attemptedInsert = event.getCurrentItem();
            }
        }

        if (attemptedInsert != null) {
            event.setCancelled(true);
            if (!isShulkerBox(attemptedInsert)) {
                player.sendActionBar(BaseMenu.colorizeItemText("&c🛡 防套娃保護：禁止將已打包紙箱、ME 儲存元件或攜帶式容器放入界伏盒！"));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 1.2f);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        ShulkerSession session = activeSessions.get(player.getUniqueId());
        boolean isHandheldSession = session != null && top.equals(session.inventory());
        boolean isPlacedShulker = !isHandheldSession && top.getType() == InventoryType.SHULKER_BOX;

        if (!isHandheldSession && !isPlacedShulker) {
            return;
        }

        boolean draggingBlocked = isBlockedInsideShulker(event.getOldCursor());
        for (int rawSlot : event.getRawSlots()) {
            if (draggingBlocked && rawSlot < SHULKER_SIZE) {
                event.setCancelled(true);
                if (!isShulkerBox(event.getOldCursor())) {
                    player.sendActionBar(BaseMenu.colorizeItemText("&c🛡 防套娃保護：禁止將已打包紙箱、ME 儲存元件或攜帶式容器放入界伏盒！"));
                }
                return;
            }
            if (isHandheldSession) {
                Inventory slotInv = event.getView().getInventory(rawSlot);
                if (slotInv != null && slotInv.equals(player.getInventory())
                        && event.getView().convertSlot(rawSlot) == session.lockedHotbarSlot()) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMoveIntoShulker(InventoryMoveItemEvent event) {
        if (event.getDestination().getType() == InventoryType.SHULKER_BOX
                && isBlockedInsideShulker(event.getItem())) {
            event.setCancelled(true);
        }
    }

    /**
     * 判斷物品是否禁止放入界伏盒（防套娃與防重型 NBT 爆表）：
     * 界伏盒本體、已打包紙箱（PDC + ID）、SlimeAEPlugin ME 儲存元件、DynaTech 野餐籃／維度之家與 FluffyMachines 攜帶容器。
     */
    private boolean isBlockedInsideShulker(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (isShulkerBox(item)) {
            return true;
        }
        var cardboard = plugin.getCardboardBoxModule();
        if (cardboard != null && cardboard.isPackedCardboardBox(item)) {
            return true;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            try {
                SlimefunItem sf = SlimefunItem.getByItem(item);
                if (sf != null) {
                    String addonName = sf.getAddon() != null ? sf.getAddon().getName() : null;
                    if (CardboardBoxPolicy.isBlockedInShulkerSlimefunItem(
                            sf.getId(), addonName, sf.getClass().getName())) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (activeSessions.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerSwapHands(PlayerSwapHandItemsEvent event) {
        if (activeSessions.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerItemHeld(PlayerItemHeldEvent event) {
        if (activeSessions.containsKey(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player && activeSessions.containsKey(player.getUniqueId())) {
            saveSession(player, false, null);
        }
    }

    /** 死亡時以最早優先級（LOWEST）先寫回並關閉，確保 TracesDeath 與掃地死亡標記拿到的是最新內容。 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (activeSessions.containsKey(player.getUniqueId())) {
            saveSession(player, true, event.getDrops());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (activeSessions.containsKey(event.getPlayer().getUniqueId())) {
            saveSession(event.getPlayer(), false, null);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (activeSessions.containsKey(event.getPlayer().getUniqueId())) {
            saveSession(event.getPlayer(), true, null);
        }
    }
}
