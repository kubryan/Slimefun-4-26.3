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

    private final boolean deleteMode;

    public WaypointMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, false);
    }

    public WaypointMenu(SFUtilityBridge plugin, Player viewer, boolean deleteMode) {
        super(
                plugin,
                viewer,
                MENU_PATH,
                deleteMode
                        ? "&8&lSFUtilityBridge &7| &c&l路徑點刪除模式"
                        : "&8&lSFUtilityBridge &7| &b個人探索路徑點",
                54
        );
        this.deleteMode = deleteMode;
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

                ItemStack icon = new ItemStack(deleteMode ? Material.TNT : wp.icon());
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    if (deleteMode) {
                        meta.displayName(colorizeItemText("&c&l[點擊刪除] &f" + wp.name()));
                    } else {
                        meta.displayName(colorizeItemText((tracking ? "&a&l[導航中] &f" : "&b&l") + wp.name()));
                    }

                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7所在世界：&f" + worldDisplay));
                    lore.add(colorizeItemText("&7目標座標：&a" + wp.x() + "&7, &a" + wp.y() + "&7, &a" + wp.z()));
                    lore.add(colorizeItemText("&7生態群系：&e" + wp.biomeDisplay()));
                    lore.add(Component.empty());

                    if (deleteMode) {
                        lore.add(colorizeItemText("&c&l▸ 點擊立即刪除此路徑點！"));
                    } else {
                        lore.add(colorizeItemText(tracking
                                ? "&e▸ 點擊：&7停止羅盤導航"
                                : "&a▸ 點擊：&7啟動 ActionBar 羅盤導航"));
                        lore.add(colorizeItemText("&8（電腦版可直接右鍵刪除；手機版請開啟下方刪除模式）"));
                    }

                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    if (tracking && !deleteMode) {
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
                46,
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
                "stop-tracking",
                48,
                Material.COMPASS,
                "&e&l停止目前羅盤導航",
                List.of("&7關閉畫面上方的方向與距離指引")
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
                "toggle-delete-mode",
                50,
                deleteMode ? Material.RED_DYE : Material.SHEARS,
                deleteMode ? "&c&l刪除模式：&a&l開啟中" : "&e&l刪除模式：&7已關閉",
                deleteMode
                        ? List.of(
                        "&c目前點擊上方任何路徑點都會直接刪除！",
                        "&e▸ 點擊切回一般導航模式"
                )
                        : List.of(
                        "&7開啟後可直接單擊刪除不需要的路徑點",
                        "&8（專為手機／基岩版觸控操作設計）",
                        "&e▸ 點擊開啟刪除模式"
                )
        );

        registerButton(
                null,
                "close",
                52,
                Material.BARRIER,
                "&c&l關閉選單",
                List.of()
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
            if (deleteMode || event.isRightClick()) {
                if (wm.deleteWaypoint(player.getUniqueId(), id)) {
                    playClickSound(player);
                    sendConfigMessage(plugin, player, "messages.waypoint-deleted", "&e已刪除該個人探索路徑點。");
                }
                boolean keepDeleteMode = deleteMode && !wm.getWaypoints(player.getUniqueId()).isEmpty();
                new WaypointMenu(plugin, player, keepDeleteMode).open();
            } else {
                boolean nowTracking = wm.toggleTracking(player, id);
                playToggleSound(player, nowTracking);
                sendConfigMessage(
                        plugin,
                        player,
                        nowTracking ? "messages.waypoint-tracking-start" : "messages.waypoint-tracking-stop",
                        nowTracking ? "&a已啟動路徑點羅盤導航（請留意畫面上方指示）。" : "&e已停止路徑點羅盤導航。"
                );
                new WaypointMenu(plugin, player, false).open();
            }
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
                new WaypointMenu(plugin, player, false).open();
            }
            case "toggle-delete-mode" -> {
                boolean nextMode = !deleteMode;
                playToggleSound(player, nextMode);
                new WaypointMenu(plugin, player, nextMode).open();
            }
            case "stop-tracking" -> {
                wm.stopTracking(player.getUniqueId());
                playClickSound(player);
                sendConfigMessage(plugin, player, "messages.waypoint-tracking-stop", "&e已停止路徑點羅盤導航。");
                new WaypointMenu(plugin, player, false).open();
            }
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            default -> {
            }
        }
    }
}