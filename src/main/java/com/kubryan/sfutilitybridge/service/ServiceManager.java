package com.kubryan.sfutilitybridge.service;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsBackService;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsHomeService;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsRtpService;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsTeleportService;
import com.kubryan.sfutilitybridge.provider.essentials.EssentialsWarpService;
import com.kubryan.sfutilitybridge.provider.luckperms.LuckPermsPlayerInfoService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpBackService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpHomeService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpPlayerInfoService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpRtpService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpTeleportService;
import com.kubryan.sfutilitybridge.provider.noop.NoOpWarpService;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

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
        this.homeService = resolveEssentialsBackedService(
                "home", readProvider("home"),
                ess -> new EssentialsHomeService(plugin, ess),
                NoOpHomeService::new
        );
        this.teleportService = resolveEssentialsBackedService(
                "teleport", readProvider("teleport"),
                ess -> new EssentialsTeleportService(plugin, ess),
                NoOpTeleportService::new
        );
        this.warpService = resolveEssentialsBackedService(
                "warp", readProvider("warp"),
                ess -> new EssentialsWarpService(plugin, ess),
                NoOpWarpService::new
        );
        this.backService = resolveEssentialsBackedService(
                "back", readProvider("back"),
                ess -> new EssentialsBackService(plugin, ess),
                NoOpBackService::new
        );
        this.rtpService = resolveEssentialsBackedService(
                "rtp", readProvider("rtp"),
                ess -> new EssentialsRtpService(plugin, ess),
                NoOpRtpService::new
        );
        this.playerInfoService = resolvePlayerInfoService(readProvider("player-info"));
    }

    private String readProvider(String serviceKey) {
        String raw = plugin.getConfig().getString("services." + serviceKey + ".provider", "disabled");
        if (raw == null || raw.isBlank()) {
            return "disabled";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private <T> T resolveEssentialsBackedService(
            String serviceKey,
            String provider,
            Function<Plugin, T> essentialsFactory,
            Supplier<T> noopFactory
    ) {
        return switch (provider) {
            case "disabled", "noop" -> noopFactory.get();
            case "essentials", "essentialsx", "auto" -> {
                Plugin essPlugin = getEnabledPlugin("Essentials");
                if (essPlugin == null) {
                    if (!provider.equals("auto")) {
                        plugin.getLogger().warning(
                                "服務 [" + serviceKey + "] 指定使用 EssentialsX，但伺服器未啟用 Essentials，將降級為停用模式。"
                        );
                    }
                    yield noopFactory.get();
                }
                try {
                    T service = essentialsFactory.apply(essPlugin);
                    plugin.getLogger().info("服務 [" + serviceKey + "] 已掛載後端：EssentialsX");
                    yield service;
                } catch (LinkageError | RuntimeException e) {
                    plugin.getLogger().warning(
                            "服務 [" + serviceKey + "] 掛載 EssentialsX 失敗（" + e.getClass().getSimpleName() + ": " + e.getMessage() + "），已降級為停用模式。"
                    );
                    yield noopFactory.get();
                }
            }
            default -> {
                plugin.getLogger().warning(
                        "服務 [" + serviceKey + "] 設定了不支援的後端 '" + provider + "'，將以停用模式運作。"
                );
                yield noopFactory.get();
            }
        };
    }

    private PlayerInfoService resolvePlayerInfoService(String provider) {
        return switch (provider) {
            case "disabled", "noop" -> new NoOpPlayerInfoService();
            case "luckperms", "auto" -> {
                Plugin lpPlugin = getEnabledPlugin("LuckPerms");
                if (lpPlugin == null) {
                    if (!provider.equals("auto")) {
                        plugin.getLogger().warning(
                                "服務 [player-info] 指定使用 LuckPerms，但伺服器未啟用 LuckPerms，將降級為停用模式。"
                        );
                    }
                    yield new NoOpPlayerInfoService();
                }
                try {
                    PlayerInfoService service = new LuckPermsPlayerInfoService(plugin);
                    plugin.getLogger().info("服務 [player-info] 已掛載後端：LuckPerms");
                    yield service;
                } catch (LinkageError | RuntimeException e) {
                    plugin.getLogger().warning(
                            "服務 [player-info] 掛載 LuckPerms 失敗（" + e.getClass().getSimpleName() + ": " + e.getMessage() + "），已降級為停用模式。"
                    );
                    yield new NoOpPlayerInfoService();
                }
            }
            default -> {
                plugin.getLogger().warning(
                        "服務 [player-info] 設定了不支援的後端 '" + provider + "'，將以停用模式運作。"
                );
                yield new NoOpPlayerInfoService();
            }
        };
    }

    private Plugin getEnabledPlugin(String name) {
        Plugin target = Bukkit.getPluginManager().getPlugin(name);
        return (target != null && target.isEnabled()) ? target : null;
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