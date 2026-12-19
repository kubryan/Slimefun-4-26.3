package com.kubryan.sfutilitybridge.affix;

import com.google.common.collect.Multimap;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.enchant.SpecialEnchantUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 負責將靜態詞綴與寶石數值冪等同步至物品的 {@code sfu_affix_*} {@link AttributeModifier}。
 * <ul>
 *     <li>每次同步先移除所有舊 {@code sfu_affix_*} 修飾符，保留原版與 Slimefun 既有的屬性（如電鋸／護甲原本數值）。</li>
 *     <li>套用原版裝備預設基底屬性（若物品原本未設定任何 modifier，補齊原版預設值避免覆蓋歸零）。</li>
 *     <li>若裝備觸發 {@link SpecialEnchantUtil#isInsuredBroken(ItemStack)}，自動剝離全部詞綴修飾符直到修復。</li>
 * </ul>
 */
public final class AffixAttributeManager {

    private static final String MODIFIER_PREFIX = "sfu_affix_";

    private final SFUtilityBridge plugin;
    private final AffixConfig config;
    private final AffixItemCodec codec;

    public AffixAttributeManager(SFUtilityBridge plugin, AffixConfig config, AffixItemCodec codec) {
        this.plugin = plugin;
        this.config = config;
        this.codec = codec;
    }

    /**
     * 彙總一件裝備上所有詞綴與已鑲嵌寶石的數值總和（已套用各詞綴 cap 上限）。
     */
    public Map<AffixType, Double> aggregateItemBonuses(ItemStack item, AffixData data) {
        Map<AffixType, Double> totals = new EnumMap<>(AffixType.class);
        if (item == null || data == null || data.isEmpty()) {
            return totals;
        }
        EquipCategory cat = EquipCategory.fromMaterial(item.getType());
        for (AffixRoll roll : data.rolls()) {
            totals.merge(roll.type(), roll.value(), Double::sum);
        }
        for (AffixData.SocketedGem gem : data.gems()) {
            AffixType gemAffix = gem.type().resolveAffixFor(cat);
            double val = gem.type().computeValue(cat, gem.purity(), config.getGlobalMultiplier());
            totals.merge(gemAffix, val, Double::sum);
        }
        for (Map.Entry<AffixType, Double> entry : totals.entrySet()) {
            entry.setValue(config.clampToCap(entry.getKey(), entry.getValue()));
        }
        return totals;
    }

    /**
     * 重新同步物品的靜態 {@code sfu_affix_*} AttributeModifier 與 Lore。
     */
    public void syncAttributes(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }

        // 先移除所有舊的 sfu_affix_* 修飾符
        removeAffixModifiers(meta);

        AffixData data = codec.read(item);
        boolean insuredBroken = isInsuredBroken(item);
        if (data == null || data.isEmpty() || insuredBroken || !config.isEnabled()) {
            if (data != null && !data.isEmpty()) {
                applyRarityItemName(item.getType(), meta, data.rarity());
            }
            item.setItemMeta(meta);
            if (data != null && !data.isEmpty()) {
                codec.rebuildAffixLore(item, data);
            }
            return;
        }

        applyRarityItemName(item.getType(), meta, data.rarity());

        Map<AffixType, Double> bonuses = aggregateItemBonuses(item, data);
        boolean hasStaticBonus = bonuses.keySet().stream().anyMatch(AffixType::isStaticAttribute);
        if (hasStaticBonus) {
            // 若原本沒有任何自訂 modifier，先補齊原版預設屬性以免覆寫掉原版攻擊力／護甲值
            if (!meta.hasAttributeModifiers()) {
                copyDefaultVanillaAttributes(item.getType(), meta);
            }
            EquipmentSlotGroup slotGroup = EquipCategory.resolveSlotGroup(item.getType());
            for (Map.Entry<AffixType, Double> entry : bonuses.entrySet()) {
                AffixType type = entry.getKey();
                double val = entry.getValue();
                if (!type.isStaticAttribute() || val <= 0.0) {
                    continue;
                }
                applyStaticModifier(meta, type, val, slotGroup);
            }
        }

        item.setItemMeta(meta);
        codec.rebuildAffixLore(item, data);
    }

    /**
     * 以 Paper 原生 {@code itemName} 將原版翻譯名稱染成詞綴稀有度顏色；
     * 若玩家已在鐵砧自訂名稱（或為自訂顯示名稱之 Slimefun 裝備），則完整保留不覆蓋。
     */
    private static void applyRarityItemName(Material material, ItemMeta meta, AffixRarity rarity) {
        if (material == null || meta == null || rarity == null || meta.hasDisplayName()) {
            return;
        }
        Component coloredName = Component.translatable(material.translationKey())
                .color(rarity.toAdventureColor())
                .decoration(TextDecoration.ITALIC, false);
        meta.itemName(coloredName);
    }

    public boolean isInsuredBroken(ItemStack item) {
        if (plugin.getSpecialEnchantManager() == null) {
            return false;
        }
        return plugin.getSpecialEnchantManager().getUtil().isInsuredBroken(item);
    }

    private void removeAffixModifiers(ItemMeta meta) {
        Multimap<Attribute, AttributeModifier> existing = meta.getAttributeModifiers();
        if (existing == null || existing.isEmpty()) {
            return;
        }
        List<Map.Entry<Attribute, AttributeModifier>> toRemove = new ArrayList<>();
        for (Map.Entry<Attribute, AttributeModifier> e : existing.entries()) {
            NamespacedKey key = e.getValue().getKey();
            if (key != null && key.getKey().startsWith(MODIFIER_PREFIX)) {
                toRemove.add(e);
            }
        }
        for (Map.Entry<Attribute, AttributeModifier> e : toRemove) {
            meta.removeAttributeModifier(e.getKey(), e.getValue());
        }
    }

    private void copyDefaultVanillaAttributes(Material material, ItemMeta meta) {
        try {
            Multimap<Attribute, AttributeModifier> defaults = material.getDefaultAttributeModifiers();
            if (defaults != null && !defaults.isEmpty()) {
                for (Map.Entry<Attribute, AttributeModifier> e : defaults.entries()) {
                    meta.addAttributeModifier(e.getKey(), e.getValue());
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void applyStaticModifier(ItemMeta meta, AffixType type, double value, EquipmentSlotGroup slotGroup) {
        Attribute attribute = resolveAttribute(type);
        if (attribute == null) {
            return;
        }
        AttributeModifier.Operation op = (type.isPercentage() && type != AffixType.SWIM_SPEED)
                ? AttributeModifier.Operation.ADD_SCALAR
                : AttributeModifier.Operation.ADD_NUMBER;
        double amount = type.isPercentage() ? (value / 100.0) : value;
        NamespacedKey key = new NamespacedKey(plugin, buildModifierKeyName(slotGroup, type));
        meta.addAttributeModifier(attribute, new AttributeModifier(key, amount, op, slotGroup));
    }

    /**
     * 將裝備部位納入 Modifier Key，避免 Paper 26.3 下多件同詞綴護甲互蓋失效。
     */
    static String buildModifierKeyName(EquipmentSlotGroup slotGroup, AffixType type) {
        String slot = (slotGroup == null) ? "mainhand" : slotGroup.toString().toLowerCase(Locale.ROOT);
        slot = slot.replaceAll("[^a-z0-9_.-]", "_");
        return MODIFIER_PREFIX + slot + "_" + type.getId();
    }

    private static final Set<String> KNOWN_SLOT_SEGMENTS = Set.of(
            "head_", "chest_", "legs_", "feet_", "mainhand_", "offhand_", "hand_", "armor_", "any_"
    );

    static boolean isLegacyUnslottedKey(String keyName) {
        if (keyName == null || !keyName.startsWith(MODIFIER_PREFIX)) {
            return false;
        }
        String rest = keyName.substring(MODIFIER_PREFIX.length());
        for (String prefix : KNOWN_SLOT_SEGMENTS) {
            if (rest.startsWith(prefix)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 檢查物品是否仍帶有舊版「未含部位」的 {@code sfu_affix_*} 修飾符，或尚未補上稀有度彩色名稱。
     */
    public boolean needsResync(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        AffixData data = codec.read(item);
        if (data == null || data.isEmpty()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        if (!meta.hasDisplayName() && !meta.hasItemName()) {
            return true;
        }
        Multimap<Attribute, AttributeModifier> existing = meta.getAttributeModifiers();
        if (existing != null) {
            for (AttributeModifier mod : existing.values()) {
                NamespacedKey key = mod.getKey();
                if (key != null && isLegacyUnslottedKey(key.getKey())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 彙總玩家目前穿戴 6 部位（主手／副手／4 件護甲）的所有詞綴＋寶石加成（套用全身上限）。
     */
    public Map<AffixType, Double> computeEquippedAffixTotals(org.bukkit.entity.Player player) {
        Map<AffixType, Double> totals = new EnumMap<>(AffixType.class);
        if (player == null) {
            return totals;
        }
        var inv = player.getInventory();
        ItemStack[] equipped = {
                inv.getItemInMainHand(),
                inv.getItemInOffHand(),
                inv.getHelmet(),
                inv.getChestplate(),
                inv.getLeggings(),
                inv.getBoots()
        };
        for (ItemStack item : equipped) {
            if (item == null || item.getType().isAir() || isInsuredBroken(item)) {
                continue;
            }
            AffixData data = codec.read(item);
            if (data == null || data.isEmpty()) {
                continue;
            }
            Map<AffixType, Double> single = aggregateItemBonuses(item, data);
            for (Map.Entry<AffixType, Double> e : single.entrySet()) {
                totals.merge(e.getKey(), e.getValue(), Double::sum);
            }
        }
        for (Map.Entry<AffixType, Double> entry : totals.entrySet()) {
            entry.setValue(config.clampToCap(entry.getKey(), entry.getValue()));
        }
        return totals;
    }

    private static Attribute resolveAttribute(AffixType type) {
        return switch (type) {
            case SHARP -> Attribute.ATTACK_DAMAGE;
            case SWIFT_STRIKE -> Attribute.ATTACK_SPEED;
            case VITALITY -> Attribute.MAX_HEALTH;
            case IRONCLAD -> Attribute.ARMOR;
            case TOUGH_SKIN -> Attribute.ARMOR_TOUGHNESS;
            case KNOCKBACK_RESIST -> Attribute.KNOCKBACK_RESISTANCE;
            case STRIDE -> Attribute.MOVEMENT_SPEED;
            case HASTE_MINE -> Attribute.MINING_EFFICIENCY;
            case REACH_BOOST -> Attribute.BLOCK_INTERACTION_RANGE;
            case ATTACK_REACH -> Attribute.ENTITY_INTERACTION_RANGE;
            case SWIM_SPEED -> Attribute.WATER_MOVEMENT_EFFICIENCY;
            case OXYGEN_BONUS -> Attribute.OXYGEN_BONUS;
            case STEP_HEIGHT -> Attribute.STEP_HEIGHT;
            case JUMP_POWER -> Attribute.JUMP_STRENGTH;
            default -> null;
        };
    }
}
