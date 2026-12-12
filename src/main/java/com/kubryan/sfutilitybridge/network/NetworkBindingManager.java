package com.kubryan.sfutilitybridge.network;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NetworkBindingManager {

    public static final String TRANSCEIVER_SF_ID = "SFUB_WIRELESS_TRANSCEIVER";

    private final SFUtilityBridge plugin;
    private final NamespacedKey boundTransceiverKey;
    private final File storageFile;
    private final NetworkBindingRepository repository;
    private final Map<UUID, BoundTarget> playerBindings = new ConcurrentHashMap<>();

    public NetworkBindingManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.boundTransceiverKey = new NamespacedKey(plugin, "bound_transceiver");
        this.storageFile = new File(plugin.getDataFolder(), "network-bindings.yml");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new NetworkBindingRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        load();
    }

    public boolean isNetworksAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("Networks");
    }

    public void bindPlayerToTransceiver(Player player, Location transceiverLoc, int remoteRange) {
        if (player == null || transceiverLoc == null || transceiverLoc.getWorld() == null) {
            return;
        }
        BoundTarget target = new BoundTarget(
                transceiverLoc.getWorld().getName(),
                transceiverLoc.getBlockX(),
                transceiverLoc.getBlockY(),
                transceiverLoc.getBlockZ(),
                remoteRange
        );
        playerBindings.put(player.getUniqueId(), target);
        save();
    }

    public BoundTarget getPlayerBinding(UUID uuid) {
        return playerBindings.get(uuid);
    }

    /**
     * 將無線收發器座標寫入遠程訪問器物品的 PDC，方便直接右鍵該工具開啟終端。
     */
    public void writeTransceiverToRemoteItem(ItemStack remoteItem, Location transceiverLoc) {
        if (remoteItem == null || transceiverLoc == null || transceiverLoc.getWorld() == null) {
            return;
        }
        ItemMeta meta = remoteItem.getItemMeta();
        if (meta == null) {
            return;
        }
        String serialized = transceiverLoc.getWorld().getName() + ";"
                + transceiverLoc.getBlockX() + ";"
                + transceiverLoc.getBlockY() + ";"
                + transceiverLoc.getBlockZ();
        meta.getPersistentDataContainer().set(boundTransceiverKey, PersistentDataType.STRING, serialized);
        remoteItem.setItemMeta(meta);
    }

    public Location readTransceiverFromRemoteItem(ItemStack remoteItem) {
        if (remoteItem == null || !remoteItem.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = remoteItem.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(boundTransceiverKey, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(";");
        if (parts.length != 4) {
            return null;
        }
        World world = Bukkit.getWorld(parts[0]);
        if (world == null) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[1]);
            int y = Integer.parseInt(parts[2]);
            int z = Integer.parseInt(parts[3]);
            return new Location(world, x, y, z);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 完整驗證玩家目前綁定的無線收發器是否有效、區塊已載入、擁有互動權限、在訪問器距離內且已接上網路。
     */
    public AccessCheckResult validatePlayerAccess(Player player) {
        if (!isNetworksAvailable()) {
            return AccessCheckResult.denied("伺服器尚未啟用 Networks 插件。");
        }
        if (player == null || !player.isOnline()) {
            return AccessCheckResult.denied("玩家不在線上。");
        }

        BoundTarget target = playerBindings.get(player.getUniqueId());
        if (target == null) {
            return AccessCheckResult.denied("尚未綁定無線收發器，請手持網路遠程訪問器 Shift+右鍵點擊無線收發器。");
        }

        Location loc = target.toLocation();
        if (loc == null || loc.getWorld() == null) {
            return AccessCheckResult.denied("綁定的無線收發器所在世界不存在。");
        }

        if (!loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return AccessCheckResult.denied("無線收發器所在區塊尚未載入，請保持該區塊處於載入狀態。");
        }

        SlimefunItem sfItem = BlockStorage.check(loc);
        if (sfItem == null || !TRANSCEIVER_SF_ID.equals(sfItem.getId())) {
            return AccessCheckResult.denied("原綁定位置的無線收發器已被拆除，請重新綁定。");
        }

        boolean hasPermission = player.hasPermission("slimefun.inventory.bypass")
                || Slimefun.getProtectionManager().hasPermission(player, loc, Interaction.INTERACT_BLOCK);
        if (!hasPermission) {
            return AccessCheckResult.denied("你沒有權限存取該領地內的無線收發器。");
        }

        int range = target.remoteRange();
        boolean sameWorld = loc.getWorld().equals(player.getWorld());
        boolean inRange = (range == -1)
                || (range == 0 && sameWorld)
                || (range > 0 && sameWorld && loc.distanceSquared(player.getLocation()) <= (double) range * range);
        if (!inRange) {
            return AccessCheckResult.denied("超出綁定遠程訪問器的有效距離（上限：" + formatRange(range) + "）。");
        }

        if (!NetworksExpansionHook.hasAdjacentNetwork(loc)) {
            return AccessCheckResult.denied("無線收發器相鄰位置未連接到任何有效網路節點。");
        }

        return AccessCheckResult.allowed(loc, range);
    }

    public static String formatRange(int range) {
        if (range == -1) {
            return "跨維度無限";
        }
        if (range == 0) {
            return "同世界無限";
        }
        return range + " 格";
    }

    private void load() {
        playerBindings.clear();
        if (repository != null && repository.isReady()) {
            playerBindings.putAll(repository.loadAllSync());
            if (playerBindings.isEmpty() && storageFile.exists()) {
                loadFromYaml();
                if (!playerBindings.isEmpty()) {
                    repository.saveAllSync(playerBindings);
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
        YamlConfiguration config = YamlConfiguration.loadConfiguration(storageFile);
        ConfigurationSection playersSection = config.getConfigurationSection("players");
        if (playersSection == null) {
            return;
        }
        for (String uuidStr : playersSection.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidStr);
                ConfigurationSection sec = playersSection.getConfigurationSection(uuidStr);
                if (sec == null) {
                    continue;
                }
                String world = sec.getString("world");
                if (world == null || world.isBlank()) {
                    continue;
                }
                int x = sec.getInt("x");
                int y = sec.getInt("y");
                int z = sec.getInt("z");
                int range = sec.getInt("range", 150);
                playerBindings.put(uuid, new BoundTarget(world, x, y, z, range));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void save() {
        if (repository != null && repository.isReady()) {
            repository.saveAllAsync(playerBindings);
            return;
        }
        saveToYaml();
    }

    public void saveSync() {
        if (repository != null && repository.isReady()) {
            repository.saveAllSync(playerBindings);
            return;
        }
        saveToYaml();
    }

    private void saveToYaml() {
        YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, BoundTarget> entry : playerBindings.entrySet()) {
            String base = "players." + entry.getKey() + ".";
            BoundTarget t = entry.getValue();
            config.set(base + "world", t.worldName());
            config.set(base + "x", t.x());
            config.set(base + "y", t.y());
            config.set(base + "z", t.z());
            config.set(base + "range", t.remoteRange());
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            config.save(storageFile);
        } catch (IOException e) {
            plugin.getLogger().warning("儲存 network-bindings.yml 失敗: " + e.getMessage());
        }
    }

    public record BoundTarget(String worldName, int x, int y, int z, int remoteRange) {
        public Location toLocation() {
            World world = Bukkit.getWorld(worldName);
            return world != null ? new Location(world, x, y, z) : null;
        }
    }

    public record AccessCheckResult(boolean allowed, Location transceiverLocation, int remoteRange, String errorMessage) {
        public static AccessCheckResult allowed(Location loc, int range) {
            return new AccessCheckResult(true, loc, range, null);
        }

        public static AccessCheckResult denied(String reason) {
            return new AccessCheckResult(false, null, 0, reason);
        }
    }
}