package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ponder 多方塊組裝教學選單與單擊控制盤（Java GUI）：
 * - 無進行中教學時：列出所有 SFU 自訂多方塊＋常用 Slimefun 核心多方塊
 * - 有進行中教學時：頂排顯示單擊控制按鈕（播放／暫停、上一步、下一步、旋轉、顯示模式、關閉）
 */
public final class PonderMenu extends BaseMenu {

    private static final int SIZE = 54;
    private static final int[] LIST_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final Map<Integer, Runnable> actions = new HashMap<>();
    private int page = 0;

    public PonderMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, 0);
    }

    public PonderMenu(SFUtilityBridge plugin, Player viewer, int initialPage) {
        super(plugin, viewer, "gui.ponder-menu", "&8&lSFU 終端 &7| &b&lPonder 多方塊教學", SIZE);
        this.page = Math.max(0, initialPage);
    }

    @Override
    protected void setupItems() {
        render();
    }

    private void render() {
        inventory.clear();
        actions.clear();
        fillBorder();

        MultiblockHologramManager holo = plugin.getMultiblockHologramManager();
        PonderStep.StatusSnapshot active = (holo != null) ? holo.getPonderStatus(viewer) : null;

        if (active != null && holo != null) {
            placeItem(1, Material.ARROW, "&e◀ 上一步", List.of("&7手動退回上一格並暫停"), false, () -> {
                holo.ponderPrev(viewer);
                render();
            });
            placeItem(2, active.playing() ? Material.CLOCK : Material.LIME_CONCRETE,
                    active.playing() ? "&e⏸ 暫停自動播放" : "&a▶ 開始自動播放",
                    List.of("&7每 1.2 秒自動依序浮現下一格方塊"), true, () -> {
                        holo.ponderPlayPause(viewer);
                        render();
                    });
            placeItem(3, Material.SPECTRAL_ARROW, "&e下一步 ▶", List.of("&7手動推進下一格並暫停"), false, () -> {
                holo.ponderNext(viewer);
                render();
            });
            placeItem(4, Material.NETHER_STAR, "&b&l教學中：" + active.entryName(), List.of(
                    "&7步驟：&f" + (active.stepIndex() + 1) + " / " + active.totalSteps()
                            + " &8（第 " + (active.currentLayerY() + 1) + "/" + active.totalLayers() + " 層）",
                    "&7當前應放置：&e" + active.currentBlockLabel(),
                    "&7顯示模式：&d" + active.mode().label() + " &8| &7朝向：&f" + active.rotation().label()
            ), true, null);
            placeItem(5, Material.COMPASS, "&b↻ 旋轉 90°",
                    List.of("&7目前朝向：&f" + active.rotation().label()), false, () -> {
                        holo.ponderRotate(viewer);
                        render();
                    });
            placeItem(6, Material.SPYGLASS, "&d模式：" + active.mode().label(),
                    List.of("&7點擊輪替：逐格教學 → 顯示整層 → 顯示全部"), false, () -> {
                        holo.ponderCycleMode(viewer);
                        render();
                    });
            placeItem(7, Material.RED_CONCRETE, "&c✖ 關閉教學投影",
                    List.of("&7清除眼前所有教學方塊與粒子"), false, () -> {
                        holo.clearProjection(viewer);
                        playClick();
                        render();
                    });
        } else {
            placeItem(4, Material.BOOK, "&b&l選擇多方塊開始 3D 組裝教學", List.of(
                    "&7單擊下方任一結構，將於面前 3 格投影逐格動畫！",
                    "&7支援：&a播放／暫停、上一步／下一步、旋轉、顯示整層",
                    "&8最多顯示 125 格；基岩版同步顯示高對比粒子提示"
            ), false, null);
        }

        List<PonderStep.PonderEntry> all = PonderCatalog.collectAll(plugin);
        int perPage = LIST_SLOTS.length;
        int totalPages = Math.max(1, (all.size() + perPage - 1) / perPage);
        this.page = Math.clamp(this.page, 0, totalPages - 1);
        int start = this.page * perPage;

        for (int i = 0; i < perPage && (start + i) < all.size(); i++) {
            PonderStep.PonderEntry entry = all.get(start + i);
            int stepCount = PonderStep.buildOrderedSteps(entry.structure()).size();
            placeItem(LIST_SLOTS[i], entry.icon(), "&f&l" + entry.displayName() + " " + entry.javaBadge(), List.of(
                    "&7" + entry.description(),
                    "&7尺寸：&f" + entry.structure().getWidth() + "×" + entry.structure().getHeight() + "×" + entry.structure().getDepth()
                            + " &8| &7共 &e" + stepCount + " &7格",
                    "",
                    "&e▸ 單擊立即在面前啟動逐格組裝教學"
            ), false, () -> {
                if (holo != null) {
                    viewer.closeInventory();
                    holo.beginPonderInFront(viewer, entry);
                }
            });
        }

        if (this.page > 0) {
            placeItem(45, Material.ARROW, "&e◀ 上一頁", List.of("&7前往第 " + this.page + " / " + totalPages + " 頁"), false, () -> {
                this.page--;
                render();
            });
        }

        placeItem(47, Material.BOOK, "&b&l目錄資訊", List.of(
                "&7目前頁次：&e" + (this.page + 1) + " &7/ &f" + totalPages,
                "&7已收錄多方塊：&a" + all.size() + " 座",
                "&8（含 SFU 自訂、Slimefun 核心與全部擴充多方塊）"
        ), false, null);

        placeItem(49, Material.BARRIER, "&c關閉選單", List.of(), false, viewer::closeInventory);

        if (this.page + 1 < totalPages) {
            placeItem(53, Material.ARROW, "&e下一頁 ▶", List.of("&7前往第 " + (this.page + 2) + " / " + totalPages + " 頁"), false, () -> {
                this.page++;
                render();
            });
        }
    }

    private void fillBorder() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack topDiv = theme.createTopDividerPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);
        ItemStack bezel = theme.createBezelPane();
        ItemStack canvas = theme.createCanvasItem();
        for (int i = 0; i < SIZE; i++) {
            int r = i / 9;
            int c = i % 9;
            if (r == 0 || r == 1) {
                inventory.setItem(i, r == 1 ? topDiv : bezel);
            } else if (r == 5 || c == 0 || c == 8) {
                inventory.setItem(i, bezel);
            } else {
                inventory.setItem(i, canvas);
            }
        }
    }

    private void placeItem(int slot, Material mat, String name, List<String> loreLines, boolean glint, @Nullable Runnable action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) lore.add(colorizeItemText(line));
            meta.lore(lore);
            if (glint) meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (action != null) {
            actions.put(slot, action);
        }
    }

    private void playClick() {
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.1f);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        Runnable r = actions.get(event.getRawSlot());
        if (r != null) {
            playClick();
            r.run();
        }
    }
}
