package com.kubryan.sfutilitybridge.logistics;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Hopper;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * 物流智慧跳格主動搬運工具（供 #5 熔爐守衛、#6 漏斗過濾與 #7 漏斗計數器共用）：
 * <ul>
 *     <li>防止取消 {@code InventoryMoveItemEvent} 後，上游容器第 0 格雜物長期餓死下游熔爐或過濾漏斗。</li>
 *     <li>一律延後至下一個 tick 執行、同組來源→目標每 tick 僅排程一次，並強制維持原版 8 tick 傳輸冷卻，絕不加速也杜絕同步改動造成的複製風險。</li>
 *     <li>支援註冊主動搬運回呼，讓 #7 漏斗計數器能精準累計由跳格搬運實際進入漏斗的物品。</li>
 * </ul>
 */
public final class LogisticsTransferHelper {

    /** 原版漏斗傳輸間隔為 8 ticks（約 400ms），避免跳格搬運超速 */
    public static final long VANILLA_HOPPER_COOLDOWN_TICKS = 8L;

    private static final Set<String> PENDING_KEYS = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> LAST_TRANSFER_TICK = new ConcurrentHashMap<>();
    private static final List<BiConsumer<Inventory, ItemStack>> ACTIVE_TRANSFER_LISTENERS = new CopyOnWriteArrayList<>();

    private LogisticsTransferHelper() {
    }

    public static void registerActiveTransferListener(BiConsumer<Inventory, ItemStack> listener) {
        if (listener != null) {
            ACTIVE_TRANSFER_LISTENERS.add(listener);
        }
    }

    public static void unregisterActiveTransferListener(BiConsumer<Inventory, ItemStack> listener) {
        if (listener != null) {
            ACTIVE_TRANSFER_LISTENERS.remove(listener);
        }
    }

    public static void notifyActiveTransfer(Inventory destination, ItemStack movedSingleItem) {
        if (destination == null || movedSingleItem == null || movedSingleItem.getType().isAir()) {
            return;
        }
        for (BiConsumer<Inventory, ItemStack> listener : ACTIVE_TRANSFER_LISTENERS) {
            try {
                listener.accept(destination, movedSingleItem);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void clearState() {
        PENDING_KEYS.clear();
        LAST_TRANSFER_TICK.clear();
    }

    public static String pairKey(Location source, Location destination) {
        return locationKey(source) + "->" + locationKey(destination);
    }

    public static String locationKey(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return "null";
        }
        return loc.getWorld().getName() + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }

    /**
     * 檢查是否可排程跳格搬運（冷卻保護＋單 tick 去重）。
     */
    public static boolean trySchedule(Plugin plugin, String transferKey, Runnable task) {
        if (plugin == null || !plugin.isEnabled() || transferKey == null || task == null) {
            return false;
        }
        long currentTick = Bukkit.getCurrentTick();
        if (!isCooldownReady(LAST_TRANSFER_TICK.get(transferKey), currentTick, VANILLA_HOPPER_COOLDOWN_TICKS)) {
            return false;
        }
        if (!PENDING_KEYS.add(transferKey)) {
            return false;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            PENDING_KEYS.remove(transferKey);
            if (!plugin.isEnabled()) {
                return;
            }
            long nowTick = Bukkit.getCurrentTick();
            if (!isCooldownReady(LAST_TRANSFER_TICK.get(transferKey), nowTick, VANILLA_HOPPER_COOLDOWN_TICKS)) {
                return;
            }
            LAST_TRANSFER_TICK.put(transferKey, nowTick);
            if (LAST_TRANSFER_TICK.size() > 4096) {
                pruneStaleCooldowns(nowTick);
            }
            task.run();
        });
        return true;
    }

    /**
     * 檢查位於指定座標的漏斗目前是否遭到紅石鎖定（若非漏斗方塊則回傳 false）。
     */
    public static boolean isHopperRedstoneLocked(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return false;
        }
        World world = loc.getWorld();
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return true;
        }
        Block block = world.getBlockAt(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        BlockData data = block.getBlockData();
        return data instanceof Hopper hopperData && !hopperData.isEnabled();
    }

    public static boolean isCooldownReady(Long lastTick, long currentTick, long minIntervalTicks) {
        if (lastTick == null) {
            return true;
        }
        return (currentTick - lastTick) >= minIntervalTicks;
    }

    private static void pruneStaleCooldowns(long nowTick) {
        LAST_TRANSFER_TICK.entrySet().removeIf(entry -> (nowTick - entry.getValue()) > 1200L);
    }
}
