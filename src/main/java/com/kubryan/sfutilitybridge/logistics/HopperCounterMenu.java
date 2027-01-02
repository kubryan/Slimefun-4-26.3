package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.logistics.HopperCounterData.TypeEntry;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 漏斗計數器統計 GUI（固定 6 排 54 格，與過濾設定同風格雙色分區排版，每 2 秒即時刷新）：
 * <ul>
 *     <li>第 1～3 排（0..26）：分種類統計區（依數量由多到少排列；超過 27 種時第 27 格自動合併顯示「其他 N 種共 M 個」）。</li>
 *     <li>第 4 排（27..35）：黑色玻璃片分隔排。</li>
 *     <li>第 5 排（36..44）：固定控制與指標區（37 啟動／暫停、39 歸零二次確認、41 累計總數、43 平均每小時產量）。</li>
 *     <li>第 6 排（45..53）：狀態列（49 已計時間與目前狀態，其餘淺灰玻璃片對稱收尾）。</li>
 * </ul>
 */
public final class HopperCounterMenu extends BaseMenu {

    private static final int SLOT_TOGGLE = 37;
    private static final int SLOT_RESET = 39;
    private static final int SLOT_TOTAL = 41;
    private static final int SLOT_RATE = 43;
    private static final int SLOT_STATUS = 49;
    private static final long RESET_CONFIRM_WINDOW_MS = 3000L;

    private final HopperCounterManager manager;
    private final Location hopperLocation;
    private final long expectedEpoch;

    private long resetConfirmUntilMs = 0L;
    private BukkitTask autoRefreshTask;

    public HopperCounterMenu(
            SFUtilityBridge plugin,
            HopperCounterManager manager,
            Player viewer,
            Block hopperBlock
    ) {
        super(
                plugin,
                viewer,
                "gui.hopper-counter-menu",
                "&8&lSFU 終端 &7| &6&l漏斗計數器統計",
                54
        );
        this.manager = manager;
        this.hopperLocation = hopperBlock.getLocation().clone();
        this.expectedEpoch = manager.getBlockEpoch(hopperBlock.getLocation());
    }

    @Override
    public void open() {
        super.open();
        startAutoRefresh();
    }

    @Override
    public void handleClose(InventoryCloseEvent event) {
        stopAutoRefresh();
    }

    private void startAutoRefresh() {
        stopAutoRefresh();
        this.autoRefreshTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!viewer.isOnline() || viewer.getOpenInventory().getTopInventory().getHolder() != this) {
                stopAutoRefresh();
                return;
            }
            if (resolveValidHopper() == null) {
                notifyBlockGoneAndClose();
                return;
            }
            refresh();
        }, 40L, 40L);
    }

    private void stopAutoRefresh() {
        if (autoRefreshTask != null) {
            autoRefreshTask.cancel();
            autoRefreshTask = null;
        }
    }

    @Override
    protected void setupItems() {
        Block block = resolveValidHopper();
        if (block == null) {
            notifyBlockGoneAndClose();
            return;
        }

        HopperCounterData data = manager.getOrEmptyForMenu(block);
        long now = System.currentTimeMillis();
        long elapsedMs = data.elapsedMs(now);
        boolean canControl = manager.canControlCounterQuiet(viewer, block);

        // 第 1～3 排（0..26）：跟隨個人主題內畫布
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack emptyCanvas = theme.createCanvasItem();
        for (int i = 0; i < HopperCounterData.GUI_TYPE_SLOTS; i++) {
            inventory.setItem(i, emptyCanvas);
        }
        renderTypeEntries(data, elapsedMs);

        // 第 4 排（27..35）：個人主題高對比分隔排
        ItemStack divider = theme.createTopDividerPane(Material.ORANGE_STAINED_GLASS_PANE);
        for (int i = 27; i <= 35; i++) {
            inventory.setItem(i, divider);
        }

        // 第 5～6 排背景：跟隨個人主題內畫布
        ItemStack spacer = theme.createCanvasItem();
        for (int i = 36; i <= 53; i++) {
            inventory.setItem(i, spacer);
        }

        // 第 5 排固定控制與指標區
        renderToggleButton(data, canControl);
        renderResetButton(data, canControl);
        renderTotalBadge(data);
        renderRateBadge(data, elapsedMs);

        // 第 6 排狀態列
        renderStatusBadge(data, elapsedMs);
    }

    private void renderTypeEntries(HopperCounterData data, long elapsedMs) {
        List<TypeEntry> sorted = data.sortedEntriesDescending();
        if (sorted.isEmpty() && data.overflowItemCount() <= 0L) {
            String hint = data.isActive()
                    ? "&7計數器已啟動，等待物品自動進入此漏斗..."
                    : "&7點擊下方「&a啟動計數&7」即可開始統計漏斗產量";
            inventory.setItem(13, buildIcon(
                    Material.PAPER,
                    "&7尚未統計到任何物品",
                    List.of(hint, "&8※ 僅統計撿取掉落物、主動吸入與上游推入"),
                    false
            ));
            return;
        }

        boolean needsMerge = sorted.size() > HopperCounterData.GUI_TYPE_SLOTS
                || data.overflowItemCount() > 0L
                || data.overflowTypeCount() > 0;

        int limit = needsMerge
                ? Math.min(sorted.size(), HopperCounterData.GUI_TYPE_SLOTS - 1)
                : Math.min(sorted.size(), HopperCounterData.GUI_TYPE_SLOTS);

        long total = Math.max(1L, data.totalCount());
        for (int i = 0; i < limit; i++) {
            TypeEntry entry = sorted.get(i);
            inventory.setItem(i, buildTypeCard(entry, total, elapsedMs));
        }

        if (needsMerge) {
            int mergedTypes = Math.max(0, sorted.size() - limit) + data.overflowTypeCount();
            long mergedItems = data.overflowItemCount();
            for (int i = limit; i < sorted.size(); i++) {
                mergedItems += sorted.get(i).count();
            }
            double pct = (mergedItems * 100.0D) / total;
            inventory.setItem(HopperCounterData.GUI_TYPE_SLOTS - 1, buildIcon(
                    Material.CHEST,
                    "&e&l其他 " + mergedTypes + " 種共 " + HopperCounterData.formatCount(mergedItems) + " 個",
                    List.of(
                            "&7累計數量：&e" + HopperCounterData.formatCount(mergedItems) + " 個",
                            "&7佔總數比例：&b" + String.format(Locale.US, "%.1f%%", pct),
                            "&8（前 26 名依數量由多到少列於前方格位）"
                    ),
                    false
            ));
        }
    }

    private ItemStack buildTypeCard(TypeEntry entry, long total, long elapsedMs) {
        ItemStack icon = entry.sample();
        icon.setAmount((int) Math.max(1L, Math.min(64L, entry.count())));
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.hasLore() && meta.lore() != null
                    ? new ArrayList<>(meta.lore())
                    : new ArrayList<>();
            double pct = (entry.count() * 100.0D) / total;
            double itemRate = HopperCounterData.computeRatePerHour(entry.count(), elapsedMs);
            lore.add(Component.empty());
            lore.add(colorizeItemText("&7累計數量：&e" + HopperCounterData.formatCount(entry.count()) + " 個"));
            lore.add(colorizeItemText("&7佔總數比例：&b" + String.format(Locale.US, "%.1f%%", pct)));
            lore.add(colorizeItemText("&7平均產量：&a" + HopperCounterData.formatRatePerHour(itemRate)));
            meta.lore(lore);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private void renderToggleButton(HopperCounterData data, boolean canControl) {
        boolean active = data.isActive();
        Material mat = active ? Material.REDSTONE_TORCH : Material.LEVER;
        String title = active
                ? "&a&l計數中（點擊暫停）"
                : (data.isEverStarted() ? "&e&l已暫停（點擊繼續）" : "&7&l未啟動（點擊啟動）");

        List<String> lore = new ArrayList<>();
        if (active) {
            lore.add("&7目前狀態：&a● 正在累計進入此漏斗的物品");
            lore.add("&7暫停後再次啟動將接續累計時間與數量");
        } else if (data.isEverStarted()) {
            lore.add("&7目前狀態：&e⏸ 已暫停（暫停期間不計時間與數量）");
            lore.add("&7點擊後將從目前紀錄繼續累計");
        } else {
            lore.add("&7目前狀態：&7○ 尚未啟動計數");
            lore.add("&7啟動後開始統計撿取／吸入／推入的物品");
        }
        lore.add("");
        lore.add(canControl ? "&e▸ 左鍵點擊切換狀態" : "&c✘ 僅供查看（無領地建築權限或模式限制）");

        inventory.setItem(SLOT_TOGGLE, buildIcon(mat, title, lore, active));
        slotActions.put(SLOT_TOGGLE, "toggle_active");
    }

    private void renderResetButton(HopperCounterData data, boolean canControl) {
        boolean confirming = System.currentTimeMillis() < resetConfirmUntilMs;
        if (confirming) {
            inventory.setItem(SLOT_RESET, buildIcon(
                    Material.RED_CONCRETE,
                    "&c&l⚠ 確定歸零？再點一次",
                    List.of(
                            "&e請於 3 秒內再次左鍵點擊確認歸零",
                            "&7將清空總數、所有種類統計與已計時間"
                    ),
                    true
            ));
        } else {
            List<String> lore = new ArrayList<>();
            lore.add("&7清空總數、分種類與已計時間");
            lore.add("&8（需二次確認，避免手滑誤清）");
            if (!canControl) {
                lore.add("");
                lore.add("&c✘ 僅供查看（無領地建築權限或模式限制）");
            }
            inventory.setItem(SLOT_RESET, buildIcon(Material.BARRIER, "&c&l歸零重計", lore, false));
        }
        slotActions.put(SLOT_RESET, "reset_counter");
    }

    private void renderTotalBadge(HopperCounterData data) {
        inventory.setItem(SLOT_TOTAL, buildIcon(
                Material.HOPPER,
                "&6&l累計總數：&f" + HopperCounterData.formatCount(data.totalCount()) + " 個",
                List.of(
                        "&7已記錄物品種類：&e" + data.trackedTypeCount() + " 種",
                        "&8※ 玩家手動放入漏斗不計入統計"
                ),
                false
        ));
    }

    private void renderRateBadge(HopperCounterData data, long elapsedMs) {
        double rate = HopperCounterData.computeRatePerHour(data.totalCount(), elapsedMs);
        inventory.setItem(SLOT_RATE, buildIcon(
                Material.CLOCK,
                "&b&l平均產量：&f" + HopperCounterData.formatRatePerHour(rate),
                List.of(
                        "&7計算方式：&f累計總數 ÷ 有效已計時間",
                        "&8（暫停期間不計入有效時間）",
                        "",
                        "&e▸ 左鍵點擊立即刷新數據"
                ),
                false
        ));
        slotActions.put(SLOT_RATE, "manual_refresh");
    }

    private void renderStatusBadge(HopperCounterData data, long elapsedMs) {
        String stateLabel = data.isActive()
                ? "&a● 計數中"
                : (data.isEverStarted() ? "&e⏸ 已暫停" : "&7○ 未啟動");

        inventory.setItem(SLOT_STATUS, buildIcon(
                Material.COMPASS,
                "&e&l已計時間：&f" + HopperCounterData.formatDuration(elapsedMs),
                List.of(
                        "&7計數狀態：" + stateLabel,
                        "&7資料位置：&8漏斗方塊 PDC（重啟自動保留）",
                        "&8※ 視窗開啟時每 2 秒自動更新"
                ),
                data.isActive()
        ));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        Block block = resolveValidHopper();
        if (block == null) {
            notifyBlockGoneAndClose();
            return;
        }

        if ("manual_refresh".equals(action)) {
            playClickSound(viewer);
            refresh();
            return;
        }

        if (!manager.canControlCounterWithNotice(viewer, block)) {
            playErrorSound(viewer);
            return;
        }

        if ("toggle_active".equals(action)) {
            resetConfirmUntilMs = 0L;
            boolean nowActive = manager.toggleCounter(block);
            playToggleSound(viewer, nowActive);
            viewer.sendActionBar(colorizeItemText(
                    nowActive ? "&a▶ 漏斗計數器已啟動！" : "&e⏸ 漏斗計數器已暫停（進度已保留）"
            ));
            refresh();
            return;
        }

        if ("reset_counter".equals(action)) {
            HopperCounterData data = manager.getOrEmptyForMenu(block);
            if (!data.isEverStarted() && data.totalCount() == 0L) {
                playClickSound(viewer);
                viewer.sendActionBar(colorizeItemText("&7計數器目前沒有任何統計資料。"));
                return;
            }
            long now = System.currentTimeMillis();
            if (now < resetConfirmUntilMs) {
                resetConfirmUntilMs = 0L;
                manager.resetCounter(block);
                playSuccessSound(viewer);
                viewer.sendActionBar(colorizeItemText("&a✔ 已歸零漏斗計數器資料。"));
                refresh();
                return;
            }
            resetConfirmUntilMs = now + RESET_CONFIRM_WINDOW_MS;
            playClickSound(viewer);
            refresh();

            final long expectedToken = resetConfirmUntilMs;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!viewer.isOnline()) {
                    return;
                }
                if (resetConfirmUntilMs == expectedToken
                        && viewer.getOpenInventory().getTopInventory().getHolder() == this) {
                    resetConfirmUntilMs = 0L;
                    refresh();
                }
            }, 62L);
        }
    }

    private Block resolveValidHopper() {
        if (hopperLocation.getWorld() == null) {
            return null;
        }
        if (!hopperLocation.getWorld().isChunkLoaded(hopperLocation.getBlockX() >> 4, hopperLocation.getBlockZ() >> 4)) {
            return null;
        }
        Block block = hopperLocation.getBlock();
        if (block.getType() != Material.HOPPER) {
            return null;
        }
        if (manager.getBlockEpoch(hopperLocation) != expectedEpoch) {
            return null;
        }
        return block;
    }

    private void notifyBlockGoneAndClose() {
        stopAutoRefresh();
        playErrorSound(viewer);
        BaseMenu.sendConfigMessage(plugin, viewer, "messages.hopper-counter-block-gone",
                "&c目標漏斗已消失或被拆除，已關閉計數器介面。");
        viewer.closeInventory();
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }

    private static ItemStack buildStaticPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static ItemStack buildIcon(Material material, String name, List<String> loreLines, boolean glint) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
