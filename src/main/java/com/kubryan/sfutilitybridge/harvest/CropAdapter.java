package com.kubryan.sfutilitybridge.harvest;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 農作物右鍵收穫轉接介面。
 * 每個轉接器必須明確定義：作物辨識、成熟狀態、掉落計算、補種成本扣除與安全補種方式。
 */
public interface CropAdapter {

    String id();

    boolean supports(Block block, @Nullable SlimefunItem sfItem);

    boolean isMature(Block block, @Nullable SlimefunItem sfItem);

    List<ItemStack> computeDrops(
            Block block,
            @Nullable SlimefunItem sfItem,
            ItemStack effectiveTool,
            Player player
    );

    /**
     * 從本次掉落清單中扣除 1 顆補種所需種子或可種植產物。
     *
     * @return 若成功扣除回傳 true；若掉落中沒有可補種物品回傳 false（中止收穫以避免免費補種）
     */
    boolean deductReplantCost(List<ItemStack> drops, Block block, @Nullable SlimefunItem sfItem);

    /**
     * 將作物重置為初始生長狀態，並保留應有的方塊資料。
     */
    boolean replant(Block block, @Nullable SlimefunItem sfItem);
}