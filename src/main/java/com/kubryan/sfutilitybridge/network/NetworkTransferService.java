package com.kubryan.sfutilitybridge.network;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkTransferService {

    private static final long ACTION_COOLDOWN_MS = 150L;

    private final SFUtilityBridge plugin;
    private final NetworkBindingManager bindingManager;
    private final Set<UUID> activeTransfers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastActionMillis = new ConcurrentHashMap<>();

    public NetworkTransferService(SFUtilityBridge plugin, NetworkBindingManager bindingManager) {
        this.plugin = plugin;
        this.bindingManager = bindingManager;
    }

    public boolean isNetworksAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("Networks");
    }

    /**
     * 從網路提取指定數量（例如 1 個或 1 組）放入玩家背包。
     */
    public TransferResult extractToPlayerInventory(Player player, ItemStack templateItem, int requestedAmount) {
        if (templateItem == null || templateItem.getType().isAir() || requestedAmount <= 0) {
            return TransferResult.failure("無效的提取物品或數量。");
        }
        return executeLockedTransfer(player, templateItem, (transceiverLoc, singleTemplate) -> {
            int maxSpace = calculateMaxInsertable(player.getInventory(), singleTemplate);
            if (maxSpace <= 0) {
                return TransferResult.failure("背包空間不足，無法再放入物品。");
            }

            int available = NetworksExpansionHook.getAvailableAmount(transceiverLoc, singleTemplate);
            int actualWithdraw = Math.min(Math.min(requestedAmount, maxSpace), available);
            if (actualWithdraw <= 0) {
                return TransferResult.failure("網路中已無此物品。");
            }

            ItemStack withdrawnStack = NetworksExpansionHook.withdraw(transceiverLoc, singleTemplate, actualWithdraw);
            if (withdrawnStack == null || withdrawnStack.getType().isAir() || withdrawnStack.getAmount() <= 0) {
                return TransferResult.failure("從網路提取物品失敗，未變更任何庫存。");
            }

            int withdrawnCount = withdrawnStack.getAmount();
            int added = addExactToInventory(player.getInventory(), singleTemplate, withdrawnCount);
            if (added < withdrawnCount) {
                ItemStack leftover = singleTemplate.clone();
                leftover.setAmount(withdrawnCount - added);
                int unreturned = NetworksExpansionHook.returnLeftover(transceiverLoc, leftover);
                if (unreturned > 0) {
                    ItemStack drop = singleTemplate.clone();
                    drop.setAmount(unreturned);
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
            return TransferResult.success(added, "已提取 " + added + " 個物品至背包。");
        });
    }

    /**
     * 將玩家背包中的指定物品補齊至 targetAmount（僅補齊至玩家背包）。
     */
    public TransferResult topUpPlayerInventory(Player player, ItemStack templateItem, int targetAmount) {
        if (templateItem == null || templateItem.getType().isAir() || targetAmount <= 0) {
            return TransferResult.failure("無效的補料物品或數量設定。");
        }
        return executeLockedTransfer(player, templateItem, (transceiverLoc, singleTemplate) -> {
            int currentOwned = countMatchingItems(player.getInventory(), singleTemplate);
            int needed = targetAmount - currentOwned;
            if (needed <= 0) {
                return TransferResult.success(0, "背包內已有足夠數量（目前 " + currentOwned + " 個）。");
            }

            int maxSpace = calculateMaxInsertable(player.getInventory(), singleTemplate);
            if (maxSpace <= 0) {
                return TransferResult.failure("背包空間不足，無法再放入物品。");
            }

            int desiredWithdraw = Math.min(needed, maxSpace);
            int availableInNetwork = NetworksExpansionHook.getAvailableAmount(transceiverLoc, singleTemplate);
            int actualWithdraw = Math.min(desiredWithdraw, availableInNetwork);
            if (actualWithdraw <= 0) {
                return TransferResult.failure("網路中缺少足夠的目標物品。");
            }

            ItemStack withdrawnStack = NetworksExpansionHook.withdraw(transceiverLoc, singleTemplate, actualWithdraw);
            if (withdrawnStack == null || withdrawnStack.getType().isAir() || withdrawnStack.getAmount() <= 0) {
                return TransferResult.failure("從網路提取物品失敗，未變更任何庫存。");
            }

            int withdrawnCount = withdrawnStack.getAmount();
            int added = addExactToInventory(player.getInventory(), singleTemplate, withdrawnCount);
            if (added < withdrawnCount) {
                ItemStack leftover = singleTemplate.clone();
                leftover.setAmount(withdrawnCount - added);
                int unreturned = NetworksExpansionHook.returnLeftover(transceiverLoc, leftover);
                if (unreturned > 0) {
                    ItemStack drop = singleTemplate.clone();
                    drop.setAmount(unreturned);
                    player.getWorld().dropItemNaturally(player.getLocation(), drop);
                }
            }
            return TransferResult.success(added, "已從網路補齊 " + added + " 個物品至背包。");
        });
    }

    private TransferResult executeLockedTransfer(Player player, ItemStack templateItem, TransferAction action) {
        if (!Bukkit.isPrimaryThread()) {
            plugin.getLogger().warning("網路物品轉移必須在主執行緒呼叫，已拒絕非同步操作。");
            return TransferResult.failure("請在主執行緒執行網路物品轉移。");
        }
        if (player == null || !player.isOnline()) {
            return TransferResult.failure("玩家不在線上。");
        }
        if (!isNetworksAvailable()) {
            return TransferResult.failure("未偵測到已啟用的 Networks 插件。");
        }

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long prev = lastActionMillis.get(uuid);
        if (prev != null && (now - prev) < ACTION_COOLDOWN_MS) {
            return TransferResult.failure("操作過於頻繁，請稍後再試。");
        }
        if (!activeTransfers.add(uuid)) {
            return TransferResult.failure("正在處理上一筆網路轉移，請稍候。");
        }
        lastActionMillis.put(uuid, now);

        try {
            NetworkBindingManager.AccessCheckResult check = bindingManager.validatePlayerAccess(player);
            if (!check.allowed()) {
                return TransferResult.failure(check.errorMessage());
            }

            ItemStack singleTemplate = templateItem.clone();
            singleTemplate.setAmount(1);
            return action.apply(check.transceiverLocation(), singleTemplate);
        } finally {
            activeTransfers.remove(uuid);
        }
    }

    private int countMatchingItems(PlayerInventory inv, ItemStack singleTemplate) {
        int count = 0;
        for (ItemStack stack : inv.getStorageContents()) {
            if (stack != null && !stack.getType().isAir() && stack.isSimilar(singleTemplate)) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    private int calculateMaxInsertable(PlayerInventory inv, ItemStack singleTemplate) {
        int maxStack = Math.max(1, singleTemplate.getMaxStackSize());
        int capacity = 0;
        for (ItemStack stack : inv.getStorageContents()) {
            if (stack == null || stack.getType().isAir()) {
                capacity += maxStack;
            } else if (stack.isSimilar(singleTemplate) && stack.getAmount() < maxStack) {
                capacity += (maxStack - stack.getAmount());
            }
        }
        return capacity;
    }

    private int addExactToInventory(PlayerInventory inv, ItemStack singleTemplate, int amount) {
        int remaining = amount;
        int maxStack = Math.max(1, singleTemplate.getMaxStackSize());
        ItemStack[] storage = inv.getStorageContents();

        for (int i = 0; i < storage.length && remaining > 0; i++) {
            ItemStack stack = storage[i];
            if (stack != null && !stack.getType().isAir() && stack.isSimilar(singleTemplate) && stack.getAmount() < maxStack) {
                int add = Math.min(remaining, maxStack - stack.getAmount());
                stack.setAmount(stack.getAmount() + add);
                remaining -= add;
            }
        }

        for (int i = 0; i < storage.length && remaining > 0; i++) {
            ItemStack stack = storage[i];
            if (stack == null || stack.getType().isAir()) {
                int add = Math.min(remaining, maxStack);
                ItemStack toPlace = singleTemplate.clone();
                toPlace.setAmount(add);
                storage[i] = toPlace;
                remaining -= add;
            }
        }

        inv.setStorageContents(storage);
        return amount - remaining;
    }

    public void clearPlayer(UUID uuid) {
        activeTransfers.remove(uuid);
        lastActionMillis.remove(uuid);
    }

    public void clearAll() {
        activeTransfers.clear();
        lastActionMillis.clear();
    }

    @FunctionalInterface
    private interface TransferAction {
        TransferResult apply(Location transceiverLoc, ItemStack singleTemplate);
    }

    public record TransferResult(boolean success, int transferredAmount, String message) {
        public static TransferResult success(int amount, String message) {
            return new TransferResult(true, amount, message);
        }

        public static TransferResult failure(String message) {
            return new TransferResult(false, 0, message);
        }
    }
}