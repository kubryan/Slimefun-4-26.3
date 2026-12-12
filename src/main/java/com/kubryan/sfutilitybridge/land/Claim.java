package com.kubryan.sfutilitybridge.land;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 單一領地資料模型（全高度柱體，只保存 X/Z 平面範圍與預留 parentClaimId）。
 */
public final class Claim {

    private final UUID id;
    private final UUID owner;
    private String name;
    private final String worldName;
    private final @Nullable UUID worldUuid;
    private int minX;
    private int maxX;
    private int minZ;
    private int maxZ;
    private final @Nullable UUID parentClaimId;
    private final long createdAt;
    private long updatedAt;

    private final EnumMap<LandFlag, FlagState> claimFlags = new EnumMap<>(LandFlag.class);
    private final Map<UUID, EnumMap<LandFlag, FlagState>> playerFlags = new HashMap<>();
    /** 記錄非擁有者（信任好友）以個人額度協助擴充此領地的格數，刪除或縮減時自動歸還 */
    private final Map<UUID, Long> contributedAreas = new HashMap<>();

    public Claim(
            UUID id,
            UUID owner,
            String name,
            String worldName,
            @Nullable UUID worldUuid,
            int x1,
            int x2,
            int z1,
            int z2,
            @Nullable UUID parentClaimId,
            long createdAt,
            long updatedAt
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.owner = Objects.requireNonNull(owner, "owner");
        this.name = Objects.requireNonNull(name, "name");
        this.worldName = Objects.requireNonNull(worldName, "worldName");
        this.worldUuid = worldUuid;
        this.minX = Math.min(x1, x2);
        this.maxX = Math.max(x1, x2);
        this.minZ = Math.min(z1, z2);
        this.maxZ = Math.max(z1, z2);
        this.parentClaimId = parentClaimId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID id() { return id; }
    public UUID owner() { return owner; }
    public String name() { return name; }
    public String worldName() { return worldName; }
    public @Nullable UUID worldUuid() { return worldUuid; }
    public int minX() { return minX; }
    public int maxX() { return maxX; }
    public int minZ() { return minZ; }
    public int maxZ() { return maxZ; }
    public @Nullable UUID parentClaimId() { return parentClaimId; }
    public boolean isSubClaim() { return parentClaimId != null; }
    public long createdAt() { return createdAt; }
    public long updatedAt() { return updatedAt; }

    public int width() {
        return maxX - minX + 1;
    }

    public int depth() {
        return maxZ - minZ + 1;
    }

    public long area() {
        return (long) width() * (long) depth();
    }

    public boolean contains(String world, int blockX, int blockZ) {
        if (world == null || !worldName.equalsIgnoreCase(world)) {
            return false;
        }
        return blockX >= minX && blockX <= maxX && blockZ >= minZ && blockZ <= maxZ;
    }

    public boolean overlaps(String world, int otherMinX, int otherMaxX, int otherMinZ, int otherMaxZ) {
        if (world == null || !worldName.equalsIgnoreCase(world)) {
            return false;
        }
        int oMinX = Math.min(otherMinX, otherMaxX);
        int oMaxX = Math.max(otherMinX, otherMaxX);
        int oMinZ = Math.min(otherMinZ, otherMaxZ);
        int oMaxZ = Math.max(otherMinZ, otherMaxZ);
        return this.minX <= oMaxX && this.maxX >= oMinX && this.minZ <= oMaxZ && this.maxZ >= oMinZ;
    }

    public void setName(String newName) {
        this.name = Objects.requireNonNull(newName, "newName");
        touch();
    }

    public void setBounds(int x1, int x2, int z1, int z2) {
        this.minX = Math.min(x1, x2);
        this.maxX = Math.max(x1, x2);
        this.minZ = Math.min(z1, z2);
        this.maxZ = Math.max(z1, z2);
        touch();
    }

    public void touch() {
        this.updatedAt = System.currentTimeMillis();
    }

    public FlagState getClaimFlag(LandFlag flag) {
        return claimFlags.getOrDefault(flag, FlagState.INHERIT);
    }

    public void setClaimFlag(LandFlag flag, FlagState state) {
        Objects.requireNonNull(flag, "flag");
        if (state == null || state == FlagState.INHERIT) {
            claimFlags.remove(flag);
        } else {
            claimFlags.put(flag, state);
        }
        touch();
    }

    public Map<LandFlag, FlagState> getClaimFlagsView() {
        return Collections.unmodifiableMap(claimFlags);
    }

    public FlagState getPlayerFlag(UUID playerUuid, LandFlag flag) {
        EnumMap<LandFlag, FlagState> map = playerFlags.get(playerUuid);
        if (map == null) {
            return FlagState.INHERIT;
        }
        return map.getOrDefault(flag, FlagState.INHERIT);
    }

    public void setPlayerFlag(UUID playerUuid, LandFlag flag, FlagState state) {
        Objects.requireNonNull(playerUuid, "playerUuid");
        Objects.requireNonNull(flag, "flag");
        if (state == null || state == FlagState.INHERIT) {
            EnumMap<LandFlag, FlagState> map = playerFlags.get(playerUuid);
            if (map != null) {
                map.remove(flag);
                if (map.isEmpty()) {
                    playerFlags.remove(playerUuid);
                }
            }
        } else {
            playerFlags.computeIfAbsent(playerUuid, ignored -> new EnumMap<>(LandFlag.class)).put(flag, state);
        }
        touch();
    }

    public Map<UUID, Map<LandFlag, FlagState>> getPlayerFlagsView() {
        Map<UUID, Map<LandFlag, FlagState>> copy = new HashMap<>(playerFlags.size());
        for (Map.Entry<UUID, EnumMap<LandFlag, FlagState>> entry : playerFlags.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableMap(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }

    public long getContribution(UUID playerUuid) {
        if (playerUuid == null) {
            return 0L;
        }
        return Math.max(0L, contributedAreas.getOrDefault(playerUuid, 0L));
    }

    public long totalContributedArea() {
        long sum = 0L;
        for (long val : contributedAreas.values()) {
            if (val > 0L) {
                sum += val;
            }
        }
        return sum;
    }

    public long ownerUsedArea() {
        return Math.max(0L, area() - totalContributedArea());
    }

    public void addContribution(UUID contributorUuid, long delta) {
        if (contributorUuid == null || contributorUuid.equals(owner) || delta <= 0L) {
            return;
        }
        contributedAreas.merge(contributorUuid, delta, Long::sum);
        touch();
    }

    /**
     * 領地縮減時扣回贊助格數（優先歸還操作者本人贊助額度，若總贊助仍超過新面積再依序扣回其餘贊助）。
     */
    public void reconcileContributionsAfterShrink(UUID preferredRefundUuid, long shrinkDelta) {
        long remainingShrink = Math.max(0L, shrinkDelta);
        if (preferredRefundUuid != null && !preferredRefundUuid.equals(owner) && remainingShrink > 0L) {
            long current = getContribution(preferredRefundUuid);
            if (current > 0L) {
                long deduct = Math.min(current, remainingShrink);
                long left = current - deduct;
                if (left <= 0L) {
                    contributedAreas.remove(preferredRefundUuid);
                } else {
                    contributedAreas.put(preferredRefundUuid, left);
                }
                remainingShrink -= deduct;
            }
        }
        // 確保所有贊助總和永遠不超過領地實際總面積
        long excess = totalContributedArea() - area();
        if (excess > 0L) {
            var it = contributedAreas.entrySet().iterator();
            while (it.hasNext() && excess > 0L) {
                Map.Entry<UUID, Long> entry = it.next();
                long cur = entry.getValue();
                long deduct = Math.min(cur, excess);
                long left = cur - deduct;
                if (left <= 0L) {
                    it.remove();
                } else {
                    entry.setValue(left);
                }
                excess -= deduct;
            }
        }
    }

    public Map<UUID, Long> getContributionsView() {
        return Collections.unmodifiableMap(contributedAreas);
    }

    void loadContributionRaw(UUID contributorUuid, long area) {
        if (contributorUuid != null && !contributorUuid.equals(owner) && area > 0L) {
            contributedAreas.put(contributorUuid, area);
        }
    }

    /**
     * 供 Repository 載入資料時使用，不更動 updatedAt。
     */
    void loadClaimFlagRaw(LandFlag flag, FlagState state) {
        if (flag != null && state != null && state != FlagState.INHERIT) {
            claimFlags.put(flag, state);
        }
    }

    void loadPlayerFlagRaw(UUID playerUuid, LandFlag flag, FlagState state) {
        if (playerUuid != null && flag != null && state != null && state != FlagState.INHERIT) {
            playerFlags.computeIfAbsent(playerUuid, ignored -> new EnumMap<>(LandFlag.class)).put(flag, state);
        }
    }

    /**
     * 建立獨立深拷貝快照，供非同步存檔執行緒安全讀取，避免與主執行緒併發修改內部 Map。
     */
    public Claim snapshotCopy() {
        Claim copy = new Claim(
                this.id,
                this.owner,
                this.name,
                this.worldName,
                this.worldUuid,
                this.minX,
                this.maxX,
                this.minZ,
                this.maxZ,
                this.parentClaimId,
                this.createdAt,
                this.updatedAt
        );
        copy.claimFlags.putAll(this.claimFlags);
        for (Map.Entry<UUID, EnumMap<LandFlag, FlagState>> entry : this.playerFlags.entrySet()) {
            copy.playerFlags.put(entry.getKey(), new EnumMap<>(entry.getValue()));
        }
        copy.contributedAreas.putAll(this.contributedAreas);
        return copy;
    }
}