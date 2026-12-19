package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cooldown.CooldownManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@code /top} 指令：快速傳送玩家至目前 X/Z 座標的最上層安全實心方塊上方。
 * <ul>
 *     <li>預設開放全體玩家（{@value #PERMISSION_TOP}，{@code default: true}），冷卻 5 秒（{@code cooldowns.top}）。</li>
 *     <li>地牢世界（{@code sfb_dungeon}）一律禁止；其他世界（含地獄基岩頂層、主世界、終界）皆正常傳送。</li>
 *     <li>自動排除岩漿、火焰、仙人掌、岩漿塊等危險表面，且在虛空上方無實心方塊時安全拒絕。</li>
 * </ul>
 */
public final class TopCommand implements CommandExecutor {

    public static final String PERMISSION_TOP = "sfutilitybridge.top";
    public static final String COOLDOWN_KEY = "top";
    public static final int DEFAULT_COOLDOWN_SECONDS = 5;

    private final SFUtilityBridge plugin;

    public TopCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("此指令僅限玩家使用。");
            return true;
        }
        if (!player.hasPermission(PERMISSION_TOP)) {
            player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限使用 /top 指令。"));
            return true;
        }
        if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[地牢] 地牢實例內禁止使用 /top 指令，請先離開地牢。"));
            return true;
        }

        CooldownManager cooldownManager = plugin.getCooldownManager();
        if (cooldownManager != null) {
            long remaining = cooldownManager.getRemainingSeconds(player, COOLDOWN_KEY);
            if (remaining > 0L) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[傳送] /top 冷卻中，請於 &f" + remaining + " &e秒後再試。"
                ));
                return true;
            }
        }

        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
        }

        Location origin = player.getLocation();
        World world = origin.getWorld();
        if (world == null) {
            return true;
        }

        int blockX = origin.getBlockX();
        int blockZ = origin.getBlockZ();
        Integer safeY = findHighestSafeY(world, blockX, blockZ);
        if (safeY == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[傳送] 目前位置正上方找不到安全的實心落腳點。"));
            return true;
        }

        if (isAlreadyAtTop(origin.getY(), safeY)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[傳送] 你已經在最上層了！"));
            return true;
        }

        Location target = new Location(world, blockX + 0.5, safeY, blockZ + 0.5, origin.getYaw(), origin.getPitch());
        player.setFallDistance(0.0f);
        player.teleport(target);
        world.playSound(target, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.3f);
        world.spawnParticle(Particle.PORTAL, target.clone().add(0, 1.0, 0), 16, 0.35, 0.5, 0.35, 0.08);
        player.sendMessage(BaseMenu.colorizeItemText("&a[傳送] 已抵達最上層（Y = &f" + safeY + "&a）。"));

        if (cooldownManager != null) {
            cooldownManager.applyCooldown(player, COOLDOWN_KEY);
        }
        return true;
    }

    /**
     * 由世界最高層往下掃描第一個安全實心落腳面（含地獄 Y=127 基岩頂層）。
     */
    private static @Nullable Integer findHighestSafeY(World world, int x, int z) {
        int maxY = world.getMaxHeight() - 3;
        int minY = world.getMinHeight();
        for (int y = maxY; y >= minY; y--) {
            Block floor = world.getBlockAt(x, y, z);
            if (!floor.getType().isSolid()) {
                continue;
            }
            Block feet = world.getBlockAt(x, y + 1, z);
            Block head = world.getBlockAt(x, y + 2, z);
            if (isSafeSurface(floor.getType(), feet.getType(), head.getType())) {
                return y + 1;
            }
            // 遇見第一個實心方塊但不安全（例如上面被堵死或為仙人掌），繼續檢查下方可能會有安全層？
            // 若在最外層碰到岩漿塊等危險表面，直接繼續往下找會更糟；但若只有頂部單層岩漿蓋，返回 null 提示更安全。
            return null;
        }
        return null;
    }

    /** 檢查 Bukkit 方塊表面安全性。 */
    public static boolean isSafeSurface(Material floor, Material feet, Material head) {
        if (floor == null || feet == null || head == null) {
            return false;
        }
        return isSafeSurface(
                floor, floor.isSolid(),
                feet, feet.isAir(), feet.isSolid(),
                head, head.isAir(), head.isSolid()
        );
    }

    /** 純邏輯安全表面檢查（不觸發 Paper Registry，便於 JUnit 5 單元測試）。 */
    public static boolean isSafeSurface(
            Material floor, boolean floorSolid,
            Material feet, boolean feetAir, boolean feetSolid,
            Material head, boolean headAir, boolean headSolid
    ) {
        if (floor == null || !floorSolid || isHazardousFloor(floor)) {
            return false;
        }
        return isPassableSafe(feet, feetAir, feetSolid) && isPassableSafe(head, headAir, headSolid);
    }

    public static boolean isHazardousFloor(Material mat) {
        return mat == Material.MAGMA_BLOCK
                || mat == Material.CACTUS
                || mat == Material.CAMPFIRE
                || mat == Material.SOUL_CAMPFIRE
                || mat == Material.POINTED_DRIPSTONE
                || mat == Material.LAVA;
    }

    public static boolean isPassableSafe(Material mat, boolean isAir, boolean isSolid) {
        if (mat == null) {
            return false;
        }
        if (mat == Material.LAVA || mat == Material.FIRE || mat == Material.SOUL_FIRE
                || mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE
                || mat == Material.POWDER_SNOW || mat == Material.CACTUS
                || mat == Material.WITHER_ROSE || mat == Material.SWEET_BERRY_BUSH) {
            return false;
        }
        return isAir || !isSolid;
    }

    public static boolean isAlreadyAtTop(double playerY, int targetTopY) {
        return Math.abs(playerY - targetTopY) < 0.25 || playerY >= targetTopY;
    }
}
