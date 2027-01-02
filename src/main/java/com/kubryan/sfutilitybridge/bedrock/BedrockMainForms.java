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
 * 橋接終端主選單、分類頁、偏好總控、玩家資訊、計分板、自動整理、mcMMO 與便利指南原生表單。
 */
final class BedrockMainForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockMainForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openMainForm(Player player) {
        if (!support.isMainMenuFormsEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        ServiceManager services = plugin.getServiceManager();
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        int pendingTpa = (tpaManager != null && tpaManager.isFeatureEnabled())
                ? tpaManager.getPendingRequests(player.getUniqueId()).size()
                : 0;

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        QuestManager qmTop = plugin.getQuestManager();
        int readyQuestsTop = (qmTop != null && qmTop.isFeatureEnabled()) ? qmTop.getReadyToClaimCount(player) : 0;
        DiscordBridgeManager dcTop = plugin.getDiscordBridgeManager();
        boolean dcUnlinkedTop = dcTop != null && dcTop.isFeatureEnabled()
                && dcTop.getLinkManager() != null && dcTop.getLinkManager().isAvailable()
                && dcTop.getLinkManager().getCachedByMcUuid(player.getUniqueId()).isEmpty();
        if (pendingTpa > 0 || readyQuestsTop > 0 || dcUnlinkedTop) {
            String alertTarget = pendingTpa > 0 ? "回應 " + pendingTpa + " 筆 TPA 請求"
                    : (readyQuestsTop > 0 ? "領取 " + readyQuestsTop + " 項任務獎勵" : "綁定 Discord 帳號");
            buttons.add("§6§l[待辦] " + alertTarget + "§r\n§8對應 Java 鈴鐺提醒 · 點擊立即前往");
            actions.add(() -> {
                support.playClickSound(player);
                if (pendingTpa > 0) {
                    new TeleportMenu(plugin, player).open();
                } else if (readyQuestsTop > 0) {
                    new QuestMenu(plugin, player).open();
                } else {
                    manager.openDiscordLinkForm(player);
                }
            });
        }

        for (MainMenu.Category cat : MainMenu.Category.values()) {
            String badge = (cat == MainMenu.Category.TELEPORT && pendingTpa > 0)
                    ? " §6[§e" + pendingTpa + " 筆待回應§6]" : "";
            String title = BedrockFormSupport.toBedrockSafeText(cat.title().replace("&", "§"));
            buttons.add(title + badge + "§r\n§8" + cat.description());
            actions.add(() -> {
                support.playClickSound(player);
                openCategoryForm(player, cat);
            });
        }

        buttons.add("§e§l[個人] 個人資訊儀表板§r\n§8查看身份、遊玩時數、領地額度與綁定狀態");
        actions.add(() -> {
            support.playClickSound(player);
            openPlayerInfoForm(player);
        });

        buttons.add("§b§l[便利] 世界便利功能指南§r\n§8查看本服特色互動與玩法教學");
        actions.add(() -> {
            support.playClickSound(player);
            openConvenienceGuideForm(player);
        });

        var atlasTop = plugin.getLivingAtlasManager();
        if (atlasTop != null && atlasTop.isFeatureEnabled()) {
            double pct = atlasTop.getOverworldCoveragePercent();
            buttons.add("§6§l[地圖] 網頁地圖 (/atlas) §7(" + pct + "%)§r\n§8開啟線上高清實景地圖、開放領地、纜車與 12 週拓荒史");
            actions.add(() -> {
                support.playClickSound(player);
                openLivingAtlasForm(player);
            });
        }

        // 動態渲染玩家個人自訂的 6 格終端底部捷徑
        var scStore = plugin.getTerminalShortcutStore();
        var layout = (scStore != null)
                ? scStore.getLayout(player.getUniqueId())
                : com.kubryan.sfutilitybridge.gui.TerminalShortcut.copyDefaultLayout();
        for (var sc : layout) {
            if (sc == null || sc.isEmpty()) {
                continue;
            }
            buttons.add("§7[捷徑] " + BedrockFormSupport.toBedrockSafeText(sc.getDisplayName().replace("&", "§")));
            actions.add(() -> dispatchTerminalShortcut(player, services, sc));
        }

        buttons.add("§6§l[設定] 自訂終端底部捷徑§r\n§8自由更換 6 格捷徑（與 Java 版同步）");
        actions.add(() -> {
            support.playClickSound(player);
            openShortcutEditorForm(player);
        });
        // 關閉選單
        buttons.add("§c§l[關閉] 關閉選單");
        actions.add(() -> support.playClickSound(player));

        // 整合 Java 左排 4 格狀態資訊為基岩版開頭摘要段落
        double playHours = player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 72000.0;
        ClaimManager cm = plugin.getClaimManager();
        String claimText = (cm != null && cm.settings().isEnabled())
                ? cm.getPlayerClaims(player.getUniqueId()).size() + "/" + cm.settings().maxClaimsPerPlayer() + " 塊"
                : "未啟用";
        var mcmmoMgr = plugin.getMcMmoBridgeManager();
        String mcmmoText = (mcmmoMgr != null && mcmmoMgr.isAvailable())
                ? String.valueOf(Math.max(0, mcmmoMgr.getPowerLevel(player)))
                : "未啟用";
        var cleanupMgr = plugin.getItemCleanupManager();
        String cleanupText = (cleanupMgr != null && cleanupMgr.isEnabled())
                ? (cleanupMgr.isPaused() ? "暫停" : com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanupMgr.getRemainingSeconds()))
                : "未啟用";
        AutoRestartManager restartMgr = plugin.getAutoRestartManager();
        String restartText = (restartMgr != null && restartMgr.isFeatureEnabled() && restartMgr.isScheduled())
                ? AutoRestartManager.formatDuration(restartMgr.getRemainingSeconds())
                : "未排程";
        QuestManager qm = plugin.getQuestManager();
        int readyQuests = (qm != null && qm.isFeatureEnabled()) ? qm.getReadyToClaimCount(player) : 0;
        String header = "§7個人：§f" + String.format(Locale.ROOT, "%.1fh", playHours)
                + " §8｜ §7領地：§a" + claimText
                + " §8｜ §7戰力：§e" + mcmmoText
                + "\n§7在線：§f" + Bukkit.getOnlinePlayers().size() + "/" + Bukkit.getMaxPlayers()
                + " §8｜ §7掃地：§a" + cleanupText
                + " §8｜ §7重啟：§e" + restartText
                + (pendingTpa > 0 || readyQuests > 0
                ? "\n§6待處理：§eTPA " + pendingTpa + " 筆 §8｜ §a任務可領 " + readyQuests + " 項"
                : "\n§a目前無待處理項目");

        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §b§l主選單",
                header + "\n\n§7請選擇分類或直接使用下方捷徑：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    boolean openCategoryForm(Player player, MainMenu.Category category) {
        if (!support.isMainMenuFormsEnabled() || !support.isAvailableFor(player) || category == null) {
            return false;
        }

        ServiceManager services = plugin.getServiceManager();
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        switch (category) {
            case TELEPORT -> {
                HomeService homeService = services.getHomeService();
                if (homeService.isEnabled()) {
                    int homeCount = homeService.getHomeEntries(player).size();
                    buttons.add("§2§l[家園] 家園系統§r\n§8已設定 " + homeCount + " 個個人家園");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new HomeMenu(plugin, player).open();
                    });
                }

                if (services.getTeleportService().isEnabled()) {
                    TpaRequestManager tpaManager = plugin.getTpaRequestManager();
                    int pendingCount = (tpaManager != null && tpaManager.isFeatureEnabled())
                            ? tpaManager.getPendingRequests(player.getUniqueId()).size()
                            : 0;
                    String tpTitle = pendingCount > 0
                            ? "§b§l[傳送] 傳送系統 §6[§e" + pendingCount + " 筆待回應§6]"
                            : "§b§l[傳送] 傳送系統";
                    buttons.add(tpTitle + "§r\n§8發送 TPA / TPAHere 或回應傳送請求");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new TeleportMenu(plugin, player).open();
                    });
                }

                WarpService warpService = services.getWarpService();
                if (warpService.isEnabled()) {
                    int warpCount = warpService.getWarpEntries(player).size();
                    buttons.add("§e§l[地標] 地點管理§r\n§8瀏覽與建立公開地標（共 " + warpCount + " 個）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new WarpMenu(plugin, player).open();
                    });
                }

                if (services.getBackService().isEnabled()) {
                    buttons.add("§d§l[返回] 返回上個位置§r\n§8回到上一次傳送或死亡地點");
                    actions.add(() -> support.executeServiceAction(
                            player,
                            "back",
                            () -> services.getBackService().teleportBack(player)
                    ));
                }

                RtpService rtpService = services.getRtpService();
                if (rtpService.isEnabled()) {
                    int freeLeft = rtpService.getRemainingFreeUses(player);
                    int maxFree = rtpService.getMaxFreeUses();
                    int storedUses = rtpService.getStoredUses(player);
                    int diamondCost = rtpService.getDiamondCost();
                    int ownedDiamonds = rtpService.countAvailableDiamonds(player);
                    String rtpSub;
                    if (freeLeft > 0) {
                        rtpSub = "§8免費 " + freeLeft + "/" + maxFree + " 次 · 預存 " + storedUses + " 次（鑽石 " + ownedDiamonds + " 顆）";
                    } else if (storedUses > 0) {
                        rtpSub = "§8預存 " + storedUses + " 次可用 · 點擊傳送或預存鑽石";
                    } else {
                        rtpSub = "§8每次 " + diamondCost + " 鑽（背包 " + ownedDiamonds + " 顆）· 可預存次數";
                    }
                    buttons.add("§6§l[RTP] 隨機傳送與預存§r\n" + rtpSub);
                    actions.add(() -> {
                        support.playClickSound(player);
                        if (!manager.openRtpForm(player)) {
                            new com.kubryan.sfutilitybridge.gui.RtpMenu(plugin, player).open();
                        }
                    });
                }

                WaypointManager waypointManager = plugin.getWaypointManager();
                if (waypointManager != null && waypointManager.isFeatureEnabled()) {
                    int wpCount = waypointManager.getWaypoints(player.getUniqueId()).size();
                    buttons.add("§b§l[導航] 個人探索路徑點§r\n§8已記錄 " + wpCount + " / " + waypointManager.getMaxWaypointsPerPlayer() + " 個羅盤地標");
                    actions.add(() -> {
                        support.playClickSound(player);
                        if (!manager.openWaypointForm(player)) {
                            new WaypointMenu(plugin, player).open();
                        }
                    });
                }

                var compassMgr = plugin.getBiomeCompassManager();
                if (compassMgr != null && compassMgr.isEnabled()) {
                    boolean hasCompass = false;
                    for (org.bukkit.inventory.ItemStack it : player.getInventory().getContents()) {
                        if (compassMgr.isBiomeCompass(it)) { hasCompass = true; break; }
                    }
                    buttons.add("§b§l[指南針] 生態域指南針§r\n§8" + (hasCompass ? "已持有 · 點擊搜尋生態域與遺蹟" : "請先於黏液指南「建築與探索工具」合成"));
                    boolean finalHasCompass = hasCompass;
                    actions.add(() -> {
                        if (finalHasCompass) {
                            support.playClickSound(player);
                            compassMgr.openMenu(player);
                        } else {
                            support.playErrorSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 請先於黏液科技指南「&f建築與探索工具&e」分類合成專屬道具後再使用！"));
                        }
                    });
                }
            }
            case SURVIVAL -> {
                ClaimManager claimManager = plugin.getClaimManager();
                if (claimManager != null && claimManager.settings().isEnabled()) {
                    int landCount = claimManager.getPlayerClaims(player.getUniqueId()).size();
                    long remainArea = claimManager.getRemainingArea(player.getUniqueId());
                    buttons.add("§a§l[領地] 領地管理§r\n§8已擁有 " + landCount + " 塊 · 剩餘 " + remainArea + " 格額度");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openLandForm(player);
                    });
                }

                var squadModule = plugin.getSquadModule();
                if (squadModule != null && squadModule.getManager().isEnabled()) {
                    var sqOpt = squadModule.getManager().getPlayerSquad(player.getUniqueId());
                    String sqSub = sqOpt
                            .map(sq -> "§a目前小隊：" + BedrockFormSupport.toBedrockSafeText(sq.name()))
                            .orElse("§8尚未加入小隊 · 單擊建立或接受邀請");
                    buttons.add("§b§l[小隊] 統一小隊｜共居群組§r\n" + sqSub);
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openSquadHome(player);
                    });
                }

                var soulMgr = plugin.getSoulProjectionManager();
                if (soulMgr != null && soulMgr.isFeatureEnabled() && player.hasPermission("sfutilitybridge.soul")) {
                    boolean projecting = soulMgr.isProjecting(player);
                    buttons.add(projecting
                            ? "§b§l[靈魂] 立即回魂 §7[§a出竅中§7]§r\n§8點擊返回真身位置"
                            : "§3§l[靈魂] 靈魂出竅 §7[§8未啟動§7]§r\n§8自由飛行查看建築與機器（最遠 " + (int) Math.round(soulMgr.getMaxDistance()) + " 格）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        soulMgr.toggle(player);
                    });
                }

                AutoSortManager sortManager = plugin.getAutoSortManager();
                if (sortManager != null && sortManager.isFeatureEnabled()) {
                    buttons.add("§e§l[整理] 一鍵整理背包§r\n§8立即依分類順序整理主背包（9～35 格）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                            support.playErrorSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法整理背包，請先回魂！");
                            return;
                        }
                        boolean changed = sortManager.sortPlayerMainInventory(player);
                        BaseMenu.sendConfigMessage(plugin, player,
                                changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                                changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。");
                    });
                }

                XpBankManager xpBank = plugin.getXpBankManager();
                if (xpBank != null && xpBank.isFeatureEnabled()) {
                    int balance = xpBank.getBalance(player.getUniqueId());
                    buttons.add("§e§l[銀行] 隨身經驗銀行§r\n§8存摺餘額：" + String.format(Locale.ROOT, "%,d", balance) + " 點 · 點擊存入或提領");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openXpBankForm(player);
                    });
                }

                var anvilManager = plugin.getAnvilPenaltyManager();
                if (anvilManager != null && anvilManager.isFeatureEnabled()) {
                    buttons.add("§6§l[鐵砧] 鐵砧懲罰查詢 §7[/rct]§r\n§8查詢主手裝備／附魔書懲罰等級（本服已解除 40 級上限）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        player.performCommand("rct");
                    });
                }

                buttons.add("§a§l[副手] 快捷交換主／副手物品 §7[/offhand]§r\n§8手機基岩版免按 F 鍵一鍵交換主副手");
                actions.add(() -> {
                    support.playClickSound(player);
                    com.kubryan.sfutilitybridge.command.OffhandCommand.swapOffhand(player);
                });
            }
            case SLIMEFUN -> {
                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    buttons.add("§a§l[指南] 黏液科技指南書§r\n§8免攜帶實體書，隨時一鍵開啟指南");
                    actions.add(() -> {
                        support.playClickSound(player);
                        SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                    });
                }

                if (plugin.getConfig().getBoolean("research.enabled", true)) {
                    buttons.add("§d§l[研究] 科技研究助手§r\n§8檢視並一鍵解鎖黏液科技研究");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new ResearchMenu(plugin, player).open();
                    });
                }

                TutorialManager tutorialManager = plugin.getTutorialManager();
                if (tutorialManager != null && tutorialManager.isFeatureEnabled()) {
                    int read = tutorialManager.countReadChapters(player);
                    int total = tutorialManager.getAllChapters().size();
                    buttons.add("§6§l[教學] Slimefun 新手教學§r\n§8已讀 " + read + " / " + total + " 章 · 主線 12 章＋全擴充導覽");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openTutorialHomeForm(player);
                    });
                }

                if (plugin.getMultiblockHologramManager() != null) {
                    buttons.add("§b§l[投影] 多方塊全息投影 (Ponder)§r\n§8免板手 3D 逐格組裝教學動畫 (/ponder)");
                    actions.add(() -> {
                        support.playClickSound(player);
                        if (!manager.openPonderForm(player)) {
                            new com.kubryan.sfutilitybridge.multiblock.PonderMenu(plugin, player).open();
                        }
                    });
                }

                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    int bpCount = BackpackQuickService.findBackpacks(player).size();
                    buttons.add("§e§l[背包] 快速開啟黏液背包 §7(" + bpCount + " 個)§r\n§8免放快捷欄直接開啟（單一背包直接開／多個選單選擇）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        BackpackQuickService.quickOpen(plugin, player);
                    });
                }

                MaterialPlannerManager plannerManager = plugin.getMaterialPlannerManager();
                if (plannerManager != null && plannerManager.isFeatureEnabled()) {
                    int savedCount = plannerManager.getSavedPlans(player).size();
                    buttons.add("§b§l[規劃] 製作材料規劃器§r\n§8已保存 " + savedCount + " 筆規劃 · 直接／基礎材料與背包缺料計算");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openPlannerHomeForm(player);
                    });
                }

                var conveyorManager = plugin.getConveyorManager();
                if (conveyorManager != null && conveyorManager.isFeatureEnabled()) {
                    int beltCount = conveyorManager.getRepository().countByOwner(player.getUniqueId());
                    int discCount = conveyorManager.countDisconnectedFor(player.getUniqueId());
                    buttons.add("§6§l[物流] 視覺輸送帶 §7(" + beltCount + " 條)§r\n§8Create 風格 3D 純視覺覆蓋層 (/conveyor)"
                            + (discCount > 0 ? " · §c斷線 " + discCount : ""));
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openConveyorListForm(player);
                    });
                }
            }
            case LIFESTYLE -> {
                var furnMgr = plugin.getFurnitureManager();
                if (furnMgr != null && furnMgr.isEnabled()) {
                    int totalFurn = furnMgr.getRegistry().catalogDefinitions().size();
                    boolean layoutOn = furnMgr.isLayoutMode(player);
                    buttons.add("§6§l[傢俱] 傢俱裝潢圖鑑 §7(" + totalFurn + " 款)§r\n§8佈置模式：" + (layoutOn ? "§a開" : "§7關")
                            + " §8· 查看 5 大主題傢俱與快速切換佈置模式");
                    actions.add(() -> {
                        support.playClickSound(player);
                        furnMgr.openCatalogUI(player, com.kubryan.sfutilitybridge.furniture.FurnitureCategory.LIVING_ROOM);
                    });
                }

                var musicMod = plugin.getMusicModule();
                if (musicMod != null && musicMod.isEnabled()) {
                    var pb = musicMod.getCoordinator().getActivePlayback(player.getUniqueId());
                    String sub = pb.isPlaying() ? "播放中 · 點擊控制與選曲" : "點擊開啟音樂播放器 (/music)";
                    buttons.add("§d§l[音樂] ♪ 音樂播放器§r\n§8" + sub);
                    actions.add(() -> {
                        support.playClickSound(player);
                        musicMod.openMenu(player);
                    });
                }

                var lightManager = plugin.getLightBlockManager();
                if (lightManager != null && lightManager.isFeatureEnabled()) {
                    boolean visionOn = lightManager.isVisionEnabled(player);
                    buttons.add(visionOn
                            ? "§e§l[光源] 周圍光源顯示 §7[§a開啟中§7]§r\n§8點擊關閉（/sfu light · 半徑 " + lightManager.getVisionRadius() + " 格）"
                            : "§e§l[光源] 周圍光源顯示 §7[§8已關閉§7]§r\n§8點擊開啟顯示周圍隱形光源與準星亮度（/sfu light）");
                    actions.add(() -> {
                        lightManager.toggleVision(player);
                        openCategoryForm(player, MainMenu.Category.LIFESTYLE);
                    });
                }

                HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager != null && animManager.isFeatureEnabled()) {
                    var curTheme = animManager.getTheme(player);
                    boolean animOn = animManager.isAnimationEnabledFor(player);
                    buttons.add("§b§l[動畫] 傳送動畫主題 §7[" + (animOn ? "§a" + curTheme.displayName() : "§c已關閉") + "§7]§r\n§8切換 10 種傳送特效、配色與 3 秒原地預覽");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openTeleportAnimationForm(player);
                    });
                }

                var elevMgr = plugin.getElevatorManager();
                if (elevMgr != null && elevMgr.isFeatureEnabled()) {
                    int elevCount = elevMgr.getAccessibleShaftsFor(player).size();
                    buttons.add("§b§l[電梯] 平滑實體電梯 §7(" + elevCount + " 部)§r\n§8雙開滑門、3×3／2×2 井道與 2× 電力超頻 (/elevator)");
                    actions.add(() -> {
                        support.playClickSound(player);
                        elevMgr.openOverviewUI(player);
                    });
                }

                var curGuiTheme = com.kubryan.sfutilitybridge.gui.GuiTheme.readFor(plugin, player);
                buttons.add("§d§l[外觀] 選單外觀主題 §7[" + curGuiTheme.plainName() + "§7]§r\n§8自訂箱子介面邊框與分隔線配色（5 套高對比主題）");
                actions.add(() -> {
                    support.playClickSound(player);
                    openGuiThemeForm(player);
                });

                var poseMgr = plugin.getPoseManager();
                if (poseMgr != null && poseMgr.isFeatureEnabled()) {
                    buttons.add("§d§l[動作] 原地坐下 §7[/sit]§r\n§8原地坐下休息（也可空手右鍵樓梯／半磚／地毯）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        poseMgr.toggleSitInPlace(player);
                    });
                }
            }
            case COLLECTION -> {
                QuestManager questManager = plugin.getQuestManager();
                if (questManager != null && questManager.isFeatureEnabled()) {
                    int claimed = questManager.getClaimedCount(player.getUniqueId());
                    int total = questManager.getTotalQuestCount();
                    buttons.add("§6§l[任務] SFU 開荒任務書§r\n§8已完成 " + claimed + " / " + total + " 項開荒導引");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new QuestMenu(plugin, player).open();
                    });
                }

                var fishingMgr = plugin.getFishingManager();
                if (fishingMgr != null && fishingMgr.isFeatureEnabled()) {
                    int unlockedFish = fishingMgr.getRepository().getUniqueUnlockedCount(player.getUniqueId());
                    int totalFish = com.kubryan.sfutilitybridge.fishing.FishSpecies.getActiveSpecies().size();
                    buttons.add("§3§l[釣魚] 生態釣魚圖鑑 §7(" + unlockedFish + "/" + totalFish + ")§r\n§8查看各生態域魚池、最大尺寸紀錄與稱號");
                    actions.add(() -> {
                        support.playClickSound(player);
                        fishingMgr.openCodex(player);
                    });
                }

                var gourmetMgr = plugin.getGourmetCodexManager();
                if (gourmetMgr != null && gourmetMgr.isEnabled()) {
                    int unlockedDish = gourmetMgr.getUnlockedCount(player.getUniqueId());
                    int totalDish = gourmetMgr.getTotalCount();
                    buttons.add("§6§l[美食] 美食料理圖鑑 §7(" + unlockedDish + "/" + totalDish + ")§r\n§8跨插件料理收集進度與純外觀里程碑稱號");
                    actions.add(() -> {
                        support.playClickSound(player);
                        gourmetMgr.openCodex(player);
                    });
                }

                var mcmmoMgr = plugin.getMcMmoBridgeManager();
                if (mcmmoMgr != null && mcmmoMgr.isAvailable()) {
                    int power = mcmmoMgr.getPowerLevel(player);
                    buttons.add("§6§l[技能] mcMMO 技能總覽 §7(戰力 " + (power >= 0 ? power : "...") + ")§r\n§8查看 13 項技能等級、全服排行與個人排名");
                    actions.add(() -> {
                        support.playClickSound(player);
                        openMcMmoForm(player);
                    });
                }

                buttons.add("§6§l[排行] 🏆 榮譽排行榜 (/rank)§r\n§8mcMMO 戰力、遊玩時數、釣魚／美食圖鑑與任務 Top 10");
                actions.add(() -> {
                    support.playClickSound(player);
                    openHonorLeaderboardForm(player, null);
                });

                var atlasMgr = plugin.getLivingAtlasManager();
                if (atlasMgr != null && atlasMgr.isFeatureEnabled()) {
                    double pct = atlasMgr.getOverworldCoveragePercent();
                    buttons.add("§6§l[圖誌] 活體拓荒圖誌 (/atlas) §7(" + pct + "%)§r\n§8查看全服生態域探索覆蓋、交通廊道、開放領地與 12 週熱力地圖");
                    actions.add(() -> {
                        support.playClickSound(player);
                        openLivingAtlasForm(player);
                    });
                }
            }
            case SETTINGS -> {
                var prefsMgr = plugin.getPlayerPreferencesManager();
                if (prefsMgr != null) {
                    buttons.add("§b§l[總控] ⚙ 個人功能總控面板 §7(" + prefsMgr.getAvailableKeys().size() + " 項開關)§r\n§8穿透標籤、梯子速滑、雙扇門、工具防誤改、界伏盒、砍樹、HUD 一頁全控！");
                    actions.add(() -> {
                        support.playClickSound(player);
                        openPreferencesHubForm(player);
                    });
                }

                var lockMgr = plugin.getSlotLockManager();
                if (lockMgr != null && lockMgr.isFeatureEnabled()) {
                    int lockedCount = lockMgr.countLocked(player);
                    buttons.add("§6§l[鎖格] 🔒 快捷欄防誤丟鎖定 §7(" + lockedCount + "/10)§r\n§8鎖定常用快捷欄與副手，防誤按 Q 丟棄與開箱誤轉移（/sl）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openSlotLockForm(player);
                    });
                }

                AutoSortManager sortManager = plugin.getAutoSortManager();
                if (sortManager != null && sortManager.isFeatureEnabled()) {
                    AutoSortManager.PlayerSortSettings sortSettings = sortManager.getSettings(player);
                    buttons.add("§e§l[整理] 自動整理設定§r\n§8背包：" + (sortSettings.inventoryAutoSort() ? "§a開" : "§c關")
                            + " §8· 容器：" + (sortSettings.containerAutoSort() ? "§a開" : "§c關") + " · 點擊調整分類順序");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new AutoSortMenu(plugin, player).open();
                    });
                }

                TrashFilterManager filterManager = plugin.getTrashFilterManager();
                if (filterManager != null && filterManager.isFeatureEnabled()) {
                    boolean filterOn = filterManager.isFilterEnabledFor(player);
                    int entryCount = filterManager.getEntries(player).size();
                    buttons.add("§6§l[過濾] 隨身雜物過濾器 §7[" + (filterOn ? "§a開啟" : "§c暫停") + "§7]§r\n§8管理自動銷毀清單（目前 " + entryCount + " 項規則）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new TrashFilterMenu(plugin, player).open();
                    });
                }

                SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
                if (sidebarManager != null && sidebarManager.isFeatureEnabled()) {
                    boolean sbOn = sidebarManager.isSidebarEnabledFor(player);
                    int enabledCount = sidebarManager.getEnabledModuleCount(player);
                    int totalCount = sidebarManager.getAdminEnabledModuleCount();
                    buttons.add("§3§l[記分板] 探索資訊記分板 §7[" + (sbOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8已開 "
                            + enabledCount + "/" + totalCount + " 項模組 · 點擊自訂顯示內容");
                    actions.add(() -> {
                        support.playClickSound(player);
                        new ScoreboardSettingsMenu(plugin, player).open();
                    });
                }

                // 「自訂終端底部捷徑」已常駐於主選單首頁；「傳送動畫／選單主題」已移至「生活與裝潢」分類
            }
            case ACCOUNT -> {
                ResearchSyncManager syncManager = plugin.getResearchSyncManager();
                if (syncManager != null && syncManager.isFeatureEnabled()) {
                    Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
                    String syncSubtitle = linkedOpt
                            .map(acc -> "§a已綁定：" + BedrockFormSupport.toBedrockSafeText(acc.partnerName()) + " §8(點擊同步或管理)")
                            .orElse("§8尚未綁定 · 點擊產生或輸入 6 位數配對碼");
                    buttons.add("§5§l[同步] 科技研究同步§r\n" + syncSubtitle);
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openResearchSyncForm(player);
                    });
                }

                LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
                if (invManager != null && invManager.isFeatureEnabled()) {
                    buttons.add("§e§l[互通] 跨帳號背包§r\n§8開啟雙向綁定帳號的 54 格互通背包");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openLinkedInventoryForm(player);
                    });
                }

                DiscordBridgeManager discordManager = plugin.getDiscordBridgeManager();
                if (discordManager != null && discordManager.isFeatureEnabled()
                        && discordManager.getLinkManager() != null && discordManager.getLinkManager().isAvailable()) {
                    Optional<DiscordLinkRepository.DiscordLinkRecord> dcLinked =
                            discordManager.getLinkManager().getCachedByMcUuid(player.getUniqueId());
                    String dcSub = dcLinked
                            .map(rec -> "§a已綁定：" + BedrockFormSupport.toBedrockSafeText(rec.discordName()))
                            .orElse("§8尚未綁定 · 點擊產生 6 位數配對碼");
                    buttons.add("§9§l[Discord] Discord 帳號綁定§r\n" + dcSub);
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openDiscordLinkForm(player);
                    });
                } else {
                    buttons.add("§7§l[Discord] Discord 帳號綁定§r\n§8目前尚未啟用（需先開啟 discord.yml 與資料庫）");
                    actions.add(() -> {
                        support.playErrorSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.discord-disabled",
                                "&eDiscord 雙向連通功能目前尚未啟用。");
                    });
                }

                ResourcePackManager packManager = plugin.getResourcePackManager();
                if (packManager != null && packManager.isFeatureEnabled() && packManager.isConfigured()) {
                    buttons.add("§d§l[材質包] 附加材質包資訊§r\n§8基岩版由 Geyser 自動載入，無需手動套用 Java 包");
                    actions.add(() -> {
                        support.playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&d[材質包] &7基岩版材質包由 Geyser 自動發送，無需手動套用 Java 版附加材質包。"));
                    });
                }

                var afkMgr = plugin.getAfkProtectionManager();
                if (afkMgr != null && afkMgr.isEnabled()) {
                    boolean isAfk = afkMgr.isAfk(player);
                    String mode = afkMgr.isUsingEssentials() ? "EssentialsX 連動" : "內建備援";
                    buttons.add("§7§l[AFK] 智慧 AFK 掛機保護§r\n§8" + (isAfk ? "掛機中" : "在線活動中") + " · " + mode);
                    actions.add(() -> {
                        support.playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText(afkMgr.formatStatusLine(player)));
                        openCategoryForm(player, category);
                    });
                }

                var jei = plugin.getJeiBridgeModule();
                if (jei != null && jei.isEnabled()) {
                    buttons.add("§a§l[JEI] 純伺服器端 JEI 協議橋接§r\n§8已啟用 · Java 端點「+」一鍵擺料（不影響基岩版）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&a[JEI 協議橋接] &7狀態：&a已啟用 &8｜ &7供 Java 端 Fabric／NeoForge JEI 使用，不影響基岩版體驗。"));
                        openCategoryForm(player, category);
                    });
                }
            }
        }

        buttons.add("§7返回分類主選單");
        actions.add(() -> {
            support.playClickSound(player);
            openMainForm(player);
        });

        String cleanTitle = BedrockFormSupport.toBedrockSafeText(category.title());
        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §b§l" + cleanTitle,
                "§7" + category.description() + "：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                () -> openMainForm(player)
        );
    }

    private void openRightClickHarvestForm(Player player) {
        RightClickHarvestManager harvestManager = plugin.getRightClickHarvestManager();
        if (harvestManager == null || !harvestManager.isFeatureEnabled()) {
            support.playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e右鍵收割農作物目前尚未啟用。");
            return;
        }
        boolean harvestOn = harvestManager.isHarvestEnabledFor(player);
        boolean skipSeeds = harvestManager.isSkipSeedsEnabledFor(player);

        String content = "§a§l■ 右鍵收割農作物設定\n"
                + "§7右鍵收割：" + (harvestOn ? "§a已開啟" : "§c已關閉") + "\n"
                + "§7收穫不掉種子：" + (skipSeeds ? "§a已開啟 §8(自動過濾多餘種子)" : "§7已關閉 §8(正常掉落種子)");

        List<String> buttons = List.of(
                "§a§l[開關] 右鍵收割農作物 §7[" + (harvestOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8點擊切換右鍵成熟作物自動收割並補種",
                "§e§l[種子] 收穫時不掉種子 §7[" + (skipSeeds ? "§a已開啟" : "§7已關閉") + "§7]§r\n§8開啟後僅掉落作物，過濾小麥／甜菜／黏液種子",
                "§7返回生存與背包"
        );
        support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §a§l右鍵收割設定",
                content,
                buttons,
                clicked -> {
                    switch (clicked) {
                        case 0 -> {
                            boolean next = harvestManager.toggleHarvest(player);
                            support.playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    next ? "messages.right-click-harvest-enabled" : "messages.right-click-harvest-disabled",
                                    next ? "&a已開啟農作物右鍵收割與自動補種。" : "&e已關閉農作物右鍵收割。");
                            openRightClickHarvestForm(player);
                        }
                        case 1 -> {
                            boolean next = harvestManager.toggleSkipSeeds(player);
                            support.playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    next ? "messages.right-click-harvest-skip-seeds-enabled" : "messages.right-click-harvest-skip-seeds-disabled",
                                    next
                                            ? "&a已開啟「收穫不掉種子」（右鍵收割時將自動過濾多餘種子）。"
                                            : "&e已關閉「收穫不掉種子」（右鍵收割將恢復正常掉落種子）。");
                            openRightClickHarvestForm(player);
                        }
                        default -> {
                            support.playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.SETTINGS);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SETTINGS)
        );
    }

    private void openPlayerInfoForm(Player player) {
        UUID uuid = player.getUniqueId();
        var idInfo = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.resolveIdentity(player);
        long playMin = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.PLAY_ONE_MINUTE) / (20L * 60L);
        long mobKills = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.MOB_KILLS);
        long deaths = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.DEATHS);
        String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, player.getWorld().getName(), true));
        Location loc = player.getLocation();

        StringBuilder content = new StringBuilder();
        content.append("§b§l■ 身份與連線\n");
        content.append("§7玩家：§f").append(BedrockFormSupport.toBedrockSafeText(player.getName())).append(" §8(基岩版)\n");
        content.append("§7權限組：§e").append(BedrockFormSupport.toBedrockSafeText(idInfo.group())).append("\n");
        content.append("§7前綴：§r").append(BedrockFormSupport.toBedrockSafeText(idInfo.prefix())).append(" §8| §7後綴：§r").append(BedrockFormSupport.toBedrockSafeText(idInfo.suffix())).append("\n");
        content.append("§7位置：§b").append(worldDisplay).append(" §8(").append(loc.getBlockX()).append(", ").append(loc.getBlockY()).append(", ").append(loc.getBlockZ()).append(")\n");
        content.append("§7延遲：§a").append(PlayerPingResolver.getPing(player)).append("ms §8| §7遊玩：§f").append(playMin / 60L).append("h ").append(playMin % 60L).append("m\n\n");

        content.append("§a§l■ 生存與經驗\n");
        content.append("§7等級：§aLv.").append(player.getLevel());
        if (plugin.getXpBankManager() != null && plugin.getXpBankManager().isFeatureEnabled()) {
            content.append(" §8| §7經驗銀行：§e").append(plugin.getXpBankManager().getBalance(uuid)).append(" 點");
        }
        content.append("\n");
        content.append("§7擊殺怪物：§f").append(mobKills).append(" §8| §7死亡次數：§c").append(deaths).append("\n\n");

        content.append("§6§l■ 探索、領地與綁定\n");
        if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            long used = plugin.getClaimManager().getUsedArea(uuid);
            long max = plugin.getClaimManager().getMaxAllowedArea(uuid);
            int claimCount = plugin.getClaimManager().getPlayerClaims(uuid).size();
            content.append("§7領地：§a").append(claimCount).append(" 塊 §8| §7額度：§e").append(used).append("/").append(max).append(" 格\n");
        }
        if (plugin.getQuestManager() != null && plugin.getQuestManager().isFeatureEnabled()) {
            content.append("§7開荒任務：§e").append(plugin.getQuestManager().getClaimedCount(uuid))
                    .append(" / ").append(plugin.getQuestManager().getTotalQuestCount()).append("\n");
        }
        if (plugin.getDiscordBridgeManager() != null && plugin.getDiscordBridgeManager().getLinkManager() != null) {
            String dc = plugin.getDiscordBridgeManager().getLinkManager().getCachedByMcUuid(uuid)
                    .map(rec -> "§b" + BedrockFormSupport.toBedrockSafeText(rec.discordName()))
                    .orElse("§7未綁定");
            content.append("§7Discord：").append(dc).append("\n");
        }

        var fm = plugin.getFurnitureManager();
        var bgm = (fm != null) ? fm.getBoardGameManager() : null;
        boolean hasBoardGame = bgm != null && bgm.isEnabled();
        if (hasBoardGame) {
            content.append("\n§d§l■ 客廳桌遊趣味統計\n");
            var bgStats = bgm.getAllStatsForPlayer(uuid, player.getName());
            for (var type : com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameType.values()) {
                var st = bgStats.get(type);
                content.append("§7").append(type.displayName()).append("：§a").append(st.wins()).append("勝 §c")
                        .append(st.losses()).append("敗 §7").append(st.draws()).append("和 §8| §e最高 ")
                        .append(st.bestStreak()).append(" 連勝");
                if (type == com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameType.MEMORY_MATCH && st.soloBestMoves() > 0) {
                    content.append(" §8| §b最佳 ").append(st.soloBestMoves()).append(" 步");
                }
                content.append("\n");
            }
        }

        List<String> buttons = hasBoardGame
                ? List.of(
                        "§a§l[重新整理] 更新即時數據",
                        "§d§l[桌遊] 客廳桌遊戰績與落子手感",
                        "§e§l[輸出] 印出詳細資訊至聊天欄",
                        "§e◀ 返回終端主選單"
                )
                : List.of(
                        "§a§l[重新整理] 更新即時數據",
                        "§e§l[輸出] 印出詳細資訊至聊天欄",
                        "§e◀ 返回終端主選單"
                );
        support.sendSimpleForm(
                player,
                "§8§l個人資訊儀表板 §7| §f" + BedrockFormSupport.toBedrockSafeText(player.getName()),
                content.toString(),
                buttons,
                idx -> {
                    if (idx == 0) {
                        support.playClickSound(player);
                        openPlayerInfoForm(player);
                    } else if (hasBoardGame && idx == 1) {
                        support.playClickSound(player);
                        manager.openBoardGameStatsForm(player);
                    } else if ((hasBoardGame && idx == 2) || (!hasBoardGame && idx == 1)) {
                        support.executeServiceAction(
                                player,
                                null,
                                () -> plugin.getServiceManager().getPlayerInfoService().showPlayerInfo(player)
                        );
                    } else {
                        support.playClickSound(player);
                        openMainForm(player);
                    }
                },
                () -> openMainForm(player)
        );
    }

    boolean openScoreboardSettingsForm(Player player) {
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        if (sidebarManager == null || !sidebarManager.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        boolean masterOn = sidebarManager.isSidebarEnabledFor(player);
        int enabledCount = sidebarManager.getEnabledModuleCount(player);
        int totalCount = sidebarManager.getAdminEnabledModuleCount();

        ScoreboardModule[] modules = ScoreboardModule.values();
        List<String> buttons = new ArrayList<>(modules.length + 3);
        List<Runnable> actions = new ArrayList<>(modules.length + 3);

        // 1. 總開關
        buttons.add("§3§l[總開關] 探索資訊記分板 §7[" + (masterOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8關閉時保留個人模組選擇，點擊切換顯示");
        actions.add(() -> {
            boolean next = sidebarManager.toggleSidebar(player);
            support.playToggleSound(player, next);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    next ? "messages.sidebar-info-enabled" : "messages.sidebar-info-disabled",
                    next ? "&a已開啟右側探索資訊記分板。" : "&e已關閉右側探索資訊記分板。"
            );
            openScoreboardSettingsForm(player);
        });

        // 2. 11 個模組逐項開關
        for (ScoreboardModule module : modules) {
            boolean adminEnabled = sidebarManager.isModuleAdminEnabled(module);
            if (!adminEnabled) {
                buttons.add("§8§l[已停用] " + module.displayName() + "§r\n§8此模組已被伺服器管理員停用");
                actions.add(() -> {
                    support.playErrorSound(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.sidebar-module-admin-disabled",
                            "&c此計分板模組已被管理員停用。"
                    );
                    openScoreboardSettingsForm(player);
                });
                continue;
            }

            boolean on = sidebarManager.isModuleEnabledFor(player, module);
            buttons.add((on ? "§a§l[開] §f§l" : "§7§l[關] §7") + module.displayName()
                    + "§r\n§8" + module.description());
            actions.add(() -> {
                boolean next = sidebarManager.toggleModule(player, module);
                support.playToggleSound(player, next);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.sidebar-module-enabled" : "messages.sidebar-module-disabled",
                        next ? "&a已開啟計分板模組：&f%module%" : "&e已關閉計分板模組：&f%module%",
                        text -> text.replace("%module%", module.displayName())
                );
                openScoreboardSettingsForm(player);
            });
        }

        // 3. 恢復預設
        buttons.add("§e§l[重設] 恢復預設設定§r\n§8恢復總開關與 5 項預設顯示模組");
        actions.add(() -> {
            sidebarManager.resetPlayerSettings(player);
            support.playSuccessSound(player);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.sidebar-settings-reset",
                    "&a已將右側探索資訊記分板恢復為預設設定。"
            );
            openScoreboardSettingsForm(player);
        });

        // 4. 返回個人設定
        buttons.add("§e◀ 返回個人設定");
        actions.add(() -> {
            support.playClickSound(player);
            openCategoryForm(player, MainMenu.Category.SETTINGS);
        });

        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §3§l計分板設定",
                "§7目前狀態：" + (masterOn ? "§a已開啟" : "§c已關閉")
                        + " §8| §7已啟用模組：§e" + enabledCount + " §7/ §f" + totalCount + " 項\n§7點擊下方項目即可即時切換顯示：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SETTINGS)
        );
    }

    // =========================================================================
    // 自動整理設定原生表單 (Auto Sort Forms)
    // =========================================================================

    boolean openAutoSortForm(Player player) {
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager == null || !sortManager.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        AutoSortManager.PlayerSortSettings s = sortManager.getSettings(player);
        List<String> buttons = List.of(
                "§a§l[開關] 背包自動整理 §7[" + (s.inventoryAutoSort() ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8僅整理主背包（不動快捷欄與裝備），預設關閉",
                "§6§l[開關] 容器自動整理 §7[" + (s.containerAutoSort() ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8開啟箱子、木桶、界伏盒與終界箱時自動整理",
                "§b§l[開關] 空格快捷整理 §7[" + (s.quickSort() ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8Shift + 右鍵點擊空格立即整理該區域",
                "§e§l[順序] 調整大分類排序順序§r\n§8自訂 10 大分類的優先排列順序",
                "§7§l[重設] 恢復預設分類順序§r\n§8將分類順序恢復為系統預設值",
                "§2§l[執行] 立即整理主背包§r\n§8手動整理目前主背包（第 9～35 格）",
                "§e◀ 返回個人設定"
        );

        return support.sendSimpleForm(
                player,
                "§8§lSFU 終端 §7| §e§l自動整理設定",
                "§7整理時僅合併完整資料完全相同的物品，\n§7並永遠保留快捷欄、裝備欄與副手位置不變。",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> {
                            boolean next = sortManager.toggleInventoryAutoSort(player);
                            support.playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    next ? "messages.auto-sort-inv-enabled" : "messages.auto-sort-inv-disabled",
                                    next ? "&a已開啟背包自動整理（僅整理主背包，不動快捷欄）。" : "&e已關閉背包自動整理。"
                            );
                            openAutoSortForm(player);
                        }
                        case 1 -> {
                            boolean next = sortManager.toggleContainerAutoSort(player);
                            support.playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    next ? "messages.auto-sort-container-enabled" : "messages.auto-sort-container-disabled",
                                    next ? "&a已開啟儲存型容器自動整理。" : "&e已關閉儲存型容器自動整理。"
                            );
                            openAutoSortForm(player);
                        }
                        case 2 -> {
                            boolean next = sortManager.toggleQuickSort(player);
                            support.playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    next ? "messages.auto-sort-quick-enabled" : "messages.auto-sort-quick-disabled",
                                    next ? "&a已開啟快捷整理（Shift + 右鍵點擊空格）。" : "&e已關閉快捷整理。"
                            );
                            openAutoSortForm(player);
                        }
                        case 3 -> {
                            support.playClickSound(player);
                            openAutoSortOrderForm(player);
                        }
                        case 4 -> {
                            sortManager.resetCategoryOrder(player);
                            support.playSuccessSound(player);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.auto-sort-order-reset",
                                    "&a已將自動整理大分類順序恢復為預設值。"
                            );
                            openAutoSortForm(player);
                        }
                        case 5 -> {
                            boolean changed = sortManager.sortPlayerMainInventory(player);
                            if (changed) {
                                support.playSuccessSound(player);
                            } else {
                                support.playClickSound(player);
                            }
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                                    changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。"
                            );
                            openAutoSortForm(player);
                        }
                        default -> {
                            support.playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.SETTINGS);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SETTINGS)
        );
    }

    private void openAutoSortOrderForm(Player player) {
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager == null || !sortManager.isFeatureEnabled()) {
            return;
        }

        List<SortCategory> order = sortManager.getCategoryOrder(player);
        List<String> buttons = new ArrayList<>(order.size() + 2);
        List<Runnable> actions = new ArrayList<>(order.size() + 2);

        for (int i = 0; i < order.size(); i++) {
            final int idx = i;
            SortCategory cat = order.get(i);
            int rank = i + 1;
            String moveHint = (rank == 1)
                    ? "§8目前已是第 1 順位（點擊往後移一位）"
                    : "§8點擊優先順序往前移一位";
            buttons.add("§e§l#" + rank + " §f§l" + cat.displayName() + "§r\n" + moveHint);
            actions.add(() -> {
                int delta = (idx == 0) ? 1 : -1;
                if (sortManager.moveCategory(player, idx, delta)) {
                    support.playClickSound(player);
                }
                openAutoSortOrderForm(player);
            });
        }

        buttons.add("§e§l[重設] 恢復預設分類順序");
        actions.add(() -> {
            sortManager.resetCategoryOrder(player);
            support.playSuccessSound(player);
            openAutoSortOrderForm(player);
        });

        buttons.add("§7返回自動整理設定");
        actions.add(() -> {
            support.playClickSound(player);
            openAutoSortForm(player);
        });

        support.sendSimpleForm(
                player,
                "§8§l調整大分類排序順序",
                "§7點擊分類可將其順序往前提升一位（第 1 順位點擊則往後移）：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                () -> openAutoSortForm(player)
        );
    }

    boolean openMcMmoForm(Player player) {
        var mgr = plugin.getMcMmoBridgeManager();
        if (mgr == null || !mgr.isAvailable() || !support.isAvailableFor(player)) {
            return false;
        }
        int power = mgr.getPowerLevel(player);
        StringBuilder sb = new StringBuilder();
        sb.append("§6§l總戰力 (Power Level)：§e").append(power >= 0 ? power : "載入中").append("\n§7────────────────────\n");
        String[][] labels = {
                {"MINING", "採礦"}, {"WOODCUTTING", "伐木"}, {"HERBALISM", "草藥"},
                {"EXCAVATION", "挖掘"}, {"FISHING", "釣魚"}, {"SWORDS", "劍術"},
                {"AXES", "斧術"}, {"ARCHERY", "箭術"}, {"UNARMED", "格鬥"},
                {"ACROBATICS", "特技"}, {"TAMING", "馴獸"}, {"REPAIR", "修理"},
                {"ALCHEMY", "煉金"}
        };
        for (int i = 0; i < labels.length; i++) {
            int lv = mgr.getSkillLevel(player, labels[i][0]);
            sb.append("§f").append(labels[i][1]).append("：§eLv.").append(lv);
            sb.append((i % 2 == 1) ? "\n" : "   §8|   ");
        }
        List<String> buttons = List.of(
                "§b§l完整技能數據 (/mcstats)",
                "§6§l全服戰力排行 (/mctop)",
                "§a§l個人排名查詢 (/mcrank)",
                "§7« 返回收集與任務"
        );
        List<Runnable> actions = List.of(
                () -> { support.playClickSound(player); player.performCommand("mcstats"); },
                () -> { support.playClickSound(player); player.performCommand("mctop"); },
                () -> { support.playClickSound(player); player.performCommand("mcrank"); },
                () -> { support.playClickSound(player); openCategoryForm(player, MainMenu.Category.COLLECTION); }
        );
        return support.sendSimpleForm(player, "§6§l⚔ mcMMO 技能總覽", sb.toString(), buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null);
    }

    boolean openPreferencesHubForm(Player player) {
        var prefsMgr = plugin.getPlayerPreferencesManager();
        if (prefsMgr == null || !support.isAvailableFor(player) || !support.hasCustomToggleSupport()) {
            return false;
        }
        var keys = prefsMgr.getAvailableKeys();
        if (keys.isEmpty()) {
            return false;
        }
        try {
            Object builder = support.newCustomFormBuilder("");
            builder = support.newCustomFormBuilder("§b§l個人功能總控面板");
            for (var key : keys) {
                boolean cur = prefsMgr.get(player, key);
                support.addCustomToggle(builder, "§f" + key.displayName() + " §8(" + key.description() + ")", cur);
            }
            Consumer<Object> validHandler = response -> {
                try {
                    java.util.Map<com.kubryan.sfutilitybridge.preferences.PreferenceKey, Boolean> updates =
                            new java.util.EnumMap<>(com.kubryan.sfutilitybridge.preferences.PreferenceKey.class);
                    for (int i = 0; i < keys.size(); i++) {
                        boolean val = support.readCustomToggle(response, i);
                        updates.put(keys.get(i), val);
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) return;
                        prefsMgr.applyBatch(player, updates);
                        support.playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&a已儲存你的所有個人功能開關設定！"));
                        openCategoryForm(player, MainMenu.Category.SETTINGS);
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理個人功能總控表單失敗", t);
                }
            };
            Runnable closedHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openCategoryForm(player, MainMenu.Category.SETTINGS);
                }
            });
            support.sendCustomForm(player, builder, validHandler, closedHandler);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送個人功能總控表單失敗", t);
            return false;
        }
    }

    private void dispatchTerminalShortcut(
            Player player,
            ServiceManager services,
            com.kubryan.sfutilitybridge.gui.TerminalShortcut sc
    ) {
        support.playClickSound(player);
        switch (sc) {
            case HOME -> manager.openHomeForm(player);
            case BACK -> support.executeServiceAction(player, "back", () -> services.getBackService().teleportBack(player));
            case SOUL_PROJECTION -> {
                var sm = plugin.getSoulProjectionManager();
                if (sm != null && sm.isFeatureEnabled()) sm.toggle(player);
            }
            case SF_GUIDE -> {
                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                }
            }
            case QUICK_SORT -> {
                var sortMgr = plugin.getAutoSortManager();
                if (sortMgr != null && sortMgr.isFeatureEnabled()) {
                    if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                        support.playErrorSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法整理背包，請先回魂！");
                        return;
                    }
                    boolean changed = sortMgr.sortPlayerMainInventory(player);
                    BaseMenu.sendConfigMessage(plugin, player,
                            changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                            changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。");
                }
            }
            case SHULKER_OPEN -> {
                var shulkerMgr = plugin.getShulkerOpenInHandManager();
                if (shulkerMgr != null && shulkerMgr.isFeatureEnabled()) {
                    shulkerMgr.tryOpenMainHandShulker(player, true);
                }
            }
            case TELEPORT -> manager.openTeleportForm(player);
            case WARP -> manager.openWarpForm(player);
            case RTP -> {
                RtpService rtpService = services.getRtpService();
                boolean canTeleport = rtpService.isEnabled() && (
                        rtpService.getRemainingFreeUses(player) > 0
                                || rtpService.getStoredUses(player) > 0
                                || rtpService.getDiamondCost() <= 0
                                || rtpService.countAvailableDiamonds(player) >= rtpService.getDiamondCost()
                );
                if (canTeleport) {
                    support.executeServiceAction(player, "rtp", () -> rtpService.randomTeleport(player));
                } else {
                    manager.openRtpForm(player);
                }
            }
            case WAYPOINTS -> manager.openWaypointForm(player);
            case LAND -> manager.openLandForm(player);
            case MCMMO -> openMcMmoForm(player);
            case FISHING -> manager.openFishingCodexForm(player);
            case GOURMET -> {
                var gm = plugin.getGourmetCodexManager();
                if (gm != null && gm.isEnabled()) gm.openCodex(player);
            }
            case MUSIC -> {
                var mm = plugin.getMusicModule();
                if (mm != null && mm.isEnabled()) mm.openMenu(player);
            }
            case SQUAD -> manager.openSquadHome(player);
            case BIOME_COMPASS -> {
                var bc = plugin.getBiomeCompassManager();
                if (bc != null && bc.isEnabled()) {
                    boolean ownsCompass = false;
                    for (org.bukkit.inventory.ItemStack st : player.getInventory().getContents()) {
                        if (bc.isBiomeCompass(st)) {
                            ownsCompass = true;
                            break;
                        }
                    }
                    if (!ownsCompass) {
                        support.playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 請先於黏液指南合成並隨身攜帶「生態域指南針」！"));
                    } else {
                        bc.openMenu(player);
                    }
                }
            }
            case QUESTS -> new QuestMenu(plugin, player).open();
            case PREFERENCES -> openPreferencesHubForm(player);
            case AUTO_SORT -> openAutoSortForm(player);
            case TRASH_FILTER -> new TrashFilterMenu(plugin, player).open();
            case XP_BANK -> manager.openXpBankForm(player);
            case QUICK_BACKPACK -> BackpackQuickService.quickOpen(plugin, player);
            case MATERIAL_PLANNER -> manager.openPlannerHomeForm(player);
            case TUTORIAL -> manager.openTutorialHomeForm(player);
            case PONDER -> {
                if (!manager.openPonderForm(player)) {
                    new com.kubryan.sfutilitybridge.multiblock.PonderMenu(plugin, player).open();
                }
            }
            case FLUX -> {
                var flux = plugin.getFluxEnergyManager();
                if (flux != null && flux.isFeatureEnabled()) {
                    flux.openRemoteOverview(player);
                }
            }
            case RANK -> {
                if (!manager.openHonorLeaderboardForm(player, null)) {
                    new com.kubryan.sfutilitybridge.ranking.HonorLeaderboardMenu(plugin, player).open();
                }
            }
            case SIGN_WAYPOINT -> {
                var swm = plugin.getSignWaypointManager();
                if (swm != null && swm.isFeatureEnabled()) {
                    org.bukkit.block.Block target = player.getTargetBlockExact(6);
                    if (target != null && target.getState() instanceof org.bukkit.block.Sign sign) {
                        org.bukkit.block.sign.Side side = com.kubryan.sfutilitybridge.signwaypoint.SignWaypointManager.resolveTargetSide(sign, player);
                        if (swm.canEditSign(player, target, swm.storage().getCreator(sign, side))) {
                            swm.openInteractiveWizard(player, target, side);
                            return;
                        }
                    }
                    player.performCommand("signwp help");
                }
            }
            case CONVENIENCE_GUIDE -> openConvenienceGuideForm(player);
            default -> {}
        }
    }
    boolean openShortcutEditorForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var store = plugin.getTerminalShortcutStore();
        if (store == null) {
            return false;
        }
        var layout = store.getLayout(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        for (int i = 0; i < com.kubryan.sfutilitybridge.gui.TerminalShortcut.SLOT_COUNT; i++) {
            var sc = layout[i];
            buttons.add("#" + (i + 1) + "：" + BedrockFormSupport.toBedrockSafeText(sc.getDisplayName().replace("&", "§")));
        }
        buttons.add("§c一鍵還原預設捷徑");
        buttons.add("§e返回終端主選單");
        return support.sendSimpleForm(
                player,
                "§6§l✦ 自訂終端底部捷徑",
                "選擇要修改的捷徑槽位（若選到已在別格的功能會自動互換）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < com.kubryan.sfutilitybridge.gui.TerminalShortcut.SLOT_COUNT) {
                        openShortcutPickerForm(player, idx);
                    } else if (idx == com.kubryan.sfutilitybridge.gui.TerminalShortcut.SLOT_COUNT) {
                        store.reset(player.getUniqueId());
                        support.playClickSound(player);
                        player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&a[終端捷徑] 已還原為預設底部捷徑！"));
                        openShortcutEditorForm(player);
                    } else {
                        openMainForm(player);
                    }
                },
                () -> openMainForm(player)
        );
    }

    private void openShortcutPickerForm(Player player, int slotIndex) {
        var store = plugin.getTerminalShortcutStore();
        if (store == null) {
            return;
        }
        var candidates = com.kubryan.sfutilitybridge.gui.TerminalShortcut.selectableCandidates();
        List<String> buttons = new ArrayList<>();
        for (var sc : candidates) {
            buttons.add(BedrockFormSupport.toBedrockSafeText(sc.getDisplayName().replace("&", "§")));
        }
        buttons.add("§7清空此格（留白）");
        buttons.add("§f返回 6 格總覽");
        support.sendSimpleForm(
                player,
                "§6§l更換第 " + (slotIndex + 1) + " 格捷徑",
                "點擊選擇要放進此槽位的功能：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < candidates.size()) {
                        var chosen = candidates.get(idx);
                        int swapped = store.assign(player.getUniqueId(), slotIndex, chosen);
                        support.playClickSound(player);
                        player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText(
                                swapped >= 0
                                        ? "&a[終端捷徑] 已移至第 " + (slotIndex + 1) + " 格（並與第 " + (swapped + 1) + " 格互換）。"
                                        : "&a[終端捷徑] 已更新第 " + (slotIndex + 1) + " 格捷徑。"
                        ));
                        openShortcutEditorForm(player);
                    } else if (idx == candidates.size()) {
                        store.assign(player.getUniqueId(), slotIndex, com.kubryan.sfutilitybridge.gui.TerminalShortcut.EMPTY);
                        openShortcutEditorForm(player);
                    } else {
                        openShortcutEditorForm(player);
                    }
                },
                () -> openShortcutEditorForm(player)
        );
    }
    boolean openConvenienceGuideForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        List<String> buttons = List.of(
                "§a§l[世界] 世界互動便利§r\n§8快捷路牌、雙扇木門、工具防誤改、方塊直染、銅氧還、蜂箱與基岩穿透（11 項）",
                "§d§l[裝飾] 裝飾與展示系統§r\n§8生存光源方塊、畫作切換器、裝飾調整工具、盔甲座／展示框、玻璃封裝與彩色文字（6 項）",
                "§b§l[物流] 物流與自動化§r\n§8熔爐守衛、漏斗過濾／計數、儲物網路、區塊加載、傳送門、通量電力、鑄魂、區塊破壞器、動能綠能與重工粉碎磨坊（13 項）",
                "§e§l[隨身] 隨身工具與探索§r\n§8界伏盒免放 (/shulker)、生態指南針、雙圖鑑、Ponder、音樂、高速鐵軌與空中纜車（8 項）",
                "§6§l[系統] 系統與協作功能§r\n§8JEI 橋接、小隊、AFK 保護、地面清理、聊天展示 [i] 與坐下／落葉（6 項）",
                "§e◀ 返回主選單"
        );
        return support.sendSimpleForm(
                player,
                "§b§l✦ 世界便利功能指南",
                "§7已整理為 5 大分類（共收錄 44 項本服特色系統），請選擇要查看的分類：",
                buttons,
                idx -> {
                    support.playClickSound(player);
                    if (idx >= 0 && idx < 5) {
                        openConvenienceGuideCategoryForm(player, idx);
                    } else {
                        openMainForm(player);
                    }
                },
                () -> openMainForm(player)
        );
    }

    private void openConvenienceGuideCategoryForm(Player player, int categoryIdx) {
        String title;
        String content;
        switch (categoryIdx) {
            case 0 -> {
                title = "§a§l指南 · 世界互動便利";
                content = String.join("\n\n",
                        "§b§l1. 快捷路牌（Sign Waypoint）§r\n§7在告示牌寫入 [/warp 地標]、[/home]、[/land 領地]、[/rtp]、[/menu] 等即自動美化上鎖，右鍵直接觸發（全傳送類搭配個人動畫，跨領地公開可用）；寫 [?] 後蹲下+左鍵或右鍵可開原生精靈直接套用，亦支援 /signwp title/msg 自訂色碼與雙面獨立。",
                        "§a§l2. 雙扇木門同步開關§r\n§7右鍵成對木門自動同步開關（排除鐵門／銅門／柵欄門），蹲下右鍵可單開一扇；可於個人總控獨立切換。",
                        "§6§l3. 工具防誤改方塊保護§r\n§7防止斧頭／鏟子／鋤頭普通右鍵誤觸原木去皮、銅刮氧去蠟、鏟草徑與耕地；蹲下右鍵即可正常改方塊。",
                        "§d§l4. 放置方塊直接染色§r\n§7手持 16 色染料直接右鍵（免蹲下、單格）：羊毛三形態、地毯、染色／普通玻璃與玻璃片、蠟燭；保留 BlockData 並接領地權限。",
                        "§6§l5. 銅塊氧還（原版斧頭）§r\n§7手持原版斧頭對未上蠟銅方塊：蹲下+左鍵一階氧化、蹲下+右鍵一階還原（已上蠟受保護）。",
                        "§e§l6. 蜂箱內部資訊§r\n§7空手蹲下+右鍵蜂箱／蜂窩查看蜜蜂數、蜂蜜等級、營火安撫與出口暢通；絲綢挖下自動附 Lore。",
                        "§c§l7. 地獄上層基岩穿透§r\n§7地獄 Y=123~127 基岩：蹲下+右鍵穿透至上方、蹲下+左鍵安全穿透回下方。",
                        "§a§l8. 村民背包檢視與編輯§r\n§7對村民 Shift+右鍵開啟 8 格內部背包（非手持栓繩時），點擊第 9 格綠寶石可一鍵刷新未鎖定村民交易。",
                        "§a§l9. 村民交易無縫刷新（/vt）§r\n§7免拆工作台直接重抽未交易職業村民的交易：基岩版可透過蹲下+右鍵開背包點第 9 格綠寶石，或看準村民輸入 /vt；輸入 /vt target 開啟原生表單設定個人關注附魔（最多 5 項，命中珍稀或關注附魔自動 8 秒二次確認防刷過頭）。",
                        "§d§l10. 栓繩優化§r\n§7可拴村民與更多友善生物，傳送自動跟隨並具防斷繩保護。",
                        "§e§l11. 生物特化命名§r\n§7命名牌含 nd／ned／natk／nmove／nbr／silent 即可生效（前四項限領地內）。",
                        "§b§l12. 靈魂火焰世界內轉化§r\n§7純原版沙／泥土／火把／燈籠／營火丟入藍色靈魂火焰分批轉化（每批 8 顆）。"
                );
            }
            case 1 -> {
                title = "§d§l指南 · 裝飾與展示系統";
                content = String.join("\n\n",
                        "§e§l1. 生存光源方塊（/sfu light）§r\n§7黏液指南「建築與探索工具」合成（8 玻璃＋1 螢光石 → 4 個）：手持右鍵空氣或 /sfu light <0-15> 設定該疊預設亮度，右鍵方塊面放置（支援水下含水），點擊已放置光源開啟原生表單調亮度或一鍵回收；輸入 /sfu light 切換周圍粒子標示與準星亮度提示，回收／覆蓋／外力破壞均退還亮度 15 光源方塊。",
                        "§6§l2. 畫作切換器§r\n§7空手蹲下+右鍵已掛好的畫作開啟選圖表單，依尺寸分組（1×1～4×4），自動檢查牆面空位、放不下保留原畫不掉落。",
                        "§e§l3. 裝飾調整工具（4 模式批量）§r\n§7黏液指南「建築與探索工具」合成（僅主手）：右鍵空氣或蹲下右鍵空氣切換 4 模式（鎖定塗蠟／隱形／盔甲座雙手／底板），蹲下右鍵展示框、盔甲座或告示牌直接套用，靠近空隱形框有粒子提示。",
                        "§d§l4. 盔甲座＆展示框編輯器§r\n§7空手蹲下+右鍵開啟原生編輯表單：調整盔甲座雙手／底座／迷你／重力／鎖定／旋轉，或切換展示框隱形／鎖定／旋轉。",
                        "§b§l5. 展示玻璃封裝（雙端分流）§r\n§7手持龍蛋蹲下+右鍵玻璃，或輸入 /encase 封裝任意手持物品；敲破玻璃或 /encase remove 無損取回，Java 與基岩雙端皆可清楚觀看。",
                        "§a§l6. 彩色告示牌＆鐵砧免懲罰改名§r\n§7在告示牌與鐵砧輸入 &0~&f 與 &l 即可上色（阻擋 &k 亂碼）；鐵砧純改名固定只花 1 級經驗且不疊加懲罰值。"
                );
            }
            case 2 -> {
                title = "§b§l指南 · 物流與自動化";
                content = String.join("\n\n",
                        "§6§l1. 熔爐／煙燻爐／高爐原料格守衛§r\n§7自動攔截上方漏斗／投擲器推入不可燒雜物與 Slimefun 物品；側面燃料與下方抽成品照原版，內建智慧跳格防餓死。",
                        "§b§l2. 漏斗／發射器／投擲器過濾§r\n§7空手蹲下+右鍵開啟 54 格過濾設定（白／黑名單、完全／僅比對原版材質、推入切換）；黏液「漏斗與搬家物流」可合成「過濾容量升級 (9→18→27 格)」與「漏斗過濾黏貼板」。",
                        "§e§l3. 漏斗計數器§r\n§7黏液「漏斗與搬家物流」合成，主手蹲下+右鍵漏斗開啟 54 格即時統計介面：顯示總數、分種類、佔比與每小時產量，支援暫停續計與重啟保留。",
                        "§b§l4. 簡易儲物網路＆無線終端§r\n§7黏液「簡易儲物網路」合成連接器與終端；深度支援原版箱、蓬鬆木桶、無盡儲存單元、量子儲存與黏液多格箱（優先回填同類大桶、強制防溢出銷毀），內建 5 大分類頁籤與領地權限保護。",
                        "§3§l5. 區塊加載器（燃料緩存＆預警）§r\n§7黏液「區塊加載與傳送門」合成，維持領地內機器運作；27 格燃料緩存區自動續航，低燃料或耗盡時自動於遊戲內＋已綁定 Discord 私訊提醒。",
                        "§5§l6. 科技傳送門網路§r\n§7黏液「區塊加載與傳送門」合成傳送門節點，支援跨點傳送與小隊授權共用。",
                        "§e§l7. 領地搬家「方塊打包箱」§r\n§7黏液「漏斗與搬家物流」合成：右鍵領地內白名單容器包成地上紙箱方塊，挖下搬到新位置自動還原（嚴禁界伏盒／背包套娃）。",
                        "§a§l8. 自動化農牧系統§r\n§7黏液「自動化農牧」可合成：農場管理器、農田管理器、溫室灑水器、牧場採集機、林業管理器與自動漁網。",
                        "§c§l9. 通量無線電力網路 (/flux)§r\n§7黏液「通量無線電力」合成總控制台、輸入點、輸出點：跨世界 0% 損耗傳電、支援 Slimefun 能源網與單機 6 面直充、防同網迴路與私人／小隊／密碼共享。",
                        "§3§l10. 鑄魂銘刻台 (3×3×2 多方塊)§r\n§7黏液「鑄魂銘刻工坊」合成供電核心並依指南／Ponder 擺出祭壇：消耗同部位 Slimefun 盔甲將效果銘刻至原版盔甲（保留原版外觀、數值、附魔與改名；不含飛行／太空裝）。",
                        "§4§l11. T1～T5 區塊破壞器 (5×5×4 龍門鑽井架)§r\n§7黏液「重型採礦工坊」逐階合成核心並依 /ponder 建造 5×5×4 多方塊（4 顆律動活塞）：固定 1×1 區塊（2→32 格/秒），支援整地／精準採礦原地換石、抽液補玻璃、絲綢切換、儲物直推與 T5 單區塊加載。",
                        "§a§l12. 動能綠能工坊 (/kinetic)§r\n§7黏液「動能綠能工坊」合成風車／水車軸心並依 /ponder 建造 3×3×3 底座，裝配 1～8 個風帆或水車葉片與齒輪箱升級：24 小時免燃料寫實綠能（風車 64～384 J/s、水車 96～512 J/s），內建 4 款免費外觀主題與智慧淨空檢測，支援能源網與通量電力直充。",
                        "§6§l13. 巨型雙齒輪粉碎磨坊 (/crusher)§r\n§7黏液「重工實景工廠」合成核心並依 /ponder 建造 5×5×4 巨座，兩顆 3.5m 反向咬合巨齒輪（4 套跨風格免費主題）：動態整合全服擴充 ORE_CRUSHER／GRIND_STONE、1×～5× 壓縮圓石分批連破、實景投料與 Networks／SlimeAE 雙口串接，支援超頻／磁力時運／電弧直燒金屬錠升級。"
                );
            }
            case 3 -> {
                title = "§e§l指南 · 隨身工具與探索";
                content = String.join("\n\n",
                        "§d§l1. 界伏盒免放置開啟§r\n§7主手手持單顆界伏盒右鍵空氣（或蹲下右鍵空氣／輸入 /shulker）直接開啟 27 格介面，內建鎖格防複製與死亡優先寫回。",
                        "§b§l2. 生態域指南針§r\n§7黏液「建築與探索工具」合成後右鍵開啟，搜尋主世界／地獄／終界生態域與遺蹟，支援 ActionBar 羅盤追蹤。",
                        "§3§l3. 生態釣魚與圖鑑§r\n§736 種生態魚、5 階釣竿升階與 12 種模組（自動漁網僅產原版魚獲）。",
                        "§6§l4. 跨插件美食料理圖鑑§r\n§7輸入 /sfbridge gourmet 查看；動態收錄跨插件與魚料理（不含原版食物），解鎖純外觀稱號。",
                        "§b§l5. Ponder 多方塊教學§r\n§7輸入 /ponder 開啟 3D 逐格組裝投影（免板手），內建 13 座 Slimefun 核心並自動匯入所有已安裝擴充多方塊（支援分頁）。",
                        "§d§l6. 音樂播放器＆領地／情境 BGM§r\n§7輸入 /music 播放唱片／NBS／材質包音檔（/music check 檢視診斷），支援領地專屬 BGM 與釣魚／雨夜自動情境 BGM。",
                        "§6§l7. 載具回包＆銅／金塊高速鐵軌§r\n§7生存打掉船隻或空礦車直接進背包防沉海掉岩漿；充能動力鐵軌下墊銅塊 (1.5×) 或金塊 (2.0×) 自動提速，轉彎／上下坡前自動降速防脫軌。",
                        "§b§l8. 空中纜車與觀光交通網 (/cableway)§r\n§7黏液「空中交通工坊」合成 7 件套架設跨山谷懸鏈纜車：支援 1～4 人共乘、4 套主題車廂、進站報站與觀光 BGM、27 格自動貨運吊籃（中途 0 區塊加載）；基礎免電、接電 2× 超頻，連按兩次 Shift 跳車附 12 秒緩降。"
                );
            }
            default -> {
                title = "§6§l指南 · 系統與協作功能";
                content = String.join("\n\n",
                        "§a§l1. 純伺服器端 JEI 協議橋接§r\n§7支援 Java 版 Fabric／NeoForge JEI 26.x 與 1.21.x 原版容器「+」號一鍵擺料（玩家免裝伴侶模組，不影響基岩版）。",
                        "§b§l2. 統一小隊／共居群組§r\n§7輸入 /sq 管理小隊、/sqc 隊頻發言，整合領地 TRUST／COOP、共用路標、傳送門與隊友即時羅盤追蹤。",
                        "§7§l3. 智慧 AFK 掛機保護§r\n§7輸入 /sfbridge afk 查看（連動 EssentialsX AFK）：抗仇恨、防推擠、免疫岩漿火窒息、TPA／密語自動提示。",
                        "§a§l4. 內建地面掉落物清理§r\n§7輸入 /sfbridge cleanup info 查看倒數；保護靈魂綁定／背包／界伏盒／展示實體與死亡掉落物，最後 10 秒 ActionBar 倒數。",
                        "§e§l5. 聊天欄展示手持物品§r\n§7聊天輸入 [i] 或 [item] 展示主手物品與附魔 Lore（相容 Slimefun 物品）。",
                        "§d§l6. 動作姿勢＆樹葉快速腐爛§r\n§7輸入 /sit 或空手右鍵樓梯／半磚／地毯坐下；砍完原木後樹葉自動加速腐爛掉落樹苗。"
                );
            }
        }
        support.sendSimpleForm(
                player,
                title,
                content,
                List.of("§b◀ 返回 5 大分類", "§e◀ 返回主選單"),
                idx -> {
                    support.playClickSound(player);
                    if (idx == 0) {
                        openConvenienceGuideForm(player);
                    } else {
                        openMainForm(player);
                    }
                },
                () -> openConvenienceGuideForm(player)
        );
    }

    boolean openGuiThemeForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var current = com.kubryan.sfutilitybridge.gui.GuiTheme.readFor(plugin, player);
        var themes = com.kubryan.sfutilitybridge.gui.GuiTheme.values();
        List<String> buttons = new ArrayList<>(themes.length + 1);
        for (var t : themes) {
            String prefix = (t == current) ? "§a§l★ " : "§f§l";
            String suffix = (t == current) ? " §a[使用中]" : "";
            buttons.add(prefix + t.plainName() + suffix + "§r\n§8" + t.description());
        }
        buttons.add("§e◀ 返回生活與裝潢");

        return support.sendSimpleForm(
                player,
                "§d§l✦ 選單外觀主題",
                "§7目前使用：§e" + current.plainName()
                        + "\n§7會同步套用至箱子型選單（過濾器、計數器、畫作切換等）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < themes.length) {
                        var chosen = themes[idx];
                        com.kubryan.sfutilitybridge.gui.GuiTheme.saveFor(plugin, player, chosen);
                        support.playToggleSound(player, true);
                        player.sendActionBar(BaseMenu.colorizeItemText("&d[選單主題] &7已套用外觀：" + chosen.displayName()));
                        openGuiThemeForm(player);
                    } else {
                        support.playClickSound(player);
                        openCategoryForm(player, MainMenu.Category.LIFESTYLE);
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.LIFESTYLE)
        );
    }

    boolean openHonorLeaderboardForm(
            Player player,
            @org.jetbrains.annotations.Nullable com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory initialCategory
    ) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        boolean mcmmoOn = plugin.getMcMmoBridgeManager() != null && plugin.getMcMmoBridgeManager().isAvailable();
        var active = (initialCategory != null)
                ? initialCategory
                : com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.parseCategory(null, mcmmoOn);
        var snap = com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.query(
                plugin, active, 10, player.getUniqueId(), player.getName());

        StringBuilder content = new StringBuilder();
        content.append("§7分類：§e").append(active.displayName()).append(" §8（共 ").append(snap.totalParticipants()).append(" 人上榜）\n");
        if (!snap.available()) {
            content.append("\n§c").append(snap.unavailableReason());
        } else if (snap.topEntries().isEmpty()) {
            content.append("\n§8暫無上榜紀錄，成為第一位登榜玩家吧！");
        } else {
            content.append("\n");
            for (var e : snap.topEntries()) {
                String medal = com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.medalPrefix(e.rank());
                content.append("§6").append(medal).append(" §f").append(BedrockFormSupport.toBedrockSafeText(e.playerName()))
                        .append(" §8— §b").append(e.formattedScore()).append("\n");
            }
        }
        if (snap.viewerEntry() != null) {
            content.append("\n§a★ 我的名次：第 ").append(snap.viewerEntry().rank())
                    .append(" 名（").append(snap.viewerEntry().formattedScore()).append("）");
        }

        var categories = com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService.RankCategory.values();
        List<String> buttons = new ArrayList<>(categories.length + 1);
        for (var cat : categories) {
            String prefix = (cat == active) ? "§a§l★ " : "§f";
            buttons.add(prefix + cat.displayName() + (cat == active ? " §a[目前]" : ""));
        }
        buttons.add("§e◀ 返回收集與任務");

        return support.sendSimpleForm(
                player,
                "§6§l🏆 榮譽排行榜 · " + active.displayName(),
                content.toString(),
                buttons,
                idx -> {
                    support.playClickSound(player);
                    if (idx >= 0 && idx < categories.length) {
                        openHonorLeaderboardForm(player, categories[idx]);
                    } else {
                        openCategoryForm(player, MainMenu.Category.COLLECTION);
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.COLLECTION)
        );
    }

    public boolean openLivingAtlasForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var atlas = plugin.getLivingAtlasManager();
        if (atlas == null || !atlas.isFeatureEnabled()) {
            return false;
        }
        double overworldPct = atlas.getOverworldCoveragePercent();
        int worldCount = Math.max(1, atlas.countActiveWorlds());
        boolean contrib = atlas.isContributeEnabledFor(player);
        String url = atlas.config().webUrl();

        String content = "§7以 64×64 粗格網安全呈現全服拓荒史與熱力分佈，絕不揭露私人倉庫或私人領地。\n\n"
                + "§6• 主世界生態域探索進度：§e" + overworldPct + "%\n"
                + "§6• 已收錄探索世界數：§f" + worldCount + " 個\n"
                + "§6• 個人匿名統計貢獻：§r" + (contrib ? "§a✔ 開啟中" : "§c✘ 已關閉") + "\n\n"
                + "§7網頁互動古地圖網址：\n§b" + url;

        List<String> buttons = List.of(
                "§a§l[網址] 傳送網址至聊天室方便複製",
                (contrib ? "§c§l[隱私] 關閉個人匿名拓荒貢獻" : "§a§l[隱私] 開啟個人匿名拓荒貢獻"),
                "§e◀ 返回進度與排行"
        );

        return support.sendSimpleForm(
                player,
                "§6§l活體拓荒圖誌 · Living Atlas",
                content,
                buttons,
                idx -> {
                    support.playClickSound(player);
                    if (idx == 0) {
                        player.sendMessage(BaseMenu.colorizeItemText("&6[活體拓荒圖誌] &f網頁地圖網址：&b" + url));
                    } else if (idx == 1) {
                        boolean next = atlas.toggleContribute(player);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&6[活體拓荒圖誌] &7已" + (next ? "&a開啟" : "&c關閉") + "&7個人匿名拓荒統計貢獻。"
                        ));
                        openLivingAtlasForm(player);
                    } else {
                        openCategoryForm(player, MainMenu.Category.COLLECTION);
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.COLLECTION)
        );
    }
}