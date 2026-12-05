package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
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
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;
import java.util.logging.Level;

public abstract class BaseMenu implements InventoryHolder {

    private static final LegacyComponentSerializer LEGACY_SERIALIZER =
            LegacyComponentSerializer.legacyAmpersand();

    protected final SFUtilityBridge plugin;
    protected final Player viewer;
    protected final Inventory inventory;
    protected final Map<Integer, String> slotActions = new HashMap<>();

    protected BaseMenu(SFUtilityBridge plugin, Player viewer, String menuPath, String defaultTitle, int defaultSize) {
        this.plugin = plugin;
        this.viewer = viewer;

        ConfigurationSection menuSection = plugin.getConfig().getConfigurationSection(menuPath);
        String rawTitle = (menuSection != null)
                ? menuSection.getString("title", defaultTitle)
                : defaultTitle;
        int rawSize = (menuSection != null)
                ? menuSection.getInt("size", defaultSize)
                : defaultSize;

        this.inventory = Bukkit.createInventory(this, normalizeSize(rawSize, defaultSize), colorizeTitle(rawTitle));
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

    protected void executeServiceAction(
            Player player,
            CompletableFuture<ServiceResult> future,
            boolean closeOnSuccess
    ) {
        future.whenComplete((result, throwable) ->
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "執行服務動作時發生非預期錯誤", throwable);
                        if (player.isOnline()) {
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

                    sendResult(plugin, player, result);
                    if (closeOnSuccess && result.status() == ServiceResult.Status.SUCCESS) {
                        player.closeInventory();
                    }
                })
        );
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

    protected void fillBackground() {
        ConfigurationSection fillerSection = plugin.getConfig().getConfigurationSection("gui.filler");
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

            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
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

    public static Component colorizeItemText(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return Component.empty()
                .decoration(TextDecoration.ITALIC, false)
                .append(LEGACY_SERIALIZER.deserialize(text));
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
        String prefix = plugin.getConfig().getString("messages.prefix", "&8[&6SFBridge&8] &r");
        String body = (path != null && !path.isEmpty())
                ? plugin.getConfig().getString(path, defaultMessage)
                : defaultMessage;
        if (body == null || body.isEmpty()) {
            return;
        }
        sender.sendMessage(LEGACY_SERIALIZER.deserialize(prefix + textMapper.apply(body)));
    }
}