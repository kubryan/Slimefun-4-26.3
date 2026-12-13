package com.kubryan.sfutilitybridge.enchant;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 特殊附魔定義（透過 PDC + Lore + 附魔光澤實作，Java 與基岩版皆原生相容）。
 */
public enum SpecialEnchantment {

    // ===== 移動／探索 =====
    LAVA_WALKER("lava_walker", "熔岩行者", "在岩漿表面行走時暫時凝結為不可挖掘的黑曜石",
            1, TargetGroup.BOOTS, false, Set.of(Enchantment.FROST_WALKER), Set.of()),
    CLIMB("climb", "攀爬", "貼著牆壁往前走時可沿牆向上攀爬（蹲下時不觸發）",
            3, TargetGroup.BOOTS, false, Set.of(Enchantment.FEATHER_FALLING), Set.of()),

    // ===== 戰鬥／防禦 =====
    EXP_PROTECTION("exp_protection", "經驗保護", "受傷時消耗經驗減傷（每件 4%，四件最高 16%）",
            1, TargetGroup.ARMOR, false,
            Set.of(Enchantment.PROTECTION, Enchantment.FIRE_PROTECTION, Enchantment.BLAST_PROTECTION, Enchantment.PROJECTILE_PROTECTION),
            Set.of()),
    WIND_HUNTER("wind_hunter", "獵風", "箭矢飛行距離越遠傷害越高，命中時顯示額外增傷",
            3, TargetGroup.BOW, false, Set.of(Enchantment.POWER, Enchantment.INFINITY), Set.of()),
    BOING("boing", "ㄉㄨㄞㄉㄨㄞ", "舉盾成功格擋近戰攻擊時，將攻擊者大幅彈飛",
            3, TargetGroup.SHIELD, false, Set.of(), Set.of()),
    LIFESTEAL("lifesteal", "吸血", "近戰命中生物時有機率回復自身生命值",
            3, TargetGroup.MELEE, false, Set.of(), Set.of()),
    BEHEADING("beheading", "斬首", "擊殺怪物或玩家時提高掉落對應頭顱的機率",
            3, TargetGroup.SWORD_AXE, false, Set.of(), Set.of()),

    // ===== 實用／工具 =====
    AUTO_SMELT("auto_smelt", "自動冶煉", "挖掘礦物或原石直接掉落燒煉成品（支援時運）",
            1, TargetGroup.PICKAXE_SHOVEL, false, Set.of(Enchantment.SILK_TOUCH), Set.of()),
    MAGNET("magnet", "磁力吸附", "挖掘方塊或擊殺生物的掉落物直接收入背包",
            1, TargetGroup.TOOL_WEAPON, false, Set.of(), Set.of()),
    INSURANCE("insurance", "保險", "耐久耗盡時不損毀，鎖定為待修復狀態直至修好",
            1, TargetGroup.DAMAGEABLE, false, Set.of(Enchantment.UNBREAKING), Set.of()),

    // ===== 趣味 =====
    BACON("bacon", "培根", "受到至少 1 顆心傷害時，有機率從身上噴出烤豬排",
            3, TargetGroup.ARMOR, false, Set.of(Enchantment.THORNS), Set.of()),

    // ===== 負面詛咒（紅字，砂輪無法移除） =====
    CURSE_HEAVY("curse_heavy", "沉重詛咒", "穿戴時步伐變得沉重，移動速度略微下降",
            1, TargetGroup.ARMOR, true, Set.of(), Set.of()),
    CURSE_HUNGER("curse_hunger", "飢餓詛咒", "穿戴時體力消耗加快，飽食度下降更快",
            1, TargetGroup.ARMOR, true, Set.of(), Set.of());

    public enum TargetGroup {
        BOOTS("靴子"),
        ARMOR("盔甲"),
        BOW("弓"),
        SHIELD("盾牌"),
        MELEE("近戰武器"),
        SWORD_AXE("劍／斧"),
        PICKAXE_SHOVEL("鎬／鏟"),
        TOOL_WEAPON("工具／武器"),
        DAMAGEABLE("有耐久物品");

        private final String label;

        TargetGroup(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean matches(ItemStack item) {
            if (item == null || item.getType().isAir()) {
                return false;
            }
            Material mat = item.getType();
            String name = mat.name();
            return switch (this) {
                case BOOTS -> name.endsWith("_BOOTS");
                case ARMOR -> name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                        || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                        || mat == Material.TURTLE_HELMET;
                case BOW -> mat == Material.BOW;
                case SHIELD -> mat == Material.SHIELD;
                case MELEE -> Tag.ITEMS_SWORDS.isTagged(mat) || Tag.ITEMS_AXES.isTagged(mat)
                        || mat == Material.TRIDENT || mat == Material.MACE;
                case SWORD_AXE -> Tag.ITEMS_SWORDS.isTagged(mat) || Tag.ITEMS_AXES.isTagged(mat);
                case PICKAXE_SHOVEL -> Tag.ITEMS_PICKAXES.isTagged(mat) || Tag.ITEMS_SHOVELS.isTagged(mat);
                case TOOL_WEAPON -> Tag.ITEMS_PICKAXES.isTagged(mat) || Tag.ITEMS_AXES.isTagged(mat)
                        || Tag.ITEMS_SHOVELS.isTagged(mat) || Tag.ITEMS_HOES.isTagged(mat)
                        || Tag.ITEMS_SWORDS.isTagged(mat) || mat == Material.SHEARS
                        || mat == Material.TRIDENT || mat == Material.MACE
                        || mat == Material.BOW || mat == Material.CROSSBOW;
                case DAMAGEABLE -> mat.getMaxDurability() > 0 && item.getItemMeta() instanceof Damageable;
            };
        }
    }

    private static final Map<String, SpecialEnchantment> BY_ID = new HashMap<>();

    static {
        for (SpecialEnchantment e : values()) {
            BY_ID.put(e.id, e);
        }
    }

    private final String id;
    private final String displayName;
    private final String description;
    private final int maxLevel;
    private final TargetGroup targetGroup;
    private final boolean curse;
    private final Set<Enchantment> vanillaConflicts;
    private final Set<String> specialConflictIds;

    SpecialEnchantment(
            String id,
            String displayName,
            String description,
            int maxLevel,
            TargetGroup targetGroup,
            boolean curse,
            Set<Enchantment> vanillaConflicts,
            Set<String> specialConflictIds
    ) {
        this.id = id;
        this.displayName = displayName;
        this.description = description;
        this.maxLevel = maxLevel;
        this.targetGroup = targetGroup;
        this.curse = curse;
        this.vanillaConflicts = vanillaConflicts;
        this.specialConflictIds = specialConflictIds;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getDescription() { return description; }
    public int getMaxLevel() { return maxLevel; }
    public TargetGroup getTargetGroup() { return targetGroup; }
    public boolean isCurse() { return curse; }
    public Set<Enchantment> getVanillaConflicts() { return vanillaConflicts; }

    public boolean canApplyTo(ItemStack item) {
        return targetGroup.matches(item);
    }

    public boolean conflictsWithVanilla(Enchantment vanilla) {
        return vanilla != null && vanillaConflicts.contains(vanilla);
    }

    public boolean conflictsWithSpecial(SpecialEnchantment other) {
        if (other == null || other == this) {
            return false;
        }
        return specialConflictIds.contains(other.id) || other.specialConflictIds.contains(this.id);
    }

    public String formatDisplayLine(int level) {
        String color = curse ? "&c" : "&7";
        if (maxLevel <= 1) {
            return color + displayName;
        }
        return color + displayName + " " + toRoman(level);
    }

    public static SpecialEnchantment fromId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return BY_ID.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public static List<SpecialEnchantment> positiveEnchants() {
        return java.util.Arrays.stream(values()).filter(e -> !e.curse).toList();
    }

    public static List<SpecialEnchantment> curseEnchants() {
        return java.util.Arrays.stream(values()).filter(e -> e.curse).toList();
    }

    public static String toRoman(int num) {
        return switch (num) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(num);
        };
    }
}
