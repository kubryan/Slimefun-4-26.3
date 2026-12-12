package com.kubryan.sfutilitybridge.land;

import java.util.Objects;
import java.util.UUID;

/**
 * 玩家個人的領地相關狀態（有效遊玩時間、原版匯入標記、領地自動編號計數器）。
 */
public final class PlayerLandProfile {

    private final UUID playerUuid;
    private long activePlaytimeSeconds;
    private boolean importedVanillaPlaytime;
    private int nextClaimNumber;

    public PlayerLandProfile(
            UUID playerUuid,
            long activePlaytimeSeconds,
            boolean importedVanillaPlaytime,
            int nextClaimNumber
    ) {
        this.playerUuid = Objects.requireNonNull(playerUuid, "playerUuid");
        this.activePlaytimeSeconds = Math.max(0L, activePlaytimeSeconds);
        this.importedVanillaPlaytime = importedVanillaPlaytime;
        this.nextClaimNumber = Math.max(1, nextClaimNumber);
    }

    public UUID playerUuid() {
        return playerUuid;
    }

    public long activePlaytimeSeconds() {
        return activePlaytimeSeconds;
    }

    public void addActivePlaytimeSeconds(long deltaSeconds) {
        if (deltaSeconds > 0L) {
            this.activePlaytimeSeconds += deltaSeconds;
        }
    }

    public boolean importedVanillaPlaytime() {
        return importedVanillaPlaytime;
    }

    public void markVanillaPlaytimeImported(long initialSeconds) {
        if (!this.importedVanillaPlaytime) {
            this.activePlaytimeSeconds += Math.max(0L, initialSeconds);
            this.importedVanillaPlaytime = true;
        }
    }

    public int nextClaimNumber() {
        return nextClaimNumber;
    }

    public int allocateNextClaimNumber() {
        int allocated = this.nextClaimNumber;
        this.nextClaimNumber++;
        return allocated;
    }

    /**
     * 建立獨立深拷貝快照，供非同步存檔執行緒安全讀取。
     */
    public PlayerLandProfile snapshotCopy() {
        return new PlayerLandProfile(
                this.playerUuid,
                this.activePlaytimeSeconds,
                this.importedVanillaPlaytime,
                this.nextClaimNumber
        );
    }
}