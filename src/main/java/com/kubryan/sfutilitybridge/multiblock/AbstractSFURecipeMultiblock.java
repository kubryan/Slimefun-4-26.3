package com.kubryan.sfutilitybridge.multiblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * 配方加工型多方塊子類別（建立在 {@link AbstractSFUMultiblock} 之上，示範如何以一般互動基底衍生出配方機器）。
 * 子類別只需指定輸入容器字元（例如發射器 {@code 'D'}）並呼叫 {@link #registerMachineRecipe(ItemStack[], ItemStack)} 即可。
 */
public abstract class AbstractSFURecipeMultiblock extends AbstractSFUMultiblock {

    public record MachineRecipe(ItemStack[] inputs, ItemStack output) {}

    private final char inputContainerSymbol;
    private final List<MachineRecipe> machineRecipes = new ArrayList<>();

    protected AbstractSFURecipeMultiblock(
            SFUtilityBridge plugin,
            ItemGroup itemGroup,
            SlimefunItemStack item,
            MultiblockStructure structure,
            char inputContainerSymbol
    ) {
        super(plugin, itemGroup, item, structure);
        this.inputContainerSymbol = inputContainerSymbol;
    }

    protected final void registerMachineRecipe(ItemStack[] inputs, ItemStack output) {
        if (inputs == null || output == null || output.getType().isAir()) {
            return;
        }
        machineRecipes.add(new MachineRecipe(inputs.clone(), output.clone()));
    }

    @Override
    public void onMultiblockInteract(Player player, Block triggerBlock, MultiblockValidator.MultiblockMatch match) {
        Block containerBlock = match.getFirstBlock(inputContainerSymbol);
        if (containerBlock == null || !(containerBlock.getState() instanceof Container container)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.multiblock-no-container",
                    "&c找不到多方塊的輸入容器方塊。");
            return;
        }

        Inventory inv = container.getInventory();
        for (MachineRecipe recipe : machineRecipes) {
            if (matchesAndConsume(inv, recipe.inputs())) {
                HashMap<Integer, ItemStack> overflow = inv.addItem(recipe.output().clone());
                for (ItemStack drop : overflow.values()) {
                    triggerBlock.getWorld().dropItemNaturally(triggerBlock.getLocation().add(0.5, 1.0, 0.5), drop);
                }
                player.playSound(triggerBlock.getLocation(), Sound.BLOCK_ANVIL_USE, 0.7f, 1.2f);
                return;
            }
        }

        player.playSound(triggerBlock.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
        BaseMenu.sendConfigMessage(plugin, player, "messages.multiblock-no-matching-recipe",
                "&e輸入容器內的材料不符合任何已知配方。");
    }

    private static boolean matchesAndConsume(Inventory inv, ItemStack[] required) {
        ItemStack[] contents = inv.getStorageContents();
        int[] takeFromSlot = new int[contents.length];

        for (ItemStack req : required) {
            if (req == null || req.getType().isAir() || req.getAmount() <= 0) {
                continue;
            }
            int remaining = req.getAmount();
            for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
                ItemStack cur = contents[slot];
                if (cur == null || cur.getType().isAir()) {
                    continue;
                }
                int available = cur.getAmount() - takeFromSlot[slot];
                if (available <= 0 || !cur.isSimilar(req)) {
                    continue;
                }
                int take = Math.min(remaining, available);
                takeFromSlot[slot] += take;
                remaining -= take;
            }
            if (remaining > 0) {
                return false;
            }
        }

        for (int slot = 0; slot < contents.length; slot++) {
            if (takeFromSlot[slot] <= 0) {
                continue;
            }
            ItemStack cur = contents[slot];
            int left = cur.getAmount() - takeFromSlot[slot];
            if (left <= 0) {
                contents[slot] = null;
            } else {
                cur.setAmount(left);
                contents[slot] = cur;
            }
        }
        inv.setStorageContents(contents);
        return true;
    }

    @Override
    protected List<ItemStack> getExtraDisplayRecipes() {
        List<ItemStack> extra = new ArrayList<>();
        for (MachineRecipe r : machineRecipes) {
            if (r.inputs().length > 0 && r.inputs()[0] != null) {
                extra.add(r.inputs()[0].clone());
                extra.add(r.output().clone());
            }
        }
        return extra;
    }
}
