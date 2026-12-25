package com.kubryan.sfutilitybridge.decor;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GlassDisplayTest {

    @Test
    void identifiesEncasableFullGlassBlocksOnly() {
        assertTrue(GlassDisplayManager.isEncasableGlass(Material.GLASS));
        assertTrue(GlassDisplayManager.isEncasableGlass(Material.TINTED_GLASS));
        assertTrue(GlassDisplayManager.isEncasableGlass(Material.LIGHT_BLUE_STAINED_GLASS));
        assertTrue(GlassDisplayManager.isEncasableGlass(Material.BLACK_STAINED_GLASS));

        assertFalse(GlassDisplayManager.isEncasableGlass(Material.GLASS_PANE));
        assertFalse(GlassDisplayManager.isEncasableGlass(Material.RED_STAINED_GLASS_PANE));
        assertFalse(GlassDisplayManager.isEncasableGlass(Material.STONE));
        assertFalse(GlassDisplayManager.isEncasableGlass(Material.WHITE_WOOL));
        assertFalse(GlassDisplayManager.isEncasableGlass(null));
    }

    @Test
    void encodesAndDecodesBlockKeysIncludingWorldNamesWithCommas() {
        var key = new GlassDisplayManager.BlockKey("world_main", 123, -45, 678);
        String enc = key.encode();
        assertEquals(key, GlassDisplayManager.BlockKey.decode(enc));

        var oddWorld = new GlassDisplayManager.BlockKey("event,2026", 0, 64, 0);
        assertEquals(oddWorld, GlassDisplayManager.BlockKey.decode(oddWorld.encode()));

        assertNull(GlassDisplayManager.BlockKey.decode("invalid"));
        assertNull(GlassDisplayManager.BlockKey.decode("world,abc,1,2"));
    }

    @Test
    void clampsAndComputesBedrockMountHeightSafely() {
        assertEquals(0.25, GlassDisplayManager.clampBedrockYOffset(0.25), 1e-6);
        assertEquals(0.25, GlassDisplayManager.clampBedrockYOffset(Double.NaN), 1e-6);
        assertEquals(0.25, GlassDisplayManager.clampBedrockYOffset(Double.POSITIVE_INFINITY), 1e-6);
        assertEquals(-1.5, GlassDisplayManager.clampBedrockYOffset(-5.0), 1e-6);
        assertEquals(1.5, GlassDisplayManager.clampBedrockYOffset(5.0), 1e-6);

        assertEquals(64.25, GlassDisplayManager.bedrockMountY(64, GlassDisplayManager.DEFAULT_BEDROCK_ITEM_Y_OFFSET), 1e-6);
        assertEquals(-63.75, GlassDisplayManager.bedrockMountY(-64, 0.25), 1e-6);
        assertFalse(GlassDisplayManager.BEDROCK_DISPLAY_TAG.isBlank());
    }
}
