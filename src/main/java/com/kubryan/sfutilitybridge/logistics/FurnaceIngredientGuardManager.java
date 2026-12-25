package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlastFurnace;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Furnace;
import org.bukkit.block.Smoker;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.CookingRecipe;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.SmokingRecipe;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 熔爐／煙燻爐／高爐原料格守衛（#5）：
 * <ul>
 *     <li>自動依各爐種燒煉配方表快取判斷物品是否可燒，攔截漏斗／投擲器從上方推入不可燒雜物。</li>
 *     <li>透過相對位置精準區分「上方原料格」與「側面燃料格」，絕不誤擋煤炭等側面燃料供給，也不干涉下方抽成品與玩家手動放置。</li>
 *     <li>取消不可燒雜物後，自動觸發智慧跳格主動搬運，從上游剩餘格位挑出第一個可燒物品送入原料格，防止上游第 0 格雜物餓死熔爐。</li>
 * </ul>
 */
public final class FurnaceIngredientGuardManager implements Listener, BridgeModule {

    public enum FurnaceKind {
        FURNACE,
        SMOKER,
        BLAST_FURNACE
    }

    public enum FeedDirection {
        TOP_INGREDIENT,
        SIDE_FUEL,
        BOTTOM,
        UNKNOWN
    }

    private final SFUtilityBridge plugin;
    private volatile boolean enabled;
    private volatile boolean smartSkipAheadEnabled;
    private volatile boolean recipesLoaded;
    private volatile boolean slimefunPresent;

    private final Map<FurnaceKind, Set<Material>> smeltableMaterials = new EnumMap<>(FurnaceKind.class);
    private final Map<FurnaceKind, List<RecipeChoice.ExactChoice>> exactRecipeChoices = new EnumMap<>(FurnaceKind.class);

    public FurnaceIngredientGuardManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        for (FurnaceKind kind : FurnaceKind.values()) {
            smeltableMaterials.put(kind, EnumSet.noneOf(Material.class));
            exactRecipeChoices.put(kind, new ArrayList<>());
        }
        reload();
    }

    @Override
    public String id() {
        return "furnace-ingredient-guard";
    }

    @Override
    public String displayName() {
        return "熔爐原料格守衛";
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("furnace-ingredient-guard.enabled", true);
        this.smartSkipAheadEnabled = plugin.getConfig().getBoolean("furnace-ingredient-guard.smart-skip-ahead", true);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        this.recipesLoaded = false;
        HopperMoveEventGuardCheck.resetWarningState();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @Override
    public void disable() {
        shutdown();
    }

    public void shutdown() {
        LogisticsTransferHelper.clearState();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        rebuildRecipeCache();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (!enabled) {
            return;
        }
        if (!(event.getDestination() instanceof FurnaceInventory destFurnace)) {
            return;
        }
        FurnaceKind kind = resolveFurnaceKind(destFurnace.getHolder());
        if (kind == null) {
            return;
        }

        Inventory source = event.getSource();
        Location sourceLoc = source.getLocation();
        Location destLoc = destFurnace.getLocation();
        FeedDirection dir = classifyFeedDirection(sourceLoc, destLoc);

        if (dir == FeedDirection.SIDE_FUEL || dir == FeedDirection.BOTTOM) {
            return;
        }

        ItemStack movingItem = event.getItem();
        if (dir == FeedDirection.UNKNOWN && movingItem.getType().isFuel()) {
            // 虛擬來源無法判定方向時，優先保護燃料供給不誤擋
            return;
        }

        ensureRecipesLoaded();
        if (canSmelt(kind, movingItem)) {
            return;
        }

        // 不可燒物品：攔截推入原料格
        event.setCancelled(true);

        // 智慧跳格主動搬運：掃描上游剩餘格位，避免第 0 格雜物長期餓死熔爐
        if (smartSkipAheadEnabled && sourceLoc != null && destLoc != null) {
            scheduleSkipAheadToFurnace(sourceLoc, destLoc, kind);
        }
    }

    private void scheduleSkipAheadToFurnace(Location sourceLoc, Location destLoc, FurnaceKind kind) {
        String key = LogisticsTransferHelper.pairKey(sourceLoc, destLoc);
        Location srcCopy = sourceLoc.clone();
        Location dstCopy = destLoc.clone();

        LogisticsTransferHelper.trySchedule(plugin, key, () -> executeSkipAheadToFurnace(srcCopy, dstCopy, kind));
    }

    private void executeSkipAheadToFurnace(Location sourceLoc, Location destLoc, FurnaceKind expectedKind) {
        if (!enabled) {
            return;
        }
        World srcWorld = sourceLoc.getWorld();
        World dstWorld = destLoc.getWorld();
        if (srcWorld == null || dstWorld == null) {
            return;
        }
        if (!srcWorld.isChunkLoaded(sourceLoc.getBlockX() >> 4, sourceLoc.getBlockZ() >> 4)
                || !dstWorld.isChunkLoaded(destLoc.getBlockX() >> 4, destLoc.getBlockZ() >> 4)) {
            return;
        }
        if (LogisticsTransferHelper.isHopperRedstoneLocked(sourceLoc)) {
            return;
        }

        Block srcBlock = srcWorld.getBlockAt(sourceLoc.getBlockX(), sourceLoc.getBlockY(), sourceLoc.getBlockZ());
        Block dstBlock = dstWorld.getBlockAt(destLoc.getBlockX(), destLoc.getBlockY(), destLoc.getBlockZ());
        BlockData srcData = srcBlock.getBlockData();
        if (srcData instanceof Directional dir && dir.getFacing() != BlockFace.DOWN) {
            return;
        }
        BlockState srcState = srcBlock.getState();
        BlockState dstState = dstBlock.getState();

        if (!(srcState instanceof InventoryHolder srcHolder) || !(dstState instanceof Furnace furnaceState)) {
            return;
        }
        if (resolveFurnaceKind(furnaceState) != expectedKind) {
            return;
        }

        Inventory sourceInv = srcHolder.getInventory();
        FurnaceInventory furnaceInv = furnaceState.getInventory();
        ItemStack currentSmelting = furnaceInv.getSmelting();

        int slotIndex = findFirstSmeltableTransferSlot(sourceInv, currentSmelting, item -> canSmelt(expectedKind, item));
        if (slotIndex < 0) {
            return;
        }

        ItemStack sourceStack = sourceInv.getItem(slotIndex);
        if (sourceStack == null || sourceStack.getType().isAir() || sourceStack.getAmount() <= 0) {
            return;
        }

        // 原子搬運 1 個物品進入原料格（slot 0）
        if (currentSmelting == null || currentSmelting.getType().isAir()) {
            ItemStack single = sourceStack.clone();
            single.setAmount(1);
            furnaceInv.setSmelting(single);
        } else {
            if (!currentSmelting.isSimilar(sourceStack) || currentSmelting.getAmount() >= currentSmelting.getMaxStackSize()) {
                return;
            }
            currentSmelting.setAmount(currentSmelting.getAmount() + 1);
            furnaceInv.setSmelting(currentSmelting);
        }

        if (sourceStack.getAmount() <= 1) {
            sourceInv.setItem(slotIndex, null);
        } else {
            sourceStack.setAmount(sourceStack.getAmount() - 1);
            sourceInv.setItem(slotIndex, sourceStack);
        }
    }

    private void ensureRecipesLoaded() {
        if (!recipesLoaded) {
            rebuildRecipeCache();
        }
    }

    public synchronized void rebuildRecipeCache() {
        Map<FurnaceKind, Set<Material>> nextMaterials = new EnumMap<>(FurnaceKind.class);
        Map<FurnaceKind, List<RecipeChoice.ExactChoice>> nextExact = new EnumMap<>(FurnaceKind.class);
        for (FurnaceKind kind : FurnaceKind.values()) {
            nextMaterials.put(kind, EnumSet.noneOf(Material.class));
            nextExact.put(kind, new ArrayList<>());
        }

        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe recipe = it.next();
            FurnaceKind kind = null;
            if (recipe instanceof BlastingRecipe) {
                kind = FurnaceKind.BLAST_FURNACE;
            } else if (recipe instanceof SmokingRecipe) {
                kind = FurnaceKind.SMOKER;
            } else if (recipe instanceof FurnaceRecipe) {
                kind = FurnaceKind.FURNACE;
            }
            if (kind == null) {
                continue;
            }

            CookingRecipe<?> cooking = (CookingRecipe<?>) recipe;
            RecipeChoice choice = cooking.getInputChoice();
            if (choice instanceof RecipeChoice.MaterialChoice mc) {
                nextMaterials.get(kind).addAll(mc.getChoices());
            } else if (choice instanceof RecipeChoice.ExactChoice ec) {
                nextExact.get(kind).add(ec);
            } else {
                ItemStack input = cooking.getInput();
                if (input != null && !input.getType().isAir()) {
                    nextMaterials.get(kind).add(input.getType());
                }
            }
        }

        for (FurnaceKind kind : FurnaceKind.values()) {
            smeltableMaterials.put(kind, nextMaterials.get(kind));
            exactRecipeChoices.put(kind, nextExact.get(kind));
        }
        recipesLoaded = true;
    }

    public boolean canSmelt(FurnaceKind kind, ItemStack item) {
        if (kind == null || item == null || item.getType().isAir()) {
            return false;
        }
        if (!recipesLoaded) {
            rebuildRecipeCache();
        }
        List<RecipeChoice.ExactChoice> exacts = exactRecipeChoices.get(kind);
        if (exacts != null) {
            for (RecipeChoice.ExactChoice exact : exacts) {
                if (exact.test(item)) {
                    return true;
                }
            }
        }
        boolean isSlimefunCustom = isSlimefunItem(item);
        return evaluateSmeltability(
                smeltableMaterials.getOrDefault(kind, Set.of()).contains(item.getType()),
                false,
                isSlimefunCustom
        );
    }

    private boolean isSlimefunItem(ItemStack item) {
        if (!slimefunPresent) {
            return false;
        }
        try {
            return SlimefunItem.getByItem(item) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static FurnaceKind resolveFurnaceKind(InventoryHolder holder) {
        if (holder instanceof BlastFurnace) {
            return FurnaceKind.BLAST_FURNACE;
        }
        if (holder instanceof Smoker) {
            return FurnaceKind.SMOKER;
        }
        if (holder instanceof Furnace) {
            return FurnaceKind.FURNACE;
        }
        return null;
    }

    public static FeedDirection classifyFeedDirection(Location sourceLoc, Location destLoc) {
        if (sourceLoc == null || destLoc == null) {
            return FeedDirection.UNKNOWN;
        }
        if (sourceLoc.getWorld() == null || destLoc.getWorld() == null
                || !sourceLoc.getWorld().equals(destLoc.getWorld())) {
            return FeedDirection.UNKNOWN;
        }
        return classifyFeedDirection(
                sourceLoc.getBlockX(), sourceLoc.getBlockY(), sourceLoc.getBlockZ(),
                destLoc.getBlockX(), destLoc.getBlockY(), destLoc.getBlockZ()
        );
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線單元測試安全呼叫）
    // =========================================================================

    public static FeedDirection classifyFeedDirection(
            int sourceX, int sourceY, int sourceZ,
            int destX, int destY, int destZ
    ) {
        int dy = sourceY - destY;
        if (dy > 0 && sourceX == destX && sourceZ == destZ) {
            return FeedDirection.TOP_INGREDIENT;
        }
        if (dy == 0) {
            int manhattanXZ = Math.abs(sourceX - destX) + Math.abs(sourceZ - destZ);
            if (manhattanXZ == 1) {
                return FeedDirection.SIDE_FUEL;
            }
        }
        if (dy < 0 && sourceX == destX && sourceZ == destZ) {
            return FeedDirection.BOTTOM;
        }
        return FeedDirection.UNKNOWN;
    }

    /**
     * 純邏輯可燒判斷：
     * - 命中精確配方（含自訂擴充註冊的 ExactChoice）→ 一律允許
     * - Slimefun 自訂物品未命中精確配方 → 擋下（避免原版材質誤判塞爆熔爐）
     * - 一般原版物品 → 依爐種材質配方快取決定
     */
    public static boolean evaluateSmeltability(
            boolean inVanillaMaterialCache,
            boolean matchedExactRecipe,
            boolean isSlimefunCustomItem
    ) {
        if (matchedExactRecipe) {
            return true;
        }
        if (isSlimefunCustomItem) {
            return false;
        }
        return inVanillaMaterialCache;
    }

    /**
     * 在上游容器內尋找第一個「可燒且能放進目前原料格」的格位索引；找不到回傳 -1。
     */
    public static int findFirstSmeltableTransferSlot(
            Inventory sourceInv,
            ItemStack currentSmelting,
            Predicate<ItemStack> smeltableCheck
    ) {
        if (sourceInv == null || smeltableCheck == null) {
            return -1;
        }
        boolean slotEmpty = (currentSmelting == null || currentSmelting.getType().isAir());
        if (!slotEmpty && currentSmelting.getAmount() >= currentSmelting.getMaxStackSize()) {
            return -1;
        }
        int size = sourceInv.getSize();
        for (int i = 0; i < size; i++) {
            ItemStack candidate = sourceInv.getItem(i);
            if (candidate == null || candidate.getType().isAir() || candidate.getAmount() <= 0) {
                continue;
            }
            if (!smeltableCheck.test(candidate)) {
                continue;
            }
            if (slotEmpty || currentSmelting.isSimilar(candidate)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 純邏輯陣列版跳格選位器（供離線單元測試使用，無需 Bukkit Inventory 實例）。
     */
    public static int selectSkipAheadSlot(
            String[] sourceKeys,
            String currentSmeltingKey,
            int currentSmeltingAmount,
            int maxStackSize,
            Predicate<String> isSmeltableKey
    ) {
        if (sourceKeys == null || isSmeltableKey == null) {
            return -1;
        }
        boolean slotEmpty = (currentSmeltingKey == null || currentSmeltingKey.isEmpty() || currentSmeltingAmount <= 0);
        if (!slotEmpty && currentSmeltingAmount >= maxStackSize) {
            return -1;
        }
        for (int i = 0; i < sourceKeys.length; i++) {
            String key = sourceKeys[i];
            if (key == null || key.isEmpty()) {
                continue;
            }
            if (!isSmeltableKey.test(key)) {
                continue;
            }
            if (slotEmpty || currentSmeltingKey.equals(key)) {
                return i;
            }
        }
        return -1;
    }
}
