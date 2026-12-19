package com.kubryan.sfutilitybridge.service;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface HomeService {

    boolean isEnabled();

    default boolean supportsHomeListing() {
        return false;
    }

    CompletableFuture<List<String>> listHomes(Player player);

    CompletableFuture<ServiceResult> viewHomes(Player player);

    CompletableFuture<ServiceResult> setHome(Player player, String homeName);

    CompletableFuture<ServiceResult> deleteHome(Player player, String homeName);

    CompletableFuture<ServiceResult> teleportHome(Player player, String homeName);

    default List<HomeEntry> getHomeEntries(Player player) {
        return listHomes(player).getNow(List.of()).stream()
                .map(name -> new HomeEntry(name, "unknown", 0, 0, 0, false, null))
                .toList();
    }

    default CompletableFuture<ServiceResult> renameHome(Player player, String oldName, String newName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> setHomeIcon(Player player, String homeName, Material icon) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    default CompletableFuture<ServiceResult> relocateHome(Player player, String homeName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    record HomeEntry(String name, String worldName, int x, int y, int z, boolean validWorld, Material icon) {
        public HomeEntry(String name, String worldName, int x, int y, int z, boolean validWorld) {
            this(name, worldName, x, y, z, validWorld, null);
        }

        public String formatCoords() {
            return validWorld ? (x + ", " + y + ", " + z) : "無法取得";
        }
    }
}