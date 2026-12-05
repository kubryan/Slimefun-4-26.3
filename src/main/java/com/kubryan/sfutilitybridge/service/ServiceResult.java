package com.kubryan.sfutilitybridge.service;

import java.util.Map;

public record ServiceResult(
        Status status,
        String messageKey,
        String defaultMessage,
        Map<String, String> placeholders
) {

    public enum Status {
        SUCCESS,
        FAILURE,
        NOT_ENABLED,
        ON_COOLDOWN,
        NO_PERMISSION
    }

    public static ServiceResult ok(String messageKey, String defaultMessage) {
        return new ServiceResult(Status.SUCCESS, messageKey, defaultMessage, Map.of());
    }

    public static ServiceResult ok(String messageKey, String defaultMessage, Map<String, String> placeholders) {
        return new ServiceResult(Status.SUCCESS, messageKey, defaultMessage, placeholders);
    }

    public static ServiceResult fail(String messageKey, String defaultMessage) {
        return new ServiceResult(Status.FAILURE, messageKey, defaultMessage, Map.of());
    }

    public static ServiceResult fail(String messageKey, String defaultMessage, Map<String, String> placeholders) {
        return new ServiceResult(Status.FAILURE, messageKey, defaultMessage, placeholders);
    }

    public static ServiceResult notEnabled() {
        return new ServiceResult(
                Status.NOT_ENABLED,
                "messages.feature-not-enabled",
                "&e此功能尚未啟用，將於後續階段實作。",
                Map.of()
        );
    }

    public static ServiceResult noPermission() {
        return new ServiceResult(
                Status.NO_PERMISSION,
                "messages.no-permission",
                "&c你沒有使用此功能的權限。",
                Map.of()
        );
    }

    public static ServiceResult onCooldown(long remainingSeconds) {
        return new ServiceResult(
                Status.ON_COOLDOWN,
                "messages.on-cooldown",
                "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                Map.of("%seconds%", String.valueOf(remainingSeconds))
        );
    }
}
