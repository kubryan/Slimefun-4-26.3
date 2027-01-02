package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 雙向綁定帳號 54 格跨平台背包介面。
 */
public class LinkedInventoryMenu implements InventoryHolder {

    public static final int GUI_SIZE = 54;

    // 介面索引 -> 玩家背包索引對照（41 格）
    private static final int SLOT_STATUS = 0;
    private static final int SLOT_HELMET = 2;     // inv 39
    private static final int SLOT_CHEST = 3;      // inv 38
    private static final int SLOT_LEGS = 4;       // inv 37
    private static final int SLOT_BOOTS = 5;      // inv 36
    private static final int SLOT_OFFHAND = 7;    // inv 40
    private static final int SLOT_CLOSE = 8;

    private final JavaPlugin plugin;
    private final LinkedInventoryManager manager;
    private final UUID targetUuid;
    private final String targetName;
    private final Inventory inventory;

    public LinkedInventoryMenu(
            JavaPlugin plugin,
            LinkedInventoryManager manager,
            UUID targetUuid,
            String targetName,
            boolean onlineMode
    ) {
        this.plugin = plugin;
        this.manager = manager;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        Component title = BaseMenu.colorizeTitle(GuiTitleFormatter.format("&e&l綁定背包 &7· &f&l" + targetName));
        this.inventory = Bukkit.createInventory(this, GUI_SIZE, title);
        setupStaticFrame(onlineMode);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private void setupStaticFrame(boolean onlineMode) {
        updateStatusHeader(onlineMode);

        inventory.setItem(1, createPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE, "&b裝備欄 ➔", List.of("&7右側 4 格依序為頭/胸/腿/鞋")));
        inventory.setItem(6, createPane(Material.MAGENTA_STAINED_GLASS_PANE, "&d副手 ➔", List.of("&7右側為副手欄位")));
        inventory.setItem(SLOT_CLOSE, createItem(Material.BARRIER, "&c&l關閉並保存", List.of("&7點擊關閉介面並立即同步物品")));

        // 第 2 列分隔線與對應指示
        ItemStack darkGlass = createPane(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, darkGlass);
        }
        inventory.setItem(11, createPane(Material.CYAN_STAINED_GLASS_PANE, "&b▲ 頭盔欄", List.of("&7上方為對象頭盔")));
        inventory.setItem(12, createPane(Material.CYAN_STAINED_GLASS_PANE, "&b▲ 胸甲欄", List.of("&7上方為對象胸甲")));
        inventory.setItem(13, createPane(Material.CYAN_STAINED_GLASS_PANE, "&b▲ 護腿欄", List.of("&7上方為對象護腿")));
        inventory.setItem(14, createPane(Material.CYAN_STAINED_GLASS_PANE, "&b▲ 靴子欄", List.of("&7上方為對象靴子")));
        inventory.setItem(16, createPane(Material.PURPLE_STAINED_GLASS_PANE, "&d▲ 副手欄", List.of("&7上方為對象副手")));
    }

    public void updateStatusHeader(boolean onlineMode) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(targetUuid));
            meta.displayName(BaseMenu.colorizeItemText("&e&l" + targetName + " &7的背包"));
            meta.lore(List.of(
                    BaseMenu.colorizeItemText(onlineMode ? "&a● 狀態：線上即時同步" : "&6● 狀態：離線快取存取"),
                    BaseMenu.colorizeItemText(onlineMode
                            ? "&7所有異動將即時寫入對方背包"
                            : "&7變更將於對方下次上線時自動套用"),
                    BaseMenu.colorizeItemText("&8下方依序為主背包 (3 列) 與快捷欄 (底列)")
            ));
            head.setItemMeta(meta);
        }
        inventory.setItem(SLOT_STATUS, head);
    }

    public void loadPlayerContents(ItemStack[] contents) {
        // 裝備 & 副手
        inventory.setItem(SLOT_HELMET, cloneOrNull(contents[39]));
        inventory.setItem(SLOT_CHEST, cloneOrNull(contents[38]));
        inventory.setItem(SLOT_LEGS, cloneOrNull(contents[37]));
        inventory.setItem(SLOT_BOOTS, cloneOrNull(contents[36]));
        inventory.setItem(SLOT_OFFHAND, cloneOrNull(contents[40]));

        // 主背包 (player 9..35 -> gui 18..44)
        for (int i = 0; i < 27; i++) {
            inventory.setItem(18 + i, cloneOrNull(contents[9 + i]));
        }
        // 快捷欄 (player 0..8 -> gui 45..53)
        for (int i = 0; i < 9; i++) {
            inventory.setItem(45 + i, cloneOrNull(contents[i]));
        }
    }

    public ItemStack[] extractPlayerContents() {
        ItemStack[] out = new ItemStack[LinkedInventoryManager.TOTAL_PLAYER_SLOTS];
        // 快捷欄
        for (int i = 0; i < 9; i++) {
            out[i] = cloneOrNull(inventory.getItem(45 + i));
        }
        // 主背包
        for (int i = 0; i < 27; i++) {
            out[9 + i] = cloneOrNull(inventory.getItem(18 + i));
        }
        // 裝備 & 副手
        out[36] = cloneOrNull(inventory.getItem(SLOT_BOOTS));
        out[37] = cloneOrNull(inventory.getItem(SLOT_LEGS));
        out[38] = cloneOrNull(inventory.getItem(SLOT_CHEST));
        out[39] = cloneOrNull(inventory.getItem(SLOT_HELMET));
        out[40] = cloneOrNull(inventory.getItem(SLOT_OFFHAND));
        return out;
    }

    public static boolean isEditableTopSlot(int rawSlot) {
        if (rawSlot < 0 || rawSlot >= GUI_SIZE) return false;
        return rawSlot == SLOT_HELMET
                || rawSlot == SLOT_CHEST
                || rawSlot == SLOT_LEGS
                || rawSlot == SLOT_BOOTS
                || rawSlot == SLOT_OFFHAND
                || rawSlot >= 18;
    }

    /**
     * 獨立監聽器：處理所有 LinkedInventoryMenu 的點擊、拖曳、Shift 搬移與 Soulbound 防護。
     */
    public static class MenuListener implements Listener {

        private final JavaPlugin plugin;
        private final LinkedInventoryManager manager;

        public MenuListener(JavaPlugin plugin, LinkedInventoryManager manager) {
            this.plugin = plugin;
            this.manager = manager;
        }

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onInventoryClick(InventoryClickEvent event) {
            Inventory top = event.getView().getTopInventory();
            if (!(top.getHolder() instanceof LinkedInventoryMenu)) return;
            if (!(event.getWhoClicked() instanceof Player viewer)) return;

            LinkedInventoryManager.EditSession session = manager.getSessionByViewer(viewer.getUniqueId());
            if (session == null || session.isAborted()) {
                event.setCancelled(true);
                viewer.closeInventory();
                return;
            }

            // 禁止雙擊收集（避免拉取介面裝飾玻璃片或跨欄異常）
            if (event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                event.setCancelled(true);
                return;
            }

            int rawSlot = event.getRawSlot();
            boolean clickedTop = rawSlot >= 0 && rawSlot < GUI_SIZE;

            if (clickedTop) {
                if (!isEditableTopSlot(rawSlot)) {
                    event.setCancelled(true);
                    if (rawSlot == SLOT_CLOSE) {
                        viewer.closeInventory();
                    }
                    return;
                }

                // 同時阻擋「放入」與「取出」靈魂綁定物品
                ItemStack incoming = resolveIncomingItem(event, viewer);
                ItemStack outgoing = event.getCurrentItem();
                if (manager.isBlockedItem(incoming) || manager.isBlockedItem(outgoing)) {
                    event.setCancelled(true);
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    LinkedInventoryManager.sendMsg(viewer, "&c靈魂綁定物品無法透過綁定帳號背包轉移。");
                    return;
                }

                // 檢查裝備欄是否放入正確部位的裝備
                if (!isValidForTopSlot(rawSlot, incoming)) {
                    event.setCancelled(true);
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    LinkedInventoryManager.sendMsg(viewer, "&c此裝備欄位僅能放入對應部位的裝備。");
                    return;
                }
            } else if (event.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                // 從下方（自己背包）Shift 點擊移入上方：自行搬移至 18..53，避免誤塞入裝備欄
                event.setCancelled(true);
                ItemStack moving = event.getCurrentItem();
                if (moving == null || moving.getType().isAir()) return;

                if (manager.isBlockedItem(moving)) {
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                    LinkedInventoryManager.sendMsg(viewer, "&c靈魂綁定物品無法轉移至綁定帳號背包。");
                    return;
                }

                ItemStack remaining = insertIntoMainSlots(top, moving.clone());
                event.setCurrentItem(remaining);
                manager.syncFromGui(session);
                return;
            }

            // 僅於異動上方（目標背包）欄位時標記待同步，並於下一 Tick 立即寫回目標背包／快照
            if (clickedTop) {
                session.setPendingSync(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!session.isAborted() && manager.getSessionByViewer(viewer.getUniqueId()) == session) {
                        manager.syncFromGui(session);
                    }
                });
            }
        }

        @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
        public void onInventoryDrag(InventoryDragEvent event) {
            Inventory top = event.getView().getTopInventory();
            if (!(top.getHolder() instanceof LinkedInventoryMenu)) return;
            if (!(event.getWhoClicked() instanceof Player viewer)) return;

            LinkedInventoryManager.EditSession session = manager.getSessionByViewer(viewer.getUniqueId());
            if (session == null || session.isAborted()) {
                event.setCancelled(true);
                return;
            }

            ItemStack dragged = event.getOldCursor();
            boolean touchesTopEditable = false;
            for (int rawSlot : event.getRawSlots()) {
                if (rawSlot < GUI_SIZE) {
                    if (!isEditableTopSlot(rawSlot)) {
                        event.setCancelled(true);
                        return;
                    }
                    if (!isValidForTopSlot(rawSlot, dragged)) {
                        event.setCancelled(true);
                        viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        LinkedInventoryManager.sendMsg(viewer, "&c此裝備欄位僅能放入對應部位的裝備。");
                        return;
                    }
                    touchesTopEditable = true;
                }
            }

            if (touchesTopEditable && manager.isBlockedItem(dragged)) {
                event.setCancelled(true);
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                LinkedInventoryManager.sendMsg(viewer, "&c靈魂綁定物品無法轉移至綁定帳號背包。");
                return;
            }

            if (touchesTopEditable) {
                session.setPendingSync(true);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!session.isAborted() && manager.getSessionByViewer(viewer.getUniqueId()) == session) {
                        manager.syncFromGui(session);
                    }
                });
            }
        }

        private ItemStack resolveIncomingItem(InventoryClickEvent event, Player viewer) {
            if (event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
                return viewer.getInventory().getItem(event.getHotbarButton());
            }
            if (event.getClick() == ClickType.SWAP_OFFHAND) {
                return viewer.getInventory().getItemInOffHand();
            }
            return event.getCursor();
        }

        private ItemStack insertIntoMainSlots(Inventory top, ItemStack item) {
            int maxStack = item.getMaxStackSize();

            // 先疊加到相同物品
            for (int slot = 18; slot < GUI_SIZE && item.getAmount() > 0; slot++) {
                ItemStack existing = top.getItem(slot);
                if (existing != null && existing.isSimilar(item) && existing.getAmount() < maxStack) {
                    int space = maxStack - existing.getAmount();
                    int toMove = Math.min(space, item.getAmount());
                    existing.setAmount(existing.getAmount() + toMove);
                    item.setAmount(item.getAmount() - toMove);
                }
            }

            // 再放入空格
            for (int slot = 18; slot < GUI_SIZE && item.getAmount() > 0; slot++) {
                ItemStack existing = top.getItem(slot);
                if (existing == null || existing.getType().isAir()) {
                    top.setItem(slot, item.clone());
                    item.setAmount(0);
                }
            }

            return item.getAmount() > 0 ? item : null;
        }
    }

    private static ItemStack createPane(Material mat, String name, List<String> lore) {
        return createItem(mat, name, lore);
    }

    private static ItemStack createItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            if (lore != null && !lore.isEmpty()) {
                meta.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    public static boolean isValidForTopSlot(int rawSlot, ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return true;
        }
        org.bukkit.inventory.EquipmentSlot equip = item.getType().getEquipmentSlot();
        return switch (rawSlot) {
            case SLOT_HELMET -> equip == org.bukkit.inventory.EquipmentSlot.HEAD;
            case SLOT_CHEST -> equip == org.bukkit.inventory.EquipmentSlot.CHEST;
            case SLOT_LEGS -> equip == org.bukkit.inventory.EquipmentSlot.LEGS;
            case SLOT_BOOTS -> equip == org.bukkit.inventory.EquipmentSlot.FEET;
            default -> true;
        };
    }

    private static ItemStack cloneOrNull(ItemStack item) {
        return (item == null || item.getType().isAir()) ? null : item.clone();
    }
}