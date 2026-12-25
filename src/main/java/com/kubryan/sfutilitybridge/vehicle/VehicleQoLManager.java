package com.kubryan.sfutilitybridge.vehicle;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Rail;
import org.bukkit.block.data.type.RedstoneRail;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vehicle;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;

/**
 * 載具體驗優化模組（#7）：
 * <ul>
 *     <li><b>載具直接回包</b>：生存／冒險玩家破壞船隻或空礦車時直接放進背包（滿格才掉在腳邊），避免沉入深海或岩漿；含物品的儲物船／儲物礦車維持原版掉落防止遺失或複製。</li>
 *     <li><b>銅／金塊高速鐵軌</b>：玩家乘坐礦車駛過下方為銅塊（預設 1.5×）或金塊（預設 2.0×）的充能動力鐵軌時自動提速；直線普通鐵軌維持巡航，提前 2 格偵測轉彎／上下坡／未充能煞車軌自動降回原版安全速（0.4）防脫軌。</li>
 * </ul>
 */
public final class VehicleQoLManager implements Listener, BridgeModule {

    public static final double VANILLA_MINECART_MAX_SPEED = 0.4D;

    public enum BoostTier {
        NONE,
        COPPER,
        GOLD
    }

    private final SFUtilityBridge plugin;

    private volatile boolean enabled;
    private volatile boolean pickupToInventory;
    private volatile boolean highSpeedRailsEnabled;
    private volatile boolean requirePlayerPassenger;
    private volatile double copperMultiplier;
    private volatile double goldMultiplier;

    public VehicleQoLManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    @Override
    public String id() {
        return "vehicle-qol";
    }

    @Override
    public String displayName() {
        return "載具與高速鐵軌優化";
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("vehicle-qol.enabled", true);
        this.pickupToInventory = plugin.getConfig().getBoolean("vehicle-qol.pickup-to-inventory", true);
        this.highSpeedRailsEnabled = plugin.getConfig().getBoolean("vehicle-qol.high-speed-rails.enabled", true);
        this.requirePlayerPassenger = plugin.getConfig().getBoolean("vehicle-qol.high-speed-rails.require-player-passenger", true);
        this.copperMultiplier = clampMultiplier(plugin.getConfig().getDouble("vehicle-qol.high-speed-rails.copper-multiplier", 1.5D));
        this.goldMultiplier = clampMultiplier(plugin.getConfig().getDouble("vehicle-qol.high-speed-rails.gold-multiplier", 2.0D));
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isPickupToInventoryEnabled() {
        return enabled && pickupToInventory;
    }

    public boolean isHighSpeedRailsEnabled() {
        return enabled && highSpeedRailsEnabled;
    }

    public double getCopperMultiplier() {
        return copperMultiplier;
    }

    public double getGoldMultiplier() {
        return goldMultiplier;
    }

    // =========================================================================
    // 1. 破壞船隻／礦車直接進背包（防沉海、防掉岩漿、防容器複製）
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!enabled || !pickupToInventory) {
            return;
        }
        if (!(event.getAttacker() instanceof Player player)) {
            return;
        }
        GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        Vehicle vehicle = event.getVehicle();
        if (!vehicle.isValid() || vehicle.isDead()) {
            return;
        }
        if (!(vehicle instanceof Boat) && !(vehicle instanceof Minecart)) {
            return;
        }

        // 若為儲物船／儲物礦車／漏斗礦車且內部尚有物品，交由原版正常爆落，絕不冒遺失或複製風險
        if (vehicle instanceof InventoryHolder holder && !holder.getInventory().isEmpty()) {
            return;
        }

        String matName = resolveVehicleDropMaterialName(vehicle.getType().name());
        if (matName == null) {
            return;
        }
        Material dropMat = Material.matchMaterial(matName);
        if (dropMat == null || !dropMat.isItem() || dropMat.isAir()) {
            return;
        }

        event.setCancelled(true);
        ItemStack item = new ItemStack(dropMat, 1);
        if (vehicle.customName() != null) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(vehicle.customName());
                item.setItemMeta(meta);
            }
        }

        vehicle.eject();
        vehicle.remove();

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
        if (!overflow.isEmpty()) {
            Location safeLoc = player.getLocation().add(0, 0.2, 0);
            for (ItemStack left : overflow.values()) {
                player.getWorld().dropItemNaturally(safeLoc, left);
            }
            player.sendActionBar(BaseMenu.colorizeItemText("&e背包已滿，載具已安全掉落於你腳邊。"));
        } else {
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.55f, 1.35f);
        }
    }

    // =========================================================================
    // 2. 銅／金塊高速鐵軌（含前方 2 格過彎／坡度自動預判降速）
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL)
    public void onVehicleMove(VehicleMoveEvent event) {
        if (!enabled || !highSpeedRailsEnabled) {
            return;
        }
        if (!(event.getVehicle() instanceof Minecart cart)) {
            return;
        }

        if (requirePlayerPassenger && !hasPlayerPassenger(cart)) {
            if (cart.getMaxSpeed() > VANILLA_MINECART_MAX_SPEED) {
                cart.setMaxSpeed(VANILLA_MINECART_MAX_SPEED);
            }
            return;
        }

        Location to = event.getTo();
        Block railBlock = to.getBlock();
        BlockData data = railBlock.getBlockData();
        if (!(data instanceof Rail rail)) {
            if (cart.getMaxSpeed() > VANILLA_MINECART_MAX_SPEED) {
                cart.setMaxSpeed(VANILLA_MINECART_MAX_SPEED);
            }
            return;
        }

        String shapeName = rail.getShape().name();
        boolean flatStraight = isFlatStraightRailShape(shapeName);
        boolean isPoweredRail = (railBlock.getType() == Material.POWERED_RAIL);
        boolean railPowered = (data instanceof RedstoneRail rr) && rr.isPowered();
        BoostTier underTier = isPoweredRail
                ? resolveBoostTierByBlockName(railBlock.getRelative(BlockFace.DOWN).getType().name())
                : BoostTier.NONE;

        boolean lookAheadClear = flatStraight && isLookAheadClearStraight(railBlock, rail.getShape(), cart.getVelocity());

        double targetMax = computeTargetMaxSpeed(
                cart.getMaxSpeed(),
                underTier,
                isPoweredRail,
                railPowered,
                flatStraight,
                lookAheadClear,
                copperMultiplier,
                goldMultiplier
        );

        if (Math.abs(cart.getMaxSpeed() - targetMax) > 0.001D) {
            cart.setMaxSpeed(targetMax);
        }

        // 在充能加速塊上若方向明確且尚未達標，平順補推加速
        if (targetMax > VANILLA_MINECART_MAX_SPEED && isPoweredRail && railPowered && underTier != BoostTier.NONE) {
            Vector vel = cart.getVelocity();
            double horizSpeed = Math.hypot(vel.getX(), vel.getZ());
            if (horizSpeed > 0.05D && horizSpeed < targetMax) {
                double scale = Math.min(targetMax / horizSpeed, 1.35D);
                cart.setVelocity(new Vector(vel.getX() * scale, vel.getY(), vel.getZ() * scale));
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVehicleExit(VehicleExitEvent event) {
        if (event.getVehicle() instanceof Minecart cart && cart.getMaxSpeed() > VANILLA_MINECART_MAX_SPEED) {
            cart.setMaxSpeed(VANILLA_MINECART_MAX_SPEED);
        }
    }

    private static boolean hasPlayerPassenger(Minecart cart) {
        for (Entity passenger : cart.getPassengers()) {
            if (passenger instanceof Player) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLookAheadClearStraight(Block railBlock, Rail.Shape currentShape, Vector velocity) {
        int dx = 0;
        int dz = 0;
        if (currentShape == Rail.Shape.EAST_WEST) {
            if (Math.abs(velocity.getX()) < 0.01D) {
                return true;
            }
            dx = velocity.getX() > 0 ? 1 : -1;
        } else if (currentShape == Rail.Shape.NORTH_SOUTH) {
            if (Math.abs(velocity.getZ()) < 0.01D) {
                return true;
            }
            dz = velocity.getZ() > 0 ? 1 : -1;
        } else {
            return false;
        }

        // 向前預判 1～2 格：必須維持同軸平面直軌且不得為未充能煞車軌
        for (int step = 1; step <= 2; step++) {
            Block ahead = railBlock.getRelative(dx * step, 0, dz * step);
            BlockData aheadData = ahead.getBlockData();
            if (!(aheadData instanceof Rail aheadRail)) {
                return false;
            }
            if (aheadRail.getShape() != currentShape) {
                return false;
            }
            if (ahead.getType() == Material.POWERED_RAIL && aheadData instanceof RedstoneRail rr && !rr.isPowered()) {
                return false;
            }
        }
        return true;
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線 JUnit 5 單元測試安全驗證）
    // =========================================================================

    public static double clampMultiplier(double raw) {
        if (Double.isNaN(raw) || Double.isInfinite(raw)) {
            return 1.5D;
        }
        return Math.max(1.0D, Math.min(3.0D, raw));
    }

    public static @Nullable String resolveVehicleDropMaterialName(@Nullable String entityTypeName) {
        if (entityTypeName == null || entityTypeName.isBlank()) {
            return null;
        }
        String upper = entityTypeName.trim().toUpperCase(Locale.ROOT);
        if (upper.endsWith("_BOAT") || upper.endsWith("_RAFT") || upper.endsWith("_CHEST_BOAT") || upper.endsWith("_CHEST_RAFT")) {
            return upper;
        }
        return switch (upper) {
            case "MINECART", "CHEST_MINECART", "FURNACE_MINECART", "HOPPER_MINECART", "TNT_MINECART" -> upper;
            default -> null;
        };
    }

    public static BoostTier resolveBoostTierByBlockName(@Nullable String blockMaterialName) {
        if (blockMaterialName == null || blockMaterialName.isBlank()) {
            return BoostTier.NONE;
        }
        String upper = blockMaterialName.trim().toUpperCase(Locale.ROOT);
        if ("GOLD_BLOCK".equals(upper)) {
            return BoostTier.GOLD;
        }
        if ("COPPER_BLOCK".equals(upper)
                || "WAXED_COPPER_BLOCK".equals(upper)
                || "EXPOSED_COPPER".equals(upper)
                || "WAXED_EXPOSED_COPPER".equals(upper)
                || "WEATHERED_COPPER".equals(upper)
                || "WAXED_WEATHERED_COPPER".equals(upper)
                || "OXIDIZED_COPPER".equals(upper)
                || "WAXED_OXIDIZED_COPPER".equals(upper)) {
            return BoostTier.COPPER;
        }
        return BoostTier.NONE;
    }

    public static boolean isFlatStraightRailShape(@Nullable String shapeName) {
        return "NORTH_SOUTH".equals(shapeName) || "EAST_WEST".equals(shapeName);
    }

    public static double computeTargetMaxSpeed(
            double currentMaxSpeed,
            BoostTier underTier,
            boolean isPoweredRail,
            boolean railPowered,
            boolean flatStraight,
            boolean lookAheadClear,
            double copperMult,
            double goldMult
    ) {
        if (!flatStraight || !lookAheadClear) {
            return VANILLA_MINECART_MAX_SPEED;
        }
        if (isPoweredRail) {
            if (!railPowered) {
                return VANILLA_MINECART_MAX_SPEED;
            }
            if (underTier == BoostTier.GOLD) {
                return VANILLA_MINECART_MAX_SPEED * clampMultiplier(goldMult);
            }
            if (underTier == BoostTier.COPPER) {
                return VANILLA_MINECART_MAX_SPEED * clampMultiplier(copperMult);
            }
            // 普通充能動力鐵軌（下方非銅／金塊）降回原版速，方便建造限速閘門
            return VANILLA_MINECART_MAX_SPEED;
        }
        // 一般直線鐵軌且前方 2 格通暢 → 維持目前加速巡航速度
        double maxAllowed = VANILLA_MINECART_MAX_SPEED * Math.max(clampMultiplier(copperMult), clampMultiplier(goldMult));
        return Math.max(VANILLA_MINECART_MAX_SPEED, Math.min(currentMaxSpeed, maxAllowed));
    }
}
