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
 * Slimefun 經驗銀行、聯動倉儲、研究同步、Discord 綁定與儲物搜尋原生表單。
 */
final class BedrockSlimefunSyncForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockSlimefunSyncForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openResearchSearchForm(
            Player player,
            String currentQuery,
            Consumer<String> onSearch,
            Runnable onCancel
    ) {
        if (!support.isAvailableFor(player)) {
            return false;
        }

        return support.sendCustomInputForm(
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

    void openXpBankForm(Player player) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled()) {
            support.playErrorSound(player);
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
        support.sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §e隨身經驗銀行",
                content,
                buttons,
                clicked -> {
                    if (clicked >= 0 && clicked <= 3
                            && plugin.getSoulProjectionManager() != null
                            && plugin.getSoulProjectionManager().isProjecting(player)) {
                        support.playErrorSound(player);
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
                            support.playClickSound(player);
                            manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN);
                        }
                    }
                },
                () -> manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN)
        );
    }

    boolean openXpBankForm(Player player, Runnable onReturn) {
        XpBankManager xpBank = plugin.getXpBankManager();
        if (xpBank == null || !xpBank.isFeatureEnabled() || !support.isAvailableFor(player)) {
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

        return support.sendSimpleForm(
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
                            support.playClickSound(player);
                            returnAction.run();
                        }
                    }
                },
                returnAction
        );
    }

    boolean openLinkedInventoryForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }

        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        LinkedInventoryManager invManager = plugin.getLinkedInventoryManager();
        if (syncManager == null || invManager == null || !invManager.isFeatureEnabled()) {
            support.playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkOpt = syncManager.getLinkedAccount(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        String content;

        if (linkOpt.isPresent()) {
            UUID partnerUuid = linkOpt.get().partnerUuid();
            String partnerName = BedrockFormSupport.toBedrockSafeText(syncManager.getPartnerName(player.getUniqueId()));
            boolean online = Bukkit.getPlayer(partnerUuid) != null;
            content = "§7目前綁定帳號：§f" + partnerName
                    + "\n§7對象狀態：" + (online ? "§a● 在線（即時同步）" : "§6● 離線（快取同步）")
                    + "\n§8（與跨平台科技研究同步共用此綁定關係）";

            buttons.add("§2§l[開啟] 開啟 " + partnerName + " 的背包§r\n§8點擊直接開啟 54 格互通背包");
            actions.add(() -> {
                support.playClickSound(player);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        invManager.openPartnerInventory(player);
                    }
                }, 2L);
            });

            buttons.add("§c§l[解除] 解除雙向綁定§r\n§8將同時解除科技研究同步與跨帳號背包");
            actions.add(() -> {
                support.playClickSound(player);
                support.openConfirmDeleteModal(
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
                support.playSuccessSound(player);
                String code = syncManager.generatePairingCode(player);
                LinkedInventoryManager.sendMsg(player, "&a[帳號綁定] &7你的 6 位數配對碼為：&e&l" + code + " &7（3 分鐘內有效）");
                openLinkedInventoryForm(player);
            });

            buttons.add("§b§l[輸入] 輸入配對碼進行綁定§r\n§8輸入另一個帳號產生的 6 位數代碼");
            actions.add(() -> {
                support.playClickSound(player);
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
            support.playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return support.sendSimpleForm(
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

    boolean openDiscordLinkForm(Player player) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord == null || !discord.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        DiscordLinkManager linkManager = discord.getLinkManager();
        if (linkManager == null || !linkManager.isAvailable()) {
            support.playErrorSound(player);
            BaseMenu.sendConfigMessage(plugin, player, "messages.discord-link-unavailable",
                    "&eDiscord 帳號綁定目前無法使用（請確認資料庫與帳號綁定已啟用）。");
            return true;
        }

        Optional<DiscordLinkRepository.DiscordLinkRecord> linkedOpt = linkManager.getCachedByMcUuid(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            DiscordLinkRepository.DiscordLinkRecord rec = linkedOpt.get();
            String safeDc = BedrockFormSupport.toBedrockSafeText(rec.discordName());
            List<String> buttons = List.of(
                    "§c§l[解除] 解除與 " + safeDc + " 的綁定§r\n§8解除後 Discord 發言將不再顯示你的 MC 名稱",
                    "§7返回主選單"
            );
            return support.sendSimpleForm(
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
                                            support.playSuccessSound(player);
                                            BaseMenu.sendConfigMessage(
                                                    plugin,
                                                    player,
                                                    "messages.discord-unlink-success",
                                                    "&e已解除與 Discord 帳號 &b%discord% &e的綁定。",
                                                    text -> text.replace("%discord%", rec.discordName())
                                            );
                                        } else {
                                            support.playErrorSound(player);
                                        }
                                        openDiscordLinkForm(player);
                                    })
                            );
                        } else {
                            support.playClickSound(player);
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
        return support.sendSimpleForm(
                player,
                "§8§lDiscord 帳號綁定 §7| §7未綁定",
                "§7完成綁定後，你在 Discord 頻道發言時，\n§7遊戲內聊天欄會直接顯示你的 Minecraft 名稱。",
                buttons,
                clickedIndex -> {
                    if (clickedIndex == 0) {
                        String code = linkManager.generateCodeFor(player);
                        int expireSec = linkManager.getCodeExpireSeconds();
                        support.playSuccessSound(player);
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
                        support.playClickSound(player);
                        new MainMenu(plugin, player).open();
                    }
                },
                () -> new MainMenu(plugin, player).open()
        );
    }

    boolean openResearchSyncForm(Player player) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            ResearchSyncManager.LinkedAccount linked = linkedOpt.get();
            String safePartner = BedrockFormSupport.toBedrockSafeText(linked.partnerName());
            List<String> buttons = List.of(
                    "§a§l[同步] 立即雙向同步科技§r\n§8將雙方已解鎖的黏液科技研究取聯集同步",
                    "§c§l[解除] 解除與 " + safePartner + " 的綁定§r\n§8解除後不再自動同步新解鎖的研究",
                    "§7返回主選單"
            );
            return support.sendSimpleForm(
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
                                support.playClickSound(player);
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
        return support.sendSimpleForm(
                player,
                "§8§l科技研究同步 §7| §7未綁定",
                "§7可將你的 §fJava 版 §7與 §b基岩版 §7帳號永久配對，\n§7配對後兩邊已解鎖的黏液科技研究將§a自動雙向同步§7。",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> {
                            String code = syncManager.generatePairingCode(player);
                            support.playSuccessSound(player);
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.research-sync-code-generated",
                                    "&a已產生帳號配對碼：&e&l%code% &7（3 分鐘內有效）\n&7請登入你的另一個（Java 或基岩版）帳號，開啟主選單「科技研究同步」輸入此配對碼即可完成雙向綁定。",
                                    text -> text.replace("%code%", code)
                            );
                        }
                        case 1 -> {
                            support.playClickSound(player);
                            syncManager.promptCodeInput(player);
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

    boolean openResearchSyncCodeInputForm(
            Player player,
            java.util.function.Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        return support.sendCustomInputForm(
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

    boolean openStorageSearchInputForm(
            Player player,
            String currentQuery,
            java.util.function.Consumer<String> onSubmit,
            Runnable onCancel
    ) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        String def = currentQuery == null ? "" : currentQuery;
        return support.sendCustomInputForm(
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
}