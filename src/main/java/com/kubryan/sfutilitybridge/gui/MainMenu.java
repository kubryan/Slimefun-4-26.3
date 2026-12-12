package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chop.TreeChopManager;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.durability.HeadEquipGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.mining.VeinMinerManager;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import com.kubryan.sfutilitybridge.restock.AutoRestockManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.sort.AutoSortManager;
import com.kubryan.sfutilitybridge.soul.SoulProjectionManager;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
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

public class MainMenu extends BaseMenu {

    public enum Category {
        TELEPORT(2, Material.ENDER_PEARL, "&b&l傳送與導航", "家園、TPA、公開地標、返回、RTP 與路徑點"),
        SURVIVAL(3, Material.IRON_PICKAXE, "&a&l生存與背包", "連鎖砍樹、連鎖挖礦、自動補貨、整理、雜物與防護"),
        SLIMEFUN(4, Material.SLIME_BALL, "&d&l黏液科技與網路", "指南書、科技研究助手與 AE2 網路便捷終端"),
        EXPLORATION(5, Material.FILLED_MAP, "&3&l探索與資訊", "開荒任務書、探索計分板、準心 HUD 與玩家資訊"),
        ACCOUNT(6, Material.ENDER_EYE, "&5&l帳號與跨平台", "跨平台研究同步、跨帳號背包與 Discord 雙向綁定");

        private final int tabSlot;
        private final Material icon;
        private final String title;
        private final String description;

        Category(int tabSlot, Material icon, String title, String description) {
            this.tabSlot = tabSlot;
            this.icon = icon;
            this.title = title;
            this.description = description;
        }

        public int tabSlot() {
            return tabSlot;
        }

        public Material icon() {
            return icon;
        }

        public String title() {
            return title;
        }

        public String description() {
            return description;
        }
    }

    private static final String MENU_PATH = "gui.main-menu";
    private static final Map<UUID, Category> LAST_CATEGORY = new ConcurrentHashMap<>();

    private final Category currentCategory;

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, LAST_CATEGORY.getOrDefault(viewer.getUniqueId(), Category.TELEPORT));
    }

    public MainMenu(SFUtilityBridge plugin, Player viewer, Category category) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &f主選單", 54);
        this.currentCategory = (category != null) ? category : Category.TELEPORT;
        LAST_CATEGORY.put(viewer.getUniqueId(), this.currentCategory);
    }

    @Override
    public void open() {
        super.open();
    }

    @Override
    protected void setupItems() {
        ServiceManager services = plugin.getServiceManager();

        // 1. 頂部 5 大分類頁籤與指示分隔線
        setupCategoryTabs();
        setupSeparatorRows();

        // 2. 依目前頁籤顯示對應功能按鈕
        switch (currentCategory) {
            case TELEPORT -> setupTeleportTab(services);
            case SURVIVAL -> setupSurvivalTab();
            case SLIMEFUN -> setupSlimefunTab();
            case EXPLORATION -> setupExplorationTab(services);
            case ACCOUNT -> setupAccountTab();
        }

        // 3. 底部固定常用捷徑列
        setupBottomShortcuts(services);

        fillBackground();
    }

    private void setupCategoryTabs() {
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        int pendingTpa = (tpaManager != null && tpaManager.isFeatureEnabled())
                ? tpaManager.getPendingRequests(viewer.getUniqueId()).size()
                : 0;

        for (Category cat : Category.values()) {
            boolean active = (cat == currentCategory);
            List<String> lore = new ArrayList<>();
            lore.add("&7" + cat.description());
            if (cat == Category.TELEPORT && pendingTpa > 0) {
                lore.add("&6&l✦ 目前有 &e" + pendingTpa + " &6筆待回應傳送請求");
            }
            lore.add("");
            lore.add(active ? "&a✔ 目前所在分類" : "&e▸ 點擊切換至此分類");

            String displayTitle = active
                    ? cat.title() + " &a[目前頁面]"
                    : cat.title();

            placeCustomIcon(
                    cat.tabSlot(),
                    "tab:" + cat.name(),
                    cat.icon(),
                    displayTitle,
                    lore,
                    active || (cat == Category.TELEPORT && pendingTpa > 0)
            );
        }
    }

    private void setupSeparatorRows() {
        ItemStack darkPane = createPlainPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack activeIndicator = createPlainPane(Material.LIME_STAINED_GLASS_PANE, "&a▲ 目前分類");

        int indicatorSlot = currentCategory.tabSlot() + 9;
        for (int slot = 9; slot <= 17; slot++) {
            getInventory().setItem(slot, slot == indicatorSlot ? activeIndicator : darkPane);
        }
        for (int slot = 36; slot <= 44; slot++) {
            getInventory().setItem(slot, darkPane);
        }
    }

    private void setupTeleportTab(ServiceManager services) {
        registerHomeButton(20, services);
        registerTeleportButton(22, services);
        registerWarpButton(24, services);
        registerBackButton(29, services);
        registerRtpButton(31);
        registerWaypointsButton(33);
    }

    private void setupSurvivalTab() {
        registerTreeChopButton(19);
        registerVeinMinerButton(21);
        registerAutoRestockButton(23);
        registerAutoSortButton(25);
        registerTrashFilterButton(28);
        registerDurabilityGuardButton(30);
        registerHeadEquipGuardButton(32);
        registerLandButton(34);
    }

    private void setupSlimefunTab() {
        registerSlimefunGuideButton(20);
        registerResearchButton(22);
        registerAeNetworkButton(24);
    }

    private void setupExplorationTab(ServiceManager services) {
        registerQuestsButton(19);
        registerSidebarInfoButton(21);
        registerHudToggleButton(23);
        registerPlayerInfoButton(25, services);
        registerSoulProjectionButton(31, false);
    }

    private void setupAccountTab() {
        registerResearchSyncButton(20);
        registerLinkedInventoryButton(22);
        registerDiscordLinkButton(24);
    }

    private void setupBottomShortcuts(ServiceManager services) {
        // Slot 46: 快捷開啟家園系統
        registerButton(
                null,
                "home",
                46,
                Material.RED_BED,
                "&a&l[捷徑] 家園系統",
                services.getHomeService().isEnabled()
                        ? List.of("&7快速開啟個人家園清單", "&e▸ 點擊開啟家園系統")
                        : List.of("&c（家園系統尚未啟用）")
        );

        // Slot 47: 快捷返回上個位置
        registerButton(
                null,
                "back",
                47,
                Material.RECOVERY_COMPASS,
                "&d&l[捷徑] 返回上個位置",
                services.getBackService().isEnabled()
                        ? List.of("&7立即回到上一次傳送或死亡地點", "&e▸ 點擊立即返回")
                        : List.of("&c（返回系統尚未啟用）")
        );

        // Slot 48: 快捷切換靈魂出竅／立即回魂
        registerSoulProjectionButton(48, true);

        // Slot 49: 關閉選單
        registerButton(
                null,
                "close",
                49,
                Material.BARRIER,
                "&c&l關閉選單",
                List.of("&7點擊關閉介面")
        );

        // Slot 51: 快捷開啟黏液科技指南書
        registerButton(
                null,
                "sf-guide",
                51,
                Material.KNOWLEDGE_BOOK,
                "&a&l[捷徑] 黏液科技指南書",
                Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                        ? List.of("&7免攜帶實體書，一鍵開啟指南書", "&e▸ 點擊開啟指南書")
                        : List.of("&c（未啟用 Slimefun）")
        );

        // Slot 52: 一鍵整理主背包
        AutoSortManager sortManager = plugin.getAutoSortManager();
        boolean sortAvailable = sortManager != null && sortManager.isFeatureEnabled();
        registerButton(
                null,
                "quick-sort-now",
                52,
                sortAvailable ? Material.HOPPER : Material.GRAY_DYE,
                "&e&l[捷徑] 一鍵整理主背包",
                sortAvailable
                        ? List.of("&7立即依個人大分類規則整理主背包（9～35 格）", "&8（不動快捷欄、裝備欄與副手）", "&e▸ 點擊立即整理")
                        : List.of("&c（自動整理功能已停用）")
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

    private void registerAeNetworkButton(int slot) {
        boolean available = Bukkit.getPluginManager().isPluginEnabled("Networks")
                && plugin.getNetworkTerminalMenu() != null;
        registerButton(
                null,
                "ae-network",
                slot,
                available ? Material.AMETHYST_CLUSTER : Material.GRAY_DYE,
                "&b&l網路便捷終端 &7[AE2]",
                available
                        ? List.of("&7以 Networks 為基礎的便捷操作入口", "&7支援物品查詢與一鍵補料至玩家背包", "", "&e▸ 點擊開啟網路便捷終端")
                        : List.of("&7以 Networks 為基礎的便捷操作入口", "&c（伺服器尚未啟用 Networks）")
        );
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
        List<String> loreLines;
        if (!services.getPlayerInfoService().isEnabled()) {
            loreLines = List.of("&7檢視權限組、稱號與個人狀態", "&c（功能尚未啟用）");
        } else {
            String worldDisplay = formatWorldDisplay(plugin, viewer.getWorld().getName(), true);
            int ping = Math.max(0, viewer.getPing());
            loreLines = List.of(
                    "&7檢視權限組、稱號與個人狀態",
                    "",
                    "&7目前世界：&b" + worldDisplay,
                    "&7連線延遲：&a" + ping + "ms",
                    "&e▸ 點擊查看完整個人資訊"
            );
        }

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

    // =========================================================================
    // 點擊事件處理
    // =========================================================================

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        ServiceManager services = plugin.getServiceManager();

        if (action.startsWith("tab:")) {
            try {
                Category target = Category.valueOf(action.substring("tab:".length()));
                playClickSound(player);
                if (target != currentCategory) {
                    new MainMenu(plugin, player, target).open();
                }
            } catch (IllegalArgumentException ignored) {
            }
            return;
        }

        switch (action) {
            case "sf-guide" -> handleOpenSlimefunGuide(player);
            case "home" -> {
                playClickSound(player);
                openSubMenu(player, () -> new HomeMenu(plugin, player).open());
            }
            case "teleport" -> {
                playClickSound(player);
                openSubMenu(player, () -> new TeleportMenu(plugin, player).open());
            }
            case "warp" -> {
                playClickSound(player);
                openSubMenu(player, () -> new WarpMenu(plugin, player).open());
            }
            case "back" -> executeServiceAction(player, "back", () -> services.getBackService().teleportBack(player), true);
            case "rtp" -> executeServiceAction(player, "rtp", () -> services.getRtpService().randomTeleport(player), true);
            case "player-info" -> executeServiceAction(player, services.getPlayerInfoService().showPlayerInfo(player), false);
            case "quick-sort-now" -> {
                if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或機器，請先回魂！");
                    return;
                }
                handleQuickSortNow(player);
            }
            case "soul-projection" -> {
                SoulProjectionManager soulManager = plugin.getSoulProjectionManager();
                if (soulManager == null || !soulManager.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                if (!player.hasPermission("sfutilitybridge.soul")) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用此功能的權限。");
                    return;
                }
                playClickSound(player);
                player.closeInventory();
                soulManager.toggle(player);
            }
            case "auto-sort" -> {
                if (plugin.getAutoSortManager() == null || !plugin.getAutoSortManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new AutoSortMenu(plugin, player).open());
            }
            case "head-equip-guard" -> handleHeadEquipGuardToggle(player);
            case "hud-toggle" -> handleHudToggle(player);
            case "durability-guard" -> handleDurabilityGuardToggle(player);
            case "quests" -> {
                if (plugin.getQuestManager() == null || !plugin.getQuestManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new QuestMenu(plugin, player).open());
            }
            case "sidebar-info" -> handleSidebarInfoOpen(player);
            case "waypoints" -> {
                if (plugin.getWaypointManager() == null || !plugin.getWaypointManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new WaypointMenu(plugin, player).open());
            }
            case "tree-chop" -> handleTreeChopToggle(player);
            case "vein-miner" -> handleVeinMinerToggle(player);
            case "auto-restock" -> handleAutoRestockToggle(player);
            case "research" -> {
                if (!plugin.getConfig().getBoolean("research.enabled", true)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new ResearchMenu(plugin, player).open());
            }
            case "trash-filter" -> {
                if (plugin.getTrashFilterManager() == null || !plugin.getTrashFilterManager().isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new TrashFilterMenu(plugin, player).open());
            }
            case "research-sync" -> handleResearchSyncClick(player, event.isRightClick());
            case "linked-inventory" -> {
                if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或機器，請先回魂！");
                    return;
                }
                handleLinkedInventoryClick(player, event.isRightClick());
            }
            case "discord-link" -> handleDiscordLinkClick(player, event.isRightClick());
            case "ae-network" -> {
                if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或機器，請先回魂！");
                    return;
                }
                if (!Bukkit.getPluginManager().isPluginEnabled("Networks") || plugin.getNetworkTerminalMenu() == null) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                if (InputValidator.isBedrockPlayer(player)) {
                    player.closeInventory();
                }
                plugin.getNetworkTerminalMenu().open(player);
            }
            case "land" -> {
                if (plugin.getClaimManager() == null || !plugin.getClaimManager().settings().isEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new LandMenu(plugin, player).open());
            }
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            default -> {
            }
        }
    }

    // =========================================================================
    // 功能動作處理（維持停留在目前頁籤）
    // =========================================================================

    private void reopenCurrentTab(Player player) {
        new MainMenu(plugin, player, currentCategory).open();
    }

    private void handleQuickSortNow(Player player) {
        AutoSortManager sortManager = plugin.getAutoSortManager();
        if (sortManager == null || !sortManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean changed = sortManager.sortPlayerMainInventory(player);
        if (changed) {
            playSuccessSound(player);
        } else {
            playClickSound(player);
        }
        sendConfigMessage(
                plugin,
                player,
                changed ? "messages.auto-sort-manual-done" : "messages.auto-sort-manual-unchanged",
                changed ? "&a已完成主背包整理！" : "&7你的主背包目前已經是整齊狀態。"
        );
    }

    private void handleOpenSlimefunGuide(Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.0f);

        if (InputValidator.isBedrockPlayer(player)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                }
            }, 2L);
        } else {
            SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
        }
    }

    private void handleSidebarInfoOpen(Player player) {
        SidebarInfoManager sidebarManager = plugin.getSidebarInfoManager();
        if (sidebarManager == null || !sidebarManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        playClickSound(player);
        openSubMenu(player, () -> new ScoreboardSettingsMenu(plugin, player).open());
    }

    private void handleTreeChopToggle(Player player) {
        TreeChopManager chopManager = plugin.getTreeChopManager();
        if (chopManager == null || !chopManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = chopManager.toggleChop(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.tree-chop-enabled" : "messages.tree-chop-disabled",
                nowEnabled ? "&a已開啟漸進式連鎖砍樹。" : "&e已關閉漸進式連鎖砍樹。"
        );
        reopenCurrentTab(player);
    }

    private void handleVeinMinerToggle(Player player) {
        VeinMinerManager vm = plugin.getVeinMinerManager();
        if (vm == null || !vm.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = vm.toggleVeinMiner(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.vein-miner-enabled" : "messages.vein-miner-disabled",
                nowEnabled ? "&a已開啟礦脈連鎖挖礦。" : "&e已關閉礦脈連鎖挖礦。"
        );
        reopenCurrentTab(player);
    }

    private void handleAutoRestockToggle(Player player) {
        AutoRestockManager arm = plugin.getAutoRestockManager();
        if (arm == null || !arm.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = arm.toggleRestock(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.auto-restock-enabled" : "messages.auto-restock-disabled",
                nowEnabled ? "&a已開啟快捷欄自動補貨。" : "&e已關閉快捷欄自動補貨。"
        );
        reopenCurrentTab(player);
    }

    private void handleHudToggle(Player player) {
        JadeHudManager hudManager = plugin.getJadeHudManager();
        if (hudManager == null || !hudManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = hudManager.toggleHud(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.hud-enabled" : "messages.hud-disabled",
                nowEnabled ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。"
        );
        reopenCurrentTab(player);
    }

    private void handleDurabilityGuardToggle(Player player) {
        DurabilityGuardManager guardManager = plugin.getDurabilityGuardManager();
        if (guardManager == null || !guardManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = guardManager.toggleGuard(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.durability-guard-enabled" : "messages.durability-guard-disabled",
                nowEnabled
                        ? "&a已開啟工具耐久防爆保護（剩餘最後 1 點耐久時將自動攔截）。"
                        : "&e已關閉工具耐久防爆保護。"
        );
        reopenCurrentTab(player);
    }

    private void handleHeadEquipGuardToggle(Player player) {
        HeadEquipGuardManager headGuard = plugin.getHeadEquipGuardManager();
        if (headGuard == null || !headGuard.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = headGuard.toggleGuard(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.head-equip-guard-enabled" : "messages.head-equip-guard-disabled",
                nowEnabled
                        ? "&a已開啟防誤戴頭飾保護（Shift 點擊頭顱將正常整理至背包）。"
                        : "&e已關閉防誤戴頭飾保護。"
        );
        reopenCurrentTab(player);
    }

    private void handleResearchSyncClick(Player player, boolean rightClick) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (!plugin.getBedrockFormManager().openResearchSyncForm(player)) {
                    handleFallbackResearchSyncClick(player, syncManager, rightClick);
                }
            }, 2L);
            return;
        }

        handleFallbackResearchSyncClick(player, syncManager, rightClick);
    }

    private void handleFallbackResearchSyncClick(Player player, ResearchSyncManager syncManager, boolean rightClick) {
        if (syncManager.isLinked(player.getUniqueId())) {
            if (rightClick) {
                syncManager.unlinkAccount(player);
                reopenCurrentTab(player);
            } else {
                player.closeInventory();
                syncManager.syncBidirectional(player, true);
            }
        } else {
            if (rightClick) {
                playClickSound(player);
                syncManager.promptCodeInput(player);
            } else {
                String code = syncManager.generatePairingCode(player);
                playSuccessSound(player);
                player.closeInventory();
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.research-sync-code-generated",
                        "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                        text -> text.replace("%code%", code)
                );
            }
        }
    }

    private void handleLinkedInventoryClick(Player player, boolean rightClick) {
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (invManager == null || !invManager.isFeatureEnabled() || syncManager == null) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (!plugin.getBedrockFormManager().openLinkedInventoryForm(player)) {
                    handleFallbackLinkedInventoryClick(player, invManager, syncManager, rightClick);
                }
            }, 2L);
            return;
        }

        handleFallbackLinkedInventoryClick(player, invManager, syncManager, rightClick);
    }

    private void handleFallbackLinkedInventoryClick(
            Player player,
            LinkedInventoryManager invManager,
            ResearchSyncManager syncManager,
            boolean rightClick
    ) {
        if (syncManager.isLinked(player.getUniqueId())) {
            playClickSound(player);
            if (!invManager.openPartnerInventory(player)) {
                playErrorSound(player);
            }
            return;
        }

        if (rightClick) {
            playClickSound(player);
            syncManager.promptCodeInput(player);
        } else {
            String code = syncManager.generatePairingCode(player);
            playSuccessSound(player);
            player.closeInventory();
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.research-sync-code-generated",
                    "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「跨帳號背包」或「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                    text -> text.replace("%code%", code)
            );
        }
    }

    private void handleDiscordLinkClick(Player player, boolean rightClick) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord == null || !discord.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.discord-disabled", "&eDiscord 雙向連通功能目前尚未啟用。");
            return;
        }
        DiscordLinkManager linkManager = discord.getLinkManager();
        if (linkManager == null || !linkManager.isAvailable()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.discord-link-unavailable",
                    "&eDiscord 帳號綁定目前無法使用（請確認資料庫與帳號綁定已啟用）。");
            return;
        }

        if (InputValidator.isBedrockPlayer(player) && plugin.getBedrockFormManager() != null) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!player.isOnline()) {
                    return;
                }
                if (!plugin.getBedrockFormManager().openDiscordLinkForm(player)) {
                    handleFallbackDiscordLinkClick(player, linkManager, rightClick);
                }
            }, 2L);
            return;
        }

        handleFallbackDiscordLinkClick(player, linkManager, rightClick);
    }

    private void handleFallbackDiscordLinkClick(Player player, DiscordLinkManager linkManager, boolean rightClick) {
        Optional<DiscordLinkRepository.DiscordLinkRecord> linkedOpt = linkManager.getCachedByMcUuid(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            DiscordLinkRepository.DiscordLinkRecord rec = linkedOpt.get();
            if (rightClick) {
                linkManager.unlinkByMcUuid(player.getUniqueId()).whenComplete((outcome, err) ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!player.isOnline()) {
                                return;
                            }
                            if (outcome != null && outcome.success()) {
                                playSuccessSound(player);
                                sendConfigMessage(
                                        plugin,
                                        player,
                                        "messages.discord-unlink-success",
                                        "&e已解除與 Discord 帳號 &b%discord% &e的綁定。",
                                        text -> text.replace("%discord%", rec.discordName())
                                );
                            } else {
                                playErrorSound(player);
                            }
                            reopenCurrentTab(player);
                        })
                );
            } else {
                playClickSound(player);
                player.closeInventory();
                sendConfigMessage(
                        plugin,
                        player,
                        "messages.discord-link-status-linked",
                        "&a目前已綁定 Discord 帳號：&b%discord% &7（輸入 &f/sfbridge discord unlink &7可解除）",
                        text -> text.replace("%discord%", rec.discordName())
                );
            }
            return;
        }

        String code = linkManager.generateCodeFor(player);
        int expireSec = linkManager.getCodeExpireSeconds();
        playSuccessSound(player);
        player.closeInventory();
        sendConfigMessage(
                plugin,
                player,
                "messages.discord-link-code",
                "&a已產生 Discord 綁定配對碼：&e&l%code% &7（%seconds% 秒內有效）\n&7請至 Discord 伺服器輸入斜線指令 &b/link %code% &7即可完成雙向綁定。",
                text -> text
                        .replace("%code%", code)
                        .replace("%seconds%", String.valueOf(expireSec))
        );
    }

    // =========================================================================
    // 輔助工具方法
    // =========================================================================

    private void placeCustomIcon(
            int slot,
            String actionKey,
            Material material,
            String name,
            List<String> loreLines,
            boolean glint
    ) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> coloredLore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                coloredLore.add(colorizeItemText(line));
            }
            meta.lore(coloredLore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            icon.setItemMeta(meta);
        }
        getInventory().setItem(slot, icon);
        slotActions.put(slot, actionKey);
    }

    private static ItemStack createPlainPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private void openSubMenu(Player player, Runnable opener) {
        if (InputValidator.isBedrockPlayer(player)) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    opener.run();
                }
            }, 2L);
            return;
        }
        opener.run();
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
}