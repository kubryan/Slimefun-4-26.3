package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface WarpService {

    boolean isEnabled();

    default boolean supportsWarpListing() {
        return false;
    }

    CompletableFuture<ServiceResult> viewWarps(Player player);

    CompletableFuture<List<String>> listWarps(Player player);

    CompletableFuture<ServiceResult> teleportWarp(Player player, String warpName);

    record WarpEntry(
            String name,
            UUID ownerUuid,
            String ownerName,
            boolean canDelete,
            String worldName,
            int x,
            int y,
            int z,
            boolean validWorld,
            @org.jetbrains.annotations.Nullable String iconMaterial
    ) {
        public WarpEntry(
                String name,
                UUID ownerUuid,
                String ownerName,
                boolean canDelete,
                String worldName,
                int x,
                int y,
                int z,
                boolean validWorld
        ) {
            this(name, ownerUuid, ownerName, canDelete, worldName, x, y, z, validWorld, null);
        }

        public String formatCoords() {
            return validWorld ? (x + ", " + y + ", " + z) : "無法取得";
        }
    }

    default List<WarpEntry> getWarpEntries(Player viewer) {
        return List.of();
    }

    /**
     * 取得全服所有公開地標清單（無須指定單一玩家視角，供活體拓荒圖誌等伺服器級彙整使用）。
     */
    default List<WarpEntry> getAllWarpEntries() {
        return List.of();
    }

    default int getOwnedWarpCount(Player player) {
        return 0;
    }

    default int getMaxWarpsPerPlayer() {
        return 5;
    }

    default boolean isWarpAdmin(Player player) {
        return player != null && (player.isOp()
                || player.hasPermission("sfutilitybridge.warp.admin"));
    }

    default boolean hasUnlimitedWarps(Player player) {
        return isWarpAdmin(player)
                || (player != null && player.hasPermission("sfutilitybridge.warp.unlimited"));
    }

    default CompletableFuture<ServiceResult> createWarp(Player player, String warpName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> renameWarp(Player player, String oldWarpName, String newWarpName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> deleteWarp(Player player, String warpName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> setWarpIcon(
            Player player,
            String warpName,
            @org.jetbrains.annotations.Nullable org.bukkit.Material icon
    ) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> relocateWarp(Player player, String warpName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}