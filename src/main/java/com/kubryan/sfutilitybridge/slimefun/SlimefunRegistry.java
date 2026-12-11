package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.network.WirelessTransceiverItem;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SlimefunRegistry {

    private final SFUtilityBridge plugin;

    public SlimefunRegistry(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void register() {
        registerMainMenuGroup();
        registerQuestBookGroup();

        if (Bukkit.getPluginManager().isPluginEnabled("Networks")) {
            registerNetworkItems();
        }
    }

    private void registerMainMenuGroup() {
        Material iconMaterial = resolveMaterial(
                plugin.getConfig().getString("slimefun.guide-group.material", "RECOVERY_COMPASS"),
                Material.RECOVERY_COMPASS
        );
        String name = plugin.getConfig().getString(
                "slimefun.guide-group.name",
                "&b&l實用橋接終端"
        );
        List<String> lore = plugin.getConfig().getStringList("slimefun.guide-group.lore");
        if (lore.isEmpty()) {
            lore = List.of(
                    "&7整合家園、傳送、地標與玩家資訊的隨身終端",
                    "",
                    "&e▸ 點擊開啟 &7SFUtilityBridge 主選單"
            );
        }

        // 第 1 格（由上往下、由左往右第 1 個位置）
        int tier = plugin.getConfig().getInt("slimefun.guide-group.tier", -100);

        ItemStack icon = createGroupIcon(iconMaterial, name, lore);
        NamespacedKey groupKey = new NamespacedKey(plugin, "bridge_guide_menu");
        BridgeGuideGroup guideGroup = new BridgeGuideGroup(plugin, groupKey, icon, tier);
        guideGroup.register(plugin);
    }

    private void registerQuestBookGroup() {
        if (plugin.getQuestManager() == null || !plugin.getQuestManager().isFeatureEnabled()) {
            return;
        }

        Material iconMaterial = resolveMaterial(
                plugin.getConfig().getString("slimefun.quest-group.material", "WRITABLE_BOOK"),
                Material.WRITABLE_BOOK
        );
        String name = plugin.getConfig().getString(
                "slimefun.quest-group.name",
                "&6&lSFU 任務書"
        );
        List<String> lore = List.of(
                "&7新手工業化主線與大地探索支線導引",
                "&7完成階段目標可領取經驗點數與開荒物資",
                "",
                "&e▸ 點擊開啟 &6SFU 任務書"
        );

        // 第 2 格（緊接在實用橋接終端右側，即由上往下、由左往右第 2 個位置）
        int tier = plugin.getConfig().getInt("slimefun.quest-group.tier", -99);

        ItemStack icon = createGroupIcon(iconMaterial, name, lore);
        NamespacedKey questGroupKey = new NamespacedKey(plugin, "bridge_quest_book");
        QuestGuideGroup questGroup = new QuestGuideGroup(plugin, questGroupKey, icon, tier);
        questGroup.register(plugin);
    }

    private void registerNetworkItems() {
        ItemStack groupIcon = createGroupIcon(
                Material.CONDUIT,
                "&b&l實用橋接設備",
                List.of("&7提供與 Networks 網路對接的橋接方塊")
        );

        NamespacedKey itemsGroupKey = new NamespacedKey(plugin, "bridge_network_items");
        ItemGroup networkItemGroup = new ItemGroup(itemsGroupKey, groupIcon);

        ItemStack[] transceiverRecipe = new ItemStack[]{
                SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.ENDER_PEARL), SlimefunItems.BASIC_CIRCUIT_BOARD,
                new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.CONDUIT), new ItemStack(Material.COPPER_INGOT),
                SlimefunItems.BASIC_CIRCUIT_BOARD, SlimefunItems.BATTERY, SlimefunItems.BASIC_CIRCUIT_BOARD
        };

        new WirelessTransceiverItem(
                plugin,
                networkItemGroup,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                transceiverRecipe,
                plugin.getNetworkBindingManager(),
                plugin.getNetworkTerminalMenu()
        ).register(plugin);
    }

    private ItemStack createGroupIcon(Material material, String name, List<String> lore) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            List<Component> loreComponents = new ArrayList<>(lore.size());
            for (String line : lore) {
                loreComponents.add(BaseMenu.colorizeItemText(line));
            }
            meta.lore(loreComponents);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        return icon;
    }

    private Material resolveMaterial(String rawName, Material fallback) {
        if (rawName == null || rawName.isBlank()) {
            return fallback;
        }
        Material matched = Material.matchMaterial(rawName.trim().toUpperCase(Locale.ROOT));
        if (matched == null || !matched.isItem() || matched.isAir()) {
            return fallback;
        }
        return matched;
    }
}