package com.kubryan.sfutilitybridge.jei;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.logistics.FurnaceIngredientGuardManager;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JEI 配方轉移（{@code +} 一鍵擺料）伺服器端執行器（零 NMS，直接操作 Paper {@link InventoryView}）：
 * <p>
 * 嚴格比照上游 {@code BasicRecipeTransferHandlerServer#setItemsWithResult} 語意，支援單組轉移、
 * Shift 最大堆疊轉移（{@code maxTransfer}）、完整組別回滾（{@code requireCompleteSets}）、
 * 舊材料清空歸還與背包防遺失保護。
 */
public final class JeiRecipeTransferExecutor {

    private record RequiredTransfer(int craftingSlot, int hintSlot, ItemStack template, int count) {
    }

    private final SFUtilityBridge plugin;

    public JeiRecipeTransferExecutor(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public boolean execute(Player player, JeiProtocolCodec.RecipeTransferRequest request) {
        if (player == null || !player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) {
            return false;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return false;
        }
        if (plugin.getLinkedInventoryManager() != null
                && plugin.getLinkedInventoryManager().getSessionByTarget(player.getUniqueId()) != null) {
            return false;
        }
        if (plugin.getShulkerOpenInHandManager() != null
                && plugin.getShulkerOpenInHandManager().hasOpenSession(player)) {
            return false;
        }

        InventoryView view = player.getOpenInventory();
        if (view == null) {
            return false;
        }
        // 自訂插件 GUI（非原版容器）一律拒絕，避免透過偽造封包動到選單按鈕
        if (view.getTopInventory().getHolder() instanceof com.kubryan.sfutilitybridge.gui.BaseMenu) {
            return false;
        }

        JeiContainerPolicy.SlotRange allowedRange = JeiContainerPolicy.resolveAllowedRange(
                view.getType(), view.getTopInventory().getSize());
        if (!JeiContainerPolicy.validateRequest(allowedRange, request, view.countSlots())) {
            return false;
        }

        List<RequiredTransfer> requiredTransfers = buildRequiredTransfers(view, request.transferOperations());
        if (requiredTransfers == null || requiredTransfers.isEmpty()) {
            return false;
        }

        // 若目標為原版熔爐／煙燻爐／高爐原料格（slot 0），遵守熔爐原料格守衛避免透過 JEI 塞入 Slimefun 不可燒物品
        FurnaceIngredientGuardManager.FurnaceKind furnaceKind = resolveFurnaceKind(view.getType());
        if (furnaceKind != null) {
            FurnaceIngredientGuardManager guard = plugin.getFurnaceIngredientGuardManager();
            if (guard != null && guard.isFeatureEnabled()) {
                for (RequiredTransfer req : requiredTransfers) {
                    if (req.craftingSlot() == 0 && !guard.canSmelt(furnaceKind, req.template())) {
                        return false;
                    }
                }
            }
        }

        boolean transferAsCompleteSets = request.requireCompleteSets() || !request.maxTransfer();
        Map<Integer, ItemStack> takenForCrafting = takeItemsFromInventory(
                view,
                requiredTransfers,
                request.craftingSlots(),
                request.inventorySlots(),
                transferAsCompleteSets,
                request.maxTransfer()
        );
        if (takenForCrafting.isEmpty()) {
            return false;
        }

        // 清空合成格殘留材料
        List<ItemStack> clearedCraftingItems = clearCraftingGrid(view, request.craftingSlots());

        // 將抽取出的材料填入合成格
        List<ItemStack> remainderItems = putItemsIntoCraftingGrid(view, takenForCrafting, request.requireCompleteSets());

        // 將清空的舊材料與多餘餘數安全歸還玩家背包
        stowItems(player, view, request.inventorySlots(), clearedCraftingItems);
        stowItems(player, view, request.inventorySlots(), remainderItems);

        player.updateInventory();
        return true;
    }

    private static @Nullable FurnaceIngredientGuardManager.FurnaceKind resolveFurnaceKind(InventoryType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case FURNACE -> FurnaceIngredientGuardManager.FurnaceKind.FURNACE;
            case SMOKER -> FurnaceIngredientGuardManager.FurnaceKind.SMOKER;
            case BLAST_FURNACE -> FurnaceIngredientGuardManager.FurnaceKind.BLAST_FURNACE;
            default -> null;
        };
    }

    private static @Nullable List<RequiredTransfer> buildRequiredTransfers(
            InventoryView view,
            List<JeiProtocolCodec.TransferOperation> operations
    ) {
        List<RequiredTransfer> list = new ArrayList<>(operations.size());
        Map<Integer, ItemStack> expectedTargetBySlot = new HashMap<>();

        for (JeiProtocolCodec.TransferOperation op : operations) {
            ItemStack source = view.getItem(op.inventorySlotId());
            if (isEmpty(source)) {
                return null;
            }
            ItemStack template = source.asOne();
            ItemStack existingTarget = expectedTargetBySlot.putIfAbsent(op.craftingSlotId(), template);
            if (existingTarget != null && !existingTarget.isSimilar(template)) {
                return null;
            }
            list.add(new RequiredTransfer(op.craftingSlotId(), op.inventorySlotId(), template, op.count()));
        }
        return list;
    }

    private static Map<Integer, ItemStack> takeItemsFromInventory(
            InventoryView view,
            List<RequiredTransfer> requiredTransfers,
            List<Integer> craftingSlots,
            List<Integer> inventorySlots,
            boolean transferAsCompleteSets,
            boolean maxTransfer
    ) {
        if (!maxTransfer) {
            return removeOneSet(view, requiredTransfers, craftingSlots, inventorySlots, transferAsCompleteSets);
        }

        List<RequiredTransfer> remaining = new ArrayList<>(requiredTransfers);
        Map<Integer, ItemStack> accumulated = new LinkedHashMap<>();

        // 最多疊加至單格上限（64 組以內）
        for (int guard = 0; guard < 64; guard++) {
            removeFullRecipeSlots(remaining, accumulated);
            if (remaining.isEmpty()) {
                break;
            }
            Map<Integer, ItemStack> oneSet = removeOneSet(
                    view, remaining, craftingSlots, inventorySlots, transferAsCompleteSets);
            if (oneSet.isEmpty()) {
                break;
            }
            mergeInto(accumulated, oneSet);
        }
        return accumulated;
    }

    private static void removeFullRecipeSlots(
            List<RequiredTransfer> remaining,
            Map<Integer, ItemStack> accumulated
    ) {
        Set<Integer> fullSlots = new HashSet<>();
        for (RequiredTransfer req : remaining) {
            ItemStack current = accumulated.get(req.craftingSlot());
            if (isEmpty(current)) {
                continue;
            }
            int requiredPerSet = 0;
            for (RequiredTransfer other : remaining) {
                if (other.craftingSlot() == req.craftingSlot()) {
                    requiredPerSet += other.count();
                }
            }
            if (current.getAmount() + requiredPerSet > current.getMaxStackSize()) {
                fullSlots.add(req.craftingSlot());
            }
        }
        remaining.removeIf(req -> fullSlots.contains(req.craftingSlot()));
    }

    private static Map<Integer, ItemStack> removeOneSet(
            InventoryView view,
            List<RequiredTransfer> requiredTransfers,
            List<Integer> craftingSlots,
            List<Integer> inventorySlots,
            boolean transferAsCompleteSets
    ) {
        Map<Integer, ItemStack> rollbackSnapshot = transferAsCompleteSets ? new HashMap<>() : null;
        Map<Integer, ItemStack> foundInSet = new LinkedHashMap<>();

        for (RequiredTransfer req : requiredTransfers) {
            int sourceSlot = findSourceSlot(view, req.template(), req.count(), craftingSlots, inventorySlots, req.hintSlot());
            if (sourceSlot >= 0) {
                ItemStack slotStack = view.getItem(sourceSlot);
                if (rollbackSnapshot != null && !rollbackSnapshot.containsKey(sourceSlot)) {
                    rollbackSnapshot.put(sourceSlot, isEmpty(slotStack) ? null : slotStack.clone());
                }
                ItemStack taken = slotStack.asQuantity(req.count());
                int left = slotStack.getAmount() - req.count();
                view.setItem(sourceSlot, left > 0 ? slotStack.asQuantity(left) : null);
                mergeSingle(foundInSet, req.craftingSlot(), taken);
            } else if (transferAsCompleteSets) {
                // 湊不齊一整組，無損回滾本輪已扣除的所有槽位
                for (Map.Entry<Integer, ItemStack> entry : rollbackSnapshot.entrySet()) {
                    view.setItem(entry.getKey(), entry.getValue());
                }
                return Map.of();
            }
        }
        return foundInSet;
    }

    private static int findSourceSlot(
            InventoryView view,
            ItemStack template,
            int needed,
            List<Integer> craftingSlots,
            List<Integer> inventorySlots,
            int hintSlot
    ) {
        if (matchesSlot(view, hintSlot, template, needed)) {
            return hintSlot;
        }
        for (int slot : craftingSlots) {
            if (matchesSlot(view, slot, template, needed)) {
                return slot;
            }
        }
        for (int slot : inventorySlots) {
            if (matchesSlot(view, slot, template, needed)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean matchesSlot(InventoryView view, int slot, ItemStack template, int needed) {
        ItemStack stack = view.getItem(slot);
        return !isEmpty(stack) && stack.getAmount() >= needed && stack.isSimilar(template);
    }

    private static List<ItemStack> clearCraftingGrid(InventoryView view, List<Integer> craftingSlots) {
        List<ItemStack> cleared = new ArrayList<>();
        for (int slot : craftingSlots) {
            ItemStack item = view.getItem(slot);
            if (!isEmpty(item)) {
                cleared.add(item.clone());
                view.setItem(slot, null);
            }
        }
        return cleared;
    }

    private static List<ItemStack> putItemsIntoCraftingGrid(
            InventoryView view,
            Map<Integer, ItemStack> takenForCrafting,
            boolean requireCompleteSets
    ) {
        int slotLimit = Integer.MAX_VALUE;
        if (requireCompleteSets) {
            for (ItemStack stack : takenForCrafting.values()) {
                if (!isEmpty(stack)) {
                    slotLimit = Math.min(slotLimit, stack.getMaxStackSize());
                }
            }
        }

        List<ItemStack> remainders = new ArrayList<>();
        for (Map.Entry<Integer, ItemStack> entry : takenForCrafting.entrySet()) {
            int craftSlot = entry.getKey();
            ItemStack stack = entry.getValue();
            if (isEmpty(stack)) {
                continue;
            }
            int cap = Math.min(stack.getMaxStackSize(), slotLimit);
            if (stack.getAmount() <= cap) {
                view.setItem(craftSlot, stack);
            } else {
                view.setItem(craftSlot, stack.asQuantity(cap));
                remainders.add(stack.asQuantity(stack.getAmount() - cap));
            }
        }
        return remainders;
    }

    private static void stowItems(
            Player player,
            InventoryView view,
            List<Integer> inventorySlots,
            List<ItemStack> items
    ) {
        for (ItemStack item : items) {
            if (isEmpty(item)) {
                continue;
            }
            int remaining = item.getAmount();

            // 1. 先合併進背包已有同類且未滿的堆疊
            for (int slot : inventorySlots) {
                if (remaining <= 0) break;
                ItemStack existing = view.getItem(slot);
                if (!isEmpty(existing) && existing.isSimilar(item)) {
                    int space = existing.getMaxStackSize() - existing.getAmount();
                    if (space > 0) {
                        int add = Math.min(space, remaining);
                        view.setItem(slot, existing.asQuantity(existing.getAmount() + add));
                        remaining -= add;
                    }
                }
            }

            // 2. 再放進背包空格
            for (int slot : inventorySlots) {
                if (remaining <= 0) break;
                ItemStack existing = view.getItem(slot);
                if (isEmpty(existing)) {
                    int add = Math.min(item.getMaxStackSize(), remaining);
                    view.setItem(slot, item.asQuantity(add));
                    remaining -= add;
                }
            }

            // 3. 最後兜底：歸還主背包或自然掉落，絕不吞物
            if (remaining > 0) {
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.asQuantity(remaining));
                for (ItemStack drop : overflow.values()) {
                    if (!isEmpty(drop)) {
                        player.getWorld().dropItemNaturally(player.getLocation(), drop);
                    }
                }
            }
        }
    }

    private static void mergeInto(Map<Integer, ItemStack> target, Map<Integer, ItemStack> addition) {
        for (Map.Entry<Integer, ItemStack> e : addition.entrySet()) {
            mergeSingle(target, e.getKey(), e.getValue());
        }
    }

    private static void mergeSingle(Map<Integer, ItemStack> map, int slot, ItemStack stack) {
        if (isEmpty(stack)) {
            return;
        }
        ItemStack existing = map.get(slot);
        if (isEmpty(existing)) {
            map.put(slot, stack.clone());
        } else {
            existing.setAmount(existing.getAmount() + stack.getAmount());
        }
    }

    private static boolean isEmpty(@Nullable ItemStack stack) {
        return stack == null || stack.getAmount() <= 0 || stack.getType().isAir();
    }
}
