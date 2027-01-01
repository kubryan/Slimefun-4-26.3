package com.kubryan.sfutilitybridge.storage;

import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.inventory.DoubleChestInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 原版純儲物容器適配器：
 * 支援儲物箱（含雙箱）、陷阱箱、木桶、所有顏色界伏盒，以及未來原版新增的 *_CHEST 變體（排除終界箱）。
 * 明確排除熔爐、高爐、煙燻爐、漏斗、投擲器、發射器、釀造台、合成器、雕紋書櫃等功能性方塊，
 * 亦不誤掃已由 Slimefun BlockStorage 管理的黏液科技機器方塊。
 */
public class VanillaContainerAdapter implements StorageContainerAdapter {

    @Override
    public String getAdapterId() {
        return "vanilla";
    }

    @Override
    public boolean supports(Block block) {
        if (block == null) {
            return false;
        }
        if (!isSupportedVanillaStorageMaterial(block.getType())) {
            return false;
        }
        // 若該位置是黏液科技機器／自訂方塊，交由未來專屬的 SlimefunContainerAdapter 處理，避免原版適配器誤抓
        try {
            if (BlockStorage.check(block) != null) {
                return false;
            }
        } catch (Throwable ignored) {
            // Slimefun 尚未就緒或未安裝時忽略
        }
        return true;
    }

    @Override
    public @org.jetbrains.annotations.Nullable ResolvedContainer resolve(Block block) {
        return resolveInternal(block, true);
    }

    /**
     * 當呼叫端已確認該方塊不具 Slimefun {@code BlockStorage} 資料時，可略過重複查詢。
     */
    public @org.jetbrains.annotations.Nullable ResolvedContainer resolveKnownVanilla(Block block) {
        return resolveInternal(block, false);
    }

    private @org.jetbrains.annotations.Nullable ResolvedContainer resolveInternal(Block block, boolean checkSlimefun) {
        if (block == null || !isSupportedVanillaStorageMaterial(block.getType())) {
            return null;
        }
        if (checkSlimefun) {
            try {
                if (BlockStorage.check(block) != null) {
                    return null;
                }
            } catch (Throwable ignored) {
            }
        }
        BlockState state = block.getState(false);
        if (!(state instanceof Container container)) {
            return null;
        }
        Inventory inv = container.getInventory();
        String canonicalKey = computeCanonicalKey(block, inv);
        return new ResolvedContainer(canonicalKey, List.of(new VanillaInventoryEndpoint(inv, block)));
    }

    @Override
    public List<Inventory> getInventories(Block block) {
        if (!supports(block)) {
            return Collections.emptyList();
        }
        BlockState state = block.getState(false);
        if (!(state instanceof Container container)) {
            return Collections.emptyList();
        }
        Inventory inv = container.getInventory();
        return List.of(inv);
    }

    @Override
    public List<StorageEndpoint> getEndpoints(Block block) {
        ResolvedContainer resolved = resolveInternal(block, true);
        return resolved != null ? resolved.endpoints() : Collections.emptyList();
    }

    @Override
    public String getCanonicalKey(Block block) {
        if (block == null) {
            return "";
        }
        BlockState state = block.getState(false);
        if (state instanceof Container container) {
            return computeCanonicalKey(block, container.getInventory());
        }
        return "b:" + formatLoc(block.getLocation());
    }

    private static String computeCanonicalKey(Block block, Inventory inv) {
        if (inv instanceof DoubleChestInventory doubleInv) {
            Location left = doubleInv.getLeftSide().getLocation();
            Location right = doubleInv.getRightSide().getLocation();
            if (left != null && right != null) {
                String a = formatLoc(left);
                String b = formatLoc(right);
                return a.compareTo(b) <= 0 ? "dc:" + a + "|" + b : "dc:" + b + "|" + a;
            }
        }
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof DoubleChest dc && dc.getLocation() != null) {
            return "dc:" + formatLoc(dc.getLocation());
        }
        return "b:" + formatLoc(block.getLocation());
    }

    public static boolean isSupportedVanillaStorageMaterial(Material type) {
        if (type == null || type.isAir()) {
            return false;
        }
        if (type == Material.CHEST || type == Material.TRAPPED_CHEST || type == Material.BARREL) {
            return true;
        }
        if (Tag.SHULKER_BOXES.isTagged(type)) {
            return true;
        }
        // 相容新版原版儲物箱變體（如銅箱 COPPER_CHEST 等），但排除終界箱（個人雲端箱非實體共享容器）
        String name = type.name().toUpperCase(Locale.ROOT);
        return name.endsWith("_CHEST") && type != Material.ENDER_CHEST;
    }

    private static String formatLoc(Location loc) {
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "unknown";
        return worldName + ":" + loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }
}
