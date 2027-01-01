package com.kubryan.sfutilitybridge.storage;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ObjLongConsumer;

/**
 * 對標 AE2 模組 {@code StorageService} + {@code KeyCounter} + {@code CompositeStorage$InventoryCache} 的純邏輯快取引擎
 * （零 Bukkit 依賴，支援離線 JUnit 5 單元測試）：
 * <ul>
 *     <li>使用可變 {@code MutableLong} 累計總量，消除高頻加減時的 {@link Long} 裝箱配置。</li>
 *     <li>透過 {@link #applyEndpointDiff} 針對單一變動容器執行「新快照 − 舊快照 = Delta」增量同步，
 *         無須重掃網路內其他乾淨容器。</li>
 *     <li>同步維護「物品 Key → 實際持有該物品的容器端點清單」索引，支援 O(1) 定點提取。</li>
 *     <li>終端自身取物／存入時可透過 {@link #applyDirectDelta} 同步更新總表與該容器快照，零延遲且不弄髒其他容器。</li>
 * </ul>
 */
public final class StorageKeyCounter<K, E> {

    private static final class MutableLong {
        long value;

        MutableLong(long value) {
            this.value = value;
        }
    }

    private final Map<K, MutableLong> totals = new LinkedHashMap<>();
    private final Map<K, List<E>> keyEndpoints = new HashMap<>();
    private final Map<E, Map<K, Long>> endpointSnapshots = new IdentityHashMap<>();
    private long version = 0L;

    public long version() {
        return version;
    }

    public int keyCount() {
        return totals.size();
    }

    public boolean isEmpty() {
        return totals.isEmpty();
    }

    public long getAmount(K key) {
        MutableLong box = totals.get(key);
        return box != null ? box.value : 0L;
    }

    public @Nullable List<E> getEndpointsForKey(K key) {
        return keyEndpoints.get(key);
    }

    public Map<K, List<E>> copyEndpointIndexView() {
        Map<K, List<E>> copy = new HashMap<>(Math.max(16, (int) (keyEndpoints.size() / 0.75f) + 1));
        for (Map.Entry<K, List<E>> e : keyEndpoints.entrySet()) {
            copy.put(e.getKey(), List.copyOf(e.getValue()));
        }
        return copy;
    }

    public void forEachTotal(ObjLongConsumer<K> consumer) {
        for (Map.Entry<K, MutableLong> e : totals.entrySet()) {
            long val = e.getValue().value;
            if (val > 0L) {
                consumer.accept(e.getKey(), val);
            }
        }
    }

    public Map<K, Long> getEndpointSnapshot(E endpoint) {
        Map<K, Long> snap = endpointSnapshots.get(endpoint);
        return snap != null ? Collections.unmodifiableMap(snap) : Map.of();
    }

    /**
     * 將單一容器的最新掃描快照與先前快照比對，只把差值（Delta）套用進全網總表與端點索引。
     *
     * @return 若該容器內容確有變動則回傳 {@code true}
     */
    public boolean applyEndpointDiff(E endpoint, Map<K, Long> newSnapshot) {
        Map<K, Long> oldSnapshot = endpointSnapshots.get(endpoint);
        boolean changed = false;

        if (oldSnapshot == null || oldSnapshot.isEmpty()) {
            if (newSnapshot == null || newSnapshot.isEmpty()) {
                endpointSnapshots.put(endpoint, new LinkedHashMap<>(0));
                return false;
            }
            Map<K, Long> stored = new LinkedHashMap<>(Math.max(4, (int) (newSnapshot.size() / 0.75f) + 1));
            for (Map.Entry<K, Long> e : newSnapshot.entrySet()) {
                long amt = e.getValue() != null ? e.getValue() : 0L;
                if (amt <= 0L) continue;
                K key = e.getKey();
                stored.put(key, amt);
                addTotal(key, amt);
                addEndpointMembership(key, endpoint);
                changed = true;
            }
            endpointSnapshots.put(endpoint, stored);
            if (changed) version++;
            return changed;
        }

        // 1. 處理新快照中的所有鍵（新增或數量變動）
        Map<K, Long> stored = new LinkedHashMap<>(
                newSnapshot == null ? 0 : Math.max(4, (int) (newSnapshot.size() / 0.75f) + 1));
        if (newSnapshot != null) {
            for (Map.Entry<K, Long> e : newSnapshot.entrySet()) {
                long newVal = e.getValue() != null ? e.getValue() : 0L;
                if (newVal <= 0L) continue;
                K key = e.getKey();
                stored.put(key, newVal);
                Long oldObj = oldSnapshot.get(key);
                long oldVal = oldObj != null ? oldObj : 0L;
                if (oldVal == 0L) {
                    addTotal(key, newVal);
                    addEndpointMembership(key, endpoint);
                    changed = true;
                } else if (newVal != oldVal) {
                    addTotal(key, newVal - oldVal);
                    changed = true;
                }
            }
        }

        // 2. 處理舊快照中已消失的鍵
        for (Map.Entry<K, Long> e : oldSnapshot.entrySet()) {
            K key = e.getKey();
            if (!stored.containsKey(key)) {
                long oldVal = e.getValue() != null ? e.getValue() : 0L;
                if (oldVal > 0L) {
                    addTotal(key, -oldVal);
                    removeEndpointMembership(key, endpoint);
                    changed = true;
                }
            }
        }

        endpointSnapshots.put(endpoint, stored);
        if (changed) version++;
        return changed;
    }

    /**
     * 終端直接從某容器提取（delta < 0）或存入（delta > 0）後，同步套用增量至全網總表與該容器快照。
     */
    public void applyDirectDelta(E endpoint, K key, long delta) {
        if (endpoint == null || key == null || delta == 0L) {
            return;
        }
        Map<K, Long> snap = endpointSnapshots.computeIfAbsent(endpoint, k -> new LinkedHashMap<>());
        long oldVal = snap.getOrDefault(key, 0L);
        long newVal = Math.max(0L, oldVal + delta);
        long appliedDelta = newVal - oldVal;
        if (appliedDelta == 0L) {
            return;
        }
        if (newVal <= 0L) {
            snap.remove(key);
            removeEndpointMembership(key, endpoint);
        } else {
            snap.put(key, newVal);
            if (oldVal <= 0L) {
                addEndpointMembership(key, endpoint);
            }
        }
        addTotal(key, appliedDelta);
        version++;
    }

    /**
     * 當拓撲變更、某容器已脫離網路或被破壞時，將其殘餘快照自總表與端點索引乾淨扣除。
     */
    public boolean removeEndpoint(E endpoint) {
        Map<K, Long> oldSnapshot = endpointSnapshots.remove(endpoint);
        if (oldSnapshot == null || oldSnapshot.isEmpty()) {
            return false;
        }
        boolean changed = false;
        for (Map.Entry<K, Long> e : oldSnapshot.entrySet()) {
            long oldVal = e.getValue() != null ? e.getValue() : 0L;
            if (oldVal > 0L) {
                addTotal(e.getKey(), -oldVal);
                removeEndpointMembership(e.getKey(), endpoint);
                changed = true;
            }
        }
        if (changed) version++;
        return changed;
    }

    /**
     * 保留仍存在於 {@code activeEndpoints} 的容器快照，自動移除已脫離網路的舊容器。
     */
    public boolean retainOnlyEndpoints(Set<E> activeEndpoints) {
        List<E> toRemove = null;
        for (E existing : endpointSnapshots.keySet()) {
            if (!activeEndpoints.contains(existing)) {
                if (toRemove == null) toRemove = new ArrayList<>();
                toRemove.add(existing);
            }
        }
        if (toRemove == null) {
            return false;
        }
        boolean changed = false;
        for (E removed : toRemove) {
            changed |= removeEndpoint(removed);
        }
        return changed;
    }

    public void clear() {
        totals.clear();
        keyEndpoints.clear();
        endpointSnapshots.clear();
        version++;
    }

    private void addTotal(K key, long delta) {
        if (delta == 0L) return;
        MutableLong box = totals.get(key);
        if (box == null) {
            if (delta > 0L) {
                totals.put(key, new MutableLong(delta));
            }
            return;
        }
        long next = box.value + delta;
        if (next <= 0L) {
            totals.remove(key);
        } else {
            box.value = next;
        }
    }

    private void addEndpointMembership(K key, E endpoint) {
        List<E> list = keyEndpoints.computeIfAbsent(key, k -> new ArrayList<>(2));
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i) == endpoint) {
                return;
            }
        }
        list.add(endpoint);
    }

    private void removeEndpointMembership(K key, E endpoint) {
        List<E> list = keyEndpoints.get(key);
        if (list == null) return;
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) == endpoint) {
                list.remove(i);
                break;
            }
        }
        if (list.isEmpty()) {
            keyEndpoints.remove(key);
        }
    }
}
