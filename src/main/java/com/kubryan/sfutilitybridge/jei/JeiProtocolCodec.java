package com.kubryan.sfutilitybridge.jei;

import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * JEI 26.x / 1.21.x 原生網路協議二進位編解碼器（純 Java，零 NMS，可離線單元測試）。
 * <p>
 * 與上游 {@code mezz/JustEnoughItems}（Fabric / NeoForge 26.3）之 {@code StreamCodec} 位元組格式完全一致：
 * <ul>
 *     <li>{@code jei:recipe_transfer_with_result}</li>
 *     <li>{@code jei:recipe_transfer_counted_with_result}</li>
 *     <li>{@code jei:recipe_transfer}（相容舊版）</li>
 *     <li>{@code jei:recipe_transfer_counted}（相容舊版）</li>
 *     <li>{@code jei:recipe_transfer_result}（Server → Client）</li>
 *     <li>{@code jei:request_cheat_permission}</li>
 *     <li>{@code jei:cheat_permission}（Server → Client）</li>
 *     <li>{@code jei:delete_player_item}（JEI 偵測伺服器支援的握手頻道）</li>
 * </ul>
 */
public final class JeiProtocolCodec {

    public static final String CHANNEL_RECIPE_TRANSFER_WITH_RESULT = "jei:recipe_transfer_with_result";
    public static final String CHANNEL_RECIPE_TRANSFER_COUNTED_WITH_RESULT = "jei:recipe_transfer_counted_with_result";
    public static final String CHANNEL_RECIPE_TRANSFER_LEGACY = "jei:recipe_transfer";
    public static final String CHANNEL_RECIPE_TRANSFER_COUNTED_LEGACY = "jei:recipe_transfer_counted";
    public static final String CHANNEL_RECIPE_TRANSFER_RESULT = "jei:recipe_transfer_result";
    public static final String CHANNEL_REQUEST_CHEAT_PERMISSION = "jei:request_cheat_permission";
    public static final String CHANNEL_CHEAT_PERMISSION = "jei:cheat_permission";
    public static final String CHANNEL_DELETE_PLAYER_ITEM = "jei:delete_player_item";

    public static final int MAX_PACKET_BYTES = 8192;
    public static final int MAX_LIST_SIZE = 128;
    public static final int MAX_TRANSFER_COUNT = 64;

    private JeiProtocolCodec() {
    }

    public record TransferOperation(int inventorySlotId, int craftingSlotId, int count) {
        public TransferOperation {
            if (count < 1 || count > MAX_TRANSFER_COUNT) {
                throw new IllegalArgumentException("Invalid transfer count: " + count);
            }
        }
    }

    public record RecipeTransferRequest(
            List<TransferOperation> transferOperations,
            List<Integer> craftingSlots,
            List<Integer> inventorySlots,
            boolean maxTransfer,
            boolean requireCompleteSets,
            @Nullable Integer transferId
    ) {
    }

    public static RecipeTransferRequest decodeRecipeTransfer(byte[] data, boolean counted, boolean withResult) {
        if (data == null || data.length == 0 || data.length > MAX_PACKET_BYTES) {
            throw new IllegalArgumentException("Invalid JEI recipe transfer payload length: "
                    + (data == null ? 0 : data.length));
        }
        Reader reader = new Reader(data);

        int opCount = reader.readBoundedListSize();
        List<TransferOperation> ops = new ArrayList<>(opCount);
        for (int i = 0; i < opCount; i++) {
            int invSlot = reader.readVarInt();
            int craftSlot = reader.readVarInt();
            int count = counted ? reader.readVarInt() : 1;
            ops.add(new TransferOperation(invSlot, craftSlot, count));
        }

        int craftCount = reader.readBoundedListSize();
        List<Integer> craftingSlots = new ArrayList<>(craftCount);
        for (int i = 0; i < craftCount; i++) {
            craftingSlots.add(reader.readVarInt());
        }

        int invCount = reader.readBoundedListSize();
        List<Integer> inventorySlots = new ArrayList<>(invCount);
        for (int i = 0; i < invCount; i++) {
            inventorySlots.add(reader.readVarInt());
        }

        boolean maxTransfer = reader.readBoolean();
        boolean requireCompleteSets = reader.readBoolean();
        Integer transferId = withResult ? reader.readVarInt() : null;

        return new RecipeTransferRequest(
                List.copyOf(ops),
                List.copyOf(craftingSlots),
                List.copyOf(inventorySlots),
                maxTransfer,
                requireCompleteSets,
                transferId
        );
    }

    public static byte[] encodeRecipeTransferResult(int transferId, boolean successful) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8);
        writeVarInt(out, transferId);
        out.write(successful ? 1 : 0);
        return out.toByteArray();
    }

    public static byte[] encodeCheatPermission(boolean hasPermission, List<String> allowedCheatingMethods) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(64);
        out.write(hasPermission ? 1 : 0);
        List<String> safeList = (allowedCheatingMethods != null) ? allowedCheatingMethods : List.of();
        writeVarInt(out, safeList.size());
        for (String method : safeList) {
            writeUtf8String(out, method != null ? method : "");
        }
        return out.toByteArray();
    }

    public static void writeVarInt(ByteArrayOutputStream out, int value) {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.write((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write(v);
    }

    public static void writeUtf8String(ByteArrayOutputStream out, String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, utf8.length);
        out.write(utf8, 0, utf8.length);
    }

    static final class Reader {
        private final byte[] buf;
        private int pos;

        Reader(byte[] buf) {
            this.buf = buf;
            this.pos = 0;
        }

        int readBoundedListSize() {
            int size = readVarInt();
            if (size < 0 || size > MAX_LIST_SIZE) {
                throw new IllegalArgumentException("JEI list size out of bounds: " + size);
            }
            return size;
        }

        int readVarInt() {
            int result = 0;
            int shift = 0;
            while (true) {
                if (pos >= buf.length) {
                    throw new IllegalArgumentException("Unexpected EOF while reading VarInt");
                }
                byte b = buf[pos++];
                result |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    return result;
                }
                shift += 7;
                if (shift >= 35) {
                    throw new IllegalArgumentException("VarInt too large");
                }
            }
        }

        boolean readBoolean() {
            if (pos >= buf.length) {
                throw new IllegalArgumentException("Unexpected EOF while reading boolean");
            }
            return buf[pos++] != 0;
        }
    }
}
