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

        buttons.add("§a§l[指南] 黏液科技指南書§r\n§8常駐入口 · 免攜帶實體書一鍵開啟");
        actions.add(() -> {
            support.playClickSound(player);
            if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
            }
        });

        buttons.add("§b§l[便利] 世界便利功能指南§r\n§8查看本服特色互動與玩法教學");
        actions.add(() -> {
            support.playClickSound(player);
            openConvenienceGuideForm(player);
        });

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
                "§8§l「§bSFU 終端§8§l」 §8▸ §f主選單",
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
                    int diamondCost = rtpService.getDiamondCost();
                    int ownedDiamonds = support.countPlainVanillaDiamonds(player);
                    String rtpSub = freeLeft > 0
                            ? "§8免費剩餘 " + freeLeft + "/" + maxFree + " 次（鑽石 " + ownedDiamonds + " 顆）"
                            : "§8每次消耗 " + diamondCost + " 顆原版鑽石（目前 " + ownedDiamonds + " 顆）";
                    buttons.add("§6§l[RTP] 隨機傳送§r\n" + rtpSub);
                    actions.add(() -> support.executeServiceAction(
                            player,
                            "rtp",
                            () -> rtpService.randomTeleport(player)
                    ));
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
                    buttons.add("§b§l[指南針] 生態域指南針§r\n§8" + (hasCompass ? "已持有 · 點擊搜尋生態域與遺蹟" : "請先於黏液指南「建築工具」合成"));
                    boolean finalHasCompass = hasCompass;
                    actions.add(() -> {
                        if (finalHasCompass) {
                            support.playClickSound(player);
                            compassMgr.openMenu(player);
                        } else {
                            support.playErrorSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 請先於黏液科技指南「&f建築工具&e」分類合成專屬道具後再使用！"));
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

                var poseMgr = plugin.getPoseManager();
                if (poseMgr != null && poseMgr.isFeatureEnabled()) {
                    buttons.add("§d§l[動作] 原地坐下 §7[/sit]§r\n§8原地坐下休息（也可空手右鍵樓梯／半磚／地毯）");
                    actions.add(() -> {
                        support.playClickSound(player);
                        poseMgr.toggleSitInPlace(player);
                    });
                }
            }
            case SLIMEFUN -> {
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

                XpBankManager xpBank = plugin.getXpBankManager();
                if (xpBank != null && xpBank.isFeatureEnabled()) {
                    int balance = xpBank.getBalance(player.getUniqueId());
                    buttons.add("§e§l[銀行] 隨身經驗銀行§r\n§8存摺餘額：" + String.format(Locale.ROOT, "%,d", balance) + " 點 · 點擊存入或提領");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openXpBankForm(player);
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

                MultiblockBatchListener batchListener = plugin.getMultiblockBatchListener();
                if (batchListener != null && batchListener.isFeatureEnabled()) {
                    boolean batchOn = batchListener.isBatchEnabledFor(player);
                    buttons.add("§6§l[批次] 多方塊批次合成 §7[" + (batchOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8潛行右鍵多方塊機器單次最高合成 " + batchListener.getMaxOperations() + " 次");
                    actions.add(() -> {
                        boolean next = batchListener.toggleBatch(player);
                        support.playToggleSound(player, next);
                        BaseMenu.sendConfigMessage(plugin, player,
                                next ? "messages.multiblock-batch-enabled" : "messages.multiblock-batch-disabled",
                                next ? "&a已開啟黏液科技多方塊蹲下右鍵批次合成。" : "&e已關閉黏液科技多方塊蹲下右鍵批次合成。");
                        openCategoryForm(player, category);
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
            }
            case SETTINGS -> {
                var prefsMgr = plugin.getPlayerPreferencesManager();
                if (prefsMgr != null) {
                    buttons.add("§b§l[總控] ⚙ 個人功能總控面板 §7(" + prefsMgr.getAvailableKeys().size() + " 項開關)§r\n§8砍樹、挖礦、補貨、最佳工具、防爆、頭飾、夜魅、雙扇門、HUD 一頁全控！");
                    actions.add(() -> {
                        support.playClickSound(player);
                        openPreferencesHubForm(player);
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

                RightClickHarvestManager harvestManager = plugin.getRightClickHarvestManager();
                if (harvestManager != null && harvestManager.isFeatureEnabled()) {
                    boolean harvestOn = harvestManager.isHarvestEnabledFor(player);
                    boolean skipSeeds = harvestManager.isSkipSeedsEnabledFor(player);
                    buttons.add("§a§l[收割] 右鍵收割進階設定 §7[" + (harvestOn ? "§a開" : "§c關") + "§7]§r\n§8不掉種子："
                            + (skipSeeds ? "§a已開啟" : "§7已關閉") + " §8· 點擊調整設定");
                    actions.add(() -> {
                        support.playClickSound(player);
                        openRightClickHarvestForm(player);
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

                JadeHudManager hudManager = plugin.getJadeHudManager();
                if (hudManager != null && hudManager.isFeatureEnabled()) {
                    boolean hudOn = hudManager.isHudEnabledFor(player);
                    buttons.add("§b§l[HUD] 準心資訊顯示 §7[" + (hudOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8點擊切換準心方塊與生物提示");
                    actions.add(() -> {
                        boolean next = hudManager.toggleHud(player);
                        support.playToggleSound(player, next);
                        BaseMenu.sendConfigMessage(plugin, player,
                                next ? "messages.hud-enabled" : "messages.hud-disabled",
                                next ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。");
                        openCategoryForm(player, category);
                    });
                }

                HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager != null && animManager.isFeatureEnabled()) {
                    var curTheme = animManager.getTheme(player);
                    boolean animOn = animManager.isAnimationEnabledFor(player);
                    buttons.add("§b§l[動畫] 傳送動畫主題 §7[" + (animOn ? "§a" + curTheme.displayName() : "§c已關閉") + "§7]§r\n§8切換 4 大傳送特效、配色與 3 秒原地預覽");
                    actions.add(() -> {
                        support.playClickSound(player);
                        manager.openTeleportAnimationForm(player);
                    });
                }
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
                "§8§lSFUtilityBridge §7| " + cleanTitle,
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
                "§8§lSFUtilityBridge §7| §a右鍵收割設定",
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
            content.append("§7Discord：").append(dc);
        }

        List<String> buttons = List.of(
                "§a§l[重新整理] 更新即時數據",
                "§e§l[輸出] 印出詳細資訊至聊天欄",
                "§7返回探索與資訊"
        );
        support.sendSimpleForm(
                player,
                "§8§l個人資訊儀表板 §7| §f" + BedrockFormSupport.toBedrockSafeText(player.getName()),
                content.toString(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            support.playClickSound(player);
                            openPlayerInfoForm(player);
                        }
                        case 1 -> support.executeServiceAction(
                                player,
                                null,
                                () -> plugin.getServiceManager().getPlayerInfoService().showPlayerInfo(player)
                        );
                        default -> {
                            support.playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.COLLECTION);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.COLLECTION)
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

        // 4. 返回主選單
        buttons.add("§7返回主選單");
        actions.add(() -> {
            support.playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return support.sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §3計分板設定",
                "§7目前狀態：" + (masterOn ? "§a已開啟" : "§c已關閉")
                        + " §8| §7已啟用模組：§e" + enabledCount + " §7/ §f" + totalCount + " 項\n§7點擊下方項目即可即時切換顯示：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                () -> new MainMenu(plugin, player).open()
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
                "§7返回主選單"
        );

        return support.sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §e自動整理設定",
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
                            new MainMenu(plugin, player).open();
                        }
                    }
                },
                () -> new MainMenu(plugin, player).open()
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
                "§7« 返回生存便利分類"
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
            case TELEPORT -> manager.openTeleportForm(player);
            case WARP -> manager.openWarpForm(player);
            case RTP -> support.executeServiceAction(player, "rtp", () -> services.getRtpService().randomTeleport(player));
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
                if (bc != null && bc.isEnabled()) bc.openMenu(player);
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
        String content = String.join("\n\n",
                "§e§l1. 生物特化命名§r\n§7用命名牌包含 nd（無敵）、ned（不死）、natk（不攻擊）、nmove（不動保留重力水流）、nbr（隱藏凋零血條）、silent（靜音）即可生效（前四項限領地內）。",
                "§6§l2. 銅塊氧還（原版斧頭）§r\n§7手持原版任一斧頭對未上蠟銅方塊：蹲下+左鍵一階氧化、蹲下+右鍵一階還原（已上蠟受保護）。",
                "§e§l3. 蜂箱內部資訊§r\n§7空手蹲下+右鍵蜂箱／蜂窩查看蜜蜂數、蜂蜜等級、營火安撫與出口暢通；絲綢挖下自動附 Lore。",
                "§c§l4. 地獄上層基岩穿透§r\n§7在地獄 Y=123~127 基岩：蹲下+右鍵安全穿透到基岩上方、蹲下+左鍵安全穿透回基岩下方。",
                "§a§l5. 村民背包檢視與編輯§r\n§7對村民 Shift+右鍵開啟 8 格內部背包（非手持栓繩時）。",
                "§d§l6. 栓繩優化§r\n§7可拴村民與更多友善生物，傳送時自動跟隨且有防拉斷保護。",
                "§a§l7. 自動化農牧系統§r\n§7黏液指南「自動化農牧系統」可合成：農場管理器、農田管理器、溫室灑水器、牧場採集機、林業管理器、自動漁網。",
                "§3§l8. 生態釣魚與圖鑑§r\n§736 種生態魚（分生態域、日夜、雨天與深水），可於釣魚工作台升階 T1→T5 與安裝 12 種模組。提示：自動漁網僅產原版魚獲。",
                "§b§l9. 靈魂火焰世界內轉化§r\n§7將純原版沙子／紅沙→靈魂沙、泥土→靈魂土、火把／燈籠／營火→靈魂版丟入藍色靈魂火焰即可分批轉化（每批 15% 熄火，支援投擲器自動化）。",
                "§d§l10. 放置方塊直接染色§r\n§7手持 16 色染料直接右鍵（免蹲下、單格）：羊毛（完整／半磚／樓梯）、地毯、染色／普通玻璃與玻璃片、染色／原色蠟燭；保留 BlockData，受領地建築權限保護。",
                "§b§l11. 生態域指南針§r\n§7黏液指南「建築工具」合成後右鍵開啟，搜尋主世界／地獄／終界之生態域與原版遺蹟，整合 ActionBar 羅盤暫存追蹤（不佔用上限），可轉存永久或分享小隊。",
                "§6§l12. 跨插件美食料理圖鑑§r\n§7輸入 /sfbridge gourmet 開啟；動態收錄 ExoticGarden、Gastronomicon、BreweryMenu、魚料理與 Slimefun 食物（不含原版食物），達 10%～100% 解鎖純外觀稱號。",
                "§e§l13. 領地搬家「方塊打包箱」§r\n§7黏液指南「物流與傳送」合成（單次消耗）；右鍵領地內白名單容器包成地上紙箱方塊，挖下掉落打包物品，放到領地新位置自動還原（嚴禁界伏盒／背包套娃與 Slimefun 方塊）。",
                "§7§l14. 智慧 AFK 掛機保護§r\n§7輸入 /sfbridge afk 查詢（連動 EssentialsX AFK）；加上 [AFK] 標記、取消怪物仇恨、防推擠、免疫岩漿／火焰／窒息（戰鬥後 15 秒啟動），TPA／密語自動提示。",
                "§b§l15. 統一小隊／共居群組§r\n§7輸入 /sq 管理小隊，/sqc 隊頻發言；整合領地共居權限、共用路標與傳送門。",
                "§a§l16. 內建地面掉落物清理§r\n§7輸入 /sfbridge cleanup info 查看倒數；自動保護靈魂綁定、背包、界伏盒與玩家死亡掉落物，最後 10 秒 ActionBar 倒數，完成後聊天欄回報 1 行。",
                "§d§l17. 音樂播放器＆領地 BGM§r\n§7輸入 /music 開啟播放器（原版唱片／NBS／材質包 .ogg）；領地管理內可設定專屬領地背景音樂，進出自動切換。",
                "§b§l18. Ponder 多方塊組裝教學§r\n§7輸入 /ponder 開啟 3D 逐格組裝教學（免板手），內建 10 座 Slimefun 核心多方塊與所有 SFU 自訂多方塊。",
                "§b§l19. 展示玻璃封裝§r\n§7對準完整玻璃／染色玻璃／遮光玻璃輸入 /encase 封裝手持物品（如龍蛋），敲破或 /encase remove 無損取回；相容玻璃染色。"
        );
        return support.sendSimpleForm(
                player,
                "§b§l世界便利功能總覽",
                content,
                List.of("§e◀ 返回主選單"),
                idx -> {
                    support.playClickSound(player);
                    openMainForm(player);
                },
                () -> openMainForm(player)
        );
    }
}