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
 * 傳送總覽、家園、地標、TPA 與多主題傳送動畫原生表單。
 */
final class BedrockTeleportForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockTeleportForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openTeleportForm(Player player) {
        if (!support.isTeleportMenuFormsEnabled() || !support.isAvailableFor(player)) {
            return false;
        }

        TeleportService teleportService = plugin.getServiceManager().getTeleportService();
        if (!teleportService.isEnabled()) {
            support.playErrorSound(player);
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
            buttons.add("§6§l[待回應] " + BedrockFormSupport.toBedrockSafeText(req.requesterName()) + " §e(" + tag + ")§r\n§8剩餘 " + remain + " 秒 · 點擊接受或拒絕");
            actions.add(() -> {
                support.playClickSound(player);
                openPendingTpaActionForm(player, req);
            });
        }

        // 2. 手動輸入玩家名稱
        buttons.add("§a§l[輸入] 手動輸入玩家名稱§r\n§8輸入玩家 ID 發送 TPA 或 TPAHere");
        actions.add(() -> {
            support.playClickSound(player);
            openManualTpaCustomForm(player);
        });

        // 3. 線上玩家列表
        for (Player target : candidates) {
            UUID targetUuid = target.getUniqueId();
            String targetName = target.getName();
            String platform = teleportService.isBedrockPlayer(target) ? "§b[基岩]" : "§a[Java]";
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true));
            buttons.add("§f§l" + targetName + " " + platform + "§r\n§8所在世界：" + worldDisplay + " · 點擊選擇傳送方式");
            actions.add(() -> {
                support.playClickSound(player);
                Player onlineTarget = Bukkit.getPlayer(targetUuid);
                if (onlineTarget == null || !onlineTarget.isOnline()) {
                    support.playErrorSound(player);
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
            support.playClickSound(player);
            openTeleportForm(player);
        });

        buttons.add("§7返回主選單");
        actions.add(() -> {
            support.playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        String content = pending.isEmpty()
                ? "§7目前線上共有 §b" + candidates.size() + " §7位其他玩家，請選擇要傳送的對象："
                : "§6你目前有 §e" + pending.size() + " §6筆待回應的傳送請求（已置頂顯示）：";

        return support.sendSimpleForm(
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
                ? BedrockFormSupport.toBedrockSafeText(tpaManager.formatLocationContext(requester, player))
                : "§8位置未知";
        String typeDesc = req.teleportHere()
                ? "§d邀請你傳送至對方身邊 (TPAHere)"
                : "§b請求傳送至你身邊 (TPA)";

        List<String> buttons = List.of(
                "§2§l[接受] 接受此傳送請求",
                "§c§l[拒絕] 拒絕此傳送請求",
                "§7返回傳送選單"
        );

        support.sendSimpleForm(
                player,
                "§8§l回應傳送請求 §7| §e" + BedrockFormSupport.toBedrockSafeText(req.requesterName()),
                "§7發起玩家：§f" + BedrockFormSupport.toBedrockSafeText(req.requesterName())
                        + "\n§7請求類型：" + typeDesc
                        + "\n§7對方位置：" + locationInfo,
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> support.executeServiceAction(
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
                        case 1 -> support.executeServiceAction(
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
                            support.playClickSound(player);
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
        String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true));

        List<String> buttons = List.of(
                "§b§l[TPA] 傳送至對方身邊§r\n§8請求傳送到 " + targetName + " 的位置",
                "§d§l[TPAHere] 邀請對方傳送過來§r\n§8邀請 " + targetName + " 傳送到你的位置",
                "§7返回傳送選單"
        );

        support.sendSimpleForm(
                player,
                "§8§l發送傳送請求 §7| §f" + targetName,
                "§7目標玩家：§f" + targetName + "\n§7所在世界：§f" + worldDisplay,
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> support.executeServiceAction(
                                player,
                                "tpa-send",
                                () -> teleportService.sendTpa(player, targetName)
                        );
                        case 1 -> support.executeServiceAction(
                                player,
                                "tpa-send",
                                () -> teleportService.sendTpaHere(player, targetName)
                        );
                        default -> {
                            support.playClickSound(player);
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
            Object builder = support.newCustomFormBuilder("");
            builder = support.newCustomFormBuilder("§8§l手動發送傳送請求");
            support.addCustomInput(builder, "§f請輸入目標玩家名稱：", "例如：Steve 或 .BedrockName", "");
            boolean hasToggle = (support.hasCustomToggleSupport());
            if (hasToggle) {
                support.addCustomToggle(builder, "§d邀請對方傳送至你身邊 (TPAHere)", false);
            }

            Consumer<Object> validHandler = response -> {
                try {
                    String rawName = support.readCustomInput(response, 0);
                    boolean teleportHere = hasToggle && support.readCustomToggle(response, 1);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        String trimmed = (rawName == null) ? "" : rawName.trim();
                        if (trimmed.isEmpty()) {
                            support.playErrorSound(player);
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
                            support.executeServiceAction(
                                    player,
                                    "tpa-send",
                                    () -> teleportService.sendTpaHere(player, trimmed)
                            );
                        } else {
                            support.executeServiceAction(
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
            Runnable closeHandler = () -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    openTeleportForm(player);
                }
            });
            support.sendCustomForm(player, builder, validHandler, closeHandler);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "發送手動 TPA CustomForm 失敗", t);
            openTeleportForm(player);
        }
    }

    boolean openHomeForm(Player player) {
        return openHomeForm(player, "", HomeMenu.SortMode.NAME);
    }

    boolean openHomeForm(Player player, String searchQuery, HomeMenu.SortMode sortMode) {
        if (!support.isHomeFormsEnabled() || !support.isAvailableFor(player)) {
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
            content = "§e找不到符合「§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§e」的家園 §8(共 " + allHomes.size() + " 個)\n§7點擊下方搜尋按鈕可重新輸入或清除篩選：";
        } else if (hasFilter) {
            content = "§7篩選「§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§7」：顯示 §a" + homes.size() + " §7/ §f" + allHomes.size()
                    + " §7個家園\n§7排序方式：§6" + safeSort.getLabel();
        } else {
            content = "§7目前共有 §a" + homes.size() + " §7個家園（點擊家園可傳送或刪除）\n§7排序方式：§6" + safeSort.getLabel();
        }

        List<String> buttons = new ArrayList<>(homes.size() + 4);
        List<Runnable> actions = new ArrayList<>(homes.size() + 4);

        buttons.add("§a§l[新增] 設定新家園§r\n§8將目前腳下位置設為家園");
        actions.add(() -> {
            support.playClickSound(player);
            openSetHomeCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l[搜尋] 搜尋家園 §7[§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§7]§r\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l[搜尋] 搜尋家園§r\n§8依家園名稱或世界名稱篩選");
        actions.add(() -> {
            support.playClickSound(player);
            openHomeSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l[排序] 排序方式：§f" + safeSort.getLabel() + "§r\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            support.playClickSound(player);
            openHomeForm(player, safeQuery, safeSort.next());
        });

        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (animManager != null && animManager.isFeatureEnabled()) {
            boolean animOn = animManager.isAnimationEnabledFor(player);
            buttons.add("§3§l[動畫] 歸航鏡頭動畫：" + (animOn ? "§a已開啟" : "§7已關閉")
                    + "§r\n§8" + (animOn ? "點擊關閉（改回直接傳送）" : "點擊開啟（3 秒歸航協議與升降鏡頭）"));
            actions.add(() -> {
                boolean next = animManager.toggleAnimationFor(player);
                support.playToggleSound(player, next);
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
            String safeHomeName = BedrockFormSupport.toBedrockSafeText((rawHomeName == null || rawHomeName.isBlank()) ? "未命名家園" : rawHomeName);
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, home.worldName(), home.validWorld()));
            buttons.add("§2§l[家園] §f§l" + safeHomeName + "§r\n§7" + worldDisplay + " §8(" + home.formatCoords() + ")");
            actions.add(() -> {
                support.playClickSound(player);
                openHomeActionForm(player, rawHomeName, safeQuery, safeSort);
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            support.playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return support.sendSimpleForm(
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
        support.sendCustomInputForm(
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

    private void openHomeActionForm(Player player, String homeName, String searchQuery, HomeMenu.SortMode sortMode) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        String safeHomeName = BedrockFormSupport.toBedrockSafeText((homeName == null || homeName.isBlank()) ? "未命名家園" : homeName);
        List<String> buttons = List.of(
                "§2§l[傳送] 立即傳送至此家園",
                "§e§l[改名] 重新命名此家園",
                "§b§l[圖示] 更換家園圖示",
                "§6§l[位置] 更新為目前腳下位置",
                "§c§l[刪除] 刪除此家園",
                "§7返回家園清單"
        );

        support.sendSimpleForm(
                player,
                "§8§l家園操作 §7| §a" + safeHomeName,
                "§7請選擇要對家園 §f§l" + safeHomeName + " §r§7執行的動作：",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> support.executeServiceAction(
                                player,
                                "home-teleport",
                                () -> homeService.teleportHome(player, homeName)
                        );
                        case 1 -> {
                            support.playClickSound(player);
                            openRenameHomeCustomForm(player, homeName, searchQuery, sortMode);
                        }
                        case 2 -> {
                            support.playClickSound(player);
                            openHomeIconPickerForm(player, homeName, searchQuery, sortMode);
                        }
                        case 3 -> {
                            support.playClickSound(player);
                            openHomeRelocateConfirmForm(player, homeName, searchQuery, sortMode);
                        }
                        case 4 -> {
                            support.playClickSound(player);
                            support.openConfirmDeleteModal(
                                    player,
                                    "家園",
                                    safeHomeName,
                                    () -> support.executeServiceAction(
                                            player,
                                            null,
                                            () -> homeService.deleteHome(player, homeName),
                                            () -> openHomeForm(player, searchQuery, sortMode)
                                    ),
                                    () -> openHomeActionForm(player, homeName, searchQuery, sortMode)
                            );
                        }
                        default -> {
                            support.playClickSound(player);
                            openHomeForm(player, searchQuery, sortMode);
                        }
                    }
                },
                () -> openHomeForm(player, searchQuery, sortMode)
        );
    }

    private void openHomeIconPickerForm(Player player, String homeName, String searchQuery, HomeMenu.SortMode sortMode) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        List<String> labels = new ArrayList<>();
        List<Material> mats = new ArrayList<>();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!hand.getType().isAir() && hand.getType().isItem()) {
            labels.add("§e§l[主手] 使用目前主手物品 (" + hand.getType().name() + ")");
            mats.add(hand.getType());
        }
        labels.add("§f§l[預設] 恢復預設床鋪圖示");
        mats.add(null);
        for (var preset : com.kubryan.sfutilitybridge.gui.HomeIconPickerMenu.PRESET_ICONS) {
            labels.add("§a" + preset.label());
            mats.add(preset.material());
        }
        support.sendSimpleForm(
                player,
                "§b§l更換家園圖示 §7| §f" + BedrockFormSupport.toBedrockSafeText(homeName),
                "§7請選擇要套用的圖示：",
                labels,
                idx -> {
                    if (idx != null && idx >= 0 && idx < mats.size()) {
                        Material chosen = mats.get(idx);
                        support.executeServiceAction(
                                player,
                                null,
                                () -> homeService.setHomeIcon(player, homeName, chosen),
                                () -> openHomeForm(player, searchQuery, sortMode)
                        );
                    }
                },
                () -> openHomeActionForm(player, homeName, searchQuery, sortMode)
        );
    }

    private void openHomeRelocateConfirmForm(Player player, String homeName, String searchQuery, HomeMenu.SortMode sortMode) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        HomeService.HomeEntry oldEntry = homeService.getHomeEntries(player).stream()
                .filter(e -> e.name().equalsIgnoreCase(homeName))
                .findFirst()
                .orElse(new HomeService.HomeEntry(homeName, "unknown", 0, 0, 0, false));
        Location cur = player.getLocation();
        String content = "§7家園：§f" + BedrockFormSupport.toBedrockSafeText(homeName)
                + "\n§7舊位置：§c" + oldEntry.worldName() + " (" + oldEntry.formatCoords() + ")"
                + "\n§7新位置：§a" + cur.getWorld().getName() + " (" + cur.getBlockX() + ", " + cur.getBlockY() + ", " + cur.getBlockZ() + ")"
                + "\n\n§8更新後保留名稱與自訂圖示。";
        support.sendSimpleForm(
                player,
                "§6§l確認更新家園位置",
                content,
                List.of("§a§l✔ 確認更新至目前腳下位置", "§c§l✖ 取消返回"),
                idx -> {
                    if (idx != null && idx == 0) {
                        support.executeServiceAction(
                                player,
                                null,
                                () -> homeService.relocateHome(player, homeName),
                                () -> openHomeForm(player, searchQuery, sortMode)
                        );
                    } else {
                        openHomeActionForm(player, homeName, searchQuery, sortMode);
                    }
                },
                () -> openHomeActionForm(player, homeName, searchQuery, sortMode)
        );
    }

    private void openRenameHomeCustomForm(
            Player player,
            String oldHomeName,
            String searchQuery,
            HomeMenu.SortMode sortMode
    ) {
        HomeService homeService = plugin.getServiceManager().getHomeService();
        String safeOld = BedrockFormSupport.toBedrockSafeText(oldHomeName);
        support.sendCustomInputForm(
                player,
                "§8§l重新命名家園",
                "§f請輸入家園「§e" + safeOld + "§f」的新名稱 §7（限 1~16 字元，支援中英文）",
                "例如：主家、礦場、base",
                safeOld,
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidHomeName(trimmed)) {
                        support.playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openHomeForm(player, searchQuery, sortMode);
                        return;
                    }
                    support.executeServiceAction(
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
            support.playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        support.sendCustomInputForm(
                player,
                "§8§l設定新家園",
                "§f請輸入家園名稱 §7（限 1~16 字元，支援中英文、數字、_ 與 -）",
                "例如：base、礦場、home1",
                "",
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidHomeName(trimmed)) {
                        support.playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.home-input-invalid",
                                "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openHomeForm(player, searchQuery, sortMode);
                        return;
                    }
                    support.executeServiceAction(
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

    boolean openWarpForm(Player player) {
        return openWarpForm(player, "", WarpMenu.SortMode.NAME);
    }

    boolean openWarpForm(Player player, String searchQuery, WarpMenu.SortMode sortMode) {
        if (!support.isWarpFormsEnabled() || !support.isAvailableFor(player)) {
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
            content = quotaLine + "\n§e找不到符合「§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§e」的地標 §8(共 " + allEntries.size() + " 個)";
        } else if (hasFilter) {
            content = quotaLine + "\n§7篩選「§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§7」：顯示 §e" + entries.size() + " §7/ §f" + allEntries.size()
                    + " §7個地標（§6" + safeSort.getLabel() + "§7）";
        } else {
            content = quotaLine + "\n§7目前共有 §e" + entries.size() + " §7個可用地標（§6" + safeSort.getLabel() + "§7）：";
        }

        List<String> buttons = new ArrayList<>(entries.size() + 4);
        List<Runnable> actions = new ArrayList<>(entries.size() + 4);

        buttons.add("§a§l[新增] 創建新地標§r\n§8將目前腳下位置設為公開地標");
        actions.add(() -> {
            support.playClickSound(player);
            openCreateWarpCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l[搜尋] 搜尋地標 §7[§f" + BedrockFormSupport.toBedrockSafeText(safeQuery) + "§7]§r\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l[搜尋] 搜尋地標§r\n§8依地標名稱、創建者或世界篩選");
        actions.add(() -> {
            support.playClickSound(player);
            openWarpSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l[排序] 排序方式：§f" + safeSort.getLabel() + "§r\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            support.playClickSound(player);
            openWarpForm(player, safeQuery, safeSort.next());
        });

        for (WarpService.WarpEntry entry : entries) {
            String badge = entry.canDelete() ? "§e[我的]" : "§b[地標]";
            String safeWarpName = BedrockFormSupport.toBedrockSafeText((entry.name() == null || entry.name().isBlank()) ? "未命名地標" : entry.name());
            String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()));
            buttons.add(badge + " §f§l" + safeWarpName + "§r\n§7" + BedrockFormSupport.toBedrockSafeText(entry.ownerName()) + " · " + worldDisplay + " §8(" + entry.formatCoords() + ")");
            actions.add(() -> {
                support.playClickSound(player);
                if (entry.canDelete()) {
                    openWarpActionForm(player, entry, safeQuery, safeSort);
                } else {
                    support.executeServiceAction(
                            player,
                            "warp-teleport",
                            () -> warpService.teleportWarp(player, entry.name())
                    );
                }
            });
        }

        buttons.add("§7返回主選單");
        actions.add(() -> {
            support.playClickSound(player);
            new MainMenu(plugin, player).open();
        });

        return support.sendSimpleForm(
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
        support.sendCustomInputForm(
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
        String safeWarpName = BedrockFormSupport.toBedrockSafeText((entry.name() == null || entry.name().isBlank()) ? "未命名地標" : entry.name());
        String worldDisplay = BedrockFormSupport.toBedrockSafeText(BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()));
        List<String> buttons = List.of(
                "§2§l[傳送] 傳送至此地標",
                "§b§l[圖示] 更換地標圖示",
                "§6§l[重設] 重新記錄腳下位置",
                "§c§l[刪除] 刪除此地標",
                "§7返回地標清單"
        );

        support.sendSimpleForm(
                player,
                "§8§l地標操作 §7| §e" + safeWarpName,
                "§7地標名稱：§f§l" + safeWarpName
                        + "\n§7創建者：§f" + BedrockFormSupport.toBedrockSafeText(entry.ownerName())
                        + "\n§7所在位置：§f" + worldDisplay + " §7(" + entry.formatCoords() + ")",
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> support.executeServiceAction(
                                player,
                                "warp-teleport",
                                () -> warpService.teleportWarp(player, entry.name())
                        );
                        case 1 -> support.openIconPickerForm(
                                player,
                                safeWarpName,
                                mat -> support.executeServiceAction(
                                        player,
                                        null,
                                        () -> warpService.setWarpIcon(player, entry.name(), mat),
                                        () -> openWarpForm(player, searchQuery, sortMode)
                                ),
                                () -> openWarpActionForm(player, entry, searchQuery, sortMode)
                        );
                        case 2 -> support.sendModalForm(
                                player,
                                "§6確認重設地標位置",
                                "將地標「" + safeWarpName + "」更新為目前腳下位置嗎？\n原本位置：" + worldDisplay + " (" + entry.formatCoords() + ")",
                                "§a確認更新",
                                "§7取消",
                                ok -> {
                                    if (Boolean.TRUE.equals(ok)) {
                                        support.executeServiceAction(
                                                player,
                                                null,
                                                () -> warpService.relocateWarp(player, entry.name()),
                                                () -> openWarpForm(player, searchQuery, sortMode)
                                        );
                                    } else {
                                        openWarpActionForm(player, entry, searchQuery, sortMode);
                                    }
                                },
                                () -> openWarpActionForm(player, entry, searchQuery, sortMode)
                        );
                        case 3 -> {
                            support.playClickSound(player);
                            support.openConfirmDeleteModal(
                                    player,
                                    "公開地標",
                                    safeWarpName,
                                    () -> support.executeServiceAction(
                                            player,
                                            null,
                                            () -> warpService.deleteWarp(player, entry.name()),
                                            () -> openWarpForm(player, searchQuery, sortMode)
                                    ),
                                    () -> openWarpActionForm(player, entry, searchQuery, sortMode)
                            );
                        }
                        default -> {
                            support.playClickSound(player);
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
            support.playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return;
        }

        support.sendCustomInputForm(
                player,
                "§8§l創建新地標",
                "§f請輸入地標名稱 §7（限 1~16 字元，支援中英文、數字、_ 與 -）",
                "例如：spawn、shop、交易所",
                "",
                input -> {
                    String trimmed = (input == null) ? "" : input.trim();
                    if (!InputValidator.isValidWarpName(trimmed)) {
                        support.playErrorSound(player);
                        BaseMenu.sendConfigMessage(
                                plugin,
                                player,
                                "messages.warp-input-invalid",
                                "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                        );
                        openWarpForm(player, searchQuery, sortMode);
                        return;
                    }
                    support.executeServiceAction(
                            player,
                            null,
                            () -> warpService.createWarp(player, trimmed),
                            () -> openWarpForm(player, searchQuery, sortMode)
                    );
                },
                () -> openWarpForm(player, searchQuery, sortMode)
        );
    }

    boolean openTpaRequestForm(Player target, TpaRequestManager.PendingTpaRequest request) {
        if (!support.isTpaPopupEnabled() || !support.isAvailableFor(target) || request == null) {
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
                ? BedrockFormSupport.toBedrockSafeText(tpaManager.formatLocationContext(requester, target))
                : "§8位置未知";

        String directionText = request.teleportHere()
                ? "§e" + BedrockFormSupport.toBedrockSafeText(requesterName) + " §f邀請你傳送至對方身邊 §7(TPAHere)"
                : "§b" + BedrockFormSupport.toBedrockSafeText(requesterName) + " §f請求傳送至你身邊 §7(TPA)";

        String content = directionText
                + "\n§7對方位置：" + locationInfo
                + "\n\n§7請選擇是否接受此傳送請求（關閉視窗可稍後再決定）：";

        return support.sendModalForm(
                target,
                "§8§l收到傳送請求",
                content,
                "§2§l[接受] 接受傳送",
                "§c§l[拒絕] 拒絕請求",
                accepted -> {
                    Supplier<CompletableFuture<ServiceResult>> action = accepted
                            ? () -> plugin.getServiceManager().getTeleportService().acceptTpa(target, requesterName)
                            : () -> plugin.getServiceManager().getTeleportService().denyTpa(target, requesterName);
                    support.executeServiceAction(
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

    boolean openRtpForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        RtpService rtp = plugin.getServiceManager().getRtpService();
        if (rtp == null || !rtp.isEnabled()) {
            support.playErrorSound(player);
            BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
            return true;
        }

        int freeLeft = rtp.getRemainingFreeUses(player);
        int maxFree = rtp.getMaxFreeUses();
        int stored = rtp.getStoredUses(player);
        int maxStored = rtp.getMaxStoredUses();
        int diamondCost = rtp.getDiamondCost();
        int ownedDiamonds = rtp.countAvailableDiamonds(player);

        var chargeSource = com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService.resolveChargeSource(
                freeLeft, stored, ownedDiamonds, diamondCost
        );
        var plan1 = com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService.planDeposit(
                1, stored, maxStored, ownedDiamonds, diamondCost
        );
        var plan5 = com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService.planDeposit(
                5, stored, maxStored, ownedDiamonds, diamondCost
        );
        var planMax = com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService.planDeposit(
                0, stored, maxStored, ownedDiamonds, diamondCost
        );

        String storedCapStr = maxStored > 0 ? (stored + " / " + maxStored + " 次") : (stored + " 次");
        String content = "§7新手免費剩餘：§e" + freeLeft + " / " + maxFree + " 次"
                + "\n§7鑽石預存次數：§b" + storedCapStr
                + "\n§7背包原版鑽石：§b" + ownedDiamonds + " 顆 §8（單次需 " + diamondCost + " 顆）"
                + "\n§8扣次優先順序：免費 → 預存 → 背包原版鑽石";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        String launchSub = switch (chargeSource) {
            case FREE -> "§2✔ 優先消耗 1 次免費額度";
            case STORED -> "§2✔ 優先消耗 1 次預存額度";
            case DIRECT_DIAMOND -> diamondCost > 0 ? "§6✔ 直接消耗 " + diamondCost + " 顆原版鑽石" : "§2✔ 免費傳送";
            case INSUFFICIENT -> "§c✘ 次數與原版鑽石不足，請先預存";
        };
        buttons.add("§6§l▶ 立即隨機傳送§r\n" + launchSub);
        actions.add(() -> support.executeServiceAction(player, "rtp", () -> rtp.randomTeleport(player)));

        if (diamondCost > 0) {
            buttons.add("§b§l[預存 +1 次]§r\n" + formatBedrockDepositSub(plan1, diamondCost));
            actions.add(() -> handleBedrockRtpDeposit(player, rtp.depositUses(player, 1)));

            buttons.add("§b§l[預存 +5 次]§r\n" + formatBedrockDepositSub(plan5, diamondCost * 5));
            actions.add(() -> handleBedrockRtpDeposit(player, rtp.depositUses(player, 5)));

            String maxSub = planMax.isSuccess()
                    ? "§2可存 +" + planMax.usesToAdd() + " 次（消耗 " + planMax.totalDiamondCost() + " 顆原版鑽石）"
                    : formatBedrockDepositSub(planMax, diamondCost);
            buttons.add("§3§l[全部原版鑽石預存]§r\n" + maxSub);
            actions.add(() -> handleBedrockRtpDeposit(player, rtp.depositMaxUses(player)));
        }

        buttons.add("§7« 返回傳送分類");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.TELEPORT);
        });

        return support.sendSimpleForm(
                player,
                "§8§l「§6隨機傳送與預存§8§l」",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void handleBedrockRtpDeposit(Player player, ServiceResult result) {
        if (result.status() == ServiceResult.Status.SUCCESS) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.25f);
        } else {
            support.playErrorSound(player);
        }
        BaseMenu.sendResult(plugin, player, result);
        openRtpForm(player);
    }

    private static String formatBedrockDepositSub(
            com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService.DepositPlan plan,
            int fallbackCost
    ) {
        return switch (plan.status()) {
            case FREE_RTP_NO_DEPOSIT -> "§8目前免費無須預存";
            case CAP_REACHED -> "§6已達預存上限";
            case NOT_ENOUGH_DIAMONDS -> "§c鑽石不足（需 " + Math.max(fallbackCost, plan.totalDiamondCost()) + " 顆原版鑽石）";
            case SUCCESS -> "§2消耗 " + plan.totalDiamondCost() + " 顆原版鑽石（存入 +" + plan.usesToAdd() + " 次）";
        };
    }

    boolean openTeleportAnimationForm(Player player) {
        HomeTeleportAnimationManager mgr = plugin.getHomeTeleportAnimationManager();
        if (mgr == null || !mgr.isFeatureEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        var curTheme = mgr.getTheme(player);
        var curRift = mgr.getRiftColor(player);
        var curStep = mgr.getStepStyle(player);

        String content = "§7目前主題：§b" + curTheme.displayName()
                + (curTheme == com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.DIMENSIONAL_RIFT
                        ? "\n§7裂隙配色：§e" + curRift.displayName() : "")
                + (curTheme == com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.BLOSSOM_SHADOW_STEP
                        ? "\n§7瞬身風格：§d" + curStep.displayName() : "")
                + "\n§8點擊下方按鈕即可切換或原地預覽 3 秒";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§e§l▶ 原地預覽目前特效（3 秒）");
        actions.add(() -> {
            support.playClickSound(player);
            mgr.startPreview(player, curTheme, curRift, curStep);
        });

        for (var theme : com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.values()) {
            boolean sel = (theme == curTheme);
            buttons.add((sel ? "§a§l✔ " : "§f") + theme.displayName() + "\n§8" + theme.description());
            actions.add(() -> {
                mgr.setTheme(player, theme);
                support.playToggleSound(player, theme != com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.NONE);
                player.sendMessage(BaseMenu.colorizeItemText("&a已切換傳送動畫主題為：&f" + theme.displayName()));
                openTeleportAnimationForm(player);
            });
        }

        if (curTheme == com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.DIMENSIONAL_RIFT) {
            buttons.add("§6§l切換次元裂隙配色 §7(目前：" + curRift.displayName() + ")");
            actions.add(() -> {
                var all = com.kubryan.sfutilitybridge.teleport.RiftColorPreset.values();
                var next = all[(curRift.ordinal() + 1) % all.length];
                mgr.setRiftColor(player, next);
                support.playClickSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&6已切換次元裂隙配色為：&e" + next.displayName()));
                openTeleportAnimationForm(player);
            });
        } else if (curTheme == com.kubryan.sfutilitybridge.teleport.TeleportAnimationTheme.BLOSSOM_SHADOW_STEP) {
            buttons.add("§d§l切換瞬身風格 §7(目前：" + curStep.displayName() + ")");
            actions.add(() -> {
                var all = com.kubryan.sfutilitybridge.teleport.StepStylePreset.values();
                var next = all[(curStep.ordinal() + 1) % all.length];
                mgr.setStepStyle(player, next);
                support.playClickSound(player);
                player.sendMessage(BaseMenu.colorizeItemText("&d已切換瞬身風格為：&f" + next.displayName()));
                openTeleportAnimationForm(player);
            });
        }

        buttons.add("§7« 返回生活與裝潢");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.LIFESTYLE);
        });

        return support.sendSimpleForm(player, "§8§l「§3傳送動畫主題§8§l」", content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null);
    }
}