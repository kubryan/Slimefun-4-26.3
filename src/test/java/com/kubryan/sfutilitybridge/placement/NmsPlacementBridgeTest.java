package com.kubryan.sfutilitybridge.placement;

import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.DecodedHitVec;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 驗證 {@link NmsPlacementBridge} 反射綁定同時相容：
 * <ul>
 *     <li>Paper / Purpur 26.3+：{@code ServerboundUseItemOnPacket} Java record（{@code hand}/{@code hitResult}/{@code sequence}/{@code timestamp}）
 *         與 {@code CraftBlockData.createData(BlockState)} / {@code BlockState.asBlockData()}。</li>
 *     <li>舊版 Paper 1.21.x：{@code getHand}/{@code getHitResult}/{@code getSequence} 與 {@code CraftBlockData.fromData(BlockState)}。</li>
 * </ul>
 */
class NmsPlacementBridgeTest {

    public enum FakeHand { MAIN_HAND, OFF_HAND }

    public enum FakeDirection {
        DOWN(0), UP(1), NORTH(2), SOUTH(3), WEST(4), EAST(5);

        private final int data3d;

        FakeDirection(int data3d) {
            this.data3d = data3d;
        }

        public int get3DDataValue() {
            return data3d;
        }

        public static FakeDirection from3DDataValue(int id) {
            return values()[Math.floorMod(id, values().length)];
        }

        public FakeDirection getOpposite() {
            return switch (this) {
                case DOWN -> UP;
                case UP -> DOWN;
                case NORTH -> SOUTH;
                case SOUTH -> NORTH;
                case WEST -> EAST;
                case EAST -> WEST;
            };
        }
    }

    public record FakeBlockPos(int getX, int getY, int getZ) {}

    public static final class FakeVec3 {
        public final double x;
        public final double y;
        public final double z;

        public FakeVec3(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public double x() { return x; }
        public double y() { return y; }
        public double z() { return z; }
    }

    public static final class FakeBlockHitResult {
        private final FakeVec3 location;
        private final FakeDirection direction;
        private final FakeBlockPos blockPos;
        private final boolean inside;
        private final boolean worldBorderHit;

        public FakeBlockHitResult(FakeVec3 location, FakeDirection direction, FakeBlockPos blockPos,
                                  boolean inside, boolean worldBorderHit) {
            this.location = location;
            this.direction = direction;
            this.blockPos = blockPos;
            this.inside = inside;
            this.worldBorderHit = worldBorderHit;
        }

        public FakeBlockPos getBlockPos() { return blockPos; }
        public FakeDirection getDirection() { return direction; }
        public FakeVec3 getLocation() { return location; }
        public boolean isInside() { return inside; }
        public boolean isWorldBorderHit() { return worldBorderHit; }
    }

    /** 模擬 Paper / Purpur 26.3 的 record 型別 ServerboundUseItemOnPacket（含 timestamp） */
    public record Paper263UseItemOnPacket(
            FakeHand hand,
            FakeBlockHitResult hitResult,
            int sequence,
            long timestamp
    ) {
        public Paper263UseItemOnPacket(FakeHand hand, FakeBlockHitResult hitResult, int sequence) {
            this(hand, hitResult, sequence, System.currentTimeMillis());
        }
    }

    /** 模擬舊版 Paper 1.21.x 的 class 型別 ServerboundUseItemOnPacket */
    public static final class LegacyUseItemOnPacket {
        private final FakeHand hand;
        private final FakeBlockHitResult hitResult;
        private final int sequence;

        public LegacyUseItemOnPacket(FakeHand hand, FakeBlockHitResult hitResult, int sequence) {
            this.hand = hand;
            this.hitResult = hitResult;
            this.sequence = sequence;
        }

        public FakeHand getHand() { return hand; }
        public FakeBlockHitResult getHitResult() { return hitResult; }
        public int getSequence() { return sequence; }
    }

    // --- V3 BlockState / CraftBlockData 模擬 ---

    public static final class FakeProperty {
        public String getName() { return "facing"; }
        public Collection<?> getPossibleValues() { return List.of(FakeDirection.NORTH, FakeDirection.SOUTH); }
    }

    public static final class FakeStateDef {
        public Collection<?> getProperties() { return List.of(new FakeProperty()); }
    }

    public static final class FakeBlock {
        public FakeStateDef getStateDefinition() { return new FakeStateDef(); }
    }

    public static final class FakeBlockState {
        public FakeBlock getBlock() { return new FakeBlock(); }
        public Object getValue(FakeProperty p) { return FakeDirection.NORTH; }
        public FakeBlockState setValue(FakeProperty p, Comparable<?> value) { return this; }
        public BlockData asBlockData() { return dummyBlockData(); }
    }

    public static final class Paper263CraftBlockData {
        public FakeBlockState getState() { return new FakeBlockState(); }
        public static BlockData createData(FakeBlockState state) { return dummyBlockData(); }
    }

    public static final class LegacyCraftBlockData {
        public FakeBlockState getState() { return new FakeBlockState(); }
        public static BlockData fromData(FakeBlockState state) { return dummyBlockData(); }
    }

    public static final class InstanceOnlyCraftBlockData {
        public FakeBlockState getState() { return new FakeBlockState(); }
    }

    // --- CustomPayload (carpet:hello 直發) 模擬 ---

    public record FakeIdentifier(String value) {
        public static FakeIdentifier parse(String raw) {
            return new FakeIdentifier(raw);
        }

        @Override
        public String toString() {
            return value;
        }
    }

    public record FakePayloadType(FakeIdentifier id) {}

    public interface FakeCustomPayload {
        FakePayloadType type();
    }

    public interface FakePacket {}

    public record FakeDiscardedPayload(FakeIdentifier id, byte[] data) implements FakeCustomPayload {
        @Override
        public FakePayloadType type() {
            return new FakePayloadType(id);
        }
    }

    public record FakeClientboundCustomPayloadPacket(FakeCustomPayload payload) implements FakePacket {}

    private static BlockData dummyBlockData() {
        return (BlockData) Proxy.newProxyInstance(
                BlockData.class.getClassLoader(),
                new Class<?>[]{BlockData.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "toString" -> "FakeBlockData";
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> null;
                }
        );
    }

    @Test
    void bindsAndSanitizesPaper263RecordUseItemOnPacket() throws Exception {
        NmsPlacementBridge bridge = new NmsPlacementBridge(Logger.getLogger("test"));
        bridge.bindNettyPacketClasses(
                Paper263UseItemOnPacket.class,
                FakeHand.class,
                FakeBlockHitResult.class,
                FakeVec3.class,
                FakeBlockPos.class,
                FakeDirection.class
        );

        UUID uuid = UUID.randomUUID();
        long originalTimestamp = 1735689600123L;
        // relX = 0.5 + 2 + 4 = 6.5 -> protocolValue = 4 (NORTH)
        FakeBlockPos pos = new FakeBlockPos(10, 64, -5);
        FakeBlockHitResult hit = new FakeBlockHitResult(
                new FakeVec3(16.5, 64.75, -4.25),
                FakeDirection.UP,
                pos,
                false,
                true
        );
        Paper263UseItemOnPacket packet = new Paper263UseItemOnPacket(FakeHand.MAIN_HAND, hit, 42, originalTimestamp);

        AtomicReference<DecodedHitVec> captured = new AtomicReference<>();
        Object sanitizedObj = bridge.inspectAndSanitizePacket(uuid, packet, (id, cx, cy, cz, face3d, decoded) -> {
            assertEquals(uuid, id);
            assertEquals(10, cx);
            assertEquals(64, cy);
            assertEquals(-5, cz);
            assertEquals(1, face3d); // UP
            captured.set(decoded);
        });

        assertNotNull(captured.get());
        assertEquals(4, captured.get().protocolValue());

        Paper263UseItemOnPacket sanitized = assertInstanceOf(Paper263UseItemOnPacket.class, sanitizedObj);
        assertEquals(FakeHand.MAIN_HAND, sanitized.hand());
        assertEquals(42, sanitized.sequence());
        assertEquals(originalTimestamp, sanitized.timestamp());
        assertTrue(sanitized.hitResult().isWorldBorderHit());
        assertEquals(10.5, sanitized.hitResult().getLocation().x(), 1e-6);
        assertEquals(64.75, sanitized.hitResult().getLocation().y(), 1e-6);
        assertEquals(-4.25, sanitized.hitResult().getLocation().z(), 1e-6);
    }

    @Test
    void bindsAndSanitizesLegacyUseItemOnPacket() throws Exception {
        NmsPlacementBridge bridge = new NmsPlacementBridge(Logger.getLogger("test"));
        bridge.bindNettyPacketClasses(
                LegacyUseItemOnPacket.class,
                FakeHand.class,
                FakeBlockHitResult.class,
                FakeVec3.class,
                FakeBlockPos.class,
                FakeDirection.class
        );

        FakeBlockPos pos = new FakeBlockPos(0, 70, 0);
        FakeBlockHitResult hit = new FakeBlockHitResult(
                new FakeVec3(8.25, 70.5, 0.5),
                FakeDirection.NORTH,
                pos,
                false,
                false
        );
        LegacyUseItemOnPacket packet = new LegacyUseItemOnPacket(FakeHand.OFF_HAND, hit, 7);

        AtomicReference<Integer> capturedVal = new AtomicReference<>();
        Object sanitizedObj = bridge.inspectAndSanitizePacket(UUID.randomUUID(), packet,
                (id, cx, cy, cz, face3d, decoded) -> capturedVal.set(decoded.protocolValue()));

        assertEquals(6, capturedVal.get());
        LegacyUseItemOnPacket sanitized = assertInstanceOf(LegacyUseItemOnPacket.class, sanitizedObj);
        assertEquals(FakeHand.OFF_HAND, sanitized.getHand());
        assertEquals(7, sanitized.getSequence());
        assertEquals(0.25, sanitized.getHitResult().getLocation().x(), 1e-6);
    }

    @Test
    void bindsCraftBlockDataCreateDataFromDataAndAsBlockData() throws Exception {
        // 1. Paper 26.3+ CraftBlockData.createData(BlockState)
        NmsPlacementBridge bridge263 = new NmsPlacementBridge(Logger.getLogger("test"));
        bridge263.bindV3StateClasses(
                FakeBlockState.class,
                FakeBlock.class,
                FakeStateDef.class,
                FakeProperty.class,
                FakeDirection.class,
                Paper263CraftBlockData.class
        );
        assertNotNull(bridge263.toBlockData(new FakeBlockState()));

        // 2. Legacy CraftBlockData.fromData(BlockState)
        NmsPlacementBridge bridgeLegacy = new NmsPlacementBridge(Logger.getLogger("test"));
        bridgeLegacy.bindV3StateClasses(
                FakeBlockState.class,
                FakeBlock.class,
                FakeStateDef.class,
                FakeProperty.class,
                FakeDirection.class,
                LegacyCraftBlockData.class
        );
        assertNotNull(bridgeLegacy.toBlockData(new FakeBlockState()));

        // 3. Fallback BlockState.asBlockData()
        NmsPlacementBridge bridgeInstance = new NmsPlacementBridge(Logger.getLogger("test"));
        bridgeInstance.bindV3StateClasses(
                FakeBlockState.class,
                FakeBlock.class,
                FakeStateDef.class,
                FakeProperty.class,
                FakeDirection.class,
                InstanceOnlyCraftBlockData.class
        );
        assertNotNull(bridgeInstance.toBlockData(new FakeBlockState()));
    }

    @Test
    void bindsAndBuildsPaper263CustomPayloadPacket() throws Exception {
        NmsPlacementBridge bridge = new NmsPlacementBridge(Logger.getLogger("test"));
        bridge.bindCustomPayloadClasses(
                FakeIdentifier.class,
                FakeDiscardedPayload.class,
                FakeCustomPayload.class,
                FakeClientboundCustomPayloadPacket.class,
                FakePacket.class
        );

        byte[] payloadBytes = AccuratePlacementProtocol.buildCarpetHelloPayload("1.4.194");
        Object packetObj = bridge.buildCustomPayloadPacket("carpet:hello", payloadBytes);

        FakeClientboundCustomPayloadPacket packet = assertInstanceOf(FakeClientboundCustomPayloadPacket.class, packetObj);
        FakeDiscardedPayload discarded = assertInstanceOf(FakeDiscardedPayload.class, packet.payload());
        assertEquals("carpet:hello", discarded.id().value());
        assertArrayEquals(payloadBytes, discarded.data());
        assertEquals("carpet:hello", bridge.extractOutboundCustomPayloadChannel(packetObj));

        Object servuxPacket = bridge.buildCustomPayloadPacket("servux:structures", new byte[]{1, 2});
        assertEquals("servux:structures", bridge.extractOutboundCustomPayloadChannel(servuxPacket));
    }
}
