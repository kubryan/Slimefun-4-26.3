package com.kubryan.sfutilitybridge.service;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

public interface BackService {

    boolean isEnabled();

    CompletableFuture<ServiceResult> teleportBack(Player player);
}
