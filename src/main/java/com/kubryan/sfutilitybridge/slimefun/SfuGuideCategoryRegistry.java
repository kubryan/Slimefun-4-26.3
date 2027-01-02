package com.kubryan.sfutilitybridge.slimefun;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.groups.NestedItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.groups.SubItemGroup;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 集中管理 SFUtilityBridge 在 Slimefun 指南書中的單一頂層巢狀總覽 ({@link NestedItemGroup})
 * 與 9 個細分子分類 ({@link SubItemGroup}，恰好填滿指南單排 9 格)。
 * <p>
 * 指南書首頁僅保留 3 格入口：
 * <ol>
 *     <li>{@code -100}：實用橋接終端（開啟主選單）</li>
 *     <li>{@code -99}：SFU 任務書</li>
 *     <li>{@code -98}：SFUtilityBridge 擴充總覽（點擊展開下列 9 大細分子分類）</li>
 * </ol>
 */
public final class SfuGuideCategoryRegistry {

    public static final String ROOT_KEY = "sfu_root_hub";
    public static final int DEFAULT_ROOT_TIER = -98;

    public enum SfuSubCategory {
        STORAGE(
                "sfu_sub_storage",
                1,
                Material.CHEST,
                null,
                "&b&l簡易儲物網路",
                List.of(
                        "&7免電力原版箱子與線纜集中儲物系統",
                        "&7容器連接方塊、庫存線纜、收發器、儲物與無線終端"
                )
        ),
        FLUX_ENERGY(
                "sfu_sub_flux",
                2,
                Material.SCULK_CATALYST,
                "flux_controller",
                "&c&l通量無線電力",
                List.of(
                        "&7跨世界 0% 損耗 Slimefun 無線電力網路",
                        "&7通量總控制台、通量輸入點、通量輸出點"
                )
        ),
        LOGISTICS(
                "sfu_sub_logistics",
                3,
                Material.HOPPER,
                null,
                "&6&l漏斗與搬家物流",
                List.of(
                        "&7容器過濾、產量統計與領地無損搬家工具",
                        "&7漏斗過濾升級、黏貼板、漏斗計數器、方塊打包箱"
                )
        ),
        DIMENSION(
                "sfu_sub_dimension",
                4,
                Material.CRYING_OBSIDIAN,
                null,
                "&5&l區塊加載與傳送門",
                List.of(
                        "&7基地常駐區塊加載與跨點科技傳送網路",
                        "&7基礎／進階區塊加載器、科技傳送門框架與核心"
                )
        ),
        SOUL_FORGE(
                "sfu_sub_soul_forge",
                5,
                Material.SOUL_LANTERN,
                "soul_inscription_forge",
                "&3&l鑄魂銘刻工坊",
                List.of(
                        "&7將 Slimefun 盔甲機能銘刻至原版盔甲（3×3×2 祭壇）",
                        "&7鑄魂銘刻核心、鑄魂銘刻台多方塊結構"
                )
        ),
        TOOLS(
                "sfu_sub_tools",
                6,
                Material.DEBUG_STICK,
                null,
                "&e&l建築與探索工具",
                List.of(
                        "&7多方塊診斷／拆解扳手、生存調試棒、",
                        "&7裝飾調整工具與生態域指南針"
                )
        ),
        FARMING(
                "sfu_sub_farming",
                7,
                Material.HAY_BLOCK,
                null,
                "&a&l自動化農牧",
                List.of(
                        "&7農場管理器、農田管理器、溫室灑水器、",
                        "&7牧場採集機、林業管理器與自動漁網"
                )
        ),
        FISHING(
                "sfu_sub_fishing",
                8,
                Material.FISHING_ROD,
                null,
                "&3&l生態釣魚工坊",
                List.of(
                        "&7釣魚工作台、生態釣竿、12 種功能型模組、",
                        "&7秘境魚餌、魚鱗與精煉魚油"
                )
        ),
        FISHING_FOOD(
                "sfu_sub_fishing_food",
                9,
                Material.COOKED_SALMON,
                null,
                "&6&l生態漁獲料理",
                List.of(
                        "&78 道生態鮮魚增益料理（相容美食圖鑑）",
                        "&7提供再生、挖掘加速、夜視、水下呼吸與幸運等效果"
                )
        ),
        HEAVY_MINING(
                "sfu_sub_heavy_mining",
                10,
                Material.NETHERITE_PICKAXE,
                null,
                "&4&l重型採礦工坊",
                List.of(
                        "&7終局 5×5×4 重型龍門鑽井架（固定 1×1 區塊）",
                        "&7T1～T5 五階區塊破壞核心、活塞律動與 Ponder 3D 教學"
                )
        ),
        SKY_TRANSIT(
                "sfu_sub_sky_transit",
                11,
                Material.MINECART,
                null,
                "&b&l空中交通工坊",
                List.of(
                        "&7空中纜車與觀光交通網（1～4 人共乘＋27 格自動貨運）",
                        "&7車站核心、纜柱、月台終端、連接器、鋼索捲軸與雙車廂"
                )
        ),
        KINETIC_ENERGY(
                "sfu_sub_kinetic_energy",
                12,
                Material.WAXED_COPPER_BULB,
                null,
                "&a&l動能綠能工坊",
                List.of(
                        "&7大型 3D 旋轉風力風車（5m～15m）＆水力水車（4m～10m）",
                        "&73×3×3 工業機座（附 Ponder）、1～8 枚模組化轉子、4 套免費外觀與升級模組"
                )
        ),
        HEAVY_INDUSTRY(
                "sfu_sub_heavy_industry",
                13,
                Material.WAXED_CHISELED_COPPER,
                "modular/controller_assembly",
                "&6&l重工實景工廠（模塊化工業）",
                List.of(
                        "&7SFU 模塊化工業機械系統：共用外殼＋5 類 15 款自由倉室＋Mek 裝甲覆膜",
                        "&7四大巨型廠房：自動組裝線、煉金發酵槽、5×5×5 電弧高爐、雙齒輪粉碎磨坊"
                )
        ),
        FURNITURE(
                "sfu_sub_furniture",
                14,
                Material.OAK_STAIRS,
                "furniture/armchair",
                "&6&l傢俱裝潢工坊",
                List.of(
                        "&7木工傢俱工作台、傢俱調整扳手與 22 款五主題精選傢俱",
                        "&7支援 11 種木種／16 色換色、微調旋轉、真實光照、展示架與留聲機音樂聯動"
                )
        );

        private final String keyName;
        private final int tier;
        private final Material iconMaterial;
        private final String itemModelPath;
        private final String displayName;
        private final List<String> lore;

        SfuSubCategory(
                String keyName,
                int tier,
                Material iconMaterial,
                String itemModelPath,
                String displayName,
                List<String> lore
        ) {
            this.keyName = keyName;
            this.tier = tier;
            this.iconMaterial = iconMaterial;
            this.itemModelPath = itemModelPath;
            this.displayName = displayName;
            this.lore = lore;
        }

        public String keyName() {
            return keyName;
        }

        public int tier() {
            return tier;
        }

        public Material iconMaterial() {
            return iconMaterial;
        }

        public String itemModelPath() {
            return itemModelPath;
        }

        public String displayName() {
            return displayName;
        }

        public List<String> lore() {
            return lore;
        }
    }

    private static SFUtilityBridge cachedPlugin;
    private static NestedItemGroup rootGroup;
    private static final Map<SfuSubCategory, SubItemGroup> SUB_GROUPS = new EnumMap<>(SfuSubCategory.class);

    private SfuGuideCategoryRegistry() {
    }

    /**
     * 確保並註冊頂層 {@link NestedItemGroup}，可重複呼叫（僅初始化一次）。
     */
    public static synchronized NestedItemGroup ensureRoot(SFUtilityBridge plugin) {
        if (rootGroup != null && cachedPlugin == plugin) {
            return rootGroup;
        }
        cachedPlugin = plugin;
        SUB_GROUPS.clear();

        int rootTier = plugin.getConfig().getInt("slimefun.hub-group.tier", DEFAULT_ROOT_TIER);
        String name = plugin.getConfig().getString("slimefun.hub-group.name", "&b&lSFUtilityBridge 擴充總覽");
        ItemStack icon = buildIcon(
                Material.NETHER_STAR,
                null,
                name,
                List.of(
                        "&7集中收納所有 SFUtilityBridge 自訂物品與機器",
                        "&7內含 13 大細分子分類：儲物／通量電力／漏斗搬家／",
                        "&7區塊傳送門／鑄魂工坊／工具／農牧／釣魚／鮮魚料理／",
                        "&7重型採礦工坊／空中交通工坊／動能綠能工坊／重工實景工廠",
                        "",
                        "&e▸ 點擊展開子分類"
                )
        );
        rootGroup = new NestedItemGroup(new NamespacedKey(plugin, ROOT_KEY), icon, rootTier);
        rootGroup.register(plugin);
        return rootGroup;
    }

    /**
     * 取得指定子分類之 {@link SubItemGroup}（{@link ItemGroup} 子類別），並自動註冊至頂層資料夾。
     */
    public static synchronized ItemGroup getSubGroup(SFUtilityBridge plugin, SfuSubCategory category) {
        NestedItemGroup root = ensureRoot(plugin);
        SubItemGroup existing = SUB_GROUPS.get(category);
        if (existing != null) {
            return existing;
        }
        ItemStack icon = buildIcon(
                category.iconMaterial(),
                category.itemModelPath(),
                category.displayName(),
                category.lore()
        );
        SubItemGroup sub = new SubItemGroup(
                new NamespacedKey(plugin, category.keyName()),
                root,
                icon,
                category.tier()
        );
        sub.register(plugin);
        SUB_GROUPS.put(category, sub);
        return sub;
    }

    private static ItemStack buildIcon(Material material, String itemModelPath, String name, List<String> lore) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText(name));
            List<Component> coloredLore = new ArrayList<>(lore.size());
            for (String line : lore) {
                coloredLore.add(BaseMenu.colorizeItemText(line));
            }
            meta.lore(coloredLore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (itemModelPath != null && !itemModelPath.isBlank()) {
                meta.setItemModel(new NamespacedKey("sfutilitybridge", itemModelPath));
            }
            icon.setItemMeta(meta);
        }
        return icon;
    }
}
