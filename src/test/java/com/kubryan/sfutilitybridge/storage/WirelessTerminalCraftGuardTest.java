package com.kubryan.sfutilitybridge.storage;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WirelessTerminalCraftGuardTest {

    @Test
    void detectsUsedBackpackIdLinesMatchingSlimefunFormat() {
        assertTrue(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine(
                "§7ID: 550e8400-e29b-41d4-a716-446655440000#1"));
        assertTrue(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine(
                "&7ID: 550e8400-e29b-41d4-a716-446655440000#12"));
        assertTrue(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine(
                "ID: 550e8400-e29b-41d4-a716-446655440000#3"));

        // 未使用背包佔位字串不應觸發攔截
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine("§7ID: <ID>"));
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine("&7ID: <ID>"));
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine("ID: <ID>"));

        // 其他無關 Lore 不應誤判
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine("§7Size: §e54"));
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine("§7Right Click to open #1"));
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine(""));
        assertFalse(WirelessTerminalCraftGuardListener.isUsedBackpackIdLine(null));
    }

    @Test
    void inspectsFullLoreListForUsedBackpack() {
        assertFalse(WirelessTerminalCraftGuardListener.hasUsedBackpackId(List.of(
                "§7Size: §e54",
                "§7ID: <ID>",
                "§7Right Click to open"
        )));
        assertTrue(WirelessTerminalCraftGuardListener.hasUsedBackpackId(List.of(
                "§7Size: §e54",
                "§7ID: 550e8400-e29b-41d4-a716-446655440000#4",
                "§7Right Click to open"
        )));
        assertFalse(WirelessTerminalCraftGuardListener.hasUsedBackpackId(List.of()));
        assertFalse(WirelessTerminalCraftGuardListener.hasUsedBackpackId(null));
    }
}
