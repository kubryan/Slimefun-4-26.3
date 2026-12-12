package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public interface TeleportService {

    boolean isEnabled();

    CompletableFuture<ServiceResult> sendTpa(Player sender, String targetName);

    default CompletableFuture<ServiceResult> sendTpaHere(Player sender, String targetName) {
        return CompletableFuture.completedFuture(ServiceResult.notEnabled());
    }

    CompletableFuture<ServiceResult> acceptTpa(Player receiver);

    default CompletableFuture<ServiceResult> acceptTpa(Player receiver, String requesterName) {
        return acceptTpa(receiver);
    }

    CompletableFuture<ServiceResult> denyTpa(Player receiver);

    default CompletableFuture<ServiceResult> denyTpa(Player receiver, String requesterName) {
        return denyTpa(receiver);
    }

    default boolean isBedrockPlayer(Player player) {
        return false;
    }
}