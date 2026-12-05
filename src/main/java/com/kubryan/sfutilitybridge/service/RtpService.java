package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public interface RtpService {

    boolean isEnabled();

    CompletableFuture<ServiceResult> randomTeleport(Player player);

    default int getRemainingFreeUses(Player player) {
        return 0;
    }

    default int getMaxFreeUses() {
        return 0;
    }

    default int getDiamondCost() {
        return 0;
    }
}