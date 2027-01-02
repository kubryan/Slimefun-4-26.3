package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.HomeService;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 確認將家園位置原地更新至玩家目前腳下座標（保留名稱與自訂圖示）。
 */
public final class HomeRelocateConfirmMenu extends BaseMenu {

    private final HomeService.HomeEntry entry;
    private final int returnPage;
    private final HomeMenu.ClickMode returnMode;
    private final String searchQuery;
    private final HomeMenu.SortMode sortMode;

    public HomeRelocateConfirmMenu(
            SFUtilityBridge plugin,
            Player viewer,
            HomeService.HomeEntry entry,
            int returnPage,
            HomeMenu.ClickMode returnMode,
            String searchQuery,
            HomeMenu.SortMode sortMode
    ) {
        super(plugin, viewer, "gui.home-relocate-confirm", "&8&lSFU 終端 &7| &6&l更新位置 &7· &f&l" + entry.name(), 27);
        this.entry = entry;
        this.returnPage = returnPage;
        this.returnMode = returnMode;
        this.searchQuery = searchQuery;
        this.sortMode = sortMode;
    }

    @Override
    protected void setupItems() {
        ItemStack pane = makeItem(Material.GRAY_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }

        Location cur = viewer.getLocation();
        String oldWorld = formatWorldDisplay(plugin, entry.worldName(), entry.validWorld());
        String newWorld = formatWorldDisplay(plugin, cur.getWorld().getName(), true);

        inventory.setItem(13, makeItem(
                Material.COMPASS,
                "&e&l家園：&f" + entry.name(),
                List.of(
                        "&7舊位置：&c" + oldWorld + " (" + entry.formatCoords() + ")",
                        "&7新位置：&a" + newWorld + " (" + cur.getBlockX() + ", " + cur.getBlockY() + ", " + cur.getBlockZ() + ")",
                        "",
                        "&8更新後將保留家園名稱與自訂圖示"
                )
        ));

        inventory.setItem(11, makeItem(
                Material.LIME_CONCRETE,
                "&a&l✔ 確認更新至目前腳下位置",
                List.of("&7點擊立即覆寫座標")
        ));
        slotActions.put(11, "confirm");

        inventory.setItem(15, makeItem(
                Material.RED_CONCRETE,
                "&c&l✖ 取消返回",
                List.of("&7保留原本家園位置不變")
        ));
        slotActions.put(15, "cancel");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if (action == null) {
            return;
        }
        if (action.equals("cancel")) {
            playClickSound(viewer);
            reopenHomeMenu();
            return;
        }
        if (action.equals("confirm")) {
            HomeService homeService = plugin.getServiceManager().getHomeService();
            var future = homeService.relocateHome(viewer, entry.name());
            executeServiceAction(viewer, future, false);
            future.whenComplete((res, err) ->
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (viewer.isOnline()) {
                            reopenHomeMenu();
                        }
                    })
            );
        }
    }

    private void reopenHomeMenu() {
        new HomeMenu(plugin, viewer, returnPage, returnMode, searchQuery, sortMode).open();
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
        ItemStack stack = new ItemStack(mat, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) lore.add(colorizeItemText(line));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
