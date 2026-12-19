package com.kubryan.sfutilitybridge.affix;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;
import java.util.Set;

/**
 * 裝備詞綴五大分類（含護甲細分與 Slimefun 白名單檢查）。
 */
public enum EquipCategory {
    MELEE("近戰武器"),
    RANGED("遠程武器"),
    ARMOR("護甲"),
    TOOL("工具"),
    SHIELD("盾牌"),
    ACCESSORY("戰鬥飾品");

    private final String label;

    EquipCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /**
     * 依據材質判斷裝備分類（不含 Slimefun 白名單檢查，便於純 Java 單元測試）。
     */
    public static EquipCategory fromMaterial(Material material) {
        if (material == null || material.isAir()) {
            return null;
        }
        String name = material.name();
        if (material == Material.SHIELD) {
            return SHIELD;
        }
        if (material == Material.BOW || material == Material.CROSSBOW || material == Material.TRIDENT) {
            return RANGED;
        }
        if (name.endsWith("_SWORD") || material == Material.MACE) {
            return MELEE;
        }
        if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                || material == Material.TURTLE_HELMET || material == Material.ELYTRA) {
            return ARMOR;
        }
        if (name.endsWith("_PICKAXE") || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE") || name.endsWith("_AXE")
                || material == Material.SHEARS || material == Material.FISHING_ROD) {
            return TOOL;
        }
        return null;
    }

    /**
     * 完整分類判斷：若為 Slimefun 物品，必須位於白名單中才允許套用詞綴；
     * 若未在白名單中回傳 {@code null}，避免破壞 Slimefun 專屬神裝平衡。
     */
    public static EquipCategory classify(ItemStack item, Set<String> slimefunWhitelist) {
        if (item == null || item.getType().isAir() || item.getAmount() != 1) {
            return null;
        }
        try {
            SlimefunItem sfItem = SlimefunItem.getByItem(item);
            if (sfItem != null) {
                com.kubryan.sfutilitybridge.accessory.AccessoryType accType =
                        com.kubryan.sfutilitybridge.accessory.AccessoryType.fromSlimefunId(sfItem.getId());
                if (accType != null && accType.isCombatAccessory()) {
                    return ACCESSORY;
                }
                String id = sfItem.getId().toUpperCase(Locale.ROOT);
                if (slimefunWhitelist == null || !slimefunWhitelist.contains(id)) {
                    return null;
                }
            }
        } catch (Throwable ignored) {
            // 單元測試或無 Slimefun 環境下直接退回材質判斷
        }
        return fromMaterial(item.getType());
    }

    public static boolean isHelmet(Material material) {
        return material != null && (material.name().endsWith("_HELMET") || material == Material.TURTLE_HELMET);
    }

    public static boolean isBoots(Material material) {
        return material != null && material.name().endsWith("_BOOTS");
    }

    public static boolean isChestplate(Material material) {
        return material != null && (material.name().endsWith("_CHESTPLATE") || material == Material.ELYTRA);
    }

    public static boolean isLeggings(Material material) {
        return material != null && material.name().endsWith("_LEGGINGS");
    }

    /**
     * 取得套用 AttributeModifier 時應綁定的 EquipmentSlotGroup。
     */
    public static EquipmentSlotGroup resolveSlotGroup(Material material) {
        if (material == null) {
            return EquipmentSlotGroup.MAINHAND;
        }
        if (material == Material.SHIELD) {
            return EquipmentSlotGroup.OFFHAND;
        }
        if (isHelmet(material)) {
            return EquipmentSlotGroup.HEAD;
        }
        if (isChestplate(material)) {
            return EquipmentSlotGroup.CHEST;
        }
        if (isLeggings(material)) {
            return EquipmentSlotGroup.LEGS;
        }
        if (isBoots(material)) {
            return EquipmentSlotGroup.FEET;
        }
        return EquipmentSlotGroup.MAINHAND;
    }
}
