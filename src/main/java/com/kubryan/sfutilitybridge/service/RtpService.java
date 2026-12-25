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

    /**
     * 取得玩家以鑽石預存的隨機傳送次數。
     */
    default int getStoredUses(Player player) {
        return 0;
    }

    /**
     * 取得預存隨機傳送次數上限（0 表示無上限）。
     */
    default int getMaxStoredUses() {
        return 0;
    }

    /**
     * 取得玩家目前合計可用次數（免費剩餘 + 鑽石預存）。
     */
    default int getTotalAvailableUses(Player player) {
        return getRemainingFreeUses(player) + getStoredUses(player);
    }

    /**
     * 計算玩家背包目前可用於隨機傳送與預存的純原版鑽石數量。
     */
    default int countAvailableDiamonds(Player player) {
        return 0;
    }

    /**
     * 消耗背包原版鑽石，預存指定次數的隨機傳送額度。
     */
    default ServiceResult depositUses(Player player, int usesToBuy) {
        return ServiceResult.notEnabled();
    }

    /**
     * 消耗背包內盡可能多的原版鑽石，將隨機傳送次數存入至上限或鑽石用盡。
     */
    default ServiceResult depositMaxUses(Player player) {
        return ServiceResult.notEnabled();
    }
}