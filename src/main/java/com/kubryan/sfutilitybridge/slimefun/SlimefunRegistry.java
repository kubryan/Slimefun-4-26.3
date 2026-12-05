package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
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

        // 負數 tier 會排在所有預設分類之前（即第 2 排第 1 格），且僅向後順延其他分類而不覆蓋
        int tier = plugin.getConfig().getInt("slimefun.guide-group.tier", -100);

        ItemStack icon = new ItemStack(iconMaterial);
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

        NamespacedKey groupKey = new NamespacedKey(plugin, "bridge_guide_menu");
        BridgeGuideGroup guideGroup = new BridgeGuideGroup(plugin, groupKey, icon, tier);
        guideGroup.register(plugin);

        plugin.getLogger().info("已透過 Slimefun4 原生 API 註冊指南快捷分類（tier=" + tier + "）。");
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