package com.kubryan.sfutilitybridge.input;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.regex.Pattern;

public final class InputValidator {

    // 1~16 字元，支援中英文、數字、底線與連字號
    private static final Pattern SAFE_IDENTIFIER =
            Pattern.compile("^[a-zA-Z0-9_\\-\\u4e00-\\u9fa5]{1,16}$");

    private InputValidator() {}

    public static boolean isValidIdentifier(String input) {
        return input != null && SAFE_IDENTIFIER.matcher(input).matches();
    }

    public static boolean isValidHomeName(String input) {
        return isValidIdentifier(input);
    }

    public static boolean isValidPlayerName(String input) {
        if (input == null || input.isBlank()) {
            return false;
        }
        String clean = input.trim();
        if (clean.length() < 2 || clean.length() > 24) {
            return false;
        }
        // 基本安全過濾，防止指令注入與控制字元
        if (clean.indexOf('/') >= 0 || clean.indexOf('§') >= 0
                || clean.indexOf('\n') >= 0 || clean.indexOf('\r') >= 0) {
            return false;
        }

        // 1. 直接比對線上可見玩家（含精確名稱）
        if (Bukkit.getPlayerExact(clean) != null) {
            return true;
        }

        // 2. 透過 Floodgate / Geyser API 與實際設定前綴比對線上基岩版玩家
        String prefix = resolveBedrockPrefix();
        String strippedInput = (!prefix.isEmpty() && clean.startsWith(prefix))
                ? clean.substring(prefix.length()).trim()
                : clean;

        for (Player online : Bukkit.getOnlinePlayers()) {
            String onlineName = online.getName();
            if (onlineName.equalsIgnoreCase(clean)) {
                return true;
            }
            if (!isBedrockPlayer(online.getUniqueId())) {
                continue;
            }
            if (!prefix.isEmpty() && onlineName.startsWith(prefix)
                    && onlineName.substring(prefix.length()).equalsIgnoreCase(strippedInput)) {
                return true;
            }
            String fgName = getFloodgateUsername(online.getUniqueId());
            if (fgName != null && (fgName.equalsIgnoreCase(clean) || fgName.equalsIgnoreCase(strippedInput))) {
                return true;
            }
            String geyserName = getGeyserUsername(online.getUniqueId());
            if (geyserName != null && (geyserName.equalsIgnoreCase(clean) || geyserName.equalsIgnoreCase(strippedInput))) {
                return true;
            }
        }

        // 3. 目標離線時的格式驗證：依據 Floodgate / Geyser 實際設定的前綴判斷，不再猜測
        if (!prefix.isEmpty() && clean.startsWith(prefix)) {
            String body = clean.substring(prefix.length());
            return body.matches("^[a-zA-Z0-9_ ]{1,16}$");
        }
        return clean.matches("^[a-zA-Z0-9_]{3,16}$");
    }

    private static String resolveBedrockPrefix() {
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        if (floodgate != null && floodgate.isEnabled()) {
            String cfgPrefix = floodgate.getConfig().getString("username-prefix");
            if (cfgPrefix != null) {
                return cfgPrefix;
            }
        }
        Plugin geyser = Bukkit.getPluginManager().getPlugin("Geyser-Spigot");
        if (geyser == null) {
            geyser = Bukkit.getPluginManager().getPlugin("Geyser-Paper");
        }
        if (geyser != null && geyser.isEnabled()) {
            String cfgPrefix = geyser.getConfig().getString("bedrock.username-prefix");
            if (cfgPrefix != null) {
                return cfgPrefix;
            }
        }
        return "";
    }

    public static boolean isBedrockPlayer(Player player) {
        return player != null && isBedrockPlayer(player.getUniqueId());
    }

    public static boolean isBedrockPlayer(UUID uuid) {
        return uuid != null && (checkFloodgateIsBedrock(uuid) || getGeyserUsername(uuid) != null);
    }

    private static boolean checkFloodgateIsBedrock(UUID uuid) {
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            if (api == null) {
                return false;
            }
            Method method = apiClass.getMethod("isFloodgatePlayer", UUID.class);
            return Boolean.TRUE.equals(method.invoke(api, uuid));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String getFloodgateUsername(UUID uuid) {
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object api = apiClass.getMethod("getInstance").invoke(null);
            if (api == null) {
                return null;
            }
            Object fgPlayer = apiClass.getMethod("getPlayer", UUID.class).invoke(api, uuid);
            if (fgPlayer == null) {
                return null;
            }
            Object username = fgPlayer.getClass().getMethod("getUsername").invoke(fgPlayer);
            return username != null ? username.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 零網路阻塞解析玩家名稱：先查線上玩家，再查 Paper 本地離線快取（{@code getOfflinePlayerIfCached}），
     * 徹底避免輸入未知或拼錯玩家名時在主執行緒同步呼叫 Mojang HTTP API 導致卡服。
     */
    public static org.bukkit.OfflinePlayer resolveCachedOfflinePlayer(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String trimmed = rawName.trim();
        Player online = org.bukkit.Bukkit.getPlayerExact(trimmed);
        if (online != null) {
            return online;
        }
        return org.bukkit.Bukkit.getOfflinePlayerIfCached(trimmed);
    }

    private static String getGeyserUsername(UUID uuid) {
        try {
            Class<?> apiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Object api = apiClass.getMethod("api").invoke(null);
            if (api == null) {
                return null;
            }
            Object connection = apiClass.getMethod("connectionByUuid", UUID.class).invoke(api, uuid);
            if (connection == null) {
                return null;
            }
            Object username = connection.getClass().getMethod("bedrockUsername").invoke(connection);
            return username != null ? username.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isValidWarpName(String input) {
        return isValidIdentifier(input);
    }
}