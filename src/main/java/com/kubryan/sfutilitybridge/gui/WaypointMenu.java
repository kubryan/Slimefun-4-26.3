package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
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

    public enum Mode {
        NORMAL,
        SHARE,
        DELETE
    }

    private final Mode mode;

    public WaypointMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, Mode.NORMAL);
    }

    public WaypointMenu(SFUtilityBridge plugin, Player viewer, boolean deleteMode) {
        this(plugin, viewer, deleteMode ? Mode.DELETE : Mode.NORMAL);
    }

    public WaypointMenu(SFUtilityBridge plugin, Player viewer, Mode mode) {
        super(
                plugin,
                viewer,
                MENU_PATH,
                switch (mode) {
                    case DELETE -> "&8&lSFUtilityBridge &7| &c&l路徑點刪除模式";
                    case SHARE -> "&8&lSFUtilityBridge &7| &b&l路徑點分享模式";
                    case NORMAL -> "&8&lSFUtilityBridge &7| &b個人探索路徑點";
                },
                54
        );
        this.mode = mode;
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
                            "&7可點擊下方「記錄目前位置」或「手動輸入座標」建立羅盤導航"
                    )
            );
        } else {
            for (int i = 0; i < Math.min(waypoints.size(), displaySlots.length); i++) {
                WaypointManager.Waypoint wp = waypoints.get(i);
                int slot = displaySlots[i];
                boolean tracking = wp.id().equals(activeId);
                String worldDisplay = formatWorldDisplay(plugin, wp.worldName(), true);

                Material displayMat = switch (mode) {
                    case DELETE -> Material.TNT;
                    case SHARE -> Material.ENDER_EYE;
                    case NORMAL -> wp.icon();
                };
                ItemStack icon = new ItemStack(displayMat);
                ItemMeta meta = icon.getItemMeta();
                if (meta != null) {
                    String title = switch (mode) {
                        case DELETE -> "&c&l[點擊刪除] &f" + wp.name();
                        case SHARE -> "&b&l[點擊分享] &f" + wp.name();
                        case NORMAL -> (tracking ? "&a&l[導航中] &f" : "&b&l") + wp.name();
                    };
                    meta.displayName(colorizeItemText(title));

                    List<Component> lore = new ArrayList<>();
                    lore.add(colorizeItemText("&7所在世界：&f" + worldDisplay));
                    lore.add(colorizeItemText("&7目標座標：&a" + wp.x() + "&7, &a" + wp.y() + "&7, &a" + wp.z()));
                    lore.add(colorizeItemText("&7生態群系：&e" + wp.biomeDisplay()));
                    lore.add(Component.empty());

                    switch (mode) {
                        case DELETE -> lore.add(colorizeItemText("&c&l▸ 點擊立即刪除此路徑點！"));
                        case SHARE -> lore.add(colorizeItemText("&b&l▸ 點擊選擇在線玩家私密分享此路徑點"));
                        case NORMAL -> {
                            lore.add(colorizeItemText(tracking
                                    ? "&e▸ 左鍵：&7停止羅盤導航"
                                    : "&a▸ 左鍵：&7啟動 ActionBar 羅盤導航"));
                            lore.add(colorizeItemText("&b▸ Shift+左鍵：&7私密分享給指定在線玩家"));
                            lore.add(colorizeItemText("&8（電腦版右鍵刪除；手機版可點下方模式切換）"));
                        }
                    }

                    meta.lore(lore);
                    meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                    if (tracking && mode == Mode.NORMAL) {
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
                45,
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
                "manual-wp",
                46,
                Material.WRITABLE_BOOK,
                "&b&l手動輸入座標",
                List.of(
                        "&7可自由選擇目標世界（預設目前世界）",
                        "&7並輸入 X、Y、Z 與自訂路徑點名稱",
                        "&7已使用額度：&e" + waypoints.size() + " &7/ &e" + wm.getMaxWaypointsPerPlayer() + " &7個",
                        "&e▸ 點擊手動建立路徑點"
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
                "toggle-share-mode",
                50,
                mode == Mode.SHARE ? Material.ENDER_EYE : Material.PAPER,
                mode == Mode.SHARE ? "&b&l分享模式：&a&l開啟中" : "&b&l分享路徑點給玩家",
                mode == Mode.SHARE
                        ? List.of(
                        "&b目前點擊上方任何路徑點即可選擇玩家分享！",
                        "&e▸ 點擊切回一般導航模式"
                )
                        : List.of(
                        "&7私密分享指定路徑點給在線玩家（不公開廣播）",
                        "&7對方接受後會建立獨立副本並啟動導航",
                        "&e▸ 點擊開啟分享模式"
                )
        );

        registerButton(
                null,
                "toggle-delete-mode",
                51,
                mode == Mode.DELETE ? Material.RED_DYE : Material.SHEARS,
                mode == Mode.DELETE ? "&c&l刪除模式：&a&l開啟中" : "&e&l刪除模式：&7已關閉",
                mode == Mode.DELETE
                        ? List.of(
                        "&c目前點擊上方任何路徑點都會直接刪除！",
                        "&e▸ 點擊切回一般導航模式"
                )
                        : List.of(
                        "&7開啟後可直接單擊刪除不需要的路徑點",
                        "&e▸ 點擊開啟刪除模式"
                )
        );

        registerButton(
                null,
                "close",
                53,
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
            WaypointManager.Waypoint wp = wm.getWaypointById(player.getUniqueId(), id);

            if (mode == Mode.SHARE || (mode == Mode.NORMAL && event.isShiftClick())) {
                if (wp != null) {
                    playClickSound(player);
                    new WaypointShareTargetMenu(plugin, player, wp.id(), wp.name()).open();
                } else {
                    new WaypointMenu(plugin, player, Mode.NORMAL).open();
                }
                return;
            }

            if (mode == Mode.DELETE || event.isRightClick()) {
                if (wm.deleteWaypoint(player.getUniqueId(), id)) {
                    playClickSound(player);
                    sendConfigMessage(plugin, player, "messages.waypoint-deleted", "&e已刪除該個人探索路徑點。");
                }
                Mode nextMode = (mode == Mode.DELETE && !wm.getWaypoints(player.getUniqueId()).isEmpty())
                        ? Mode.DELETE
                        : Mode.NORMAL;
                new WaypointMenu(plugin, player, nextMode).open();
            } else {
                boolean nowTracking = wm.toggleTracking(player, id);
                playToggleSound(player, nowTracking);
                sendConfigMessage(
                        plugin,
                        player,
                        nowTracking ? "messages.waypoint-tracking-start" : "messages.waypoint-tracking-stop",
                        nowTracking ? "&a已啟動路徑點羅盤導航（請留意畫面上方指示）。" : "&e已停止路徑點羅盤導航。"
                );
                new WaypointMenu(plugin, player, Mode.NORMAL).open();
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
                new WaypointMenu(plugin, player, Mode.NORMAL).open();
            }
            case "manual-wp" -> {
                if (wm.getWaypoints(player.getUniqueId()).size() >= wm.getMaxWaypointsPerPlayer()) {
                    playErrorSound(player);
                    sendConfigMessage(
                            plugin,
                            player,
                            "messages.waypoint-limit",
                            "&c你的個人路徑點已達上限（最多 %max% 個），請先刪除舊路徑點。",
                            text -> text.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer()))
                    );
                    new WaypointMenu(plugin, player, Mode.NORMAL).open();
                    return;
                }
                playClickSound(player);
                BedrockFormManager bedrock = plugin.getBedrockFormManager();
                if (bedrock != null && bedrock.isAvailableFor(player)) {
                    player.closeInventory();
                    bedrock.openManualWaypointForm(player, player.getWorld().getName(), "", "", "", "");
                } else {
                    new WaypointWorldSelectMenu(plugin, player).open();
                }
            }
            case "toggle-share-mode" -> {
                Mode next = (mode == Mode.SHARE) ? Mode.NORMAL : Mode.SHARE;
                playToggleSound(player, next == Mode.SHARE);
                new WaypointMenu(plugin, player, next).open();
            }
            case "toggle-delete-mode" -> {
                Mode next = (mode == Mode.DELETE) ? Mode.NORMAL : Mode.DELETE;
                playToggleSound(player, next == Mode.DELETE);
                new WaypointMenu(plugin, player, next).open();
            }
            case "stop-tracking" -> {
                wm.stopTracking(player.getUniqueId());
                playClickSound(player);
                sendConfigMessage(plugin, player, "messages.waypoint-tracking-stop", "&e已停止路徑點羅盤導航。");
                new WaypointMenu(plugin, player, Mode.NORMAL).open();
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
