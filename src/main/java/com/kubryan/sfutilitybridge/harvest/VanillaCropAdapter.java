package com.kubryan.sfutilitybridge.harvest;

import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 原版農作物轉接器：
 * 支援小麥、胡蘿蔔、馬鈴薯、甜菜根、地獄疙瘩與可可豆。
 * 排除甜莓（原生已支援右鍵收穫）、瓜類莖、樹苗與未定案特殊作物。
 */
public final class VanillaCropAdapter implements CropAdapter {

    private static final Map<Material, Material> CROP_REPLANT_COSTS = new EnumMap<>(Material.class);

    static {
        CROP_REPLANT_COSTS.put(Material.WHEAT, Material.WHEAT_SEEDS);
        CROP_REPLANT_COSTS.put(Material.CARROTS, Material.CARROT);
        CROP_REPLANT_COSTS.put(Material.POTATOES, Material.POTATO);
        CROP_REPLANT_COSTS.put(Material.BEETROOTS, Material.BEETROOT_SEEDS);
        CROP_REPLANT_COSTS.put(Material.NETHER_WART, Material.NETHER_WART);
        CROP_REPLANT_COSTS.put(Material.COCOA, Material.COCOA_BEANS);
    }

    @Override
    public String id() {
        return "vanilla";
    }

    @Override
    public boolean supports(Block block, @Nullable SlimefunItem sfItem) {
        if (sfItem != null || block == null) {
            return false;
        }
        return CROP_REPLANT_COSTS.containsKey(block.getType())
                && block.getBlockData() instanceof Ageable;
    }

    @Override
    public boolean isMature(Block block, @Nullable SlimefunItem sfItem) {
        if (!(block.getBlockData() instanceof Ageable ageable)) {
            return false;
        }
        return ageable.getMaximumAge() > 0 && ageable.getAge() >= ageable.getMaximumAge();
    }

    @Override
    public List<ItemStack> computeDrops(
            Block block,
            @Nullable SlimefunItem sfItem,
            ItemStack effectiveTool,
            Player player
    ) {
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack drop : block.getDrops(effectiveTool, player)) {
            if (drop != null && !drop.getType().isAir() && drop.getAmount() > 0) {
                drops.add(drop.clone());
            }
        }
        return drops;
    }

    @Override
    public boolean deductReplantCost(List<ItemStack> drops, Block block, @Nullable SlimefunItem sfItem) {
        Material requiredSeed = CROP_REPLANT_COSTS.get(block.getType());
        if (requiredSeed == null) {
            return false;
        }
        return deductOneByMaterial(drops, requiredSeed);
    }

    @Override
    public boolean replant(Block block, @Nullable SlimefunItem sfItem) {
        if (!(block.getBlockData() instanceof Ageable ageable)) {
            return false;
        }
        ageable.setAge(0);
        block.setBlockData(ageable, true);
        return true;
    }

    static boolean deductOneByMaterial(List<ItemStack> drops, Material targetMaterial) {
        for (int i = 0; i < drops.size(); i++) {
            ItemStack stack = drops.get(i);
            if (stack == null || stack.getType() != targetMaterial || stack.getAmount() <= 0) {
                continue;
            }
            if (SlimefunItem.getByItem(stack) != null) {
                continue;
            }
            if (stack.getAmount() == 1) {
                drops.remove(i);
            } else {
                stack.setAmount(stack.getAmount() - 1);
            }
            return true;
        }
        return false;
    }
}