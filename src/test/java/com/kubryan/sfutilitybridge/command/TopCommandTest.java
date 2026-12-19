package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.dungeon.DungeonModels;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TopCommandTest {

    @Test
    void validatesSafeAndHazardousTopSurfaces() {
        assertTrue(TopCommand.isSafeSurface(Material.BEDROCK, true, Material.AIR, true, false, Material.AIR, true, false));
        assertTrue(TopCommand.isSafeSurface(Material.GRASS_BLOCK, true, Material.AIR, true, false, Material.AIR, true, false));
        assertFalse(TopCommand.isSafeSurface(Material.MAGMA_BLOCK, true, Material.AIR, true, false, Material.AIR, true, false));
        assertFalse(TopCommand.isSafeSurface(Material.CACTUS, true, Material.AIR, true, false, Material.AIR, true, false));
        assertFalse(TopCommand.isSafeSurface(Material.STONE, true, Material.LAVA, false, false, Material.AIR, true, false));
        assertFalse(TopCommand.isSafeSurface(Material.STONE, true, Material.AIR, true, false, Material.FIRE, false, false));
        assertFalse(TopCommand.isSafeSurface(Material.AIR, false, Material.AIR, true, false, Material.AIR, true, false));
        assertFalse(TopCommand.isSafeSurface(Material.STONE, true, Material.STONE, false, true, Material.AIR, true, false));
    }

    @Test
    void detectsAlreadyAtTopCorrectly() {
        assertTrue(TopCommand.isAlreadyAtTop(128.0, 128));
        assertTrue(TopCommand.isAlreadyAtTop(130.0, 128));
        assertTrue(TopCommand.isAlreadyAtTop(127.85, 128));
        assertFalse(TopCommand.isAlreadyAtTop(64.0, 128));
    }

    @Test
    void blocksTopInsideDungeonWorld() {
        assertTrue(DungeonModels.isBlockedDungeonCommand("/top"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/etop"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/sfutilitybridge:top"));
        assertTrue(DungeonModels.isBlockedDungeonCommand("/essentials:top"));
    }
}
