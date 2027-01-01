package com.kubryan.sfutilitybridge.storage;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.storage.SlimefunStorageClassifier.SlimefunStorageKind;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.core.attributes.RecipeDisplayItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenu;
import me.mrCookieSlime.Slimefun.api.inventory.BlockMenuPreset;
import me.mrCookieSlime.Slimefun.api.inventory.DirtyChestMenu;
import me.mrCookieSlime.Slimefun.api.item_transport.ItemTransportFlow;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 黏液科技＆擴充插件深度儲物適配器（零編譯硬依賴，執行期安全反射橋接）：
 * <ul>
 *     <li>蓬鬆科技（FluffyMachines）全系列木桶：小型～無底蓬鬆桶（同步呼叫 {@code Barrel.updateMenu} 維持全息與儲量一致）</li>
 *     <li>無盡擴充（InfinityExpansion）全系列儲存單元：基礎～無盡儲存（透過 {@code StorageCache} 原生讀寫）</li>
 *     <li>網路（Networks / NetworksExpansion）量子儲存：T1～T8（透過 {@code NetworkQuantumStorage} 原生快取讀寫）</li>
 *     <li>SimpleStorage 與 Slimefun4 純儲物多格箱（僅存取 {@code INSERT ∩ WITHDRAW} 合法儲物格，嚴格排除機器與垃圾桶）</li>
 *     <li>強制防溢出銷毀保護：所有大容量桶寫入前一律依 {@code max(0, capacity - stored)} 截斷，絕不觸發 Void Excess 靜默吃掉玩家物品。</li>
 * </ul>
 */
public final class SlimefunAddonStorageAdapter implements StorageContainerAdapter {

    private static final @Nullable Method STORAGE_CACHE_GET_SF_ITEM;
    private static final @Nullable Method STORAGE_CACHE_GET_MENU;
    private static final @Nullable Method STORAGE_CACHE_GET_DATA;
    private static final @Nullable Method STORAGE_CACHE_HAS_BLOCK;

    private static final Map<Class<?>, FluffyReflect> FLUFFY_REFLECT_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, InfinityReflect> INFINITY_REFLECT_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> INFINITY_CACHE_AMOUNT_METHOD = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> INFINITY_CACHE_DEPOSIT_METHOD = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Method> INFINITY_CACHE_REFRESH_METHOD = new ConcurrentHashMap<>();
    private static final Map<Class<?>, QuantumReflect> QUANTUM_REFLECT_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, QuantumCacheReflect> QUANTUM_CACHE_REFLECT = new ConcurrentHashMap<>();

    static {
        Method getSf = null;
        Method getMenu = null;
        Method getData = null;
        Method hasBlock = null;
        try {
            Class<?> util = Class.forName("com.xzavier0722.mc.plugin.slimefun4.storage.util.StorageCacheUtils");
            try { getSf = util.getMethod("getSfItem", Location.class); } catch (Throwable ignored) {}
            try { getMenu = util.getMethod("getMenu", Location.class); } catch (Throwable ignored) {}
            try { getData = util.getMethod("getData", Location.class, String.class); } catch (Throwable ignored) {}
            try { hasBlock = util.getMethod("hasBlock", Location.class); } catch (Throwable ignored) {}
        } catch (Throwable ignored) {
            // 官方 Slimefun4 RC-37 不含 StorageCacheUtils，僅於類載入時探測一次，避免執行期重複拋 ClassNotFoundException
        }
        STORAGE_CACHE_GET_SF_ITEM = getSf;
        STORAGE_CACHE_GET_MENU = getMenu;
        STORAGE_CACHE_GET_DATA = getData;
        STORAGE_CACHE_HAS_BLOCK = hasBlock;
    }

    private final SFUtilityBridge plugin;

    private volatile boolean enabled = true;
    private volatile boolean enableFluffy = true;
    private volatile boolean enableInfinity = true;
    private volatile boolean enableNetworksQuantum = true;
    private volatile boolean enableSlimefunChests = true;
    private volatile Set<String> extraChestIds = Set.of();

    public SlimefunAddonStorageAdapter(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("storage-network.slimefun-integration.enabled", true);
        this.enableFluffy = cfg.getBoolean("storage-network.slimefun-integration.fluffy-barrels", true);
        this.enableInfinity = cfg.getBoolean("storage-network.slimefun-integration.infinity-storage", true);
        this.enableNetworksQuantum = cfg.getBoolean("storage-network.slimefun-integration.networks-quantum", true);
        this.enableSlimefunChests = cfg.getBoolean("storage-network.slimefun-integration.slimefun-chests", true);
        Set<String> extras = new HashSet<>();
        for (String id : cfg.getStringList("storage-network.slimefun-integration.extra-chest-ids")) {
            if (id != null && !id.isBlank()) {
                extras.add(id.trim().toUpperCase(Locale.ROOT));
            }
        }
        this.extraChestIds = Set.copyOf(extras);
    }

    @Override
    public String getAdapterId() {
        return "slimefun-addons";
    }

    @Override
    public @Nullable ResolvedContainer resolve(Block block) {
        if (!enabled || block == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return null;
        }
        SlimefunItem sf = resolveSlimefunBlock(block);
        if (sf == null) return null;
        return resolveKnownSlimefun(block, sf);
    }

    /**
     * 當呼叫端已取得該方塊的 {@link SlimefunItem} 時直接分類並建構端點，避免重複查詢 BlockStorage。
     */
    public @Nullable ResolvedContainer resolveKnownSlimefun(Block block, @Nullable SlimefunItem sf) {
        if (!enabled || block == null || sf == null) {
            return null;
        }
        SlimefunStorageKind kind = classifyItem(sf);
        if (kind == SlimefunStorageKind.NONE) {
            return null;
        }
        BlockMenu menu = resolveBlockMenu(block);
        if (menu == null) {
            return null;
        }
        List<StorageEndpoint> endpoints = createEndpoints(block, sf, menu, kind);
        if (endpoints.isEmpty()) {
            return null;
        }
        return new ResolvedContainer(getCanonicalKey(block), endpoints);
    }

    @Override
    public boolean supports(Block block) {
        if (!enabled || block == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        SlimefunItem sf = resolveSlimefunBlock(block);
        if (sf == null) return false;
        return classifyItem(sf) != SlimefunStorageKind.NONE && resolveBlockMenu(block) != null;
    }

    @Override
    public List<StorageEndpoint> getEndpoints(Block block) {
        ResolvedContainer resolved = resolve(block);
        return resolved != null ? resolved.endpoints() : List.of();
    }

    private List<StorageEndpoint> createEndpoints(Block block, SlimefunItem sf, BlockMenu menu, SlimefunStorageKind kind) {
        return switch (kind) {
            case FLUFFY_BARREL -> List.of(new FluffyBarrelEndpoint(block, sf, menu));
            case INFINITY_STORAGE -> List.of(new InfinityStorageEndpoint(block, sf, menu));
            case NETWORKS_QUANTUM -> List.of(new NetworksQuantumEndpoint(block, sf, menu));
            case SLIMEFUN_MULTI_CHEST -> {
                int[] slots = resolveSafeChestSlots(menu);
                yield slots.length > 0 ? List.of(new SlimefunChestEndpoint(block, sf, menu, slots)) : List.of();
            }
            case NONE -> List.of();
        };
    }

    @Override
    public String getCanonicalKey(Block block) {
        if (block == null) return "";
        return "sf:" + block.getWorld().getName() + ":" + block.getX() + "," + block.getY() + "," + block.getZ();
    }

    private SlimefunStorageKind classifyItem(SlimefunItem sf) {
        String addonName = (sf.getAddon() != null && sf.getAddon().getName() != null) ? sf.getAddon().getName() : "";
        return SlimefunStorageClassifier.classify(
                sf.getId(),
                addonName,
                sf.getClass().getName(),
                sf instanceof EnergyNetComponent,
                sf instanceof RecipeDisplayItem,
                enableFluffy,
                enableInfinity,
                enableNetworksQuantum,
                enableSlimefunChests,
                extraChestIds
        );
    }

    // ==================== 兼容官方 RC-37 與中文分叉（StorageCacheUtils）之底層輔助 ====================

    private static @Nullable SlimefunItem resolveSlimefunBlock(Block block) {
        try {
            SlimefunItem sf = BlockStorage.check(block);
            if (sf != null) return sf;
        } catch (Throwable ignored) {
        }
        if (STORAGE_CACHE_GET_SF_ITEM != null) {
            try {
                Object res = STORAGE_CACHE_GET_SF_ITEM.invoke(null, block.getLocation());
                if (res instanceof SlimefunItem sf) return sf;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static @Nullable BlockMenu resolveBlockMenu(Block block) {
        try {
            BlockMenu menu = BlockStorage.getInventory(block);
            if (menu != null) return menu;
        } catch (Throwable ignored) {
        }
        if (STORAGE_CACHE_GET_MENU != null) {
            try {
                Object res = STORAGE_CACHE_GET_MENU.invoke(null, block.getLocation());
                if (res instanceof BlockMenu menu) return menu;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static @Nullable String resolveBlockData(Location loc, String key) {
        try {
            String v = BlockStorage.getLocationInfo(loc, key);
            if (v != null) return v;
        } catch (Throwable ignored) {
        }
        if (STORAGE_CACHE_GET_DATA != null) {
            try {
                Object res = STORAGE_CACHE_GET_DATA.invoke(null, loc, key);
                if (res instanceof String s) return s;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static boolean isSlimefunBlockStillPresent(Block block) {
        if (block == null || block.getWorld() == null
                || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) {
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
                return Boolean.TRUE.equals(STORAGE_CACHE_HAS_BLOCK.invoke(null, block.getLocation()));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static int[] resolveTransportSlots(BlockMenu menu, ItemTransportFlow flow) {
        try {
            BlockMenuPreset preset = menu.getPreset();
            if (preset == null) return new int[0];
            int[] slots = preset.getSlotsAccessedByItemTransport((DirtyChestMenu) menu, flow, null);
            return slots != null ? slots : new int[0];
        } catch (Throwable ignored) {
            return new int[0];
        }
    }

    private static int[] resolveSafeChestSlots(BlockMenu menu) {
        return SlimefunStorageClassifier.intersectTransportSlots(
                resolveTransportSlots(menu, ItemTransportFlow.INSERT),
                resolveTransportSlots(menu, ItemTransportFlow.WITHDRAW)
        );
    }

    private static boolean isBulkProhibitedItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) return true;
        if (StorageNetworkManager.isShulkerBoxItem(item)) return true;
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf instanceof SlimefunBackpack) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    // ==================== 1. 蓬鬆科技（FluffyMachines）大木桶端點 ====================

    private record FluffyReflect(
            @Nullable Method getStoredItem,
            @Nullable Method getStored,
            @Nullable Method getCapacity,
            @Nullable Method updateMenu
    ) {
        static FluffyReflect forClass(Class<?> cls) {
            return FLUFFY_REFLECT_CACHE.computeIfAbsent(cls, c -> new FluffyReflect(
                    findPublicMethod(c, "getStoredItem", Block.class),
                    findPublicMethod(c, "getStored", Block.class),
                    findPublicMethod(c, "getCapacity", Block.class),
                    findPublicMethod(c, "updateMenu", Block.class, BlockMenu.class, boolean.class, int.class)
            ));
        }
    }

    private static final class FluffyBarrelEndpoint implements StorageEndpoint {
        private final Block block;
        private final SlimefunItem barrelItem;
        private final BlockMenu menu;
        private final FluffyReflect reflect;

        FluffyBarrelEndpoint(Block block, SlimefunItem barrelItem, BlockMenu menu) {
            this.block = block;
            this.barrelItem = barrelItem;
            this.menu = menu;
            this.reflect = FluffyReflect.forClass(barrelItem.getClass());
        }

        @Override
        public EndpointKind kind() { return EndpointKind.BULK_BARREL; }

        @Override
        public String displaySource() { return "蓬鬆木桶"; }

        @Override
        public Location location() { return block.getLocation(); }

        @Override
        public boolean isStillValid() { return isSlimefunBlockStillPresent(block); }

        @Override
        public int usedSlots() { return getStoredCount() > 0 ? 1 : 0; }

        @Override
        public int totalSlots() { return 1; }

        @Override
        public long bulkCapacity() { return getCapacity(); }

        @Override
        public boolean isEmptyBulk() {
            return getStoredCount() <= 0 && getStoredTemplate() == null;
        }

        @Override
        public boolean matchesNonEmptyBulk(ItemStack candidate) {
            if (!isStillValid() || isBulkProhibitedItem(candidate)) return false;
            ItemStack tpl = getStoredTemplate();
            if (tpl == null || tpl.getType().isAir()) return false;
            long stored = getStoredCount();
            long cap = getCapacity();
            return stored > 0 && stored < cap && tpl.isSimilar(candidate);
        }

        @Override
        public void collectItems(Map<ItemStack, Long> totals) {
            long stored = getStoredCount();
            if (stored <= 0) return;
            ItemStack tpl = getStoredTemplate();
            if (tpl == null || tpl.getType().isAir()) return;
            totals.merge(tpl.asOne(), stored, Long::sum);
        }

        @Override
        public int collectKeySnapshot(Map<StorageItemKey, Long> out) {
            long stored = getStoredCount();
            if (stored <= 0) return 0;
            ItemStack tpl = getStoredTemplate();
            if (tpl == null || tpl.getType().isAir()) return 0;
            StorageItemKey key = StorageItemKey.of(tpl);
            if (key == null) return 0;
            out.merge(key, stored, Long::sum);
            return 1;
        }

        @Override
        public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
            if (!matchesNonEmptyBulk(remaining)) return remaining;
            return pushSafe(remaining);
        }

        @Override
        public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
            if (!isStillValid() || !isEmptyBulk() || isBulkProhibitedItem(remaining)) return remaining;
            return pushSafe(remaining);
        }

        private @Nullable ItemStack pushSafe(ItemStack remaining) {
            int cap = getCapacity();
            int stored = getStoredCount();
            int safeAmt = SlimefunStorageClassifier.computeSafeBulkInsertAmount(stored, cap, remaining.getAmount());
            if (safeAmt <= 0) return remaining;

            int[] inSlots = resolveTransportSlots(menu, ItemTransportFlow.INSERT);
            if (inSlots.length == 0) return remaining;

            ItemStack left = remaining.clone();
            int toMove = safeAmt;
            int maxStack = Math.max(1, left.getMaxStackSize());
            int guard = 0;

            while (toMove > 0 && guard++ < 64) {
                int movedThisRound = 0;
                for (int slot : inSlots) {
                    if (toMove <= 0) break;
                    ItemStack cur = menu.getItemInSlot(slot);
                    if (cur == null || cur.getType().isAir()) {
                        int place = Math.min(maxStack, toMove);
                        ItemStack stack = left.clone();
                        stack.setAmount(place);
                        menu.replaceExistingItem(slot, stack);
                        toMove -= place;
                        movedThisRound += place;
                    } else if (cur.isSimilar(left) && cur.getAmount() < maxStack) {
                        int place = Math.min(maxStack - cur.getAmount(), toMove);
                        ItemStack stack = cur.clone();
                        stack.setAmount(cur.getAmount() + place);
                        menu.replaceExistingItem(slot, stack);
                        toMove -= place;
                        movedThisRound += place;
                    }
                }
                if (movedThisRound <= 0) break;
                invokeUpdateMenu(cap);
                // 二次確認剩餘安全容量（避免其他執行緒或桶內狀態已滿）
                int newStored = getStoredCount();
                int newCapLeft = Math.max(0, cap - newStored);
                if (toMove > newCapLeft) {
                    toMove = newCapLeft;
                }
            }

            int consumed = safeAmt - toMove;
            if (consumed > 0) {
                left.setAmount(left.getAmount() - consumed);
            }
            return left.getAmount() > 0 ? left : null;
        }

        @Override
        public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
            if (!isStillValid() || template == null || template.getType().isAir() || requestedAmount <= 0) return 0;
            ItemStack tpl = getStoredTemplate();
            if (tpl == null || tpl.getType() != template.getType() || !tpl.isSimilar(template)) return 0;

            int cap = getCapacity();
            int[] outSlots = resolveTransportSlots(menu, ItemTransportFlow.WITHDRAW);
            if (outSlots.length == 0) return 0;

            int remaining = requestedAmount;
            int totalTaken = 0;
            int guard = 0;
            while (remaining > 0 && guard++ < 64) {
                int takenThisRound = 0;
                for (int slot : outSlots) {
                    if (remaining <= 0) break;
                    ItemStack cur = menu.getItemInSlot(slot);
                    if (cur == null || cur.getType() != template.getType() || cur.getAmount() <= 0) continue;
                    if (!cur.isSimilar(template)) continue;
                    int take = Math.min(remaining, cur.getAmount());
                    ItemStack piece = cur.clone();
                    piece.setAmount(take);
                    extractedOut.add(piece);
                    menu.consumeItem(slot, take);
                    remaining -= take;
                    takenThisRound += take;
                    totalTaken += take;
                }
                if (takenThisRound <= 0) {
                    if (guard == 1) {
                        // 首輪若輸出槽尚未補齊，補呼叫一次 updateMenu 後再試
                        invokeUpdateMenu(cap);
                        continue;
                    }
                    break;
                }
                invokeUpdateMenu(cap);
            }
            return totalTaken;
        }

        private @Nullable ItemStack getStoredTemplate() {
            if (reflect.getStoredItem != null) {
                try {
                    Object res = reflect.getStoredItem.invoke(barrelItem, block);
                    if (res instanceof ItemStack s && !s.getType().isAir()) return s;
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        private int getStoredCount() {
            if (reflect.getStored != null) {
                try {
                    Object res = reflect.getStored.invoke(barrelItem, block);
                    if (res instanceof Number n) return Math.max(0, n.intValue());
                } catch (Throwable ignored) {
                }
            }
            String raw = resolveBlockData(block.getLocation(), "stored");
            if (raw != null) {
                try {
                    return Math.max(0, Integer.parseInt(raw.trim()));
                } catch (NumberFormatException ignored) {
                }
            }
            return 0;
        }

        private int getCapacity() {
            if (reflect.getCapacity != null) {
                try {
                    Object res = reflect.getCapacity.invoke(barrelItem, block);
                    if (res instanceof Number n && n.intValue() > 0) return n.intValue();
                } catch (Throwable ignored) {
                }
            }
            return 1728000;
        }

        private void invokeUpdateMenu(int limit) {
            if (reflect.updateMenu != null) {
                try {
                    reflect.updateMenu.invoke(barrelItem, block, menu, true, limit);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ==================== 2. 無盡擴充（InfinityExpansion）儲存單元端點 ====================

    private record InfinityReflect(@Nullable Method getCache, @Nullable Field maxField) {
        static InfinityReflect forClass(Class<?> cls) {
            return INFINITY_REFLECT_CACHE.computeIfAbsent(cls, c -> {
                Field f = findField(c, "max");
                if (f != null) {
                    try { f.setAccessible(true); } catch (Throwable ignored) {}
                }
                return new InfinityReflect(findPublicMethod(c, "getCache", Location.class), f);
            });
        }
    }

    private static final class InfinityStorageEndpoint implements StorageEndpoint {
        private static final NamespacedKey INFINITY_DISPLAY_KEY = new NamespacedKey("infinityexpansion", "display");

        private final Block block;
        private final SlimefunItem unitItem;
        private final BlockMenu menu;
        private final InfinityReflect reflect;

        InfinityStorageEndpoint(Block block, SlimefunItem unitItem, BlockMenu menu) {
            this.block = block;
            this.unitItem = unitItem;
            this.menu = menu;
            this.reflect = InfinityReflect.forClass(unitItem.getClass());
        }

        @Override
        public EndpointKind kind() { return EndpointKind.BULK_BARREL; }

        @Override
        public String displaySource() { return "無盡儲存單元"; }

        @Override
        public Location location() { return block.getLocation(); }

        @Override
        public boolean isStillValid() { return isSlimefunBlockStillPresent(block); }

        @Override
        public int usedSlots() { return getStoredCount() > 0 ? 1 : 0; }

        @Override
        public int totalSlots() { return 1; }

        @Override
        public long bulkCapacity() { return getCapacity(); }

        @Override
        public boolean isEmptyBulk() {
            return getStoredCount() <= 0L && getStoredTemplateKnownPositive() == null;
        }

        @Override
        public boolean matchesNonEmptyBulk(ItemStack candidate) {
            if (!isStillValid() || isBulkProhibitedItem(candidate)) return false;
            long stored = getStoredCount();
            long cap = getCapacity();
            if (stored <= 0L || stored >= cap) return false;
            ItemStack tpl = getStoredTemplateKnownPositive();
            return tpl != null && tpl.getType() == candidate.getType() && tpl.isSimilar(candidate);
        }

        @Override
        public void collectItems(Map<ItemStack, Long> totals) {
            long stored = getStoredCount();
            if (stored <= 0L) return;
            ItemStack tpl = getStoredTemplateKnownPositive();
            if (tpl == null || tpl.getType().isAir()) return;
            totals.merge(tpl.asOne(), stored, Long::sum);
        }

        @Override
        public int collectKeySnapshot(Map<StorageItemKey, Long> out) {
            long stored = getStoredCount();
            if (stored <= 0L) return 0;
            ItemStack tpl = getStoredTemplateKnownPositive();
            if (tpl == null || tpl.getType().isAir()) return 0;
            StorageItemKey key = StorageItemKey.of(tpl);
            if (key == null) return 0;
            out.merge(key, stored, Long::sum);
            return 1;
        }

        @Override
        public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
            if (!matchesNonEmptyBulk(remaining)) return remaining;
            return pushSafe(remaining);
        }

        @Override
        public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
            if (!isStillValid() || !isEmptyBulk() || isBulkProhibitedItem(remaining)) return remaining;
            return pushSafe(remaining);
        }

        private @Nullable ItemStack pushSafe(ItemStack remaining) {
            Object cache = getCache();
            if (cache == null) return remaining;

            long stored = getStoredCount();
            long cap = getCapacity();
            int safeAmt = SlimefunStorageClassifier.computeSafeBulkInsertAmount(stored, cap, remaining.getAmount());
            if (safeAmt <= 0) return remaining;

            ItemStack clamped = remaining.clone();
            clamped.setAmount(safeAmt);
            ItemStack[] arr = new ItemStack[]{clamped};
            try {
                Method m = INFINITY_CACHE_DEPOSIT_METHOD.computeIfAbsent(
                        cache.getClass(),
                        c -> findPublicMethod(c, "depositAll", ItemStack[].class, boolean.class)
                );
                if (m == null) return remaining;
                m.invoke(cache, (Object) arr, true);
            } catch (Throwable ignored) {
                return remaining;
            }

            int unconsumed = (arr[0] == null || arr[0].getType().isAir()) ? 0 : arr[0].getAmount();
            int consumed = Math.max(0, safeAmt - unconsumed);
            ItemStack left = remaining.clone();
            left.setAmount(left.getAmount() - consumed);
            return left.getAmount() > 0 ? left : null;
        }

        @Override
        public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
            if (!isStillValid() || template == null || template.getType().isAir() || requestedAmount <= 0) return 0;
            if (getStoredCount() <= 0L) return 0;
            ItemStack tpl = getStoredTemplateKnownPositive();
            if (tpl == null || tpl.getType() != template.getType() || !tpl.isSimilar(template)) return 0;

            Object cache = getCache();
            int remaining = requestedAmount;
            int totalTaken = 0;
            int guard = 0;

            while (remaining > 0 && guard++ < 64) {
                ItemStack outSlot = menu.getItemInSlot(16);
                if (outSlot == null || outSlot.getType() != template.getType() || outSlot.getAmount() <= 0 || !outSlot.isSimilar(template)) {
                    if (guard == 1 && cache != null) {
                        invokeCacheRefresh(cache);
                        continue;
                    }
                    break;
                }
                int take = Math.min(remaining, outSlot.getAmount());
                ItemStack piece = outSlot.clone();
                piece.setAmount(take);
                extractedOut.add(piece);
                menu.consumeItem(16, take);
                remaining -= take;
                totalTaken += take;
                if (cache != null) {
                    invokeCacheRefresh(cache);
                }
            }
            return totalTaken;
        }

        private @Nullable Object getCache() {
            if (reflect.getCache == null) return null;
            try {
                return reflect.getCache.invoke(unitItem, block.getLocation());
            } catch (Throwable ignored) {
                return null;
            }
        }

        private long getStoredCount() {
            String raw = resolveBlockData(block.getLocation(), "stored");
            if (raw != null) {
                try {
                    return Math.max(0L, Long.parseLong(raw.trim()));
                } catch (NumberFormatException ignored) {
                }
            }
            Object cache = getCache();
            if (cache != null) {
                Method m = INFINITY_CACHE_AMOUNT_METHOD.computeIfAbsent(
                        cache.getClass(), c -> findPublicMethod(c, "amount"));
                if (m != null) {
                    try {
                        Object res = m.invoke(cache);
                        if (res instanceof Number n) return Math.max(0L, n.longValue());
                    } catch (Throwable ignored) {
                    }
                }
            }
            return 0L;
        }

        private long getCapacity() {
            if (reflect.maxField != null) {
                try {
                    Object v = reflect.maxField.get(unitItem);
                    if (v instanceof Number n && n.longValue() > 0) return n.longValue();
                } catch (Throwable ignored) {
                }
            }
            return 6400L;
        }

        private @Nullable ItemStack getStoredTemplateKnownPositive() {
            // 優先讀取 slot 16（真實輸出物，完全沒有 display PDC 標籤）
            ItemStack out = menu.getItemInSlot(16);
            if (out != null && !out.getType().isAir()) {
                return out.asOne();
            }
            // 次選讀取 slot 13 並移除 infinityexpansion:display PDC 標籤
            ItemStack disp = menu.getItemInSlot(13);
            if (disp == null || disp.getType().isAir() || !disp.hasItemMeta()) return null;
            ItemStack clone = disp.clone();
            ItemMeta meta = clone.getItemMeta();
            if (meta != null && meta.getPersistentDataContainer().has(INFINITY_DISPLAY_KEY)) {
                meta.getPersistentDataContainer().remove(INFINITY_DISPLAY_KEY);
                clone.setItemMeta(meta);
                return clone.asOne();
            }
            return null;
        }

        private void invokeCacheRefresh(Object cache) {
            Method m = INFINITY_CACHE_REFRESH_METHOD.computeIfAbsent(cache.getClass(), c -> {
                for (String methodName : new String[]{"reloadData", "updateDisplay"}) {
                    try {
                        Method found = c.getDeclaredMethod(methodName);
                        found.setAccessible(true);
                        return found;
                    } catch (Throwable ignored) {
                    }
                }
                return null;
            });
            if (m != null) {
                try {
                    m.invoke(cache);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    // ==================== 3. 網路（Networks / NetworksExpansion）量子儲存端點 ====================

    private record QuantumReflect(
            @Nullable Method getCaches,
            @Nullable Method setItemLong,
            @Nullable Method setItemInt
    ) {
        static QuantumReflect forClass(Class<?> cls) {
            return QUANTUM_REFLECT_CACHE.computeIfAbsent(cls, c -> new QuantumReflect(
                    findStaticMethod(c, "getCaches"),
                    findStaticMethod(c, "setItem", BlockMenu.class, ItemStack.class, long.class),
                    findStaticMethod(c, "setItem", BlockMenu.class, ItemStack.class, int.class)
            ));
        }
    }

    private record QuantumCacheReflect(
            @Nullable Method getItemStack,
            @Nullable Method getAmount,
            @Nullable Method getLimit,
            @Nullable Method tryInputItem,
            @Nullable Method updateDisplayItem,
            @Nullable Method staticGetItemStack
    ) {
        static QuantumCacheReflect forClasses(Class<?> quantumClass, Class<?> cacheClass) {
            return QUANTUM_CACHE_REFLECT.computeIfAbsent(cacheClass, cc -> {
                Method amt = findPublicMethod(cc, "getAmountLong");
                if (amt == null) amt = findPublicMethod(cc, "getAmount");
                Method lim = findPublicMethod(cc, "getLimitLong");
                if (lim == null) lim = findPublicMethod(cc, "getLimit");
                return new QuantumCacheReflect(
                        findPublicMethod(cc, "getItemStack"),
                        amt,
                        lim,
                        findStaticMethod(quantumClass, "tryInputItem", Location.class, ItemStack[].class, cc),
                        findStaticMethod(quantumClass, "updateDisplayItem", BlockMenu.class, cc),
                        findStaticMethod(quantumClass, "getItemStack", cc, BlockMenu.class, int.class)
                );
            });
        }
    }

    private static final class NetworksQuantumEndpoint implements StorageEndpoint {
        private final Block block;
        private final SlimefunItem quantumItem;
        private final BlockMenu menu;
        private final QuantumReflect reflect;

        NetworksQuantumEndpoint(Block block, SlimefunItem quantumItem, BlockMenu menu) {
            this.block = block;
            this.quantumItem = quantumItem;
            this.menu = menu;
            this.reflect = QuantumReflect.forClass(quantumItem.getClass());
        }

        @Override
        public EndpointKind kind() { return EndpointKind.BULK_BARREL; }

        @Override
        public String displaySource() { return "網路量子儲存"; }

        @Override
        public Location location() { return block.getLocation(); }

        @Override
        public boolean isStillValid() { return isSlimefunBlockStillPresent(block); }

        @Override
        public int usedSlots() { return getStoredCount() > 0L ? 1 : 0; }

        @Override
        public int totalSlots() { return 1; }

        @Override
        public long bulkCapacity() { return getCapacity(); }

        @Override
        public boolean isEmptyBulk() {
            Object cache = getQuantumCache();
            if (cache == null) return false;
            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            return getStoredTemplate(cache, cr) == null && getStoredCount(cache, cr) <= 0L;
        }

        @Override
        public boolean matchesNonEmptyBulk(ItemStack candidate) {
            if (!isStillValid() || isBulkProhibitedItem(candidate)) return false;
            Object cache = getQuantumCache();
            if (cache == null) return false;
            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            ItemStack tpl = getStoredTemplate(cache, cr);
            if (tpl == null || tpl.getType() != candidate.getType()) return false;
            long stored = getStoredCount(cache, cr);
            long cap = getCapacity(cache, cr);
            return stored < cap && tpl.isSimilar(candidate);
        }

        @Override
        public void collectItems(Map<ItemStack, Long> totals) {
            Object cache = getQuantumCache();
            if (cache == null) return;
            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            long stored = getStoredCount(cache, cr);
            if (stored <= 0L) return;
            ItemStack tpl = getStoredTemplate(cache, cr);
            if (tpl == null || tpl.getType().isAir()) return;
            totals.merge(tpl.asOne(), stored, Long::sum);
        }

        @Override
        public int collectKeySnapshot(Map<StorageItemKey, Long> out) {
            Object cache = getQuantumCache();
            if (cache == null) return 0;
            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            long stored = getStoredCount(cache, cr);
            if (stored <= 0L) return 0;
            ItemStack tpl = getStoredTemplate(cache, cr);
            if (tpl == null || tpl.getType().isAir()) return 0;
            StorageItemKey key = StorageItemKey.of(tpl);
            if (key == null) return 0;
            out.merge(key, stored, Long::sum);
            return 1;
        }

        @Override
        public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
            if (!matchesNonEmptyBulk(remaining)) return remaining;
            return pushSafe(remaining, false);
        }

        @Override
        public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
            if (!isStillValid() || !isEmptyBulk() || isBulkProhibitedItem(remaining)) return remaining;
            return pushSafe(remaining, true);
        }

        private @Nullable ItemStack pushSafe(ItemStack remaining, boolean initializeEmpty) {
            Object cache = getQuantumCache();
            if (cache == null) return remaining;

            if (initializeEmpty) {
                if (!invokeSetItem(remaining.asOne())) return remaining;
                cache = getQuantumCache();
                if (cache == null) return remaining;
            }

            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            long stored = getStoredCount(cache, cr);
            long cap = getCapacity(cache, cr);
            int safeAmt = SlimefunStorageClassifier.computeSafeBulkInsertAmount(stored, cap, remaining.getAmount());
            if (safeAmt <= 0) return remaining;

            ItemStack clamped = remaining.clone();
            clamped.setAmount(safeAmt);
            ItemStack[] arr = new ItemStack[]{clamped};
            try {
                if (cr.tryInputItem == null) return remaining;
                cr.tryInputItem.invoke(null, block.getLocation(), arr, cache);
                if (cr.updateDisplayItem != null) cr.updateDisplayItem.invoke(null, menu, cache);
            } catch (Throwable ignored) {
                return remaining;
            }

            int unconsumed = (arr[0] == null || arr[0].getType().isAir()) ? 0 : arr[0].getAmount();
            int consumed = Math.max(0, safeAmt - unconsumed);
            ItemStack left = remaining.clone();
            left.setAmount(left.getAmount() - consumed);
            return left.getAmount() > 0 ? left : null;
        }

        @Override
        public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
            if (!isStillValid() || template == null || template.getType().isAir() || requestedAmount <= 0) return 0;
            Object cache = getQuantumCache();
            if (cache == null) return 0;
            QuantumCacheReflect cr = QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass());
            ItemStack tpl = getStoredTemplate(cache, cr);
            if (tpl == null || tpl.getType() != template.getType() || !tpl.isSimilar(template)) return 0;

            if (cr.staticGetItemStack == null) return 0;

            int remaining = requestedAmount;
            int totalTaken = 0;
            int maxStack = Math.max(1, template.getMaxStackSize());
            int guard = 0;
            while (remaining > 0 && guard++ < 64) {
                int ask = Math.min(remaining, maxStack);
                try {
                    Object res = cr.staticGetItemStack.invoke(null, cache, menu, ask);
                    if (!(res instanceof ItemStack got) || got.getType().isAir() || got.getAmount() <= 0) {
                        break;
                    }
                    extractedOut.add(got);
                    remaining -= got.getAmount();
                    totalTaken += got.getAmount();
                } catch (Throwable ignored) {
                    break;
                }
            }
            return totalTaken;
        }

        private @Nullable Object getQuantumCache() {
            if (reflect.getCaches == null) return null;
            try {
                Object mapObj = reflect.getCaches.invoke(null);
                if (mapObj instanceof Map<?, ?> map) {
                    return map.get(block.getLocation());
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private boolean invokeSetItem(ItemStack template) {
            try {
                if (reflect.setItemLong != null) {
                    reflect.setItemLong.invoke(null, menu, template, 0L);
                    return true;
                }
                if (reflect.setItemInt != null) {
                    reflect.setItemInt.invoke(null, menu, template, 0);
                    return true;
                }
            } catch (Throwable ignored) {
            }
            return false;
        }

        private @Nullable ItemStack getStoredTemplate(Object cache, QuantumCacheReflect cr) {
            if (cr.getItemStack == null) return null;
            try {
                Object res = cr.getItemStack.invoke(cache);
                if (res instanceof ItemStack s && !s.getType().isAir()) return s;
            } catch (Throwable ignored) {
            }
            return null;
        }

        private long getStoredCount() {
            Object cache = getQuantumCache();
            if (cache == null) return 0L;
            return getStoredCount(cache, QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass()));
        }

        private long getStoredCount(Object cache, QuantumCacheReflect cr) {
            if (cr.getAmount == null) return 0L;
            try {
                Object res = cr.getAmount.invoke(cache);
                if (res instanceof Number n) return Math.max(0L, n.longValue());
            } catch (Throwable ignored) {
            }
            return 0L;
        }

        private long getCapacity() {
            Object cache = getQuantumCache();
            if (cache == null) return 0L;
            return getCapacity(cache, QuantumCacheReflect.forClasses(quantumItem.getClass(), cache.getClass()));
        }

        private long getCapacity(Object cache, QuantumCacheReflect cr) {
            if (cr.getLimit == null) return 0L;
            try {
                Object res = cr.getLimit.invoke(cache);
                if (res instanceof Number n && n.longValue() > 0) return n.longValue();
            } catch (Throwable ignored) {
            }
            return 0L;
        }
    }

    // ==================== 4. SimpleStorage / Slimefun4 純儲物多格箱端點 ====================

    private static final class SlimefunChestEndpoint implements StorageEndpoint {
        private final Block block;
        private final SlimefunItem chestItem;
        private final BlockMenu menu;
        private final int[] slots;
        private final Map<StorageItemKey, Integer> lastMatchedSlots = new java.util.HashMap<>();

        SlimefunChestEndpoint(Block block, SlimefunItem chestItem, BlockMenu menu, int[] slots) {
            this.block = block;
            this.chestItem = chestItem;
            this.menu = menu;
            this.slots = slots;
        }

        @Override
        public EndpointKind kind() { return EndpointKind.SLIMEFUN_CHEST; }

        @Override
        public String displaySource() { return "黏液多格箱"; }

        @Override
        public Location location() { return block.getLocation(); }

        @Override
        public boolean isStillValid() { return isSlimefunBlockStillPresent(block); }

        @Override
        public int usedSlots() {
            int used = 0;
            for (int slot : slots) {
                ItemStack s = menu.getItemInSlot(slot);
                if (s != null && !s.getType().isAir() && s.getAmount() > 0) used++;
            }
            return used;
        }

        @Override
        public int totalSlots() { return slots.length; }

        @Override
        public void collectItems(Map<ItemStack, Long> totals) {
            for (int slot : slots) {
                ItemStack s = menu.getItemInSlot(slot);
                if (s == null || s.getType().isAir() || s.getAmount() <= 0) continue;
                totals.merge(s.asOne(), (long) s.getAmount(), Long::sum);
            }
        }

        @Override
        public int collectKeySnapshot(Map<StorageItemKey, Long> out) {
            int used = 0;
            ItemStack lastMetaRaw = null;
            StorageItemKey lastMetaKey = null;
            for (int slot : slots) {
                ItemStack s = menu.getItemInSlot(slot);
                if (s == null) continue;
                org.bukkit.Material mat = s.getType();
                if (mat.isAir() || s.getAmount() <= 0) continue;
                used++;
                StorageItemKey key;
                if (!s.hasItemMeta()) {
                    key = StorageItemKey.ofPlain(mat);
                } else if (lastMetaRaw != null && mat == lastMetaRaw.getType() && s.isSimilar(lastMetaRaw)) {
                    key = lastMetaKey;
                } else {
                    key = StorageItemKey.of(s);
                    if (key == null) continue;
                    lastMetaRaw = s;
                    lastMetaKey = key;
                }
                out.merge(key, (long) s.getAmount(), Long::sum);
                lastMatchedSlots.put(key, slot);
            }
            return used;
        }

        @Override
        public int extractByKey(StorageItemKey key, int requestedAmount, List<ItemStack> extractedOut) {
            if (!isStillValid() || key == null || requestedAmount <= 0) return 0;
            int remaining = requestedAmount;
            int totalTaken = 0;

            Integer hintSlot = lastMatchedSlots.get(key);
            int checkedHintSlot = -1;
            if (hintSlot != null) {
                checkedHintSlot = hintSlot;
                ItemStack cur = menu.getItemInSlot(hintSlot);
                if (cur != null && cur.getAmount() > 0 && key.matches(cur)) {
                    int take = Math.min(remaining, cur.getAmount());
                    ItemStack piece = cur.clone();
                    piece.setAmount(take);
                    extractedOut.add(piece);
                    menu.consumeItem(hintSlot, take);
                    if (cur.getAmount() <= take) {
                        lastMatchedSlots.remove(key);
                    }
                    remaining -= take;
                    totalTaken += take;
                    if (remaining <= 0) {
                        return totalTaken;
                    }
                } else {
                    lastMatchedSlots.remove(key);
                }
            }

            int nextHintSlot = -1;
            for (int i = slots.length - 1; i >= 0 && remaining > 0; i--) {
                int slot = slots[i];
                if (slot == checkedHintSlot) continue;
                ItemStack cur = menu.getItemInSlot(slot);
                if (cur == null || cur.getAmount() <= 0 || !key.matches(cur)) continue;
                int take = Math.min(remaining, cur.getAmount());
                ItemStack piece = cur.clone();
                piece.setAmount(take);
                extractedOut.add(piece);
                menu.consumeItem(slot, take);
                if (cur.getAmount() > take) {
                    nextHintSlot = slot;
                }
                remaining -= take;
                totalTaken += take;
            }
            if (nextHintSlot >= 0) {
                lastMatchedSlots.put(key, nextHintSlot);
            }
            return totalTaken;
        }

        @Override
        public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
            if (!isStillValid() || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) return remaining;
            ItemStack left = remaining.clone();
            org.bukkit.Material targetType = left.getType();
            int maxStack = Math.max(1, left.getMaxStackSize());
            for (int slot : slots) {
                if (left.getAmount() <= 0) break;
                ItemStack cur = menu.getItemInSlot(slot);
                if (cur == null || cur.getType() != targetType) continue;
                if (cur.getAmount() >= maxStack || !cur.isSimilar(left)) continue;
                int add = Math.min(maxStack - cur.getAmount(), left.getAmount());
                ItemStack merged = cur.clone();
                merged.setAmount(cur.getAmount() + add);
                menu.replaceExistingItem(slot, merged);
                left.setAmount(left.getAmount() - add);
            }
            return left.getAmount() > 0 ? left : null;
        }

        @Override
        public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
            if (!isStillValid() || remaining == null || remaining.getType().isAir() || remaining.getAmount() <= 0) return remaining;
            ItemStack left = remaining.clone();
            int maxStack = Math.max(1, left.getMaxStackSize());
            for (int slot : slots) {
                if (left.getAmount() <= 0) break;
                ItemStack cur = menu.getItemInSlot(slot);
                if (cur != null && !cur.getType().isAir()) continue;
                int place = Math.min(maxStack, left.getAmount());
                ItemStack placed = left.clone();
                placed.setAmount(place);
                menu.replaceExistingItem(slot, placed);
                left.setAmount(left.getAmount() - place);
            }
            return left.getAmount() > 0 ? left : null;
        }

        @Override
        public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
            if (!isStillValid() || template == null || template.getType().isAir() || requestedAmount <= 0) return 0;
            org.bukkit.Material targetType = template.getType();
            int remaining = requestedAmount;
            int totalTaken = 0;
            for (int i = slots.length - 1; i >= 0 && remaining > 0; i--) {
                int slot = slots[i];
                ItemStack cur = menu.getItemInSlot(slot);
                if (cur == null || cur.getType() != targetType || cur.getAmount() <= 0) continue;
                if (!cur.isSimilar(template)) continue;
                int take = Math.min(remaining, cur.getAmount());
                ItemStack piece = cur.clone();
                piece.setAmount(take);
                extractedOut.add(piece);
                menu.consumeItem(slot, take);
                remaining -= take;
                totalTaken += take;
            }
            return totalTaken;
        }
    }

    // ==================== 反射查表工具 ====================

    private static @Nullable Method findPublicMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static @Nullable Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                return cur.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    private static @Nullable Method findStaticMethod(Class<?> cls, String name, Class<?>... params) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                return cur.getMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }
}
