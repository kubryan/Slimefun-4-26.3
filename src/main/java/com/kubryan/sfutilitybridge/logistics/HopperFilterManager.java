package com.kubryan.sfutilitybridge.logistics;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.ClipboardPayload;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.FilterBlockKind;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.PasteCheckResult;
import com.kubryan.sfutilitybridge.logistics.HopperFilterData.PdcKeys;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.Dispenser;
import org.bukkit.block.Dropper;
import org.bukkit.block.Hopper;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 漏斗／發射器／投擲器過濾系統核心管理器（#6）：
 * <ul>
 *     <li>Slimefun LOGISTICS 分類註冊「過濾容量升級（+9 格，最多 27 格）」與「漏斗過濾黏貼板」。</li>
 *     <li>所有過濾設定存於方塊 {@link TileState} PDC，搭配記憶體快取索引讓未設定的大量漏斗 O(1) 直接跳過。</li>
 *     <li>支援白名單／黑名單、上游推入切換（預設擋下）、智慧跳格主動搬運防卡格、發射器／投擲器智慧挑格發射。</li>
 *     <li>攔截層級皆為 {@link EventPriority#HIGH}，確保 #7 漏斗計數器於 {@link EventPriority#MONITOR} 只統計實際進入漏斗的物品。</li>
 * </ul>
 */
public final class HopperFilterManager implements Listener, BridgeModule {

    public static final String UPGRADE_ITEM_ID = "SFU_HOPPER_FILTER_UPGRADE";
    public static final String CLIPBOARD_ITEM_ID = "SFU_HOPPER_FILTER_CLIPBOARD";

    public record BlockCoordKey(UUID worldId, int x, int y, int z) {
        public static BlockCoordKey of(Location loc) {
            if (loc == null || loc.getWorld() == null) {
                return null;
            }
            return new BlockCoordKey(loc.getWorld().getUID(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }

        public static BlockCoordKey of(Block block) {
            if (block == null) {
                return null;
            }
            return new BlockCoordKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }
    }

    private final SFUtilityBridge plugin;
    private final PdcKeys pdcKeys;
    private final Map<BlockCoordKey, HopperFilterData> activeFilters = new ConcurrentHashMap<>();
    private final Map<BlockCoordKey, Long> blockEpochs = new ConcurrentHashMap<>();
    private final Set<BlockCoordKey> activeDispenseBypass = ConcurrentHashMap.newKeySet();

    private volatile boolean enabled;
    private volatile boolean smartSkipAheadEnabled;
    private volatile boolean slimefunPresent;

    private ItemStack upgradeDropTemplate;

    public HopperFilterManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.pdcKeys = new PdcKeys(plugin);
        reload();
    }

    @Override
    public String id() {
        return "hopper-filter";
    }

    @Override
    public String displayName() {
        return "漏斗與發射器過濾";
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("hopper-filter.enabled", true);
        this.smartSkipAheadEnabled = plugin.getConfig().getBoolean("hopper-filter.smart-skip-ahead", true);
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        rebuildLoadedCache();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @Override
    public void disable() {
        shutdown();
    }

    public void shutdown() {
        activeFilters.clear();
        activeDispenseBypass.clear();
        blockEpochs.clear();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public long getBlockEpoch(Location loc) {
        BlockCoordKey key = BlockCoordKey.of(loc);
        return key == null ? 0L : blockEpochs.getOrDefault(key, 0L);
    }

    private void bumpBlockEpoch(BlockCoordKey key) {
        if (key != null) {
            blockEpochs.merge(key, 1L, Long::sum);
        }
    }

    // =========================================================================
    // Slimefun 物品註冊（LOGISTICS 分類）
    // =========================================================================

    public void registerSlimefunItems() {
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.LOGISTICS);

        SlimefunItemStack upgradeItem = new SlimefunItemStack(
                UPGRADE_ITEM_ID,
                Material.HOPPER,
                "&e&l過濾容量升級",
                "&7擴充漏斗／發射器／投擲器的過濾清單格數",
                "&7每次使用 &a+9 格&7，最多可升級至 &e27 格",
                "",
                "&e▸ 主手右鍵目標方塊：&f消耗 1 個並解鎖 9 格",
                "&8※ 挖掉或炸毀方塊時將掉落對應數量的升級物品（創造模式除外）"
        );
        ItemMeta upgradeMeta = upgradeItem.getItemMeta();
        if (upgradeMeta != null) {
            upgradeMeta.setEnchantmentGlintOverride(true);
            upgradeMeta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            upgradeItem.setItemMeta(upgradeMeta);
        }
        ItemStack[] upgradeRecipe = {
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.REDSTONE), new ItemStack(Material.IRON_INGOT),
                new ItemStack(Material.REDSTONE), new ItemStack(Material.HOPPER), new ItemStack(Material.REDSTONE),
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.REDSTONE), new ItemStack(Material.IRON_INGOT)
        };
        new com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem(
                group, upgradeItem, RecipeType.ENHANCED_CRAFTING_TABLE, upgradeRecipe
        ).register(plugin);
        this.upgradeDropTemplate = upgradeItem.clone();
        this.upgradeDropTemplate.setAmount(1);

        SlimefunItemStack clipboardItem = new SlimefunItemStack(
                CLIPBOARD_ITEM_ID,
                Material.PAPER,
                "&b&l漏斗過濾黏貼板",
                HopperFilterData.buildClipboardLore(null, null, true, List.of()).toArray(new String[0])
        );
        ItemMeta clipMeta = clipboardItem.getItemMeta();
        if (clipMeta != null) {
            clipMeta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            clipboardItem.setItemMeta(clipMeta);
        }
        ItemStack[] clipboardRecipe = {
                null, new ItemStack(Material.PAPER), null,
                new ItemStack(Material.REDSTONE), new ItemStack(Material.HOPPER), new ItemStack(Material.REDSTONE),
                null, new ItemStack(Material.IRON_INGOT), null
        };
        new SlimefunItem(group, clipboardItem, RecipeType.ENHANCED_CRAFTING_TABLE, clipboardRecipe).register(plugin);
    }

    public static boolean isUpgradeItem(ItemStack item) {
        return isSlimefunItemWithId(item, UPGRADE_ITEM_ID);
    }

    public static boolean isClipboardItem(ItemStack item) {
        return isSlimefunItemWithId(item, CLIPBOARD_ITEM_ID);
    }

    private static boolean isSlimefunItemWithId(ItemStack item, String id) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && id.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    // =========================================================================
    // 快取與 TileState PDC 讀寫
    // =========================================================================

    public void rebuildLoadedCache() {
        activeFilters.clear();
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                scanChunkTileEntities(chunk);
            }
        }
    }

    private void scanChunkTileEntities(Chunk chunk) {
        if (chunk == null || !chunk.isLoaded()) {
            return;
        }
        for (BlockState state : chunk.getTileEntities(false)) {
            if (!isSupportedFilterTile(state)) {
                continue;
            }
            TileState tile = (TileState) state;
            HopperFilterData data = HopperFilterData.readFromTilePdc(tile.getPersistentDataContainer(), pdcKeys);
            if (data != null) {
                BlockCoordKey key = BlockCoordKey.of(state.getLocation());
                if (key != null) {
                    activeFilters.put(key, data);
                }
            }
        }
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        this.slimefunPresent = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        rebuildLoadedCache();
        if (this.enabled) {
            HopperMoveEventGuardCheck.checkAndWarnOnce(plugin, displayName());
        }
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        scanChunkTileEntities(event.getChunk());
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        UUID worldId = chunk.getWorld().getUID();
        int cx = chunk.getX();
        int cz = chunk.getZ();
        activeFilters.keySet().removeIf(k -> k.worldId().equals(worldId) && (k.x() >> 4) == cx && (k.z() >> 4) == cz);
    }

    public HopperFilterData getCachedFilter(Location loc) {
        BlockCoordKey key = BlockCoordKey.of(loc);
        return key == null ? null : activeFilters.get(key);
    }

    public HopperFilterData getOrDefaultForMenu(Block block) {
        HopperFilterData existing = readLiveFilter(block);
        return existing != null ? existing : HopperFilterData.createDefault();
    }

    public HopperFilterData readLiveFilter(Block block) {
        if (block == null || !isSupportedFilterMaterial(block.getType())) {
            return null;
        }
        BlockCoordKey key = BlockCoordKey.of(block);
        HopperFilterData cached = (key != null) ? activeFilters.get(key) : null;
        if (cached != null) {
            return cached;
        }
        BlockState state = block.getState();
        if (!(state instanceof TileState tile)) {
            return null;
        }
        HopperFilterData data = HopperFilterData.readFromTilePdc(tile.getPersistentDataContainer(), pdcKeys);
        if (data != null && key != null) {
            activeFilters.put(key, data);
        }
        return data;
    }

    public void saveFilterData(Block block, HopperFilterData data) {
        if (block == null || data == null || !isSupportedFilterMaterial(block.getType())) {
            return;
        }
        BlockState state = block.getState();
        if (!(state instanceof TileState tile)) {
            return;
        }
        data.writeToTilePdc(tile.getPersistentDataContainer(), pdcKeys);
        tile.update(true, false);
        BlockCoordKey key = BlockCoordKey.of(block);
        if (key != null) {
            activeFilters.put(key, data);
        }
    }

    // =========================================================================
    // 玩家互動：開啟設定 GUI、過濾容量升級、漏斗過濾黏貼板
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Player player = event.getPlayer();
        Action action = event.getAction();
        ItemStack mainHand = player.getInventory().getItemInMainHand();

        // 1. 黏貼板右鍵空氣 → 清空
        if (action == Action.RIGHT_CLICK_AIR && isClipboardItem(mainHand)) {
            if (isBlockedByModeOrSoul(player)) {
                return;
            }
            handleClipboardClear(player, mainHand, event);
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !isSupportedFilterMaterial(block.getType())) {
            return;
        }
        if (isSlimefunBlock(block)) {
            return;
        }

        // 2. 主手拿過濾容量升級 → 右鍵升級
        if (isUpgradeItem(mainHand)) {
            event.setCancelled(true);
            handleUpgradeUse(player, block, mainHand);
            return;
        }

        // 3. 主手拿黏貼板 → 蹲下右鍵複製 / 右鍵貼上
        if (isClipboardItem(mainHand)) {
            event.setCancelled(true);
            if (isBlockedByModeOrSoul(player)) {
                return;
            }
            if (player.isSneaking()) {
                handleClipboardCopy(player, block, mainHand);
            } else {
                handleClipboardPaste(player, block, mainHand);
            }
            return;
        }

        // 4. 主手空手 + 蹲下右鍵 → 開啟過濾設定 GUI（副手有東西不影響，事件已取消故不放置）
        if (mainHand.getType().isAir() && player.isSneaking()) {
            if (isBlockedByModeOrSoul(player)) {
                return;
            }
            if (!canModifyBlock(player, block)) {
                event.setCancelled(true);
                return;
            }
            event.setCancelled(true);
            player.playSound(block.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            new HopperFilterMenu(plugin, this, player, block).open();
        }
    }

    private void handleUpgradeUse(Player player, Block block, ItemStack mainHand) {
        if (isBlockedByModeOrSoul(player)) {
            return;
        }
        if (!canModifyBlock(player, block)) {
            return;
        }
        HopperFilterData current = getOrDefaultForMenu(block);
        if (!HopperFilterData.canUpgrade(current.upgradeLevel())) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(BaseMenu.colorizeItemText("&e此方塊的過濾容量已達上限（27 格）！"));
            return;
        }

        HopperFilterData upgraded = current.withUpgradeLevel(current.upgradeLevel() + 1);
        saveFilterData(block, upgraded);

        if (player.getGameMode() != GameMode.CREATIVE) {
            if (mainHand.getAmount() <= 1) {
                player.getInventory().setItemInMainHand(null);
            } else {
                mainHand.setAmount(mainHand.getAmount() - 1);
                player.getInventory().setItemInMainHand(mainHand);
            }
        }

        player.playSound(block.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.6f, 1.4f);
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&a✔ 已升級過濾容量至 &e" + upgraded.unlockedSlots() + " 格 &7("
                        + upgraded.upgradeLevel() + "/" + HopperFilterData.MAX_UPGRADE_LEVEL + ")"
        ));
    }

    private void handleClipboardCopy(Player player, Block block, ItemStack clipboard) {
        FilterBlockKind kind = FilterBlockKind.fromMaterialName(block.getType().name());
        if (kind == null) {
            return;
        }
        HopperFilterData live = readLiveFilter(block);
        boolean wasUnconfigured = (live == null);
        HopperFilterData source = wasUnconfigured ? HopperFilterData.createDefault() : live;

        ClipboardPayload payload = new ClipboardPayload(
                kind, source.mode(), source.matchMode(), source.blockPush(), source.nonEmptySamples()
        );
        writeClipboardToItem(clipboard, payload);

        player.playSound(player.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.7f, 1.2f);
        if (wasUnconfigured) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&b📋 已複製預設設定（" + kind.groupLabel() + "｜黑名單、完全比對、空清單）"
            ));
        } else {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&b📋 已複製過濾設定（" + kind.groupLabel() + "｜" + source.mode().displayName()
                            + "｜" + source.matchMode().displayName() + "｜共 " + payload.sampleCount() + " 項）"
            ));
        }
    }

    private void handleClipboardPaste(Player player, Block block, ItemStack clipboard) {
        ItemMeta meta = clipboard.getItemMeta();
        ClipboardPayload payload = (meta != null)
                ? HopperFilterData.readClipboard(meta.getPersistentDataContainer(), pdcKeys)
                : null;
        if (payload == null) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            player.sendActionBar(BaseMenu.colorizeItemText("&e黏貼板目前沒有任何設定，請先蹲下右鍵目標複製。"));
            return;
        }
        if (!canModifyBlock(player, block)) {
            return;
        }

        FilterBlockKind targetKind = FilterBlockKind.fromMaterialName(block.getType().name());
        HopperFilterData targetData = getOrDefaultForMenu(block);
        PasteCheckResult check = HopperFilterData.checkClipboardPaste(
                payload.kind(), targetKind, payload.sampleCount(), targetData.unlockedSlots()
        );

        switch (check) {
            case KIND_MISMATCH -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                BaseMenu.sendConfigMessage(plugin, player, "messages.hopper-filter-clipboard-kind-mismatch",
                        "&c種類不符！黏貼板存的是「&e" + payload.kind().groupLabel()
                                + "&c」設定，無法貼到「&f" + (targetKind != null ? targetKind.groupLabel() : "此方塊")
                                + "&c」。請先右鍵空氣清空再複製。");
                return;
            }
            case INSUFFICIENT_SLOTS -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                BaseMenu.sendConfigMessage(plugin, player, "messages.hopper-filter-clipboard-insufficient-slots",
                        "&c目標過濾格數不足（黏貼板共 &e" + payload.sampleCount()
                                + " &c項，目標僅 &f" + targetData.unlockedSlots()
                                + " &c格），請先使用「&e過濾容量升級&c」！已取消貼上。");
                return;
            }
            case EMPTY_CLIPBOARD -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                return;
            }
            case OK -> {
                HopperFilterData updated = targetData.withClipboardApplied(payload);
                saveFilterData(block, updated);
                // 貼上後也同步重寫一次 lore 確保最新顯示
                writeClipboardToItem(clipboard, payload);
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.35f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&a✔ 已貼上過濾設定（" + updated.mode().displayName()
                                + "｜" + updated.matchMode().displayName()
                                + "｜共 " + updated.sampleCount() + " 項，格數維持 " + updated.unlockedSlots() + " 格）"
                ));
            }
        }
    }

    private void handleClipboardClear(Player player, ItemStack clipboard, PlayerInteractEvent event) {
        ItemMeta meta = clipboard.getItemMeta();
        if (meta == null) {
            return;
        }
        ClipboardPayload existing = HopperFilterData.readClipboard(meta.getPersistentDataContainer(), pdcKeys);
        if (existing == null) {
            return;
        }
        event.setCancelled(true);
        HopperFilterData.clearClipboard(meta.getPersistentDataContainer(), pdcKeys);
        applyClipboardLore(meta, HopperFilterData.buildClipboardLore(null, null, true, List.of()), false);
        clipboard.setItemMeta(meta);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 0.85f);
        player.sendActionBar(BaseMenu.colorizeItemText("&7已清空漏斗過濾黏貼板。"));
    }

    private void writeClipboardToItem(ItemStack clipboard, ClipboardPayload payload) {
        ItemMeta meta = clipboard.getItemMeta();
        if (meta == null) {
            return;
        }
        HopperFilterData.writeClipboard(meta.getPersistentDataContainer(), pdcKeys, payload);
        List<String> names = new ArrayList<>(payload.samples().size());
        for (ItemStack s : payload.samples()) {
            names.add(readableItemName(s));
        }
        List<String> rawLore = HopperFilterData.buildClipboardLore(
                payload.kind(), payload.mode(), payload.matchMode(), payload.blockPush(), names
        );
        applyClipboardLore(meta, rawLore, true);
        clipboard.setItemMeta(meta);
    }

    private static void applyClipboardLore(ItemMeta meta, List<String> rawLines, boolean glint) {
        List<Component> lore = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            lore.add(BaseMenu.colorizeItemText(line));
        }
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(glint);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
    }

    private static String readableItemName(ItemStack item) {
        if (item == null) {
            return "未知物品";
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).trim();
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        String[] parts = item.getType().name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }

    // =========================================================================
    // 權限、遊戲模式、靈魂出竅與 Slimefun 方塊檢查
    // =========================================================================

    private boolean isBlockedByModeOrSoul(Player player) {
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return true;
        }
        return plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player);
    }

    public boolean canModifyBlock(Player player, Block block) {
        if (player == null || block == null || isBlockedByModeOrSoul(player)) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.PLACE)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.hopper-filter-no-land-permission",
                        "&c你在此領地沒有建築權限，無法修改過濾設定或升級容量。");
                return false;
            }
        }
        return true;
    }

    private boolean isSlimefunBlock(Block block) {
        if (!slimefunPresent || block == null) {
            return false;
        }
        try {
            return BlockStorage.hasBlockInfo(block);
        } catch (Throwable ignored) {
            return false;
        }
    }

    // =========================================================================
    // 過濾攔截事件（EventPriority.HIGH，供 #7 計數器於 MONITOR 接收結果）
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryPickup(InventoryPickupItemEvent event) {
        if (!enabled || activeFilters.isEmpty()) {
            return;
        }
        Location loc = event.getInventory().getLocation();
        BlockCoordKey key = BlockCoordKey.of(loc);
        if (key == null) {
            return;
        }
        HopperFilterData filter = activeFilters.get(key);
        if (filter == null) {
            return;
        }
        if (!filter.allows(event.getItem().getItemStack())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMove(InventoryMoveItemEvent event) {
        if (!enabled || activeFilters.isEmpty()) {
            return;
        }

        // 1. 若來源為有過濾設定的投擲器主動向相鄰容器投出，檢查來源投擲器過濾規則
        Location sourceLoc = event.getSource().getLocation();
        if (sourceLoc != null && event.getInitiator().equals(event.getSource())
                && event.getSource().getHolder(false) instanceof Dropper) {
            BlockCoordKey sourceKey = BlockCoordKey.of(sourceLoc);
            if (sourceKey != null && !activeDispenseBypass.contains(sourceKey)) {
                HopperFilterData sourceFilter = activeFilters.get(sourceKey);
                if (sourceFilter != null && !sourceFilter.allows(event.getItem())) {
                    event.setCancelled(true);
                    Location srcCopy = sourceLoc.clone();
                    Bukkit.getScheduler().runTask(plugin, () -> executeFilteredDispense(srcCopy));
                    return;
                }
            }
        }

        // 2. 檢查目標方塊（漏斗／發射器／投擲器）的過濾規則
        Location destLoc = event.getDestination().getLocation();
        BlockCoordKey destKey = BlockCoordKey.of(destLoc);
        if (destKey == null) {
            return;
        }
        HopperFilterData filter = activeFilters.get(destKey);
        if (filter == null) {
            return;
        }

        boolean isSelfPull = event.getInitiator().equals(event.getDestination());
        if (!HopperFilterData.shouldFilterMove(isSelfPull, filter.blockPush())) {
            return;
        }

        if (filter.allows(event.getItem())) {
            return;
        }

        event.setCancelled(true);

        // 智慧跳格主動搬運：防止上方容器或上游漏斗第 0 格不符合物品造成長期卡格
        if (smartSkipAheadEnabled && sourceLoc != null && destLoc != null) {
            scheduleSkipAheadToFilteredContainer(sourceLoc, destLoc, isSelfPull);
        }
    }

    private void scheduleSkipAheadToFilteredContainer(Location sourceLoc, Location destLoc, boolean isSelfPull) {
        String key = LogisticsTransferHelper.pairKey(sourceLoc, destLoc);
        Location srcCopy = sourceLoc.clone();
        Location dstCopy = destLoc.clone();
        LogisticsTransferHelper.trySchedule(plugin, key, () -> executeSkipAheadToFiltered(srcCopy, dstCopy, isSelfPull));
    }

    private void executeSkipAheadToFiltered(Location sourceLoc, Location destLoc, boolean isSelfPull) {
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

        BlockCoordKey destKey = BlockCoordKey.of(destLoc);
        HopperFilterData filter = (destKey != null) ? activeFilters.get(destKey) : null;
        if (filter == null) {
            return;
        }
        if (!HopperFilterData.shouldFilterMove(isSelfPull, filter.blockPush())) {
            return;
        }

        // 紅石鎖定檢查：主動吸入檢查目標漏斗；上游推入檢查來源漏斗
        if (isSelfPull && LogisticsTransferHelper.isHopperRedstoneLocked(destLoc)) {
            return;
        }
        if (!isSelfPull && LogisticsTransferHelper.isHopperRedstoneLocked(sourceLoc)) {
            return;
        }

        Block srcBlock = srcWorld.getBlockAt(sourceLoc.getBlockX(), sourceLoc.getBlockY(), sourceLoc.getBlockZ());
        Block dstBlock = dstWorld.getBlockAt(destLoc.getBlockX(), destLoc.getBlockY(), destLoc.getBlockZ());

        if (!isSelfPull) {
            // 上游推入需確認來源方塊仍面向目標方塊
            BlockData srcData = srcBlock.getBlockData();
            if (srcData instanceof Directional dir) {
                Block facingBlock = srcBlock.getRelative(dir.getFacing());
                if (facingBlock.getX() != dstBlock.getX()
                        || facingBlock.getY() != dstBlock.getY()
                        || facingBlock.getZ() != dstBlock.getZ()) {
                    return;
                }
            }
        }

        BlockState srcState = srcBlock.getState();
        BlockState dstState = dstBlock.getState();
        if (!(srcState instanceof InventoryHolder srcHolder) || !(dstState instanceof InventoryHolder dstHolder)) {
            return;
        }

        Inventory srcInv = srcHolder.getInventory();
        Inventory dstInv = dstHolder.getInventory();

        int chosenSlot = findFirstMatchingAndFittableSlot(srcInv, dstInv, filter);
        if (chosenSlot < 0) {
            return;
        }

        ItemStack sourceStack = srcInv.getItem(chosenSlot);
        if (sourceStack == null || sourceStack.getType().isAir() || sourceStack.getAmount() <= 0) {
            return;
        }

        ItemStack single = sourceStack.clone();
        single.setAmount(1);
        Map<Integer, ItemStack> leftover = dstInv.addItem(single);
        if (!leftover.isEmpty()) {
            return;
        }

        if (sourceStack.getAmount() <= 1) {
            srcInv.setItem(chosenSlot, null);
        } else {
            sourceStack.setAmount(sourceStack.getAmount() - 1);
            srcInv.setItem(chosenSlot, sourceStack);
        }

        // 通知 #7 漏斗計數器（若有註冊）
        LogisticsTransferHelper.notifyActiveTransfer(dstInv, single);
    }

    private static int findFirstMatchingAndFittableSlot(Inventory srcInv, Inventory dstInv, HopperFilterData filter) {
        int size = srcInv.getSize();
        for (int i = 0; i < size; i++) {
            ItemStack item = srcInv.getItem(i);
            if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
                continue;
            }
            if (!filter.allows(item)) {
                continue;
            }
            if (canFitSingleItem(dstInv, item)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean canFitSingleItem(Inventory inv, ItemStack candidate) {
        int size = inv.getSize();
        for (int i = 0; i < size; i++) {
            ItemStack slot = inv.getItem(i);
            if (slot == null || slot.getType().isAir()) {
                return true;
            }
            if (slot.isSimilar(candidate) && slot.getAmount() < slot.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        if (!enabled || activeFilters.isEmpty()) {
            return;
        }
        Block block = event.getBlock();
        Material type = block.getType();
        if (type != Material.DISPENSER && type != Material.DROPPER) {
            return;
        }
        BlockCoordKey key = BlockCoordKey.of(block);
        if (key == null || activeDispenseBypass.contains(key)) {
            return;
        }
        HopperFilterData filter = activeFilters.get(key);
        if (filter == null) {
            return;
        }
        if (filter.allows(event.getItem())) {
            return;
        }

        // 原版隨機挑到的物品不符合過濾規則 → 取消本次發射，並主動從 9 格內符合規則的格位隨機發射
        event.setCancelled(true);

        Location locCopy = block.getLocation().clone();
        Bukkit.getScheduler().runTask(plugin, () -> executeFilteredDispense(locCopy));
    }

    private void executeFilteredDispense(Location loc) {
        if (!enabled || loc.getWorld() == null) {
            return;
        }
        if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return;
        }
        Block block = loc.getBlock();
        BlockCoordKey key = BlockCoordKey.of(block);
        if (key == null) {
            return;
        }
        HopperFilterData filter = activeFilters.get(key);
        if (filter == null) {
            return;
        }
        BlockState state = block.getState();
        if (!(state instanceof Container container)) {
            return;
        }
        Inventory inv = container.getInventory();
        int size = inv.getSize();
        List<Integer> matchingSlots = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            ItemStack item = inv.getItem(i);
            if (item != null && !item.getType().isAir() && filter.allows(item)) {
                matchingSlots.add(i);
            }
        }
        if (matchingSlots.isEmpty()) {
            // 9 格全不符合清單 → 不發射，物品留在裡面
            return;
        }

        int chosenSlot = matchingSlots.get(ThreadLocalRandom.current().nextInt(matchingSlots.size()));
        ItemStack[] backup = new ItemStack[size];
        for (int i = 0; i < size; i++) {
            if (i != chosenSlot) {
                backup[i] = inv.getItem(i);
                inv.setItem(i, null);
            }
        }

        activeDispenseBypass.add(key);
        try {
            if (state instanceof Dropper dropper) {
                dropper.drop();
            } else if (state instanceof Dispenser dispenser) {
                dispenser.dispense();
            }
        } finally {
            activeDispenseBypass.remove(key);
            for (int i = 0; i < size; i++) {
                if (i != chosenSlot && backup[i] != null) {
                    inv.setItem(i, backup[i]);
                }
            }
        }
    }

    // =========================================================================
    // 破壞、爆炸與放置：維護快取、epoch 與升級物品掉落（創造模式不掉）
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (!isSupportedFilterMaterial(block.getType())) {
            return;
        }
        boolean dropUpgrades = event.getPlayer().getGameMode() != GameMode.CREATIVE;
        handleBlockRemoved(block, dropUpgrades);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (isSupportedFilterMaterial(block.getType())) {
                handleBlockRemoved(block, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            if (isSupportedFilterMaterial(block.getType())) {
                handleBlockRemoved(block, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (!isSupportedFilterMaterial(block.getType())) {
            return;
        }
        BlockCoordKey key = BlockCoordKey.of(block);
        if (key != null) {
            activeFilters.remove(key);
            bumpBlockEpoch(key);
        }
    }

    private void handleBlockRemoved(Block block, boolean dropUpgrades) {
        BlockCoordKey key = BlockCoordKey.of(block);
        HopperFilterData data = (key != null) ? activeFilters.remove(key) : null;
        if (data == null && block.getState() instanceof TileState tile) {
            data = HopperFilterData.readFromTilePdc(tile.getPersistentDataContainer(), pdcKeys);
        }
        bumpBlockEpoch(key);

        if (dropUpgrades && data != null && data.upgradeLevel() > 0) {
            dropUpgradeItems(block.getLocation(), data.upgradeLevel());
        }
    }

    private void dropUpgradeItems(Location loc, int count) {
        if (loc == null || loc.getWorld() == null || count <= 0) {
            return;
        }
        ItemStack drop = resolveUpgradeDropItem();
        if (drop == null) {
            return;
        }
        drop.setAmount(count);
        loc.getWorld().dropItemNaturally(loc.clone().add(0.5, 0.5, 0.5), drop);
    }

    private ItemStack resolveUpgradeDropItem() {
        if (upgradeDropTemplate != null) {
            return upgradeDropTemplate.clone();
        }
        try {
            SlimefunItem sf = SlimefunItem.getById(UPGRADE_ITEM_ID);
            if (sf != null) {
                return sf.getItem().clone();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean isSupportedFilterMaterial(Material mat) {
        return mat == Material.HOPPER || mat == Material.DISPENSER || mat == Material.DROPPER;
    }

    private static boolean isSupportedFilterTile(BlockState state) {
        return state instanceof Hopper || state instanceof Dispenser || state instanceof Dropper;
    }
}
