package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.harvest.RightClickHarvestManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.resourcepack.ResourcePackManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.slimefun.MultiblockBatchListener;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import com.kubryan.sfutilitybridge.xp.XpBankManager;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


/**
 * 主選單 5 大分類頁籤與底部捷徑列之按鈕繪製器（package-private）。
 */
final class MainMenuCategoryRenderer {

    private final MainMenu menu;
    private final SFUtilityBridge plugin;
    private final Player viewer;

    MainMenuCategoryRenderer(MainMenu menu, SFUtilityBridge plugin, Player viewer) {
        this.menu = menu;
        this.plugin = plugin;
        this.viewer = viewer;
        this.slotActions = menu.getSlotActionsBridge();
    }

    private org.bukkit.inventory.Inventory getInventory() {
        return menu.getInventory();
    }

    private void registerButton(
            org.bukkit.configuration.ConfigurationSection itemsSection,
            String actionKey,
            int defaultSlot,
            Material defaultMaterial,
            String defaultName,
            List<String> defaultLore
    ) {
        menu.registerButtonBridge(itemsSection, actionKey, defaultSlot, defaultMaterial, defaultName, defaultLore);
    }

    private void placeCustomIcon(
            int slot,
            String actionKey,
            Material material,
            String name,
            List<String> loreLines,
            boolean glint
    ) {
        menu.placeCustomIcon(slot, actionKey, material, name, loreLines, glint);
    }

    private int countPlainVanillaDiamonds(Player player) {
        return menu.countPlainVanillaDiamonds(player);
    }

    private static Component colorizeItemText(String text) {
        return BaseMenu.colorizeItemText(text);
    }

    private static String formatWorldDisplay(SFUtilityBridge plugin, String worldName, boolean valid) {
        return BaseMenu.formatWorldDisplay(plugin, worldName, valid);
    }

    private final java.util.Map<Integer, String> slotActions;

    void setupLeftInfoColumn(MainMenu.Category category) {
        Material[] gradient = category.leftGradient();
        UUID uuid = viewer.getUniqueId();

        // Slot 9: 個人狀態（遊玩時間、領地數量／上限、mcMMO 總等級）
        long playTicks = viewer.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE);
        double playHours = playTicks / 72000.0;
        String claimLine;
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            int owned = cm.getPlayerClaims(uuid).size();
            int maxClaims = cm.settings().maxClaimsPerPlayer();
            long remainArea = cm.getRemainingArea(uuid);
            claimLine = "&7領地：&a" + owned + " &7/ &f" + maxClaims + " 塊 &8（餘 " + remainArea + " 格）";
        } else {
            claimLine = "&7領地：&8未啟用";
        }
        var mcmmoMgr = plugin.getMcMmoBridgeManager();
        String mcmmoLine = (mcmmoMgr != null && mcmmoMgr.isAvailable())
                ? "&7mcMMO 總等級：&e" + Math.max(0, mcmmoMgr.getPowerLevel(viewer))
                : "&7mcMMO 總等級：&8未啟用";
        getInventory().setItem(9, createPaneWithLore(
                gradient[0],
                "&f&l✦ 個人狀態",
                List.of(
                        "&7遊玩時間：&f" + String.format(java.util.Locale.ROOT, "%.1f", playHours) + " &7小時",
                        claimLine,
                        mcmmoLine
                ),
                false
        ));
        slotActions.remove(9);

        // Slot 18: 伺服器狀態（在線人數、掃地倒數、重啟倒數）
        int online = Bukkit.getOnlinePlayers().size();
        int maxPlayers = Bukkit.getMaxPlayers();
        var cleanup = plugin.getItemCleanupManager();
        String cleanupLine;
        if (cleanup != null && cleanup.isEnabled()) {
            String remain = com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanup.getRemainingSeconds());
            cleanupLine = cleanup.isPaused() ? "&7掃地倒數：&e暫停中" : "&7掃地倒數：&a" + remain;
        } else {
            cleanupLine = "&7掃地倒數：&8未啟用";
        }
        AutoRestartManager restartMgr = plugin.getAutoRestartManager();
        String restartLine;
        if (restartMgr != null && restartMgr.isFeatureEnabled()) {
            restartLine = restartMgr.isScheduled()
                    ? "&7重啟倒數：&e" + AutoRestartManager.formatDuration(restartMgr.getRemainingSeconds())
                    : "&7重啟倒數：&7未排程";
        } else {
            restartLine = "&7重啟倒數：&8未啟用";
        }
        getInventory().setItem(18, createPaneWithLore(
                gradient[1],
                "&b&l✦ 伺服器狀態",
                List.of(
                        "&7在線人數：&f" + online + " &7/ &8" + maxPlayers,
                        cleanupLine,
                        restartLine
                ),
                false
        ));
        slotActions.remove(18);

        // Slot 27: 待處理提醒（智慧點擊跳轉：TPA → 可領獎任務 → Discord 未綁定）
        TpaRequestManager tpaMgr = plugin.getTpaRequestManager();
        int pendingTpa = (tpaMgr != null && tpaMgr.isFeatureEnabled())
                ? tpaMgr.getPendingRequests(uuid).size() : 0;
        QuestManager qm = plugin.getQuestManager();
        int readyQuests = (qm != null && qm.isFeatureEnabled()) ? qm.getReadyToClaimCount(viewer) : 0;
        DiscordBridgeManager dcMgr = plugin.getDiscordBridgeManager();
        boolean discordAvailable = dcMgr != null && dcMgr.isFeatureEnabled()
                && dcMgr.getLinkManager() != null && dcMgr.getLinkManager().isAvailable();
        boolean discordUnlinked = discordAvailable
                && dcMgr.getLinkManager().getCachedByMcUuid(uuid).isEmpty();

        List<String> alertLore = new ArrayList<>();
        alertLore.add(pendingTpa > 0 ? "&6▪ TPA 待回應：&e" + pendingTpa + " 筆" : "&8▪ TPA 待回應：無");
        alertLore.add(readyQuests > 0 ? "&a▪ 任務可領獎：&e" + readyQuests + " 項" : "&8▪ 任務可領獎：無");
        if (discordAvailable) {
            alertLore.add(discordUnlinked ? "&9▪ Discord：&e尚未綁定" : "&a▪ Discord：已綁定");
        } else {
            alertLore.add("&8▪ Discord：未啟用");
        }
        boolean hasAnyAction = pendingTpa > 0 || readyQuests > 0 || discordUnlinked;
        if (hasAnyAction) {
            alertLore.add("");
            String targetName = pendingTpa > 0 ? "TPA 請求"
                    : (readyQuests > 0 ? "開荒任務書" : "Discord 綁定");
            alertLore.add("&e▸ 點擊前往：" + targetName);
            placeCustomIcon(27, "smart-alert", gradient[2], "&6&l✦ 待處理提醒", alertLore, true);
        } else {
            alertLore.add("");
            alertLore.add("&a✔ 目前沒有待處理項目");
            getInventory().setItem(27, createPaneWithLore(gradient[2], "&a&l✦ 待處理提醒", alertLore, false));
            slotActions.remove(27);
        }

        // Slot 36: 當前分類說明
        getInventory().setItem(36, createPaneWithLore(
                gradient[3],
                category.title(),
                List.of("&7" + category.description()),
                false
        ));
        slotActions.remove(36);
    }

    private static ItemStack createPaneWithLore(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            pane.setItemMeta(meta);
        }
        return pane;
    }

    void setupTeleportTab(ServiceManager services) {
        // 第 3 排（以中軸 22 對稱置中：左 3 傳送群組 + 空 23 + 返回）
        registerHomeButton(20, services);
        registerTeleportButton(21, services);
        registerWarpButton(22, services);
        registerBackButton(24, services);

        // 第 4 排（3 顆探索導航工具居中於 30–32）
        registerRtpButton(30);
        registerWaypointsButton(31);
        registerBiomeCompassButton(32);
    }

    void setupSurvivalTab() {
        // 第 3 排（3 顆領地與協作居中於 21–23）
        registerLandButton(21);
        registerSquadButton(22);
        registerSoulProjectionButton(23, false);

        // 第 4 排（2 顆行動工具對稱於 30、32）
        registerQuickSortButton(30);
        registerAnvilPenaltyButton(32);
    }

    void setupSlimefunTab() {
        // 指南書已常駐頂排 Slot 7，此頁不重複擺放
        // 第 3 排（3 顆研究與教學居中於 21–23）
        registerResearchButton(21);
        registerTutorialButton(22);
        registerPonderButton(23);

        // 第 4 排（2+2 對稱分組：經驗／背包 ｜ 空 31 ｜ 規劃／批次）
        registerXpBankButton(29);
        registerQuickBackpackButton(30);
        registerMaterialPlannerButton(32);
        registerMultiblockBatchButton(33);
    }

    void setupCollectionTab() {
        // 第 3 排（3 顆任務與雙圖鑑居中於 21–23）
        registerQuestsButton(21);
        registerFishingCodexButton(22);
        registerGourmetCodexButton(23);

        // 第 4 排（2 顆技能與休閒對稱於 30、32）
        registerMcMmoButton(30);
        registerMusicButton(32);
    }

    void setupSettingsTab() {
        // 第 3 排（2+2 對稱分組：總控／整理 ｜ 空 22 ｜ 過濾／收割）
        registerPreferencesHubButton(20);
        registerAutoSortButton(21);
        registerTrashFilterButton(23);
        registerRightClickHarvestButton(24);

        // 第 4 排（3 顆 HUD 與動畫居中於 30–32）
        registerSidebarInfoButton(30);
        registerHudToggleButton(31);
        registerHomeTpAnimButton(32);
    }

    private void registerQuickSortButton(int slot) {
        var sortMgr = plugin.getAutoSortManager();
        if (sortMgr == null || !sortMgr.isFeatureEnabled()) {
            return;
        }
        registerButton(
                null,
                "quick-sort-now",
                slot,
                Material.HOPPER,
                "&e&l一鍵整理背包",
                List.of(
                        "&7立即依分類順序整理你的主背包（9～35 格）",
                        "&8（不動快捷欄與裝備格，靈魂出竅期間禁用）",
                        "",
                        "&e▸ 點擊立即整理"
                )
        );
    }

    private void registerPonderButton(int slot) {
        if (plugin.getMultiblockHologramManager() == null) {
            return;
        }
        registerButton(
                null,
                "ponder",
                slot,
                Material.SPECTRAL_ARROW,
                "&b&l多方塊全息投影 &7(Ponder)",
                List.of(
                        "&7免扳手在眼前投影 3D 逐格組裝教學動畫",
                        "&7內建 10 座 Slimefun 核心多方塊＋所有 SFU 多方塊",
                        "",
                        "&e▸ 點擊開啟 Ponder 控制面板 (/ponder)"
                )
        );
    }

    private void registerMusicButton(int slot) {
        var music = plugin.getMusicModule();
        if (music == null || !music.isEnabled()) {
            return;
        }
        var pb = music.getCoordinator().getActivePlayback(viewer.getUniqueId());
        String nowLine = pb.isPlaying() ? "&f" + pb.effectiveTrack().title() : "&8無播放中";
        registerButton(
                null,
                "music-player",
                slot,
                Material.JUKEBOX,
                "&d&l♪ 音樂播放器",
                List.of(
                        "&7目前播放：" + nowLine,
                        "&7支援原版唱片、NBS 樂譜與材質包音檔",
                        "&8預設靜默無提示，可於播放器內隨時調整",
                        "",
                        "&e▸ 點擊開啟音樂播放器 (/music)"
                )
        );
    }

    private void registerPreferencesHubButton(int slot) {
        var pm = plugin.getPlayerPreferencesManager();
        if (pm == null) return;
        int total = pm.getAvailableKeys().size();
        registerButton(
                null,
                "preferences-hub",
                slot,
                Material.COMPARATOR,
                "&b&l⚙ 個人功能總控面板",
                List.of(
                        "&7在單一頁面集中管理本服全部 &e" + total + " &7項個人開關",
                        "&7（砍樹、挖礦、補貨、最佳工具、防爆、收割、夜魅、HUD 等）",
                        "&a所有設定自動同步儲存至資料庫！",
                        "",
                        "&e▸ 點擊開啟個人功能總控面板"
                )
        );
    }

    private void registerPhantomControlButton(int slot) {
        var mgr = plugin.getPhantomControlManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return;
        }
        boolean allowSpawn = mgr.isPhantomSpawnEnabledFor(viewer);
        double days = mgr.getTimeSinceRestTicks(viewer) / 24000.0;
        registerButton(
                null,
                "phantom-control",
                slot,
                Material.PHANTOM_MEMBRANE,
                (allowSpawn ? "&a&l" : "&e&l") + "夜魅生成控制 &7[" + (allowSpawn ? "&a允許生成" : "&e已禁止") + "&7]",
                List.of(
                        "&7控制是否允許夜魅因未睡覺而在你附近生成",
                        "&7距離上次睡覺：&f" + String.format(java.util.Locale.ROOT, "%.1f", days) + " &7個遊戲日",
                        "",
                        "&e▸ 左鍵：切換開關（/pt toggle）",
                        "&e▸ 右鍵：查看詳細資訊與領地狀態（/pt info）"
                )
        );
    }

    private void registerAnvilPenaltyButton(int slot) {
        var mgr = plugin.getAnvilPenaltyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return;
        }
        ItemStack hand = viewer.getInventory().getItemInMainHand();
        String handLine;
        if (hand.getType().isAir()) {
            handLine = "&8主手目前為空（拿著裝備／附魔書即可查詢）";
        } else {
            int cost = com.kubryan.sfutilitybridge.anvil.AnvilPenaltyManager.getItemRepairCost(hand);
            int works = com.kubryan.sfutilitybridge.anvil.AnvilPenaltyManager.estimateWorkCount(cost);
            handLine = "&7主手懲罰：&e&l" + cost + " 級 &8（約操作 " + works + " 次）";
        }
        registerButton(
                null,
                "anvil-penalty",
                slot,
                Material.ANVIL,
                "&6&l鐵砧懲罰查詢 &7[/rct]",
                List.of(
                        "&7查詢主手裝備／附魔書的鐵砧懲罰等級",
                        "&a本服已解除原版 40 級「太貴了！」上限",
                        "",
                        handLine,
                        "&e▸ 點擊在聊天室顯示完整鐵砧懲罰資訊"
                )
        );
    }

    private void registerConvenienceGuideButton(int slot) {
        registerButton(
                null,
                "convenience-guide",
                slot,
                Material.BOOK,
                "&b&l世界便利功能總覽",
                List.of(
                        "&7查看本服所有世界互動便利功能與操作方式：",
                        "&8▪ 生物特化命名 / 銅塊氧還 / 蜂箱資訊",
                        "&8▪ 地獄基岩穿透 / 村民背包 / 栓繩優化",
                        "&8▪ 自動化農牧系統 / 生態釣魚 / Ponder 教學",
                        "",
                        "&e▸ 點擊開啟完整操作指南"
                )
        );
    }

    private void registerMcMmoButton(int slot) {
        var mgr = plugin.getMcMmoBridgeManager();
        if (mgr == null || !mgr.isAvailable()) {
            return;
        }
        int power = mgr.getPowerLevel(viewer);
        registerButton(
                null,
                "mcmmo-skills",
                slot,
                Material.NETHER_STAR,
                "&6&l⚔ mcMMO 技能總覽",
                List.of(
                        "&7目前總戰力：&e" + (power >= 0 ? power : "載入中"),
                        "&7查看 13 項主要技能等級、戰力排行與個人排名",
                        "&8（已啟用領地保護與砍樹／挖礦智慧避讓）",
                        "",
                        "&e▸ 點擊開啟 mcMMO 技能介面"
                )
        );
    }

    private void registerFishingCodexButton(int slot) {
        var mgr = plugin.getFishingManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return;
        }
        int unlocked = mgr.getRepository().getUniqueUnlockedCount(viewer.getUniqueId());
        int total = com.kubryan.sfutilitybridge.fishing.FishSpecies.getActiveSpecies().size();
        registerButton(
                null,
                "fishing-codex",
                slot,
                Material.TROPICAL_FISH,
                "&3&l🐟 生態釣魚圖鑑",
                List.of(
                        "&7收集進度：&f" + unlocked + " / " + total + " 種",
                        "&7查看各生態域魚池、最大尺寸排行與釣魚稱號",
                        "",
                        "&e▸ 點擊開啟生態釣魚圖鑑"
                )
        );
    }

    private void registerGourmetCodexButton(int slot) {
        var mgr = plugin.getGourmetCodexManager();
        if (mgr == null || !mgr.isEnabled()) {
            return;
        }
        int unlocked = mgr.getUnlockedCount(viewer.getUniqueId());
        int total = mgr.getTotalCount();
        registerButton(
                null,
                "gourmet-codex",
                slot,
                Material.COOKED_SALMON,
                "&6&l🍽 美食料理圖鑑",
                List.of(
                        "&7收集進度：&f" + unlocked + " / " + total + " 道",
                        "&7跨插件料理收集紀錄與純外觀稱號",
                        "",
                        "&e▸ 點擊開啟美食料理圖鑑"
                )
        );
    }

    private void registerAutoBestToolButton(int slot) {
        var mgr = plugin.getAutoBestToolManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return;
        }
        boolean enabled = mgr.isEnabledFor(viewer);
        registerButton(
                null,
                "auto-best-tool",
                slot,
                Material.NETHERITE_PICKAXE,
                (enabled ? "&a&l" : "&c&l") + "自動切換最佳工具 &7[" + (enabled ? "&a已開啟" : "&c已關閉") + "&7]",
                List.of(
                        "&7挖掘方塊時，自動從快捷欄切換至效率最高的工具",
                        "&8（同速絲綢／時運不亂換，自動避開 1 耐久瀕危工具）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a✔ 已開啟" : "&c✘ 已關閉"),
                        "&e▸ 點擊切換個人開關（也可輸入 /bt）"
                )
        );
    }

    private void registerQuickBackpackButton(int slot) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }
        int bpCount = com.kubryan.sfutilitybridge.backpack.BackpackQuickService.findBackpacks(viewer).size();
        registerButton(
                null,
                "quick-backpack",
                slot,
                Material.BUNDLE,
                "&e&l快速開啟黏液背包",
                List.of(
                        "&7免將黏液科技背包移至快捷欄即可隨時開啟",
                        "&7（1 個背包時直接開啟；多個背包時開啟選擇介面）",
                        "",
                        "&7物品欄偵測到：&a" + bpCount + " &7個黏液背包",
                        "&e▸ 點擊快速開啟（也可輸入 /sfbridge bp）"
                )
        );
    }

    private void registerMaterialPlannerButton(int slot) {
        var pm = plugin.getMaterialPlannerManager();
        if (pm == null || !pm.isFeatureEnabled()) {
            return;
        }
        int savedCount = pm.getSavedPlans(viewer).size();
        registerButton(
                null,
                "material-planner",
                slot,
                Material.CRAFTING_TABLE,
                "&b&l製作材料規劃器",
                List.of(
                        "&7選定任何 Slimefun 物品即可自動計算所需材料",
                        "&7支援「直接材料／基礎材料」與智慧扣除背包中間產物",
                        "&7顯示總需求、背包已有、缺少數量與研究狀態",
                        "",
                        "&7已保存規劃：&e" + savedCount + " &7/ &f" + com.kubryan.sfutilitybridge.planner.MaterialPlannerManager.MAX_SAVED_PLANS + " &7筆",
                        "&e▸ 點擊開啟材料規劃器"
                )
        );
    }

    private void registerTutorialButton(int slot) {
        var tm = plugin.getTutorialManager();
        if (tm == null || !tm.isFeatureEnabled()) {
            return;
        }
        int read = tm.countReadChapters(viewer);
        int total = tm.getAllChapters().size();
        String lastChId = tm.getProgressManager().getLastChapterId(viewer);
        var lastCh = tm.getChapter(lastChId);
        List<String> lore = new ArrayList<>();
        lore.add("&7免開瀏覽器，在遊戲內直接閱讀繁體中文教學");
        lore.add("&7涵蓋 Slimefun 主線 12 章、本服 7 大擴充與 SFU 附錄");
        lore.add("");
        lore.add("&7閱讀進度：&a" + read + " &7/ &f" + total + " &7章已讀");
        if (lastCh != null) {
            lore.add("&7上次閱讀：&e" + lastCh.title());
        }
        lore.add("");
        lore.add("&e▸ 點擊開啟遊戲內新手教學（Java Dialog / 基岩表單）");

        registerButton(
                null,
                "slimefun-tutorial",
                slot,
                Material.KNOWLEDGE_BOOK,
                "&6&lSlimefun 新手教學",
                lore
        );
    }

    void setupAccountTab() {
        // 掃地／重啟倒數已常駐左排 Slot 18，此頁維持對稱 2+2 與下方置中 1 顆
        registerResearchSyncButton(20);
        registerLinkedInventoryButton(21);
        registerDiscordLinkButton(23);
        registerResourcePackButton(24);
        registerAfkStatusButton(31);
    }

    private void registerBiomeCompassButton(int slot) {
        var mgr = plugin.getBiomeCompassManager();
        if (mgr == null || !mgr.isEnabled()) {
            return;
        }
        boolean hasCompass = false;
        for (ItemStack item : viewer.getInventory().getContents()) {
            if (mgr.isBiomeCompass(item)) {
                hasCompass = true;
                break;
            }
        }
        List<String> lore = new ArrayList<>();
        lore.add("&7搜尋主世界／地獄／終界之生態域與遺蹟");
        lore.add("&7整合 ActionBar 羅盤暫存追蹤（不佔上限）");
        lore.add("");
        lore.add(hasCompass
                ? "&e▸ 背包已持有指南針，點擊開啟搜尋"
                : "&7取得方式：&f黏液指南「建築工具」合成後使用");
        registerButton(
                null,
                "biome-compass",
                slot,
                Material.COMPASS,
                "&b&l🧭 生態域指南針",
                lore
        );
    }

    private void registerCleanupStatusButton(int slot) {
        var cleanup = plugin.getItemCleanupManager();
        if (cleanup == null || !cleanup.isEnabled()) {
            return;
        }
        String state = cleanup.isPaused() ? "&e暫停中" : "&a倒數中";
        String remain = com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanup.getRemainingSeconds());
        registerButton(
                null,
                "cleanup-status",
                slot,
                Material.HOPPER,
                "&a&l地面清理倒數",
                List.of(
                        "&7狀態：" + state + " &8| &7剩餘：&f" + remain,
                        "&7自動保護靈魂綁定、背包、界伏盒與死亡掉落物",
                        "",
                        "&e▸ 點擊於聊天欄查看詳細倒數"
                )
        );
    }

    private void registerAfkStatusButton(int slot) {
        var afk = plugin.getAfkProtectionManager();
        if (afk == null || !afk.isEnabled()) {
            return;
        }
        boolean isAfk = afk.isAfk(viewer);
        String mode = afk.isUsingEssentials() ? "EssentialsX 連動" : "內建閒置備援";
        registerButton(
                null,
                "afk-status",
                slot,
                Material.CLOCK,
                "&7&l智慧 AFK 掛機保護",
                List.of(
                        "&7狀態：" + (isAfk ? "&e掛機中" : "&a在線活動中") + " &8| &7" + mode,
                        "&7抗仇恨、防推擠、岩漿火窒息免疫",
                        "&8戰鬥後 15 秒啟動，TPA／密語自動提示",
                        "",
                        "&e▸ 點擊查看完整掛機保護狀態"
                )
        );
    }

    private void registerSquadButton(int slot) {
        var sqModule = plugin.getSquadModule();
        if (sqModule == null || !sqModule.getManager().isEnabled()) {
            return;
        }
        var sqOpt = sqModule.getManager().getPlayerSquad(viewer.getUniqueId());
        List<String> lore = new ArrayList<>();
        if (sqOpt.isPresent()) {
            var sq = sqOpt.get();
            int count = sqModule.getManager().getMembers(sq.squadId()).size();
            lore.add("&7目前小隊：" + sq.colorCode() + sq.name() + " &8(" + count + "/" + sqModule.getConfig().getMaxMembers() + ")");
        } else {
            lore.add("&7目前尚未加入小隊");
        }
        lore.add("&7統一管理共居成員與跨模組資源授權");
        lore.add("&8（領地／路徑點／傳送門皆需手動勾選）");
        lore.add("");
        lore.add("&e▸ 點擊開啟小隊選單");
        registerButton(
                null,
                "squad-hub",
                slot,
                Material.CYAN_BANNER,
                "&b&l✦ 統一小隊｜共居群組",
                lore
        );
    }

    void setupBottomShortcuts(MainMenu.Category currentCategory) {
        // Slot 45: 純裝飾深色玻璃（與 Slot 52 對稱包夾 46～51 捷徑區；右鍵任一捷徑格或 /sfbridge shortcuts 即可編輯）
        getInventory().setItem(45, MainMenu.createPlainPane(Material.BLACK_STAINED_GLASS_PANE, " "));
        slotActions.remove(45);

        var store = plugin.getTerminalShortcutStore();
        TerminalShortcut[] layout = (store != null)
                ? store.getLayout(viewer.getUniqueId())
                : TerminalShortcut.copyDefaultLayout();

        for (int i = 0; i < TerminalShortcut.SLOT_COUNT; i++) {
            int guiSlot = TerminalShortcut.SHORTCUT_GUI_SLOTS[i];
            TerminalShortcut sc = layout[i];
            if (sc == null || sc.isEmpty()) {
                // 留空格位以主題色菱形玻璃修飾（Slot 48、49 強調主題色）
                boolean centerDiamond = (guiSlot == 48 || guiSlot == 49);
                Material emptyPane = centerDiamond ? currentCategory.accentPane() : Material.GRAY_STAINED_GLASS_PANE;
                getInventory().setItem(guiSlot, MainMenu.createPlainPane(emptyPane, "&8[留空捷徑槽 #" + (i + 1) + "]"));
                slotActions.remove(guiSlot);
                continue;
            }
            if (sc == TerminalShortcut.SOUL_PROJECTION) {
                registerSoulProjectionButton(guiSlot, true);
                ItemStack existing = getInventory().getItem(guiSlot);
                if (existing != null && existing.getItemMeta() != null) {
                    ItemMeta meta = existing.getItemMeta();
                    List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                    lore.add(colorizeItemText("&8▸ 右鍵：更換此格捷徑"));
                    meta.lore(lore);
                    existing.setItemMeta(meta);
                }
                continue;
            }
            registerButton(
                    null,
                    sc.getActionKey(),
                    guiSlot,
                    sc.getIcon(),
                    sc.getDisplayName(),
                    List.of(
                            "&7" + sc.getDescription(),
                            "&e▸ 左鍵：立即開啟",
                            "&8▸ 右鍵：更換此格捷徑"
                    )
            );
        }

        // Slot 53 固定保留為紅色「關閉終端」（Slot 52 為防誤觸分隔玻璃）
        registerButton(
                null,
                "close",
                53,
                Material.BARRIER,
                "&c&l關閉終端",
                List.of("&7點擊關閉介面", "&8▸ /sfbridge shortcuts 可編輯底部 6 格捷徑")
        );
    }

    private void registerSoulProjectionButton(int slot, boolean shortcut) {
        SoulProjectionManager soulManager = plugin.getSoulProjectionManager();
        boolean available = soulManager != null && soulManager.isFeatureEnabled();
        boolean projecting = available && soulManager.isProjecting(viewer);
        int maxDist = available ? (int) Math.round(soulManager.getMaxDistance()) : 64;

        String title;
        List<String> lore;
        Material mat;
        if (!available) {
            mat = Material.GRAY_DYE;
            title = shortcut ? "&7[捷徑] 靈魂出竅" : "&7靈魂出竅";
            lore = List.of("&c（靈魂出竅功能已停用）");
        } else if (projecting) {
            mat = Material.ENDER_EYE;
            title = shortcut ? "&b&l[立即回魂] 結束靈魂出竅" : "&b&l靈魂出竅 &7[&a出竅中&7]";
            lore = List.of(
                    "&7目前正處於靈魂出竅旁觀狀態",
                    "&7真身留於原位（受傷將自動強制回魂）",
                    "",
                    "&e▸ 點擊立即返回真身位置"
            );
        } else {
            mat = Material.SOUL_LANTERN;
            title = shortcut ? "&3&l[捷徑] 靈魂出竅" : "&3&l靈魂出竅 &7[&8未啟動&7]";
            lore = List.of(
                    "&7將真身留於原位，以靈魂視角自由飛行查看",
                    "&7最遠可離真身 &e" + maxDist + " &7格｜無消耗、無冷卻",
                    "&8（可只讀查看箱子與機器，受傷或傳送自動回魂）",
                    "",
                    "&e▸ 點擊啟動靈魂出竅（或輸入 /soul）"
            );
        }
        registerButton(null, "soul-projection", slot, mat, title, lore);
    }

    private void registerLandButton(int slot) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            registerButton(null, "land", slot, Material.GRAY_DYE, "&a&l領地管理",
                    List.of("&7保護基地、箱子與黏液科技機器", "&c（領地系統目前已停用）"));
            return;
        }

        UUID uuid = viewer.getUniqueId();
        int count = cm.getPlayerClaims(uuid).size();
        int max = cm.settings().maxClaimsPerPlayer();
        long remain = cm.getRemainingArea(uuid);

        registerButton(
                null,
                "land",
                slot,
                Material.GRASS_BLOCK,
                "&a&l領地管理",
                List.of(
                        "&7兩點圈地保護基地、容器與黏液科技機器",
                        "",
                        "&7已擁有領地：&b" + count + " &7/ &e" + max + " &7塊",
                        "&7剩餘可用面積：&a" + remain + " &7格",
                        "&e▸ 點擊開啟領地管理選單"
                )
        );
    }

    // =========================================================================
    // 各分類按鈕建構方法
    // =========================================================================

    private void registerHomeButton(int slot, ServiceManager services) {
        HomeService homeService = services.getHomeService();
        if (!homeService.isEnabled()) {
            registerButton(null, "home", slot, Material.RED_BED, "&a&l家園系統",
                    List.of("&7管理與傳送至個人家園", "&c（功能尚未啟用）"));
            return;
        }

        List<HomeService.HomeEntry> homes = homeService.getHomeEntries(viewer);
        List<String> lore = new ArrayList<>();
        lore.add("&7管理與傳送至個人家園");
        lore.add("");
        lore.add("&7已設定家園：&a" + homes.size() + " &7個");

        int previewLimit = Math.min(3, homes.size());
        for (int i = 0; i < previewLimit; i++) {
            HomeService.HomeEntry entry = homes.get(i);
            String worldDisplay = formatWorldDisplay(plugin, entry.worldName(), entry.validWorld());
            lore.add("&8▪ &f" + entry.name() + " &7(" + worldDisplay + "&7)");
        }
        if (homes.size() > previewLimit) {
            lore.add("&8  ...等共 " + homes.size() + " 個家園");
        }
        lore.add("&e▸ 點擊開啟家園管理選單");

        registerButton(null, "home", slot, Material.RED_BED, "&a&l家園系統", lore);
    }

    private void registerTeleportButton(int slot, ServiceManager services) {
        if (!services.getTeleportService().isEnabled()) {
            registerButton(null, "teleport", slot, Material.ENDER_PEARL, "&b&l傳送系統",
                    List.of("&7點擊線上玩家頭顱發送 TPA 請求", "&c（功能尚未啟用）"));
            return;
        }

        long onlineOthers = Bukkit.getOnlinePlayers().stream()
                .filter(p -> !p.getUniqueId().equals(viewer.getUniqueId()))
                .filter(viewer::canSee)
                .count();

        List<String> lore = new ArrayList<>();
        lore.add("&7點擊線上玩家頭顱發送或回應傳送請求");
        lore.add("");
        lore.add("&7目前在線玩家：&b" + onlineOthers + " &7人");

        boolean hasPending = false;
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        if (tpaManager != null && tpaManager.isFeatureEnabled()) {
            List<TpaRequestManager.PendingTpaRequest> pending = tpaManager.getPendingRequests(viewer.getUniqueId());
            if (!pending.isEmpty()) {
                hasPending = true;
                TpaRequestManager.PendingTpaRequest latest = pending.getFirst();
                String typeTag = latest.teleportHere() ? "TPAHere" : "TPA";
                lore.add("&6&l✦ 待回應請求：&e" + pending.size() + " &6筆");
                lore.add("&7最新來自：&f" + latest.requesterName() + " &8(" + typeTag + ")");
            }
        }
        lore.add("&e▸ 點擊開啟玩家傳送選單");

        placeCustomIcon(slot, "teleport", Material.ENDER_PEARL, "&b&l傳送系統", lore, hasPending);
    }

    private void registerWarpButton(int slot, ServiceManager services) {
        WarpService warpService = services.getWarpService();
        if (!warpService.isEnabled()) {
            registerButton(null, "warp", slot, Material.COMPASS, "&e&l地點管理",
                    List.of("&7瀏覽、傳送與創建公開傳送地標", "&c（功能尚未啟用）"));
            return;
        }

        int totalWarps = warpService.getWarpEntries(viewer).size();
        boolean admin = warpService.isWarpAdmin(viewer);
        boolean unlimited = warpService.hasUnlimitedWarps(viewer);
        int owned = warpService.getOwnedWarpCount(viewer);
        int max = warpService.getMaxWarpsPerPlayer();

        List<String> lore = new ArrayList<>();
        lore.add("&7瀏覽、傳送與創建公開傳送地標");
        lore.add("");
        lore.add("&7可用公開地標：&e" + totalWarps + " &7個");
        lore.add(unlimited
                ? (admin ? "&7個人建立額度：&d管理員無限制" : "&7個人建立額度：&d無限制")
                : "&7個人建立額度：&e" + owned + "&7/&e" + max + " &7個");
        lore.add("&e▸ 點擊開啟地點管理選單");

        registerButton(null, "warp", slot, Material.COMPASS, "&e&l地點管理", lore);
    }

    private void registerBackButton(int slot, ServiceManager services) {
        registerButton(
                null,
                "back",
                slot,
                Material.RECOVERY_COMPASS,
                "&d&l返回系統",
                services.getBackService().isEnabled()
                        ? List.of("&7返回上一次傳送或死亡位置", "", "&e▸ 點擊立即返回")
                        : List.of("&7返回上一次傳送或死亡位置", "&c（功能尚未啟用）")
        );
    }

    private void registerRtpButton(int slot) {
        RtpService rtpService = plugin.getServiceManager().getRtpService();
        if (!rtpService.isEnabled()) {
            registerButton(null, "rtp", slot, Material.FIREWORK_ROCKET, "&6&l隨機傳送",
                    List.of("&7以自身位置為中心隨機傳送至安全地點", "&c（功能尚未啟用）"));
            return;
        }

        int remainingFree = rtpService.getRemainingFreeUses(viewer);
        int maxFree = rtpService.getMaxFreeUses();
        int diamondCost = rtpService.getDiamondCost();
        int ownedDiamonds = countPlainVanillaDiamonds(viewer);

        List<String> lore = new ArrayList<>();
        lore.add("&7以自身位置為中心隨機傳送至安全地點");
        lore.add("");
        if (remainingFree > 0) {
            lore.add("&a免費次數剩餘：&e" + remainingFree + "&7/&e" + maxFree + " &7次");
            lore.add("&7用完後每次消耗 &b" + diamondCost + " 顆原版鑽石");
            lore.add("&7背包可用原版鑽石：&b" + ownedDiamonds + " &7顆");
        } else {
            lore.add("&7新手免費次數已用完");
            lore.add("&b本次費用：" + diamondCost + " 顆原版鑽石");
            lore.add(ownedDiamonds >= diamondCost
                    ? "&a✔ 背包原版鑽石充足 &8(目前 " + ownedDiamonds + " 顆)"
                    : "&c✘ 背包原版鑽石不足 &8(目前僅 " + ownedDiamonds + " 顆)");
        }
        lore.add("&e▸ 點擊開始隨機傳送");

        registerButton(null, "rtp", slot, Material.FIREWORK_ROCKET, "&6&l隨機傳送", lore);
    }

    private void registerWaypointsButton(int slot) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null || !wm.isFeatureEnabled()) {
            registerButton(null, "waypoints", slot, Material.GRAY_DYE, "&b&l個人探索路徑點",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        int count = wm.getWaypoints(viewer.getUniqueId()).size();
        registerButton(
                null,
                "waypoints",
                slot,
                Material.LODESTONE,
                "&b&l個人探索路徑點",
                List.of(
                        "&7記錄石油群系、地底礦洞與特殊地標座標",
                        "&7提供 ActionBar 羅盤方位與距離導航",
                        "",
                        "&7已記錄座標：&b" + count + " &7/ &e" + wm.getMaxWaypointsPerPlayer() + " &7個",
                        "&e▸ 點擊管理探索路徑點"
                )
        );
    }

    private void registerTreeChopButton(int slot) {
        TreeChopManager chopManager = plugin.getTreeChopManager();
        if (chopManager == null || !chopManager.isFeatureEnabled()) {
            registerButton(null, "tree-chop", slot, Material.GRAY_DYE, "&2&l漸進式連鎖砍樹",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = chopManager.isChopEnabledFor(viewer);
        String modeHint = chopManager.isInvertSneak()
                ? "&7按住 &eShift + 斧頭 &7砍擊樹幹觸發整棵砍倒"
                : "&7手持 &e斧頭 &7正常砍擊觸發整棵砍倒（按住 Shift 單格精修）";

        registerButton(
                null,
                "tree-chop",
                slot,
                enabled ? Material.IRON_AXE : Material.GRAY_DYE,
                "&2&l漸進式連鎖砍樹",
                List.of(
                        modeHint,
                        "&7自動驗證自然樹葉（不誤砍木屋）並受耐久防爆保護",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉連鎖砍樹" : "&e▸ 點擊開啟連鎖砍樹"
                )
        );
    }

    private void registerVeinMinerButton(int slot) {
        VeinMinerManager vm = plugin.getVeinMinerManager();
        if (vm == null || !vm.isFeatureEnabled()) {
            registerButton(null, "vein-miner", slot, Material.GRAY_DYE, "&b&l礦脈連鎖挖礦",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = vm.isVeinMinerEnabledFor(viewer);
        String triggerHint = vm.isRequireSneak()
                ? "&7按住 &eShift + 鎬子 &7挖礦自動連鎖開採相連礦脈"
                : "&7手持 &e鎬子 &7挖礦自動連鎖開採相連礦脈";

        registerButton(
                null,
                "vein-miner",
                slot,
                enabled ? Material.DIAMOND_PICKAXE : Material.GRAY_DYE,
                "&b&l礦脈連鎖挖礦",
                List.of(
                        triggerHint,
                        "&7單次上限 &e" + vm.getMaxBlocksPerVein() + " &7格（支援時運、絲綢與耐久防爆保護）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉連鎖挖礦" : "&e▸ 點擊開啟連鎖挖礦"
                )
        );
    }

    private void registerAutoRestockButton(int slot) {
        AutoRestockManager arm = plugin.getAutoRestockManager();
        if (arm == null || !arm.isFeatureEnabled()) {
            registerButton(null, "auto-restock", slot, Material.GRAY_DYE, "&a&l快捷欄自動補貨",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = arm.isRestockEnabledFor(viewer);
        registerButton(
                null,
                "auto-restock",
                slot,
                enabled ? Material.CHEST_MINECART : Material.GRAY_DYE,
                "&a&l快捷欄自動補貨",
                List.of(
                        "&7搭路用完手上最後一顆方塊時，自動從背包補滿",
                        "&7工具損壞時亦自動從背包切換同類備用工具",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉自動補貨" : "&e▸ 點擊開啟自動補貨"
                )
        );
    }

    private void registerAutoSortButton(int slot) {
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager == null || !sortManager.isFeatureEnabled()) {
            registerButton(null, "auto-sort", slot, Material.GRAY_DYE, "&e&l自動整理設定",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        AutoSortManager.PlayerSortSettings s = sortManager.getSettings(viewer);
        registerButton(
                null,
                "auto-sort",
                slot,
                Material.COMPARATOR,
                "&e&l自動整理設定",
                List.of(
                        "&7自訂主背包與儲存型容器的自動整理規則",
                        "&7支援 10 大分類排序與 Shift + 右鍵空格快捷整理",
                        "",
                        "&7背包自動整理：" + (s.inventoryAutoSort() ? "&a已開啟" : "&c已關閉"),
                        "&7容器自動整理：" + (s.containerAutoSort() ? "&a已開啟" : "&c已關閉"),
                        "&7空格快捷整理：" + (s.quickSort() ? "&a已開啟" : "&c已關閉"),
                        "&e▸ 點擊開啟自動整理設定"
                )
        );
    }

    private void registerTrashFilterButton(int slot) {
        TrashFilterManager filterManager = plugin.getTrashFilterManager();
        if (filterManager == null || !filterManager.isFeatureEnabled()) {
            registerButton(null, "trash-filter", slot, Material.GRAY_DYE, "&6&l隨身雜物過濾器",
                    List.of("&7自訂拾取時自動銷毀的雜物清單", "&c（此功能目前已停用）"));
            return;
        }

        boolean enabled = filterManager.isFilterEnabledFor(viewer);
        int count = filterManager.getEntries(viewer).size();
        registerButton(
                null,
                "trash-filter",
                slot,
                Material.HOPPER,
                "&6&l隨身雜物過濾器",
                List.of(
                        "&7自訂撿起物品時自動銷毀的過濾清單",
                        "&8（錄入黏液科技物品時會再次確認以防誤設）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已暫停") + " &8(" + count + " 項規則)",
                        "&e▸ 點擊設定過濾清單"
                )
        );
    }

    private void registerDurabilityGuardButton(int slot) {
        DurabilityGuardManager guardManager = plugin.getDurabilityGuardManager();
        if (guardManager == null || !guardManager.isFeatureEnabled()) {
            registerButton(null, "durability-guard", slot, Material.GRAY_DYE, "&7&l工具耐久防爆保護",
                    List.of("&7防止高階工具與裝備手滑挖爆", "&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = guardManager.isGuardEnabledFor(viewer);
        registerButton(
                null,
                "durability-guard",
                slot,
                enabled ? Material.ANVIL : Material.GRAY_DYE,
                "&e&l工具耐久防爆保護",
                List.of(
                        "&7耐久低於 &e" + guardManager.getWarnThresholdPercent() + "% &7時於 ActionBar 與音效警告",
                        "&7工具僅剩 &c最後 1 點耐久&7時自動攔截挖礦與攻擊",
                        "&8（完整支援黏液科技裝備，不影響開箱與操作機器）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉保護" : "&e▸ 點擊開啟保護"
                )
        );
    }

    private void registerHeadEquipGuardButton(int slot) {
        HeadEquipGuardManager headGuard = plugin.getHeadEquipGuardManager();
        if (headGuard == null || !headGuard.isFeatureEnabled()) {
            registerButton(null, "head-equip-guard", slot, Material.GRAY_DYE, "&7&l防誤戴頭飾保護",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = headGuard.isGuardEnabledFor(viewer);
        registerButton(
                null,
                "head-equip-guard",
                slot,
                enabled ? Material.CARVED_PUMPKIN : Material.GRAY_DYE,
                "&a&l防誤戴頭飾保護",
                List.of(
                        "&7整理背包按住 Shift 點擊頭顱類物品時",
                        "&7自動改為在背包與快捷列間移動，不再飛上頭盔格",
                        "&8（不影響正常穿戴頭盔與手動拖曳頭飾）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉保護" : "&e▸ 點擊開啟保護"
                )
        );
    }

    private void registerSlimefunGuideButton(int slot) {
        boolean available = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        registerButton(
                null,
                "sf-guide",
                slot,
                available ? Material.KNOWLEDGE_BOOK : Material.GRAY_DYE,
                "&a&l黏液科技指南書",
                available
                        ? List.of("&7開啟或返回黏液科技指南書介面", "&7免攜帶實體指南書，節省背包空間", "", "&e▸ 點擊開啟指南書")
                        : List.of("&c（伺服器尚未啟用 Slimefun）")
        );
    }

    private void registerResearchButton(int slot) {
        if (!plugin.getConfig().getBoolean("research.enabled", true)) {
            registerButton(null, "research", slot, Material.GRAY_DYE, "&d&l科技研究助手",
                    List.of("&7一鍵檢視並解鎖可研究的黏液科技", "&c（此功能目前已停用）"));
            return;
        }

        List<Research> all = Slimefun.getRegistry().getResearches().stream()
                .filter(Research::isEnabled)
                .toList();
        int total = all.size();
        Optional<PlayerProfile> profileOpt = PlayerProfile.find(viewer);

        List<String> lore = new ArrayList<>();
        lore.add("&7自動整理尚未解鎖的黏液科技研究");
        lore.add("&7支援一鍵篩選「目前等級可直接解鎖」項目");
        lore.add("");
        if (profileOpt.isPresent() && total > 0) {
            PlayerProfile profile = profileOpt.get();
            boolean creative = viewer.getGameMode() == GameMode.CREATIVE;
            int playerLevel = viewer.getLevel();
            int unlocked = 0;
            int unlockableNow = 0;
            for (Research r : all) {
                if (profile.hasUnlocked(r)) {
                    unlocked++;
                } else if (creative || playerLevel >= r.getCost()) {
                    unlockableNow++;
                }
            }
            int percent = Math.round((unlocked * 100.0f) / total);
            lore.add("&7研究進度：&a" + unlocked + " &7/ &e" + total + " &7(" + percent + "%)");
            if (unlockableNow > 0) {
                lore.add("&a目前等級可解鎖：&e" + unlockableNow + " &a項");
            }
        }
        lore.add("&e▸ 點擊開啟科技研究助手");

        registerButton(null, "research", slot, Material.ENCHANTED_BOOK, "&d&l科技研究助手", lore);
    }

    private void registerQuestsButton(int slot) {
        QuestManager qm = plugin.getQuestManager();
        if (qm == null || !qm.isFeatureEnabled()) {
            registerButton(null, "quests", slot, Material.GRAY_DYE, "&6&lSFU 任務書",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        int claimed = qm.getClaimedCount(viewer.getUniqueId());
        int total = qm.getTotalQuestCount();
        registerButton(
                null,
                "quests",
                slot,
                Material.WRITABLE_BOOK,
                "&6&lSFU 任務書",
                List.of(
                        "&7黏液科技工業主線與大地探索支線導引",
                        "&7完成階段目標可領取經驗點數與開荒補給",
                        "",
                        "&7完成進度：&a" + claimed + " &7/ &e" + total + " &7項",
                        "&e▸ 點擊開啟 SFU 任務書"
                )
        );
    }

    private void registerSidebarInfoButton(int slot) {
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
            registerButton(null, "sidebar-info", slot, Material.GRAY_DYE, "&3&l探索資訊記分板",
                    List.of("&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = sidebarManager.isSidebarEnabledFor(viewer);
        int enabledModules = sidebarManager.getEnabledModuleCount(viewer);
        int totalModules = sidebarManager.getAdminEnabledModuleCount();

        registerButton(
                null,
                "sidebar-info",
                slot,
                enabled ? Material.FILLED_MAP : Material.MAP,
                "&3&l探索資訊記分板",
                List.of(
                        "&7自訂右側探索與狀態計分板的顯示模組",
                        "&7包含世界、座標、生態、地理資源、時間光照與效能等",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉")
                                + " &8(已開 " + enabledModules + "/" + totalModules + " 項模組)",
                        "&e▸ 點擊開啟計分板設定"
                )
        );
    }

    private void registerHudToggleButton(int slot) {
        JadeHudManager hudManager = plugin.getJadeHudManager();
        if (hudManager == null || !hudManager.isFeatureEnabled()) {
            registerButton(null, "hud-toggle", slot, Material.GRAY_DYE, "&7&l原版資訊顯示 (HUD)",
                    List.of("&7準心對準原版方塊、生物與掉落物時顯示資訊", "&c（伺服器管理員已停用此功能）"));
            return;
        }

        boolean enabled = hudManager.isHudEnabledFor(viewer);
        registerButton(
                null,
                "hud-toggle",
                slot,
                enabled ? Material.SPYGLASS : Material.GRAY_DYE,
                "&b&l原版資訊顯示 (HUD)",
                List.of(
                        "&7準心對準原版方塊、生物與掉落物時顯示即時資訊",
                        "&8（遇黏液科技方塊時自動交由 SlimeHUD 顯示）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a&l已開啟" : "&c&l已關閉"),
                        enabled ? "&e▸ 點擊關閉顯示" : "&e▸ 點擊開啟顯示"
                )
        );
    }

    private void registerPlayerInfoButton(int slot, ServiceManager services) {
        String worldDisplay = formatWorldDisplay(plugin, viewer.getWorld().getName(), true);
        int ping = com.kubryan.sfutilitybridge.bedrock.PlayerPingResolver.getPing(viewer);
        String pingColor = ping < 60 ? "&a" : (ping < 150 ? "&e" : "&c");
        PlayerInfoMenu.IdentityInfo idInfo = PlayerInfoMenu.resolveIdentity(viewer);
        long playMin = PlayerInfoMenu.safeStatistic(viewer, org.bukkit.Statistic.PLAY_ONE_MINUTE) / (20L * 60L);
        String playTime = (playMin / 60L) + "h " + (playMin % 60L) + "m";

        List<String> loreLines = new ArrayList<>();
        loreLines.add("&7檢視完整個人檔案、生存、探索與綁定狀態");
        loreLines.add("");
        loreLines.add("&7身份：&e" + idInfo.group() + " &8| &b" + (InputValidator.isBedrockPlayer(viewer) ? "基岩版" : "Java 版"));
        loreLines.add("&7位置：&b" + worldDisplay + " &8| &7延遲：" + pingColor + ping + "ms");
        loreLines.add("&7等級：&aLv." + viewer.getLevel());
        if (plugin.getXpBankManager() != null && plugin.getXpBankManager().isFeatureEnabled()) {
            loreLines.add("&7經驗銀行：&e" + String.format(java.util.Locale.ROOT, "%,d", plugin.getXpBankManager().getBalance(viewer.getUniqueId())) + " 點");
        }
        if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            long used = plugin.getClaimManager().getUsedArea(viewer.getUniqueId());
            long max = plugin.getClaimManager().getMaxAllowedArea(viewer.getUniqueId());
            loreLines.add("&7領地額度：&a" + used + " &7/ &f" + max + " 格");
        }
        if (plugin.getQuestManager() != null && plugin.getQuestManager().isFeatureEnabled()) {
            loreLines.add("&7開荒任務：&e" + plugin.getQuestManager().getClaimedCount(viewer.getUniqueId()) + " &7/ &f" + plugin.getQuestManager().getTotalQuestCount());
        }
        loreLines.add("&7遊玩時長：&f" + playTime);
        loreLines.add("");
        loreLines.add("&e▸ 點擊開啟完整個人資訊儀表板");

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(viewer.getPlayerProfile());
            meta.displayName(colorizeItemText("&3&l玩家資訊"));
            List<Component> loreComponents = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                loreComponents.add(colorizeItemText(line));
            }
            meta.lore(loreComponents);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(meta);
        }
        getInventory().setItem(slot, head);
        slotActions.put(slot, "player-info");
    }

    private void registerResearchSyncButton(int slot) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled()) {
            registerButton(null, "research-sync", slot, Material.GRAY_DYE, "&5&l科技研究同步",
                    List.of("&7同步 Java 版與基岩版帳號的黏液科技研究", "&c（此功能目前已停用）"));
            return;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(viewer.getUniqueId());
        List<String> lore = new ArrayList<>();
        if (linkedOpt.isPresent()) {
            ResearchSyncManager.LinkedAccount linked = linkedOpt.get();
            lore.add("&7同步 Java 版與基岩版帳號的黏液科技研究");
            lore.add("");
            lore.add("&7已綁定帳號：&f&l" + linked.partnerName());
            lore.add("&7自動同步：&a已開啟（上線與解鎖時自動雙向同步）");
            lore.add("");
            lore.add("&a▸ 左鍵點擊：&7立即執行雙向研究同步");
            lore.add("&c▸ 右鍵點擊：&7解除目前帳號綁定");
            placeCustomIcon(slot, "research-sync", Material.ENDER_EYE, "&5&l科技研究同步 &a[已綁定]", lore, true);
        } else {
            lore.add("&7將你的 Java 版與基岩版帳號綁定配對");
            lore.add("&7配對後兩邊已解鎖的科技研究將&a永久雙向同步");
            lore.add("");
            lore.add("&e▸ 左鍵點擊：&7產生 6 位數配對碼");
            lore.add("&b▸ 右鍵點擊：&7輸入另一帳號的配對碼");
            placeCustomIcon(slot, "research-sync", Material.ENDER_EYE, "&5&l科技研究同步 &7[未綁定]", lore, false);
        }
    }

    private void registerLinkedInventoryButton(int slot) {
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (invManager == null || !invManager.isFeatureEnabled() || syncManager == null) {
            registerButton(null, "linked-inventory", slot, Material.GRAY_DYE, "&e&l跨帳號背包",
                    List.of("&7互相開啟雙向綁定帳號的線上／離線背包", "&c（此功能目前已停用）"));
            return;
        }

        boolean bedrock = InputValidator.isBedrockPlayer(viewer);
        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(viewer.getUniqueId());
        List<String> lore = new ArrayList<>();

        if (linkedOpt.isPresent()) {
            UUID partnerUuid = linkedOpt.get().partnerUuid();
            String partnerName = syncManager.getPartnerName(viewer.getUniqueId());
            boolean online = Bukkit.getPlayer(partnerUuid) != null;

            lore.add("&7與「科技研究同步」共用雙向綁定帳號");
            lore.add("");
            lore.add("&7綁定帳號：&f&l" + partnerName);
            if (online) {
                lore.add("&7對方狀態：&a● 在線（即時同步）");
            } else if (invManager.isOfflineEnabled()) {
                lore.add("&7對方狀態：&6● 離線（快取存取）");
            } else {
                lore.add("&7對方狀態：&c● 離線（未開放離線存取）");
            }
            lore.add("");
            lore.add(bedrock
                    ? "&e▸ 點擊：&7開啟跨帳號背包表單"
                    : "&a▸ 點擊：&7直接開啟 &f" + partnerName + " &7的背包");
            placeCustomIcon(slot, "linked-inventory", Material.ENDER_CHEST, "&e&l跨帳號背包 &a[已綁定]", lore, true);
        } else {
            lore.add("&7綁定另一帳號後即可互相存取線上／離線背包");
            lore.add("&8（與「科技研究同步」共用同一組配對關係）");
            lore.add("");
            if (bedrock) {
                lore.add("&e▸ 點擊：&7開啟配對與綁定表單");
            } else {
                lore.add("&e▸ 左鍵點擊：&7產生 6 位數配對碼");
                lore.add("&b▸ 右鍵點擊：&7輸入另一帳號的配對碼");
            }
            placeCustomIcon(slot, "linked-inventory", Material.CHEST, "&e&l跨帳號背包 &7[未綁定]", lore, false);
        }
    }

    private void registerDiscordLinkButton(int slot) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord == null || !discord.isFeatureEnabled()) {
            registerButton(null, "discord-link", slot, Material.GRAY_DYE, "&9&lDiscord 帳號綁定",
                    List.of(
                            "&7將 Minecraft 帳號與 Discord 帳號雙向綁定",
                            "&c（Discord 雙向連通目前尚未啟用）"
                    ));
            return;
        }

        DiscordLinkManager linkManager = discord.getLinkManager();
        if (linkManager == null || !linkManager.isAvailable()) {
            registerButton(null, "discord-link", slot, Material.GRAY_DYE, "&9&lDiscord 帳號綁定",
                    List.of(
                            "&7將 Minecraft 帳號與 Discord 帳號雙向綁定",
                            "&c（資料庫或綁定功能尚未啟用）"
                    ));
            return;
        }

        boolean bedrock = InputValidator.isBedrockPlayer(viewer);
        Optional<DiscordLinkRepository.DiscordLinkRecord> linkedOpt = linkManager.getCachedByMcUuid(viewer.getUniqueId());
        List<String> lore = new ArrayList<>();
        if (linkedOpt.isPresent()) {
            DiscordLinkRepository.DiscordLinkRecord rec = linkedOpt.get();
            lore.add("&7已與 Discord 伺服器建立雙向身分連結");
            lore.add("");
            lore.add("&7綁定 Discord：&b&l" + rec.discordName());
            lore.add("&7聊天顯示：&a在 Discord 發言時於遊戲內顯示你的 MC 名稱");
            lore.add("");
            if (bedrock) {
                lore.add("&e▸ 點擊：&7開啟 Discord 綁定管理表單");
            } else {
                lore.add("&a▸ 左鍵點擊：&7查看目前綁定狀態");
                lore.add("&c▸ 右鍵點擊：&7解除目前 Discord 綁定");
            }
            placeCustomIcon(slot, "discord-link", Material.AMETHYST_SHARD, "&9&lDiscord 帳號綁定 &a[已綁定]", lore, true);
        } else {
            lore.add("&7將你的 Minecraft 帳號與 Discord 帳號雙向綁定");
            lore.add("&7綁定後在 Discord 頻道發言將自動顯示你的 MC 名稱");
            lore.add("");
            if (bedrock) {
                lore.add("&e▸ 點擊：&7開啟 Discord 綁定表單");
            } else {
                lore.add("&e▸ 點擊：&7產生 6 位數配對碼（再至 DC 輸入 &b/link <碼>&7）");
            }
            placeCustomIcon(slot, "discord-link", Material.AMETHYST_SHARD, "&9&lDiscord 帳號綁定 &7[未綁定]", lore, false);
        }
    }

    private void registerHomeTpAnimButton(int slot) {
        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager == null || !animManager.isFeatureEnabled()) {
            registerButton(null, "home-tp-anim", slot, Material.GRAY_DYE, "&b&l無縫傳送動畫",
                    List.of("&7升空轉場俯衝鏡頭動畫（家園／地標／返回／RTP／領地）", "&c（此功能目前已停用）"));
            return;
        }
        boolean enabled = animManager.isAnimationEnabledFor(viewer);
        var currentTheme = animManager.getTheme(viewer);
        placeCustomIcon(
                slot,
                "home-tp-anim",
                enabled ? currentTheme.icon() : Material.GRAY_DYE,
                "&b&l傳送動畫主題 &7[" + (enabled ? "&a" + currentTheme.displayName() : "&c已關閉") + "&7]",
                List.of(
                        "&7整合 /home、/warp、/spawn、/tpa、/back、領地與 RTP",
                        "&7支援 4 大主題：科技錨點／次元裂隙／櫻花暗影瞬身／量子分解",
                        "",
                        "&7裂隙配色：&e" + animManager.getRiftColor(viewer).displayName(),
                        "&7瞬身風格：&d" + animManager.getStepStyle(viewer).displayName(),
                        "",
                        "&e▸ 左鍵：開啟主題與配色選單（含 3 秒預覽）",
                        "&e▸ 右鍵：快速開關傳送動畫"
                ),
                enabled
        );
    }

    private void registerRightClickHarvestButton(int slot) {
        RightClickHarvestManager harvestManager = plugin.getRightClickHarvestManager();
        if (harvestManager == null || !harvestManager.isFeatureEnabled()) {
            registerButton(null, "right-click-harvest", slot, Material.GRAY_DYE, "&a&l右鍵收割農作物",
                    List.of("&7對成熟作物按右鍵直接收割並自動補種", "&c（此功能目前已停用）"));
            return;
        }
        boolean enabled = harvestManager.isHarvestEnabledFor(viewer);
        boolean skipSeeds = harvestManager.isSkipSeedsEnabledFor(viewer);
        placeCustomIcon(
                slot,
                "right-click-harvest",
                enabled ? Material.GOLDEN_HOE : Material.GRAY_DYE,
                "&a&l右鍵收割農作物 &7[" + (enabled ? "&a已開啟" : "&c已關閉") + "&7]",
                List.of(
                        "&7對成熟原版與黏液科技作物按右鍵",
                        "&7即可一鍵收割並自動補種（持有骨粉時不干擾催熟）",
                        "",
                        "&7右鍵收割：" + (enabled ? "&a✔ 已開啟" : "&c✘ 已關閉"),
                        "&7收穫不掉種子：" + (skipSeeds ? "&a✔ 已開啟 &8(過濾多餘種子)" : "&7✘ 已關閉 &8(正常掉落)"),
                        "",
                        "&e▸ 左鍵：&7切換右鍵收割開關",
                        "&b▸ 右鍵：&7切換「收穫不掉種子」"
                ),
                enabled
        );
    }

    private void registerXpBankButton(int slot) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            registerButton(null, "xp-bank", slot, Material.GRAY_DYE, "&e&l隨身經驗銀行",
                    List.of("&7安全存取個人經驗值，死亡不遺失", "&c（此功能目前已停用）"));
            return;
        }
        int balance = xpBank.getBalance(viewer.getUniqueId());
        int maxStorage = xpBank.getMaxStorage();
        int playerTotalXp = xpBank.getTotalExperience(viewer);
        placeCustomIcon(
                slot,
                "xp-bank",
                Material.EXPERIENCE_BOTTLE,
                "&e&l隨身經驗銀行",
                List.of(
                        "&7將多餘經驗安全存入銀行，研究解鎖或附魔隨時提領",
                        "",
                        "&7存摺餘額：&e" + String.format(java.util.Locale.ROOT, "%,d", balance)
                                + " &7/ &f" + String.format(java.util.Locale.ROOT, "%,d", maxStorage) + " &7點",
                        "&7身上等級：&aLv." + viewer.getLevel() + " &8(" + String.format(java.util.Locale.ROOT, "%,d", playerTotalXp) + " 點)",
                        "",
                        "&e▸ 左鍵：&7存入 &a10 級 &8｜ &eShift+左鍵：&7存入全部",
                        "&b▸ 右鍵：&7提領 &a10 級 &8｜ &bShift+右鍵：&7提領全部"
                ),
                balance > 0
        );
    }

    private void registerMultiblockBatchButton(int slot) {
        MultiblockBatchListener batchListener = plugin.getMultiblockBatchListener();
        if (batchListener == null || !batchListener.isFeatureEnabled()) {
            registerButton(null, "multiblock-batch", slot, Material.GRAY_DYE, "&6&l多方塊批次合成",
                    List.of("&7蹲下右鍵黏液科技多方塊機器一次批次執行", "&c（此功能目前已停用）"));
            return;
        }
        boolean enabled = batchListener.isBatchEnabledFor(viewer);
        int maxOps = batchListener.getMaxOperations();
        placeCustomIcon(
                slot,
                "multiblock-batch",
                enabled ? Material.CRAFTING_TABLE : Material.GRAY_DYE,
                "&6&l多方塊批次合成 &7[" + (enabled ? "&a已開啟" : "&c已關閉") + "&7]",
                List.of(
                        "&7潛行（Shift）右鍵黏液科技多方塊機器",
                        "&7單次自動連續合成最多 &e" + maxOps + " &7次（手持原版方塊時不觸發）",
                        "",
                        "&7目前狀態：" + (enabled ? "&a✔ 已開啟" : "&c✘ 已關閉"),
                        "&e▸ 點擊切換個人開關"
                ),
                enabled
        );
    }

    private void registerAutoRestartStatusButton(int slot) {
        AutoRestartManager restartManager = plugin.getAutoRestartManager();
        if (restartManager == null || !restartManager.isFeatureEnabled()) {
            registerButton(null, "auto-restart-status", slot, Material.CLOCK, "&6&l伺服器排程重啟",
                    List.of("&7定時自動重啟維持伺服器流暢度", "&c（目前未啟用定時重啟）"));
            return;
        }
        boolean scheduled = restartManager.isScheduled();
        String uptime = AutoRestartManager.formatDuration(restartManager.getUptimeSeconds());
        String remain = scheduled
                ? "&e" + AutoRestartManager.formatDuration(restartManager.getRemainingSeconds())
                : "&7已暫停／未排程";
        placeCustomIcon(
                slot,
                "auto-restart-status",
                Material.CLOCK,
                "&6&l伺服器排程重啟",
                List.of(
                        "&7定時重啟以釋放記憶體並保持伺服器流暢",
                        "",
                        "&7已連續運行：&f" + uptime,
                        "&7排程週期：&b每 " + restartManager.getIntervalMinutes() + " 分鐘",
                        "&7距離下次重啟：" + remain,
                        "",
                        "&e▸ 點擊重新整理並輸出詳細倒數至聊天欄"
                ),
                scheduled && restartManager.getRemainingSeconds() <= 600L
        );
    }

    private void registerResourcePackButton(int slot) {
        ResourcePackManager packManager = plugin.getResourcePackManager();
        boolean bedrock = InputValidator.isBedrockPlayer(viewer);
        if (packManager == null || !packManager.isFeatureEnabled() || !packManager.isConfigured()) {
            registerButton(null, "resource-pack", slot, Material.GRAY_DYE, "&d&l附加材質包管理",
                    List.of("&7疊加於黏液科技主材質包之上的專屬像素圖示與模型", "&c（此功能目前尚未啟用或未設定 URL）"));
            return;
        }
        if (bedrock) {
            placeCustomIcon(
                    slot,
                    "resource-pack",
                    Material.PAINTING,
                    "&d&l附加材質包管理 &7[基岩版]",
                    List.of(
                            "&7基岩版材質包由 Geyser 自動發送，",
                            "&7無需手動套用 Java 版附加材質包。"
                    ),
                    false
            );
            return;
        }
        PlayerResourcePackStatusEvent.Status status = packManager.getStatus(viewer.getUniqueId());
        boolean loaded = packManager.hasLoadedPack(viewer);
        String statusText = MainMenu.formatPackStatus(status);
        placeCustomIcon(
                slot,
                "resource-pack",
                loaded ? Material.PAINTING : Material.ITEM_FRAME,
                "&d&l附加材質包管理 &7[" + (loaded ? "&a已套用" : "&e未套用") + "&7]",
                List.of(
                        "&7疊加在黏液科技材質包之上的專屬 3D 終端與食物飽食度圖示",
                        "&7不會覆蓋原本的黏液科技材質包",
                        "",
                        "&7目前狀態：" + statusText,
                        "",
                        "&e▸ 左鍵：&7推送／重新套用附加材質包",
                        "&c▸ 右鍵：&7卸載附加材質包（保留黏液主材質包）"
                ),
                loaded
        );
    }

}