package com.kubryan.sfutilitybridge.land;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * 領地 Flag 權限判定服務，支援未來子領地父層繼承。
 */
public final class FlagResolver {

    public static final String ADMIN_BYPASS_PERMISSION = "sfutilitybridge.land.admin";

    private final Function<LandFlag, Boolean> defaultFlagLookup;
    private final Function<UUID, @Nullable Claim> claimLookup;
    private volatile BiFunction<UUID, UUID, @Nullable String> squadGrantLookup = (claimId, playerUuid) -> null;

    public FlagResolver(LandSettings settings, Function<UUID, @Nullable Claim> claimLookup) {
        this(Objects.requireNonNull(settings, "settings")::getDefaultFlag, claimLookup);
    }

    FlagResolver(Function<LandFlag, Boolean> defaultFlagLookup, Function<UUID, @Nullable Claim> claimLookup) {
        this.defaultFlagLookup = Objects.requireNonNull(defaultFlagLookup, "defaultFlagLookup");
        this.claimLookup = Objects.requireNonNull(claimLookup, "claimLookup");
    }

    public void setSquadGrantLookup(@Nullable BiFunction<UUID, UUID, @Nullable String> squadGrantLookup) {
        this.squadGrantLookup = (squadGrantLookup != null)
                ? squadGrantLookup
                : (claimId, playerUuid) -> null;
    }

    /**
     * 判定指定玩家在領地內是否允許執行某個 Flag 行為。
     */
    public boolean isAllowed(@Nullable Player player, @Nullable Claim claim, LandFlag flag) {
        Objects.requireNonNull(flag, "flag");
        if (claim == null) {
            return true;
        }
        if (player != null) {
            if (isAdminBypass(player)) {
                return true;
            }
            if (claim.owner().equals(player.getUniqueId())) {
                return true;
            }
            return resolveForPlayerUuid(player.getUniqueId(), claim, flag);
        }
        return resolveEnvironmentFlag(claim, flag);
    }

    /**
     * 判定指定離線／線上玩家在領地內是否允許執行某個 Flag 行為（供 Slimefun ProtectionModule 使用）。
     */
    public boolean isAllowed(@Nullable OfflinePlayer offlinePlayer, @Nullable Claim claim, LandFlag flag) {
        Objects.requireNonNull(flag, "flag");
        if (claim == null) {
            return true;
        }
        if (offlinePlayer instanceof Player online) {
            return isAllowed(online, claim, flag);
        }
        if (offlinePlayer != null && offlinePlayer.getUniqueId() != null) {
            if (offlinePlayer.isOp()) {
                return true;
            }
            if (claim.owner().equals(offlinePlayer.getUniqueId())) {
                return true;
            }
            return resolveForPlayerUuid(offlinePlayer.getUniqueId(), claim, flag);
        }
        return resolveEnvironmentFlag(claim, flag);
    }

    /**
     * 判定非玩家環境事件（爆炸、火焰、怪物生成等）在領地內是否允許。
     */
    public boolean resolveEnvironmentFlag(@Nullable Claim claim, LandFlag flag) {
        Objects.requireNonNull(flag, "flag");
        if (claim == null) {
            return true;
        }
        Claim cursor = claim;
        int guard = 0;
        while (cursor != null && guard++ < 8) {
            FlagState state = cursor.getClaimFlag(flag);
            if (state == FlagState.ALLOW) {
                return true;
            }
            if (state == FlagState.DENY) {
                return false;
            }
            cursor = (cursor.parentClaimId() != null) ? claimLookup.apply(cursor.parentClaimId()) : null;
        }
        return Boolean.TRUE.equals(defaultFlagLookup.apply(flag));
    }

    /**
     * 判定玩家是否可管理該領地（修改 Flags、改名等）：擁有者、管理員繞過、或持有 ADMIN Flag。
     */
    public boolean canManageClaim(Player player, Claim claim) {
        if (player == null || claim == null) {
            return false;
        }
        if (isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        return resolveForPlayerUuid(player.getUniqueId(), claim, LandFlag.ADMIN);
    }

    /**
     * 判定玩家是否可使用個人額度協助擴充該領地：擁有者、管理員繞過、或持有 EXPAND / ADMIN Flag。
     */
    public boolean canExpandClaim(Player player, Claim claim) {
        if (player == null || claim == null) {
            return false;
        }
        if (isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        return resolveForPlayerUuid(uuid, claim, LandFlag.EXPAND)
                || resolveForPlayerUuid(uuid, claim, LandFlag.ADMIN);
    }

    public boolean isAdminBypass(@Nullable Player player) {
        return player != null && (player.isOp() || player.hasPermission(ADMIN_BYPASS_PERMISSION));
    }

    /**
     * 檢查指定玩家是否透過統一小隊對此領地擁有共居／信任授權。
     */
    public boolean hasSquadGrant(@Nullable Claim claim, @Nullable UUID playerUuid) {
        if (claim == null || playerUuid == null) {
            return false;
        }
        Claim cursor = claim;
        int guard = 0;
        while (cursor != null && guard++ < 8) {
            String rawLevel = squadGrantLookup.apply(cursor.id(), playerUuid);
            if (com.kubryan.sfutilitybridge.squad.SquadLandGrantLevel.fromString(rawLevel) != null) {
                return true;
            }
            cursor = (cursor.parentClaimId() != null) ? claimLookup.apply(cursor.parentClaimId()) : null;
        }
        return false;
    }

    private boolean resolveForPlayerUuid(UUID playerUuid, Claim claim, LandFlag flag) {
        // 1. 先沿領地繼承鏈檢查指定玩家 Flag
        Claim cursor = claim;
        int guard = 0;
        while (cursor != null && guard++ < 8) {
            FlagState playerState = cursor.getPlayerFlag(playerUuid, flag);
            if (playerState == FlagState.ALLOW) {
                return true;
            }
            if (playerState == FlagState.DENY) {
                return false;
            }
            cursor = (cursor.parentClaimId() != null) ? claimLookup.apply(cursor.parentClaimId()) : null;
        }

        // 2. 若個人名單未顯式設定，檢查統一小隊授權等級（TRUST / COOP）
        Claim squadCursor = claim;
        int squadGuard = 0;
        while (squadCursor != null && squadGuard++ < 8) {
            String rawLevel = squadGrantLookup.apply(squadCursor.id(), playerUuid);
            com.kubryan.sfutilitybridge.squad.SquadLandGrantLevel level =
                    com.kubryan.sfutilitybridge.squad.SquadLandGrantLevel.fromString(rawLevel);
            if (level != null && level.grants(flag)) {
                return true;
            }
            squadCursor = (squadCursor.parentClaimId() != null) ? claimLookup.apply(squadCursor.parentClaimId()) : null;
        }

        // 3. 再沿領地繼承鏈檢查整個領地 Flag 與預設值
        return resolveEnvironmentFlag(claim, flag);
    }
}