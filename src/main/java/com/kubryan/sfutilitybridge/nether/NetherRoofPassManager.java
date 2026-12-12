package com.kubryan.sfutilitybridge.nether;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 地獄上層基岩穿透系統：
 * <ul>
 *     <li>僅限地獄（{@link World.Environment#NETHER}）上層基岩（預設 Y = 123 ~ 127），絕不觸及底層基岩與虛空。</li>
 *     <li><b>蹲下 + 右鍵</b>（空手或非方塊）：安全傳送至基岩上方（Y = 128）。</li>
 *     <li><b>蹲下 + 左鍵</b>：向下搜尋最近的安全 2 格站立落點（避開岩漿、火焰與窒息）並傳送至基岩下方。</li>
 * </ul>
 */
public final class NetherRoofPassManager implements Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    private boolean enabled;
    private int minRoofY;
    private int maxRoofY;
    private int maxDownSearch;
    private long cooldownMs;

    public NetherRoofPassManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("nether-roof-pass.enabled", true);
        this.minRoofY = plugin.getConfig().getInt("nether-roof-pass.min-roof-y", 123);
        this.maxRoofY = plugin.getConfig().getInt("nether-roof-pass.max-roof-y", 127);
        this.maxDownSearch = Math.max(4, Math.min(64, plugin.getConfig().getInt("nether-roof-pass.max-down-search", 32)));
        this.cooldownMs = Math.max(200L, plugin.getConfig().getLong("nether-roof-pass.cooldown-ms", 800L));
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.LEFT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking()) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || clicked.getType() != Material.BEDROCK) {
            return;
        }
        World world = clicked.getWorld();
        if (world.getEnvironment() != World.Environment.NETHER) {
            return;
        }
        int y = clicked.getY();
        if (y < minRoofY || y > maxRoofY) {
            return;
        }

        // 右鍵時若玩家手持方塊，保留在基岩上放置方塊的操作不誤觸傳送
        if (action == Action.RIGHT_CLICK_BLOCK) {
            ItemStack hand = event.getItem();
            if (hand != null && !hand.getType().isAir() && hand.getType().isBlock()) {
                return;
            }
        }

        // 靈魂出竅或歸航動畫中不觸發
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            return;
        }

        event.setCancelled(true);

        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldownMs) {
            return;
        }
        cooldowns.put(player.getUniqueId(), now);

        if (action == Action.RIGHT_CLICK_BLOCK) {
            teleportUp(player, clicked);
        } else {
            teleportDown(player, clicked);
        }
    }

    private void teleportUp(Player player, Block clicked) {
        World world = clicked.getWorld();
        int x = clicked.getX();
        int z = clicked.getZ();

        int highestBedrockY = clicked.getY();
        for (int checkY = clicked.getY(); checkY <= maxRoofY; checkY++) {
            if (world.getBlockAt(x, checkY, z).getType() == Material.BEDROCK) {
                highestBedrockY = checkY;
            }
        }

        int targetY = highestBedrockY + 1;
        Block feet = world.getBlockAt(x, targetY, z);
        Block head = world.getBlockAt(x, targetY + 1, z);
        if (!isPassableSafe(feet) || !isPassableSafe(head)) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c基岩上方空間被方塊阻擋，無法往上穿透！"));
            player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.7f, 1.0f);
            return;
        }

        Location dest = new Location(
                world,
                x + 0.5,
                targetY,
                z + 0.5,
                player.getLocation().getYaw(),
                player.getLocation().getPitch()
        );
        performSafeTeleport(player, dest, "&b已穿透至地獄基岩上方！");
    }

    private void teleportDown(Player player, Block clicked) {
        World world = clicked.getWorld();
        int x = clicked.getX();
        int z = clicked.getZ();

        int minY = Math.max(world.getMinHeight() + 2, clicked.getY() - maxDownSearch);
        Location safeDest = null;

        for (int checkY = clicked.getY() - 1; checkY >= minY; checkY--) {
            Block head = world.getBlockAt(x, checkY + 1, z);
            Block feet = world.getBlockAt(x, checkY, z);
            Block floor = world.getBlockAt(x, checkY - 1, z);
            if (isPassableSafe(head) && isPassableSafe(feet) && isSafeFloor(floor)) {
                safeDest = new Location(
                        world,
                        x + 0.5,
                        checkY,
                        z + 0.5,
                        player.getLocation().getYaw(),
                        player.getLocation().getPitch()
                );
                break;
            }
        }

        if (safeDest == null) {
            player.sendActionBar(BaseMenu.colorizeItemText("&c基岩下方未找到安全落腳點（可能為岩漿或實心岩層），已取消穿透！"));
            player.playSound(player.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.7f, 1.0f);
            return;
        }

        performSafeTeleport(player, safeDest, "&6已穿透至地獄基岩下方！");
    }

    private void performSafeTeleport(Player player, Location dest, String actionBarText) {
        Location origin = player.getLocation();
        origin.getWorld().spawnParticle(Particle.PORTAL, origin.clone().add(0, 1.0, 0), 18, 0.35, 0.5, 0.35, 0.05);
        player.setFallDistance(0f);
        boolean ok = player.teleport(dest, PlayerTeleportEvent.TeleportCause.PLUGIN);
        if (!ok) {
            return;
        }
        player.setFallDistance(0f);
        dest.getWorld().spawnParticle(Particle.END_ROD, dest.clone().add(0, 1.0, 0), 12, 0.3, 0.4, 0.3, 0.02);
        dest.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f);
        player.sendActionBar(BaseMenu.colorizeItemText(actionBarText));
    }

    private static boolean isPassableSafe(Block block) {
        if (block == null || !block.isPassable() || block.isLiquid()) {
            return false;
        }
        Material mat = block.getType();
        return mat != Material.FIRE
                && mat != Material.SOUL_FIRE
                && mat != Material.LAVA
                && mat != Material.SWEET_BERRY_BUSH
                && mat != Material.POWDER_SNOW;
    }

    private static boolean isSafeFloor(Block floor) {
        if (floor == null || !floor.isSolid() || floor.isLiquid()) {
            return false;
        }
        Material mat = floor.getType();
        return mat != Material.LAVA
                && mat != Material.MAGMA_BLOCK
                && mat != Material.CAMPFIRE
                && mat != Material.SOUL_CAMPFIRE
                && mat != Material.FIRE
                && mat != Material.SOUL_FIRE
                && mat != Material.CACTUS
                && mat != Material.POWDER_SNOW;
    }
}
