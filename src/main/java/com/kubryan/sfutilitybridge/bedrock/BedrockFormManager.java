package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.*;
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

    public BedrockFormManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        initReflection();
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("bedrock-forms.enabled", true);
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

    // =========================================================================
    // 家園系統原生表單 (Home Forms)
    // =========================================================================

    public boolean openHomeForm(Player player) {
        if (!homeFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        HomeService homeService = plugin.getServiceManager().getHomeService();
        List<HomeService.HomeEntry> homes = new ArrayList<>(homeService.getHomeEntries(player));
        homes.sort(Comparator.comparing(HomeService.HomeEntry::name, String.CASE_INSENSITIVE_ORDER));

        String content = homes.isEmpty()
                ? "§7你目前尚未設定任何家園。\n§e點擊下方按鈕即可將目前位置設為新家園："
                : "§7目前共有 §a" + homes.size() + " §7個家園，請選擇要操作的家園：";

        List<String> buttons = new ArrayList<>(homes.size() + 2);
        for (HomeService.HomeEntry home : homes) {
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, home.worldName(), home.validWorld()).replace('&', '§');
            buttons.add("§2⌂ §l" + home.name() + "\n§8" + worldDisplay + " (" + home.formatCoords() + ")");
        }
        buttons.add("§a§l＋ 設定新家園\n§8將目前腳下位置設為家園");
        buttons.add("§7返回主選單");

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §2家園系統",
                content,
                buttons,
                clickedIndex -> {
                    playClickSound(player);
                    if (clickedIndex < homes.size()) {
                        openHomeActionForm(player, homes.get(clickedIndex).name());
                    } else if (clickedIndex == homes.size()) {
                        openSetHomeCustomForm(player);
                    } else {
                        plugin.getServer().dispatchCommand(player, "sfbridge");
                    }
                },
                null
        );
    }

    private void openHomeActionForm(Player player, String homeName) {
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
                                            () -> openHomeForm(player)
                                    ),
                                    () -> openHomeActionForm(player, homeName)
                            );
                        }
                        default -> {
                            playClickSound(player);
                            openHomeForm(player);
                        }
                    }
                },
                () -> openHomeForm(player)
        );
    }

    private void openSetHomeCustomForm(Player player) {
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
                        openHomeForm(player);
                        return;
                    }
                    executeServiceAction(
                            player,
                            null,
                            () -> homeService.setHome(player, trimmed),
                            () -> openHomeForm(player)
                    );
                },
                () -> openHomeForm(player)
        );
    }

    // =========================================================================
    // 公開地標原生表單 (Warp Forms)
    // =========================================================================

    public boolean openWarpForm(Player player) {
        if (!warpFormsEnabled || !isAvailableFor(player)) {
            return false;
        }

        WarpService warpService = plugin.getServiceManager().getWarpService();
        List<WarpService.WarpEntry> entries = warpService.getWarpEntries(player);
        boolean admin = warpService.isWarpAdmin(player);
        int owned = warpService.getOwnedWarpCount(player);
        int max = warpService.getMaxWarpsPerPlayer();

        String quotaLine = admin
                ? "§7個人額度：§d管理員無限制"
                : "§7個人額度：§e" + owned + " §7/ §e" + max + " §7個";
        String content = entries.isEmpty()
                ? quotaLine + "\n§7目前沒有可用的公開地標，點擊下方建立第一個地標："
                : quotaLine + "\n§7目前共有 §e" + entries.size() + " §7個可用地標：";

        List<String> buttons = new ArrayList<>(entries.size() + 2);
        for (WarpService.WarpEntry entry : entries) {
            String badge = entry.canDelete() ? "§e★" : "§b◈";
            String worldDisplay = BaseMenu.formatWorldDisplay(plugin, entry.worldName(), entry.validWorld()).replace('&', '§');
            buttons.add(badge + " §l" + entry.name() + "\n§8" + entry.ownerName() + " · " + worldDisplay + " (" + entry.formatCoords() + ")");
        }
        buttons.add("§a§l＋ 創建新地標\n§8將目前腳下位置設為公開地標");
        buttons.add("§7返回主選單");

        return sendSimpleForm(
                player,
                "§8§lSFUtilityBridge §7| §6地點管理",
                content,
                buttons,
                clickedIndex -> {
                    playClickSound(player);
                    if (clickedIndex < entries.size()) {
                        WarpService.WarpEntry selected = entries.get(clickedIndex);
                        if (selected.canDelete()) {
                            openWarpActionForm(player, selected);
                        } else {
                            executeServiceAction(
                                    player,
                                    "warp-teleport",
                                    () -> warpService.teleportWarp(player, selected.name())
                            );
                        }
                    } else if (clickedIndex == entries.size()) {
                        openCreateWarpCustomForm(player);
                    } else {
                        plugin.getServer().dispatchCommand(player, "sfbridge");
                    }
                },
                null
        );
    }

    private void openWarpActionForm(Player player, WarpService.WarpEntry entry) {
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
                                            () -> openWarpForm(player)
                                    ),
                                    () -> openWarpActionForm(player, entry)
                            );
                        }
                        default -> {
                            playClickSound(player);
                            openWarpForm(player);
                        }
                    }
                },
                () -> openWarpForm(player)
        );
    }

    private void openCreateWarpCustomForm(Player player) {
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
                        openWarpForm(player);
                        return;
                    }
                    executeServiceAction(
                            player,
                            null,
                            () -> warpService.createWarp(player, trimmed),
                            () -> openWarpForm(player)
                    );
                },
                () -> openWarpForm(player)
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
        String locationInfo = (plugin.getTpaRequestManager() != null)
                ? plugin.getTpaRequestManager().formatLocationContext(requester, target).replace('&', '§')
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
                    if (accepted) {
                        executeServiceAction(
                                target,
                                null,
                                () -> plugin.getServiceManager().getTeleportService().acceptTpa(target)
                        );
                    } else {
                        executeServiceAction(
                                target,
                                null,
                                () -> plugin.getServiceManager().getTeleportService().denyTpa(target)
                        );
                    }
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
        executeServiceAction(player, cooldownKey, actionSupplier, null);
    }

    private void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier,
            Runnable afterCallback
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
                        afterCallback.run();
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

            this.cumulusAvailable = true;
            plugin.getLogger().info("已偵測到 Floodgate / Cumulus，基岩版原生表單模組已啟用。");
        } catch (Throwable ignored) {
            this.cumulusAvailable = false;
        }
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