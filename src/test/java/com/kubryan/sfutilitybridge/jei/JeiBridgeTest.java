package com.kubryan.sfutilitybridge.jei;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JeiBridgeTest {

    @Test
    void decodesRecipeTransferWithResultAndCountedPayloads() {
        // 建構標準 JEI 26.3 PacketRecipeTransferWithResult（2 筆操作，未含 count，含 transferId=42）
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        JeiProtocolCodec.writeVarInt(out, 2); // op count
        JeiProtocolCodec.writeVarInt(out, 10);
        JeiProtocolCodec.writeVarInt(out, 1);
        JeiProtocolCodec.writeVarInt(out, 11);
        JeiProtocolCodec.writeVarInt(out, 2);

        JeiProtocolCodec.writeVarInt(out, 9); // crafting slots 1..9
        for (int i = 1; i <= 9; i++) JeiProtocolCodec.writeVarInt(out, i);

        JeiProtocolCodec.writeVarInt(out, 36); // inventory slots 10..45
        for (int i = 10; i <= 45; i++) JeiProtocolCodec.writeVarInt(out, i);

        out.write(1); // maxTransfer = true
        out.write(1); // requireCompleteSets = true
        JeiProtocolCodec.writeVarInt(out, 42); // transferId

        var req = JeiProtocolCodec.decodeRecipeTransfer(out.toByteArray(), false, true);
        assertEquals(2, req.transferOperations().size());
        assertEquals(new JeiProtocolCodec.TransferOperation(10, 1, 1), req.transferOperations().get(0));
        assertEquals(new JeiProtocolCodec.TransferOperation(11, 2, 1), req.transferOperations().get(1));
        assertEquals(9, req.craftingSlots().size());
        assertEquals(36, req.inventorySlots().size());
        assertTrue(req.maxTransfer());
        assertTrue(req.requireCompleteSets());
        assertEquals(42, req.transferId());

        // 建構 Counted + Legacy（含 count=3，無 transferId）
        ByteArrayOutputStream counted = new ByteArrayOutputStream();
        JeiProtocolCodec.writeVarInt(counted, 1);
        JeiProtocolCodec.writeVarInt(counted, 12);
        JeiProtocolCodec.writeVarInt(counted, 5);
        JeiProtocolCodec.writeVarInt(counted, 3);
        JeiProtocolCodec.writeVarInt(counted, 1);
        JeiProtocolCodec.writeVarInt(counted, 5);
        JeiProtocolCodec.writeVarInt(counted, 1);
        JeiProtocolCodec.writeVarInt(counted, 12);
        counted.write(0);
        counted.write(1);

        var countedReq = JeiProtocolCodec.decodeRecipeTransfer(counted.toByteArray(), true, false);
        assertEquals(new JeiProtocolCodec.TransferOperation(12, 5, 3), countedReq.transferOperations().get(0));
        assertFalse(countedReq.maxTransfer());
        assertNull(countedReq.transferId());
    }

    @Test
    void encodesRecipeTransferResultAndCheatPermission() {
        byte[] resultBytes = JeiProtocolCodec.encodeRecipeTransferResult(130, true);
        var reader = new JeiProtocolCodec.Reader(resultBytes);
        assertEquals(130, reader.readVarInt());
        assertTrue(reader.readBoolean());

        byte[] denyBytes = JeiProtocolCodec.encodeCheatPermission(false, List.of("jei.chat.error.no.cheat.permission.op"));
        var permReader = new JeiProtocolCodec.Reader(denyBytes);
        assertFalse(permReader.readBoolean());
        assertEquals(1, permReader.readVarInt());
        int strLen = permReader.readVarInt();
        assertEquals("jei.chat.error.no.cheat.permission.op".getBytes(StandardCharsets.UTF_8).length, strLen);
    }

    @Test
    void rejectsMalformedOrOversizedPayloads() {
        assertThrows(IllegalArgumentException.class, () -> JeiProtocolCodec.decodeRecipeTransfer(new byte[0], false, true));
        assertThrows(IllegalArgumentException.class, () -> JeiProtocolCodec.decodeRecipeTransfer(new byte[9000], false, true));

        ByteArrayOutputStream hugeList = new ByteArrayOutputStream();
        JeiProtocolCodec.writeVarInt(hugeList, 999);
        assertThrows(IllegalArgumentException.class, () -> JeiProtocolCodec.decodeRecipeTransfer(hugeList.toByteArray(), false, true));
    }

    @Test
    void enforcesContainerWhitelistAndRejectsCustomChestGuisAndOutputSlots() {
        var workbench = JeiContainerPolicy.resolveAllowedRange("WORKBENCH", 10);
        assertNotNull(workbench);
        assertNotNull(JeiContainerPolicy.resolveAllowedRange("FURNACE", 3));
        assertNotNull(JeiContainerPolicy.resolveAllowedRange("BREWING", 5));
        assertNotNull(JeiContainerPolicy.resolveAllowedRange("SMITHING", 4));
        assertNull(JeiContainerPolicy.resolveAllowedRange("CHEST", 54));
        assertNull(JeiContainerPolicy.resolveAllowedRange("HOPPER", 5));
        assertNull(JeiContainerPolicy.resolveAllowedRange("WORKBENCH", 54));

        var validReq = new JeiProtocolCodec.RecipeTransferRequest(
                List.of(new JeiProtocolCodec.TransferOperation(10, 1, 1)),
                List.of(1, 2, 3, 4, 5, 6, 7, 8, 9),
                List.of(10, 11, 12),
                false,
                true,
                1
        );
        assertTrue(JeiContainerPolicy.validateRequest(workbench, validReq, 46));

        // 企圖寫入輸出格 slot 0 必須被拒絕
        var outputSlotAttack = new JeiProtocolCodec.RecipeTransferRequest(
                List.of(new JeiProtocolCodec.TransferOperation(10, 0, 1)),
                List.of(0, 1),
                List.of(10),
                false,
                true,
                2
        );
        assertFalse(JeiContainerPolicy.validateRequest(workbench, outputSlotAttack, 46));

        // 企圖從未列入的越界槽位讀取必須被拒絕
        var outOfRangeSource = new JeiProtocolCodec.RecipeTransferRequest(
                List.of(new JeiProtocolCodec.TransferOperation(99, 1, 1)),
                List.of(1),
                List.of(10),
                false,
                true,
                3
        );
        assertFalse(JeiContainerPolicy.validateRequest(workbench, outOfRangeSource, 46));
    }

    @Test
    void gatesCheatModeStrictlyBehindConfigAndPermission() {
        assertFalse(JeiBridgeModule.evaluateCheatPermission(false, false, true, true, true));
        assertFalse(JeiBridgeModule.evaluateCheatPermission(true, false, false, true, true));
        assertFalse(JeiBridgeModule.evaluateCheatPermission(true, false, true, false, false));
        assertTrue(JeiBridgeModule.evaluateCheatPermission(true, false, true, true, false));
        assertTrue(JeiBridgeModule.evaluateCheatPermission(true, true, false, false, true));
    }
}
