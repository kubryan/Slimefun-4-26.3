package com.kubryan.sfutilitybridge.cardboard;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.Furnace;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地搬家「方塊打包箱」（Mekanism 經典三段手感）：
 * <ol>
 *     <li>手持空紙箱右鍵領地內白名單容器 → 原地變成「地上紙箱方塊」（DB {@code WRAPPED}）。</li>
 *     <li>在具備破壞／建造權限領地內挖掉地上紙箱方塊 → 原子更新 {@code WRAPPED → PACKED}，掉出已打包紙箱物品。</li>
 *     <li>手持已打包紙箱右鍵目標位置放置 → 原子更新 {@code PACKED → UNPACKED}，還原原容器方向、名稱與內容物。</li>
 * </ol>
 */
public final class CardboardBoxModule implements BridgeModule, Listener {

    public static final String EMPTY_BOX_ID = "SFU_CARDBOARD_BOX";
    public static final String PACKED_BOX_ID = "SFU_PACKED_CARDBOARD_BOX";

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacySection();

    private final SFUtilityBridge plugin;
    private final CardboardBoxRepository repository;
    private final NamespacedKey keyBoxId;
    private final NamespacedKey keyBoxBlock;
    private final NamespacedKey keyBoxCount;
    private final NamespacedKey keyEmptyBox;
    private final Map<UUID, Integer> lastInteractTick = new ConcurrentHashMap<>();

    private volatile CardboardBoxConfig config;
    private boolean sfRegistered = false;

    public CardboardBoxModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new CardboardBoxRepository(plugin);
        this.keyBoxId = new NamespacedKey(plugin, "sfu_box_id");
        this.keyBoxBlock = new NamespacedKey(plugin, "sfu_box_block");
        this.keyBoxCount = new NamespacedKey(plugin, "sfu_box_count");
        this.keyEmptyBox = new NamespacedKey(plugin, "sfu_empty_cardboard_box");
        this.config = CardboardBoxConfig.from(plugin.getConfig());
    }

    @Override
    public String id() {
        return "cardboard-box";
    }

    @Override
    public String displayName() {
        return "領地搬家方塊打包箱";
    }

    public CardboardBoxConfig config() {
        return config;
    }

    public CardboardBoxRepository getRepository() {
        return repository;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public void initializeDatabase() {
        repository.initialize();
    }

    @Override
    public void reload() {
        this.config = CardboardBoxConfig.from(plugin.getConfig());
    }

    public void shutdown() {
        lastInteractTick.clear();
        repository.shutdown();
    }

    public void registerSlimefunItems() {
        if (sfRegistered || !config.enabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.LOGISTICS);
        SlimefunItemStack emptyItem = buildEmptyBoxSlimefunStack();
        ItemStack[] recipe = {
                new ItemStack(Material.PAPER), SlimefunItems.TIN_INGOT, new ItemStack(Material.PAPER),
                SlimefunItems.TIN_INGOT, new ItemStack(Material.SLIME_BALL), SlimefunItems.TIN_INGOT,
                new ItemStack(Material.PAPER), new ItemStack(Material.OAK_PLANKS), new ItemStack(Material.PAPER)
        };
        new SlimefunItem(group, emptyItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe).register(plugin);
        sfRegistered = true;
    }

    private SlimefunItemStack buildEmptyBoxSlimefunStack() {
        SlimefunItemStack stack = new SlimefunItemStack(
                EMPTY_BOX_ID,
                Material.PAPER,
                "&6&l方塊打包箱",
                "&7Mekanism 風格領地搬家工具（單次消耗）",
                "&e▸ 主手蹲下＋右鍵領地內白名單容器：打包成地上紙箱方塊",
                "&e▸ 挖下地上紙箱方塊：掉落可搬運的打包紙箱",
                "&8※ 嚴禁界伏盒／背包／紙箱套娃與 Slimefun 方塊"
        );
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(keyEmptyBox, PersistentDataType.BYTE, (byte) 1);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack createEmptyBoxItem(int amount) {
        int qty = Math.max(1, amount);
        try {
            if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                SlimefunItem sf = SlimefunItem.getById(EMPTY_BOX_ID);
                if (sf != null && sf.getItem() != null) {
                    ItemStack cloned = sf.getItem().clone();
                    cloned.setAmount(qty);
                    return cloned;
                }
            }
        } catch (Throwable ignored) {
        }
        ItemStack item = new ItemStack(Material.PAPER, qty);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(BaseMenu.colorizeItemText("&6&l方塊打包箱"));
            meta.lore(List.of(
                    BaseMenu.colorizeItemText("&7Mekanism 風格領地搬家工具（單次消耗）"),
                    BaseMenu.colorizeItemText("&e▸ 右鍵領地內白名單容器：打包成地上紙箱方塊"),
                    BaseMenu.colorizeItemText("&e▸ 挖下地上紙箱方塊：掉落可搬運的打包紙箱"),
                    BaseMenu.colorizeItemText("&8※ 嚴禁界伏盒／背包／紙箱套娃與 Slimefun 方塊")
            ));
            meta.getPersistentDataContainer().set(keyEmptyBox, PersistentDataType.BYTE, (byte) 1);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    public ItemStack createPackedBoxItem(UUID boxId, Material blockType, int itemCount, long packedAtMs) {
        ItemStack item = new ItemStack(config.wrappedBlockMaterial(), 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String shortId = boxId.toString().substring(0, 8);
            String date = new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(packedAtMs));
            meta.displayName(BaseMenu.colorizeItemText("&e&l已打包紙箱 &7[" + formatBlockName(blockType) + "]"));
            meta.lore(List.of(
                    BaseMenu.colorizeItemText("&7內含非空格數：&f" + itemCount + " 格"),
                    BaseMenu.colorizeItemText("&7打包時間：&f" + date),
                    BaseMenu.colorizeItemText("&7追蹤編號：&8" + shortId),
                    BaseMenu.colorizeItemText("&e▸ 右鍵領地內空地即可還原容器")
            ));
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(keyBoxId, PersistentDataType.STRING, boxId.toString());
            pdc.set(keyBoxBlock, PersistentDataType.STRING, blockType.name());
            pdc.set(keyBoxCount, PersistentDataType.INTEGER, itemCount);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean isEmptyBox(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.getPersistentDataContainer().has(keyEmptyBox, PersistentDataType.BYTE)) {
            return true;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && EMPTY_BOX_ID.equals(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private @Nullable UUID readPackedBoxId(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(keyBoxId, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    // ==================== 互動：打包（容器 → WRAPPED）＆ 還原（PACKED → UNPACKED） ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!config.enabled() || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        var hand = event.getHand();
        if (hand != org.bukkit.inventory.EquipmentSlot.HAND && hand != org.bukkit.inventory.EquipmentSlot.OFF_HAND) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }
        Player player = event.getPlayer();
        int tick = Bukkit.getCurrentTick();
        if (hand == org.bukkit.inventory.EquipmentSlot.OFF_HAND) {
            Integer last = lastInteractTick.get(player.getUniqueId());
            if (last != null && last == tick) {
                return;
            }
        }

        // 0. 點擊的是地上已打包紙箱方塊 → 擋下並提示（除非正要放其他東西？直接提醒避免誤開）
        var clickedKey = CardboardBoxPolicy.BlockKey.of(clicked.getWorld().getName(), clicked.getX(), clicked.getY(), clicked.getZ());
        CardboardBoxRepository.WrappedSummary wrapped = repository.getWrappedAt(clickedKey);
        if (wrapped != null) {
            event.setCancelled(true);
            lastInteractTick.put(player.getUniqueId(), tick);
            Material mat = Material.matchMaterial(wrapped.blockType());
            String label = mat != null ? formatBlockName(mat) : wrapped.blockType();
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e📦 地上紙箱方塊（" + label + "・" + wrapped.itemCount() + " 格），挖下來即可搬走！"));
            return;
        }

        PlayerInventory inv = player.getInventory();
        ItemStack used = (hand == org.bukkit.inventory.EquipmentSlot.HAND)
                ? inv.getItemInMainHand()
                : inv.getItemInOffHand();

        if (isEmptyBox(used)) {
            // 打包容器僅允許「主手 ＋ 蹲下右鍵」，避免副手持有或直接開箱時誤把箱子打包成紙箱
            if (hand != org.bukkit.inventory.EquipmentSlot.HAND) {
                return;
            }
            if (!player.isSneaking()) {
                if (CardboardBoxPolicy.isAllowedContainer(clicked.getType(), config.allowedMaterials())
                        && !isSlimefunBlockSafe(clicked)) {
                    player.sendActionBar(BaseMenu.colorizeItemText(
                            "&e📦 [打包箱] 提示：請「主手蹲下＋右鍵」打包容器（直接右鍵照常開箱）"
                    ));
                }
                return;
            }
            event.setCancelled(true);
            lastInteractTick.put(player.getUniqueId(), tick);
            tryWrapContainer(player, clicked, hand);
            return;
        }

        UUID packedId = readPackedBoxId(used);
        if (packedId != null) {
            event.setCancelled(true);
            lastInteractTick.put(player.getUniqueId(), tick);
            tryUnpackContainer(player, clicked, event.getBlockFace(), hand, packedId);
        }
    }

    private void tryWrapContainer(Player player, Block block, org.bukkit.inventory.EquipmentSlot hand) {
        if (!repository.isReady()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 資料庫尚未就緒，暫停打包以策安全。"));
            return;
        }
        if (!hasClaimPermission(player, block.getLocation(), true, true)) {
            return;
        }
        if (isSlimefunBlockSafe(block)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 嚴禁打包 Slimefun 機器或方塊！"));
            return;
        }
        if (com.kubryan.sfutilitybridge.logistics.HopperFilterManager.isSupportedFilterMaterial(block.getType())) {
            var hf = plugin.getHopperFilterManager();
            var hc = plugin.getHopperCounterManager();
            boolean hasFilter = hf != null && hf.readLiveFilter(block) != null;
            boolean hasCounter = block.getType() == Material.HOPPER
                    && hc != null
                    && (hc.getOrEmptyForMenu(block).isActive() || hc.getOrEmptyForMenu(block).isEverStarted());
            if (hasFilter || hasCounter) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[打包箱] 此容器已啟用 SFU 過濾／計數器設定，請直接破壞（無損退還升級）或先關閉設定後再搬移。"
                ));
                return;
            }
        }
        if (!CardboardBoxPolicy.isAllowedContainer(block.getType(), config.allowedMaterials())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 此方塊不在允許打包的白名單內。"));
            return;
        }

        BlockState state = block.getState();
        if (!(state instanceof Container container)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 此方塊不是可打包的容器。"));
            return;
        }

        // 雙格大箱：僅存取點擊的該半邊（getBlockInventory 為 27 格單邊容器）
        Inventory targetInv = (state instanceof Chest chest) ? chest.getBlockInventory() : container.getInventory();
        ItemStack[] contents = targetInv.getContents();
        int nonAirCount = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType().isAir()) {
                continue;
            }
            String rejectReason = validateNotNested(item);
            if (rejectReason != null) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[打包箱] 第 " + (i + 1) + " 格含有禁止套娃的物品（" + rejectReason + "），無法打包！"));
                return;
            }
            nonAirCount++;
        }

        byte[] serialized;
        try {
            serialized = ItemStack.serializeItemsAsBytes(contents);
        } catch (Throwable ex) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 容器內容序列化失敗，已中止打包。"));
            return;
        }
        if (serialized.length > config.maxSerializedBytes()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[打包箱] 容器資料超過上限（" + (serialized.length / 1024) + " KB），請先移出部分物品。"));
            return;
        }

        Map<String, String> metaMap = extractContainerMeta(state);
        String encodedMeta = CardboardBoxPolicy.encodeMetaMap(metaMap);
        String b64 = Base64.getEncoder().encodeToString(serialized);
        UUID boxId = UUID.randomUUID();
        long now = System.currentTimeMillis();
        String worldName = block.getWorld().getName();
        var record = new CardboardBoxRepository.BoxRecord(
                boxId,
                player.getUniqueId(),
                worldName, block.getX(), block.getY(), block.getZ(),
                block.getType().name(),
                block.getBlockData().getAsString(),
                encodedMeta,
                b64,
                nonAirCount,
                CardboardBoxPolicy.Status.WRAPPED,
                worldName, block.getX(), block.getY(), block.getZ(),
                now,
                null, null, null, null, null
        );

        // 先寫入 DB 確認成功，才清空原容器並替換為地上紙箱方塊
        if (!repository.insertWrapped(record)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 資料庫寫入失敗，原容器未做任何更動。"));
            return;
        }

        targetInv.clear();
        state.update(true, false);
        block.setType(config.wrappedBlockMaterial(), false);
        consumeOneInHand(player, hand);

        block.getWorld().playSound(block.getLocation().add(0.5, 0.5, 0.5), Sound.ITEM_BUNDLE_INSERT, SoundCategory.BLOCKS, 0.7f, 0.95f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[打包箱] 已打包為地上紙箱方塊（&f" + formatBlockName(Material.matchMaterial(record.blockType()))
                        + " &7・&e" + nonAirCount + " 格&a），挖下即可搬走！"));
    }

    // ==================== 破壞：地上紙箱方塊 → PACKED 物品 ====================

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!config.enabled()) {
            return;
        }
        Block block = event.getBlock();
        var key = CardboardBoxPolicy.BlockKey.of(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        CardboardBoxRepository.WrappedSummary summary = repository.getWrappedAt(key);
        if (summary == null) {
            return;
        }

        Player player = event.getPlayer();
        if (!hasClaimPermission(player, block.getLocation(), true, false)) {
            event.setCancelled(true);
            return;
        }

        event.setDropItems(false);
        event.setExpToDrop(0);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreakCommit(BlockBreakEvent event) {
        if (!config.enabled()) {
            return;
        }
        Block block = event.getBlock();
        var key = CardboardBoxPolicy.BlockKey.of(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        CardboardBoxRepository.WrappedSummary summary = repository.getWrappedAt(key);
        if (summary == null) {
            return;
        }

        Player player = event.getPlayer();
        if (!repository.transitionWrappedToPacked(summary.boxId(), key)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 紙箱狀態異常或已被領取，已攔截重複掉落！"));
            return;
        }

        Material origMat = Material.matchMaterial(summary.blockType());
        if (origMat == null) {
            origMat = Material.CHEST;
        }
        ItemStack dropped = createPackedBoxItem(summary.boxId(), origMat, summary.itemCount(), System.currentTimeMillis());
        block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.35, 0.5), dropped);
        block.getWorld().playSound(block.getLocation().add(0.5, 0.5, 0.5), Sound.BLOCK_WOOD_BREAK, SoundCategory.BLOCKS, 0.7f, 1.0f);
    }

    // ==================== 還原：已打包紙箱物品 → 原容器（UNPACKED） ====================

    private void tryUnpackContainer(
            Player player,
            Block clicked,
            BlockFace face,
            org.bukkit.inventory.EquipmentSlot hand,
            UUID boxId
    ) {
        if (!repository.isReady()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 資料庫尚未就緒，暫停還原以策安全。"));
            return;
        }
        Block target = clicked.isReplaceable() ? clicked : clicked.getRelative(face);
        if (!target.getType().isAir() && !target.isReplaceable()) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 目標位置已被方塊佔據，無法放置。"));
            return;
        }
        if (isSlimefunBlockSafe(target)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 目標位置含有 Slimefun 方塊資料，無法覆蓋。"));
            return;
        }
        if (!hasClaimPermission(player, target.getLocation(), false, true)) {
            return;
        }
        if (hasBlockingEntity(target)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 目標位置有玩家或生物站立，無法放置。"));
            return;
        }

        CardboardBoxRepository.BoxRecord rec = repository.findById(boxId);
        if (rec == null || rec.status() != CardboardBoxPolicy.Status.PACKED) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 此打包箱狀態無效或已被還原（防複製保護）。"));
            return;
        }

        Material origMat = Material.matchMaterial(rec.blockType());
        if (origMat == null || !CardboardBoxPolicy.isAllowedContainer(origMat, config.allowedMaterials())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 記錄的容器類型不在白名單內，已中止還原。"));
            return;
        }

        // 原子條件更新：唯有影響列數 == 1 才允許真正還原與消耗物品
        if (!repository.transitionPackedToUnpacked(boxId, target.getWorld().getName(), target.getX(), target.getY(), target.getZ())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 此打包箱已被使用或狀態異常，拒絕重複還原！"));
            plugin.getLogger().warning("[CardboardBox] 偵測到疑似重複還原嘗試：boxId=" + boxId + " player=" + player.getName());
            return;
        }

        restoreRecordToBlock(target, origMat, rec);
        consumeOneInHand(player, hand);
        if (config.returnEmptyBox() && player.getGameMode() != GameMode.CREATIVE) {
            giveOrDrop(player, createEmptyBoxItem(1));
        }

        target.getWorld().playSound(target.getLocation().add(0.5, 0.5, 0.5), Sound.ITEM_BUNDLE_DROP_CONTENTS, SoundCategory.BLOCKS, 0.7f, 1.0f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&a[打包箱] 已還原容器 &f" + formatBlockName(origMat) + " &7（" + rec.itemCount() + " 格物品）！"));
    }

    private void restoreRecordToBlock(Block target, Material origMat, CardboardBoxRepository.BoxRecord rec) {
        BlockData data;
        try {
            data = Bukkit.createBlockData(rec.blockData());
            if (data.getMaterial() != origMat) {
                data = origMat.createBlockData();
            }
        } catch (Throwable ignored) {
            data = origMat.createBlockData();
        }
        // 雙格大箱半邊還原時強制改為 SINGLE，避免懸空半邊渲染異常
        if (data instanceof org.bukkit.block.data.type.Chest chestData
                && chestData.getType() != org.bukkit.block.data.type.Chest.Type.SINGLE) {
            chestData.setType(org.bukkit.block.data.type.Chest.Type.SINGLE);
        }
        target.setBlockData(data, false);

        BlockState state = target.getState();
        Map<String, String> metaMap = CardboardBoxPolicy.decodeMetaMap(rec.containerMeta());
        applyContainerMeta(state, metaMap);
        state.update(true, false);

        state = target.getState();
        if (state instanceof Container container) {
            Inventory inv = (state instanceof Chest chest) ? chest.getBlockInventory() : container.getInventory();
            try {
                byte[] raw = Base64.getDecoder().decode(rec.itemsB64());
                ItemStack[] items = ItemStack.deserializeItemsFromBytes(raw);
                for (int i = 0; i < Math.min(items.length, inv.getSize()); i++) {
                    inv.setItem(i, items[i]);
                }
            } catch (Throwable ex) {
                plugin.getLogger().severe("[CardboardBox] 反序列化容器內容失敗：" + rec.boxId() + " -> " + ex.getMessage());
            }
        }
    }

    // ==================== 地上紙箱防護與防套娃 ====================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isWrappedBlock);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isWrappedBlock);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block b : event.getBlocks()) {
            if (isWrappedBlock(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block b : event.getBlocks()) {
            if (isWrappedBlock(b)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (isWrappedBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        if (isWrappedBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(EntityDamageEvent event) {
        if (!config.enabled() || !config.protectPackedDropFromFire()) {
            return;
        }
        if (event.getEntity() instanceof Item itemEntity && readPackedBoxId(itemEntity.getItemStack()) != null) {
            event.setCancelled(true);
        }
    }

    private static boolean isShulkerTopInventory(Inventory top) {
        return top != null && (top.getType() == InventoryType.SHULKER_BOX
                || top.getHolder() instanceof com.kubryan.sfutilitybridge.shulker.ShulkerOpenInHandManager.ShulkerSessionHolder);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!config.enabled()) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isShulkerTopInventory(top)) {
            return;
        }
        boolean clickedTop = event.getClickedInventory() == top;
        boolean packedInvolved = readPackedBoxId(event.getCurrentItem()) != null
                || readPackedBoxId(event.getCursor()) != null;

        if (!packedInvolved && clickedTop && event.getClick() == ClickType.NUMBER_KEY) {
            int btn = event.getHotbarButton();
            if (btn >= 0) {
                packedInvolved = readPackedBoxId(event.getWhoClicked().getInventory().getItem(btn)) != null;
            }
        }
        if (!packedInvolved && clickedTop && event.getClick() == ClickType.SWAP_OFFHAND) {
            packedInvolved = readPackedBoxId(event.getWhoClicked().getInventory().getItemInOffHand()) != null;
        }

        if (packedInvolved && (clickedTop || event.isShiftClick())) {
            event.setCancelled(true);
            if (event.getWhoClicked() instanceof Player p) {
                p.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 嚴禁將已打包紙箱放入界伏盒內！"));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!config.enabled()) {
            return;
        }
        Inventory top = event.getView().getTopInventory();
        if (!isShulkerTopInventory(top)) {
            return;
        }
        if (readPackedBoxId(event.getOldCursor()) == null) {
            return;
        }
        int topSize = top.getSize();
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot < topSize) {
                event.setCancelled(true);
                if (event.getWhoClicked() instanceof Player p) {
                    p.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 嚴禁將已打包紙箱放入界伏盒內！"));
                }
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (config.enabled()
                && event.getDestination().getType() == InventoryType.SHULKER_BOX
                && readPackedBoxId(event.getItem()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        lastInteractTick.remove(event.getPlayer().getUniqueId());
    }

    // ==================== 管理員指令 /sfbridge box ====================

    public void handleAdminCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sfutilitybridge.admin")) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge box [info <boxId>|list <玩家>|recover <boxId>]"));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "info" -> {
                if (args.length < 3) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge box info <UUID>"));
                    return;
                }
                UUID id = parseUuid(args[2]);
                CardboardBoxRepository.BoxRecord rec = (id != null) ? repository.findById(id) : null;
                if (rec == null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c找不到指定打包箱紀錄。"));
                    return;
                }
                OfflinePlayer owner = Bukkit.getOfflinePlayer(rec.ownerUuid());
                sender.sendMessage(BaseMenu.colorizeItemText("&6[打包箱查詢] &f" + rec.boxId()));
                sender.sendMessage(BaseMenu.colorizeItemText("&7擁有者：&f" + (owner.getName() != null ? owner.getName() : rec.ownerUuid())
                        + " &8| &7狀態：&e" + rec.status()));
                sender.sendMessage(BaseMenu.colorizeItemText("&7類型：&f" + rec.blockType() + " &8| &7格數：&b" + rec.itemCount()));
                sender.sendMessage(BaseMenu.colorizeItemText("&7來源：&f" + rec.sourceWorld() + " "
                        + rec.sourceX() + "," + rec.sourceY() + "," + rec.sourceZ()));
                if (rec.status() == CardboardBoxPolicy.Status.WRAPPED && rec.wrappedWorld() != null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&7地上紙箱位置：&a" + rec.wrappedWorld() + " "
                            + rec.wrappedX() + "," + rec.wrappedY() + "," + rec.wrappedZ()));
                }
            }
            case "list" -> {
                if (args.length < 3) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge box list <玩家名稱>"));
                    return;
                }
                OfflinePlayer target = com.kubryan.sfutilitybridge.input.InputValidator.resolveCachedOfflinePlayer(args[2]);
                if (target == null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c找不到曾上線過的玩家：" + args[2]));
                    return;
                }
                List<CardboardBoxRepository.BoxRecord> list = repository.findActiveByOwner(target.getUniqueId());
                if (list.isEmpty()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&7該玩家目前沒有尚未還原的打包箱。"));
                    return;
                }
                sender.sendMessage(BaseMenu.colorizeItemText("&6[打包箱列表] &f" + args[2] + " &7(" + list.size() + " 顆未還原)"));
                for (CardboardBoxRepository.BoxRecord rec : list) {
                    sender.sendMessage(BaseMenu.colorizeItemText(" &8- &e" + rec.boxId() + " &7| " + rec.status()
                            + " | " + rec.blockType() + " (" + rec.itemCount() + "格)"));
                }
            }
            case "recover" -> {
                if (!(sender instanceof Player admin)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e此指令需由管理員於遊戲內執行。"));
                    return;
                }
                if (args.length < 3) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge box recover <UUID>"));
                    return;
                }
                UUID oldId = parseUuid(args[2]);
                CardboardBoxRepository.BoxRecord old = (oldId != null) ? repository.findById(oldId) : null;
                if (old == null || (old.status() != CardboardBoxPolicy.Status.WRAPPED && old.status() != CardboardBoxPolicy.Status.PACKED)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c找不到可救回的 WRAPPED／PACKED 打包箱紀錄。"));
                    return;
                }
                if (!repository.markAdminRecovered(oldId)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c狀態更新失敗，可能已被其他管理員救回或還原。"));
                    return;
                }
                UUID newId = UUID.randomUUID();
                long now = System.currentTimeMillis();
                var reissued = new CardboardBoxRepository.BoxRecord(
                        newId, old.ownerUuid(),
                        old.sourceWorld(), old.sourceX(), old.sourceY(), old.sourceZ(),
                        old.blockType(), old.blockData(), old.containerMeta(), old.itemsB64(), old.itemCount(),
                        CardboardBoxPolicy.Status.PACKED,
                        null, null, null, null, now, null, null, null, null, null
                );
                if (!repository.insertPacked(reissued)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c補發新打包箱失敗，請檢查資料庫日誌！"));
                    return;
                }
                Material origMat = Material.matchMaterial(old.blockType());
                giveOrDrop(admin, createPackedBoxItem(newId, origMat != null ? origMat : Material.CHEST, old.itemCount(), now));
                sender.sendMessage(BaseMenu.colorizeItemText("&a[打包箱] 已作廢舊編號 &7" + oldId + " &a並補發新打包箱 &e" + newId + "&a！"));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge box [info <boxId>|list <玩家>|recover <boxId>]"));
        }
    }

    // ==================== 內部 Helper ====================

    public boolean isWrappedBlock(Block block) {
        if (!config.enabled() || block == null) {
            return false;
        }
        return repository.isWrappedAt(CardboardBoxPolicy.BlockKey.of(
                block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    private boolean hasClaimPermission(Player player, Location loc, boolean needDestroy, boolean needPlace) {
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            if (!config.allowWilderness()) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 領地系統尚未啟用，目前禁止使用打包箱。"));
                return false;
            }
            return true;
        }
        Claim claim = cm.getClaimAt(loc);
        if (claim == null) {
            if (!config.allowWilderness()) {
                player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 僅限於自己領地或具備建築權限的領地內使用！"));
                return false;
            }
            return true;
        }
        if (needDestroy && !LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.DESTROY)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 你沒有此領地的破壞權限，無法打包或挖取紙箱。"));
            return false;
        }
        if (needPlace && !LandProtectionListener.canBreakOrPlace(cm, player, claim, LandFlag.PLACE)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[打包箱] 你沒有此領地的建築權限，無法打包或還原紙箱。"));
            return false;
        }
        return true;
    }

    /** 供界伏盒防套娃等外部模組直接判斷物品是否為已打包紙箱（同步檢查 PDC，零偽造漏洞）。 */
    public boolean isPackedCardboardBox(@Nullable ItemStack item) {
        return readPackedBoxId(item) != null;
    }

    private @Nullable String validateNotNested(ItemStack item) {
        if (CardboardBoxPolicy.isBlockedNestedMaterial(item.getType())) {
            return "界伏盒";
        }
        if (readPackedBoxId(item) != null) {
            return "已打包紙箱";
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null) {
                String addonName = sf.getAddon() != null ? sf.getAddon().getName() : null;
                if (sf instanceof SlimefunBackpack
                        || CardboardBoxPolicy.isBlockedNestedSlimefunItem(
                                sf.getId(), addonName, sf.getClass().getName(), config.blockedItemIds())) {
                    return "受保護嵌套容器／重型儲存元件（" + sf.getId() + "）";
                }
            }
        } catch (Throwable ignored) {
        }
        if (item.hasItemMeta()) {
            if (item.getItemMeta() instanceof org.bukkit.inventory.meta.BundleMeta bundleMeta && bundleMeta.hasItems()) {
                return "含物品之收納袋";
            }
            if (item.getItemMeta() instanceof BlockStateMeta bsm && bsm.hasBlockState()) {
                BlockState inner = bsm.getBlockState();
                if (inner instanceof InventoryHolder holder && holder.getInventory().getContents() != null) {
                    for (ItemStack sub : holder.getInventory().getContents()) {
                        if (sub != null && !sub.getType().isAir()) {
                            return "含物品之內嵌容器方塊";
                        }
                    }
                }
            }
        }
        return null;
    }

    private static boolean isSlimefunBlockSafe(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean hasBlockingEntity(Block target) {
        Location center = target.getLocation().add(0.5, 0.5, 0.5);
        for (Entity e : target.getWorld().getNearbyEntities(center, 0.45, 0.45, 0.45)) {
            if (e instanceof LivingEntity) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, String> extractContainerMeta(BlockState state) {
        Map<String, String> map = new HashMap<>();
        if (state instanceof Container container) {
            Component custom = container.customName();
            if (custom != null) {
                map.put("name", LEGACY.serialize(custom));
            }
        }
        if (state instanceof Furnace furnace) {
            map.put("burn", String.valueOf(furnace.getBurnTime()));
            map.put("cook", String.valueOf(furnace.getCookTime()));
            map.put("cookTotal", String.valueOf(furnace.getCookTimeTotal()));
        } else if (state instanceof BrewingStand stand) {
            map.put("fuel", String.valueOf(stand.getFuelLevel()));
            map.put("brew", String.valueOf(stand.getBrewingTime()));
        }
        return map;
    }

    private static void applyContainerMeta(BlockState state, Map<String, String> map) {
        if (map.isEmpty()) {
            return;
        }
        if (state instanceof Container container && map.containsKey("name")) {
            container.customName(LEGACY.deserialize(map.get("name")));
        }
        if (state instanceof Furnace furnace) {
            if (map.containsKey("burn")) furnace.setBurnTime(Short.parseShort(map.get("burn")));
            if (map.containsKey("cook")) furnace.setCookTime(Short.parseShort(map.get("cook")));
            if (map.containsKey("cookTotal")) furnace.setCookTimeTotal(Integer.parseInt(map.get("cookTotal")));
        } else if (state instanceof BrewingStand stand) {
            if (map.containsKey("fuel")) stand.setFuelLevel(Integer.parseInt(map.get("fuel")));
            if (map.containsKey("brew")) stand.setBrewingTime(Integer.parseInt(map.get("brew")));
        }
    }

    private static void consumeOneInHand(Player player, org.bukkit.inventory.EquipmentSlot hand) {
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        PlayerInventory inv = player.getInventory();
        ItemStack stack = (hand == org.bukkit.inventory.EquipmentSlot.HAND)
                ? inv.getItemInMainHand()
                : inv.getItemInOffHand();
        int rem = stack.getAmount() - 1;
        if (rem <= 0) {
            if (hand == org.bukkit.inventory.EquipmentSlot.HAND) {
                inv.setItemInMainHand(null);
            } else {
                inv.setItemInOffHand(null);
            }
        } else {
            stack.setAmount(rem);
        }
    }

    private static void giveOrDrop(Player player, ItemStack item) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        for (ItemStack leftover : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), leftover);
        }
    }

    private static @Nullable UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String formatBlockName(@Nullable Material mat) {
        if (mat == null) {
            return "未知容器";
        }
        return switch (mat) {
            case CHEST -> "箱子";
            case TRAPPED_CHEST -> "陷阱箱";
            case BARREL -> "木桶";
            case FURNACE -> "熔爐";
            case BLAST_FURNACE -> "高爐";
            case SMOKER -> "煙燻爐";
            case HOPPER -> "漏斗";
            case DISPENSER -> "發射器";
            case DROPPER -> "投擲器";
            case BREWING_STAND -> "釀造台";
            case CHISELED_BOOKSHELF -> "雕紋書櫃";
            default -> mat.name();
        };
    }
}
