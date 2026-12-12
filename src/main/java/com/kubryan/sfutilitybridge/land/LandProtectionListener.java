package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.github.thebusybiscuit.slimefun4.api.events.AndroidMineEvent;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Ambient;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Vehicle;
import org.bukkit.entity.Villager;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.WaterMob;
import org.bukkit.entity.Wither;
import org.bukkit.entity.WitherSkull;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockDispenseEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFertilizeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.EntityBlockFormEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.AreaEffectCloudApplyEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地第一階段核心保護監聽器 + 進出領地 ActionBar 提示。
 */
public final class LandProtectionListener implements Listener {

    private static final long NOTIFY_COOLDOWN_MS = 1500L;

    private static final Set<Material> USE_BLOCKS = EnumSet.of(
            Material.LEVER,
            Material.REPEATER,
            Material.COMPARATOR,
            Material.NOTE_BLOCK,
            Material.DAYLIGHT_DETECTOR,
            Material.BELL,
            Material.ANVIL,
            Material.CHIPPED_ANVIL,
            Material.DAMAGED_ANVIL,
            Material.CRAFTING_TABLE,
            Material.ENCHANTING_TABLE,
            Material.GRINDSTONE,
            Material.LOOM,
            Material.SMITHING_TABLE,
            Material.STONECUTTER,
            Material.CARTOGRAPHY_TABLE,
            Material.BEACON,
            Material.RESPAWN_ANCHOR,
            Material.LODESTONE,
            Material.JUKEBOX,
            Material.LECTERN,
            Material.CHISELED_BOOKSHELF,
            Material.DECORATED_POT,
            Material.COMPOSTER,
            Material.CAULDRON,
            Material.WATER_CAULDRON,
            Material.LAVA_CAULDRON,
            Material.POWDER_SNOW_CAULDRON,
            Material.TNT,
            Material.DRAGON_EGG,
            Material.CAKE,
            Material.SWEET_BERRY_BUSH,
            Material.CAVE_VINES,
            Material.CAVE_VINES_PLANT,
            Material.BEEHIVE,
            Material.BEE_NEST,
            Material.FLOWER_POT
    );

    private final SFUtilityBridge plugin;
    private final ClaimManager claimManager;
    private final SelectionManager selectionManager;
    private final Map<UUID, Long> lastDenyNotifyMs = new ConcurrentHashMap<>();

    public LandProtectionListener(
            SFUtilityBridge plugin,
            ClaimManager claimManager,
            SelectionManager selectionManager
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimManager = Objects.requireNonNull(claimManager, "claimManager");
        this.selectionManager = Objects.requireNonNull(selectionManager, "selectionManager");
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Block block = event.getBlock();
        Claim claim = claimManager.getClaimAt(block.getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        boolean isSfBlock = isSlimefunBlock(block);
        LandFlag requiredFlag = isSfBlock ? LandFlag.SF_MACHINE_BREAK : LandFlag.DESTROY;
        if (!canBreakOrPlace(player, claim, requiredFlag)) {
            event.setCancelled(true);
            notifyDenied(
                    player,
                    isSfBlock ? "messages.land-deny-sf-break" : "messages.land-deny-break",
                    isSfBlock ? "&c你沒有權限破壞此領地內的黏液科技機器。" : "&c你沒有權限在此領地破壞方塊。"
            );
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Claim claim = claimManager.getClaimAt(event.getBlockPlaced().getLocation());
        if (claim != null && !canBreakOrPlace(player, claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-place", "&c你沒有權限在此領地放置方塊。");
            return;
        }
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (BlockState state : multi.getReplacedBlockStates()) {
                Claim stateClaim = claimManager.getClaimAt(state.getLocation());
                if (stateClaim != null && !canBreakOrPlace(player, stateClaim, LandFlag.PLACE)) {
                    event.setCancelled(true);
                    notifyDenied(player, "messages.land-deny-place", "&c你沒有權限在此領地放置方塊。");
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Action action = event.getAction();
        Block block = event.getClickedBlock();
        if (block == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(block.getLocation());
        if (claim == null) {
            return;
        }

        Player player = event.getPlayer();
        Material type = block.getType();
        FlagResolver resolver = claimManager.flagResolver();

        // 左鍵龍蛋瞬移防堵
        if (action == Action.LEFT_CLICK_BLOCK) {
            if (type == Material.DRAGON_EGG && !canBreakOrPlace(player, claim, LandFlag.DESTROY)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-break", "&c你沒有權限移動此領地內的龍蛋。");
            }
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.PHYSICAL) {
            return;
        }

        // 0. Slimefun 放置機器／方塊（涵蓋頭顱型發電機、電容、Networks 節點、無線收發器等）
        if (action == Action.RIGHT_CLICK_BLOCK && isSlimefunBlock(block)) {
            if (!resolver.isAllowed(player, claim, LandFlag.SF_MACHINE_USE)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-sf-use", "&c你沒有權限操作此領地內的黏液科技機器。");
            }
            return;
        }

        // 1. 床
        if (Tag.BEDS.isTagged(type)) {
            if (!resolver.isAllowed(player, claim, LandFlag.BED)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-bed", "&c你沒有權限使用此領地的床。");
            }
            return;
        }

        // 2. 容器（箱子、木桶、熔爐、漏斗、界伏盒等）
        if (block.getState() instanceof InventoryHolder) {
            if (!resolver.isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-container", "&c你沒有權限開啟此領地的容器。");
            }
            return;
        }

        // 3. 細項機關 Flag（門、按鈕、拉桿、鐵砧、烽火台），未單獨設定時回退至 USE
        if (Tag.DOORS.isTagged(type) || Tag.TRAPDOORS.isTagged(type) || Tag.FENCE_GATES.isTagged(type)) {
            if (!canUseSubFlag(player, claim, LandFlag.DOOR)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-door", "&c你沒有權限開關此領地的門與柵欄門。");
            }
            return;
        }
        if (Tag.BUTTONS.isTagged(type) || Tag.PRESSURE_PLATES.isTagged(type)) {
            if (!canUseSubFlag(player, claim, LandFlag.BUTTON)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-button", "&c你沒有權限操作此領地的按鈕或壓力板。");
            }
            return;
        }
        if (type == Material.LEVER) {
            if (!canUseSubFlag(player, claim, LandFlag.LEVER)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-lever", "&c你沒有權限操作此領地的拉桿。");
            }
            return;
        }
        if (Tag.ANVIL.isTagged(type)) {
            if (!canUseSubFlag(player, claim, LandFlag.ANVIL)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-anvil", "&c你沒有權限使用此領地的鐵砧。");
            }
            return;
        }
        if (type == Material.BEACON) {
            if (!canUseSubFlag(player, claim, LandFlag.BEACON)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-beacon", "&c你沒有權限操作此領地的烽火台。");
            }
            return;
        }

        // 4. 其他一般互動方塊（工作台、TNT、蛋糕、莓果、蜂箱、告示牌等）
        if (isUsableBlock(type) || Tag.SIGNS.isTagged(type) || Tag.ALL_HANGING_SIGNS.isTagged(type)) {
            if (!resolver.isAllowed(player, claim, LandFlag.USE)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-use", "&c你沒有權限與此領地的方塊互動。");
            }
            return;
        }

        // 4. 右鍵工具改動方塊（斧頭剝皮／刮銅、鋤頭翻土、鏟子草徑／滅營火、打火石、蜂蠟、剪刀、骨粉）
        if (action == Action.RIGHT_CLICK_BLOCK && isWorldModifyingHandItem(event.getItem())) {
            if (!canBreakOrPlace(player, claim, LandFlag.PLACE)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-place", "&c你沒有權限修改此領地的方塊。");
            }
        }
    }

    // =========================================================================
    // 爆炸保護（苦力怕、TNT、凋零、地獄幽靈、終界水晶、床／重生錨爆炸）與環境保護
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        event.blockList().removeIf(block -> {
            Claim claim = claimManager.getClaimAt(block.getLocation());
            return claim != null && !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        event.blockList().removeIf(block -> {
            Claim claim = claimManager.getClaimAt(block.getLocation());
            return claim != null && !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE)) {
                event.setCancelled(true);
            }
            return;
        }
        if (event instanceof HangingBreakByEntityEvent byEntity) {
            Entity remover = byEntity.getRemover();
            if (remover instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                remover = shooter;
            }
            if (remover instanceof Player player) {
                if (!canBreakOrPlace(player, claim, LandFlag.DESTROY)) {
                    event.setCancelled(true);
                    notifyDenied(player, "messages.land-deny-break", "&c你沒有權限在此領地破壞裝飾與展示框。");
                }
            } else if (!resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity victim = event.getEntity();
        Claim claim = claimManager.getClaimAt(victim.getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();

        // 保護領地內盔甲座、展示框、畫作、玩家與友善動物不受爆炸傷害
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            boolean expDenied = !resolver.resolveEnvironmentFlag(claim, LandFlag.EXPLOSION_DAMAGE);
            if (victim instanceof ArmorStand || victim instanceof Hanging) {
                if (expDenied) {
                    event.setCancelled(true);
                    return;
                }
            } else if (victim instanceof Player) {
                if (expDenied || !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                    event.setCancelled(true);
                    return;
                }
            } else if (isFriendlyMob(victim)) {
                if (expDenied || !resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE)) {
                    event.setCancelled(true);
                    return;
                }
            }
        }

        // 玩家摔落傷害與非 PvP 環境傷害保護（保留 /kill 與虛空）
        if (victim instanceof Player && cause != EntityDamageEvent.DamageCause.KILL && cause != EntityDamageEvent.DamageCause.VOID) {
            if (cause == EntityDamageEvent.DamageCause.FALL && !resolver.resolveEnvironmentFlag(claim, LandFlag.FALL_DAMAGE)) {
                event.setCancelled(true);
                return;
            }
            boolean isPvpHit = (event instanceof EntityDamageByEntityEvent byE)
                    && resolvePlayerAttacker(byE.getDamager()) != null
                    && !victim.equals(resolvePlayerAttacker(byE.getDamager()));
            if (!isPvpHit && !resolver.resolveEnvironmentFlag(claim, LandFlag.DAMAGE)) {
                event.setCancelled(true);
                return;
            }
        }

        if (!(event instanceof EntityDamageByEntityEvent byEntity)) {
            return;
        }
        Player attacker = resolvePlayerAttacker(byEntity.getDamager());
        if (attacker == null) {
            return;
        }

        // PvP 保護
        if (victim instanceof Player && !victim.equals(attacker)) {
            if (!resolver.isAdminBypass(attacker) && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                event.setCancelled(true);
                notifyDenied(attacker, "messages.land-deny-pvp", "&c此領地禁止玩家對戰（PvP）。");
            }
            return;
        }

        // 友好動物／村民／馴養／功能生物保護
        if (isFriendlyMob(victim)) {
            if (!resolver.isAllowed(attacker, claim, LandFlag.ANIMAL_DAMAGE)) {
                event.setCancelled(true);
                notifyDenied(attacker, "messages.land-deny-animal", "&c你沒有權限攻擊此領地內的友善生物。");
            }
            return;
        }

        // 盔甲座、展示框（含左鍵取出物品）、畫作與終界水晶保護
        if ((victim instanceof ArmorStand || victim instanceof Hanging || victim instanceof EnderCrystal)
                && !canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的展示框或裝飾實體。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (event.getBlock().getType() == Material.FARMLAND) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.CROP_TRAMPLE)) {
                event.setCancelled(true);
            }
            return;
        }
        // 投射物（如火焰箭引燃營火／TNT 或三叉戟）由玩家射出時依破壞權限判定
        Entity entity = event.getEntity();
        if (entity instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            if (!canBreakOrPlace(shooter, claim, LandFlag.DESTROY)) {
                event.setCancelled(true);
            }
            return;
        }
        // 僅阻擋具破壞性的敵對生物改動領地方塊（依 MOB_GRIEF 判定，不干擾沙子／礫石／鐵砧落地、羊吃草、村民農田）
        if (isGriefingMob(entity)) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.MOB_GRIEF)) {
                event.setCancelled(true);
            }
        }
    }

    private static boolean isGriefingMob(Entity entity) {
        return entity instanceof Enderman
                || entity instanceof Wither
                || entity instanceof WitherSkull
                || entity instanceof EnderDragon
                || entity instanceof Ravager
                || entity instanceof Silverfish
                || entity instanceof Zombie
                || entity instanceof Vindicator;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        if (event.getSource().getType() == Material.FIRE) {
            if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
                event.setCancelled(true);
            }
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLeavesDecay(LeavesDecayEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.LEAF_DECAY)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockForm(BlockFormEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Material formed = event.getNewState().getType();
        if (formed != Material.ICE && formed != Material.FROSTED_ICE && formed != Material.SNOW) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ICE_FORM)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityBlockForm(EntityBlockFormEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        if (!(event.getEntity() instanceof Snowman)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SNOW_TRAIL)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Material mat = event.getBlock().getType();
        if (mat != Material.ICE && mat != Material.FROSTED_ICE && mat != Material.SNOW && mat != Material.SNOW_BLOCK) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ICE_MELT)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFoodLevel() >= player.getFoodLevel()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.HUNGER)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getEntity();
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim == null) {
            return;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.resolveEnvironmentFlag(claim, LandFlag.KEEP_INVENTORY)) {
            event.setKeepInventory(true);
            event.getDrops().clear();
        }
        if (resolver.resolveEnvironmentFlag(claim, LandFlag.KEEP_EXP)) {
            event.setKeepLevel(true);
            event.setDroppedExp(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFluidFlow(BlockFromToEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim toClaim = claimManager.getClaimAt(event.getToBlock().getLocation());
        if (toClaim == null) {
            return;
        }
        Claim fromClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (isSameClaim(fromClaim, toClaim)) {
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(toClaim, LandFlag.FLUID_FLOW)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim pistonClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        for (Block moved : event.getBlocks()) {
            Claim movedClaim = claimManager.getClaimAt(moved.getLocation());
            if (movedClaim != null && !isSameClaim(pistonClaim, movedClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(movedClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
            Block dest = moved.getRelative(event.getDirection());
            Claim destClaim = claimManager.getClaimAt(dest.getLocation());
            if (destClaim != null && !isSameClaim(pistonClaim, destClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(destClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim pistonClaim = claimManager.getClaimAt(event.getBlock().getLocation());
        for (Block moved : event.getBlocks()) {
            Claim movedClaim = claimManager.getClaimAt(moved.getLocation());
            if (movedClaim != null && !isSameClaim(pistonClaim, movedClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(movedClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
            Block dest = moved.getRelative(event.getDirection());
            Claim destClaim = claimManager.getClaimAt(dest.getLocation());
            if (destClaim != null && !isSameClaim(pistonClaim, destClaim)
                    && !claimManager.flagResolver().resolveEnvironmentFlag(destClaim, LandFlag.PISTON_PUSH)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // =========================================================================
    // 桶類、點火、發射器、實體互動、藥水、載具、掉落物與生物生成保護
    // =========================================================================

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地傾倒液體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !canBreakOrPlace(event.getPlayer(), claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-break", "&c你沒有權限在此領地舀取液體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBucketEntity(PlayerBucketEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(event.getPlayer(), claim, LandFlag.USE)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-use", "&c你沒有權限捕撈此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player != null) {
            if (!canIgnite(player, claim)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-ignite", "&c你沒有權限在此領地點火。");
            }
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.FIRE_SPREAD)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDispense(BlockDispenseEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Block source = event.getBlock();
        if (!(source.getBlockData() instanceof Directional directional)) {
            return;
        }
        Block target = source.getRelative(directional.getFacing());
        Claim targetClaim = claimManager.getClaimAt(target.getLocation());
        if (targetClaim == null) {
            return;
        }
        Claim sourceClaim = claimManager.getClaimAt(source.getLocation());
        if (isSameClaim(sourceClaim, targetClaim)) {
            return;
        }
        if (!claimManager.flagResolver().resolveEnvironmentFlag(targetClaim, LandFlag.FLUID_FLOW)
                || !claimManager.flagResolver().resolveEnvironmentFlag(targetClaim, LandFlag.EXPLOSION_DAMAGE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockFertilize(BlockFertilizeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        event.getBlocks().removeIf(state -> {
            Claim claim = claimManager.getClaimAt(state.getLocation());
            if (claim == null) {
                return false;
            }
            return player != null
                    ? !canBreakOrPlace(player, claim, LandFlag.PLACE)
                    : !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.PLACE);
        });
        if (event.getBlocks().isEmpty()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim originClaim = claimManager.getClaimAt(event.getLocation());
        Player player = event.getPlayer();
        event.getBlocks().removeIf(state -> {
            Claim stateClaim = claimManager.getClaimAt(state.getLocation());
            if (stateClaim == null || isSameClaim(originClaim, stateClaim)) {
                return false;
            }
            return player == null || !canBreakOrPlace(player, stateClaim, LandFlag.PLACE);
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限編輯此領地內的告示牌。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onArmorStandManipulate(PlayerArmorStandManipulateEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getRightClicked().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(event.getPlayer(), claim, LandFlag.CONTAINER)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-container", "&c你沒有權限拿取或更動此領地的盔甲座裝備。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity target = event.getRightClicked();
        Claim claim = claimManager.getClaimAt(target.getLocation());
        if (claim == null) {
            return;
        }
        Player player = event.getPlayer();
        if (target instanceof ItemFrame || target instanceof ArmorStand) {
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-container", "&c你沒有權限操作此領地的展示框或盔甲座。");
            }
            return;
        }
        if (target instanceof AbstractVillager) {
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.TRADE)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-trade", "&c你沒有權限與此領地內的村民交易。");
            }
            return;
        }
        if (target instanceof InventoryHolder) {
            if (!claimManager.flagResolver().isAllowed(player, claim, LandFlag.CONTAINER)) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-container", "&c你沒有權限開啟此領地內的容器載具或背包。");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        if (!claimManager.settings().isEnabled() || event.getPlayer() == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
        if (claim != null && !canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地放置實體。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onHangingPlace(HangingPlaceEvent event) {
        if (!claimManager.settings().isEnabled() || event.getPlayer() == null) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !canBreakOrPlace(event.getPlayer(), claim, LandFlag.PLACE)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-place", "&c你沒有權限在此領地放置畫作或展示框。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getVehicle().getLocation());
        if (claim == null) {
            return;
        }
        Player attacker = resolvePlayerAttacker(event.getAttacker());
        if (attacker != null && !canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getVehicle().getLocation());
        if (claim == null) {
            return;
        }
        Player attacker = resolvePlayerAttacker(event.getAttacker());
        if (attacker != null && !canBreakOrPlace(attacker, claim, LandFlag.DESTROY)) {
            event.setCancelled(true);
            notifyDenied(attacker, "messages.land-deny-break", "&c你沒有權限破壞此領地內的載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()
                && Objects.equals(from.getWorld(), to.getWorld())) {
            return;
        }
        Claim toClaim = claimManager.getClaimAt(to);
        if (toClaim == null) {
            return;
        }
        Claim fromClaim = claimManager.getClaimAt(from);
        if (isSameClaim(fromClaim, toClaim)) {
            return;
        }
        Vehicle vehicle = event.getVehicle();
        for (Entity passenger : vehicle.getPassengers()) {
            if (passenger instanceof Player player
                    && !claimManager.flagResolver().isAllowed(player, toClaim, LandFlag.MOVE)) {
                vehicle.eject();
                player.teleport(from);
                notifyDenied(player, "messages.land-deny-move", "&c你沒有權限騎乘載具進入領地 &f" + toClaim.name() + "&c。");
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerLeash(PlayerLeashEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !canUseSubFlag(event.getPlayer(), claim, LandFlag.LEASH)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-leash", "&c你沒有權限牽走此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerShear(PlayerShearEntityEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getEntity().getLocation());
        if (claim != null && !canUseSubFlag(event.getPlayer(), claim, LandFlag.SHEAR)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-shear", "&c你沒有權限修剪此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onEntityMount(EntityMountEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getMount().getLocation());
        if (claim != null && !canUseSubFlag(player, claim, LandFlag.RIDING)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-riding", "&c你沒有權限騎乘此領地內的生物或載具。");
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Entity caught = event.getCaught();
        if (caught == null || caught instanceof org.bukkit.entity.Item) {
            return;
        }
        Claim claim = claimManager.getClaimAt(caught.getLocation());
        if (claim != null && !canUseSubFlag(event.getPlayer(), claim, LandFlag.HOOK)) {
            event.setCancelled(true);
            notifyDenied(event.getPlayer(), "messages.land-deny-hook", "&c你沒有權限用釣竿勾拉此領地內的生物。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPotionSplash(PotionSplashEvent event) {
        if (!claimManager.settings().isEnabled() || !hasHarmfulEffect(event.getPotion().getEffects())) {
            return;
        }
        Player thrower = (event.getPotion().getShooter() instanceof Player p) ? p : null;
        FlagResolver resolver = claimManager.flagResolver();
        for (LivingEntity target : event.getAffectedEntities()) {
            Claim claim = claimManager.getClaimAt(target.getLocation());
            if (claim == null) {
                continue;
            }
            if (target instanceof Player && !target.equals(thrower)) {
                if ((thrower == null || !resolver.isAdminBypass(thrower))
                        && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP)) {
                    event.setIntensity(target, 0.0);
                }
            } else if (isFriendlyMob(target)) {
                boolean allowed = (thrower != null)
                        ? resolver.isAllowed(thrower, claim, LandFlag.ANIMAL_DAMAGE)
                        : resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE);
                if (!allowed) {
                    event.setIntensity(target, 0.0);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAreaEffectCloudApply(AreaEffectCloudApplyEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        boolean harmful = hasHarmfulEffect(event.getEntity().getCustomEffects());
        if (!harmful && event.getEntity().getBasePotionType() != null) {
            harmful = hasHarmfulEffect(event.getEntity().getBasePotionType().getPotionEffects());
        }
        if (!harmful) {
            return;
        }
        Player source = (event.getEntity().getSource() instanceof Player p) ? p : null;
        FlagResolver resolver = claimManager.flagResolver();
        event.getAffectedEntities().removeIf(target -> {
            Claim claim = claimManager.getClaimAt(target.getLocation());
            if (claim == null) {
                return false;
            }
            if (target instanceof Player && !target.equals(source)) {
                return (source == null || !resolver.isAdminBypass(source))
                        && !resolver.resolveEnvironmentFlag(claim, LandFlag.PVP);
            }
            if (isFriendlyMob(target)) {
                return (source != null)
                        ? !resolver.isAllowed(source, claim, LandFlag.ANIMAL_DAMAGE)
                        : !resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_DAMAGE);
            }
            return false;
        });
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onItemPickup(EntityPickupItemEvent event) {
        if (!claimManager.settings().isEnabled() || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getItem().getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.ITEM_PICKUP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onItemDrop(PlayerDropItemEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        Claim claim = claimManager.getClaimAt(player.getLocation());
        if (claim != null && !claimManager.flagResolver().isAllowed(player, claim, LandFlag.ITEM_DROP)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-drop", "&c此領地禁止丟棄物品。");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.CUSTOM || reason == CreatureSpawnEvent.SpawnReason.COMMAND) {
            return;
        }
        Claim claim = claimManager.getClaimAt(event.getLocation());
        if (claim == null) {
            return;
        }
        Entity entity = event.getEntity();
        FlagResolver resolver = claimManager.flagResolver();
        if (entity instanceof Monster) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.MONSTER_SPAWN)) {
                event.setCancelled(true);
            }
        } else if (entity instanceof Animals || entity instanceof WaterMob || entity instanceof Ambient) {
            if (!resolver.resolveEnvironmentFlag(claim, LandFlag.ANIMAL_SPAWN)) {
                event.setCancelled(true);
            }
        }
    }

    /**
     * 供 Slimefun 存在時註冊 Android 採礦領地防護監聽器（實裝 SF_ANDROID 旗標）。
     */
    public Listener createSlimefunListener() {
        return new Listener() {
            @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
            public void onAndroidMine(AndroidMineEvent event) {
                if (!claimManager.settings().isEnabled()) {
                    return;
                }
                Claim claim = claimManager.getClaimAt(event.getBlock().getLocation());
                if (claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SF_ANDROID)) {
                    event.setCancelled(true);
                }
            }
        };
    }

    private static boolean isSlimefunBlock(Block block) {
        if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return false;
        }
        try {
            return BlockStorage.check(block) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isFriendlyMob(Entity entity) {
        return entity instanceof Animals
                || entity instanceof Villager
                || entity instanceof Tameable
                || entity instanceof IronGolem
                || entity instanceof Snowman
                || entity instanceof Allay
                || entity instanceof WanderingTrader
                || entity instanceof WaterMob;
    }

    private static boolean isWorldModifyingHandItem(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material mat = item.getType();
        String name = mat.name();
        return name.endsWith("_AXE")
                || name.endsWith("_HOE")
                || name.endsWith("_SHOVEL")
                || mat == Material.FLINT_AND_STEEL
                || mat == Material.FIRE_CHARGE
                || mat == Material.BONE_MEAL
                || mat == Material.HONEYCOMB
                || mat == Material.SHEARS;
    }

    private static boolean hasHarmfulEffect(java.util.Collection<PotionEffect> effects) {
        if (effects == null || effects.isEmpty()) {
            return false;
        }
        for (PotionEffect eff : effects) {
            PotionEffectType type = eff.getType();
            if (type.equals(PotionEffectType.INSTANT_DAMAGE)
                    || type.equals(PotionEffectType.POISON)
                    || type.equals(PotionEffectType.WITHER)
                    || type.equals(PotionEffectType.SLOWNESS)
                    || type.equals(PotionEffectType.WEAKNESS)
                    || type.equals(PotionEffectType.BLINDNESS)
                    || type.equals(PotionEffectType.MINING_FATIGUE)
                    || type.equals(PotionEffectType.HUNGER)
                    || type.equals(PotionEffectType.LEVITATION)
                    || type.equals(PotionEffectType.DARKNESS)) {
                return true;
            }
        }
        return false;
    }

    private Player resolvePlayerAttacker(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        // 僅在跨 X/Z 方塊座標或切換世界時才查表
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()
                && Objects.equals(from.getWorld(), to.getWorld())) {
            return;
        }

        Claim fromClaim = claimManager.getClaimAt(from);
        Claim toClaim = claimManager.getClaimAt(to);
        if (isSameClaim(fromClaim, toClaim)) {
            return;
        }

        Player player = event.getPlayer();
        if (toClaim != null && !claimManager.flagResolver().isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-move", "&c你沒有權限進入領地 &f" + toClaim.name() + "&c。");
            return;
        }

        if (toClaim != null) {
            String ownerName = resolveOwnerName(toClaim.owner());
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&a進入領地：&f" + toClaim.name() + " &7(" + ownerName + ")"
            ));
        } else if (fromClaim != null) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&7已離開領地：&f" + fromClaim.name()
            ));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        if (!claimManager.settings().isEnabled()) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Player player = event.getPlayer();
        FlagResolver resolver = claimManager.flagResolver();
        Claim fromClaim = claimManager.getClaimAt(event.getFrom());
        Claim toClaim = claimManager.getClaimAt(to);

        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) {
            if ((toClaim != null && !resolver.isAllowed(player, toClaim, LandFlag.ENDER_PEARL))
                    || (fromClaim != null && !resolver.isAllowed(player, fromClaim, LandFlag.ENDER_PEARL))) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-ender-pearl", "&c此領地禁止使用終界珍珠傳送。");
                return;
            }
        } else if (cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) {
            if ((toClaim != null && !resolver.isAllowed(player, toClaim, LandFlag.CHORUS_FRUIT))
                    || (fromClaim != null && !resolver.isAllowed(player, fromClaim, LandFlag.CHORUS_FRUIT))) {
                event.setCancelled(true);
                notifyDenied(player, "messages.land-deny-chorus-fruit", "&c此領地禁止使用歌萊果傳送。");
                return;
            }
        }

        if (toClaim == null) {
            return;
        }

        if (!resolver.isAllowed(player, toClaim, LandFlag.TP)
                || !resolver.isAllowed(player, toClaim, LandFlag.MOVE)) {
            event.setCancelled(true);
            notifyDenied(player, "messages.land-deny-tp", "&c你沒有權限傳送至領地 &f" + toClaim.name() + "&c。");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        lastDenyNotifyMs.remove(event.getPlayer().getUniqueId());
    }

    /**
     * 若針對特定玩家或領地明確設定了 DESTROY/PLACE，優先以該細項為準；否則參考總開關 BUILD。
     */
    private boolean canBreakOrPlace(Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.BUILD)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    /**
     * 若針對特定玩家或領地明確設定了細項互動 Flag（DOOR / BUTTON / LEVER / ANVIL / BEACON / SHEAR / LEASH / RIDING / HOOK），
     * 優先以該細項為準；否則相容舊領地回退至總開關 USE。
     */
    private boolean canUseSubFlag(Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.USE)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    private boolean canIgnite(Player player, Claim claim) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasIgniteOverride = claim.getPlayerFlag(uuid, LandFlag.IGNITE) != FlagState.INHERIT
                || claim.getClaimFlag(LandFlag.IGNITE) != FlagState.INHERIT;
        if (hasIgniteOverride) {
            return resolver.isAllowed(player, claim, LandFlag.IGNITE);
        }
        return canBreakOrPlace(player, claim, LandFlag.PLACE);
    }

    private boolean isUsableBlock(Material type) {
        return USE_BLOCKS.contains(type)
                || Tag.DOORS.isTagged(type)
                || Tag.TRAPDOORS.isTagged(type)
                || Tag.FENCE_GATES.isTagged(type)
                || Tag.BUTTONS.isTagged(type)
                || Tag.PRESSURE_PLATES.isTagged(type);
    }

    private boolean isSameClaim(Claim a, Claim b) {
        if (a == b) {
            return true;
        }
        return a != null && b != null && a.id().equals(b.id());
    }

    private String resolveOwnerName(UUID ownerUuid) {
        OfflinePlayer offline = Bukkit.getOfflinePlayer(ownerUuid);
        String name = offline.getName();
        return (name != null && !name.isBlank()) ? name : "未知玩家";
    }

    private void notifyDenied(Player player, String path, String defaultMsg) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long last = lastDenyNotifyMs.get(uuid);
        if (last != null && (now - last) < NOTIFY_COOLDOWN_MS) {
            return;
        }
        lastDenyNotifyMs.put(uuid, now);
        BaseMenu.sendConfigMessage(plugin, player, path, defaultMsg);
    }
}