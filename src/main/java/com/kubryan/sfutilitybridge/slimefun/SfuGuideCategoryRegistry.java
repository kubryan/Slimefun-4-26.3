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
 * 與 5 個均衡子分類 ({@link SubItemGroup})，徹底解決原本 10 個頂層分類散落且 tier 撞號的問題。
 * <p>
 * 指南書首頁僅保留 3 格入口：
 * <ol>
 *     <li>{@code -100}：實用橋接終端（開啟主選單）</li>
 *     <li>{@code -99}：SFU 任務書</li>
 *     <li>{@code -98}：SFUtilityBridge 擴充總覽（點擊展開下列 5 大子分類）</li>
 * </ol>
 */
public final class SfuGuideCategoryRegistry {

    public static final String ROOT_KEY = "sfu_root_hub";
    public static final int DEFAULT_ROOT_TIER = -98;

    public enum SfuSubCategory {
        LOGISTICS(
                "sfu_sub_logistics",
                1,
                Material.ENDER_CHEST,
                "&b&l物流與傳送",
                List.of(
                        "&7簡易儲物網路、區塊加載器",
                        "&7與科技傳送門網路"
                )
        ),
        TOOLS(
                "sfu_sub_tools",
                2,
                Material.DEBUG_STICK,
                "&e&l建築工具",
                List.of(
                        "&7多方塊診斷／拆除板手",
                        "&7與生存調試棒"
                )
        ),
        FARMING(
                "sfu_sub_farming",
                3,
                Material.HAY_BLOCK,
                "&a&l自動化農牧",
                List.of(
                        "&7農場管理器、作物收割機、",
                        "&7溫室灑水器、牧場採集機與自動釣魚機"
                )
        ),
        FISHING(
                "sfu_sub_fishing",
                4,
                Material.FISHING_ROD,
                "&3&l生態釣魚與料理",
                List.of(
                        "&7釣魚工作台、生態釣竿、模組、",
                        "&7魚餌、加工材料與魚料理"
                )
        ),
        GEAR(
                "sfu_sub_gear",
                5,
                Material.NETHERITE_CHESTPLATE,
                "&d&l裝備與飾品",
                List.of(
                        "&7詞綴重鑄／鑲嵌台、寶石、",
                        "&7飾品與探索寶物、特殊附魔卷軸"
                )
        );

        private final String keyName;
        private final int tier;
        private final Material iconMaterial;
        private final String displayName;
        private final List<String> lore;

        SfuSubCategory(String keyName, int tier, Material iconMaterial, String displayName, List<String> lore) {
            this.keyName = keyName;
            this.tier = tier;
            this.iconMaterial = iconMaterial;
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
                name,
                List.of(
                        "&7集中收納所有 SFUtilityBridge 自訂物品與機器",
                        "&7內含 5 大子分類：物流傳送／建築工具／",
                        "&7自動化農牧／生態釣魚與料理／裝備與飾品",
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
        ItemStack icon = buildIcon(category.iconMaterial(), category.displayName(), category.lore());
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

    private static ItemStack buildIcon(Material material, String name, List<String> lore) {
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
            icon.setItemMeta(meta);
        }
        return icon;
    }
}
