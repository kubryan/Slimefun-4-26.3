package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 儲存終端介面（54 格）：
 * - 第 1 排（0..8）：分類篩選頁籤（全部／原版方塊／Slimefun 物品／裝備工具／食物料理）
 * - 中間 4 排（9..44）：網路內彙整物品列表（支援分頁、分類、搜尋、排序）
 * - 最底排（45..53）：翻頁、搜尋（Java 聊天 / 基岩版表單）、排序、領取模式、一鍵存入、網路狀態
 * - 點擊下方玩家背包：直接存入儲物網路
 */
public class StorageTerminalMenu extends BaseMenu {

    private static final int ITEM_START_SLOT = 9;
    private static final int PAGE_SIZE = 36;
    private static final int[] TAB_SLOTS = {2, 3, 4, 5, 6};
    private static final int[] TAB_BORDER_SLOTS = {0, 1, 7, 8};
    private static final int SLOT_PREV = 45;
    private static final int SLOT_SEARCH = 46;
    private static final int SLOT_SORT = 47;
    private static final int SLOT_WITHDRAW_MODE = 48;
    private static final int SLOT_DEPOSIT_MATCHING = 49;
    private static final int SLOT_DEPOSIT_BACKPACK = 50;
    private static final int SLOT_INFO_REFRESH = 51;
    private static final int SLOT_CLEAR_SEARCH = 52;
    private static final int SLOT_NEXT = 53;
    private static final long NETWORK_RESCAN_TTL_MS = 1500L;
    private static final long DEBOUNCED_SYNC_TICKS = 10L;
    private static final long SORT_BUTTON_COOLDOWN_MS = 350L;

    private final StorageNetworkManager networkManager;
    private final Block connectorBlock;
    private final boolean wireless;
    private int page;
    private String searchQuery;

    private StorageNetworkManager.StorageNetwork currentNetwork;
    private long lastNetworkScanMs = 0L;
    private List<StorageNetworkManager.AggregatedItem> currentItems = List.of();
    private Map<ItemStack, List<StorageEndpoint>> itemEndpointIndex = Map.of();
    private List<StorageItemKey> lockedOrderKeys = null;
    private int totalPages = 1;
    private BukkitTask pendingSyncTask = null;
    private boolean menuClosed = false;
    private long lastSortToggleMs = 0L;
    private final NumberFormat numberFormat = NumberFormat.getIntegerInstance(Locale.US);

    public StorageTerminalMenu(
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
                "gui.storage-terminal-menu",
                wireless ? "&8&lSFU 終端 &7| &b&l無線儲存終端" : "&8&lSFU 終端 &7| &6&l儲存終端",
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

        // 開啟期間鎖定格位順序：以不可變 StorageItemKey 進行 O(N) 雜湊對應（免重複 clone ItemStack）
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

        renderCategoryTabs(activeCategory, categoryCounts);

        totalPages = Math.max(1, (int) Math.ceil(currentItems.size() / (double) PAGE_SIZE));
        if (page >= totalPages) {
            page = totalPages - 1;
        }

        int start = page * PAGE_SIZE;
        for (int offset = 0; offset < PAGE_SIZE; offset++) {
            int slot = ITEM_START_SLOT + offset;
            int idx = start + offset;
            StorageNetworkManager.AggregatedItem entry = (idx < currentItems.size()) ? currentItems.get(idx) : null;
            if (entry == null) {
                inventory.setItem(slot, null);
                slotActions.remove(slot);
                continue;
            }
            renderSingleItemSlot(slot, idx, entry, withdrawMode);
        }

        renderControlBar(sortMode, withdrawMode, activeCategory);
    }

    private void renderSingleItemSlot(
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
            lore.add(colorizeItemText("&e▸ 左鍵：&f領取 " + withdrawMode.getLabel() + " &8（可於下方切換）"));
            lore.add(colorizeItemText("&e▸ 右鍵：&f領取 1 個 &8| &eShift+左鍵：&f領取半組"));
            meta.lore(lore);
            display.setItemMeta(meta);
        }
        inventory.setItem(slot, display);
        slotActions.put(slot, "item:" + itemIndex);
    }

    private void renderCategoryTabs(
            StorageNetworkManager.CategoryFilter activeCategory,
            Map<StorageNetworkManager.CategoryFilter, Integer> counts
    ) {
        for (int borderSlot : TAB_BORDER_SLOTS) {
            setControlButton(borderSlot, "noop", Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        }

        StorageNetworkManager.CategoryFilter[] filters = StorageNetworkManager.CategoryFilter.values();
        for (int i = 0; i < filters.length && i < TAB_SLOTS.length; i++) {
            StorageNetworkManager.CategoryFilter filter = filters[i];
            int slot = TAB_SLOTS[i];
            int count = counts.getOrDefault(filter, 0);
            boolean selected = (filter == activeCategory);

            String title = selected
                    ? "&a&l▶ " + filter.getLabel() + " &7(" + count + ")"
                    : "&f" + filter.getLabel() + " &7(" + count + ")";
            List<String> lore = List.of(
                    "&7" + filter.getDescription(),
                    "&7符合種類：&e" + count + " &7種",
                    "",
                    selected ? "&a✔ 目前篩選中" : "&e▸ 點擊切換至此分類"
            );

            ItemStack icon = new ItemStack(filter.getIcon());
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText(title));
                List<Component> compLore = new ArrayList<>(lore.size());
                for (String line : lore) {
                    compLore.add(colorizeItemText(line));
                }
                meta.lore(compLore);
                if (selected) {
                    meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                    meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                }
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                icon.setItemMeta(meta);
            }
            inventory.setItem(slot, icon);
            slotActions.put(slot, "category:" + filter.name());
        }
    }

    private void renderControlBar(
            StorageNetworkManager.SortMode sortMode,
            StorageNetworkManager.WithdrawMode withdrawMode,
            StorageNetworkManager.CategoryFilter activeCategory
    ) {
        // 上一頁
        if (page > 0) {
            setControlButton(SLOT_PREV, "prev", Material.ARROW, "&e◀ 上一頁",
                    List.of("&7目前第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
        } else {
            setControlButton(SLOT_PREV, "noop", Material.GRAY_STAINED_GLASS_PANE, "&8◀ 已是第一頁", List.of());
        }

        // 搜尋
        List<String> searchLore = new ArrayList<>();
        searchLore.add(searchQuery.isEmpty()
                ? "&7目前條件：&8無（顯示全部物品）"
                : "&7目前條件：&b" + searchQuery);
        searchLore.add("&7支援中文名稱、英文材質名與黏液科技 ID");
        searchLore.add("");
        searchLore.add("&e▸ 點擊輸入搜尋關鍵字");
        setControlButton(SLOT_SEARCH, "search", Material.COMPASS, "&b&l搜尋物品", searchLore);

        // 排序
        setControlButton(SLOT_SORT, "sort", Material.HOPPER, "&a&l排序方式",
                List.of(
                        "&7目前排序：&f" + sortMode.getLabel(),
                        "&8開啟期間自動鎖定格位不跳動，方便連續領取",
                        "",
                        "&e▸ 點擊切換並立即重新排序"
                ));

        // 領取模式（對基岩版單點超友善）
        setControlButton(SLOT_WITHDRAW_MODE, "withdraw_mode", Material.CHEST_MINECART, "&e&l左鍵領取數量",
                List.of(
                        "&7目前設定：&a" + withdrawMode.getLabel(),
                        "&7切換後，左鍵／手機點擊物品即領取對應數量",
                        "",
                        "&e▸ 點擊切換（1 組 / 1 個 / 半組）"
                ));

        // 一鍵存入同類
        setControlButton(SLOT_DEPOSIT_MATCHING, "deposit_matching", Material.LIME_SHULKER_BOX, "&a&l一鍵存入同類",
                List.of(
                        "&7將主背包（不含快捷欄）中",
                        "&7「網路內已有同類」的物品一次存入",
                        "",
                        "&e▸ 點擊立即存入"
                ));

        // 一鍵存入主背包
        setControlButton(SLOT_DEPOSIT_BACKPACK, "deposit_backpack", Material.ENDER_CHEST, "&6&l一鍵存入主背包",
                List.of(
                        "&7將主背包 27 格物品全數存入網路",
                        "&8（自動保護快捷欄、裝備、背包、界伏盒與無線終端）",
                        "",
                        "&e▸ 點擊存入全部主背包"
                ));

        // 網路資訊與重新整理
        int pct = currentNetwork.totalSlots() > 0
                ? (int) Math.round(currentNetwork.usedSlots() * 100.0 / currentNetwork.totalSlots())
                : 0;
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7連線方式：" + (wireless ? "&b無線遠端連線" : "&a實體終端連線"));
        infoLore.add("&7目前分類：&d" + activeCategory.getLabel());
        infoLore.add("&7連接容器：&f" + currentNetwork.containerCount() + " &7個");
        if (currentNetwork.bulkContainerCount() > 0 || currentNetwork.slimefunChestCount() > 0) {
            infoLore.add("&7黏液擴充：&e" + currentNetwork.bulkContainerCount() + " &7大容量桶 &8｜ &b"
                    + currentNetwork.slimefunChestCount() + " &7黏液多格箱");
        }
        infoLore.add("&7容量使用：&f" + currentNetwork.usedSlots() + " &7/ &f" + currentNetwork.totalSlots() + " &7格 (" + pct + "%)");
        long activeItemKinds = currentItems.stream().filter(java.util.Objects::nonNull).count();
        infoLore.add("&7符合種類：&e" + activeItemKinds + " &7種");
        infoLore.add("&8提示：點擊下方背包物品即可快速存入（優先回填同類大桶）");
        infoLore.add("");
        infoLore.add("&e▸ 點擊重新掃描並刷新");
        setControlButton(SLOT_INFO_REFRESH, "refresh", Material.CLOCK, "&b&l儲物網路資訊", infoLore);

        // 清除搜尋
        if (!searchQuery.isEmpty()) {
            setControlButton(SLOT_CLEAR_SEARCH, "clear_search", Material.BARRIER, "&c&l清除搜尋條件",
                    List.of("&7目前關鍵字：&f" + searchQuery, "", "&e▸ 點擊顯示全部物品"));
        } else {
            setControlButton(SLOT_CLEAR_SEARCH, "noop", Material.GRAY_STAINED_GLASS_PANE, "&8無搜尋條件", List.of());
        }

        // 下一頁
        if (page + 1 < totalPages) {
            setControlButton(SLOT_NEXT, "next", Material.ARROW, "&e下一頁 ▶",
                    List.of("&7目前第 &f" + (page + 1) + " &7/ &f" + totalPages + " &7頁"));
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

        // 每次操作前驗證連接方塊與領地權限（由共享快取承接，僅於手動刷新時強制重掃全網）
        if (!validateNetworkAlive(false)) {
            return;
        }

        if (action.startsWith("category:")) {
            if (event.getClick() != ClickType.LEFT) {
                return;
            }
            try {
                StorageNetworkManager.CategoryFilter next =
                        StorageNetworkManager.CategoryFilter.valueOf(action.substring("category:".length()));
                if (next != networkManager.getCategoryFilter(viewer)) {
                    networkManager.setCategoryFilter(viewer, next);
                    lockedOrderKeys = null;
                    page = 0;
                    playClickSound(viewer);
                    refresh();
                }
            } catch (IllegalArgumentException ignored) {
            }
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
            StorageItemKey key = entry.resolvedKey();
            List<ItemStack> extracted = networkManager.extractItemsByKey(
                    currentNetwork,
                    key,
                    actualRequest,
                    itemEndpointIndex.get(entry.template())
            );
            if (extracted.isEmpty()) {
                playErrorSound(viewer);
                refresh(false);
                return;
            }
            int totalExtracted = 0;
            int returnedToNetwork = 0;
            for (ItemStack stack : extracted) {
                totalExtracted += stack.getAmount();
                HashMap<Integer, ItemStack> overflow = viewer.getInventory().addItem(stack);
                for (ItemStack leftover : overflow.values()) {
                    ItemStack notReturned = networkManager.insertItem(currentNetwork, leftover);
                    int leftoverAmt = leftover.getAmount();
                    int notReturnedAmt = notReturned != null ? notReturned.getAmount() : 0;
                    returnedToNetwork += Math.max(0, leftoverAmt - notReturnedAmt);
                    if (notReturned != null) {
                        StorageNetworkManager.giveOrDrop(viewer, notReturned);
                    }
                }
            }
            playClickSound(viewer);
            int netWithdrawn = Math.max(0, totalExtracted - returnedToNetwork);
            if (netWithdrawn > 0 && totalExtracted == actualRequest && returnedToNetwork == 0) {
                // 熱路徑原地更新單格顯示＋防抖延遲同步，避免連續領取大量物品時每點一下重掃全網 128 箱
                long remainingAmount = entry.totalAmount() - netWithdrawn;
                int clickedSlot = event.getRawSlot();
                if (remainingAmount > 0L) {
                    StorageNetworkManager.AggregatedItem updated = entry.withAmount(remainingAmount);
                    currentItems.set(idx, updated);
                    renderSingleItemSlot(clickedSlot, idx, updated, networkManager.getWithdrawMode(viewer));
                } else {
                    currentItems.set(idx, null);
                    inventory.setItem(clickedSlot, null);
                    slotActions.remove(clickedSlot);
                }
                scheduleDebouncedSync();
            } else {
                refresh(false);
            }
            return;
        }

        // 控制列按鈕僅接受單純左鍵單擊，徹底過濾雙擊、Q、F、數字鍵、中鍵與整理模組非左鍵誤觸
        if (event.getClick() != ClickType.LEFT) {
            return;
        }

        switch (action) {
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
            case "withdraw_mode" -> {
                networkManager.cycleWithdrawMode(viewer);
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
                    sendConfigMessage(plugin, viewer, "messages.storage-deposit-none",
                            "&7主背包內沒有可存入的同類物品或儲物網路已滿。");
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
                    sendConfigMessage(plugin, viewer, "messages.storage-deposit-none",
                            "&7主背包內沒有可存入的物品或儲物網路已滿。");
                }
                refresh();
            }
            case "refresh" -> {
                lockedOrderKeys = null;
                playClickSound(viewer);
                refresh(true);
            }
            case "clear_search" -> {
                searchQuery = "";
                lockedOrderKeys = null;
                page = 0;
                playClickSound(viewer);
                refresh();
            }
            case "search" -> promptSearchInput();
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
        if (click == ClickType.RIGHT && clicked.getAmount() > 1) {
            ItemStack one = clicked.clone();
            one.setAmount(1);
            StorageItemKey oneKey = StorageItemKey.of(one);
            ItemStack leftover = networkManager.insertItem(currentNetwork, one);
            if (leftover == null) {
                clicked.setAmount(clicked.getAmount() - 1);
                viewer.getInventory().setItem(slot, clicked);
                playClickSound(viewer);
                applyIncrementalDepositOrRefresh(oneKey, 1);
            } else {
                playErrorSound(viewer);
                sendConfigMessage(plugin, viewer, "messages.storage-network-full",
                        "&c儲物網路空間已滿，無法繼續存入！");
            }
            return;
        }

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
    }

    private void applyIncrementalDepositOrRefresh(StorageItemKey depositedKey, int moved) {
        if (depositedKey == null) {
            refresh(false);
            return;
        }
        int start = page * PAGE_SIZE;
        int end = start + PAGE_SIZE;
        StorageNetworkManager.WithdrawMode withdrawMode = networkManager.getWithdrawMode(viewer);
        for (int i = 0; i < currentItems.size(); i++) {
            StorageNetworkManager.AggregatedItem entry = currentItems.get(i);
            if (entry != null && depositedKey.equals(entry.resolvedKey())) {
                StorageNetworkManager.AggregatedItem updated = entry.withAmount(entry.totalAmount() + moved);
                currentItems.set(i, updated);
                if (i >= start && i < end) {
                    renderSingleItemSlot(ITEM_START_SLOT + (i - start), i, updated, withdrawMode);
                }
                scheduleDebouncedSync();
                return;
            }
        }
        refresh(false);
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

    private int resolveWithdrawAmount(ClickType click, int maxStack) {
        if (click == ClickType.RIGHT) {
            return 1;
        }
        if (click == ClickType.SHIFT_LEFT) {
            return Math.max(1, maxStack / 2);
        }
        return switch (networkManager.getWithdrawMode(viewer)) {
            case ONE -> 1;
            case HALF -> Math.max(1, maxStack / 2);
            case STACK -> maxStack;
        };
    }

    private boolean validateNetworkAlive(boolean forceRescan) {
        if (!networkManager.canAccessLocation(viewer, connectorBlock.getLocation())) {
            cancelPendingSync();
            viewer.closeInventory();
            sendConfigMessage(plugin, viewer, "messages.storage-no-land-permission",
                    "&c你已失去此領地的容器存取權限，終端已自動關閉。");
            return false;
        }
        if (!networkManager.isConnectorAlive(connectorBlock)) {
            cancelPendingSync();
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
                    input -> new StorageTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, 0, input).open(),
                    () -> new StorageTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, page, searchQuery).open()
            );
            return;
        }

        plugin.getChatInputManager().requestInput(
                viewer,
                "messages.storage-search-prompt",
                "&b請在聊天室輸入要搜尋的物品名稱（輸入 &eclear &b清除條件，輸入 &ccancel &b取消，%timeout% 秒後逾時）：",
                input -> {
                    String nextQuery = input.equalsIgnoreCase("clear") ? "" : input.trim();
                    new StorageTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, 0, nextQuery).open();
                },
                () -> new StorageTerminalMenu(plugin, networkManager, viewer, connectorBlock, wireless, page, searchQuery).open()
        );
    }

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean forceRescanNetwork) {
        cancelPendingSync();
        renderFromCurrentNetwork(forceRescanNetwork);
    }
}
