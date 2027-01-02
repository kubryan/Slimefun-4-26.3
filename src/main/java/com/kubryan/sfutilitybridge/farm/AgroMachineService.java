package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.leafdecay.FastLeafDecayManager;
import io.github.thebusybiscuit.slimefun4.api.events.PlayerRightClickEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Beehive;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 自動化農牧系統擴充 5 台機器總控服務：
 * <ol>
 *     <li>🌾 農田管理器（9×9，垂直 Y-2..Y+1，自動收割＋補種，吃時運不耗耐久）</li>
 *     <li>🐑 牧場採集機（自動雙模式：共用封閉柵欄／上下疊放／9×9，剪羊毛、擠牛奶、採蜂蜜蜂巢、撿蛋與鱗片）</li>
 *     <li>🌳 林業管理器（9×9 地面，向上 40 格 BFS 砍整棵含大雲杉，2×2 樹根全補種樹苗，吃時運不耗耐久）</li>
 *     <li>🌱 溫室灑水器（9×9，垂直 Y-2..Y+1，下方或四周有水即運作，自動耕地保濕＋催熟，骨粉加倍）</li>
 *     <li>🎣 自動漁網（3×3 水源判定，自動釣魚與寶藏，吃釣竿餌釣與海之眷顧不耗耐久，附經驗儲槽）</li>
 * </ol>
 */
public final class AgroMachineService implements Listener {

    private static final BlockFace[] ALL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private static final BlockFace[] HORIZONTAL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final BlockFace[] FRUIT_CHECK_FACES = {
            BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };

    private static final int IDLE_SCAN_COLUMNS_PER_TICK = 48;
    private static final int IDLE_MAX_ORPHAN_BLOCKS_PER_TICK = 96;
    private static final int IDLE_MAX_LOG_RADIUS_CHECKS_PER_TICK = 48;

    private static final Set<Material> RANCH_DROP_ITEMS = Set.of(
            Material.EGG,
            Material.FEATHER,
            Material.TURTLE_SCUTE,
            Material.ARMADILLO_SCUTE
    );

    private static final Enchantment[] FISHER_BOOK_ENCHANTS = {
            Enchantment.SHARPNESS, Enchantment.PROTECTION, Enchantment.EFFICIENCY,
            Enchantment.UNBREAKING, Enchantment.FORTUNE, Enchantment.SILK_TOUCH,
            Enchantment.LOOTING, Enchantment.POWER, Enchantment.MENDING,
            Enchantment.FEATHER_FALLING, Enchantment.LUCK_OF_THE_SEA, Enchantment.LURE
    };

    private final SFUtilityBridge plugin;
    private final AgroMachineRepository repository;
    private final Map<String, AgroMachineRecord> machines = new ConcurrentHashMap<>();

    private boolean enabled;
    private int maxPerTypePerPlayer;
    private int defaultRadius;
    private int forestryRadius;
    private int maxTreeHeight;
    private int sprinklerIntervalCycles;
    private int sprinklerBaseMinCrops;
    private int sprinklerBaseMaxCrops;
    private int sprinklerBonemealCrops;
    private long sprinklerCropCooldownMs;

    private final Map<String, Long> cropBoostCooldowns = new ConcurrentHashMap<>();
    private final Map<String, Long> ranchSyncedTickAt = new ConcurrentHashMap<>();
    private final Map<String, Integer> foresterIdleCursor = new ConcurrentHashMap<>();
    private BukkitTask tickTask;
    private int tickCounter = 0;
    private boolean dirty = false;

    public AgroMachineService(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new AgroMachineRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("agro-machines.enabled", true);
        this.maxPerTypePerPlayer = Math.max(1, plugin.getConfig().getInt("agro-machines.max-per-type-per-player", 4));
        this.defaultRadius = Math.clamp(plugin.getConfig().getInt("agro-machines.radius", 4), 2, 8);
        this.forestryRadius = Math.clamp(plugin.getConfig().getInt("agro-machines.forestry-radius", 10), 4, 16);
        this.maxTreeHeight = Math.clamp(plugin.getConfig().getInt("agro-machines.max-tree-height", 40), 16, 64);
        int intervalSec = Math.clamp(plugin.getConfig().getInt("agro-machines.sprinkler.interval-seconds", 6), 2, 60);
        this.sprinklerIntervalCycles = Math.max(1, Math.round(intervalSec / 2.0f));
        this.sprinklerBaseMinCrops = Math.clamp(plugin.getConfig().getInt("agro-machines.sprinkler.base-min-crops", 1), 0, 16);
        this.sprinklerBaseMaxCrops = Math.clamp(plugin.getConfig().getInt("agro-machines.sprinkler.base-max-crops", 2), this.sprinklerBaseMinCrops, 16);
        this.sprinklerBonemealCrops = Math.clamp(plugin.getConfig().getInt("agro-machines.sprinkler.bonemeal-crops", 4), 1, 32);
        this.sprinklerCropCooldownMs = Math.max(0L, plugin.getConfig().getLong("agro-machines.sprinkler.crop-cooldown-ms", 4000L));
    }

    public void start() {
        machines.clear();
        foresterIdleCursor.clear();
        for (AgroMachineRecord r : repository.loadAllSync()) {
            machines.put(r.getBlockKey(), r);
        }
        if (tickTask != null) {
            tickTask.cancel();
        }
        // 每 40 ticks（2 秒）統一巡檢一次，低延遲高穩定
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllMachines, 40L, 40L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        repository.replaceAllSync(machines.values());
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public int getDefaultRadius() {
        return defaultRadius;
    }

    public int getForestryRadius() {
        return forestryRadius;
    }

    public int getRadiusFor(AgroMachineType type) {
        if (type == AgroMachineType.AUTO_FISHER) {
            return 1;
        }
        if (type == AgroMachineType.TREE_FORESTER) {
            return forestryRadius;
        }
        return defaultRadius;
    }

    public int getMaxTreeHeight() {
        return maxTreeHeight;
    }

    public AgroMachineRecord getMachineAt(Block block) {
        if (block == null) return null;
        return machines.get(AgroMachineRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public java.util.Collection<AgroMachineRecord> getAllMachines() {
        return java.util.Collections.unmodifiableCollection(machines.values());
    }

    public void saveNowAsync() {
        dirty = false;
        repository.replaceAllAsync(machines.values());
    }

    // ==================== Slimefun 物品註冊（共用「自動化農牧系統」分類） ====================

    public void registerSlimefunItems(ItemGroup farmGroup) {
        if (farmGroup == null) {
            return;
        }

        // 1. 農田管理器
        registerMachine(
                farmGroup,
                AgroMachineType.CROP_HARVESTER,
                "&a&lSFU 農田管理器",
                new String[]{
                        "&7自動收割周圍 &f9×9 &7（垂直 Y-2～Y+1）成熟原版作物並自動補種",
                        "&7▪ 可放於中央水源上方，或直接疊放在溫室灑水器上方",
                        "&7▪ 支援小麥、胡蘿蔔、馬鈴薯、甜菜、疙瘩、甘蔗、竹子、西瓜、南瓜、甜莓",
                        "&7▪ 工具槽支援時運附魔且&a不消耗耐久&7，並內建「不收種子」開關",
                        "&7▪ 產物優先自動輸出至旁貼箱子／木桶",
                        "",
                        "&e▸ 放置後右鍵開啟管理介面"
                },
                new ItemStack[]{
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.IRON_HOE), new ItemStack(Material.IRON_INGOT),
                        new ItemStack(Material.HOPPER), new ItemStack(Material.HAY_BLOCK), new ItemStack(Material.HOPPER),
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.CHEST), new ItemStack(Material.IRON_INGOT)
                }
        );

        // 2. 牧場採集機
        registerMachine(
                farmGroup,
                AgroMachineType.RANCH_COLLECTOR,
                "&e&lSFU 牧場採集機",
                new String[]{
                        "&7非擊殺動物副產物自動採集（自動雙模式：共用圍欄／9×9）",
                        "&7▪ 可嵌在農場管理器同一圈柵欄、貼柵欄外、或直接上下疊放共用圍欄！",
                        "&7▪ 自動剪羊毛（不傷羊）、自動撿雞蛋／羽毛／龜鱗／犰狳鱗片",
                        "&7▪ 自動採滿階蜂箱（放玻璃瓶採蜂蜜瓶，沒放則採蜂巢，不激怒蜜蜂）",
                        "&7▪ 耗材槽放空桶可自動幫乳牛擠牛奶；產物優先輸出至旁貼箱子",
                        "",
                        "&e▸ 放置後右鍵開啟管理介面"
                },
                new ItemStack[]{
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.SHEARS), new ItemStack(Material.IRON_INGOT),
                        new ItemStack(Material.BUCKET), new ItemStack(Material.HAY_BLOCK), new ItemStack(Material.GLASS_BOTTLE),
                        new ItemStack(Material.HOPPER), new ItemStack(Material.CHEST), new ItemStack(Material.HOPPER)
                }
        );

        // 3. 林業管理器
        int forestrySize = forestryRadius * 2 + 1;
        registerMachine(
                farmGroup,
                AgroMachineType.TREE_FORESTER,
                "&2&lSFU 林業管理器",
                new String[]{
                        "&7預設自動砍伐周圍 &f" + forestrySize + "×" + forestrySize + " &7林區（可於介面切換「圍欄模式」）",
                        "&7▪ 支援原版大樹（含 40 格大雲杉 2×2 全補種）與 &a黏液／ExoticGarden 果樹自動收果補種",
                        "&7▪ 內建 9 格「&c過濾銷毀模式&7」，多餘樹苗／木棒自動銷毀不塞箱",
                        "&7▪ 工具槽放斧頭吃時運（多掉樹苗／蘋果）且&a不消耗耐久",
                        "&7▪ 產物優先自動輸出至旁貼箱子／木桶",
                        "",
                        "&e▸ 放置後右鍵開啟管理介面"
                },
                new ItemStack[]{
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.IRON_AXE), new ItemStack(Material.IRON_INGOT),
                        new ItemStack(Material.OAK_SAPLING), new ItemStack(Material.HOPPER), new ItemStack(Material.OAK_SAPLING),
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.CHEST), new ItemStack(Material.IRON_INGOT)
                }
        );

        // 4. 溫室灑水器
        registerMachine(
                farmGroup,
                AgroMachineType.GREENHOUSE_SPRINKLER,
                "&b&lSFU 溫室灑水器",
                new String[]{
                        "&7下方／四周接水源或直接倒水含水，即可對周圍 &f9×9 &7（Y-2～Y+1）加速生長",
                        "&7▪ 自動含水並維持 9×9 耕地滿濕潤度（四周泥土可直接種甘蔗！）",
                        "&7▪ 定時催熟農作物、甘蔗與樹苗，耗材槽放骨粉可使催熟效率翻倍",
                        "&7▪ 可直接放於中央水源上，上方再疊放農田管理器零浪費",
                        "",
                        "&e▸ 放置後右鍵開啟管理介面"
                },
                new ItemStack[]{
                        new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.WATER_BUCKET), new ItemStack(Material.COPPER_INGOT),
                        new ItemStack(Material.IRON_BARS), new ItemStack(Material.BONE_MEAL), new ItemStack(Material.IRON_BARS),
                        new ItemStack(Material.COPPER_INGOT), new ItemStack(Material.HOPPER), new ItemStack(Material.COPPER_INGOT)
                }
        );

        // 5. 自動漁網
        registerMachine(
                farmGroup,
                AgroMachineType.AUTO_FISHER,
                "&3&lSFU 自動漁網",
                new String[]{
                        "&7放置於水池中（周圍 3×3 至少 6 格水源）即可自動定時捕魚",
                        "&7▪ 產出各式魚類、雜物與寶藏（附魔書、命名牌、鞍、鸚鵡螺殼等）",
                        "&7▪ 工具槽放釣竿吃「餌釣」加速與「海之眷顧」加寶藏率，且&a不消耗耐久",
                        "&7▪ 內建經驗儲槽自動收集釣魚經驗（領取支援修補附魔）",
                        "&8（僅產出原版漁獲，生態收集魚需手動垂釣）",
                        "",
                        "&e▸ 放置後右鍵開啟管理介面"
                },
                new ItemStack[]{
                        new ItemStack(Material.STRING), new ItemStack(Material.FISHING_ROD), new ItemStack(Material.STRING),
                        new ItemStack(Material.IRON_INGOT), new ItemStack(Material.HOPPER), new ItemStack(Material.IRON_INGOT),
                        new ItemStack(Material.STRING), new ItemStack(Material.CHEST), new ItemStack(Material.STRING)
                }
        );
    }

    private void registerMachine(
            ItemGroup group,
            AgroMachineType type,
            String displayName,
            String[] lore,
            ItemStack[] recipe
    ) {
        SlimefunItemStack sfStack = new SlimefunItemStack(
                type.getSlimefunId(),
                type.getBlockMaterial(),
                displayName,
                lore
        );
        AgroMachineDisplayManager.applyItemModel(sfStack, AgroMachineDisplayManager.modelPathFor(type));

        new SlimefunItem(group, sfStack, RecipeType.ENHANCED_CRAFTING_TABLE, recipe) {
            {
                addItemHandler(new BlockPlaceHandler(false) {
                    @Override
                    public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                        if (!canPlaceMachine(e.getPlayer(), e.getBlockPlaced(), type)) {
                            e.setCancelled(true);
                            return;
                        }
                        handlePlace(e.getPlayer(), e.getBlockPlaced(), type);
                    }
                });
                addItemHandler(new BlockBreakHandler(false, false) {
                    @Override
                    public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                        handleBreak(e.getBlock());
                    }
                });
                addItemHandler((BlockUseHandler) (PlayerRightClickEvent e) -> {
                    if (e.getPlayer().isSneaking()) {
                        return;
                    }
                    if (type == AgroMachineType.GREENHOUSE_SPRINKLER
                            && e.getItem().getType() == Material.WATER_BUCKET
                            && e.getClickedBlock().isPresent()
                            && e.getClickedBlock().get().getBlockData() instanceof Waterlogged wl
                            && !wl.isWaterlogged()) {
                        // 允許玩家直接拿水桶對乾的溫室灑水器注水含水，不攔截成開介面
                        return;
                    }
                    e.cancel();
                    e.getClickedBlock().ifPresent(b -> openMenu(e.getPlayer(), b));
                });
            }
        }.register(plugin);
    }

    private boolean canPlaceMachine(Player player, Block block, AgroMachineType type) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e自動化農牧擴充系統目前已停用。");
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.farm-no-land-permission",
                        "&c你在此領地沒有建築權限，無法放置此農牧機器。");
                return false;
            }
        }
        long owned = machines.values().stream()
                .filter(r -> r.getType() == type && r.getOwnerUuid().equals(player.getUniqueId()))
                .count();
        if (owned >= maxPerTypePerPlayer && !player.hasPermission("sfutilitybridge.admin")) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c你已達到「" + type.getDisplayName() + "」的放置上限（最多 " + maxPerTypePerPlayer + " 座）。"));
            return false;
        }
        return true;
    }

    private void handlePlace(Player player, Block block, AgroMachineType type) {
        String key = AgroMachineRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        AgroMachineRecord rec = new AgroMachineRecord(
                key, type, block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                player.getUniqueId(), player.getName(), true, false, 0
        );
        machines.put(key, rec);
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.onMachinePlaced(block, AgroMachineDisplayManager.modelPathFor(type), player.getFacing().getOppositeFace());
        }
        if (type == AgroMachineType.GREENHOUSE_SPRINKLER
                && hasAdjacentWater(block)
                && block.getBlockData() instanceof Waterlogged wl
                && !wl.isWaterlogged()) {
            wl.setWaterlogged(true);
            block.setBlockData(wl, true);
        }
        saveNowAsync();
        player.sendMessage(BaseMenu.colorizeItemText("&a已放置 &f" + type.getDisplayName() + "&a！右鍵方塊即可開啟介面與預覽範圍。"));
        showRangeParticles(player, rec);
    }

    private void handleBreak(Block block) {
        String key = AgroMachineRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        foresterIdleCursor.remove(key);
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.removeDisplay(block);
        }
        AgroMachineRecord removed = machines.remove(key);
        if (removed == null) {
            return;
        }
        // 拆除含水的溫室灑水器時清除含水狀態，避免殘留水流淹掉周圍作物
        if (removed.getType() == AgroMachineType.GREENHOUSE_SPRINKLER
                && block.getBlockData() instanceof Waterlogged wl
                && wl.isWaterlogged()) {
            wl.setWaterlogged(false);
            block.setBlockData(wl, false);
        }
        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        List<ItemStack> toDrop = new ArrayList<>();
        if (removed.getTool() != null && !removed.getTool().getType().isAir()) {
            toDrop.add(removed.getTool());
        }
        removed.setTool(null);
        // 林業管理器的 inputSlots 為「過濾銷毀範例槽（不消耗玩家物品）」，拆機時嚴禁掉落防刷物！
        boolean dropInputs = removed.getType().hasInputSlots();
        for (int i = 0; i < removed.getInputSlots().length; i++) {
            ItemStack s = removed.getInputSlots()[i];
            if (dropInputs && s != null && !s.getType().isAir()) {
                toDrop.add(s);
            }
            removed.getInputSlots()[i] = null;
        }
        for (int i = 0; i < removed.getOutputSlots().length; i++) {
            ItemStack s = removed.getOutputSlots()[i];
            if (s != null && !s.getType().isAir()) {
                toDrop.add(s);
            }
            removed.getOutputSlots()[i] = null;
        }
        int dropXp = removed.getStoredExp();
        removed.setStoredExp(0);

        // 關閉所有正檢視此機器的介面，徹底防止拆機重放 Stale Reference 刷物
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof AgroMachineMenu menu
                    && menu.getRecord() == removed) {
                online.closeInventory();
            }
        }

        for (ItemStack s : toDrop) {
            block.getWorld().dropItemNaturally(dropLoc, s);
        }
        if (dropXp > 0) {
            block.getWorld().spawn(dropLoc, ExperienceOrb.class, orb -> orb.setExperience(dropXp));
        }
        saveNowAsync();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFallbackBreak(BlockBreakEvent event) {
        if (getMachineAt(event.getBlock()) != null) {
            handleBreak(event.getBlock());
        }
    }

    public void openMenu(Player player, Block block) {
        if (!enabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e自動化農牧擴充系統目前已停用。");
            return;
        }
        AgroMachineRecord rec = getMachineAt(block);
        if (rec == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c找不到此機器資料，請拆除後重新放置。"));
            return;
        }
        if (!canManage(player, block.getLocation(), rec)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-no-land-permission",
                    "&c只有主人或領地受信任成員可以開啟此機器。");
            return;
        }
        if (player.getUniqueId().equals(rec.getOwnerUuid())) {
            rec.setOwnerName(player.getName());
        }
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.ensureDisplayForBlock(block, AgroMachineDisplayManager.modelPathFor(rec.getType()), player);
        }
        new AgroMachineMenu(plugin, this, player, rec).open();
    }

    private boolean canManage(Player player, Location loc, AgroMachineRecord rec) {
        if (player.hasPermission("sfutilitybridge.admin") || player.getUniqueId().equals(rec.getOwnerUuid())) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(loc);
            if (claim != null) {
                return cm.flagResolver().isAllowed(player, claim, LandFlag.SF_MACHINE_USE)
                        || cm.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER);
            }
        }
        return false;
    }

    // ==================== 週期性自動化巡檢 ====================

    private void tickAllMachines() {
        if (!enabled || machines.isEmpty()) {
            return;
        }
        tickCounter++;
        for (AgroMachineRecord rec : machines.values()) {
            if (!rec.isEnabled()) {
                continue;
            }
            World world = Bukkit.getWorld(rec.getWorldName());
            if (world == null || !world.isChunkLoaded(rec.getX() >> 4, rec.getZ() >> 4)) {
                continue;
            }
            Block block = world.getBlockAt(rec.getX(), rec.getY(), rec.getZ());
            if (block.getType() != rec.getType().getBlockMaterial()) {
                continue;
            }
            switch (rec.getType()) {
                case CROP_HARVESTER -> tickCropHarvester(rec, block);
                case RANCH_COLLECTOR -> tickRanchCollector(rec, block);
                case TREE_FORESTER -> tickTreeForester(rec, block);
                case GREENHOUSE_SPRINKLER -> tickSprinkler(rec, block);
                case AUTO_FISHER -> tickAutoFisher(rec, block);
            }
        }
        if (dirty && tickCounter % 15 == 0) {
            saveNowAsync();
        }
    }

    private boolean canAffectLocation(AgroMachineRecord rec, Location targetLoc, LandFlag flag) {
        if (rec == null || targetLoc == null) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(targetLoc);
        if (claim == null) {
            return true;
        }
        org.bukkit.OfflinePlayer owner = Bukkit.getOfflinePlayer(rec.getOwnerUuid());
        return cm.flagResolver().isAllowed(owner, claim, flag);
    }

    // ---------- 1. 農田管理器 ----------

    private void tickCropHarvester(AgroMachineRecord rec, Block center) {
        int r = defaultRadius;
        int fortune = rec.getTool() != null ? rec.getTool().getEnchantmentLevel(Enchantment.FORTUNE) : 0;
        boolean skipSeeds = rec.isOptionFlag();
        int harvestedThisTick = 0;

        World world = center.getWorld();
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();

        for (int dy = -2; dy <= 1 && harvestedThisTick < 12; dy++) {
            for (int dx = -r; dx <= r && harvestedThisTick < 12; dx++) {
                for (int dz = -r; dz <= r && harvestedThisTick < 12; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    int bx = cx + dx, bz = cz + dz;
                    if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                    Block b = world.getBlockAt(bx, cy + dy, bz);
                    Material mat = b.getType();
                    if (mat.isAir()) continue;
                    if (!canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)) continue;

                    // 複用 SlimefunCropAdapter 原地自動收割並重種擴充作物（Gastronomicon／ExoticGarden／AlchimiaVitae／FlowerPower），
                    // 非作物黏液方塊一律安全跳過絕不誤拆！
                    if (isSlimefunManagedBlock(b)) {
                        var harvestMgr = plugin.getRightClickHarvestManager();
                        if (harvestMgr != null && Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                            SlimefunItem sfCrop = BlockStorage.check(b);
                            var adapter = harvestMgr.getSlimefunCropAdapter();
                            if (sfCrop != null && adapter != null && adapter.supports(b, sfCrop) && adapter.isMature(b, sfCrop)) {
                                List<ItemStack> sfDrops = adapter.harvestForMachine(b, sfCrop, rec.getTool(), skipSeeds);
                                if (!sfDrops.isEmpty()) {
                                    for (ItemStack d : sfDrops) {
                                        storeOutput(rec, center, d);
                                    }
                                    world.spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0);
                                    harvestedThisTick++;
                                    dirty = true;
                                }
                            }
                        }
                        continue;
                    }

                    if (mat == Material.MELON || mat == Material.PUMPKIN) {
                        b.setType(Material.AIR, true);
                        if (mat == Material.MELON) {
                            int amt = Math.min(9, ThreadLocalRandom.current().nextInt(3, 8) + (fortune > 0 ? ThreadLocalRandom.current().nextInt(fortune + 1) : 0));
                            storeOutput(rec, center, new ItemStack(Material.MELON_SLICE, amt));
                        } else {
                            storeOutput(rec, center, new ItemStack(Material.PUMPKIN, 1));
                        }
                        harvestedThisTick++;
                        dirty = true;
                        continue;
                    }

                    if (mat == Material.SUGAR_CANE || mat == Material.BAMBOO) {
                        Block below = b.getRelative(BlockFace.DOWN);
                        if (below.getType() == mat) {
                            // 從最頂端往下收，永遠保留最底 1 格繼續生長
                            int count = 0;
                            Block top = b;
                            while (top.getRelative(BlockFace.UP).getType() == mat && count < 16) {
                                top = top.getRelative(BlockFace.UP);
                                count++;
                            }
                            while (top.getY() >= b.getY()) {
                                if (top.getType() == mat) {
                                    top.setType(Material.AIR, false);
                                    storeOutput(rec, center, new ItemStack(mat, 1));
                                    harvestedThisTick++;
                                    dirty = true;
                                }
                                top = top.getRelative(BlockFace.DOWN);
                            }
                        }
                        continue;
                    }

                    if (b.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge()) {
                        List<ItemStack> drops = harvestAgeableCrop(b, ageable, fortune, skipSeeds);
                        if (!drops.isEmpty()) {
                            for (ItemStack d : drops) {
                                storeOutput(rec, center, d);
                            }
                            world.spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0);
                            harvestedThisTick++;
                            dirty = true;
                        }
                    }
                }
            }
        }
    }

    private static List<ItemStack> harvestAgeableCrop(Block block, Ageable ageable, int fortune, boolean skipSeeds) {
        Material mat = block.getType();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<ItemStack> drops = new ArrayList<>();
        int bonus = fortune > 0 ? rng.nextInt(fortune + 2) : 0;

        switch (mat) {
            case WHEAT -> {
                drops.add(new ItemStack(Material.WHEAT, 1));
                if (!skipSeeds) {
                    int seeds = rng.nextInt(0, 3) + bonus;
                    if (seeds > 0) drops.add(new ItemStack(Material.WHEAT_SEEDS, seeds));
                }
                ageable.setAge(0);
                block.setBlockData(ageable, false);
            }
            case CARROTS -> {
                drops.add(new ItemStack(Material.CARROT, Math.max(1, rng.nextInt(1, 4) + bonus)));
                ageable.setAge(0);
                block.setBlockData(ageable, false);
            }
            case POTATOES -> {
                drops.add(new ItemStack(Material.POTATO, Math.max(1, rng.nextInt(1, 4) + bonus)));
                ageable.setAge(0);
                block.setBlockData(ageable, false);
            }
            case BEETROOTS -> {
                drops.add(new ItemStack(Material.BEETROOT, 1));
                if (!skipSeeds) {
                    int seeds = rng.nextInt(0, 3) + bonus;
                    if (seeds > 0) drops.add(new ItemStack(Material.BEETROOT_SEEDS, seeds));
                }
                ageable.setAge(0);
                block.setBlockData(ageable, false);
            }
            case NETHER_WART -> {
                drops.add(new ItemStack(Material.NETHER_WART, Math.max(1, rng.nextInt(1, 4) + bonus)));
                ageable.setAge(0);
                block.setBlockData(ageable, false);
            }
            case SWEET_BERRY_BUSH -> {
                drops.add(new ItemStack(Material.SWEET_BERRIES, Math.max(1, rng.nextInt(2, 4) + (fortune > 0 ? rng.nextInt(fortune + 1) : 0))));
                ageable.setAge(1);
                block.setBlockData(ageable, false);
            }
            default -> {
                return List.of();
            }
        }
        return drops;
    }

    // ---------- 2. 牧場採集機 ----------

    public FenceLoopScanner.ScanResult resolveRanchPen(AgroMachineRecord rec) {
        Location loc = rec.toLocation();
        if (loc == null || loc.getWorld() == null) {
            return FenceLoopScanner.ScanResult.invalid("世界未載入", List.of());
        }
        FarmManagerService fms = plugin.getFarmManagerService();
        int maxPerim = fms != null ? fms.getMaxPerimeter() : 256;
        int maxArea = fms != null ? fms.getMaxArea() : 400;
        return FenceLoopScanner.scanPenWithVerticalFallback(loc.getBlock(), maxPerim, maxArea);
    }

    /**
     * 找出與指定「農場管理器」位於同一圈封閉柵欄（或垂直疊放）的「牧場採集機」。
     */
    public List<AgroMachineRecord> findLinkedRanchCollectors(FarmManagerRecord farm, FenceLoopScanner.ScanResult farmPen) {
        if (farm == null || farmPen == null || !farmPen.valid() || farmPen.interiorTiles().isEmpty()) {
            return List.of();
        }
        List<AgroMachineRecord> linked = new ArrayList<>();
        for (AgroMachineRecord rec : machines.values()) {
            if (rec.getType() != AgroMachineType.RANCH_COLLECTOR) {
                continue;
            }
            if (!rec.getWorldName().equals(farm.getWorldName())) {
                continue;
            }
            if (Math.abs(rec.getY() - farm.getY()) > 3) {
                continue;
            }
            // 直接垂直疊放於農場管理器上／下視為同圍欄
            if (rec.getX() == farm.getX() && rec.getZ() == farm.getZ()) {
                linked.add(rec);
                continue;
            }
            FenceLoopScanner.ScanResult ranchPen = resolveRanchPen(rec);
            if (ranchPen.valid() && sharesPenInterior(farmPen, ranchPen)) {
                linked.add(rec);
            }
        }
        return linked;
    }

    /**
     * 檢查指定的「牧場採集機」是否與任何「農場管理器」共用同一圈柵欄。
     */
    public boolean hasLinkedFarmManager(AgroMachineRecord ranch) {
        FarmManagerService fms = plugin.getFarmManagerService();
        if (fms == null || ranch == null || ranch.getType() != AgroMachineType.RANCH_COLLECTOR) {
            return false;
        }
        FenceLoopScanner.ScanResult ranchPen = resolveRanchPen(ranch);
        for (FarmManagerRecord farm : fms.getAllFarms()) {
            if (!farm.getWorldName().equals(ranch.getWorldName())) {
                continue;
            }
            if (Math.abs(farm.getY() - ranch.getY()) > 3) {
                continue;
            }
            if (farm.getX() == ranch.getX() && farm.getZ() == ranch.getZ()) {
                return true;
            }
            if (ranchPen.valid()) {
                FenceLoopScanner.ScanResult farmPen = fms.getOrScanPen(farm);
                if (farmPen.valid() && sharesPenInterior(farmPen, ranchPen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 回傳同圍欄協作順序：{@code false}＝先採集再擊殺（預設），{@code true}＝先擊殺再採集。
     */
    public boolean isRanchCullFirst(List<AgroMachineRecord> linkedRanches) {
        for (AgroMachineRecord r : linkedRanches) {
            if (r.isOptionFlag()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 由「牧場採集機」介面切換順序，並同步至同圍欄內全部牧場採集機。
     */
    public boolean toggleSyncedRanchOrder(AgroMachineRecord anchor) {
        boolean nextCullFirst = !anchor.isOptionFlag();
        anchor.setOptionFlag(nextCullFirst);
        FenceLoopScanner.ScanResult anchorPen = resolveRanchPen(anchor);
        if (anchorPen.valid()) {
            for (AgroMachineRecord other : machines.values()) {
                if (other == anchor || other.getType() != AgroMachineType.RANCH_COLLECTOR) {
                    continue;
                }
                if (!other.getWorldName().equals(anchor.getWorldName()) || Math.abs(other.getY() - anchor.getY()) > 3) {
                    continue;
                }
                FenceLoopScanner.ScanResult otherPen = resolveRanchPen(other);
                if (otherPen.valid() && sharesPenInterior(anchorPen, otherPen)) {
                    other.setOptionFlag(nextCullFirst);
                }
            }
        }
        saveNowAsync();
        return nextCullFirst;
    }

    /**
     * 由「農場管理器」介面切換順序，並同步至同圍欄內全部牧場採集機。
     */
    public boolean toggleSyncedRanchOrder(FarmManagerRecord farm, FenceLoopScanner.ScanResult farmPen) {
        List<AgroMachineRecord> linked = findLinkedRanchCollectors(farm, farmPen);
        if (linked.isEmpty()) {
            return false;
        }
        boolean nextCullFirst = !isRanchCullFirst(linked);
        for (AgroMachineRecord r : linked) {
            r.setOptionFlag(nextCullFirst);
        }
        saveNowAsync();
        return nextCullFirst;
    }

    private static boolean sharesPenInterior(FenceLoopScanner.ScanResult a, FenceLoopScanner.ScanResult b) {
        if (a.interiorTiles().isEmpty() || b.interiorTiles().isEmpty()) {
            return false;
        }
        FenceLoopScanner.TileCoord sample = b.interiorTiles().iterator().next();
        if (a.interiorTiles().contains(sample)) {
            return true;
        }
        for (FenceLoopScanner.TileCoord tc : b.interiorTiles()) {
            if (a.interiorTiles().contains(tc)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 供「農場管理器」在同步週期內依玩家設定順序立即觸發同圍欄的牧場採集機。
     */
    public void runSyncedRanchCollector(AgroMachineRecord rec) {
        if (!enabled || rec == null || !rec.isEnabled() || rec.getType() != AgroMachineType.RANCH_COLLECTOR) {
            return;
        }
        World world = Bukkit.getWorld(rec.getWorldName());
        if (world == null || !world.isChunkLoaded(rec.getX() >> 4, rec.getZ() >> 4)) {
            return;
        }
        Block center = world.getBlockAt(rec.getX(), rec.getY(), rec.getZ());
        if (center.getType() != AgroMachineType.RANCH_COLLECTOR.getBlockMaterial()) {
            return;
        }
        ranchSyncedTickAt.put(rec.getBlockKey(), System.currentTimeMillis());
        tickRanchCollectorInternal(rec, center);
    }

    private void tickRanchCollector(AgroMachineRecord rec, Block center) {
        // 若剛由同圍欄的農場管理器同步觸發過，本輪略過避免 2 秒內重複執行兩次
        Long lastSynced = ranchSyncedTickAt.get(rec.getBlockKey());
        if (lastSynced != null && System.currentTimeMillis() - lastSynced < 2500L) {
            return;
        }
        tickRanchCollectorInternal(rec, center);
    }

    private void tickRanchCollectorInternal(AgroMachineRecord rec, Block center) {
        World world = center.getWorld();
        FenceLoopScanner.ScanResult pen = resolveRanchPen(rec);
        boolean usePen = pen.valid() && !pen.interiorTiles().isEmpty();

        // 收集範圍內的實體
        List<Entity> nearby = collectRanchEntities(world, center, pen, usePen);
        boolean milkedOne = false;

        for (Entity e : nearby) {
            // 1. 剪羊毛
            if (e instanceof Sheep sheep && sheep.isAdult() && !sheep.isSheared() && !sheep.isDead()) {
                if (!canAffectLocation(rec, sheep.getLocation(), LandFlag.ANIMAL_DAMAGE)) continue;
                sheep.setSheared(true);
                Material wool = dyeColorToWool(sheep.getColor());
                int amt = ThreadLocalRandom.current().nextInt(1, 4);
                storeOutput(rec, center, new ItemStack(wool, amt));
                world.spawnParticle(Particle.CLOUD, sheep.getLocation().add(0, 0.8, 0), 4, 0.25, 0.25, 0.25, 0.02);
                dirty = true;
                continue;
            }
            // 2. 擠牛奶（需耗材槽有空桶，每次巡檢擠 1 桶避免瞬間抽乾）
            if (!milkedOne && e instanceof Cow cow && cow.isAdult() && !cow.isDead()) {
                if (!canAffectLocation(rec, cow.getLocation(), LandFlag.ANIMAL_DAMAGE)) continue;
                if (consumeOneInput(rec.getInputSlots(), Material.BUCKET)) {
                    storeOutput(rec, center, new ItemStack(Material.MILK_BUCKET, 1));
                    world.spawnParticle(Particle.SPLASH, cow.getLocation().add(0, 0.8, 0), 6, 0.25, 0.25, 0.25, 0.02);
                    milkedOne = true;
                    dirty = true;
                }
                continue;
            }
            // 3. 撿起雞蛋、羽毛、龜鱗、犰狳鱗片
            if (e instanceof Item itemEntity && itemEntity.isValid() && !itemEntity.isDead()) {
                if (!canAffectLocation(rec, itemEntity.getLocation(), LandFlag.CONTAINER)) continue;
                ItemStack stack = itemEntity.getItemStack();
                if (RANCH_DROP_ITEMS.contains(stack.getType())) {
                    storeOutput(rec, center, stack.clone());
                    itemEntity.remove();
                    dirty = true;
                }
            }
        }

        // 4. 採收範圍內滿 5 階蜂箱／蜂窩（不激怒蜜蜂）
        int r = defaultRadius;
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = cx + dx, bz = cz + dz;
                    if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                    Block b = world.getBlockAt(bx, cy + dy, bz);
                    if (b.getType() != Material.BEEHIVE && b.getType() != Material.BEE_NEST) {
                        continue;
                    }
                    if (!canAffectLocation(rec, b.getLocation(), LandFlag.CONTAINER)) {
                        continue;
                    }
                    if (b.getBlockData() instanceof Beehive hive && hive.getHoneyLevel() >= hive.getMaximumHoneyLevel()) {
                        hive.setHoneyLevel(0);
                        b.setBlockData(hive, true);
                        if (consumeOneInput(rec.getInputSlots(), Material.GLASS_BOTTLE)) {
                            storeOutput(rec, center, new ItemStack(Material.HONEY_BOTTLE, 1));
                        } else {
                            storeOutput(rec, center, new ItemStack(Material.HONEYCOMB, 3));
                        }
                        world.spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.5, 0.5), 4, 0.3, 0.3, 0.3, 0);
                        dirty = true;
                    }
                }
            }
        }
    }

    private List<Entity> collectRanchEntities(World world, Block center, FenceLoopScanner.ScanResult pen, boolean usePen) {
        if (usePen) {
            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            for (FenceLoopScanner.TileCoord tc : pen.interiorTiles()) {
                if (tc.x() < minX) minX = tc.x();
                if (tc.x() > maxX) maxX = tc.x();
                if (tc.z() < minZ) minZ = tc.z();
                if (tc.z() > maxZ) maxZ = tc.z();
            }
            double cx = (minX + maxX + 1) * 0.5;
            double cz = (minZ + maxZ + 1) * 0.5;
            double rx = (maxX - minX + 2) * 0.5;
            double rz = (maxZ - minZ + 2) * 0.5;
            List<Entity> out = new ArrayList<>();
            for (Entity e : world.getNearbyEntities(new Location(world, cx, center.getY(), cz), rx, 3.5, rz)) {
                Location el = e.getLocation();
                if (pen.interiorTiles().contains(new FenceLoopScanner.TileCoord(el.getBlockX(), el.getBlockZ()))) {
                    out.add(e);
                }
            }
            return out;
        }
        return new ArrayList<>(world.getNearbyEntities(center.getLocation().add(0.5, 0.5, 0.5),
                defaultRadius + 0.5, 3.0, defaultRadius + 0.5));
    }

    // ---------- 3. 林業管理器 ----------

    public FenceLoopScanner.ScanResult resolveForesterPen(AgroMachineRecord rec) {
        World world = Bukkit.getWorld(rec.getWorldName());
        if (world == null) {
            return FenceLoopScanner.ScanResult.invalid("世界未載入。", List.of());
        }
        Block center = world.getBlockAt(rec.getX(), rec.getY(), rec.getZ());
        // 林業圍欄給予充裕上限（周長 256 格、內部面積 1600 格 ≈ 40×40 大型造林區）
        return FenceLoopScanner.scanPenWithVerticalFallback(center, 256, 1600);
    }

    private void tickTreeForester(AgroMachineRecord rec, Block center) {
        // 每 2 個週期（4 秒）砍 1 棵樹，避免同 tick 一次砍多棵巨樹造成卡頓
        if (tickCounter % 2 != 0) {
            return;
        }
        World world = center.getWorld();
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();
        int fortune = rec.getTool() != null ? rec.getTool().getEnchantmentLevel(Enchantment.FORTUNE) : 0;

        // 圍欄模式（optionFlag = true）：僅掃描封閉柵欄／石牆內部格點
        if (rec.isOptionFlag()) {
            FenceLoopScanner.ScanResult pen = resolveForesterPen(rec);
            if (!pen.valid()) {
                return;
            }
            for (FenceLoopScanner.TileCoord tile : pen.interiorTiles()) {
                if (!world.isChunkLoaded(tile.x() >> 4, tile.z() >> 4)) {
                    continue;
                }
                for (int dy = -2; dy <= 1; dy++) {
                    Block base = world.getBlockAt(tile.x(), cy + dy, tile.z());
                    if (tryFellTreeCandidate(rec, center, base, fortune)) {
                        return;
                    }
                }
            }
            // 無完整樹木可砍時，於圍欄垂直範圍內執行低耗分片空閒殘局清掃（舊浮木／孤立葉／浮空果實／懸空藤蔓）
            runFencedIdleCanopyCleanup(rec, center, pen, fortune);
            return;
        }

        // 預設林區模式（optionFlag = false）：以自身為中心 21×21（forestry-radius）
        int r = forestryRadius;
        for (int dy = -2; dy <= 1; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = cx + dx;
                    int bz = cz + dz;
                    if (!world.isChunkLoaded(bx >> 4, bz >> 4)) {
                        continue;
                    }
                    Block base = world.getBlockAt(bx, cy + dy, bz);
                    if (tryFellTreeCandidate(rec, center, base, fortune)) {
                        return;
                    }
                }
            }
        }
    }

    private boolean tryFellTreeCandidate(AgroMachineRecord rec, Block center, Block base, int fortune) {
        Material baseType = base.getType();
        boolean isMangroveRoot = (baseType == Material.MANGROVE_ROOTS);
        if (!Tag.LOGS.isTagged(baseType) && !isMangroveRoot) {
            return false;
        }
        if (!isTreeSoil(base.getRelative(BlockFace.DOWN).getType())) {
            return false;
        }
        if (isSlimefunManagedBlock(base)) {
            return false;
        }
        if (!canAffectLocation(rec, base.getLocation(), LandFlag.DESTROY)) {
            return false;
        }
        if (baseType == Material.MANGROVE_LOG || isMangroveRoot) {
            return fellMangroveFromRoot(rec, center, base, fortune);
        }
        return fellTreeFromRoot(rec, center, base, baseType, fortune);
    }

    private boolean fellMangroveFromRoot(AgroMachineRecord rec, Block center, Block startRoot, int fortune) {
        World world = startRoot.getWorld();
        int worldMinY = world.getMinHeight();
        int worldMaxY = world.getMaxHeight() - 1;
        int minAllowedY = Math.max(worldMinY, startRoot.getY() - 3);
        int maxY = Math.min(worldMaxY, startRoot.getY() + maxTreeHeight);
        boolean slimefunEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        ForestryTreeFeller.CollectedMangrove collected = ForestryTreeFeller.collectMangroveTree(
                new ForestryTreeFeller.GridPos(startRoot.getX(), startRoot.getY(), startRoot.getZ()),
                minAllowedY,
                maxY,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                ForestryTreeFeller.MAX_MANGROVE_ROOTS_PER_FELL,
                (x, y, z) -> {
                    if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    Block b = world.getBlockAt(x, y, z);
                    return b.getType() == Material.MANGROVE_LOG
                            && (!slimefunEnabled || BlockStorage.check(b) == null)
                            && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY);
                },
                (x, y, z) -> {
                    if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    Block b = world.getBlockAt(x, y, z);
                    return b.getType() == Material.MANGROVE_ROOTS
                            && (!slimefunEnabled || BlockStorage.check(b) == null)
                            && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY);
                },
                (x, y, z) -> {
                    if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    return Tag.LEAVES.isTagged(world.getBlockAt(x, y, z).getType());
                }
        );

        // 必須同時有紅樹原木與樹葉，絕不誤拆玩家手擺裝飾性紅樹根
        if (!collected.foundLeaves() || collected.logs().isEmpty()) {
            return false;
        }
        return executeTreeFell(rec, center, startRoot, Material.MANGROVE_LOG, collected.logs(), collected.roots(), fortune, false);
    }

    private boolean fellTreeFromRoot(AgroMachineRecord rec, Block center, Block startRoot, Material logType, int fortune) {
        World world = startRoot.getWorld();
        int worldMinY = world.getMinHeight();
        int worldMaxY = world.getMaxHeight() - 1;
        int minAllowedY = Math.max(worldMinY, startRoot.getY() - 3);
        int maxY = Math.min(worldMaxY, startRoot.getY() + maxTreeHeight);
        boolean slimefunEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");
        boolean straightTrunk = ForestryTreeFeller.isStraightTrunkLog(logType);
        int hardMaxLogs = ForestryTreeFeller.MAX_LOGS_PER_FELL + maxTreeHeight + 16;

        ForestryTreeFeller.CollectedTree collected = ForestryTreeFeller.collectConnectedLogs(
                new ForestryTreeFeller.GridPos(startRoot.getX(), startRoot.getY(), startRoot.getZ()),
                minAllowedY,
                maxY,
                straightTrunk,
                ForestryTreeFeller.MAX_LOGS_PER_FELL,
                hardMaxLogs,
                (x, y, z) -> {
                    if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    Block b = world.getBlockAt(x, y, z);
                    return b.getType() == logType
                            && (!slimefunEnabled || BlockStorage.check(b) == null)
                            && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY);
                },
                (x, y, z) -> {
                    if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                        return false;
                    }
                    return Tag.LEAVES.isTagged(world.getBlockAt(x, y, z).getType());
                }
        );

        if (!collected.foundLeaves() || collected.logs().isEmpty()) {
            return false;
        }
        return executeTreeFell(rec, center, startRoot, logType, collected.logs(), Set.of(), fortune, false);
    }

    private boolean executeTreeFell(
            AgroMachineRecord rec,
            Block center,
            Block anchorBlock,
            Material primaryLogType,
            Set<ForestryTreeFeller.GridPos> initialLogPositions,
            Set<ForestryTreeFeller.GridPos> mangroveRootPositions,
            int fortune,
            boolean isFloatingCleanup
    ) {
        World world = anchorBlock.getWorld();
        int worldMinY = world.getMinHeight();
        int worldMaxY = world.getMaxHeight() - 1;
        int minAllowedY = Math.max(worldMinY, anchorBlock.getY() - 3);
        int maxY = Math.min(worldMaxY, anchorBlock.getY() + maxTreeHeight);
        boolean slimefunEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        List<Block> initialLogs = new ArrayList<>(initialLogPositions.size());
        for (ForestryTreeFeller.GridPos pos : initialLogPositions) {
            initialLogs.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
        }

        // 保護 SlimyTreeTaps 樹液龍頭：自動化林業管理器絕不砍伐掛有樹液採集裝置的樹木
        if (com.kubryan.sfutilitybridge.chop.TreeChopManager.hasAdjacentTreeTap(initialLogs)) {
            return false;
        }

        ForestryTreeFeller.BlockCoordPredicate isAnyLoadedLog = (x, y, z) -> {
            if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return false;
            }
            return Tag.LOGS.isTagged(world.getBlockAt(x, y, z).getType());
        };

        // Pass 1：先檢查緊貼本次原木（距離 1 格、排除緊貼其他活原木的葉片）的直連樹冠，嚴格判定為原版樹或哪一種黏液果樹！
        int directNaturalMatchingLeaves = 0;
        Map<String, Integer> directSlimefunCounts = new HashMap<>();
        Map<String, SlimefunItem> directSlimefunItems = new HashMap<>();
        Map<String, Set<Material>> directSlimefunLeafMats = new HashMap<>();
        Set<Block> inspectedDirectLeaves = new HashSet<>();

        for (Block log : initialLogs) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        int nx = log.getX() + dx;
                        int ny = log.getY() + dy;
                        int nz = log.getZ() + dz;
                        if (ny < worldMinY || ny > worldMaxY || !world.isChunkLoaded(nx >> 4, nz >> 4)) {
                            continue;
                        }
                        Block nb = world.getBlockAt(nx, ny, nz);
                        if (!inspectedDirectLeaves.add(nb) || !Tag.LEAVES.isTagged(nb.getType())) {
                            continue;
                        }
                        if (ForestryTreeFeller.hasAdjacentUnfelledLog(nx, ny, nz, initialLogPositions, isAnyLoadedLog)) {
                            continue;
                        }
                        SlimefunItem sfLeaf = slimefunEnabled ? BlockStorage.check(nb) : null;
                        if (sfLeaf != null) {
                            ItemStack sfItemStack = sfLeaf.getItem();
                            boolean isSaplingMat = sfItemStack != null && Tag.SAPLINGS.isTagged(sfItemStack.getType());
                            if (isDecayableSlimefunLeafIdSafe(sfLeaf.getId(), isSaplingMat)) {
                                String sfId = sfLeaf.getId();
                                directSlimefunCounts.merge(sfId, 1, Integer::sum);
                                if (isSaplingTaggedSlimefunLeafIdSafe(sfId, isSaplingMat)) {
                                    directSlimefunItems.putIfAbsent(sfId, sfLeaf);
                                }
                                directSlimefunLeafMats.computeIfAbsent(sfId, k -> new HashSet<>()).add(nb.getType());
                            }
                        } else if (ForestryTreeFeller.matchesLogLeafMaterial(primaryLogType, nb.getType())) {
                            boolean persistent = nb.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent();
                            if (!persistent) {
                                directNaturalMatchingLeaves++;
                            }
                        }
                    }
                }
            }
        }

        String classifiedSfId = ForestryTreeFeller.classifyTreeSpecies(directNaturalMatchingLeaves, directSlimefunCounts);
        boolean isSlimefunTree = (classifiedSfId != null);
        SlimefunItem sfTreeSapling = isSlimefunTree ? directSlimefunItems.get(classifiedSfId) : null;
        Set<Material> allowedSfLeafMats = isSlimefunTree
                ? directSlimefunLeafMats.getOrDefault(classifiedSfId, Set.of())
                : Set.of();

        // Pass 1.5：分枝樹種安全跨葉橋接（補捉大橡木／紅樹／深色橡木／果樹與主幹隔 1 格樹葉的空中側枝，且絕不誤併隔壁獨立扎根鄰樹）
        Set<ForestryTreeFeller.GridPos> felledPositions = initialLogPositions;
        if (!isFloatingCleanup && !ForestryTreeFeller.isStraightTrunkLog(primaryLogType)) {
            int maxTotalLogs = ForestryTreeFeller.MAX_LOGS_PER_FELL + maxTreeHeight + 16;
            ForestryTreeFeller.BlockCoordPredicate isTargetLog = (x, y, z) -> {
                if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                    return false;
                }
                Block b = world.getBlockAt(x, y, z);
                return b.getType() == primaryLogType
                        && (!slimefunEnabled || BlockStorage.check(b) == null)
                        && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY);
            };
            ForestryTreeFeller.BlockCoordPredicate isBridgeLeaf = (x, y, z) -> {
                if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                    return false;
                }
                Block b = world.getBlockAt(x, y, z);
                if (!Tag.LEAVES.isTagged(b.getType()) || !canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)) {
                    return false;
                }
                SlimefunItem sfLeaf = slimefunEnabled ? BlockStorage.check(b) : null;
                if (!isSlimefunTree) {
                    if (sfLeaf != null || !ForestryTreeFeller.matchesLogLeafMaterial(primaryLogType, b.getType())) {
                        return false;
                    }
                    return !(b.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent());
                } else {
                    if (sfLeaf != null) {
                        return classifiedSfId.equals(sfLeaf.getId());
                    }
                    boolean persistent = b.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent();
                    return persistent && allowedSfLeafMats.contains(b.getType());
                }
            };
            ForestryTreeFeller.BlockCoordPredicate isSoil = (x, y, z) -> {
                if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                    return false;
                }
                return isTreeSoil(world.getBlockAt(x, y, z).getType());
            };
            ForestryTreeFeller.BlockCoordPredicate isMangroveRootPred = (primaryLogType == Material.MANGROVE_LOG)
                    ? (x, y, z) -> y >= worldMinY && y <= worldMaxY && world.isChunkLoaded(x >> 4, z >> 4)
                    && world.getBlockAt(x, y, z).getType() == Material.MANGROVE_ROOTS
                    : null;

            Set<ForestryTreeFeller.GridPos> bridged = ForestryTreeFeller.collectBridgedBranchLogs(
                    initialLogPositions,
                    minAllowedY,
                    maxY,
                    maxTotalLogs,
                    isTargetLog,
                    isBridgeLeaf,
                    isSoil,
                    isMangroveRootPred
            );
            if (bridged.size() > initialLogPositions.size()) {
                List<Block> expandedBlocks = new ArrayList<>(bridged.size());
                for (ForestryTreeFeller.GridPos pos : bridged) {
                    expandedBlocks.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
                }
                if (com.kubryan.sfutilitybridge.chop.TreeChopManager.hasAdjacentTreeTap(expandedBlocks)) {
                    return false;
                }
                felledPositions = bridged;
            }
        }

        List<Block> logs = new ArrayList<>(felledPositions.size());
        for (ForestryTreeFeller.GridPos pos : felledPositions) {
            logs.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
        }
        List<Block> mangroveRoots = new ArrayList<>(mangroveRootPositions.size());
        for (ForestryTreeFeller.GridPos pos : mangroveRootPositions) {
            mangroveRoots.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
        }

        // Pass 2：樹冠連通 BFS 清葉（距離 6~7 格、上限 2560 片）
        // - 保護緊貼鄰樹活原木（距離 1 格）的葉片並阻斷向鄰樹穿透；
        // - 清理同樹種樹葉，並對已失去任何活原木支撐（半徑 4 格無他樹原木）的異種自然葉與孤兒黏液果樹葉一併收尾；
        // - 嚴格保留非黏液玩家手擺 persistent=true 裝飾葉。
        Set<ForestryTreeFeller.GridPos> finalFelledPositions = felledPositions;
        ForestryTreeFeller.BlockCoordPredicate isAnyLoadedLeaf = (x, y, z) -> {
            if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return false;
            }
            return Tag.LEAVES.isTagged(world.getBlockAt(x, y, z).getType());
        };
        ForestryTreeFeller.BlockCoordPredicate hasAdjacentOtherLog = (x, y, z) ->
                ForestryTreeFeller.hasAdjacentUnfelledLog(x, y, z, finalFelledPositions, isAnyLoadedLog);

        ForestryTreeFeller.BlockCoordPredicate isClearableLeaf = (x, y, z) -> {
            if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return false;
            }
            Block nb = world.getBlockAt(x, y, z);
            if (!Tag.LEAVES.isTagged(nb.getType()) || !canAffectLocation(rec, nb.getLocation(), LandFlag.DESTROY)) {
                return false;
            }
            SlimefunItem sfLeaf = slimefunEnabled ? BlockStorage.check(nb) : null;
            boolean persistent = nb.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent();
            if (!isSlimefunTree) {
                if (sfLeaf == null && !persistent && ForestryTreeFeller.matchesLogLeafMaterial(primaryLogType, nb.getType())) {
                    return true;
                }
            } else {
                if (sfLeaf != null && classifiedSfId.equals(sfLeaf.getId())) {
                    return true;
                }
                if (sfLeaf == null && persistent && allowedSfLeafMats.contains(nb.getType())) {
                    return true;
                }
            }
            // 跨樹種孤兒葉收尾：僅清理已完全無活原木支撐的自然原版葉或可凋零黏液果樹葉
            if (sfLeaf != null) {
                ItemStack sfItemStack = sfLeaf.getItem();
                boolean isSaplingMat = sfItemStack != null && Tag.SAPLINGS.isTagged(sfItemStack.getType());
                return isDecayableSlimefunLeafIdSafe(sfLeaf.getId(), isSaplingMat)
                        && !ForestryTreeFeller.hasUnfelledLogWithinRadius(x, y, z, 4, finalFelledPositions, isAnyLoadedLog);
            }
            if (!persistent) {
                return !ForestryTreeFeller.hasUnfelledLogWithinRadius(x, y, z, 4, finalFelledPositions, isAnyLoadedLog);
            }
            return false;
        };

        ForestryTreeFeller.BlockCoordPredicate isRemainingNaturalVanillaLeaf = (x, y, z) -> {
            if (y < worldMinY || y > worldMaxY || !world.isChunkLoaded(x >> 4, z >> 4)) {
                return false;
            }
            Block nb = world.getBlockAt(x, y, z);
            if (!Tag.LEAVES.isTagged(nb.getType()) || !canAffectLocation(rec, nb.getLocation(), LandFlag.DESTROY)) {
                return false;
            }
            if (slimefunEnabled && BlockStorage.check(nb) != null) {
                return false;
            }
            return !(nb.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent());
        };

        ForestryTreeFeller.CollectedCanopy canopy = ForestryTreeFeller.collectCanopyLeaves(
                felledPositions,
                worldMinY,
                worldMaxY,
                ForestryTreeFeller.MAX_LEAF_BFS_DEPTH,
                ForestryTreeFeller.MAX_LEAVES_PER_FELL,
                isAnyLoadedLeaf,
                isClearableLeaf,
                isRemainingNaturalVanillaLeaf,
                hasAdjacentOtherLog
        );

        Set<ForestryTreeFeller.GridPos> felledLeafPositions = canopy.leaves();
        List<Block> leaves = new ArrayList<>(felledLeafPositions.size());
        for (ForestryTreeFeller.GridPos pos : felledLeafPositions) {
            leaves.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
        }

        // 建立本次全清空集合（原木＋紅樹根＋樹葉），供附屬方塊判定與邊界物理更新使用
        Set<ForestryTreeFeller.GridPos> allClearedTreePos = new HashSet<>(
                felledPositions.size() + mangroveRootPositions.size() + felledLeafPositions.size()
        );
        allClearedTreePos.addAll(felledPositions);
        allClearedTreePos.addAll(mangroveRootPositions);
        allClearedTreePos.addAll(felledLeafPositions);

        // Pass 3：收集附著於本次樹木的黏液果實頭顱（正下方＋四側面）與附屬方塊（藤蔓／紅樹胎生苗／苔蘚地毯／可可豆／蒼白垂藤）
        // 嚴格保護 BEE_NEST / BEEHIVE 不破壞！
        Map<Block, SlimefunItem> fruitsToHarvest = new java.util.LinkedHashMap<>();
        Set<Block> attachmentsToClear = new java.util.LinkedHashSet<>();

        for (Block log : logs) {
            collectAdjacentHarvestableFruits(rec, log, slimefunEnabled, fruitsToHarvest);
            collectAttachmentsAroundWood(rec, log, allClearedTreePos, attachmentsToClear);
        }
        for (Block root : mangroveRoots) {
            collectAttachmentsAroundWood(rec, root, allClearedTreePos, attachmentsToClear);
        }
        for (Block leaf : leaves) {
            collectAdjacentHarvestableFruits(rec, leaf, slimefunEnabled, fruitsToHarvest);
            collectAttachmentsAroundLeaf(rec, leaf, allClearedTreePos, attachmentsToClear);
        }

        // 記錄補種位置（空閒殘局清理不補種；紅樹只在主幹投影中心補種 1 株；其餘樹種支援 2×2 與高低差全部補種）
        List<Block> rootPositions = new ArrayList<>();
        if (!isFloatingCleanup) {
            if (primaryLogType == Material.MANGROVE_LOG) {
                Set<ForestryTreeFeller.GridPos> woodAndRoots = new HashSet<>(felledPositions.size() + mangroveRootPositions.size());
                woodAndRoots.addAll(felledPositions);
                woodAndRoots.addAll(mangroveRootPositions);
                List<ForestryTreeFeller.GridPos> groundedSpots = new ArrayList<>();
                for (ForestryTreeFeller.GridPos p : woodAndRoots) {
                    ForestryTreeFeller.GridPos below = new ForestryTreeFeller.GridPos(p.x(), p.y() - 1, p.z());
                    if (!woodAndRoots.contains(below)
                            && below.y() >= worldMinY
                            && isTreeSoil(world.getBlockAt(below.x(), below.y(), below.z()).getType())) {
                        groundedSpots.add(p);
                    }
                }
                ForestryTreeFeller.GridPos chosen = ForestryTreeFeller.pickMangroveReplantSpot(felledPositions, groundedSpots);
                if (chosen != null) {
                    rootPositions.add(world.getBlockAt(chosen.x(), chosen.y(), chosen.z()));
                }
            } else {
                for (Block log : logs) {
                    ForestryTreeFeller.GridPos belowPos = new ForestryTreeFeller.GridPos(log.getX(), log.getY() - 1, log.getZ());
                    if (!felledPositions.contains(belowPos) && isTreeSoil(log.getRelative(BlockFace.DOWN).getType())) {
                        rootPositions.add(log);
                    }
                }
            }
        }

        // 識別位於清冠邊界的方塊（清完前保留最後以 applyPhysics=true 移除，即時觸發外圍殘葉 distance 重算）
        Set<Block> boundaryPhysicsBlocks = new HashSet<>();
        for (Block b : logs) {
            if (hasSurvivingNeighborLeafOrVine(b, allClearedTreePos, attachmentsToClear)) {
                boundaryPhysicsBlocks.add(b);
            }
        }
        for (Block b : leaves) {
            if (hasSurvivingNeighborLeafOrVine(b, allClearedTreePos, attachmentsToClear)) {
                boundaryPhysicsBlocks.add(b);
            }
        }

        // 1. 先收穫黏液果實頭顱進輸出箱（清除 BlockStorage 防浮空）
        for (Map.Entry<Block, SlimefunItem> entry : fruitsToHarvest.entrySet()) {
            Block fruitBlock = entry.getKey();
            SlimefunItem sfFruit = entry.getValue();
            if (FastLeafDecayManager.isHangingSlimefunFruitMaterial(fruitBlock.getType())) {
                BlockStorage.clearBlockInfo(fruitBlock);
                fruitBlock.setType(Material.AIR, false);
                ItemStack fruitDrop = sfFruit.getItem().clone();
                fruitDrop.setAmount(1);
                storeOutputWithFilter(rec, center, fruitDrop);
            }
        }

        // 2. 清理附屬方塊（藤蔓／苔蘚地毯／懸掛紅樹胎生苗／可可豆／蒼白垂藤）並輸出至箱子（走銷毀過濾）
        Map<Material, Integer> attachmentDrops = new EnumMap<>(Material.class);
        for (Block att : attachmentsToClear) {
            Material mat = att.getType();
            if (mat.isAir() || mat == Material.BEE_NEST || mat == Material.BEEHIVE) {
                continue;
            }
            if (mat == Material.MANGROVE_PROPAGULE) {
                if (att.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge()) {
                    attachmentDrops.merge(Material.MANGROVE_PROPAGULE, 1, Integer::sum);
                }
            } else if (mat == Material.COCOA) {
                int cocoaCount = (att.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge()) ? 3 : 1;
                attachmentDrops.merge(Material.COCOA_BEANS, cocoaCount, Integer::sum);
            } else if (mat == Material.VINE || mat == Material.MOSS_CARPET || isPaleHangingMoss(mat)) {
                attachmentDrops.merge(mat, 1, Integer::sum);
            }
            att.setType(Material.AIR, false);
        }
        for (Map.Entry<Material, Integer> drop : attachmentDrops.entrySet()) {
            storeBatchedMaterialOutput(rec, center, drop.getKey(), drop.getValue());
        }

        // 3. 清除原木與地上紅樹根（依實際材質分組輸出，支援浮空混木清理）
        Map<Material, Integer> woodDrops = new EnumMap<>(Material.class);
        for (Block log : logs) {
            Material mat = log.getType();
            if (!mat.isAir()) {
                woodDrops.merge(mat, 1, Integer::sum);
            }
            if (!boundaryPhysicsBlocks.contains(log)) {
                log.setType(Material.AIR, false);
            }
        }
        for (Block root : mangroveRoots) {
            if (root.getType() == Material.MANGROVE_ROOTS) {
                woodDrops.merge(Material.MANGROVE_ROOTS, 1, Integer::sum);
            }
            root.setType(Material.AIR, false);
        }
        for (Map.Entry<Material, Integer> drop : woodDrops.entrySet()) {
            storeBatchedMaterialOutput(rec, center, drop.getKey(), drop.getValue());
        }

        // 4. 清除樹葉並計算樹苗／蘋果／木棒／黏液樹苗掉落（支援跨樹種孤兒葉各自正確掉落）
        Material vanillaSaplingMat = logToSapling(primaryLogType);
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double saplingChance = Math.min(0.20, 0.05 + 0.025 * fortune);
        double sfSaplingChance = Math.min(0.12, 0.04 + 0.015 * fortune);
        double appleChance = Math.min(0.06, 0.008 + 0.008 * fortune);
        Map<Material, Integer> vanillaSaplingDrops = new EnumMap<>(Material.class);
        Map<String, SlimefunItem> sfSaplingTemplates = new HashMap<>();
        Map<String, Integer> sfSaplingCounts = new HashMap<>();
        int apples = 0;
        int sticks = 0;

        for (Block leaf : leaves) {
            Material leafMat = leaf.getType();
            SlimefunItem sfLeaf = slimefunEnabled ? BlockStorage.check(leaf) : null;
            if (sfLeaf != null) {
                BlockStorage.clearBlockInfo(leaf);
                String sfId = sfLeaf.getId();
                ItemStack sfItemStack = sfLeaf.getItem();
                boolean isSaplingMat = sfItemStack != null && Tag.SAPLINGS.isTagged(sfItemStack.getType());
                SlimefunItem dropTemplate = (sfTreeSapling != null && sfId.equals(sfTreeSapling.getId()))
                        ? sfTreeSapling
                        : (isSaplingTaggedSlimefunLeafIdSafe(sfId, isSaplingMat) ? sfLeaf : null);
                if (dropTemplate != null) {
                    int soFar = sfSaplingCounts.getOrDefault(dropTemplate.getId(), 0);
                    if (soFar < 4 && rng.nextDouble() < sfSaplingChance) {
                        sfSaplingTemplates.putIfAbsent(dropTemplate.getId(), dropTemplate);
                        sfSaplingCounts.put(dropTemplate.getId(), soFar + 1);
                    }
                }
            } else if (!isSlimefunTree || !allowedSfLeafMats.contains(leafMat)) {
                Material saplingForLeaf = leafToSapling(leafMat);
                if (saplingForLeaf == null) {
                    saplingForLeaf = vanillaSaplingMat;
                }
                if (saplingForLeaf != null && rng.nextDouble() < saplingChance) {
                    vanillaSaplingDrops.merge(saplingForLeaf, 1, Integer::sum);
                }
                if ((leafMat == Material.OAK_LEAVES || leafMat == Material.DARK_OAK_LEAVES) && rng.nextDouble() < appleChance) {
                    apples++;
                }
                if (rng.nextDouble() < 0.02) {
                    sticks++;
                }
            }
            if (!boundaryPhysicsBlocks.contains(leaf)) {
                leaf.setType(Material.AIR, false);
            }
        }

        // 5. 最後以 applyPhysics=true 移除清冠邊界方塊，觸發外圍殘餘自然葉即時重算距離
        for (Block boundary : boundaryPhysicsBlocks) {
            if (!boundary.getType().isAir()) {
                boundary.setType(Material.AIR, true);
            }
        }

        // 6. 將超出清葉深度或上限的極外圍剩餘原版自然葉交給 FastLeafDecayManager 保險收尾
        if (!canopy.outerRemainingNaturalLeaves().isEmpty() && plugin.getFastLeafDecayManager() != null) {
            List<Block> outerBlocks = new ArrayList<>(canopy.outerRemainingNaturalLeaves().size());
            for (ForestryTreeFeller.GridPos pos : canopy.outerRemainingNaturalLeaves()) {
                outerBlocks.add(world.getBlockAt(pos.x(), pos.y(), pos.z()));
            }
            plugin.getFastLeafDecayManager().enqueueLeaves(world, outerBlocks);
        }

        // 7. 在樹根位置自動補種對應樹苗並輸出額外掉落
        if (!isFloatingCleanup) {
            if (sfTreeSapling != null) {
                ItemStack template = sfTreeSapling.getItem();
                Material plantMat = (template != null && Tag.SAPLINGS.isTagged(template.getType()))
                        ? template.getType()
                        : (vanillaSaplingMat != null ? vanillaSaplingMat : Material.OAK_SAPLING);
                for (Block rootPos : rootPositions) {
                    if (rootPos.getType().isAir() && isTreeSoil(rootPos.getRelative(BlockFace.DOWN).getType())) {
                        rootPos.setType(plantMat, false);
                        BlockStorage.store(rootPos, sfTreeSapling.getId());
                    }
                }
            } else if (vanillaSaplingMat != null) {
                for (Block rootPos : rootPositions) {
                    if (rootPos.getType().isAir() && isTreeSoil(rootPos.getRelative(BlockFace.DOWN).getType())) {
                        if (slimefunEnabled && BlockStorage.check(rootPos) != null) {
                            BlockStorage.clearBlockInfo(rootPos);
                        }
                        rootPos.setType(vanillaSaplingMat, false);
                    }
                }
            }
        }

        for (Map.Entry<String, Integer> entry : sfSaplingCounts.entrySet()) {
            SlimefunItem tpl = sfSaplingTemplates.get(entry.getKey());
            if (tpl != null && tpl.getItem() != null && entry.getValue() > 0) {
                ItemStack sfDrop = tpl.getItem().clone();
                sfDrop.setAmount(Math.min(64, entry.getValue()));
                storeOutputWithFilter(rec, center, sfDrop);
            }
        }
        for (Map.Entry<Material, Integer> entry : vanillaSaplingDrops.entrySet()) {
            storeBatchedMaterialOutput(rec, center, entry.getKey(), entry.getValue());
        }
        if (apples > 0) {
            storeBatchedMaterialOutput(rec, center, Material.APPLE, apples);
        }
        if (sticks > 0) {
            storeBatchedMaterialOutput(rec, center, Material.STICK, sticks);
        }

        world.spawnParticle(Particle.HAPPY_VILLAGER, anchorBlock.getLocation().add(0.5, 1.0, 0.5), 10, 0.5, 0.5, 0.5, 0);
        dirty = true;
        return true;
    }

    /**
     * 圍欄模式內建低耗空閒殘局巡檢清掃：
     * 每次空閒僅分片掃描 {@value #IDLE_SCAN_COLUMNS_PER_TICK} 根格柱（{@code cy+2 .. cy+maxTreeHeight}），
     * 嚴格套用建築安全防線與手擺裝飾葉保護，逐步清除既有浮空殘木、孤立自然葉／黏液果樹葉、無支撐浮空果實頭顱與懸空藤蔓。
     */
    private void runFencedIdleCanopyCleanup(
            AgroMachineRecord rec,
            Block center,
            FenceLoopScanner.ScanResult pen,
            int fortune
    ) {
        if (pen == null || !pen.valid() || pen.interiorTiles().isEmpty()) {
            return;
        }
        World world = center.getWorld();
        int worldMinY = world.getMinHeight();
        int worldMaxY = world.getMaxHeight() - 1;
        int minScanY = Math.max(worldMinY, center.getY() + 2);
        int maxScanY = Math.min(worldMaxY, center.getY() + maxTreeHeight);
        if (minScanY > maxScanY) {
            return;
        }

        List<FenceLoopScanner.TileCoord> tiles = new ArrayList<>(pen.interiorTiles());
        int totalTiles = tiles.size();
        String key = rec.getBlockKey();
        int startIdx = Math.floorMod(foresterIdleCursor.getOrDefault(key, 0), totalTiles);
        int scanCount = Math.min(IDLE_SCAN_COLUMNS_PER_TICK, totalTiles);
        boolean slimefunEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        ForestryTreeFeller.BlockCoordPredicate isAnyLoadedLog = (x, y, z) ->
                y >= worldMinY && y <= worldMaxY && world.isChunkLoaded(x >> 4, z >> 4)
                        && Tag.LOGS.isTagged(world.getBlockAt(x, y, z).getType());

        int orphanCleared = 0;
        int radiusChecks = 0;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double saplingChance = Math.min(0.20, 0.05 + 0.025 * fortune);
        double sfSaplingChance = Math.min(0.12, 0.04 + 0.015 * fortune);
        double appleChance = Math.min(0.06, 0.008 + 0.008 * fortune);
        Map<Material, Integer> idleDrops = new EnumMap<>(Material.class);
        Map<String, SlimefunItem> idleSfTemplates = new HashMap<>();
        Map<String, Integer> idleSfCounts = new HashMap<>();

        int processedCols = 0;
        for (int i = 0; i < scanCount; i++) {
            processedCols++;
            FenceLoopScanner.TileCoord tile = tiles.get((startIdx + i) % totalTiles);
            if (!world.isChunkLoaded(tile.x() >> 4, tile.z() >> 4)) {
                continue;
            }

            for (int y = minScanY; y <= maxScanY; y++) {
                Block b = world.getBlockAt(tile.x(), y, tile.z());
                Material mat = b.getType();
                if (mat.isAir()) {
                    continue;
                }

                // 1. 偵測純淨樹冠環境中的孤立浮空殘木（不接觸地面、土壤、任何建築方塊、蜂窩、樹液龍頭或機器）
                if ((Tag.LOGS.isTagged(mat) || mat == Material.MANGROVE_ROOTS)
                        && (!slimefunEnabled || BlockStorage.check(b) == null)
                        && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)) {
                    Set<ForestryTreeFeller.GridPos> floatingCluster = ForestryTreeFeller.collectIsolatedFloatingLogCluster(
                            new ForestryTreeFeller.GridPos(b.getX(), b.getY(), b.getZ()),
                            worldMinY,
                            worldMaxY,
                            ForestryTreeFeller.MAX_FLOATING_CLUSTER_LOGS,
                            (x, cy, cz) -> {
                                if (cy < worldMinY || cy > worldMaxY || !world.isChunkLoaded(x >> 4, cz >> 4)) {
                                    return false;
                                }
                                Block cb = world.getBlockAt(x, cy, cz);
                                Material cm = cb.getType();
                                return (Tag.LOGS.isTagged(cm) || cm == Material.MANGROVE_ROOTS)
                                        && (!slimefunEnabled || BlockStorage.check(cb) == null)
                                        && canAffectLocation(rec, cb.getLocation(), LandFlag.DESTROY);
                            },
                            (x, cy, cz) -> cy >= worldMinY && cy <= worldMaxY && world.isChunkLoaded(x >> 4, cz >> 4)
                                    && isTreeSoil(world.getBlockAt(x, cy, cz).getType()),
                            (x, cy, cz) -> isPureCanopyEnvironmentBlock(world, x, cy, cz, slimefunEnabled)
                    );
                    if (floatingCluster != null && !floatingCluster.isEmpty()) {
                        Set<ForestryTreeFeller.GridPos> clusterLogs = new java.util.LinkedHashSet<>();
                        Set<ForestryTreeFeller.GridPos> clusterRoots = new java.util.LinkedHashSet<>();
                        Material chosenLogMat = null;
                        for (ForestryTreeFeller.GridPos p : floatingCluster) {
                            Material pm = world.getBlockAt(p.x(), p.y(), p.z()).getType();
                            if (pm == Material.MANGROVE_ROOTS) {
                                clusterRoots.add(p);
                            } else {
                                clusterLogs.add(p);
                                if (chosenLogMat == null) {
                                    chosenLogMat = pm;
                                }
                            }
                        }
                        if (!clusterLogs.isEmpty() && chosenLogMat != null) {
                            if (executeTreeFell(rec, center, b, chosenLogMat, clusterLogs, clusterRoots, fortune, true)) {
                                foresterIdleCursor.put(key, (startIdx + processedCols) % totalTiles);
                                return;
                            }
                        } else if (!clusterRoots.isEmpty()) {
                            for (ForestryTreeFeller.GridPos p : clusterRoots) {
                                Block rb = world.getBlockAt(p.x(), p.y(), p.z());
                                if (rb.getType() == Material.MANGROVE_ROOTS) {
                                    rb.setType(Material.AIR, false);
                                    idleDrops.merge(Material.MANGROVE_ROOTS, 1, Integer::sum);
                                    orphanCleared++;
                                }
                            }
                        }
                    }
                    continue;
                }

                if (orphanCleared >= IDLE_MAX_ORPHAN_BLOCKS_PER_TICK) {
                    break;
                }

                // 2. 清理浮空無支撐黏液果實頭顱（直接收進輸出箱，絕不誤碰機器頭顱）
                if (slimefunEnabled
                        && FastLeafDecayManager.isHangingSlimefunFruitMaterial(mat)
                        && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)) {
                    SlimefunItem sfFruit = BlockStorage.check(b);
                    if (FastLeafDecayManager.isHarvestableSlimefunFruit(b, sfFruit) && isFloatingFruitUnsupported(b)) {
                        BlockStorage.clearBlockInfo(b);
                        b.setType(Material.AIR, false);
                        ItemStack drop = sfFruit.getItem().clone();
                        drop.setAmount(1);
                        storeOutputWithFilter(rec, center, drop);
                        orphanCleared++;
                        dirty = true;
                    }
                    continue;
                }

                // 3. 清理孤立自然原版葉或孤立黏液果樹葉（絕不碰非黏液 persistent=true 手擺裝飾葉）
                if (Tag.LEAVES.isTagged(mat) && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)) {
                    SlimefunItem sfLeaf = slimefunEnabled ? BlockStorage.check(b) : null;
                    if (sfLeaf != null) {
                        ItemStack sfItemStack = sfLeaf.getItem();
                        boolean isSaplingMat = sfItemStack != null && Tag.SAPLINGS.isTagged(sfItemStack.getType());
                        if (!isDecayableSlimefunLeafIdSafe(sfLeaf.getId(), isSaplingMat)) {
                            continue;
                        }
                        if (radiusChecks >= IDLE_MAX_LOG_RADIUS_CHECKS_PER_TICK) {
                            continue;
                        }
                        radiusChecks++;
                        if (ForestryTreeFeller.hasUnfelledLogWithinRadius(b.getX(), b.getY(), b.getZ(), 5, Set.of(), isAnyLoadedLog)) {
                            continue;
                        }
                        harvestAdjacentFruitsNow(rec, center, b, true);
                        BlockStorage.clearBlockInfo(b);
                        b.setType(Material.AIR, false);
                        if (isSaplingTaggedSlimefunLeafIdSafe(sfLeaf.getId(), isSaplingMat)) {
                            int soFar = idleSfCounts.getOrDefault(sfLeaf.getId(), 0);
                            if (soFar < 4 && rng.nextDouble() < sfSaplingChance) {
                                idleSfTemplates.putIfAbsent(sfLeaf.getId(), sfLeaf);
                                idleSfCounts.put(sfLeaf.getId(), soFar + 1);
                            }
                        }
                        orphanCleared++;
                        dirty = true;
                    } else if (b.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && !ld.isPersistent()) {
                        boolean unsupported = (ld.getDistance() >= 7);
                        if (!unsupported) {
                            if (radiusChecks >= IDLE_MAX_LOG_RADIUS_CHECKS_PER_TICK) {
                                continue;
                            }
                            radiusChecks++;
                            unsupported = !ForestryTreeFeller.hasUnfelledLogWithinRadius(b.getX(), b.getY(), b.getZ(), 5, Set.of(), isAnyLoadedLog);
                        }
                        if (!unsupported) {
                            continue;
                        }
                        if (slimefunEnabled) {
                            harvestAdjacentFruitsNow(rec, center, b, true);
                        }
                        boolean triggerPhysics = hasSurvivingNeighborLeafOrVine(b, Set.of(), Set.of());
                        b.setType(Material.AIR, triggerPhysics);
                        Material sap = leafToSapling(mat);
                        if (sap != null && rng.nextDouble() < saplingChance) {
                            idleDrops.merge(sap, 1, Integer::sum);
                        }
                        if ((mat == Material.OAK_LEAVES || mat == Material.DARK_OAK_LEAVES) && rng.nextDouble() < appleChance) {
                            idleDrops.merge(Material.APPLE, 1, Integer::sum);
                        }
                        if (rng.nextDouble() < 0.02) {
                            idleDrops.merge(Material.STICK, 1, Integer::sum);
                        }
                        orphanCleared++;
                        dirty = true;
                    }
                    continue;
                }

                // 4. 清理無原木／無樹葉／無牆面支撐的懸空藤蔓與蒼白垂藤
                if ((mat == Material.VINE || isPaleHangingMoss(mat))
                        && canAffectLocation(rec, b.getLocation(), LandFlag.DESTROY)
                        && isOrphanHangingVine(b)) {
                    Block cur = b;
                    while (orphanCleared < IDLE_MAX_ORPHAN_BLOCKS_PER_TICK
                            && cur.getY() >= worldMinY
                            && cur.getType() == mat
                            && canAffectLocation(rec, cur.getLocation(), LandFlag.DESTROY)
                            && (mat != Material.VINE || !isVineClingingToSurvivingBlock(cur, Set.of()))) {
                        cur.setType(Material.AIR, false);
                        idleDrops.merge(mat, 1, Integer::sum);
                        orphanCleared++;
                        dirty = true;
                        cur = cur.getRelative(BlockFace.DOWN);
                    }
                }
            }

            if (orphanCleared >= IDLE_MAX_ORPHAN_BLOCKS_PER_TICK) {
                break;
            }
        }

        foresterIdleCursor.put(key, (startIdx + processedCols) % totalTiles);

        for (Map.Entry<Material, Integer> entry : idleDrops.entrySet()) {
            storeBatchedMaterialOutput(rec, center, entry.getKey(), entry.getValue());
        }
        for (Map.Entry<String, Integer> entry : idleSfCounts.entrySet()) {
            SlimefunItem tpl = idleSfTemplates.get(entry.getKey());
            if (tpl != null && tpl.getItem() != null && entry.getValue() > 0) {
                ItemStack sfDrop = tpl.getItem().clone();
                sfDrop.setAmount(Math.min(64, entry.getValue()));
                storeOutputWithFilter(rec, center, sfDrop);
            }
        }
    }

    private void collectAdjacentHarvestableFruits(
            AgroMachineRecord rec,
            Block sourceBlock,
            boolean slimefunEnabled,
            Map<Block, SlimefunItem> out
    ) {
        if (!slimefunEnabled) {
            return;
        }
        for (BlockFace face : FRUIT_CHECK_FACES) {
            Block nb = sourceBlock.getRelative(face);
            if (out.containsKey(nb)) {
                continue;
            }
            if (FastLeafDecayManager.isHangingSlimefunFruitMaterial(nb.getType())
                    && canAffectLocation(rec, nb.getLocation(), LandFlag.DESTROY)) {
                SlimefunItem sfFruit = BlockStorage.check(nb);
                if (FastLeafDecayManager.isHarvestableSlimefunFruit(nb, sfFruit)) {
                    out.put(nb, sfFruit);
                }
            }
        }
    }

    private void harvestAdjacentFruitsNow(AgroMachineRecord rec, Block center, Block sourceBlock, boolean slimefunEnabled) {
        Map<Block, SlimefunItem> found = new java.util.LinkedHashMap<>();
        collectAdjacentHarvestableFruits(rec, sourceBlock, slimefunEnabled, found);
        for (Map.Entry<Block, SlimefunItem> entry : found.entrySet()) {
            Block fruitBlock = entry.getKey();
            SlimefunItem sfFruit = entry.getValue();
            if (FastLeafDecayManager.isHangingSlimefunFruitMaterial(fruitBlock.getType())) {
                BlockStorage.clearBlockInfo(fruitBlock);
                fruitBlock.setType(Material.AIR, false);
                ItemStack drop = sfFruit.getItem().clone();
                drop.setAmount(1);
                storeOutputWithFilter(rec, center, drop);
            }
        }
    }

    private void collectAttachmentsAroundWood(
            AgroMachineRecord rec,
            Block woodBlock,
            Set<ForestryTreeFeller.GridPos> clearedTreePos,
            Set<Block> attachmentsOut
    ) {
        // 紅樹根／原木正上方的苔蘚地毯
        Block up = woodBlock.getRelative(BlockFace.UP);
        if (up.getType() == Material.MOSS_CARPET && canAffectLocation(rec, up.getLocation(), LandFlag.DESTROY)) {
            attachmentsOut.add(up);
        }
        // 附著於原木側面的可可豆與藤蔓
        for (BlockFace face : HORIZONTAL_FACES) {
            Block side = woodBlock.getRelative(face);
            Material sm = side.getType();
            if (sm == Material.COCOA && canAffectLocation(rec, side.getLocation(), LandFlag.DESTROY)) {
                attachmentsOut.add(side);
            } else if ((sm == Material.VINE || isPaleHangingMoss(sm))
                    && canAffectLocation(rec, side.getLocation(), LandFlag.DESTROY)) {
                collectHangingVineChain(rec, side, clearedTreePos, attachmentsOut);
            }
        }
        // 懸掛於原木正下方的藤蔓或蒼白垂藤
        Block down = woodBlock.getRelative(BlockFace.DOWN);
        Material dm = down.getType();
        if ((dm == Material.VINE || isPaleHangingMoss(dm))
                && canAffectLocation(rec, down.getLocation(), LandFlag.DESTROY)) {
            collectHangingVineChain(rec, down, clearedTreePos, attachmentsOut);
        }
    }

    private void collectAttachmentsAroundLeaf(
            AgroMachineRecord rec,
            Block leafBlock,
            Set<ForestryTreeFeller.GridPos> clearedTreePos,
            Set<Block> attachmentsOut
    ) {
        Block down = leafBlock.getRelative(BlockFace.DOWN);
        Material dm = down.getType();
        if (isHangingPropagule(down) && canAffectLocation(rec, down.getLocation(), LandFlag.DESTROY)) {
            attachmentsOut.add(down);
        } else if ((dm == Material.VINE || isPaleHangingMoss(dm))
                && canAffectLocation(rec, down.getLocation(), LandFlag.DESTROY)) {
            collectHangingVineChain(rec, down, clearedTreePos, attachmentsOut);
        }
        for (BlockFace face : HORIZONTAL_FACES) {
            Block side = leafBlock.getRelative(face);
            Material sm = side.getType();
            if ((sm == Material.VINE || isPaleHangingMoss(sm))
                    && canAffectLocation(rec, side.getLocation(), LandFlag.DESTROY)) {
                collectHangingVineChain(rec, side, clearedTreePos, attachmentsOut);
            }
        }
    }

    private void collectHangingVineChain(
            AgroMachineRecord rec,
            Block start,
            Set<ForestryTreeFeller.GridPos> clearedTreePos,
            Set<Block> attachmentsOut
    ) {
        Material mat = start.getType();
        int minY = start.getWorld().getMinHeight();
        Block cur = start;
        int steps = 0;
        while (steps++ < maxTreeHeight
                && cur.getY() >= minY
                && cur.getType() == mat
                && canAffectLocation(rec, cur.getLocation(), LandFlag.DESTROY)) {
            if (mat == Material.VINE && isVineClingingToSurvivingBlock(cur, clearedTreePos)) {
                break;
            }
            if (!attachmentsOut.add(cur)) {
                break;
            }
            cur = cur.getRelative(BlockFace.DOWN);
        }
    }

    private static boolean isVineClingingToSurvivingBlock(Block vineBlock, Set<ForestryTreeFeller.GridPos> clearedTreePos) {
        for (BlockFace face : HORIZONTAL_FACES) {
            Block nb = vineBlock.getRelative(face);
            ForestryTreeFeller.GridPos pos = new ForestryTreeFeller.GridPos(nb.getX(), nb.getY(), nb.getZ());
            if (clearedTreePos.contains(pos)) {
                continue;
            }
            Material m = nb.getType();
            if (m.isSolid() || Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOrphanHangingVine(Block vineBlock) {
        Material mat = vineBlock.getType();
        if (mat == Material.VINE && isVineClingingToSurvivingBlock(vineBlock, Set.of())) {
            return false;
        }
        // 向上探查懸掛鍊頂端：若頂端完全沒有任何支撐方塊（直接為空氣），即屬殘留懸空藤蔓
        int maxY = vineBlock.getWorld().getMaxHeight() - 1;
        Block cur = vineBlock.getRelative(BlockFace.UP);
        int hops = 0;
        while (cur.getY() <= maxY && cur.getType() == mat && hops++ < 64) {
            if (mat == Material.VINE && isVineClingingToSurvivingBlock(cur, Set.of())) {
                return false;
            }
            cur = cur.getRelative(BlockFace.UP);
        }
        Material top = cur.getType();
        return top.isAir();
    }

    private static boolean isFloatingFruitUnsupported(Block fruitBlock) {
        for (BlockFace face : ALL_FACES) {
            Material m = fruitBlock.getRelative(face).getType();
            if (Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m) || m.isSolid()) {
                return false;
            }
        }
        return true;
    }

    private static boolean isPureCanopyEnvironmentBlock(World world, int x, int y, int z, boolean slimefunEnabled) {
        if (y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) {
            return false;
        }
        Block b = world.getBlockAt(x, y, z);
        Material m = b.getType();
        if (m.isAir() || m == Material.VINE || m == Material.MOSS_CARPET
                || m == Material.COCOA || isPaleHangingMoss(m) || isHangingPropagule(b)) {
            return true;
        }
        if (Tag.LEAVES.isTagged(m)) {
            if (slimefunEnabled && BlockStorage.check(b) != null) {
                return true;
            }
            return !(b.getBlockData() instanceof org.bukkit.block.data.type.Leaves ld && ld.isPersistent());
        }
        if (slimefunEnabled && FastLeafDecayManager.isHangingSlimefunFruitMaterial(m)) {
            SlimefunItem sf = BlockStorage.check(b);
            return FastLeafDecayManager.isHarvestableSlimefunFruit(b, sf);
        }
        return false;
    }

    private static boolean hasSurvivingNeighborLeafOrVine(
            Block b,
            Set<ForestryTreeFeller.GridPos> clearedTreePos,
            Set<Block> attachmentsToClear
    ) {
        for (BlockFace face : ALL_FACES) {
            Block nb = b.getRelative(face);
            if (attachmentsToClear.contains(nb)) {
                continue;
            }
            ForestryTreeFeller.GridPos pos = new ForestryTreeFeller.GridPos(nb.getX(), nb.getY(), nb.getZ());
            if (clearedTreePos.contains(pos)) {
                continue;
            }
            Material m = nb.getType();
            if (Tag.LEAVES.isTagged(m) || m == Material.VINE || isPaleHangingMoss(m)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHangingPropagule(Block block) {
        return block.getType() == Material.MANGROVE_PROPAGULE
                && block.getBlockData() instanceof org.bukkit.block.data.Hangable hangable
                && hangable.isHanging();
    }

    private static boolean isPaleHangingMoss(Material mat) {
        return mat != null && "PALE_HANGING_MOSS".equals(mat.name());
    }

    private void storeBatchedMaterialOutput(AgroMachineRecord rec, Block center, Material mat, int totalCount) {
        if (mat == null || mat.isAir() || totalCount <= 0) {
            return;
        }
        int remaining = totalCount;
        int maxStack = Math.max(1, mat.getMaxStackSize());
        while (remaining > 0) {
            int batch = Math.min(maxStack, remaining);
            storeOutputWithFilter(rec, center, new ItemStack(mat, batch));
            remaining -= batch;
        }
    }

    private static Material leafToSapling(Material leaf) {
        if (leaf == null) {
            return null;
        }
        return switch (leaf) {
            case OAK_LEAVES -> Material.OAK_SAPLING;
            case AZALEA_LEAVES -> Material.AZALEA;
            case FLOWERING_AZALEA_LEAVES -> Material.FLOWERING_AZALEA;
            case SPRUCE_LEAVES -> Material.SPRUCE_SAPLING;
            case BIRCH_LEAVES -> Material.BIRCH_SAPLING;
            case JUNGLE_LEAVES -> Material.JUNGLE_SAPLING;
            case ACACIA_LEAVES -> Material.ACACIA_SAPLING;
            case DARK_OAK_LEAVES -> Material.DARK_OAK_SAPLING;
            case CHERRY_LEAVES -> Material.CHERRY_SAPLING;
            case MANGROVE_LEAVES -> Material.MANGROVE_PROPAGULE;
            default -> "PALE_OAK_LEAVES".equals(leaf.name()) ? Material.matchMaterial("PALE_OAK_SAPLING") : null;
        };
    }

    private static boolean isSlimefunManagedBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        return BlockStorage.check(block) != null;
    }

    private static boolean isDecayableSlimefunLeafIdSafe(String sfId, boolean isSaplingMat) {
        if (isSaplingMat) return true;
        if (sfId == null || sfId.isBlank()) return false;
        String upper = sfId.toUpperCase(java.util.Locale.ROOT);
        return upper.endsWith("_SAPLING")
                || upper.endsWith("_LEAVES")
                || upper.endsWith("_LEAF")
                || upper.endsWith("_BUSH")
                || upper.endsWith("_TREE");
    }

    private static boolean isSaplingTaggedSlimefunLeafIdSafe(String sfId, boolean isSaplingMat) {
        if (isSaplingMat) return true;
        return sfId != null && sfId.toUpperCase(java.util.Locale.ROOT).endsWith("_SAPLING");
    }

    private void storeOutputWithFilter(AgroMachineRecord rec, Block center, ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return;
        }
        if (rec.getType() == AgroMachineType.TREE_FORESTER
                && rec.isDestroyFilterEnabled()
                && matchesDestroyFilter(item, rec.getInputSlots())) {
            // 命中過濾銷毀黑名單：直接安靜銷毀不佔用箱子與輸出槽
            return;
        }
        storeOutput(rec, center, item);
    }

    public static boolean matchesDestroyFilter(ItemStack candidate, ItemStack[] filterSlots) {
        if (candidate == null || candidate.getType().isAir() || filterSlots == null) {
            return false;
        }
        String candSfId = resolveSlimefunId(candidate);
        Material candMat = candidate.getType();
        for (ItemStack slot : filterSlots) {
            if (slot == null || slot.getType().isAir()) continue;
            String filterSfId = resolveSlimefunId(slot);
            if (AgroMachineRecord.matchesDestroyFilterKey(candSfId, candMat, filterSfId, slot.getType())) {
                return true;
            }
        }
        return false;
    }

    private static String resolveSlimefunId(ItemStack item) {
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null ? sf.getId() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---------- 4. 溫室灑水器 ----------

    public boolean hasAdjacentWater(Block center) {
        if (center.getBlockData() instanceof Waterlogged selfWl && selfWl.isWaterlogged()) {
            return true;
        }
        for (BlockFace face : ALL_FACES) {
            Block nb = center.getRelative(face);
            if (nb.getType() == Material.WATER) {
                return true;
            }
            if (nb.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged()) {
                return true;
            }
        }
        return false;
    }

    private void tickSprinkler(AgroMachineRecord rec, Block center) {
        if (!hasAdjacentWater(center)) {
            return;
        }
        // 只要連通水源就自動讓銅格柵本體含水，讓四周相鄰泥土／沙子可直接種甘蔗
        if (center.getBlockData() instanceof Waterlogged selfWl && !selfWl.isWaterlogged()) {
            selfWl.setWaterlogged(true);
            center.setBlockData(selfWl, true);
        }
        // 1. 耕地保濕隨時維持（避免耕地變乾）
        World world = center.getWorld();
        int r = defaultRadius;
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();

        boolean doGrowthThisTick = (tickCounter % sprinklerIntervalCycles == 0);
        long now = System.currentTimeMillis();
        if (doGrowthThisTick && cropBoostCooldowns.size() > 2000) {
            cropBoostCooldowns.entrySet().removeIf(e -> now - e.getValue() > sprinklerCropCooldownMs);
        }

        List<Block> growables = doGrowthThisTick ? new ArrayList<>() : List.of();
        for (int dy = -2; dy <= 1; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = cx + dx, bz = cz + dz;
                    if (!world.isChunkLoaded(bx >> 4, bz >> 4)) continue;
                    Block b = world.getBlockAt(bx, cy + dy, bz);
                    if (!canAffectLocation(rec, b.getLocation(), LandFlag.BUILD)) continue;
                    BlockData data = b.getBlockData();
                    // 1. 自動幫 9×9 耕地保濕
                    if (data instanceof Farmland farmland && farmland.getMoisture() < farmland.getMaximumMoisture()) {
                        farmland.setMoisture(farmland.getMaximumMoisture());
                        b.setBlockData(farmland, false);
                    }
                    if (!doGrowthThisTick) {
                        continue;
                    }
                    // 防多台灑水器重疊刷速度：同一格作物冷卻中直接跳過
                    if (sprinklerCropCooldownMs > 0L) {
                        String cropKey = AgroMachineRecord.makeBlockKey(world.getName(), b.getX(), b.getY(), b.getZ());
                        Long last = cropBoostCooldowns.get(cropKey);
                        if (last != null && now - last < sprinklerCropCooldownMs) {
                            continue;
                        }
                    }
                    // 2. 收集尚未成熟的作物、甘蔗與樹苗
                    if (data instanceof Ageable ageable && ageable.getAge() < ageable.getMaximumAge()
                            && (Tag.CROPS.isTagged(b.getType()) || b.getType() == Material.NETHER_WART || b.getType() == Material.SWEET_BERRY_BUSH)) {
                        growables.add(b);
                    } else if (Tag.SAPLINGS.isTagged(b.getType())) {
                        growables.add(b);
                    } else if (b.getType() == Material.SUGAR_CANE && canSugarCaneGrow(b)) {
                        growables.add(b);
                    }
                }
            }
        }

        if (!doGrowthThisTick) {
            return;
        }

        // 灑水水花視覺效果
        world.spawnParticle(Particle.SPLASH, center.getLocation().add(0.5, 1.05, 0.5), 10, 0.6, 0.1, 0.6, 0.05);

        if (growables.isEmpty()) {
            return;
        }

        boolean boosted = consumeOneInput(rec.getInputSlots(), Material.BONE_MEAL);
        if (boosted) {
            dirty = true;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int boostCount = boosted
                ? sprinklerBonemealCrops
                : (sprinklerBaseMinCrops >= sprinklerBaseMaxCrops
                        ? sprinklerBaseMinCrops
                        : rng.nextInt(sprinklerBaseMinCrops, sprinklerBaseMaxCrops + 1));

        for (int i = 0; i < boostCount && !growables.isEmpty(); i++) {
            Block target = growables.remove(rng.nextInt(growables.size()));
            boolean grew = false;
            if (Tag.SAPLINGS.isTagged(target.getType())) {
                target.applyBoneMeal(BlockFace.UP);
                world.spawnParticle(Particle.HAPPY_VILLAGER, target.getLocation().add(0.5, 0.5, 0.5), 3, 0.25, 0.25, 0.25, 0);
                grew = true;
            } else if (target.getType() == Material.SUGAR_CANE) {
                Block above = target.getRelative(BlockFace.UP);
                if (above.getType().isAir() && canSugarCaneGrow(target)) {
                    above.setType(Material.SUGAR_CANE, true);
                    world.spawnParticle(Particle.HAPPY_VILLAGER, above.getLocation().add(0.5, 0.5, 0.5), 3, 0.2, 0.2, 0.2, 0);
                    grew = true;
                }
            } else if (target.getBlockData() instanceof Ageable ageable && ageable.getAge() < ageable.getMaximumAge()) {
                ageable.setAge(Math.min(ageable.getMaximumAge(), ageable.getAge() + 1));
                target.setBlockData(ageable, true);
                world.spawnParticle(Particle.HAPPY_VILLAGER, target.getLocation().add(0.5, 0.5, 0.5), 2, 0.2, 0.2, 0.2, 0);
                grew = true;
            }
            if (grew && sprinklerCropCooldownMs > 0L) {
                cropBoostCooldowns.put(
                        AgroMachineRecord.makeBlockKey(world.getName(), target.getX(), target.getY(), target.getZ()),
                        now
                );
            }
        }
    }

    private static boolean canSugarCaneGrow(Block caneBlock) {
        if (!caneBlock.getRelative(BlockFace.UP).getType().isAir()) {
            return false;
        }
        int height = 1;
        Block below = caneBlock.getRelative(BlockFace.DOWN);
        while (below.getType() == Material.SUGAR_CANE && height < 3) {
            height++;
            below = below.getRelative(BlockFace.DOWN);
        }
        return height < 3;
    }

    // ---------- 5. 自動漁網 ----------

    public int countNearbyWater(Block center) {
        World world = center.getWorld();
        int cx = center.getX(), cy = center.getY(), cz = center.getZ();
        int countSame = 0;
        int countBelow = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (world.getBlockAt(cx + dx, cy, cz + dz).getType() == Material.WATER) countSame++;
                if (world.getBlockAt(cx + dx, cy - 1, cz + dz).getType() == Material.WATER) countBelow++;
            }
        }
        return Math.max(countSame, countBelow);
    }

    private void tickAutoFisher(AgroMachineRecord rec, Block center) {
        if (countNearbyWater(center) < 6) {
            return;
        }
        ItemStack rod = rec.getTool();
        int lure = (rod != null && rod.getType() == Material.FISHING_ROD) ? rod.getEnchantmentLevel(Enchantment.LURE) : 0;
        int luck = (rod != null && rod.getType() == Material.FISHING_ROD) ? rod.getEnchantmentLevel(Enchantment.LUCK_OF_THE_SEA) : 0;

        int cooldown = rec.getTickCooldown();
        if (cooldown > 0) {
            rec.setTickCooldown(cooldown - 1);
            return;
        }
        // 基礎 5 週期（10 秒），每級餌釣減少 1 週期（最低 2 週期 = 4 秒）
        rec.setTickCooldown(Math.max(2, 5 - lure));

        ItemStack catchItem = rollFishingCatch(luck);
        storeOutput(rec, center, catchItem);
        rec.addStoredExp(ThreadLocalRandom.current().nextInt(1, 7));
        center.getWorld().spawnParticle(Particle.FISHING, center.getLocation().add(0.5, 1.0, 0.5), 8, 0.35, 0.1, 0.35, 0.04);
        dirty = true;
    }

    private static ItemStack rollFishingCatch(int luckLevel) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double treasureChance = Math.min(0.30, 0.05 + 0.04 * luckLevel);
        double junkChance = Math.max(0.02, 0.10 - 0.02 * luckLevel);
        double r = rng.nextDouble();

        if (r < treasureChance) {
            int pick = rng.nextInt(6);
            return switch (pick) {
                case 0 -> new ItemStack(Material.NAME_TAG, 1);
                case 1 -> new ItemStack(Material.SADDLE, 1);
                case 2 -> new ItemStack(Material.NAUTILUS_SHELL, 1);
                case 3 -> createRandomEnchantedBook(rng);
                case 4 -> new ItemStack(Material.BOW, 1);
                default -> new ItemStack(Material.LILY_PAD, 1);
            };
        }
        if (r < treasureChance + junkChance) {
            Material[] junks = {Material.LEATHER, Material.STRING, Material.BONE, Material.INK_SAC, Material.STICK, Material.BOWL};
            return new ItemStack(junks[rng.nextInt(junks.length)], 1);
        }
        // 魚類（原版比例：鱈魚 60%、鮭魚 25%、河豚 13%、熱帶魚 2%）
        double f = rng.nextDouble();
        if (f < 0.60) return new ItemStack(Material.COD, 1);
        if (f < 0.85) return new ItemStack(Material.SALMON, 1);
        if (f < 0.98) return new ItemStack(Material.PUFFERFISH, 1);
        return new ItemStack(Material.TROPICAL_FISH, 1);
    }

    private static ItemStack createRandomEnchantedBook(ThreadLocalRandom rng) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, 1);
        if (book.getItemMeta() instanceof EnchantmentStorageMeta meta) {
            Enchantment ench = FISHER_BOOK_ENCHANTS[rng.nextInt(FISHER_BOOK_ENCHANTS.length)];
            int lvl = rng.nextInt(1, Math.max(2, ench.getMaxLevel() + 1));
            meta.addStoredEnchant(ench, lvl, false);
            book.setItemMeta(meta);
        }
        return book;
    }

    // ==================== 範圍粒子預覽 & 通用輸出／耗材工具 ====================

    public void showRangeParticles(Player player, AgroMachineRecord rec) {
        Location loc = rec.toLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        World world = loc.getWorld();
        Particle.DustOptions green = new Particle.DustOptions(Color.fromRGB(70, 230, 110), 1.15f);

        if (rec.getType() == AgroMachineType.RANCH_COLLECTOR) {
            FenceLoopScanner.ScanResult pen = resolveRanchPen(rec);
            if (pen.valid()) {
                for (FenceLoopScanner.TileCoord tc : pen.perimeterTiles()) {
                    player.spawnParticle(Particle.DUST, new Location(world, tc.x() + 0.5, rec.getY() + 1.15, tc.z() + 0.5), 2, 0.1, 0.1, 0.1, green);
                }
                return;
            }
        }

        if (rec.getType() == AgroMachineType.TREE_FORESTER && rec.isOptionFlag()) {
            FenceLoopScanner.ScanResult pen = resolveForesterPen(rec);
            if (pen.valid()) {
                for (FenceLoopScanner.TileCoord tc : pen.perimeterTiles()) {
                    player.spawnParticle(Particle.DUST, new Location(world, tc.x() + 0.5, rec.getY() + 1.15, tc.z() + 0.5), 2, 0.1, 0.1, 0.1, green);
                }
                player.sendActionBar(BaseMenu.colorizeItemText("&a🌲 圍欄模式有效！管理林區面積：&f" + pen.interiorTiles().size() + " 格"));
            } else {
                Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(255, 70, 70), 1.3f);
                for (Block err : pen.errorBlocks()) {
                    player.spawnParticle(Particle.DUST, err.getLocation().add(0.5, 1.15, 0.5), 6, 0.15, 0.15, 0.15, red);
                }
                player.sendMessage(BaseMenu.colorizeItemText("&c[林業管理器·圍欄模式] " + pen.errorMessage()));
            }
            return;
        }

        int r = getRadiusFor(rec.getType());
        int cx = rec.getX(), cy = rec.getY(), cz = rec.getZ();
        for (int dx = -r; dx <= r; dx++) {
            player.spawnParticle(Particle.DUST, new Location(world, cx + dx + 0.5, cy + 0.8, cz - r + 0.5), 2, 0.05, 0.05, 0.05, green);
            player.spawnParticle(Particle.DUST, new Location(world, cx + dx + 0.5, cy + 0.8, cz + r + 0.5), 2, 0.05, 0.05, 0.05, green);
        }
        for (int dz = -r; dz <= r; dz++) {
            player.spawnParticle(Particle.DUST, new Location(world, cx - r + 0.5, cy + 0.8, cz + dz + 0.5), 2, 0.05, 0.05, 0.05, green);
            player.spawnParticle(Particle.DUST, new Location(world, cx + r + 0.5, cy + 0.8, cz + dz + 0.5), 2, 0.05, 0.05, 0.05, green);
        }
    }

    private void storeOutput(AgroMachineRecord rec, Block center, ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return;
        }
        // 1. 優先輸出至相鄰原版箱／木桶／界伏盒與黏液擴充儲物（蓬鬆桶／無盡儲存／量子儲存／黏液多格箱），驗證領地 CONTAINER 權限
        List<Block> neighbors = new ArrayList<>(ALL_FACES.length);
        for (BlockFace face : ALL_FACES) {
            neighbors.add(center.getRelative(face));
        }
        ItemStack remaining = com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pushToBlocks(
                plugin,
                neighbors,
                item,
                nb -> canAffectLocation(rec, nb.getLocation(), LandFlag.CONTAINER),
                true
        );

        // 2. 沒有相鄰容器或容器皆滿，放入內建 9 格輸出槽
        if (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0) {
            insertIntoSlotArray(rec.getOutputSlots(), remaining);
        }
    }

    public static ItemStack insertIntoSlotArray(ItemStack[] slots, ItemStack toInsert) {
        if (toInsert == null || toInsert.getType().isAir() || toInsert.getAmount() <= 0) {
            return null;
        }
        ItemStack rem = toInsert.clone();
        int maxStack = Math.max(1, rem.getMaxStackSize());
        for (int i = 0; i < slots.length && rem.getAmount() > 0; i++) {
            ItemStack cur = slots[i];
            if (cur != null && cur.isSimilar(rem) && cur.getAmount() < maxStack) {
                int add = Math.min(maxStack - cur.getAmount(), rem.getAmount());
                cur.setAmount(cur.getAmount() + add);
                rem.setAmount(rem.getAmount() - add);
            }
        }
        for (int i = 0; i < slots.length && rem.getAmount() > 0; i++) {
            if (slots[i] == null || slots[i].getType().isAir()) {
                int place = Math.min(maxStack, rem.getAmount());
                ItemStack placed = rem.clone();
                placed.setAmount(place);
                slots[i] = placed;
                rem.setAmount(rem.getAmount() - place);
            }
        }
        return rem.getAmount() > 0 ? rem : null;
    }

    private static boolean consumeOneInput(ItemStack[] inputs, Material targetMat) {
        for (int i = 0; i < inputs.length; i++) {
            ItemStack s = inputs[i];
            if (s != null && s.getType() == targetMat && s.getAmount() > 0) {
                if (s.getAmount() <= 1) {
                    inputs[i] = null;
                } else {
                    s.setAmount(s.getAmount() - 1);
                }
                return true;
            }
        }
        return false;
    }

    private static boolean isTreeSoil(Material mat) {
        return mat == Material.DIRT || mat == Material.GRASS_BLOCK || mat == Material.PODZOL
                || mat == Material.COARSE_DIRT || mat == Material.ROOTED_DIRT || mat == Material.MOSS_BLOCK
                || mat == Material.MUD || mat == Material.MUDDY_MANGROVE_ROOTS
                || "PALE_MOSS_BLOCK".equals(mat.name());
    }

    private static Material logToSapling(Material log) {
        return switch (log) {
            case OAK_LOG -> Material.OAK_SAPLING;
            case SPRUCE_LOG -> Material.SPRUCE_SAPLING;
            case BIRCH_LOG -> Material.BIRCH_SAPLING;
            case JUNGLE_LOG -> Material.JUNGLE_SAPLING;
            case ACACIA_LOG -> Material.ACACIA_SAPLING;
            case DARK_OAK_LOG -> Material.DARK_OAK_SAPLING;
            case CHERRY_LOG -> Material.CHERRY_SAPLING;
            case MANGROVE_LOG -> Material.MANGROVE_PROPAGULE;
            case PALE_OAK_LOG -> Material.matchMaterial("PALE_OAK_SAPLING");
            default -> null;
        };
    }

    private static Material dyeColorToWool(DyeColor color) {
        if (color == null) {
            return Material.WHITE_WOOL;
        }
        Material matched = Material.matchMaterial(color.name() + "_WOOL");
        return matched != null ? matched : Material.WHITE_WOOL;
    }
}
