package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.slimeae.SlimeAEBridge;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * SFU 五大自動化機器（粉碎磨坊、農牧機、農場管理器、區塊破壞器、纜車貨運站）共用的相鄰容器橋接器：
 * <p>
 * 統一複用 {@link SlimefunAddonStorageAdapter} 與 {@link VanillaContainerAdapter}，讓機器旁貼的
 * <b>蓬鬆科技大木桶、無盡擴充儲存單元、Networks 量子儲存、SimpleStorage／黏液多格箱與原版箱／木桶／界伏盒</b>
 * 皆可享有四階段防污染寫入、強制防溢出銷毀（Anti-Void-Excess）與無損抽料能力。
 */
public final class AdjacentStorageBridge {

    private static volatile VanillaContainerAdapter vanillaAdapter;
    private static final @Nullable java.lang.reflect.Method STORAGE_CACHE_HAS_BLOCK;

    static {
        java.lang.reflect.Method m = null;
        try {
            Class<?> util = Class.forName("com.xzavier0722.mc.plugin.slimefun4.storage.util.StorageCacheUtils");
            m = util.getMethod("hasBlock", org.bukkit.Location.class);
        } catch (Throwable ignored) {
        }
        STORAGE_CACHE_HAS_BLOCK = m;
    }

    private AdjacentStorageBridge() {
    }

    /**
     * 離線可測之端點操作介面（生產環境橋接 {@link StorageEndpoint}，單元測試零 Bukkit Registry 依賴）。
     */
    public interface GenericEndpoint<T> {
        StorageEndpoint.EndpointKind kind();
        int usedSlots();
        int totalSlots();
        boolean isEmptyBulk();
        boolean matchesNonEmptyBulk(T candidate);
        @Nullable T insertIntoExisting(T remaining);
        @Nullable T insertIntoEmpty(T remaining);
        Map<T, Long> snapshotItems();
        int extract(T template, int requestedAmount, List<T> extractedOut);
    }

    private static VanillaContainerAdapter getVanillaAdapter() {
        VanillaContainerAdapter local = vanillaAdapter;
        if (local == null) {
            local = new VanillaContainerAdapter();
            vanillaAdapter = local;
        }
        return local;
    }

    /**
     * 解析單一方塊對應之所有可用儲存端點（優先判定 Slimefun 擴充儲物，防止把蓬鬆木桶誤當原版木桶讀寫）。
     */
    public static List<StorageEndpoint> resolveEndpoints(@Nullable SFUtilityBridge plugin, @Nullable Block block) {
        if (block == null || block.getType().isAir()) {
            return List.of();
        }
        // 1. 優先透過 SlimefunAddonStorageAdapter 識別（蓬鬆桶／無盡儲存／量子儲存／黏液多格箱）
        if (plugin != null && plugin.getStorageNetworkManager() != null) {
            SlimefunAddonStorageAdapter sfAdapter = plugin.getStorageNetworkManager().getSlimefunAddonAdapter();
            if (sfAdapter != null && sfAdapter.supports(block)) {
                List<StorageEndpoint> sfEndpoints = sfAdapter.getEndpoints(block);
                if (!sfEndpoints.isEmpty()) {
                    return sfEndpoints;
                }
            }
        }
        // 1b. SlimeAE ME 介面（僅對活躍且掛有真實硬碟存儲元件之 ME 網路開放，完全尊重 AE2 規則）
        StorageEndpoint meEndpoint = SlimeAEBridge.resolveMeInterfaceEndpoint(block);
        if (meEndpoint != null) {
            return List.of(meEndpoint);
        }
        // 2. 純原版容器（嚴格排除掛有 Slimefun BlockStorage 的機器方塊）
        VanillaContainerAdapter vanilla = getVanillaAdapter();
        if (vanilla.supports(block) && !hasSlimefunBlockData(block)) {
            return vanilla.getEndpoints(block);
        }
        return List.of();
    }

    /**
     * 判斷單一方塊是否為本橋接器支援的儲存容器（原版或黏液擴充儲物）。
     */
    public static boolean isSupportedStorageBlock(@Nullable SFUtilityBridge plugin, @Nullable Block block) {
        return !resolveEndpoints(plugin, block).isEmpty();
    }

    /**
     * 跨多個相鄰容器執行四階段安全寫入（嚴格防大桶誤配對與防溢出銷毀）：
     * <ol>
     *     <li>已配對且尚有安全餘量的非空大桶（蓬鬆／無盡／量子）</li>
     *     <li>多格容器（原版箱／黏液多格箱）既有同類未滿堆疊</li>
     *     <li>多格容器空格</li>
     *     <li>若 {@code allowEmptyBulk} 為 true，最後才進完全空著的大容量桶</li>
     * </ol>
     *
     * @return 無法存入的剩餘物品；若全數存入回傳 {@code null}
     */
    public static @Nullable ItemStack pushToBlocks(
            @Nullable SFUtilityBridge plugin,
            Iterable<Block> candidateBlocks,
            @Nullable ItemStack toInsert,
            @Nullable Predicate<Block> accessGuard,
            boolean allowEmptyBulk
    ) {
        if (candidateBlocks == null || isEmptyStack(toInsert)) {
            return null;
        }
        List<StorageEndpoint> endpoints = new ArrayList<>();
        for (Block block : candidateBlocks) {
            if (block == null) continue;
            if (accessGuard != null && !accessGuard.test(block)) continue;
            endpoints.addAll(resolveEndpoints(plugin, block));
        }
        if (endpoints.isEmpty()) {
            return toInsert.clone();
        }
        return pushAcrossEndpoints(endpoints, toInsert, allowEmptyBulk);
    }

    public static @Nullable ItemStack pushAcrossEndpoints(
            List<StorageEndpoint> endpoints,
            @Nullable ItemStack toInsert,
            boolean allowEmptyBulk
    ) {
        if (isEmptyStack(toInsert)) {
            return null;
        }
        if (endpoints == null || endpoints.isEmpty()) {
            return toInsert.clone();
        }
        List<GenericEndpoint<ItemStack>> wrapped = wrapEndpoints(endpoints);
        return distributeFourPhase(wrapped, toInsert.clone(), AdjacentStorageBridge::isEmptyStack, allowEmptyBulk);
    }

    /**
     * 核心四階段安全寫入演算法（生產與離線單元測試共用同一份實作）。
     */
    public static <T> @Nullable T distributeFourPhase(
            List<? extends GenericEndpoint<T>> endpoints,
            @Nullable T toInsert,
            Predicate<T> isEmpty,
            boolean allowEmptyBulk
    ) {
        if (toInsert == null || isEmpty.test(toInsert)) {
            return null;
        }
        if (endpoints == null || endpoints.isEmpty()) {
            return toInsert;
        }
        T remaining = toInsert;

        // Phase 1: 已配對的非空大容量桶（安全截斷於剩餘容量，絕不觸發虛空銷毀）
        for (GenericEndpoint<T> ep : endpoints) {
            if (isEmpty.test(remaining)) return null;
            if (ep.kind() != StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            if (!ep.matchesNonEmptyBulk(remaining)) continue;
            remaining = ep.insertIntoExisting(remaining);
        }

        // Phase 2: 多格容器既有未滿堆疊
        for (GenericEndpoint<T> ep : endpoints) {
            if (isEmpty.test(remaining)) return null;
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            remaining = ep.insertIntoExisting(remaining);
        }

        // Phase 3: 多格容器空格
        for (GenericEndpoint<T> ep : endpoints) {
            if (isEmpty.test(remaining)) return null;
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) continue;
            remaining = ep.insertIntoEmpty(remaining);
        }

        // Phase 4: 空大容量桶後備
        if (allowEmptyBulk && !isEmpty.test(remaining)) {
            for (GenericEndpoint<T> ep : endpoints) {
                if (isEmpty.test(remaining)) return null;
                if (ep.kind() != StorageEndpoint.EndpointKind.BULK_BARREL) continue;
                if (!ep.isEmptyBulk()) continue;
                remaining = ep.insertIntoEmpty(remaining);
            }
        }

        return isEmpty.test(remaining) ? null : remaining;
    }

    /**
     * 檢查指定方塊是否尚有餘量可接收任一候選掉落物（供區塊破壞器滿槽判定使用）。
     */
    public static boolean canBlockAcceptAny(
            @Nullable SFUtilityBridge plugin,
            @Nullable Block block,
            List<ItemStack> sampleDrops,
            boolean allowEmptyBulk
    ) {
        List<StorageEndpoint> endpoints = resolveEndpoints(plugin, block);
        return canAnyEndpointAccept(endpoints, sampleDrops, allowEmptyBulk);
    }

    public static boolean canAnyEndpointAccept(
            List<StorageEndpoint> endpoints,
            @Nullable List<ItemStack> sampleDrops,
            boolean allowEmptyBulk
    ) {
        if (endpoints == null || endpoints.isEmpty()) {
            return false;
        }
        return canAnyGenericEndpointAccept(wrapEndpoints(endpoints), sampleDrops, AdjacentStorageBridge::isEmptyStack, allowEmptyBulk);
    }

    public static <T> boolean canAnyGenericEndpointAccept(
            List<? extends GenericEndpoint<T>> endpoints,
            @Nullable List<T> sampleDrops,
            Predicate<T> isEmpty,
            boolean allowEmptyBulk
    ) {
        if (endpoints == null || endpoints.isEmpty()) {
            return false;
        }
        for (GenericEndpoint<T> ep : endpoints) {
            if (ep.kind() == StorageEndpoint.EndpointKind.BULK_BARREL) {
                if (allowEmptyBulk && ep.isEmptyBulk()) {
                    return true;
                }
                if (sampleDrops != null) {
                    for (T drop : sampleDrops) {
                        if (!isEmpty.test(drop) && ep.matchesNonEmptyBulk(drop)) {
                            return true;
                        }
                    }
                }
            } else {
                if (ep.usedSlots() < ep.totalSlots()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 從單一相鄰容器（含蓬鬆桶／無盡儲存／量子儲存／黏液多格箱／原版箱）無損抽料並送入機器。
     * 若機器只吸收部分數量，未吸收餘料將立即原樣歸還原端點，保證零遺失、零刷物。
     */
    public static int pullFromBlock(
            @Nullable SFUtilityBridge plugin,
            @Nullable Block block,
            ToIntFunction<ItemStack> maxWantedForTemplate,
            Function<ItemStack, @Nullable ItemStack> machineConsumer
    ) {
        List<StorageEndpoint> endpoints = resolveEndpoints(plugin, block);
        if (endpoints.isEmpty()) {
            return 0;
        }
        int totalAccepted = 0;
        for (GenericEndpoint<ItemStack> ep : wrapEndpoints(endpoints)) {
            totalAccepted += pullAndReinsertLeftover(
                    ep,
                    maxWantedForTemplate,
                    item -> machineConsumer.apply(item.clone()),
                    AdjacentStorageBridge::isEmptyStack,
                    item -> isEmptyStack(item) ? 0 : item.getAmount()
            );
        }
        return totalAccepted;
    }

    /**
     * 核心無損抽料＋餘料歸還演算法（生產與離線單元測試共用同一份實作）。
     */
    public static <T> int pullAndReinsertLeftover(
            GenericEndpoint<T> ep,
            ToIntFunction<T> maxWantedForTemplate,
            Function<T, @Nullable T> machineConsumer,
            Predicate<T> isEmpty,
            ToIntFunction<T> amountOf
    ) {
        if (ep == null || maxWantedForTemplate == null || machineConsumer == null) {
            return 0;
        }
        Map<T, Long> snapshot = ep.snapshotItems();
        if (snapshot == null || snapshot.isEmpty()) {
            return 0;
        }

        int totalAccepted = 0;
        for (Map.Entry<T, Long> entry : snapshot.entrySet()) {
            T template = entry.getKey();
            long available = entry.getValue() != null ? entry.getValue() : 0L;
            if (isEmpty.test(template) || available <= 0L) {
                continue;
            }
            int wanted = maxWantedForTemplate.applyAsInt(template);
            if (wanted <= 0) {
                continue;
            }
            int request = (int) Math.min(wanted, Math.min(Integer.MAX_VALUE, available));
            if (request <= 0) {
                continue;
            }

            List<T> extracted = new ArrayList<>();
            int got = ep.extract(template, request, extracted);
            if (got <= 0 || extracted.isEmpty()) {
                continue;
            }

            for (T pulled : extracted) {
                if (isEmpty.test(pulled)) continue;
                int before = amountOf.applyAsInt(pulled);
                T leftover = machineConsumer.apply(pulled);
                int leftAmt = !isEmpty.test(leftover) ? amountOf.applyAsInt(leftover) : 0;
                totalAccepted += Math.max(0, before - leftAmt);
                if (leftAmt > 0 && leftover != null) {
                    // 未被機器吸收的餘料立即歸還原端點，保證零吞物
                    T back = ep.insertIntoExisting(leftover);
                    if (back != null && !isEmpty.test(back)) {
                        ep.insertIntoEmpty(back);
                    }
                }
            }
        }
        return totalAccepted;
    }

    private static List<GenericEndpoint<ItemStack>> wrapEndpoints(List<StorageEndpoint> endpoints) {
        List<GenericEndpoint<ItemStack>> out = new ArrayList<>(endpoints.size());
        for (StorageEndpoint ep : endpoints) {
            if (ep == null) continue;
            out.add(new GenericEndpoint<>() {
                @Override public StorageEndpoint.EndpointKind kind() { return ep.kind(); }
                @Override public int usedSlots() { return ep.usedSlots(); }
                @Override public int totalSlots() { return ep.totalSlots(); }
                @Override public boolean isEmptyBulk() { return ep.isEmptyBulk(); }
                @Override public boolean matchesNonEmptyBulk(ItemStack candidate) { return ep.matchesNonEmptyBulk(candidate); }
                @Override public @Nullable ItemStack insertIntoExisting(ItemStack remaining) { return ep.insertIntoExisting(remaining); }
                @Override public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) { return ep.insertIntoEmpty(remaining); }
                @Override
                public Map<ItemStack, Long> snapshotItems() {
                    Map<ItemStack, Long> map = new LinkedHashMap<>();
                    ep.collectItems(map);
                    return map;
                }
                @Override
                public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
                    return ep.extract(template, requestedAmount, extractedOut);
                }
            });
        }
        return out;
    }

    private static boolean hasSlimefunBlockData(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            if (BlockStorage.hasBlockInfo(block)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        if (STORAGE_CACHE_HAS_BLOCK != null) {
            try {
                Object res = STORAGE_CACHE_HAS_BLOCK.invoke(null, block.getLocation());
                if (Boolean.TRUE.equals(res)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static boolean isEmptyStack(@Nullable ItemStack stack) {
        if (stack == null || stack.getAmount() <= 0) {
            return true;
        }
        org.bukkit.Material type = stack.getType();
        return type == org.bukkit.Material.AIR
                || type == org.bukkit.Material.CAVE_AIR
                || type == org.bukkit.Material.VOID_AIR;
    }
}
