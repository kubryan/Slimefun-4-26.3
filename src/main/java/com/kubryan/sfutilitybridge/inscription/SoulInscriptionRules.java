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
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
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
                    "&c效果來源必須是一件 Slimefun 盔甲。");
        }
        if (sourceSlot == null) {
            return ValidationResult.fail(ValidationError.SOURCE_NOT_ARMOR,
                    "&c效果來源僅限四部位盔甲（頭盔／胸甲／護腿／靴子）。");
        }
        if (baseSlot != sourceSlot) {
            return ValidationResult.fail(ValidationError.SLOT_MISMATCH,
                    "&c裝備部位不符！原版" + baseSlot.displayName() + "只能銘刻 Slimefun " + baseSlot.displayName()
                            + "（目前來源為" + sourceSlot.displayName() + "）。");
        }
        if (sourceBlacklisted) {
            return ValidationResult.fail(ValidationError.SOURCE_BLACKLISTED,
                    "&c此 Slimefun 盔甲位於禁止銘刻黑名單中（噴射背包／噴射靴／降落傘／太空衣／彩虹裝等不可銘刻）。");
        }
        if (!sourceHasSupportedEffect) {
            return ValidationResult.fail(ValidationError.SOURCE_NO_SUPPORTED_EFFECT,
                    "&c此 Slimefun 盔甲沒有可銘刻之標準盔甲效果（僅支援藥水盔甲與盤點內之特殊機能盔甲）。");
        }
        if (existingBaseSourceId != null && existingBaseSourceId.equalsIgnoreCase(sourceId)) {
            return ValidationResult.fail(ValidationError.SAME_EFFECT_ALREADY,
                    "&e此原版裝備已銘刻相同的來源效果，無須重複消耗材料。");
        }
        boolean willOverwrite = existingBaseSourceId != null && !existingBaseSourceId.isBlank();
        String display = (sourceDisplayName != null && !sourceDisplayName.isBlank()) ? sourceDisplayName : sourceId;
        String summary = (effectSummary != null && !effectSummary.isBlank()) ? effectSummary : "標準盔甲效果";
        return ValidationResult.ok(baseSlot, sourceId.toUpperCase(Locale.ROOT), display, sourceSetId, summary, willOverwrite);
    }

    /**
     * 執行期完整驗證基底與來源裝備是否允許進行鑄魂銘刻。
     */
    public static ValidationResult validateRuntimePair(
            Plugin plugin,
            @Nullable ItemStack baseItem,
            @Nullable ItemStack sourceItem,
            Set<String> extraBlacklist
    ) {
        if (baseItem == null || baseItem.getType().isAir()) {
            return ValidationResult.fail(ValidationError.BASE_MISSING, "&7請放入 1 件原版盔甲作為基底。");
        }
        if (sourceItem == null || sourceItem.getType().isAir()) {
            return ValidationResult.fail(ValidationError.SOURCE_MISSING, "&7請放入 1 件同部位 Slimefun 盔甲作為效果來源。");
        }

        ArmorSlot baseSlot = ArmorSlot.fromArmorMaterial(baseItem.getType());
        boolean baseIsSf = SlimefunItem.getByItem(baseItem) != null;
        InscriptionData existing = readInscription(plugin, baseItem);

        SlimefunItem sourceSf = SlimefunItem.getByItem(sourceItem);
        if (sourceSf == null) {
            return ValidationResult.fail(ValidationError.SOURCE_NOT_SLIMEFUN, "&c右側效果來源必須是 Slimefun 盔甲。");
        }

        ArmorSlot sourceSlot = ArmorSlot.fromArmorMaterial(sourceItem.getType());
        boolean blacklisted = isBlacklistedSlimefunItem(sourceSf, extraBlacklist);
        SpecialArmorKind special = detectSpecialKind(sourceSf);
        boolean hasPotion = hasValidPotionEffects(sourceSf);
        boolean supported = !blacklisted && (hasPotion || special != SpecialArmorKind.NONE);
        String setId = resolveSetId(sourceSf, special);
        String displayName = MaterialKey.stripColors(sourceSf.getItemName());
        String summary = buildEffectSummary(sourceSf, special, hasPotion, setId);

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
        if (sfItem == null) {
            return true;
        }
        if (sfItem instanceof Jetpack
                || sfItem instanceof JetBoots
                || sfItem instanceof Parachute
                || sfItem instanceof RainbowArmorPiece) {
            return true;
        }
        return SoulInscriptionModels.isBlacklistedId(sfItem.getId(), extraBlacklist);
    }

    public static boolean hasValidPotionEffects(@Nullable SlimefunItem sfItem) {
        if (!(sfItem instanceof SlimefunArmorPiece armorPiece)) {
            return false;
        }
        PotionEffect[] effects = armorPiece.getPotionEffects();
        return effects != null && effects.length > 0;
    }

    public static SpecialArmorKind detectSpecialKind(@Nullable SlimefunItem sfItem) {
        if (sfItem == null) {
            return SpecialArmorKind.NONE;
        }
        if (sfItem instanceof FarmerShoes) return SpecialArmorKind.FARMER_SHOES;
        if (sfItem instanceof StomperBoots) return SpecialArmorKind.STOMPER_BOOTS;
        if (sfItem instanceof EnderBoots) return SpecialArmorKind.ENDER_BOOTS;
        if (sfItem instanceof LongFallBoots) return SpecialArmorKind.LONG_FALL_BOOTS;
        if (sfItem instanceof SolarHelmet) return SpecialArmorKind.SOLAR_HELMET;
        if (sfItem instanceof ElytraCap) return SpecialArmorKind.ELYTRA_CAP;

        if (sfItem instanceof ProtectiveArmor pa) {
            for (ProtectionType pt : pa.getProtectionTypes()) {
                if (pt == ProtectionType.RADIATION) return SpecialArmorKind.HAZMAT_SET;
                if (pt == ProtectionType.BEES) return SpecialArmorKind.BEE_SET;
                if (pt == ProtectionType.FLYING_INTO_WALL) return SpecialArmorKind.ELYTRA_CAP;
            }
        }
        return SpecialArmorKind.NONE;
    }

    public static @Nullable String resolveSetId(@Nullable SlimefunItem sfItem, SpecialArmorKind special) {
        if (sfItem instanceof ProtectiveArmor pa && pa.isFullSetRequired() && pa.getArmorSetId() != null) {
            return pa.getArmorSetId().toString();
        }
        if (special == SpecialArmorKind.HAZMAT_SET) {
            return "slimefun:hazmat_suit";
        }
        if (special == SpecialArmorKind.BEE_SET) {
            return "slimefun:bee_armor";
        }
        return null;
    }

    public static String friendlySetLabel(@Nullable String setId) {
        if (setId == null || setId.isBlank()) {
            return "";
        }
        String lower = setId.toLowerCase(Locale.ROOT);
        if (lower.contains("hazmat")) return "防化套裝 4件";
        if (lower.contains("bee")) return "養蜂套裝 4件";
        int colon = setId.indexOf(':');
        return (colon >= 0 && colon + 1 < setId.length()) ? setId.substring(colon + 1) : setId;
    }

    private static String buildEffectSummary(
            SlimefunItem sfItem,
            SpecialArmorKind special,
            boolean hasPotion,
            @Nullable String setId
    ) {
        List<String> parts = new ArrayList<>();
        if (hasPotion && sfItem instanceof SlimefunArmorPiece piece) {
            parts.add(piece.getPotionEffects().length + " 項常駐藥水");
        }
        switch (special) {
            case HAZMAT_SET -> parts.add("輻射免疫（需滿 4 件同套裝）");
            case BEE_SET -> parts.add("蜜蜂蜇傷免疫（需滿 4 件同套裝）");
            case FARMER_SHOES -> parts.add("防踩壞耕地");
            case STOMPER_BOOTS -> parts.add("摔落衝擊波");
            case ENDER_BOOTS -> parts.add("終界珍珠免傷");
            case LONG_FALL_BOOTS -> parts.add("摔落傷害免疫");
            case SOLAR_HELMET -> parts.add("白天替背包 Slimefun 裝備充電");
            case ELYTRA_CAP -> parts.add("鞘翅撞牆免傷");
            case NONE -> {
            }
        }
        if (parts.isEmpty() && setId != null) {
            parts.add("套裝加成");
        }
        return String.join("＋", parts);
    }

    /**
     * 將銘刻元資料與單行 Lore 寫入原版盔甲複本（嚴格保留原版材質、屬性、耐久、附魔、改名與其他 Lore）。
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
        applyLoreLine(out, data);
        return out;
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
