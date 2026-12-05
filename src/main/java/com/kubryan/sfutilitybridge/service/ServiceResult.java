package com.kubryan.sfutilitybridge.service;

import java.util.Map;

public record ServiceResult(Status status, String messageKey, Map<String, String> placeholders) {

    public enum Status {
        SUCCESS,
        FAILURE,
        NOT_ENABLED,
        ON_COOLDOWN,
        NO_PERMISSION
    }

    public static ServiceResult ok(String messageKey) {
        return new ServiceResult(Status.SUCCESS, messageKey, Map.of());
    }

    public static ServiceResult fail(String messageKey, Map<String, String> placeholders) {
        return new ServiceResult(Status.FAILURE, messageKey, placeholders);
    }

    public static ServiceResult notEnabled() {
        return new ServiceResult(Status.NOT_ENABLED, "messages.feature-not-enabled", Map.of());
    }
}