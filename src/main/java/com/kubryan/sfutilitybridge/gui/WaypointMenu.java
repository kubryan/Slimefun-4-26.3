package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class WaypointMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.waypoint-menu";

    public WaypointMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &b個人探索路徑點", 54);
    }

    @Override
    protected void setupItems() {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !wm.isFeatureEnabled()) {
            registerButton(null, "disabled", 22, Material.BARRIER, "&c路徑點系統目前已停用", List.of());
            fillBackground();
            return;
        }

        List<WaypointManager.Waypoint> waypoints = wm.getWaypoints(viewer.getUniqueId());
        String activeId = wm.getActiveTrackingId(viewer.getUniqueId());

        int[] displaySlots = {20, 21, 22, 23, 24, 29, 30, 31};
        if (waypoints.isEmpty()) {
            registerButton(
                    null,
                    "empty-waypoints",
                    22,
                    Material.COMPASS,
                    "&7&l尚未記錄任何探索路徑點",
                    List.of(
                            "&7發現石油群系、地底大洞穴或稀有生態域時",
                            "&7可點擊下方「記錄目前位置」建立羅盤導航"
                    )
            );
        } else {
            for (int i = 0; i < Math.min(waypoints.size(), displaySlots.length); i++) {
                WaypointManager.Waypoint wp = waypoints.get(i);
                int slot = displaySlots[i];
                boolean tracking = wp.id().equals(activeId);
                String worldDisplay = formatWorldDisplay(plugin, wp.worldName(), true);

                ItemStack icon = new ItemStack(wp.icon());
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    meta.displayName(colorizeItemText((tracking ? "&a&l[導航中] &f" : "&b&l") + wp.name()));
                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7所在世界：&f" + worldDisplay));
                    lore.add(colorizeItemText("&7目標座標：&a" + wp.x() + "&7, &a" + wp.y() + "&7, &a" + wp.z()));
                    lore.add(colorizeItemText("&7生態群系：&e" + wp.biomeDisplay()));
                    lore.add(Component.empty());
                    lore.add(colorizeItemText(tracking
                            ? "&e▸ 左鍵點擊：&7停止羅盤導航"
                            : "&a▸ 左鍵點擊：&7啟動 ActionBar 羅盤導航"));
                    lore.add(colorizeItemText("&c▸ 右鍵點擊：&7刪除此路徑點"));
                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    if (tracking) {
                        meta.setEnchantmentGlintOverride(true);
                    }
                    icon.setItemMeta(meta);
                }
                getInventory().setItem(slot, icon);
                slotActions.put(slot, "wp:" + wp.id());
            }
        }

        registerButton(
                null,
                "create-wp",
                47,
                Material.SPYGLASS,
                "&a&l記錄目前位置",
                List.of(
                        "&7自動以當前生態域命名並儲存目前座標",
                        "&7已使用額度：&e" + waypoints.size() + " &7/ &e" + wm.getMaxWaypointsPerPlayer() + " &7個",
                        "&e▸ 點擊立即記錄並開始導航"
                )
        );

        registerButton(
                null,
                "back-main",
                49,
                Material.ARROW,
                "&7&l返回主選單",
                List.of("&7回到 SFUtilityBridge 主選單")
        );

        registerButton(
                null,
                "stop-tracking",
                51,
                Material.BARRIER,
                "&e&l停止目前羅盤導航",
                List.of("&7關閉畫面上方的方向與距離指引")
        );

        fillBackground();
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        WaypointManager wm = plugin.getWaypointManager();

        if (action.startsWith("wp:")) {
            String id = action.substring("wp:".length());
            if (event.isRightClick()) {
                if (wm.deleteWaypoint(player.getUniqueId(), id)) {
                    playClickSound(player);
                    sendConfigMessage(plugin, player, "messages.waypoint-deleted", "&e已刪除該個人探索路徑點。");
                }
            } else {
                boolean nowTracking = wm.toggleTracking(player, id);
                playToggleSound(player, nowTracking);
                sendConfigMessage(
                        plugin,
                        player,
                        nowTracking ? "messages.waypoint-tracking-start" : "messages.waypoint-tracking-stop",
                        nowTracking ? "&a已啟動路徑點羅盤導航（請留意畫面上方指示）。" : "&e已停止路徑點羅盤導航。"
                );
            }
            new WaypointMenu(plugin, player).open();
            return;
        }

        switch (action) {
            case "create-wp" -> {
                WaypointManager.Waypoint created = wm.createWaypointAtCurrentLocation(player, null);
                if (created != null) {
                    playSuccessSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.waypoint-created",
                            "&a已記錄探索路徑點「&f%name%&a」並開啟羅盤導航。",
                            text -> text.replace("%name%", created.name())
                    );
                } else {
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.waypoint-limit",
                            "&c你的個人路徑點已達上限（最多 %max% 個）。",
                            text -> text.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer()))
                    );
                }
                new WaypointMenu(plugin, player).open();
            }
            case "stop-tracking" -> {
                wm.stopTracking(player.getUniqueId());
                playClickSound(player);
                sendConfigMessage(plugin, player, "messages.waypoint-tracking-stop", "&e已停止路徑點羅盤導航。");
                new WaypointMenu(plugin, player).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            default -> {
            }
        }
    }
}