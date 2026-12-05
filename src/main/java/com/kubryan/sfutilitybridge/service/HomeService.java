package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface HomeService {

    boolean isEnabled();

    default boolean supportsHomeListing() {
        return false;
    }

    CompletableFuture<ServiceResult> viewHomes(Player player);

    CompletableFuture<List<String>> listHomes(Player player);

    CompletableFuture<ServiceResult> setHome(Player player, String homeName);

    CompletableFuture<ServiceResult> deleteHome(Player player, String homeName);

    CompletableFuture<ServiceResult> teleportHome(Player player, String homeName);
}