package com.kubryan.sfutilitybridge.compass;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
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
 * 生態域指南針 Java 箱子 GUI：
 * 提供「生態域」、「原版遺蹟」、「目前追蹤」三頁籤，自動依玩家所在維度列出可用目標。
 */
public final class BiomeCompassMenu extends BaseMenu {

    private static final int SIZE = 54;
    private static final int[] CONTENT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private enum Tab {
        BIOME, STRUCTURE, ACTIVE
    }

    private final BiomeCompassManager manager;
    private Tab tab = Tab.BIOME;
    private final Map<Integer, Runnable> actions = new HashMap<>();

    public BiomeCompassMenu(SFUtilityBridge plugin, Player viewer, BiomeCompassManager manager) {
        super(plugin, viewer, "gui.biome-compass", "&8&lSFU 終端 &7| &b&l生態域指南針", SIZE);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        render();
    }

    private void render() {
        inventory.clear();
        actions.clear();
        fillBorder();

        // 頂排分頁
        placeItem(2, Material.GRASS_BLOCK, (tab == Tab.BIOME ? "&a&l▶ " : "&f") + "生態域",
                List.of("&7列出目前維度可搜尋的生態域"), tab == Tab.BIOME, () -> {
                    tab = Tab.BIOME;
                    playClick();
                    render();
                });
        placeItem(4, Material.ECHO_SHARD, (tab == Tab.STRUCTURE ? "&e&l▶ " : "&f") + "原版遺蹟",
                List.of("&7列出目前維度可搜尋的精選原版遺蹟"), tab == Tab.STRUCTURE, () -> {
                    tab = Tab.STRUCTURE;
                    playClick();
                    render();
                });
        placeItem(6, Material.COMPASS, (tab == Tab.ACTIVE ? "&b&l▶ " : "&f") + "目前追蹤",
                List.of("&7管理暫存羅盤目標、轉存永久或分享小隊"), tab == Tab.ACTIVE, () -> {
                    tab = Tab.ACTIVE;
                    playClick();
                    render();
                });

        if (tab == Tab.ACTIVE) {
            renderActiveTab();
        } else {
            renderTargetsTab(tab == Tab.BIOME ? BiomeCompassCatalog.TargetKind.BIOME : BiomeCompassCatalog.TargetKind.STRUCTURE);
        }

        placeItem(49, Material.BARRIER, "&c關閉", List.of(), false, viewer::closeInventory);
    }

    private void renderTargetsTab(BiomeCompassCatalog.TargetKind kind) {
        var targets = BiomeCompassCatalog.getAvailableTargets(
                kind, viewer.getWorld().getEnvironment(), manager.config().disabledTargets());
        for (int i = 0; i < targets.size() && i < CONTENT_SLOTS.length; i++) {
            BiomeCompassCatalog.TargetSpec spec = targets.get(i);
            int radius = (kind == BiomeCompassCatalog.TargetKind.BIOME)
                    ? manager.config().biomeSearchRadius()
                    : manager.config().structureSearchRadius();
            placeItem(CONTENT_SLOTS[i], spec.icon(), "&f" + spec.displayName(), List.of(
                    "&7類型：&e" + kind.displayName(),
                    "&7搜尋半徑：&f" + radius + " 格",
                    "&7冷卻時間：&f" + manager.config().cooldownSeconds() + " 秒",
                    "",
                    "&e▸ 點擊開始搜尋並啟動 ActionBar 羅盤"
            ), false, () -> {
                playClick();
                viewer.closeInventory();
                manager.locateAndTrack(viewer, spec);
            });
        }
        if (targets.isEmpty()) {
            placeItem(22, Material.PAPER, "&7目前維度沒有可搜尋的目標",
                    List.of("&8請切換分頁或前往其他維度"), false, null);
        }
    }

    private void renderActiveTab() {
        WaypointManager wm = plugin.getWaypointManager();
        WaypointManager.Waypoint temp = (wm != null) ? wm.getTemporaryTarget(viewer.getUniqueId()) : null;
        if (temp == null) {
            placeItem(22, Material.PAPER, "&7目前沒有進行中的暫存羅盤目標",
                    List.of("&8請切至「生態域」或「原版遺蹟」分頁搜尋"), false, null);
            return;
        }
        String worldAlias = plugin.getConfig().getString("world-aliases." + temp.worldName(), temp.worldName());
        placeItem(13, temp.icon(), "&b&l目前追蹤：" + temp.name(), List.of(
                "&7世界：&f" + worldAlias,
                "&7座標：&e" + temp.x() + ", " + temp.y() + ", " + temp.z(),
                "&8※ 暫存目標不佔用個人路徑點上限"
        ), true, null);

        placeItem(29, Material.WRITABLE_BOOK, "&a&l存成永久路徑點",
                List.of("&7轉存至個人路徑點清單（需有空餘上限）"), false, () -> {
                    playClick();
                    manager.saveCurrentTargetAsWaypoint(viewer);
                    render();
                });
        placeItem(31, Material.BELL, "&e&l分享座標給小隊",
                List.of("&7將目前追蹤目標廣播給小隊隊員"), false, () -> {
                    playClick();
                    manager.shareCurrentTargetToSquad(viewer);
                });
        placeItem(33, Material.RED_DYE, "&c&l停止追蹤",
                List.of("&7清除目前 ActionBar 暫存羅盤目標"), false, () -> {
                    playClick();
                    manager.stopCurrentTracking(viewer);
                    render();
                });
    }

    private void fillBorder() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        for (int i = 0; i < SIZE; i++) {
            int row = i / 9;
            int col = i % 9;
            if (row == 0 || row == 5 || col == 0 || col == 8) {
                inventory.setItem(i, pane);
            }
        }
    }

    private void placeItem(int slot, Material mat, String name, List<String> loreLines, boolean glint, @Nullable Runnable action) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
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
            r.run();
        }
    }
}
