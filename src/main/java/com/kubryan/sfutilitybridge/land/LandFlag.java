package com.kubryan.sfutilitybridge.land;

import org.bukkit.Material;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 領地完整 Flags 定義（依設計文件分類，不包含 fly），附繁體中文名稱、說明與 GUI 專用圖示。
 */
public enum LandFlag {
    // 玩家行為
    MOVE("move", Category.PLAYER, true, Material.LEATHER_BOOTS,
            "允許進入與移動", "控制訪客是否能走進此領地範圍"),
    BUILD("build", Category.PLAYER, false, Material.BRICKS,
            "綜合建築權限", "未單獨設定破壞／放置時，作為建築總開關"),
    DESTROY("destroy", Category.PLAYER, false, Material.IRON_PICKAXE,
            "破壞方塊", "允許破壞領地內的原版與一般方塊"),
    PLACE("place", Category.PLAYER, false, Material.GRASS_BLOCK,
            "放置方塊", "允許在領地內放置方塊與建材"),
    CONTAINER("container", Category.PLAYER, false, Material.CHEST,
            "開啟容器與箱子", "允許開啟箱子、木桶、熔爐、漏斗與界伏盒"),
    USE("use", Category.PLAYER, false, Material.LEVER,
            "方塊與機關互動", "未單獨設定細項機關時，作為門／按鈕／拉桿等互動總開關"),
    DOOR("door", Category.PLAYER, false, Material.OAK_DOOR,
            "開關門與柵欄門", "允許開關木門、鐵門、活板門與柵欄門"),
    BUTTON("button", Category.PLAYER, false, Material.STONE_BUTTON,
            "操作按鈕", "允許觸發領地內的按鈕（未單獨設定時回退至 USE）"),
    PRESSURE("pressure", Category.PLAYER, false, Material.OAK_PRESSURE_PLATE,
            "踩踏壓力板", "獨立控制壓力板觸發（未單獨設定時回退至 USE）"),
    LEVER("lever", Category.PLAYER, false, Material.REDSTONE_TORCH,
            "操作拉桿", "允許切換領地內的紅石拉桿"),
    DIODE("diode", Category.PLAYER, false, Material.REPEATER,
            "紅石中繼與比較器", "允許調整紅石中繼器與比較器（未單獨設定時回退至 USE）"),
    ANVIL("anvil", Category.PLAYER, false, Material.ANVIL,
            "使用鐵砧", "允許使用領地內的鐵砧修復或附魔裝備"),
    BEACON("beacon", Category.PLAYER, false, Material.BEACON,
            "操作烽火台", "允許開啟與調整領地內的烽火台效果"),
    TRADE("trade", Category.PLAYER, true, Material.EMERALD,
            "村民交易", "允許與領地內的村民或流浪商人交易"),
    SHEAR("shear", Category.PLAYER, false, Material.SHEARS,
            "剪羊毛與修剪", "允許使用剪刀修剪領地內的綿羊或生物"),
    LEASH("leash", Category.PLAYER, false, Material.LEAD,
            "使用栓繩牽引", "允許使用栓繩牽走領地內的生物"),
    RIDING("riding", Category.PLAYER, false, Material.SADDLE,
            "騎乘生物與載具", "允許騎乘領地內的馬匹、船隻或礦車"),
    HOOK("hook", Category.PLAYER, false, Material.FISHING_ROD,
            "釣竿勾取生物", "允許使用釣竿勾拉領地內的生物或實體"),
    SHOOT("shoot", Category.PLAYER, false, Material.BOW,
            "射擊與投擲武器", "允許射箭、投擲三叉戟、藥水或雪球等投射物"),
    ELYTRA("elytra", Category.PLAYER, true, Material.ELYTRA,
            "鞘翅滑翔", "允許在領地內開啟與使用鞘翅滑翔（關閉可防飛入）"),
    IGNITE("ignite", Category.PLAYER, false, Material.FIRE_CHARGE,
            "手動點火", "允許使用打火石或火焰彈在領地內點火"),
    ENDER_PEARL("ender-pearl", Category.PLAYER, true, Material.ENDER_EYE,
            "終界珍珠傳送", "允許透過投擲終界珍珠傳送進入或離開此領地"),
    CHORUS_FRUIT("chorus-fruit", Category.PLAYER, false, Material.CHORUS_FRUIT,
            "歌萊果隨機傳送", "允許透過食用歌萊果傳送進入或移動於此領地"),
    BED("bed", Category.PLAYER, false, Material.RED_BED,
            "使用床鋪", "允許在領地內的床睡覺或設定重生點"),
    TP("tp", Category.PLAYER, true, Material.ENDER_PEARL,
            "傳送進入領地", "允許透過 Home、Warp、TPA 等傳送進此領地"),
    ITEM_PICKUP("item-pickup", Category.PLAYER, true, Material.HOPPER,
            "撿起掉落物", "允許在領地內拾取地面上的掉落物品"),
    ITEM_DROP("item-drop", Category.PLAYER, true, Material.DROPPER,
            "丟棄物品", "允許在領地內主動丟出物品到地面"),
    ANIMAL_DAMAGE("animal-damage", Category.PLAYER, false, Material.IRON_SWORD,
            "傷害動物與生物", "允許攻擊領地內的友好動物與馴養生物"),
    MOB_KILLING("mob-killing", Category.PLAYER, true, Material.STONE_SWORD,
            "攻擊敵對怪物", "允許在領地內攻擊敵對怪物（關閉可保護展示怪）"),
    EXPAND("expand", Category.PLAYER, false, Material.PISTON,
            "協助擴充領地", "允許好友消耗自己的領地額度協助擴充此領地"),
    ADMIN("admin", Category.PLAYER, false, Material.NETHER_STAR,
            "領地管理員權限", "允許協助管理此領地的 Flags、擴充與改名（不可刪除）"),

    // 領地環境
    PVP("pvp", Category.ENVIRONMENT, false, Material.DIAMOND_SWORD,
            "玩家對戰 (PvP)", "允許玩家之間在此領地內互相攻擊"),
    MONSTER_SPAWN("monster-spawn", Category.ENVIRONMENT, true, Material.ZOMBIE_HEAD,
            "怪物自然生成", "允許敵對怪物在領地內自然生成"),
    SPECIAL_SPAWN("special-spawn", Category.ENVIRONMENT, true, Material.SPAWNER,
            "生怪磚與珍珠生怪", "允許刷怪籠、試煉刷怪籠與終界珍珠（終界蟎）生怪"),
    MOB_ENTRY("mob-entry", Category.ENVIRONMENT, true, Material.IRON_BARS,
            "允許怪物進入", "關閉後阻止敵對怪物尋路、鎖定或傳送進入領地"),
    WITHER_SPAWN("wither-spawn", Category.ENVIRONMENT, false, Material.WITHER_SKELETON_SKULL,
            "召喚凋靈", "允許在領地內組裝並召喚凋靈 Boss"),
    DRY_UP("dry-up", Category.ENVIRONMENT, true, Material.DEAD_BUSH,
            "農田與珊瑚乾涸", "關閉後農田不會缺水退回泥土，珊瑚不會離水乾死"),
    ANIMAL_SPAWN("animal-spawn", Category.ENVIRONMENT, true, Material.WHEAT,
            "動物自然生成", "允許友好動物在領地內自然生成"),
    PHANTOM_SPAWN("phantom-spawn", Category.ENVIRONMENT, true, Material.PHANTOM_MEMBRANE,
            "夜魅自然生成", "允許夜魅在領地內生成（關閉可打造無夜魅安全領地）"),
    FIRE_SPREAD("fire-spread", Category.ENVIRONMENT, false, Material.FLINT_AND_STEEL,
            "火焰蔓延與燃燒", "允許火勢在領地內擴散或燒毀方塊"),
    EXPLOSION_DAMAGE("explosion-damage", Category.ENVIRONMENT, false, Material.TNT,
            "爆炸破壞方塊", "允許 TNT、苦力怕等爆炸破壞領地內方塊"),
    MOB_GRIEF("mob-grief", Category.ENVIRONMENT, false, Material.ENDER_CHEST,
            "怪物破壞方塊", "允許終界使者搬方塊、殭屍破門、劫毀獸毀農田等"),
    FLUID_FLOW("fluid-flow", Category.ENVIRONMENT, false, Material.WATER_BUCKET,
            "水與岩漿流入", "允許領地外的水流或岩漿跨界流入領地"),
    PISTON_PUSH("piston-push", Category.ENVIRONMENT, false, Material.PISTON,
            "活塞跨界推拉", "允許領地外的活塞推拉領地內的方塊"),
    CROP_TRAMPLE("crop-trample", Category.ENVIRONMENT, false, Material.FARMLAND,
            "踩踏破壞農田", "允許跳躍踩壞領地內已耕種的農田"),
    DAMAGE("damage", Category.ENVIRONMENT, true, Material.SHIELD,
            "玩家受到傷害", "關閉後玩家在此領地內免疫所有非 PvP 傷害"),
    FALL_DAMAGE("fall-damage", Category.ENVIRONMENT, true, Material.FEATHER,
            "摔落傷害", "關閉後玩家在此領地內免疫高空摔落傷害"),
    HUNGER("hunger", Category.ENVIRONMENT, true, Material.COOKED_BEEF,
            "飽食度消耗", "關閉後玩家在此領地內不會消耗飢餓值"),
    HEALING("healing", Category.ENVIRONMENT, false, Material.GOLDEN_APPLE,
            "領地緩慢回血", "開啟後領地內玩家每 2 秒緩慢恢復生命值"),
    FEED("feed", Category.ENVIRONMENT, false, Material.BREAD,
            "領地緩慢回飽", "開啟後領地內玩家每 2 秒緩慢恢復飽食度"),
    ANVIL_BREAK("anvil-break", Category.ENVIRONMENT, true, Material.CHIPPED_ANVIL,
            "鐵砧使用磨損", "關閉後領地內的鐵砧使用時不會損壞或碎裂"),
    ITEM_DURABILITY("item-durability", Category.ENVIRONMENT, true, Material.NETHERITE_CHESTPLATE,
            "物品耐久消耗", "關閉後玩家在此領地內使用工具或裝備不會損耗耐久"),
    KEEP_INVENTORY("keep-inventory", Category.ENVIRONMENT, false, Material.TOTEM_OF_UNDYING,
            "死亡不掉落物品", "開啟後玩家在此領地內死亡時保留背包物品"),
    KEEP_EXP("keep-exp", Category.ENVIRONMENT, false, Material.EXPERIENCE_BOTTLE,
            "死亡保留經驗", "開啟後玩家在此領地內死亡時保留所有經驗等級"),
    LEAF_DECAY("leaf-decay", Category.ENVIRONMENT, true, Material.OAK_LEAVES,
            "樹葉自然凋零", "關閉後領地內的建築樹葉不會自然消失"),
    ICE_FORM("ice-form", Category.ENVIRONMENT, true, Material.ICE,
            "結冰與降雪積雪", "關閉後領地內的水面不會自然結冰或積雪"),
    ICE_MELT("ice-melt", Category.ENVIRONMENT, true, Material.PACKED_ICE,
            "冰與雪融化", "關閉後領地內的冰塊與雪層不會受光源融化"),
    SNOW_TRAIL("snow-trail", Category.ENVIRONMENT, true, Material.SNOWBALL,
            "雪人產生雪層", "關閉後雪傀儡在領地內移動不會鋪滿雪片"),
    SPREAD("spread", Category.ENVIRONMENT, true, Material.VINE,
            "植物與菌絲蔓延", "關閉後草地、菌絲、藤蔓與竹筍不會自然蔓延"),

    // Slimefun 專用
    SF_MACHINE_USE("sf-machine-use", Category.SLIMEFUN, false, Material.BLAST_FURNACE,
            "使用黏液科技機器", "允許開啟與操作領地內的 Slimefun 機器介面"),
    SF_MACHINE_BREAK("sf-machine-break", Category.SLIMEFUN, false, Material.DIAMOND_PICKAXE,
            "破壞黏液科技機器", "允許拆除領地內的 Slimefun 機器與方塊"),
    SF_CARGO("sf-cargo", Category.SLIMEFUN, false, Material.DISPENSER,
            "貨運網路互動", "允許黏液科技貨運節點跨界存取領地內容器"),
    SF_ANDROID("sf-android", Category.SLIMEFUN, false, Material.ARMOR_STAND,
            "機器人 (Android) 操作", "允許黏液科技 Android 在領地內挖礦與操作");

    public enum Category {
        PLAYER("玩家行為", Material.PLAYER_HEAD, "方塊建築、箱子、機關、傳送與管理權限"),
        ENVIRONMENT("領地環境", Material.GRASS_BLOCK, "PvP、生怪、爆炸、火焰、流體與農田保護"),
        SLIMEFUN("黏液科技", Material.SLIME_BALL, "Slimefun 機器、貨運網路與 Android 保護");

        private final String displayName;
        private final Material icon;
        private final String description;

        Category(String displayName, Material icon, String description) {
            this.displayName = displayName;
            this.icon = icon;
            this.description = description;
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
    }

    /**
     * 「一鍵信任好友」快捷權限組（不含 ADMIN，避免好友誤刪或修改權限設定）。
     */
    public static final Set<LandFlag> TRUSTED_FRIEND_FLAGS = EnumSet.of(
            MOVE, BUILD, DESTROY, PLACE, CONTAINER, USE,
            DOOR, BUTTON, PRESSURE, LEVER, DIODE, ANVIL, BEACON, TRADE, SHEAR, LEASH, RIDING, HOOK, SHOOT, ELYTRA, IGNITE,
            ENDER_PEARL, CHORUS_FRUIT, BED, TP,
            ITEM_PICKUP, ITEM_DROP, ANIMAL_DAMAGE, MOB_KILLING, SF_MACHINE_USE, SF_MACHINE_BREAK
    );

    private static final Map<String, LandFlag> BY_KEY = new HashMap<>();

    static {
        for (LandFlag flag : values()) {
            BY_KEY.put(flag.key, flag);
            BY_KEY.put(flag.name().toLowerCase(Locale.ROOT), flag);
        }
    }

    private final String key;
    private final Category category;
    private final boolean fallbackDefault;
    private final Material icon;
    private final String displayName;
    private final String description;

    LandFlag(
            String key,
            Category category,
            boolean fallbackDefault,
            Material icon,
            String displayName,
            String description
    ) {
        this.key = key;
        this.category = category;
        this.fallbackDefault = fallbackDefault;
        this.icon = icon;
        this.displayName = displayName;
        this.description = description;
    }

    public String key() {
        return key;
    }

    public Category category() {
        return category;
    }

    public boolean fallbackDefault() {
        return fallbackDefault;
    }

    public Material icon() {
        return icon;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public static List<LandFlag> byCategory(Category category) {
        if (category == null) {
            return List.of(values());
        }
        return java.util.Arrays.stream(values())
                .filter(f -> f.category == category)
                .toList();
    }

    public static LandFlag fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return BY_KEY.get(raw.trim().toLowerCase(Locale.ROOT));
    }
}
