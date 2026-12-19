package com.kubryan.sfutilitybridge.dungeon;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 純原生虛空地牢系統核心資料模型（含純 Java 幾何與邏輯輔助，便於 JUnit 5 單元測試）。
 */
public final class DungeonModels {

    private DungeonModels() {
    }

    public enum RoomCategory {
        ENTRANCE,
        CORRIDOR,
        COMBAT,
        TREASURE,
        BOSS
    }

    public enum DungeonState {
        PREPARING,
        ACTIVE,
        BOSS_FIGHT,
        CLEARED,
        FAILED,
        CLEANING
    }

    public enum BossSkillType {
        GROUND_SLAM,
        SUMMON_ADDS,
        PROJECTILE_VOLLEY,
        BLINK_STRIKE,
        HAZARD_RING
    }

    public enum LootBias {
        MELEE,
        ARMOR_GEM,
        RANGED_RELIC
    }

    public record DifficultyDef(
            String id,
            String label,
            double mobHealthMult,
            double mobDamageMult,
            double bossHealthMult,
            double eliteChance,
            int lootTierBonus,
            int keyAmount
    ) {
        public static DifficultyDef defaultNormal() {
            return new DifficultyDef("normal", "普通", 1.0, 1.0, 1.0, 0.20, 0, 2);
        }
    }

    public record RoomTemplateDef(
            String id,
            RoomCategory category,
            String displayName,
            int width,
            int height,
            int length,
            int weight,
            int waves,
            boolean enabled,
            String bossId,
            List<EntityType> mobPool
    ) {
    }

    public record BossSkillDef(
            BossSkillType type,
            int minPhase,
            int cooldownSeconds,
            int windupTicks,
            double radius,
            double damage,
            int count,
            EntityType summonType,
            String hazardKind,
            String warningMessage
    ) {
    }

    public record BossDef(
            String id,
            String displayName,
            EntityType entityType,
            double maxHealth,
            double damageCapPercent,
            LootBias lootBias,
            double phaseTwoThreshold,
            String bossBarColor,
            List<BossSkillDef> skills
    ) {
    }

    public record MarkerSet(
            Location entranceSpawn,
            List<Location> mobSpawns,
            List<Location> lootChests,
            Location bossSpawn,
            List<Location> exitPortals
    ) {
    }

    public record PlacedRoom(
            RoomTemplateDef template,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ,
            MarkerSet markers
    ) {
        public boolean contains(double x, double y, double z) {
            return x >= minX && x <= maxX + 1 && y >= minY && y <= maxY + 1 && z >= minZ && z <= maxZ + 1;
        }
    }

    /**
     * 計算第 {@code slotIndex} 號實例在 {@code sfb_dungeon} 中的區域原點（使用網格交錯避免彼此靠近）。
     */
    public static int[] computeSlotOrigin(int slotIndex, int spacing) {
        int safeSpacing = Math.max(128, spacing);
        int idx = Math.max(0, slotIndex);
        int row = idx / 8;
        int col = idx % 8;
        return new int[]{col * safeSpacing, 64, row * safeSpacing};
    }

    /**
     * 單次傷害上限護欄計算：避免畢業詞綴裝秒殺 Boss，維持 60–90 秒節奏。
     */
    public static double applyBossDamageCap(double rawDamage, double bossMaxHealth, double capPercent) {
        if (rawDamage <= 0 || bossMaxHealth <= 0) {
            return 0.0;
        }
        double safeCap = Math.clamp(capPercent, 0.02, 1.0);
        return Math.min(rawDamage, bossMaxHealth * safeCap);
    }

    /**
     * 嚴格解析標記羊毛白名單（絕不誤刪玫瑰塔裝飾用 PINK_WOOL 等非標記羊毛）。
     */
    public static boolean isWhitelistedMarkerWool(Material mat, Set<Material> whitelist) {
        return mat != null && whitelist != null && whitelist.contains(mat);
    }

    /**
     * 判斷玩家在地牢內執行的指令是否屬於被禁用的傳送／設點類指令（含 e 前綴與 essentials: 命名空間）。
     */
    public static boolean isBlockedDungeonCommand(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return false;
        }
        String trimmed = rawMessage.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1);
        }
        int sp = trimmed.indexOf(' ');
        String label = (sp >= 0 ? trimmed.substring(0, sp) : trimmed).toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        return switch (label) {
            case "sethome", "esethome", "createhome",
                 "setwarp", "esetwarp", "createwarp",
                 "tpa", "etpa", "tpahere", "etpahere", "tpaccept", "etpaccept", "tpyes", "etpyes",
                 "rtp", "ertp", "tpr", "etpr", "wild", "ewild",
                 "home", "ehome", "warp", "ewarp", "back", "eback",
                 "top", "etop",
                 "soul", "soulout", "freecam" -> true;
            default -> false;
        };
    }

    /**
     * 進行中的地牢實例執行期狀態。
     */
    public static final class DungeonInstance {
        private final String instanceId;
        private final int slotIndex;
        private final UUID leaderId;
        private final DifficultyDef difficulty;
        private final int originX;
        private final int originY;
        private final int originZ;
        private final int minX;
        private final int maxX;
        private final int minZ;
        private final int maxZ;
        private final long startedAtMillis;
        private final long expiresAtMillis;
        private final Location returnLocation;

        private final List<PlacedRoom> rooms = new ArrayList<>();
        private final Set<UUID> members = ConcurrentHashMap.newKeySet();
        private final Set<UUID> activeMobIds = ConcurrentHashMap.newKeySet();
        private final Map<Integer, Boolean> roomCleared = new ConcurrentHashMap<>();
        private final Map<Integer, Boolean> roomEntered = new ConcurrentHashMap<>();
        private final Map<String, Boolean> lootOpenedByPlayer = new ConcurrentHashMap<>();
        private final EnumMap<RoomCategory, Integer> categoryCounts = new EnumMap<>(RoomCategory.class);

        private volatile DungeonState state = DungeonState.PREPARING;
        private volatile int revivesRemaining;
        private volatile int totalInitialMobs = 0;
        private volatile UUID bossEntityId;
        private volatile String bossId;
        private volatile boolean bossSpawned = false;
        private volatile long endedAtMillis = 0L;
        private volatile long disconnectedAtMillis = 0L;

        public DungeonInstance(
                String instanceId,
                int slotIndex,
                UUID leaderId,
                DifficultyDef difficulty,
                int originX,
                int originY,
                int originZ,
                int spacing,
                long timeoutMillis,
                int maxRevives,
                Location returnLocation
        ) {
            this.instanceId = instanceId;
            this.slotIndex = slotIndex;
            this.leaderId = leaderId;
            this.difficulty = difficulty;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            int half = Math.max(48, (spacing / 2) - 16);
            this.minX = originX - half;
            this.maxX = originX + half;
            this.minZ = originZ - 32;
            this.maxZ = originZ + spacing - 48;
            this.startedAtMillis = System.currentTimeMillis();
            this.expiresAtMillis = this.startedAtMillis + timeoutMillis;
            this.revivesRemaining = Math.max(0, maxRevives);
            this.returnLocation = returnLocation;
            this.members.add(leaderId);
        }

        public String getInstanceId() { return instanceId; }
        public int getSlotIndex() { return slotIndex; }
        public UUID getLeaderId() { return leaderId; }
        public DifficultyDef getDifficulty() { return difficulty; }
        public int getOriginX() { return originX; }
        public int getOriginY() { return originY; }
        public int getOriginZ() { return originZ; }
        public int getMinX() { return minX; }
        public int getMaxX() { return maxX; }
        public int getMinZ() { return minZ; }
        public int getMaxZ() { return maxZ; }
        public long getStartedAtMillis() { return startedAtMillis; }
        public long getExpiresAtMillis() { return expiresAtMillis; }
        public Location getReturnLocation() { return returnLocation; }
        public List<PlacedRoom> getRooms() { return rooms; }
        public Set<UUID> getMembers() { return members; }
        public Set<UUID> getActiveMobIds() { return activeMobIds; }
        public DungeonState getState() { return state; }
        public void setState(DungeonState state) { this.state = state; }
        public int getRevivesRemaining() { return revivesRemaining; }
        public int decrementRevive() { return --revivesRemaining; }
        public int getTotalInitialMobs() { return totalInitialMobs; }
        public void addInitialMobs(int count) { this.totalInitialMobs += Math.max(0, count); }
        public UUID getBossEntityId() { return bossEntityId; }
        public void setBossEntityId(UUID bossEntityId) { this.bossEntityId = bossEntityId; }
        public String getBossId() { return bossId; }
        public void setBossId(String bossId) { this.bossId = bossId; }
        public boolean isBossSpawned() { return bossSpawned; }
        public void setBossSpawned(boolean bossSpawned) { this.bossSpawned = bossSpawned; }
        public long getEndedAtMillis() { return endedAtMillis; }
        public void setEndedAtMillis(long endedAtMillis) { this.endedAtMillis = endedAtMillis; }
        public long getDisconnectedAtMillis() { return disconnectedAtMillis; }
        public void setDisconnectedAtMillis(long ts) { this.disconnectedAtMillis = ts; }

        public boolean containsXZ(double x, double z) {
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
        }

        public boolean markRoomEntered(int roomIndex) {
            return roomEntered.putIfAbsent(roomIndex, Boolean.TRUE) == null;
        }

        public boolean isRoomCleared(int roomIndex) {
            return Boolean.TRUE.equals(roomCleared.get(roomIndex));
        }

        public void markRoomCleared(int roomIndex) {
            roomCleared.put(roomIndex, Boolean.TRUE);
        }

        public boolean markLootOpened(UUID playerId, int blockX, int blockY, int blockZ) {
            String key = playerId + ":" + blockX + ":" + blockY + ":" + blockZ;
            return lootOpenedByPlayer.putIfAbsent(key, Boolean.TRUE) == null;
        }

        public void addPlacedRoom(PlacedRoom room) {
            rooms.add(room);
            categoryCounts.merge(room.template().category(), 1, Integer::sum);
        }

        public Location getEntranceSpawn() {
            for (PlacedRoom r : rooms) {
                if (r.template().category() == RoomCategory.ENTRANCE && r.markers().entranceSpawn() != null) {
                    return r.markers().entranceSpawn();
                }
            }
            return null;
        }

        public PlacedRoom getBossRoom() {
            for (PlacedRoom r : rooms) {
                if (r.template().category() == RoomCategory.BOSS) {
                    return r;
                }
            }
            return null;
        }

        public boolean isExitBlock(int x, int y, int z) {
            for (PlacedRoom r : rooms) {
                for (Location loc : r.markers().exitPortals()) {
                    if (loc.getBlockX() == x && loc.getBlockY() == y && loc.getBlockZ() == z) {
                        return true;
                    }
                }
            }
            return false;
        }

        public boolean isLootChestBlock(int x, int y, int z) {
            for (PlacedRoom r : rooms) {
                for (Location loc : r.markers().lootChests()) {
                    if (loc.getBlockX() == x && loc.getBlockY() == y && loc.getBlockZ() == z) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
