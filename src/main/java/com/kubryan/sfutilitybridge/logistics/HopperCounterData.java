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
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 漏斗計數器資料模型與 TileState PDC 序列化工具（#7）。
 * <ul>
 *     <li>以完全比對（{@code ItemStack.isSimilar}）統計各種類累計數量，上限 64 種，超出自動併入「其他」。</li>
 *     <li>精準區分活躍計數時間與暫停時間，重啟後自動無縫續算。</li>
 *     <li>純邏輯時間／產量／前 27 名合併計算方法可供離線單元測試安全驗證。</li>
 * </ul>
 */
public final class HopperCounterData {

    public static final int MAX_TRACKED_TYPES = 64;
    public static final int GUI_TYPE_SLOTS = 27;
    private static final byte SERIAL_VERSION = 1;

    private static final NumberFormat INT_FMT = NumberFormat.getIntegerInstance(Locale.US);
    private static final DecimalFormat RATE_FMT = new DecimalFormat("#,##0.#");

    public static final class TypeEntry {
        private final ItemStack sample; // 固定 amount = 1
        private long count;

        public TypeEntry(ItemStack sample, long count) {
            ItemStack normalized = sample.clone();
            normalized.setAmount(1);
            this.sample = normalized;
            this.count = Math.max(0L, count);
        }

        public ItemStack sample() {
            return sample.clone();
        }

        public long count() {
            return count;
        }

        public boolean matches(ItemStack other) {
            return other != null && sample.isSimilar(other);
        }

        public void add(long delta) {
            this.count += delta;
        }
    }

    public record TopSummary(
            List<Long> displayedCounts,
            boolean hasMergedOverflow,
            int mergedTypeCount,
            long mergedItemCount
    ) {
    }

    public static final class PdcKeys {
        public final NamespacedKey blob;

        public PdcKeys(org.bukkit.plugin.Plugin plugin) {
            this.blob = new NamespacedKey(plugin, "hc_data_blob");
        }
    }

    private boolean everStarted;
    private boolean active;
    private long accumulatedElapsedMs;
    private long activeSinceEpochMs;
    private long totalCount;
    private final List<TypeEntry> entries = new ArrayList<>();
    private int overflowTypeCount;
    private long overflowItemCount;
    private transient boolean dirty;

    public HopperCounterData() {
    }

    public boolean isEverStarted() {
        return everStarted;
    }

    public boolean isActive() {
        return active;
    }

    public long totalCount() {
        return totalCount;
    }

    public int trackedTypeCount() {
        return entries.size() + overflowTypeCount;
    }

    public int overflowTypeCount() {
        return overflowTypeCount;
    }

    public long overflowItemCount() {
        return overflowItemCount;
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markClean() {
        this.dirty = false;
    }

    public long elapsedMs(long nowEpochMs) {
        return computeElapsedMs(active, accumulatedElapsedMs, activeSinceEpochMs, nowEpochMs);
    }

    public double ratePerHour(long nowEpochMs) {
        return computeRatePerHour(totalCount, elapsedMs(nowEpochMs));
    }

    public void start(long nowEpochMs) {
        if (!active) {
            this.everStarted = true;
            this.active = true;
            this.activeSinceEpochMs = nowEpochMs;
            this.dirty = true;
        }
    }

    public void pause(long nowEpochMs) {
        if (active) {
            this.accumulatedElapsedMs = elapsedMs(nowEpochMs);
            this.activeSinceEpochMs = 0L;
            this.active = false;
            this.dirty = true;
        }
    }

    public void reset(long nowEpochMs) {
        this.totalCount = 0L;
        this.entries.clear();
        this.overflowTypeCount = 0;
        this.overflowItemCount = 0L;
        this.accumulatedElapsedMs = 0L;
        this.activeSinceEpochMs = this.active ? nowEpochMs : 0L;
        this.dirty = true;
    }

    public void recordItem(ItemStack item, int amount) {
        if (!active || item == null || item.getType().isAir() || amount <= 0) {
            return;
        }
        this.totalCount += amount;
        for (TypeEntry entry : entries) {
            if (entry.matches(item)) {
                entry.add(amount);
                this.dirty = true;
                return;
            }
        }
        if (entries.size() < MAX_TRACKED_TYPES) {
            entries.add(new TypeEntry(item, amount));
        } else {
            this.overflowItemCount += amount;
            if (this.overflowTypeCount == 0) {
                this.overflowTypeCount = 1;
            }
        }
        this.dirty = true;
    }

    public List<TypeEntry> sortedEntriesDescending() {
        List<TypeEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingLong(TypeEntry::count).reversed());
        return sorted;
    }

    // =========================================================================
    // TileState PDC 序列化（二進位封裝）
    // =========================================================================

    public static HopperCounterData readFromTilePdc(PersistentDataContainer pdc, PdcKeys keys) {
        if (pdc == null) {
            return null;
        }
        byte[] bytes = pdc.get(keys.blob, PersistentDataType.BYTE_ARRAY);
        if (bytes == null || bytes.length < 2) {
            return null;
        }
        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(bytes))) {
            byte ver = dis.readByte();
            if (ver != SERIAL_VERSION) {
                return null;
            }
            HopperCounterData data = new HopperCounterData();
            data.everStarted = dis.readBoolean();
            data.active = dis.readBoolean();
            data.accumulatedElapsedMs = Math.max(0L, dis.readLong());
            data.activeSinceEpochMs = Math.max(0L, dis.readLong());
            data.totalCount = Math.max(0L, dis.readLong());
            data.overflowTypeCount = Math.max(0, dis.readInt());
            data.overflowItemCount = Math.max(0L, dis.readLong());
            int entryCount = dis.readInt();
            if (entryCount < 0 || entryCount > MAX_TRACKED_TYPES) {
                entryCount = Math.max(0, Math.min(entryCount, MAX_TRACKED_TYPES));
            }
            for (int i = 0; i < entryCount; i++) {
                long count = Math.max(0L, dis.readLong());
                int len = dis.readInt();
                if (len <= 0 || len > 1_000_000) {
                    break;
                }
                byte[] itemBytes = dis.readNBytes(len);
                if (itemBytes.length != len) {
                    break;
                }
                try {
                    ItemStack restored = ItemStack.deserializeBytes(itemBytes);
                    if (!restored.getType().isAir()) {
                        data.entries.add(new TypeEntry(restored, count));
                    }
                } catch (Throwable ignored) {
                }
            }
            data.dirty = false;
            return data;
        } catch (IOException ignored) {
            return null;
        }
    }

    public void writeToTilePdc(PersistentDataContainer pdc, PdcKeys keys) {
        if (pdc == null) {
            return;
        }
        if (!everStarted) {
            pdc.remove(keys.blob);
            this.dirty = false;
            return;
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(baos)) {
            dos.writeByte(SERIAL_VERSION);
            dos.writeBoolean(everStarted);
            dos.writeBoolean(active);
            dos.writeLong(accumulatedElapsedMs);
            dos.writeLong(activeSinceEpochMs);
            dos.writeLong(totalCount);
            dos.writeInt(overflowTypeCount);
            dos.writeLong(overflowItemCount);
            int limit = Math.min(entries.size(), MAX_TRACKED_TYPES);
            dos.writeInt(limit);
            for (int i = 0; i < limit; i++) {
                TypeEntry entry = entries.get(i);
                byte[] itemBytes = entry.sample.serializeAsBytes();
                dos.writeLong(entry.count);
                dos.writeInt(itemBytes.length);
                dos.write(itemBytes);
            }
        } catch (IOException ignored) {
            return;
        }
        pdc.set(keys.blob, PersistentDataType.BYTE_ARRAY, baos.toByteArray());
        this.dirty = false;
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線單元測試安全驗證）
    // =========================================================================

    public static long computeElapsedMs(boolean active, long accumulatedMs, long activeSinceEpochMs, long nowEpochMs) {
        long base = Math.max(0L, accumulatedMs);
        if (active && activeSinceEpochMs > 0L && nowEpochMs > activeSinceEpochMs) {
            return base + (nowEpochMs - activeSinceEpochMs);
        }
        return base;
    }

    public static double computeRatePerHour(long totalCount, long elapsedMs) {
        if (totalCount <= 0L || elapsedMs <= 0L) {
            return 0.0D;
        }
        return (totalCount * 3_600_000.0D) / elapsedMs;
    }

    public static TopSummary summarizeTop27(List<Long> sortedDescendingCounts, int extraOverflowTypes, long extraOverflowItems) {
        List<Long> src = (sortedDescendingCounts == null) ? List.of() : sortedDescendingCounts;
        boolean needsMerge = src.size() > GUI_TYPE_SLOTS || extraOverflowItems > 0L || extraOverflowTypes > 0;
        if (!needsMerge) {
            return new TopSummary(List.copyOf(src), false, 0, 0L);
        }

        int individualLimit = Math.min(src.size(), GUI_TYPE_SLOTS - 1);
        List<Long> displayed = new ArrayList<>(individualLimit);
        for (int i = 0; i < individualLimit; i++) {
            displayed.add(src.get(i));
        }

        int mergedTypes = Math.max(0, src.size() - individualLimit) + Math.max(0, extraOverflowTypes);
        long mergedItems = Math.max(0L, extraOverflowItems);
        for (int i = individualLimit; i < src.size(); i++) {
            mergedItems += Math.max(0L, src.get(i));
        }
        return new TopSummary(displayed, true, mergedTypes, mergedItems);
    }

    public static String formatCount(long count) {
        synchronized (INT_FMT) {
            return INT_FMT.format(Math.max(0L, count));
        }
    }

    public static String formatRatePerHour(double rate) {
        if (rate <= 0.0D || Double.isNaN(rate) || Double.isInfinite(rate)) {
            return "0 個/時";
        }
        synchronized (RATE_FMT) {
            return RATE_FMT.format(rate) + " 個/時";
        }
    }

    public static String formatDuration(long elapsedMs) {
        long totalSec = Math.max(0L, elapsedMs / 1000L);
        long days = totalSec / 86400L;
        long hours = (totalSec % 86400L) / 3600L;
        long minutes = (totalSec % 3600L) / 60L;
        long seconds = totalSec % 60L;

        if (days > 0) {
            return days + " 天 " + hours + " 時 " + minutes + " 分";
        }
        if (hours > 0) {
            return hours + " 時 " + minutes + " 分 " + seconds + " 秒";
        }
        if (minutes > 0) {
            return minutes + " 分 " + seconds + " 秒";
        }
        return seconds + " 秒";
    }
}
