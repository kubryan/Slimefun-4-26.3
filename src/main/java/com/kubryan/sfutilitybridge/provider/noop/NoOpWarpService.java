package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class NoOpWarpService implements WarpService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> viewWarps(Player player) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<List<String>> listWarps(Player player) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<ServiceResult> teleportWarp(Player player, String warpName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}