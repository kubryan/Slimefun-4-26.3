package com.kubryan.sfutilitybridge.farm;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.storage.VanillaContainerAdapter;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockBreakHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockPlaceHandler;
import io.github.thebusybiscuit.slimefun4.core.handlers.BlockUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Goat;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.MushroomCow;
import org.bukkit.entity.Pig;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Sheep;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 農場管理器核心服務（SFU_FARM_MANAGER）：
 * - 免電力，自動偵測連接的單一封閉柵欄圈（不允許 T 字／十字分岔，允許貼實心方塊與混搭柵欄）
 * - 自動消耗食物槽繁殖成年動物
 * - 超過保留上限時自動以武器槽擊殺多餘成年動物（吃搶奪、火焰附加、耐久附魔；1 耐久自動停手防爆；保護幼崽與命名牌動物）
 * - 戰利品優先輸出至相鄰箱子／木桶（可直連簡易儲物網路），滿時存入內建 9 格戰利品槽
 */
public final class FarmManagerService implements Listener {

    public static final String FARM_MANAGER_ID = "SFU_FARM_MANAGER";

    private static final BlockFace[] ALL_FACES = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN
    };

    private final SFUtilityBridge plugin;
    private final FarmManagerRepository repository;
    private final Map<String, FarmManagerRecord> farms = new HashMap<>();
    private final Map<String, FenceLoopScanner.ScanResult> cachedScans = new HashMap<>();

    private BukkitTask tickTask;
    private int tickCounter = 0;
    private boolean dirty = false;

    private boolean featureEnabled;
    private int maxPerPlayer;
    private int maxPerimeter;
    private int maxArea;
    private ItemGroup farmItemGroup;

    public FarmManagerService(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new FarmManagerRepository(plugin, plugin.getDatabaseManager());
        this.repository.initialize();
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("farm-manager.enabled", true);
        this.maxPerPlayer = Math.max(1, plugin.getConfig().getInt("farm-manager.max-per-player", 4));
        this.maxPerimeter = Math.clamp(plugin.getConfig().getInt("farm-manager.max-perimeter", 256), 12, 512);
        this.maxArea = Math.clamp(plugin.getConfig().getInt("farm-manager.max-area", 400), 4, 1600);
        cachedScans.clear();
    }

    public void start() {
        farms.clear();
        cachedScans.clear();
        for (FarmManagerRecord r : repository.loadAllSync()) {
            farms.put(r.getBlockKey(), r);
        }
        if (tickTask != null) {
            tickTask.cancel();
        }
        // 每 40 ticks（2 秒）運作一次，極低效能負擔
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAllFarms, 40L, 40L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        repository.replaceAllSync(farms.values());
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public ItemGroup getFarmItemGroup() {
        return farmItemGroup;
    }

    public int getMaxPerimeter() {
        return maxPerimeter;
    }

    public int getMaxArea() {
        return maxArea;
    }

    public Collection<FarmManagerRecord> getAllFarms() {
        return Collections.unmodifiableCollection(farms.values());
    }

    public void registerSlimefunItem() {
        ItemGroup group = com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.getSubGroup(
                plugin,
                com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry.SfuSubCategory.FARMING
        );
        this.farmItemGroup = group;

        SlimefunItemStack farmItem = new SlimefunItemStack(
                FARM_MANAGER_ID,
                Material.CARTOGRAPHY_TABLE,
                "&a&l農場管理器",
                "&7自動偵測相連的「單一封閉柵欄圈」（支援混搭柵欄／柵欄門）",
                "&7▪ 自動消耗食物槽繁殖圍欄內成年動物",
                "&7▪ 超出保留數量時自動以武器槽擊殺（吃搶奪／火焰附加・不消耗耐久）",
                "&7▪ 預設關閉自動屠宰防誤殺牧場，並保護幼崽與命名牌寵物",
                "&7▪ 戰利品優先輸出至相鄰箱子／木桶（可直連簡易儲物網路）",
                "",
                "&e▸ 放置後右鍵開啟管理介面"
        );
        AgroMachineDisplayManager.applyItemModel(farmItem, AgroMachineDisplayManager.MODEL_FARM_MANAGER);

        ItemStack[] recipe = {
                new ItemStack(Material.OAK_FENCE), new ItemStack(Material.WHEAT), new ItemStack(Material.OAK_FENCE),
                new ItemStack(Material.IRON_SWORD), new ItemStack(Material.CHEST), new ItemStack(Material.HOPPER),
                new ItemStack(Material.IRON_INGOT), SlimefunItems.BASIC_CIRCUIT_BOARD, new ItemStack(Material.IRON_INGOT)
        };

        new SlimefunItem(group, farmItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe) {
            {
                addItemHandler(new BlockPlaceHandler(false) {
                    @Override
                    public void onPlayerPlace(@NotNull BlockPlaceEvent e) {
                        if (!canPlaceFarm(e.getPlayer(), e.getBlockPlaced())) {
                            e.setCancelled(true);
                            return;
                        }
                        registerPlacedFarm(e.getPlayer(), e.getBlockPlaced());
                    }
                });
                addItemHandler(new BlockBreakHandler(false, false) {
                    @Override
                    public void onPlayerBreak(@NotNull BlockBreakEvent e, @NotNull ItemStack item, @NotNull List<ItemStack> drops) {
                        unregisterAndDropContents(e.getBlock());
                    }
                });
                addItemHandler((BlockUseHandler) e -> {
                    if (e.getPlayer().isSneaking()) {
                        return;
                    }
                    e.cancel();
                    Optional<Block> clickedOpt = e.getClickedBlock();
                    if (clickedOpt.isEmpty()) return;
                    openFarmMenu(e.getPlayer(), clickedOpt.get());
                });
            }
        }.register(plugin);
    }

    private boolean canPlaceFarm(Player player, Block block) {
        if (!featureEnabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e農場管理器功能目前已停用。");
            return false;
        }
        if (!canManageAtLocation(player, block.getLocation(), null)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-no-land-permission",
                    "&c你在此領地沒有建築權限，無法放置農場管理器。");
            return false;
        }
        if (!player.hasPermission("sfutilitybridge.farmmanager.bypass")) {
            int count = countPlayerFarms(player.getUniqueId());
            if (count >= maxPerPlayer) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.farm-limit-reached",
                        "&c你已達到農場管理器放置上限（%current%/%max%）。",
                        s -> s.replace("%current%", String.valueOf(count)).replace("%max%", String.valueOf(maxPerPlayer)));
                return false;
            }
        }
        return true;
    }

    private void registerPlacedFarm(Player player, Block block) {
        String key = FarmManagerRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        FarmManagerRecord record = new FarmManagerRecord(
                key, block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                player.getUniqueId(), player.getName(), true, true, false, 8
        );
        farms.put(key, record);
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.onMachinePlaced(block, AgroMachineDisplayManager.MODEL_FARM_MANAGER, player.getFacing().getOppositeFace());
        }
        FenceLoopScanner.ScanResult scan = rescanPen(record);
        saveNowAsync();

        if (scan.valid()) {
            player.playSound(block.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
            showScanParticles(player, record, scan);
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-placed-valid",
                    "&a已放置農場管理器！成功偵測封閉圍欄（內部面積 &e%area% &a格）。"
                            + (scan.managerIsPartOfPerimeter() ? " &8（提示：可在管理器上方加一根柵欄防止動物跳出）" : ""),
                    s -> s.replace("%area%", String.valueOf(scan.interiorTiles().size())));
        } else {
            player.playSound(block.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            showScanParticles(player, record, scan);
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-placed-invalid",
                    "&e已放置農場管理器，但圍欄偵測未通過：&c%reason% &7（已用紅色粒子標出異常位置，修正後於選單點擊「重新掃描」即可）",
                    s -> s.replace("%reason%", scan.errorMessage()));
        }
    }

    public void unregisterAndDropContents(Block block) {
        if (block == null) return;
        String key = FarmManagerRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        FarmManagerRecord removed = farms.remove(key);
        cachedScans.remove(key);
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.removeDisplay(block);
        }
        if (removed == null) return;

        ItemStack weapon = removed.getWeapon();
        List<ItemStack> toDrop = new ArrayList<>();
        if (weapon != null && !weapon.getType().isAir()) {
            toDrop.add(weapon);
        }
        for (int i = 0; i < removed.getFoodSlots().length; i++) {
            ItemStack s = removed.getFoodSlots()[i];
            if (s != null && !s.getType().isAir()) toDrop.add(s);
            removed.getFoodSlots()[i] = null;
        }
        for (int i = 0; i < removed.getLootSlots().length; i++) {
            ItemStack s = removed.getLootSlots()[i];
            if (s != null && !s.getType().isAir()) toDrop.add(s);
            removed.getLootSlots()[i] = null;
        }
        int dropXp = removed.getStoredExp();
        removed.setWeapon(null);
        removed.setStoredExp(0);

        // 關閉所有正開啟此機器的介面，徹底防止拆機重放 Stale Reference 刷物
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.getOpenInventory().getTopInventory().getHolder() instanceof FarmManagerMenu menu
                    && menu.getRecord() == removed) {
                online.closeInventory();
            }
        }

        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        for (ItemStack s : toDrop) {
            block.getWorld().dropItemNaturally(dropLoc, s);
        }
        if (dropXp > 0) {
            block.getWorld().spawn(dropLoc, org.bukkit.entity.ExperienceOrb.class, orb -> orb.setExperience(dropXp));
        }
        saveNowAsync();
    }

    public FarmManagerRecord getFarmAt(Block block) {
        if (block == null) return null;
        return farms.get(FarmManagerRecord.makeBlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public FenceLoopScanner.ScanResult rescanPen(FarmManagerRecord record) {
        Location loc = record.toLocation();
        if (loc == null || loc.getWorld() == null) {
            return FenceLoopScanner.ScanResult.invalid("所在世界未載入。", List.of());
        }
        FenceLoopScanner.ScanResult res = FenceLoopScanner.scanPen(loc.getBlock(), maxPerimeter, maxArea);
        cachedScans.put(record.getBlockKey(), res);
        return res;
    }

    public FenceLoopScanner.ScanResult getOrScanPen(FarmManagerRecord record) {
        FenceLoopScanner.ScanResult cached = cachedScans.get(record.getBlockKey());
        return cached != null ? cached : rescanPen(record);
    }

    public void openFarmMenu(Player player, Block block) {
        if (!featureEnabled) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e農場管理器功能目前已停用。");
            return;
        }
        FarmManagerRecord record = getFarmAt(block);
        if (record == null) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-data-missing", "&c找不到此農場管理器資料，請破壞後重新放置。");
            return;
        }
        if (!canManageAtLocation(player, block.getLocation(), record)) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.farm-no-land-permission",
                    "&c只有主人或領地受信任成員可以開啟此農場管理器。");
            return;
        }
        if (player.getUniqueId().equals(record.getOwnerUuid())) {
            record.setOwnerName(player.getName());
        }
        AgroMachineDisplayManager dm = plugin.getAgroMachineDisplayManager();
        if (dm != null) {
            dm.ensureDisplayForBlock(block, AgroMachineDisplayManager.MODEL_FARM_MANAGER, player);
        }
        new FarmManagerMenu(plugin, this, player, record).open();
    }

    public void markDirty() {
        dirty = true;
    }

    public void saveNowAsync() {
        dirty = false;
        repository.replaceAllAsync(farms.values());
    }

    // ==================== 週期性自動化運作（繁殖 + 超量擊殺） ====================

    private void tickAllFarms() {
        if (!featureEnabled || farms.isEmpty()) {
            return;
        }
        tickCounter++;
        boolean periodicRescan = (tickCounter % 5 == 0); // 每 10 秒自動驗證一次圍欄是否仍完整

        for (FarmManagerRecord record : farms.values()) {
            if (!record.isEnabled()) {
                continue;
            }
            World world = Bukkit.getWorld(record.getWorldName());
            if (world == null || !world.isChunkLoaded(record.getX() >> 4, record.getZ() >> 4)) {
                continue;
            }
            Block managerBlock = world.getBlockAt(record.getX(), record.getY(), record.getZ());
            FenceLoopScanner.ScanResult scan = periodicRescan ? rescanPen(record) : getOrScanPen(record);
            if (!scan.valid()) {
                continue;
            }

            // 吸取圍欄內散落的經驗球（涵蓋動物繁殖與手動擊殺所掉落的經驗）
            collectExperienceOrbsInPen(world, record.getY(), scan, record);

            // 檢查同圍欄內是否有連動的「牧場採集機」，依玩家選擇的同步順序執行
            AgroMachineService agroService = plugin.getAgroMachineService();
            List<AgroMachineRecord> linkedRanches = agroService != null
                    ? agroService.findLinkedRanchCollectors(record, scan)
                    : List.of();
            boolean cullFirst = !linkedRanches.isEmpty() && agroService.isRanchCullFirst(linkedRanches);

            // 模式 A（預設）：先採集（剪羊毛／擠奶／收蛋）→ 再繁殖／擊殺
            if (!linkedRanches.isEmpty() && !cullFirst) {
                for (AgroMachineRecord ranch : linkedRanches) {
                    agroService.runSyncedRanchCollector(ranch);
                }
            }

            List<Animals> penAnimals = collectAnimalsInPen(world, record.getY(), scan);
            if (!penAnimals.isEmpty()) {
                if (record.isAutoBreedEnabled()) {
                    processAutoBreed(record, penAnimals);
                }
                if (record.isAutoCullEnabled()) {
                    processAutoCull(record, managerBlock, penAnimals);
                }
            }

            // 模式 B：先繁殖／擊殺 → 再由牧場採集機採集剩餘動物
            if (!linkedRanches.isEmpty() && cullFirst) {
                for (AgroMachineRecord ranch : linkedRanches) {
                    agroService.runSyncedRanchCollector(ranch);
                }
            }
        }

        if (dirty && tickCounter % 15 == 0) {
            saveNowAsync();
        }
    }

    public List<Animals> collectAnimalsInPen(World world, int baseY, FenceLoopScanner.ScanResult scan) {
        if (world == null || scan == null || !scan.valid() || scan.interiorTiles().isEmpty()) {
            return List.of();
        }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (FenceLoopScanner.TileCoord tc : scan.interiorTiles()) {
            if (tc.x() < minX) minX = tc.x();
            if (tc.x() > maxX) maxX = tc.x();
            if (tc.z() < minZ) minZ = tc.z();
            if (tc.z() > maxZ) maxZ = tc.z();
        }
        double cx = (minX + maxX + 1) * 0.5;
        double cz = (minZ + maxZ + 1) * 0.5;
        double rx = (maxX - minX + 2) * 0.5;
        double rz = (maxZ - minZ + 2) * 0.5;

        List<Animals> result = new ArrayList<>();
        for (Entity e : world.getNearbyEntities(new Location(world, cx, baseY + 1.0, cz), rx, 3.0, rz)) {
            if (!(e instanceof Animals animal) || animal.isDead() || !animal.isValid()) {
                continue;
            }
            Location el = animal.getLocation();
            if (el.getY() < baseY - 1.5 || el.getY() > baseY + 3.5) {
                continue;
            }
            if (scan.interiorTiles().contains(new FenceLoopScanner.TileCoord(el.getBlockX(), el.getBlockZ()))) {
                result.add(animal);
            }
        }
        return result;
    }

    private boolean canOwnerAffectLocation(FarmManagerRecord record, Location targetLoc, LandFlag flag) {
        if (record == null || targetLoc == null) return false;
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return true;
        }
        Claim claim = cm.getClaimAt(targetLoc);
        if (claim == null) {
            return true;
        }
        org.bukkit.OfflinePlayer owner = Bukkit.getOfflinePlayer(record.getOwnerUuid());
        return cm.flagResolver().isAllowed(owner, claim, flag);
    }

    private void collectExperienceOrbsInPen(World world, int baseY, FenceLoopScanner.ScanResult scan, FarmManagerRecord record) {
        if (world == null || scan == null || !scan.valid() || scan.interiorTiles().isEmpty()) {
            return;
        }
        if (record.getStoredExp() >= FarmManagerRecord.MAX_STORED_EXP) {
            return;
        }
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (FenceLoopScanner.TileCoord tc : scan.interiorTiles()) {
            if (tc.x() < minX) minX = tc.x();
            if (tc.x() > maxX) maxX = tc.x();
            if (tc.z() < minZ) minZ = tc.z();
            if (tc.z() > maxZ) maxZ = tc.z();
        }
        double cx = (minX + maxX + 1) * 0.5;
        double cz = (minZ + maxZ + 1) * 0.5;
        double rx = (maxX - minX + 2) * 0.5;
        double rz = (maxZ - minZ + 2) * 0.5;

        for (Entity e : world.getNearbyEntities(new Location(world, cx, baseY + 1.0, cz), rx, 3.0, rz)) {
            if (!(e instanceof org.bukkit.entity.ExperienceOrb orb) || orb.isDead() || !orb.isValid()) {
                continue;
            }
            Location ol = orb.getLocation();
            if (ol.getY() < baseY - 1.5 || ol.getY() > baseY + 3.5) {
                continue;
            }
            if (!scan.interiorTiles().contains(new FenceLoopScanner.TileCoord(ol.getBlockX(), ol.getBlockZ()))) {
                continue;
            }
            if (!canOwnerAffectLocation(record, ol, LandFlag.ANIMAL_DAMAGE)) {
                continue;
            }
            int xp = orb.getExperience();
            if (xp > 0) {
                int added = record.addStoredExp(xp);
                if (added > 0) {
                    orb.remove();
                    dirty = true;
                }
            }
        }
    }

    private void processAutoBreed(FarmManagerRecord record, List<Animals> penAnimals) {
        Map<EntityType, List<Animals>> readyByType = new EnumMap<>(EntityType.class);
        for (Animals a : penAnimals) {
            if (a.isAdult() && a.canBreed() && !a.isLoveMode()) {
                readyByType.computeIfAbsent(a.getType(), k -> new ArrayList<>()).add(a);
            }
        }
        for (List<Animals> group : readyByType.values()) {
            if (group.size() < 2) {
                continue;
            }
            Animals first = group.get(0);
            Animals second = group.get(1);
            if (consumeBreedingFoodPair(record.getFoodSlots(), first)) {
                first.setLoveModeTicks(600);
                second.setLoveModeTicks(600);
                first.getWorld().spawnParticle(Particle.HEART, first.getLocation().add(0, 1.0, 0), 4, 0.3, 0.3, 0.3, 0);
                second.getWorld().spawnParticle(Particle.HEART, second.getLocation().add(0, 1.0, 0), 4, 0.3, 0.3, 0.3, 0);
                dirty = true;
            }
        }
    }

    private static boolean consumeBreedingFoodPair(ItemStack[] foodSlots, Animals sampleAnimal) {
        int foundTotal = 0;
        for (ItemStack s : foodSlots) {
            if (s != null && !s.getType().isAir() && s.getAmount() > 0 && sampleAnimal.isBreedItem(s)) {
                foundTotal += s.getAmount();
                if (foundTotal >= 2) break;
            }
        }
        if (foundTotal < 2) {
            return false;
        }
        int toTake = 2;
        for (int i = 0; i < foodSlots.length && toTake > 0; i++) {
            ItemStack s = foodSlots[i];
            if (s == null || s.getType().isAir() || s.getAmount() <= 0 || !sampleAnimal.isBreedItem(s)) {
                continue;
            }
            int take = Math.min(toTake, s.getAmount());
            if (s.getAmount() - take <= 0) {
                foodSlots[i] = null;
            } else {
                s.setAmount(s.getAmount() - take);
            }
            toTake -= take;
        }
        return true;
    }

    private void processAutoCull(FarmManagerRecord record, Block managerBlock, List<Animals> penAnimals) {
        // 按物種分組所有成年動物，但嚴格保護幼崽與有命名牌的動物
        Map<EntityType, List<Animals>> cullableByType = new EnumMap<>(EntityType.class);
        Map<EntityType, Integer> totalAdultsByType = new EnumMap<>(EntityType.class);

        for (Animals a : penAnimals) {
            if (!a.isAdult()) continue;
            if (!canOwnerAffectLocation(record, a.getLocation(), LandFlag.ANIMAL_DAMAGE)) continue;
            totalAdultsByType.merge(a.getType(), 1, Integer::sum);
            if (a.customName() == null && !a.isLoveMode()) {
                cullableByType.computeIfAbsent(a.getType(), k -> new ArrayList<>()).add(a);
            }
        }

        int limit = record.getMaxAdultsPerType();
        for (Map.Entry<EntityType, Integer> e : totalAdultsByType.entrySet()) {
            if (e.getValue() <= limit) {
                continue;
            }
            List<Animals> candidates = cullableByType.get(e.getKey());
            if (candidates == null || candidates.isEmpty()) {
                continue;
            }

            ItemStack weapon = record.getWeapon();

            int looting = weapon != null ? weapon.getEnchantmentLevel(Enchantment.LOOTING) : 0;
            boolean fireAspect = weapon != null && weapon.getEnchantmentLevel(Enchantment.FIRE_ASPECT) > 0;

            Animals victim = candidates.get(0);
            List<ItemStack> drops = generateAnimalLoot(victim, looting, fireAspect);
            Location vLoc = victim.getLocation();
            victim.remove();
            vLoc.getWorld().spawnParticle(Particle.CLOUD, vLoc.add(0, 0.5, 0), 6, 0.25, 0.25, 0.25, 0.02);

            for (ItemStack drop : drops) {
                storeLoot(record, managerBlock, drop);
            }
            // 原版擊殺動物會掉落 1~3 點經驗，直接收集進農場管理器的經驗儲槽
            int killXp = java.util.concurrent.ThreadLocalRandom.current().nextInt(1, 4);
            record.addStoredExp(killXp);
            dirty = true;
        }
    }

    public static boolean isWeaponAtOneDurability(ItemStack weapon) {
        if (weapon == null || weapon.getType().isAir()) {
            return false;
        }
        int maxDur = weapon.getType().getMaxDurability();
        if (maxDur <= 0) {
            return false;
        }
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null || meta.isUnbreakable() || !(meta instanceof Damageable dmg)) {
            return false;
        }
        return (maxDur - dmg.getDamage()) <= 1;
    }

    private static void applyWeaponDurabilityCost(ItemStack weapon) {
        int maxDur = weapon.getType().getMaxDurability();
        if (maxDur <= 0) return;
        ItemMeta meta = weapon.getItemMeta();
        if (meta == null || meta.isUnbreakable() || !(meta instanceof Damageable dmg)) return;
        int unbreaking = weapon.getEnchantmentLevel(Enchantment.UNBREAKING);
        if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
            return;
        }
        int nextDamage = Math.min(maxDur - 1, dmg.getDamage() + 1);
        dmg.setDamage(nextDamage);
        weapon.setItemMeta(meta);
    }

    /**
     * 依動物種類與武器搶奪（Looting）／火焰附加（Fire Aspect）生成對應戰利品。
     */
    private static List<ItemStack> generateAnimalLoot(Animals animal, int looting, boolean fireAspect) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<ItemStack> drops = new ArrayList<>();
        int bonus = looting > 0 ? rng.nextInt(looting + 1) : 0;

        if (animal instanceof Cow || animal instanceof MushroomCow) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_BEEF : Material.BEEF, 1 + rng.nextInt(3) + bonus));
            int leather = rng.nextInt(3) + bonus;
            if (leather > 0) drops.add(new ItemStack(Material.LEATHER, leather));
        } else if (animal instanceof Pig) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_PORKCHOP : Material.PORKCHOP, 1 + rng.nextInt(3) + bonus));
        } else if (animal instanceof Sheep sheep) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_MUTTON : Material.MUTTON, 1 + rng.nextInt(2) + bonus));
            if (!sheep.isSheared()) {
                drops.add(new ItemStack(woolForColor(sheep.getColor()), 1));
            }
        } else if (animal instanceof Chicken) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_CHICKEN : Material.CHICKEN, 1 + bonus));
            int feathers = rng.nextInt(3) + bonus;
            if (feathers > 0) drops.add(new ItemStack(Material.FEATHER, feathers));
        } else if (animal instanceof Rabbit) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_RABBIT : Material.RABBIT, 1 + bonus));
            int hide = rng.nextInt(2) + bonus;
            if (hide > 0) drops.add(new ItemStack(Material.RABBIT_HIDE, hide));
            if (rng.nextDouble() < (0.10 + 0.03 * looting)) {
                drops.add(new ItemStack(Material.RABBIT_FOOT, 1));
            }
        } else if (animal instanceof Hoglin) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_PORKCHOP : Material.PORKCHOP, 2 + rng.nextInt(3) + bonus));
            int leather = rng.nextInt(2) + bonus;
            if (leather > 0) drops.add(new ItemStack(Material.LEATHER, leather));
        } else if (animal instanceof Goat) {
            drops.add(new ItemStack(fireAspect ? Material.COOKED_MUTTON : Material.MUTTON, 1 + bonus));
        } else {
            // 其他友善動物保底皮革／骨粉不空手
            drops.add(new ItemStack(Material.LEATHER, 1 + bonus));
        }
        return drops;
    }

    private static Material woolForColor(DyeColor color) {
        if (color == null) return Material.WHITE_WOOL;
        Material matched = Material.matchMaterial(color.name() + "_WOOL");
        return matched != null ? matched : Material.WHITE_WOOL;
    }

    /**
     * 優先將戰利品輸出至緊鄰管理器的原版儲物箱／木桶／界伏盒與黏液擴充儲物（蓬鬆桶／無盡儲存／量子儲存／黏液多格箱），
     * 剩餘存入內建 9 格戰利品槽。
     */
    private void storeLoot(FarmManagerRecord record, Block managerBlock, ItemStack stack) {
        if (stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return;
        }

        // 1. 優先四階段安全輸出至相鄰原版容器與黏液擴充大桶（驗證領地 CONTAINER 權限防跨界塞箱）
        List<Block> neighbors = new ArrayList<>(ALL_FACES.length);
        for (BlockFace face : ALL_FACES) {
            neighbors.add(managerBlock.getRelative(face));
        }
        ItemStack remaining = com.kubryan.sfutilitybridge.storage.AdjacentStorageBridge.pushToBlocks(
                plugin,
                neighbors,
                stack,
                nb -> canOwnerAffectLocation(record, nb.getLocation(), LandFlag.CONTAINER),
                true
        );

        // 2. 存入內建 9 格戰利品槽
        if (remaining != null && !remaining.getType().isAir() && remaining.getAmount() > 0) {
            insertIntoSlotArray(record.getLootSlots(), remaining);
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

    public void showScanParticles(Player player, FarmManagerRecord record, FenceLoopScanner.ScanResult scan) {
        World world = Bukkit.getWorld(record.getWorldName());
        if (world == null || !world.equals(player.getWorld())) return;

        if (scan.valid()) {
            Particle.DustOptions green = new Particle.DustOptions(Color.fromRGB(60, 235, 110), 1.3f);
            List<Location> pts = new ArrayList<>();
            for (FenceLoopScanner.TileCoord tc : scan.perimeterTiles()) {
                pts.add(new Location(world, tc.x() + 0.5, record.getY() + 1.2, tc.z() + 0.5));
            }
            spawnPulse(player, pts, green, 12);
        } else if (!scan.errorBlocks().isEmpty()) {
            Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(255, 55, 55), 1.6f);
            List<Location> pts = new ArrayList<>();
            for (Block b : scan.errorBlocks()) {
                pts.add(b.getLocation().add(0.5, 1.2, 0.5));
            }
            spawnPulse(player, pts, red, 14);
        }
    }

    private void spawnPulse(Player player, List<Location> pts, Particle.DustOptions dust, int pulses) {
        final int[] count = {0};
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (!player.isOnline() || count[0]++ >= pulses) {
                task.cancel();
                return;
            }
            for (Location loc : pts) {
                if (loc.getWorld() != null && loc.getWorld().equals(player.getWorld())) {
                    player.spawnParticle(Particle.DUST, loc, 2, 0.15, 0.15, 0.15, 0, dust);
                }
            }
        }, 0L, 10L);
    }

    private int countPlayerFarms(UUID ownerUuid) {
        int c = 0;
        for (FarmManagerRecord r : farms.values()) {
            if (r.getOwnerUuid().equals(ownerUuid)) c++;
        }
        return c;
    }

    private boolean canManageAtLocation(Player player, Location loc, FarmManagerRecord record) {
        if (player.hasPermission("sfutilitybridge.admin")) return true;
        if (record != null && player.getUniqueId().equals(record.getOwnerUuid())) return true;
        ClaimManager cm = plugin.getClaimManager();
        if (cm == null || !cm.settings().isEnabled()) {
            return record == null;
        }
        Claim claim = cm.getClaimAt(loc);
        if (claim == null) {
            return record == null;
        }
        return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block b : event.blockList()) unregisterAndDropContents(b);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block b : event.blockList()) unregisterAndDropContents(b);
    }
}
