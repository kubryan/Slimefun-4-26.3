package com.kubryan.sfutilitybridge.sort;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.EnergyNetComponent;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.ChestBoat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class AutoSortManager implements Listener {

    private static final int MAIN_INV_START = 9;
    private static final int MAIN_INV_END = 35; // 含第 35 格，共 27 格主背包（絕不動 0~8 快捷欄）

    private static final Set<Material> EXTRA_TOOLS = Set.of(
            Material.BOW,
            Material.CROSSBOW,
            Material.TRIDENT,
            Material.MACE,
            Material.SHIELD,
            Material.FISHING_ROD,
            Material.FLINT_AND_STEEL,
            Material.SHEARS,
            Material.BRUSH,
            Material.SPYGLASS,
            Material.COMPASS,
            Material.RECOVERY_COMPASS,
            Material.CLOCK,
            Material.LEAD,
            Material.NAME_TAG,
            Material.SADDLE,
            Material.CARROT_ON_A_STICK,
            Material.WARPED_FUNGUS_ON_A_STICK
    );

    private static final Set<Material> EXTRA_ARMOR = Set.of(
            Material.TURTLE_HELMET,
            Material.ELYTRA,
            Material.LEATHER_HORSE_ARMOR,
            Material.IRON_HORSE_ARMOR,
            Material.GOLDEN_HORSE_ARMOR,
            Material.DIAMOND_HORSE_ARMOR,
            Material.WOLF_ARMOR
    );

    private static final Set<Material> POTION_AND_ENCHANT_ITEMS = Set.of(
            Material.POTION,
            Material.SPLASH_POTION,
            Material.LINGERING_POTION,
            Material.TIPPED_ARROW,
            Material.EXPERIENCE_BOTTLE,
            Material.GLASS_BOTTLE,
            Material.OMINOUS_BOTTLE,
            Material.ENCHANTED_BOOK,
            Material.DRAGON_BREATH,
            Material.BLAZE_POWDER,
            Material.NETHER_WART,
            Material.FERMENTED_SPIDER_EYE,
            Material.GLISTERING_MELON_SLICE,
            Material.RABBIT_FOOT,
            Material.PUFFERFISH,
            Material.MAGMA_CREAM,
            Material.PHANTOM_MEMBRANE
    );

    private static final Set<Material> REDSTONE_AND_TRANSPORT_ITEMS = Set.of(
            Material.REDSTONE,
            Material.REDSTONE_TORCH,
            Material.REDSTONE_BLOCK,
            Material.REPEATER,
            Material.COMPARATOR,
            Material.PISTON,
            Material.STICKY_PISTON,
            Material.OBSERVER,
            Material.DISPENSER,
            Material.DROPPER,
            Material.HOPPER,
            Material.CRAFTER,
            Material.LEVER,
            Material.TRIPWIRE_HOOK,
            Material.DAYLIGHT_DETECTOR,
            Material.TARGET,
            Material.SCULK_SENSOR,
            Material.CALIBRATED_SCULK_SENSOR,
            Material.REDSTONE_LAMP,
            Material.NOTE_BLOCK,
            Material.JUKEBOX,
            Material.TNT,
            Material.SLIME_BLOCK,
            Material.HONEY_BLOCK,
            Material.MINECART,
            Material.CHEST_MINECART,
            Material.FURNACE_MINECART,
            Material.HOPPER_MINECART,
            Material.TNT_MINECART
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey invAutoSortKey;
    private final NamespacedKey containerAutoSortKey;
    private final NamespacedKey quickSortKey;
    private final NamespacedKey categoryOrderKey;

    private final Map<UUID, PlayerSortSettings> settingsCache = new HashMap<>();

    private boolean featureEnabled;
    private boolean defaultInvAutoSort;
    private boolean defaultContainerAutoSort;
    private boolean defaultQuickSort;
    private boolean playSortSound;

    public AutoSortManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.invAutoSortKey = new NamespacedKey(plugin, "auto_sort_inv_enabled");
        this.containerAutoSortKey = new NamespacedKey(plugin, "auto_sort_container_enabled");
        this.quickSortKey = new NamespacedKey(plugin, "auto_sort_quick_enabled");
        this.categoryOrderKey = new NamespacedKey(plugin, "auto_sort_category_order");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("auto-sort.enabled", true);
        this.defaultInvAutoSort = plugin.getConfig().getBoolean("auto-sort.default-inventory-enabled", false);
        this.defaultContainerAutoSort = plugin.getConfig().getBoolean("auto-sort.default-container-enabled", false);
        this.defaultQuickSort = plugin.getConfig().getBoolean("auto-sort.default-quick-enabled", true);
        this.playSortSound = plugin.getConfig().getBoolean("auto-sort.play-sound", true);
        settingsCache.clear();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        settingsCache.remove(event.getPlayer().getUniqueId());
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public PlayerSortSettings getSettings(Player player) {
        if (player == null) {
            return new PlayerSortSettings(defaultInvAutoSort, defaultContainerAutoSort, defaultQuickSort, SortCategory.defaultOrder());
        }
        return settingsCache.computeIfAbsent(player.getUniqueId(), uuid -> loadFromPdc(player));
    }

    public boolean isInventoryAutoSortEnabled(Player player) {
        return featureEnabled && player != null && getSettings(player).inventoryAutoSort();
    }

    public boolean isContainerAutoSortEnabled(Player player) {
        return featureEnabled && player != null && getSettings(player).containerAutoSort();
    }

    public boolean isQuickSortEnabled(Player player) {
        return featureEnabled && player != null && getSettings(player).quickSort();
    }

    public List<SortCategory> getCategoryOrder(Player player) {
        return getSettings(player).categoryOrder();
    }

    public boolean toggleInventoryAutoSort(Player player) {
        PlayerSortSettings current = getSettings(player);
        boolean next = !current.inventoryAutoSort();
        player.getPersistentDataContainer().set(invAutoSortKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        settingsCache.put(player.getUniqueId(), new PlayerSortSettings(next, current.containerAutoSort(), current.quickSort(), current.categoryOrder()));
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    public boolean toggleContainerAutoSort(Player player) {
        PlayerSortSettings current = getSettings(player);
        boolean next = !current.containerAutoSort();
        player.getPersistentDataContainer().set(containerAutoSortKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        settingsCache.put(player.getUniqueId(), new PlayerSortSettings(current.inventoryAutoSort(), next, current.quickSort(), current.categoryOrder()));
        return next;
    }

    public boolean toggleQuickSort(Player player) {
        PlayerSortSettings current = getSettings(player);
        boolean next = !current.quickSort();
        player.getPersistentDataContainer().set(quickSortKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        settingsCache.put(player.getUniqueId(), new PlayerSortSettings(current.inventoryAutoSort(), current.containerAutoSort(), next, current.categoryOrder()));
        return next;
    }

    public boolean moveCategory(Player player, int index, int delta) {
        if (player == null || delta == 0) {
            return false;
        }
        PlayerSortSettings current = getSettings(player);
        List<SortCategory> list = new ArrayList<>(current.categoryOrder());
        int targetIndex = index + delta;
        if (index < 0 || index >= list.size() || targetIndex < 0 || targetIndex >= list.size()) {
            return false;
        }
        SortCategory moved = list.remove(index);
        list.add(targetIndex, moved);
        saveCategoryOrder(player, current, list);
        return true;
    }

    public void resetCategoryOrder(Player player) {
        if (player == null) {
            return;
        }
        PlayerSortSettings current = getSettings(player);
        player.getPersistentDataContainer().remove(categoryOrderKey);
        settingsCache.put(
                player.getUniqueId(),
                new PlayerSortSettings(current.inventoryAutoSort(), current.containerAutoSort(), current.quickSort(), SortCategory.defaultOrder())
        );
    }

    private void saveCategoryOrder(Player player, PlayerSortSettings current, List<SortCategory> newOrder) {
        List<SortCategory> normalized = List.copyOf(SortCategory.normalizeOrder(newOrder));
        player.getPersistentDataContainer().set(categoryOrderKey, PersistentDataType.STRING, SortCategory.serializeOrder(normalized));
        settingsCache.put(
                player.getUniqueId(),
                new PlayerSortSettings(current.inventoryAutoSort(), current.containerAutoSort(), current.quickSort(), normalized)
        );
    }

    private PlayerSortSettings loadFromPdc(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Byte invStored = pdc.get(invAutoSortKey, PersistentDataType.BYTE);
        Byte containerStored = pdc.get(containerAutoSortKey, PersistentDataType.BYTE);
        Byte quickStored = pdc.get(quickSortKey, PersistentDataType.BYTE);
        String orderStored = pdc.get(categoryOrderKey, PersistentDataType.STRING);

        boolean invEnabled = (invStored == null) ? defaultInvAutoSort : invStored == (byte) 1;
        boolean containerEnabled = (containerStored == null) ? defaultContainerAutoSort : containerStored == (byte) 1;
        boolean quickEnabled = (quickStored == null) ? defaultQuickSort : quickStored == (byte) 1;
        List<SortCategory> order = SortCategory.deserializeOrder(orderStored);

        return new PlayerSortSettings(invEnabled, containerEnabled, quickEnabled, order);
    }

    // =========================================================================
    // 事件監聽：開啟自動整理 & Shift + 右鍵空格快捷整理
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!featureEnabled || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        boolean sortInv = isInventoryAutoSortEnabled(player);
        boolean sortContainer = isContainerAutoSortEnabled(player);
        if (!sortInv && !sortContainer) {
            return;
        }

        Inventory topInventory = event.getInventory();
        if (isPluginCustomMenu(topInventory)) {
            return;
        }

        // 延後 1 tick 待介面完成開啟後執行一次，同一開啟階段內不重複觸發
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (!player.getOpenInventory().getTopInventory().equals(topInventory)) {
                return;
            }

            boolean sortedAny = false;
            if (sortContainer && isSortableContainer(topInventory, player)) {
                sortedAny |= sortContainerInventory(topInventory, player);
            }
            if (sortInv) {
                sortedAny |= sortPlayerMainInventory(player);
            }
            if (sortedAny) {
                playSortFeedbackSound(player);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!featureEnabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        // 靈魂出竅、跨帳號背包鎖定或開啟本插件虛擬選單期間禁止 Shift+右鍵整理
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (plugin.getLinkedInventoryManager() != null
                && plugin.getLinkedInventoryManager().getSessionByTarget(player.getUniqueId()) != null) {
            return;
        }
        org.bukkit.inventory.InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        if (topHolder instanceof com.kubryan.sfutilitybridge.gui.BaseMenu
                || topHolder instanceof com.kubryan.sfutilitybridge.gui.LinkedInventoryMenu
                || topHolder instanceof com.kubryan.sfutilitybridge.shulker.ShulkerOpenInHandManager.ShulkerSessionHolder) {
            return;
        }
        if (event.getClick() != ClickType.SHIFT_RIGHT) {
            return;
        }
        // 游標必須為空，避免手持物品時誤觸
        ItemStack cursor = event.getCursor();
        if (cursor != null && !cursor.getType().isAir()) {
            return;
        }
        // 點擊的格子必須是空格
        ItemStack currentItem = event.getCurrentItem();
        if (currentItem != null && !currentItem.getType().isAir()) {
            return;
        }
        if (!isQuickSortEnabled(player)) {
            return;
        }

        Inventory clickedInv = event.getClickedInventory();
        if (clickedInv == null) {
            return;
        }

        if (clickedInv.equals(player.getInventory())) {
            int slot = event.getSlot();
            // 僅允許點擊主背包空格（9~35 格），排除快捷欄（0~8）、裝備欄（36~39）與副手（40）
            if (slot < MAIN_INV_START || slot > MAIN_INV_END) {
                return;
            }
            event.setCancelled(true);
            boolean changed = sortPlayerMainInventory(player);
            playSortFeedbackSound(player);
            player.sendActionBar(Component.text(
                    changed ? "✔ 已整理主背包物品" : "ℹ 主背包已處於整齊狀態",
                    changed ? NamedTextColor.GREEN : NamedTextColor.GRAY
            ));
            return;
        }

        if (clickedInv.equals(event.getView().getTopInventory()) && isSortableContainer(clickedInv, player)) {
            event.setCancelled(true);
            boolean changed = sortContainerInventory(clickedInv, player);
            playSortFeedbackSound(player);
            player.sendActionBar(Component.text(
                    changed ? "✔ 已整理容器物品" : "ℹ 容器已處於整齊狀態",
                    changed ? NamedTextColor.GREEN : NamedTextColor.GRAY
            ));
        }
    }

    // =========================================================================
    // 核心整理與物品安全合併邏輯
    // =========================================================================

    public boolean sortPlayerMainInventory(Player player) {
        if (!featureEnabled || player == null || !player.isOnline()) {
            return false;
        }
        PlayerInventory inv = player.getInventory();
        int slotCount = (MAIN_INV_END - MAIN_INV_START) + 1;
        List<ItemStack> before = new ArrayList<>(slotCount);
        for (int slot = MAIN_INV_START; slot <= MAIN_INV_END; slot++) {
            ItemStack item = inv.getItem(slot);
            before.add((item == null || item.getType().isAir()) ? null : item.clone());
        }

        List<ItemStack> after = computeSortedSlots(before, slotCount, getCategoryOrder(player));
        if (after == null || isSameSlotLayout(before, after)) {
            return false;
        }

        for (int i = 0; i < slotCount; i++) {
            inv.setItem(MAIN_INV_START + i, after.get(i));
        }
        return true;
    }

    public boolean sortContainerInventory(Inventory container, Player actor) {
        if (!featureEnabled || !isSortableContainer(container, actor)) {
            return false;
        }
        int slotCount = container.getSize();
        List<ItemStack> before = new ArrayList<>(slotCount);
        for (int slot = 0; slot < slotCount; slot++) {
            ItemStack item = container.getItem(slot);
            before.add((item == null || item.getType().isAir()) ? null : item.clone());
        }

        List<ItemStack> after = computeSortedSlots(before, slotCount, getCategoryOrder(actor));
        if (after == null || isSameSlotLayout(before, after)) {
            return false;
        }

        for (int i = 0; i < slotCount; i++) {
            container.setItem(i, after.get(i));
        }
        return true;
    }

    private List<ItemStack> computeSortedSlots(List<ItemStack> beforeSlots, int slotCount, List<SortCategory> categoryOrder) {
        List<ItemStack> rawItems = new ArrayList<>();
        int totalBefore = 0;

        for (ItemStack item : beforeSlots) {
            if (item != null && !item.getType().isAir()) {
                rawItems.add(item.clone());
                totalBefore += item.getAmount();
            }
        }

        if (rawItems.isEmpty()) {
            return null;
        }

        // 僅在完整物品資料完全一致（ItemStack#isSimilar）時合併堆疊
        List<ItemStack> merged = new ArrayList<>(rawItems.size());
        for (ItemStack incoming : rawItems) {
            int maxStack = Math.max(1, incoming.getMaxStackSize());
            for (ItemStack existing : merged) {
                if (existing.getAmount() < maxStack && existing.isSimilar(incoming)) {
                    int space = maxStack - existing.getAmount();
                    int move = Math.min(space, incoming.getAmount());
                    existing.setAmount(existing.getAmount() + move);
                    incoming.setAmount(incoming.getAmount() - move);
                    if (incoming.getAmount() <= 0) {
                        break;
                    }
                }
            }
            if (incoming.getAmount() > 0) {
                merged.add(incoming);
            }
        }

        Map<SortCategory, Integer> priorityMap = new EnumMap<>(SortCategory.class);
        List<SortCategory> normalizedOrder = SortCategory.normalizeOrder(categoryOrder);
        for (int i = 0; i < normalizedOrder.size(); i++) {
            priorityMap.put(normalizedOrder.get(i), i);
        }

        merged.sort(buildItemComparator(priorityMap));

        // 總量守恆校驗：確保整理前後總物品數與格數上限絕不異常
        int totalAfter = 0;
        for (ItemStack stack : merged) {
            totalAfter += stack.getAmount();
        }
        if (totalAfter != totalBefore || merged.size() > slotCount) {
            plugin.getLogger().warning("自動整理校驗異常（整理前後物品數量不一致），已中止本次寫入以保護物品。");
            return null;
        }

        List<ItemStack> result = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) {
            result.add(i < merged.size() ? merged.get(i) : null);
        }
        return result;
    }

    private Comparator<ItemStack> buildItemComparator(Map<SortCategory, Integer> priorityMap) {
        return Comparator
                .comparingInt((ItemStack item) -> priorityMap.getOrDefault(classifyItem(item), Integer.MAX_VALUE))
                .thenComparing(this::resolveSortableName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(this::resolveSortableName)
                .thenComparing(item -> item.getType().name())
                .thenComparingInt(AutoSortManager::resolveDamageValue)
                .thenComparing(Comparator.comparingInt(ItemStack::getAmount).reversed());
    }

    // =========================================================================
    // 儲存型容器白名單與保護檢查
    // =========================================================================

    public boolean isSortableContainer(Inventory inv, Player player) {
        if (inv == null || isPluginCustomMenu(inv)) {
            return false;
        }

        InventoryType type = inv.getType();
        if (type == InventoryType.ENDER_CHEST) {
            return true;
        }
        if (type != InventoryType.CHEST && type != InventoryType.BARREL && type != InventoryType.SHULKER_BOX) {
            return false;
        }

        InventoryHolder holder = inv.getHolder();
        boolean allowedHolder = (holder instanceof Chest)
                || (holder instanceof DoubleChest)
                || (holder instanceof Barrel)
                || (holder instanceof ShulkerBox)
                || (holder instanceof StorageMinecart)
                || (holder instanceof ChestBoat);
        if (!allowedHolder) {
            return false;
        }

        boolean sfEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        if (holder instanceof Container container) {
            Block block = container.getBlock();
            if (sfEnabled) {
                if (BlockStorage.check(block) != null) {
                    return false;
                }
                if (player != null && !Slimefun.getProtectionManager().hasPermission(player, block, Interaction.INTERACT_BLOCK)) {
                    return false;
                }
            }
        } else if (holder instanceof DoubleChest doubleChest) {
            if (!isChestSideAllowed(doubleChest.getLeftSide(), player, sfEnabled)
                    || !isChestSideAllowed(doubleChest.getRightSide(), player, sfEnabled)) {
                return false;
            }
        } else if (holder instanceof Entity entity) {
            if (sfEnabled && player != null
                    && !Slimefun.getProtectionManager().hasPermission(player, entity.getLocation(), Interaction.INTERACT_ENTITY)) {
                return false;
            }
        }

        return true;
    }

    private boolean isChestSideAllowed(InventoryHolder side, Player player, boolean sfEnabled) {
        if (!(side instanceof Container container)) {
            return true;
        }
        Block block = container.getBlock();
        if (sfEnabled) {
            if (BlockStorage.check(block) != null) {
                return false;
            }
            if (player != null && !Slimefun.getProtectionManager().hasPermission(player, block, Interaction.INTERACT_BLOCK)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPluginCustomMenu(Inventory inv) {
        if (inv == null) {
            return true;
        }
        InventoryType type = inv.getType();
        InventoryHolder holder = inv.getHolder();
        if (holder instanceof BaseMenu) {
            return true;
        }
        // 終界箱在 Bukkit 中 holder 固定為 null，屬於合法原版儲物容器
        if (type == InventoryType.ENDER_CHEST) {
            return false;
        }
        // 原版儲物容器白名單（其餘所有 holder == null 的虛擬箱子介面，如 Networks／SlimeAE／SimpleStorage／各擴充無線終端，皆視為插件自訂選單，開啟時絕不觸發自動排序）
        if (holder == null) {
            return type == InventoryType.CHEST || type == InventoryType.BARREL || type == InventoryType.HOPPER
                    || type == InventoryType.DISPENSER || type == InventoryType.DROPPER;
        }
        if (holder instanceof Chest
                || holder instanceof DoubleChest
                || holder instanceof Barrel
                || holder instanceof ShulkerBox
                || holder instanceof StorageMinecart
                || holder instanceof ChestBoat
                || holder instanceof Player) {
            return false;
        }
        return true;
    }

    // =========================================================================
    // 大分類辨識與名稱解析
    // =========================================================================

    public SortCategory classifyItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return SortCategory.MISC;
        }

        Material mat = item.getType();
        SlimefunItem sfItem = Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                ? SlimefunItem.getByItem(item)
                : null;

        if (sfItem != null) {
            if (isArmorMaterial(mat)) {
                return SortCategory.ARMOR;
            }
            if (isToolOrWeaponMaterial(mat)) {
                return SortCategory.TOOLS_WEAPONS;
            }
            String addonName = (sfItem.getAddon() != null) ? sfItem.getAddon().getName() : null;
            SortCategory addonOverride = classifySlimefunAddonFoodOrPotion(
                    sfItem.getId(), addonName, sfItem.getClass().getName(), mat, hasSlimefunFoodValue(sfItem)
            );
            if (addonOverride != null) {
                return addonOverride;
            }
            if (mat.isEdible() && !POTION_AND_ENCHANT_ITEMS.contains(mat)) {
                return SortCategory.FOOD;
            }
            if (isSlimefunMachine(sfItem, mat)) {
                return SortCategory.SLIMEFUN_MACHINES;
            }
            return SortCategory.SLIMEFUN_ITEMS;
        }

        if (isArmorMaterial(mat)) {
            return SortCategory.ARMOR;
        }
        if (isToolOrWeaponMaterial(mat)) {
            return SortCategory.TOOLS_WEAPONS;
        }
        if (mat.isEdible() && !POTION_AND_ENCHANT_ITEMS.contains(mat)) {
            return SortCategory.FOOD;
        }
        if (POTION_AND_ENCHANT_ITEMS.contains(mat)) {
            return SortCategory.POTIONS;
        }
        if (REDSTONE_AND_TRANSPORT_ITEMS.contains(mat)
                || Tag.RAILS.isTagged(mat)
                || Tag.DOORS.isTagged(mat)
                || Tag.TRAPDOORS.isTagged(mat)
                || Tag.FENCE_GATES.isTagged(mat)
                || Tag.BUTTONS.isTagged(mat)
                || Tag.PRESSURE_PLATES.isTagged(mat)
                || Tag.ITEMS_BOATS.isTagged(mat)) {
            return SortCategory.REDSTONE;
        }
        if (!mat.isBlock() || isNonBlockResourceMaterial(mat)) {
            return SortCategory.MATERIALS;
        }
        return SortCategory.BLOCKS;
    }

    /**
     * 純邏輯分類 Slimefun 擴充食物（ExoticGarden／Gastronomicon 頭顱美食、Slimefun 果汁與肉乾）與
     * 擴充藥水（PotionExpansion／AlchimiaVitae），使其歸位至「食物」或「藥水」而非雜項黏液物。
     */
    public static @org.jetbrains.annotations.Nullable SortCategory classifySlimefunAddonFoodOrPotion(
            @org.jetbrains.annotations.Nullable String sfId,
            @org.jetbrains.annotations.Nullable String addonName,
            @org.jetbrains.annotations.Nullable String className,
            @org.jetbrains.annotations.Nullable Material mat,
            boolean hasFoodValueMethod
    ) {
        String id = sfId != null ? sfId.trim().toUpperCase(Locale.ROOT) : "";
        String addon = addonName != null ? addonName.trim().toLowerCase(Locale.ROOT) : "";
        String cls = className != null ? className.toLowerCase(Locale.ROOT) : "";

        // 1. 具明確食物數值（ExoticGarden CustomFood / Gastronomicon 料理 / Slimefun Juice & Jerky）
        if (hasFoodValueMethod
                || cls.contains("customfood")
                || cls.contains("gastrofood")
                || cls.contains("ecologyfishdish")
                || cls.endsWith(".juice")
                || cls.contains("meatjerky")
                || cls.contains("monsterjerky")) {
            return SortCategory.FOOD;
        }

        // 2. ExoticGarden / Gastronomicon 頭顱類料理（排除灌木、樹苗與機器方塊）
        if ((addon.equals("exoticgarden") || addon.equals("gastronomicon"))
                && mat == Material.PLAYER_HEAD
                && !id.contains("BUSH")
                && !id.contains("PLANT")
                && !id.contains("SAPLING")
                && !id.contains("TREE")
                && !id.contains("SEED")
                && !id.contains("MACHINE")
                && !id.contains("KITCHEN")
                && !id.contains("OVEN")
                && !id.contains("STATION")) {
            return SortCategory.FOOD;
        }

        // 3. PotionExpansion / AlchimiaVitae 或藥水瓶材質黏液藥劑歸進「藥水」分類
        boolean isPotionMat = mat == Material.POTION
                || mat == Material.SPLASH_POTION
                || mat == Material.LINGERING_POTION;
        if (isPotionMat) {
            return SortCategory.POTIONS;
        }
        if ((addon.equals("potionexpansion") || addon.equals("alchimiavitae"))
                && (mat == Material.HONEY_BOTTLE || id.contains("POTION") || id.contains("ELIXIR") || id.contains("BREW"))) {
            return SortCategory.POTIONS;
        }

        return null;
    }

    private static boolean hasSlimefunFoodValue(SlimefunItem sfItem) {
        if (sfItem == null) {
            return false;
        }
        for (String methodName : new String[]{"getFoodValue", "getHunger", "getFoodLevel"}) {
            try {
                java.lang.reflect.Method m = sfItem.getClass().getMethod(methodName);
                if (m.getParameterCount() == 0 && m.invoke(sfItem) instanceof Number n && n.intValue() > 0) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static boolean isSlimefunMachine(SlimefunItem sfItem, Material mat) {
        if (sfItem instanceof EnergyNetComponent) {
            return true;
        }
        ItemGroup group = sfItem.getItemGroup();
        if (group != null) {
            String key = group.getKey().getKey().toLowerCase(Locale.ROOT);
            if (key.contains("machine")
                    || key.contains("electric")
                    || key.contains("energy")
                    || key.contains("generator")
                    || key.contains("cargo")
                    || key.contains("android")
                    || key.contains("gps")
                    || key.contains("technical")) {
                return true;
            }
        }
        String id = sfItem.getId().toUpperCase(Locale.ROOT);
        return mat.isBlock() && (id.contains("MACHINE")
                || id.contains("GENERATOR")
                || id.contains("FURNACE")
                || id.contains("SMELTERY")
                || id.contains("GRINDER")
                || id.contains("COMPRESSOR")
                || id.contains("CRUSHER")
                || id.contains("REACTOR")
                || id.contains("CARGO")
                || id.contains("CAPACITOR"));
    }

    private static boolean isArmorMaterial(Material mat) {
        if (EXTRA_ARMOR.contains(mat)) {
            return true;
        }
        String name = mat.name();
        return name.endsWith("_HELMET")
                || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS")
                || name.endsWith("_BOOTS");
    }

    private static boolean isToolOrWeaponMaterial(Material mat) {
        if (EXTRA_TOOLS.contains(mat)) {
            return true;
        }
        String name = mat.name();
        return name.endsWith("_SWORD")
                || name.endsWith("_PICKAXE")
                || name.endsWith("_AXE")
                || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE");
    }

    private static boolean isNonBlockResourceMaterial(Material mat) {
        return mat == Material.STRING
                || mat == Material.WHEAT_SEEDS
                || mat == Material.BEETROOT_SEEDS
                || mat == Material.MELON_SEEDS
                || mat == Material.PUMPKIN_SEEDS
                || mat == Material.TORCHFLOWER_SEEDS
                || mat == Material.PITCHER_POD
                || mat == Material.COCOA_BEANS
                || mat == Material.SUGAR_CANE
                || mat == Material.BAMBOO
                || mat == Material.KELP;
    }

    public String resolveSortableName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
            String stripped = ChatColor.stripColor(plain);
            if (stripped != null && !stripped.isBlank()) {
                return stripped.trim();
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            SlimefunItem sfItem = SlimefunItem.getByItem(item);
            if (sfItem != null) {
                String sfName = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', sfItem.getItemName()));
                if (sfName != null && !sfName.isBlank()) {
                    return sfName.trim();
                }
            }
        }
        return item.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static int resolveDamageValue(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof Damageable damageable) {
            return damageable.getDamage();
        }
        return 0;
    }

    private static boolean isSameSlotLayout(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!Objects.equals(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }

    private void playSortFeedbackSound(Player player) {
        boolean soundsEnabled = (plugin.getConfigManager() != null)
                ? plugin.getConfigManager().getGuiBoolean("sounds-enabled", true)
                : plugin.getConfig().getBoolean("gui.sounds-enabled", true);
        if (playSortSound && player != null && soundsEnabled) {
            player.playSound(player.getLocation(), Sound.UI_LOOM_TAKE_RESULT, 0.55f, 1.25f);
        }
    }

    public record PlayerSortSettings(
            boolean inventoryAutoSort,
            boolean containerAutoSort,
            boolean quickSort,
            List<SortCategory> categoryOrder
    ) {}
}