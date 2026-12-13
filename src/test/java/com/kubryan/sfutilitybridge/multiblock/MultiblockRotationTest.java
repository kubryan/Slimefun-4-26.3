package com.kubryan.sfutilitybridge.multiblock;

import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MultiblockRotationTest {

    @Test
    void transformsCoordinatesCorrectlyAcrossFourDirections() {
        int relX = 2;
        int relZ = 1;

        assertEquals(2, MultiblockRotation.NORTH.transformX(relX, relZ));
        assertEquals(1, MultiblockRotation.NORTH.transformZ(relX, relZ));

        assertEquals(-1, MultiblockRotation.EAST.transformX(relX, relZ));
        assertEquals(2, MultiblockRotation.EAST.transformZ(relX, relZ));

        assertEquals(-2, MultiblockRotation.SOUTH.transformX(relX, relZ));
        assertEquals(-1, MultiblockRotation.SOUTH.transformZ(relX, relZ));

        assertEquals(1, MultiblockRotation.WEST.transformX(relX, relZ));
        assertEquals(-2, MultiblockRotation.WEST.transformZ(relX, relZ));
    }

    @Test
    void orderedCandidatesStartsWithPreferredDirection() {
        List<MultiblockRotation> order = MultiblockRotation.orderedCandidates(BlockFace.SOUTH);
        assertEquals(4, order.size());
        assertEquals(MultiblockRotation.SOUTH, order.get(0));
        assertTrue(order.containsAll(List.of(MultiblockRotation.values())));
    }

    @Test
    void fromBlockFaceDefaultsToNorthForNonHorizontalFaces() {
        assertEquals(MultiblockRotation.NORTH, MultiblockRotation.fromBlockFace(null));
        assertEquals(MultiblockRotation.NORTH, MultiblockRotation.fromBlockFace(BlockFace.UP));
        assertEquals(MultiblockRotation.WEST, MultiblockRotation.fromBlockFace(BlockFace.WEST));
    }
}
