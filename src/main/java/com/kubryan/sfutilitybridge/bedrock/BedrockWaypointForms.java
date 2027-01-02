package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.LandDetailMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.land.*;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.ScoreboardSettingsMenu;
import com.kubryan.sfutilitybridge.hud.ScoreboardModule;
import com.kubryan.sfutilitybridge.gui.AutoSortMenu;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.sort.SortCategory;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import com.kubryan.sfutilitybridge.gui.WarpMenu;
import com.kubryan.sfutilitybridge.gui.WaypointMenu;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialManager;
import com.kubryan.sfutilitybridge.tutorial.TutorialModels;
import com.kubryan.sfutilitybridge.tutorial.TutorialProgressManager;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import com.kubryan.sfutilitybridge.planner.MaterialPlannerManager;
import com.kubryan.sfutilitybridge.planner.PlannerModels;
import com.kubryan.sfutilitybridge.planner.RecipeCalculator;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.debugstick.DebugStickProperty;
import com.kubryan.sfutilitybridge.backpack.BackpackQuickService;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 路徑點原生表單（總覽、詳情、分享對象選擇、邀請彈窗、手動建立）。
 */
final class BedrockWaypointForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockWaypointForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openWaypointForm(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !wm.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        List<WaypointManager.Waypoint> waypoints = wm.getWaypoints(player.getUniqueId());
        String activeId = wm.getActiveTrackingId(player.getUniqueId());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§a§l[+] 記錄目前位置§r\n§8自動記錄當前座標並開始羅盤導航");
        actions.add(() -> {
            WaypointManager.Waypoint created = wm.createWaypointAtCurrentLocation(player, null);
            if (created != null) {
                support.playSuccessSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-created",
                        "&a已記錄探索路徑點「&f%name%&a」並開啟羅盤導航。",
                        s -> s.replace("%name%", created.name()));
            } else {
                support.playErrorSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-limit",
                        "&c你的個人路徑點已達上限（最多 %max% 個）。",
                        s -> s.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer())));
            }
            openWaypointForm(player);
        });

        buttons.add("§b§l[+] 手動輸入座標§r\n§8選擇世界並輸入 X、Y、Z 與名稱");
        actions.add(() -> {
            if (waypoints.size() >= wm.getMaxWaypointsPerPlayer()) {
                support.playErrorSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-limit",
                        "&c你的個人路徑點已達上限（最多 %max% 個），請先刪除舊路徑點。",
                        s -> s.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer())));
                openWaypointForm(player);
                return;
            }
            support.playClickSound(player);
            openManualWaypointForm(player, player.getWorld().getName(), "", "", "", "");
        });

        if (activeId != null) {
            buttons.add("§e§l[停止] 停止目前羅盤導航§r\n§8關閉畫面上方的方向與距離指引");
            actions.add(() -> {
                wm.stopTracking(player.getUniqueId());
                support.playClickSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-tracking-stop", "&e已停止路徑點羅盤導航。");
                openWaypointForm(player);
            });
        }

        for (WaypointManager.Waypoint wp : waypoints) {
            boolean tracking = wp.id().equals(activeId);
            String worldAlias = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true));
            String prefix = tracking ? "§a§l[導航中] " : "§f§l";
            buttons.add(prefix + BedrockFormSupport.toBedrockSafeText(wp.name()) + "§r\n§8" + worldAlias + " (" + wp.x() + ", " + wp.y() + ", " + wp.z() + ")");
            actions.add(() -> {
                support.playClickSound(player);
                openWaypointDetailForm(player, wp);
            });
        }

        var sqMod = plugin.getSquadModule();
        if (sqMod != null && sqMod.getManager().isModuleIntegrationEnabled(com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT)) {
            int sharedCount = wm.getSquadSharedWaypoints(player.getUniqueId()).size();
            buttons.add("§b§l[小隊] 小隊共用路徑點 (§f" + sharedCount + "§b)§r\n§8追蹤或複製隊友動態共用的路徑點");
            actions.add(() -> {
                support.playClickSound(player);
                openSquadSharedWaypointsForm(player);
            });
        }

        buttons.add("§7返回分類選單");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.TELEPORT);
        });

        return support.sendSimpleForm(
                player,
                "§8§l個人探索路徑點 §7(" + waypoints.size() + "/" + wm.getMaxWaypointsPerPlayer() + ")",
                "§7管理你的探索路徑點、手動輸入座標，或私密分享給在線好友：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> manager.openCategoryForm(player, MainMenu.Category.TELEPORT)
        );
    }

    boolean openWaypointDetailForm(Player player, WaypointManager.Waypoint wp) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || wp == null || !support.isAvailableFor(player)) {
            return false;
        }
        boolean tracking = wp.id().equals(wm.getActiveTrackingId(player.getUniqueId()));
        String worldAlias = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true));

        var sqMod = plugin.getSquadModule();
        boolean canSquadShare = sqMod != null && sqMod.getManager().isModuleIntegrationEnabled(com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT);
        String wpResId = com.kubryan.sfutilitybridge.squad.SquadModels.waypointResourceId(player.getUniqueId(), wp.id());
        boolean sqShared = canSquadShare && sqMod.getManager().getOwnLinkGrantLevel(com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT, wpResId, player.getUniqueId()).isPresent();
        List<String> buttons = new ArrayList<>(List.of(
                tracking ? "§e§l[停止] 停止導航此路徑點" : "§a§l[導航] 啟動 ActionBar 羅盤導航",
                "§b§l[分享] 私密分享給指定在線玩家",
                "§3§l[圖示] 更換路徑點圖示",
                "§6§l[重設] 重新記錄腳下位置",
                "§c§l[刪除] 刪除此路徑點"
        ));
        if (canSquadShare) {
            buttons.add(sqShared ? "§b§l[小隊] 取消小隊共用 (目前共用中)" : "§a§l[小隊] 一鍵分享給小隊");
        }
        buttons.add("§7返回路徑點清單");

        String content = "§7名稱：§f§l" + BedrockFormSupport.toBedrockSafeText(wp.name())
                + "\n§7世界：§b" + worldAlias
                + "\n§7座標：§a" + wp.x() + ", " + wp.y() + ", " + wp.z()
                + "\n§7生態群系：§e" + BedrockFormSupport.toBedrockSafeText(wp.biomeDisplay());

        return support.sendSimpleForm(
                player,
                "§8§l路徑點管理",
                content,
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            boolean nowTracking = wm.toggleTracking(player, wp.id());
                            support.playToggleSound(player, nowTracking);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    nowTracking ? "messages.waypoint-tracking-start" : "messages.waypoint-tracking-stop",
                                    nowTracking ? "&a已啟動路徑點羅盤導航。" : "&e已停止路徑點羅盤導航。");
                            openWaypointForm(player);
                        }
                        case 1 -> {
                            support.playClickSound(player);
                            openWaypointShareTargetForm(player, wp);
                        }
                        case 2 -> support.openIconPickerForm(
                                player,
                                wp.name(),
                                mat -> {
                                    wm.setWaypointIcon(player, wp.id(), mat);
                                    player.sendMessage(BaseMenu.colorizeItemText(mat == null
                                            ? "&e已恢復路徑點「&f" + wp.name() + "&e」預設圖示。"
                                            : "&a已將路徑點「&f" + wp.name() + "&a」圖示更換為 &e" + mat.name() + "&a。"));
                                    openWaypointForm(player);
                                },
                                () -> openWaypointDetailForm(player, wp)
                        );
                        case 3 -> support.sendModalForm(
                                player,
                                "§6確認重設路徑點位置",
                                "將路徑點「" + wp.name() + "」更新為目前腳下位置嗎？\n原本位置：" + worldAlias + " (" + wp.x() + ", " + wp.y() + ", " + wp.z() + ")",
                                "§a確認更新",
                                "§7取消",
                                ok -> {
                                    if (Boolean.TRUE.equals(ok) && wm.relocateWaypoint(player, wp.id())) {
                                        player.sendMessage(BaseMenu.colorizeItemText("&a已將路徑點「&f" + wp.name() + "&a」更新為目前腳下位置。"));
                                    }
                                    openWaypointForm(player);
                                },
                                () -> openWaypointDetailForm(player, wp)
                        );
                        case 4 -> {
                            if (wm.deleteWaypoint(player.getUniqueId(), wp.id())) {
                                support.playClickSound(player);
                                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-deleted", "&e已刪除該個人探索路徑點。");
                            }
                            openWaypointForm(player);
                        }
                        case 5 -> {
                            if (canSquadShare) {
                                var sqMgr = sqMod.getManager();
                                var res = sqShared
                                        ? sqMgr.unlinkResource(player.getUniqueId(), com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT, wpResId)
                                        : sqMgr.bindResource(player.getUniqueId(), com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT, wpResId, com.kubryan.sfutilitybridge.squad.SquadModels.GRANT_VIEW);
                                com.kubryan.sfutilitybridge.squad.SquadCommand.sendResult(player, res);
                                support.playToggleSound(player, !sqShared);
                                openWaypointDetailForm(player, wp);
                            } else {
                                support.playClickSound(player);
                                openWaypointForm(player);
                            }
                        }
                        default -> {
                            support.playClickSound(player);
                            openWaypointForm(player);
                        }
                    }
                },
                () -> openWaypointForm(player)
        );
    }

    boolean openWaypointShareTargetForm(Player player, WaypointManager.Waypoint wp) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || wp == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<Player> onlineTargets = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(player.getUniqueId()) && player.canSee(p)) {
                onlineTargets.add(p);
            }
        }
        onlineTargets.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));

        List<String> buttons = new ArrayList<>();
        for (Player t : onlineTargets) {
            buttons.add("§b§l" + BedrockFormSupport.toBedrockSafeText(t.getName()) + "§r\n§8點擊發送私密路徑點分享邀請");
        }
        buttons.add("§7返回上一頁");

        String content = onlineTargets.isEmpty()
                ? "§7目前沒有其他在線玩家可分享。"
                : "§7請選擇要私密分享「§f" + BedrockFormSupport.toBedrockSafeText(wp.name()) + "§7」的在線玩家（不會公開廣播）：";

        return support.sendSimpleForm(
                player,
                "§8§l分享路徑點給玩家",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < onlineTargets.size()) {
                        Player target = onlineTargets.get(idx);
                        if (target.isOnline() && wm.sendShareInvite(player, wp.id(), target)) {
                            support.playSuccessSound(player);
                        } else {
                            support.playErrorSound(player);
                        }
                        openWaypointForm(player);
                    } else {
                        support.playClickSound(player);
                        openWaypointDetailForm(player, wp);
                    }
                },
                () -> openWaypointDetailForm(player, wp)
        );
    }

    boolean openWaypointShareInviteModal(Player receiver, WaypointManager.ShareInvite invite) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || invite == null || !support.isAvailableFor(receiver)) {
            return false;
        }
        String worldAlias = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, invite.worldName(), true));
        String content = "§e" + BedrockFormSupport.toBedrockSafeText(invite.senderName()) + " §7向你私密分享了一個探索路徑點：\n\n"
                + "§7名稱：§f§l" + BedrockFormSupport.toBedrockSafeText(invite.waypointName()) + "\n"
                + "§7世界：§b" + worldAlias + "\n"
                + "§7座標：§a" + invite.x() + ", " + invite.y() + ", " + invite.z() + "\n\n"
                + "§7接受後將存入你的路徑點清單並自動啟動導航。\n"
                + "§8（邀請有效時間 " + wm.getShareExpireSeconds() + " 秒）";

        return support.sendModalForm(
                receiver,
                "§b§l收到路徑點分享邀請",
                content,
                "§a§l接受並開始導航",
                "§c§l拒絕",
                accepted -> {
                    if (Boolean.TRUE.equals(accepted)) {
                        wm.acceptShareInvite(receiver, invite.inviteId());
                    } else {
                        wm.declineShareInvite(receiver, invite.inviteId());
                    }
                },
                () -> wm.declineShareInvite(receiver, invite.inviteId())
        );
    }

    boolean openManualWaypointForm(
            Player player,
            String defaultWorldName,
            String defaultX,
            String defaultY,
            String defaultZ,
            String defaultName
    ) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !support.isAvailableFor(player) || !support.hasCustomDropdownSupport()) {
            return false;
        }

        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        World currentWorld = player.getWorld();
        worlds.sort((a, b) -> {
            if (a.equals(currentWorld)) return -1;
            if (b.equals(currentWorld)) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });

        List<String> worldLabels = new ArrayList<>(worlds.size());
        int defaultWorldIdx = 0;
        for (int i = 0; i < worlds.size(); i++) {
            World w = worlds.get(i);
            String alias = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, w.getName(), true));
            worldLabels.add(alias + " (" + w.getName() + ")");
            if (w.getName().equals(defaultWorldName)) {
                defaultWorldIdx = i;
            }
        }

        try {
            Object builder = support.newCustomFormBuilder("");
            builder = support.newCustomFormBuilder("§8§l手動輸入路徑點座標");
            support.addCustomDropdown(builder, "§f選擇目標世界（預設目前世界）", worldLabels, defaultWorldIdx);
            support.addCustomInput(builder, "§fX 座標", "例如：120", defaultX == null ? "" : defaultX);
            support.addCustomInput(builder, "§fY 座標（高度）", "例如：64", defaultY == null ? "" : defaultY);
            support.addCustomInput(builder, "§fZ 座標", "例如：-350", defaultZ == null ? "" : defaultZ);
            support.addCustomInput(builder, "§f路徑點名稱（留空自動命名）", "例如：石油礦區", defaultName == null ? "" : defaultName);

            Consumer<Object> validHandler = response -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                try {
                    int selectedWorldIdx = support.readCustomDropdown(response, 0);
                    String rawX = String.valueOf(support.readCustomInput(response, 1)).trim();
                    String rawY = String.valueOf(support.readCustomInput(response, 2)).trim();
                    String rawZ = String.valueOf(support.readCustomInput(response, 3)).trim();
                    String rawName = String.valueOf(support.readCustomInput(response, 4)).trim();

                    String selectedWorld = (selectedWorldIdx >= 0 && selectedWorldIdx < worlds.size())
                            ? worlds.get(selectedWorldIdx).getName()
                            : player.getWorld().getName();

                    int x;
                    int y;
                    int z;
                    try {
                        x = (int) Math.round(Double.parseDouble(rawX));
                        y = (int) Math.round(Double.parseDouble(rawY));
                        z = (int) Math.round(Double.parseDouble(rawZ));
                    } catch (NumberFormatException ex) {
                        support.playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&c座標 X、Y、Z 必須為有效數字，請重新確認！"));
                        openManualWaypointForm(player, selectedWorld, rawX, rawY, rawZ, rawName);
                        return;
                    }

                    WaypointManager.CreateResult result = wm.createWaypointManual(player, selectedWorld, x, y, z, rawName);
                    if (result.success() && result.waypoint() != null) {
                        support.playSuccessSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-created",
                                "&a已建立探索路徑點「&f%name%&a」並開啟羅盤導航。",
                                s -> s.replace("%name%", result.waypoint().name()));
                        openWaypointForm(player);
                    } else {
                        support.playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                result.errorMessage() != null ? result.errorMessage() : "&c建立路徑點失敗。"));
                        openManualWaypointForm(player, selectedWorld, rawX, rawY, rawZ, rawName);
                    }
                } catch (Throwable ex) {
                    plugin.getLogger().log(Level.WARNING, "處理基岩版手動路徑點表單失敗", ex);
                }
            });

            Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openWaypointForm(player);
                }
            });
            support.sendCustomForm(player, builder, validHandler, closeHandler);
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "開啟基岩版手動路徑點表單失敗", ex);
            return false;
        }
    }

    // =========================================================================
    // 遊戲內 Slimefun 新手教學原生表單（與 Java Dialog 共用 TutorialManager 資料）
    // =========================================================================

    private void openSquadSharedWaypointsForm(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !support.isAvailableFor(player)) {
            return;
        }
        List<WaypointManager.SharedSquadWaypoint> shared = wm.getSquadSharedWaypoints(player.getUniqueId());
        String active = wm.getActiveTrackingId(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (WaypointManager.SharedSquadWaypoint sw : shared) {
            WaypointManager.Waypoint wp = sw.waypoint();
            boolean tracking = (WaypointManager.SQUAD_TRACK_PREFIX + sw.resourceId()).equals(active);
            String worldAlias = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true));
            buttons.add((tracking ? "§a§l[導航中] " : "§b§l") + BedrockFormSupport.toBedrockSafeText(wp.name())
                    + "\n§8來自 " + sw.ownerName() + " · " + worldAlias + " (" + wp.x() + ", " + wp.y() + ", " + wp.z() + ")");
            actions.add(() -> openSquadSharedActionForm(player, sw));
        }
        buttons.add("§7返回個人路徑點");
        actions.add(() -> openWaypointForm(player));

        support.sendSimpleForm(
                player,
                "§b§l小隊共用路徑點",
                shared.isEmpty() ? "§7目前沒有隊友共用路徑點。" : "§7點擊選擇追蹤或複製為個人路徑點：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                () -> openWaypointForm(player)
        );
    }

    private void openSquadSharedActionForm(Player player, WaypointManager.SharedSquadWaypoint sw) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null) return;
        WaypointManager.Waypoint wp = sw.waypoint();
        support.sendSimpleForm(
                player,
                "§b共用路徑點：" + BedrockFormSupport.toBedrockSafeText(wp.name()),
                "§7擁有者：§f" + sw.ownerName() + "\n§7座標：§a" + wp.x() + ", " + wp.y() + ", " + wp.z(),
                List.of("§a§l開啟／停止羅盤追蹤", "§b§l複製為個人路徑點", "§7返回共用清單"),
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            boolean now = wm.startTrackingSquadWaypoint(player, sw.ownerUuid(), wp.id());
                            support.playToggleSound(player, now);
                            player.sendMessage(BaseMenu.colorizeItemText(now
                                    ? "&a已啟動小隊共用路徑點「&f" + wp.name() + "&a」的羅盤導航。"
                                    : "&e已停止羅盤導航。"));
                            openSquadSharedWaypointsForm(player);
                        }
                        case 1 -> {
                            var res = wm.copySquadWaypoint(player, sw.ownerUuid(), wp.id());
                            if (res.success()) {
                                support.playSuccessSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&a已將「&f" + res.waypoint().name() + "&a」複製為你的個人路徑點。"));
                            } else {
                                support.playErrorSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&c" + res.errorMessage()));
                            }
                            openSquadSharedWaypointsForm(player);
                        }
                        default -> openSquadSharedWaypointsForm(player);
                    }
                },
                () -> openSquadSharedWaypointsForm(player)
        );
    }

    boolean openPortalCalcForm(
            Player player,
            com.kubryan.sfutilitybridge.nether.PortalCalcLogic.CalcResult result,
            @org.jetbrains.annotations.Nullable String targetWorldName
    ) {
        if (!support.isAvailableFor(player) || result == null || !result.supported()) {
            return false;
        }
        String dirLabel = result.sourceDimension() == com.kubryan.sfutilitybridge.nether.PortalCalcLogic.DimensionKind.NORMAL
                ? "§a主世界 §7→ §c地獄"
                : "§c地獄 §7→ §a主世界";
        StringBuilder content = new StringBuilder();
        content.append("§6§l■ 地獄門 8:1 座標換算 §7(").append(dirLabel).append("§7)\n\n");
        content.append("§7來源（").append(result.sourceDimension().displayName()).append("）：§fX=")
                .append(result.sourceX()).append(", Y=").append(result.sourceY()).append(", Z=").append(result.sourceZ()).append("\n");
        content.append("§e建議建門（").append(result.targetDimension().displayName()).append("）：§b§lX=")
                .append(result.targetX()).append(", Y=").append(result.targetY()).append(", Z=").append(result.targetZ());
        if (targetWorldName != null) {
            content.append(" §8[").append(targetWorldName).append("]");
        }
        if (result.yClamped()) {
            content.append("\n§8※ 原高度 Y=").append(result.sourceY()).append(" 已安全鉗制至 Y=").append(result.targetY());
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        WaypointManager wm = plugin.getWaypointManager();
        if (targetWorldName != null && wm != null && wm.isFeatureEnabled()) {
            buttons.add("§a§l[+] 建立對應維度路徑點§r\n§8" + targetWorldName + " ("
                    + result.targetX() + ", " + result.targetY() + ", " + result.targetZ() + ")");
            actions.add(() -> com.kubryan.sfutilitybridge.nether.PortalCalcCommand.createWaypointForResult(
                    plugin, player, result, targetWorldName, null));
        }

        buttons.add("§7關閉");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §6§l地獄門座標換算",
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}