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

public class BedrockFormManager {

    private final SFUtilityBridge plugin;
    private final Set<UUID> pendingActions = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean homeFormsEnabled;
    private boolean warpFormsEnabled;
    private boolean tpaPopupEnabled;
    private boolean mainMenuFormsEnabled;
    private boolean teleportMenuFormsEnabled;

    // Cumulus & Floodgate 公開介面反射快取
    private boolean cumulusAvailable;
    private Object floodgateApiInstance;
    private Method isFloodgatePlayerMethod;
    private Method sendFormMethod;

    private Method simpleBuilderFactory;
    private Method simpleTitleMethod;
    private Method simpleContentMethod;
    private Method simpleButtonMethod;
    private Method simpleValidHandlerMethod;
    private Method simpleCloseHandlerMethod;
    private Method simpleBuildMethod;
    private Method simpleClickedIdMethod;

    private Method modalBuilderFactory;
    private Method modalTitleMethod;
    private Method modalContentMethod;
    private Method modalButton1Method;
    private Method modalButton2Method;
    private Method modalValidHandlerMethod;
    private Method modalCloseHandlerMethod;
    private Method modalBuildMethod;
    private Method modalClickedFirstMethod;

    private Method customBuilderFactory;
    private Method customTitleMethod;
    private Method customInputMethod;
    private Method customValidHandlerMethod;
    private Method customCloseHandlerMethod;
    private Method customBuildMethod;
    private Method customAsInputMethod;
    private Method customToggleMethod;
    private Method customAsToggleMethod;
    private Method customDropdownMethod;
    private Method customAsDropdownMethod;

    public BedrockFormManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        initReflection();
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("bedrock-forms.enabled", true);
        this.mainMenuFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.main-menu", true);
        this.teleportMenuFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.teleport-menu", true);
        this.homeFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.home-menu", true);
        this.warpFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.warp-menu", true);
        this.tpaPopupEnabled = plugin.getConfig().getBoolean("bedrock-forms.tpa-popup", true);
    }

    public boolean isAvailableFor(Player player) {
        if (!enabled || !cumulusAvailable || player == null || !player.isOnline()) {
            return false;
        }
        try {
            Object result = isFloodgatePlayerMethod.invoke(floodgateApiInstance, player.getUniqueId());
            return Boolean.TRUE.equals(result);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isTpaPopupEnabled() {
        return enabled && cumulusAvailable && tpaPopupEnabled;
    }

    public boolean openResearchSearchForm(
            Player player,
            String currentQuery,
            Consumer<String> onSearch,
            Runnable onCancel
    ) {
        if (!isAvailableFor(player)) {
            return false;
        }

        return sendCustomInputForm(
                player,
                "§8§l搜尋黏液科技研究",
                "§f請輸入研究名稱或解鎖物品名稱 §7（留空送出可清除篩選）",
                "例如：噴射背包、電容、generator",
                currentQuery != null ? currentQuery : "",
                input -> {
                    if (onSearch != null) {
                        onSearch.accept(input);
                    }
                },
                onCancel
        );
    }

    // =========================================================================
    // 主選單原生表單 (Main Menu Form)
    // =========================================================================

    public boolean openMainForm(Player player) {
        if (!mainMenuFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        ServiceManager services = plugin.getServiceManager();
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        int pendingTpa = (tpaManager != null && tpaManager.isFeatureEnabled())
                ? tpaManager.getPendingRequests(player.getUniqueId()).size()
                : 0;

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 傳送與導航
        String tpBadge = pendingTpa > 0 ? " §6[§e" + pendingTpa + " 筆待回應§6]" : "";
        buttons.add("§b§l[分類] 傳送與導航" + tpBadge + "§r\n§8家園、TPA、地標、返回、RTP、路徑點與動畫開關");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.TELEPORT);
        });

        // 2. 生存與背包
        buttons.add("§a§l[分類] 生存與背包§r\n§8砍樹、挖礦、補貨、收割、整理、雜物、防護與領地");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.SURVIVAL);
        });

        // 3. 黏液科技
        buttons.add("§d§l[分類] 黏液科技§r\n§8指南書、研究助手、經驗銀行與批次合成");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.SLIMEFUN);
        });

        // 4. 探索與資訊
        buttons.add("§3§l[分類] 探索與資訊§r\n§8任務書、計分板、準心 HUD、玩家資訊、靈魂與重啟");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.EXPLORATION);
        });

        // 5. 帳號與跨平台
        buttons.add("§5§l[分類] 帳號與跨平台§r\n§8研究同步、跨帳號背包、Discord 綁定與材質包資訊");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.ACCOUNT);
        });

        // 快捷：靈魂出竅／立即回魂（單擊切換）
        var soulManager = plugin.getSoulProjectionManager();
        if (soulManager != null && soulManager.isFeatureEnabled() && player.hasPermission("sfutilitybridge.soul")) {
            boolean projecting = soulManager.isProjecting(player);
            buttons.add(projecting
                    ? "§b§l[立即回魂] 結束靈魂出竅§r\n§8點擊立即返回真身位置"
                    : "§3§l[捷徑] 靈魂出竅§r\n§8離體自由飛行查看（最遠 " + (int) Math.round(soulManager.getMaxDistance()) + " 格）");
            actions.add(() -> {
                playClickSound(player);
                soulManager.toggle(player);
            });
        }

        // 快捷：返回上個位置
        if (services.getBackService().isEnabled()) {
            buttons.add("§d§l[捷徑] 返回上個位置§r\n§8立即回到上一次傳送或死亡地點");
            actions.add(() -> executeServiceAction(
                    player,
                    "back",
                    () -> services.getBackService().teleportBack(player)
            ));
        }

        // 快捷：一鍵整理主背包
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager != null && sortManager.isFeatureEnabled()) {
            buttons.add("§e§l[捷徑] 一鍵整理主背包§r\n§8依個人大分類規則整理主背包（不動快捷欄）");
            actions.add(() -> {
                if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                    playErrorSound(player);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法整理背包，請先回魂！");
                    return;
                }
                boolean changed = sortManager.sortPlayerMainInventory(player);
                if (changed) {
                    playSuccessSound(player);
                } else {
                    playClickSound(player);
                }
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                        changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。"
                );
            });
        }

        // 關閉選單
        buttons.add("§c§l[關閉] 關閉選單");
        actions.add(() -> playClickSound(player));

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §f主選單",
                "§7請選擇要開啟的功能分類，或直接使用下方常用捷徑：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    public boolean openCategoryForm(Player player, MainMenu.Category category) {
        if (!mainMenuFormsEnabled || !isAvailableFor(player) || category == null) {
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
                        playClickSound(player);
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
                        playClickSound(player);
                        new TeleportMenu(plugin, player).open();
                    });
                }

                WarpService warpService = services.getWarpService();
                if (warpService.isEnabled()) {
                    int warpCount = warpService.getWarpEntries(player).size();
                    buttons.add("§e§l[地標] 地點管理§r\n§8瀏覽與建立公開地標（共 " + warpCount + " 個）");
                    actions.add(() -> {
                        playClickSound(player);
                        new WarpMenu(plugin, player).open();
                    });
                }

                if (services.getBackService().isEnabled()) {
                    buttons.add("§d§l[返回] 返回上個位置§r\n§8回到上一次傳送或死亡地點");
                    actions.add(() -> executeServiceAction(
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
                    int ownedDiamonds = countPlainVanillaDiamonds(player);
                    String rtpSub = freeLeft > 0
                            ? "§8免費剩餘 " + freeLeft + "/" + maxFree + " 次（鑽石 " + ownedDiamonds + " 顆）"
                            : "§8每次消耗 " + diamondCost + " 顆原版鑽石（目前 " + ownedDiamonds + " 顆）";
                    buttons.add("§6§l[RTP] 隨機傳送§r\n" + rtpSub);
                    actions.add(() -> executeServiceAction(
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
                        playClickSound(player);
                        if (!openWaypointForm(player)) {
                            new WaypointMenu(plugin, player).open();
                        }
                    });
                }

                HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager != null && animManager.isFeatureEnabled()) {
                    boolean animOn = animManager.isAnimationEnabledFor(player);
                    buttons.add("§b§l[動畫] 無縫傳送鏡頭動畫 §7[" + (animOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8點擊切換傳送時是否播放高空俯衝轉場動畫");
                    actions.add(() -> {
                        boolean next = animManager.toggleAnimationFor(player);
                        playToggleSound(player, next);
                        BaseMenu.sendConfigMessage(plugin, player,
                                next ? "messages.home-anim-enabled" : "messages.home-anim-disabled",
                                next ? "&a已開啟無縫傳送鏡頭動畫。" : "&e已關閉無縫傳送鏡頭動畫（將改用一般傳送）。");
                        openCategoryForm(player, category);
                    });
                }
            }
            case SURVIVAL -> {
                // 1. 個人功能總控（集中 14 項開關，避免列表過長）
                var prefsMgr = plugin.getPlayerPreferencesManager();
                if (prefsMgr != null) {
                    buttons.add("§b§l[總控] ⚙ 個人功能總控面板 §7(" + prefsMgr.getAvailableKeys().size() + " 項開關)§r\n§8砍樹、挖礦、補貨、最佳工具、防爆、頭飾、夜魅、HUD 一頁全控！");
                    actions.add(() -> {
                        playClickSound(player);
                        openPreferencesHubForm(player);
                    });
                }

                // 2. 核心系統子選單
                ClaimManager claimManager = plugin.getClaimManager();
                if (claimManager != null && claimManager.settings().isEnabled()) {
                    int landCount = claimManager.getPlayerClaims(player.getUniqueId()).size();
                    long remainArea = claimManager.getRemainingArea(player.getUniqueId());
                    buttons.add("§a§l[領地] 領地管理§r\n§8已擁有 " + landCount + " 塊 · 剩餘 " + remainArea + " 格額度");
                    actions.add(() -> {
                        playClickSound(player);
                        openLandForm(player);
                    });
                }

                var mcmmoMgr = plugin.getMcMmoBridgeManager();
                if (mcmmoMgr != null && mcmmoMgr.isAvailable()) {
                    int power = mcmmoMgr.getPowerLevel(player);
                    buttons.add("§6§l[技能] mcMMO 技能總覽 §7(戰力 " + (power >= 0 ? power : "...") + ")§r\n§8查看 13 項技能等級、全服排行與個人排名");
                    actions.add(() -> {
                        playClickSound(player);
                        openMcMmoForm(player);
                    });
                }

                AutoSortManager sortManager = plugin.getAutoSortManager();
                if (sortManager != null && sortManager.isFeatureEnabled()) {
                    AutoSortManager.PlayerSortSettings sortSettings = sortManager.getSettings(player);
                    buttons.add("§e§l[整理] 自動整理設定§r\n§8背包：" + (sortSettings.inventoryAutoSort() ? "§a開" : "§c關")
                            + " §8· 容器：" + (sortSettings.containerAutoSort() ? "§a開" : "§c關") + " · 點擊調整分類順序");
                    actions.add(() -> {
                        playClickSound(player);
                        new AutoSortMenu(plugin, player).open();
                    });
                }

                TrashFilterManager filterManager = plugin.getTrashFilterManager();
                if (filterManager != null && filterManager.isFeatureEnabled()) {
                    boolean filterOn = filterManager.isFilterEnabledFor(player);
                    int entryCount = filterManager.getEntries(player).size();
                    buttons.add("§6§l[過濾] 隨身雜物過濾器 §7[" + (filterOn ? "§a開啟" : "§c暫停") + "§7]§r\n§8管理自動銷毀清單（目前 " + entryCount + " 項規則）");
                    actions.add(() -> {
                        playClickSound(player);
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
                        playClickSound(player);
                        openRightClickHarvestForm(player);
                    });
                }

                // 3. 快捷工具與操作指南
                var anvilManager = plugin.getAnvilPenaltyManager();
                if (anvilManager != null && anvilManager.isFeatureEnabled()) {
                    buttons.add("§6§l[鐵砧] 鐵砧懲罰查詢 §7[/rct]§r\n§8查詢主手裝備／附魔書懲罰等級（本服已解除 40 級上限）");
                    actions.add(() -> {
                        playClickSound(player);
                        player.performCommand("rct");
                    });
                }

                buttons.add("§a§l[副手] 快捷交換主／副手物品 §7[/offhand]§r\n§8手機基岩版免按 F 鍵一鍵交換主副手");
                actions.add(() -> {
                    playClickSound(player);
                    com.kubryan.sfutilitybridge.command.OffhandCommand.swapOffhand(player);
                });

                var poseMgr = plugin.getPoseManager();
                if (poseMgr != null && poseMgr.isFeatureEnabled()) {
                    buttons.add("§d§l[動作] 原地坐下 §7[/sit]§r\n§8原地坐下休息（也可空手右鍵樓梯／半磚／地毯）");
                    actions.add(() -> {
                        playClickSound(player);
                        poseMgr.toggleSitInPlace(player);
                    });
                }

                buttons.add("§e§l[指南] 世界便利功能總覽§r\n§8特化命名、銅塊氧還、蜂箱資訊、基岩穿透、村民背包、自動化農牧、特殊附魔");
                actions.add(() -> {
                    playClickSound(player);
                    openConvenienceGuideForm(player);
                });
            }
            case SLIMEFUN -> {
                TutorialManager tutorialManager = plugin.getTutorialManager();
                if (tutorialManager != null && tutorialManager.isFeatureEnabled()) {
                    int read = tutorialManager.countReadChapters(player);
                    int total = tutorialManager.getAllChapters().size();
                    buttons.add("§6§l[教學] Slimefun 新手教學§r\n§8已讀 " + read + " / " + total + " 章 · 主線 12 章＋全擴充導覽");
                    actions.add(() -> {
                        playClickSound(player);
                        openTutorialHomeForm(player);
                    });
                }

                MaterialPlannerManager plannerManager = plugin.getMaterialPlannerManager();
                if (plannerManager != null && plannerManager.isFeatureEnabled()) {
                    int savedCount = plannerManager.getSavedPlans(player).size();
                    buttons.add("§b§l[規劃] 製作材料規劃器§r\n§8已保存 " + savedCount + " 筆規劃 · 直接／基礎材料與背包缺料計算");
                    actions.add(() -> {
                        playClickSound(player);
                        openPlannerHomeForm(player);
                    });
                }

                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    int bpCount = BackpackQuickService.findBackpacks(player).size();
                    buttons.add("§e§l[背包] 快速開啟黏液背包 §7(" + bpCount + " 個)§r\n§8免放快捷欄直接開啟（單一背包直接開／多個選單選擇）");
                    actions.add(() -> {
                        playClickSound(player);
                        BackpackQuickService.quickOpen(plugin, player);
                    });
                }

                if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    buttons.add("§a§l[指南] 黏液科技指南書§r\n§8免攜帶實體書，點擊立即開啟");
                    actions.add(() -> {
                        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.0f);
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                            }
                        }, 2L);
                    });
                }

                if (plugin.getConfig().getBoolean("research.enabled", true)) {
                    buttons.add("§d§l[研究] 科技研究助手§r\n§8檢視並一鍵解鎖黏液科技研究");
                    actions.add(() -> {
                        playClickSound(player);
                        new ResearchMenu(plugin, player).open();
                    });
                }

                XpBankManager xpBank = plugin.getXpBankManager();
                if (xpBank != null && xpBank.isFeatureEnabled()) {
                    int balance = xpBank.getBalance(player.getUniqueId());
                    buttons.add("§e§l[銀行] 隨身經驗銀行§r\n§8存摺餘額：" + String.format(Locale.ROOT, "%,d", balance) + " 點 · 點擊存入或提領");
                    actions.add(() -> {
                        playClickSound(player);
                        openXpBankForm(player);
                    });
                }

                MultiblockBatchListener batchListener = plugin.getMultiblockBatchListener();
                if (batchListener != null && batchListener.isFeatureEnabled()) {
                    boolean batchOn = batchListener.isBatchEnabledFor(player);
                    buttons.add("§6§l[批次] 多方塊批次合成 §7[" + (batchOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8潛行右鍵多方塊機器單次最高合成 " + batchListener.getMaxOperations() + " 次");
                    actions.add(() -> {
                        boolean next = batchListener.toggleBatch(player);
                        playToggleSound(player, next);
                        BaseMenu.sendConfigMessage(plugin, player,
                                next ? "messages.multiblock-batch-enabled" : "messages.multiblock-batch-disabled",
                                next ? "&a已開啟黏液科技多方塊蹲下右鍵批次合成。" : "&e已關閉黏液科技多方塊批次合成。");
                        openCategoryForm(player, category);
                    });
                }
            }
            case EXPLORATION -> {
                QuestManager questManager = plugin.getQuestManager();
                if (questManager != null && questManager.isFeatureEnabled()) {
                    int claimed = questManager.getClaimedCount(player.getUniqueId());
                    int total = questManager.getTotalQuestCount();
                    buttons.add("§6§l[任務] SFU 開荒任務書§r\n§8已完成 " + claimed + " / " + total + " 項開荒導引");
                    actions.add(() -> {
                        playClickSound(player);
                        new QuestMenu(plugin, player).open();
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
                        playClickSound(player);
                        new ScoreboardSettingsMenu(plugin, player).open();
                    });
                }

                JadeHudManager hudManager = plugin.getJadeHudManager();
                if (hudManager != null && hudManager.isFeatureEnabled()) {
                    boolean hudOn = hudManager.isHudEnabledFor(player);
                    buttons.add("§b§l[HUD] 準心資訊顯示 §7[" + (hudOn ? "§a已開啟" : "§c已關閉") + "§7]§r\n§8點擊切換準心方塊與生物提示");
                    actions.add(() -> {
                        boolean next = hudManager.toggleHud(player);
                        playToggleSound(player, next);
                        BaseMenu.sendConfigMessage(plugin, player,
                                next ? "messages.hud-enabled" : "messages.hud-disabled",
                                next ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。");
                        openCategoryForm(player, category);
                    });
                }

                {
                    String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, player.getWorld().getName(), true));
                    buttons.add("§3§l[資訊] 玩家資訊儀表板§r\n§8" + worldDisplay + " · 延遲 " + PlayerPingResolver.getPing(player) + "ms · Lv." + player.getLevel());
                    actions.add(() -> {
                        playClickSound(player);
                        openPlayerInfoForm(player);
                    });
                }

                var soulMgr = plugin.getSoulProjectionManager();
                if (soulMgr != null && soulMgr.isFeatureEnabled() && player.hasPermission("sfutilitybridge.soul")) {
                    boolean projecting = soulMgr.isProjecting(player);
                    buttons.add(projecting
                            ? "§b§l[靈魂] 立即回魂 §7[§a出竅中§7]§r\n§8點擊返回真身位置"
                            : "§3§l[靈魂] 靈魂出竅 §7[§8未啟動§7]§r\n§8自由飛行查看建築與機器（最遠 " + (int) Math.round(soulMgr.getMaxDistance()) + " 格）");
                    actions.add(() -> {
                        playClickSound(player);
                        soulMgr.toggle(player);
                    });
                }

                AutoRestartManager restartManager = plugin.getAutoRestartManager();
                if (restartManager != null && restartManager.isFeatureEnabled()) {
                    String remain = restartManager.isScheduled()
                            ? "尚餘 " + AutoRestartManager.formatDuration(restartManager.getRemainingSeconds())
                            : "目前未排程";
                    buttons.add("§6§l[重啟] 伺服器排程重啟§r\n§8" + remain + " · 點擊查看詳細運行時間");
                    actions.add(() -> {
                        playClickSound(player);
                        String uptime = AutoRestartManager.formatDuration(restartManager.getUptimeSeconds());
                        if (restartManager.isScheduled()) {
                            player.sendMessage(BaseMenu.colorizeItemText("&6&l[定時重啟] &7已運行 &f" + uptime
                                    + " &8｜ &7距離下次重啟尚餘 &e" + AutoRestartManager.formatDuration(restartManager.getRemainingSeconds())));
                        } else {
                            player.sendMessage(BaseMenu.colorizeItemText("&6&l[定時重啟] &7已運行 &f" + uptime + " &8｜ &7目前無進行中的自動重啟排程。"));
                        }
                        openCategoryForm(player, category);
                    });
                }
            }
            case ACCOUNT -> {
                ResearchSyncManager syncManager = plugin.getResearchSyncManager();
                if (syncManager != null && syncManager.isFeatureEnabled()) {
                    Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
                    String syncSubtitle = linkedOpt
                            .map(acc -> "§a已綁定：" + toBedrockSafeText(acc.partnerName()) + " §8(點擊同步或管理)")
                            .orElse("§8尚未綁定 · 點擊產生或輸入 6 位數配對碼");
                    buttons.add("§5§l[同步] 科技研究同步§r\n" + syncSubtitle);
                    actions.add(() -> {
                        playClickSound(player);
                        openResearchSyncForm(player);
                    });
                }

                LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
                if (invManager != null && invManager.isFeatureEnabled()) {
                    buttons.add("§e§l[互通] 跨帳號背包§r\n§8開啟雙向綁定帳號的 54 格互通背包");
                    actions.add(() -> {
                        playClickSound(player);
                        openLinkedInventoryForm(player);
                    });
                }

                DiscordBridgeManager discordManager = plugin.getDiscordBridgeManager();
                if (discordManager != null && discordManager.isFeatureEnabled()
                        && discordManager.getLinkManager() != null && discordManager.getLinkManager().isAvailable()) {
                    Optional<DiscordLinkRepository.DiscordLinkRecord> dcLinked =
                            discordManager.getLinkManager().getCachedByMcUuid(player.getUniqueId());
                    String dcSub = dcLinked
                            .map(rec -> "§a已綁定：" + toBedrockSafeText(rec.discordName()))
                            .orElse("§8尚未綁定 · 點擊產生 6 位數配對碼");
                    buttons.add("§9§l[Discord] Discord 帳號綁定§r\n" + dcSub);
                    actions.add(() -> {
                        playClickSound(player);
                        openDiscordLinkForm(player);
                    });
                } else {
                    buttons.add("§7§l[Discord] Discord 帳號綁定§r\n§8目前尚未啟用（需先開啟 discord.yml 與資料庫）");
                    actions.add(() -> {
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.discord-disabled",
                                "&eDiscord 雙向連通功能目前尚未啟用。");
                    });
                }

                ResourcePackManager packManager = plugin.getResourcePackManager();
                if (packManager != null && packManager.isFeatureEnabled() && packManager.isConfigured()) {
                    buttons.add("§d§l[材質包] 附加材質包資訊§r\n§8基岩版由 Geyser 自動載入，無需手動套用 Java 包");
                    actions.add(() -> {
                        playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&d[材質包] &7基岩版材質包由 Geyser 自動發送，無需手動套用 Java 版附加材質包。"));
                    });
                }
            }
        }

        buttons.add("§7返回分類主選單");
        actions.add(() -> {
            playClickSound(player);
            openMainForm(player);
        });

        String cleanTitle = toBedrockSafeText(category.title());
        return sendSimpleForm(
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
            playErrorSound(player);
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
        sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §a右鍵收割設定",
                content,
                buttons,
                clicked -> {
                    switch (clicked) {
                        case 0 -> {
                            boolean next = harvestManager.toggleHarvest(player);
                            playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    next ? "messages.right-click-harvest-enabled" : "messages.right-click-harvest-disabled",
                                    next ? "&a已開啟農作物右鍵收割與自動補種。" : "&e已關閉農作物右鍵收割。");
                            openRightClickHarvestForm(player);
                        }
                        case 1 -> {
                            boolean next = harvestManager.toggleSkipSeeds(player);
                            playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    next ? "messages.right-click-harvest-skip-seeds-enabled" : "messages.right-click-harvest-skip-seeds-disabled",
                                    next
                                            ? "&a已開啟「收穫不掉種子」（右鍵收割時將自動過濾多餘種子）。"
                                            : "&e已關閉「收穫不掉種子」（右鍵收割將恢復正常掉落種子）。");
                            openRightClickHarvestForm(player);
                        }
                        default -> {
                            playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.SURVIVAL);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SURVIVAL)
        );
    }

    private void openXpBankForm(Player player) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e隨身經驗銀行目前尚未啟用。");
            return;
        }
        int balance = xpBank.getBalance(player.getUniqueId());
        int maxStorage = xpBank.getMaxStorage();
        int playerTotalXp = xpBank.getTotalExperience(player);

        String content = "§e§l■ 隨身經驗銀行\n"
                + "§7存摺餘額：§e" + String.format(Locale.ROOT, "%,d", balance)
                + " §7/ §f" + String.format(Locale.ROOT, "%,d", maxStorage) + " §7點\n"
                + "§7身上等級：§aLv." + player.getLevel()
                + " §8(" + String.format(Locale.ROOT, "%,d", playerTotalXp) + " 點)";

        List<String> buttons = List.of(
                "§a§l[存入] 存入 10 級經驗",
                "§a§l[全存] 存入身上全部經驗",
                "§b§l[提領] 提領 10 級經驗",
                "§b§l[全領] 提領存摺全部經驗",
                "§7返回黏液科技與網路"
        );
        sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §e隨身經驗銀行",
                content,
                buttons,
                clicked -> {
                    if (clicked >= 0 && clicked <= 3
                            && plugin.getSoulProjectionManager() != null
                            && plugin.getSoulProjectionManager().isProjecting(player)) {
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.soul-action-blocked",
                                "&e靈魂出竅期間無法操作經驗銀行，請先回魂！");
                        return;
                    }
                    switch (clicked) {
                        case 0 -> {
                            xpBank.depositLevels(player, 10);
                            openXpBankForm(player);
                        }
                        case 1 -> {
                            xpBank.depositAll(player);
                            openXpBankForm(player);
                        }
                        case 2 -> {
                            xpBank.withdrawLevels(player, 10);
                            openXpBankForm(player);
                        }
                        case 3 -> {
                            xpBank.withdrawAll(player);
                            openXpBankForm(player);
                        }
                        default -> {
                            playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.SLIMEFUN);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    private void openPlayerInfoForm(Player player) {
        UUID uuid = player.getUniqueId();
        var idInfo = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.resolveIdentity(player);
        long playMin = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.PLAY_ONE_MINUTE) / (20L * 60L);
        long mobKills = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.MOB_KILLS);
        long deaths = com.kubryan.sfutilitybridge.gui.PlayerInfoMenu.safeStatistic(player, org.bukkit.Statistic.DEATHS);
        String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, player.getWorld().getName(), true));
        Location loc = player.getLocation();

        StringBuilder content = new StringBuilder();
        content.append("§b§l■ 身份與連線\n");
        content.append("§7玩家：§f").append(toBedrockSafeText(player.getName())).append(" §8(基岩版)\n");
        content.append("§7權限組：§e").append(toBedrockSafeText(idInfo.group())).append("\n");
        content.append("§7前綴：§r").append(toBedrockSafeText(idInfo.prefix())).append(" §8| §7後綴：§r").append(toBedrockSafeText(idInfo.suffix())).append("\n");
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
                    .map(rec -> "§b" + toBedrockSafeText(rec.discordName()))
                    .orElse("§7未綁定");
            content.append("§7Discord：").append(dc);
        }

        List<String> buttons = List.of(
                "§a§l[重新整理] 更新即時數據",
                "§e§l[輸出] 印出詳細資訊至聊天欄",
                "§7返回探索與資訊"
        );
        sendSimpleForm(
                player,
                "§8§l個人資訊儀表板 §7| §f" + toBedrockSafeText(player.getName()),
                content.toString(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            playClickSound(player);
                            openPlayerInfoForm(player);
                        }
                        case 1 -> executeServiceAction(
                                player,
                                null,
                                () -> plugin.getServiceManager().getPlayerInfoService().showPlayerInfo(player)
                        );
                        default -> {
                            playClickSound(player);
                            openCategoryForm(player, MainMenu.Category.EXPLORATION);
                        }
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.EXPLORATION)
        );
    }

    // =========================================================================
    // 領地系統原生表單 (Land Forms)
    // =========================================================================

    public boolean openLandForm(Player player) {
        ClaimManager cm = plugin.getClaimManager();
        SelectionManager sm = plugin.getSelectionManager();
        if (cm == null || sm == null || !cm.settings().isEnabled() || !isAvailableFor(player)) {
            return false;
        }

        UUID uuid = player.getUniqueId();
        PlayerLandProfile profile = cm.getOrCreateProfile(uuid);
        long maxArea = cm.getMaxAllowedArea(uuid);
        long usedArea = cm.getUsedArea(uuid);
        long remainArea = cm.getRemainingArea(uuid);
        long totalMin = profile.activePlaytimeSeconds() / 60L;
        List<Claim> claims = cm.getPlayerClaims(uuid);
        SelectionManager.SelectionPoint first = sm.getFirstPoint(uuid);
        Claim standingClaim = cm.getClaimAt(player.getLocation());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 腳下領地速查
        if (standingClaim != null) {
            boolean canManage = cm.flagResolver().canManageClaim(player, standingClaim);
            boolean canExpand = cm.flagResolver().canExpandClaim(player, standingClaim);
            String ownerName = Optional.ofNullable(Bukkit.getOfflinePlayer(standingClaim.owner()).getName()).orElse("玩家");
            String actionHint = canManage
                    ? "點擊直接進入此領地管理"
                    : (canExpand ? "點擊使用個人額度協助擴充此領地" : "點擊顯示此領地粒子邊界");
            buttons.add("§b§l[腳下] " + toBedrockSafeText(standingClaim.name()) + " §7(" + toBedrockSafeText(ownerName) + ")§r\n§8" + actionHint);
            actions.add(() -> {
                if (canManage) {
                    playClickSound(player);
                    openLandDetailForm(player, standingClaim.id());
                } else if (canExpand) {
                    playClickSound(player);
                    openLandExpandForm(player, standingClaim.id());
                } else {
                    if (plugin.getBoundaryDisplayManager() != null) {
                        plugin.getBoundaryDisplayManager().showClaim(player, standingClaim);
                    }
                    playSuccessSound(player);
                    BaseMenu.sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                            "&a已顯示領地 &f" + standingClaim.name() + " &a的粒子邊界。");
                }
            });
        }

        if (first == null) {
            buttons.add("§a§l[圈地] 設置領地（設定第一點）§r\n§8以腳下座標設定第一個角落");
        } else {
            Location cur = player.getLocation();
            String preview = "第一點：(" + first.x() + ", " + first.z() + ")";
            if (cur.getWorld() != null && cur.getWorld().getName().equalsIgnoreCase(first.worldName())) {
                long estW = Math.abs(cur.getBlockX() - first.x()) + 1L;
                long estD = Math.abs(cur.getBlockZ() - first.z()) + 1L;
                long estArea = estW * estD;
                preview = "預估 " + estW + "×" + estD + " (" + estArea + " 格 / 剩餘 " + remainArea + ")";
            }
            buttons.add("§2§l[圈地] 設置領地（設定第二點並建立）§r\n§8" + preview);
        }
        actions.add(() -> {
            ServiceResult res = sm.selectAtPlayerFeet(player);
            if (res.status() == ServiceResult.Status.SUCCESS) {
                playSuccessSound(player);
            } else {
                playErrorSound(player);
            }
            BaseMenu.sendResult(plugin, player, res);
        });

        if (first != null) {
            buttons.add("§c§l[取消] 取消目前選區§r\n§8清除已設定的第一點");
            actions.add(() -> {
                ServiceResult res = sm.cancelSelection(player);
                playClickSound(player);
                BaseMenu.sendResult(plugin, player, res);
                openLandForm(player);
            });
        }

        buttons.add("§6§l[工具] 領取專用圈地工具§r\n§8右鍵方塊設定領地兩點");
        actions.add(() -> {
            ServiceResult res = sm.giveSelectionTool(player);
            if (res.status() == ServiceResult.Status.SUCCESS) {
                playSuccessSound(player);
            } else {
                playErrorSound(player);
            }
            BaseMenu.sendResult(plugin, player, res);
        });

        for (Claim claim : claims) {
            String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
            boolean isHere = standingClaim != null && standingClaim.id().equals(claim.id());
            int friendCount = claim.getPlayerFlagsView().size();
            buttons.add((isHere ? "§a§l[所在] " : "§b§l[領地] ") + toBedrockSafeText(claim.name())
                    + "§r\n§8" + worldDisplay + " · " + claim.width() + "×" + claim.depth()
                    + " (" + claim.area() + " 格) · 好友 " + friendCount + " 人");
            actions.add(() -> {
                playClickSound(player);
                openLandDetailForm(player, claim.id());
            });
        }

        buttons.add("§7返回生存與背包分類");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.SURVIVAL);
        });

        String standingLine = (standingClaim != null)
                ? "§7腳下位置：§a" + toBedrockSafeText(standingClaim.name())
                : "§7腳下位置：§f荒野（無主地）";
        String content = "§7可領總面積：§e" + maxArea + " §7格 §8| §7已用：§6" + usedArea + " §7格 §8| §7剩餘：§a" + remainArea + " §7格"
                + "\n§7領地數量：§b" + claims.size() + " §7/ §e" + cm.settings().maxClaimsPerPlayer()
                + " §8| §7有效遊玩：§f" + (totalMin / 60L) + "h " + (totalMin % 60L) + "m"
                + "\n" + standingLine;

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §a領地管理",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SURVIVAL)
        );
    }

    private void openLandDetailForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || !cm.flagResolver().canManageClaim(player, claim)) {
            if (cm != null && claim != null) {
                playErrorSound(player);
                BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
            }
            openLandForm(player);
            return;
        }

        String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, claim.worldName(), Bukkit.getWorld(claim.worldName()) != null));
        int friendCount = claim.getPlayerFlagsView().size();
        int customFlagCount = claim.getClaimFlagsView().size();
        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(player);
        List<String> buttons = List.of(
                "§b§l[邊界] 顯示粒子邊界§r\n§8在腳邊與四角顯示領地範圍粒子",
                "§d§l[傳送] 傳送至此領地§r\n§8傳送至領地中心安全高度",
                "§a§l[擴充] 擴充／縮減領地§r\n§8依面朝方向（" + facing.displayName() + "）快速擴充",
                "§e§l[改名] 重新命名領地§r\n§8目前名稱：" + toBedrockSafeText(claim.name()),
                "§6§l[權限] 整個領地權限 (Flags)§r\n§8已自訂 " + customFlagCount + " 項 · 支援分類瀏覽",
                "§a§l[好友] 好友與指定玩家權限§r\n§8已設定 " + friendCount + " 人 · 支援一鍵信任好友",
                "§c§l[刪除] 刪除此領地§r\n§8刪除後面積將歸還至可用額度",
                "§7返回領地清單"
        );

        sendSimpleForm(
                player,
                "§8§l領地管理 §7| §a" + toBedrockSafeText(claim.name()),
                "§7世界：§f" + worldDisplay
                        + "\n§7範圍：§fX(" + claim.minX() + "~" + claim.maxX() + ") Z(" + claim.minZ() + "~" + claim.maxZ() + ")"
                        + "\n§7面積：§e" + claim.area() + " §7格 (" + claim.width() + "×" + claim.depth() + ")",
                buttons,
                idx -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                        playErrorSound(player);
                        openLandForm(player);
                        return;
                    }
                    switch (idx) {
                        case 0 -> {
                            if (plugin.getBoundaryDisplayManager() != null) {
                                plugin.getBoundaryDisplayManager().showClaim(player, latest);
                            }
                            playSuccessSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-boundary-shown",
                                    "&a已顯示領地 &f" + latest.name() + " &a的粒子邊界。");
                        }
                        case 1 -> {
                            Location loc = cm.resolveTeleportLocation(latest);
                            if (loc == null) {
                                playErrorSound(player);
                                BaseMenu.sendConfigMessage(plugin, player, "messages.land-world-unloaded", "&c該領地所在世界目前未載入。");
                                return;
                            }
                            HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                            if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                                executeServiceAction(
                                        player,
                                        null,
                                        () -> animManager.startTeleport(
                                                player,
                                                HomeTeleportAnimationSession.TeleportKind.LAND,
                                                claim.name(),
                                                loc,
                                                null
                                        )
                                );
                                return;
                            }
                            playSuccessSound(player);
                            player.teleportAsync(loc);
                        }
                        case 2 -> {
                            playClickSound(player);
                            openLandExpandForm(player, claimId);
                        }
                        case 3 -> {
                            playClickSound(player);
                            sendCustomInputForm(
                                    player,
                                    "§8§l重新命名領地",
                                    "§f請輸入新的領地名稱 §7（限 1~16 字元，支援中英文）",
                                    "例如：主基地、倉庫",
                                    claim.name(),
                                    input -> {
                                        ServiceResult res = cm.renameClaim(player, claimId, input);
                                        if (res.status() == ServiceResult.Status.SUCCESS) {
                                            playSuccessSound(player);
                                        } else {
                                            playErrorSound(player);
                                        }
                                        BaseMenu.sendResult(plugin, player, res);
                                        openLandDetailForm(player, claimId);
                                    },
                                    () -> openLandDetailForm(player, claimId)
                            );
                        }
                        case 4 -> {
                            playClickSound(player);
                            openLandFlagsForm(player, claimId, null, null);
                        }
                        case 5 -> {
                            playClickSound(player);
                            openLandPlayerSelectForm(player, claimId);
                        }
                        case 6 -> {
                            playClickSound(player);
                            openConfirmDeleteModal(
                                    player,
                                    "領地",
                                    claim.name(),
                                    () -> {
                                        ServiceResult res = cm.deleteClaim(player, claimId);
                                        if (res.status() == ServiceResult.Status.SUCCESS) {
                                            playSuccessSound(player);
                                        } else {
                                            playErrorSound(player);
                                        }
                                        BaseMenu.sendResult(plugin, player, res);
                                        openLandForm(player);
                                    },
                                    () -> openLandDetailForm(player, claimId)
                            );
                        }
                        default -> {
                            playClickSound(player);
                            openLandForm(player);
                        }
                    }
                },
                () -> openLandForm(player)
        );
    }

    private void openLandExpandForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            openLandForm(player);
            return;
        }
        ClaimManager.ExpandDirection facing = ClaimManager.ExpandDirection.fromPlayerFacing(player);
        long myRemaining = cm.getRemainingArea(player.getUniqueId());
        boolean isFriend = !player.getUniqueId().equals(claim.owner());
        long myContrib = claim.getContribution(player.getUniqueId());
        boolean canManage = cm.flagResolver().canManageClaim(player, claim);
        List<String> buttons = List.of(
                "§a§l[+5 格] 往面向方向擴充 5 格§r\n§8方向：" + facing.displayName(),
                "§2§l[+10 格] 往面向方向擴充 10 格§r\n§8方向：" + facing.displayName(),
                "§b§l[+20 格] 往面向方向擴充 20 格§r\n§8方向：" + facing.displayName(),
                "§6§l[四面 +5] 東西南北各擴充 5 格§r\n§8同時向外擴張四個邊界",
                "§e§l[自訂] 手動輸入擴充格數§r\n§8往 " + facing.displayName() + " 擴充自訂格數",
                "§c§l[-5 格] 從面向方向縮減 5 格§r\n§8縮減範圍並歸還領地額度",
                canManage ? "§7返回領地詳細管理" : "§7返回領地清單"
        );
        sendSimpleForm(
                player,
                "§8§l領地擴充 §7| §a" + toBedrockSafeText(claim.name()),
                "§7目前尺寸：§e" + claim.width() + "×" + claim.depth() + " §7(" + claim.area() + " 格)"
                        + "\n§7你的剩餘額度：§b" + myRemaining + " §7格" + (isFriend ? " §d(扣除你的額度)" : "")
                        + (isFriend ? "\n§7你已贊助此領地：§d" + myContrib + " §7格" : "")
                        + "\n§7目前面向：§e" + facing.displayName(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> applyBedrockLandResize(player, cm, claimId, facing, 5, true);
                        case 1 -> applyBedrockLandResize(player, cm, claimId, facing, 10, true);
                        case 2 -> applyBedrockLandResize(player, cm, claimId, facing, 20, true);
                        case 3 -> applyBedrockLandResize(player, cm, claimId, ClaimManager.ExpandDirection.ALL, 5, true);
                        case 4 -> sendCustomInputForm(
                                player,
                                "§8§l自訂領地擴充",
                                "§f請輸入要往 §e" + facing.displayName() + " §f擴充的格數（1～500）",
                                "例如：15",
                                "10",
                                input -> {
                                    int amt;
                                    try {
                                        amt = Integer.parseInt(input.trim());
                                    } catch (NumberFormatException ex) {
                                        playErrorSound(player);
                                        BaseMenu.sendConfigMessage(plugin, player, "messages.land-expand-invalid-amount", "&c請輸入有效的正整數格數（1～500）。");
                                        openLandExpandForm(player, claimId);
                                        return;
                                    }
                                    applyBedrockLandResize(player, cm, claimId, facing, amt, true);
                                },
                                () -> openLandExpandForm(player, claimId)
                        );
                        case 5 -> applyBedrockLandResize(player, cm, claimId, facing, 5, false);
                        default -> {
                            playClickSound(player);
                            Claim latest = cm.getClaimById(claimId);
                            if (latest != null && cm.flagResolver().canManageClaim(player, latest)) {
                                openLandDetailForm(player, claimId);
                            } else {
                                openLandForm(player);
                            }
                        }
                    }
                },
                () -> {
                    Claim latest = cm.getClaimById(claimId);
                    if (latest != null && cm.flagResolver().canManageClaim(player, latest)) {
                        openLandDetailForm(player, claimId);
                    } else {
                        openLandForm(player);
                    }
                }
        );
    }

    private void applyBedrockLandResize(
            Player player,
            ClaimManager cm,
            UUID claimId,
            ClaimManager.ExpandDirection dir,
            int amount,
            boolean expand
    ) {
        ServiceResult res = expand
                ? cm.expandClaim(player, claimId, dir, amount)
                : cm.contractClaim(player, claimId, dir, amount);
        if (res.status() == ServiceResult.Status.SUCCESS) {
            playSuccessSound(player);
        } else {
            playErrorSound(player);
        }
        BaseMenu.sendResult(plugin, player, res);
        openLandExpandForm(player, claimId);
    }

    private void openLandPlayerSelectForm(Player player, UUID claimId) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null) {
            openLandForm(player);
            return;
        }

        List<UUID> candidates = new ArrayList<>();
        for (UUID configured : claim.getPlayerFlagsView().keySet()) {
            if (!configured.equals(claim.owner()) && !candidates.contains(configured)) {
                candidates.add(configured);
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            UUID uid = online.getUniqueId();
            if (!uid.equals(claim.owner()) && !candidates.contains(uid)) {
                candidates.add(uid);
            }
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l[輸入] 手動輸入玩家名稱§r\n§8可新增離線好友的領地權限");
        actions.add(() -> {
            playClickSound(player);
            sendCustomInputForm(
                    player,
                    "§8§l指定玩家領地權限",
                    "§f請輸入目標玩家名稱：",
                    "例如：Steve 或 .BedrockName",
                    "",
                    input -> {
                        String name = (input == null) ? "" : input.trim();
                        Player online = Bukkit.getPlayerExact(name);
                        OfflinePlayer target = (online != null) ? online : Bukkit.getOfflinePlayer(name);
                        if (target == null || (!target.isOnline() && !target.hasPlayedBefore())) {
                            playErrorSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-player-not-found", "&c找不到該玩家紀錄。");
                            openLandPlayerSelectForm(player, claimId);
                            return;
                        }
                        if (target.getUniqueId().equals(claim.owner())) {
                            playErrorSound(player);
                            BaseMenu.sendConfigMessage(plugin, player, "messages.land-cannot-target-owner", "&e領地擁有者已擁有全部權限，無需另外設定。");
                            openLandPlayerSelectForm(player, claimId);
                            return;
                        }
                        openLandFlagsForm(player, claimId, target.getUniqueId(), null);
                    },
                    () -> openLandPlayerSelectForm(player, claimId)
            );
        });

        for (UUID uid : candidates) {
            String name = toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(uid).getName()).orElse(uid.toString().substring(0, 8)));
            boolean online = Bukkit.getPlayer(uid) != null;
            boolean trusted = LandDetailMenu.isTrustedFriend(claim, uid);
            int overrides = claim.getPlayerFlagsView().getOrDefault(uid, java.util.Map.of()).size();
            String badge = trusted ? "§a[已信任]" : (online ? "§f[在線]" : "§7[離線]");
            buttons.add(badge + " §f§l" + name + "§r\n§8自訂權限 " + overrides + " 項 · 點擊一鍵信任或編輯");
            actions.add(() -> {
                playClickSound(player);
                openLandFlagsForm(player, claimId, uid, null);
            });
        }

        buttons.add("§7返回領地詳細");
        actions.add(() -> {
            playClickSound(player);
            openLandDetailForm(player, claimId);
        });

        sendSimpleForm(
                player,
                "§8§l好友與玩家權限 §7| §a" + toBedrockSafeText(claim.name()),
                "§7請選擇要設定權限的玩家（支援一鍵信任好友或細項調整）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openLandDetailForm(player, claimId)
        );
    }

    private void openLandFlagsForm(Player player, UUID claimId, UUID targetUuid, LandFlag.Category category) {
        ClaimManager cm = plugin.getClaimManager();
        Claim claim = (cm != null) ? cm.getClaimById(claimId) : null;
        if (cm == null || claim == null || !cm.flagResolver().canManageClaim(player, claim)) {
            openLandForm(player);
            return;
        }

        LandFlag.Category nextCategory = switch (category) {
            case null -> LandFlag.Category.PLAYER;
            case PLAYER -> LandFlag.Category.ENVIRONMENT;
            case ENVIRONMENT -> LandFlag.Category.SLIMEFUN;
            case SLIMEFUN -> null;
        };
        String catLabel = (category == null) ? "全部權限" : category.displayName();
        String nextCatLabel = (nextCategory == null) ? "全部權限" : nextCategory.displayName();

        List<LandFlag> flags = LandFlag.byCategory(category);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 分類切換按鈕
        buttons.add("§b§l[分類] 目前顯示：" + catLabel + "§r\n§8點擊切換為「" + nextCatLabel + "」");
        actions.add(() -> {
            playClickSound(player);
            openLandFlagsForm(player, claimId, targetUuid, nextCategory);
        });

        // 2. 指定玩家模式：一鍵信任好友開關
        if (targetUuid != null) {
            boolean trusted = LandDetailMenu.isTrustedFriend(claim, targetUuid);
            String targetName = toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(targetUuid).getName()).orElse("玩家"));
            buttons.add(trusted
                    ? "§c§l[解除] 解除好友信任§r\n§8將常用好友權限重設回繼承預設"
                    : "§a§l[一鍵] 信任好友 " + targetName + "§r\n§8一次開放建築、容器、機關與黏液科技機器");
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                    playErrorSound(player);
                    BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                    openLandForm(player);
                    return;
                }
                boolean nowTrusted = LandDetailMenu.toggleTrustedFriend(cm, latest, targetUuid);
                playToggleSound(player, nowTrusted);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        nowTrusted ? "messages.land-friend-trusted" : "messages.land-friend-untrusted",
                        nowTrusted
                                ? "&a已一鍵信任好友 &f" + targetName + " &a（開放建築、箱子、互動與黏液科技機器權限）。"
                                : "&e已解除好友 &f" + targetName + " &e的快捷信任權限。"
                );
                openLandFlagsForm(player, claimId, targetUuid, category);
            });
        }

        // 3. 逐項 Flag（繁體中文名稱 + 說明 + 狀態）
        for (LandFlag flag : flags) {
            FlagState state = (targetUuid == null)
                    ? claim.getClaimFlag(flag)
                    : claim.getPlayerFlag(targetUuid, flag);
            boolean defaultVal = cm.settings().getDefaultFlag(flag);
            String badge = switch (state) {
                case ALLOW -> "§a[允許]";
                case DENY -> "§c[拒絕]";
                case INHERIT -> "§7[繼承·" + (defaultVal ? "§a允" : "§c拒") + "§7]";
            };
            buttons.add(badge + " §f§l" + flag.displayName() + "§r\n§8" + flag.description());
            actions.add(() -> {
                Claim latest = cm.getClaimById(claimId);
                if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                    playErrorSound(player);
                    BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                    openLandForm(player);
                    return;
                }
                FlagState cur = (targetUuid == null) ? latest.getClaimFlag(flag) : latest.getPlayerFlag(targetUuid, flag);
                FlagState next = switch (cur) {
                    case INHERIT -> FlagState.ALLOW;
                    case ALLOW -> FlagState.DENY;
                    case DENY -> FlagState.INHERIT;
                };
                if (targetUuid == null) {
                    latest.setClaimFlag(flag, next);
                } else {
                    latest.setPlayerFlag(targetUuid, flag, next);
                }
                cm.markDirty();
                cm.saveAsync();
                playClickSound(player);
                openLandFlagsForm(player, claimId, targetUuid, category);
            });
        }

        // 4. 全部重設與返回
        buttons.add("§6§l[重設] 全部恢復為繼承預設§r\n§8清除所有手動覆寫的權限項目");
        actions.add(() -> {
            Claim latest = cm.getClaimById(claimId);
            if (latest == null || !cm.flagResolver().canManageClaim(player, latest)) {
                playErrorSound(player);
                BaseMenu.sendResult(plugin, player, ServiceResult.noPermission());
                openLandForm(player);
                return;
            }
            for (LandFlag flag : LandFlag.values()) {
                if (targetUuid == null) {
                    latest.setClaimFlag(flag, FlagState.INHERIT);
                } else {
                    latest.setPlayerFlag(targetUuid, flag, FlagState.INHERIT);
                }
            }
            cm.markDirty();
            cm.saveAsync();
            playSuccessSound(player);
            openLandFlagsForm(player, claimId, targetUuid, category);
        });

        buttons.add(targetUuid == null ? "§7返回領地詳細" : "§7返回好友名單");
        actions.add(() -> {
            playClickSound(player);
            if (targetUuid == null) {
                openLandDetailForm(player, claimId);
            } else {
                openLandPlayerSelectForm(player, claimId);
            }
        });

        String title = (targetUuid == null)
                ? "§8§l領地權限 §7| §e" + toBedrockSafeText(claim.name())
                : "§8§l玩家權限 §7| §a" + toBedrockSafeText(Optional.ofNullable(Bukkit.getOfflinePlayer(targetUuid).getName()).orElse("玩家"));

        sendSimpleForm(
                player,
                title,
                "§7目前分類：§b" + catLabel + " §8(" + flags.size() + " 項)\n§7點擊任一項目循環切換：允許 → 拒絕 → 繼承預設",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> {
                    if (targetUuid == null) {
                        openLandDetailForm(player, claimId);
                    } else {
                        openLandPlayerSelectForm(player, claimId);
                    }
                }
        );
    }

    // =========================================================================
    // 計分板模組設定原生表單 (Scoreboard Settings Form)
    // =========================================================================

    public boolean openScoreboardSettingsForm(Player player) {
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        if (sidebarManager == null || !sidebarManager.isFeatureEnabled() || !isAvailableFor(player)) {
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
            playToggleSound(player, next);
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
                    playErrorSound(player);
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
                playToggleSound(player, next);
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
            playSuccessSound(player);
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
            playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return sendSimpleForm(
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

    public boolean openAutoSortForm(Player player) {
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager == null || !sortManager.isFeatureEnabled() || !isAvailableFor(player)) {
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

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §e自動整理設定",
                "§7整理時僅合併完整資料完全相同的物品，\n§7並永遠保留快捷欄、裝備欄與副手位置不變。",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> {
                            boolean next = sortManager.toggleInventoryAutoSort(player);
                            playToggleSound(player, next);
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
                            playToggleSound(player, next);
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
                            playToggleSound(player, next);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    next ? "messages.auto-sort-quick-enabled" : "messages.auto-sort-quick-disabled",
                                    next ? "&a已開啟快捷整理（Shift + 右鍵點擊空格）。" : "&e已關閉快捷整理。"
                            );
                            openAutoSortForm(player);
                        }
                        case 3 -> {
                            playClickSound(player);
                            openAutoSortOrderForm(player);
                        }
                        case 4 -> {
                            sortManager.resetCategoryOrder(player);
                            playSuccessSound(player);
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
                                playSuccessSound(player);
                            } else {
                                playClickSound(player);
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
                            playClickSound(player);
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
                    playClickSound(player);
                }
                openAutoSortOrderForm(player);
            });
        }

        buttons.add("§e§l[重設] 恢復預設分類順序");
        actions.add(() -> {
            sortManager.resetCategoryOrder(player);
            playSuccessSound(player);
            openAutoSortOrderForm(player);
        });

        buttons.add("§7返回自動整理設定");
        actions.add(() -> {
            playClickSound(player);
            openAutoSortForm(player);
        });

        sendSimpleForm(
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

    // =========================================================================
    // 傳送系統原生表單 (Teleport Forms)
    // =========================================================================

    public boolean openTeleportForm(Player player) {
        if (!teleportMenuFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        if (!teleportService.isEnabled()) {
            playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return true;
        }

        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        List<TpaRequestManager.PendingTpaRequest> pending = (tpaManager != null && tpaManager.isFeatureEnabled())
                ? tpaManager.getPendingRequests(player.getUniqueId())
                : List.of();

        List<Player> candidates = new ArrayList<Player>(Bukkit.getOnlinePlayers()).stream()
                .filter(p -> !p.getUniqueId().equals(player.getUniqueId()))
                .filter(player::canSee)
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 置頂顯示待回應的傳送請求
        long now = System.currentTimeMillis();
        for (TpaRequestManager.PendingTpaRequest req : pending) {
            String tag = req.teleportHere() ? "TPAHere" : "TPA";
            long remain = req.getRemainingSeconds(now);
            buttons.add("§6§l[待回應] " + toBedrockSafeText(req.requesterName()) + " §e(" + tag + ")§r\n§8剩餘 " + remain + " 秒 · 點擊接受或拒絕");
            actions.add(() -> {
                playClickSound(player);
                openPendingTpaActionForm(player, req);
            });
        }

        // 2. 手動輸入玩家名稱
        buttons.add("§a§l[輸入] 手動輸入玩家名稱§r\n§8輸入玩家 ID 發送 TPA 或 TPAHere");
        actions.add(() -> {
            playClickSound(player);
            openManualTpaCustomForm(player);
        });

        // 3. 線上玩家列表
        for (Player target : candidates) {
            UUID targetUuid = target.getUniqueId();
            String targetName = target.getName();
            String platform = teleportService.isBedrockPlayer(target) ? "§b[基岩]" : "§a[Java]";
            String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true));
            buttons.add("§f§l" + targetName + " " + platform + "§r\n§8所在世界：" + worldDisplay + " · 點擊選擇傳送方式");
            actions.add(() -> {
                playClickSound(player);
                Player onlineTarget = Bukkit.getPlayer(targetUuid);
                if (onlineTarget == null || !onlineTarget.isOnline()) {
                    playErrorSound(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.tpa-target-offline",
                            "&c目標玩家已離線。"
                    );
                    openTeleportForm(player);
                    return;
                }
                openPlayerTpaTargetForm(player, onlineTarget);
            });
        }

        // 4. 重新整理與返回主選單
        buttons.add("§e§l[刷新] 重新整理清單§r\n§8重新載入線上玩家與待回應請求");
        actions.add(() -> {
            playClickSound(player);
            openTeleportForm(player);
        });

        buttons.add("§7返回主選單");
        actions.add(() -> {
            playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        String content = pending.isEmpty()
                ? "§7目前線上共有 §b" + candidates.size() + " §7位其他玩家，請選擇要傳送的對象："
                : "§6你目前有 §e" + pending.size() + " §6筆待回應的傳送請求（已置頂顯示）：";

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §b傳送系統",
                content,
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    private void openPendingTpaActionForm(Player player, TpaRequestManager.PendingTpaRequest req) {
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        Player requester = Bukkit.getPlayer(req.requesterUuid());
        String locationInfo = (tpaManager != null)
                ? toBedrockSafeText(tpaManager.formatLocationContext(requester, player))
                : "§8位置未知";
        String typeDesc = req.teleportHere()
                ? "§d邀請你傳送至對方身邊 (TPAHere)"
                : "§b請求傳送至你身邊 (TPA)";

        List<String> buttons = List.of(
                "§2§l[接受] 接受此傳送請求",
                "§c§l[拒絕] 拒絕此傳送請求",
                "§7返回傳送選單"
        );

        sendSimpleForm(
                player,
                "§8§l回應傳送請求 §7| §e" + toBedrockSafeText(req.requesterName()),
                "§7發起玩家：§f" + toBedrockSafeText(req.requesterName())
                        + "\n§7請求類型：" + typeDesc
                        + "\n§7對方位置：" + locationInfo,
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> executeServiceAction(
                                player,
                                null,
                                () -> teleportService.acceptTpa(player, req.requesterName()),
                                result -> {
                                    if (result != null && result.status() == ServiceResult.Status.SUCCESS
                                            && tpaManager != null && !tpaManager.isOverrideEssentialsCommands()) {
                                        tpaManager.consumeByRequesterName(player.getUniqueId(), req.requesterName());
                                    }
                                }
                        );
                        case 1 -> executeServiceAction(
                                player,
                                null,
                                () -> teleportService.denyTpa(player, req.requesterName()),
                                result -> {
                                    if (result != null && result.status() == ServiceResult.Status.SUCCESS
                                            && tpaManager != null && !tpaManager.isOverrideEssentialsCommands()) {
                                        tpaManager.consumeByRequesterName(player.getUniqueId(), req.requesterName());
                                    }
                                    openTeleportForm(player);
                                }
                        );
                        default -> {
                            playClickSound(player);
                            openTeleportForm(player);
                        }
                    }
                },
                () -> openTeleportForm(player)
        );
    }

    private void openPlayerTpaTargetForm(Player player, Player target) {
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        String targetName = target.getName();
        String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true));

        List<String> buttons = List.of(
                "§b§l[TPA] 傳送至對方身邊§r\n§8請求傳送到 " + targetName + " 的位置",
                "§d§l[TPAHere] 邀請對方傳送過來§r\n§8邀請 " + targetName + " 傳送到你的位置",
                "§7返回傳送選單"
        );

        sendSimpleForm(
                player,
                "§8§l發送傳送請求 §7| §f" + targetName,
                "§7目標玩家：§f" + targetName + "\n§7所在世界：§f" + worldDisplay,
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> executeServiceAction(
                                player,
                                "tpa-send",
                                () -> teleportService.sendTpa(player, targetName)
                        );
                        case 1 -> executeServiceAction(
                                player,
                                "tpa-send",
                                () -> teleportService.sendTpaHere(player, targetName)
                        );
                        default -> {
                            playClickSound(player);
                            openTeleportForm(player);
                        }
                    }
                },
                () -> openTeleportForm(player)
        );
    }

    private void openManualTpaCustomForm(Player player) {
        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, "§8§l手動發送傳送請求");
            customInputMethod.invoke(builder, "§f請輸入目標玩家名稱：", "例如：Steve 或 .BedrockName", "");
            boolean hasToggle = (customToggleMethod != null && customAsToggleMethod != null);
            if (hasToggle) {
                customToggleMethod.invoke(builder, "§d邀請對方傳送至你身邊 (TPAHere)", false);
            }

            Consumer<Object> validHandler = response -> {
                try {
                    String rawName = (String) customAsInputMethod.invoke(response, 0);
                    boolean teleportHere = hasToggle && Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 1));
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String trimmed = (rawName == null) ? "" : rawName.trim();
                        if (trimmed.isEmpty()) {
                            playErrorSound(player);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.chat-input-invalid",
                                    "&c玩家名稱格式無效。"
                            );
                            openTeleportForm(player);
                            return;
                        }
                        if (teleportHere) {
                            executeServiceAction(
                                    player,
                                    "tpa-send",
                                    () -> teleportService.sendTpaHere(player, trimmed)
                            );
                        } else {
                            executeServiceAction(
                                    player,
                                    "tpa-send",
                                    () -> teleportService.sendTpa(player, trimmed)
                            );
                        }
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理手動 TPA CustomForm 回應失敗", t);
                }
            };
            customValidHandlerMethod.invoke(builder, validHandler);

            Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openTeleportForm(player);
                }
            });
            customCloseHandlerMethod.invoke(builder, closeHandler);

            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送手動 TPA CustomForm 失敗", t);
            openTeleportForm(player);
        }
    }

    private int countPlainVanillaDiamonds(Player player) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null
                    && item.getType() == Material.DIAMOND
                    && !item.hasItemMeta()
                    && item.getEnchantments().isEmpty()) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private boolean isGuiSoundsEnabled() {
        return (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
    }

    private void playToggleSound(Player player, boolean enabled) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, enabled ? 1.5f : 0.9f);
        }
    }

    // =========================================================================
    // 家園系統原生表單 (Home Forms)
    // =========================================================================

    public boolean openHomeForm(Player player) {
        return openHomeForm(player, "", HomeMenu.SortMode.NAME);
    }

    public boolean openHomeForm(Player player, String searchQuery, HomeMenu.SortMode sortMode) {
        if (!homeFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        HomeService homeService = plugin.getServiceManager().getHomeService();
        String safeQuery = (searchQuery == null) ? "" : searchQuery.trim();
        HomeMenu.SortMode safeSort = (sortMode == null) ? HomeMenu.SortMode.NAME : sortMode;
        boolean hasFilter = !safeQuery.isEmpty();

        List<HomeService.HomeEntry> allHomes = new ArrayList<>(homeService.getHomeEntries(player));
        if (safeSort == HomeMenu.SortMode.WORLD) {
            allHomes.sort(Comparator
                    .comparing((HomeService.HomeEntry e) -> BaseMenu.formatWorldDisplay(plugin, e.worldName(), e.validWorld()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        } else {
            allHomes.sort(Comparator.comparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));
        }

        List<HomeService.HomeEntry> homes;
        if (hasFilter) {
            String lowerQuery = safeQuery.toLowerCase(Locale.ROOT);
            homes = allHomes.stream()
                    .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.worldName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld())
                            .toLowerCase(Locale.ROOT).contains(lowerQuery))
                    .toList();
        } else {
            homes = allHomes;
        }

        String content;
        if (allHomes.isEmpty()) {
            content = "§7你目前尚未設定任何家園。\n§e點擊下方按鈕即可將目前位置設為新家園：";
        } else if (homes.isEmpty()) {
            content = "§e找不到符合「§f" + toBedrockSafeText(safeQuery) + "§e」的家園 §8(共 " + allHomes.size() + " 個)\n§7點擊下方搜尋按鈕可重新輸入或清除篩選：";
        } else if (hasFilter) {
            content = "§7篩選「§f" + toBedrockSafeText(safeQuery) + "§7」：顯示 §a" + homes.size() + " §7/ §f" + allHomes.size()
                    + " §7個家園\n§7排序方式：§6" + safeSort.getLabel();
        } else {
            content = "§7目前共有 §a" + homes.size() + " §7個家園（點擊家園可傳送或刪除）\n§7排序方式：§6" + safeSort.getLabel();
        }

        List<String> buttons = new ArrayList<>(homes.size() + 4);
        List<Runnable> actions = new ArrayList<>(homes.size() + 4);

        buttons.add("§a§l[新增] 設定新家園§r\n§8將目前腳下位置設為家園");
        actions.add(() -> {
            playClickSound(player);
            openSetHomeCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l[搜尋] 搜尋家園 §7[§f" + toBedrockSafeText(safeQuery) + "§7]§r\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l[搜尋] 搜尋家園§r\n§8依家園名稱或世界名稱篩選");
        actions.add(() -> {
            playClickSound(player);
            openHomeSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l[排序] 排序方式：§f" + safeSort.getLabel() + "§r\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            playClickSound(player);
            openHomeForm(player, safeQuery, safeSort.next());
        });

        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isFeatureEnabled()) {
            boolean animOn = animManager.isAnimationEnabledFor(player);
            buttons.add("§3§l[動畫] 歸航鏡頭動畫：" + (animOn ? "§a已開啟" : "§7已關閉")
                    + "§r\n§8" + (animOn ? "點擊關閉（改回直接傳送）" : "點擊開啟（3 秒歸航協議與升降鏡頭）"));
            actions.add(() -> {
                boolean next = animManager.toggleAnimationFor(player);
                playToggleSound(player, next);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.home-teleport-anim-enabled" : "messages.home-teleport-anim-disabled",
                        next
                                ? "&a已開啟家園無縫傳送鏡頭動畫（歸航協議）。"
                                : "&e已關閉家園無縫傳送鏡頭動畫，改回直接傳送。"
                );
                openHomeForm(player, safeQuery, safeSort);
            });
        }

        for (HomeService.HomeEntry home : homes) {
            String rawHomeName = home.name();
            String safeHomeName = toBedrockSafeText((rawHomeName == null || rawHomeName.isBlank()) ? "未命名家園" : rawHomeName);
            String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, home.worldName(), home.validWorld()));
            buttons.add("§2§l[家園] §f§l" + safeHomeName + "§r\n§7" + worldDisplay + " §8(" + home.formatCoords() + ")");
            actions.add(() -> {
                playClickSound(player);
                openHomeActionForm(player, rawHomeName, safeQuery, safeSort);
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §2家園系統",
                content,
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    private void openHomeSearchCustomForm(Player player, String currentQuery, HomeMenu.SortMode sortMode) {
        sendCustomInputForm(
                player,
                "§8§l搜尋家園",
                "§f請輸入家園名稱或世界關鍵字 §7（留空或輸入 - 清除篩選）",
                "例如：base、礦場、地獄",
                currentQuery,
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    String nextQuery = (trimmed.equals("-") || trimmed.equalsIgnoreCase("clear") || trimmed.equals("清除"))
                            ? ""
                            : trimmed;
                    openHomeForm(player, nextQuery, sortMode);
                },
                () -> openHomeForm(player, currentQuery, sortMode)
        );
    }

    public boolean openXpBankForm(Player player, Runnable onReturn) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }

        int balance = xpBank.getBalance(player.getUniqueId());
        int equivLevel = xpBank.estimateLevelForExperience(balance);
        int currentXp = xpBank.getTotalExperience(player);

        List<String> buttons = List.of(
                "§a§l[存入] 存入身上全部經驗§r\n§8將目前身上 " + currentXp + " 點經驗全部存入存摺",
                "§2§l[存入] 存入 5 級經驗§r\n§8保留其餘等級，僅存入 5 級經驗點數",
                "§b§l[提領] 提領 5 級經驗§r\n§8從存摺提領足以升級 5 級的經驗",
                "§3§l[提領] 提領 10 級經驗§r\n§8從存摺提領足以升級 10 級的經驗",
                "§6§l[提領] 提領全部餘額§r\n§8將存摺內 " + balance + " 點經驗一次領出",
                "§7返回科技研究助手"
        );

        Runnable returnAction = (onReturn != null) ? onReturn : () -> new MainMenu(plugin, player).open();

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §6隨身經驗存摺",
                "§7存摺餘額：§b§l" + balance + " §7點 §8(約 0 → " + equivLevel + " 級)"
                        + "\n§7身上持有：§e" + currentXp + " §7點 §8(目前 " + player.getLevel() + " 級)",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> {
                            xpBank.depositAll(player);
                            openXpBankForm(player, returnAction);
                        }
                        case 1 -> {
                            xpBank.depositLevels(player, 5);
                            openXpBankForm(player, returnAction);
                        }
                        case 2 -> {
                            xpBank.withdrawLevels(player, 5);
                            openXpBankForm(player, returnAction);
                        }
                        case 3 -> {
                            xpBank.withdrawLevels(player, 10);
                            openXpBankForm(player, returnAction);
                        }
                        case 4 -> {
                            xpBank.withdrawAll(player);
                            openXpBankForm(player, returnAction);
                        }
                        default -> {
                            playClickSound(player);
                            returnAction.run();
                        }
                    }
                },
                returnAction
        );
    }

    private void openHomeActionForm(Player player, String homeName, String searchQuery, HomeMenu.SortMode sortMode) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        String safeHomeName = toBedrockSafeText((homeName == null || homeName.isBlank()) ? "未命名家園" : homeName);
        List<String> buttons = List.of(
                "§2§l[傳送] 立即傳送至此家園",
                "§e§l[改名] 重新命名此家園",
                "§c§l[刪除] 刪除此家園",
                "§7返回家園清單"
        );

        sendSimpleForm(
                player,
                "§8§l家園操作 §7| §a" + safeHomeName,
                "§7請選擇要對家園 §f§l" + safeHomeName + " §r§7執行的動作：",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> executeServiceAction(
                                player,
                                "home-teleport",
                                () -> homeService.teleportHome(player, homeName)
                        );
                        case 1 -> {
                            playClickSound(player);
                            openRenameHomeCustomForm(player, homeName, searchQuery, sortMode);
                        }
                        case 2 -> {
                            playClickSound(player);
                            openConfirmDeleteModal(
                                    player,
                                    "家園",
                                    safeHomeName,
                                    () -> executeServiceAction(
                                            player,
                                            null,
                                            () -> homeService.deleteHome(player, homeName),
                                            () -> openHomeForm(player, searchQuery, sortMode)
                                    ),
                                    () -> openHomeActionForm(player, homeName, searchQuery, sortMode)
                            );
                        }
                        default -> {
                            playClickSound(player);
                            openHomeForm(player, searchQuery, sortMode);
                        }
                    }
                },
                () -> openHomeForm(player, searchQuery, sortMode)
        );
    }

    private void openRenameHomeCustomForm(
            Player player,
            String oldHomeName,
            String searchQuery,
            HomeMenu.SortMode sortMode
    ) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        String safeOld = toBedrockSafeText(oldHomeName);
        sendCustomInputForm(
                player,
                "§8§l重新命名家園",
                "§f請輸入家園「§e" + safeOld + "§f」的新名稱 §7（限 1~16 字元，支援中英文）",
                "例如：主家、礦場、base",
                safeOld,
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidHomeName(trimmed)) {
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openHomeForm(player, searchQuery, sortMode);
                        return;
                    }
                    executeServiceAction(
                            player,
                            null,
                            () -> homeService.renameHome(player, oldHomeName, trimmed),
                            () -> openHomeForm(player, searchQuery, sortMode)
                    );
                },
                () -> openHomeActionForm(player, oldHomeName, searchQuery, sortMode)
        );
    }

    private void openSetHomeCustomForm(Player player, String searchQuery, HomeMenu.SortMode sortMode) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        if (!homeService.isEnabled()) {
            playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        sendCustomInputForm(
                player,
                "§8§l設定新家園",
                "§f請輸入家園名稱 §7（限 1~16 字元，支援中英文、數字、_ 與 -）",
                "例如：base、礦場、home1",
                "",
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidHomeName(trimmed)) {
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openHomeForm(player, searchQuery, sortMode);
                        return;
                    }
                    executeServiceAction(
                            player,
                            null,
                            () -> homeService.setHome(player, trimmed),
                            () -> openHomeForm(player, searchQuery, sortMode)
                    );
                },
                () -> openHomeForm(player, searchQuery, sortMode)
        );
    }

    // =========================================================================
    // 公開地標原生表單 (Warp Forms)
    // =========================================================================

    public boolean openWarpForm(Player player) {
        return openWarpForm(player, "", WarpMenu.SortMode.NAME);
    }

    public boolean openWarpForm(Player player, String searchQuery, WarpMenu.SortMode sortMode) {
        if (!warpFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        WarpService warpService = plugin.getServiceManager().getWarpService();
        String safeQuery = (searchQuery == null) ? "" : searchQuery.trim();
        WarpMenu.SortMode safeSort = (sortMode == null) ? WarpMenu.SortMode.NAME : sortMode;
        boolean hasFilter = !safeQuery.isEmpty();

        List<WarpService.WarpEntry> allEntries = new ArrayList<>(warpService.getWarpEntries(player));
        UUID viewerUuid = player.getUniqueId();

        switch (safeSort) {
            case MINE_FIRST -> allEntries.sort(Comparator
                    .comparing((WarpService.WarpEntry e) -> !(e.ownerUuid() != null && e.ownerUuid().equals(viewerUuid)))
                    .thenComparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
            case WORLD -> allEntries.sort(Comparator
                    .comparing((WarpService.WarpEntry e) -> BaseMenu.formatWorldDisplay(plugin, e.worldName(), e.validWorld()), String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
            case NAME -> allEntries.sort(Comparator.comparing(WarpService.WarpEntry::name, String.CASE_INSENSITIVE_ORDER));
        }

        List<WarpService.WarpEntry> entries;
        if (hasFilter) {
            String lowerQuery = safeQuery.toLowerCase(Locale.ROOT);
            entries = allEntries.stream()
                    .filter(entry -> entry.name().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.ownerName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || entry.worldName().toLowerCase(Locale.ROOT).contains(lowerQuery)
                            || BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld())
                            .toLowerCase(Locale.ROOT).contains(lowerQuery))
                    .toList();
        } else {
            entries = allEntries;
        }

        boolean admin = warpService.isWarpAdmin(player);
        boolean unlimited = warpService.hasUnlimitedWarps(player);
        int owned = warpService.getOwnedWarpCount(player);
        int max = warpService.getMaxWarpsPerPlayer();
        String quotaLine = unlimited
                ? (admin ? "§7個人額度：§d管理員無限制" : "§7個人額度：§d無限制")
                : "§7個人額度：§e" + owned + " §7/ §e" + max + " §7個";

        String content;
        if (allEntries.isEmpty()) {
            content = quotaLine + "\n§7目前沒有可用的公開地標，點擊下方建立第一個地標：";
        } else if (entries.isEmpty()) {
            content = quotaLine + "\n§e找不到符合「§f" + toBedrockSafeText(safeQuery) + "§e」的地標 §8(共 " + allEntries.size() + " 個)";
        } else if (hasFilter) {
            content = quotaLine + "\n§7篩選「§f" + toBedrockSafeText(safeQuery) + "§7」：顯示 §e" + entries.size() + " §7/ §f" + allEntries.size()
                    + " §7個地標（§6" + safeSort.getLabel() + "§7）";
        } else {
            content = quotaLine + "\n§7目前共有 §e" + entries.size() + " §7個可用地標（§6" + safeSort.getLabel() + "§7）：";
        }

        List<String> buttons = new ArrayList<>(entries.size() + 4);
        List<Runnable> actions = new ArrayList<>(entries.size() + 4);

        buttons.add("§a§l[新增] 創建新地標§r\n§8將目前腳下位置設為公開地標");
        actions.add(() -> {
            playClickSound(player);
            openCreateWarpCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l[搜尋] 搜尋地標 §7[§f" + toBedrockSafeText(safeQuery) + "§7]§r\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l[搜尋] 搜尋地標§r\n§8依地標名稱、創建者或世界篩選");
        actions.add(() -> {
            playClickSound(player);
            openWarpSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l[排序] 排序方式：§f" + safeSort.getLabel() + "§r\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            playClickSound(player);
            openWarpForm(player, safeQuery, safeSort.next());
        });

        for (WarpService.WarpEntry entry : entries) {
            String badge = entry.canDelete() ? "§e[我的]" : "§b[地標]";
            String safeWarpName = toBedrockSafeText((entry.name() == null || entry.name().isBlank()) ? "未命名地標" : entry.name());
            String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()));
            buttons.add(badge + " §f§l" + safeWarpName + "§r\n§7" + toBedrockSafeText(entry.ownerName()) + " · " + worldDisplay + " §8(" + entry.formatCoords() + ")");
            actions.add(() -> {
                playClickSound(player);
                if (entry.canDelete()) {
                    openWarpActionForm(player, entry, safeQuery, safeSort);
                } else {
                    executeServiceAction(
                            player,
                            "warp-teleport",
                            () -> warpService.teleportWarp(player, entry.name())
                    );
                }
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §6地點管理",
                content,
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    private void openWarpSearchCustomForm(Player player, String currentQuery, WarpMenu.SortMode sortMode) {
        sendCustomInputForm(
                player,
                "§8§l搜尋公開地標",
                "§f請輸入地標名稱、創建者或世界 §7（留空或輸入 - 清除篩選）",
                "例如：spawn、shop、主世界",
                currentQuery,
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    String nextQuery = (trimmed.equals("-") || trimmed.equalsIgnoreCase("clear") || trimmed.equals("清除"))
                            ? ""
                            : trimmed;
                    openWarpForm(player, nextQuery, sortMode);
                },
                () -> openWarpForm(player, currentQuery, sortMode)
        );
    }

    private void openWarpActionForm(
            Player player,
            WarpService.WarpEntry entry,
            String searchQuery,
            WarpMenu.SortMode sortMode
    ) {
        WarpService warpService = plugin.getServiceManager().getWarpService();
        String safeWarpName = toBedrockSafeText((entry.name() == null || entry.name().isBlank()) ? "未命名地標" : entry.name());
        String worldDisplay = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()));
        List<String> buttons = List.of(
                "§2§l[傳送] 傳送至此地標",
                "§c§l[刪除] 刪除此地標",
                "§7返回地標清單"
        );

        sendSimpleForm(
                player,
                "§8§l地標操作 §7| §e" + safeWarpName,
                "§7地標名稱：§f§l" + safeWarpName
                        + "\n§7創建者：§f" + toBedrockSafeText(entry.ownerName())
                        + "\n§7所在位置：§f" + worldDisplay + " §7(" + entry.formatCoords() + ")",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> executeServiceAction(
                                player,
                                "warp-teleport",
                                () -> warpService.teleportWarp(player, entry.name())
                        );
                        case 1 -> {
                            playClickSound(player);
                            openConfirmDeleteModal(
                                    player,
                                    "公開地標",
                                    safeWarpName,
                                    () -> executeServiceAction(
                                            player,
                                            null,
                                            () -> warpService.deleteWarp(player, entry.name()),
                                            () -> openWarpForm(player, searchQuery, sortMode)
                                    ),
                                    () -> openWarpActionForm(player, entry, searchQuery, sortMode)
                            );
                        }
                        default -> {
                            playClickSound(player);
                            openWarpForm(player, searchQuery, sortMode);
                        }
                    }
                },
                () -> openWarpForm(player, searchQuery, sortMode)
        );
    }

    private void openCreateWarpCustomForm(Player player, String searchQuery, WarpMenu.SortMode sortMode) {
        WarpService warpService = plugin.getServiceManager().getWarpService();
        if (!warpService.isEnabled()) {
            playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        sendCustomInputForm(
                player,
                "§8§l創建新地標",
                "§f請輸入地標名稱 §7（限 1~16 字元，支援中英文、數字、_ 與 -）",
                "例如：spawn、shop、交易所",
                "",
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidWarpName(trimmed)) {
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.warp-input-invalid",
                                "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openWarpForm(player, searchQuery, sortMode);
                        return;
                    }
                    executeServiceAction(
                            player,
                            null,
                            () -> warpService.createWarp(player, trimmed),
                            () -> openWarpForm(player, searchQuery, sortMode)
                    );
                },
                () -> openWarpForm(player, searchQuery, sortMode)
        );
    }

    // =========================================================================
    // TPA 傳送請求彈出視窗 (TPA Modal Form)
    // =========================================================================

    public boolean openTpaRequestForm(Player target, TpaRequestManager.PendingTpaRequest request) {
        if (!isTpaPopupEnabled() || !isAvailableFor(target) || request == null) {
            return false;
        }
        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isAnimating(target)) {
            return false;
        }

        String requesterName = request.requesterName();
        Player requester = Bukkit.getPlayer(request.requesterUuid());
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        String locationInfo = (tpaManager != null)
                ? toBedrockSafeText(tpaManager.formatLocationContext(requester, target))
                : "§8位置未知";

        String directionText = request.teleportHere()
                ? "§e" + toBedrockSafeText(requesterName) + " §f邀請你傳送至對方身邊 §7(TPAHere)"
                : "§b" + toBedrockSafeText(requesterName) + " §f請求傳送至你身邊 §7(TPA)";

        String content = directionText
                + "\n§7對方位置：" + locationInfo
                + "\n\n§7請選擇是否接受此傳送請求（關閉視窗可稍後再決定）：";

        return sendModalForm(
                target,
                "§8§l收到傳送請求",
                content,
                "§2§l[接受] 接受傳送",
                "§c§l[拒絕] 拒絕請求",
                accepted -> {
                    Supplier<CompletableFuture<ServiceResult>> action = accepted
                            ? () -> plugin.getServiceManager().getTeleportService().acceptTpa(target, requesterName)
                            : () -> plugin.getServiceManager().getTeleportService().denyTpa(target, requesterName);
                    executeServiceAction(
                            target,
                            null,
                            action,
                            result -> {
                                if (result != null && result.status() == ServiceResult.Status.SUCCESS
                                        && tpaManager != null && !tpaManager.isOverrideEssentialsCommands()) {
                                    tpaManager.consumeByRequesterName(target.getUniqueId(), requesterName);
                                }
                            }
                    );
                },
                null
        );
    }

    // =========================================================================
    // 共用確認視窗與服務執行輔助
    // =========================================================================

    private void openConfirmDeleteModal(
            Player player,
            String typeLabel,
            String targetName,
            Runnable onConfirm,
            Runnable onCancel
    ) {
        String safeTargetName = toBedrockSafeText(targetName);
        sendModalForm(
                player,
                "§c§l確認刪除" + typeLabel,
                "§f確定要永久刪除" + typeLabel + " §e§l" + safeTargetName + " §r§f嗎？\n§c此操作無法復原。",
                "§c§l[確認] 永久刪除",
                "§7取消返回",
                confirmed -> {
                    if (confirmed) {
                        onConfirm.run();
                    } else if (onCancel != null) {
                        playClickSound(player);
                        onCancel.run();
                    }
                },
                onCancel
        );
    }

    private void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier
    ) {
        executeServiceAction(player, cooldownKey, actionSupplier, (Consumer<ServiceResult>) null);
    }

    private void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier,
            Runnable afterCallback
    ) {
        executeServiceAction(
                player,
                cooldownKey,
                actionSupplier,
                afterCallback != null ? result -> afterCallback.run() : null
        );
    }

    private void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier,
            Consumer<ServiceResult> afterCallback
    ) {
        if (cooldownKey != null && !cooldownKey.isBlank()) {
            long remaining = plugin.getCooldownManager().getRemainingSeconds(player, cooldownKey);
            if (remaining > 0L) {
                playErrorSound(player);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.on-cooldown",
                        "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                        text -> text.replace("%seconds%", String.valueOf(remaining))
                );
                return;
            }
        }

        UUID uuid = player.getUniqueId();
        if (!pendingActions.add(uuid)) {
            return;
        }

        CompletableFuture<ServiceResult> future;
        try {
            future = actionSupplier.get();
        } catch (Throwable ex) {
            pendingActions.remove(uuid);
            plugin.getLogger().log(Level.SEVERE, "執行基岩版表單動作時發生錯誤", ex);
            return;
        }

        future.whenComplete((result, throwable) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    pendingActions.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "執行基岩版表單動作時發生非預期錯誤", throwable);
                        playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.internal-error",
                                "&c執行功能時發生內部錯誤，請聯繫管理員。"
                        );
                        return;
                    }

                    if (result != null) {
                        if (cooldownKey != null && !cooldownKey.isBlank()
                                && result.status() == ServiceResult.Status.SUCCESS) {
                            plugin.getCooldownManager().applyCooldown(player, cooldownKey);
                        }
                        if (result.status() == ServiceResult.Status.SUCCESS) {
                            playSuccessSound(player);
                        } else {
                            playErrorSound(player);
                        }
                        BaseMenu.sendResult(plugin, player, result);
                    }

                    if (afterCallback != null) {
                        afterCallback.accept(result);
                    }
                })
        );
    }

    // =========================================================================
    // Cumulus 表單建構與發送（主執行緒安全包裝）
    // =========================================================================

    private boolean isBlockedByHomeAnimation(Player player) {
        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isAnimating(player)) {
            playErrorSound(player);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行家園傳送，請稍候。"
            );
            return true;
        }
        return false;
    }

    private boolean sendSimpleForm(
            Player player,
            String title,
            String content,
            List<String> buttons,
            Consumer<Integer> onSelect,
            Runnable onClose
    ) {
        if (isBlockedByHomeAnimation(player)) {
            return true;
        }
        try {
            Object builder = simpleBuilderFactory.invoke(null);
            simpleTitleMethod.invoke(builder, title);
            simpleContentMethod.invoke(builder, content);
            for (String btn : buttons) {
                simpleButtonMethod.invoke(builder, btn);
            }

            Consumer<Object> validHandler = response -> {
                try {
                    int clickedId = (int) simpleClickedIdMethod.invoke(response);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline() && onSelect != null) {
                            onSelect.accept(clickedId);
                        }
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理 SimpleForm 回應失敗", t);
                }
            };
            simpleValidHandlerMethod.invoke(builder, validHandler);

            if (onClose != null) {
                Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        onClose.run();
                    }
                });
                simpleCloseHandlerMethod.invoke(builder, closeHandler);
            }

            Object form = simpleBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送基岩版 SimpleForm 失敗，將退回箱子選單", t);
            return false;
        }
    }

    // =========================================================================
    // 雙向綁定跨帳號背包原生表單 (Linked Inventory Form)
    // =========================================================================

    public boolean openLinkedInventoryForm(Player player) {
        if (!isAvailableFor(player)) {
            return false;
        }

        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        if (syncManager == null || invManager == null || !invManager.isFeatureEnabled()) {
            playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkOpt = syncManager.getLinkedAccount(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        String content;

        if (linkOpt.isPresent()) {
            UUID partnerUuid = linkOpt.get().partnerUuid();
            String partnerName = toBedrockSafeText(syncManager.getPartnerName(player.getUniqueId()));
            boolean online = Bukkit.getPlayer(partnerUuid) != null;
            content = "§7目前綁定帳號：§f" + partnerName
                    + "\n§7對象狀態：" + (online ? "§a● 在線（即時同步）" : "§6● 離線（快取同步）")
                    + "\n§8（與跨平台科技研究同步共用此綁定關係）";

            buttons.add("§2§l[開啟] 開啟 " + partnerName + " 的背包§r\n§8點擊直接開啟 54 格互通背包");
            actions.add(() -> {
                playClickSound(player);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        invManager.openPartnerInventory(player);
                    }
                }, 2L);
            });

            buttons.add("§c§l[解除] 解除雙向綁定§r\n§8將同時解除科技研究同步與跨帳號背包");
            actions.add(() -> {
                playClickSound(player);
                openConfirmDeleteModal(
                        player,
                        "雙向綁定帳號",
                        partnerName,
                        () -> {
                            syncManager.unlinkAccount(player);
                            openLinkedInventoryForm(player);
                        },
                        () -> openLinkedInventoryForm(player)
                );
            });
        } else {
            content = "§7尚未綁定任何帳號。\n§7完成雙向綁定後，即可同時享有「科技研究雙向同步」與「線上／離線背包互通」。";

            buttons.add("§a§l[配對] 產生 6 位數配對碼§r\n§8讓另一個帳號輸入此配對碼完成綁定（3 分鐘有效）");
            actions.add(() -> {
                playSuccessSound(player);
                String code = syncManager.generatePairingCode(player);
                LinkedInventoryManager.sendMsg(player, "&a[帳號綁定] &7你的 6 位數配對碼為：&e&l" + code + " &7（3 分鐘內有效）");
                openLinkedInventoryForm(player);
            });

            buttons.add("§b§l[輸入] 輸入配對碼進行綁定§r\n§8輸入另一個帳號產生的 6 位數代碼");
            actions.add(() -> {
                playClickSound(player);
                openResearchSyncCodeInputForm(
                        player,
                        rawCode -> {
                            syncManager.submitPairingCode(player, rawCode);
                            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                                if (player.isOnline()) {
                                    openLinkedInventoryForm(player);
                                }
                            }, 2L);
                        },
                        () -> openLinkedInventoryForm(player)
                );
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §e跨帳號背包",
                content,
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
        );
    }

    private boolean sendModalForm(
            Player player,
            String title,
            String content,
            String button1,
            String button2,
            Consumer<Boolean> onResult,
            Runnable onClose
    ) {
        if (isBlockedByHomeAnimation(player)) {
            return true;
        }
        try {
            Object builder = modalBuilderFactory.invoke(null);
            modalTitleMethod.invoke(builder, title);
            modalContentMethod.invoke(builder, content);
            modalButton1Method.invoke(builder, button1);
            modalButton2Method.invoke(builder, button2);

            Consumer<Object> validHandler = response -> {
                try {
                    boolean clickedFirst = (boolean) modalClickedFirstMethod.invoke(response);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline() && onResult != null) {
                            onResult.accept(clickedFirst);
                        }
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理 ModalForm 回應失敗", t);
                }
            };
            modalValidHandlerMethod.invoke(builder, validHandler);

            if (onClose != null) {
                Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        onClose.run();
                    }
                });
                modalCloseHandlerMethod.invoke(builder, closeHandler);
            }

            Object form = modalBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送基岩版 ModalForm 失敗", t);
            return false;
        }
    }

    private boolean sendCustomInputForm(
            Player player,
            String title,
            String label,
            String placeholder,
            String defaultText,
            Consumer<String> onInput,
            Runnable onClose
    ) {
        if (isBlockedByHomeAnimation(player)) {
            return true;
        }
        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, title);
            customInputMethod.invoke(builder, label, placeholder, defaultText);

            Consumer<Object> validHandler = response -> {
                try {
                    String value = (String) customAsInputMethod.invoke(response, 0);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline() && onInput != null) {
                            onInput.accept(value);
                        }
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理 CustomForm 回應失敗", t);
                }
            };
            customValidHandlerMethod.invoke(builder, validHandler);

            if (onClose != null) {
                Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) {
                        onClose.run();
                    }
                });
                customCloseHandlerMethod.invoke(builder, closeHandler);
            }

            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送基岩版 CustomForm 失敗", t);
            return false;
        }
    }

    private void initReflection() {
        try {
            Class<?> fgApiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = fgApiClass.getMethod("getInstance");
            this.floodgateApiInstance = getInstance.invoke(null);
            if (this.floodgateApiInstance == null) {
                this.cumulusAvailable = false;
                return;
            }

            Class<?> formInterface = Class.forName("org.geysermc.cumulus.form.Form");
            this.isFloodgatePlayerMethod = fgApiClass.getMethod("isFloodgatePlayer", UUID.class);
            this.sendFormMethod = fgApiClass.getMethod("sendForm", UUID.class, formInterface);

            // SimpleForm
            Class<?> simpleFormClass = Class.forName("org.geysermc.cumulus.form.SimpleForm");
            Class<?> simpleBuilderClass = Class.forName("org.geysermc.cumulus.form.SimpleForm$Builder");
            Class<?> simpleResponseClass = Class.forName("org.geysermc.cumulus.response.SimpleFormResponse");
            this.simpleBuilderFactory = simpleFormClass.getMethod("builder");
            this.simpleTitleMethod = simpleBuilderClass.getMethod("title", String.class);
            this.simpleContentMethod = simpleBuilderClass.getMethod("content", String.class);
            this.simpleButtonMethod = simpleBuilderClass.getMethod("button", String.class);
            this.simpleValidHandlerMethod = simpleBuilderClass.getMethod("validResultHandler", Consumer.class);
            this.simpleCloseHandlerMethod = simpleBuilderClass.getMethod("closedOrInvalidResultHandler", Runnable.class);
            this.simpleBuildMethod = simpleBuilderClass.getMethod("build");
            this.simpleClickedIdMethod = simpleResponseClass.getMethod("clickedButtonId");

            // ModalForm
            Class<?> modalFormClass = Class.forName("org.geysermc.cumulus.form.ModalForm");
            Class<?> modalBuilderClass = Class.forName("org.geysermc.cumulus.form.ModalForm$Builder");
            Class<?> modalResponseClass = Class.forName("org.geysermc.cumulus.response.ModalFormResponse");
            this.modalBuilderFactory = modalFormClass.getMethod("builder");
            this.modalTitleMethod = modalBuilderClass.getMethod("title", String.class);
            this.modalContentMethod = modalBuilderClass.getMethod("content", String.class);
            this.modalButton1Method = modalBuilderClass.getMethod("button1", String.class);
            this.modalButton2Method = modalBuilderClass.getMethod("button2", String.class);
            this.modalValidHandlerMethod = modalBuilderClass.getMethod("validResultHandler", Consumer.class);
            this.modalCloseHandlerMethod = modalBuilderClass.getMethod("closedOrInvalidResultHandler", Runnable.class);
            this.modalBuildMethod = modalBuilderClass.getMethod("build");
            this.modalClickedFirstMethod = modalResponseClass.getMethod("clickedFirst");

            // CustomForm
            Class<?> customFormClass = Class.forName("org.geysermc.cumulus.form.CustomForm");
            Class<?> customBuilderClass = Class.forName("org.geysermc.cumulus.form.CustomForm$Builder");
            Class<?> customResponseClass = Class.forName("org.geysermc.cumulus.response.CustomFormResponse");
            this.customBuilderFactory = customFormClass.getMethod("builder");
            this.customTitleMethod = customBuilderClass.getMethod("title", String.class);
            this.customInputMethod = customBuilderClass.getMethod("input", String.class, String.class, String.class);
            this.customValidHandlerMethod = customBuilderClass.getMethod("validResultHandler", Consumer.class);
            this.customCloseHandlerMethod = customBuilderClass.getMethod("closedOrInvalidResultHandler", Runnable.class);
            this.customBuildMethod = customBuilderClass.getMethod("build");
            this.customAsInputMethod = customResponseClass.getMethod("asInput", int.class);
            try {
                this.customToggleMethod = customBuilderClass.getMethod("toggle", String.class, boolean.class);
                this.customAsToggleMethod = customResponseClass.getMethod("asToggle", int.class);
            } catch (Throwable ignored) {
            }
            try {
                this.customDropdownMethod = customBuilderClass.getMethod("dropdown", String.class, List.class, int.class);
                this.customAsDropdownMethod = customResponseClass.getMethod("asDropdown", int.class);
            } catch (Throwable ignored) {
            }

            this.cumulusAvailable = true;
            plugin.getLogger().info("已偵測到 Floodgate / Cumulus，基岩版原生表單模組已啟用。");
        } catch (Throwable ignored) {
            this.cumulusAvailable = false;
        }
    }

    public boolean openDiscordLinkForm(Player player) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord == null || !discord.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }
        DiscordLinkManager linkManager = discord.getLinkManager();
        if (linkManager == null || !linkManager.isAvailable()) {
            playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.discord-link-unavailable",
                    "&eDiscord 帳號綁定目前無法使用（請確認資料庫與帳號綁定已啟用）。");
            return true;
        }

        Optional<DiscordLinkRepository.DiscordLinkRecord> linkedOpt = linkManager.getCachedByMcUuid(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            DiscordLinkRepository.DiscordLinkRecord rec = linkedOpt.get();
            String safeDc = toBedrockSafeText(rec.discordName());
            List<String> buttons = List.of(
                    "§c§l[解除] 解除與 " + safeDc + " 的綁定§r\n§8解除後 Discord 發言將不再顯示你的 MC 名稱",
                    "§7返回主選單"
            );
            return sendSimpleForm(
                    player,
                    "§8§lDiscord 帳號綁定 §7| §a已綁定",
                    "§7目前已綁定 Discord 帳號：§b§l" + safeDc + "\n§7雙向聊天與查詢指令將自動識別你的身分。",
                    buttons,
                    clickedIndex -> {
                        if (clickedIndex == 0) {
                            linkManager.unlinkByMcUuid(player.getUniqueId()).whenComplete((outcome, err) ->
                                    Bukkit.getScheduler().runTask(plugin, () -> {
                                        if (!player.isOnline()) {
                                            return;
                                        }
                                        if (outcome != null && outcome.success()) {
                                            playSuccessSound(player);
                                            BaseMenu.sendConfigMessage(
                                                    plugin,
                                                    player,
                                                    "messages.discord-unlink-success",
                                                    "&e已解除與 Discord 帳號 &b%discord% &e的綁定。",
                                                    text -> text.replace("%discord%", rec.discordName())
                                            );
                                        } else {
                                            playErrorSound(player);
                                        }
                                        openDiscordLinkForm(player);
                                    })
                            );
                        } else {
                            playClickSound(player);
                            new MainMenu(plugin, player).open();
                        }
                    },
                    () -> new MainMenu(plugin, player).open()
            );
        }

        List<String> buttons = List.of(
                "§a§l[配對] 產生 6 位數 Discord 綁定碼§r\n§8取得後請在 Discord 輸入 /link <配對碼>",
                "§7返回主選單"
        );
        return sendSimpleForm(
                player,
                "§8§lDiscord 帳號綁定 §7| §7未綁定",
                "§7完成綁定後，你在 Discord 頻道發言時，\n§7遊戲內聊天欄會直接顯示你的 Minecraft 名稱。",
                buttons,
                clickedIndex -> {
                    if (clickedIndex == 0) {
                        String code = linkManager.generateCodeFor(player);
                        int expireSec = linkManager.getCodeExpireSeconds();
                        playSuccessSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.discord-link-code",
                                "&a已產生 Discord 綁定配對碼：&e&l%code% &7（%seconds% 秒內有效）\n&7請至 Discord 伺服器輸入斜線指令 &b/link %code% &7即可完成雙向綁定。",
                                text -> text
                                        .replace("%code%", code)
                                        .replace("%seconds%", String.valueOf(expireSec))
                        );
                    } else {
                        playClickSound(player);
                        new MainMenu(plugin, player).open();
                    }
                },
                () -> new MainMenu(plugin, player).open()
        );
    }

    public boolean openResearchSyncForm(Player player) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            ResearchSyncManager.LinkedAccount linked = linkedOpt.get();
            String safePartner = toBedrockSafeText(linked.partnerName());
            List<String> buttons = List.of(
                    "§a§l[同步] 立即雙向同步科技§r\n§8將雙方已解鎖的黏液科技研究取聯集同步",
                    "§c§l[解除] 解除與 " + safePartner + " 的綁定§r\n§8解除後不再自動同步新解鎖的研究",
                    "§7返回主選單"
            );
            return sendSimpleForm(
                    player,
                    "§8§l科技研究同步 §7| §a已綁定",
                    "§7目前已綁定帳號：§f§l" + safePartner
                            + "\n§7自動同步狀態：§a已開啟（上線與解鎖時自動同步）",
                    buttons,
                    clickedIndex -> {
                        switch (clickedIndex) {
                            case 0 -> syncManager.syncBidirectional(player, true);
                            case 1 -> {
                                syncManager.unlinkAccount(player);
                                openResearchSyncForm(player);
                            }
                            default -> {
                                playClickSound(player);
                                new MainMenu(plugin, player).open();
                            }
                        }
                    },
                    () -> new MainMenu(plugin, player).open()
            );
        }

        List<String> buttons = List.of(
                "§e§l[配對] 產生 6 位數配對碼§r\n§8產生配對碼後，於另一個帳號輸入即可綁定",
                "§b§l[輸入] 輸入配對碼綁定帳號§r\n§8輸入你在另一個帳號產生的 6 位數字",
                "§7返回主選單"
        );
        return sendSimpleForm(
                player,
                "§8§l科技研究同步 §7| §7未綁定",
                "§7可將你的 §fJava 版 §7與 §b基岩版 §7帳號永久配對，\n§7配對後兩邊已解鎖的黏液科技研究將§a自動雙向同步§7。",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> {
                            String code = syncManager.generatePairingCode(player);
                            playSuccessSound(player);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.research-sync-code-generated",
                                    "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                                    text -> text.replace("%code%", code)
                            );
                        }
                        case 1 -> {
                            playClickSound(player);
                            syncManager.promptCodeInput(player);
                        }
                        default -> {
                            playClickSound(player);
                            new MainMenu(plugin, player).open();
                        }
                    }
                },
                () -> new MainMenu(plugin, player).open()
        );
    }

    public boolean openResearchSyncCodeInputForm(
            Player player,
            java.util.function.Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        if (!isAvailableFor(player)) {
            return false;
        }
        return sendCustomInputForm(
                player,
                "§8§l輸入帳號配對碼",
                "§f請輸入另一個帳號產生的 6 位數配對碼：",
                "例如：482910",
                "",
                input -> {
                    if (onSubmit != null) {
                        onSubmit.accept(input);
                    }
                },
                onCancel
        );
    }

    public boolean openStorageSearchInputForm(
            Player player,
            String currentQuery,
            java.util.function.Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        if (!isAvailableFor(player)) {
            return false;
        }
        String def = currentQuery == null ? "" : currentQuery;
        return sendCustomInputForm(
                player,
                "§8§l搜尋儲物網路物品",
                "§f請輸入物品名稱關鍵字（留空可顯示全部）：",
                "例如：鐵錠、diamond、電路",
                def,
                input -> {
                    if (onSubmit != null) {
                        onSubmit.accept(input == null ? "" : input.trim());
                    }
                },
                onCancel
        );
    }

    // =========================================================================
    // 個人探索路徑點原生表單（建立／手動輸入／私密分享／接收確認）
    // =========================================================================

    public boolean openWaypointForm(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !wm.isFeatureEnabled() || !isAvailableFor(player)) {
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
                playSuccessSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-created",
                        "&a已記錄探索路徑點「&f%name%&a」並開啟羅盤導航。",
                        s -> s.replace("%name%", created.name()));
            } else {
                playErrorSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-limit",
                        "&c你的個人路徑點已達上限（最多 %max% 個）。",
                        s -> s.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer())));
            }
            openWaypointForm(player);
        });

        buttons.add("§b§l[+] 手動輸入座標§r\n§8選擇世界並輸入 X、Y、Z 與名稱");
        actions.add(() -> {
            if (waypoints.size() >= wm.getMaxWaypointsPerPlayer()) {
                playErrorSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-limit",
                        "&c你的個人路徑點已達上限（最多 %max% 個），請先刪除舊路徑點。",
                        s -> s.replace("%max%", String.valueOf(wm.getMaxWaypointsPerPlayer())));
                openWaypointForm(player);
                return;
            }
            playClickSound(player);
            openManualWaypointForm(player, player.getWorld().getName(), "", "", "", "");
        });

        if (activeId != null) {
            buttons.add("§e§l[停止] 停止目前羅盤導航§r\n§8關閉畫面上方的方向與距離指引");
            actions.add(() -> {
                wm.stopTracking(player.getUniqueId());
                playClickSound(player);
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-tracking-stop", "&e已停止路徑點羅盤導航。");
                openWaypointForm(player);
            });
        }

        for (WaypointManager.Waypoint wp : waypoints) {
            boolean tracking = wp.id().equals(activeId);
            String worldAlias = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true));
            String prefix = tracking ? "§a§l[導航中] " : "§f§l";
            buttons.add(prefix + toBedrockSafeText(wp.name()) + "§r\n§8" + worldAlias + " (" + wp.x() + ", " + wp.y() + ", " + wp.z() + ")");
            actions.add(() -> {
                playClickSound(player);
                openWaypointDetailForm(player, wp);
            });
        }

        buttons.add("§7返回分類選單");
        actions.add(() -> {
            playClickSound(player);
            openCategoryForm(player, MainMenu.Category.TELEPORT);
        });

        return sendSimpleForm(
                player,
                "§8§l個人探索路徑點 §7(" + waypoints.size() + "/" + wm.getMaxWaypointsPerPlayer() + ")",
                "§7管理你的探索路徑點、手動輸入座標，或私密分享給在線好友：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.TELEPORT)
        );
    }

    public boolean openWaypointDetailForm(Player player, WaypointManager.Waypoint wp) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || wp == null || !isAvailableFor(player)) {
            return false;
        }
        boolean tracking = wp.id().equals(wm.getActiveTrackingId(player.getUniqueId()));
        String worldAlias = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true));

        List<String> buttons = List.of(
                tracking ? "§e§l[停止] 停止導航此路徑點" : "§a§l[導航] 啟動 ActionBar 羅盤導航",
                "§b§l[分享] 私密分享給指定在線玩家",
                "§c§l[刪除] 刪除此路徑點",
                "§7返回路徑點清單"
        );

        String content = "§7名稱：§f§l" + toBedrockSafeText(wp.name())
                + "\n§7世界：§b" + worldAlias
                + "\n§7座標：§a" + wp.x() + ", " + wp.y() + ", " + wp.z()
                + "\n§7生態群系：§e" + toBedrockSafeText(wp.biomeDisplay());

        return sendSimpleForm(
                player,
                "§8§l路徑點管理",
                content,
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            boolean nowTracking = wm.toggleTracking(player, wp.id());
                            playToggleSound(player, nowTracking);
                            BaseMenu.sendConfigMessage(plugin, player,
                                    nowTracking ? "messages.waypoint-tracking-start" : "messages.waypoint-tracking-stop",
                                    nowTracking ? "&a已啟動路徑點羅盤導航。" : "&e已停止路徑點羅盤導航。");
                            openWaypointForm(player);
                        }
                        case 1 -> {
                            playClickSound(player);
                            openWaypointShareTargetForm(player, wp);
                        }
                        case 2 -> {
                            if (wm.deleteWaypoint(player.getUniqueId(), wp.id())) {
                                playClickSound(player);
                                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-deleted", "&e已刪除該個人探索路徑點。");
                            }
                            openWaypointForm(player);
                        }
                        default -> {
                            playClickSound(player);
                            openWaypointForm(player);
                        }
                    }
                },
                () -> openWaypointForm(player)
        );
    }

    public boolean openWaypointShareTargetForm(Player player, WaypointManager.Waypoint wp) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || wp == null || !isAvailableFor(player)) {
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
            buttons.add("§b§l" + toBedrockSafeText(t.getName()) + "§r\n§8點擊發送私密路徑點分享邀請");
        }
        buttons.add("§7返回上一頁");

        String content = onlineTargets.isEmpty()
                ? "§7目前沒有其他在線玩家可分享。"
                : "§7請選擇要私密分享「§f" + toBedrockSafeText(wp.name()) + "§7」的在線玩家（不會公開廣播）：";

        return sendSimpleForm(
                player,
                "§8§l分享路徑點給玩家",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < onlineTargets.size()) {
                        Player target = onlineTargets.get(idx);
                        if (target.isOnline() && wm.sendShareInvite(player, wp.id(), target)) {
                            playSuccessSound(player);
                        } else {
                            playErrorSound(player);
                        }
                        openWaypointForm(player);
                    } else {
                        playClickSound(player);
                        openWaypointDetailForm(player, wp);
                    }
                },
                () -> openWaypointDetailForm(player, wp)
        );
    }

    public boolean openWaypointShareInviteModal(Player receiver, WaypointManager.ShareInvite invite) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || invite == null || !isAvailableFor(receiver)) {
            return false;
        }
        String worldAlias = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, invite.worldName(), true));
        String content = "§e" + toBedrockSafeText(invite.senderName()) + " §7向你私密分享了一個探索路徑點：\n\n"
                + "§7名稱：§f§l" + toBedrockSafeText(invite.waypointName()) + "\n"
                + "§7世界：§b" + worldAlias + "\n"
                + "§7座標：§a" + invite.x() + ", " + invite.y() + ", " + invite.z() + "\n\n"
                + "§7接受後將存入你的路徑點清單並自動啟動導航。\n"
                + "§8（邀請有效時間 " + wm.getShareExpireSeconds() + " 秒）";

        return sendModalForm(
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

    public boolean openManualWaypointForm(
            Player player,
            String defaultWorldName,
            String defaultX,
            String defaultY,
            String defaultZ,
            String defaultName
    ) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !isAvailableFor(player) || customDropdownMethod == null || customAsDropdownMethod == null) {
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
            String alias = toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, w.getName(), true));
            worldLabels.add(alias + " (" + w.getName() + ")");
            if (w.getName().equals(defaultWorldName)) {
                defaultWorldIdx = i;
            }
        }

        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, "§8§l手動輸入路徑點座標");
            customDropdownMethod.invoke(builder, "§f選擇目標世界（預設目前世界）", worldLabels, defaultWorldIdx);
            customInputMethod.invoke(builder, "§fX 座標", "例如：120", defaultX == null ? "" : defaultX);
            customInputMethod.invoke(builder, "§fY 座標（高度）", "例如：64", defaultY == null ? "" : defaultY);
            customInputMethod.invoke(builder, "§fZ 座標", "例如：-350", defaultZ == null ? "" : defaultZ);
            customInputMethod.invoke(builder, "§f路徑點名稱（留空自動命名）", "例如：石油礦區", defaultName == null ? "" : defaultName);

            Consumer<Object> validHandler = response -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                try {
                    int selectedWorldIdx = (int) customAsDropdownMethod.invoke(response, 0);
                    String rawX = String.valueOf(customAsInputMethod.invoke(response, 1)).trim();
                    String rawY = String.valueOf(customAsInputMethod.invoke(response, 2)).trim();
                    String rawZ = String.valueOf(customAsInputMethod.invoke(response, 3)).trim();
                    String rawName = String.valueOf(customAsInputMethod.invoke(response, 4)).trim();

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
                        playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&c座標 X、Y、Z 必須為有效數字，請重新確認！"));
                        openManualWaypointForm(player, selectedWorld, rawX, rawY, rawZ, rawName);
                        return;
                    }

                    WaypointManager.CreateResult result = wm.createWaypointManual(player, selectedWorld, x, y, z, rawName);
                    if (result.success() && result.waypoint() != null) {
                        playSuccessSound(player);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-created",
                                "&a已建立探索路徑點「&f%name%&a」並開啟羅盤導航。",
                                s -> s.replace("%name%", result.waypoint().name()));
                        openWaypointForm(player);
                    } else {
                        playErrorSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                result.errorMessage() != null ? result.errorMessage() : "&c建立路徑點失敗。"));
                        openManualWaypointForm(player, selectedWorld, rawX, rawY, rawZ, rawName);
                    }
                } catch (Throwable ex) {
                    plugin.getLogger().log(Level.WARNING, "處理基岩版手動路徑點表單失敗", ex);
                }
            });

            customValidHandlerMethod.invoke(builder, validHandler);
            customCloseHandlerMethod.invoke(builder, (Runnable) () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openWaypointForm(player);
                }
            }));

            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "開啟基岩版手動路徑點表單失敗", ex);
            return false;
        }
    }

    // =========================================================================
    // 遊戲內 Slimefun 新手教學原生表單（與 Java Dialog 共用 TutorialManager 資料）
    // =========================================================================

    public boolean openTutorialHomeForm(Player player) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || !tm.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        int total = tm.getAllChapters().size();
        int read = tm.countReadChapters(player);

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        String lastChId = progress.getLastChapterId(player);
        TutorialModels.TutorialChapter lastCh = tm.getChapter(lastChId);
        if (lastCh != null) {
            int lastIdx = lastCh.indexOfPage(progress.getLastPageId(player));
            buttons.add("§a§l[繼續] 上次進度：" + toBedrockSafeText(lastCh.title()) + "§r\n§8回到第 " + (lastIdx + 1) + " 頁");
            actions.add(() -> {
                playClickSound(player);
                openTutorialPageForm(player, lastCh, lastIdx);
            });
        }

        for (TutorialModels.TutorialCategory cat : TutorialModels.TutorialCategory.values()) {
            List<TutorialModels.TutorialChapter> catList = tm.getChaptersByCategory(cat);
            if (catList.isEmpty()) {
                continue;
            }
            int catRead = 0;
            for (TutorialModels.TutorialChapter ch : catList) {
                if (progress.isChapterRead(player, ch.id())) {
                    catRead++;
                }
            }
            buttons.add("§b§l[" + cat.displayName() + "] §7(" + catRead + "/" + catList.size() + " 已讀)§r\n§8" + cat.description());
            actions.add(() -> {
                playClickSound(player);
                openTutorialCategoryForm(player, cat);
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            playClickSound(player);
            openMainForm(player);
        });

        String content = "§7免開瀏覽器，直接在遊戲內學習 Slimefun 與本服所有擴充玩法！\n"
                + "§7目前閱讀進度：§a§l" + read + " / " + total + " 章已讀";

        return sendSimpleForm(
                player,
                "§6§lSlimefun 新手教學總覽",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openMainForm(player)
        );
    }

    public boolean openTutorialCategoryForm(Player player, TutorialModels.TutorialCategory category) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || !tm.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        List<TutorialModels.TutorialChapter> list = tm.getChaptersByCategory(category);

        List<String> buttons = new ArrayList<>();
        for (TutorialModels.TutorialChapter ch : list) {
            boolean read = progress.isChapterRead(player, ch.id());
            String tag = read ? "§a✔ " : "§e○ ";
            buttons.add(tag + "§f" + toBedrockSafeText(ch.title()) + "§r\n§8" + (read ? "已讀（點擊可重讀）" : "共 " + ch.pages().size() + " 頁"));
        }
        buttons.add("§7返回教學首頁");

        return sendSimpleForm(
                player,
                "§b§l" + category.displayName(),
                "§7" + category.description(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < list.size()) {
                        playClickSound(player);
                        openTutorialPageForm(player, list.get(idx), 0);
                    } else {
                        playClickSound(player);
                        openTutorialHomeForm(player);
                    }
                },
                () -> openTutorialHomeForm(player)
        );
    }

    public boolean openTutorialPageForm(Player player, TutorialModels.TutorialChapter chapter, int pageIndex) {
        TutorialManager tm = plugin.getTutorialManager();
        if (tm == null || chapter == null || chapter.pages().isEmpty() || !isAvailableFor(player)) {
            return false;
        }
        TutorialProgressManager progress = tm.getProgressManager();
        int safeIdx = Math.max(0, Math.min(pageIndex, chapter.pages().size() - 1));
        TutorialModels.TutorialPage page = chapter.pages().get(safeIdx);
        progress.saveLastProgress(player, chapter.id(), page.id());

        boolean read = progress.isChapterRead(player, chapter.id());
        boolean isLast = (safeIdx == chapter.pages().size() - 1);

        StringBuilder content = new StringBuilder();
        content.append("§e第 ").append(safeIdx + 1).append(" / ").append(chapter.pages().size()).append(" 頁  ")
                .append(read ? "§a[已讀]" : "§7[閱讀中]").append("\n\n");
        if (!page.goal().isEmpty()) {
            content.append("§6§l■ 本頁目標\n§f").append(page.goal()).append("\n\n");
        }
        content.append("§b§l■ 教學說明\n§f").append(page.body()).append("\n\n");
        if (!page.commonMistakes().isEmpty()) {
            content.append("§c§l■ 常見錯誤\n§7").append(page.commonMistakes()).append("\n\n");
        }
        if (!page.nextStep().isEmpty()) {
            content.append("§a§l■ 下一步\n§7").append(page.nextStep());
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (safeIdx > 0) {
            int prevIdx = safeIdx - 1;
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                playClickSound(player);
                openTutorialPageForm(player, chapter, prevIdx);
            });
        }
        if (!isLast) {
            int nextIdx = safeIdx + 1;
            buttons.add("§a§l下一頁 ▶");
            actions.add(() -> {
                playClickSound(player);
                openTutorialPageForm(player, chapter, nextIdx);
            });
        } else {
            TutorialModels.TutorialChapter nextChapter = tm.getNextChapter(chapter.id());
            if (nextChapter != null) {
                buttons.add("§a§l✔ 完成本章並前往下一章 ▶");
                actions.add(() -> {
                    progress.markChapterRead(player, chapter.id());
                    playSuccessSound(player);
                    openTutorialPageForm(player, nextChapter, 0);
                });
            } else {
                buttons.add("§a§l✔ 標記本章已讀");
                actions.add(() -> {
                    progress.markChapterRead(player, chapter.id());
                    playSuccessSound(player);
                    openTutorialCategoryForm(player, chapter.category());
                });
            }
        }

        buttons.add("§b返回章節目錄");
        actions.add(() -> {
            playClickSound(player);
            openTutorialCategoryForm(player, chapter.category());
        });

        buttons.add("§7返回教學首頁");
        actions.add(() -> {
            playClickSound(player);
            openTutorialHomeForm(player);
        });

        return sendSimpleForm(
                player,
                "§6§l" + toBedrockSafeText(page.title()),
                content.toString(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openTutorialCategoryForm(player, chapter.category())
        );
    }

    // =========================================================================
    // 製作材料規劃器原生表單（搜尋／分類／歷史／數量調整／模式切換／手動保存）
    // =========================================================================

    public boolean openPlannerHomeForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !pm.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }
        int savedCount = pm.getSavedPlans(player).size();
        int historyCount = pm.getSearchHistory(player).size();

        List<String> buttons = List.of(
                "§b§l[搜尋] 搜尋 Slimefun 物品§r\n§8依名稱或 Slimefun ID 搜尋全部物品",
                "§a§l[分類] 依 Slimefun 分類瀏覽§r\n§8瀏覽伺服器全部 " + pm.getCategories().size() + " 個分類",
                "§e§l[歷史] 搜尋歷史紀錄 §7(" + historyCount + "/" + MaterialPlannerManager.MAX_SEARCH_HISTORY + ")§r\n§8快速重查近期搜尋過的關鍵字",
                "§6§l[清單] 已保存的材料規劃 §7(" + savedCount + "/" + MaterialPlannerManager.MAX_SAVED_PLANS + ")§r\n§8開啟後依目前背包即時重算缺料",
                "§7返回分類選單"
        );

        return sendSimpleForm(
                player,
                "§6§l製作材料規劃器",
                "§7選擇 Slimefun 物品即可計算直接／基礎材料需求、背包已有、缺少數量與研究狀態：",
                buttons,
                idx -> {
                    playClickSound(player);
                    switch (idx) {
                        case 0 -> openPlannerSearchForm(player);
                        case 1 -> openPlannerCategoriesForm(player, 0);
                        case 2 -> openPlannerHistoryForm(player);
                        case 3 -> openPlannerSavedPlansForm(player);
                        default -> openCategoryForm(player, MainMenu.Category.SLIMEFUN);
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    public boolean openPlannerSearchForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !isAvailableFor(player)) {
            return false;
        }
        return sendCustomInputForm(
                player,
                "§8§l搜尋 Slimefun 物品",
                "§f請輸入物品顯示名稱或 Slimefun ID：",
                "例如：太陽能、SOLAR_GENERATOR、電路",
                "",
                input -> {
                    String q = input == null ? "" : input.trim();
                    if (q.isEmpty()) {
                        openPlannerHomeForm(player);
                        return;
                    }
                    pm.recordSearchHistory(player, q);
                    List<MaterialPlannerManager.IndexedItem> found = pm.searchItems(q);
                    openPlannerItemListForm(player, "§b搜尋：" + q, found, 0, () -> openPlannerHomeForm(player));
                },
                () -> openPlannerHomeForm(player)
        );
    }

    public boolean openPlannerHistoryForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !isAvailableFor(player)) {
            return false;
        }
        List<String> history = pm.getSearchHistory(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (String kw : history) {
            buttons.add("§b§l" + toBedrockSafeText(kw) + "§r\n§8點擊重新搜尋");
            actions.add(() -> {
                pm.recordSearchHistory(player, kw);
                playClickSound(player);
                List<MaterialPlannerManager.IndexedItem> found = pm.searchItems(kw);
                openPlannerItemListForm(player, "§b搜尋：" + kw, found, 0, () -> openPlannerHistoryForm(player));
            });
        }
        if (!history.isEmpty()) {
            buttons.add("§c§l[清空] 清空全部搜尋歷史");
            actions.add(() -> {
                pm.clearSearchHistory(player);
                playClickSound(player);
                openPlannerHistoryForm(player);
            });
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            playClickSound(player);
            openPlannerHomeForm(player);
        });

        return sendSimpleForm(
                player,
                "§e§l搜尋歷史紀錄",
                history.isEmpty() ? "§7目前沒有搜尋歷史紀錄。" : "§7點擊下方關鍵字立即重新搜尋：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    public boolean openPlannerCategoriesForm(Player player, int page) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !isAvailableFor(player)) {
            return false;
        }
        List<MaterialPlannerManager.CategoryEntry> cats = pm.getCategories();
        int pageSize = 15;
        int totalPages = Math.max(1, (int) Math.ceil(cats.size() / (double) pageSize));
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * pageSize;
        int end = Math.min(start + pageSize, cats.size());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = start; i < end; i++) {
            MaterialPlannerManager.CategoryEntry cat = cats.get(i);
            String catName = cat.resolveDisplayNameFor(player);
            buttons.add("§a§l" + toBedrockSafeText(catName) + "§r\n§8共 " + cat.items().size() + " 項物品");
            actions.add(() -> {
                playClickSound(player);
                openPlannerItemListForm(player, "§a" + catName, cat.items(), 0,
                        () -> openPlannerCategoriesForm(player, safePage));
            });
        }
        if (safePage > 0) {
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                playClickSound(player);
                openPlannerCategoriesForm(player, safePage - 1);
            });
        }
        if (safePage + 1 < totalPages) {
            buttons.add("§e下一頁 ▶");
            actions.add(() -> {
                playClickSound(player);
                openPlannerCategoriesForm(player, safePage + 1);
            });
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            playClickSound(player);
            openPlannerHomeForm(player);
        });

        return sendSimpleForm(
                player,
                "§a§lSlimefun 分類 §7(" + (safePage + 1) + "/" + totalPages + ")",
                "§7請選擇要瀏覽的分類：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    public boolean openPlannerItemListForm(
            Player player,
            String title,
            List<MaterialPlannerManager.IndexedItem> items,
            int page,
            Runnable onBack
    ) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !isAvailableFor(player)) {
            return false;
        }
        int pageSize = 15;
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) pageSize));
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * pageSize;
        int end = Math.min(start + pageSize, items.size());

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = start; i < end; i++) {
            MaterialPlannerManager.IndexedItem entry = items.get(i);
            PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, entry.item());
            buttons.add("§f§l" + toBedrockSafeText(entry.displayName()) + "§r\n§8" + entry.id() + " · " + rs.bedrockBadge());
            actions.add(() -> {
                playClickSound(player);
                openPlannerResultForm(player, entry.item(), 1, PlannerModels.PlanMode.BASE,
                        () -> openPlannerItemListForm(player, title, items, safePage, onBack));
            });
        }
        if (safePage > 0) {
            buttons.add("§e◀ 上一頁");
            actions.add(() -> {
                playClickSound(player);
                openPlannerItemListForm(player, title, items, safePage - 1, onBack);
            });
        }
        if (safePage + 1 < totalPages) {
            buttons.add("§e下一頁 ▶");
            actions.add(() -> {
                playClickSound(player);
                openPlannerItemListForm(player, title, items, safePage + 1, onBack);
            });
        }
        buttons.add("§7返回上一頁");
        actions.add(() -> {
            playClickSound(player);
            if (onBack != null) onBack.run();
            else openPlannerHomeForm(player);
        });

        String content = items.isEmpty()
                ? "§7找不到符合條件的物品。"
                : "§7共 " + items.size() + " 項物品（第 " + (safePage + 1) + "/" + totalPages + " 頁）：";

        return sendSimpleForm(
                player,
                toBedrockSafeText(title),
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                onBack != null ? onBack : () -> openPlannerHomeForm(player)
        );
    }

    public boolean openPlannerSavedPlansForm(Player player) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || !isAvailableFor(player)) {
            return false;
        }
        List<PlannerModels.SavedPlan> plans = pm.getSavedPlans(player);
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        String pinnedId = pm.getPinnedPlanId(player);
        for (PlannerModels.SavedPlan plan : plans) {
            SlimefunItem sf = SlimefunItem.getById(plan.targetId());
            boolean valid = sf != null && !sf.isDisabled();
            boolean pinned = plan.planId().equals(pinnedId);
            if (valid) {
                PlannerModels.ResearchStatus rs = pm.resolveResearchStatus(player, sf);
                String tag = pinned ? "§a§l[追蹤中] " : "§6§l";
                buttons.add(tag + toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()))
                        + " §ex" + plan.targetAmount() + "§r\n§8" + plan.mode().label() + " · " + rs.bedrockBadge());
                actions.add(() -> {
                    playClickSound(player);
                    openPlannerSavedPlanActionForm(player, plan, sf);
                });
            } else {
                buttons.add("§c§l[已失效] §7" + plan.targetId() + "§r\n§8點擊刪除此失效規劃");
                actions.add(() -> {
                    pm.deleteSavedPlan(player, plan.planId());
                    playClickSound(player);
                    openPlannerSavedPlansForm(player);
                });
            }
        }
        buttons.add("§7返回規劃器首頁");
        actions.add(() -> {
            playClickSound(player);
            openPlannerHomeForm(player);
        });

        return sendSimpleForm(
                player,
                "§6§l已保存的材料規劃 §7(" + plans.size() + "/" + MaterialPlannerManager.MAX_SAVED_PLANS + ")",
                plans.isEmpty() ? "§7目前尚未保存任何規劃。" : "§7選擇規劃以依目前背包即時重算，或進行刪除：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                () -> openPlannerHomeForm(player)
        );
    }

    private void openPlannerSavedPlanActionForm(Player player, PlannerModels.SavedPlan plan, SlimefunItem sf) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        boolean pinned = plan.planId().equals(pm.getPinnedPlanId(player));
        sendSimpleForm(
                player,
                "§6§l規劃操作",
                "§7目標：§f" + toBedrockSafeText(MaterialKey.stripColors(sf.getItemName()))
                        + " §ex" + plan.targetAmount()
                        + "\n§7模式：§b" + plan.mode().label()
                        + "\n§7側邊欄追蹤：" + (pinned ? "§a進行中" : "§7未釘選"),
                List.of(
                        "§a§l開啟並依目前背包重算",
                        pinned ? "§e§l[取消] 取消側邊欄進度追蹤" : "§b§l[釘選] 追蹤此規劃至側邊欄",
                        "§c§l刪除此已保存規劃",
                        "§7返回清單"
                ),
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            playClickSound(player);
                            openPlannerResultForm(player, sf, plan.targetAmount(), plan.mode(),
                                    () -> openPlannerSavedPlansForm(player));
                        }
                        case 1 -> {
                            if (pinned) {
                                pm.unpinPlan(player);
                                playToggleSound(player, false);
                                player.sendMessage(BaseMenu.colorizeItemText("&e已取消側邊欄材料進度追蹤。"));
                            } else {
                                pm.pinPlan(player, plan.planId());
                                playToggleSound(player, true);
                                player.sendMessage(BaseMenu.colorizeItemText("&a已釘選此規劃至側邊欄即時追蹤！"));
                            }
                            openPlannerSavedPlansForm(player);
                        }
                        case 2 -> {
                            pm.deleteSavedPlan(player, plan.planId());
                            playClickSound(player);
                            openPlannerSavedPlansForm(player);
                        }
                        default -> {
                            playClickSound(player);
                            openPlannerSavedPlansForm(player);
                        }
                    }
                },
                () -> openPlannerSavedPlansForm(player)
        );
    }

    public boolean openPlannerResultForm(
            Player player,
            SlimefunItem target,
            int amount,
            PlannerModels.PlanMode mode,
            Runnable onBack
    ) {
        MaterialPlannerManager pm = plugin.getMaterialPlannerManager();
        if (pm == null || target == null || !isAvailableFor(player)) {
            return false;
        }
        PlannerModels.PlanResult res = pm.calculatePlan(player, target, amount, mode);
        StringBuilder sb = new StringBuilder();
        sb.append("§7目標：§6§l").append(toBedrockSafeText(res.targetName())).append(" §e×").append(res.targetAmount()).append("\n");
        sb.append("§7ID：§f").append(res.targetId()).append(" §8| §7研究：").append(res.targetResearchStatus().bedrockBadge()).append("\n");
        sb.append("§7模式：§b").append(res.mode().label()).append("\n");

        if (res.mode() == PlannerModels.PlanMode.BASE && !res.deductedIntermediates().isEmpty()) {
            sb.append("§a已智慧扣除背包中間產物：§f").append(res.deductedIntermediates().size()).append(" 種\n");
        }
        sb.append("\n");

        if (res.targetUnresolvable()) {
            sb.append("§c⚠ 此目標物品無法拆解：§7").append(res.targetUnresolvableReason());
        } else if (res.materials().isEmpty()) {
            sb.append("§a✔ 背包已有材料已完全滿足製作需求！");
        } else {
            sb.append("§f§l■ 材料需求清單（需 / 有 / 缺）：\n");
            int limit = Math.min(res.materials().size(), 25);
            for (int i = 0; i < limit; i++) {
                PlannerModels.MaterialLine line = res.materials().get(i);
                String tag = line.unresolvable() ? "§e⚠ " : (line.missing() == 0 ? "§a✔ " : "§c✖ ");
                sb.append(tag).append("§f").append(toBedrockSafeText(line.key().getPlainDisplayName()))
                        .append(" §7(").append(line.required()).append("/")
                        .append("§a").append(line.owned()).append("§7/")
                        .append(line.missing() == 0 ? "§a0" : "§c" + line.missing()).append("§7)");
                if (line.key().isSlimefun()) {
                    sb.append(" ").append(line.researchStatus().bedrockBadge());
                }
                if (line.unresolvable()) {
                    sb.append(" §e[無法拆解]");
                }
                sb.append("\n");
            }
            if (res.materials().size() > limit) {
                sb.append("§8…另有 ").append(res.materials().size() - limit).append(" 項材料");
            }
        }

        PlannerModels.SavedPlan currentPinned = pm.getPinnedPlan(player);
        boolean thisPinned = currentPinned != null
                && currentPinned.targetId().equalsIgnoreCase(target.getId())
                && currentPinned.mode() == mode;

        List<String> buttons = List.of(
                "§e§l[數量] 調整目標製作數量（目前 ×" + res.targetAmount() + "）",
                "§b§l[模式] 切換為「" + res.mode().toggle().label() + "」",
                thisPinned ? "§e§l[取消] 取消側邊欄進度追蹤" : "§b§l[釘選] 保存並追蹤至側邊欄",
                "§a§l[保存] 僅手動保存此規劃至清單",
                "§f§l[刷新] 重新掃描背包數量",
                "§7返回上一頁"
        );

        return sendSimpleForm(
                player,
                "§6§l材料規劃結果",
                sb.toString(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            playClickSound(player);
                            sendCustomInputForm(
                                    player,
                                    "§8§l調整目標製作數量",
                                    "§f請輸入目標製作數量（1 ~ " + RecipeCalculator.MAX_TARGET_AMOUNT + "）：",
                                    "例如：16、64",
                                    String.valueOf(res.targetAmount()),
                                    raw -> {
                                        int nextQty = res.targetAmount();
                                        try {
                                            nextQty = Math.clamp(Integer.parseInt(raw.trim()),
                                                    RecipeCalculator.MIN_TARGET_AMOUNT, RecipeCalculator.MAX_TARGET_AMOUNT);
                                        } catch (NumberFormatException ignored) {
                                        }
                                        openPlannerResultForm(player, target, nextQty, mode, onBack);
                                    },
                                    () -> openPlannerResultForm(player, target, res.targetAmount(), mode, onBack)
                            );
                        }
                        case 1 -> {
                            playToggleSound(player, mode.toggle() == PlannerModels.PlanMode.BASE);
                            openPlannerResultForm(player, target, res.targetAmount(), mode.toggle(), onBack);
                        }
                        case 2 -> {
                            if (thisPinned) {
                                pm.unpinPlan(player);
                                playToggleSound(player, false);
                                player.sendMessage(BaseMenu.colorizeItemText("&e已取消側邊欄材料進度追蹤。"));
                            } else if (pm.saveAndPinPlan(player, target.getId(), res.targetAmount(), mode) != null) {
                                playToggleSound(player, true);
                                player.sendMessage(BaseMenu.colorizeItemText("&a已保存並釘選至側邊欄即時追蹤！"));
                            } else {
                                playErrorSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&c已保存規劃已達上限（" + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先刪除舊規劃。"));
                            }
                            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
                        }
                        case 3 -> {
                            if (pm.savePlan(player, target.getId(), res.targetAmount(), mode)) {
                                playSuccessSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&a已保存材料規劃「&f" + res.targetName() + " ×" + res.targetAmount() + "&a」。"));
                            } else {
                                playErrorSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&c已保存規劃已達上限（" + MaterialPlannerManager.MAX_SAVED_PLANS + " 筆），請先刪除舊規劃。"));
                            }
                            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
                        }
                        case 4 -> {
                            playClickSound(player);
                            openPlannerResultForm(player, target, res.targetAmount(), mode, onBack);
                        }
                        default -> {
                            playClickSound(player);
                            if (onBack != null) onBack.run();
                            else openPlannerHomeForm(player);
                        }
                    }
                },
                onBack != null ? onBack : () -> openPlannerHomeForm(player)
        );
    }

    // =========================================================================
    // 生存調試棒（SFU_DEBUG_STICK）基岩版原生屬性調整表單
    // =========================================================================

    public boolean openDebugStickForm(Player player, org.bukkit.block.Block block) {
        DebugStickManager mgr = plugin.getDebugStickManager();
        if (mgr == null || !mgr.isFeatureEnabled() || block == null || !isAvailableFor(player)) {
            return false;
        }
        String err = mgr.validateEditableBlock(player, block);
        if (err != null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c✖ " + err));
            return false;
        }
        org.bukkit.block.data.BlockData data = block.getBlockData();
        List<DebugStickProperty> props = DebugStickProperty.resolveSafeProperties(data);
        if (props.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&7此方塊沒有可供生存模式微調的外觀屬性。"));
            return false;
        }

        List<String> buttons = new ArrayList<>();
        for (DebugStickProperty prop : props) {
            buttons.add("§b§l" + prop.displayName() + "§r\n§7目前：§e" + prop.formatValue(data) + " §8(點擊切換下一個值)");
        }
        buttons.add("§7完成並關閉");

        return sendSimpleForm(
                player,
                "§d§lSFU 生存調試棒",
                "§7目標方塊：§f" + block.getType().name() + " §8(" + block.getX() + ", " + block.getY() + ", " + block.getZ() + ")\n§7點擊下方屬性即可立即切換外觀狀態：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < props.size()) {
                        if (mgr.applyPropertyCycle(player, block, props.get(idx), false)) {
                            openDebugStickForm(player, block);
                        }
                    }
                },
                null
        );
    }

    public boolean openBackpackQuickForm(Player player, List<BackpackQuickService.FoundBackpack> backpacks) {
        if (backpacks == null || backpacks.isEmpty() || !isAvailableFor(player)) {
            return false;
        }
        List<String> buttons = new ArrayList<>();
        for (BackpackQuickService.FoundBackpack bp : backpacks) {
            buttons.add("§6§l" + toBedrockSafeText(bp.displayName()) + " §7(" + bp.size() + " 格)§r\n§8位置：" + bp.slotLabel() + " · 點擊直接開啟");
        }
        buttons.add("§7返回分類選單");

        return sendSimpleForm(
                player,
                "§6§l快速開啟黏液背包",
                "§7偵測到物品欄內共有 §e" + backpacks.size() + " §7個黏液科技背包，請選擇要開啟的背包：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < backpacks.size()) {
                        playClickSound(player);
                        BackpackQuickService.openSpecificSlot(plugin, player, backpacks.get(idx).slot());
                    } else {
                        playClickSound(player);
                        openCategoryForm(player, MainMenu.Category.SLIMEFUN);
                    }
                },
                () -> openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    public boolean openArmorStandEditorForm(Player player, org.bukkit.entity.ArmorStand stand) {
        if (stand == null || !stand.isValid() || !isAvailableFor(player) || customToggleMethod == null || customAsToggleMethod == null) {
            return false;
        }
        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, "§6§l盔甲座編輯器");
            customToggleMethod.invoke(builder, "§f顯示雙手（Arms）", stand.hasArms());
            customToggleMethod.invoke(builder, "§f顯示底部石板（BasePlate）", stand.hasBasePlate());
            customToggleMethod.invoke(builder, "§f迷你尺寸（Small）", stand.isSmall());
            customToggleMethod.invoke(builder, "§f重力影響（Gravity）", stand.hasGravity());
            customToggleMethod.invoke(builder, "§c鎖定裝備防誤拿", com.kubryan.sfutilitybridge.decor.DecorEditorManager.isArmorStandLocked(stand));
            customToggleMethod.invoke(builder, "§b順時針旋轉 45°", false);

            Consumer<Object> validHandler = response -> {
                try {
                    boolean arms = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 0));
                    boolean plate = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 1));
                    boolean small = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 2));
                    boolean gravity = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 3));
                    boolean locked = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 4));
                    boolean rotate = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 5));
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !stand.isValid()) return;
                        stand.setArms(arms);
                        stand.setBasePlate(plate);
                        stand.setSmall(small);
                        stand.setGravity(gravity);
                        com.kubryan.sfutilitybridge.decor.DecorEditorManager.setArmorStandLocked(stand, locked);
                        if (rotate) {
                            org.bukkit.Location loc = stand.getLocation();
                            loc.setYaw(loc.getYaw() + 45f);
                            stand.teleport(loc);
                        }
                        playClickSound(player);
                        player.sendActionBar(BaseMenu.colorizeItemText("&a已更新盔甲座外觀設定！"));
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理盔甲座編輯表單失敗", t);
                }
            };
            customValidHandlerMethod.invoke(builder, validHandler);
            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送盔甲座編輯表單失敗", t);
            return false;
        }
    }

    public boolean openItemFrameEditorForm(Player player, org.bukkit.entity.ItemFrame frame) {
        if (frame == null || !frame.isValid() || !isAvailableFor(player) || customToggleMethod == null || customAsToggleMethod == null) {
            return false;
        }
        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, "§b§l展示框編輯器");
            customToggleMethod.invoke(builder, "§b隱形展示框（隱藏外框只顯示物品）", !frame.isVisible());
            customToggleMethod.invoke(builder, "§c鎖定防誤拆與防旋轉", frame.isFixed());
            customToggleMethod.invoke(builder, "§e將內部物品順時針旋轉 45°", false);

            Consumer<Object> validHandler = response -> {
                try {
                    boolean invisible = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 0));
                    boolean fixed = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 1));
                    boolean rotate = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, 2));
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline() || !frame.isValid()) return;
                        frame.setVisible(!invisible);
                        frame.setFixed(fixed);
                        if (rotate) {
                            org.bukkit.Rotation[] rots = org.bukkit.Rotation.values();
                            frame.setRotation(rots[(frame.getRotation().ordinal() + 1) % rots.length]);
                        }
                        playClickSound(player);
                        player.sendActionBar(BaseMenu.colorizeItemText("&a已更新展示框設定！"));
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理展示框編輯表單失敗", t);
                }
            };
            customValidHandlerMethod.invoke(builder, validHandler);
            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送展示框編輯表單失敗", t);
            return false;
        }
    }

    public boolean openMcMmoForm(Player player) {
        var mgr = plugin.getMcMmoBridgeManager();
        if (mgr == null || !mgr.isAvailable() || !isAvailableFor(player)) {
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
                () -> { playClickSound(player); player.performCommand("mcstats"); },
                () -> { playClickSound(player); player.performCommand("mctop"); },
                () -> { playClickSound(player); player.performCommand("mcrank"); },
                () -> { playClickSound(player); openCategoryForm(player, MainMenu.Category.SURVIVAL); }
        );
        return sendSimpleForm(player, "§6§l⚔ mcMMO 技能總覽", sb.toString(), buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null);
    }

    public boolean openPreferencesHubForm(Player player) {
        var prefsMgr = plugin.getPlayerPreferencesManager();
        if (prefsMgr == null || !isAvailableFor(player) || customToggleMethod == null || customAsToggleMethod == null) {
            return false;
        }
        var keys = prefsMgr.getAvailableKeys();
        if (keys.isEmpty()) {
            return false;
        }
        try {
            Object builder = customBuilderFactory.invoke(null);
            customTitleMethod.invoke(builder, "§b§l個人功能總控面板");
            for (var key : keys) {
                boolean cur = prefsMgr.get(player, key);
                customToggleMethod.invoke(builder, "§f" + key.displayName() + " §8(" + key.description() + ")", cur);
            }
            Consumer<Object> validHandler = response -> {
                try {
                    java.util.Map<com.kubryan.sfutilitybridge.preferences.PreferenceKey, Boolean> updates =
                            new java.util.EnumMap<>(com.kubryan.sfutilitybridge.preferences.PreferenceKey.class);
                    for (int i = 0; i < keys.size(); i++) {
                        boolean val = Boolean.TRUE.equals(customAsToggleMethod.invoke(response, i));
                        updates.put(keys.get(i), val);
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) return;
                        prefsMgr.applyBatch(player, updates);
                        playClickSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText("&a已儲存你的所有個人功能開關設定！"));
                        openCategoryForm(player, MainMenu.Category.SURVIVAL);
                    });
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING, "處理個人功能總控表單失敗", t);
                }
            };
            Runnable closedHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openCategoryForm(player, MainMenu.Category.SURVIVAL);
                }
            });
            customValidHandlerMethod.invoke(builder, validHandler);
            customCloseHandlerMethod.invoke(builder, closedHandler);
            Object form = customBuildMethod.invoke(builder);
            sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
            return true;
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送個人功能總控表單失敗", t);
            return false;
        }
    }

    public boolean openConvenienceGuideForm(Player player) {
        if (!isAvailableFor(player)) {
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
                "§d§l8. SFU 特殊附魔卷軸§r\n§7黏液指南「SFU 特殊附魔卷軸」魔法工作台合成初階／高階卷軸抽書，支援鐵砧與砂輪。"
        );
        return sendSimpleForm(
                player,
                "§b§l世界便利功能總覽",
                content,
                List.of("§e◀ 返回生存與領地選單"),
                idx -> {
                    playClickSound(player);
                    openCategoryForm(player, MainMenu.Category.SURVIVAL);
                },
                () -> openCategoryForm(player, MainMenu.Category.SURVIVAL)
        );
    }

    /**
     * 將傳入字串轉換為基岩版 Cumulus 表單安全文字：
     * 統一把 & 色碼轉為 §，並移除會破壞按鈕換行的控制字元。
     */
    private static String toBedrockSafeText(String raw) {
        if (raw == null) {
            return "";
        }
        return ChatColor.translateAlternateColorCodes('&', raw)
                .replace("\r", "")
                .replace("\n", " ")
                .trim();
    }

    private void playClickSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    private void playSuccessSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        }
    }

    private void playErrorSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }
    }
}