package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.chunkloader.ChunkLoaderSlimefunRegistry;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.multiblock.MultiblockWrenchItem;
import com.kubryan.sfutilitybridge.storage.StorageSlimefunRegistry;
import net.kyori.adventure.text.Component;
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
        SfuGuideCategoryRegistry.ensureRoot(plugin);
        if (plugin.getStorageNetworkManager() != null) {
            new StorageSlimefunRegistry(plugin, plugin.getStorageNetworkManager()).register();
        }
        if (plugin.getChunkLoaderManager() != null) {
            new ChunkLoaderSlimefunRegistry(plugin, plugin.getChunkLoaderManager()).register();
        }
        if (plugin.getMultiblockManager() != null) {
            MultiblockWrenchItem.register(plugin);
        }
        if (plugin.getDebugStickManager() != null) {
            plugin.getDebugStickManager().registerSlimefunItem();
        }
        if (plugin.getFarmManagerService() != null) {
            plugin.getFarmManagerService().registerSlimefunItem();
            if (plugin.getAgroMachineService() != null) {
                plugin.getAgroMachineService().registerSlimefunItems(plugin.getFarmManagerService().getFarmItemGroup());
            }
        }
        if (plugin.getSpecialEnchantManager() != null) {
            plugin.getSpecialEnchantManager().registerSlimefunItems();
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
        String itemModelKey = plugin.getConfig().getString(
                "slimefun.guide-group.item-model",
                "sfutilitybridge:bridge_terminal"
        );

        ItemStack icon = createGroupIcon(iconMaterial, name, lore, itemModelKey);
        NamespacedKey groupKey = new NamespacedKey(plugin, "bridge_guide_menu");
        BridgeGuideGroup guideGroup = new BridgeGuideGroup(plugin, groupKey, icon, tier);
        guideGroup.register(plugin);
    }

    private void registerQuestBookGroup() {
        // 始終註冊入口，由 QuestGuideGroup.isVisible() 動態依 quests.enabled 控制顯示，支援熱啟用
        if (plugin.getQuestManager() == null) {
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

    private ItemStack createGroupIcon(Material material, String name, List<String> lore) {
        return createGroupIcon(material, name, lore, null);
    }

    private ItemStack createGroupIcon(Material material, String name, List<String> lore, String itemModelRaw) {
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
            if (itemModelRaw != null && !itemModelRaw.isBlank()) {
                NamespacedKey modelKey = NamespacedKey.fromString(itemModelRaw.trim().toLowerCase(Locale.ROOT));
                if (modelKey != null) {
                    meta.setItemModel(modelKey);
                }
            }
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