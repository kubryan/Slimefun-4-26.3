package com.kubryan.sfutilitybridge.affix;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 38 種裝備詞綴定義（確保各類裝備與戰鬥飾品皆具備豐富且受 caps 管制的屬性組合）。
 */
public enum AffixType {

    // ===== 靜態屬性類（寫入 sfu_affix_* AttributeModifier） =====
    SHARP("sharp", "鋒銳", "+%s 近戰傷害", false, true, 1.0, 4.0, "attack_damage",
            EnumSet.of(EquipCategory.MELEE)),
    SWIFT_STRIKE("swift_strike", "迅擊", "+%s%% 攻擊速度", true, true, 6.0, 24.0, "attack_speed",
            EnumSet.of(EquipCategory.MELEE)),
    VITALITY("vitality", "生機", "+%s 最大生命", false, true, 2.0, 6.0, "max_health",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD, EquipCategory.ACCESSORY)),
    IRONCLAD("ironclad", "鐵壁", "+%s 護甲值", false, true, 1.0, 4.0, "armor",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD)),
    TOUGH_SKIN("tough_skin", "堅韌", "+%s 護甲韌性", false, true, 1.0, 3.0, "armor_toughness",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.ACCESSORY)),
    KNOCKBACK_RESIST("knockback_resist", "穩重", "+%s%% 抗擊退", true, true, 8.0, 25.0, "knockback_resistance",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD)),
    STRIDE("stride", "疾步", "+%s%% 移動速度", true, true, 5.0, 18.0, "movement_speed",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.ACCESSORY)),
    HASTE_MINE("haste_mine", "神速掘進", "+%s%% 挖掘效率", true, true, 12.0, 45.0, "mining_efficiency",
            EnumSet.of(EquipCategory.TOOL)),
    REACH_BOOST("reach_boost", "長臂", "+%s 交互距離", false, true, 0.5, 2.0, "block_reach",
            EnumSet.of(EquipCategory.TOOL)),
    ATTACK_REACH("attack_reach", "長槍突刺", "+%s 攻擊距離", false, true, 0.3, 1.0, "attack_reach",
            EnumSet.of(EquipCategory.MELEE)),
    SWIM_SPEED("swim_speed", "順流疾泳", "+%s%% 水中速度", true, true, 15.0, 45.0, "swim_speed",
            EnumSet.of(EquipCategory.ARMOR)),
    OXYGEN_BONUS("oxygen_bonus", "深海肺活", "+%s 水下閉氣", false, true, 1.0, 3.0, "oxygen_bonus",
            EnumSet.of(EquipCategory.ARMOR)),
    STEP_HEIGHT("step_height", "踏山如履", "+%s 跨階高度", false, true, 0.4, 0.5, "step_height",
            EnumSet.of(EquipCategory.ARMOR)),
    JUMP_POWER("jump_power", "凌空飛躍", "+%s%% 跳躍高度", true, true, 8.0, 20.0, "jump_power",
            EnumSet.of(EquipCategory.ARMOR)),

    // ===== 事件觸發類（由 AffixCombatListener 與快取處理） =====
    CRIT_CHANCE("crit_chance", "致命一擊", "+%s%% 爆擊機率", true, false, 6.0, 22.0, "crit_chance",
            EnumSet.of(EquipCategory.MELEE, EquipCategory.RANGED, EquipCategory.ACCESSORY)),
    LIFESTEAL("lifesteal", "嗜血", "+%s%% 攻擊吸血", true, false, 3.0, 12.0, "lifesteal",
            EnumSet.of(EquipCategory.MELEE)),
    EXECUTE("execute", "處決", "對低血量目標 +%s%% 傷害", true, false, 10.0, 32.0, "execute_bonus",
            EnumSet.of(EquipCategory.MELEE)),
    CLEAVE("cleave", "橫掃濺射", "+%s%% 範圍濺射傷害", true, false, 15.0, 40.0, "cleave_ratio",
            EnumSet.of(EquipCategory.MELEE)),
    ARMOR_PIERCE("armor_pierce", "破甲", "+%s%% 無視防禦增傷", true, false, 8.0, 26.0, "armor_pierce",
            EnumSet.of(EquipCategory.MELEE, EquipCategory.RANGED)),
    POWER_DRAW("power_draw", "強弓", "+%s%% 遠程傷害", true, false, 8.0, 28.0, "ranged_damage",
            EnumSet.of(EquipCategory.RANGED)),
    MULTISHOT_CHANCE("multishot_chance", "連射", "+%s%% 機率額外射出一箭", true, false, 8.0, 25.0, "multishot_chance",
            EnumSet.of(EquipCategory.RANGED)),
    SNIPER("sniper", "狙擊", "遠距命中 +%s%% 傷害", true, false, 10.0, 30.0, "sniper_bonus",
            EnumSet.of(EquipCategory.RANGED)),
    DODGE("dodge", "閃避", "+%s%% 機率閃避攻擊", true, false, 3.0, 10.0, "dodge_chance",
            EnumSet.of(EquipCategory.ARMOR)),
    THORNS_AFFIX("thorns_affix", "荊棘反震", "受擊反彈 %s%% 傷害", true, false, 6.0, 18.0, "thorns_reflect",
            EnumSet.of(EquipCategory.ARMOR)),
    SHIELD_BASH("shield_bash", "盾反震盪", "格擋反擊 %s 點傷害並擊退", false, false, 2.0, 6.0, "shield_bash",
            EnumSet.of(EquipCategory.SHIELD)),
    AEGIS_WARD("aegis_ward", "神盾庇護", "+%s%% 格擋減傷與回血", true, false, 8.0, 24.0, "aegis_ward",
            EnumSet.of(EquipCategory.SHIELD)),
    EXP_HUNTER("exp_hunter", "博學", "+%s%% 採礦／擊殺經驗", true, false, 10.0, 35.0, "exp_bonus",
            EnumSet.of(EquipCategory.TOOL, EquipCategory.ACCESSORY)),
    FORTUNE_TOUCH("fortune_touch", "幸運之手", "+%s%% 機率額外產出礦物", true, false, 6.0, 20.0, "fortune_touch",
            EnumSet.of(EquipCategory.TOOL)),
    DURABLE_EDGE("durable_edge", "不朽鋒刃", "+%s%% 機率不消耗耐久", true, false, 10.0, 30.0, "durable_edge",
            EnumSet.of(EquipCategory.TOOL)),
    BOSS_SLAYER("boss_slayer", "屠王殺意", "對高階菁英與王怪 +%s%% 傷害", true, false, 8.0, 25.0, "boss_slayer",
            EnumSet.of(EquipCategory.MELEE, EquipCategory.RANGED, EquipCategory.ACCESSORY)),
    FIRST_STRIKE("first_strike", "先聲奪人", "對滿血目標 +%s%% 傷害", true, false, 12.0, 30.0, "first_strike",
            EnumSet.of(EquipCategory.MELEE, EquipCategory.RANGED)),
    ARROW_VELOCITY("arrow_velocity", "破空之矢", "+%s%% 箭矢初速", true, false, 10.0, 25.0, "arrow_velocity",
            EnumSet.of(EquipCategory.RANGED)),
    SOUL_HARVEST("soul_harvest", "汲魂者", "擊殺敵對怪回復 %s 生命", false, false, 1.5, 4.0, "soul_harvest",
            EnumSet.of(EquipCategory.MELEE, EquipCategory.ACCESSORY)),
    FIRE_WARD("fire_ward", "烈焰護佑", "減少 %s%% 火焰／岩漿傷害", true, false, 10.0, 25.0, "fire_ward",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD)),
    PROJECTILE_WARD("projectile_ward", "矢盾防護", "減少 %s%% 投射物傷害", true, false, 8.0, 22.0, "projectile_ward",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD)),
    BLAST_WARD("blast_ward", "防爆裝甲", "減少 %s%% 爆炸傷害", true, false, 10.0, 24.0, "blast_ward",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.SHIELD)),
    REGEN_AURA("regen_aura", "生生不息", "每 2 秒回復 %s 生命", false, false, 0.3, 1.0, "regen_aura",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.ACCESSORY)),
    DEBUFF_RESIST("debuff_resist", "淨化體質", "%s%% 機率抵銷負面狀態", true, false, 12.0, 30.0, "debuff_resist",
            EnumSet.of(EquipCategory.ARMOR, EquipCategory.ACCESSORY));

    private final String id;
    private final String displayName;
    private final String formatTemplate;
    private final boolean percentage;
    private final boolean staticAttribute;
    private final double baseMin;
    private final double baseMax;
    private final String capKey;
    private final Set<EquipCategory> categories;

    AffixType(
            String id,
            String displayName,
            String formatTemplate,
            boolean percentage,
            boolean staticAttribute,
            double baseMin,
            double baseMax,
            String capKey,
            Set<EquipCategory> categories
    ) {
        this.id = id;
        this.displayName = displayName;
        this.formatTemplate = formatTemplate;
        this.percentage = percentage;
        this.staticAttribute = staticAttribute;
        this.baseMin = baseMin;
        this.baseMax = baseMax;
        this.capKey = capKey;
        this.categories = categories;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isPercentage() {
        return percentage;
    }

    public boolean isStaticAttribute() {
        return staticAttribute;
    }

    public double getBaseMin() {
        return baseMin;
    }

    public double getBaseMax() {
        return baseMax;
    }

    public String getCapKey() {
        return capKey;
    }

    public Set<EquipCategory> getCategories() {
        return categories;
    }

    /**
     * 檢查此詞綴是否適用於指定裝備分類與具體材質（例如疾步僅限靴子）。
     */
    public boolean supports(EquipCategory category, Material material) {
        if (category == null || !categories.contains(category)) {
            return false;
        }
        if ((this == STRIDE || this == SWIM_SPEED || this == STEP_HEIGHT || this == JUMP_POWER)
                && category == EquipCategory.ARMOR && material != null && !EquipCategory.isBoots(material)) {
            return false;
        }
        if (this == OXYGEN_BONUS && category == EquipCategory.ARMOR && material != null && !EquipCategory.isHelmet(material)) {
            return false;
        }
        return true;
    }

    /**
     * 依稀有度與全域倍率計算合法數值區間的最終值（四捨五入至小數 1 位）。
     */
    public double rollValue(AffixRarity rarity, double globalMultiplier, double unitRandom01) {
        double mult = (rarity != null ? rarity.getValueMultiplier() : 1.0) * Math.max(0.05, globalMultiplier);
        double clampedRand = Math.clamp(unitRandom01, 0.0, 1.0);
        double raw = (baseMin + (baseMax - baseMin) * clampedRand) * mult;
        return Math.round(raw * 10.0) / 10.0;
    }

    public String formatValueText(double value) {
        String num = (Math.abs(value - Math.rint(value)) < 0.05)
                ? String.valueOf((long) Math.rint(value))
                : String.format(Locale.ROOT, "%.1f", value);
        return String.format(Locale.ROOT, formatTemplate, num);
    }

    public static List<AffixType> getEligibleTypes(EquipCategory category, Material material) {
        List<AffixType> result = new ArrayList<>();
        for (AffixType type : values()) {
            if (type.supports(category, material)) {
                result.add(type);
            }
        }
        return result;
    }

    public static AffixType fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        for (AffixType type : values()) {
            if (type.id.equals(key) || type.name().equalsIgnoreCase(key)) {
                return type;
            }
        }
        return null;
    }
}
