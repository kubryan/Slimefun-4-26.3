package com.kubryan.sfutilitybridge.placement;

import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.DecodedHitVec;
import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.ProtocolMode;
import org.bukkit.Axis;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AccuratePlacementProtocolTest {

    @Test
    void extractIfEncodedIgnoresNormalClicksAndDecodesV2V3Payloads() {
        // 正常點擊（relX < 2.0）不觸發
        assertNull(AccuratePlacementProtocol.extractIfEncoded(10, 64, -5, 10.5, 64.5, -4.5));
        assertNull(AccuratePlacementProtocol.extractIfEncoded(10, 64, -5, 11.99, 64.5, -4.5));

        // 精準放置編碼（relX = 2 + protocolValue + 0.5）
        // 例：facing=NORTH(2) -> V2/V3 protocolValue = (2 << 1) = 4 -> hitX = 10 + 0.5 + 2 + 4 = 16.5
        DecodedHitVec decoded = AccuratePlacementProtocol.extractIfEncoded(10, 64, -5, 16.5, 64.99, -4.75);
        assertNotNull(decoded);
        assertEquals(4, decoded.protocolValue());
        assertEquals(0.5, decoded.clampedRelX(), 1e-6);
        assertEquals(0.99, decoded.clampedRelY(), 1e-6);
        assertEquals(0.25, decoded.clampedRelZ(), 1e-6);
        assertEquals(2, AccuratePlacementProtocol.decodeFacingIndex(decoded.protocolValue()));
        assertEquals(BlockFace.NORTH, AccuratePlacementProtocol.directionFrom3dValue(2));

        // 負座標方塊也能正確解析
        DecodedHitVec neg = AccuratePlacementProtocol.extractIfEncoded(-100, 64, -200, -100 + 0.25 + 2 + 36, 65.5, -200.5);
        assertNotNull(neg);
        assertEquals(36, neg.protocolValue());
        assertEquals(0.25, neg.clampedRelX(), 1e-6);
        assertEquals(1.0, neg.clampedRelY(), 1e-6);
        assertEquals(0.0, neg.clampedRelZ(), 1e-6);
    }

    @Test
    void requiredBitsForSizeMatchesSmallestPowerOfTwoLog2() {
        assertEquals(0, AccuratePlacementProtocol.requiredBitsForSize(1));
        assertEquals(1, AccuratePlacementProtocol.requiredBitsForSize(2));
        assertEquals(2, AccuratePlacementProtocol.requiredBitsForSize(3));
        assertEquals(2, AccuratePlacementProtocol.requiredBitsForSize(4));
        assertEquals(3, AccuratePlacementProtocol.requiredBitsForSize(5));
        assertEquals(3, AccuratePlacementProtocol.requiredBitsForSize(8));
        assertEquals(4, AccuratePlacementProtocol.requiredBitsForSize(9));
        assertEquals(4, AccuratePlacementProtocol.requiredBitsForSize(16));
    }

    @Test
    void directionAndAxisDecodingMatchesLitematicaSpec() {
        assertEquals(BlockFace.DOWN, AccuratePlacementProtocol.directionFrom3dValue(0));
        assertEquals(BlockFace.UP, AccuratePlacementProtocol.directionFrom3dValue(1));
        assertEquals(BlockFace.NORTH, AccuratePlacementProtocol.directionFrom3dValue(2));
        assertEquals(BlockFace.SOUTH, AccuratePlacementProtocol.directionFrom3dValue(3));
        assertEquals(BlockFace.WEST, AccuratePlacementProtocol.directionFrom3dValue(4));
        assertEquals(BlockFace.EAST, AccuratePlacementProtocol.directionFrom3dValue(5));
        assertNull(AccuratePlacementProtocol.directionFrom3dValue(6));

        // 6 = 反轉原方向（Tweakeroo 精準反轉）
        BlockFace reversed = AccuratePlacementProtocol.resolveFacing(
                BlockFace.NORTH,
                6,
                Set.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST),
                BlockFace.EAST
        );
        assertEquals(BlockFace.SOUTH, reversed);

        // V2 軸向解碼（0=X, 1=Y, 2=Z）
        assertEquals(Axis.X, AccuratePlacementProtocol.decodeV2Axis(0 << 1));
        assertEquals(Axis.Y, AccuratePlacementProtocol.decodeV2Axis(1 << 1));
        assertEquals(Axis.Z, AccuratePlacementProtocol.decodeV2Axis(2 << 1));
    }

    @Test
    void carpetHelloAndRuleNbtPayloadsUseValidNetworkCompoundFormat() {
        byte[] hello = AccuratePlacementProtocol.buildCarpetHelloPayload("1.4.194");
        assertEquals(0x0A, hello[0]); // unnamed TAG_Compound
        assertEquals(0x08, hello[1]); // TAG_String
        assertEquals(0x00, hello[hello.length - 1]); // TAG_End
        String asUtf8 = new String(hello, StandardCharsets.UTF_8);
        assertTrue(asUtf8.contains("69"));
        assertTrue(asUtf8.contains("1.4.194"));

        byte[] rules = AccuratePlacementProtocol.buildCarpetAccuratePlacementRulePayload();
        assertEquals(0x0A, rules[0]);
        assertEquals(0x00, rules[rules.length - 1]);
        String rulesUtf8 = new String(rules, StandardCharsets.UTF_8);
        assertTrue(rulesUtf8.contains("Rules"));
        assertTrue(rulesUtf8.contains("accurateBlockPlacement"));
        assertTrue(rulesUtf8.contains("true"));
    }

    @Test
    void protocolModeParsingAndSafetyGuards() {
        assertEquals(ProtocolMode.AUTO, ProtocolMode.parse("auto"));
        assertEquals(ProtocolMode.V3, ProtocolMode.parse("V3"));
        assertEquals(ProtocolMode.V2, ProtocolMode.parse("2"));
        assertNull(ProtocolMode.parse("invalid"));

        assertTrue(AccuratePlacementProtocol.isIronOpenable(Material.IRON_DOOR));
        assertTrue(AccuratePlacementProtocol.isIronOpenable(Material.IRON_TRAPDOOR));
        assertFalse(AccuratePlacementProtocol.isIronOpenable(Material.OAK_TRAPDOOR));

        assertTrue(AccuratePlacementProtocol.isChestMaterial(Material.CHEST));
        assertTrue(AccuratePlacementProtocol.isChestMaterial(Material.TRAPPED_CHEST));
        assertFalse(AccuratePlacementProtocol.isChestMaterial(Material.BARREL));

        assertFalse(AccuratePlacementProtocol.V3_WHITELISTED_PROPERTIES.contains("waterlogged"));
        assertTrue(AccuratePlacementProtocol.V3_BLACKLISTED_PROPERTIES.contains("waterlogged"));
    }
}
