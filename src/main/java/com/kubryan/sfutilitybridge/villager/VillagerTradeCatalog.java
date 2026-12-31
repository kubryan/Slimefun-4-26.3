package com.kubryan.sfutilitybridge.villager;

import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Villager;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 村民交易刷新系統的純資料與比對工具：
 * - 完整繁體中文附魔名稱字典與中／英／別名雙向解析
 * - 村民職業名稱與對應工作方塊白名單
 * - 內建珍稀附魔規則（含最低等級門檻）與個人關注附魔（不限價格）比對
 * - 玩家 PDC 個人目標清單序列化／反序列化
 */
public final class VillagerTradeCatalog {

    public static final int DEFAULT_MAX_PERSONAL_TARGETS = 5;

    /** key (minecraft lowercase) -> 繁體中文正式名稱（依常用刷書優先度排序） */
    private static final Map<String, String> ENCHANT_ZH = new LinkedHashMap<>();
    /** normalized alias (小寫去空白) -> canonical key */
    private static final Map<String, String> ALIAS_TO_KEY = new LinkedHashMap<>();

    static {
        register("mending", "經驗修補", "修補");
        register("unbreaking", "耐久", "耐久度");
        register("efficiency", "效率");
        register("fortune", "時運", "幸運");
        register("silk_touch", "絲綢之觸", "精準採集", "絲綢");
        register("protection", "保護");
        register("sharpness", "鋒利");
        register("looting", "搶奪", "掠奪");
        register("feather_falling", "摔落保護", "輕盈");
        register("power", "力量");
        register("infinity", "無限");
        register("flame", "火矢", "火焰");
        register("punch", "衝擊");
        register("fire_aspect", "火焰附加", "燃燒");
        register("sweeping_edge", "橫掃之刃", "橫掃");
        register("knockback", "擊退");
        register("smite", "不死剋星", "亡靈殺手");
        register("bane_of_arthropods", "節肢剋星", "節肢殺手");
        register("fire_protection", "火焰保護", "火保");
        register("blast_protection", "爆炸保護", "爆保");
        register("projectile_protection", "彈射物保護", "投射物保護");
        register("respiration", "水中呼吸", "水下呼吸");
        register("aqua_affinity", "親水性", "水下速掘");
        register("depth_strider", "深海漫遊", "深海探索者");
        register("frost_walker", "冰霜行者");
        register("thorns", "尖刺", "荊棘");
        register("luck_of_the_sea", "海之眷顧", "海洋祝福");
        register("lure", "魚餌", "餌釣");
        register("loyalty", "忠誠");
        register("impaling", "穿刺");
        register("riptide", "波濤", "激流");
        register("channeling", "喚雷", "引雷");
        register("multishot", "多重射擊", "多重");
        register("quick_charge", "快速裝填", "快裝");
        register("piercing", "貫穿", "穿透");
        register("density", "致密");
        register("breach", "破甲");
        register("soul_speed", "靈魂疾走");
        register("swift_sneak", "迅捷潛行");
        register("wind_burst", "風爆");
        register("binding_curse", "綁定詛咒");
        register("vanishing_curse", "消失詛咒");
    }

    private VillagerTradeCatalog() {
    }

    private static void register(String key, String zhName, String... aliases) {
        ENCHANT_ZH.put(key, zhName);
        ALIAS_TO_KEY.put(normalize(key), key);
        ALIAS_TO_KEY.put(normalize(key.replace("_", "")), key);
        ALIAS_TO_KEY.put(normalize(zhName), key);
        for (String alias : aliases) {
            if (alias != null && !alias.isBlank()) {
                ALIAS_TO_KEY.put(normalize(alias), key);
            }
        }
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace("-", "_");
    }

    /** 預設內建珍稀附魔規則（當 survival.yml 未覆寫時使用） */
    public static List<String> defaultProtectedRuleStrings() {
        return List.of(
                "mending",
                "unbreaking:3",
                "efficiency:5",
                "fortune:3",
                "silk_touch",
                "protection:4",
                "sharpness:5",
                "looting:3"
        );
    }

    /** 取得所有可選附魔（依常用順序：key -> 繁體中文名） */
    public static Map<String, String> allEnchantments() {
        return Collections.unmodifiableMap(ENCHANT_ZH);
    }

    /** 依繁體中文名、別名或英文 Key 解析標準附魔 Key；找不到回傳 null */
    public static String resolveEnchantKey(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String norm = normalize(input);
        if (norm.startsWith("minecraft:")) {
            norm = norm.substring("minecraft:".length());
        }
        return ALIAS_TO_KEY.get(norm);
    }

    public static String formatEnchantName(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String norm = normalize(key);
        return ENCHANT_ZH.getOrDefault(norm, norm);
    }

    public static String formatEnchantWithLevel(String key, int level) {
        String name = formatEnchantName(key);
        if (level <= 1 && isSingleLevelEnchant(key)) {
            return name;
        }
        return name + " " + toRoman(level);
    }

    private static boolean isSingleLevelEnchant(String key) {
        return switch (normalize(key)) {
            case "mending", "silk_touch", "infinity", "flame", "aqua_affinity",
                 "channeling", "multishot", "binding_curse", "vanishing_curse" -> true;
            default -> false;
        };
    }

    public static String toRoman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(level);
        };
    }

    /** 單條內建保護規則（例如 unbreaking:3 或 mending） */
    public record ProtectedRule(String enchantKey, int minLevel) {
        public boolean matches(String candidateKey, int level) {
            return enchantKey.equals(candidateKey) && level >= minLevel;
        }

        public String displayLabel() {
            return minLevel > 1 ? formatEnchantName(enchantKey) + " " + toRoman(minLevel) + "+"
                    : formatEnchantName(enchantKey);
        }
    }

    public static List<ProtectedRule> parseProtectedRules(List<String> rawRules) {
        if (rawRules == null || rawRules.isEmpty()) {
            return List.of();
        }
        List<ProtectedRule> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : rawRules) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String[] parts = raw.trim().split(":", 2);
            String key = resolveEnchantKey(parts[0]);
            if (key == null) {
                continue;
            }
            int minLevel = 1;
            if (parts.length == 2) {
                try {
                    minLevel = Math.max(1, Integer.parseInt(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                    minLevel = 1;
                }
            }
            String dedup = key + ":" + minLevel;
            if (seen.add(dedup)) {
                result.add(new ProtectedRule(key, minLevel));
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** 反序列化玩家 PDC 個人關注附魔清單（只記錄附魔種類、無價格上限） */
    public static List<String> deserializePersonalTargets(String raw, int maxCount) {
        if (raw == null || raw.isBlank()) {
            return new ArrayList<>();
        }
        int cap = Math.max(1, maxCount);
        List<String> list = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String key = resolveEnchantKey(token);
            if (key != null && seen.add(key)) {
                list.add(key);
                if (list.size() >= cap) {
                    break;
                }
            }
        }
        return list;
    }

    public static String serializePersonalTargets(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return "";
        }
        Set<String> cleaned = new LinkedHashSet<>();
        for (String k : keys) {
            String resolved = resolveEnchantKey(k);
            if (resolved != null) {
                cleaned.add(resolved);
            }
        }
        return String.join(",", cleaned);
    }

    /** 單筆命中資訊（附魔書或裝備附魔皆支援，供防刷過頭保護與通知顯示） */
    public record MatchedOffer(String enchantKey, int level, boolean personalTarget, int emeraldCost) {
        public String shortLabel() {
            return formatEnchantWithLevel(enchantKey, level);
        }

        public String detailLabel() {
            String base = shortLabel();
            return emeraldCost > 0 ? base + " (" + emeraldCost + " 綠寶石)" : base;
        }
    }

    /**
     * 純邏輯比對版本（便於單元測試與解耦）：
     * 傳入每筆交易對應的「附魔鍵 -> 等級」與綠寶石消耗，回傳命中的保護或個人關注清單。
     */
    public static List<MatchedOffer> matchOffersRaw(
            List<Map.Entry<Map<String, Integer>, Integer>> offerEnchantsAndCosts,
            List<ProtectedRule> builtinRules,
            Set<String> personalTargetKeys
    ) {
        if (offerEnchantsAndCosts == null || offerEnchantsAndCosts.isEmpty()) {
            return List.of();
        }
        List<MatchedOffer> hits = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (var offer : offerEnchantsAndCosts) {
            Map<String, Integer> enchants = offer.getKey();
            int cost = offer.getValue() != null ? offer.getValue() : 0;
            if (enchants == null || enchants.isEmpty()) {
                continue;
            }
            for (var entry : enchants.entrySet()) {
                String key = normalize(entry.getKey());
                int lvl = entry.getValue() != null ? entry.getValue() : 1;
                boolean isPersonal = personalTargetKeys != null && personalTargetKeys.contains(key);
                boolean isBuiltin = false;
                if (builtinRules != null) {
                    for (ProtectedRule rule : builtinRules) {
                        if (rule.matches(key, lvl)) {
                            isBuiltin = true;
                            break;
                        }
                    }
                }
                if (isPersonal || isBuiltin) {
                    String dedup = key + ":" + lvl;
                    if (seen.add(dedup)) {
                        hits.add(new MatchedOffer(key, lvl, isPersonal, cost));
                    }
                }
            }
        }
        return hits;
    }

    /** 從 Bukkit 村民交易表抽出所有附魔書／附魔裝備並進行保護比對 */
    public static List<MatchedOffer> matchVillagerRecipes(
            List<MerchantRecipe> recipes,
            List<ProtectedRule> builtinRules,
            Set<String> personalTargetKeys
    ) {
        if (recipes == null || recipes.isEmpty()) {
            return List.of();
        }
        List<Map.Entry<Map<String, Integer>, Integer>> extracted = new ArrayList<>();
        for (MerchantRecipe recipe : recipes) {
            if (recipe == null) {
                continue;
            }
            ItemStack result = recipe.getResult();
            if (result == null || result.getType().isAir()) {
                continue;
            }
            Map<String, Integer> enchMap = new LinkedHashMap<>();
            if (result.getType() == Material.ENCHANTED_BOOK
                    && result.getItemMeta() instanceof EnchantmentStorageMeta storageMeta) {
                for (var e : storageMeta.getStoredEnchants().entrySet()) {
                    Enchantment ench = e.getKey();
                    if (ench != null) {
                        enchMap.put(ench.getKey().getKey().toLowerCase(Locale.ROOT), e.getValue());
                    }
                }
            } else if (!result.getEnchantments().isEmpty()) {
                for (var e : result.getEnchantments().entrySet()) {
                    Enchantment ench = e.getKey();
                    if (ench != null) {
                        enchMap.put(ench.getKey().getKey().toLowerCase(Locale.ROOT), e.getValue());
                    }
                }
            }
            if (!enchMap.isEmpty()) {
                extracted.add(Map.entry(enchMap, countEmeraldCost(recipe.getIngredients())));
            }
        }
        return matchOffersRaw(extracted, builtinRules, personalTargetKeys);
    }

    public static int countEmeraldCost(List<ItemStack> ingredients) {
        if (ingredients == null) {
            return 0;
        }
        int total = 0;
        for (ItemStack s : ingredients) {
            if (s != null && s.getType() == Material.EMERALD) {
                total += s.getAmount();
            }
        }
        return total;
    }

    /** 取得職業對應的繁體中文顯示名稱 */
    public static String formatProfession(Villager.Profession profession) {
        if (profession == null) {
            return "村民";
        }
        return formatProfessionKey(profession.getKey().getKey());
    }

    public static String formatProfessionKey(String professionKey) {
        if (professionKey == null || professionKey.isBlank()) {
            return "村民";
        }
        String key = professionKey.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("minecraft:")) {
            key = key.substring("minecraft:".length());
        }
        return switch (key) {
            case "armorer" -> "盔甲匠";
            case "butcher" -> "屠夫";
            case "cartographer" -> "製圖師";
            case "cleric" -> "牧師";
            case "farmer" -> "農夫";
            case "fisherman" -> "漁夫";
            case "fletcher" -> "製箭師";
            case "leatherworker" -> "皮匠";
            case "librarian" -> "圖書管理員";
            case "mason" -> "石匠";
            case "shepherd" -> "牧羊人";
            case "toolsmith" -> "工具匠";
            case "weaponsmith" -> "武器匠";
            case "nitwit" -> "傻子村民";
            case "none" -> "無業村民";
            default -> key;
        };
    }

    /** 取得該職業對應的合法工作方塊集合（供驗證 JOB_SITE 是否仍有效存在） */
    public static Set<Material> expectedJobSites(Villager.Profession profession) {
        if (profession == null) {
            return Set.of();
        }
        return expectedJobSitesByKey(profession.getKey().getKey());
    }

    public static Set<Material> expectedJobSitesByKey(String professionKey) {
        if (professionKey == null || professionKey.isBlank()) {
            return Set.of();
        }
        String key = professionKey.trim().toLowerCase(Locale.ROOT);
        if (key.startsWith("minecraft:")) {
            key = key.substring("minecraft:".length());
        }
        return switch (key) {
            case "armorer" -> EnumSet.of(Material.BLAST_FURNACE);
            case "butcher" -> EnumSet.of(Material.SMOKER);
            case "cartographer" -> EnumSet.of(Material.CARTOGRAPHY_TABLE);
            case "cleric" -> EnumSet.of(Material.BREWING_STAND);
            case "farmer" -> EnumSet.of(Material.COMPOSTER);
            case "fisherman" -> EnumSet.of(Material.BARREL);
            case "fletcher" -> EnumSet.of(Material.FLETCHING_TABLE);
            case "leatherworker" -> EnumSet.of(
                    Material.CAULDRON,
                    Material.WATER_CAULDRON,
                    Material.LAVA_CAULDRON,
                    Material.POWDER_SNOW_CAULDRON
            );
            case "librarian" -> EnumSet.of(Material.LECTERN);
            case "mason" -> EnumSet.of(Material.STONECUTTER);
            case "shepherd" -> EnumSet.of(Material.LOOM);
            case "toolsmith" -> EnumSet.of(Material.SMITHING_TABLE);
            case "weaponsmith" -> EnumSet.of(Material.GRINDSTONE);
            default -> Set.of();
        };
    }
}
