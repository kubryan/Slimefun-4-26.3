package com.kubryan.sfutilitybridge.jei;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * 純伺服器端 JEI 協議橋接模組（支援 Fabric / NeoForge JEI 26.x 與 1.21.x，玩家免裝額外伴侶模組）：
 * <ul>
 *     <li>註冊 JEI 原生 Plugin Channel（含 {@code jei:delete_player_item} 握手頻道），讓客戶端 JEI 自動識別本服支援。</li>
 *     <li>處理原版工作台、熔爐、釀造台、鍛造台等容器的 {@code +} 號配方一鍵轉移（含 Shift 最大組數與結果回傳）。</li>
 *     <li>預設關閉作弊模式（僅限開啟設定且具 OP／{@code sfutilitybridge.jei.cheat} 權限者），未授權一律安全拒絕。</li>
 * </ul>
 */
public final class JeiBridgeModule implements BridgeModule, PluginMessageListener {

    public static final String CHEAT_PERMISSION = "sfutilitybridge.jei.cheat";

    private static final List<String> INCOMING_CHANNELS = List.of(
            JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_WITH_RESULT,
            JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_COUNTED_WITH_RESULT,
            JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_LEGACY,
            JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_COUNTED_LEGACY,
            JeiProtocolCodec.CHANNEL_REQUEST_CHEAT_PERMISSION,
            JeiProtocolCodec.CHANNEL_DELETE_PLAYER_ITEM
    );

    private static final List<String> OUTGOING_CHANNELS = List.of(
            JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_RESULT,
            JeiProtocolCodec.CHANNEL_CHEAT_PERMISSION
    );

    private final SFUtilityBridge plugin;
    private final JeiRecipeTransferExecutor executor;
    private volatile boolean enabled = true;
    private volatile boolean allowCheatMode = false;
    private volatile boolean allowCheatForCreative = false;
    private volatile boolean debug = false;
    private boolean channelsRegistered = false;

    public JeiBridgeModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.executor = new JeiRecipeTransferExecutor(plugin);
        loadConfig();
    }

    @Override
    public String id() {
        return "jei-bridge";
    }

    @Override
    public String displayName() {
        return "JEI 協議橋接";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isAllowCheatMode() {
        return allowCheatMode;
    }

    public void start() {
        loadConfig();
        if (enabled) {
            registerChannels();
        }
    }

    @Override
    public void reload() {
        loadConfig();
        if (enabled) {
            registerChannels();
        } else {
            unregisterChannels();
        }
    }

    public void shutdown() {
        unregisterChannels();
    }

    private void loadConfig() {
        this.enabled = plugin.getConfig().getBoolean("jei-bridge.enabled", true);
        this.allowCheatMode = plugin.getConfig().getBoolean("jei-bridge.allow-cheat-mode", false);
        this.allowCheatForCreative = plugin.getConfig().getBoolean("jei-bridge.allow-cheat-for-creative", false);
        this.debug = plugin.getConfig().getBoolean("jei-bridge.debug", false);
    }

    private void registerChannels() {
        if (channelsRegistered || !plugin.isEnabled()) {
            return;
        }
        Messenger messenger = Bukkit.getMessenger();
        for (String ch : INCOMING_CHANNELS) {
            messenger.registerIncomingPluginChannel(plugin, ch, this);
        }
        for (String ch : OUTGOING_CHANNELS) {
            messenger.registerOutgoingPluginChannel(plugin, ch);
        }
        channelsRegistered = true;
        plugin.getLogger().info("[JEI] 已啟用純伺服器端 JEI 協議橋接（支援原版容器 + 號一鍵轉移，作弊模式："
                + (allowCheatMode ? "限授權管理員" : "關閉") + "）。");
    }

    private void unregisterChannels() {
        if (!channelsRegistered) {
            return;
        }
        Messenger messenger = Bukkit.getMessenger();
        for (String ch : INCOMING_CHANNELS) {
            messenger.unregisterIncomingPluginChannel(plugin, ch, this);
        }
        for (String ch : OUTGOING_CHANNELS) {
            messenger.unregisterOutgoingPluginChannel(plugin, ch);
        }
        channelsRegistered = false;
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        if (!enabled || !player.isOnline()) {
            return;
        }
        try {
            switch (channel) {
                case JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_WITH_RESULT ->
                        handleRecipeTransfer(player, message, false, true);
                case JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_COUNTED_WITH_RESULT ->
                        handleRecipeTransfer(player, message, true, true);
                case JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_LEGACY ->
                        handleRecipeTransfer(player, message, false, false);
                case JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_COUNTED_LEGACY ->
                        handleRecipeTransfer(player, message, true, false);
                case JeiProtocolCodec.CHANNEL_REQUEST_CHEAT_PERMISSION ->
                        sendCheatPermission(player, hasCheatPermission(player));
                case JeiProtocolCodec.CHANNEL_DELETE_PLAYER_ITEM ->
                        handleDeletePlayerItem(player);
                default -> {
                    // ignore unknown
                }
            }
        } catch (IllegalArgumentException badPacket) {
            if (debug) {
                plugin.getLogger().log(Level.WARNING,
                        "[JEI] 忽略來自 " + player.getName() + " 的異常封包 (" + channel + "): " + badPacket.getMessage());
            }
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING,
                    "[JEI] 處理來自 " + player.getName() + " 的封包失敗 (" + channel + ")", ex);
        }
    }

    private void handleRecipeTransfer(Player player, byte[] payload, boolean counted, boolean withResult) {
        JeiProtocolCodec.RecipeTransferRequest req = JeiProtocolCodec.decodeRecipeTransfer(payload, counted, withResult);
        boolean success = executor.execute(player, req);
        if (debug) {
            plugin.getLogger().info("[JEI] 配方轉移 " + player.getName()
                    + " container=" + player.getOpenInventory().getType()
                    + " ops=" + req.transferOperations().size()
                    + " max=" + req.maxTransfer()
                    + " success=" + success);
        }
        if (withResult && req.transferId() != null) {
            byte[] reply = JeiProtocolCodec.encodeRecipeTransferResult(req.transferId(), success);
            player.sendPluginMessage(plugin, JeiProtocolCodec.CHANNEL_RECIPE_TRANSFER_RESULT, reply);
        }
    }

    private void handleDeletePlayerItem(Player player) {
        if (!hasCheatPermission(player)) {
            sendCheatPermission(player, false);
            return;
        }
        if (!player.getItemOnCursor().getType().isAir()) {
            player.setItemOnCursor(null);
            player.updateInventory();
        }
    }

    public boolean hasCheatPermission(Player player) {
        return evaluateCheatPermission(
                allowCheatMode,
                allowCheatForCreative,
                player != null && player.isOp(),
                player != null && player.hasPermission(CHEAT_PERMISSION),
                player != null && player.getGameMode() == GameMode.CREATIVE
        );
    }

    /** 純邏輯作弊權限判定（可離線單元測試）。 */
    public static boolean evaluateCheatPermission(
            boolean allowCheatMode,
            boolean allowCheatForCreative,
            boolean isOp,
            boolean hasCheatPermission,
            boolean isCreative
    ) {
        if (!allowCheatMode) {
            return false;
        }
        if (isOp && hasCheatPermission) {
            return true;
        }
        return allowCheatForCreative && isCreative;
    }

    private void sendCheatPermission(Player player, boolean granted) {
        List<String> allowedMethods = new ArrayList<>();
        if (allowCheatMode) {
            allowedMethods.add("jei.chat.error.no.cheat.permission.op");
            if (allowCheatForCreative) {
                allowedMethods.add("jei.chat.error.no.cheat.permission.creative");
            }
        }
        byte[] reply = JeiProtocolCodec.encodeCheatPermission(granted, allowedMethods);
        player.sendPluginMessage(plugin, JeiProtocolCodec.CHANNEL_CHEAT_PERMISSION, reply);
    }
}
