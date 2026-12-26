package com.kubryan.sfutilitybridge.logistics;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 漏斗／發射器／投擲器過濾資料模型與 TileState／黏貼板 PDC 序列化工具（#6）。
 * 純邏輯方法不依賴 Bukkit Registry，確保離線單元測試安全。
 */
public final class HopperFilterData {

    public static final int MAX_SLOTS = 27;
    public static final int SLOTS_PER_TIER = 9;
    public static final int MAX_UPGRADE_LEVEL = 2; // 0->9, 1->18, 2->27
    private static final byte SERIAL_VERSION = 1;

    public enum FilterMode {
        WHITELIST("WHITELIST", "白名單"),
        BLACKLIST("BLACKLIST", "黑名單");

        private final String key;
        private final String displayName;

        FilterMode(String key, String displayName) {
            this.key = key;
            this.displayName = displayName;
        }

        public String key() {
            return key;
        }

        public String displayName() {
            return displayName;
        }

        public FilterMode toggle() {
            return this == WHITELIST ? BLACKLIST : WHITELIST;
        }

        public static FilterMode fromKey(String raw) {
            if (raw != null && raw.trim().equalsIgnoreCase("WHITELIST")) {
                return WHITELIST;
            }
            return BLACKLIST;
        }
    }

    /**
     * 樣本比對精度模式：
     * <ul>
     *     <li>{@link #EXACT}：完全比對（含附魔、耐久、命名與 Slimefun ID）。</li>
     *     <li>{@link #MATERIAL_ONLY}：僅比對原版材質（忽略耐久／附魔／命名），但涉及 Slimefun 自訂物品時仍強制退回完全比對，避免誤吸機器產物。</li>
     *     <li>{@link #SLIMEFUN_ID}：依 Slimefun ID 比對（同 Slimefun ID 即命中，忽略電池充能、靈魂瓶擊殺數、Gastronomicon 品質與 SlimeTinker 耐久經驗）。</li>
     * </ul>
     */
    public enum MatchMode {
        EXACT("EXACT", "完全比對"),
        MATERIAL_ONLY("MATERIAL_ONLY", "僅比對材質"),
        SLIMEFUN_ID("SLIMEFUN_ID", "依黏液 ID 比對");

        private final String key;
        private final String displayName;

        MatchMode(String key, String displayName) {
            this.key = key;
            this.displayName = displayName;
        }

        public String key() {
            return key;
        }

        public String displayName() {
            return displayName;
        }

        public MatchMode toggle() {
            return switch (this) {
                case EXACT -> MATERIAL_ONLY;
                case MATERIAL_ONLY -> SLIMEFUN_ID;
                case SLIMEFUN_ID -> EXACT;
            };
        }

        public static MatchMode fromKey(String raw) {
            if (raw != null) {
                String trimmed = raw.trim();
                if (trimmed.equalsIgnoreCase("MATERIAL_ONLY")) {
                    return MATERIAL_ONLY;
                }
                if (trimmed.equalsIgnoreCase("SLIMEFUN_ID")) {
                    return SLIMEFUN_ID;
                }
            }
            return EXACT;
        }
    }

    public enum FilterBlockKind {
        HOPPER("HOPPER", "漏斗"),
        DISPENSER_DROPPER("DISPENSER_DROPPER", "發射器／投擲器");

        private final String key;
        private final String groupLabel;

        FilterBlockKind(String key, String groupLabel) {
            this.key = key;
            this.groupLabel = groupLabel;
        }

        public String key() {
            return key;
        }

        public String groupLabel() {
            return groupLabel;
        }

        public static FilterBlockKind fromKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            for (FilterBlockKind k : values()) {
                if (k.key.equals(upper)) {
                    return k;
                }
            }
            return null;
        }

        public static FilterBlockKind fromMaterialName(String materialName) {
            if (materialName == null) {
                return null;
            }
            return switch (materialName.toUpperCase(Locale.ROOT)) {
                case "HOPPER" -> HOPPER;
                case "DISPENSER", "DROPPER" -> DISPENSER_DROPPER;
                default -> null;
            };
        }

        public static String specificBlockLabel(String materialName) {
            if (materialName == null) {
                return "容器";
            }
            return switch (materialName.toUpperCase(Locale.ROOT)) {
                case "HOPPER" -> "漏斗";
                case "DISPENSER" -> "發射器";
                case "DROPPER" -> "投擲器";
                default -> materialName;
            };
        }
    }

    public record ClipboardPayload(
            FilterBlockKind kind,
            FilterMode mode,
            MatchMode matchMode,
            boolean blockPush,
            List<ItemStack> samples
    ) {
        public ClipboardPayload {
            mode = (mode != null) ? mode : FilterMode.BLACKLIST;
            matchMode = (matchMode != null) ? matchMode : MatchMode.EXACT;
        }

        public int sampleCount() {
            return samples == null ? 0 : samples.size();
        }
    }

    private final FilterMode mode;
    private final MatchMode matchMode;
    private final boolean blockPush;
    private final int upgradeLevel;
    private final ItemStack[] samples; // 固定長度 27，非空元素數量正規化為 1

    public HopperFilterData(FilterMode mode, boolean blockPush, int upgradeLevel, ItemStack[] samples) {
        this(mode, MatchMode.EXACT, blockPush, upgradeLevel, samples);
    }

    public HopperFilterData(
            FilterMode mode,
            MatchMode matchMode,
            boolean blockPush,
            int upgradeLevel,
            ItemStack[] samples
    ) {
        this.mode = (mode != null) ? mode : FilterMode.BLACKLIST;
        this.matchMode = (matchMode != null) ? matchMode : MatchMode.EXACT;
        this.blockPush = blockPush;
        this.upgradeLevel = clampUpgradeLevel(upgradeLevel);
        this.samples = new ItemStack[MAX_SLOTS];
        if (samples != null) {
            int limit = Math.min(samples.length, unlockedSlots());
            for (int i = 0; i < limit; i++) {
                ItemStack s = samples[i];
                if (s != null && !s.getType().isAir()) {
                    ItemStack normalized = s.clone();
                    normalized.setAmount(1);
                    this.samples[i] = normalized;
                }
            }
        }
    }

    public static HopperFilterData createDefault() {
        return new HopperFilterData(FilterMode.BLACKLIST, MatchMode.EXACT, true, 0, new ItemStack[MAX_SLOTS]);
    }

    public FilterMode mode() {
        return mode;
    }

    public MatchMode matchMode() {
        return matchMode;
    }

    public boolean blockPush() {
        return blockPush;
    }

    public int upgradeLevel() {
        return upgradeLevel;
    }

    public int unlockedSlots() {
        return unlockedSlotsForLevel(upgradeLevel);
    }

    public ItemStack getSample(int slot) {
        if (slot < 0 || slot >= unlockedSlots()) {
            return null;
        }
        ItemStack s = samples[slot];
        return s == null ? null : s.clone();
    }

    public int sampleCount() {
        int count = 0;
        int limit = unlockedSlots();
        for (int i = 0; i < limit; i++) {
            if (samples[i] != null && !samples[i].getType().isAir()) {
                count++;
            }
        }
        return count;
    }

    public List<ItemStack> nonEmptySamples() {
        List<ItemStack> list = new ArrayList<>();
        int limit = unlockedSlots();
        for (int i = 0; i < limit; i++) {
            if (samples[i] != null && !samples[i].getType().isAir()) {
                list.add(samples[i].clone());
            }
        }
        return list;
    }

    public boolean containsSimilar(ItemStack candidate) {
        if (candidate == null || candidate.getType().isAir()) {
            return false;
        }
        int limit = unlockedSlots();
        for (int i = 0; i < limit; i++) {
            ItemStack s = samples[i];
            if (s != null && s.isSimilar(candidate)) {
                return true;
            }
        }
        return false;
    }

    public boolean containsMatch(ItemStack candidate) {
        if (candidate == null || candidate.getType().isAir()) {
            return false;
        }
        if (matchMode == MatchMode.EXACT) {
            return containsSimilar(candidate);
        }
        String candidateSfId = resolveSlimefunId(candidate);
        int limit = unlockedSlots();
        for (int i = 0; i < limit; i++) {
            ItemStack s = samples[i];
            if (s == null || s.getType().isAir()) {
                continue;
            }
            boolean exactSimilar = s.isSimilar(candidate);
            boolean sameMaterial = s.getType() == candidate.getType();
            String sampleSfId = resolveSlimefunId(s);
            if (evaluateMatch(matchMode, exactSimilar, sameMaterial, sampleSfId, candidateSfId)) {
                return true;
            }
        }
        return false;
    }

    private static String resolveSlimefunId(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        try {
            io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem sf =
                    io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(item);
            return sf != null ? sf.getId() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 依目前比對模式（完全／僅比對材質）與白／黑名單判定此物品是否符合過濾規則。
     */
    public boolean allows(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        return evaluateRule(mode, containsMatch(item));
    }

    public HopperFilterData withMode(FilterMode nextMode) {
        return new HopperFilterData(nextMode, matchMode, blockPush, upgradeLevel, copySamplesArray());
    }

    public HopperFilterData withMatchMode(MatchMode nextMatchMode) {
        return new HopperFilterData(mode, nextMatchMode, blockPush, upgradeLevel, copySamplesArray());
    }

    public HopperFilterData withBlockPush(boolean nextBlockPush) {
        return new HopperFilterData(mode, matchMode, nextBlockPush, upgradeLevel, copySamplesArray());
    }

    public HopperFilterData withUpgradeLevel(int nextLevel) {
        return new HopperFilterData(mode, matchMode, blockPush, clampUpgradeLevel(nextLevel), copySamplesArray());
    }

    public HopperFilterData withSampleAt(int slot, ItemStack sample) {
        ItemStack[] copy = copySamplesArray();
        if (slot >= 0 && slot < unlockedSlots()) {
            if (sample == null || sample.getType().isAir()) {
                copy[slot] = null;
            } else {
                ItemStack normalized = sample.clone();
                normalized.setAmount(1);
                copy[slot] = normalized;
            }
        }
        return new HopperFilterData(mode, matchMode, blockPush, upgradeLevel, copy);
    }

    public int firstEmptyUnlockedSlot() {
        int limit = unlockedSlots();
        for (int i = 0; i < limit; i++) {
            if (samples[i] == null || samples[i].getType().isAir()) {
                return i;
            }
        }
        return -1;
    }

    public HopperFilterData withClearedSamples() {
        return new HopperFilterData(mode, matchMode, blockPush, upgradeLevel, new ItemStack[MAX_SLOTS]);
    }

    /**
     * 套用黏貼板內容（覆蓋模式、比對精度、推入切換與清單樣本，保留目標既有升級等級）。
     */
    public HopperFilterData withClipboardApplied(ClipboardPayload payload) {
        ItemStack[] next = new ItemStack[MAX_SLOTS];
        int limit = unlockedSlots();
        List<ItemStack> src = payload.samples();
        int idx = 0;
        for (ItemStack item : src) {
            if (idx >= limit) {
                break;
            }
            if (item != null && !item.getType().isAir()) {
                ItemStack normalized = item.clone();
                normalized.setAmount(1);
                next[idx++] = normalized;
            }
        }
        return new HopperFilterData(payload.mode(), payload.matchMode(), payload.blockPush(), upgradeLevel, next);
    }

    private ItemStack[] copySamplesArray() {
        ItemStack[] copy = new ItemStack[MAX_SLOTS];
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (samples[i] != null) {
                copy[i] = samples[i].clone();
            }
        }
        return copy;
    }

    // =========================================================================
    // TileState 與黏貼板 PDC 讀寫
    // =========================================================================

    public static final class PdcKeys {
        public final NamespacedKey configured;
        public final NamespacedKey mode;
        public final NamespacedKey matchMode;
        public final NamespacedKey blockPush;
        public final NamespacedKey upgradeLevel;
        public final NamespacedKey samplesBlob;

        public final NamespacedKey clipKind;
        public final NamespacedKey clipMode;
        public final NamespacedKey clipMatchMode;
        public final NamespacedKey clipBlockPush;
        public final NamespacedKey clipSamplesBlob;

        public PdcKeys(org.bukkit.plugin.Plugin plugin) {
            this.configured = new NamespacedKey(plugin, "hf_configured");
            this.mode = new NamespacedKey(plugin, "hf_mode");
            this.matchMode = new NamespacedKey(plugin, "hf_match_mode");
            this.blockPush = new NamespacedKey(plugin, "hf_block_push");
            this.upgradeLevel = new NamespacedKey(plugin, "hf_upgrade_level");
            this.samplesBlob = new NamespacedKey(plugin, "hf_samples");

            this.clipKind = new NamespacedKey(plugin, "hf_clip_kind");
            this.clipMode = new NamespacedKey(plugin, "hf_clip_mode");
            this.clipMatchMode = new NamespacedKey(plugin, "hf_clip_match_mode");
            this.clipBlockPush = new NamespacedKey(plugin, "hf_clip_block_push");
            this.clipSamplesBlob = new NamespacedKey(plugin, "hf_clip_samples");
        }
    }

    public static boolean hasFilterPdc(PersistentDataContainer pdc, PdcKeys keys) {
        return pdc != null && pdc.getOrDefault(keys.configured, PersistentDataType.BYTE, (byte) 0) == (byte) 1;
    }

    public static HopperFilterData readFromTilePdc(PersistentDataContainer pdc, PdcKeys keys) {
        if (!hasFilterPdc(pdc, keys)) {
            return null;
        }
        FilterMode m = FilterMode.fromKey(pdc.get(keys.mode, PersistentDataType.STRING));
        MatchMode mm = MatchMode.fromKey(pdc.get(keys.matchMode, PersistentDataType.STRING));
        boolean push = pdc.getOrDefault(keys.blockPush, PersistentDataType.BYTE, (byte) 1) != (byte) 0;
        int lv = clampUpgradeLevel(pdc.getOrDefault(keys.upgradeLevel, PersistentDataType.INTEGER, 0));
        byte[] blob = pdc.get(keys.samplesBlob, PersistentDataType.BYTE_ARRAY);
        ItemStack[] arr = deserializeSlotArray(blob);
        return new HopperFilterData(m, mm, push, lv, arr);
    }

    public void writeToTilePdc(PersistentDataContainer pdc, PdcKeys keys) {
        pdc.set(keys.configured, PersistentDataType.BYTE, (byte) 1);
        pdc.set(keys.mode, PersistentDataType.STRING, mode.key());
        pdc.set(keys.matchMode, PersistentDataType.STRING, matchMode.key());
        pdc.set(keys.blockPush, PersistentDataType.BYTE, (byte) (blockPush ? 1 : 0));
        pdc.set(keys.upgradeLevel, PersistentDataType.INTEGER, upgradeLevel);
        pdc.set(keys.samplesBlob, PersistentDataType.BYTE_ARRAY, serializeSlotArray(samples, unlockedSlots()));
    }

    public static ClipboardPayload readClipboard(PersistentDataContainer pdc, PdcKeys keys) {
        if (pdc == null) {
            return null;
        }
        FilterBlockKind kind = FilterBlockKind.fromKey(pdc.get(keys.clipKind, PersistentDataType.STRING));
        if (kind == null) {
            return null;
        }
        FilterMode mode = FilterMode.fromKey(pdc.get(keys.clipMode, PersistentDataType.STRING));
        MatchMode matchMode = MatchMode.fromKey(pdc.get(keys.clipMatchMode, PersistentDataType.STRING));
        boolean push = pdc.getOrDefault(keys.clipBlockPush, PersistentDataType.BYTE, (byte) 1) != (byte) 0;
        byte[] blob = pdc.get(keys.clipSamplesBlob, PersistentDataType.BYTE_ARRAY);
        ItemStack[] arr = deserializeSlotArray(blob);
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack s : arr) {
            if (s != null && !s.getType().isAir()) {
                items.add(s);
            }
        }
        return new ClipboardPayload(kind, mode, matchMode, push, items);
    }

    public static void writeClipboard(PersistentDataContainer pdc, PdcKeys keys, ClipboardPayload payload) {
        pdc.set(keys.clipKind, PersistentDataType.STRING, payload.kind().key());
        pdc.set(keys.clipMode, PersistentDataType.STRING, payload.mode().key());
        pdc.set(keys.clipMatchMode, PersistentDataType.STRING, payload.matchMode().key());
        pdc.set(keys.clipBlockPush, PersistentDataType.BYTE, (byte) (payload.blockPush() ? 1 : 0));
        ItemStack[] arr = new ItemStack[MAX_SLOTS];
        int i = 0;
        for (ItemStack item : payload.samples()) {
            if (i >= MAX_SLOTS) break;
            if (item != null && !item.getType().isAir()) {
                ItemStack normalized = item.clone();
                normalized.setAmount(1);
                arr[i++] = normalized;
            }
        }
        pdc.set(keys.clipSamplesBlob, PersistentDataType.BYTE_ARRAY, serializeSlotArray(arr, MAX_SLOTS));
    }

    public static void clearClipboard(PersistentDataContainer pdc, PdcKeys keys) {
        pdc.remove(keys.clipKind);
        pdc.remove(keys.clipMode);
        pdc.remove(keys.clipMatchMode);
        pdc.remove(keys.clipBlockPush);
        pdc.remove(keys.clipSamplesBlob);
    }

    private static byte[] serializeSlotArray(ItemStack[] arr, int limit) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeByte(SERIAL_VERSION);
            int count = 0;
            int bound = Math.min(arr.length, limit);
            for (int i = 0; i < bound; i++) {
                if (arr[i] != null && !arr[i].getType().isAir()) {
                    count++;
                }
            }
            dos.writeByte(count);
            for (int i = 0; i < bound; i++) {
                ItemStack item = arr[i];
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                byte[] itemBytes = item.serializeAsBytes();
                dos.writeByte(i);
                dos.writeInt(itemBytes.length);
                dos.write(itemBytes);
            }
        } catch (IOException ignored) {
        }
        return baos.toByteArray();
    }

    private static ItemStack[] deserializeSlotArray(byte[] blob) {
        ItemStack[] result = new ItemStack[MAX_SLOTS];
        if (blob == null || blob.length < 2) {
            return result;
        }
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(blob))) {
            byte ver = dis.readByte();
            if (ver != SERIAL_VERSION) {
                return result;
            }
            int count = Byte.toUnsignedInt(dis.readByte());
            for (int i = 0; i < count; i++) {
                int slot = Byte.toUnsignedInt(dis.readByte());
                int len = dis.readInt();
                if (len <= 0 || len > 1_000_000) {
                    break;
                }
                byte[] bytes = dis.readNBytes(len);
                if (bytes.length != len) {
                    break;
                }
                if (slot < MAX_SLOTS) {
                    try {
                        ItemStack restored = ItemStack.deserializeBytes(bytes);
                        if (!restored.getType().isAir()) {
                            restored.setAmount(1);
                            result[slot] = restored;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
        }
        return result;
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線單元測試安全呼叫）
    // =========================================================================

    public static int clampUpgradeLevel(int raw) {
        return Math.max(0, Math.min(MAX_UPGRADE_LEVEL, raw));
    }

    public static int unlockedSlotsForLevel(int upgradeLevel) {
        return (clampUpgradeLevel(upgradeLevel) + 1) * SLOTS_PER_TIER;
    }

    public static boolean canUpgrade(int currentLevel) {
        return clampUpgradeLevel(currentLevel) < MAX_UPGRADE_LEVEL;
    }

    public static boolean evaluateRule(FilterMode mode, boolean matchedSample) {
        FilterMode m = (mode != null) ? mode : FilterMode.WHITELIST;
        return m == FilterMode.WHITELIST ? matchedSample : !matchedSample;
    }

    /**
     * 純邏輯樣本比對規則（向下相容 5 參數重載）：
     * <ul>
     *     <li>{@link MatchMode#EXACT}：僅在 {@code exactSimilar} 為真時成立。</li>
     *     <li>{@link MatchMode#MATERIAL_ONLY}：若任一方為 Slimefun 自訂物品仍強制退回 {@code exactSimilar}，否則同原版材質即成立。</li>
     *     <li>{@link MatchMode#SLIMEFUN_ID}：請使用 6 參數重載傳入 Slimefun ID；此重載下退回 {@code exactSimilar}。</li>
     * </ul>
     */
    public static boolean evaluateMatch(
            MatchMode matchMode,
            boolean exactSimilar,
            boolean sameMaterial,
            boolean sampleIsSlimefun,
            boolean candidateIsSlimefun
    ) {
        MatchMode mm = (matchMode != null) ? matchMode : MatchMode.EXACT;
        if (mm == MatchMode.MATERIAL_ONLY && !sampleIsSlimefun && !candidateIsSlimefun) {
            return sameMaterial;
        }
        return exactSimilar;
    }

    /**
     * 完整樣本比對規則（支援第 3 種 {@link MatchMode#SLIMEFUN_ID} 忽略動態 Lore／充能／耐久／品質比對）：
     * <ul>
     *     <li>{@link MatchMode#EXACT}：嚴格 {@code exactSimilar}。</li>
     *     <li>{@link MatchMode#MATERIAL_ONLY}：純原版同材質即命中；任一方為 Slimefun 退回 {@code exactSimilar}。</li>
     *     <li>{@link MatchMode#SLIMEFUN_ID}：雙方皆為 Slimefun 且 ID 相同即命中（忽略充能／耐久／品質）；雙方皆為原版退回 {@code exactSimilar}；一原版一黏液永不命中。</li>
     * </ul>
     */
    public static boolean evaluateMatch(
            MatchMode matchMode,
            boolean exactSimilar,
            boolean sameMaterial,
            String sampleSlimefunId,
            String candidateSlimefunId
    ) {
        MatchMode mm = (matchMode != null) ? matchMode : MatchMode.EXACT;
        boolean sampleIsSf = sampleSlimefunId != null && !sampleSlimefunId.isBlank();
        boolean candidateIsSf = candidateSlimefunId != null && !candidateSlimefunId.isBlank();
        if (mm == MatchMode.SLIMEFUN_ID) {
            if (sampleIsSf && candidateIsSf) {
                return sampleSlimefunId.equalsIgnoreCase(candidateSlimefunId);
            }
            if (sampleIsSf != candidateIsSf) {
                return false;
            }
            return exactSimilar;
        }
        return evaluateMatch(mm, exactSimilar, sameMaterial, sampleIsSf, candidateIsSf);
    }

    /**
     * 判斷容器間移動是否應套用過濾規則：
     * - 主動吸入（initiator == destination）一律依清單過濾
     * - 上游推入（initiator != destination）依 blockPush 設定決定
     */
    public static boolean shouldFilterMove(boolean isInitiatorDestination, boolean blockPush) {
        return isInitiatorDestination || blockPush;
    }

    public enum PasteCheckResult {
        OK,
        EMPTY_CLIPBOARD,
        KIND_MISMATCH,
        INSUFFICIENT_SLOTS
    }

    public static PasteCheckResult checkClipboardPaste(
            FilterBlockKind clipKind,
            FilterBlockKind targetKind,
            int clipSampleCount,
            int targetUnlockedSlots
    ) {
        if (clipKind == null) {
            return PasteCheckResult.EMPTY_CLIPBOARD;
        }
        if (targetKind == null || clipKind != targetKind) {
            return PasteCheckResult.KIND_MISMATCH;
        }
        if (clipSampleCount > targetUnlockedSlots) {
            return PasteCheckResult.INSUFFICIENT_SLOTS;
        }
        return PasteCheckResult.OK;
    }

    public static List<String> buildClipboardLore(
            FilterBlockKind kind,
            FilterMode mode,
            boolean blockPush,
            List<String> itemDisplayNames
    ) {
        return buildClipboardLore(kind, mode, MatchMode.EXACT, blockPush, itemDisplayNames);
    }

    public static List<String> buildClipboardLore(
            FilterBlockKind kind,
            FilterMode mode,
            MatchMode matchMode,
            boolean blockPush,
            List<String> itemDisplayNames
    ) {
        if (kind == null) {
            return List.of(
                    "&7複製並快速套用漏斗／發射器／投擲器過濾設定",
                    "&8狀態：&7未複製任何設定",
                    "",
                    "&e▸ 蹲下右鍵目標：&f複製該方塊過濾設定",
                    "&e▸ 右鍵目標：&f貼上已複製設定",
                    "&e▸ 右鍵空氣：&f清空黏貼板",
                    "&8※ 僅主手有效；漏斗與發射器／投擲器不可跨類貼上"
            );
        }
        MatchMode mm = (matchMode != null) ? matchMode : MatchMode.EXACT;
        List<String> lines = new ArrayList<>();
        lines.add("&7種類：&b" + kind.groupLabel());
        lines.add("&7模式：" + (mode == FilterMode.WHITELIST ? "&a白名單" : "&c黑名單")
                + " &8| &7比對：" + (mm == MatchMode.MATERIAL_ONLY ? "&d僅比對材質" : "&f完全比對"));
        lines.add("&7上游推入：" + (blockPush ? "&c擋下" : "&a放行"));
        int total = itemDisplayNames == null ? 0 : itemDisplayNames.size();
        lines.add("&7清單項目：&e" + total + " 項");
        if (total > 0) {
            int shown = Math.min(total, 10);
            for (int i = 0; i < shown; i++) {
                lines.add("&8  • &f" + itemDisplayNames.get(i));
            }
            if (total > shown) {
                lines.add("&8  …等共 " + total + " 項");
            }
        } else {
            lines.add("&8  （空清單）");
        }
        lines.add("");
        lines.add("&e▸ 右鍵目標：&f貼上設定 &8（格數不覆蓋）");
        lines.add("&e▸ 右鍵空氣：&f清空黏貼板");
        return lines;
    }

    @Override
    public String toString() {
        return "HopperFilterData{mode=" + mode + ", matchMode=" + matchMode + ", blockPush=" + blockPush
                + ", lv=" + upgradeLevel + ", count=" + sampleCount()
                + ", slots=" + Arrays.stream(samples).filter(s -> s != null).count() + "}";
    }
}
