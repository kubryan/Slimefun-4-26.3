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
    private volatile boolean customPayloadReady;

    // Netty & ServerboundUseItemOnPacket reflection handles
    private Class<?> useItemOnPacketClass;
    private Method getHandMethod;
    private Method getHitResultMethod;
    private Method getSequenceMethod;
    private @Nullable Method getTimestampMethod;
    private Constructor<?> useItemOnCtor;
    private boolean useItemOnCtorHasTimestamp;

    private Class<?> blockHitResultClass;
    private Method hitGetBlockPosMethod;
    private Method hitGetDirectionMethod;
    private Method hitGetLocationMethod;
    private Method hitIsInsideMethod;
    private @Nullable Method hitIsWorldBorderMethod;
    private Constructor<?> blockHitResultCtor;
    private boolean blockHitResultCtorHas5Args;

    private Constructor<?> vec3Ctor;
    private @Nullable Method vec3XMethod;
    private @Nullable Method vec3YMethod;
    private @Nullable Method vec3ZMethod;
    private @Nullable Field vec3XField;
    private @Nullable Field vec3YField;
    private @Nullable Field vec3ZField;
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
    private boolean craftBlockDataFromDataIsStatic;
    private Method blockStateGetBlock;
    private Method blockGetStateDefinition;
    private Method stateDefGetProperties;
    private Method propertyGetName;
    private Method propertyGetPossibleValues;
    private Method blockStateGetValue;
    private Method blockStateSetValue;

    // Player -> Netty Channel & CustomPayload cached reflection path
    private Method craftPlayerGetHandle;
    private Field serverPlayerConnectionField;
    private Field connectionField;
    private Field channelField;
    private Method identifierParseMethod;
    private Constructor<?> discardedPayloadCtor;
    private Class<?> customPayloadPacketClass;
    private Constructor<?> customPayloadPacketCtor;
    private Method customPayloadPacketGetPayload;
    private Method customPacketPayloadGetType;
    private Method customPayloadTypeGetId;
    private Class<?> packetInterface;
    private Method gameListenerSendPacketMethod;

    NmsPlacementBridge(Logger logger) {
        this.logger = logger;
    }

    void initialize() {
        if (initialized) return;
        initialized = true;
        initNettyPacketReflection();
        initV3StateReflection();
        initCustomPayloadReflection();
    }

    boolean isNettyReady() {
        return nettyReady;
    }

    boolean isV3StateReady() {
        return v3StateReady;
    }

    boolean isCustomPayloadReady() {
        return customPayloadReady;
    }

    private void initNettyPacketReflection() {
        try {
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.game.ServerboundUseItemOnPacket");
            Class<?> handClass = Class.forName("net.minecraft.world.InteractionHand");
            Class<?> hitResultClass = Class.forName("net.minecraft.world.phys.BlockHitResult");
            Class<?> vec3Class = Class.forName("net.minecraft.world.phys.Vec3");
            Class<?> blockPosClass = Class.forName("net.minecraft.core.BlockPos");
            Class<?> dirClass = Class.forName("net.minecraft.core.Direction");

            bindNettyPacketClasses(packetClass, handClass, hitResultClass, vec3Class, blockPosClass, dirClass);
            nettyReady = true;
        } catch (Throwable ex) {
            nettyReady = false;
            logger.log(Level.WARNING, "[精準方塊放置] 初始化 Netty 封包反射失敗（本服版本可能不相容），將停用底層攔截。", ex);
        }
    }

    /**
     * 綁定 {@code ServerboundUseItemOnPacket} 與相關幾何類別的反射控制代碼。
     * <p>同時相容 Minecraft 26.3+ record 命名（{@code hand}/{@code hitResult}/{@code sequence}/{@code timestamp}）
     * 與舊版 getter 命名（{@code getHand}/{@code getHitResult}/{@code getSequence}）。</p>
     */
    void bindNettyPacketClasses(
            Class<?> packetClass,
            Class<?> handClass,
            Class<?> hitResultClass,
            Class<?> vec3Class,
            Class<?> blockPosClass,
            Class<?> dirClass
    ) throws NoSuchMethodException, NoSuchFieldException {
        this.useItemOnPacketClass = packetClass;
        this.blockHitResultClass = hitResultClass;
        this.directionClass = dirClass;

        // MC 26.3+ ServerboundUseItemOnPacket 改為 Java record（hand / hitResult / sequence / timestamp）
        this.getHandMethod = resolveMethod(packetClass, new String[]{"hand", "getHand"});
        this.getHitResultMethod = resolveMethod(packetClass, new String[]{"hitResult", "getHitResult"});
        this.getSequenceMethod = resolveMethod(packetClass, new String[]{"sequence", "getSequence"});
        this.getTimestampMethod = resolveOptionalMethod(packetClass, new String[]{"timestamp"});

        if (this.getTimestampMethod != null) {
            try {
                this.useItemOnCtor = packetClass.getConstructor(handClass, hitResultClass, int.class, long.class);
                this.useItemOnCtorHasTimestamp = true;
            } catch (NoSuchMethodException ignored) {
                this.useItemOnCtor = packetClass.getConstructor(handClass, hitResultClass, int.class);
                this.useItemOnCtorHasTimestamp = false;
            }
        } else {
            this.useItemOnCtor = packetClass.getConstructor(handClass, hitResultClass, int.class);
            this.useItemOnCtorHasTimestamp = false;
        }

        this.hitGetBlockPosMethod = resolveMethod(hitResultClass, new String[]{"getBlockPos", "blockPos"});
        this.hitGetDirectionMethod = resolveMethod(hitResultClass, new String[]{"getDirection", "direction"});
        this.hitGetLocationMethod = resolveMethod(hitResultClass, new String[]{"getLocation", "location"});
        this.hitIsInsideMethod = resolveMethod(hitResultClass, new String[]{"isInside", "inside"});
        this.hitIsWorldBorderMethod = resolveOptionalMethod(hitResultClass, new String[]{"isWorldBorderHit", "worldBorderHit"});

        try {
            this.blockHitResultCtor = hitResultClass.getConstructor(
                    vec3Class, dirClass, blockPosClass, boolean.class, boolean.class);
            this.blockHitResultCtorHas5Args = true;
        } catch (NoSuchMethodException ignored) {
            this.blockHitResultCtor = hitResultClass.getConstructor(
                    vec3Class, dirClass, blockPosClass, boolean.class);
            this.blockHitResultCtorHas5Args = false;
        }

        this.vec3Ctor = vec3Class.getConstructor(double.class, double.class, double.class);
        this.vec3XMethod = resolveOptionalMethod(vec3Class, new String[]{"x"});
        this.vec3YMethod = resolveOptionalMethod(vec3Class, new String[]{"y"});
        this.vec3ZMethod = resolveOptionalMethod(vec3Class, new String[]{"z"});
        if (this.vec3XMethod == null || this.vec3YMethod == null || this.vec3ZMethod == null) {
            this.vec3XField = vec3Class.getField("x");
            this.vec3YField = vec3Class.getField("y");
            this.vec3ZField = vec3Class.getField("z");
        } else {
            this.vec3XField = null;
            this.vec3YField = null;
            this.vec3ZField = null;
        }

        this.blockPosGetX = resolveMethod(blockPosClass, new String[]{"getX", "x"});
        this.blockPosGetY = resolveMethod(blockPosClass, new String[]{"getY", "y"});
        this.blockPosGetZ = resolveMethod(blockPosClass, new String[]{"getZ", "z"});

        this.directionGet3dDataValue = dirClass.getMethod("get3DDataValue");
        this.directionFrom3dDataValue = dirClass.getMethod("from3DDataValue", int.class);
        this.directionGetOpposite = dirClass.getMethod("getOpposite");
    }

    private void initV3StateReflection() {
        try {
            Class<?> blockStateClass = Class.forName("net.minecraft.world.level.block.state.BlockState");
            Class<?> blockClass = Class.forName("net.minecraft.world.level.block.Block");
            Class<?> stateDefClass = Class.forName("net.minecraft.world.level.block.state.StateDefinition");
            Class<?> propertyClass = Class.forName("net.minecraft.world.level.block.state.properties.Property");
            Class<?> dirClass = this.directionClass != null
                    ? this.directionClass
                    : Class.forName("net.minecraft.core.Direction");
            Class<?> craftBdClass = resolveCraftBlockDataClass();

            bindV3StateClasses(blockStateClass, blockClass, stateDefClass, propertyClass, dirClass, craftBdClass);
            v3StateReady = true;
        } catch (Throwable ex) {
            v3StateReady = false;
            logger.log(Level.WARNING, "[精準方塊放置] 初始化 V3 BlockState 反射失敗，將自動降級使用 V2 Bukkit 解碼。", ex);
        }
    }

    private void initCustomPayloadReflection() {
        try {
            Class<?> idClass;
            try {
                idClass = Class.forName("net.minecraft.resources.Identifier");
            } catch (ClassNotFoundException ignored) {
                idClass = Class.forName("net.minecraft.resources.ResourceLocation");
            }
            Class<?> discardedClass = Class.forName("net.minecraft.network.protocol.common.custom.DiscardedPayload");
            Class<?> customPayloadClass = Class.forName("net.minecraft.network.protocol.common.custom.CustomPacketPayload");
            Class<?> clientboundPacketClass = Class.forName("net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket");
            Class<?> pktClass = Class.forName("net.minecraft.network.protocol.Packet");

            bindCustomPayloadClasses(idClass, discardedClass, customPayloadClass, clientboundPacketClass, pktClass);
            customPayloadReady = true;
        } catch (Throwable ex) {
            customPayloadReady = false;
            logger.log(Level.WARNING, "[精準方塊放置] 初始化自訂封包反射失敗，carpet:hello 將回退至 Bukkit sendPluginMessage。", ex);
        }
    }

    void bindCustomPayloadClasses(
            Class<?> idClass,
            Class<?> discardedClass,
            Class<?> customPayloadClass,
            Class<?> clientboundPacketClass,
            Class<?> pktClass
    ) throws NoSuchMethodException {
        this.identifierParseMethod = resolveMethod(idClass, new String[]{"parse", "tryParse"}, String.class);
        this.discardedPayloadCtor = discardedClass.getConstructor(idClass, byte[].class);
        this.customPayloadPacketClass = clientboundPacketClass;
        this.customPayloadPacketCtor = clientboundPacketClass.getConstructor(customPayloadClass);
        this.customPayloadPacketGetPayload = resolveOptionalMethod(clientboundPacketClass, new String[]{"payload", "getPayload"});
        this.customPacketPayloadGetType = resolveOptionalMethod(customPayloadClass, new String[]{"type", "getType"});
        if (this.customPacketPayloadGetType != null) {
            this.customPayloadTypeGetId = resolveOptionalMethod(
                    this.customPacketPayloadGetType.getReturnType(),
                    new String[]{"id", "getId"}
            );
        } else {
            this.customPayloadTypeGetId = null;
        }
        this.packetInterface = pktClass;
    }

    @Nullable String extractOutboundCustomPayloadChannel(Object packet) {
        if (packet == null || customPayloadPacketClass == null || !customPayloadPacketClass.isInstance(packet)) {
            return null;
        }
        if (customPayloadPacketGetPayload == null || customPacketPayloadGetType == null || customPayloadTypeGetId == null) {
            return null;
        }
        try {
            Object payload = customPayloadPacketGetPayload.invoke(packet);
            if (payload == null) return null;
            Object type = customPacketPayloadGetType.invoke(payload);
            if (type == null) return null;
            Object id = customPayloadTypeGetId.invoke(type);
            return id != null ? id.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 直接透過 NMS {@code ServerGamePacketListenerImpl#send(ClientboundCustomPayloadPacket)} 傳送自訂頻道封包。
     * <p>Paper 的 {@code Player#sendPluginMessage} 會檢查客戶端是否先註冊該頻道，但 Litematica 並不會透過
     * {@code minecraft:register} 註冊 {@code carpet:hello}（僅以 Mixin 被動攔截），因此必須直發才能讓
     * Litematica Auto 模式識別伺服器並啟用精準放置協定。</p>
     */
    boolean sendRawCustomPayload(Player player, String channel, byte[] payload) {
        if (!customPayloadReady || player == null || channel == null || payload == null) {
            return false;
        }
        try {
            Object gameListener = resolveGameListener(player);
            if (gameListener == null) return false;
            Object packet = buildCustomPayloadPacket(channel, payload);
            if (gameListenerSendPacketMethod == null) {
                gameListenerSendPacketMethod = gameListener.getClass().getMethod("send", packetInterface);
            }
            gameListenerSendPacketMethod.invoke(gameListener, packet);
            return true;
        } catch (Throwable ex) {
            logger.log(Level.WARNING, "[精準方塊放置] 直發自訂封包失敗 (" + channel + ") -> " + player.getName() + ": " + ex.getMessage());
            return false;
        }
    }

    Object buildCustomPayloadPacket(String channel, byte[] payload) throws Exception {
        Object id = identifierParseMethod.invoke(null, channel);
        if (id == null) {
            throw new IllegalArgumentException("Invalid channel identifier: " + channel);
        }
        Object discarded = discardedPayloadCtor.newInstance(id, payload);
        return customPayloadPacketCtor.newInstance(discarded);
    }

    /**
     * 綁定 NMS {@code BlockState} 與 {@code CraftBlockData} 互轉反射控制代碼。
     * <p>Paper 26.3+ 使用 {@code CraftBlockData.createData(BlockState)}（或 {@code BlockState.asBlockData()}），
     * 舊版使用 {@code CraftBlockData.fromData(BlockState)}。</p>
     */
    void bindV3StateClasses(
            Class<?> blockStateClass,
            Class<?> blockClass,
            Class<?> stateDefClass,
            Class<?> propertyClass,
            Class<?> dirClass,
            Class<?> craftBdClass
    ) throws NoSuchMethodException {
        this.directionClass = dirClass;
        if (this.directionFrom3dDataValue == null) {
            this.directionFrom3dDataValue = dirClass.getMethod("from3DDataValue", int.class);
        }
        if (this.directionGetOpposite == null) {
            this.directionGetOpposite = dirClass.getMethod("getOpposite");
        }

        this.blockStateGetBlock = blockStateClass.getMethod("getBlock");
        this.blockGetStateDefinition = blockClass.getMethod("getStateDefinition");
        this.stateDefGetProperties = stateDefClass.getMethod("getProperties");
        this.propertyGetName = propertyClass.getMethod("getName");
        this.propertyGetPossibleValues = propertyClass.getMethod("getPossibleValues");
        this.blockStateGetValue = blockStateClass.getMethod("getValue", propertyClass);
        this.blockStateSetValue = blockStateClass.getMethod("setValue", propertyClass, Comparable.class);

        this.craftBlockDataClass = craftBdClass;
        this.craftBlockDataGetState = craftBdClass.getMethod("getState");

        Method staticFactory = resolveOptionalMethod(craftBdClass, new String[]{"createData", "fromData"}, blockStateClass);
        if (staticFactory != null) {
            this.craftBlockDataFromData = staticFactory;
            this.craftBlockDataFromDataIsStatic = true;
        } else {
            this.craftBlockDataFromData = resolveMethod(blockStateClass, new String[]{"asBlockData", "createCraftBlockData"});
            this.craftBlockDataFromDataIsStatic = false;
        }
    }

    private static Method resolveMethod(Class<?> owner, String[] candidateNames, Class<?>... paramTypes)
            throws NoSuchMethodException {
        Method found = resolveOptionalMethod(owner, candidateNames, paramTypes);
        if (found != null) {
            return found;
        }
        throw new NoSuchMethodException(owner.getName() + "." + String.join("|", candidateNames));
    }

    private static @Nullable Method resolveOptionalMethod(Class<?> owner, String[] candidateNames, Class<?>... paramTypes) {
        for (String name : candidateNames) {
            try {
                return owner.getMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Class<?> resolveCraftBlockDataClass() throws ClassNotFoundException {
        try {
            return Class.forName("org.bukkit.craftbukkit.block.data.CraftBlockData");
        } catch (ClassNotFoundException ignored) {
            // 若為版本化 CraftBukkit 套件路徑，由實際 BlockData 實例向上定位 CraftBlockData 基類
            BlockData sample = Material.STONE.createBlockData();
            for (Class<?> cur = sample.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                if ("CraftBlockData".equals(cur.getSimpleName())) {
                    return cur;
                }
            }
            return sample.getClass();
        }
    }

    boolean inject(
            Player player,
            EncodedPacketCallback callback,
            @Nullable java.util.function.BiConsumer<UUID, String> onServuxOutbound
    ) {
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

                @Override
                public void write(ChannelHandlerContext ctx, Object msg, io.netty.channel.ChannelPromise promise) throws Exception {
                    if (onServuxOutbound != null && msg != null) {
                        String channelId = extractOutboundCustomPayloadChannel(msg);
                        if (channelId != null && channelId.toLowerCase(java.util.Locale.ROOT).startsWith("servux:")) {
                            onServuxOutbound.accept(uuid, channelId.toLowerCase(java.util.Locale.ROOT));
                        }
                    }
                    super.write(ctx, msg, promise);
                }
            });
            return true;
        } catch (Throwable ex) {
            logger.log(Level.WARNING, "[精準方塊放置] 掛載玩家 Netty Pipeline 失敗: " + player.getName() + " (" + ex.getMessage() + ")");
            return false;
        }
    }

    boolean isInjected(Player player) {
        if (!nettyReady || player == null) return false;
        try {
            Channel channel = resolveChannel(player);
            return channel != null && channel.isOpen() && channel.pipeline().get(PIPELINE_HANDLER_NAME) != null;
        } catch (Throwable ignored) {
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

    Object inspectAndSanitizePacket(UUID playerUuid, Object packet, EncodedPacketCallback callback) throws Exception {
        Object hitResult = getHitResultMethod.invoke(packet);
        if (hitResult == null) return packet;

        Object blockPos = hitGetBlockPosMethod.invoke(hitResult);
        Object location = hitGetLocationMethod.invoke(hitResult);
        Object direction = hitGetDirectionMethod.invoke(hitResult);
        if (blockPos == null || location == null || direction == null) return packet;

        int bx = (int) blockPosGetX.invoke(blockPos);
        int by = (int) blockPosGetY.invoke(blockPos);
        int bz = (int) blockPosGetZ.invoke(blockPos);
        double lx = readVecCoord(location, vec3XMethod, vec3XField);
        double ly = readVecCoord(location, vec3YMethod, vec3YField);
        double lz = readVecCoord(location, vec3ZMethod, vec3ZField);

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
        if (useItemOnCtorHasTimestamp && getTimestampMethod != null) {
            long timestamp = (long) getTimestampMethod.invoke(packet);
            return useItemOnCtor.newInstance(hand, cleanHit, sequence, timestamp);
        }
        return useItemOnCtor.newInstance(hand, cleanHit, sequence);
    }

    private static double readVecCoord(Object vec3, @Nullable Method method, @Nullable Field field) throws Exception {
        if (method != null) {
            return (double) method.invoke(vec3);
        }
        if (field != null) {
            return field.getDouble(vec3);
        }
        throw new IllegalStateException("Vec3 coordinate accessor not initialized");
    }

    private @Nullable Object resolveGameListener(Player player) throws Exception {
        if (craftPlayerGetHandle == null) {
            craftPlayerGetHandle = player.getClass().getMethod("getHandle");
        }
        Object serverPlayer = craftPlayerGetHandle.invoke(player);
        if (serverPlayer == null) return null;

        if (serverPlayerConnectionField == null) {
            serverPlayerConnectionField = findFieldByTypeName(serverPlayer.getClass(), "ServerGamePacketListenerImpl");
        }
        if (serverPlayerConnectionField == null) return null;
        return serverPlayerConnectionField.get(serverPlayer);
    }

    private @Nullable Channel resolveChannel(Player player) throws Exception {
        Object gameListener = resolveGameListener(player);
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

            BlockData result = toBlockData(state);
            AccuratePlacementProtocol.enforceWaterloggedGuard(result, wasWater);
            return result;
        } catch (Throwable ex) {
            logger.log(Level.FINE, "[精準方塊放置] NMS V3 解碼失敗，降級 V2: " + ex.getMessage());
            return null;
        }
    }

    BlockData toBlockData(Object nmsState) throws Exception {
        if (craftBlockDataFromDataIsStatic) {
            return (BlockData) craftBlockDataFromData.invoke(null, nmsState);
        }
        return (BlockData) craftBlockDataFromData.invoke(nmsState);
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
