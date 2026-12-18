package com.kubryan.sfutilitybridge.elite;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * 菁英怪擊殺掉落提供介面（解耦 Part 2 與 Part 1）。
 * 單次擊殺只呼叫一次，產出單一共享掉落池（絕不依參與人數倍增）。
 */
public interface EliteLootProvider {

    /**
     * 產生本次擊殺的共享掉落物品清單。
     */
    List<ItemStack> generateSharedDrops(EliteTier tier, int worldTier, Location deathLocation, Set<Player> contributors);
}
