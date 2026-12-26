package com.kubryan.sfutilitybridge.inscription;

import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ArmorSlot;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.InscriptionData;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.SpecialArmorKind;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationError;
import com.kubryan.sfutilitybridge.inscription.SoulInscriptionModels.ValidationResult;
import com.kubryan.sfutilitybridge.lore.LoreSectionCoordinator;
import com.kubryan.sfutilitybridge.planner.MaterialKey;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.ProtectionType;
import io.github.thebusybiscuit.slimefun4.core.attributes.ProtectiveArmor;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.ElytraCap;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.EnderBoots;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.FarmerShoes;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.LongFallBoots;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.Parachute;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.RainbowArmorPiece;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.SlimefunArmorPiece;
import io.github.thebusybiscuit.slimefun4.implementation.items.armor.StomperBoots;
import io.github.thebusybiscuit.slimefun4.implementation.items.electric.gadgets.JetBoots;
import io.github.thebusybiscuit.slimefun4.implementation.items.electric.gadgets.Jetpack;
import io.github.thebusybiscuit.slimefun4.implementation.items.electric.gadgets.SolarHelmet;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 鑄魂銘刻台規則檢核、PDC 讀寫與 Lore 產生引擎。
 */
public final class SoulInscriptionRules {

    private SoulInscriptionRules() {
    }

    /**
     * 純邏輯離線規則校驗（供 JUnit 5 單元測試與執行期共用）。
     */
    public static ValidationResult validatePure(
            @Nullable ArmorSlot baseSlot,
            boolean baseIsSlimefun,
            @Nullable String existingBaseSourceId,
            @Nullable ArmorSlot sourceSlot,
            @Nullable String sourceId,
            @Nullable String sourceDisplayName,
            boolean sourceBlacklisted,
            boolean sourceHasSupportedEffect,
            @Nullable String sourceSetId,
            @Nullable String effectSummary
    ) {
        if (baseSlot == null) {
            return ValidationResult.fail(ValidationError.BASE_NOT_VANILLA_ARMOR,
                    "&c基底僅限原版四部位盔甲（頭盔／胸甲／護腿／靴子，不含鞘翅與武器工具）。");
        }
        if (baseIsSlimefun) {
            return ValidationResult.fail(ValidationError.BASE_IS_SLIMEFUN,
                    "&c基底必須是原版盔甲，不可使用 Slimefun 裝備作為基底。");
        }
        if (sourceId == null || sourceId.isBlank()) {
            return ValidationResult.fail(ValidationError.SOURCE_NOT_SLIMEFUN,
                    "&c效果來源必須是一件 Slimefun 盔甲，或 1 件原版鞘翅（僅配原版胸甲）。");
        }
        if (sourceSlot == null) {
            return ValidationResult.fail(ValidationError.SOURCE_NOT_ARMOR,
                    "&c效果來源僅限四部位 Slimefun 盔甲（含頭顱材質擴充頭盔）或純原版鞘翅。");
        }
        if (baseSlot != sourceSlot) {
            if (SoulInscriptionModels.isElytraGliderSource(sourceId)) {
                return ValidationResult.fail(ValidationError.SLOT_MISMATCH,
                        "&c裝備部位不符！原版鞘翅僅能與「原版胸甲」進行融合（目前基底為" + baseSlot.displayName() + "）。");
            }
            return ValidationResult.fail(ValidationError.SLOT_MISMATCH,
                    "&c裝備部位不符！原版" + baseSlot.displayName() + "只能銘刻 Slimefun " + baseSlot.displayName()
                            + "（目前來源為" + sourceSlot.displayName() + "）。");
        }
        if (sourceBlacklisted) {
            return ValidationResult.fail(ValidationError.SOURCE_BLACKLISTED,
                    "&c此 Slimefun 盔甲位於禁止銘刻黑名單（噴射裝／太空衣／彩虹裝，或 SlimeTinker／FoxyMachines／Obsidian-Armor 等自訂事件甲）。");
        }
        if (!sourceHasSupportedEffect) {
            return ValidationResult.fail(ValidationError.SOURCE_NO_SUPPORTED_EFFECT,
                    "&c此 Slimefun 盔甲沒有可銘刻之標準盔甲效果（僅支援藥水盔甲、多重保護套裝與盤點內之特殊機能盔甲）。");
        }
        if (existingBaseSourceId != null && existingBaseSourceId.equalsIgnoreCase(sourceId)) {
            return ValidationResult.fail(ValidationError.SAME_EFFECT_ALREADY,
                    "&e此原版裝備已銘刻相同的來源效果，無須重複消耗材料。");
        }
        boolean willOverwrite = existingBaseSourceId != null && !existingBaseSourceId.isBlank();
        boolean willRemoveExistingElytra = willOverwrite
                && SoulInscriptionModels.isElytraGliderSource(existingBaseSourceId)
                && !SoulInscriptionModels.isElytraGliderSource(sourceId);
        String display = (sourceDisplayName != null && !sourceDisplayName.isBlank()) ? sourceDisplayName : sourceId;
        String summary = (effectSummary != null && !effectSummary.isBlank()) ? effectSummary : "標準盔甲效果";
        return ValidationResult.ok(baseSlot, sourceId.toUpperCase(Locale.ROOT), display, sourceSetId, summary,
                willOverwrite, willRemoveExistingElytra);
    }

    /**
     * 執行期完整驗證基底與來源裝備是否允許進行鑄魂銘刻（向下相容 4 參數重載）。
     */
    public static ValidationResult validateRuntimePair(
            Plugin plugin,
            @Nullable ItemStack baseItem,
            @Nullable ItemStack sourceItem,
            Set<String> extraBlacklist
    ) {
        return validateRuntimePair(plugin, baseItem, sourceItem, extraBlacklist, Set.of());
    }

    /**
     * 執行期完整驗證基底與來源裝備是否允許進行鑄魂銘刻（支援原版胸甲×原版鞘翅、頭顱擴充頭盔、多重保護與插件級黑名單）。
     */
    public static ValidationResult validateRuntimePair(
            Plugin plugin,
            @Nullable ItemStack baseItem,
            @Nullable ItemStack sourceItem,
            Set<String> extraBlacklist,
            Set<String> extraBlacklistAddons
    ) {
        if (baseItem == null || baseItem.getType().isAir()) {
            return ValidationResult.fail(ValidationError.BASE_MISSING, "&7請放入 1 件原版盔甲作為基底。");
        }
        if (sourceItem == null || sourceItem.getType().isAir()) {
            return ValidationResult.fail(ValidationError.SOURCE_MISSING, "&7請放入 1 件同部位 Slimefun 盔甲，或 1 件原版鞘翅（配胸甲）。");
        }

        ArmorSlot baseSlot = ArmorSlot.fromArmorMaterial(baseItem.getType());
        boolean baseIsSf = SlimefunItem.getByItem(baseItem) != null;
        InscriptionData existing = readInscription(plugin, baseItem);

        SlimefunItem sourceSf = SlimefunItem.getByItem(sourceItem);

        // 1. 原版鞘翅（嚴格排除 Slimefun 特殊鞘翅，避免遺失靈魂綁定／充能等專屬能力）
        if (sourceItem.getType() == Material.ELYTRA) {
            if (sourceSf != null) {
                return ValidationResult.fail(ValidationError.SOURCE_NOT_ARMOR,
                        "&c僅限純原版鞘翅作為滑翔來源（禁止使用 Slimefun 特殊鞘翅，避免遺失其專屬能力）。");
            }
            return validatePure(
                    baseSlot,
                    baseIsSf,
                    existing != null ? existing.sourceId() : null,
                    ArmorSlot.CHESTPLATE,
                    SoulInscriptionModels.ELYTRA_GLIDER_SOURCE_ID,
                    SoulInscriptionModels.ELYTRA_GLIDER_DISPLAY_NAME,
                    false,
                    true,
                    null,
                    "原版鞘翅滑翔＋煙火推進（原生 GLIDER）"
            );
        }

        if (sourceSf == null) {
            return ValidationResult.fail(ValidationError.SOURCE_NOT_SLIMEFUN,
                    "&c右側效果來源必須是 Slimefun 盔甲，或 1 件原版鞘翅（配原版胸甲）。");
        }

        boolean isArmorOrProtective = (sourceSf instanceof SlimefunArmorPiece) || (sourceSf instanceof ProtectiveArmor);
        ArmorSlot sourceSlot = ArmorSlot.fromSourceMaterial(sourceItem.getType(), true, isArmorOrProtective);
        boolean blacklisted = isBlacklistedSlimefunItem(sourceSf, extraBlacklist, extraBlacklistAddons);
        EnumSet<SpecialArmorKind> specials = detectSpecialKinds(sourceSf);
        boolean hasPotion = hasValidPotionEffects(sourceSf);
        boolean supported = !blacklisted && (hasPotion || !specials.isEmpty());
        String setId = resolveSetId(sourceSf, specials);
        String displayName = MaterialKey.stripColors(sourceSf.getItemName());
        String summary = buildEffectSummary(sourceSf, specials, hasPotion, setId);

        return validatePure(
                baseSlot,
                baseIsSf,
                existing != null ? existing.sourceId() : null,
                sourceSlot,
                sourceSf.getId(),
                displayName,
                blacklisted,
                supported,
                setId,
                summary
        );
    }

    public static boolean isBlacklistedSlimefunItem(@Nullable SlimefunItem sfItem, @Nullable Set<String> extraBlacklist) {
        return isBlacklistedSlimefunItem(sfItem, extraBlacklist, Set.of());
    }

    public static boolean isBlacklistedSlimefunItem(
            @Nullable SlimefunItem sfItem,
            @Nullable Set<String> extraBlacklist,
            @Nullable Set<String> extraBlacklistAddons
    ) {
        if (sfItem == null) {
            return true;
        }
        if (sfItem instanceof Jetpack
                || sfItem instanceof JetBoots
                || sfItem instanceof Parachute
                || sfItem instanceof RainbowArmorPiece) {
            return true;
        }
        if (SoulInscriptionModels.isBlacklistedId(sfItem.getId(), extraBlacklist)) {
            return true;
        }
        String addonName = (sfItem.getAddon() != null) ? sfItem.getAddon().getName() : null;
        return SoulInscriptionModels.isBlacklistedAddon(addonName, sfItem.getClass().getName(), extraBlacklistAddons);
    }

    public static boolean hasValidPotionEffects(@Nullable SlimefunItem sfItem) {
        if (!(sfItem instanceof SlimefunArmorPiece armorPiece)) {
            return false;
        }
        PotionEffect[] effects = armorPiece.getPotionEffects();
        return effects != null && effects.length > 0;
    }

    /**
     * 完整偵測單件 Slimefun 盔甲同時具備的所有特殊機能／多重保護旗標
     * （例如 InfinityExpansion 無盡王冠同時帶 RADIATION + BEES + FLYING_INTO_WALL，絕不遺漏任一項）。
     */
    public static EnumSet<SpecialArmorKind> detectSpecialKinds(@Nullable SlimefunItem sfItem) {
        EnumSet<SpecialArmorKind> kinds = EnumSet.noneOf(SpecialArmorKind.class);
        if (sfItem == null) {
            return kinds;
        }
        if (sfItem instanceof FarmerShoes) kinds.add(SpecialArmorKind.FARMER_SHOES);
        if (sfItem instanceof StomperBoots) kinds.add(SpecialArmorKind.STOMPER_BOOTS);
        if (sfItem instanceof EnderBoots) kinds.add(SpecialArmorKind.ENDER_BOOTS);
        if (sfItem instanceof LongFallBoots) kinds.add(SpecialArmorKind.LONG_FALL_BOOTS);
        if (sfItem instanceof SolarHelmet) kinds.add(SpecialArmorKind.SOLAR_HELMET);
        if (sfItem instanceof ElytraCap) kinds.add(SpecialArmorKind.ELYTRA_CAP);

        if (sfItem instanceof ProtectiveArmor pa) {
            ProtectionType[] types = pa.getProtectionTypes();
            if (types != null) {
                for (ProtectionType pt : types) {
                    if (pt == ProtectionType.RADIATION) kinds.add(SpecialArmorKind.HAZMAT_SET);
                    else if (pt == ProtectionType.BEES) kinds.add(SpecialArmorKind.BEE_SET);
                    else if (pt == ProtectionType.FLYING_INTO_WALL) kinds.add(SpecialArmorKind.ELYTRA_CAP);
                }
            }
        }
        return kinds;
    }

    public static SpecialArmorKind detectSpecialKind(@Nullable SlimefunItem sfItem) {
        EnumSet<SpecialArmorKind> kinds = detectSpecialKinds(sfItem);
        return kinds.isEmpty() ? SpecialArmorKind.NONE : kinds.iterator().next();
    }

    public static @Nullable String resolveSetId(@Nullable SlimefunItem sfItem, EnumSet<SpecialArmorKind> specials) {
        if (sfItem instanceof ProtectiveArmor pa && pa.isFullSetRequired() && pa.getArmorSetId() != null) {
            return pa.getArmorSetId().toString();
        }
        if (specials != null && specials.contains(SpecialArmorKind.HAZMAT_SET)) {
            return "slimefun:hazmat_suit";
        }
        if (specials != null && specials.contains(SpecialArmorKind.BEE_SET)) {
            return "slimefun:bee_armor";
        }
        return null;
    }

    public static @Nullable String resolveSetId(@Nullable SlimefunItem sfItem, SpecialArmorKind special) {
        EnumSet<SpecialArmorKind> set = (special != null && special != SpecialArmorKind.NONE)
                ? EnumSet.of(special)
                : EnumSet.noneOf(SpecialArmorKind.class);
        return resolveSetId(sfItem, set);
    }

    public static String friendlySetLabel(@Nullable String setId) {
        if (setId == null || setId.isBlank()) {
            return "";
        }
        String lower = setId.toLowerCase(Locale.ROOT);
        if (lower.contains("hazmat")) return "防化套裝 4件";
        if (lower.contains("bee")) return "養蜂套裝 4件";
        if (lower.contains("infinity")) return "無盡套裝 4件";
        int colon = setId.indexOf(':');
        return (colon >= 0 && colon + 1 < setId.length()) ? setId.substring(colon + 1) : setId;
    }

    private static String buildEffectSummary(
            SlimefunItem sfItem,
            EnumSet<SpecialArmorKind> specials,
            boolean hasPotion,
            @Nullable String setId
    ) {
        List<String> parts = new ArrayList<>();
        if (hasPotion && sfItem instanceof SlimefunArmorPiece piece) {
            parts.add(piece.getPotionEffects().length + " 項常駐藥水");
        }
        boolean fullSetRequired = !(sfItem instanceof ProtectiveArmor pa) || pa.isFullSetRequired();
        String setHint = fullSetRequired ? "（需滿 4 件同套裝）" : "";
        if (specials.contains(SpecialArmorKind.HAZMAT_SET)) {
            parts.add("輻射免疫" + setHint);
        }
        if (specials.contains(SpecialArmorKind.BEE_SET)) {
            parts.add("蜜蜂蜇傷免疫" + setHint);
        }
        if (specials.contains(SpecialArmorKind.FARMER_SHOES)) parts.add("防踩壞耕地");
        if (specials.contains(SpecialArmorKind.STOMPER_BOOTS)) parts.add("摔落衝擊波");
        if (specials.contains(SpecialArmorKind.ENDER_BOOTS)) parts.add("終界珍珠免傷");
        if (specials.contains(SpecialArmorKind.LONG_FALL_BOOTS)) parts.add("摔落傷害免疫");
        if (specials.contains(SpecialArmorKind.SOLAR_HELMET)) parts.add("白天替背包 Slimefun 裝備充電");
        if (specials.contains(SpecialArmorKind.ELYTRA_CAP)) parts.add("鞘翅撞牆免傷");

        if (parts.isEmpty() && setId != null) {
            parts.add("套裝加成");
        }
        return String.join("＋", parts);
    }

    /**
     * 將銘刻元資料與單行 Lore 寫入原版盔甲複本（嚴格保留原版材質、屬性、耐久、附魔、改名與其他 Lore）；
     * 若來源為 {@link SoulInscriptionModels#ELYTRA_GLIDER_SOURCE_ID}，同步寫入 Paper 原生 {@code GLIDER} 組件，
     * 否則移除任何既有之 {@code GLIDER} 組件以維持單一銘刻槽互斥規則。
     */
    public static ItemStack applyInscription(Plugin plugin, ItemStack vanillaBase, InscriptionData data) {
        ItemStack out = vanillaBase.clone();
        out.setAmount(1);
        ItemMeta meta = out.getItemMeta();
        if (meta != null) {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(new NamespacedKey(plugin, SoulInscriptionModels.PDC_SOURCE_ID),
                    PersistentDataType.STRING, data.sourceId());
            pdc.set(new NamespacedKey(plugin, SoulInscriptionModels.PDC_SOURCE_NAME),
                    PersistentDataType.STRING, data.sourceDisplayName());
            NamespacedKey setKey = new NamespacedKey(plugin, SoulInscriptionModels.PDC_SET_ID);
            if (data.hasSet()) {
                pdc.set(setKey, PersistentDataType.STRING, data.setId());
            } else {
                pdc.remove(setKey);
            }
            out.setItemMeta(meta);
        }
        applyGliderComponent(out, SoulInscriptionModels.isElytraGliderSource(data.sourceId()));
        applyLoreLine(out, data);
        return out;
    }

    public static void applyGliderComponent(ItemStack item, boolean enableGlider) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        try {
            if (enableGlider) {
                item.setData(DataComponentTypes.GLIDER);
            } else if (item.getType() != Material.ELYTRA && item.hasData(DataComponentTypes.GLIDER)) {
                item.unsetData(DataComponentTypes.GLIDER);
            }
        } catch (Throwable ignored) {
            // 保護：離線測試或低版相容時安全略過 DataComponent
        }
    }

    public static void applyLoreLine(ItemStack item, InscriptionData data) {
        String setBadge = data.hasSet() ? " &8(" + friendlySetLabel(data.setId()) + ")" : "";
        Component line = BaseMenu.colorizeItemText("&3✦ 鑄魂銘刻：&b" + data.sourceDisplayName() + setBadge);
        LoreSectionCoordinator.replaceSection(item, LoreSectionCoordinator.Section.SOUL_INSCRIPTION, List.of(line));
    }

    public static @Nullable InscriptionData readInscription(Plugin plugin, @Nullable ItemStack item) {
        if (plugin == null || item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String sourceId = pdc.get(new NamespacedKey(plugin, SoulInscriptionModels.PDC_SOURCE_ID), PersistentDataType.STRING);
        if (sourceId == null || sourceId.isBlank()) {
            return null;
        }
        String name = pdc.get(new NamespacedKey(plugin, SoulInscriptionModels.PDC_SOURCE_NAME), PersistentDataType.STRING);
        String setId = pdc.get(new NamespacedKey(plugin, SoulInscriptionModels.PDC_SET_ID), PersistentDataType.STRING);
        return new InscriptionData(sourceId, (name != null && !name.isBlank()) ? name : sourceId, setId);
    }

    /**
     * 純邏輯套裝件數判定（支援實裝＋銘刻裝混穿滿 4 件）。
     */
    public static boolean hasFullSet(List<String> equippedSetIds, @Nullable String requiredSetId) {
        if (equippedSetIds == null || requiredSetId == null || requiredSetId.isBlank()) {
            return false;
        }
        int count = 0;
        for (String id : equippedSetIds) {
            if (requiredSetId.equalsIgnoreCase(id)) {
                count++;
            }
        }
        return count >= 4;
    }
}
