package com.kubryan.sfutilitybridge.compass;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BiomeSearchResult;
import org.bukkit.util.StructureSearchResult;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 生態域指南針核心管理器：
 * <ul>
 *     <li>於 Slimefun {@code TOOLS} 分類註冊專屬可合成道具 {@code SFU_BIOME_COMPASS}。</li>
 *     <li>右鍵單擊開啟 Java GUI 或 Bedrock 表單，不消耗道具。</li>
 *     <li>具備 10 秒個人冷卻、全服同時查詢上限與 60 秒量化區域快取，防止主執行緒卡頓。</li>
 *     <li>直接整合 {@link WaypointManager} 暫存羅盤目標（不佔用個人上限），支援轉存永久路徑點與分享給小隊。</li>
 * </ul>
 */
public final class BiomeCompassManager implements BridgeModule, Listener {

    public static final String ITEM_ID = "SFU_BIOME_COMPASS";
    private static final String COOLDOWN_BYPASS_PERM = "sfutilitybridge.cooldown.bypass";

    private record CachedResult(String worldName, int x, int y, int z, long expiresAtMs) {
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey compassKey;
    private final Map<UUID, Long> lastSearchMs = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastOpenTick = new ConcurrentHashMap<>();
    private final Map<String, CachedResult> resultCache = new ConcurrentHashMap<>();
    private final AtomicInteger activeSearches = new AtomicInteger(0);

    private volatile BiomeCompassConfig config;
    private boolean sfRegistered = false;

    public BiomeCompassManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.compassKey = new NamespacedKey(plugin, "sfu_biome_compass");
        this.config = BiomeCompassConfig.from(plugin.getConfig());
    }

    @Override
    public String id() {
        return "biome-compass";
    }

    @Override
    public String displayName() {
        return "生態域指南針";
    }

    public BiomeCompassConfig config() {
        return config;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    @Override
    public void reload() {
        this.config = BiomeCompassConfig.from(plugin.getConfig());
        resultCache.clear();
    }

    public void shutdown() {
        lastSearchMs.clear();
        lastOpenTick.clear();
        resultCache.clear();
    }

    public void registerSlimefunItems() {
        if (sfRegistered || !config.enabled()) {
            return;
        }
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.TOOLS);
        SlimefunItemStack item = new SlimefunItemStack(
                ITEM_ID,
                Material.COMPASS,
                "&b&l生態域指南針",
                "&7搜尋生態域與精選原版遺蹟的隨身導航儀",
                "&e▸ 右鍵單擊開啟搜尋選單（不消耗）",
                "&8整合路標 ActionBar 羅盤，不佔用個人上限"
        );
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(compassKey, PersistentDataType.BYTE, (byte) 1);
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        ItemStack[] recipe = {
                SlimefunItems.COPPER_INGOT, new ItemStack(Material.AMETHYST_SHARD), SlimefunItems.COPPER_INGOT,
                new ItemStack(Material.LAPIS_LAZULI), new ItemStack(Material.COMPASS), new ItemStack(Material.ENDER_PEARL),
                SlimefunItems.TIN_INGOT, new ItemStack(Material.AMETHYST_SHARD), SlimefunItems.TIN_INGOT
        };
        new SlimefunItem(group, item, RecipeType.ENHANCED_CRAFTING_TABLE, recipe).register(plugin);
        sfRegistered = true;
    }

    public boolean isBiomeCompass(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.getPersistentDataContainer().has(compassKey, PersistentDataType.BYTE)) {
            return true;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && ITEM_ID.equals(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!config.enabled()) {
            return;
        }
        Action act = event.getAction();
        if (act != Action.RIGHT_CLICK_AIR && act != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        ItemStack item = event.getItem();
        if (!isBiomeCompass(item)) {
            return;
        }
        Player player = event.getPlayer();
        int tick = Bukkit.getCurrentTick();
        Integer prev = lastOpenTick.put(player.getUniqueId(), tick);
        if (prev != null && prev == tick) {
            return;
        }
        event.setCancelled(true);
        openMenu(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastSearchMs.remove(uuid);
        lastOpenTick.remove(uuid);
    }

    public void openMenu(Player player) {
        if (!config.enabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e生態域指南針目前未啟用（gameplay/biome-compass.yml）。"));
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openBiomeCompassForm(player)) {
            return;
        }
        new BiomeCompassMenu(plugin, player, this).open();
    }

    public void locateAndTrack(Player player, BiomeCompassCatalog.TargetSpec spec) {
        if (!config.enabled() || player == null || spec == null) {
            return;
        }
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[生態域指南針] 路徑點導航系統尚未就緒。"));
            return;
        }
        World world = player.getWorld();
        if (world.getEnvironment() != spec.environment()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[生態域指南針] 目標「&f" + spec.displayName() + "&e」位於其他維度，請先前往對應維度後再搜尋。"));
            return;
        }

        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        boolean bypass = player.hasPermission(COOLDOWN_BYPASS_PERM);
        if (!bypass) {
            int remain = BiomeCompassCatalog.remainingCooldownSeconds(lastSearchMs.get(uuid), now, config.cooldownMs());
            if (remain > 0) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[生態域指南針] 搜尋冷卻中，請等待 &f" + remain + " &e秒。"));
                return;
            }
        }

        Location origin = player.getLocation();
        String cacheKey = BiomeCompassCatalog.buildCacheKey(world.getName(), spec, origin.getBlockX(), origin.getBlockZ());
        CachedResult cached = resultCache.get(cacheKey);
        if (cached != null && now < cached.expiresAtMs()) {
            lastSearchMs.put(uuid, now);
            applyTracking(player, wm, spec, cached.worldName(), cached.x(), cached.y(), cached.z(), true);
            return;
        }

        if (activeSearches.get() >= config.maxConcurrentSearches()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&e[生態域指南針] 目前伺服器搜尋請求較多，請稍候幾秒再試。"));
            return;
        }

        lastSearchMs.put(uuid, now);
        player.sendActionBar(BaseMenu.colorizeItemText("&b🧭 正在搜尋「" + spec.displayName() + "」..."));
        activeSearches.incrementAndGet();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                if (!player.isOnline() || !player.getWorld().equals(world)) {
                    return;
                }
                Location found = executeLocate(world, origin, spec);
                if (found == null) {
                    int radius = (spec.kind() == BiomeCompassCatalog.TargetKind.BIOME)
                            ? config.biomeSearchRadius() : config.structureSearchRadius();
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&e[生態域指南針] 在半徑 &f" + radius + " &e格內找不到「&f" + spec.displayName() + "&e」，請換個區域再試。"));
                    return;
                }
                int tx = found.getBlockX();
                int ty = found.getBlockY();
                int tz = found.getBlockZ();
                if (config.resultCacheMs() > 0L) {
                    resultCache.put(cacheKey, new CachedResult(
                            world.getName(), tx, ty, tz, System.currentTimeMillis() + config.resultCacheMs()));
                }
                applyTracking(player, wm, spec, world.getName(), tx, ty, tz, false);
            } finally {
                activeSearches.decrementAndGet();
            }
        });
    }

    private Location executeLocate(World world, Location origin, BiomeCompassCatalog.TargetSpec spec) {
        NamespacedKey nk = NamespacedKey.minecraft(spec.key());
        if (spec.kind() == BiomeCompassCatalog.TargetKind.BIOME) {
            Biome biome = Registry.BIOME.get(nk);
            if (biome == null) {
                return null;
            }
            BiomeSearchResult res = world.locateNearestBiome(
                    origin,
                    config.biomeSearchRadius(),
                    config.biomeStepHorizontal(),
                    config.biomeStepVertical(),
                    biome
            );
            return res != null ? res.getLocation() : null;
        } else {
            Structure structure = Registry.STRUCTURE.get(nk);
            if (structure == null) {
                return null;
            }
            StructureSearchResult res = world.locateNearestStructure(
                    origin,
                    structure,
                    config.structureSearchRadius(),
                    false
            );
            return res != null ? res.getLocation() : null;
        }
    }

    private void applyTracking(
            Player player,
            WaypointManager wm,
            BiomeCompassCatalog.TargetSpec spec,
            String worldName,
            int x, int y, int z,
            boolean fromCache
    ) {
        wm.startTemporaryTracking(
                player,
                spec.tempTrackId(),
                spec.displayName(),
                worldName,
                x, y, z,
                spec.icon()
        );
        int dist = (int) Math.round(Math.hypot(x - player.getLocation().getX(), z - player.getLocation().getZ()));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.25f);
        player.sendMessage(BaseMenu.colorizeItemText(
                "&b[生態域指南針] &a已鎖定" + spec.kind().displayName() + "「&f" + spec.displayName()
                        + "&a」：&e" + x + ", " + y + ", " + z
                        + " &7（水平約 " + dist + "m" + (fromCache ? "・快取" : "") + "）"
        ));
    }

    public void stopCurrentTracking(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm != null) {
            wm.stopTracking(player.getUniqueId());
        }
        player.sendMessage(BaseMenu.colorizeItemText("&7[生態域指南針] 已停止目前的羅盤追蹤。"));
    }

    public void saveCurrentTargetAsWaypoint(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        if (wm == null) {
            return;
        }
        WaypointManager.CreateResult res = wm.saveTemporaryAsPermanent(player);
        if (res.success()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&a[生態域指南針] 已將「&f" + res.waypoint().name() + "&a」轉存為個人永久路徑點！"));
        } else {
            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] " + res.errorMessage()));
        }
    }

    public void shareCurrentTargetToSquad(Player player) {
        WaypointManager wm = plugin.getWaypointManager();
        var sq = plugin.getSquadModule();
        if (wm == null) {
            return;
        }
        WaypointManager.Waypoint temp = wm.getTemporaryTarget(player.getUniqueId());
        if (temp == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 目前沒有可分享的追蹤目標。"));
            return;
        }
        if (sq == null || !sq.getConfig().isEnabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 小隊系統目前未啟用。"));
            return;
        }
        Optional<UUID> squadId = sq.getManager().getPrimarySquadId(player.getUniqueId());
        if (squadId.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[生態域指南針] 你尚未加入任何小隊。"));
            return;
        }
        String worldAlias = plugin.getConfig().getString("world-aliases." + temp.worldName(), temp.worldName());
        sq.broadcastToSquad(
                squadId.get(),
                "&b[小隊指南針] &f" + player.getName() + " &7分享了目標「&e" + temp.name()
                        + "&7」：&a" + worldAlias + " &f" + temp.x() + ", " + temp.y() + ", " + temp.z(),
                false
        );
    }
}
