package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.*;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.manager.AccountLinkManager;
import com.kubryan.sfutilitybridge.manager.LinkedInventoryManager;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import com.kubryan.sfutilitybridge.durability.DurabilityGuardManager;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.hud.JadeHudManager;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.TeleportService;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import com.kubryan.sfutilitybridge.research.ResearchSyncManager;
import java.util.logging.Level;
import com.kubryan.sfutilitybridge.xp.XpBankManager;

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
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 家園系統
        HomeService homeService = services.getHomeService();
        if (homeService.isEnabled()) {
            int homeCount = homeService.getHomeEntries(player).size();
            buttons.add("§2⌂ §l家園系統\n§8已設定 " + homeCount + " 個個人家園");
            actions.add(() -> {
                playClickSound(player);
                new HomeMenu(plugin, player).open();
            });
        }

        // 2. 傳送系統
        TeleportService teleportService = services.getTeleportService();
        if (teleportService.isEnabled()) {
            TpaRequestManager tpaManager = plugin.getTpaRequestManager();
            int pendingCount = (tpaManager != null && tpaManager.isFeatureEnabled())
                    ? tpaManager.getPendingRequests(player.getUniqueId()).size()
                    : 0;
            String tpTitle = pendingCount > 0
                    ? "§b✦ §l傳送系統 §6[§e" + pendingCount + " 筆待回應§6]"
                    : "§b✦ §l傳送系統";
            buttons.add(tpTitle + "\n§8發送 TPA / TPAHere 或回應傳送請求");
            actions.add(() -> {
                playClickSound(player);
                new TeleportMenu(plugin, player).open();
            });
        }

        // 3. 地點管理
        WarpService warpService = services.getWarpService();
        if (warpService.isEnabled()) {
            int warpCount = warpService.getWarpEntries(player).size();
            buttons.add("§e◈ §l地點管理\n§8瀏覽與建立公開地標（共 " + warpCount + " 個）");
            actions.add(() -> {
                playClickSound(player);
                new WarpMenu(plugin, player).open();
            });
        }

        // 4. 返回系統
        if (services.getBackService().isEnabled()) {
            buttons.add("§d↺ §l返回上個位置\n§8回到上一次傳送或死亡地點");
            actions.add(() -> executeServiceAction(
                    player,
                    "back",
                    () -> services.getBackService().teleportBack(player)
            ));
        }

        // 5. 隨機傳送 (RTP)
        RtpService rtpService = services.getRtpService();
        if (rtpService.isEnabled()) {
            int freeLeft = rtpService.getRemainingFreeUses(player);
            int maxFree = rtpService.getMaxFreeUses();
            int diamondCost = rtpService.getDiamondCost();
            int ownedDiamonds = countPlainVanillaDiamonds(player);
            String rtpSub = freeLeft > 0
                    ? "§8免費剩餘 " + freeLeft + "/" + maxFree + " 次（鑽石 " + ownedDiamonds + " 顆）"
                    : "§8每次消耗 " + diamondCost + " 顆原版鑽石（目前 " + ownedDiamonds + " 顆）";
            buttons.add("§6⚡ §l隨機傳送 (RTP)\n" + rtpSub);
            actions.add(() -> executeServiceAction(
                    player,
                    "rtp",
                    () -> rtpService.randomTeleport(player)
            ));
        }

        // 6. 玩家資訊
        if (services.getPlayerInfoService().isEnabled()) {
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, player.getWorld().getName(), true).replace('&', '§');
            buttons.add("§3ℹ §l玩家資訊\n§8" + worldDisplay + " · 延遲 " + Math.max(0, player.getPing()) + "ms");
            actions.add(() -> executeServiceAction(
                    player,
                    null,
                    () -> services.getPlayerInfoService().showPlayerInfo(player)
            ));
        }

        // 7. 原版資訊顯示 (HUD) 開關
        JadeHudManager hudManager = plugin.getJadeHudManager();
        if (hudManager != null && hudManager.isFeatureEnabled()) {
            boolean hudOn = hudManager.isHudEnabledFor(player);
            buttons.add("§b👁 §l資訊顯示 (HUD) §7[" + (hudOn ? "§a已開啟" : "§c已關閉") + "§7]\n§8點擊立即切換準心方塊與生物提示");
            actions.add(() -> {
                boolean next = hudManager.toggleHud(player);
                playToggleSound(player, next);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.hud-enabled" : "messages.hud-disabled",
                        next ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。"
                );
                openMainForm(player);
            });
        }

        // 8. 工具耐久防爆保護開關
        DurabilityGuardManager guardManager = plugin.getDurabilityGuardManager();
        if (guardManager != null && guardManager.isFeatureEnabled()) {
            boolean guardOn = guardManager.isGuardEnabledFor(player);
            buttons.add("§e🛡 §l耐久防爆保護 §7[" + (guardOn ? "§a已開啟" : "§c已關閉") + "§7]\n§8點擊立即切換剩餘 1 點耐久自動攔截");
            actions.add(() -> {
                boolean next = guardManager.toggleGuard(player);
                playToggleSound(player, next);
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        next ? "messages.durability-guard-enabled" : "messages.durability-guard-disabled",
                        next ? "&a已開啟工具耐久防爆保護（剩餘最後 1 點耐久時將自動攔截）。" : "&e已關閉工具耐久防爆保護。"
                );
                openMainForm(player);
            });
        }

        // 9. 隨身雜物過濾器
        TrashFilterManager filterManager = plugin.getTrashFilterManager();
        if (filterManager != null && filterManager.isFeatureEnabled()) {
            boolean filterOn = filterManager.isFilterEnabledFor(player);
            int entryCount = filterManager.getEntries(player).size();
            buttons.add("§6🗑 §l隨身雜物過濾器 §7[" + (filterOn ? "§a開啟" : "§c暫停") + "§7]\n§8管理自動銷毀清單（目前 " + entryCount + " 項規則）");
            actions.add(() -> {
                playClickSound(player);
                new TrashFilterMenu(plugin, player).open();
            });
        }

        // 10. 科技研究助手
        if (plugin.getConfig().getBoolean("research.enabled", true)) {
            buttons.add("§d📖 §l科技研究助手\n§8檢視並一鍵解鎖黏液科技研究");
            actions.add(() -> {
                playClickSound(player);
                new ResearchMenu(plugin, player).open();
            });
        }

        // 10.5 科技研究同步
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager != null && syncManager.isFeatureEnabled()) {
            Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
            String syncSubtitle = linkedOpt
                    .map(acc -> "§a已綁定：" + acc.partnerName() + " §8(點擊立即同步或管理)")
                    .orElse("§8尚未綁定 · 點擊產生或輸入 6 位數配對碼");
            buttons.add("§5🔄 §l科技研究同步\n" + syncSubtitle);
            actions.add(() -> {
                playClickSound(player);
                openResearchSyncForm(player);
            });
        }

        // 11. 關閉選單
        buttons.add("§c✘ 關閉選單");
        actions.add(() -> playClickSound(player));

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §f主選單",
                "§7歡迎使用實用橋接終端，請選擇要執行的功能：",
                buttons,
                clickedIndex -> {
                    if (clickedIndex >= 0 && clickedIndex < actions.size()) {
                        actions.get(clickedIndex).run();
                    }
                },
                null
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
            buttons.add("§6§l⚡ 待回應：" + req.requesterName() + " §e(" + tag + ")\n§8剩餘 " + remain + " 秒 · 點擊接受或拒絕");
            actions.add(() -> {
                playClickSound(player);
                openPendingTpaActionForm(player, req);
            });
        }

        // 2. 手動輸入玩家名稱
        buttons.add("§a§l✎ 手動輸入玩家名稱\n§8輸入玩家 ID 發送 TPA 或 TPAHere");
        actions.add(() -> {
            playClickSound(player);
            openManualTpaCustomForm(player);
        });

        // 3. 線上玩家列表
        for (Player target : candidates) {
            UUID targetUuid = target.getUniqueId();
            String targetName = target.getName();
            String platform = teleportService.isBedrockPlayer(target) ? "§b[基岩]" : "§a[Java]";
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true).replace('&', '§');
            buttons.add("§f§l" + targetName + " " + platform + "\n§8所在世界：" + worldDisplay + " · 點擊選擇傳送方式");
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
        buttons.add("§e↻ 重新整理清單\n§8重新載入線上玩家與待回應請求");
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
                : "§6✦ 你目前有 §e" + pending.size() + " §6筆待回應的傳送請求（已置頂顯示）：";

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
                ? tpaManager.formatLocationContext(requester, player).replace('&', '§')
                : "§8位置未知";
        String typeDesc = req.teleportHere()
                ? "§d邀請你傳送至對方身邊 (TPAHere)"
                : "§b請求傳送至你身邊 (TPA)";

        List<String> buttons = List.of(
                "§2§l✔ 接受此傳送請求",
                "§c§l✘ 拒絕此傳送請求",
                "§7返回傳送選單"
        );

        sendSimpleForm(
                player,
                "§8§l回應傳送請求 §7| §e" + req.requesterName(),
                "§7發起玩家：§f" + req.requesterName()
                        + "\n§7請求類型：" + typeDesc
                        + "\n§7對方位置：" + locationInfo,
                buttons,
                clickedIndex -> {
                    switch (clickedIndex) {
                        case 0 -> executeServiceAction(
                                player,
                                null,
                                () -> teleportService.acceptTpa(player),
                                result -> {
                                    if (result != null && result.status() == ServiceResult.Status.SUCCESS && tpaManager != null) {
                                        tpaManager.consumeByRequesterName(player.getUniqueId(), req.requesterName());
                                    }
                                }
                        );
                        case 1 -> executeServiceAction(
                                player,
                                null,
                                () -> teleportService.denyTpa(player),
                                result -> {
                                    if (result != null && result.status() == ServiceResult.Status.SUCCESS && tpaManager != null) {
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
        String worldDisplay = BaseMenu.formatWorldDisplay(plugin, target.getWorld().getName(), true).replace('&', '§');

        List<String> buttons = List.of(
                "§b§l➤ 傳送至對方身邊 (TPA)\n§8請求傳送到 " + targetName + " 的位置",
                "§d§l◀ 邀請對方傳送過來 (TPAHere)\n§8邀請 " + targetName + " 傳送到你的位置",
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

    private void playToggleSound(Player player, boolean enabled) {
        if (player != null && plugin.getConfig().getBoolean("gui.sounds-enabled", true)) {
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
            content = "§e找不到符合「§f" + safeQuery + "§e」的家園 §8(共 " + allHomes.size() + " 個)\n§7點擊下方搜尋按鈕可重新輸入或清除篩選：";
        } else if (hasFilter) {
            content = "§7篩選「§f" + safeQuery + "§7」：顯示 §a" + homes.size() + " §7/ §f" + allHomes.size()
                    + " §7個家園\n§7排序方式：§6" + safeSort.getLabel();
        } else {
            content = "§7目前共有 §a" + homes.size() + " §7個家園\n§7排序方式：§6" + safeSort.getLabel();
        }

        List<String> buttons = new ArrayList<>(homes.size() + 4);
        List<Runnable> actions = new ArrayList<>(homes.size() + 4);

        buttons.add("§a§l＋ 設定新家園\n§8將目前腳下位置設為家園");
        actions.add(() -> {
            playClickSound(player);
            openSetHomeCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l🔍 搜尋家園 §7[§f" + safeQuery + "§7]\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l🔍 搜尋家園\n§8依家園名稱或世界名稱篩選");
        actions.add(() -> {
            playClickSound(player);
            openHomeSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l⇅ 排序方式：§f" + safeSort.getLabel() + "\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            playClickSound(player);
            openHomeForm(player, safeQuery, safeSort.next());
        });

        for (HomeService.HomeEntry home : homes) {
            String homeName = home.name();
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, home.worldName(), home.validWorld()).replace('&', '§');
            buttons.add("§2⌂ §l" + homeName + "\n§8" + worldDisplay + " (" + home.formatCoords() + ")");
            actions.add(() -> {
                playClickSound(player);
                openHomeActionForm(player, homeName, safeQuery, safeSort);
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
                "§a§l⬇ 存入身上全部經驗\n§8將目前身上 " + currentXp + " 點經驗全部存入存摺",
                "§2§l⬇ 存入 5 級經驗\n§8保留其餘等級，僅存入 5 級經驗點數",
                "§b§l⬆ 提領 5 級經驗\n§8從存摺提領足以升級 5 級的經驗",
                "§3§l⬆ 提領 10 級經驗\n§8從存摺提領足以升級 10 級的經驗",
                "§6§l⬆ 提領全部餘額\n§8將存摺內 " + balance + " 點經驗一次領出",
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
        List<String> buttons = List.of(
                "§2§l✔ 立即傳送至此家園",
                "§c§l✘ 刪除此家園",
                "§7返回家園清單"
        );

        sendSimpleForm(
                player,
                "§8§l家園操作 §7| §a" + homeName,
                "§7請選擇要對家園 §f" + homeName + " §7執行的動作：",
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
                            openConfirmDeleteModal(
                                    player,
                                    "家園",
                                    homeName,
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
        int owned = warpService.getOwnedWarpCount(player);
        int max = warpService.getMaxWarpsPerPlayer();
        String quotaLine = admin
                ? "§7個人額度：§d管理員無限制"
                : "§7個人額度：§e" + owned + " §7/ §e" + max + " §7個";

        String content;
        if (allEntries.isEmpty()) {
            content = quotaLine + "\n§7目前沒有可用的公開地標，點擊下方建立第一個地標：";
        } else if (entries.isEmpty()) {
            content = quotaLine + "\n§e找不到符合「§f" + safeQuery + "§e」的地標 §8(共 " + allEntries.size() + " 個)";
        } else if (hasFilter) {
            content = quotaLine + "\n§7篩選「§f" + safeQuery + "§7」：顯示 §e" + entries.size() + " §7/ §f" + allEntries.size()
                    + " §7個地標（§6" + safeSort.getLabel() + "§7）";
        } else {
            content = quotaLine + "\n§7目前共有 §e" + entries.size() + " §7個可用地標（§6" + safeSort.getLabel() + "§7）：";
        }

        List<String> buttons = new ArrayList<>(entries.size() + 4);
        List<Runnable> actions = new ArrayList<>(entries.size() + 4);

        buttons.add("§a§l＋ 創建新地標\n§8將目前腳下位置設為公開地標");
        actions.add(() -> {
            playClickSound(player);
            openCreateWarpCustomForm(player, safeQuery, safeSort);
        });

        buttons.add(hasFilter
                ? "§b§l🔍 搜尋地標 §7[§f" + safeQuery + "§7]\n§8點擊更換關鍵字，留空或輸入 - 清除篩選"
                : "§b§l🔍 搜尋地標\n§8依地標名稱、創建者或世界篩選");
        actions.add(() -> {
            playClickSound(player);
            openWarpSearchCustomForm(player, safeQuery, safeSort);
        });

        buttons.add("§6§l⇅ 排序方式：§f" + safeSort.getLabel() + "\n§8點擊切換為「" + safeSort.next().getLabel() + "」");
        actions.add(() -> {
            playClickSound(player);
            openWarpForm(player, safeQuery, safeSort.next());
        });

        for (WarpService.WarpEntry entry : entries) {
            String badge = entry.canDelete() ? "§e★" : "§b◈";
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()).replace('&', '§');
            buttons.add(badge + " §l" + entry.name() + "\n§8" + entry.ownerName() + " · " + worldDisplay + " (" + entry.formatCoords() + ")");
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
        String worldDisplay = BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()).replace('&', '§');
        List<String> buttons = List.of(
                "§2§l✔ 傳送至此地標",
                "§c§l✘ 刪除此地標",
                "§7返回地標清單"
        );

        sendSimpleForm(
                player,
                "§8§l地標操作 §7| §e" + entry.name(),
                "§7地標名稱：§f" + entry.name()
                        + "\n§7創建者：§f" + entry.ownerName()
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
                                    entry.name(),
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

        String requesterName = request.requesterName();
        Player requester = Bukkit.getPlayer(request.requesterUuid());
        TpaRequestManager tpaManager = plugin.getTpaRequestManager();
        String locationInfo = (tpaManager != null)
                ? tpaManager.formatLocationContext(requester, target).replace('&', '§')
                : "§8位置未知";

        String directionText = request.teleportHere()
                ? "§e" + requesterName + " §f邀請你傳送至對方身邊 §7(TPAHere)"
                : "§b" + requesterName + " §f請求傳送至你身邊 §7(TPA)";

        String content = directionText
                + "\n§7對方位置：" + locationInfo
                + "\n\n§7請選擇是否接受此傳送請求（關閉視窗可稍後再決定）：";

        return sendModalForm(
                target,
                "§8§l收到傳送請求",
                content,
                "§2§l✔ 接受傳送",
                "§c§l✘ 拒絕請求",
                accepted -> {
                    Supplier<CompletableFuture<ServiceResult>> action = accepted
                            ? () -> plugin.getServiceManager().getTeleportService().acceptTpa(target)
                            : () -> plugin.getServiceManager().getTeleportService().denyTpa(target);
                    executeServiceAction(
                            target,
                            null,
                            action,
                            result -> {
                                if (result != null && result.status() == ServiceResult.Status.SUCCESS && tpaManager != null) {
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
        sendModalForm(
                player,
                "§c§l確認刪除" + typeLabel,
                "§f確定要永久刪除" + typeLabel + " §e" + targetName + " §f嗎？\n§c⚠ 此操作無法復原。",
                "§c§l✔ 確認刪除",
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

    private boolean sendSimpleForm(
            Player player,
            String title,
            String content,
            List<String> buttons,
            Consumer<Integer> onSelect,
            Runnable onClose
    ) {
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
            String partnerName = syncManager.getPartnerName(player.getUniqueId());
            boolean online = Bukkit.getPlayer(partnerUuid) != null;
            content = "§7目前綁定帳號：§f" + partnerName
                    + "\n§7對象狀態：" + (online ? "§a● 在線（即時同步）" : "§6● 離線（快取同步）")
                    + "\n§8（與跨平台科技研究同步共用此綁定關係）";

            buttons.add("§2§l📦 開啟 " + partnerName + " 的背包\n§8點擊直接開啟 54 格互通背包");
            actions.add(() -> {
                playClickSound(player);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline()) {
                        invManager.openPartnerInventory(player);
                    }
                }, 2L);
            });

            buttons.add("§c§l✘ 解除雙向綁定\n§8將同時解除科技研究同步與跨帳號背包");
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

            buttons.add("§a§l🔑 產生 6 位數配對碼\n§8讓另一個帳號輸入此配對碼完成綁定（3 分鐘有效）");
            actions.add(() -> {
                playSuccessSound(player);
                String code = syncManager.generatePairingCode(player);
                LinkedInventoryManager.sendMsg(player, "&a[帳號綁定] &7你的 6 位數配對碼為：&e&l" + code + " &7（3 分鐘內有效）");
                openLinkedInventoryForm(player);
            });

            buttons.add("§b§l✎ 輸入配對碼進行綁定\n§8輸入另一個帳號產生的 6 位數代碼");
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

            this.cumulusAvailable = true;
            plugin.getLogger().info("已偵測到 Floodgate / Cumulus，基岩版原生表單模組已啟用。");
        } catch (Throwable ignored) {
            this.cumulusAvailable = false;
        }
    }

    public boolean openResearchSyncForm(Player player) {
        ResearchSyncManager syncManager = plugin.getResearchSyncManager();
        if (syncManager == null || !syncManager.isFeatureEnabled() || !isAvailableFor(player)) {
            return false;
        }

        Optional<ResearchSyncManager.LinkedAccount> linkedOpt = syncManager.getLinkedAccount(player.getUniqueId());
        if (linkedOpt.isPresent()) {
            ResearchSyncManager.LinkedAccount linked = linkedOpt.get();
            List<String> buttons = List.of(
                    "§a§l🔄 立即雙向同步科技\n§8將雙方已解鎖的黏液科技研究取聯集同步",
                    "§c§l✂ 解除與 " + linked.partnerName() + " 的綁定\n§8解除後不再自動同步新解鎖的研究",
                    "§7返回主選單"
            );
            return sendSimpleForm(
                    player,
                    "§8§l科技研究同步 §7| §a已綁定",
                    "§7目前已綁定帳號：§f§l" + linked.partnerName()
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
                "§e§l🔑 產生 6 位數配對碼\n§8產生配對碼後，於另一個帳號輸入即可綁定",
                "§b§l✎ 輸入配對碼綁定帳號\n§8輸入你在另一個帳號產生的 6 位數字",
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

    private void playClickSound(Player player) {
        if (player != null && plugin.getConfig().getBoolean("gui.sounds-enabled", true)) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    private void playSuccessSound(Player player) {
        if (player != null && plugin.getConfig().getBoolean("gui.sounds-enabled", true)) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        }
    }

    private void playErrorSound(Player player) {
        if (player != null && plugin.getConfig().getBoolean("gui.sounds-enabled", true)) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }
    }
}