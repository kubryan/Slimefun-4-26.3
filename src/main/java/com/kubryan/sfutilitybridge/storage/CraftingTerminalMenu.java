package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 合成終端介面（54 格，仿 Tom's Simple Storage Crafting Terminal）：
 * - 左側 5×5（25 格）：儲物網路物品瀏覽（支援分頁、搜尋、排序）
 * - 第 6 欄（5, 14, 23, 32, 41）：分隔玻璃
 * - 右側 3×3（6,7,8 / 15,16,17 / 24,25,26）：原版工作台合成格
 * - 槽位 33：清空合成格回網路；槽位 34：合成產物預覽（左鍵合成 1 次／Shift+左鍵合成 1 組，自動補料）
 * - 槽位 35：點擊模式切換（正常存取 vs 點選放入合成格，基岩版單點也能輕鬆擺放配方！）
 * - 槽位 42：一鍵從網路補料至合成格；槽位 43：網路狀態；槽位 44：領取數量切換
 * - 最底排（45..53）：翻頁、搜尋、排序、一鍵存入、清除搜尋
 */
public class CraftingTerminalMenu extends BaseMenu {

    private static final int[] STORAGE_SLOTS = {
            0, 1, 2, 3, 4,
            9, 10, 11, 12, 13,
            18, 19, 20, 21, 22,
            27, 28, 29, 30, 31,
            36, 37, 38, 39, 40
    };
    private static final int[] DIVIDER_SLOTS = {5, 14, 23, 32, 41};
    private static final int[] CRAFT_GRID_SLOTS = {
            6, 7, 8,
            15, 16, 17,
            24, 25, 26
    };

    private static final int SLOT_CLEAR_GRID = 33;
    private static final int SLOT_CRAFT_RESULT = 34;
    private static final int SLOT_CLICK_MODE = 35;
    private static final int SLOT_REFILL_GRID = 42;
    private static final int SLOT_INFO_REFRESH = 43;
    private static final int SLOT_WITHDRAW_MODE = 44;

    private static final int SLOT_PREV = 45;
    private static final int SLOT_SEARCH = 46;
    private static final int SLOT_SORT = 47;
    private static final int SLOT_DEPOSIT_MATCHING = 48;
    private static final int SLOT_DEPOSIT_BACKPACK = 49;
    private static final int SLOT_CLEAR_SEARCH = 50;
    private static final int SLOT_SWITCH_STORAGE = 51;
    private static final int SLOT_CATEGORY = 52;
    private static final int SLOT_NEXT = 53;
    private static final long NETWORK_RESCAN_TTL_MS = 1500L;
    private static final long DEBOUNCED_SYNC_TICKS = 10L;
    private static final long SORT_BUTTON_COOLDOWN_MS = 350L;

    private final StorageNetworkManager networkManager;
    private final Block connectorBlock;
    private final boolean wireless;
    private int page;
    private String searchQuery;

    /** 3×3 合成格實際物品狀態（僅存放真實已扣除的物品，關閉時全數歸還，防複製／防遺失） */
    private final ItemStack[] craftGrid = new ItemStack[9];
    /** 是否處於「點擊放入合成格」模式（方便基岩版或快速擺配方） */
    private boolean placeToGridMode = false;

    private StorageNetworkManager.StorageNetwork currentNetwork;
    private long lastNetworkScanMs = 0L;
    private List<StorageNetworkManager.AggregatedItem> currentItems = List.of();
    private Map<ItemStack, List<StorageEndpoint>> itemEndpointIndex = Map.of();
    private List<StorageItemKey> lockedOrderKeys = null;
    private int totalPages = 1;
    private boolean gridReturned = false;
    private BukkitTask pendingSyncTask = null;
    private boolean menuClosed = false;
    private long lastSortToggleMs = 0L;
    private final NumberFormat numberFormat = NumberFormat.getIntegerInstance(Locale.US);

    public CraftingTerminalMenu(
            SFUtilityBridge plugin,
            StorageNetworkManager networkManager,
            Player viewer,
            Block connectorBlock,
            boolean wireless,
            int page,
            String searchQuery
    ) {
        super(
                plugin,
                viewer,
                "gui.crafting-terminal-menu",
                wireless ? "&8&lSFU 終端 &7| &b&l無線合成終端" : "&8&lSFU 終端 &7| &6&l合成終端",
                54
        );
        this.networkManager = networkManager;
        this.connectorBlock = connectorBlock;
        this.wireless = wireless;
        this.page = Math.max(0, page);
        this.searchQuery = searchQuery == null ? "" : searchQuery.trim();
    }

    @Override
    public void open() {
        if (!networkManager.canAccessLocation(viewer, connectorBlock.getLocation())) {
            sendConfigMessage(plugin, viewer, "messages.storage-no-land-permission",
                    "&c你在此領地沒有容器存取權限。");
            return;
        }
        if (!networkManager.isConnectorAlive(connectorBlock)) {
            sendConfigMessage(plugin, viewer, "messages.storage-connector-lost",
                    "&c容器連接方塊已失效或所在區塊未加載，無法開啟終端。");
            return;
        }
        menuClosed = false;
        super.open();
    }

    @Override
    protected void setupItems() {
        renderFromCurrentNetwork(false);
    }

    private void renderFromCurrentNetwork(boolean forceRescanNetwork) {
        StorageNetworkManager.SortMode sortMode = networkManager.getSortMode(viewer);
        StorageNetworkManager.WithdrawMode withdrawMode = networkManager.getWithdrawMode(viewer);
        StorageNetworkManager.CategoryFilter activeCategory = networkManager.getCategoryFilter(viewer);

        boolean hasLockedOrder = lockedOrderKeys != null;
        StorageNetworkManager.CachedTerminalView view = networkManager.resolveTerminalView(
                connectorBlock,
                viewer,
                searchQuery,
                sortMode,
                activeCategory,
                hasLockedOrder,
                forceRescanNetwork,
                forceRescanNetwork
        );
        if (view == null) {
            cancelPendingSync();
            returnGridItemsSafely();
            viewer.closeInventory();
            sendConfigMessage(plugin, viewer, "messages.storage-connector-lost",
                    "&c容器連接方塊已失效或所在區塊未加載，終端已自動關閉。");
            return;
        }

        currentNetwork = view.network();
        lastNetworkScanMs = System.currentTimeMillis();
        Map<StorageNetworkManager.CategoryFilter, Integer> categoryCounts = view.categoryCounts();
        List<StorageNetworkManager.AggregatedItem> freshItems = view.filteredItems();
        itemEndpointIndex = view.itemEndpointIndex();

        if (!hasLockedOrder) {
            lockedOrderKeys = new ArrayList<>(freshItems.size());
            for (StorageNetworkManager.AggregatedItem item : freshItems) {
                lockedOrderKeys.add(item.resolvedKey());
            }
            currentItems = new ArrayList<>(freshItems);
        } else {
            currentItems = StorageNetworkManager.applyLockedDisplayOrderByKey(
                    lockedOrderKeys,
                    freshItems,
                    StorageNetworkManager.AggregatedItem::resolvedKey
            );
        }

        int pageSize = STORAGE_SLOTS.length;
        totalPages = Math.max(1, (int) Math.ceil(currentItems.size() / (double) pageSize));
        if (page >= totalPages) {
            page = totalPages - 1;
        }

        int start = page * pageSize;
        for (int offset = 0; offset < pageSize; offset++) {
            int slot = STORAGE_SLOTS[offset];
            int idx = start + offset;
            StorageNetworkManager.AggregatedItem entry = (idx < currentItems.size()) ? currentItems.get(idx) : null;
            if (entry == null) {
                inventory.setItem(slot, null);
                slotActions.remove(slot);
                continue;
            }
            renderSingleStorageSlot(slot, idx, entry, withdrawMode);
        }

        // 分隔線
        for (int divSlot : DIVIDER_SLOTS) {
            setControlButton(divSlot, "noop", Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        }

        renderCraftingPanel(withdrawMode);
        renderBottomBar(sortMode, activeCategory, categoryCounts);
    }

    private void renderSingleStorageSlot(
            int slot,
            int itemIndex,
            StorageNetworkManager.AggregatedItem entry,
            StorageNetworkManager.WithdrawMode withdrawMode
    ) {
        ItemStack display = entry.template().clone();
        display.setAmount((int) Math.min(64L, Math.max(1L, entry.totalAmount())));
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(colorizeItemText("&8&m────────────────────"));
            lore.add(colorizeItemText("&7庫存數量：&e&l" + numberFormat.format(entry.totalAmount())));
            if (placeToGridMode) {
                lore.add(colorizeItemText("&a▸ 點擊：&f放入 1 個至 3×3 合成格"));
            } else {
                lore.add(colorizeItemText("&e▸ 左鍵：&f領取 " + withdrawMode.getLabel() + " &8| &e右鍵：&f領取 1 個"));
                lore.add(colorizeItemText("&a▸ Shift+左鍵：&f放入 1 個至合成格"));
            }
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        inventory.setItem(slot, display);
        slotActions.put(slot, "item:" + itemIndex);
    }

    private void renderCraftingPanel(StorageNetworkManager.WithdrawMode withdrawMode) {
        // 3x3 合成格
        for (int i = 0; i < 9; i++) {
            int slot = CRAFT_GRID_SLOTS[i];
            ItemStack gridItem = craftGrid[i];
            if (gridItem != null && !gridItem.getType().isAir() && gridItem.getAmount() > 0) {
                ItemStack display = gridItem.clone();
                ItemMeta meta = display.getItemMeta();
                if (meta != null) {
                    List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                    lore.add(Component.empty());
                    lore.add(colorizeItemText("&7合成格 #" + (i + 1) + " &8(數量: " + gridItem.getAmount() + ")"));
                    lore.add(colorizeItemText("&e▸ 左鍵：&f退回 1 個至網路 &8| &e右鍵：&f退回整格"));
                    meta.lore(lore);
                    display.setItemMeta(meta);
                }
                inventory.setItem(slot, display);
            } else {
                setControlButton(slot, "grid:" + i, Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        "&7合成格 #" + (i + 1),
                        List.of("&8空槽位", "&7可切換「放入合成格模式」或 Shift+左鍵物品填入"));
            }
            slotActions.put(slot, "grid:" + i);
        }

        // 清空合成格
        setControlButton(SLOT_CLEAR_GRID, "clear_grid", Material.RED_DYE, "&c&l清空合成格",
                List.of("&7將 3×3 合成格內所有材料", "&7全數退回儲物網路", "", "&e▸ 點擊清空"));

        // 合成結果預覽
        ItemStack result = resolveCraftResult();
        if (result != null && !result.getType().isAir()) {
            ItemStack display = result.clone();
            ItemMeta meta = display.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(colorizeItemText("&8&m────────────────────"));
                lore.add(colorizeItemText("&a&l✔ 可合成原版配方"));
                lore.add(colorizeItemText("&e▸ 左鍵：&f合成 1 次（自動從網路補料）"));
                lore.add(colorizeItemText("&e▸ Shift+左鍵：&f連續合成最多 1 組"));
                meta.lore(lore);
                display.setItemMeta(meta);
            }
            inventory.setItem(SLOT_CRAFT_RESULT, display);
            slotActions.put(SLOT_CRAFT_RESULT, "craft_result");
        } else {
            setControlButton(SLOT_CRAFT_RESULT, "noop", Material.CRAFTING_TABLE, "&7尚無符合配方",
                    List.of("&7在上方 3×3 擺放原版配方即可合成", "&8（支援合成後自動從網路補料）"));
        }

        // 點擊模式切換（基岩版必備）
        if (placeToGridMode) {
            setControlButton(SLOT_CLICK_MODE, "toggle_click_mode", Material.LIME_CONCRETE,
                    "&a&l點選模式：放入合成格",
                    List.of(
                            "&7目前點擊左側網路物品或下方背包",
                            "&7都會直接放 1 個進 3×3 合成格",
                            "",
                            "&e▸ 點擊切回「正常存取模式」"
                    ));
        } else {
            setControlButton(SLOT_CLICK_MODE, "toggle_click_mode", Material.YELLOW_CONCRETE,
                    "&e&l點選模式：正常存取",
                    List.of(
                            "&7目前點擊左側網路物品為領取、",
                            "&7點擊下方背包為存入網路",
                            "&8（手機／基岩版可點此切換為「放入合成格」）",
                            "",
                            "&e▸ 點擊切換為「放入合成格模式」"
                    ));
        }

        // 自動補料
        setControlButton(SLOT_REFILL_GRID, "refill_grid", Material.CHEST, "&b&l從網路補滿合成格",
                List.of("&7依目前 3×3 擺放的配方材料", "&7嘗試從儲物網路各補 1 個進合成格", "", "&e▸ 點擊補料"));

        // 網路資訊
        int pct = currentNetwork.totalSlots() > 0
                ? (int) Math.round(currentNetwork.usedSlots() * 100.0 / currentNetwork.totalSlots())
                : 0;
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7連線方式：" + (wireless ? "&b無線合成終端" : "&a實體合成終端"));
        infoLore.add("&7連接容器：&f" + currentNetwork.containerCount() + " &7個");
        if (currentNetwork.bulkContainerCount() > 0 || currentNetwork.slimefunChestCount() > 0) {
            infoLore.add("&7黏液擴充：&e" + currentNetwork.bulkContainerCount() + " &7大容量桶 &8｜ &b"
                    + currentNetwork.slimefunChestCount() + " &7黏液多格箱");
        }
        infoLore.add("&7容量使用：&f" + currentNetwork.usedSlots() + " &7/ &f" + currentNetwork.totalSlots() + " &7格 (" + pct + "%)");
        infoLore.add("");
        infoLore.add("&e▸ 點擊重新掃描並刷新");
        setControlButton(SLOT_INFO_REFRESH, "refresh", Material.CLOCK, "&b&l儲物網路資訊", infoLore);

        // 領取模式
        setControlButton(SLOT_WITHDRAW_MODE, "withdraw_mode", Material.CHEST_MINECART, "&e&l左鍵領取數量",
                List.of(
                        "&7目前設定：&a" + withdrawMode.getLabel(),
                        "",
                        "&e▸ 點擊切換（1 組 / 1 個 / 半組）"
                ));
    }

    private void renderBottomBar(
            StorageNetworkManager.SortMode sortMode,
            StorageNetworkManager.CategoryFilter activeCategory,
            Map<StorageNetworkManager.CategoryFilter, Integer> categoryCounts
    ) {
        if (page > 0) {
            setControlButton(SLOT_PREV, "prev", Material.ARROW, "&e◀ 上一頁",
                    List.of("&7第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
        } else {
            setControlButton(SLOT_PREV, "noop", Material.GRAY_STAINED_GLASS_PANE, "&8◀ 已是第一頁", List.of());
        }

        setControlButton(SLOT_SEARCH, "search", Material.COMPASS, "&b&l搜尋物品",
                List.of(
                        searchQuery.isEmpty() ? "&7目前條件：&8無" : "&7目前條件：&b" + searchQuery,
                        "",
                        "&e▸ 點擊輸入搜尋關鍵字"
                ));

        setControlButton(SLOT_SORT, "sort", Material.HOPPER, "&a&l排序方式",
                List.of("&7目前：&f" + sortMode.getLabel(), "&8開啟期間鎖定格位不跳動", "", "&e▸ 點擊切換並重新排序"));

        setControlButton(SLOT_DEPOSIT_MATCHING, "deposit_matching", Material.LIME_SHULKER_BOX, "&a&l一鍵存入同類",
                List.of("&7將主背包中網路已有同類物品存入", "", "&e▸ 點擊存入"));

        setControlButton(SLOT_DEPOSIT_BACKPACK, "deposit_backpack", Material.ENDER_CHEST, "&6&l一鍵存入主背包",
                List.of("&7將主背包 27 格物品存入網路", "&8（自動保護快捷欄、裝備、背包、界伏盒與無線終端）", "", "&e▸ 點擊存入"));

        if (!searchQuery.isEmpty()) {
            setControlButton(SLOT_CLEAR_SEARCH, "clear_search", Material.BARRIER, "&c&l清除搜尋",
                    List.of("&7關鍵字：&f" + searchQuery, "", "&e▸ 點擊清除"));
        } else {
            setControlButton(SLOT_CLEAR_SEARCH, "noop", Material.GRAY_STAINED_GLASS_PANE, "&8無搜尋條件", List.of());
        }

        setControlButton(SLOT_SWITCH_STORAGE, "switch_storage", Material.BARREL, "&6&l切換大版面檢視",
                List.of("&7暫時切換至大版面純儲存檢視（含頂部分類頁籤）", "&8（會先將合成格材料退回網路）", "", "&e▸ 點擊切換"));

        List<String> catLore = new ArrayList<>();
        for (StorageNetworkManager.CategoryFilter filter : StorageNetworkManager.CategoryFilter.values()) {
            int count = categoryCounts.getOrDefault(filter, 0);
            catLore.add((filter == activeCategory ? "&a▶ " : "&7  ") + filter.getLabel() + " &8(" + count + ")");
        }
        catLore.add("");
        catLore.add("&e▸ 左鍵：&f切換下一個分類");
        catLore.add("&7▸ 右鍵：&f重置為全部物品");
        setControlButton(SLOT_CATEGORY, "cycle_category", activeCategory.getIcon(),
                "&d&l分類篩選：&f" + activeCategory.getLabel(), catLore);

        if (page + 1 < totalPages) {
            setControlButton(SLOT_NEXT, "next", Material.ARROW, "&e下一頁 ▶",
                    List.of("&7第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
        } else {
            setControlButton(SLOT_NEXT, "noop", Material.GRAY_STAINED_GLASS_PANE, "&8已是最後一頁 ▶", List.of());
        }
    }

    private void setControlButton(int slot, String action, Material material, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }

        if (!validateNetworkAlive(false)) {
            return;
        }

        if (action.startsWith("item:")) {
            ClickType click = event.getClick();
            if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT) {
                return;
            }
            int idx;
            try {
                idx = Integer.parseInt(action.substring(5));
            } catch (NumberFormatException ex) {
                return;
            }
            if (idx < 0 || idx >= currentItems.size()) {
                refresh();
                return;
            }
            StorageNetworkManager.AggregatedItem entry = currentItems.get(idx);
            if (entry == null) {
                refresh();
                return;
            }

            // 放入合成格模式 或 Shift+左鍵：從網路取出 1 個放進 3x3 合成格
            if (placeToGridMode || click == ClickType.SHIFT_LEFT) {
                int targetGridIdx = findFirstAvailableGridSlot(entry.template());
                if (targetGridIdx < 0) {
                    playErrorSound(viewer);
                    sendConfigMessage(plugin, viewer, "messages.storage-craft-grid-full",
                            "&e3×3 合成格已滿，請先清空或移除部分格子。");
                    return;
                }
                List<ItemStack> taken = networkManager.extractItemsByKey(
                        currentNetwork,
                        entry.resolvedKey(),
                        1,
                        itemEndpointIndex.get(entry.template())
                );
                if (taken.isEmpty()) {
                    playErrorSound(viewer);
                    refresh();
                    return;
                }
                if (!placeOneIntoGridSlot(targetGridIdx, taken.get(0))) {
                    returnStackToNetworkOrPlayer(taken.get(0));
                    playErrorSound(viewer);
                    refresh();
                    return;
                }
                playClickSound(viewer);
                // 原地更新該物品槽與右側合成面板，再排程防抖完整同步
                applyIncrementalStorageDeduction(idx, event.getRawSlot(), entry, 1);
                renderCraftingPanel(networkManager.getWithdrawMode(viewer));
                scheduleDebouncedSync();
                return;
            }

            // 一般領取至背包（先檢查剩餘容量，背包滿不丟地上）
            int maxStack = Math.max(1, entry.template().getMaxStackSize());
            int requested = resolveWithdrawAmount(click, maxStack);
            int availableSpace = StorageNetworkManager.computePlayerInventorySpace(viewer, entry.template());
            if (availableSpace <= 0) {
                playErrorSound(viewer);
                sendConfigMessage(plugin, viewer, "messages.storage-inventory-full",
                        "&c你的背包空間已滿，無法領取更多物品！");
                return;
            }
            int actualRequest = Math.min(requested, availableSpace);
            List<ItemStack> extracted = networkManager.extractItemsByKey(
                    currentNetwork,
                    entry.resolvedKey(),
                    actualRequest,
                    itemEndpointIndex.get(entry.template())
            );
            if (extracted.isEmpty()) {
                playErrorSound(viewer);
                refresh();
                return;
            }
            int totalExtracted = 0;
            int returnedToNetwork = 0;
            for (ItemStack stack : extracted) {
                totalExtracted += stack.getAmount();
                HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(stack);
                for (ItemStack leftover : overflow.values()) {
                    returnedToNetwork += leftover.getAmount();
                    returnStackToNetworkOrPlayer(leftover);
                }
            }
            playClickSound(viewer);
            int netWithdrawn = Math.max(0, totalExtracted - returnedToNetwork);
            if (netWithdrawn > 0 && totalExtracted == actualRequest && returnedToNetwork == 0) {
                applyIncrementalStorageDeduction(idx, event.getRawSlot(), entry, netWithdrawn);
                scheduleDebouncedSync();
            } else {
                refresh();
            }
            return;
        }

        if (action.startsWith("grid:")) {
            ClickType click = event.getClick();
            if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT) {
                return;
            }
            int gridIdx;
            try {
                gridIdx = Integer.parseInt(action.substring(5));
            } catch (NumberFormatException ex) {
                return;
            }
            if (gridIdx < 0 || gridIdx >= 9) {
                return;
            }
            ItemStack current = craftGrid[gridIdx];
            if (current == null || current.getType().isAir() || current.getAmount() <= 0) {
                return;
            }
            boolean removeAll = click == ClickType.RIGHT || click == ClickType.SHIFT_LEFT;
            if (removeAll || current.getAmount() <= 1) {
                craftGrid[gridIdx] = null;
                returnStackToNetworkOrPlayer(current);
            } else {
                ItemStack one = current.clone();
                one.setAmount(1);
                current.setAmount(current.getAmount() - 1);
                returnStackToNetworkOrPlayer(one);
            }
            playClickSound(viewer);
            refresh();
            return;
        }

        ClickType controlClick = event.getClick();
        if ("craft_result".equals(action)) {
            if (controlClick == ClickType.LEFT || controlClick == ClickType.RIGHT || controlClick == ClickType.SHIFT_LEFT) {
                handleCraftAction(controlClick == ClickType.SHIFT_LEFT);
            }
            return;
        }
        if ("cycle_category".equals(action)) {
            if (controlClick != ClickType.LEFT && controlClick != ClickType.RIGHT) {
                return;
            }
            if (controlClick == ClickType.RIGHT) {
                networkManager.setCategoryFilter(viewer, StorageNetworkManager.CategoryFilter.ALL);
            } else {
                networkManager.cycleCategoryFilter(viewer);
            }
            lockedOrderKeys = null;
            page = 0;
            playClickSound(viewer);
            refresh();
            return;
        }

        // 其餘控制列按鈕僅接受單純左鍵單擊，過濾雙擊、Q、F、數字鍵、中鍵與整理模組非左鍵誤觸
        if (controlClick != ClickType.LEFT) {
            return;
        }

        switch (action) {
            case "clear_grid" -> {
                clearGridToNetwork();
                playClickSound(viewer);
                refresh();
            }
            case "refill_grid" -> {
                int refilled = refillGridFromNetwork();
                if (refilled > 0) {
                    playSuccessSound(viewer);
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "toggle_click_mode" -> {
                placeToGridMode = !placeToGridMode;
                playToggleSound(viewer, placeToGridMode);
                refresh();
            }
            case "withdraw_mode" -> {
                networkManager.cycleWithdrawMode(viewer);
                playClickSound(viewer);
                refresh();
            }
            case "prev" -> {
                if (page > 0) {
                    page--;
                    playClickSound(viewer);
                    refresh();
                }
            }
            case "next" -> {
                if (page + 1 < totalPages) {
                    page++;
                    playClickSound(viewer);
                    refresh();
                }
            }
            case "sort" -> {
                long now = System.currentTimeMillis();
                if ((now - lastSortToggleMs) < SORT_BUTTON_COOLDOWN_MS) {
                    return;
                }
                lastSortToggleMs = now;
                networkManager.cycleSortMode(viewer);
                lockedOrderKeys = null;
                playClickSound(viewer);
                refresh();
            }
            case "deposit_matching" -> {
                int moved = networkManager.depositMatchingFromInventory(viewer, currentNetwork);
                if (moved > 0) {
                    playSuccessSound(viewer);
                    sendConfigMessage(plugin, viewer, "messages.storage-deposited-count",
                            "&a已存入 &e%count% &a個物品至儲物網路。",
                            s -> s.replace("%count%", String.valueOf(moved)));
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "deposit_backpack" -> {
                int moved = networkManager.depositBackpackToNetwork(viewer, currentNetwork);
                if (moved > 0) {
                    playSuccessSound(viewer);
                    sendConfigMessage(plugin, viewer, "messages.storage-deposited-count",
                            "&a已存入 &e%count% &a個物品至儲物網路。",
                            s -> s.replace("%count%", String.valueOf(moved)));
                } else {
                    playErrorSound(viewer);
                }
                refresh();
            }
            case "refresh" -> {
                lockedOrderKeys = null;
                playClickSound(viewer);
                cancelPendingSync();
                renderFromCurrentNetwork(true);
            }
            case "clear_search" -> {
                searchQuery = "";
                lockedOrderKeys = null;
                page = 0;
                playClickSound(viewer);
                refresh();
            }
            case "search" -> {
                returnGridItemsSafely();
                promptSearchInput();
            }
            case "switch_storage" -> {
                returnGridItemsSafely();
                playClickSound(viewer);
                new StorageTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, 0, searchQuery).open();
            }
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT && click != ClickType.SHIFT_LEFT) {
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || clicked.getAmount() <= 0) {
            return;
        }
        if (!validateNetworkAlive(false)) {
            return;
        }

        int slot = event.getSlot();
        // 放入合成格模式 或 右鍵：取 1 個放入 3x3 合成格
        if (placeToGridMode || click == ClickType.RIGHT) {
            int targetGridIdx = findFirstAvailableGridSlot(clicked);
            if (targetGridIdx < 0) {
                playErrorSound(viewer);
                sendConfigMessage(plugin, viewer, "messages.storage-craft-grid-full",
                        "&e3×3 合成格已滿，請先清空或移除部分格子。");
                return;
            }
            ItemStack one = clicked.clone();
            one.setAmount(1);
            if (!placeOneIntoGridSlot(targetGridIdx, one)) {
                playErrorSound(viewer);
                refresh();
                return;
            }
            if (clicked.getAmount() <= 1) {
                viewer.getInventory().setItem(slot, null);
            } else {
                clicked.setAmount(clicked.getAmount() - 1);
                viewer.getInventory().setItem(slot, clicked);
            }
            playClickSound(viewer);
            renderCraftingPanel(networkManager.getWithdrawMode(viewer));
            return;
        }

        // 正常模式左鍵：存入儲物網路
        int originalAmount = clicked.getAmount();
        StorageItemKey depositedKey = StorageItemKey.of(clicked);
        ItemStack leftover = networkManager.insertItem(currentNetwork, clicked);
        int leftoverAmount = (leftover == null) ? 0 : leftover.getAmount();
        int moved = originalAmount - leftoverAmount;
        if (moved > 0) {
            viewer.getInventory().setItem(slot, leftover);
            playClickSound(viewer);
            applyIncrementalDepositOrRefresh(depositedKey, moved);
        } else {
            playErrorSound(viewer);
            sendConfigMessage(plugin, viewer, "messages.storage-network-full",
                    "&c儲物網路空間已滿，無法繼續存入！");
        }
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        menuClosed = true;
        cancelPendingSync();
        returnGridItemsSafely();
    }

    private ItemStack resolveCraftResult() {
        boolean any = false;
        ItemStack[] matrix = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            ItemStack s = craftGrid[i];
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                // 遵守 Slimefun 規則：不可用於原版工作台的黏液物品不得觸發原版配方
                try {
                    SlimefunItem sf = SlimefunItem.getByItem(s);
                    if (sf != null && !sf.isUseableInWorkbench()) {
                        return null;
                    }
                } catch (Throwable ignored) {
                }
                matrix[i] = s.asOne();
                any = true;
            } else {
                matrix[i] = null;
            }
        }
        if (!any) {
            return null;
        }
        Recipe recipe = Bukkit.getCraftingRecipe(matrix, viewer.getWorld());
        if (recipe == null) {
            return null;
        }
        return recipe.getResult().clone();
    }

    private void handleCraftAction(boolean craftStack) {
        ItemStack firstResult = resolveCraftResult();
        if (firstResult == null || firstResult.getType().isAir()) {
            playErrorSound(viewer);
            return;
        }

        int resultUnitAmount = Math.max(1, firstResult.getAmount());
        int stackCraftCap = craftStack
                ? Math.max(1, firstResult.getMaxStackSize() / resultUnitAmount)
                : 1;

        int availableSpace = StorageNetworkManager.computePlayerInventorySpace(viewer, firstResult);
        int spaceCraftCap = availableSpace / resultUnitAmount;
        if (spaceCraftCap <= 0) {
            sendConfigMessage(plugin, viewer, "messages.storage-inventory-full",
                    "&c你的背包空間不足，無法容納合成產物！");
            playErrorSound(viewer);
            return;
        }

        int maxCrafts = Math.min(stackCraftCap, spaceCraftCap);
        boolean hasContainerRemainder = false;
        for (int i = 0; i < 9; i++) {
            ItemStack s = craftGrid[i];
            if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                Material rem = s.getType().getCraftingRemainingItem();
                if (rem != null && !rem.isAir()) {
                    hasContainerRemainder = true;
                    break;
                }
            }
        }

        int craftedCount = 0;
        try {
            if (craftStack && maxCrafts > 1 && !hasContainerRemainder) {
                craftedCount = executeFastBatchCraft(firstResult, maxCrafts);
            } else {
                craftedCount = executeSingleStepCraftLoop(firstResult, maxCrafts);
            }
        } catch (Throwable ex) {
            plugin.getLogger().warning("合成終端執行合成時發生異常: " + ex.getMessage());
        } finally {
            if (craftedCount > 0) {
                playSuccessSound(viewer);
            } else {
                playErrorSound(viewer);
            }
            refresh();
        }
    }

    /**
     * Shift+左鍵無殘留物配方之批次拉料合成：
     * 每種材料僅呼叫一次索引版 {@code extractItems}，取代原本最多 576 次逐格整網掃描與 64 次配方查詢。
     */
    private int executeFastBatchCraft(ItemStack firstResult, int maxCrafts) {
        ItemStack[] usedTemplates = new ItemStack[9];
        Map<ItemStack, Integer> perCraftRequired = new LinkedHashMap<>();
        Map<ItemStack, Integer> alreadyInGrid = new LinkedHashMap<>();

        for (int i = 0; i < 9; i++) {
            ItemStack slotItem = craftGrid[i];
            if (slotItem == null || slotItem.getType().isAir() || slotItem.getAmount() <= 0) {
                continue;
            }
            ItemStack key = slotItem.asOne();
            usedTemplates[i] = key;
            perCraftRequired.merge(key, 1, Integer::sum);
            alreadyInGrid.merge(key, slotItem.getAmount(), Integer::sum);
        }

        Map<ItemStack, Integer> extraNeeded = StorageNetworkManager.computeAdditionalNeededForBatchCraft(
                maxCrafts, perCraftRequired, alreadyInGrid);
        Map<ItemStack, List<ItemStack>> pooledStacks = new LinkedHashMap<>();
        Map<ItemStack, Integer> extractedCounts = new LinkedHashMap<>();

        for (Map.Entry<ItemStack, Integer> req : extraNeeded.entrySet()) {
            ItemStack key = req.getKey();
            int want = req.getValue();
            List<ItemStack> pulled = networkManager.extractItems(
                    currentNetwork, key, want, itemEndpointIndex.get(key));
            int pulledSum = 0;
            List<ItemStack> mutablePool = new ArrayList<>(pulled.size());
            for (ItemStack st : pulled) {
                if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                    mutablePool.add(st);
                    pulledSum += st.getAmount();
                }
            }
            pooledStacks.put(key, mutablePool);
            extractedCounts.put(key, pulledSum);
        }

        int actualCrafts = StorageNetworkManager.computeActualBatchCrafts(
                maxCrafts, perCraftRequired, alreadyInGrid, extractedCounts);
        if (actualCrafts <= 0) {
            for (List<ItemStack> pool : pooledStacks.values()) {
                for (ItemStack st : pool) {
                    returnStackToNetworkOrPlayer(st);
                }
            }
            return 0;
        }

        // 精準扣除每種材料 actualCrafts * perCraft 份（先扣 pool 再扣合成格，確保不均勻堆疊或部分缺料時仍 100% 物料守恆）
        for (Map.Entry<ItemStack, Integer> req : perCraftRequired.entrySet()) {
            ItemStack key = req.getKey();
            int remainingToConsume = actualCrafts * req.getValue();
            remainingToConsume -= consumeFromPool(pooledStacks.get(key), remainingToConsume);
            for (int i = 0; i < 9 && remainingToConsume > 0; i++) {
                if (!key.equals(usedTemplates[i])) continue;
                ItemStack slotItem = craftGrid[i];
                if (slotItem == null || slotItem.getType().isAir() || slotItem.getAmount() <= 0) continue;
                int take = Math.min(remainingToConsume, slotItem.getAmount());
                int left = slotItem.getAmount() - take;
                if (left <= 0) {
                    craftGrid[i] = null;
                } else {
                    slotItem.setAmount(left);
                }
                remainingToConsume -= take;
            }
        }

        // 合併發放合成產物（依最大堆疊切分，降低 addItem 次數）
        int totalResultAmount = actualCrafts * Math.max(1, firstResult.getAmount());
        int resultMaxStack = Math.max(1, firstResult.getMaxStackSize());
        while (totalResultAmount > 0) {
            int give = Math.min(resultMaxStack, totalResultAmount);
            ItemStack out = firstResult.clone();
            out.setAmount(give);
            HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(out);
            for (ItemStack leftover : overflow.values()) {
                returnStackToNetworkOrPlayer(leftover);
            }
            totalResultAmount -= give;
        }

        // 自動補回剛清空的合成格（先取 pool 餘料，不足再按種批次向網路補 1 次）
        Map<ItemStack, List<Integer>> slotsNeedingRefill = new LinkedHashMap<>();
        for (int i = 0; i < 9; i++) {
            if (craftGrid[i] == null && usedTemplates[i] != null) {
                ItemStack fromPool = takeOneFromPool(pooledStacks.get(usedTemplates[i]));
                if (fromPool != null) {
                    craftGrid[i] = fromPool;
                } else {
                    slotsNeedingRefill.computeIfAbsent(usedTemplates[i], k -> new ArrayList<>()).add(i);
                }
            }
        }
        for (Map.Entry<ItemStack, List<Integer>> e : slotsNeedingRefill.entrySet()) {
            ItemStack key = e.getKey();
            List<Integer> targetSlots = e.getValue();
            List<ItemStack> refilled = networkManager.extractItems(
                    currentNetwork, key, targetSlots.size(), itemEndpointIndex.get(key));
            List<ItemStack> refillPool = new ArrayList<>(refilled);
            for (int targetSlot : targetSlots) {
                ItemStack one = takeOneFromPool(refillPool);
                if (one == null) break;
                craftGrid[targetSlot] = one;
            }
            for (ItemStack rem : refillPool) {
                if (rem != null && !rem.getType().isAir() && rem.getAmount() > 0) {
                    returnStackToNetworkOrPlayer(rem);
                }
            }
        }

        // 任何尚未消耗的 pool 餘料安全退回網路，零吃物、零複製
        for (List<ItemStack> pool : pooledStacks.values()) {
            for (ItemStack rem : pool) {
                if (rem != null && !rem.getType().isAir() && rem.getAmount() > 0) {
                    returnStackToNetworkOrPlayer(rem);
                }
            }
        }

        return actualCrafts;
    }

    private static int consumeFromPool(List<ItemStack> pool, int amount) {
        if (pool == null || amount <= 0) return 0;
        int remaining = amount;
        int consumed = 0;
        for (int i = 0; i < pool.size() && remaining > 0; i++) {
            ItemStack st = pool.get(i);
            if (st == null || st.getType().isAir() || st.getAmount() <= 0) continue;
            int take = Math.min(remaining, st.getAmount());
            int left = st.getAmount() - take;
            if (left <= 0) {
                pool.set(i, null);
            } else {
                st.setAmount(left);
            }
            remaining -= take;
            consumed += take;
        }
        return consumed;
    }

    private static ItemStack takeOneFromPool(List<ItemStack> pool) {
        if (pool == null) return null;
        for (int i = 0; i < pool.size(); i++) {
            ItemStack st = pool.get(i);
            if (st == null || st.getType().isAir() || st.getAmount() <= 0) continue;
            ItemStack one = st.asOne();
            int left = st.getAmount() - 1;
            if (left <= 0) {
                pool.set(i, null);
            } else {
                st.setAmount(left);
            }
            return one;
        }
        return null;
    }

    private int executeSingleStepCraftLoop(ItemStack firstResult, int maxCrafts) {
        int craftedCount = 0;
        for (int attempt = 0; attempt < maxCrafts; attempt++) {
            ItemStack result = (attempt == 0) ? firstResult : resolveCraftResult();
            if (result == null || !result.isSimilar(firstResult)) {
                break;
            }

            // 合成前先確認背包可容納本次產物，背包滿時停止合成不丟地上
            int availableSpace = StorageNetworkManager.computePlayerInventorySpace(viewer, result);
            if (availableSpace < result.getAmount()) {
                if (craftedCount == 0) {
                    sendConfigMessage(plugin, viewer, "messages.storage-inventory-full",
                            "&c你的背包空間不足，無法容納合成產物！");
                }
                break;
            }

            // 記錄消耗前的配方範本，供合成後從網路自動補料
            ItemStack[] usedTemplates = new ItemStack[9];
            List<ItemStack> containerRemainders = new ArrayList<>();

            for (int i = 0; i < 9; i++) {
                ItemStack slotItem = craftGrid[i];
                if (slotItem == null || slotItem.getType().isAir() || slotItem.getAmount() <= 0) {
                    continue;
                }
                usedTemplates[i] = slotItem.asOne();
                Material remainingMat = slotItem.getType().getCraftingRemainingItem();
                if (remainingMat != null && !remainingMat.isAir()) {
                    containerRemainders.add(new ItemStack(remainingMat, 1));
                }

                if (slotItem.getAmount() <= 1) {
                    craftGrid[i] = null;
                } else {
                    slotItem.setAmount(slotItem.getAmount() - 1);
                }
            }

            // 給予合成產物（若有意外溢出先退回網路，避免遺失）
            HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(result);
            for (ItemStack leftover : overflow.values()) {
                returnStackToNetworkOrPlayer(leftover);
            }

            // 歸還容器殘餘物（例如空桶、空玻璃瓶）
            for (ItemStack rem : containerRemainders) {
                returnStackToNetworkOrPlayer(rem);
            }

            // 嘗試自動從儲物網路補料至剛清空的合成格（使用端點索引加速）
            for (int i = 0; i < 9; i++) {
                if (craftGrid[i] == null && usedTemplates[i] != null) {
                    List<ItemStack> refilled = networkManager.extractItems(
                            currentNetwork, usedTemplates[i], 1, itemEndpointIndex.get(usedTemplates[i]));
                    if (!refilled.isEmpty()) {
                        craftGrid[i] = refilled.get(0);
                    }
                }
            }
            craftedCount++;
        }
        return craftedCount;
    }

    private int findFirstAvailableGridSlot(ItemStack template) {
        // 優先找空位（符合擺放 3x3 配方習慣），若全滿則尋找可堆疊的相同槽位
        for (int i = 0; i < 9; i++) {
            if (craftGrid[i] == null || craftGrid[i].getType().isAir()) {
                return i;
            }
        }
        int maxStack = Math.max(1, template.getMaxStackSize());
        for (int i = 0; i < 9; i++) {
            ItemStack cur = craftGrid[i];
            if (cur != null && cur.isSimilar(template) && cur.getAmount() < maxStack) {
                return i;
            }
        }
        return -1;
    }

    private boolean placeOneIntoGridSlot(int gridIdx, ItemStack singleItem) {
        if (gridIdx < 0 || gridIdx >= 9 || singleItem == null || singleItem.getType().isAir()) {
            return false;
        }
        ItemStack cur = craftGrid[gridIdx];
        if (cur == null || cur.getType().isAir()) {
            ItemStack placed = singleItem.clone();
            placed.setAmount(1);
            craftGrid[gridIdx] = placed;
            return true;
        }
        if (cur.isSimilar(singleItem) && cur.getAmount() < cur.getMaxStackSize()) {
            cur.setAmount(cur.getAmount() + 1);
            return true;
        }
        return false;
    }

    private int refillGridFromNetwork() {
        int refilledTotal = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack cur = craftGrid[i];
            if (cur == null || cur.getType().isAir() || cur.getAmount() >= cur.getMaxStackSize()) {
                continue;
            }
            ItemStack key = cur.asOne();
            List<ItemStack> taken = networkManager.extractItems(currentNetwork, key, 1, itemEndpointIndex.get(key));
            if (!taken.isEmpty()) {
                cur.setAmount(cur.getAmount() + taken.get(0).getAmount());
                refilledTotal += taken.get(0).getAmount();
            }
        }
        return refilledTotal;
    }

    private void clearGridToNetwork() {
        for (int i = 0; i < 9; i++) {
            ItemStack cur = craftGrid[i];
            if (cur != null && !cur.getType().isAir() && cur.getAmount() > 0) {
                craftGrid[i] = null;
                returnStackToNetworkOrPlayer(cur);
            }
        }
    }

    private void returnGridItemsSafely() {
        if (gridReturned) {
            return;
        }
        gridReturned = true;
        boolean hasAny = false;
        for (int i = 0; i < 9; i++) {
            ItemStack cur = craftGrid[i];
            if (cur != null && !cur.getType().isAir() && cur.getAmount() > 0) {
                hasAny = true;
                break;
            }
        }
        if (!hasAny) {
            return;
        }
        StorageNetworkManager.StorageNetwork liveNet =
                (currentNetwork != null && networkManager.isConnectorAlive(connectorBlock)
                        && networkManager.areEndpointChunksLoaded(currentNetwork))
                        ? currentNetwork
                        : networkManager.scanNetwork(connectorBlock, viewer);
        for (int i = 0; i < 9; i++) {
            ItemStack cur = craftGrid[i];
            if (cur == null || cur.getType().isAir() || cur.getAmount() <= 0) {
                continue;
            }
            craftGrid[i] = null;
            if (liveNet != null) {
                ItemStack leftover = networkManager.insertItem(liveNet, cur);
                if (leftover != null) {
                    StorageNetworkManager.giveOrDrop(viewer, leftover);
                }
            } else {
                StorageNetworkManager.giveOrDrop(viewer, cur);
            }
        }
    }

    private void returnStackToNetworkOrPlayer(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return;
        }
        ItemStack leftover = (currentNetwork != null) ? networkManager.insertItem(currentNetwork, stack) : stack;
        if (leftover != null) {
            StorageNetworkManager.giveOrDrop(viewer, leftover);
        }
    }

    private int resolveWithdrawAmount(ClickType click, int maxStack) {
        if (click == ClickType.RIGHT) {
            return 1;
        }
        return switch (networkManager.getWithdrawMode(viewer)) {
            case ONE -> 1;
            case HALF -> Math.max(1, maxStack / 2);
            case STACK -> maxStack;
        };
    }

    private void applyIncrementalStorageDeduction(
            int idx,
            int clickedSlot,
            StorageNetworkManager.AggregatedItem entry,
            int deducted
    ) {
        long remainingAmount = entry.totalAmount() - deducted;
        if (remainingAmount > 0L) {
            StorageNetworkManager.AggregatedItem updated = entry.withAmount(remainingAmount);
            currentItems.set(idx, updated);
            renderSingleStorageSlot(clickedSlot, idx, updated, networkManager.getWithdrawMode(viewer));
        } else {
            currentItems.set(idx, null);
            inventory.setItem(clickedSlot, null);
            slotActions.remove(clickedSlot);
        }
    }

    private void applyIncrementalDepositOrRefresh(StorageItemKey depositedKey, int moved) {
        if (depositedKey == null) {
            refresh();
            return;
        }
        int pageSize = STORAGE_SLOTS.length;
        int start = page * pageSize;
        int end = start + pageSize;
        StorageNetworkManager.WithdrawMode withdrawMode = networkManager.getWithdrawMode(viewer);
        for (int i = 0; i < currentItems.size(); i++) {
            StorageNetworkManager.AggregatedItem entry = currentItems.get(i);
            if (entry != null && depositedKey.equals(entry.resolvedKey())) {
                StorageNetworkManager.AggregatedItem updated = entry.withAmount(entry.totalAmount() + moved);
                currentItems.set(i, updated);
                if (i >= start && i < end) {
                    renderSingleStorageSlot(STORAGE_SLOTS[i - start], i, updated, withdrawMode);
                }
                scheduleDebouncedSync();
                return;
            }
        }
        refresh();
    }

    private void scheduleDebouncedSync() {
        cancelPendingSync();
        if (menuClosed || !viewer.isOnline()) {
            return;
        }
        pendingSyncTask = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            pendingSyncTask = null;
            if (menuClosed || !viewer.isOnline()) {
                return;
            }
            if (viewer.getOpenInventory().getTopInventory().getHolder() != this) {
                return;
            }
            if (!validateNetworkAlive(false)) {
                return;
            }
            renderFromCurrentNetwork(false);
        }, DEBOUNCED_SYNC_TICKS);
    }

    private void cancelPendingSync() {
        if (pendingSyncTask != null) {
            pendingSyncTask.cancel();
            pendingSyncTask = null;
        }
    }

    private boolean validateNetworkAlive(boolean forceRescan) {
        if (!networkManager.canAccessLocation(viewer, connectorBlock.getLocation())) {
            cancelPendingSync();
            returnGridItemsSafely();
            viewer.closeInventory();
            sendConfigMessage(plugin, viewer, "messages.storage-no-land-permission",
                    "&c你已失去此領地的容器存取權限，終端已自動關閉。");
            return false;
        }
        if (!networkManager.isConnectorAlive(connectorBlock)) {
            cancelPendingSync();
            returnGridItemsSafely();
            viewer.closeInventory();
            sendConfigMessage(plugin, viewer, "messages.storage-connector-lost",
                    "&c容器連接方塊已失效或所在區塊未加載，終端已自動關閉。");
            return false;
        }
        long now = System.currentTimeMillis();
        if (forceRescan
                || currentNetwork == null
                || (now - lastNetworkScanMs) >= NETWORK_RESCAN_TTL_MS
                || !networkManager.areEndpointChunksLoaded(currentNetwork)) {
            currentNetwork = networkManager.resolveActiveNetworkForPlayer(connectorBlock, viewer, forceRescan);
            lastNetworkScanMs = now;
            if (currentNetwork == null) {
                cancelPendingSync();
                returnGridItemsSafely();
                viewer.closeInventory();
                sendConfigMessage(plugin, viewer, "messages.storage-connector-lost",
                        "&c容器連接方塊已失效或所在區塊未加載，終端已自動關閉。");
                return false;
            }
        }
        return true;
    }

    private void promptSearchInput() {
        cancelPendingSync();
        playClickSound(viewer);
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(viewer)) {
            viewer.closeInventory();
            bedrock.openStorageSearchInputForm(
                    viewer,
                    searchQuery,
                    input -> new CraftingTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, 0, input).open(),
                    () -> new CraftingTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, page, searchQuery).open()
            );
            return;
        }

        plugin.getChatInputManager().requestInput(
                viewer,
                "messages.storage-search-prompt",
                "&b請在聊天室輸入要搜尋的物品名稱（輸入 &eclear &b清除條件，輸入 &ccancel &b取消，%timeout% 秒後逾時）：",
                input -> {
                    String nextQuery = input.equalsIgnoreCase("clear") ? "" : input.trim();
                    new CraftingTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, 0, nextQuery).open();
                },
                () -> new CraftingTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, page, searchQuery).open()
        );
    }

    private void refresh() {
        cancelPendingSync();
        renderFromCurrentNetwork(false);
    }
}
