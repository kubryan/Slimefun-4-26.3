package com.kubryan.sfutilitybridge.conveyor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 視覺輸送帶 Slimefun 道具註冊器（歸屬 {@link SfuGuideCategoryRegistry.SfuSubCategory#LOGISTICS}）。
 * <p>
 * 註冊可重複使用工具 {@code SFU_VISUAL_CONVEYOR_BELT}（視覺輸送帶捲），配方以原版物流材料
 * {@code CARGO_MOTOR} 為核心，不引入任何金錢經濟收費。
 */
public final class ConveyorSlimefunRegistry {

    private final SFUtilityBridge plugin;
    private SlimefunItemStack beltToolStack;
    private boolean registered = false;

    public ConveyorSlimefunRegistry(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public boolean isRegistered() {
        return registered;
    }

    public ItemStack createBeltToolItem() {
        return beltToolStack != null ? beltToolStack.clone() : new ItemStack(Material.POLISHED_DEEPSLATE_SLAB);
    }

    public static boolean isConveyorBeltTool(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(stack);
        return sfItem != null && ConveyorModels.BELT_ITEM_ID.equals(sfItem.getId());
    }

    public void register() {
        if (registered) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                SfuGuideCategoryRegistry.SfuSubCategory.LOGISTICS
        );

        SlimefunItemStack beltItem = new SlimefunItemStack(
                ConveyorModels.BELT_ITEM_ID,
                Material.POLISHED_DEEPSLATE_SLAB,
                "&6&l視覺輸送帶捲",
                "&7為 Slimefun 原生物流網路（CargoNet）鋪設 Create 風格",
                "&73D 磨製深板岩銅邊視覺輸送帶（可重複使用，不消耗）",
                "",
                "&e▸ 須先架設 Slimefun 物流網路並綁定同網同頻道節點",
                "&a▸ 100% 純視覺只讀，絕不觸碰或複製任何真實物品",
                "&7▸ 支援水平正交與 45° 上下斜坡、4 款外觀與頻道色環機匣",
                "&8※ 視覺限制：同材質同光澤之細部附魔／PDC 差異在視覺上合併顯示",
                "",
                "&bJava：&f右鍵輸入節點 → 中繼節點 → 輸出節點（潛行右鍵既有起點拉新線）",
                "&b基岩：&f點擊任意物流節點開啟表單（內建連續加點模式與管理入口）"
        );
        beltItem.editMeta(meta -> meta.setEnchantmentGlintOverride(true));

        ItemStack[] recipe = {
                new ItemStack(Material.DRIED_KELP_BLOCK), new ItemStack(Material.BLACK_WOOL), new ItemStack(Material.DRIED_KELP_BLOCK),
                new ItemStack(Material.REDSTONE), SlimefunItems.CARGO_MOTOR, new ItemStack(Material.REDSTONE),
                new ItemStack(Material.DRIED_KELP_BLOCK), new ItemStack(Material.BLACK_WOOL), new ItemStack(Material.DRIED_KELP_BLOCK)
        };

        new NotPlaceableSlimefunItem(
                group,
                beltItem,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                recipe
        ).register(plugin);

        this.beltToolStack = beltItem;
        this.registered = true;
    }
}
