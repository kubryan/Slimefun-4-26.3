package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.input.InputValidator;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 領地與選區粒子邊界顯示管理器（僅對操作中的玩家可見，強制遠距渲染）。
 */
public final class BoundaryDisplayManager {

    private static final double MAX_RENDER_DISTANCE_SQ = 128.0 * 128.0;

    private final SFUtilityBridge plugin;
    private final LandSettings settings;
    private final Map<UUID, BukkitTask> activeTasks = new ConcurrentHashMap<>();

    public BoundaryDisplayManager(SFUtilityBridge plugin, LandSettings settings) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public void showPoint(Player player, String worldName, int x, int z) {
        if (player == null || !player.isOnline()) {
            return;
        }
        showBox(player, worldName, x, x, z, z);
    }

    public void showClaim(Player player, Claim claim) {
        if (player == null || !player.isOnline() || claim == null) {
            return;
        }
        showBox(player, claim.worldName(), claim.minX(), claim.maxX(), claim.minZ(), claim.maxZ());
    }

    public void showBox(Player player, String worldName, int minX, int maxX, int minZ, int maxZ) {
        if (player == null || !player.isOnline() || worldName == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        clear(uuid);

        boolean bedrock = InputValidator.isBedrockPlayer(player);
        int intervalTicks = Math.max(2, settings.boundaryUpdateIntervalTicks());
        int totalTicks = Math.max(40, settings.boundaryDurationSeconds() * 20);
        Particle particle = resolveSafeParticle(settings.boundaryParticle());
        double spacing = Math.max(0.5, settings.boundarySpacing());

        double xStart = Math.min(minX, maxX);
        double xEnd = Math.max(minX, maxX) + 1.0;
        double zStart = Math.min(minZ, maxZ);
        double zEnd = Math.max(minZ, maxZ) + 1.0;
        boolean isSingleBlock = (minX == maxX) && (minZ == maxZ);

        // 依周長動態控制粒子預算，避免大領地（如 100×100）單次刷新噴出數千封包造成客戶端卡頓
        double perimeter = 2.0 * ((xEnd - xStart) + (zEnd - zStart));
        if (bedrock) {
            intervalTicks = Math.max(intervalTicks, 15);
            spacing = Math.max(spacing, 2.0);
            if (perimeter > 160.0) {
                spacing = Math.max(spacing, perimeter / 80.0);
            }
        } else if (perimeter > 200.0) {
            spacing = Math.max(spacing, perimeter / 180.0);
        }

        final int effectiveInterval = intervalTicks;
        final double effectiveSpacing = spacing;
        final int[] elapsed = {0};
        BukkitTask task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            Player current = Bukkit.getPlayer(uuid);
            if (current == null || !current.isOnline() || elapsed[0] >= totalTicks) {
                clear(uuid);
                return;
            }
            World world = current.getWorld();
            if (!world.getName().equalsIgnoreCase(worldName)) {
                clear(uuid);
                return;
            }

            renderPerimeter(current, particle, effectiveSpacing, xStart, xEnd, zStart, zEnd, isSingleBlock, bedrock);
            elapsed[0] += effectiveInterval;
        }, 0L, effectiveInterval);

        activeTasks.put(uuid, task);
    }

    public void clear(UUID playerUuid) {
        BukkitTask existing = activeTasks.remove(playerUuid);
        if (existing != null) {
            existing.cancel();
        }
    }

    public void shutdown() {
        for (BukkitTask task : activeTasks.values()) {
            task.cancel();
        }
        activeTasks.clear();
    }

    private Particle resolveSafeParticle(Particle configured) {
        if (configured == null) {
            return Particle.END_ROD;
        }
        // 部分粒子（如 DUST / BLOCK / ITEM）需要額外 data 參數，無 data 時會噴錯或無法顯示
        if (configured.getDataType() != Void.class) {
            return Particle.END_ROD;
        }
        return configured;
    }

    private void renderPerimeter(
            Player player,
            Particle particle,
            double spacing,
            double xStart,
            double xEnd,
            double zStart,
            double zEnd,
            boolean isSingleBlock,
            boolean bedrock
    ) {
        double px = player.getLocation().getX();
        double py = player.getLocation().getY();
        double pz = player.getLocation().getZ();
        double baseY = Math.floor(py) + 0.2;

        // 基岩版精簡為 2 層水平線，Java 版依單點／區塊顯示 3～4 層
        double[] heightOffsets = bedrock
                ? new double[]{0.5, 2.5}
                : (isSingleBlock
                        ? new double[]{0.0, 1.0, 2.0, 3.0}
                        : new double[]{0.0, 1.5, 3.0});
        boolean force = !bedrock;

        for (double x = xStart; x <= xEnd + 0.001; x += spacing) {
            double cx = Math.min(x, xEnd);
            for (double dy : heightOffsets) {
                spawnIfNear(player, particle, cx, baseY + dy, zStart, px, pz, 1, force);
                spawnIfNear(player, particle, cx, baseY + dy, zEnd, px, pz, 1, force);
            }
        }
        for (double z = zStart; z <= zEnd + 0.001; z += spacing) {
            double cz = Math.min(z, zEnd);
            for (double dy : heightOffsets) {
                spawnIfNear(player, particle, xStart, baseY + dy, cz, px, pz, 1, force);
                spawnIfNear(player, particle, xEnd, baseY + dy, cz, px, pz, 1, force);
            }
        }

        // 四個角落繪製垂直光柱提示
        double[][] corners = {
                {xStart, zStart}, {xStart, zEnd},
                {xEnd, zStart}, {xEnd, zEnd}
        };
        int minDy = isSingleBlock ? -1 : -1;
        int maxDy = bedrock ? 4 : (isSingleBlock ? 8 : 6);
        double cornerStep = bedrock ? 1.0 : 0.5;
        for (double[] corner : corners) {
            for (double dy = minDy; dy <= maxDy; dy += cornerStep) {
                spawnIfNear(player, particle, corner[0], baseY + dy, corner[1], px, pz, bedrock ? 1 : 2, force);
            }
        }
    }

    private void spawnIfNear(
            Player player,
            Particle particle,
            double x,
            double y,
            double z,
            double px,
            double pz,
            int count,
            boolean force
    ) {
        double dx = x - px;
        double dz = z - pz;
        if ((dx * dx + dz * dz) <= MAX_RENDER_DISTANCE_SQ) {
            player.spawnParticle(particle, x, y, z, count, 0.0, 0.0, 0.0, 0.0, null, force);
        }
    }
}