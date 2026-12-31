package com.kubryan.sfutilitybridge.lightblock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.land.LandProtectionListener;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.NotPlaceableSlimefunItem;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生存光源方塊（SFU_LIGHT_BLOCK）核心管理器：
 * <ul>
 *     <li>Slimefun 增強型工作檯合成（8 玻璃 + 1 螢光石 → 4 個光源方塊，歸類於 TOOLS）。</li>
 *     <li>亮度（0～15）綁定於物品堆疊本身（BlockDataMeta 光泡數字 + PDC + 標題／Lore）；不同亮度分開堆疊。</li>
 *     <li>手持右鍵空氣開介面調整該疊亮度；點擊已放置光源開介面調亮度或一鍵回收；右鍵方塊面放置並支援水下含水。</li>
 *     <li>被其他方塊覆蓋、回收、爆炸、活塞推動或岩漿沖毀時，統一退還／掉落預設亮度 15 光源方塊。</li>
 *     <li>透過 {@code /sfu light} 與選單切換純視覺顯示模式（Java 為 BLOCK_MARKER 光泡數字，基岩為分色粒子 + 準星 ActionBar）。</li>
 * </ul>
 */
public final class LightBlockManager implements Listener, BridgeModule {

    private final SFUtilityBridge plugin;
    private final NamespacedKey levelPdcKey;
    private final Set<UUID> visionEnabledPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastInteractMs = new ConcurrentHashMap<>();

    private SlimefunItemStack registeredBaseItem;
    private boolean enabled;
    private int visionRadius;
    private int visionVerticalRadius;
    private long visionIntervalTicks;
    private int maxMarkersPerTick;
    private long interactCooldownMs;
    private BukkitTask visionTask;

    public LightBlockManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.levelPdcKey = new NamespacedKey(plugin, "light_block_level");
        reload();
    }

    @Override
    public String id() {
        return "light-block";
    }

    @Override
    public String displayName() {
        return "生存光源方塊";
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("light-block.enabled", true);
        this.visionRadius = LightBlockPolicy.clampVisionRadius(
                plugin.getConfig().getInt("light-block.vision-radius", LightBlockPolicy.DEFAULT_VISION_RADIUS));
        this.visionVerticalRadius = LightBlockPolicy.clampVisionVerticalRadius(
                plugin.getConfig().getInt("light-block.vision-vertical-radius", LightBlockPolicy.DEFAULT_VISION_VERTICAL_RADIUS));
        this.visionIntervalTicks = LightBlockPolicy.clampVisionIntervalTicks(
                plugin.getConfig().getLong("light-block.vision-interval-ticks", LightBlockPolicy.DEFAULT_VISION_INTERVAL_TICKS));
        this.maxMarkersPerTick = LightBlockPolicy.clampMaxMarkersPerTick(
                plugin.getConfig().getInt("light-block.max-markers-per-tick", LightBlockPolicy.DEFAULT_MAX_MARKERS_PER_TICK));
        this.interactCooldownMs = LightBlockPolicy.clampInteractCooldownMs(
                plugin.getConfig().getLong("light-block.interact-cooldown-ms", LightBlockPolicy.DEFAULT_INTERACT_COOLDOWN_MS));
        if (!enabled) {
            visionEnabledPlayers.clear();
        }
        restartVisionTask();
    }

    @Override
    public void disable() {
        shutdown();
    }

    public void shutdown() {
        stopVisionTask();
        visionEnabledPlayers.clear();
        lastInteractMs.clear();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getVisionRadius() {
        return visionRadius;
    }

    public boolean isVisionEnabled(Player player) {
        return player != null && visionEnabledPlayers.contains(player.getUniqueId());
    }

    public boolean toggleVision(Player player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        boolean nowEnabled;
        if (visionEnabledPlayers.contains(uuid)) {
            visionEnabledPlayers.remove(uuid);
            nowEnabled = false;
        } else {
            visionEnabledPlayers.add(uuid);
            nowEnabled = true;
        }
        if (nowEnabled) {
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.35f);
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a[光源顯示] 已開啟周圍光源顯示（半徑 &e" + visionRadius + " &a格），再次輸入 &f/sfu light &a可關閉。"));
            renderVisionForPlayer(player);
        } else {
            player.playSound(player.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.6f, 0.85f);
            player.sendMessage(BaseMenu.colorizeItemText("&7[光源顯示] 已關閉周圍光源顯示。"));
        }
        return nowEnabled;
    }

    // =========================================================================
    // Slimefun 物品註冊與堆疊亮度工具
    // =========================================================================

    public static final String LIGHT_BLOCK_ID = "SFU_LIGHT_BLOCK";

    public void registerSlimefunItems() {
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.TOOLS);

        SlimefunItemStack lightItem = new SlimefunItemStack(
                LIGHT_BLOCK_ID,
                Material.LIGHT,
                "&e&l光源方塊 &7[亮度 &e&l15&7]",
                "&7可於生存模式自由放置的隱形光源方塊（支援水下含水）",
                "&7預設放置亮度：&e&l15 &8/ 15 &7（不同亮度分開堆疊）",
                "",
                "&e▸ 右鍵方塊面：&f以目前預設亮度放置光源方塊",
                "&e▸ 右鍵空氣：&f開啟選單修改此疊預設亮度（0～15）",
                "&e▸ 點擊已放置光源：&f開啟編輯介面調整亮度或一鍵回收",
                "&e▸ 顯示周圍光源：&f輸入 &b/sfu light &f或透過 /sfu 選單切換",
                "&8※ 回收、被其他方塊覆蓋或遭外力破壞時，統一退還亮度 15 光源方塊"
        );
        applyLevelToItemStack(lightItem, LightBlockPolicy.DEFAULT_LEVEL);
        this.registeredBaseItem = lightItem;

        ItemStack[] recipe = {
                new ItemStack(Material.GLASS), new ItemStack(Material.GLASS), new ItemStack(Material.GLASS),
                new ItemStack(Material.GLASS), new ItemStack(Material.GLOWSTONE), new ItemStack(Material.GLASS),
                new ItemStack(Material.GLASS), new ItemStack(Material.GLASS), new ItemStack(Material.GLASS)
        };

        new NotPlaceableSlimefunItem(
                group,
                lightItem,
                RecipeType.ENHANCED_CRAFTING_TABLE,
                recipe,
                new SlimefunItemStack(lightItem, 4)
        ).register(plugin);
    }

    public static boolean isLightBlockItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && LightBlockPolicy.ITEM_ID.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public int readItemLevel(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return LightBlockPolicy.DEFAULT_LEVEL;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return LightBlockPolicy.DEFAULT_LEVEL;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        Integer stored = pdc.get(levelPdcKey, PersistentDataType.INTEGER);
        if (stored != null) {
            return LightBlockPolicy.clampLevel(stored);
        }
        if (meta instanceof BlockDataMeta bdm && bdm.hasBlockData()) {
            BlockData data = bdm.getBlockData(Material.LIGHT);
            if (data instanceof Light lightData) {
                return LightBlockPolicy.clampLevel(lightData.getLevel());
            }
        }
        return LightBlockPolicy.DEFAULT_LEVEL;
    }

    public void applyLevelToItemStack(ItemStack item, int level) {
        if (item == null) {
            return;
        }
        int clamped = LightBlockPolicy.clampLevel(level);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(levelPdcKey, PersistentDataType.INTEGER, clamped);
        meta.displayName(BaseMenu.colorizeItemText(LightBlockPolicy.formatDisplayName(clamped)));

        List<String> rawLines = LightBlockPolicy.buildLoreLines(clamped);
        List<Component> lore = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            lore.add(BaseMenu.colorizeItemText(line));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        if (meta instanceof BlockDataMeta bdm) {
            BlockData data = Material.LIGHT.createBlockData();
            if (data instanceof Light lightData) {
                lightData.setLevel(clamped);
                bdm.setBlockData(lightData);
            }
        }
        item.setItemMeta(meta);
    }

    /**
     * 建立指定數量的「預設亮度 15」光源方塊（用於回收、覆蓋退還與外力掉落）。
     */
    public ItemStack createDefaultLightBlock(int amount) {
        int qty = Math.max(1, amount);
        ItemStack stack = null;
        if (registeredBaseItem != null) {
            stack = registeredBaseItem.clone();
            stack.setAmount(qty);
        } else {
            try {
                SlimefunItem sf = SlimefunItem.getById(LightBlockPolicy.ITEM_ID);
                if (sf != null) {
                    stack = sf.getItem().clone();
                    stack.setAmount(qty);
                }
            } catch (Throwable ignored) {
                // fallback below
            }
        }
        if (stack == null) {
            stack = new ItemStack(Material.LIGHT, qty);
        }
        applyLevelToItemStack(stack, LightBlockPolicy.DEFAULT_LEVEL);
        return stack;
    }

    /**
     * 更新玩家主手那疊光源方塊的預設亮度（供 GUI、基岩表單與 /sfu light <0-15> 共用）。
     */
    public boolean updateHeldStackLevel(Player player, int level) {
        if (!enabled || player == null || !player.isOnline()) {
            return false;
        }
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isLightBlockItem(mainHand)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[光源方塊] 請先在主手拿著「光源方塊」再調整該疊的預設亮度。"));
            return false;
        }
        int clamped = LightBlockPolicy.clampLevel(level);
        applyLevelToItemStack(mainHand, clamped);
        player.getInventory().setItemInMainHand(mainHand);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 0.8f + (clamped * 0.06f));
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&e✦ 已將手上光源方塊預設亮度設為 " + LightBlockPolicy.colorCodeForLevel(clamped) + clamped + " &7/ 15"));
        return true;
    }

    /**
     * 更新已放置光源方塊的亮度（保留原本含水狀態，並重新驗證權限與距離）。
     */
    public boolean updatePlacedBlockLevel(Player player, Block block, int level) {
        if (!enabled || player == null || !player.isOnline() || block == null) {
            return false;
        }
        if (!isValidReachableLightBlock(player, block)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[光源方塊] 目標光源方塊已失效或距離過遠。"));
            return false;
        }
        if (!canModifyLightBlock(player, block, LandFlag.PLACE)) {
            return false;
        }
        BlockData data = block.getBlockData();
        if (!(data instanceof Light lightData)) {
            return false;
        }
        int clamped = LightBlockPolicy.clampLevel(level);
        lightData.setLevel(clamped);
        block.setBlockData(lightData, true);
        player.playSound(block.getLocation().toCenterLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 0.8f + (clamped * 0.06f));
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&e✦ 光源方塊亮度已更新為 " + LightBlockPolicy.colorCodeForLevel(clamped) + clamped + " &7/ 15"
                        + (lightData.isWaterlogged() ? " &b[含水]" : "")));
        spawnConfirmFeedbackParticle(player, block, clamped);
        return true;
    }

    /**
     * 回收已放置光源方塊：移除方塊（若原本含水則恢復為水方塊），並退還 1 個預設亮度 15 光源方塊。
     */
    public boolean retrievePlacedBlock(Player player, Block block) {
        if (!enabled || player == null || !player.isOnline() || block == null) {
            return false;
        }
        if (!isValidReachableLightBlock(player, block)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[光源方塊] 目標光源方塊已不存在或距離過遠。"));
            return false;
        }
        if (!canModifyLightBlock(player, block, LandFlag.DESTROY)) {
            return false;
        }
        boolean wasWaterlogged = (block.getBlockData() instanceof Light lightData) && lightData.isWaterlogged();
        Location center = block.getLocation().toCenterLocation();
        block.setType(wasWaterlogged ? Material.WATER : Material.AIR, true);

        if (player.getGameMode() != GameMode.CREATIVE) {
            giveOrDropDefaultLightBlock(player, center);
        }
        player.playSound(center, Sound.ENTITY_ITEM_PICKUP, 0.75f, 1.15f);
        player.sendActionBar(BaseMenu.colorizeItemText("&a✔ 已回收光源方塊（退還預設亮度 15）"));
        return true;
    }

    public void openHeldLevelEditor(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isLightBlockItem(mainHand)) {
            return;
        }
        int currentLevel = readItemLevel(mainHand);
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player) && bedrock.openLightBlockHeldForm(player, currentLevel)) {
            return;
        }
        LightBlockMenu.forHeldStack(plugin, this, player).open();
    }

    public void openPlacedBlockEditor(Player player, Block block) {
        if (player == null || !player.isOnline() || block == null || block.getType() != Material.LIGHT) {
            return;
        }
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(player) && bedrock.openLightBlockPlacedForm(player, block)) {
            return;
        }
        LightBlockMenu.forPlacedBlock(plugin, this, player, block).open();
    }

    // =========================================================================
    // 玩家互動：放光源、點已放置光源開編輯介面、右鍵空氣設該疊亮度
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();

        // 防止副手誤放置 SFU_LIGHT_BLOCK
        if (hand == EquipmentSlot.OFF_HAND) {
            ItemStack offHand = player.getInventory().getItemInOffHand();
            if (isLightBlockItem(offHand) && (event.getAction() == Action.RIGHT_CLICK_BLOCK || event.getAction() == Action.RIGHT_CLICK_AIR)) {
                event.setCancelled(true);
            }
            return;
        }
        if (hand != EquipmentSlot.HAND) {
            return;
        }

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!isLightBlockItem(mainHand)) {
            return;
        }

        Action action = event.getAction();
        if (action == Action.PHYSICAL) {
            return;
        }

        if (!canUseLightBlock(player)) {
            event.setCancelled(true);
            return;
        }

        // 1. 右鍵空氣：開啟此疊光源方塊的預設亮度設定介面
        if (action == Action.RIGHT_CLICK_AIR) {
            event.setCancelled(true);
            if (!checkAndRecordDebounce(player)) {
                return;
            }
            openHeldLevelEditor(player);
            return;
        }

        // 2. 點擊方塊（含左鍵與右鍵點擊已放置光源，兼顧基岩版單擊）
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }

        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }

        // 2a. 直接點擊已放置的光源方塊 → 開啟編輯／回收介面（取消原版右鍵循環）
        if (clicked.getType() == Material.LIGHT) {
            event.setCancelled(true);
            if (!checkAndRecordDebounce(player)) {
                return;
            }
            if (!canModifyLightBlock(player, clicked, LandFlag.PLACE)) {
                return;
            }
            openPlacedBlockEditor(player, clicked);
            return;
        }

        // 非光源方塊的左鍵（正常破壞其他方塊）不攔截
        if (action == Action.LEFT_CLICK_BLOCK) {
            return;
        }

        // 2b. 右鍵可互動方塊（箱子、門、工作檯等）且未蹲下時，放行給原版互動
        if (event.useInteractedBlock() != Event.Result.DENY
                && clicked.getType().isInteractable()
                && !player.isSneaking()) {
            return;
        }

        event.setCancelled(true);
        if (!checkAndRecordDebounce(player)) {
            return;
        }

        Block target = resolvePlacementTarget(clicked, event.getBlockFace());
        if (target == null) {
            return;
        }

        // 若目標格已經是光源方塊（例如點擊緊貼光源後方的實心牆面），直接開啟該光源編輯器方便調整與回收
        if (target.getType() == Material.LIGHT) {
            if (!canModifyLightBlock(player, target, LandFlag.PLACE)) {
                return;
            }
            openPlacedBlockEditor(player, target);
            return;
        }

        placeLightBlockAt(player, mainHand, target);
    }

    private Block resolvePlacementTarget(Block clicked, BlockFace face) {
        if (clicked == null) {
            return null;
        }
        if (clicked.getType() == Material.WATER || clicked.isReplaceable()) {
            return clicked;
        }
        if (face == null || face == BlockFace.SELF) {
            return null;
        }
        Block relative = clicked.getRelative(face);
        World world = relative.getWorld();
        if (relative.getY() < world.getMinHeight() || relative.getY() >= world.getMaxHeight()) {
            return null;
        }
        return relative;
    }

    private void placeLightBlockAt(Player player, ItemStack mainHand, Block target) {
        if (!LightBlockPolicy.isAllowedTargetMaterialName(target.getType().name(), target.isReplaceable())) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c此位置已被其他方塊佔用，無法放置光源方塊。"));
            return;
        }
        if (isSlimefunBlock(target)) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c無法覆蓋黏液科技方塊。"));
            return;
        }
        if (!canModifyLightBlock(player, target, LandFlag.PLACE)) {
            return;
        }

        int level = readItemLevel(mainHand);
        boolean shouldWaterlog = isWaterSource(target);

        BlockData rawData = Material.LIGHT.createBlockData();
        if (!(rawData instanceof Light lightData)) {
            return;
        }
        lightData.setLevel(level);
        lightData.setWaterlogged(shouldWaterlog);
        target.setBlockData(lightData, true);

        if (player.getGameMode() != GameMode.CREATIVE) {
            int nextAmount = mainHand.getAmount() - 1;
            if (nextAmount <= 0) {
                player.getInventory().setItemInMainHand(null);
            } else {
                mainHand.setAmount(nextAmount);
                player.getInventory().setItemInMainHand(mainHand);
            }
        }

        Location center = target.getLocation().toCenterLocation();
        player.playSound(center, Sound.BLOCK_GLASS_PLACE, 0.7f, 1.25f);
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&e✦ 已放置光源方塊 &7[亮度 " + LightBlockPolicy.colorCodeForLevel(level) + level + "&7]"
                        + (shouldWaterlog ? " &b[含水]" : "")));
        spawnConfirmFeedbackParticle(player, target, level);
    }

    // =========================================================================
    // 覆蓋退還與外力破壞掉落（統一退還預設亮度 15 光源方塊）
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlaceOverwriteLight(BlockPlaceEvent event) {
        if (!enabled) {
            return;
        }
        String replaced = event.getBlockReplacedState().getType().name();
        String placed = event.getBlockPlaced().getType().name();
        if (!LightBlockPolicy.shouldReturnOnOverwrite(replaced, placed)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        giveOrDropDefaultLightBlock(player, event.getBlockPlaced().getLocation().toCenterLocation());
        player.sendActionBar(BaseMenu.colorizeItemText("&e✦ 已覆蓋光源方塊，自動退還 1 個光源方塊（亮度 15）"));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!enabled || event.getBlock().getType() != Material.LIGHT) {
            return;
        }
        Player player = event.getPlayer();
        if (player != null && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Location center = event.getBlock().getLocation().toCenterLocation();
        if (player != null && player.isOnline()) {
            giveOrDropDefaultLightBlock(player, center);
        } else {
            dropDefaultLightBlock(center);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketEmptyOnLight(PlayerBucketEmptyEvent event) {
        if (!enabled) {
            return;
        }
        if (event.getBucket() != Material.LAVA_BUCKET) {
            return;
        }
        Block target = event.getBlock();
        if (target.getType() != Material.LIGHT) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Location loc = target.getLocation().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (loc.getWorld() != null && loc.getChunk().isLoaded() && loc.getBlock().getType() != Material.LIGHT) {
                if (player.isOnline()) {
                    giveOrDropDefaultLightBlock(player, loc.toCenterLocation().add(0, 0.7, 0));
                    player.sendActionBar(BaseMenu.colorizeItemText("&e✦ 岩漿覆蓋光源方塊，已自動退還 1 個光源方塊（亮度 15）"));
                } else {
                    dropDefaultLightBlock(loc.toCenterLocation().add(0, 0.7, 0));
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!enabled) {
            return;
        }
        handleExplosionDrops(event.blockList());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!enabled) {
            return;
        }
        handleExplosionDrops(event.blockList());
    }

    private void handleExplosionDrops(List<Block> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return;
        }
        for (Block block : blocks) {
            if (block != null && block.getType() == Material.LIGHT) {
                dropDefaultLightBlock(block.getLocation().toCenterLocation());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!enabled) {
            return;
        }
        handlePistonLightDrops(event.getBlock(), event.getDirection(), event.getBlocks(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!enabled) {
            return;
        }
        handlePistonLightDrops(event.getBlock(), event.getDirection(), event.getBlocks(), false);
    }

    private void handlePistonLightDrops(Block piston, BlockFace direction, List<Block> movedBlocks, boolean extending) {
        Set<Location> affected = new LinkedHashSet<>();
        if (extending) {
            Block headTarget = piston.getRelative(direction);
            if (headTarget.getType() == Material.LIGHT) {
                affected.add(headTarget.getLocation());
            }
        }
        for (Block moved : movedBlocks) {
            if (moved.getType() == Material.LIGHT) {
                affected.add(moved.getLocation());
            }
            Block dest = moved.getRelative(direction);
            if (dest.getType() == Material.LIGHT) {
                affected.add(dest.getLocation());
            }
        }
        if (affected.isEmpty()) {
            return;
        }
        // 次 tick 驗證確實已非 LIGHT 再掉落，杜絕任何假觸發複製
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Location loc : affected) {
                if (loc.getWorld() != null && loc.getChunk().isLoaded() && loc.getBlock().getType() != Material.LIGHT) {
                    dropDefaultLightBlock(loc.toCenterLocation());
                }
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFluidFlowIntoLight(BlockFromToEvent event) {
        if (!enabled) {
            return;
        }
        Block toBlock = event.getToBlock();
        if (toBlock.getType() != Material.LIGHT) {
            return;
        }
        if (!LightBlockPolicy.isFluidDestroyerMaterialName(event.getBlock().getType().name())) {
            return;
        }
        Location loc = toBlock.getLocation().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (loc.getWorld() != null && loc.getChunk().isLoaded() && loc.getBlock().getType() != Material.LIGHT) {
                // 往上偏移避免掉落物剛生成就被岩漿燒毀
                dropDefaultLightBlock(loc.toCenterLocation().add(0, 0.85, 0));
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        visionEnabledPlayers.remove(uuid);
        lastInteractMs.remove(uuid);
    }

    // =========================================================================
    // 光源視覺顯示排程（Java BLOCK_MARKER 光泡數字／基岩分色粒子 + 準星 ActionBar）
    // =========================================================================

    private void restartVisionTask() {
        stopVisionTask();
        if (!enabled) {
            return;
        }
        this.visionTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickVision, visionIntervalTicks, visionIntervalTicks);
    }

    private void stopVisionTask() {
        if (this.visionTask != null) {
            this.visionTask.cancel();
            this.visionTask = null;
        }
    }

    private void tickVision() {
        if (!enabled || visionEnabledPlayers.isEmpty()) {
            return;
        }
        for (UUID uuid : List.copyOf(visionEnabledPlayers)) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                visionEnabledPlayers.remove(uuid);
                continue;
            }
            renderVisionForPlayer(player);
        }
    }

    private void renderVisionForPlayer(Player player) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        int px = eye.getBlockX();
        int py = eye.getBlockY();
        int pz = eye.getBlockZ();

        int r = visionRadius;
        int vr = Math.min(r, visionVerticalRadius);
        int rSq = r * r;
        int minY = Math.max(world.getMinHeight(), py - vr);
        int maxY = Math.min(world.getMaxHeight() - 1, py + vr);

        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        boolean isBedrock = bedrock != null && bedrock.isBedrockPlayer(player);

        int minChunkX = (px - r) >> 4;
        int maxChunkX = (px + r) >> 4;
        int minChunkZ = (pz - r) >> 4;
        int maxChunkZ = (pz + r) >> 4;

        int rendered = 0;
        outer:
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (!world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                int xStart = Math.max(px - r, cx << 4);
                int xEnd = Math.min(px + r, (cx << 4) + 15);
                int zStart = Math.max(pz - r, cz << 4);
                int zEnd = Math.min(pz + r, (cz << 4) + 15);

                for (int x = xStart; x <= xEnd; x++) {
                    int dx = x - px;
                    int dxSq = dx * dx;
                    for (int z = zStart; z <= zEnd; z++) {
                        int dz = z - pz;
                        int horizSq = dxSq + dz * dz;
                        if (horizSq > rSq) {
                            continue;
                        }
                        for (int y = minY; y <= maxY; y++) {
                            int dy = y - py;
                            if (horizSq + dy * dy > rSq) {
                                continue;
                            }
                            if (world.getType(x, y, z) != Material.LIGHT) {
                                continue;
                            }
                            BlockData data = world.getBlockData(x, y, z);
                            spawnLightMarkerForPlayer(player, x, y, z, data, isBedrock);
                            rendered++;
                            if (rendered >= maxMarkersPerTick) {
                                break outer;
                            }
                        }
                    }
                }
            }
        }

        if (isBedrock) {
            sendBedrockLookAtLightActionBar(player);
        }
    }

    private void spawnLightMarkerForPlayer(Player player, int x, int y, int z, BlockData data, boolean isBedrock) {
        double cx = x + 0.5D;
        double cy = y + 0.5D;
        double cz = z + 0.5D;
        if (!isBedrock) {
            player.spawnParticle(Particle.BLOCK_MARKER, cx, cy, cz, 1, 0.0D, 0.0D, 0.0D, 0.0D, data);
            return;
        }
        int level = (data instanceof Light lightData) ? lightData.getLevel() : LightBlockPolicy.DEFAULT_LEVEL;
        int[] rgb = LightBlockPolicy.bedrockRgbForLevel(level);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(rgb[0], rgb[1], rgb[2]), 1.35f);
        player.spawnParticle(Particle.DUST, cx, cy, cz, 3, 0.12D, 0.12D, 0.12D, 0.0D, dust);
    }

    private void sendBedrockLookAtLightActionBar(Player player) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        for (double dist = 0.5D; dist <= 6.0D; dist += 0.5D) {
            int bx = (int) Math.floor(eye.getX() + dir.getX() * dist);
            int by = (int) Math.floor(eye.getY() + dir.getY() * dist);
            int bz = (int) Math.floor(eye.getZ() + dir.getZ() * dist);
            if (by < world.getMinHeight() || by >= world.getMaxHeight()) {
                break;
            }
            if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                break;
            }
            Material type = world.getType(bx, by, bz);
            if (type == Material.LIGHT) {
                BlockData data = world.getBlockData(bx, by, bz);
                int level = (data instanceof Light l) ? l.getLevel() : LightBlockPolicy.DEFAULT_LEVEL;
                boolean waterlogged = (data instanceof Light l) && l.isWaterlogged();
                player.sendActionBar(BaseMenu.colorizeItemText(
                        "&e✦ 光源方塊 &7| 亮度：" + LightBlockPolicy.colorCodeForLevel(level) + level + " &7/ 15"
                                + (waterlogged ? " &b[含水]" : "")
                                + " &8(" + bx + ", " + by + ", " + bz + ")"));
                return;
            }
            if (!type.isAir() && type != Material.WATER && type.isOccluding()) {
                break;
            }
        }
    }

    private void spawnConfirmFeedbackParticle(Player player, Block block, int level) {
        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        boolean isBedrock = bedrock != null && bedrock.isBedrockPlayer(player);
        spawnLightMarkerForPlayer(player, block.getX(), block.getY(), block.getZ(), block.getBlockData(), isBedrock);
    }

    // =========================================================================
    // 權限、領地、安全檢查與物品發放輔助
    // =========================================================================

    public boolean canUseLightBlock(Player player) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return false;
        }
        return plugin.getSoulProjectionManager() == null || !plugin.getSoulProjectionManager().isProjecting(player);
    }

    public boolean isValidReachableLightBlock(Player player, Block block) {
        if (player == null || block == null || block.getWorld() == null) {
            return false;
        }
        if (!player.getWorld().equals(block.getWorld())) {
            return false;
        }
        if (!block.getChunk().isLoaded()) {
            return false;
        }
        if (block.getType() != Material.LIGHT) {
            return false;
        }
        return player.getEyeLocation().distanceSquared(block.getLocation().toCenterLocation()) <= LightBlockPolicy.MAX_EDIT_DISTANCE_SQUARED;
    }

    public boolean canModifyLightBlock(Player player, Block block, LandFlag flag) {
        if (!canUseLightBlock(player) || block == null) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !LandProtectionListener.canBreakOrPlace(cm, player, claim, flag)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.light-block-no-permission",
                        "&c你在此領地沒有建築權限，無法操作光源方塊。");
                return false;
            }
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            try {
                Interaction interaction = (flag == LandFlag.DESTROY) ? Interaction.BREAK_BLOCK : Interaction.PLACE_BLOCK;
                if (!Slimefun.getProtectionManager().hasPermission(player, block, interaction)) {
                    BaseMenu.sendConfigMessage(plugin, player, "messages.light-block-no-permission",
                            "&c你在此區域沒有權限操作光源方塊。");
                    return false;
                }
            } catch (Throwable ignored) {
                // 軟降級
            }
        }
        return true;
    }

    private boolean isSlimefunBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isWaterSource(Block block) {
        if (block.getType() != Material.WATER) {
            return false;
        }
        BlockData data = block.getBlockData();
        return !(data instanceof Levelled levelled) || levelled.getLevel() == 0;
    }

    private boolean checkAndRecordDebounce(Player player) {
        long now = System.currentTimeMillis();
        Long last = lastInteractMs.get(player.getUniqueId());
        if (last != null && (now - last) < interactCooldownMs) {
            return false;
        }
        lastInteractMs.put(player.getUniqueId(), now);
        return true;
    }

    private void giveOrDropDefaultLightBlock(Player player, Location dropLocation) {
        ItemStack stack = createDefaultLightBlock(1);
        HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        if (!overflow.isEmpty()) {
            World world = (dropLocation != null && dropLocation.getWorld() != null)
                    ? dropLocation.getWorld()
                    : player.getWorld();
            Location loc = (dropLocation != null && dropLocation.getWorld() != null)
                    ? dropLocation
                    : player.getLocation();
            for (ItemStack leftover : overflow.values()) {
                world.dropItemNaturally(loc, leftover);
            }
        }
    }

    private void dropDefaultLightBlock(Location location) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        location.getWorld().dropItemNaturally(location, createDefaultLightBlock(1));
    }
}
