package com.kubryan.sfutilitybridge.enchanting;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 附魔台「青金石常駐留存」（Enchanting Table Lapis Persistence）純邏輯工具：
 * <ul>
 *     <li>座標鍵編解碼（支援含逗號世界名）。</li>
 *     <li>青金石數量正規化與邊界裁剪（僅接受純原版 {@code LAPIS_LAZULI}，範圍 {@code 0..maxStoredLapis}）。</li>
 *     <li>單一附魔台併發存取鎖定追蹤器（確保同一座附魔台同時僅限一位玩家持有留存青金石，杜絕複製）。</li>
 * </ul>
 */
public final class PersistentEnchantingLogic {

    public static final int DEFAULT_MAX_STORED_LAPIS = 64;

    public record BlockKey(String world, int x, int y, int z) {
        public String encode() {
            return world + "," + x + "," + y + "," + z;
        }

        public static @Nullable BlockKey decode(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            int c3 = raw.lastIndexOf(',');
            if (c3 <= 0) return null;
            int c2 = raw.lastIndexOf(',', c3 - 1);
            if (c2 <= 0) return null;
            int c1 = raw.lastIndexOf(',', c2 - 1);
            if (c1 <= 0) return null;
            try {
                String world = raw.substring(0, c1);
                if (world.isBlank()) return null;
                int x = Integer.parseInt(raw.substring(c1 + 1, c2));
                int y = Integer.parseInt(raw.substring(c2 + 1, c3));
                int z = Integer.parseInt(raw.substring(c3 + 1));
                return new BlockKey(world, x, y, z);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    /** 供 Jade HUD 讀取的附魔台青金石留存摘要。 */
    public record HudSummary(int lapisAmount, int maxLapis, @Nullable String activeUserName) {
    }

    public record AcquireResult(boolean acquired, @Nullable UUID currentOwnerUuid) {
    }

    /**
     * 純邏輯附魔台單人獨占鎖（執行緒安全，供離線單元測試與執行期共用）。
     */
    public static final class SessionLockTracker {
        private final Map<BlockKey, UUID> blockToOwner = new HashMap<>();
        private final Map<UUID, BlockKey> ownerToBlock = new HashMap<>();

        public synchronized AcquireResult tryAcquire(BlockKey key, UUID playerUuid) {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(playerUuid, "playerUuid");

            UUID existingOwner = blockToOwner.get(key);
            if (existingOwner != null && !existingOwner.equals(playerUuid)) {
                return new AcquireResult(false, existingOwner);
            }

            BlockKey previousBlock = ownerToBlock.put(playerUuid, key);
            if (previousBlock != null && !previousBlock.equals(key)) {
                blockToOwner.remove(previousBlock, playerUuid);
            }
            blockToOwner.put(key, playerUuid);
            return new AcquireResult(true, null);
        }

        public synchronized @Nullable BlockKey releaseByPlayer(@Nullable UUID playerUuid) {
            if (playerUuid == null) {
                return null;
            }
            BlockKey key = ownerToBlock.remove(playerUuid);
            if (key != null) {
                blockToOwner.remove(key, playerUuid);
            }
            return key;
        }

        public synchronized @Nullable UUID releaseByBlock(@Nullable BlockKey key) {
            if (key == null) {
                return null;
            }
            UUID owner = blockToOwner.remove(key);
            if (owner != null) {
                ownerToBlock.remove(owner, key);
            }
            return owner;
        }

        public synchronized @Nullable UUID getOwner(@Nullable BlockKey key) {
            return key == null ? null : blockToOwner.get(key);
        }

        public synchronized @Nullable BlockKey getLockedBlock(@Nullable UUID playerUuid) {
            return playerUuid == null ? null : ownerToBlock.get(playerUuid);
        }

        public synchronized void clear() {
            blockToOwner.clear();
            ownerToBlock.clear();
        }
    }

    private PersistentEnchantingLogic() {
    }

    public static int clampMaxStoredLapis(int configured) {
        return Math.max(1, Math.min(64, configured));
    }

    /**
     * 正規化並裁剪可留存之青金石數量：
     * <ul>
     *     <li>非 {@code LAPIS_LAZULI}、Slimefun 物品、具自訂 Meta 或數量 {@code <= 0} 時回傳 {@code 0}（不留存）。</li>
     *     <li>超過 {@code maxStoredLapis} 時安全截斷至上限。</li>
     * </ul>
     */
    public static int normalizeLapisAmount(
            @Nullable String materialName,
            boolean isSlimefunItem,
            boolean hasCustomMeta,
            int amount,
            int maxStoredLapis
    ) {
        if (materialName == null || !"LAPIS_LAZULI".equalsIgnoreCase(materialName.trim())) {
            return 0;
        }
        if (isSlimefunItem || hasCustomMeta || amount <= 0) {
            return 0;
        }
        return Math.min(amount, clampMaxStoredLapis(maxStoredLapis));
    }
}
