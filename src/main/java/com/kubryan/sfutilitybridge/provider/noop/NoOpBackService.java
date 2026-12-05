package com.kubryan.sfutilitybridge.provider.noop;

import com.kubryan.sfutilitybridge.service.BackService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public class NoOpBackService implements BackService {

    @Override
    public boolean isEnabled() {
        return false;
    }

    @Override
    public CompletableFuture<ServiceResult> teleportBack(Player player) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }
}