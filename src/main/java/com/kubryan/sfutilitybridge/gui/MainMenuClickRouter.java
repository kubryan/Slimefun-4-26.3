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


/**
 * 主選單點擊事件路由器與各功能切換處理器（package-private）。
 */
final class MainMenuClickRouter {

    private static final long UNLINK_CONFIRM_WINDOW_MS = 3000L;
    private static final Map<UUID, Long> CONFIRM_RESEARCH_UNLINK_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> CONFIRM_DISCORD_UNLINK_UNTIL = new ConcurrentHashMap<>();

    private final MainMenu menu;
    private final SFUtilityBridge plugin;

    MainMenuClickRouter(MainMenu menu, SFUtilityBridge plugin) {
        this.menu = menu;
        this.plugin = plugin;
    }

    void dispatch(Player player, String action, InventoryClickEvent event) {
        ServiceManager services = plugin.getServiceManager();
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
            case "rtp" -> {
                RtpService rtpService = services.getRtpService();
                if (!rtpService.isEnabled()) {
                    playErrorSound(player);
                    BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
                    return;
                }
                boolean canTeleport = rtpService.getRemainingFreeUses(player) > 0
                        || rtpService.getStoredUses(player) > 0
                        || rtpService.getDiamondCost() <= 0
                        || rtpService.countAvailableDiamonds(player) >= rtpService.getDiamondCost();
                if (event.isRightClick() || !canTeleport) {
                    playClickSound(player);
                    openSubMenu(player, () -> new RtpMenu(plugin, player).open());
                } else {
                    executeServiceAction(player, "rtp", () -> rtpService.randomTeleport(player), true);
                }
            }
            case "player-info" -> {
                playClickSound(player);
                openSubMenu(player, () -> new PlayerInfoMenu(plugin, player).open());
            }
            case "honor-leaderboard" -> {
                playClickSound(player);
                openSubMenu(player, () -> new com.kubryan.sfutilitybridge.ranking.HonorLeaderboardMenu(plugin, player).open());
            }
            case "living-atlas" -> {
                var atlas = plugin.getLivingAtlasManager();
                if (atlas == null || !atlas.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e活體拓荒圖誌目前已停用。");
                    return;
                }
                playClickSound(player);
                player.closeInventory();
                atlas.handlePlayerAtlasCommand(player);
            }
            case "flux-energy" -> {
                var flux = plugin.getFluxEnergyManager();
                if (flux == null || !flux.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e通量無線電力網路目前已停用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> flux.openRemoteOverview(player));
            }
            case "quick-sort-now" -> {
                if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作背包或機器，請先回魂！");
                    return;
                }
                handleQuickSortNow(player);
            }
            case "shulker-open" -> {
                var mgr = plugin.getShulkerOpenInHandManager();
                if (mgr == null || !mgr.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e界伏盒免放置開啟目前尚未啟用。");
                    return;
                }
                playClickSound(player);
                player.closeInventory();
                mgr.tryOpenMainHandShulker(player, true);
            }
            case "jei-status" -> {
                var jei = plugin.getJeiBridgeModule();
                playClickSound(player);
                if (jei != null && jei.isEnabled()) {
                    player.sendMessage(colorizeItemText(
                            "&a[JEI 協議橋接] &7狀態：&a已啟用 &8｜ &7支援 Fabric／NeoForge JEI 26.x 與 1.21.x 原版容器「+」號一鍵擺料（免裝伴侶模組，作弊模式："
                                    + (jei.isAllowCheatMode() ? "&e限 OP" : "&7關閉") + "&8）"));
                } else {
                    player.sendMessage(colorizeItemText("&e[JEI 協議橋接] 目前尚未啟用。"));
                }
            }
            case "sign-waypoint" -> {
                var swm = plugin.getSignWaypointManager();
                if (swm == null || !swm.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e快捷路牌功能目前已停用。");
                    return;
                }
                playClickSound(player);
                player.closeInventory();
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
            case "auto-best-tool" -> handleAutoBestToolToggle(player);
            case "phantom-control" -> handlePhantomControlClick(player, event.isRightClick());
            case "anvil-penalty" -> {
                playClickSound(player);
                player.closeInventory();
                player.performCommand("rct");
            }
            case "light-vision" -> {
                var mgr = plugin.getLightBlockManager();
                if (mgr == null || !mgr.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                    return;
                }
                mgr.toggleVision(player);
                menu.open();
            }
            case "convenience-guide" -> {
                playClickSound(player);
                openSubMenu(player, () -> new ConvenienceGuideMenu(plugin, player).open());
            }
            case "mcmmo-skills" -> {
                var mgr = plugin.getMcMmoBridgeManager();
                if (mgr != null && mgr.isAvailable()) {
                    playClickSound(player);
                    openSubMenu(player, () -> mgr.openSkillMenu(player));
                }
            }
            case "fishing-codex" -> {
                var mgr = plugin.getFishingManager();
                if (mgr != null && mgr.isFeatureEnabled()) {
                    playClickSound(player);
                    openSubMenu(player, () -> mgr.openCodex(player));
                }
            }
            case "gourmet-codex" -> {
                var mgr = plugin.getGourmetCodexManager();
                if (mgr != null && mgr.isEnabled()) {
                    playClickSound(player);
                    openSubMenu(player, () -> mgr.openCodex(player));
                }
            }
            case "furniture-catalog" -> {
                var mgr = plugin.getFurnitureManager();
                if (mgr != null && mgr.isEnabled()) {
                    playClickSound(player);
                    openSubMenu(player, () -> mgr.openCatalogUI(player, com.kubryan.sfutilitybridge.furniture.FurnitureCategory.LIVING_ROOM));
                } else {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e傢俱系統目前尚未啟用（gameplay/furniture.yml）。"));
                }
            }
            case "elevator-overview" -> {
                var mgr = plugin.getElevatorManager();
                if (mgr == null || !mgr.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e平滑實體電梯系統目前尚未啟用。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> mgr.openOverviewUI(player));
            }
            case "preferences-hub" -> {
                var pm = plugin.getPlayerPreferencesManager();
                if (pm != null) {
                    playClickSound(player);
                    openSubMenu(player, () -> new com.kubryan.sfutilitybridge.preferences.PlayerPreferencesMenu(plugin, pm, player).open());
                }
            }
            case "home-tp-anim" -> {
                if (event.isRightClick()) {
                    handleHomeTpAnimToggle(player);
                } else {
                    HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
                    if (animManager == null || !animManager.isFeatureEnabled()) {
                        playErrorSound(player);
                        sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return;
                    }
                    playClickSound(player);
                    openSubMenu(player, () -> new com.kubryan.sfutilitybridge.teleport.TeleportAnimationMenu(plugin, player).open());
                }
            }
            case "right-click-harvest" -> handleRightClickHarvestClick(player, event.isRightClick());
            case "xp-bank" -> handleXpBankClick(player, event.isRightClick(), event.isShiftClick());
            case "multiblock-batch" -> handleMultiblockBatchToggle(player);
            case "slimefun-tutorial" -> {
                var tm = plugin.getTutorialManager();
                if (tm == null || !tm.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e新手教學系統目前已停用。");
                    return;
                }
                playClickSound(player);
                player.closeInventory();
                Bukkit.getScheduler().runTask(plugin, () -> tm.openTutorialHome(player));
            }
            case "material-planner" -> {
                var pm = plugin.getMaterialPlannerManager();
                if (pm == null || !pm.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e製作材料規劃器目前已停用。");
                    return;
                }
                playClickSound(player);
                if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openPlannerHomeForm(player)) {
                    return;
                }
                new com.kubryan.sfutilitybridge.planner.PlannerHomeMenu(plugin, player).open();
            }
            case "quick-backpack" -> {
                playClickSound(player);
                com.kubryan.sfutilitybridge.backpack.BackpackQuickService.quickOpen(plugin, player);
            }
            case "visual-conveyor" -> {
                var cm = plugin.getConveyorManager();
                if (cm == null || !cm.isFeatureEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e視覺輸送帶目前尚未啟用。");
                    return;
                }
                playClickSound(player);
                if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openConveyorListForm(player)) {
                    return;
                }
                new com.kubryan.sfutilitybridge.conveyor.ConveyorMenu(plugin, player, cm).open();
            }
            case "auto-restart-status" -> handleAutoRestartStatusClick(player);
            case "biome-compass" -> {
                var mgr = plugin.getBiomeCompassManager();
                if (mgr == null || !mgr.isEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e生態域指南針目前尚未啟用。");
                    return;
                }
                boolean hasCompass = false;
                for (org.bukkit.inventory.ItemStack item : player.getInventory().getContents()) {
                    if (mgr.isBiomeCompass(item)) {
                        hasCompass = true;
                        break;
                    }
                }
                if (hasCompass) {
                    playClickSound(player);
                    openSubMenu(player, () -> mgr.openMenu(player));
                } else {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText(
                            "&e[生態域指南針] 請先於黏液科技指南「&f建築與探索工具&e」分類合成專屬道具後再使用！"));
                }
            }
            case "cleanup-status" -> {
                var cleanup = plugin.getItemCleanupManager();
                if (cleanup == null || !cleanup.isEnabled()) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e內建地面清理系統目前尚未啟用。"));
                    return;
                }
                playClickSound(player);
                String state = cleanup.isPaused() ? "&e暫停中" : "&a倒數中";
                String remain = com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanup.getRemainingSeconds());
                player.sendMessage(colorizeItemText(
                        "&a[地面清理] &7狀態：" + state + " &8｜ &7距離下次清理尚餘 &e" + remain
                                + " &8（週期 " + cleanup.getIntervalSeconds() + " 秒，保護靈魂綁定／背包／界伏盒／死亡掉落物）"));
            }
            case "afk-status" -> {
                var afk = plugin.getAfkProtectionManager();
                if (afk == null || !afk.isEnabled()) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e智慧 AFK 掛機保護目前尚未啟用。"));
                    return;
                }
                playClickSound(player);
                player.sendMessage(colorizeItemText(afk.formatStatusLine(player)));
            }
            case "music-player" -> {
                var music = plugin.getMusicModule();
                if (music == null || !music.isEnabled()) {
                    playErrorSound(player);
                    player.sendMessage(colorizeItemText("&e音樂系統目前尚未啟用（gameplay/music.yml）。"));
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> music.openMenu(player));
            }
            case "ponder" -> {
                if (plugin.getMultiblockHologramManager() == null) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&ePonder 多方塊教學目前尚未啟用。");
                    return;
                }
                playClickSound(player);
                var bfm = plugin.getBedrockFormManager();
                if (bfm != null && bfm.isAvailableFor(player) && bfm.openPonderForm(player)) {
                    return;
                }
                openSubMenu(player, () -> new com.kubryan.sfutilitybridge.multiblock.PonderMenu(plugin, player).open());
            }
            case "shortcut-editor" -> {
                if (plugin.getTerminalShortcutStore() == null) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e捷徑系統尚未就緒。");
                    return;
                }
                playClickSound(player);
                openSubMenu(player, () -> new TerminalShortcutEditorMenu(plugin, player, -1).open());
            }
            case "gui-theme" -> {
                if (event.isRightClick()) {
                    playClickSound(player);
                    openSubMenu(player, () -> new GuiThemeMenu(plugin, player).open());
                } else {
                    GuiTheme next = GuiTheme.cycleFor(plugin, player);
                    playToggleSound(player, true);
                    player.sendActionBar(colorizeItemText(
                            "&d[選單主題] &7已切換為 " + next.displayName() + " &8（右鍵可開啟 5 套預覽選單）"));
                    reopenCurrentTab(player);
                }
            }
            case "smart-alert" -> {
                UUID uuid = player.getUniqueId();
                TpaRequestManager tpaMgr = plugin.getTpaRequestManager();
                int pendingTpa = (tpaMgr != null && tpaMgr.isFeatureEnabled())
                        ? tpaMgr.getPendingRequests(uuid).size() : 0;
                if (pendingTpa > 0) {
                    playClickSound(player);
                    openSubMenu(player, () -> new TeleportMenu(plugin, player).open());
                    return;
                }
                QuestManager qm = plugin.getQuestManager();
                if (qm != null && qm.isFeatureEnabled() && qm.getReadyToClaimCount(player) > 0) {
                    playClickSound(player);
                    openSubMenu(player, () -> new QuestMenu(plugin, player).open());
                    return;
                }
                DiscordBridgeManager dcMgr = plugin.getDiscordBridgeManager();
                if (dcMgr != null && dcMgr.isFeatureEnabled()
                        && dcMgr.getLinkManager() != null && dcMgr.getLinkManager().isAvailable()
                        && dcMgr.getLinkManager().getCachedByMcUuid(uuid).isEmpty()) {
                    handleDiscordLinkClick(player, false);
                }
            }
            case "squad-hub" -> {
                var sqModule = plugin.getSquadModule();
                if (sqModule == null || !sqModule.getManager().isEnabled()) {
                    playErrorSound(player);
                    sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e統一小隊系統目前尚未啟用。");
                    return;
                }
                playClickSound(player);
                if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isAvailableFor(player)) {
                    if (plugin.getBedrockFormManager().openSquadHome(player)) {
                        return;
                    }
                }
                openSubMenu(player, () -> new com.kubryan.sfutilitybridge.squad.SquadMenu(
                        plugin, player, com.kubryan.sfutilitybridge.squad.SquadMenu.Tab.HOME).open());
            }
            case "resource-pack" -> handleResourcePackClick(player, event.isRightClick());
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

    private void reopenCurrentTab(Player player) {
        menu.reopenCurrentTab(player);
    }

    private void openSubMenu(Player player, Runnable opener) {
        menu.openSubMenu(player, opener);
    }

    private int countPlainVanillaDiamonds(Player player) {
        return menu.countPlainVanillaDiamonds(player);
    }

    private void executeServiceAction(
            Player player,
            String cooldownKey,
            java.util.function.Supplier<CompletableFuture<ServiceResult>> supplier,
            boolean closeOnSuccess
    ) {
        menu.executeServiceActionBridge(player, cooldownKey, supplier, closeOnSuccess);
    }

    private void executeServiceAction(
            Player player,
            CompletableFuture<ServiceResult> future,
            boolean closeOnSuccess
    ) {
        menu.executeServiceActionBridge(player, future, closeOnSuccess);
    }

    private void playClickSound(Player player) { menu.playClickSound(player); }
    private void playSuccessSound(Player player) { menu.playSuccessSound(player); }
    private void playErrorSound(Player player) { menu.playErrorSound(player); }
    private void playToggleSound(Player player, boolean enabled) { menu.playToggleSound(player, enabled); }

    private static Component colorizeItemText(String text) {
        return BaseMenu.colorizeItemText(text);
    }

    private static void sendConfigMessage(SFUtilityBridge plugin, org.bukkit.command.CommandSender target, String path, String def) {
        BaseMenu.sendConfigMessage(plugin, target, path, def);
    }

    private static void sendConfigMessage(SFUtilityBridge plugin, org.bukkit.command.CommandSender target, String path, String def, java.util.function.UnaryOperator<String> mapper) {
        BaseMenu.sendConfigMessage(plugin, target, path, def, mapper);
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

    private void handlePhantomControlClick(Player player, boolean rightClick) {
        var mgr = plugin.getPhantomControlManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.phantom-control-disabled", "&c夜魅控制功能目前已停用。");
            return;
        }
        if (rightClick) {
            playClickSound(player);
            player.closeInventory();
            player.performCommand("pt info");
            return;
        }
        boolean allowSpawn = mgr.togglePhantomSpawn(player);
        playToggleSound(player, allowSpawn);
        sendConfigMessage(plugin, player,
                allowSpawn ? "messages.phantom-spawn-enabled" : "messages.phantom-spawn-disabled",
                allowSpawn ? "&a已開啟個人夜魅生成。" : "&e已關閉個人夜魅生成，夜魅將不會再因你未睡覺而生成！");
        reopenCurrentTab(player);
    }

    private void handleAutoBestToolToggle(Player player) {
        var mgr = plugin.getAutoBestToolManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.auto-best-tool-disabled", "&c自動切換效率最高工具功能目前已停用。");
            return;
        }
        boolean next = mgr.toggle(player);
        playToggleSound(player, next);
        sendConfigMessage(plugin, player,
                next ? "messages.auto-best-tool-enabled" : "messages.auto-best-tool-off",
                next ? "&a已開啟「自動切換效率最高工具」！（可隨時輸入 /bt 切換）" : "&e已關閉「自動切換效率最高工具」。");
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

    private void handleHomeTpAnimToggle(Player player) {
        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager == null || !animManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = animManager.toggleAnimationFor(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.home-teleport-anim-enabled" : "messages.home-teleport-anim-disabled",
                nowEnabled
                        ? "&a已開啟無縫傳送鏡頭動畫。"
                        : "&e已關閉無縫傳送鏡頭動畫（將改用一般傳送）。"
        );
        reopenCurrentTab(player);
    }

    private void handleRightClickHarvestClick(Player player, boolean rightClick) {
        RightClickHarvestManager harvestManager = plugin.getRightClickHarvestManager();
        if (harvestManager == null || !harvestManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        if (rightClick) {
            boolean nowSkip = harvestManager.toggleSkipSeeds(player);
            playToggleSound(player, nowSkip);
            sendConfigMessage(
                    plugin,
                    player,
                    nowSkip ? "messages.right-click-harvest-skip-seeds-enabled" : "messages.right-click-harvest-skip-seeds-disabled",
                    nowSkip
                            ? "&a已開啟「收穫不掉種子」（右鍵收割時將自動過濾多餘種子）。"
                            : "&e已關閉「收穫不掉種子」（右鍵收割將恢復正常掉落種子）。"
            );
            reopenCurrentTab(player);
            return;
        }
        boolean nowEnabled = harvestManager.toggleHarvest(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.right-click-harvest-enabled" : "messages.right-click-harvest-disabled",
                nowEnabled
                        ? "&a已開啟農作物右鍵收割與自動補種。"
                        : "&e已關閉農作物右鍵收割。"
        );
        reopenCurrentTab(player);
    }

    private void handleXpBankClick(Player player, boolean rightClick, boolean shiftClick) {
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.soul-action-blocked", "&e靈魂出竅期間無法操作經驗銀行，請先回魂！");
            return;
        }
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        if (rightClick) {
            if (shiftClick) {
                xpBank.withdrawAll(player);
            } else {
                xpBank.withdrawLevels(player, 10);
            }
        } else {
            if (shiftClick) {
                xpBank.depositAll(player);
            } else {
                xpBank.depositLevels(player, 10);
            }
        }
        reopenCurrentTab(player);
    }

    private void handleMultiblockBatchToggle(Player player) {
        MultiblockBatchListener batchListener = plugin.getMultiblockBatchListener();
        if (batchListener == null || !batchListener.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        boolean nowEnabled = batchListener.toggleBatch(player);
        playToggleSound(player, nowEnabled);
        sendConfigMessage(
                plugin,
                player,
                nowEnabled ? "messages.multiblock-batch-enabled" : "messages.multiblock-batch-disabled",
                nowEnabled
                        ? "&a已開啟黏液科技多方塊蹲下右鍵批次合成。"
                        : "&e已關閉黏液科技多方塊批次合成。"
        );
        reopenCurrentTab(player);
    }

    private void handleAutoRestartStatusClick(Player player) {
        AutoRestartManager restartManager = plugin.getAutoRestartManager();
        if (restartManager == null || !restartManager.isFeatureEnabled()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        playClickSound(player);
        String uptime = AutoRestartManager.formatDuration(restartManager.getUptimeSeconds());
        if (restartManager.isScheduled()) {
            String remain = AutoRestartManager.formatDuration(restartManager.getRemainingSeconds());
            player.sendMessage(colorizeItemText("&6&l[定時重啟] &7已運行 &f" + uptime + " &8｜ &7距離下次重啟尚餘 &e" + remain));
        } else {
            player.sendMessage(colorizeItemText("&6&l[定時重啟] &7已運行 &f" + uptime + " &8｜ &7目前無進行中的自動重啟排程。"));
        }
        reopenCurrentTab(player);
    }

    private void handleResourcePackClick(Player player, boolean rightClick) {
        ResourcePackManager packManager = plugin.getResourcePackManager();
        if (packManager == null || !packManager.isFeatureEnabled() || !packManager.isConfigured()) {
            playErrorSound(player);
            sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e附加材質包功能目前尚未啟用或未設定下載網址。");
            return;
        }
        if (InputValidator.isBedrockPlayer(player)) {
            playClickSound(player);
            player.sendMessage(colorizeItemText("&d[材質包] &7基岩版材質包由 Geyser 自動發送，無需手動套用 Java 版附加材質包。"));
            return;
        }
        if (rightClick) {
            boolean ok = packManager.removePack(player);
            if (ok) {
                playSuccessSound(player);
                player.sendMessage(colorizeItemText("&a[材質包] 已卸載附加材質包（保留黏液科技主材質包）。"));
            } else {
                playErrorSound(player);
                player.sendMessage(colorizeItemText("&c[材質包] 卸載附加材質包失敗，請稍後再試。"));
            }
            reopenCurrentTab(player);
        } else {
            boolean ok = packManager.sendPack(player);
            if (ok) {
                playSuccessSound(player);
                player.closeInventory();
                player.sendMessage(colorizeItemText("&a[材質包] 已重新推送附加材質包，請在客戶端確認套用。"));
            } else {
                playErrorSound(player);
                player.sendMessage(colorizeItemText("&c[材質包] 推送附加材質包失敗，請聯繫管理員確認設定。"));
            }
        }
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
                long now = System.currentTimeMillis();
                Long until = CONFIRM_RESEARCH_UNLINK_UNTIL.get(player.getUniqueId());
                if (until == null || now > until) {
                    CONFIRM_RESEARCH_UNLINK_UNTIL.put(player.getUniqueId(), now + UNLINK_CONFIRM_WINDOW_MS);
                    playClickSound(player);
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&c⚠ 確定要解除跨帳號研究與背包綁定？請於 &e3 秒內&c再次「右鍵」確認解除。"
                    ));
                    return;
                }
                CONFIRM_RESEARCH_UNLINK_UNTIL.remove(player.getUniqueId());
                syncManager.unlinkAccount(player);
                reopenCurrentTab(player);
            } else {
                CONFIRM_RESEARCH_UNLINK_UNTIL.remove(player.getUniqueId());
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
                long now = System.currentTimeMillis();
                Long until = CONFIRM_DISCORD_UNLINK_UNTIL.get(player.getUniqueId());
                if (until == null || now > until) {
                    CONFIRM_DISCORD_UNLINK_UNTIL.put(player.getUniqueId(), now + UNLINK_CONFIRM_WINDOW_MS);
                    playClickSound(player);
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&c⚠ 確定要解除與 Discord 帳號 &b" + rec.discordName() + " &c的綁定？請於 &e3 秒內&c再次「右鍵」確認解除。"
                    ));
                    return;
                }
                CONFIRM_DISCORD_UNLINK_UNTIL.remove(player.getUniqueId());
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

}