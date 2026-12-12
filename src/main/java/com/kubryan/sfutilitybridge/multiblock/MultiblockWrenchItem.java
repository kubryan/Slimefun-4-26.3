package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.items.SimpleSlimefunItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/**
 * SFUtilityBridge 專用多方塊結構診斷板手，並提供 FluffyMachines 板手的統一識別方法。
 */
public final class MultiblockWrenchItem {

    public static final String SFU_WRENCH_ID = "SFU_MULTIBLOCK_WRENCH";
    public static final String SFU_DISMANTLE_WRENCH_ID = "SFU_DISMANTLE_WRENCH";

    /** FluffyMachines 既有的各階板手 ID（共用同一套診斷邏輯並優先攔截拆除行為） */
    private static final Set<String> FLUFFY_WRENCH_IDS = Set.of(
            "FLUFFY_WRENCH",
            "REINFORCED_FLUFFY_WRENCH",
            "CARBONADO_FLUFFY_WRENCH"
    );

    private MultiblockWrenchItem() {
    }

    public static boolean isDiagnosticWrench(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf == null) {
                return false;
            }
            String id = sf.getId();
            return SFU_WRENCH_ID.equalsIgnoreCase(id) || FLUFFY_WRENCH_IDS.contains(id.toUpperCase());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isDismantleWrench(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            return sf != null && SFU_DISMANTLE_WRENCH_ID.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void register(SFUtilityBridge plugin) {
        ItemStack groupIcon = new ItemStack(Material.LIGHTNING_ROD);
        ItemMeta iconMeta = groupIcon.getItemMeta();
        if (iconMeta != null) {
            iconMeta.displayName(BaseMenu.colorizeItemText("&e&l多方塊工程系統"));
            iconMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            groupIcon.setItemMeta(iconMeta);
        }
        int tier = plugin.getConfig().getInt("multiblock-base.guide-tier", -96);
        ItemGroup group = new ItemGroup(new NamespacedKey(plugin, "sfu_multiblock_engineering"), groupIcon, tier);

        SlimefunItemStack wrenchItem = new SlimefunItemStack(
                SFU_WRENCH_ID,
                Material.LIGHTNING_ROD,
                "&e&lSFU 多方塊診斷板手",
                "&7用於診斷所有 SFUtilityBridge 自訂多方塊結構",
                "&7（同時相容 FluffyMachines 的 Fluffy Wrench）",
                "",
                "&e▸ 右鍵觸發方塊：&f驗證結構並以粒子標出錯誤位置",
                "&b▸ 右鍵空氣：&f開啟多方塊逐層藍圖檢視器"
        );
        ItemMeta meta = wrenchItem.getItemMeta();
        if (meta != null) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            wrenchItem.setItemMeta(meta);
        }

        ItemStack[] recipe = {
                new ItemStack(Material.COPPER_INGOT), null, new ItemStack(Material.COPPER_INGOT),
                null, new ItemStack(Material.IRON_INGOT), null,
                null, new ItemStack(Material.REDSTONE), null
        };

        new SimpleSlimefunItem<ItemUseHandler>(group, wrenchItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe) {
            @Override
            public @NotNull ItemUseHandler getItemHandler() {
                return e -> {
                    if (e.getClickedBlock().isEmpty()) {
                        e.cancel();
                        new MultiblockBlueprintMenu(plugin, e.getPlayer()).open();
                    }
                };
            }
        }.register(plugin);

        // 2. MEK 風格：SFU 快速拆卸板手（Shift + 右鍵瞬間安全拆除任意 Slimefun 方塊與頭顱）
        SlimefunItemStack dismantleWrench = new SlimefunItemStack(
                SFU_DISMANTLE_WRENCH_ID,
                Material.BLAZE_ROD,
                "&b&lSFU 快速拆卸板手 &8[MEK 風格]",
                "&7模仿 Mekanism 配置器的高速拆卸工具",
                "&7無論是黏液科技方塊、機器或頭顱都能一鍵無損拆除",
                "&7自動完整觸發 Slimefun 清理與領地保護（不吞物、不刷物）",
                "",
                "&e▸ Shift + 右鍵黏液方塊／頭顱：&f立即快速拆除"
        );
        ItemMeta dMeta = dismantleWrench.getItemMeta();
        if (dMeta != null) {
            dMeta.addEnchant(Enchantment.UNBREAKING, 1, true);
            dMeta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            dismantleWrench.setItemMeta(dMeta);
        }

        ItemStack[] dismantleRecipe = {
                null, new ItemStack(Material.LAPIS_LAZULI), new ItemStack(Material.IRON_INGOT),
                null, new ItemStack(Material.BLAZE_ROD), new ItemStack(Material.LAPIS_LAZULI),
                new ItemStack(Material.IRON_INGOT), null, null
        };

        new SlimefunItem(group, dismantleWrench, RecipeType.ENHANCED_CRAFTING_TABLE, dismantleRecipe)
                .register(plugin);
    }
}
