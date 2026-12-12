package com.kubryan.sfutilitybridge.bedrock;

import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 統一解析玩家網路延遲（ms）：
 * <ul>
 *     <li>針對透過 Geyser-Spigot 連線的基岩版玩家，優先透過反射呼叫
 *         {@code GeyserApi.api().connectionByUuid(uuid).ping()} 取得真實 RakNet RTT 延遲
 *         （避免 Bukkit 原生 {@link Player#getPing()} 永遠回傳 0ms）。</li>
 *     <li>若為 Java 版玩家、未安裝 Geyser 或 Geyser 尚未取得有效 ping，則回退至 {@link Player#getPing()}。</li>
 * </ul>
 */
public final class PlayerPingResolver {

    private static volatile boolean initialized = false;
    private static volatile boolean geyserAvailable = false;
    private static Method geyserApiMethod;
    private static Method connectionByUuidMethod;
    private static Method connectionPingMethod;

    private PlayerPingResolver() {
    }

    public static int getPing(Player player) {
        if (player == null) {
            return 0;
        }
        int geyserPing = tryGetGeyserPing(player.getUniqueId());
        if (geyserPing > 0) {
            return geyserPing;
        }
        return Math.max(0, player.getPing());
    }

    private static int tryGetGeyserPing(UUID uuid) {
        if (uuid == null) {
            return -1;
        }
        ensureInitialized();
        if (!geyserAvailable) {
            return -1;
        }
        try {
            Object api = geyserApiMethod.invoke(null);
            if (api == null) {
                return -1;
            }
            Object connection = connectionByUuidMethod.invoke(api, uuid);
            if (connection == null) {
                return -1;
            }
            Object result = connectionPingMethod.invoke(connection);
            if (result instanceof Number num) {
                return num.intValue();
            }
        } catch (Throwable ignored) {
            // Geyser 尚未就緒或 API 簽章不相容時靜默回退
        }
        return -1;
    }

    private static void ensureInitialized() {
        if (initialized) {
            return;
        }
        synchronized (PlayerPingResolver.class) {
            if (initialized) {
                return;
            }
            try {
                Class<?> geyserApiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
                Class<?> geyserConnClass = Class.forName("org.geysermc.geyser.api.connection.GeyserConnection");
                geyserApiMethod = geyserApiClass.getMethod("api");
                connectionByUuidMethod = geyserApiClass.getMethod("connectionByUuid", UUID.class);
                connectionPingMethod = geyserConnClass.getMethod("ping");
                geyserAvailable = true;
            } catch (Throwable ignored) {
                geyserAvailable = false;
            } finally {
                initialized = true;
            }
        }
    }
}
