package com.kubryan.sfutilitybridge.flux;

import org.bukkit.Location;
import org.bukkit.Material;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 通量無線電力網路（Flux Wireless Energy）核心領域模型與密碼雜湊工具（零 Bukkit 執行期依賴，便於離線測試）。
 */
public final class FluxModels {

    public static final String CONTROLLER_ID = "SFU_FLUX_CONTROLLER";
    public static final String PLUG_ID = "SFU_FLUX_PLUG";
    public static final String POINT_ID = "SFU_FLUX_POINT";

    public static final int MIN_PRIORITY = -100;
    public static final int MAX_PRIORITY = 100;

    /**
     * 單擊輪替限流檔位（J / sf-tick；0 代表不額外限流、使用伺服器封頂上限）。
     * 支援最高 131,072 J/sf-tick（≈ 262K J/s），直接涵蓋 InfinityExpansion 無盡反應爐（120K J/sf-tick）與 SlimeAE 巨型基地。
     */
    public static final int[] TRANSFER_LIMIT_PRESETS = {512, 2048, 8192, 32768, 65536, 131072, 0};

    private FluxModels() {
    }

    public enum FluxNodeType {
        CONTROLLER("總控制台", "&c&l通量總控制台"),
        PLUG("輸入點", "&a&l通量輸入點"),
        POINT("輸出點", "&b&l通量輸出點");

        private final String shortName;
        private final String displayName;

        FluxNodeType(String shortName, String displayName) {
            this.shortName = shortName;
            this.displayName = displayName;
        }

        public String shortName() {
            return shortName;
        }

        public String displayName() {
            return displayName;
        }

        public static FluxNodeType fromName(String raw) {
            if (raw == null || raw.isBlank()) {
                return POINT;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return POINT;
            }
        }
    }

    public enum FluxAccessMode {
        PRIVATE("私人網路", "&c私人", "僅擁有者與手動授權成員可綁定與檢視"),
        SQUAD("小隊共用", "&b小隊", "擁有者、授權成員與統一小隊現任隊友皆可使用"),
        PASSWORD("密碼保護", "&e密碼", "輸入正確密碼驗證後自動加入授權成員清單");

        private final String label;
        private final String badge;
        private final String description;

        FluxAccessMode(String label, String badge, String description) {
            this.label = label;
            this.badge = badge;
            this.description = description;
        }

        public String label() {
            return label;
        }

        public String badge() {
            return badge;
        }

        public String description() {
            return description;
        }

        public FluxAccessMode next() {
            FluxAccessMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static FluxAccessMode fromName(String raw) {
            if (raw == null || raw.isBlank()) {
                return PRIVATE;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return PRIVATE;
            }
        }
    }

    public enum NetworkRuntimeState {
        ACTIVE("&a運作中"),
        NO_CONTROLLER("&c未綁定總控制台"),
        DISABLED("&e總開關已暫停"),
        CONTROLLER_UNLOADED("&6總控制台區塊未載入");

        private final String badge;

        NetworkRuntimeState(String badge) {
            this.badge = badge;
        }

        public String badge() {
            return badge;
        }

        public boolean isOperational() {
            return this == ACTIVE;
        }
    }

    public enum FluxColor {
        RED("&c", "緋紅", Material.RED_CONCRETE),
        ORANGE("&6", "琥珀橙", Material.ORANGE_CONCRETE),
        YELLOW("&e", "耀金黃", Material.YELLOW_CONCRETE),
        LIME("&a", "螢光綠", Material.LIME_CONCRETE),
        GREEN("&2", "翡翠綠", Material.GREEN_CONCRETE),
        CYAN("&3", "深邃青", Material.CYAN_CONCRETE),
        LIGHT_BLUE("&b", "霓虹藍", Material.LIGHT_BLUE_CONCRETE),
        BLUE("&9", "星海藍", Material.BLUE_CONCRETE),
        PURPLE("&5", "紫羅蘭", Material.PURPLE_CONCRETE),
        MAGENTA("&d", "洋紅粉", Material.MAGENTA_CONCRETE),
        WHITE("&f", "霜雪白", Material.WHITE_CONCRETE),
        GRAY("&7", "曜石灰", Material.GRAY_CONCRETE);

        private final String legacyCode;
        private final String displayName;
        private final Material iconMaterial;

        FluxColor(String legacyCode, String displayName, Material iconMaterial) {
            this.legacyCode = legacyCode;
            this.displayName = displayName;
            this.iconMaterial = iconMaterial;
        }

        public String legacyCode() {
            return legacyCode;
        }

        public String displayName() {
            return displayName;
        }

        public Material iconMaterial() {
            return iconMaterial;
        }

        public FluxColor next() {
            FluxColor[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static FluxColor fromName(String raw) {
            if (raw == null || raw.isBlank()) {
                return RED;
            }
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return RED;
            }
        }
    }

    /**
     * 加鹽 SHA-256 密碼雜湊工具（不寫入明碼）。
     */
    public static final class PasswordHasher {
        private static final SecureRandom RANDOM = new SecureRandom();
        private static final HexFormat HEX = HexFormat.of();

        private PasswordHasher() {
        }

        public static String hash(String plainPassword) {
            if (plainPassword == null || plainPassword.isEmpty()) {
                return null;
            }
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            byte[] digest = sha256(salt, plainPassword);
            return HEX.formatHex(salt) + ":" + HEX.formatHex(digest);
        }

        public static boolean verify(String plainPassword, String storedHash) {
            if (plainPassword == null || storedHash == null || storedHash.isBlank()) {
                return false;
            }
            int sep = storedHash.indexOf(':');
            if (sep <= 0 || sep >= storedHash.length() - 1) {
                return false;
            }
            try {
                byte[] salt = HEX.parseHex(storedHash.substring(0, sep));
                byte[] expected = HEX.parseHex(storedHash.substring(sep + 1));
                byte[] actual = sha256(salt, plainPassword);
                return MessageDigest.isEqual(expected, actual);
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }

        private static byte[] sha256(byte[] salt, String plain) {
            try {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                md.update(salt);
                md.update(plain.getBytes(StandardCharsets.UTF_8));
                return md.digest();
            } catch (NoSuchAlgorithmException ex) {
                throw new IllegalStateException("JVM 缺少 SHA-256 雜湊演算法", ex);
            }
        }
    }

    /**
     * 一條通量無線電力網路（強制綁定 1 座總控制台才運作）。
     */
    public static final class FluxNetwork {
        private final UUID networkId;
        private final UUID ownerUuid;
        private String ownerName;
        private String name;
        private FluxColor color;
        private FluxAccessMode accessMode;
        private String passwordHash;
        private long bufferEnergy;
        private String controllerBlockKey;
        private boolean controllerEnabled;
        private final Set<UUID> authorizedMembers = ConcurrentHashMap.newKeySet();
        private final long createdAt;

        // 執行期遙測（不落盤）
        private volatile long lastTickInputJ;
        private volatile long lastTickOutputJ;
        private volatile double inputJPerSec;
        private volatile double outputJPerSec;
        private volatile boolean dirty;

        public FluxNetwork(
                UUID networkId,
                UUID ownerUuid,
                String ownerName,
                String name,
                FluxColor color,
                FluxAccessMode accessMode,
                String passwordHash,
                long bufferEnergy,
                String controllerBlockKey,
                boolean controllerEnabled,
                Collection<UUID> members,
                long createdAt
        ) {
            this.networkId = networkId;
            this.ownerUuid = ownerUuid;
            this.ownerName = (ownerName != null && !ownerName.isBlank()) ? ownerName : "Unknown";
            this.name = (name != null && !name.isBlank()) ? name : "通量網路";
            this.color = (color != null) ? color : FluxColor.RED;
            this.accessMode = (accessMode != null) ? accessMode : FluxAccessMode.PRIVATE;
            this.passwordHash = passwordHash;
            this.bufferEnergy = Math.max(0L, bufferEnergy);
            this.controllerBlockKey = (controllerBlockKey != null && !controllerBlockKey.isBlank()) ? controllerBlockKey : null;
            this.controllerEnabled = controllerEnabled;
            if (members != null) {
                this.authorizedMembers.addAll(members);
            }
            this.createdAt = createdAt;
        }

        public UUID getNetworkId() {
            return networkId;
        }

        public UUID getOwnerUuid() {
            return ownerUuid;
        }

        public String getOwnerName() {
            return ownerName;
        }

        public void setOwnerName(String ownerName) {
            if (ownerName != null && !ownerName.isBlank() && !ownerName.equals(this.ownerName)) {
                this.ownerName = ownerName;
                this.dirty = true;
            }
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
            this.dirty = true;
        }

        public String getColoredName() {
            return color.legacyCode() + name;
        }

        public FluxColor getColor() {
            return color;
        }

        public void setColor(FluxColor color) {
            this.color = (color != null) ? color : FluxColor.RED;
            this.dirty = true;
        }

        public FluxAccessMode getAccessMode() {
            return accessMode;
        }

        public void setAccessMode(FluxAccessMode accessMode) {
            this.accessMode = (accessMode != null) ? accessMode : FluxAccessMode.PRIVATE;
            this.dirty = true;
        }

        public String getPasswordHash() {
            return passwordHash;
        }

        public boolean hasPassword() {
            return passwordHash != null && !passwordHash.isBlank();
        }

        public void setPasswordHash(String passwordHash) {
            this.passwordHash = (passwordHash != null && !passwordHash.isBlank()) ? passwordHash : null;
            this.dirty = true;
        }

        public long getBufferEnergy() {
            return bufferEnergy;
        }

        public void setBufferEnergy(long bufferEnergy) {
            long clamped = Math.max(0L, bufferEnergy);
            if (this.bufferEnergy != clamped) {
                this.bufferEnergy = clamped;
                this.dirty = true;
            }
        }

        public String getControllerBlockKey() {
            return controllerBlockKey;
        }

        public void setControllerBlockKey(String controllerBlockKey) {
            this.controllerBlockKey = (controllerBlockKey != null && !controllerBlockKey.isBlank()) ? controllerBlockKey : null;
            this.dirty = true;
        }

        public boolean isControllerEnabled() {
            return controllerEnabled;
        }

        public void setControllerEnabled(boolean controllerEnabled) {
            this.controllerEnabled = controllerEnabled;
            this.dirty = true;
        }

        public Set<UUID> getAuthorizedMembersView() {
            return Collections.unmodifiableSet(authorizedMembers);
        }

        public boolean addAuthorizedMember(UUID uuid) {
            if (uuid == null || uuid.equals(ownerUuid)) {
                return false;
            }
            boolean added = authorizedMembers.add(uuid);
            if (added) {
                this.dirty = true;
            }
            return added;
        }

        public boolean removeAuthorizedMember(UUID uuid) {
            if (uuid == null) {
                return false;
            }
            boolean removed = authorizedMembers.remove(uuid);
            if (removed) {
                this.dirty = true;
            }
            return removed;
        }

        public long getCreatedAt() {
            return createdAt;
        }

        public long getLastTickInputJ() {
            return lastTickInputJ;
        }

        public long getLastTickOutputJ() {
            return lastTickOutputJ;
        }

        public double getInputJPerSec() {
            return inputJPerSec;
        }

        public double getOutputJPerSec() {
            return outputJPerSec;
        }

        public void recordTickFlow(long inputJ, long outputJ, double sfTicksPerSecond) {
            this.lastTickInputJ = Math.max(0L, inputJ);
            this.lastTickOutputJ = Math.max(0L, outputJ);
            double mult = Math.max(0.1, sfTicksPerSecond);
            this.inputJPerSec = this.lastTickInputJ * mult;
            this.outputJPerSec = this.lastTickOutputJ * mult;
        }

        public boolean isDirty() {
            return dirty;
        }

        public void clearDirty() {
            this.dirty = false;
        }

        public FluxNetwork copySnapshot() {
            return new FluxNetwork(
                    networkId,
                    ownerUuid,
                    ownerName,
                    name,
                    color,
                    accessMode,
                    passwordHash,
                    bufferEnergy,
                    controllerBlockKey,
                    controllerEnabled,
                    new ArrayList<>(authorizedMembers),
                    createdAt
            );
        }
    }

    /**
     * 放置於世界中的單一通量方塊節點（總控制台／輸入點／輸出點）。
     */
    public static final class FluxNode {
        private final String blockKey;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private final FluxNodeType nodeType;
        private final UUID ownerUuid;
        private UUID networkId;
        private String label;
        private boolean enabled;
        private int priority;
        private int transferLimit;

        // 執行期遙測
        private volatile int lastTickTransferJ;
        private volatile double transferJPerSec;
        private volatile boolean directChargeMode;
        private volatile boolean loopWarning;
        private volatile long lastServedEnergyNetTick;
        private volatile boolean dirty;

        public FluxNode(
                String blockKey,
                String worldName,
                int x,
                int y,
                int z,
                FluxNodeType nodeType,
                UUID ownerUuid,
                UUID networkId,
                String label,
                boolean enabled,
                int priority,
                int transferLimit
        ) {
            this.blockKey = blockKey;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.nodeType = (nodeType != null) ? nodeType : FluxNodeType.POINT;
            this.ownerUuid = ownerUuid;
            this.networkId = networkId;
            this.label = (label != null && !label.isBlank()) ? label : defaultLabel(this.nodeType, x, y, z);
            this.enabled = enabled;
            this.priority = clampPriority(priority);
            this.transferLimit = Math.max(0, transferLimit);
        }

        public static String defaultLabel(FluxNodeType type, int x, int y, int z) {
            return type.shortName() + " (" + x + "," + y + "," + z + ")";
        }

        public static int clampPriority(int raw) {
            return Math.max(MIN_PRIORITY, Math.min(MAX_PRIORITY, raw));
        }

        public String getBlockKey() {
            return blockKey;
        }

        public String getWorldName() {
            return worldName;
        }

        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public int getZ() {
            return z;
        }

        public FluxNodeType getNodeType() {
            return nodeType;
        }

        public UUID getOwnerUuid() {
            return ownerUuid;
        }

        public UUID getNetworkId() {
            return networkId;
        }

        public void setNetworkId(UUID networkId) {
            this.networkId = networkId;
            this.dirty = true;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            if (label != null && !label.isBlank()) {
                this.label = label.trim();
                this.dirty = true;
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
            this.dirty = true;
        }

        public int getPriority() {
            return priority;
        }

        public void setPriority(int priority) {
            this.priority = clampPriority(priority);
            this.dirty = true;
        }

        public int getTransferLimit() {
            return transferLimit;
        }

        public void setTransferLimit(int transferLimit) {
            this.transferLimit = Math.max(0, transferLimit);
            this.dirty = true;
        }

        public int getLastTickTransferJ() {
            return lastTickTransferJ;
        }

        public double getTransferJPerSec() {
            return transferJPerSec;
        }

        public void recordTickTransfer(int transferJ, double sfTicksPerSecond) {
            this.lastTickTransferJ = Math.max(0, transferJ);
            this.transferJPerSec = this.lastTickTransferJ * Math.max(0.1, sfTicksPerSecond);
        }

        public boolean isDirectChargeMode() {
            return directChargeMode;
        }

        public void setDirectChargeMode(boolean directChargeMode) {
            this.directChargeMode = directChargeMode;
        }

        public boolean isLoopWarning() {
            return loopWarning;
        }

        public void setLoopWarning(boolean loopWarning) {
            this.loopWarning = loopWarning;
        }

        public long getLastServedEnergyNetTick() {
            return lastServedEnergyNetTick;
        }

        public void setLastServedEnergyNetTick(long tickId) {
            this.lastServedEnergyNetTick = tickId;
        }

        public boolean isDirty() {
            return dirty;
        }

        public void clearDirty() {
            this.dirty = false;
        }

        public FluxNode copySnapshot() {
            return new FluxNode(
                    blockKey,
                    worldName,
                    x, y, z,
                    nodeType,
                    ownerUuid,
                    networkId,
                    label,
                    enabled,
                    priority,
                    transferLimit
            );
        }
    }

    public static String makeBlockKey(String worldName, int x, int y, int z) {
        return worldName + ":" + x + "," + y + "," + z;
    }

    public static String makeBlockKey(Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return "";
        }
        return makeBlockKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public static int nextTransferLimitPreset(int currentLimit, int serverMax) {
        List<Integer> candidates = new ArrayList<>();
        for (int preset : TRANSFER_LIMIT_PRESETS) {
            if (preset == 0 || preset < serverMax) {
                candidates.add(preset);
            }
        }
        if (candidates.isEmpty()) {
            return 0;
        }
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i) == currentLimit) {
                return candidates.get((i + 1) % candidates.size());
            }
        }
        return candidates.getFirst();
    }

    public static String formatEnergy(long joules) {
        long abs = Math.abs(joules);
        if (abs >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.2fM J", joules / 1_000_000.0);
        }
        if (abs >= 10_000L) {
            return String.format(Locale.ROOT, "%.1fK J", joules / 1_000.0);
        }
        if (abs >= 1_000L) {
            return String.format(Locale.ROOT, "%.2fK J", joules / 1_000.0);
        }
        return joules + " J";
    }

    public static String formatRate(double jPerSec) {
        long rounded = Math.round(Math.max(0.0, jPerSec));
        if (rounded >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.2fM J/s", rounded / 1_000_000.0);
        }
        if (rounded >= 1_000L) {
            return String.format(Locale.ROOT, "%.1fK J/s", rounded / 1_000.0);
        }
        return rounded + " J/s";
    }

    public static String serializeMemberUuids(Collection<UUID> uuids) {
        if (uuids == null || uuids.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (UUID u : uuids) {
            if (u == null) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(u);
        }
        return sb.toString();
    }

    public static List<UUID> deserializeMemberUuids(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<UUID> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(UUID.fromString(trimmed));
            } catch (IllegalArgumentException ignored) {
                // 略過無效 UUID 字串
            }
        }
        return result;
    }
}
