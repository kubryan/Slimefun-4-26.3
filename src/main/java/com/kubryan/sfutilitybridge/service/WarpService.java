package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface WarpService {

    boolean isEnabled();

    default boolean supportsWarpListing() {
        return false;
    }

    CompletableFuture<ServiceResult> viewWarps(Player player);

    CompletableFuture<List<String>> listWarps(Player player);

    CompletableFuture<ServiceResult> teleportWarp(Player player, String warpName);
}
