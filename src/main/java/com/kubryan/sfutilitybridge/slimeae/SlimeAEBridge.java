package com.kubryan.sfutilitybridge.slimeae;

import com.kubryan.sfutilitybridge.storage.StorageEndpoint;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SlimeAE（黏液科技版 AE2）零編譯相依反射橋接器：
 * <ul>
 *     <li>未安裝 {@code SlimeAEPlugin} 時 100% 安全降級，零 {@code ClassNotFoundException}。</li>
 *     <li>嚴格尊重 AE2 原生規則：必須實際連通活躍的 ME 控制器且掛載至少 1 個真實 ME 存儲元件／驅動器，才允許存取。</li>
 *     <li>供模塊化 ME 輸入／輸出倉室與全服 SFU 自動化機器（旁貼 {@code ME_INTERFACE}）共用。</li>
 * </ul>
 */
public final class SlimeAEBridge {

    public static final String SLIMEAE_PLUGIN_NAME = "SlimeAEPlugin";
    public static final String ID_ME_INTERFACE = "ME_INTERFACE";
    public static final String ID_ME_PATTERN_INTERFACE = "ME_PATTERN_INTERFACE";
    public static final String ID_ME_IMPORT_BUS = "ME_IMPORT_BUS";
    public static final String ID_ME_EXPORT_BUS = "ME_EXPORT_BUS";
    public static final String ID_COOKING_ALLOCATOR = "COOKING_ALLOCATOR";
    public static final String ID_ME_CHARGER = "ME_CHARGER";
    public static final String ID_ME_INSCRIBER = "ME_INSCRIBER";

    public static final String ID_CRYSTAL_CERTUS_QUARTZ = "CRYSTAL_CERTUS_QUARTZ";
    public static final String ID_CHARGED_CRYSTAL_CERTUS_QUARTZ = "CHARGED_CRYSTAL_CERTUS_QUARTZ";
    public static final String ID_CERTUS_QUARTZ_DUST = "CERTUS_QUARTZ_DUST";
    public static final String ID_CRYSTAL_FLUIX = "CRYSTAL_FLUIX";
    public static final String ID_FLUIX_DUST = "FLUIX_DUST";

    private static final BlockFace[] SIX_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private static volatile boolean reflectionInitialized = false;
    private static volatile boolean reflectionReady = false;

    private static Method mGetNetworkData;
    private static Method mGetNetworkInfo;
    private static Method mGetStorage;
    private static Method mGetTempStorage;
    private static Method mGetStorages;
    private static Method mPushItem;
    private static Method mTakeItem;
    private static Method mGetStorageUnsafe;
    private static Method mToItemStacks;
    private static Constructor<?> cItemKey;
    private static Constructor<?> cItemRequest;

    private SlimeAEBridge() {
    }

    public static boolean isSlimeAEEnabled() {
        try {
            return Bukkit.getPluginManager() != null
                    && Bukkit.getPluginManager().isPluginEnabled(SLIMEAE_PLUGIN_NAME);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isAvailable() {
        if (!isSlimeAEEnabled()) return false;
        ensureReflection();
        return reflectionReady;
    }

    private static synchronized void ensureReflection() {
        if (reflectionInitialized) return;
        reflectionInitialized = true;
        try {
            Class<?> pluginCls = Class.forName("me.ddggdd135.slimeae.SlimeAEPlugin");
            Class<?> networkDataCls = Class.forName("me.ddggdd135.slimeae.core.NetworkData");
            Class<?> networkInfoCls = Class.forName("me.ddggdd135.slimeae.core.NetworkInfo");
            Class<?> storageCollectionCls = Class.forName("me.ddggdd135.slimeae.api.items.StorageCollection");
            Class<?> iStorageCls = Class.forName("me.ddggdd135.slimeae.api.interfaces.IStorage");
            Class<?> itemKeyCls = Class.forName("me.ddggdd135.guguslimefunlib.items.ItemKey");
            Class<?> itemRequestCls = Class.forName("me.ddggdd135.slimeae.api.items.ItemRequest");
            Class<?> itemStorageCls = Class.forName("me.ddggdd135.slimeae.api.items.ItemStorage");

            mGetNetworkData = pluginCls.getMethod("getNetworkData");
            mGetNetworkInfo = networkDataCls.getMethod("getNetworkInfo", Location.class);
            mGetStorage = networkInfoCls.getMethod("getStorage");
            mGetTempStorage = networkInfoCls.getMethod("getTempStorage");
            mGetStorages = storageCollectionCls.getMethod("getStorages");
            mPushItem = iStorageCls.getMethod("pushItem", ItemStack.class);
            mTakeItem = iStorageCls.getMethod("takeItem", itemRequestCls);
            mGetStorageUnsafe = iStorageCls.getMethod("getStorageUnsafe");
            mToItemStacks = itemStorageCls.getMethod("toItemStacks");
            cItemKey = itemKeyCls.getConstructor(ItemStack.class);
            cItemRequest = itemRequestCls.getConstructor(itemKeyCls, long.class);

            reflectionReady = true;
        } catch (Throwable ignored) {
            reflectionReady = false;
        }
    }

    public static boolean isMeInterfaceBlock(@Nullable Block block) {
        if (block == null || !isAvailable()) return false;
        try {
            SlimefunItem sf = BlockStorage.check(block);
            return sf != null && ID_ME_INTERFACE.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 取得指定 SlimeAE 網路方塊（ME 線纜／ME 介面／ME 控制器等）所屬的活躍 ME 網路操作句柄。
     * 嚴格驗證該網路已掛載至少 1 個真實 ME 存儲裝置（排除僅含唯讀 tempStorage 的空網）。
     */
    public static @Nullable NetworkHandle getNetworkHandleAt(@Nullable Block meBlock) {
        if (meBlock == null || !isAvailable()) return null;
        try {
            Object networkData = mGetNetworkData.invoke(null);
            if (networkData == null) return null;
            Object networkInfo = mGetNetworkInfo.invoke(networkData, meBlock.getLocation());
            if (networkInfo == null) return null;
            Object storageCol = mGetStorage.invoke(networkInfo);
            if (storageCol == null) return null;
            Object tempStorage = mGetTempStorage.invoke(networkInfo);
            Object storagesObj = mGetStorages.invoke(storageCol);
            if (!(storagesObj instanceof Collection<?> col)) return null;
            int realCount = 0;
            for (Object s : col) {
                if (s != null && s != tempStorage) realCount++;
            }
            if (realCount <= 0) {
                // 嚴格尊重 AE2：沒有真實硬碟／存儲元件的空網不允許讀寫
                return null;
            }
            return new NetworkHandle(meBlock.getLocation(), storageCol, realCount);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 掃描指定方塊 6 面相鄰位置，尋找連通的活躍 SlimeAE ME 網路（供模塊化 ME 輸入／輸出倉直連 ME 線纜使用）。
     */
    public static @Nullable NetworkHandle findAdjacentNetworkHandle(@Nullable Block origin) {
        if (origin == null || !isAvailable()) return null;
        for (BlockFace face : SIX_FACES) {
            NetworkHandle handle = getNetworkHandleAt(origin.getRelative(face));
            if (handle != null) {
                return handle;
            }
        }
        return null;
    }

    /**
     * 若相鄰方塊為活躍的 SlimeAE {@code ME_INTERFACE}，將其包裝為標準 {@link StorageEndpoint} 供全服 SFU 機器直連讀寫。
     */
    public static @Nullable StorageEndpoint resolveMeInterfaceEndpoint(@Nullable Block block) {
        if (!isMeInterfaceBlock(block)) return null;
        NetworkHandle handle = getNetworkHandleAt(block);
        if (handle == null) return null;
        return new MeInterfaceStorageEndpoint(block.getLocation(), handle);
    }

    public static @Nullable ItemStack createSlimeAEItem(String slimefunId, int amount) {
        if (slimefunId == null || slimefunId.isBlank() || amount <= 0) return null;
        try {
            SlimefunItem sf = SlimefunItem.getById(slimefunId);
            if (sf == null) return null;
            ItemStack item = sf.getItem().clone();
            item.setAmount(amount);
            return item;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 活躍 SlimeAE ME 網路句柄（透過標準 {@code IStorage} 讀寫 ME 硬碟網）。
     */
    public static final class NetworkHandle {
        private final Location anchorLocation;
        private final Object storageCollection;
        private final int realStorageCount;

        private NetworkHandle(Location anchorLocation, Object storageCollection, int realStorageCount) {
            this.anchorLocation = anchorLocation;
            this.storageCollection = storageCollection;
            this.realStorageCount = realStorageCount;
        }

        public Location anchorLocation() { return anchorLocation; }
        public int realStorageCount() { return realStorageCount; }

        /**
         * 將物品寫入 ME 網路硬碟；回傳未能寫入的剩餘物品（全數寫入時回傳 {@code null}，絕不虛空銷毀）。
         */
        public @Nullable ItemStack pushItem(@Nullable ItemStack item) {
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) return null;
            try {
                ItemStack working = item.clone();
                mPushItem.invoke(storageCollection, working);
                if (working.getType().isAir() || working.getAmount() <= 0) {
                    return null;
                }
                return working;
            } catch (Throwable ignored) {
                return item.clone();
            }
        }

        /**
         * 從 ME 網路硬碟精準取出最多 {@code requestedAmount} 個與 {@code template} 相同的物品。
         */
        public List<ItemStack> takeItem(@Nullable ItemStack template, int requestedAmount) {
            if (template == null || template.getType().isAir() || requestedAmount <= 0) return List.of();
            try {
                ItemStack one = template.clone();
                one.setAmount(1);
                Object key = cItemKey.newInstance(one);
                Object req = cItemRequest.newInstance(key, (long) requestedAmount);
                Object resultStorage = mTakeItem.invoke(storageCollection, req);
                if (resultStorage == null) return List.of();
                Object arrObj = mToItemStacks.invoke(resultStorage);
                if (!(arrObj instanceof ItemStack[] arr)) return List.of();
                List<ItemStack> out = new ArrayList<>(arr.length);
                for (ItemStack s : arr) {
                    if (s != null && !s.getType().isAir() && s.getAmount() > 0) {
                        out.add(s);
                    }
                }
                return out;
            } catch (Throwable ignored) {
                return List.of();
            }
        }

        /**
         * 取得 ME 網路內所有物品與精準數量的唯讀快照。
         */
        @SuppressWarnings("unchecked")
        public Map<ItemStack, Long> snapshotItems() {
            Map<ItemStack, Long> out = new LinkedHashMap<>();
            try {
                Object mapObj = mGetStorageUnsafe.invoke(storageCollection);
                if (mapObj instanceof Map<?, ?> rawMap) {
                    for (Map.Entry<?, ?> e : rawMap.entrySet()) {
                        if (e.getKey() instanceof ItemStack stack && e.getValue() instanceof Number n) {
                            long amt = n.longValue();
                            if (amt > 0 && !stack.getType().isAir()) {
                                ItemStack k = stack.clone();
                                k.setAmount(1);
                                out.merge(k, amt, Long::sum);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return out;
        }
    }

    /**
     * 將 SlimeAE {@code ME_INTERFACE} 轉接為 {@link StorageEndpoint}，讓 SFU 粉碎磨坊／農牧機／區塊破壞器／纜車貨運
     * 在旁貼 ME 介面時可直接把產物送進 ME 硬碟網或從 ME 拉料。
     */
    private static final class MeInterfaceStorageEndpoint implements StorageEndpoint {
        private final Location loc;
        private final NetworkHandle handle;

        private MeInterfaceStorageEndpoint(Location loc, NetworkHandle handle) {
            this.loc = loc;
            this.handle = handle;
        }

        @Override
        public EndpointKind kind() {
            return EndpointKind.SLIMEFUN_CHEST;
        }

        @Override
        public String displaySource() {
            return "SlimeAE ME 介面";
        }

        @Override
        public Location location() {
            return loc;
        }

        @Override
        public int usedSlots() {
            return 1;
        }

        @Override
        public int totalSlots() {
            return Math.max(1, handle.realStorageCount() * 63);
        }

        @Override
        public void collectItems(Map<ItemStack, Long> totals) {
            for (Map.Entry<ItemStack, Long> e : handle.snapshotItems().entrySet()) {
                totals.merge(e.getKey(), e.getValue(), Long::sum);
            }
        }

        @Override
        public @Nullable ItemStack insertIntoExisting(ItemStack remaining) {
            return handle.pushItem(remaining);
        }

        @Override
        public @Nullable ItemStack insertIntoEmpty(ItemStack remaining) {
            return handle.pushItem(remaining);
        }

        @Override
        public int extract(ItemStack template, int requestedAmount, List<ItemStack> extractedOut) {
            List<ItemStack> taken = handle.takeItem(template, requestedAmount);
            int total = 0;
            for (ItemStack s : taken) {
                extractedOut.add(s);
                total += s.getAmount();
            }
            return total;
        }
    }
}
