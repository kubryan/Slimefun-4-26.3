package com.kubryan.sfutilitybridge.inscription;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 鑄魂銘刻台（Soul Inscription Forge）核心資料模型與部位／黑名單常數（零執行期 Bukkit 依賴，100% 離線可測）。
 */
public final class SoulInscriptionModels {

    /** 中央供電核心方塊 Slimefun ID（EnergyNetComponent: CONSUMER） */
    public static final String FORGE_CORE_ID = "SFU_SOUL_FORGE_CORE";
    /** 多方塊結構 Slimefun 指南條目 ID（AbstractSFUMultiblock） */
    public static final String FORGE_MULTIBLOCK_ID = "SFU_SOUL_INSCRIPTION_FORGE";

    /** 原版裝備 PDC 鍵名（不將原版裝備改為 Slimefun 物品） */
    public static final String PDC_SOURCE_ID = "sfu_soul_inscription_id";
    public static final String PDC_SOURCE_NAME = "sfu_soul_inscription_name";
    public static final String PDC_SET_ID = "sfu_soul_inscription_set";

    /** 原版胸甲 × 原版鞘翅滑翔融合專屬來源 ID（與黏液胸甲共用單一銘刻槽，互斥） */
    public static final String ELYTRA_GLIDER_SOURCE_ID = "VANILLA_ELYTRA_GLIDER";
    public static final String ELYTRA_GLIDER_DISPLAY_NAME = "鞘翅滑翔";

    /**
     * 內建強制排除之自訂事件／詞條鍛造系擴充插件（其盔甲核心能力仰賴擴充自家 Listener，
     * 直接銘刻會遺失核心特效，預設全面防呆封鎖避免玩家誤燒終局神裝）。
     */
    public static final Set<String> DEFAULT_BLACKLIST_ADDONS = Set.of(
            "slimetinker",
            "foxymachines",
            "obsidian-armor",
            "obsidianarmor"
    );

    /**
     * 內建強制排除清單（避免飛行／太空／外觀染色類胸甲或靴子被嫁接至原版裝備）。
     */
    public static final Set<String> DEFAULT_BLACKLIST_IDS = Set.of(
            "DURALUMIN_JETPACK",
            "SOLDER_JETPACK",
            "BILLON_JETPACK",
            "STEEL_JETPACK",
            "DAMASCUS_STEEL_JETPACK",
            "REINFORCED_ALLOY_JETPACK",
            "CARBONADO_JETPACK",
            "ARMORED_JETPACK",
            "DURALUMIN_JETBOOTS",
            "SOLDER_JETBOOTS",
            "BILLON_JETBOOTS",
            "STEEL_JETBOOTS",
            "DAMASCUS_STEEL_JETBOOTS",
            "REINFORCED_ALLOY_JETBOOTS",
            "CARBONADO_JETBOOTS",
            "ARMORED_JETBOOTS",
            "PARACHUTE",
            "RAINBOW_HELMET",
            "RAINBOW_CHESTPLATE",
            "RAINBOW_LEGGINGS",
            "RAINBOW_BOOTS",
            "SPACE_SUIT_HELMET",
            "SPACE_SUIT_CHEST",
            "SPACE_SUIT_CHESTPLATE",
            "SPACE_SUIT_LEGS",
            "SPACE_SUIT_LEGGINGS",
            "SPACE_SUIT_BOOTS",
            "OXYGEN_MASK",
            "THERMAL_PADDING_HELMET",
            "THERMAL_PADDING_CHEST",
            "THERMAL_PADDING_LEGS",
            "THERMAL_PADDING_BOOTS"
    );

    /**
     * 額外關鍵字片段黑名單（涵蓋常見太空衣／噴射裝擴充命名慣例）。
     */
    public static final Set<String> BLACKLIST_ID_TOKENS = Set.of(
            "JETPACK",
            "JETBOOTS",
            "SPACE_SUIT",
            "SPACESUIT",
            "PARACHUTE"
    );

    private SoulInscriptionModels() {
    }

    public enum ArmorSlot {
        HELMET("頭盔"),
        CHESTPLATE("胸甲"),
        LEGGINGS("護腿"),
        BOOTS("靴子");

        private final String displayName;

        ArmorSlot(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }

        /**
         * 嚴格識別四部位原版盔甲材質（不含鞘翅、南瓜與生物頭顱）。
         */
        public static @Nullable ArmorSlot fromArmorMaterial(@Nullable Material mat) {
            if (mat == null) {
                return null;
            }
            return switch (mat) {
                case LEATHER_HELMET, CHAINMAIL_HELMET, IRON_HELMET,
                        GOLDEN_HELMET, DIAMOND_HELMET, NETHERITE_HELMET,
                        TURTLE_HELMET -> HELMET;
                case LEATHER_CHESTPLATE, CHAINMAIL_CHESTPLATE, IRON_CHESTPLATE,
                        GOLDEN_CHESTPLATE, DIAMOND_CHESTPLATE, NETHERITE_CHESTPLATE -> CHESTPLATE;
                case LEATHER_LEGGINGS, CHAINMAIL_LEGGINGS, IRON_LEGGINGS,
                        GOLDEN_LEGGINGS, DIAMOND_LEGGINGS, NETHERITE_LEGGINGS -> LEGGINGS;
                case LEATHER_BOOTS, CHAINMAIL_BOOTS, IRON_BOOTS,
                        GOLDEN_BOOTS, DIAMOND_BOOTS, NETHERITE_BOOTS -> BOOTS;
                default -> null;
            };
        }

        /**
         * 識別「右側效果來源槽」的部位：
         * <ul>
         *     <li>原版四部位盔甲材質 → 對應部位</li>
         *     <li>純原版鞘翅（非 Slimefun 鞘翅）→ {@link #CHESTPLATE}</li>
         *     <li>Slimefun 頭顱材質盔甲（{@code PLAYER_HEAD} 且實作 {@code SlimefunArmorPiece} 或 {@code ProtectiveArmor}）→ {@link #HELMET}</li>
         * </ul>
         */
        public static @Nullable ArmorSlot fromSourceMaterial(
                @Nullable Material mat,
                boolean isSlimefunItem,
                boolean isSlimefunArmorOrProtective
        ) {
            ArmorSlot direct = fromArmorMaterial(mat);
            if (direct != null) {
                return direct;
            }
            if (!isSlimefunItem && mat == Material.ELYTRA) {
                return CHESTPLATE;
            }
            if (isSlimefunItem && mat == Material.PLAYER_HEAD && isSlimefunArmorOrProtective) {
                return HELMET;
            }
            return null;
        }
    }

    public enum SpecialArmorKind {
        NONE,
        HAZMAT_SET,
        BEE_SET,
        FARMER_SHOES,
        STOMPER_BOOTS,
        ENDER_BOOTS,
        LONG_FALL_BOOTS,
        SOLAR_HELMET,
        ELYTRA_CAP
    }

    public enum ValidationError {
        NONE,
        BASE_MISSING,
        BASE_NOT_VANILLA_ARMOR,
        BASE_IS_SLIMEFUN,
        SOURCE_MISSING,
        SOURCE_NOT_SLIMEFUN,
        SOURCE_NOT_ARMOR,
        SLOT_MISMATCH,
        SOURCE_BLACKLISTED,
        SOURCE_NO_SUPPORTED_EFFECT,
        SAME_EFFECT_ALREADY
    }

    /**
     * 寫入於原版裝備 PDC 中的銘刻元資料。
     */
    public record InscriptionData(
            String sourceId,
            String sourceDisplayName,
            @Nullable String setId
    ) {
        public boolean hasSet() {
            return setId != null && !setId.isBlank();
        }
    }

    /**
     * 銘刻前校驗結果（純資料，便於 GUI 預覽與離線測試）。
     */
    public record ValidationResult(
            boolean valid,
            ValidationError error,
            String message,
            @Nullable ArmorSlot slot,
            @Nullable String sourceId,
            @Nullable String sourceDisplayName,
            @Nullable String setId,
            @Nullable String effectSummary,
            boolean willOverwriteExisting,
            boolean willRemoveExistingElytra
    ) {
        public static ValidationResult fail(ValidationError error, String message) {
            return new ValidationResult(false, error, message, null, null, null, null, null, false, false);
        }

        public static ValidationResult ok(
                ArmorSlot slot,
                String sourceId,
                String sourceDisplayName,
                @Nullable String setId,
                String effectSummary,
                boolean willOverwrite
        ) {
            return ok(slot, sourceId, sourceDisplayName, setId, effectSummary, willOverwrite, false);
        }

        public static ValidationResult ok(
                ArmorSlot slot,
                String sourceId,
                String sourceDisplayName,
                @Nullable String setId,
                String effectSummary,
                boolean willOverwrite,
                boolean willRemoveExistingElytra
        ) {
            return new ValidationResult(true, ValidationError.NONE, "&a✔ 符合銘刻條件，可開始鑄魂",
                    slot, sourceId, sourceDisplayName, setId, effectSummary, willOverwrite, willRemoveExistingElytra);
        }
    }

    /**
     * 單座鑄魂銘刻核心的鎖定加工工作階段（支援斷電暫停、斷服持久化與防複製原子退料）。
     */
    public static final class ForgeSession {
        private final String blockKey;
        private final String worldName;
        private final int x;
        private final int y;
        private final int z;
        private UUID ownerUuid;
        private @Nullable ItemStack baseItem;
        private @Nullable ItemStack sourceItem;
        private @Nullable ItemStack outputItem;
        private int progressTicks;
        private int totalTicks;
        private boolean running;
        private boolean pausedNoPower;
        private volatile boolean dirty;

        public ForgeSession(
                String blockKey,
                String worldName,
                int x,
                int y,
                int z,
                UUID ownerUuid,
                @Nullable ItemStack baseItem,
                @Nullable ItemStack sourceItem,
                @Nullable ItemStack outputItem,
                int progressTicks,
                int totalTicks,
                boolean running
        ) {
            this.blockKey = blockKey;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.ownerUuid = ownerUuid;
            this.baseItem = (baseItem != null) ? baseItem.clone() : null;
            this.sourceItem = (sourceItem != null) ? sourceItem.clone() : null;
            this.outputItem = (outputItem != null) ? outputItem.clone() : null;
            this.progressTicks = Math.max(0, progressTicks);
            this.totalTicks = Math.max(1, totalTicks);
            this.running = running;
        }

        public String getBlockKey() { return blockKey; }
        public String getWorldName() { return worldName; }
        public int getX() { return x; }
        public int getY() { return y; }
        public int getZ() { return z; }
        public UUID getOwnerUuid() { return ownerUuid; }
        public void setOwnerUuid(UUID ownerUuid) { this.ownerUuid = ownerUuid; this.dirty = true; }

        public @Nullable ItemStack getBaseItem() { return baseItem != null ? baseItem.clone() : null; }
        public void setBaseItem(@Nullable ItemStack baseItem) {
            this.baseItem = (baseItem != null && !baseItem.getType().isAir()) ? baseItem.clone() : null;
            this.dirty = true;
        }

        public @Nullable ItemStack getSourceItem() { return sourceItem != null ? sourceItem.clone() : null; }
        public void setSourceItem(@Nullable ItemStack sourceItem) {
            this.sourceItem = (sourceItem != null && !sourceItem.getType().isAir()) ? sourceItem.clone() : null;
            this.dirty = true;
        }

        public @Nullable ItemStack getOutputItem() { return outputItem != null ? outputItem.clone() : null; }
        public void setOutputItem(@Nullable ItemStack outputItem) {
            this.outputItem = (outputItem != null && !outputItem.getType().isAir()) ? outputItem.clone() : null;
            this.dirty = true;
        }

        public int getProgressTicks() { return progressTicks; }
        public void setProgressTicks(int progressTicks) {
            this.progressTicks = Math.max(0, progressTicks);
            this.dirty = true;
        }

        public int getTotalTicks() { return totalTicks; }
        public void setTotalTicks(int totalTicks) {
            this.totalTicks = Math.max(1, totalTicks);
            this.dirty = true;
        }

        public boolean isRunning() { return running; }
        public void setRunning(boolean running) {
            this.running = running;
            this.dirty = true;
        }

        public boolean isPausedNoPower() { return pausedNoPower; }
        public void setPausedNoPower(boolean pausedNoPower) { this.pausedNoPower = pausedNoPower; }

        public boolean hasAnyItem() {
            return baseItem != null || sourceItem != null || outputItem != null;
        }

        public double progressRatio() {
            return Math.max(0.0, Math.min(1.0, (double) progressTicks / Math.max(1, totalTicks)));
        }

        public boolean isDirty() { return dirty; }
        public void clearDirty() { this.dirty = false; }

        public ForgeSession copySnapshot() {
            return new ForgeSession(
                    blockKey, worldName, x, y, z, ownerUuid,
                    baseItem, sourceItem, outputItem,
                    progressTicks, totalTicks, running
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

    public static boolean isElytraGliderSource(@Nullable String sourceId) {
        return sourceId != null && ELYTRA_GLIDER_SOURCE_ID.equalsIgnoreCase(sourceId.trim());
    }

    public static boolean isBlacklistedId(@Nullable String rawId, @Nullable Set<String> extraBlacklist) {
        if (rawId == null || rawId.isBlank()) {
            return false;
        }
        String upper = rawId.trim().toUpperCase(Locale.ROOT);
        if (DEFAULT_BLACKLIST_IDS.contains(upper)) {
            return true;
        }
        if (extraBlacklist != null && extraBlacklist.contains(upper)) {
            return true;
        }
        for (String token : BLACKLIST_ID_TOKENS) {
            if (upper.contains(token)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判斷擴充插件名稱或物品類別路徑是否位於自訂事件終局甲禁止銘刻黑名單（預設封鎖 SlimeTinker、FoxyMachines、Obsidian-Armor）。
     */
    public static boolean isBlacklistedAddon(
            @Nullable String addonName,
            @Nullable String className,
            @Nullable Set<String> extraBlacklistAddons
    ) {
        String normAddon = normalizeAddonToken(addonName);
        String lowerCls = (className != null) ? className.toLowerCase(Locale.ROOT) : "";

        for (String blocked : DEFAULT_BLACKLIST_ADDONS) {
            String normBlocked = normalizeAddonToken(blocked);
            if (!normBlocked.isEmpty()) {
                if (normAddon.equals(normBlocked) || lowerCls.contains(normBlocked)) {
                    return true;
                }
            }
        }
        if (extraBlacklistAddons != null) {
            for (String blocked : extraBlacklistAddons) {
                String normBlocked = normalizeAddonToken(blocked);
                if (!normBlocked.isEmpty()) {
                    if (normAddon.equals(normBlocked) || lowerCls.contains(normBlocked)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String normalizeAddonToken(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace("-", "").replace("_", "").replace(" ", "");
    }
}
