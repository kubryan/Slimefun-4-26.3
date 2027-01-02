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
import com.kubryan.sfutilitybridge.service.ServiceResult;
import java.util.concurrent.CompletableFuture;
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

public class MainMenu extends BaseMenu {

    public enum Category {
        TELEPORT(
                1, Material.ENDER_PEARL, Material.LIGHT_BLUE_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.LIGHT_BLUE_STAINED_GLASS_PANE,
                        Material.CYAN_STAINED_GLASS_PANE,
                        Material.BLUE_STAINED_GLASS_PANE
                },
                "&b&l傳送",
                "家園、TPA、公開地標、返回、RTP、路徑點與生態指南針"
        ),
        SURVIVAL(
                2, Material.IRON_PICKAXE, Material.LIME_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.LIME_STAINED_GLASS_PANE,
                        Material.GREEN_STAINED_GLASS_PANE,
                        Material.CYAN_STAINED_GLASS_PANE
                },
                "&a&l生存與領地",
                "領地、小隊、靈魂出竅、一鍵整理、經驗銀行與鐵砧"
        ),
        SLIMEFUN(
                3, Material.SLIME_BALL, Material.MAGENTA_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.PINK_STAINED_GLASS_PANE,
                        Material.MAGENTA_STAINED_GLASS_PANE,
                        Material.PURPLE_STAINED_GLASS_PANE
                },
                "&d&l黏液科技",
                "指南書、研究助手、新手教學、Ponder 投影、黏液背包與材料規劃"
        ),
        LIFESTYLE(
                4, Material.JUKEBOX, Material.ORANGE_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.ORANGE_STAINED_GLASS_PANE,
                        Material.BROWN_STAINED_GLASS_PANE,
                        Material.YELLOW_STAINED_GLASS_PANE
                },
                "&6&l生活與裝潢",
                "傢俱裝潢、音樂播放器、周圍光源、傳送動畫與選單主題"
        ),
        COLLECTION(
                5, Material.FILLED_MAP, Material.YELLOW_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.YELLOW_STAINED_GLASS_PANE,
                        Material.ORANGE_STAINED_GLASS_PANE,
                        Material.BROWN_STAINED_GLASS_PANE
                },
                "&e&l進度與排行",
                "開荒任務書、生態釣魚與美食圖鑑、mcMMO 與榮譽排行"
        ),
        SETTINGS(
                6, Material.COMPARATOR, Material.CYAN_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                        Material.CYAN_STAINED_GLASS_PANE,
                        Material.GRAY_STAINED_GLASS_PANE
                },
                "&3&l個人設定",
                "個人總控、自動整理、雜物過濾、記分板與底部捷徑"
        ),
        ACCOUNT(
                7, Material.ENDER_EYE, Material.PURPLE_STAINED_GLASS_PANE,
                new Material[]{
                        Material.WHITE_STAINED_GLASS_PANE,
                        Material.MAGENTA_STAINED_GLASS_PANE,
                        Material.PURPLE_STAINED_GLASS_PANE,
                        Material.BLACK_STAINED_GLASS_PANE
                },
                "&5&l帳號與系統",
                "研究同步、跨帳號背包、Discord 綁定、材質包、掛機與 JEI 橋接"
        );

        private final int tabSlot;
        private final Material icon;
        private final Material accentPane;
        private final Material[] leftGradient;
        private final String title;
        private final String description;

        Category(int tabSlot, Material icon, Material accentPane, Material[] leftGradient, String title, String description) {
            this.tabSlot = tabSlot;
            this.icon = icon;
            this.accentPane = accentPane;
            this.leftGradient = leftGradient;
            this.title = title;
            this.description = description;
        }

        public int tabSlot() {
            return tabSlot;
        }

        public Material icon() {
            return icon;
        }

        public Material accentPane() {
            return accentPane;
        }

        public Material[] leftGradient() {
            return leftGradient;
        }

        public String title() {
            return title;
        }

        public String description() {
            return description;
        }

        /** 將標題轉為未選中頁籤的柔和灰色樣式（模擬降亮度）。 */
        public String dimmedTitle() {
            return "&7" + title.replaceAll("&[0-9a-fA-Fk-oK-OrR]", "");
        }
    }

    private static final String MENU_PATH = "gui.main-menu";
    private static final Map<UUID, Category> LAST_CATEGORY = new ConcurrentHashMap<>();

    public static void clearPlayerState(UUID uuid) {
        if (uuid != null) {
            LAST_CATEGORY.remove(uuid);
        }
    }

    public static void clearStaticState() {
        LAST_CATEGORY.clear();
    }

    private final Category currentCategory;
    private final MainMenuCategoryRenderer categoryRenderer;
    private final MainMenuClickRouter clickRouter;

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, LAST_CATEGORY.getOrDefault(viewer.getUniqueId(), Category.TELEPORT));
    }

    public MainMenu(SFUtilityBridge plugin, Player viewer, Category category) {
        super(plugin, viewer, null, "&8&l「&bSFU 終端&8&l」 &8▸ " + ((category != null) ? category : Category.TELEPORT).title(), 54);
        this.currentCategory = (category != null) ? category : Category.TELEPORT;
        LAST_CATEGORY.put(viewer.getUniqueId(), this.currentCategory);
        this.categoryRenderer = new MainMenuCategoryRenderer(this, plugin, viewer);
        this.clickRouter = new MainMenuClickRouter(this, plugin);
    }

    @Override
    public void open() {
        if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openMainForm(viewer)) {
            return;
        }
        super.open();
    }

    @Override
    protected void setupItems() {
        ServiceManager services = plugin.getServiceManager();

        // 1. 頂部常駐列（0 頭顱｜1-7 七大分類頁籤｜8 便利指南）與 L 形分隔骨架
        setupCategoryTabs();
        setupSeparatorRows();

        // 2. 左排 3 顆實體資訊圖示（18 個人狀態、27 伺服器狀態、36 待處理提醒）與右排常駐網頁地圖（Slot 26）
        categoryRenderer.setupLeftInfoColumn();
        categoryRenderer.setupRightQuickColumn();

        // 3. 依目前頁籤顯示對應功能按鈕（第 3～5 排 7×3 內畫布）
        switch (currentCategory) {
            case TELEPORT -> categoryRenderer.setupTeleportTab(services);
            case SURVIVAL -> categoryRenderer.setupSurvivalTab();
            case SLIMEFUN -> categoryRenderer.setupSlimefunTab();
            case LIFESTYLE -> categoryRenderer.setupLifestyleTab();
            case COLLECTION -> categoryRenderer.setupCollectionTab();
            case SETTINGS -> categoryRenderer.setupSettingsTab();
            case ACCOUNT -> categoryRenderer.setupAccountTab();
        }

        // 4. 底部列（45 邊框｜46-51 6 格自訂捷徑｜52 分隔｜53 固定紅色關閉）
        categoryRenderer.setupBottomShortcuts(currentCategory);
    }

    private void setupCategoryTabs() {
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        int pendingTpa = (tpaManager != null && tpaManager.isFeatureEnabled())
                ? tpaManager.getPendingRequests(viewer.getUniqueId()).size()
                : 0;

        // Slot 0: 玩家迷你狀態頭顱（整合生命、遊玩時間、領地與 mcMMO，點擊開啟完整個人資訊）
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) {
            sm.setOwningPlayer(viewer);
            sm.displayName(colorizeItemText("&e&l" + viewer.getName()));
            List<Component> hLore = new ArrayList<>();
            var hpAttr = viewer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            double maxHp = hpAttr != null ? hpAttr.getValue() : 20.0;
            double playHours = viewer.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE) / 72000.0;
            hLore.add(colorizeItemText("&c❤ 生命：&f" + String.format(java.util.Locale.ROOT, "%.1f / %.1f", viewer.getHealth(), maxHp)));
            hLore.add(colorizeItemText("&7遊玩時間：&f" + String.format(java.util.Locale.ROOT, "%.1f", playHours) + " &7小時"));
            var cm = plugin.getClaimManager();
            if (cm != null && cm.settings().isEnabled()) {
                int owned = cm.getPlayerClaims(viewer.getUniqueId()).size();
                int maxClaims = cm.settings().maxClaimsPerPlayer();
                long remainArea = cm.getRemainingArea(viewer.getUniqueId());
                hLore.add(colorizeItemText("&7領地：&a" + owned + " &7/ &f" + maxClaims + " 塊 &8（餘 " + remainArea + " 格）"));
            }
            var mcmmoMgr = plugin.getMcMmoBridgeManager();
            if (mcmmoMgr != null && mcmmoMgr.isAvailable()) {
                hLore.add(colorizeItemText("&7mcMMO 總等級：&e" + Math.max(0, mcmmoMgr.getPowerLevel(viewer))));
            }
            hLore.add(colorizeItemText("&7目前頁籤：" + currentCategory.title()));
            hLore.add(Component.empty());
            hLore.add(colorizeItemText("&e▸ 點擊查看完整「個人資訊面板」"));
            sm.lore(hLore);
            sm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            head.setItemMeta(sm);
        }
        getInventory().setItem(0, head);
        slotActions.put(0, "player-info");

        // Slot 8: 常駐世界便利功能指南入口（5 分類完整手冊）
        placeCustomIcon(
                8,
                "convenience-guide",
                Material.ENCHANTED_BOOK,
                "&b&l✦ 世界便利功能指南",
                List.of(
                        "&75 大分類完整收錄本服 34 項特色系統：",
                        "&8▪ 世界互動 &7（雙扇木門／工具防誤改／方塊直染）",
                        "&8▪ 裝飾展示 &7（畫作切換／裝飾工具／展示玻璃）",
                        "&8▪ 物流自動 &7（熔爐守衛／漏斗過濾／計數器）",
                        "&8▪ 隨身探索 &7（界伏盒免放／指南針／雙圖鑑／JEI）",
                        "",
                        "&e▸ 點擊開啟分類指南手冊"
                ),
                true
        );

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
                    ? cat.title() + " &f●"
                    : cat.dimmedTitle();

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
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezelPane = theme.createBezelPane();
        ItemStack topDivPane = theme.createTopDividerPane(currentCategory.accentPane());
        ItemStack canvasItem = theme.createCanvasItem();
        ItemStack activeIndicator = theme.createIndicatorPane("&f▲ " + currentCategory.title());

        // 第 2 排（9–17）：依個人主題繪製高對比分隔線（選中頁籤下方亮起發光指示格 ▲）
        int indicatorSlot = currentCategory.tabSlot() + 9;
        for (int slot = 9; slot <= 17; slot++) {
            getInventory().setItem(slot, slot == indicatorSlot ? activeIndicator : topDivPane);
        }

        // 右側外框（26, 35, 44）
        getInventory().setItem(26, bezelPane);
        getInventory().setItem(35, bezelPane);
        getInventory().setItem(44, bezelPane);

        // 第 3–5 排完整 7×3 內畫布（19–25 上排、28–34 中排呼吸留白、37–43 下排）
        for (int slot = 19; slot <= 25; slot++) {
            getInventory().setItem(slot, canvasItem);
        }
        for (int slot = 28; slot <= 34; slot++) {
            getInventory().setItem(slot, canvasItem);
        }
        for (int slot = 37; slot <= 43; slot++) {
            getInventory().setItem(slot, canvasItem);
        }

        // 第 6 排防誤觸分隔（保護 Slot 53 紅色關閉鈕）
        getInventory().setItem(52, bezelPane);
    }


    public static String formatPackStatus(PlayerResourcePackStatusEvent.Status status) {
        if (status == null) {
            return "&7尚未套用／未知";
        }
        return switch (status) {
            case SUCCESSFULLY_LOADED -> "&a✔ 已成功載入";
            case ACCEPTED -> "&e下載中（已接受）";
            case DOWNLOADED -> "&e套用中（已下載）";
            case DECLINED -> "&c✘ 已拒絕套用";
            case FAILED_DOWNLOAD -> "&c✘ 下載失敗";
            case FAILED_RELOAD -> "&c✘ 重新載入失敗";
            case INVALID_URL -> "&c✘ 網址無效";
            case DISCARDED -> "&7已略過";
        };
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        Player player = (Player) event.getWhoClicked();
        int rawSlot = event.getRawSlot();

        // 右鍵底部任一可自訂捷徑槽位（含留空槽位）直接開啟該格選取器
        int shortcutIdx = TerminalShortcut.guiSlotToIndex(rawSlot);
        if (shortcutIdx >= 0 && event.isRightClick() && plugin.getTerminalShortcutStore() != null) {
            playClickSound(player);
            openSubMenu(player, () -> new TerminalShortcutEditorMenu(plugin, player, shortcutIdx).open());
            return;
        }

        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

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

        clickRouter.dispatch(player, action, event);
    }

    void reopenCurrentTab(Player player) {
        new MainMenu(plugin, player, currentCategory).open();
    }

    void registerButtonBridge(
            org.bukkit.configuration.ConfigurationSection itemsSection,
            String actionKey,
            int defaultSlot,
            Material defaultMaterial,
            String defaultName,
            List<String> defaultLore
    ) {
        registerButton(itemsSection, actionKey, defaultSlot, defaultMaterial, defaultName, defaultLore);
    }

    Map<Integer, String> getSlotActionsBridge() {
        return slotActions;
    }

    void executeServiceActionBridge(
            Player player,
            String cooldownKey,
            java.util.function.Supplier<CompletableFuture<ServiceResult>> supplier,
            boolean closeOnSuccess
    ) {
        executeServiceAction(player, cooldownKey, supplier, closeOnSuccess);
    }

    void executeServiceActionBridge(
            Player player,
            CompletableFuture<ServiceResult> future,
            boolean closeOnSuccess
    ) {
        executeServiceAction(player, future, closeOnSuccess);
    }

    void placeCustomIcon(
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

    static ItemStack createPlainPane(Material material, String name) {
        ItemStack pane = new ItemStack(material);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            pane.setItemMeta(meta);
        }
        return pane;
    }

    void openSubMenu(Player player, Runnable opener) {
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

    int countPlainVanillaDiamonds(Player player) {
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