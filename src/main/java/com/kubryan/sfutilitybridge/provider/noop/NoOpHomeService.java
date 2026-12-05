package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class NoOpHomeService implements HomeService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> viewHomes(Player player) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<List<String>> listHomes(Player player) {
        return CompletableFuture.completedFuture(List.of());
    }

    @Override
    public CompletableFuture<ServiceResult> setHome(Player player, String homeName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<ServiceResult> deleteHome(Player player, String homeName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    @Override
    public CompletableFuture<ServiceResult> teleportHome(Player player, String homeName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}