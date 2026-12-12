package com.kubryan.sfutilitybridge.waypoint;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class WaypointManager implements Listener {

    private final SFUtilityBridge plugin;
    private final File storageFile;
    private final WaypointRepository repository;
    private final Map<UUID, List<Waypoint>> playerWaypoints = new ConcurrentHashMap<>();
    private final Map<UUID, String> activeTrackingId = new ConcurrentHashMap<>();

    private BukkitTask compassTask;
    private boolean featureEnabled;
    private int maxWaypointsPerPlayer;

    public WaypointManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.storageFile = new File(plugin.getDataFolder(), "waypoints.yml");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new WaypointRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("waypoints.enabled", true);
        this.maxWaypointsPerPlayer = Math.clamp(plugin.getConfig().getInt("waypoints.max-per-player", 8), 1, 21);
        load();
        if (!featureEnabled) {
            stopTask();
            activeTrackingId.clear();
        } else if (plugin.isEnabled() && compassTask == null) {
            start();
        }
    }

    public void start() {
        stopTask();
        if (!featureEnabled) {
            return;
        }
        this.compassTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickCompass, 10L, 10L);
    }

    public void shutdown() {
        stopTask();
        activeTrackingId.clear();
        saveSync();
    }

    private void stopTask() {
        if (this.compassTask != null) {
            this.compassTask.cancel();
            this.compassTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public int getMaxWaypointsPerPlayer() {
        return maxWaypointsPerPlayer;
    }

    public List<Waypoint> getWaypoints(UUID uuid) {
        return Collections.unmodifiableList(playerWaypoints.getOrDefault(uuid, List.of()));
    }

    public String getActiveTrackingId(UUID uuid) {
        return activeTrackingId.get(uuid);
    }

    public void stopTracking(UUID uuid) {
        activeTrackingId.remove(uuid);
    }

    public boolean toggleTracking(Player player, String waypointId) {
        UUID uuid = player.getUniqueId();
        if (waypointId.equals(activeTrackingId.get(uuid))) {
            activeTrackingId.remove(uuid);
            return false;
        }
        activeTrackingId.put(uuid, waypointId);
        return true;
    }

    public Waypoint createWaypointAtCurrentLocation(Player player, String customName) {
        if (!featureEnabled || player == null) {
            return null;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return null;
        }
        UUID uuid = player.getUniqueId();
        List<Waypoint> list = playerWaypoints.computeIfAbsent(uuid, k -> new ArrayList<>());
        if (list.size() >= maxWaypointsPerPlayer) {
            return null;
        }

        Location loc = player.getLocation();
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "world";
        String biomeKey = loc.getBlock().getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
        String biomeDisplay = SidebarInfoManager.translateBiomePublic(biomeKey);

        String finalName = (customName == null || customName.isBlank())
                ? biomeDisplay + " #" + (list.size() + 1)
                : customName.trim();

        String id = UUID.randomUUID().toString().substring(0, 8);
        Waypoint wp = new Waypoint(
                id,
                finalName,
                worldName,
                loc.getBlockX(),
                loc.getBlockY(),
                loc.getBlockZ(),
                biomeDisplay,
                resolveIconForBiome(biomeKey)
        );
        list.add(wp);
        activeTrackingId.put(uuid, id);
        save();

        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().recordStatIncrement(uuid, "waypoint_created", 1);
        }
        return wp;
    }

    public boolean deleteWaypoint(UUID uuid, String waypointId) {
        List<Waypoint> list = playerWaypoints.get(uuid);
        if (list == null) {
            return false;
        }
        boolean removed = list.removeIf(w -> w.id().equals(waypointId));
        if (removed) {
            if (waypointId.equals(activeTrackingId.get(uuid))) {
                activeTrackingId.remove(uuid);
            }
            save();
        }
        return removed;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        activeTrackingId.remove(event.getPlayer().getUniqueId());
    }

    private void tickCompass() {
        if (!featureEnabled || activeTrackingId.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, String> entry : activeTrackingId.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline()) {
                activeTrackingId.remove(entry.getKey());
                continue;
            }
            // 靈魂出竅、無縫傳送動畫或伺服器最後 60 秒重啟倒數期間暫停導航 ActionBar，避免覆蓋高優先提示
            if ((plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player))
                    || (plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isAnimating(player))
                    || (plugin.getAutoRestartManager() != null && plugin.getAutoRestartManager().isScheduled()
                        && plugin.getAutoRestartManager().getRemainingSeconds() <= 60L)) {
                continue;
            }
            Waypoint target = findWaypoint(entry.getKey(), entry.getValue());
            if (target == null) {
                activeTrackingId.remove(entry.getKey());
                continue;
            }

            Location loc = player.getLocation();
            if (loc.getWorld() == null || !loc.getWorld().getName().equals(target.worldName())) {
                String worldDisplay = plugin.getConfig().getString("world-aliases." + target.worldName(), target.worldName());
                player.sendActionBar(
                        Component.text("🧭 路徑點「" + target.name() + "」位於其他世界：", NamedTextColor.GRAY)
                                .append(Component.text(worldDisplay, NamedTextColor.YELLOW))
                );
                continue;
            }

            double dx = (target.x() + 0.5) - loc.getX();
            double dy = target.y() - loc.getY();
            double dz = (target.z() + 0.5) - loc.getZ();
            double horizontalDist = Math.hypot(dx, dz);
            double dist3D = Math.sqrt(dx * dx + dy * dy + dz * dz);

            if (dist3D <= 4.0) {
                activeTrackingId.remove(entry.getKey());
                player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
                player.sendActionBar(
                        Component.text("✔ 已抵達路徑點「" + target.name() + "」！", NamedTextColor.GREEN, TextDecoration.BOLD)
                );
                continue;
            }

            String arrow = computeRelativeArrow(loc.getYaw(), dx, dz);
            int yDiff = (int) Math.round(dy);
            String heightText = yDiff == 0 ? "同高度" : (yDiff > 0 ? "▲ +" + yDiff + "m" : "▼ " + yDiff + "m");

            Component bar = Component.text("🧭 ", NamedTextColor.AQUA)
                    .append(Component.text(target.name(), NamedTextColor.WHITE, TextDecoration.BOLD))
                    .append(Component.text("  " + arrow + "  ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                    .append(Component.text((int) Math.round(horizontalDist) + "m", NamedTextColor.GREEN))
                    .append(Component.text(" (" + heightText + ")", NamedTextColor.GRAY));
            player.sendActionBar(bar);
        }
    }

    private Waypoint findWaypoint(UUID uuid, String id) {
        List<Waypoint> list = playerWaypoints.get(uuid);
        if (list == null) {
            return null;
        }
        for (Waypoint wp : list) {
            if (wp.id().equals(id)) {
                return wp;
            }
        }
        return null;
    }

    private static String computeRelativeArrow(float playerYaw, double dx, double dz) {
        double targetAngle = Math.toDegrees(Math.atan2(-dx, dz));
        double diff = ((targetAngle - playerYaw) % 360 + 540) % 360 - 180;
        if (diff >= -22.5 && diff < 22.5) return "⬆ 正前方";
        if (diff >= 22.5 && diff < 67.5) return "↗ 右前方";
        if (diff >= 67.5 && diff < 112.5) return "➡ 右側";
        if (diff >= 112.5 && diff < 157.5) return "↘ 右後方";
        if (diff >= -67.5 && diff < -22.5) return "↖ 左前方";
        if (diff >= -112.5 && diff < -67.5) return "⬅ 左側";
        if (diff >= -157.5 && diff < -112.5) return "↙ 左後方";
        return "⬇ 正後方";
    }

    private static Material resolveIconForBiome(String biomeKey) {
        if (biomeKey.contains("desert") || biomeKey.contains("badlands")) return Material.SAND;
        if (biomeKey.contains("ocean") || biomeKey.contains("beach") || biomeKey.contains("river")) return Material.HEART_OF_THE_SEA;
        if (biomeKey.contains("nether") || biomeKey.contains("crimson") || biomeKey.contains("warped")) return Material.NETHERRACK;
        if (biomeKey.contains("cave") || biomeKey.contains("deep_dark")) return Material.DEEPSLATE_DIAMOND_ORE;
        if (biomeKey.contains("snow") || biomeKey.contains("frozen") || biomeKey.contains("ice")) return Material.PACKED_ICE;
        return Material.CAMPFIRE;
    }

    private void load() {
        playerWaypoints.clear();
        if (repository != null && repository.isReady()) {
            playerWaypoints.putAll(repository.loadAllSync());
            if (playerWaypoints.isEmpty() && storageFile.exists()) {
                loadFromYaml();
                if (!playerWaypoints.isEmpty()) {
                    repository.saveAllSync(playerWaypoints);
                }
                AbstractRepository.archiveMigratedFile(storageFile, plugin.getLogger());
            }
            return;
        }
        loadFromYaml();
    }

    private void loadFromYaml() {
        if (!storageFile.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection playersSec = cfg.getConfigurationSection("players");
        if (playersSec == null) {
            return;
        }
        for (String uuidStr : playersSec.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidStr);
                ConfigurationSection wpSec = playersSec.getConfigurationSection(uuidStr);
                if (wpSec == null) {
                    continue;
                }
                List<Waypoint> list = new ArrayList<>();
                for (String id : wpSec.getKeys(false)) {
                    ConfigurationSection item = wpSec.getConfigurationSection(id);
                    if (item == null) {
                        continue;
                    }
                    String name = item.getString("name", id);
                    String world = item.getString("world", "world");
                    int x = item.getInt("x");
                    int y = item.getInt("y");
                    int z = item.getInt("z");
                    String biome = item.getString("biome", "未知生態域");
                    Material icon = Material.matchMaterial(item.getString("icon", "CAMPFIRE"));
                    if (icon == null || !icon.isItem()) {
                        icon = Material.CAMPFIRE;
                    }
                    list.add(new Waypoint(id, name, world, x, y, z, biome, icon));
                }
                playerWaypoints.put(uuid, list);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void save() {
        if (repository != null && repository.isReady()) {
            repository.saveAllAsync(playerWaypoints);
            return;
        }
        saveToYaml();
    }

    public void saveSync() {
        if (repository != null && repository.isReady()) {
            repository.saveAllSync(playerWaypoints);
            return;
        }
        saveToYaml();
    }

    private void saveToYaml() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, List<Waypoint>> entry : playerWaypoints.entrySet()) {
            for (Waypoint wp : entry.getValue()) {
                String base = "players." + entry.getKey() + "." + wp.id() + ".";
                cfg.set(base + "name", wp.name());
                cfg.set(base + "world", wp.worldName());
                cfg.set(base + "x", wp.x());
                cfg.set(base + "y", wp.y());
                cfg.set(base + "z", wp.z());
                cfg.set(base + "biome", wp.biomeDisplay());
                cfg.set(base + "icon", wp.icon().name());
            }
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(storageFile);
        } catch (IOException e) {
            plugin.getLogger().warning("儲存 waypoints.yml 失敗: " + e.getMessage());
        }
    }

    public record Waypoint(
            String id,
            String name,
            String worldName,
            int x,
            int y,
            int z,
            String biomeDisplay,
            Material icon
    ) {}
}