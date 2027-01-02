package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * 基岩版原生表單共用底座（同套件 package-private）：
 * 負責設定旗標、Floodgate／Cumulus 反射快取、表單發送包裝、非同步服務動作執行與共用音效／文字淨化。
 */
final class BedrockFormSupport {

    private final SFUtilityBridge plugin;
    private final Set<UUID> pendingActions = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean homeFormsEnabled;
    private boolean warpFormsEnabled;
    private boolean tpaPopupEnabled;
    private boolean mainMenuFormsEnabled;
    private boolean teleportMenuFormsEnabled;

    // Cumulus & Floodgate / Geyser 公開介面反射快取
    private boolean cumulusAvailable;
    private Object floodgateApiInstance;
    private Method isFloodgatePlayerMethod;
    private Object geyserApiInstance;
    private Method isGeyserBedrockPlayerMethod;
    private Method sendFormMethod;

    private Method simpleBuilderFactory;
    private Method simpleTitleMethod;
    private Method simpleContentMethod;
    private Method simpleButtonMethod;
    private Method simpleButtonWithImageMethod;
    private Method formImageOfMethod;
    private Object formImageTypePath;
    private Method simpleValidHandlerMethod;
    private Method simpleCloseHandlerMethod;
    private Method simpleBuildMethod;
    private Method simpleClickedIdMethod;

    record SimpleButton(String text, @org.jetbrains.annotations.Nullable String imagePath) {
        static SimpleButton of(String text) {
            return new SimpleButton(text, null);
        }

        static SimpleButton of(String text, @org.jetbrains.annotations.Nullable String imagePath) {
            return new SimpleButton(text, imagePath);
        }
    }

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

    BedrockFormSupport(SFUtilityBridge plugin) {
        this.plugin = plugin;
        initReflection();
        reload();
    }

    /** 供單元測試使用（無 Bukkit／Floodgate 環境下驗證降級行為） */
    BedrockFormSupport() {
        this.plugin = null;
        this.enabled = true;
        this.cumulusAvailable = false;
    }

    SFUtilityBridge getPlugin() {
        return plugin;
    }

    void reload() {
        if (plugin == null) {
            return;
        }
        this.enabled = plugin.getConfig().getBoolean("bedrock-forms.enabled", true);
        this.mainMenuFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.main-menu", true);
        this.teleportMenuFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.teleport-menu", true);
        this.homeFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.home-menu", true);
        this.warpFormsEnabled = plugin.getConfig().getBoolean("bedrock-forms.warp-menu", true);
        this.tpaPopupEnabled = plugin.getConfig().getBoolean("bedrock-forms.tpa-popup", true);
    }

    boolean isBedrockPlayer(Player player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        if (floodgateApiInstance != null && isFloodgatePlayerMethod != null) {
            try {
                if (Boolean.TRUE.equals(isFloodgatePlayerMethod.invoke(floodgateApiInstance, uuid))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (geyserApiInstance != null && isGeyserBedrockPlayerMethod != null) {
            try {
                if (Boolean.TRUE.equals(isGeyserBedrockPlayerMethod.invoke(geyserApiInstance, uuid))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    boolean isAvailableFor(Player player) {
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

    boolean isTpaPopupEnabled() {
        return enabled && cumulusAvailable && tpaPopupEnabled;
    }

    boolean isMainMenuFormsEnabled() {
        return mainMenuFormsEnabled;
    }

    boolean isTeleportMenuFormsEnabled() {
        return teleportMenuFormsEnabled;
    }

    boolean isHomeFormsEnabled() {
        return homeFormsEnabled;
    }

    boolean isWarpFormsEnabled() {
        return warpFormsEnabled;
    }

    // =========================================================================
    // 共用確認彈窗與服務動作執行
    // =========================================================================

    void openConfirmDeleteModal(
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

    void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier
    ) {
        executeServiceAction(player, cooldownKey, actionSupplier, (Consumer<ServiceResult>) null);
    }

    void executeServiceAction(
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

    void executeServiceAction(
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

    boolean isBlockedByHomeAnimation(Player player) {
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

    boolean sendSimpleForm(
            Player player,
            String title,
            String content,
            List<String> buttons,
            Consumer<Integer> onSelect,
            Runnable onClose
    ) {
        List<SimpleButton> wrapped = new java.util.ArrayList<>(buttons.size());
        for (String btn : buttons) {
            wrapped.add(SimpleButton.of(btn));
        }
        return sendSimpleFormWithIcons(player, title, content, wrapped, onSelect, onClose);
    }

    boolean sendSimpleFormWithIcons(
            Player player,
            String title,
            String content,
            List<SimpleButton> buttons,
            Consumer<Integer> onSelect,
            Runnable onClose
    ) {
        if (isBlockedByHomeAnimation(player)) {
            return true;
        }
        try {
            Object builder = simpleBuilderFactory.invoke(null);
            simpleTitleMethod.invoke(builder, com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.normalizeBedrockTitle(title));
            simpleContentMethod.invoke(builder, content);
            for (SimpleButton btn : buttons) {
                if (btn.imagePath() != null && !btn.imagePath().isBlank()
                        && simpleButtonWithImageMethod != null
                        && formImageOfMethod != null
                        && formImageTypePath != null) {
                    Object img = formImageOfMethod.invoke(null, formImageTypePath, btn.imagePath());
                    simpleButtonWithImageMethod.invoke(builder, btn.text(), img);
                } else {
                    simpleButtonMethod.invoke(builder, btn.text());
                }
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

    void openIconPickerForm(
            Player player,
            String targetLabel,
            Consumer<Material> onSelect,
            Runnable onBack
    ) {
        List<com.kubryan.sfutilitybridge.gui.HomeIconPickerMenu.PresetIcon> presets =
                com.kubryan.sfutilitybridge.gui.HomeIconPickerMenu.PRESET_ICONS;
        List<String> buttons = new java.util.ArrayList<>(presets.size() + 3);
        buttons.add("§a§l使用目前手中物品作為圖示");
        buttons.add("§e恢復預設圖示");
        for (var p : presets) {
            buttons.add("§f" + p.label());
        }
        buttons.add("§7返回上一頁");

        sendSimpleForm(
                player,
                "§b更換圖示 §7| §f" + targetLabel,
                "選擇主題圖示、使用手中物品或恢復預設：",
                buttons,
                idx -> {
                    if (idx == 0) {
                        ItemStack held = player.getInventory().getItemInMainHand();
                        if (held == null || held.getType().isAir() || !held.getType().isItem()) {
                            playErrorSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText("&e請先在主手拿取要作為圖示的物品。"));
                            if (onBack != null) onBack.run();
                            return;
                        }
                        playSuccessSound(player);
                        if (onSelect != null) onSelect.accept(held.getType());
                    } else if (idx == 1) {
                        playSuccessSound(player);
                        if (onSelect != null) onSelect.accept(null);
                    } else if (idx >= 2 && idx < 2 + presets.size()) {
                        playSuccessSound(player);
                        if (onSelect != null) onSelect.accept(presets.get(idx - 2).material());
                    } else {
                        playClickSound(player);
                        if (onBack != null) onBack.run();
                    }
                },
                onBack
        );
    }
    boolean sendModalForm(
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
            modalTitleMethod.invoke(builder, com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.normalizeBedrockTitle(title));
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

    boolean sendCustomInputForm(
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
            customTitleMethod.invoke(builder, com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.normalizeBedrockTitle(title));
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

    // =========================================================================
    // 多欄位 CustomForm 反射封裝（供領域表單組裝進階表單，避免直接存取 Method 欄位）
    // =========================================================================

    boolean hasCustomToggleSupport() {
        return customToggleMethod != null && customAsToggleMethod != null;
    }

    boolean hasCustomDropdownSupport() {
        return customDropdownMethod != null && customAsDropdownMethod != null;
    }

    Object newCustomFormBuilder(String title) throws ReflectiveOperationException {
        Object builder = customBuilderFactory.invoke(null);
        customTitleMethod.invoke(builder, com.kubryan.sfutilitybridge.gui.GuiTitleFormatter.normalizeBedrockTitle(title));
        return builder;
    }

    void addCustomInput(Object builder, String label, String placeholder, String defaultText) throws ReflectiveOperationException {
        customInputMethod.invoke(builder, label, placeholder, defaultText);
    }

    void addCustomToggle(Object builder, String label, boolean defaultVal) throws ReflectiveOperationException {
        customToggleMethod.invoke(builder, label, defaultVal);
    }

    void addCustomDropdown(Object builder, String label, List<String> options, int defaultIdx) throws ReflectiveOperationException {
        customDropdownMethod.invoke(builder, label, options, defaultIdx);
    }

    String readCustomInput(Object response, int index) throws ReflectiveOperationException {
        return (String) customAsInputMethod.invoke(response, index);
    }

    boolean readCustomToggle(Object response, int index) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(customAsToggleMethod.invoke(response, index));
    }

    int readCustomDropdown(Object response, int index) throws ReflectiveOperationException {
        return (int) customAsDropdownMethod.invoke(response, index);
    }

    void sendCustomForm(
            Player player,
            Object builder,
            Consumer<Object> validHandler,
            Runnable closeHandler
    ) throws ReflectiveOperationException {
        customValidHandlerMethod.invoke(builder, validHandler);
        if (closeHandler != null) {
            customCloseHandlerMethod.invoke(builder, closeHandler);
        }
        Object form = customBuildMethod.invoke(builder);
        sendFormMethod.invoke(floodgateApiInstance, player.getUniqueId(), form);
    }

    // =========================================================================
    // 反射初始化
    // =========================================================================

    private void initReflection() {
        try {
            Class<?> geyserApiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Method apiMethod = geyserApiClass.getMethod("api");
            this.geyserApiInstance = apiMethod.invoke(null);
            if (this.geyserApiInstance != null) {
                this.isGeyserBedrockPlayerMethod = geyserApiClass.getMethod("isBedrockPlayer", UUID.class);
            }
        } catch (Throwable ignored) {
            this.geyserApiInstance = null;
            this.isGeyserBedrockPlayerMethod = null;
        }

        try {
            Class<?> fgApiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = fgApiClass.getMethod("getInstance");
            this.floodgateApiInstance = getInstance.invoke(null);
            if (this.floodgateApiInstance == null) {
                this.cumulusAvailable = false;
                return;
            }
            this.isFloodgatePlayerMethod = fgApiClass.getMethod("isFloodgatePlayer", UUID.class);

            Class<?> formInterface = Class.forName("org.geysermc.cumulus.form.Form");
            this.sendFormMethod = fgApiClass.getMethod("sendForm", UUID.class, formInterface);

            // SimpleForm
            Class<?> simpleFormClass = Class.forName("org.geysermc.cumulus.form.SimpleForm");
            Class<?> simpleBuilderClass = Class.forName("org.geysermc.cumulus.form.SimpleForm$Builder");
            Class<?> simpleResponseClass = Class.forName("org.geysermc.cumulus.response.SimpleFormResponse");
            this.simpleBuilderFactory = simpleFormClass.getMethod("builder");
            this.simpleTitleMethod = simpleBuilderClass.getMethod("title", String.class);
            this.simpleContentMethod = simpleBuilderClass.getMethod("content", String.class);
            this.simpleButtonMethod = simpleBuilderClass.getMethod("button", String.class);
            try {
                Class<?> formImageClass = Class.forName("org.geysermc.cumulus.util.FormImage");
                Class<?> formImageTypeClass = Class.forName("org.geysermc.cumulus.util.FormImage$Type");
                Object[] constants = formImageTypeClass.getEnumConstants();
                Object pathConst = null;
                if (constants != null) {
                    for (Object constant : constants) {
                        if ("PATH".equals(constant.toString())) {
                            pathConst = constant;
                            break;
                        }
                    }
                }
                if (pathConst != null) {
                    this.formImageTypePath = pathConst;
                    this.formImageOfMethod = formImageClass.getMethod("of", formImageTypeClass, String.class);
                    this.simpleButtonWithImageMethod = simpleBuilderClass.getMethod("button", String.class, formImageClass);
                }
            } catch (Throwable ignored) {
                this.formImageTypePath = null;
                this.formImageOfMethod = null;
                this.simpleButtonWithImageMethod = null;
            }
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

    // =========================================================================
    // 共用工具（鑽石計算、安全文字、音效）
    // =========================================================================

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

    boolean isGuiSoundsEnabled() {
        return (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
    }

    void playToggleSound(Player player, boolean enabled) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, enabled ? 1.5f : 0.9f);
        }
    }

    /**
     * 將傳入字串轉換為基岩版 Cumulus 表單安全文字：
     * 統一把 & 色碼轉為 §，並移除會破壞按鈕換行的控制字元。
     */
    static String toBedrockSafeText(String raw) {
        if (raw == null) {
            return "";
        }
        return ChatColor.translateAlternateColorCodes('&', raw)
                .replace("\r", "")
                .replace("\n", " ")
                .trim();
    }

    void playClickSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    void playSuccessSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        }
    }

    void playErrorSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }
    }
}
