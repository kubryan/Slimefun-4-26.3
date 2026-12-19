package com.kubryan.sfutilitybridge.dungeon;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixItemCodec;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.EquipCategory;
import com.kubryan.sfutilitybridge.affix.GemPurity;
import com.kubryan.sfutilitybridge.affix.GemType;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DifficultyDef;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonInstance;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.DungeonState;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.LootBias;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.PlacedRoom;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomCategory;
import com.kubryan.sfutilitybridge.dungeon.DungeonModels.RoomTemplateDef;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 純原生虛空地牢實例系統總控管理器（實作 {@link BridgeModule}，僅熱重載設定不中斷進行中實例）。
 */
public final class DungeonManager implements BridgeModule {

    private final SFUtilityBridge plugin;
    private final DungeonConfig config;
    private final DungeonRepository repository;
    private final DungeonWorldManager worldManager;
    private final DungeonTemplateBuilder templateBuilder;
    private final DungeonBossController bossController;
    private final DungeonTeleportGuard teleportGuard;
    private final DungeonProtectionListener protectionListener;

    private final NamespacedKey instancePdcKey;
    private final NamespacedKey bossPdcKey;

    private final Map<String, DungeonInstance> instancesById = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerToInstanceId = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntilMillis = new ConcurrentHashMap<>();
    private final Map<String, BossBar> progressBars = new ConcurrentHashMap<>();

    private BukkitTask tickTask;

    public DungeonManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new DungeonConfig();
        this.config.load(plugin);
        this.repository = new DungeonRepository(plugin);
        this.worldManager = new DungeonWorldManager(plugin, config);
        this.templateBuilder = new DungeonTemplateBuilder(plugin, config);
        this.bossController = new DungeonBossController(plugin, config);
        this.teleportGuard = new DungeonTeleportGuard(plugin, this);
        this.protectionListener = new DungeonProtectionListener(plugin, this);
        this.instancePdcKey = new NamespacedKey(plugin, "sfu_dungeon_instance");
        this.bossPdcKey = new NamespacedKey(plugin, "sfu_dungeon_boss");
    }

    @Override
    public String id() {
        return "dungeon";
    }

    @Override
    public String displayName() {
        return "純原生虛空地牢實例系統";
    }

    public boolean isFeatureEnabled() {
        return config.isEnabled();
    }

    public DungeonConfig getConfig() { return config; }
    public DungeonWorldManager getWorldManager() { return worldManager; }
    public DungeonTeleportGuard getTeleportGuard() { return teleportGuard; }
    public DungeonBossController getBossController() { return bossController; }
    public NamespacedKey getInstancePdcKey() { return instancePdcKey; }
    public NamespacedKey getBossPdcKey() { return bossPdcKey; }

    public boolean isDungeonWorld(World world) {
        return worldManager.isDungeonWorld(world);
    }

    public boolean isDungeonWorldName(String worldName) {
        return worldManager.isDungeonWorldName(worldName);
    }

    public DungeonInstance getInstanceById(String instanceId) {
        return instanceId != null ? instancesById.get(instanceId) : null;
    }

    public DungeonInstance getInstanceOfPlayer(UUID playerId) {
        String id = playerToInstanceId.get(playerId);
        return id != null ? instancesById.get(id) : null;
    }

    public int getActiveInstanceCount() {
        return instancesById.size();
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(teleportGuard, plugin);
        pm.registerEvents(protectionListener, plugin);
    }

    public void start() {
        repository.initialize();
        if (config.isEnabled()) {
            worldManager.getOrCreateWorld();
        }
        startTask();
    }

    @Override
    public void reload() {
        config.load(plugin);
        if (config.isEnabled()) {
            worldManager.getOrCreateWorld();
        }
        startTask();
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        bossController.shutdown();
        for (BossBar bar : progressBars.values()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bar);
            }
        }
        progressBars.clear();
        for (DungeonInstance inst : instancesById.values()) {
            for (UUID memberId : inst.getMembers()) {
                Player p = Bukkit.getPlayer(memberId);
                if (p != null && p.isOnline() && isDungeonWorld(p.getWorld())) {
                    Location back = inst.getReturnLocation() != null
                            ? inst.getReturnLocation()
                            : worldManager.getSafeFallbackLocation();
                    if (back != null) p.teleport(back);
                }
            }
            worldManager.cleanupInstance(inst);
        }
        instancesById.clear();
        playerToInstanceId.clear();
        worldManager.clearAllSlots();
    }

    private void startTask() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickInstances, 20L, 15L);
    }

    // ==================== 進場與實例建立 ====================

    public void startSoloRun(Player player, String difficultyId) {
        if (!config.isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 地牢實例系統目前尚未開放。"));
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 靈魂出竅期間無法進入地牢，請先回魂。"));
            return;
        }
        if (getInstanceOfPlayer(player.getUniqueId()) != null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 你已在進行中的地牢實例內，請輸入 /dungeon return 返回或 /dungeon leave 離開。"));
            return;
        }
        long cdLeft = remainingCooldownSeconds(player.getUniqueId());
        if (cdLeft > 0 && !player.hasPermission(DungeonTeleportGuard.PERMISSION_BYPASS)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 冷卻中，請於 &f" + cdLeft + " &c秒後再試。"));
            return;
        }

        DifficultyDef diff = config.getDifficulty(difficultyId);
        int needed = diff.keyAmount();
        if (needed > 0 && countPlainMaterial(player, config.getEntryKeyMaterial()) < needed) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&c[地牢] 入場鑰匙不足：需要 &f" + config.getEntryKeyDisplayName() + " ×" + needed + "&c。"));
            return;
        }

        int slot = worldManager.allocateSlot();
        if (slot < 0) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 目前地牢實例已滿載，請稍後再試。"));
            return;
        }
        World world = worldManager.getOrCreateWorld();
        if (world == null) {
            worldManager.releaseSlot(slot);
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 虛空地牢世界載入失敗，請聯繫管理員。"));
            return;
        }

        int[] origin = DungeonModels.computeSlotOrigin(slot, config.getInstanceSpacing());
        String instId = "dng-" + slot + "-" + Long.toString(System.currentTimeMillis(), 36);
        DungeonInstance inst = new DungeonInstance(
                instId, slot, player.getUniqueId(), diff,
                origin[0], origin[1], origin[2],
                config.getInstanceSpacing(), config.getTimeoutMillis(),
                config.getMaxRevives(), player.getLocation().clone()
        );

        try {
            List<RoomTemplateDef> chain = templateBuilder.selectRoomChainForRun();
            int currentSouthZ = origin[2];
            for (RoomTemplateDef def : chain) {
                PlacedRoom placed = templateBuilder.placeRoom(world, def, origin[0], origin[1], currentSouthZ);
                inst.addPlacedRoom(placed);
                currentSouthZ = placed.minZ() - 1;
            }
            Location spawn = inst.getEntranceSpawn();
            if (spawn == null) {
                throw new IllegalStateException("地牢入口出生點缺失");
            }
            // 所有房間就緒後才扣除鑰匙並核發一次性合法入場憑證
            if (needed > 0) {
                consumePlainMaterial(player, config.getEntryKeyMaterial(), needed);
            }
            inst.setState(DungeonState.ACTIVE);
            instancesById.put(instId, inst);
            playerToInstanceId.put(player.getUniqueId(), instId);

            BossBar progress = BossBar.bossBar(
                    BaseMenu.colorizeItemText("&a⚔ 地牢進行中 ｜ " + diff.label()),
                    1.0f,
                    BossBar.Color.GREEN,
                    BossBar.Overlay.PROGRESS
            );
            progressBars.put(instId, progress);

            if (config.getCooldownSeconds() > 0 && !player.hasPermission(DungeonTeleportGuard.PERMISSION_BYPASS)) {
                cooldownUntilMillis.put(player.getUniqueId(), System.currentTimeMillis() + config.getCooldownSeconds() * 1000L);
            }

            teleportGuard.authorizeTeleport(player.getUniqueId());
            player.teleport(spawn);
            if (player.getGameMode() == GameMode.SURVIVAL) {
                // 保持生存即可（方塊保護由 Listener 全攔截，避免切換模式異常）
                player.setAllowFlight(false);
            }
            player.showTitle(Title.title(
                    BaseMenu.colorizeItemText("&b&l進入地牢"),
                    BaseMenu.colorizeItemText("&7難度：" + diff.label() + " ｜ 復活：" + inst.getRevivesRemaining()),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2000), Duration.ofMillis(400))
            ));
            player.playSound(spawn, Sound.BLOCK_PORTAL_TRAVEL, 0.5f, 1.2f);
        } catch (Throwable ex) {
            worldManager.cleanupInstance(inst);
            plugin.getLogger().warning("建立地牢實例失敗（未扣除玩家鑰匙）: " + ex.getMessage());
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 建立地牢實例失敗，未扣除任何材料。"));
        }
    }

    public void returnToInstance(Player player) {
        DungeonInstance inst = getInstanceOfPlayer(player.getUniqueId());
        if (inst == null || inst.getEntranceSpawn() == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 你目前沒有可重返的進行中實例。"));
            return;
        }
        teleportGuard.authorizeTeleport(player.getUniqueId());
        player.teleport(inst.getEntranceSpawn());
        player.sendMessage(BaseMenu.colorizeItemText("&a[地牢] 已返回地牢入口房。"));
    }

    public void evacuatePlayer(Player player, String message) {
        DungeonInstance inst = getInstanceOfPlayer(player.getUniqueId());
        Location dest = (inst != null && inst.getReturnLocation() != null)
                ? inst.getReturnLocation()
                : worldManager.getSafeFallbackLocation();
        if (dest != null) {
            player.teleport(dest);
        }
        if (inst != null) {
            finishInstance(inst, DungeonState.FAILED, message);
        } else if (message != null) {
            player.sendMessage(BaseMenu.colorizeItemText(message));
        }
    }

    public void finishInstance(DungeonInstance inst, DungeonState finalState, String message) {
        if (inst == null || inst.getState() == DungeonState.CLEANING) {
            return;
        }
        inst.setState(DungeonState.CLEANING);
        inst.setEndedAtMillis(System.currentTimeMillis());
        repository.saveRunRecordAsync(inst, finalState.name());
        bossController.cleanupInstance(inst.getInstanceId());
        BossBar bar = progressBars.remove(inst.getInstanceId());

        for (UUID memberId : inst.getMembers()) {
            playerToInstanceId.remove(memberId);
            Player p = Bukkit.getPlayer(memberId);
            if (p != null && p.isOnline()) {
                if (bar != null) p.hideBossBar(bar);
                if (isDungeonWorld(p.getWorld())) {
                    Location dest = inst.getReturnLocation() != null
                            ? inst.getReturnLocation()
                            : worldManager.getSafeFallbackLocation();
                    if (dest != null) p.teleport(dest);
                }
                if (message != null) {
                    p.sendMessage(BaseMenu.colorizeItemText(message));
                }
            }
        }
        instancesById.remove(inst.getInstanceId());
        worldManager.cleanupInstance(inst);
    }

    // ==================== 排程掃描（進房主題／波次刷怪／BossBar／逾時） ====================

    private void tickInstances() {
        long now = System.currentTimeMillis();
        bossController.tickAll();

        for (DungeonInstance inst : instancesById.values()) {
            if (now >= inst.getExpiresAtMillis()) {
                finishInstance(inst, DungeonState.FAILED, "&e[地牢] 地牢已超過時限，已將你安全送回主世界。");
                continue;
            }
            if (inst.getDisconnectedAtMillis() > 0L
                    && (now - inst.getDisconnectedAtMillis()) > config.getReconnectGraceSeconds() * 1000L) {
                finishInstance(inst, DungeonState.FAILED, null);
                continue;
            }

            // 清理已死亡／無效怪物 ID
            inst.getActiveMobIds().removeIf(id -> {
                Entity e = Bukkit.getEntity(id);
                return !(e instanceof LivingEntity le) || !le.isValid() || le.isDead();
            });

            // 檢查玩家踏入哪一間房
            for (UUID memberId : inst.getMembers()) {
                Player p = Bukkit.getPlayer(memberId);
                if (p == null || !p.isOnline() || !isDungeonWorld(p.getWorld())) continue;
                Location loc = p.getLocation();
                for (int i = 0; i < inst.getRooms().size(); i++) {
                    PlacedRoom room = inst.getRooms().get(i);
                    if (room.contains(loc.getX(), loc.getY(), loc.getZ())) {
                        if (inst.markRoomEntered(i)) {
                            onRoomFirstEnter(inst, room);
                        }
                        break;
                    }
                }
            }

            // 更新普通清怪 BossBar（Boss 戰期間交由 DungeonBossController 接管）
            BossBar bar = progressBars.get(inst.getInstanceId());
            if (bar != null) {
                if (inst.getState() == DungeonState.BOSS_FIGHT) {
                    for (UUID memberId : inst.getMembers()) {
                        Player p = Bukkit.getPlayer(memberId);
                        if (p != null && p.isOnline()) p.hideBossBar(bar);
                    }
                } else {
                    int remain = inst.getActiveMobIds().size();
                    int total = Math.max(1, inst.getTotalInitialMobs());
                    if (inst.getState() == DungeonState.CLEARED) {
                        bar.color(BossBar.Color.BLUE);
                        bar.name(BaseMenu.colorizeItemText("&b✔ 地牢已通關！請開啟戰利品箱並點擊藍色出口"));
                        bar.progress(1.0f);
                    } else if (remain > 0) {
                        bar.color(BossBar.Color.RED);
                        bar.name(BaseMenu.colorizeItemText("&c⚔ 戰鬥進度：剩餘 " + remain + " 隻怪物"));
                        bar.progress((float) Math.clamp((double) remain / total, 0.0, 1.0));
                    } else {
                        bar.color(BossBar.Color.GREEN);
                        bar.name(BaseMenu.colorizeItemText("&a▸ 繼續向北探索下一個房間"));
                        bar.progress(1.0f);
                    }
                    for (UUID memberId : inst.getMembers()) {
                        Player p = Bukkit.getPlayer(memberId);
                        if (p != null && p.isOnline()) p.showBossBar(bar);
                    }
                }
            }
        }
    }

    private void onRoomFirstEnter(DungeonInstance inst, PlacedRoom room) {
        RoomTemplateDef def = room.template();
        if (def.category() != RoomCategory.CORRIDOR) {
            Title title = Title.title(
                    Component.empty(),
                    BaseMenu.colorizeItemText("&e▸ " + def.displayName()),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1500), Duration.ofMillis(350))
            );
            for (UUID memberId : inst.getMembers()) {
                Player p = Bukkit.getPlayer(memberId);
                if (p != null && p.isOnline()) p.showTitle(title);
            }
        }

        if (def.category() == RoomCategory.COMBAT && !def.mobPool().isEmpty()) {
            spawnRoomWave(inst, room);
        } else if (def.category() == RoomCategory.BOSS && !inst.isBossSpawned()) {
            LivingEntity boss = bossController.spawnBoss(inst, room, instancePdcKey, bossPdcKey);
            if (boss != null) {
                inst.setState(DungeonState.BOSS_FIGHT);
            }
        }
    }

    private void spawnRoomWave(DungeonInstance inst, PlacedRoom room) {
        List<EntityType> pool = room.template().mobPool();
        List<Location> spawns = room.markers().mobSpawns();
        if (pool.isEmpty() || spawns.isEmpty()) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int count = 0;
        for (Location loc : spawns) {
            if (inst.getActiveMobIds().size() >= config.getMaxMobsPerInstance()) break;
            EntityType type = pool.get(rng.nextInt(pool.size()));
            Entity ent = loc.getWorld().spawnEntity(loc, type);
            if (ent instanceof LivingEntity le) {
                double baseHp = le.getMaxHealth() * inst.getDifficulty().mobHealthMult();
                AttributeInstance attr = le.getAttribute(Attribute.MAX_HEALTH);
                if (attr != null) attr.setBaseValue(baseHp);
                le.setHealth(baseHp);
                le.setRemoveWhenFarAway(false);
                le.getPersistentDataContainer().set(instancePdcKey, PersistentDataType.STRING, inst.getInstanceId());
                inst.getActiveMobIds().add(le.getUniqueId());
                count++;
            }
        }
        inst.addInitialMobs(count);
    }

    public void handleMobOrBossDeath(String instId, LivingEntity victim) {
        DungeonInstance inst = instancesById.get(instId);
        if (inst == null) return;
        inst.getActiveMobIds().remove(victim.getUniqueId());
        if (inst.getBossEntityId() != null && inst.getBossEntityId().equals(victim.getUniqueId())) {
            inst.setState(DungeonState.CLEARED);
            bossController.cleanupInstance(instId);
            Title title = Title.title(
                    BaseMenu.colorizeItemText("&6&l地牢通關！"),
                    BaseMenu.colorizeItemText("&a請開啟後方寶箱並點擊紫色出口方塊返回"),
                    Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(3000), Duration.ofMillis(500))
            );
            for (UUID memberId : inst.getMembers()) {
                Player p = Bukkit.getPlayer(memberId);
                if (p != null && p.isOnline()) {
                    p.showTitle(title);
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.0f);
                }
            }
        }
    }

    // ==================== 個人化戰利品箱（不與其他隊友衝突） ====================

    public void openPersonalLootChest(Player player, DungeonInstance inst, int x, int y, int z) {
        if (!inst.markLootOpened(player.getUniqueId(), x, y, z)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[地牢] 你已經開啟過這個個人戰利品箱了。"));
            return;
        }
        Inventory chestInv = Bukkit.createInventory(null, 27, BaseMenu.colorizeItemText("&6&l個人地牢戰利品箱"));
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int bonus = inst.getDifficulty().lootTierBonus();

        chestInv.setItem(10, new ItemStack(Material.AMETHYST_SHARD, 2 + rng.nextInt(3) + bonus));
        chestInv.setItem(11, new ItemStack(Material.EXPERIENCE_BOTTLE, 4 + rng.nextInt(5) + bonus * 2));
        chestInv.setItem(12, new ItemStack(Material.LAPIS_LAZULI, 6 + rng.nextInt(8)));
        chestInv.setItem(14, new ItemStack(Material.GOLDEN_APPLE, 1 + rng.nextInt(2)));

        AffixManager affixMgr = plugin.getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            DungeonModels.BossDef bDef = inst.getBossId() != null ? config.getBoss(inst.getBossId()) : null;
            LootBias bias = bDef != null ? bDef.lootBias() : LootBias.MELEE;
            Material eqMat = switch (bias) {
                case MELEE -> rng.nextBoolean() ? Material.DIAMOND_SWORD : Material.DIAMOND_AXE;
                case ARMOR_GEM -> rng.nextBoolean() ? Material.DIAMOND_CHESTPLATE : Material.DIAMOND_LEGGINGS;
                case RANGED_RELIC -> rng.nextBoolean() ? Material.BOW : Material.CROSSBOW;
            };
            ItemStack gear = new ItemStack(eqMat, 1);
            EquipCategory cat = EquipCategory.classify(gear, affixMgr.getConfig().getSlimefunWhitelist());
            if (cat != null) {
                AffixData data = AffixItemCodec.rollDeterministic(
                        rng.nextLong(), cat, eqMat, affixMgr.getConfig(), 1.2 + bonus * 0.6, 1 + bonus
                );
                affixMgr.getCodec().write(gear, data);
                affixMgr.syncItemAttributesAndLore(gear);
                chestInv.setItem(13, gear);
            }
            GemType gemType = GemType.values()[rng.nextInt(GemType.values().length)];
            GemPurity purity = GemPurity.values()[Math.min(GemPurity.values().length - 1, 1 + rng.nextInt(2 + Math.min(2, bonus)))];
            chestInv.setItem(15, affixMgr.getGemCodec().createGem(gemType, purity, 1));
        }

        // 機率產出 SFU 特殊附魔書（隨難度提高機率，高難度直接出高階書）
        var sem = plugin.getSpecialEnchantManager();
        if (sem != null && sem.isFeatureEnabled()) {
            double bookChance = Math.min(0.85, 0.35 + bonus * 0.15);
            if (rng.nextDouble() < bookChance) {
                boolean advanced = bonus >= 2;
                boolean bedrockCompact = plugin.getBedrockFormManager() != null
                        && plugin.getBedrockFormManager().isAvailableFor(player);
                chestInv.setItem(16, sem.rollSpecialBook(advanced, false, bedrockCompact));
            }
        }

        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.8f, 1.1f);
        player.openInventory(chestInv);
    }

    private long remainingCooldownSeconds(UUID playerId) {
        Long until = cooldownUntilMillis.get(playerId);
        if (until == null) return 0L;
        long left = until - System.currentTimeMillis();
        return left > 0L ? (left + 999L) / 1000L : 0L;
    }

    private static int countPlainMaterial(Player player, Material mat) {
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (s != null && s.getType() == mat && !s.hasItemMeta()) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private static void consumePlainMaterial(Player player, Material mat, int amount) {
        int remain = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remain > 0; i++) {
            ItemStack s = contents[i];
            if (s == null || s.getType() != mat || s.hasItemMeta()) continue;
            int take = Math.min(remain, s.getAmount());
            if (take >= s.getAmount()) {
                contents[i] = null;
            } else {
                s.setAmount(s.getAmount() - take);
            }
            remain -= take;
        }
        player.getInventory().setStorageContents(contents);
    }
}
