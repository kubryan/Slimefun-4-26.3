package com.kubryan.sfutilitybridge.chunkloader;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 區塊加載器右鍵管理介面（27 格，支援 Java 與基岩版）：
 * - Slot 10：運作總開關（啟用／暫停）
 * - Slot 11：離線運作開關（主人離線時繼續運作或自動休眠）
 * - Slot 12：載入範圍設定（一般固定 1×1；進階可切換 1×1 / 3×3 / 5×5）
 * - Slot 14：燃料狀態卡（點擊下方背包燃料即可投入；點擊此格可一鍵投入主背包所有支援燃料）
 * - Slot 15：預覽載入區塊邊界（顯示 10 秒粒子框）
 * - Slot 16：加載器即時狀態與資訊
 */
public class ChunkLoaderMenu extends BaseMenu {

    private static final int SLOT_TOGGLE_ENABLED = 10;
    private static final int SLOT_TOGGLE_OFFLINE = 11;
    private static final int SLOT_RANGE = 12;
    private static final int SLOT_FUEL = 14;
    private static final int SLOT_PREVIEW = 15;
    private static final int SLOT_INFO = 16;

    private final ChunkLoaderManager manager;
    private final ChunkLoaderRecord record;

    public ChunkLoaderMenu(
            SFUtilityBridge plugin,
            ChunkLoaderManager manager,
            Player viewer,
            ChunkLoaderRecord record
    ) {
        super(
                plugin,
                viewer,
                "gui.chunk-loader-menu",
                record.isAdvanced() ? "&d&l進階區塊加載器管理" : "&b&l區塊加載器管理",
                27
        );
        this.manager = manager;
        this.record = record;
    }

    @Override
    protected void setupItems() {
        // 填充邊框背景
        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fMeta = filler.getItemMeta();
        if (fMeta != null) {
            fMeta.displayName(Component.text(" "));
            filler.setItemMeta(fMeta);
        }
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, filler);
        }

        ChunkLoaderManager.RuntimeState state = manager.getRuntimeState(record);
        double multiplier = manager.getBurnMultiplier(record.getRadius());
        double effectiveRemaining = multiplier > 0 ? (record.getFuelSeconds() / multiplier) : record.getFuelSeconds();

        // 10: 總開關
        setButton(
                SLOT_TOGGLE_ENABLED,
                "toggle_enabled",
                record.isEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                record.isEnabled() ? "&a&l運作開關：已開啟" : "&7&l運作開關：已暫停",
                List.of(
                        "&7目前狀態：" + state.getDisplay(),
                        "&7暫停時將立即釋放區塊且不消耗燃料",
                        "",
                        record.isEnabled() ? "&e▸ 點擊暫停此加載器" : "&e▸ 點擊啟動此加載器"
                )
        );

        // 11: 離線持續運作開關
        boolean isOwnerOrAdmin = viewer.getUniqueId().equals(record.getOwnerUuid())
                || viewer.hasPermission("sfutilitybridge.admin");
        List<String> offlineLore = new ArrayList<>();
        offlineLore.add("&7目前設定：" + (record.isKeepLoadedOffline() ? "&b離線時持續載入" : "&e離線時自動休眠"));
        offlineLore.add("&7關閉時，主人離線會自動暫停載入且&a不消耗燃料");
        offlineLore.add("&7開啟時，主人離線仍會消耗燃料維持區塊加載");
        offlineLore.add("");
        offlineLore.add(isOwnerOrAdmin ? "&e▸ 點擊切換離線運作模式" : "&c僅主人（" + record.getOwnerName() + "）可變更此設定");
        setButton(
                SLOT_TOGGLE_OFFLINE,
                isOwnerOrAdmin ? "toggle_offline" : "noop",
                record.isKeepLoadedOffline() ? Material.ENDER_EYE : Material.CLOCK,
                record.isKeepLoadedOffline() ? "&b&l離線運作：已開啟" : "&e&l離線運作：僅在線時運作",
                offlineLore
        );

        // 12: 載入範圍
        if (record.isAdvanced()) {
            setButton(
                    SLOT_RANGE,
                    "cycle_range",
                    Material.NETHER_STAR,
                    "&d&l載入範圍：" + record.getRangeLabel(),
                    List.of(
                            "&7進階區塊加載器支援自由切換範圍：",
                            (record.getRadius() == 0 ? "&a▶ " : "&7  ") + "1×1 (1 區塊) &8— 燃料消耗 " + formatMult(manager.getBurnMultiplier(0)),
                            (record.getRadius() == 1 ? "&a▶ " : "&7  ") + "3×3 (9 區塊) &8— 燃料消耗 " + formatMult(manager.getBurnMultiplier(1)),
                            (record.getRadius() == 2 ? "&a▶ " : "&7  ") + "5×5 (25 區塊) &8— 燃料消耗 " + formatMult(manager.getBurnMultiplier(2)),
                            "",
                            "&e▸ 點擊循環切換範圍（1×1 → 3×3 → 5×5）"
                    )
            );
        } else {
            setButton(
                    SLOT_RANGE,
                    "noop",
                    Material.CRYING_OBSIDIAN,
                    "&b&l載入範圍：1×1 (1 區塊)",
                    List.of(
                            "&7一般區塊加載器固定載入所在區塊",
                            "&7燃料消耗倍率：&f" + formatMult(manager.getBurnMultiplier(0)),
                            "&8如需 3×3 或 5×5 範圍，請升級製作「進階區塊加載器」"
                    )
            );
        }

        // 14: 燃料狀態與一鍵補充
        setButton(
                SLOT_FUEL,
                "refuel_all",
                record.getFuelSeconds() > 0 ? Material.BLAZE_POWDER : Material.COAL,
                "&6&l燃料庫存：" + (record.getFuelSeconds() > 0 ? "&e" + ChunkLoaderManager.formatDuration(effectiveRemaining) : "&c已耗盡"),
                List.of(
                        "&7原始燃料儲量：&f" + ChunkLoaderManager.formatDuration(record.getFuelSeconds())
                                + " &8/ " + ChunkLoaderManager.formatDuration(manager.getMaxFuelSeconds()),
                        "&7目前消耗倍率：&e" + formatMult(multiplier) + " &8(" + record.getRangeLabel() + ")",
                        "",
                        "&7支援燃料（原版物品）：",
                        "&f▪ 煤炭 / 木炭 / 煤炭塊 / 烈焰粉 / 烈焰桿",
                        "&f▪ 終界珍珠 / 終界之眼 / 紫水晶碎片 / 下界之星",
                        "&f▪ 所有原版食物（麵包、烤肉、金胡蘿蔔、金蘋果等）",
                        "",
                        "&a▸ 直接點擊下方背包燃料：&f左鍵整組 / 右鍵 1 個",
                        "&e▸ 點擊此圖示：&f一鍵投入主背包內所有支援燃料"
                )
        );

        // 15: 預覽載入邊界
        setButton(
                SLOT_PREVIEW,
                "preview",
                Material.SPYGLASS,
                "&b&l預覽載入區塊邊界",
                List.of(
                        "&7在目前載入範圍（" + record.getRangeLabel() + "）外框",
                        "&7顯示 10 秒光點粒子邊界（僅自己可見）",
                        "",
                        "&e▸ 點擊顯示邊界粒子"
                )
        );

        // 16: 詳細資訊
        String worldDisplay = formatWorldDisplay(plugin, record.getWorldName(), true);
        setButton(
                SLOT_INFO,
                "refresh",
                Material.BOOK,
                "&f&l加載器詳細資訊",
                List.of(
                        "&7類型：" + (record.isAdvanced() ? "&d進階區塊加載器" : "&b一般區塊加載器"),
                        "&7主人：&f" + record.getOwnerName(),
                        "&7位置：&b" + worldDisplay + " &7(" + record.getX() + ", " + record.getY() + ", " + record.getZ() + ")",
                        "&7中心區塊：&f(" + record.getChunkX() + ", " + record.getChunkZ() + ")",
                        "&7即時狀態：" + state.getDisplay(),
                        "&7實際載入：&a" + (state == ChunkLoaderManager.RuntimeState.ACTIVE ? record.getChunkAreaCount() : 0) + " &7個區塊",
                        "",
                        "&e▸ 點擊重新整理狀態"
                )
        );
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
        String action = slotActions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        if (!validateLoaderExists()) {
            return;
        }

        switch (action) {
            case "toggle_enabled" -> {
                record.setEnabled(!record.isEnabled());
                manager.markModifiedAndReconcile();
                playToggleSound(viewer, record.isEnabled());
                refresh();
            }
            case "toggle_offline" -> {
                if (!viewer.getUniqueId().equals(record.getOwnerUuid()) && !viewer.hasPermission("sfutilitybridge.admin")) {
                    playErrorSound(viewer);
                    return;
                }
                record.setKeepLoadedOffline(!record.isKeepLoadedOffline());
                manager.markModifiedAndReconcile();
                playToggleSound(viewer, record.isKeepLoadedOffline());
                refresh();
            }
            case "cycle_range" -> {
                if (!record.isAdvanced()) {
                    return;
                }
                int nextRadius = (record.getRadius() + 1) % 3;
                record.setRadius(nextRadius);
                manager.markModifiedAndReconcile();
                playClickSound(viewer);
                refresh();
            }
            case "refuel_all" -> {
                handleRefuelAllFromBackpack();
            }
            case "preview" -> {
                playClickSound(viewer);
                viewer.closeInventory();
                manager.showBoundaryPreview(viewer, record);
                sendConfigMessage(plugin, viewer, "messages.chunk-loader-preview-shown",
                        "&b已顯示區塊加載邊界粒子（%range%，持續 10 秒）。",
                        s -> s.replace("%range%", record.getRangeLabel()));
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

        double spaceSeconds = manager.getMaxFuelSeconds() - record.getFuelSeconds();
        if (spaceSeconds < secPerItem) {
            playErrorSound(viewer);
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-fuel-full",
                    "&e此區塊加載器的燃料庫存已達上限！");
            return;
        }

        int desiredCount = (event.getClick() == ClickType.RIGHT) ? 1 : clicked.getAmount();
        int maxFitCount = (int) Math.floor(spaceSeconds / secPerItem);
        int consumeCount = Math.min(desiredCount, Math.max(1, maxFitCount));

        double added = manager.addFuelSeconds(record, (double) consumeCount * secPerItem);
        if (added <= 0) {
            playErrorSound(viewer);
            return;
        }

        int slot = event.getSlot();
        int remain = clicked.getAmount() - consumeCount;
        if (remain <= 0) {
            viewer.getInventory().setItem(slot, null);
        } else {
            clicked.setAmount(remain);
            viewer.getInventory().setItem(slot, clicked);
        }

        playSuccessSound(viewer);
        sendConfigMessage(plugin, viewer, "messages.chunk-loader-refueled",
                "&a已投入 &e%count% &a個燃料，增加 &b%time% &a運轉儲量！",
                s -> s.replace("%count%", String.valueOf(consumeCount))
                        .replace("%time%", ChunkLoaderManager.formatDuration(added)));
        refresh();
    }

    private void handleRefuelAllFromBackpack() {
        Inventory pInv = viewer.getInventory();
        int totalItems = 0;
        double totalSeconds = 0;

        for (int slot = 9; slot < 36; slot++) {
            double space = manager.getMaxFuelSeconds() - record.getFuelSeconds();
            if (space <= 0) {
                break;
            }
            ItemStack stack = pInv.getItem(slot);
            int secPerItem = manager.getFuelSecondsPerItem(stack);
            if (secPerItem <= 0) {
                continue;
            }
            int fit = (int) Math.floor(space / secPerItem);
            if (fit <= 0) {
                continue;
            }
            int take = Math.min(stack.getAmount(), fit);
            double added = manager.addFuelSeconds(record, (double) take * secPerItem);
            if (added > 0) {
                int remain = stack.getAmount() - take;
                if (remain <= 0) {
                    pInv.setItem(slot, null);
                } else {
                    stack.setAmount(remain);
                    pInv.setItem(slot, stack);
                }
                totalItems += take;
                totalSeconds += added;
            }
        }

        if (totalItems > 0) {
            playSuccessSound(viewer);
            int finalCount = totalItems;
            double finalSeconds = totalSeconds;
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-refueled",
                    "&a已投入 &e%count% &a個燃料，增加 &b%time% &a運轉儲量！",
                    s -> s.replace("%count%", String.valueOf(finalCount))
                            .replace("%time%", ChunkLoaderManager.formatDuration(finalSeconds)));
        } else {
            playErrorSound(viewer);
            sendConfigMessage(plugin, viewer, "messages.chunk-loader-no-fuel-in-backpack",
                    "&7主背包（不含快捷欄）內沒有可投入的燃料，或燃料庫存已達上限。");
        }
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
