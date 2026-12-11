package com.kubryan.sfutilitybridge.sort;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public enum SortCategory {

    TOOLS_WEAPONS("tools_weapons", "工具與武器", Material.DIAMOND_PICKAXE, "劍、鎬、斧、鏟、鋤、弓弩、三叉戟、盾牌與工具"),
    ARMOR("armor", "防具與護甲", Material.DIAMOND_CHESTPLATE, "頭盔、胸甲、護腿、靴子、鞘翅與動物護甲"),
    FOOD("food", "食物與補給", Material.GOLDEN_CARROT, "各類可食用食物、金蘋果與料理"),
    POTIONS("potions", "藥水與附魔書", Material.POTION, "藥水、飛濺／滯留藥水、附魔書與釀造物"),
    REDSTONE("redstone", "紅石與運輸", Material.REDSTONE, "紅石元件、活塞、漏斗、軌道、礦車與船隻"),
    SLIMEFUN_MACHINES("sf_machines", "Slimefun 機器", Material.BLAST_FURNACE, "黏液科技機器、發電機、貨運與電力設備"),
    SLIMEFUN_ITEMS("sf_items", "Slimefun 物品", Material.SLIME_BALL, "黏液科技礦粉、合金、資源與道具"),
    BLOCKS("blocks", "建築與自然方塊", Material.GRASS_BLOCK, "原版可放置的石材、原木、玻璃與裝飾方塊"),
    MATERIALS("materials", "材料與資源", Material.DIAMOND, "錠、寶石、煤炭、怪物掉落物、種子與染料"),
    MISC("misc", "其他物品", Material.CHEST, "未歸類於上述項目的其他物品");

    private final String id;
    private final String displayName;
    private final Material icon;
    private final String description;

    SortCategory(String id, String displayName, Material icon, String description) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public String description() {
        return description;
    }

    public static SortCategory fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (SortCategory category : values()) {
            if (category.id.equals(normalized) || category.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return category;
            }
        }
        return null;
    }

    public static List<SortCategory> defaultOrder() {
        return List.of(values());
    }

    public static String serializeOrder(List<SortCategory> order) {
        List<SortCategory> normalized = normalizeOrder(order);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < normalized.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(normalized.get(i).id());
        }
        return sb.toString();
    }

    public static List<SortCategory> deserializeOrder(String raw) {
        if (raw == null || raw.isBlank()) {
            return defaultOrder();
        }
        Set<SortCategory> parsed = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            SortCategory cat = fromId(token);
            if (cat != null) {
                parsed.add(cat);
            }
        }
        for (SortCategory fallback : values()) {
            parsed.add(fallback);
        }
        return List.copyOf(parsed);
    }

    public static List<SortCategory> normalizeOrder(List<SortCategory> input) {
        Set<SortCategory> ordered = new LinkedHashSet<>();
        if (input != null) {
            for (SortCategory cat : input) {
                if (cat != null) {
                    ordered.add(cat);
                }
            }
        }
        for (SortCategory fallback : values()) {
            ordered.add(fallback);
        }
        return new ArrayList<>(ordered);
    }
}