package com.kubryan.sfutilitybridge.filter;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class TrashFilterManager implements Listener {

    public static final String PREFIX_VANILLA = "vanilla:";
    public static final String PREFIX_SLIMEFUN = "sf:";

    private static final List<Material> COMMON_MINING_JUNK = List.of(
            Material.COBBLESTONE,
            Material.COBBLED_DEEPSLATE,
            Material.MOSSY_COBBLESTONE,
            Material.ANDESITE,
            Material.DIORITE,
            Material.GRANITE,
            Material.TUFF,
            Material.CALCITE,
            Material.DIRT,
            Material.GRAVEL,
            Material.MUD,
            Material.SANDSTONE,
            Material.NETHERRACK
    );

    private final SFUtilityBridge plugin;
    private final NamespacedKey filterEnabledKey;
    private final NamespacedKey filterEntriesKey;
    private final Map<UUID, FilterSnapshot> playerCache = new HashMap<>();
    private static final long COMBO_WINDOW_MILLIS = 2500L;
    private final Map<UUID, DestroyCombo> destroyCombos = new HashMap<>();

    public TrashFilterManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.filterEnabledKey = new NamespacedKey(plugin, "trash_filter_enabled");
        this.filterEntriesKey = new NamespacedKey(plugin, "trash_filter_entries");
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        playerCache.remove(uuid);
        destroyCombos.remove(uuid);
    }

    public boolean isFeatureEnabled() {
        return plugin.getConfig().getBoolean("trash-filter.enabled", true);
    }

    public int getMaxEntriesPerPlayer() {
        return Math.max(1, Math.min(108, plugin.getConfig().getInt("trash-filter.max-entries", 36)));
    }

    public boolean isFilterEnabledFor(Player player) {
        if (player == null || !isFeatureEnabled()) {
            return false;
        }
        return getSnapshot(player).enabled();
    }

    public boolean toggleFilter(Player player) {
        FilterSnapshot current = getSnapshot(player);
        boolean next = !current.enabled();
        player.getPersistentDataContainer().set(
                filterEnabledKey,
                PersistentDataType.BYTE,
                next ? (byte) 1 : (byte) 0
        );
        playerCache.put(player.getUniqueId(), new FilterSnapshot(next, current.tokens()));
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    private FilterSnapshot getSnapshot(Player player) {
        if (player == null) {
            return FilterSnapshot.EMPTY;
        }
        return playerCache.computeIfAbsent(player.getUniqueId(), uuid -> loadSnapshotFromPdc(player));
    }

    public List<String> getEntries(Player player) {
        if (player == null) {
            return List.of();
        }
        return new ArrayList<>(getSnapshot(player).tokens());
    }

    private FilterSnapshot loadSnapshotFromPdc(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Byte stored = pdc.get(filterEnabledKey, PersistentDataType.BYTE);
        boolean enabled = (stored == null)
                ? plugin.getConfig().getBoolean("trash-filter.default-enabled", true)
                : stored == (byte) 1;

        String raw = pdc.get(filterEntriesKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return new FilterSnapshot(enabled, Set.of());
        }

        Set<String> ordered = new LinkedHashSet<>();
        for (String token : raw.split(",")) {
            String normalized = normalizeToken(token);
            if (normalized != null) {
                ordered.add(normalized);
            }
        }
        return new FilterSnapshot(enabled, Collections.unmodifiableSet(ordered));
    }

    private String normalizeToken(String rawToken) {
        if (rawToken == null) {
            return null;
        }
        String trimmed = rawToken.trim();
        if (trimmed.startsWith(PREFIX_VANILLA)) {
            String matName = trimmed.substring(PREFIX_VANILLA.length());
            Material mat = Material.matchMaterial(matName);
            if (mat != null && mat.isItem() && !mat.isAir()) {
                return PREFIX_VANILLA + mat.name();
            }
            return null;
        }
        if (trimmed.startsWith(PREFIX_SLIMEFUN)) {
            String id = trimmed.substring(PREFIX_SLIMEFUN.length());
            if (!id.isBlank()) {
                return PREFIX_SLIMEFUN + id.toUpperCase(Locale.ROOT);
            }
            return null;
        }
        return null;
    }

    public boolean containsEntry(Player player, String token) {
        String normalized = normalizeToken(token);
        if (normalized == null) {
            return false;
        }
        return getSnapshot(player).tokens().contains(normalized);
    }

    public AddResult addEntry(Player player, String token) {
        String normalized = normalizeToken(token);
        if (player == null || normalized == null) {
            return AddResult.INVALID;
        }
        FilterSnapshot snapshot = getSnapshot(player);
        if (snapshot.tokens().contains(normalized)) {
            return AddResult.ALREADY_EXISTS;
        }
        if (snapshot.tokens().size() >= getMaxEntriesPerPlayer()) {
            return AddResult.LIMIT_REACHED;
        }
        Set<String> updated = new LinkedHashSet<>(snapshot.tokens());
        updated.add(normalized);
        saveEntries(player, snapshot.enabled(), updated);
        return AddResult.ADDED;
    }

    public boolean removeEntry(Player player, String token) {
        String normalized = normalizeToken(token);
        if (player == null || normalized == null) {
            return false;
        }
        FilterSnapshot snapshot = getSnapshot(player);
        if (!snapshot.tokens().contains(normalized)) {
            return false;
        }
        Set<String> updated = new LinkedHashSet<>(snapshot.tokens());
        updated.remove(normalized);
        saveEntries(player, snapshot.enabled(), updated);
        return true;
    }

    public void clearEntries(Player player) {
        if (player != null) {
            player.getPersistentDataContainer().remove(filterEntriesKey);
            FilterSnapshot current = getSnapshot(player);
            playerCache.put(player.getUniqueId(), new FilterSnapshot(current.enabled(), Set.of()));
        }
    }

    public int addCommonMiningJunk(Player player) {
        if (player == null) {
            return 0;
        }
        FilterSnapshot snapshot = getSnapshot(player);
        Set<String> updated = new LinkedHashSet<>(snapshot.tokens());
        int max = getMaxEntriesPerPlayer();
        int addedCount = 0;
        for (Material mat : COMMON_MINING_JUNK) {
            if (updated.size() >= max) {
                break;
            }
            String token = PREFIX_VANILLA + mat.name();
            if (updated.add(token)) {
                addedCount++;
            }
        }
        if (addedCount > 0) {
            saveEntries(player, snapshot.enabled(), updated);
        }
        return addedCount;
    }

    public int removeCommonMiningJunk(Player player) {
        if (player == null) {
            return 0;
        }
        FilterSnapshot snapshot = getSnapshot(player);
        Set<String> updated = new LinkedHashSet<>(snapshot.tokens());
        int removedCount = 0;
        for (Material mat : COMMON_MINING_JUNK) {
            String token = PREFIX_VANILLA + mat.name();
            if (updated.remove(token)) {
                removedCount++;
            }
        }
        if (removedCount > 0) {
            saveEntries(player, snapshot.enabled(), updated);
        }
        return removedCount;
    }

    private void saveEntries(Player player, boolean enabled, Set<String> entries) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (entries.isEmpty()) {
            pdc.remove(filterEntriesKey);
            playerCache.put(player.getUniqueId(), new FilterSnapshot(enabled, Set.of()));
        } else {
            pdc.set(filterEntriesKey, PersistentDataType.STRING, String.join(",", entries));
            playerCache.put(player.getUniqueId(), new FilterSnapshot(enabled, Collections.unmodifiableSet(entries)));
        }
    }

    /**
     * 將玩家點擊的物品轉換為標準過濾鍵值：
     * - 黏液科技物品 -> "sf:<ID>"
     * - 原版物品 -> "vanilla:<MATERIAL>"
     */
    public String toFilterToken(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        if (sfItem != null) {
            return PREFIX_SLIMEFUN + sfItem.getId();
        }
        return PREFIX_VANILLA + item.getType().name();
    }

    public boolean isSlimefunToken(String token) {
        return token != null && token.startsWith(PREFIX_SLIMEFUN);
    }

    public SlimefunItem resolveSlimefunItem(String token) {
        if (!isSlimefunToken(token)) {
            return null;
        }
        String id = token.substring(PREFIX_SLIMEFUN.length());
        return SlimefunItem.getById(id);
    }

    public Material resolveVanillaMaterial(String token) {
        if (token == null || !token.startsWith(PREFIX_VANILLA)) {
            return null;
        }
        String matName = token.substring(PREFIX_VANILLA.length());
        return Material.matchMaterial(matName);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!isFeatureEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!isFilterEnabledFor(player)) {
            return;
        }

        ItemStack picked = event.getItem().getItemStack();
        if (picked.getType().isAir()) {
            return;
        }

        if (shouldDestroy(player, picked)) {
            event.setCancelled(true);
            event.getItem().remove();
            if (plugin.getConfig().getBoolean("trash-filter.play-destroy-sound", false)) {
                player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.25f, 0.5f);
            }
            if (plugin.getConfig().getBoolean("trash-filter.actionbar-notify", true)) {
                notifyDestroyedActionBar(player, picked);
            }
        }
    }

    public boolean shouldDestroy(Player player, ItemStack stack) {
        FilterSnapshot snapshot = getSnapshot(player);
        if (!snapshot.enabled() || snapshot.tokens().isEmpty()) {
            return false;
        }
        return matchesFilterList(snapshot, stack);
    }

    private boolean isPlainVanillaStackWithoutSlimefunCheck(ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        if (!stack.getEnchantments().isEmpty()) {
            return false;
        }
        if (stack.hasItemMeta()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                if (meta.hasDisplayName()
                        || meta.hasItemName()
                        || meta.hasLore()
                        || meta.hasEnchants()
                        || meta.hasCustomModelDataComponent()
                        || meta.hasItemModel()) {
                    return false;
                }
                if (meta instanceof EnchantmentStorageMeta esm && esm.hasStoredEnchants()) {
                    return false;
                }
                if (meta instanceof BundleMeta bm && bm.hasItems()) {
                    return false;
                }
                if (meta instanceof BlockStateMeta) {
                    return false;
                }
                if (!meta.getPersistentDataContainer().isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private record FilterSnapshot(boolean enabled, Set<String> tokens) {
        private static final FilterSnapshot EMPTY = new FilterSnapshot(false, Set.of());
    }

    public CleanResult cleanInventory(Player player) {
        if (player == null || !isFeatureEnabled()) {
            return CleanResult.EMPTY;
        }
        FilterSnapshot snapshot = getSnapshot(player);
        if (snapshot.tokens().isEmpty()) {
            return CleanResult.EMPTY;
        }

        PlayerInventory inv = player.getInventory();
        int clearedStacks = 0;
        int clearedItems = 0;

        // 僅掃描 0~35 格（快捷列與主背包），不動裝備欄與副手
        for (int slot = 0; slot < 36; slot++) {
            ItemStack item = inv.getItem(slot);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (matchesFilterList(snapshot, item)) {
                clearedStacks++;
                clearedItems += item.getAmount();
                inv.setItem(slot, null);
            }
        }

        return new CleanResult(clearedStacks, clearedItems);
    }

    private boolean matchesFilterList(FilterSnapshot snapshot, ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return false;
        }

        SlimefunItem sfItem = SlimefunItem.getByItem(stack);
        if (sfItem != null) {
            // Slimefun 物品安全保護：靈魂綁定、Slimefun 背包、附魔或帶容器狀態的物品絕不自動銷毀
            if (io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils.isSoulbound(stack)
                    || sfItem instanceof io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack
                    || !stack.getEnchantments().isEmpty()
                    || (stack.hasItemMeta() && stack.getItemMeta() instanceof org.bukkit.inventory.meta.BlockStateMeta)) {
                return false;
            }
            String sfToken = PREFIX_SLIMEFUN + sfItem.getId().toUpperCase(Locale.ROOT);
            return snapshot.tokens().contains(sfToken);
        }

        // 原版物品安全保護：帶有附魔、自訂名稱/Lore、特殊容器或 PDC 標籤的物品一律不銷毀
        if (!isPlainVanillaStackWithoutSlimefunCheck(stack)) {
            return false;
        }

        String vanillaToken = PREFIX_VANILLA + stack.getType().name();
        return snapshot.tokens().contains(vanillaToken);
    }

    private void notifyDestroyedActionBar(Player player, ItemStack destroyedStack) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        String itemKey = toFilterToken(destroyedStack);
        int amount = Math.max(1, destroyedStack.getAmount());
        Component displayName = resolveDisplayName(destroyedStack);

        DestroyCombo prev = destroyCombos.get(uuid);
        DestroyCombo current;
        if (prev == null || (now - prev.lastUpdatedMillis()) > COMBO_WINDOW_MILLIS) {
            current = new DestroyCombo(itemKey, displayName, amount, false, now);
        } else {
            boolean multipleTypes = prev.multipleTypes() || (itemKey != null && !itemKey.equals(prev.lastItemKey()));
            current = new DestroyCombo(itemKey, displayName, prev.totalAmount() + amount, multipleTypes, now);
        }
        destroyCombos.put(uuid, current);

        Component bar = Component.text("🗑 ", NamedTextColor.GRAY)
                .append(Component.text("已過濾 ", NamedTextColor.YELLOW))
                .append(current.lastDisplayName())
                .append(current.multipleTypes()
                        ? Component.text(" 等共 ×" + current.totalAmount() + " 個雜物", NamedTextColor.GOLD)
                        : Component.text(" ×" + current.totalAmount(), NamedTextColor.GOLD));
        player.sendActionBar(bar);
    }

    private Component resolveDisplayName(ItemStack stack) {
        SlimefunItem sfItem = SlimefunItem.getByItem(stack);
        if (sfItem != null) {
            return BaseMenu.colorizeLegacySection(sfItem.getItemName());
        }
        return Component.translatable(stack.translationKey()).color(NamedTextColor.WHITE);
    }

    private record DestroyCombo(
            String lastItemKey,
            Component lastDisplayName,
            int totalAmount,
            boolean multipleTypes,
            long lastUpdatedMillis
    ) {
    }

    public record CleanResult(int stackCount, int itemCount) {
        public static final CleanResult EMPTY = new CleanResult(0, 0);
    }

    public enum AddResult {
        ADDED,
        ALREADY_EXISTS,
        LIMIT_REACHED,
        INVALID
    }
}