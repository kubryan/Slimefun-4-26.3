package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Level;

public abstract class BaseMenu implements InventoryHolder {

    private static final LegacyComponentSerializer LEGACY_SERIALIZER = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private static final LegacyComponentSerializer SECTION_SERIALIZER =
            LegacyComponentSerializer.legacySection();

    public void handleBottomClick(InventoryClickEvent event) {
        // 子類別可依需求覆寫點擊玩家自身背包的行為
    }

    public static Component colorizeLegacySection(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return SECTION_SERIALIZER.deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    protected final SFUtilityBridge plugin;
    protected final Player viewer;
    protected final Inventory inventory;
    protected final Map<Integer, String> slotActions = new HashMap<>();
    private static final Set<UUID> PENDING_SERVICE_ACTIONS = ConcurrentHashMap.newKeySet();

    protected BaseMenu(SFUtilityBridge plugin, Player viewer, String menuPath, String defaultTitle, int defaultSize) {
        this.plugin = plugin;
        this.viewer = viewer;

        ConfigurationSection menuSection = (menuPath == null || menuPath.isBlank())
                ? null
                : (plugin.getConfigManager() != null)
                        ? plugin.getConfigManager().getGuiSection(menuPath)
                        : plugin.getConfig().getConfigurationSection(menuPath);
        String rawTitle = (menuSection != null)
                ? menuSection.getString("title", defaultTitle)
                : defaultTitle;
        int rawSize = (menuSection != null)
                ? menuSection.getInt("size", defaultSize)
                : defaultSize;

        this.inventory = Bukkit.createInventory(
                this,
                normalizeSize(rawSize, defaultSize),
                colorizeTitle(GuiTitleFormatter.normalizeJavaTitle(rawTitle))
        );
    }

    /** 供需要自訂 Adventure Component 標題（例如 Bitmap Font 底圖）之子類別使用。 */
    protected BaseMenu(SFUtilityBridge plugin, Player viewer, Component customTitle, int size) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.inventory = Bukkit.createInventory(
                this,
                normalizeSize(size, 54),
                customTitle != null ? customTitle : Component.empty()
        );
    }

    protected ConfigurationSection getItemsSection(String menuPath) {
        String itemsPath = menuPath + ".items";
        return (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiSection(itemsPath)
                : plugin.getConfig().getConfigurationSection(itemsPath);
    }

    public void open() {
        inventory.clear();
        slotActions.clear();
        setupItems();
        viewer.openInventory(inventory);
    }

    protected abstract void setupItems();

    public abstract void handleClick(InventoryClickEvent event);

    public void handleClose(InventoryCloseEvent event) {
        // 子類別可依需求覆寫關閉時的清理行為
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    protected void registerButton(
            ConfigurationSection itemsSection,
            String actionKey,
            int defaultSlot,
            Material defaultMaterial,
            String defaultName,
            List<String> defaultLore
    ) {
        registerButton(itemsSection, actionKey, defaultSlot, defaultMaterial, defaultName, defaultLore, UnaryOperator.identity());
    }

    protected void registerButton(
            ConfigurationSection itemsSection,
            String actionKey,
            int defaultSlot,
            Material defaultMaterial,
            String defaultName,
            List<String> defaultLore,
            UnaryOperator<String> textMapper
    ) {
        ConfigurationSection btnSection = (itemsSection != null)
                ? itemsSection.getConfigurationSection(actionKey)
                : null;

        int slot = readSlot(btnSection, defaultSlot);
        ItemStack item = buildItem(btnSection, defaultMaterial, defaultName, defaultLore, textMapper);

        inventory.setItem(slot, item);
        slotActions.put(slot, actionKey);
    }

    protected boolean checkAndNotifyCooldown(Player player, String cooldownKey) {
        if (cooldownKey == null || cooldownKey.isBlank()) {
            return false;
        }

        long remaining = plugin.getCooldownManager().getRemainingSeconds(player, cooldownKey);
        if (remaining > 0L) {
            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.on-cooldown",
                    "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                    text -> text.replace("%seconds%", String.valueOf(remaining))
            );
            return true;
        }
        return false;
    }

    protected void executeServiceAction(
            Player player,
            CompletableFuture<ServiceResult> future,
            boolean closeOnSuccess
    ) {
        UUID uuid = player.getUniqueId();
        if (!PENDING_SERVICE_ACTIONS.add(uuid)) {
            return;
        }

        future.whenComplete((result, throwable) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    PENDING_SERVICE_ACTIONS.remove(uuid);
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "執行服務動作時發生非預期錯誤", throwable);
                        if (player.isOnline()) {
                            playErrorSound(player);
                            sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.internal-error",
                                    "&c執行功能時發生內部錯誤，請聯繫管理員。"
                            );
                        }
                        return;
                    }

                    if (!player.isOnline() || result == null) {
                        return;
                    }

                    playResultSound(player, result.status());
                    sendResult(plugin, player, result);
                    if (closeOnSuccess && result.status() == ServiceResult.Status.SUCCESS) {
                        player.closeInventory();
                    }
                })
        );
    }

    protected void executeServiceAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier,
            boolean closeOnSuccess
    ) {
        if (checkAndNotifyCooldown(player, cooldownKey)) {
            return;
        }

        UUID uuid = player.getUniqueId();
        if (!PENDING_SERVICE_ACTIONS.add(uuid)) {
            return;
        }

        CompletableFuture<ServiceResult> future;
        try {
            future = actionSupplier.get();
        } catch (Throwable ex) {
            PENDING_SERVICE_ACTIONS.remove(uuid);
            plugin.getLogger().log(Level.SEVERE, "啟動服務動作時發生非預期錯誤", ex);
            return;
        }

        future.whenComplete((result, throwable) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    PENDING_SERVICE_ACTIONS.remove(uuid);
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "執行服務動作時發生非預期錯誤", throwable);
                        if (player.isOnline()) {
                            playErrorSound(player);
                            sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.internal-error",
                                    "&c執行功能時發生內部錯誤，請聯繫管理員。"
                            );
                        }
                        return;
                    }

                    if (!player.isOnline() || result == null) {
                        return;
                    }

                    if (result.status() == ServiceResult.Status.SUCCESS) {
                        plugin.getCooldownManager().applyCooldown(player, cooldownKey);
                    }

                    playResultSound(player, result.status());
                    sendResult(plugin, player, result);
                    if (closeOnSuccess && result.status() == ServiceResult.Status.SUCCESS) {
                        player.closeInventory();
                    }
                })
        );
    }

    /**
     * 專為 Geyser / 基岩版箱子 GUI 設計的物品名稱設定：
     * 直接透過 LegacyComponentSerializer 產生單層結構，避免 Geyser 轉譯巢狀 Component 時退回原版名稱。
     */
    public static Component toBedrockSafeItemName(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return Component.empty();
        }
        String legacySection = ChatColor.translateAlternateColorCodes('&', rawText);
        return SECTION_SERIALIZER.deserialize(legacySection)
                .decoration(TextDecoration.ITALIC, false);
    }

    /**
     * 專為 Floodgate 表單按鈕（SimpleForm）設計的字串轉換：
     * 確保色碼轉為 § 並移除多餘換行符號，避免基岩版按鈕文字被截斷或無法顯示。
     */
    public static String toFloodgateButtonText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "未命名家園";
        }
        return ChatColor.translateAlternateColorCodes('&', rawText)
                .replace("\r", "")
                .trim();
    }

    public static String formatWorldDisplay(SFUtilityBridge plugin, String rawWorldName, boolean validWorld) {
        if (rawWorldName == null || rawWorldName.isBlank()) {
            return "&c未知世界";
        }
        String alias = plugin.getConfig().getString("world-aliases." + rawWorldName);
        if (alias == null || alias.isBlank()) {
            alias = switch (rawWorldName) {
                case "world" -> "主世界";
                case "world_nether" -> "地獄";
                case "world_the_end" -> "終界";
                default -> rawWorldName;
            };
        }
        return validWorld ? alias : alias + " &c(未載入)";
    }

    protected void fillBackground() {
        ConfigurationSection fillerSection = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiSection("filler")
                : plugin.getConfig().getConfigurationSection("gui.filler");
        if (fillerSection != null && !fillerSection.getBoolean("enabled", true)) {
            return;
        }

        ItemStack filler = buildItem(
                fillerSection,
                Material.GRAY_STAINED_GLASS_PANE,
                " ",
                List.of(),
                UnaryOperator.identity()
        );

        for (int i = 0; i < inventory.getSize(); i++) {
            if (inventory.getItem(i) == null) {
                inventory.setItem(i, filler);
            }
        }
    }

    private int readSlot(ConfigurationSection section, int defaultSlot) {
        int slot = (section != null) ? section.getInt("slot", defaultSlot) : defaultSlot;
        if (slot < 0 || slot >= inventory.getSize()) {
            plugin.getLogger().warning("GUI Slot 設定超出範圍（" + slot + "），已自動改用預設值 " + defaultSlot + "。");
            return Math.max(0, Math.min(defaultSlot, inventory.getSize() - 1));
        }
        return slot;
    }

    private ItemStack buildItem(
            ConfigurationSection section,
            Material defaultMaterial,
            String defaultName,
            List<String> defaultLore,
            UnaryOperator<String> textMapper
    ) {
        Material material = defaultMaterial;
        if (section != null) {
            String materialName = section.getString("material");
            if (materialName != null && !materialName.isBlank()) {
                Material parsed = Material.matchMaterial(materialName.trim());
                if (parsed != null && parsed.isItem()) {
                    material = parsed;
                } else {
                    plugin.getLogger().warning("無效的物品材質設定：" + materialName + "，已改用預設材質 " + defaultMaterial.name() + "。");
                }
            }
        }

        String rawName = (section != null) ? section.getString("name", defaultName) : defaultName;
        List<String> rawLore = (section != null && section.isList("lore"))
                ? section.getStringList("lore")
                : defaultLore;

        ItemStack itemStack = new ItemStack(material);
        ItemMeta meta = itemStack.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(textMapper.apply(rawName)));

            if (rawLore != null && !rawLore.isEmpty()) {
                List<Component> loreComponents = new ArrayList<>(rawLore.size());
                for (String line : rawLore) {
                    loreComponents.add(colorizeItemText(textMapper.apply(line)));
                }
                meta.lore(loreComponents);
            }

            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
            itemStack.setItemMeta(meta);
        }

        return itemStack;
    }

    private static int normalizeSize(int rawSize, int defaultSize) {
        if (rawSize >= 9 && rawSize <= 54 && rawSize % 9 == 0) {
            return rawSize;
        }
        return defaultSize;
    }

    public static Component colorizeTitle(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return LEGACY_SERIALIZER.deserialize(text);
    }

    /**
     * 直接反序列化為單層 Component 並取消預設斜體，避免外層包裹 Component.empty() 導致 Geyser 轉譯給基岩版時遺失物品名稱。
     */
    public static Component colorizeItemText(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return LEGACY_SERIALIZER.deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    public static void sendResult(SFUtilityBridge plugin, CommandSender sender, ServiceResult result) {
        if (result == null) {
            return;
        }
        if ((result.messageKey() == null || result.messageKey().isEmpty())
                && (result.defaultMessage() == null || result.defaultMessage().isEmpty())) {
            return;
        }

        sendConfigMessage(plugin, sender, result.messageKey(), result.defaultMessage(), text -> {
            String output = text;
            for (Map.Entry<String, String> entry : result.placeholders().entrySet()) {
                output = output.replace(entry.getKey(), entry.getValue());
            }
            return output;
        });
    }

    public static void sendConfigMessage(SFUtilityBridge plugin, CommandSender sender, String path, String defaultMessage) {
        sendConfigMessage(plugin, sender, path, defaultMessage, UnaryOperator.identity());
    }

    public static void sendConfigMessage(
            SFUtilityBridge plugin,
            CommandSender sender,
            String path,
            String defaultMessage,
            UnaryOperator<String> textMapper
    ) {
        String prefix = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getMessage("prefix", "&8[&6SFBridge&8] &r")
                : plugin.getConfig().getString("messages.prefix", "&8[&6SFBridge&8] &r");
        String body = (path != null && !path.isEmpty())
                ? ((plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getMessage(path, defaultMessage)
                : plugin.getConfig().getString(path, defaultMessage))
                : defaultMessage;
        if (body == null || body.isEmpty()) {
            return;
        }
        sender.sendMessage(LEGACY_SERIALIZER.deserialize(prefix + textMapper.apply(body)));
    }

    private boolean isGuiSoundsEnabled() {
        return (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
    }

    protected void playClickSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    protected void playToggleSound(Player player, boolean enabled) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, enabled ? 1.5f : 0.8f);
        }
    }

    protected void playSuccessSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.2f);
        }
    }

    protected void playErrorSound(Player player) {
        if (player != null && isGuiSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        }
    }

    protected void playResultSound(Player player, ServiceResult.Status status) {
        if (status == ServiceResult.Status.SUCCESS) {
            playSuccessSound(player);
        } else {
            playErrorSound(player);
        }
    }
}