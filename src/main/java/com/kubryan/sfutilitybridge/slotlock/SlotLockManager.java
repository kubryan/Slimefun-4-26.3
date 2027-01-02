package com.kubryan.sfutilitybridge.slotlock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 快捷欄／副手防誤丟鎖定（Slot Lock Guard）管理器：
 * <ul>
 *     <li>10 格鎖定遮罩持久化於既有 {@code player_preferences}（零新資料表），與個人功能總控共用存檔。</li>
 *     <li>背包內（E 鍵無開箱）允許自由整理換位，僅攔截 Q / Ctrl+Q 與拖出窗外丟棄（含按 Esc 關閉背包時的游標回存保護）。</li>
 *     <li>開啟任何外部容器（箱子、熔爐、機器、村民交易、合成台等）時嚴格鎖死鎖定格位。</li>
 *     <li>不會干預死亡掉落（非防噴），且對所有 {@link BaseMenu} 自訂介面自動避讓。</li>
 * </ul>
 */
public final class SlotLockManager implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, Integer> fallbackMasks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> notifyCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> cursorPickedFromLockedBit = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> recentGuiDropAllowedTick = new ConcurrentHashMap<>();
    private volatile boolean enabled = true;
    private volatile long actionbarCooldownMs = 1000L;

    public SlotLockManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    @Override
    public String id() {
        return "slot-lock";
    }

    @Override
    public String displayName() {
        return "快捷欄防誤丟鎖定";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("slot-lock.enabled", true);
        this.actionbarCooldownMs = Math.max(200L, plugin.getConfig().getLong("slot-lock.actionbar-cooldown-ms", 1000L));
    }

    public void shutdown() {
        notifyCooldowns.clear();
        cursorPickedFromLockedBit.clear();
        recentGuiDropAllowedTick.clear();
    }

    public int getMask(@Nullable Player player) {
        return player == null ? 0 : getMask(player.getUniqueId());
    }

    public int getMask(@Nullable UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        PlayerPreferencesManager prefs = plugin.getPlayerPreferencesManager();
        if (prefs != null) {
            return SlotLockLogic.sanitizeMask(prefs.getInt(uuid, SlotLockLogic.PREF_INT_KEY, 0));
        }
        return SlotLockLogic.sanitizeMask(fallbackMasks.getOrDefault(uuid, 0));
    }

    public void setMask(@Nullable Player player, int mask) {
        if (player == null) {
            return;
        }
        int clean = SlotLockLogic.sanitizeMask(mask);
        PlayerPreferencesManager prefs = plugin.getPlayerPreferencesManager();
        if (prefs != null) {
            prefs.setInt(player, SlotLockLogic.PREF_INT_KEY, clean);
        } else {
            if (clean == 0) {
                fallbackMasks.remove(player.getUniqueId());
            } else {
                fallbackMasks.put(player.getUniqueId(), clean);
            }
        }
    }

    public boolean isBitLocked(@Nullable Player player, int bitIndex) {
        return SlotLockLogic.isBitLocked(getMask(player), bitIndex);
    }

    public boolean toggleBit(@Nullable Player player, int bitIndex) {
        if (player == null || bitIndex < 0 || bitIndex > SlotLockLogic.OFFHAND_BIT) {
            return false;
        }
        int nextMask = SlotLockLogic.toggleBit(getMask(player), bitIndex);
        setMask(player, nextMask);
        return SlotLockLogic.isBitLocked(nextMask, bitIndex);
    }

    public int clearAll(@Nullable Player player) {
        if (player == null) {
            return 0;
        }
        int count = SlotLockLogic.countLocked(getMask(player));
        if (count > 0) {
            setMask(player, SlotLockLogic.clearAll());
        }
        return count;
    }

    public int countLocked(@Nullable Player player) {
        return SlotLockLogic.countLocked(getMask(player));
    }

    /**
     * 開啟對應平台的鎖格設定介面（基岩版原生 SimpleForm / Java 版 27 格 GUI）。
     */
    public void openMenu(Player player) {
        if (!enabled) {
            player.sendMessage(BaseMenu.colorizeItemText("&e快捷欄防誤丟鎖定功能目前尚未啟用。"));
            return;
        }
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.openSlotLockForm(player)) {
            return;
        }
        new SlotLockMenu(plugin, this, player).open();
    }

    // ==================== 保護事件攔截 ====================

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Integer allowedTick = recentGuiDropAllowedTick.remove(uuid);
        boolean recentlyAllowed = allowedTick != null && Math.abs(Bukkit.getCurrentTick() - allowedTick) <= 1;

        int mask = getMask(player);
        int heldSlot = player.getInventory().getHeldItemSlot();
        if (SlotLockLogic.shouldBlockWorldDrop(mask, heldSlot, recentlyAllowed)) {
            event.setCancelled(true);
            notifyBlocked(player, "&c🔒 快捷欄 #" + (heldSlot + 1) + " 已鎖定，無法丟棄！&7（/sl 設定）");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!enabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }

        InventoryView view = event.getView();
        Inventory top = view.getTopInventory();
        // 插件自訂選單由 GUIListener 全權處理，不干擾選單操作
        if (top.getHolder(false) instanceof BaseMenu) {
            return;
        }

        int mask = getMask(player);
        UUID uuid = player.getUniqueId();
        boolean cursorFromLocked = cursorPickedFromLockedBit.containsKey(uuid);
        if (mask == 0 && !cursorFromLocked) {
            return;
        }

        boolean isExternal = SlotLockLogic.isExternalContainerType(top.getType().name());
        boolean clickedOutside = event.getSlotType() == InventoryType.SlotType.OUTSIDE || event.getRawSlot() == -999;
        Inventory clickedInv = event.getClickedInventory();
        boolean clickedInPlayerInv = clickedInv instanceof PlayerInventory;
        int clickedPlayerSlot = clickedInPlayerInv ? event.getSlot() : -1;
        ClickType clickType = event.getClick();
        int hotbarBtn = clickType == ClickType.NUMBER_KEY ? event.getHotbarButton() : -1;

        boolean doubleClickMatchesLocked = false;
        if (isExternal && clickType == ClickType.DOUBLE_CLICK && mask != 0) {
            doubleClickMatchesLocked = hasMatchingItemInLockedSlots(player, mask, event.getCursor(), event.getCurrentItem());
        }

        boolean block = SlotLockLogic.shouldBlockInventoryClick(
                isExternal,
                clickedInPlayerInv,
                clickedPlayerSlot,
                clickedOutside,
                clickType.name(),
                hotbarBtn,
                mask,
                cursorFromLocked,
                doubleClickMatchesLocked
        );

        if (block) {
            event.setCancelled(true);
            if (clickedOutside) {
                notifyBlocked(player, "&c🔒 此物品來自鎖定格位，無法拖出窗外丟棄！");
            } else if (isExternal) {
                notifyBlocked(player, "&c🔒 該格位已鎖定，開啟容器時禁止移出或交換！&7（/sl 設定）");
            } else {
                notifyBlocked(player, "&c🔒 該格位已鎖定，無法丟棄！&7（/sl 設定）");
            }
            return;
        }

        // 未被阻擋：處理自身背包的游標來源追蹤與非鎖格 GUI 丟棄放行標記
        if (clickType == ClickType.DROP || clickType == ClickType.CONTROL_DROP || clickedOutside) {
            recentGuiDropAllowedTick.put(uuid, Bukkit.getCurrentTick());
            if (clickedOutside) {
                cursorPickedFromLockedBit.remove(uuid);
            }
            return;
        }

        if (!isExternal) {
            updateOwnInventoryCursorTracking(player, clickedInPlayerInv, clickedPlayerSlot, event.getCursor(), event.getCurrentItem(), mask);
        } else {
            cursorPickedFromLockedBit.remove(uuid);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!enabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        InventoryView view = event.getView();
        Inventory top = view.getTopInventory();
        if (top.getHolder(false) instanceof BaseMenu) {
            return;
        }

        int mask = getMask(player);
        boolean isExternal = SlotLockLogic.isExternalContainerType(top.getType().name());
        if (mask == 0 || !isExternal) {
            // 自身背包拖曳後若游標即將清空，下一 tick 同步解除游標鎖格標記
            if (cursorPickedFromLockedBit.containsKey(player.getUniqueId())) {
                scheduleCursorStateSync(player);
            }
            return;
        }

        List<Integer> affectedPlayerSlots = new ArrayList<>();
        for (int rawSlot : event.getRawSlots()) {
            Inventory inv = view.getInventory(rawSlot);
            if (inv instanceof PlayerInventory) {
                affectedPlayerSlots.add(view.convertSlot(rawSlot));
            }
        }
        if (SlotLockLogic.shouldBlockInventoryDrag(true, affectedPlayerSlots, mask)) {
            event.setCancelled(true);
            notifyBlocked(player, "&c🔒 該格位已鎖定，開啟容器時禁止拖曳更動！&7（/sl 設定）");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Integer lockedBit = cursorPickedFromLockedBit.remove(uuid);
        if (lockedBit == null || !enabled) {
            return;
        }
        // 防止玩家在自身背包拿起鎖定格位物品後按 Esc 關閉視窗導致游標物品噴落地面
        ItemStack cursor = player.getItemOnCursor();
        if (!isNonEmpty(cursor)) {
            return;
        }
        ItemStack toReturn = cursor.clone();
        player.setItemOnCursor(null);
        int targetSlot = SlotLockLogic.toPlayerSlot(lockedBit);
        PlayerInventory inv = player.getInventory();
        if (targetSlot >= 0 && !isNonEmpty(inv.getItem(targetSlot))) {
            inv.setItem(targetSlot, toReturn);
        } else {
            Map<Integer, ItemStack> overflow = inv.addItem(toReturn);
            for (ItemStack leftover : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), leftover);
            }
        }
        notifyBlocked(player, "&e🔒 已將手持的鎖定格位物品自動放回背包，防止誤丟。");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        notifyCooldowns.remove(uuid);
        cursorPickedFromLockedBit.remove(uuid);
        recentGuiDropAllowedTick.remove(uuid);
    }

    // ==================== 內部輔助 ====================

    private void updateOwnInventoryCursorTracking(
            Player player,
            boolean clickedInPlayerInv,
            int clickedPlayerSlot,
            @Nullable ItemStack cursorBefore,
            @Nullable ItemStack clickedBefore,
            int mask
    ) {
        UUID uuid = player.getUniqueId();
        boolean hadCursor = isNonEmpty(cursorBefore);
        boolean clickedLocked = clickedInPlayerInv && SlotLockLogic.isPlayerSlotLocked(mask, clickedPlayerSlot);
        if (clickedLocked && isNonEmpty(clickedBefore)) {
            cursorPickedFromLockedBit.put(uuid, SlotLockLogic.toBitIndex(clickedPlayerSlot));
        } else if (hadCursor && !clickedLocked) {
            // 放入非鎖定格位後，於下一 tick 確認游標是否仍持有剩餘物品；若已空或換成非鎖格物品即解除標記
            scheduleCursorStateSync(player);
        } else if (!hadCursor && !clickedLocked) {
            cursorPickedFromLockedBit.remove(uuid);
        }
    }

    private void scheduleCursorStateSync(Player player) {
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                cursorPickedFromLockedBit.remove(uuid);
                return;
            }
            if (!isNonEmpty(player.getItemOnCursor())) {
                cursorPickedFromLockedBit.remove(uuid);
            }
        });
    }

    private static boolean hasMatchingItemInLockedSlots(
            Player player,
            int mask,
            @Nullable ItemStack cursor,
            @Nullable ItemStack currentItem
    ) {
        ItemStack reference = isNonEmpty(cursor) ? cursor : currentItem;
        if (!isNonEmpty(reference)) {
            return false;
        }
        PlayerInventory inv = player.getInventory();
        for (int bit = 0; bit <= SlotLockLogic.OFFHAND_BIT; bit++) {
            if (!SlotLockLogic.isBitLocked(mask, bit)) {
                continue;
            }
            int slot = SlotLockLogic.toPlayerSlot(bit);
            ItemStack slotItem = inv.getItem(slot);
            if (isNonEmpty(slotItem) && slotItem.isSimilar(reference)) {
                return true;
            }
        }
        return false;
    }

    private void notifyBlocked(Player player, String message) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = notifyCooldowns.get(uuid);
        if (last != null && now - last < actionbarCooldownMs) {
            return;
        }
        notifyCooldowns.put(uuid, now);
        player.sendActionBar(BaseMenu.colorizeItemText(message));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.6f);
    }

    private static boolean isNonEmpty(@Nullable ItemStack item) {
        return item != null && item.getType() != Material.AIR && item.getAmount() > 0;
    }
}
