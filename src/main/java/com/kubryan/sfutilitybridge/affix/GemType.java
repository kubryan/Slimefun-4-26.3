package com.kubryan.sfutilitybridge.affix;

import org.bukkit.Material;

import java.util.Locale;

/**
 * 一期 4 種固定數值寶石（無 UUID，完全可堆疊）：
 * <ul>
 *     <li>{@link #RUBY}：紅寶石（近戰／遠程→傷害；護甲／盾牌→生命；工具→挖掘效率）</li>
 *     <li>{@link #SAPPHIRE}：藍寶石（近戰／遠程→爆擊；護甲／盾牌→護甲；工具→經驗加成）</li>
 *     <li>{@link #TOPAZ}：黃玉（近戰／遠程→攻速／破甲；護甲／盾牌→護甲韌性；工具→幸運產出）</li>
 *     <li>{@link #AMETHYST_GEM}：紫晶石（近戰／遠程→吸血／狙擊；護甲／盾牌→閃避／抗擊退；工具→耐久節省）</li>
 * </ul>
 */
public enum GemType {
    RUBY("ruby", "紅寶石", "&c", Material.RED_DYE, "◆"),
    SAPPHIRE("sapphire", "藍寶石", "&9", Material.LAPIS_LAZULI, "◆"),
    TOPAZ("topaz", "黃玉", "&e", Material.HONEYCOMB, "◆"),
    AMETHYST_GEM("amethyst_gem", "紫晶石", "&d", Material.AMETHYST_SHARD, "◆");

    private final String id;
    private final String displayName;
    private final String colorCode;
    private final Material material;
    private final String icon;

    GemType(String id, String displayName, String colorCode, Material material, String icon) {
        this.id = id;
        this.displayName = displayName;
        this.colorCode = colorCode;
        this.material = material;
        this.icon = icon;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getColorCode() {
        return colorCode;
    }

    public Material getMaterial() {
        return material;
    }

    public String getIcon() {
        return icon;
    }

    /**
     * 依據裝備分類決定此寶石提供的對應詞綴類型。
     */
    public AffixType resolveAffixFor(EquipCategory category) {
        if (category == null) {
            return AffixType.SHARP;
        }
        return switch (this) {
            case RUBY -> switch (category) {
                case MELEE -> AffixType.SHARP;
                case RANGED -> AffixType.POWER_DRAW;
                case ARMOR, SHIELD, ACCESSORY -> AffixType.VITALITY;
                case TOOL -> AffixType.HASTE_MINE;
            };
            case SAPPHIRE -> switch (category) {
                case MELEE, RANGED, ACCESSORY -> AffixType.CRIT_CHANCE;
                case ARMOR, SHIELD -> AffixType.IRONCLAD;
                case TOOL -> AffixType.EXP_HUNTER;
            };
            case TOPAZ -> switch (category) {
                case MELEE -> AffixType.SWIFT_STRIKE;
                case RANGED -> AffixType.ARMOR_PIERCE;
                case ARMOR, ACCESSORY -> AffixType.TOUGH_SKIN;
                case SHIELD -> AffixType.SHIELD_BASH;
                case TOOL -> AffixType.FORTUNE_TOUCH;
            };
            case AMETHYST_GEM -> switch (category) {
                case MELEE -> AffixType.LIFESTEAL;
                case RANGED -> AffixType.SNIPER;
                case ARMOR, ACCESSORY -> AffixType.DODGE;
                case SHIELD -> AffixType.AEGIS_WARD;
                case TOOL -> AffixType.DURABLE_EDGE;
            };
        };
    }

    /**
     * 依裝備分類與純度計算固定數值（受全域倍率縮放，無隨機浮動，確保同純度寶石可堆疊）。
     */
    public double computeValue(EquipCategory category, GemPurity purity, double globalMultiplier) {
        AffixType target = resolveAffixFor(category);
        double mult = (purity != null ? purity.getValueFactor() : 1.0) * Math.max(0.05, globalMultiplier);
        double mid = (target.getBaseMin() + target.getBaseMax()) * 0.5;
        double raw = mid * mult;
        return Math.round(raw * 10.0) / 10.0;
    }

    public static GemType fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (GemType type : values()) {
            if (type.id.equals(key) || type.name().equalsIgnoreCase(key)) {
                return type;
            }
        }
        return null;
    }
}
