package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 區塊加載器燃料緩存區介面（36 格）：
 * - Slots 0–8：控制與狀態列（0 返回、4 燃料狀態卡、8 重新整理）
 * - Slots 9–35：27 格燃料緩存區（可自由存入與取出支援的原版燃料）
 * <p>
 * 運轉時間即將耗盡時將自動從緩存區補充 1 個燃料；破壞或爆炸移除加載器時，未消耗的燃料物品會完整掉落在地上。
 */
public class ChunkLoaderFuelBufferMenu extends BaseMenu {

    private static final int SLOT_BACK = 0;
    private static final int SLOT_STATUS = 4;
    private static final int SLOT_REFRESH = 8;
    private static final int BUFFER_START_SLOT = 9;

    private final ChunkLoaderManager manager;
    private final ChunkLoaderRecord record;

    public ChunkLoaderFuelBufferMenu(
            SFUtilityBridge plugin,
            ChunkLoaderManager manager,
            Player viewer,
            ChunkLoaderRecord record
    ) {
        super(
                plugin,
                viewer,
                "gui.chunk-loader-fuel-buffer",
                record.isAdvanced() ? "&8&lSFU 終端 &7| &d&l進階加載器 &7· &e&l燃料區" : "&8&lSFU 終端 &7| &b&l區塊加載器 &7· &e&l燃料區",
                36
        );
        this.manager = manager;
        this.record = record;
    }

    @Override
    protected void setupItems() {
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fMeta = filler.getItemMeta();
        if (fMeta != null) {
            fMeta.displayName(Component.text(" "));
            filler.setItemMeta(fMeta);
        }
        for (int i = 0; i < BUFFER_START_SLOT; i++) {
            inventory.setItem(i, filler);
        }

        // 0: 返回主管理介面
        setButton(
                SLOT_BACK,
                "back",
                Material.ARROW,
                "&e&l← 返回加載器管理",
                List.of("&7回到區塊加載器主設定頁面")
        );

        // 4: 燃料狀態卡
        double multiplier = manager.getBurnMultiplier(record.getRadius());
        double effectiveRemaining = multiplier > 0 ? (record.getFuelSeconds() / multiplier) : record.getFuelSeconds();
        ChunkLoaderManager.RuntimeState state = manager.getRuntimeState(record);
        setButton(
                SLOT_STATUS,
                "refresh",
                record.getFuelSeconds() > 0 ? Material.BLAZE_POWDER : Material.COAL,
                "&6&l燃料庫存：" + (record.getFuelSeconds() > 0
                        ? "&e" + ChunkLoaderManager.formatDuration(effectiveRemaining)
                        : "&c已耗盡"),
                List.of(
                        "&7目前狀態：" + state.getDisplay(),
                        "&7當前燃燒槽儲量：&f" + ChunkLoaderManager.formatDuration(record.getFuelSeconds())
                                + " &8（倍率 " + formatMult(multiplier) + "）",
                        "&7緩存區使用：&a" + record.getUsedFuelBufferSlots() + " &7/ &f" + ChunkLoaderRecord.FUEL_BUFFER_SIZE
                                + " 格 &8（共 " + record.getTotalFuelBufferItems() + " 個）",
                        "",
                        "&7▪ 時間快耗盡時會&a自動吃掉 1 個&7緩存燃料維持載入",
                        "&7▪ 破壞或爆炸移除加載器時，&b未消耗的燃料會完整掉出",
                        "",
                        "&a▸ 點擊下方背包燃料：&f左鍵整組放入 / 右鍵放入 1 個",
                        "&e▸ 點擊上方緩存燃料：&f左鍵整組取回 / 右鍵取回 1 個"
                )
        );

        // 8: 重新整理
        setButton(
                SLOT_REFRESH,
                "refresh",
                Material.CLOCK,
                "&f&l重新整理狀態",
                List.of("&7更新目前剩餘時間與緩存區顯示")
        );

        // 9–35: 27 格燃料緩存區
        for (int i = 0; i < ChunkLoaderRecord.FUEL_BUFFER_SIZE; i++) {
            ItemStack item = record.getFuelBufferItem(i);
            if (item != null && !item.getType().isAir() && item.getAmount() > 0) {
                inventory.setItem(BUFFER_START_SLOT + i, item.clone());
            } else {
                inventory.setItem(BUFFER_START_SLOT + i, null);
            }
        }
    }

    private void setButton(int slot, String action, Material material, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        if (!validateLoaderExists()) {
            return;
        }

        if (rawSlot >= BUFFER_START_SLOT && rawSlot < BUFFER_START_SLOT + ChunkLoaderRecord.FUEL_BUFFER_SIZE) {
            int bufferSlot = rawSlot - BUFFER_START_SLOT;
            ItemStack item = record.getFuelBufferItem(bufferSlot);
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
                return;
            }
            int want = (event.getClick() == ClickType.RIGHT) ? 1 : item.getAmount();
            int moved = manager.takeFuelFromBuffer(record, bufferSlot, viewer, want);
            if (moved > 0) {
                playClickSound(viewer);
            } else {
                playErrorSound(viewer);
                sendConfigMessage(plugin, viewer, "messages.chunk-loader-inventory-full",
                        "&c你的背包已滿，無法取回更多燃料！");
            }
            refresh();
            return;
        }

        String action = slotActions.get(rawSlot);
        if (action == null) {
            return;
        }
        switch (action) {
            case "back" -> {
                playClickSound(viewer);
                new ChunkLoaderMenu(plugin, manager, viewer, record).open();
            }
            case "refresh" -> {
                playClickSound(viewer);
                refresh();
            }
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir() || clicked.getAmount() <= 0) {
            return;
        }
        if (!validateLoaderExists()) {
            return;
        }

        int secPerItem = manager.getFuelSecondsPerItem(clicked);
        if (secPerItem <= 0) {
            playErrorSound(viewer);
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-invalid-fuel",
                    "&c此物品無法作為區塊加載器燃料（請使用煤炭、終界珍珠、烈焰桿或原版食物）。");
            return;
        }

        int desiredCount = (event.getClick() == ClickType.RIGHT) ? 1 : clicked.getAmount();
        int inserted = manager.insertFuelIntoBuffer(record, clicked, desiredCount);
        if (inserted <= 0) {
            playErrorSound(viewer);
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-buffer-full",
                    "&e此區塊加載器的燃料緩存區已滿（27 格）！");
            return;
        }

        int slot = event.getSlot();
        int remain = clicked.getAmount() - inserted;
        if (remain <= 0) {
            viewer.getInventory().setItem(slot, null);
        } else {
            clicked.setAmount(remain);
            viewer.getInventory().setItem(slot, clicked);
        }

        playSuccessSound(viewer);
        refresh();
    }

    private boolean validateLoaderExists() {
        if (manager.getLoaderAt(record.toLocation() != null ? record.toLocation().getBlock() : null) == null) {
            viewer.closeInventory();
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-removed",
                    "&c此區塊加載器已被移除。");
            return false;
        }
        return true;
    }

    private static String formatMult(double mult) {
        if (Math.abs(mult - Math.rint(mult)) < 1e-6) {
            return String.format(Locale.ROOT, "%.0fx", mult);
        }
        return String.format(Locale.ROOT, "%.1fx", mult);
    }

    private void refresh() {
        inventory.clear();
        slotActions.clear();
        setupItems();
    }
}
