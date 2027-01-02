package com.kubryan.sfutilitybridge.placement;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.DecodedHitVec;
import com.kubryan.sfutilitybridge.placement.AccuratePlacementProtocol.ProtocolMode;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Comparator;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Repeater;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Litematica Easy Place（V2 / V3）與 Tweakeroo 精準方塊放置模組：
 * <ul>
 *     <li>完全不碰 {@code servux:*} 頻道，與伺服器既有 Servux 插件和平共存。</li>
 *     <li>回應 {@code carpet:hello} 握手讓 Litematica（Auto）與 Tweakeroo 自動啟用精準放置協定。</li>
 *     <li>於 Netty Pipeline 攔截 {@code ServerboundUseItemOnPacket}，抽取 V2/V3 編碼並安全夾回 {@code hitVec}，
 *         同時支援生存模式對空氣凌空放置與完整方塊朝向／半磚／階梯／紅石元件狀態套用。</li>
 *     <li>嚴格遵守原版手長距離、領地 {@code BUILD} 權限、絕不覆蓋黏液科技方塊、絕不憑空造水或刷雙層半磚。</li>
 * </ul>
 */
public final class AccurateBlockPlacementManager implements BridgeModule, Listener, PluginMessageListener {

    private static final long PENDING_TTL_MS = 600L;

    private record PendingPlacement(
            int clickX,
            int clickY,
            int clickZ,
            int adjX,
            int adjY,
            int adjZ,
            int protocolValue,
            long createdAtMs
    ) {
        boolean matchesBlock(Block block) {
            int x = block.getX();
            int y = block.getY();
            int z = block.getZ();
            return (x == clickX && y == clickY && z == clickZ)
                    || (x == adjX && y == adjY && z == adjZ);
        }

        boolean isExpired(long nowMs) {
            return (nowMs - createdAtMs) > PENDING_TTL_MS;
        }
    }

    private final SFUtilityBridge plugin;
    private final NmsPlacementBridge bridge;
    private final Map<UUID, PendingPlacement> pendingByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, ProtocolMode> playerModeOverrides = new ConcurrentHashMap<>();
    private final Set<UUID> debugPlayers = ConcurrentHashMap.newKeySet();
    private static final String SERVUX_LITEMATICS_CHANNEL = "servux:litematics";

    private final Set<UUID> carpetHandshakePlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> carpetHelloSentPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Set<String>> servuxChannelsByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> encodedPacketCounts = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile boolean announceCarpetHello = true;
    private volatile ProtocolMode configDefaultMode = ProtocolMode.AUTO;
    private volatile double maxReach = 6.0;
    private volatile boolean slimefunPresent = false;
    private volatile boolean servuxPluginPresent = false;
    private boolean channelsRegistered = false;

    public AccurateBlockPlacementManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.bridge = new NmsPlacementBridge(plugin.getLogger());
        reload();
    }

    public void start() {
        this.bridge.initialize();
        detectInstalledCompanionPlugins();
        registerCarpetChannels();
        if (enabled && bridge.isNettyReady()) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                bridge.inject(online, this::onEncodedPacketReceived, this::onServuxOutboundPacket);
                if (announceCarpetHello) {
                    sendCarpetHello(online);
                }
            }
        }
    }

    @Override
    public String id() {
        return "accurate-block-placement";
    }

    @Override
    public String displayName() {
        return "Litematica 精準方塊放置";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("accurate-block-placement.enabled", true);
        this.announceCarpetHello = plugin.getConfig().getBoolean("accurate-block-placement.announce-carpet-hello", true);
        ProtocolMode parsed = ProtocolMode.parse(
                plugin.getConfig().getString("accurate-block-placement.default-protocol", "auto"));
        this.configDefaultMode = parsed != null ? parsed : ProtocolMode.AUTO;
        this.maxReach = Math.max(4.5, Math.min(8.0,
                plugin.getConfig().getDouble("accurate-block-placement.max-reach", 6.0)));
        detectInstalledCompanionPlugins();

        if (!enabled) {
            pendingByPlayer.clear();
            for (Player online : Bukkit.getOnlinePlayers()) {
                bridge.uninject(online);
            }
        } else if (bridge.isNettyReady()) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                bridge.inject(online, this::onEncodedPacketReceived, this::onServuxOutboundPacket);
            }
        }
    }

    public void shutdown() {
        pendingByPlayer.clear();
        carpetHandshakePlayers.clear();
        carpetHelloSentPlayers.clear();
        servuxChannelsByPlayer.clear();
        encodedPacketCounts.clear();
        for (Player online : Bukkit.getOnlinePlayers()) {
            bridge.uninject(online);
        }
        unregisterCarpetChannels();
    }

    private void detectInstalledCompanionPlugins() {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        boolean foundServux = false;
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            if (p != null && p.isEnabled() && p.getName().toLowerCase(Locale.ROOT).contains("servux")) {
                foundServux = true;
                break;
            }
        }
        if (!foundServux) {
            for (String ch : Bukkit.getMessenger().getOutgoingChannels()) {
                if (ch != null && ch.toLowerCase(Locale.ROOT).startsWith("servux:")) {
                    foundServux = true;
                    break;
                }
            }
        }
        this.servuxPluginPresent = foundServux;
    }

    private void registerCarpetChannels() {
        if (channelsRegistered) return;
        try {
            var messenger = Bukkit.getMessenger();
            messenger.registerOutgoingPluginChannel(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL);
            messenger.registerIncomingPluginChannel(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, this);
            channelsRegistered = true;
        } catch (Throwable ex) {
            plugin.getLogger().warning("[精準方塊放置] 註冊 carpet:hello 頻道失敗: " + ex.getMessage());
        }
    }

    private void unregisterCarpetChannels() {
        if (!channelsRegistered) return;
        try {
            var messenger = Bukkit.getMessenger();
            messenger.unregisterOutgoingPluginChannel(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL);
            messenger.unregisterIncomingPluginChannel(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, this);
        } catch (Throwable ignored) {
        }
        channelsRegistered = false;
    }

    // ==================== 握手與 Netty 掛載事件 ====================

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!enabled) return;
        if (bridge.isNettyReady()) {
            bridge.inject(player, this::onEncodedPacketReceived, this::onServuxOutboundPacket);
        }
        if (announceCarpetHello) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (enabled && player.isOnline()) {
                    sendCarpetHello(player);
                }
            }, 20L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        if (!enabled || !announceCarpetHello) return;
        if (AccuratePlacementProtocol.CARPET_HELLO_CHANNEL.equalsIgnoreCase(event.getChannel())) {
            sendCarpetHello(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        pendingByPlayer.remove(uuid);
        carpetHandshakePlayers.remove(uuid);
        carpetHelloSentPlayers.remove(uuid);
        servuxChannelsByPlayer.remove(uuid);
        encodedPacketCounts.remove(uuid);
        debugPlayers.remove(uuid);
        bridge.uninject(player);
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!enabled || !announceCarpetHello) return;
        if (!AccuratePlacementProtocol.CARPET_HELLO_CHANNEL.equalsIgnoreCase(channel)) return;
        carpetHandshakePlayers.add(player.getUniqueId());
        // 客戶端回覆 carpet:hello 後，同步推送 accurateBlockPlacement=true 規則給 Carpet / Tweakeroo
        byte[] rulePayload = AccuratePlacementProtocol.buildCarpetAccuratePlacementRulePayload();
        if (!bridge.sendRawCustomPayload(player, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, rulePayload)) {
            try {
                player.sendPluginMessage(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, rulePayload);
            } catch (Throwable ignored) {
            }
        }
    }

    private void sendCarpetHello(Player player) {
        if (!channelsRegistered) return;
        byte[] helloPayload = AccuratePlacementProtocol.buildCarpetHelloPayload(AccuratePlacementProtocol.DEFAULT_CARPET_VERSION);
        boolean sent = bridge.sendRawCustomPayload(player, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, helloPayload);
        if (!sent) {
            try {
                player.sendPluginMessage(plugin, AccuratePlacementProtocol.CARPET_HELLO_CHANNEL, helloPayload);
                sent = player.getListeningPluginChannels().contains(AccuratePlacementProtocol.CARPET_HELLO_CHANNEL);
            } catch (Throwable ignored) {
            }
        }
        if (sent) {
            carpetHelloSentPlayers.add(player.getUniqueId());
        }
    }

    // ==================== Netty 執行緒封包回呼 ====================

    private void onServuxOutboundPacket(UUID playerUuid, String channelId) {
        servuxChannelsByPlayer
                .computeIfAbsent(playerUuid, k -> ConcurrentHashMap.newKeySet())
                .add(channelId);
    }

    private boolean playerReceivedServuxLitematics(UUID playerUuid) {
        Set<String> channels = servuxChannelsByPlayer.get(playerUuid);
        return channels != null && channels.contains(SERVUX_LITEMATICS_CHANNEL);
    }

    private void onEncodedPacketReceived(
            UUID playerUuid,
            int clickX,
            int clickY,
            int clickZ,
            int clickedFace3d,
            DecodedHitVec decoded
    ) {
        if (!enabled) return;
        encodedPacketCounts.computeIfAbsent(playerUuid, k -> new AtomicInteger()).incrementAndGet();
        BlockFace face = AccuratePlacementProtocol.directionFrom3dValue(clickedFace3d);
        int adjX = clickX + (face != null ? face.getModX() : 0);
        int adjY = clickY + (face != null ? face.getModY() : 0);
        int adjZ = clickZ + (face != null ? face.getModZ() : 0);
        pendingByPlayer.put(playerUuid, new PendingPlacement(
                clickX, clickY, clickZ,
                adjX, adjY, adjZ,
                decoded.protocolValue(),
                System.currentTimeMillis()
        ));
    }

    // ==================== 主執行緒方塊放置套用 ====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!enabled) return;
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        PendingPlacement pending = pendingByPlayer.get(uuid);
        if (pending == null) {
            if (debugPlayers.contains(uuid)) {
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&7[精準放置] &e未收到編碼封包 &8| &7請確認 Litematica Easy Place 已開啟"));
            }
            return;
        }

        long now = System.currentTimeMillis();
        if (pending.isExpired(now)) {
            pendingByPlayer.remove(uuid, pending);
            return;
        }

        Block placed = event.getBlockPlaced();
        if (!pending.matchesBlock(placed)) {
            return;
        }
        pendingByPlayer.remove(uuid, pending);

        // 安全檢查 1：距離不得超過設定手長
        Location eye = player.getEyeLocation();
        Location blockCenter = placed.getLocation().add(0.5, 0.5, 0.5);
        if (eye.getWorld() != blockCenter.getWorld()
                || eye.distanceSquared(blockCenter) > (maxReach * maxReach)) {
            return;
        }

        // 安全檢查 2：遵守領地 BUILD 權限
        if (!canBuildAt(player, placed)) {
            return;
        }

        // 安全檢查 3：絕不覆蓋或改寫黏液科技自訂方塊／物品
        if (isSlimefunProtected(placed, event.getItemInHand())) {
            return;
        }

        BlockData currentData = placed.getBlockData();
        // 床為雙格方塊，若事後旋轉會導致床頭脫節，保留原版放置方向
        if (currentData instanceof Bed) {
            return;
        }

        Material mat = placed.getType();
        boolean wasWater = event.getBlockReplacedState().getType() == Material.WATER;
        ProtocolMode effectiveMode = resolveEffectiveProtocol(player, pending.protocolValue(), mat);

        BlockData targetData = null;
        if (effectiveMode == ProtocolMode.V3 && bridge.isV3StateReady()) {
            targetData = bridge.applyV3ViaNms(currentData, pending.protocolValue(), player.getFacing(), mat, wasWater);
        }
        if (targetData == null) {
            targetData = AccuratePlacementProtocol.applyV2(currentData, pending.protocolValue(), player.getFacing(), wasWater);
            effectiveMode = ProtocolMode.V2;
        }

        // V2 不編碼樓梯 shape；在旋轉 facing／翻轉 half 後須依原版規則重新計算轉角形狀
        if (effectiveMode == ProtocolMode.V2 && targetData instanceof Stairs stairs) {
            Stairs.Shape computed = AccuratePlacementProtocol.computeStairsShape(
                    stairs.getFacing(),
                    stairs.getHalf(),
                    face -> placed.getRelative(face).getBlockData()
            );
            stairs.setShape(computed);
        }

        if (targetData.equals(currentData)) {
            notifyDebugIfEnabled(player, effectiveMode, pending.protocolValue(), targetData, false);
            return;
        }

        // 雙格門需同步更新下半部與上半部，避免門直接掉落
        if (targetData instanceof Door newDoor) {
            applyDoorSynchronously(placed, newDoor, wasWater);
            notifyDebugIfEnabled(player, effectiveMode, pending.protocolValue(), newDoor, true);
            return;
        }

        // 確認目標狀態在該位置可存活（避免浮空火把／按鈕等非法依附）
        if (!isBlockDataSupported(placed, targetData)) {
            return;
        }

        boolean applyPhysics = (targetData instanceof Repeater)
                || (targetData instanceof Comparator)
                || (targetData instanceof Stairs);
        placed.setBlockData(targetData, applyPhysics);
        notifyDebugIfEnabled(player, effectiveMode, pending.protocolValue(), targetData, true);
    }

    private void applyDoorSynchronously(Block placed, Door newDoor, boolean wasWater) {
        Block lower;
        Block upper;
        if (newDoor.getHalf() == Bisected.Half.TOP) {
            upper = placed;
            lower = placed.getRelative(BlockFace.DOWN);
        } else {
            lower = placed;
            upper = placed.getRelative(BlockFace.UP);
        }
        if (lower.getType() != placed.getType() || upper.getType() != placed.getType()) {
            return;
        }
        Door lowerData = (Door) lower.getBlockData();
        Door upperData = (Door) upper.getBlockData();

        lowerData.setFacing(newDoor.getFacing());
        lowerData.setHinge(newDoor.getHinge());
        upperData.setFacing(newDoor.getFacing());
        upperData.setHinge(newDoor.getHinge());
        if (!AccuratePlacementProtocol.isIronOpenable(placed.getType())) {
            lowerData.setOpen(newDoor.isOpen());
            upperData.setOpen(newDoor.isOpen());
        }
        AccuratePlacementProtocol.enforceWaterloggedGuard(lowerData, wasWater);

        lower.setBlockData(lowerData, false);
        upper.setBlockData(upperData, false);
    }

    private ProtocolMode resolveEffectiveProtocol(Player player, int protocolValue, Material mat) {
        ProtocolMode override = playerModeOverrides.get(player.getUniqueId());
        if (override != null && override != ProtocolMode.AUTO) {
            return override;
        }
        if (configDefaultMode != ProtocolMode.AUTO) {
            return configDefaultMode;
        }
        // Litematica V2 不編碼半磚，因此半磚若收到編碼封包必為 V3
        if (mat.createBlockData() instanceof org.bukkit.block.data.type.Slab) {
            return ProtocolMode.V3;
        }
        // 若偵測到中繼器 V2 高位特徵，自動切 V2
        if (AccuratePlacementProtocol.resolvePacketProtocol(ProtocolMode.AUTO, protocolValue, mat) == ProtocolMode.V2) {
            return ProtocolMode.V2;
        }
        // AUTO 模式一律以本插件主動協商的 carpet:hello（V2）為準：
        // 即使伺服器裝有其他 Servux 插件並送出 servux:litematics，若該插件協定版本未被新版 Litematica 接受，
        // 客戶端 Auto 仍會依 carpet:hello 送出 V2（若誤切 V3 會把 V2 的 bit5 half=top 解成 open=true）。
        // 如需使用 V3，可由玩家執行 /sfbridge abp mode v3 或在 survival.yml 設定 default-protocol: v3。
        return ProtocolMode.V2;
    }

    private static boolean isBlockDataSupported(Block block, BlockData data) {
        try {
            return data.isSupported(block);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private boolean canBuildAt(Player player, Block block) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(block.getLocation());
        if (claim == null) {
            return true;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD);
    }

    private boolean isSlimefunProtected(Block block, @Nullable org.bukkit.inventory.ItemStack itemInHand) {
        if (!slimefunPresent) return false;
        try {
            if (BlockStorage.hasBlockInfo(block)) {
                return true;
            }
            if (itemInHand != null && SlimefunItem.getByItem(itemInHand) != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void notifyDebugIfEnabled(
            Player player,
            ProtocolMode mode,
            int protocolValue,
            BlockData result,
            boolean applied
    ) {
        if (!debugPlayers.contains(player.getUniqueId())) return;
        String stateStr = result.getAsString(true);
        int bracket = stateStr.indexOf('[');
        String props = bracket >= 0 ? stateStr.substring(bracket) : "(無額外屬性)";
        String badge = applied ? "&a已套用" : "&7無變動";
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&b[精準放置] &e" + mode.name()
                        + " &8| &7raw=&f0x" + Integer.toHexString(protocolValue).toUpperCase(Locale.ROOT)
                        + " &8| " + badge + " &f" + props));
    }

    // ==================== /sfbridge abp 指令處理 ====================

    public void handleCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&b[精準放置] &f模組=" + (enabled ? "&a啟用" : "&c停用")
                            + " &8| &7Netty=" + (bridge.isNettyReady() ? "&a就緒" : "&c未就緒")
                            + " &8| &7V3=" + (bridge.isV3StateReady() ? "&a就緒" : "&e降級V2")
                            + " &8| &7Servux=" + (servuxPluginPresent ? "&a已偵測(Auto→V3)" : "&7未偵測(Auto→V2)")));
            return;
        }

        if (args.length < 2 || args[1].equalsIgnoreCase("status")) {
            detectInstalledCompanionPlugins();
            ProtocolMode override = playerModeOverrides.getOrDefault(player.getUniqueId(), ProtocolMode.AUTO);
            String effective = (override != ProtocolMode.AUTO)
                    ? override.name()
                    : (configDefaultMode != ProtocolMode.AUTO
                            ? configDefaultMode.name() + " (設定檔指定)"
                            : "V2 (Carpet 握手)");
            boolean dbg = debugPlayers.contains(player.getUniqueId());
            boolean injected = bridge.isInjected(player);
            boolean helloSent = carpetHelloSentPlayers.contains(player.getUniqueId());
            int packetCount = encodedPacketCounts.getOrDefault(player.getUniqueId(), new AtomicInteger()).get();
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[精準放置狀態] &f模組=" + (enabled ? "&a啟用" : "&c停用")
                            + " &8| &7Netty=" + (injected ? "&a已掛載" : (bridge.isNettyReady() ? "&e未掛載" : "&c失敗"))
                            + " &8| &7Hello=" + (helloSent ? "&a已送出" : "&e未送出")
                            + " &8| &7模式=&e" + override.name() + " &7(實際: &f" + effective + "&7)"
                            + " &8| &7已攔截=&f" + packetCount
                            + " &8| &7除錯=" + (dbg ? "&a開" : "&7關")));
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&7用法：&f/sfbridge abp debug &7(即時除錯) &8| &f/sfbridge abp mode <auto|v3|v2> &8| &f/sfbridge abp hello &7(重送握手)"));
            return;
        }

        if (args[1].equalsIgnoreCase("hello")) {
            if (enabled && bridge.isNettyReady() && !bridge.isInjected(player)) {
                bridge.inject(player, this::onEncodedPacketReceived, this::onServuxOutboundPacket);
            }
            sendCarpetHello(player);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[精準放置] &f已重新傳送 &ecarpet:hello &f握手封包（Litematica Auto 將切換為 V2 精準放置）。"));
            return;
        }

        if (args[1].equalsIgnoreCase("debug")) {
            UUID uuid = player.getUniqueId();
            boolean nowOn;
            if (debugPlayers.contains(uuid)) {
                debugPlayers.remove(uuid);
                nowOn = false;
            } else {
                debugPlayers.add(uuid);
                nowOn = true;
            }
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[精準放置] &fActionBar 除錯提示已" + (nowOn ? "&a開啟" : "&7關閉")
                            + "&f（使用 Litematica Easy Place 放方塊即可即時查看協定與狀態）。"));
            return;
        }

        if (args[1].equalsIgnoreCase("mode") && args.length >= 3) {
            ProtocolMode next = ProtocolMode.parse(args[2]);
            if (next == null) {
                player.sendMessage(BaseMenu.colorizeItemText("&c無效的模式！請輸入 &eauto&c、&ev3 &c或 &ev2&c。"));
                return;
            }
            if (next == ProtocolMode.AUTO) {
                playerModeOverrides.remove(player.getUniqueId());
            } else {
                playerModeOverrides.put(player.getUniqueId(), next);
            }
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&b[精準放置] &f已切換你的解碼模式為：&e" + next.name()));
            return;
        }

        player.sendMessage(BaseMenu.colorizeItemText(
                "&7用法：&f/sfbridge abp status &8| &f/sfbridge abp debug &8| &f/sfbridge abp mode <auto|v3|v2>"));
    }
}
