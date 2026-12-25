package com.kubryan.sfutilitybridge.squad;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 統一小隊系統核心資料模型（純 Java，便於 JUnit 5 單元測試）。
 */
public final class SquadModels {

    public static final String GRANT_VIEW = "VIEW";
    public static final String GRANT_TRUST = "TRUST";
    public static final String GRANT_COOP = "COOP";

    public static final List<String> ALLOWED_COLORS = List.of(
            "AQUA", "GREEN", "GOLD", "YELLOW", "LIGHT_PURPLE", "BLUE", "RED", "WHITE"
    );

    private SquadModels() {
    }

    public record Squad(
            UUID squadId,
            String name,
            UUID ownerUuid,
            @Nullable String tag,
            String color,
            long createdAt,
            long updatedAt
    ) {
        public Squad {
            Objects.requireNonNull(squadId, "squadId");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(ownerUuid, "ownerUuid");
            tag = normalizeOptionalTag(tag);
            color = normalizeColor(color);
        }

        public String colorCode() {
            return toColorCode(color);
        }

        public String displayTagPrefix() {
            String base = (tag != null && !tag.isBlank()) ? tag : name;
            return "&8[" + colorCode() + base + "&8]&r ";
        }
    }

    public record SquadMember(
            UUID squadId,
            UUID playerUuid,
            SquadRole role,
            boolean notifyEnabled,
            long joinedAt
    ) {
        public SquadMember {
            Objects.requireNonNull(squadId, "squadId");
            Objects.requireNonNull(playerUuid, "playerUuid");
            Objects.requireNonNull(role, "role");
        }
    }

    public record SquadInvite(
            UUID inviteId,
            UUID squadId,
            UUID inviterUuid,
            UUID targetUuid,
            long createdAt,
            long expiresAt
    ) {
        public SquadInvite {
            Objects.requireNonNull(inviteId, "inviteId");
            Objects.requireNonNull(squadId, "squadId");
            Objects.requireNonNull(inviterUuid, "inviterUuid");
            Objects.requireNonNull(targetUuid, "targetUuid");
        }

        public boolean isExpired(long nowMs) {
            return nowMs > expiresAt;
        }
    }

    public record SquadLink(
            UUID squadId,
            SquadLinkModule moduleType,
            String resourceId,
            String grantLevel,
            UUID linkedBy,
            long createdAt
    ) {
        public SquadLink {
            Objects.requireNonNull(squadId, "squadId");
            Objects.requireNonNull(moduleType, "moduleType");
            Objects.requireNonNull(resourceId, "resourceId");
            Objects.requireNonNull(grantLevel, "grantLevel");
            Objects.requireNonNull(linkedBy, "linkedBy");
        }
    }

    public record WaypointLinkKey(UUID ownerUuid, String waypointId) {
    }

    public static String waypointResourceId(UUID ownerUuid, String waypointId) {
        Objects.requireNonNull(ownerUuid, "ownerUuid");
        Objects.requireNonNull(waypointId, "waypointId");
        return ownerUuid + ":" + waypointId;
    }

    @Nullable
    public static WaypointLinkKey parseWaypointResourceId(@Nullable String resourceId) {
        if (resourceId == null || resourceId.isBlank()) {
            return null;
        }
        int sep = resourceId.indexOf(':');
        if (sep <= 0 || sep >= resourceId.length() - 1) {
            return null;
        }
        try {
            UUID owner = UUID.fromString(resourceId.substring(0, sep));
            String wpId = resourceId.substring(sep + 1);
            return new WaypointLinkKey(owner, wpId);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static String normalizeColor(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "AQUA";
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        return Set.copyOf(ALLOWED_COLORS).contains(upper) ? upper : "AQUA";
    }

    public static String toColorCode(@Nullable String colorName) {
        return switch (normalizeColor(colorName)) {
            case "GREEN" -> "&a";
            case "GOLD" -> "&6";
            case "YELLOW" -> "&e";
            case "LIGHT_PURPLE" -> "&d";
            case "BLUE" -> "&9";
            case "RED" -> "&c";
            case "WHITE" -> "&f";
            default -> "&b";
        };
    }

    public static String colorDisplayName(@Nullable String colorName) {
        return switch (normalizeColor(colorName)) {
            case "GREEN" -> "亮綠";
            case "GOLD" -> "金黃";
            case "YELLOW" -> "黃色";
            case "LIGHT_PURPLE" -> "粉紫";
            case "BLUE" -> "湛藍";
            case "RED" -> "鮮紅";
            case "WHITE" -> "純白";
            default -> "水藍";
        };
    }

    @Nullable
    public static String normalizeOptionalTag(@Nullable String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static String validateName(@Nullable String rawName, int minLen, int maxLen) {
        if (rawName == null) {
            return "請輸入小隊名稱。";
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            return "小隊名稱不能為空。";
        }
        int len = trimmed.codePointCount(0, trimmed.length());
        if (len < minLen || len > maxLen) {
            return "小隊名稱長度需介於 " + minLen + "～" + maxLen + " 字之間。";
        }
        if (trimmed.indexOf('§') >= 0 || trimmed.indexOf('&') >= 0 || trimmed.indexOf('\n') >= 0) {
            return "小隊名稱不可包含色碼或換行字元。";
        }
        return null;
    }

    public static String validateTag(@Nullable String rawTag, int maxLen) {
        if (rawTag == null || rawTag.isBlank()) {
            return null;
        }
        String trimmed = rawTag.trim();
        int len = trimmed.codePointCount(0, trimmed.length());
        if (len > maxLen) {
            return "小隊標籤長度不可超過 " + maxLen + " 字。";
        }
        if (trimmed.indexOf('§') >= 0 || trimmed.indexOf('&') >= 0 || trimmed.indexOf(' ') >= 0) {
            return "小隊標籤不可包含空白或色碼。";
        }
        return null;
    }
}
