package com.kubryan.sfutilitybridge.network;

import io.github.sefiraat.networks.NetworkStorage;
import io.github.sefiraat.networks.network.NetworkRoot;
import io.github.sefiraat.networks.network.NodeDefinition;
import io.github.sefiraat.networks.network.stackcaches.ItemRequest;
import io.github.sefiraat.networks.slimefun.tools.NetworkRemote;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.Map;

/**
 * 僅在伺服器已啟用 Networks (NetworksExpansion) 時才呼叫此類別，避免未安裝時發生類別載入錯誤。
 */
public final class NetworksExpansionHook {

    private static final BlockFace[] ADJACENT_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
            BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private NetworksExpansionHook() {}

    public record ResolvedNetwork(NetworkRoot root, Location accessorLocation) {}

    /**
     * 從無線收發器的六個相鄰方塊尋找已接入的 Networks 節點與根網路。
     */
    public static ResolvedNetwork resolveAdjacentNetwork(Location transceiverLocation) {
        if (transceiverLocation == null || transceiverLocation.getWorld() == null) {
            return null;
        }
        if (!isChunkLoaded(transceiverLocation)) {
            return null;
        }
        Block center = transceiverLocation.getBlock();
        for (BlockFace face : ADJACENT_FACES) {
            Block neighbor = center.getRelative(face);
            Location neighborLoc = neighbor.getLocation();
            if (!isChunkLoaded(neighborLoc)) {
                continue;
            }
            NodeDefinition definition = NetworkStorage.getNode(neighborLoc);
            if (definition != null && definition.getNode() != null && definition.getNode().getRoot() != null) {
                return new ResolvedNetwork(definition.getNode().getRoot(), neighborLoc);
            }
        }
        return null;
    }

    public static boolean hasAdjacentNetwork(Location transceiverLocation) {
        return resolveAdjacentNetwork(transceiverLocation) != null;
    }

    public static boolean isNetworkRemote(ItemStack itemStack) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return false;
        }
        return SlimefunItem.getByItem(itemStack) instanceof NetworkRemote;
    }

    /**
     * 取得 NetworkRemote 的範圍設定：150、500、0（同世界無限）、-1（跨維度無限）。
     * 若非 NetworkRemote 則回傳 Integer.MIN_VALUE。
     */
    public static int getRemoteRange(ItemStack itemStack) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return Integer.MIN_VALUE;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(itemStack);
        if (sfItem instanceof NetworkRemote remote) {
            return remote.getRange();
        }
        return Integer.MIN_VALUE;
    }

    public static int getAvailableAmount(Location transceiverLocation, ItemStack singleTemplate) {
        ResolvedNetwork resolved = resolveAdjacentNetwork(transceiverLocation);
        if (resolved == null || singleTemplate == null || singleTemplate.getType().isAir()) {
            return 0;
        }
        return Math.max(0, resolved.root().getAmount(singleTemplate));
    }

    public static ItemStack withdraw(Location transceiverLocation, ItemStack singleTemplate, int amount) {
        ResolvedNetwork resolved = resolveAdjacentNetwork(transceiverLocation);
        if (resolved == null || singleTemplate == null || singleTemplate.getType().isAir() || amount <= 0) {
            return null;
        }
        ItemRequest request = new ItemRequest(singleTemplate.clone(), amount);
        return resolved.root().getItemStack0(resolved.accessorLocation(), request);
    }

    public static int returnLeftover(Location transceiverLocation, ItemStack leftover) {
        if (leftover == null || leftover.getType().isAir() || leftover.getAmount() <= 0) {
            return 0;
        }
        ResolvedNetwork resolved = resolveAdjacentNetwork(transceiverLocation);
        if (resolved == null) {
            return leftover.getAmount();
        }
        ItemStack mutable = leftover.clone();
        resolved.root().addItemStack0(resolved.accessorLocation(), mutable);
        return Math.max(0, mutable.getAmount());
    }

    public static Map<ItemStack, Long> getAllItemsLongSnapshot(Location transceiverLocation) {
        ResolvedNetwork resolved = resolveAdjacentNetwork(transceiverLocation);
        if (resolved == null) {
            return Collections.emptyMap();
        }
        return resolved.root().getAllNetworkItemsLongType();
    }

    private static boolean isChunkLoaded(Location loc) {
        return loc.getWorld() != null && loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
    }
}