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
        TELEPORT(2, Material.ENDER_PEARL, "&b&l傳送與導航", "家園、TPA、公開地標、返回、RTP、路徑點與動畫"),
        SURVIVAL(3, Material.IRON_PICKAXE, "&a&l生存與背包", "砍樹、挖礦、補貨、收割、整理、雜物、防護與領地"),
        SLIMEFUN(4, Material.SLIME_BALL, "&d&l黏液科技", "指南書、研究助手、經驗銀行與多方塊批次合成"),
        EXPLORATION(5, Material.FILLED_MAP, "&3&l探索與資訊", "任務書、計分板、準心 HUD、玩家資訊、靈魂與重啟"),
        ACCOUNT(6, Material.ENDER_EYE, "&5&l帳號與跨平台", "研究同步、跨帳號背包、Discord 綁定與附加材質包");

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
    private final MainMenuCategoryRenderer categoryRenderer;
    private final MainMenuClickRouter clickRouter;

    public MainMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, LAST_CATEGORY.getOrDefault(viewer.getUniqueId(), Category.TELEPORT));
    }

    public MainMenu(SFUtilityBridge plugin, Player viewer, Category category) {
        super(plugin, viewer, MENU_PATH, "&8&lSFUtilityBridge &7| &f主選單", 54);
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

        // 1. 頂部 5 大分類頁籤與指示分隔線
        setupCategoryTabs();
        setupSeparatorRows();

        // 2. 依目前頁籤顯示對應功能按鈕
        switch (currentCategory) {
            case TELEPORT -> categoryRenderer.setupTeleportTab(services);
            case SURVIVAL -> categoryRenderer.setupSurvivalTab();
            case SLIMEFUN -> categoryRenderer.setupSlimefunTab();
            case EXPLORATION -> categoryRenderer.setupExplorationTab(services);
            case ACCOUNT -> categoryRenderer.setupAccountTab();
        }

        // 3. 底部固定常用捷徑列
        categoryRenderer.setupBottomShortcuts(services);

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
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();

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