package com.kubryan.sfutilitybridge.food;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.items.ItemSetting;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.DietCookie;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.FortuneCookie;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.Juice;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.MeatJerky;
import io.github.thebusybiscuit.slimefun4.implementation.items.food.MonsterJerky;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.FoodProperties;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slimefun 與其擴充（如 ExoticGarden）食物飽食度／飽和度純 Lore 標示管理器。
 * 不修改原版食物，也不寫入 DataComponentTypes.FOOD，確保所有 Java 版（免裝模組）與基岩版玩家皆可見，
 * 並於撿起、開箱、點擊與進服時自動正規化，讓新舊同款食物維持正常堆疊。
 */
public final class FoodTooltipManager implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final String DETECT_MARKER = "飽食度：";
    private static final Key ICON_FONT = Key.key("sfutilitybridge", "icons");
    private static final String GLYPH_HUNGER_FULL = "\uE001";
    private static final String GLYPH_HUNGER_HALF = "\uE002";
    private static final String GLYPH_SAT_FULL = "\uE003";
    private static final String GLYPH_SAT_HALF = "\uE004";

    public record FoodValue(int nutrition, float saturation) {
    }

    private final SFUtilityBridge plugin;
    private final Map<String, FoodValue> foodValues = new ConcurrentHashMap<>();
    private final Set<UUID> pendingPlayerSync = ConcurrentHashMap.newKeySet();

    private BukkitTask periodicSyncTask;
    private boolean enabled;
    private boolean useResourcePackIcons;
    private String loreFormat;

    public FoodTooltipManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        loadConfig();
    }

    public void start() {
        // 延後 20 ticks 掃描，確保 ExoticGarden 等所有 Slimefun 擴充都已完成物品註冊
        Bukkit.getScheduler().runTaskLater(plugin, this::scanSlimefunFoods, 20L);
        startPeriodicSync();
    }

    public void reload() {
        loadConfig();
        scanSlimefunFoods();
        startPeriodicSync();
    }

    public void shutdown() {
        if (periodicSyncTask != null) {
            periodicSyncTask.cancel();
            periodicSyncTask = null;
        }
        pendingPlayerSync.clear();
    }

    private void startPeriodicSync() {
        if (periodicSyncTask != null) {
            periodicSyncTask.cancel();
            periodicSyncTask = null;
        }
        if (!enabled) {
            return;
        }
        // 每 2 秒輕量檢查在線玩家背包，涵蓋 /sf give、Slimefun 機器產出與其他插件發放的食物
        periodicSyncTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!enabled || foodValues.isEmpty()) {
                return;
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                normalizeInventory(player.getInventory());
            }
        }, 40L, 40L);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getRegisteredFoodCount() {
        return foodValues.size();
    }

    private void loadConfig() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("food-tooltip.enabled", true);
        this.useResourcePackIcons = cfg.getBoolean("food-tooltip.use-resourcepack-icons", false);
        String fmt = cfg.getString(
                "food-tooltip.lore-format",
                "&6飽食度：&e+%nutrition% &7(%drumsticks% 雞腿) &8| &6飽和度：&e+%saturation%"
        );
        this.loreFormat = (fmt == null || fmt.isBlank())
                ? "&6飽食度：&e+%nutrition% &7(%drumsticks% 雞腿) &8| &6飽和度：&e+%saturation%"
                : fmt;
    }

    public void scanSlimefunFoods() {
        foodValues.clear();
        if (!enabled) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return;
        }

        int autoDetected = 0;
        for (SlimefunItem sfItem : Slimefun.getRegistry().getAllSlimefunItems()) {
            if (sfItem == null) {
                continue;
            }
            FoodValue detected = detectFoodValue(sfItem);
            if (detected != null) {
                foodValues.put(sfItem.getId(), detected);
                autoDetected++;
            }
        }

        // 套用 config.yml 自訂覆寫或手動補充的食物數值
        ConfigurationSection customSection = plugin.getConfig().getConfigurationSection("food-tooltip.custom-values");
        int customCount = 0;
        if (customSection != null) {
            for (String sfId : customSection.getKeys(false)) {
                ConfigurationSection entry = customSection.getConfigurationSection(sfId);
                if (entry == null) {
                    continue;
                }
                int nutrition = Math.max(0, entry.getInt("nutrition", 0));
                float saturation = (float) Math.max(0.0, entry.getDouble("saturation", nutrition * 0.6));
                if (nutrition > 0 || saturation > 0.0f) {
                    foodValues.put(sfId.trim().toUpperCase(Locale.ROOT), new FoodValue(nutrition, saturation));
                    customCount++;
                }
            }
        }

        plugin.getLogger().info("已載入 " + foodValues.size() + " 項 Slimefun 食物飽食度標示（自動偵測 "
                + autoDetected + " 項，自訂覆寫 " + customCount + " 項）。");

        // 掃描完成後立即為已在線的玩家補齊背包內的食物 Lore
        for (Player player : Bukkit.getOnlinePlayers()) {
            normalizeInventory(player.getInventory());
        }
    }

    private FoodValue detectFoodValue(SlimefunItem sfItem) {
        // 1. ExoticGarden CustomFood 與其他支援 getFoodValue() 的擴充食物
        FoodValue reflected = tryDetectByReflection(sfItem);
        if (reflected != null) {
            return reflected;
        }

        // 2. Slimefun4 本體食物類別
        if (sfItem instanceof MeatJerky) {
            FoodValue base = readVanillaFood(sfItem.getItem().getType());
            int nutrition = (base != null) ? base.nutrition() : 6;
            float baseSat = (base != null) ? base.saturation() : 6.0f;
            float extraSat = readIntSetting(sfItem, "saturation", 6);
            return new FoodValue(nutrition, baseSat + extraSat);
        }
        if (sfItem instanceof MonsterJerky) {
            return new FoodValue(4, 2.8f);
        }
        if (sfItem instanceof Juice) {
            return new FoodValue(4, 4.0f);
        }
        if (sfItem instanceof DietCookie || sfItem instanceof FortuneCookie) {
            return new FoodValue(2, 0.4f);
        }

        return null;
    }

    private FoodValue tryDetectByReflection(SlimefunItem sfItem) {
        Class<?> clazz = sfItem.getClass();
        Integer foodValue = invokeIntMethod(clazz, sfItem, "getFoodValue");
        if (foodValue == null) {
            foodValue = invokeIntMethod(clazz, sfItem, "getHunger");
        }
        if (foodValue == null) {
            foodValue = invokeIntMethod(clazz, sfItem, "getFoodLevel");
        }
        if (foodValue == null || foodValue <= 0) {
            return null;
        }

        Float saturation = invokeFloatMethod(clazz, sfItem, "getSaturation");
        float sat = (saturation != null && saturation >= 0.0f)
                ? saturation
                : Math.round(foodValue * 0.6f * 10.0f) / 10.0f;
        return new FoodValue(foodValue, sat);
    }

    private static Integer invokeIntMethod(Class<?> clazz, Object target, String methodName) {
        try {
            Method m = clazz.getMethod(methodName);
            if (m.getParameterCount() != 0) {
                return null;
            }
            Object result = m.invoke(target);
            if (result instanceof Number num) {
                return num.intValue();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Float invokeFloatMethod(Class<?> clazz, Object target, String methodName) {
        try {
            Method m = clazz.getMethod(methodName);
            if (m.getParameterCount() != 0) {
                return null;
            }
            Object result = m.invoke(target);
            if (result instanceof Number num) {
                return num.floatValue();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static int readIntSetting(SlimefunItem sfItem, String key, int fallback) {
        try {
            Optional<ItemSetting<Integer>> setting = sfItem.getItemSetting(key, Integer.class);
            if (setting.isPresent() && setting.get().getValue() != null) {
                return setting.get().getValue();
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private static FoodValue readVanillaFood(Material material) {
        if (material == null || !material.isItem()) {
            return null;
        }
        FoodProperties props = material.getDefaultData(DataComponentTypes.FOOD);
        if (props == null) {
            return null;
        }
        return new FoodValue(props.nutrition(), props.saturation());
    }

    /**
     * 若目標物品屬於已辨識的 Slimefun 食物，為其補上或更新飽食度 Lore（不影響原版物品）。
     */
    public boolean applyTooltip(ItemStack item) {
        if (!enabled || foodValues.isEmpty() || item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        if (sfItem == null) {
            return false;
        }
        FoodValue value = foodValues.get(sfItem.getId());
        if (value == null) {
            return false;
        }

        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }

        Component desiredLine = buildLoreLine(value);
        String desiredPlain = PLAIN.serialize(desiredLine);

        List<Component> currentLore = meta.lore();
        List<Component> updatedLore = (currentLore != null) ? new ArrayList<>(currentLore) : new ArrayList<>();

        int existingIndex = -1;
        for (int i = 0; i < updatedLore.size(); i++) {
            String plain = PLAIN.serialize(updatedLore.get(i));
            if (plain.equals(desiredPlain)) {
                return false; // 已經是最新標示，無需重複寫入（即使管理員自訂 lore-format 不含預設字樣）
            }
            if (plain.contains(DETECT_MARKER)
                    || plain.contains(GLYPH_HUNGER_FULL)
                    || plain.contains(GLYPH_HUNGER_HALF)) {
                existingIndex = i;
                break;
            }
        }

        if (existingIndex >= 0) {
            updatedLore.set(existingIndex, desiredLine);
        } else {
            updatedLore.add(desiredLine);
        }

        meta.lore(updatedLore);
        item.setItemMeta(meta);
        return true;
    }

    private Component buildLoreLine(FoodValue value) {
        if (useResourcePackIcons) {
            StringBuilder hungerBar = new StringBuilder();
            int nutritionUnits = value.nutrition() > 0 ? Math.max(1, value.nutrition()) : 0;
            int fullDrumsticks = nutritionUnits / 2;
            boolean halfDrumstick = (nutritionUnits % 2) == 1;
            int cappedFull = Math.min(10, fullDrumsticks);
            for (int i = 0; i < cappedFull; i++) {
                hungerBar.append(GLYPH_HUNGER_FULL);
            }
            if (halfDrumstick && cappedFull < 10) {
                hungerBar.append(GLYPH_HUNGER_HALF);
            }

            // 飽和度 > 0（例如 0.4）至少顯示半顆金色圖示，避免四捨五入變成 0 顆空白
            int satHalfUnits = value.saturation() > 0.0f
                    ? Math.max(1, (int) Math.round(value.saturation()))
                    : 0;
            int fullSat = Math.min(10, satHalfUnits / 2);
            boolean halfSat = (satHalfUnits % 2) == 1;
            StringBuilder satBar = new StringBuilder();
            for (int i = 0; i < fullSat; i++) {
                satBar.append(GLYPH_SAT_FULL);
            }
            if (halfSat && fullSat < 10) {
                satBar.append(GLYPH_SAT_HALF);
            }

            Component line = BaseMenu.colorizeItemText("&6飽食度：")
                    .append(Component.text(hungerBar.toString(), NamedTextColor.WHITE)
                            .font(ICON_FONT)
                            .decoration(TextDecoration.ITALIC, false))
                    .append(BaseMenu.colorizeItemText(" &e+" + value.nutrition() + " &8| &6飽和度："))
                    .append(Component.text(satBar.toString(), NamedTextColor.WHITE)
                            .font(ICON_FONT)
                            .decoration(TextDecoration.ITALIC, false))
                    .append(BaseMenu.colorizeItemText(" &e+" + formatDecimal(value.saturation())));
            return line;
        }

        String drumsticks = formatDecimal(value.nutrition() / 2.0);
        String saturation = formatDecimal(value.saturation());
        String formatted = loreFormat
                .replace("%nutrition%", String.valueOf(value.nutrition()))
                .replace("%drumsticks%", drumsticks)
                .replace("%saturation%", saturation);
        return BaseMenu.colorizeItemText(formatted);
    }

    private static String formatDecimal(double value) {
        double rounded = Math.round(value * 10.0) / 10.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.001) {
            return String.valueOf((long) Math.rint(rounded));
        }
        return String.format(Locale.ROOT, "%.1f", rounded);
    }

    private boolean normalizeInventory(Inventory inv) {
        if (!enabled || foodValues.isEmpty() || inv == null) {
            return false;
        }
        if (inv.getHolder() instanceof BaseMenu) {
            return false;
        }
        boolean changed = false;
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack != null && !stack.getType().isAir() && applyTooltip(stack)) {
                inv.setItem(i, stack);
                changed = true;
            }
        }
        if (changed && inv instanceof PlayerInventory playerInv && playerInv.getHolder() instanceof Player player) {
            player.updateInventory();
        }
        return changed;
    }

    private void schedulePlayerSync(Player player) {
        if (!enabled || player == null || !player.isOnline()) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!pendingPlayerSync.add(uuid)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            pendingPlayerSync.remove(uuid);
            if (player.isOnline()) {
                normalizeInventory(player.getInventory());
            }
        });
    }

    // =========================================================================
    // 事件監聽：自動補齊並保持新舊食物可正常堆疊
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                normalizeInventory(player.getInventory());
            }
        }, 2L);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!enabled || !(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        if (applyTooltip(stack)) {
            event.getItem().setItemStack(stack);
        }
        schedulePlayerSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!enabled || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        // 旁觀者或靈魂出竅只讀開箱時，絕不修改任何容器內容
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player))) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        // 僅正規化真正的原版方塊容器（避免污染 Slimefun 指南／機器 BlockMenu、Networks 過濾格與自訂終端）
        org.bukkit.inventory.InventoryHolder holder = top.getHolder();
        if (holder instanceof org.bukkit.block.Container container) {
            boolean allowed = true;
            if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
                var claim = plugin.getClaimManager().getClaimAt(container.getLocation());
                if (claim != null) {
                    allowed = plugin.getClaimManager().flagResolver().isAllowed(
                            player, claim, com.kubryan.sfutilitybridge.land.LandFlag.CONTAINER);
                }
            }
            if (allowed) {
                normalizeInventory(top);
            }
        } else if (holder instanceof org.bukkit.block.DoubleChest doubleChest) {
            boolean allowed = true;
            if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()
                    && doubleChest.getLocation() != null) {
                var claim = plugin.getClaimManager().getClaimAt(doubleChest.getLocation());
                if (claim != null) {
                    allowed = plugin.getClaimManager().flagResolver().isAllowed(
                            player, claim, com.kubryan.sfutilitybridge.land.LandFlag.CONTAINER);
                }
            }
            if (allowed) {
                normalizeInventory(top);
            }
        }
        normalizeInventory(player.getInventory());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!enabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof BaseMenu) {
            return;
        }
        // 不設 ignoreCancelled=true：Slimefun 指南作弊模式與多數機器 GUI 會取消點擊事件並直接 addItem 至玩家背包
        schedulePlayerSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!enabled || !(event.getPlayer() instanceof Player player)) {
            return;
        }
        schedulePlayerSync(player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        int slot = event.getNewSlot();
        ItemStack stack = player.getInventory().getItem(slot);
        if (applyTooltip(stack)) {
            player.getInventory().setItem(slot, stack);
            player.updateInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        if (!enabled) {
            return;
        }
        ItemStack main = event.getMainHandItem();
        if (applyTooltip(main)) {
            event.setMainHandItem(main);
        }
        ItemStack off = event.getOffHandItem();
        if (applyTooltip(off)) {
            event.setOffHandItem(off);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!enabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        if (applyTooltip(current)) {
            event.setCurrentItem(current);
        }
        schedulePlayerSync(player);
    }
}
