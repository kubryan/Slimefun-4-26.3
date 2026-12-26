package com.kubryan.sfutilitybridge.slimefun;

import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.attributes.NotPlaceable;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 不可放置為方塊的 Slimefun 工具／升級模組／耗材基底類別。
 * <p>
 * 實作 Slimefun4 原生 {@link NotPlaceable} 介面，防止材質本身為方塊（例如避雷針、漏斗、活塞、
 * 高爐、旗幟、絆線鉤、鐵鍊、發光莓等）的非方塊物品被玩家誤右鍵放進世界後退化為普通原版方塊。
 */
public class NotPlaceableSlimefunItem extends SlimefunItem implements NotPlaceable {

    public NotPlaceableSlimefunItem(
            ItemGroup itemGroup,
            SlimefunItemStack item,
            RecipeType recipeType,
            ItemStack[] recipe
    ) {
        super(itemGroup, item, recipeType, recipe);
    }

    public NotPlaceableSlimefunItem(
            ItemGroup itemGroup,
            SlimefunItemStack item,
            RecipeType recipeType,
            ItemStack[] recipe,
            @Nullable ItemStack recipeOutput
    ) {
        super(itemGroup, item, recipeType, recipe, recipeOutput);
    }
}
