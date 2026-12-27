package com.kubryan.sfutilitybridge.placement;

import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.DecodedHitVec;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Purpur / Paper 26.3 無混淆 Mojang 映射反射橋接器：
 * <ol>
 *     <li>透過 Netty Pipeline 攔截 {@code ServerboundUseItemOnPacket}，於 Paper 邊界檢查前抽取 V2/V3 編碼並將 {@code hitVec} 安全夾回 {@code [0, 1]}。</li>
 *     <li>於主執行緒透過 NMS {@code BlockState} 與 {@code StateDefinition} 原生精確解碼 Litematica V3 全部屬性位元順序（100% 對齊客戶端列舉排序）。</li>
 * </ol>
 */
final class NmsPlacementBridge {

    static final String PIPELINE_HANDLER_NAME = "sfu_accurate_placement";

    @FunctionalInterface
    interface EncodedPacketCallback {
        void onEncodedUseItemOn(
                UUID playerUuid,
                int clickX,
                int clickY,
                int clickZ,
                int clickedFace3d,
                DecodedHitVec decoded
        );
    }

    private final Logger logger;
    private volatile boolean initialized;
    private volatile boolean nettyReady;
    private volatile boolean v3StateReady;

    // Netty & ServerboundUseItemOnPacket reflection handles
    private Class<?> useItemOnPacketClass;
    private Method getHandMethod;
    private Method getHitResultMethod;
    private Method getSequenceMethod;
    private Constructor<?> useItemOnCtor;

    private Class<?> blockHitResultClass;
    private Method hitGetBlockPosMethod;
    private Method hitGetDirectionMethod;
    private Method hitGetLocationMethod;
    private Method hitIsInsideMethod;
    private @Nullable Method hitIsWorldBorderMethod;
    private Constructor<?> blockHitResultCtor;
    private boolean blockHitResultCtorHas5Args;

    private Constructor<?> vec3Ctor;
    private Field vec3XField;
    private Field vec3YField;
    private Field vec3ZField;
    private Method blockPosGetX;
    private Method blockPosGetY;
    private Method blockPosGetZ;
    private Method directionGet3dDataValue;
    private Method directionFrom3dDataValue;
    private Method directionGetOpposite;
    private Class<?> directionClass;

    // CraftBlockData / NMS BlockState V3 handles
    private Class<?> craftBlockDataClass;
    private Method craftBlockDataGetState;
    private Method craftBlockDataFromData;
    private Method blockStateGetBlock;
    private Method blockGetStateDefinition;
    private Method stateDefGetProperties;
    private Method propertyGetName;
    private Method propertyGetPossibleValues;
    private Method blockStateGetValue;
    private Method blockStateSetValue;

    // Player -> Netty Channel cached reflection path
    private Method craftPlayerGetHandle;
    private Field serverPlayerConnectionField;
    private Field connectionField;
    private Field channelField;

    NmsPlacementBridge(Logger logger) {
        this.logger = logger;
    }

    void initialize() {
        if (initialized) return;
        initialized = true;
        initNettyPacketReflection();
        initV3StateReflection();
    }

    boolean isNettyReady() {
        return nettyReady;
    }

    boolean isV3StateReady() {
        return v3StateReady;
    }

    private void initNettyPacketReflection() {
        try {
            useItemOnPacketClass = Class.forName("net.minecraft.network.protocol.game.ServerboundUseItemOnPacket");
            Class<?> handClass = Class.forName("net.minecraft.world.InteractionHand");
            blockHitResultClass = Class.forName("net.minecraft.world.phys.BlockHitResult");
            Class<?> vec3Class = Class.forName("net.minecraft.world.phys.Vec3");
            Class<?> blockPosClass = Class.forName("net.minecraft.core.BlockPos");
            directionClass = Class.forName("net.minecraft.core.Direction");

            getHandMethod = useItemOnPacketClass.getMethod("getHand");
            getHitResultMethod = useItemOnPacketClass.getMethod("getHitResult");
            getSequenceMethod = useItemOnPacketClass.getMethod("getSequence");
            useItemOnCtor = useItemOnPacketClass.getConstructor(handClass, blockHitResultClass, int.class);

            hitGetBlockPosMethod = blockHitResultClass.getMethod("getBlockPos");
            hitGetDirectionMethod = blockHitResultClass.getMethod("getDirection");
            hitGetLocationMethod = blockHitResultClass.getMethod("getLocation");
            hitIsInsideMethod = blockHitResultClass.getMethod("isInside");
            try {
                hitIsWorldBorderMethod = blockHitResultClass.getMethod("isWorldBorderHit");
            } catch (NoSuchMethodException ignored) {
                hitIsWorldBorderMethod = null;
            }

            try {
                blockHitResultCtor = blockHitResultClass.getConstructor(
                        vec3Class, directionClass, blockPosClass, boolean.class, boolean.class);
                blockHitResultCtorHas5Args = true;
            } catch (NoSuchMethodException ignored) {
                blockHitResultCtor = blockHitResultClass.getConstructor(
                        vec3Class, directionClass, blockPosClass, boolean.class);
                blockHitResultCtorHas5Args = false;
            }

            vec3Ctor = vec3Class.getConstructor(double.class, double.class, double.class);
            vec3XField = vec3Class.getField("x");
            vec3YField = vec3Class.getField("y");
            vec3ZField = vec3Class.getField("z");

            blockPosGetX = blockPosClass.getMethod("getX");
            blockPosGetY = blockPosClass.getMethod("getY");
            blockPosGetZ = blockPosClass.getMethod("getZ");

            directionGet3dDataValue = directionClass.getMethod("get3DDataValue");
            directionFrom3dDataValue = directionClass.getMethod("from3DDataValue", int.class);
            directionGetOpposite = directionClass.getMethod("getOpposite");

            nettyReady = true;
        } catch (Throwable ex) {
            nettyReady = false;
            logger.log(Level.WARNING, "[精準方塊放置] 初始化 Netty 封包反射失敗（本服版本可能不相容），將停用底層攔截。", ex);
        }
    }

    private void initV3StateReflection() {
        try {
            Class<?> blockStateClass = Class.forName("net.minecraft.world.level.block.state.BlockState");
            Class<?> blockClass = Class.forName("net.minecraft.world.level.block.Block");
            Class<?> stateDefClass = Class.forName("net.minecraft.world.level.block.state.StateDefinition");
            Class<?> propertyClass = Class.forName("net.minecraft.world.level.block.state.properties.Property");
            if (directionClass == null) {
                directionClass = Class.forName("net.minecraft.core.Direction");
                directionFrom3dDataValue = directionClass.getMethod("from3DDataValue", int.class);
                directionGetOpposite = directionClass.getMethod("getOpposite");
            }

            blockStateGetBlock = blockStateClass.getMethod("getBlock");
            blockGetStateDefinition = blockClass.getMethod("getStateDefinition");
            stateDefGetProperties = stateDefClass.getMethod("getProperties");
            propertyGetName = propertyClass.getMethod("getName");
            propertyGetPossibleValues = propertyClass.getMethod("getPossibleValues");
            blockStateGetValue = blockStateClass.getMethod("getValue", propertyClass);
            blockStateSetValue = blockStateClass.getMethod("setValue", propertyClass, Comparable.class);

            craftBlockDataClass = resolveCraftBlockDataClass();
            craftBlockDataGetState = craftBlockDataClass.getMethod("getState");
            craftBlockDataFromData = craftBlockDataClass.getMethod("fromData", blockStateClass);

            v3StateReady = true;
        } catch (Throwable ex) {
            v3StateReady = false;
            logger.log(Level.WARNING, "[精準方塊放置] 初始化 V3 BlockState 反射失敗，將自動降級使用 V2 Bukkit 解碼。", ex);
        }
    }

    private static Class<?> resolveCraftBlockDataClass() throws ClassNotFoundException {
        try {
            return Class.forName("org.bukkit.craftbukkit.block.data.CraftBlockData");
        } catch (ClassNotFoundException ignored) {
            // 若為版本化 CraftBukkit 套件路徑，由一個實際 BlockData 實例直接取得類別
            BlockData sample = Material.STONE.createBlockData();
            return sample.getClass().getSuperclass();
        }
    }

    boolean inject(Player player, EncodedPacketCallback callback) {
        if (!nettyReady || player == null) return false;
        try {
            Channel channel = resolveChannel(player);
            if (channel == null || !channel.isOpen()) return false;
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get(PIPELINE_HANDLER_NAME) != null) {
                pipeline.remove(PIPELINE_HANDLER_NAME);
            }
            if (pipeline.get("packet_handler") == null) {
                return false;
            }
            UUID uuid = player.getUniqueId();
            pipeline.addBefore("packet_handler", PIPELINE_HANDLER_NAME, new ChannelDuplexHandler() {
                @Override
                public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                    Object forward = msg;
                    if (msg != null && useItemOnPacketClass.isInstance(msg)) {
                        try {
                            forward = inspectAndSanitizePacket(uuid, msg, callback);
                        } catch (Throwable ignored) {
                            forward = msg;
                        }
                    }
                    super.channelRead(ctx, forward);
                }
            });
            return true;
        } catch (Throwable ex) {
            logger.log(Level.FINE, "[精準方塊放置] 掛載玩家 Netty Pipeline 失敗: " + player.getName(), ex);
            return false;
        }
    }

    void uninject(Player player) {
        if (!nettyReady || player == null) return;
        try {
            Channel channel = resolveChannel(player);
            if (channel == null) return;
            ChannelPipeline pipeline = channel.pipeline();
            if (pipeline.get(PIPELINE_HANDLER_NAME) != null) {
                pipeline.remove(PIPELINE_HANDLER_NAME);
            }
        } catch (Throwable ignored) {
        }
    }

    private Object inspectAndSanitizePacket(UUID playerUuid, Object packet, EncodedPacketCallback callback) throws Exception {
        Object hitResult = getHitResultMethod.invoke(packet);
        if (hitResult == null) return packet;

        Object blockPos = hitGetBlockPosMethod.invoke(hitResult);
        Object location = hitGetLocationMethod.invoke(hitResult);
        Object direction = hitGetDirectionMethod.invoke(hitResult);
        if (blockPos == null || location == null || direction == null) return packet;

        int bx = (int) blockPosGetX.invoke(blockPos);
        int by = (int) blockPosGetY.invoke(blockPos);
        int bz = (int) blockPosGetZ.invoke(blockPos);
        double lx = vec3XField.getDouble(location);
        double ly = vec3YField.getDouble(location);
        double lz = vec3ZField.getDouble(location);

        DecodedHitVec decoded = AccuratePlacementProtocol.extractIfEncoded(bx, by, bz, lx, ly, lz);
        if (decoded == null) {
            return packet;
        }

        int dir3d = (int) directionGet3dDataValue.invoke(direction);
        callback.onEncodedUseItemOn(playerUuid, bx, by, bz, dir3d, decoded);

        // 重建安全夾回 [0, 1] 的 BlockHitResult 與 ServerboundUseItemOnPacket，使 Paper 放行原版放置流程
        Object cleanVec = vec3Ctor.newInstance(
                bx + decoded.clampedRelX(),
                by + decoded.clampedRelY(),
                bz + decoded.clampedRelZ()
        );
        boolean inside = (boolean) hitIsInsideMethod.invoke(hitResult);
        Object cleanHit;
        if (blockHitResultCtorHas5Args) {
            boolean worldBorder = hitIsWorldBorderMethod != null && (boolean) hitIsWorldBorderMethod.invoke(hitResult);
            cleanHit = blockHitResultCtor.newInstance(cleanVec, direction, blockPos, inside, worldBorder);
        } else {
            cleanHit = blockHitResultCtor.newInstance(cleanVec, direction, blockPos, inside);
        }
        Object hand = getHandMethod.invoke(packet);
        int sequence = (int) getSequenceMethod.invoke(packet);
        return useItemOnCtor.newInstance(hand, cleanHit, sequence);
    }

    private @Nullable Channel resolveChannel(Player player) throws Exception {
        if (craftPlayerGetHandle == null) {
            craftPlayerGetHandle = player.getClass().getMethod("getHandle");
        }
        Object serverPlayer = craftPlayerGetHandle.invoke(player);
        if (serverPlayer == null) return null;

        if (serverPlayerConnectionField == null) {
            serverPlayerConnectionField = findFieldByTypeName(serverPlayer.getClass(), "ServerGamePacketListenerImpl");
        }
        if (serverPlayerConnectionField == null) return null;
        Object gameListener = serverPlayerConnectionField.get(serverPlayer);
        if (gameListener == null) return null;

        if (connectionField == null) {
            connectionField = findFieldByTypeName(gameListener.getClass(), "net.minecraft.network.Connection");
        }
        if (connectionField == null) return null;
        Object connection = connectionField.get(gameListener);
        if (connection == null) return null;

        if (channelField == null) {
            channelField = findFieldByType(connection.getClass(), Channel.class);
        }
        if (channelField == null) return null;
        return (Channel) channelField.get(connection);
    }

    private static @Nullable Field findFieldByTypeName(Class<?> clazz, String typeSuffix) {
        for (Class<?> cur = clazz; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (f.getType().getName().endsWith(typeSuffix)) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    private static @Nullable Field findFieldByType(Class<?> clazz, Class<?> targetType) {
        for (Class<?> cur = clazz; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (targetType.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * 使用執行期真實 NMS {@code BlockState} 與 {@code Property} 解碼 Litematica V3 協定並回傳新 {@link BlockData}。
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable BlockData applyV3ViaNms(
            BlockData original,
            int rawProtocolValue,
            BlockFace playerFacing,
            Material material,
            boolean wasWater
    ) {
        if (!v3StateReady || original == null) return null;
        try {
            Object state = craftBlockDataGetState.invoke(original);
            Object block = blockStateGetBlock.invoke(state);
            Object stateDef = blockGetStateDefinition.invoke(block);
            Collection<?> rawProps = (Collection<?>) stateDefGetProperties.invoke(stateDef);
            if (rawProps == null || rawProps.isEmpty()) {
                return original;
            }

            List<Object> propList = new ArrayList<>(rawProps);
            // 尋找第一個 Direction 屬性（與 malilib BlockUtils.getFirstDirectionProperty 一致：取第一個值為 Direction 的屬性）
            Object firstDirProp = null;
            for (Object p : propList) {
                Collection<?> values = (Collection<?>) propertyGetPossibleValues.invoke(p);
                if (values != null && !values.isEmpty() && directionClass.isInstance(values.iterator().next())) {
                    firstDirProp = p;
                    break;
                }
            }

            int protocolValue = rawProtocolValue;

            // 1. 優先套用第一個 Direction 屬性（排除 pointed_dripstone 的 vertical_direction）
            if (firstDirProp != null) {
                String dirPropName = (String) propertyGetName.invoke(firstDirProp);
                if (!"vertical_direction".equals(dirPropName)) {
                    state = applyNmsDirectionProperty(state, firstDirProp, protocolValue, playerFacing);
                    protocolValue >>>= 3;
                } else {
                    firstDirProp = null;
                }
            }

            // 2. 消耗最低保留位元（shiftAmount 起始為 1）
            protocolValue >>>= 1;

            // 3. 依屬性名稱字母順序逐一解碼白名單屬性（與 PlacementHandler.applyPlacementProtocolV3 完全一致）
            propList.sort(Comparator.comparing(p -> {
                try {
                    return (String) propertyGetName.invoke(p);
                } catch (Throwable ex) {
                    return "";
                }
            }));

            for (Object p : propList) {
                if (p.equals(firstDirProp)) {
                    continue;
                }
                String propName = (String) propertyGetName.invoke(p);
                if (!AccuratePlacementProtocol.V3_WHITELISTED_PROPERTIES.contains(propName)
                        || AccuratePlacementProtocol.V3_BLACKLISTED_PROPERTIES.contains(propName)) {
                    continue;
                }

                Collection<?> rawValues = (Collection<?>) propertyGetPossibleValues.invoke(p);
                List<Comparable> sortedValues = new ArrayList<>();
                for (Object v : rawValues) {
                    if (v instanceof Comparable c) {
                        sortedValues.add(c);
                    }
                }
                sortedValues.sort(Comparator.naturalOrder());

                int requiredBits = AccuratePlacementProtocol.requiredBitsForSize(sortedValues.size());
                int bitMask = (1 << requiredBits) - 1;
                int valueIndex = protocolValue & bitMask;

                if (valueIndex >= 0 && valueIndex < sortedValues.size()) {
                    Comparable<?> targetVal = sortedValues.get(valueIndex);
                    boolean skip = false;

                    // 生存安全防呆：
                    // 1. 禁止透過協定強制變成 DOUBLE 半磚（防刷半磚）
                    if ("type".equals(propName) && "DOUBLE".equalsIgnoreCase(targetVal.toString())) {
                        skip = true;
                    }
                    // 2. 禁止強制設定箱子 left/right（避免無鄰箱斷裂）
                    if ("type".equals(propName) && AccuratePlacementProtocol.isChestMaterial(material)) {
                        skip = true;
                    }
                    // 3. 禁止無紅石憑空打開鐵門／鐵活板門
                    if ("open".equals(propName) && AccuratePlacementProtocol.isIronOpenable(material)) {
                        skip = true;
                    }

                    if (!skip) {
                        Object currentVal = blockStateGetValue.invoke(state, p);
                        if (!targetVal.equals(currentVal)) {
                            state = blockStateSetValue.invoke(state, p, targetVal);
                        }
                    }
                    protocolValue >>>= requiredBits;
                }
            }

            BlockData result = (BlockData) craftBlockDataFromData.invoke(null, state);
            AccuratePlacementProtocol.enforceWaterloggedGuard(result, wasWater);
            return result;
        } catch (Throwable ex) {
            logger.log(Level.FINE, "[精準方塊放置] NMS V3 解碼失敗，降級 V2: " + ex.getMessage());
            return null;
        }
    }

    @SuppressWarnings("rawtypes")
    private Object applyNmsDirectionProperty(
            Object state,
            Object dirProp,
            int protocolValue,
            BlockFace playerFacing
    ) throws Exception {
        Object origDir = blockStateGetValue.invoke(state, dirProp);
        Collection<?> allowed = (Collection<?>) propertyGetPossibleValues.invoke(dirProp);
        int facingIndex = AccuratePlacementProtocol.decodeFacingIndex(protocolValue);

        Object targetDir = origDir;
        if (facingIndex == 6) {
            targetDir = directionGetOpposite.invoke(origDir);
        } else if (facingIndex >= 0 && facingIndex <= 5) {
            targetDir = directionFrom3dDataValue.invoke(null, facingIndex);
            if (!allowed.contains(targetDir)) {
                int fallback3d = blockFaceTo3dValue(playerFacing.getOppositeFace());
                if (fallback3d >= 0) {
                    targetDir = directionFrom3dDataValue.invoke(null, fallback3d);
                }
            }
        }

        if (targetDir != null && !targetDir.equals(origDir) && allowed.contains(targetDir)) {
            return blockStateSetValue.invoke(state, dirProp, (Comparable) targetDir);
        }
        return state;
    }

    private static int blockFaceTo3dValue(BlockFace face) {
        return switch (face) {
            case DOWN -> 0;
            case UP -> 1;
            case NORTH -> 2;
            case SOUTH -> 3;
            case WEST -> 4;
            case EAST -> 5;
            default -> -1;
        };
    }
}
