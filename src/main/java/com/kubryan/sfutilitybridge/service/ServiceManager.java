package com.kubryan.sfutilitybridge.service;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.provider.noop.NoOpBackService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpHomeService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpPlayerInfoService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpRtpService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpTeleportService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpWarpService;

import java.util.Locale;

public class ServiceManager {

    private final SFUtilityBridge plugin;

    private HomeService homeService;
    private TeleportService teleportService;
    private WarpService warpService;
    private BackService backService;
    private RtpService rtpService;
    private PlayerInfoService playerInfoService;

    public ServiceManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.homeService = resolveHomeService(readProvider("home"));
        this.teleportService = resolveTeleportService(readProvider("teleport"));
        this.warpService = resolveWarpService(readProvider("warp"));
        this.backService = resolveBackService(readProvider("back"));
        this.rtpService = resolveRtpService(readProvider("rtp"));
        this.playerInfoService = resolvePlayerInfoService(readProvider("player-info"));
    }

    private String readProvider(String serviceKey) {
        String raw = plugin.getConfig().getString("services." + serviceKey + ".provider", "disabled");
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private void warnUnimplementedProvider(String serviceKey, String provider) {
        if (!provider.equals("disabled") && !provider.equals("noop")) {
            plugin.getLogger().info(
                    "服務 [" + serviceKey + "] 設定的後端 '" + provider + "' 尚未於目前階段實作，將以停用模式運作。"
            );
        }
    }

    private HomeService resolveHomeService(String provider) {
        warnUnimplementedProvider("home", provider);
        return new NoOpHomeService();
    }

    private TeleportService resolveTeleportService(String provider) {
        warnUnimplementedProvider("teleport", provider);
        return new NoOpTeleportService();
    }

    private WarpService resolveWarpService(String provider) {
        warnUnimplementedProvider("warp", provider);
        return new NoOpWarpService();
    }

    private BackService resolveBackService(String provider) {
        warnUnimplementedProvider("back", provider);
        return new NoOpBackService();
    }

    private RtpService resolveRtpService(String provider) {
        warnUnimplementedProvider("rtp", provider);
        return new NoOpRtpService();
    }

    private PlayerInfoService resolvePlayerInfoService(String provider) {
        warnUnimplementedProvider("player-info", provider);
        return new NoOpPlayerInfoService();
    }

    public HomeService getHomeService() {
        return homeService;
    }

    public TeleportService getTeleportService() {
        return teleportService;
    }

    public WarpService getWarpService() {
        return warpService;
    }

    public BackService getBackService() {
        return backService;
    }

    public RtpService getRtpService() {
        return rtpService;
    }

    public PlayerInfoService getPlayerInfoService() {
        return playerInfoService;
    }
}