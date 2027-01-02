package com.kubryan.sfutilitybridge.atlas;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.CounterKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.FacilityCounterRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WeeklyCellRecord;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeKey;
import com.kubryan.sfutilitybridge.atlas.AtlasModels.WorldBiomeRecord;
import com.kubryan.sfutilitybridge.atlas.LivingAtlasPublisher.PublishOutcome;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.AccessPolicy;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalNode;
import com.kubryan.sfutilitybridge.portal.PortalVisibility;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 活體拓荒圖誌與熱力地圖（Living Atlas）核心管理模組：
 * <ul>
 *     <li>低頻採樣在線玩家足跡（64×64 格網＋生態域首次發現）與玩家手動建築方塊變動（排除農作雜訊與自動化機器）。</li>
 *     <li>串接開放領地造訪人次（排主人＋30 分鐘冷卻）、公開纜車搭乘、公開傳送門與公開地標使用熱度。</li>
 *     <li>尊重 {@code PreferenceKey.LIVING_ATLAS_CONTRIBUTE} 個人隱私開關與 64×64 格門檻，不洩露私人倉庫或孤立基地。</li>
 *     <li>定時落盤至版本化資料庫，並匯出本地 JSON／推送 GitHub {@code atlas-data} 分支／提供選用唯讀 HTTP 端點。</li>
 * </ul>
 */
public final class LivingAtlasManager implements BridgeModule, Listener {

    private static final long DB_FLUSH_INTERVAL_TICKS = 20L * 300L; // 每 5 分鐘批次落盤一次，降低 SSD 寫入放大

    private final SFUtilityBridge plugin;
    private final NamespacedKey contributePrefKey;
    private final LivingAtlasRepository repository;
    private final LivingAtlasPublisher publisher;

    private final Map<WeeklyCellKey, WeeklyCellRecord> weeklyCells = new ConcurrentHashMap<>();
    private final Map<WorldBiomeKey, WorldBiomeRecord> worldBiomes = new ConcurrentHashMap<>();
    private final Map<CounterKey, FacilityCounterRecord> facilityCounters = new ConcurrentHashMap<>();

    private final Set<WeeklyCellKey> dirtyCellKeys = ConcurrentHashMap.newKeySet();
    private final Set<WorldBiomeKey> dirtyBiomeKeys = ConcurrentHashMap.newKeySet();
    private final Set<CounterKey> dirtyCounterKeys = ConcurrentHashMap.newKeySet();

    /** (playerUuid:claimId) -> 上次計次時間毫秒 */
    private final Map<String, Long> claimVisitCooldowns = new ConcurrentHashMap<>();

    private volatile LivingAtlasConfig config;
    private BukkitTask sampleTask;
    private BukkitTask dbFlushTask;
    private BukkitTask publishTask;

    public LivingAtlasManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.contributePrefKey = new NamespacedKey(plugin, "sfu_atlas_contribute");
        this.repository = new LivingAtlasRepository(plugin.getDatabaseManager(), plugin.getLogger());
        this.publisher = new LivingAtlasPublisher(plugin.getDataFolder(), plugin.getLogger());
        this.config = LivingAtlasConfig.fromConfig(plugin.getConfig());
    }

    public void initializeDatabase() {
        repository.initialize();
        var loaded = repository.loadAllSync();
        weeklyCells.clear();
        weeklyCells.putAll(loaded.weeklyCells());
        worldBiomes.clear();
        worldBiomes.putAll(loaded.worldBiomes());
        facilityCounters.clear();
        facilityCounters.putAll(loaded.facilityCounters());
    }

    public void start() {
        restartTasks();
        publisher.reconfigureHttpServer(config);
        // 啟動後延遲 6 秒先建構並寫出一次初始本地快照（不強推 GitHub，待正常週期或手動指令推送）
        if (config.enabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (config.enabled()) {
                    exportSnapshotAsync(false);
                }
            }, 120L);
        }
    }

    @Override
    public String id() {
        return "living-atlas";
    }

    @Override
    public String displayName() {
        return "活體拓荒圖誌";
    }

    public boolean isFeatureEnabled() {
        return config.enabled();
    }

    public LivingAtlasConfig config() {
        return config;
    }

    public LivingAtlasPublisher publisher() {
        return publisher;
    }

    @Override
    public void reload() {
        this.config = LivingAtlasConfig.fromConfig(plugin.getConfig());
        restartTasks();
        publisher.reconfigureHttpServer(config);
    }

    public void shutdown() {
        stopTasks();
        publisher.stopHttpServer();
        flushDirtySync();
        claimVisitCooldowns.clear();
    }

    // ==================== 個人隱私偏好開關（PreferenceKey 聯動） ====================

    public boolean isContributeEnabledFor(@Nullable Player player) {
        if (!config.enabled() || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(contributePrefKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggleContribute(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isContributeEnabledFor(player);
        player.getPersistentDataContainer().set(contributePrefKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    // ==================== 公開設施事件掛鉤（由現有模組呼叫） ====================

    public void recordPublicClaimVisit(@Nullable Claim claim, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || claim == null || player == null || !claim.isPublic()) {
            return;
        }
        if (claim.owner().equals(player.getUniqueId())) {
            return; // 排除領地主人本人
        }
        if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player)) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(claim.worldName(), cfg.excludedWorlds())) {
            return;
        }

        long now = System.currentTimeMillis();
        long cooldownMs = cfg.claimVisitCooldownMinutes() * 60_000L;
        String claimId = claim.id().toString();
        String cdKey = player.getUniqueId() + ":" + claimId;
        Long last = claimVisitCooldowns.get(cdKey);
        if (!LivingAtlasPolicy.canRecordVisit(last, now, cooldownMs)) {
            return;
        }
        claimVisitCooldowns.put(cdKey, now);
        incrementCounter(AtlasModels.COUNTER_CLAIM_VISIT, claimId, claim.worldName(), now);
    }

    public void recordCablewayRide(@Nullable CablewayLine line, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || line == null || player == null) {
            return;
        }
        if (line.accessPolicy() != AccessPolicy.PUBLIC) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(line.worldName(), cfg.excludedWorlds())) {
            return;
        }
        incrementCounter(AtlasModels.COUNTER_CABLEWAY_RIDE, line.lineId().toString(), line.worldName(), System.currentTimeMillis());
    }

    public void recordPortalUse(@Nullable PortalFrequency freq, @Nullable PortalNode source, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || freq == null || source == null || player == null) {
            return;
        }
        if (freq.visibility() != PortalVisibility.PUBLIC) {
            return;
        }
        if (LivingAtlasPolicy.isExcludedWorld(source.world(), cfg.excludedWorlds())) {
            return;
        }
        incrementCounter(AtlasModels.COUNTER_PORTAL_USE, freq.id(), source.world(), System.currentTimeMillis());
    }

    public void recordWarpUse(@Nullable String warpName, @Nullable String worldName, @Nullable Player player) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || warpName == null || warpName.isBlank() || player == null) {
            return;
        }
        if (worldName != null && LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
            return;
        }
        String normalizedKey = warpName.trim().toLowerCase(Locale.ROOT);
        incrementCounter(AtlasModels.COUNTER_WARP_USE, normalizedKey, worldName != null ? worldName : "", System.currentTimeMillis());
    }

    // ==================== 建築方塊變動監聽 ====================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        recordArchitecturalDelta(event.getPlayer(), event.getBlockPlaced(), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        recordArchitecturalDelta(event.getPlayer(), event.getBlock(), false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        String prefix = event.getPlayer().getUniqueId().toString() + ":";
        claimVisitCooldowns.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private void recordArchitecturalDelta(@Nullable Player player, @Nullable Block block, boolean placed) {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled() || player == null || block == null) {
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (isSoulProjecting(player) || !isContributeEnabledFor(player)) {
            return;
        }
        World world = block.getWorld();
        String worldName = world.getName();
        if (LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
            return;
        }
        if (!LivingAtlasPolicy.isArchitecturalBlockName(block.getType().name())) {
            return;
        }

        int cx = LivingAtlasPolicy.toCellCoord(block.getX(), cfg.cellSizeBlocks());
        int cz = LivingAtlasPolicy.toCellCoord(block.getZ(), cfg.cellSizeBlocks());
        String weekKey = LivingAtlasPolicy.isoWeekKey(Instant.now(), ZoneId.systemDefault());
        WeeklyCellKey key = new WeeklyCellKey(worldName, weekKey, cx, cz);

        weeklyCells.compute(key, (k, existing) -> {
            if (existing == null) {
                return new WeeklyCellRecord(
                        worldName, weekKey, cx, cz,
                        placed ? 1 : 0,
                        placed ? 0 : 1,
                        0, 0, 0,
                        "unknown"
                );
            }
            return new WeeklyCellRecord(
                    existing.world(), existing.weekKey(), existing.cx(), existing.cz(),
                    existing.placed() + (placed ? 1 : 0),
                    existing.broken() + (placed ? 0 : 1),
                    existing.travelWalk(), existing.travelVehicle(), existing.travelElytra(),
                    existing.dominantBiome()
            );
        });
        dirtyCellKeys.add(key);
    }

    // ==================== 低頻玩家足跡與生態域採樣 ====================

    private void tickSampleOnlinePlayers() {
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled()) {
            return;
        }
        Instant now = Instant.now();
        long nowMs = now.toEpochMilli();
        String weekKey = LivingAtlasPolicy.isoWeekKey(now, ZoneId.systemDefault());

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            if (player.getGameMode() == GameMode.SPECTATOR || isSoulProjecting(player) || isPlayerAfk(player)) {
                continue;
            }
            if (!isContributeEnabledFor(player)) {
                continue;
            }

            Location loc = player.getLocation();
            World world = loc.getWorld();
            if (world == null) {
                continue;
            }
            String worldName = world.getName();
            if (LivingAtlasPolicy.isExcludedWorld(worldName, cfg.excludedWorlds())) {
                continue;
            }

            int bx = loc.getBlockX();
            int by = loc.getBlockY();
            int bz = loc.getBlockZ();
            int cx = LivingAtlasPolicy.toCellCoord(bx, cfg.cellSizeBlocks());
            int cz = LivingAtlasPolicy.toCellCoord(bz, cfg.cellSizeBlocks());

            String biomeKey = LivingAtlasPolicy.normalizeBiomeKey(world.getBiome(bx, by, bz).getKey().toString());
            int walkInc = 0, vehicleInc = 0, elytraInc = 0;
            if (player.isGliding()) {
                elytraInc = 1;
            } else if (player.isInsideVehicle()) {
                vehicleInc = 1;
            } else {
                walkInc = 1;
            }

            WeeklyCellKey cellKey = new WeeklyCellKey(worldName, weekKey, cx, cz);
            boolean isNewCellThisWeek = !weeklyCells.containsKey(cellKey);
            final int wInc = walkInc;
            final int vInc = vehicleInc;
            final int eInc = elytraInc;

            weeklyCells.compute(cellKey, (k, existing) -> {
                if (existing == null) {
                    return new WeeklyCellRecord(worldName, weekKey, cx, cz, 0, 0, wInc, vInc, eInc, biomeKey);
                }
                String resolvedBiome = !"unknown".equals(biomeKey) ? biomeKey : existing.dominantBiome();
                return new WeeklyCellRecord(
                        existing.world(), existing.weekKey(), existing.cx(), existing.cz(),
                        existing.placed(), existing.broken(),
                        existing.travelWalk() + wInc,
                        existing.travelVehicle() + vInc,
                        existing.travelElytra() + eInc,
                        resolvedBiome
                );
            });
            dirtyCellKeys.add(cellKey);

            if (!"unknown".equals(biomeKey)) {
                WorldBiomeKey wbKey = new WorldBiomeKey(worldName, biomeKey);
                worldBiomes.compute(wbKey, (k, existing) -> {
                    if (existing == null) {
                        return new WorldBiomeRecord(worldName, biomeKey, nowMs, 1);
                    }
                    int nextCells = isNewCellThisWeek ? existing.exploredCells() + 1 : existing.exploredCells();
                    return new WorldBiomeRecord(existing.world(), existing.biomeKey(), existing.firstSeenAt(), nextCells);
                });
                dirtyBiomeKeys.add(wbKey);
            }
        }
    }

    // ==================== 快照匯出與推送 ====================

    public CompletableFuture<PublishOutcome> exportSnapshotAsync(boolean pushGithub) {
        if (!Bukkit.isPrimaryThread()) {
            CompletableFuture<PublishOutcome> future = new CompletableFuture<>();
            Bukkit.getScheduler().runTask(plugin, () ->
                    exportSnapshotAsync(pushGithub).whenComplete((res, ex) -> {
                        if (ex != null) future.completeExceptionally(ex);
                        else future.complete(res);
                    }));
            return future;
        }
        String json = LivingAtlasSnapshotBuilder.buildSnapshotJson(
                plugin,
                config,
                weeklyCells.values(),
                worldBiomes.values(),
                facilityCounters,
                Instant.now()
        );
        return publisher.publishAsync(json, config, pushGithub);
    }

    public int countActiveWorlds() {
        Set<String> worlds = new HashSet<>();
        for (WeeklyCellRecord r : weeklyCells.values()) {
            worlds.add(r.world());
        }
        for (WorldBiomeRecord b : worldBiomes.values()) {
            worlds.add(b.world());
        }
        return worlds.size();
    }

    public int countDiscoveredBiomes(String worldName) {
        int c = 0;
        for (WorldBiomeRecord b : worldBiomes.values()) {
            if (worldName.equals(b.world())) {
                c++;
            }
        }
        return c;
    }

    public double getOverworldCoveragePercent() {
        Set<String> discovered = new HashSet<>();
        for (WorldBiomeRecord b : worldBiomes.values()) {
            if ("world".equalsIgnoreCase(b.world())) {
                discovered.add(b.biomeKey());
            }
        }
        return LivingAtlasPolicy.computeBiomeCoveragePercent(LivingAtlasPolicy.WorldCategory.OVERWORLD, discovered);
    }

    // ==================== 玩家與管理員指令處理 ====================

    public void handlePlayerAtlasCommand(CommandSender sender) {
        if (!config.enabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e[活體拓荒圖誌] 此模組目前尚未啟用（gameplay/living-atlas.yml）。"));
            return;
        }
        if (sender instanceof Player player && plugin.getBedrockFormManager() != null
                && plugin.getBedrockFormManager().isBedrockPlayer(player)) {
            if (plugin.getBedrockFormManager().openLivingAtlasForm(player)) {
                return;
            }
        }

        double overworldPct = getOverworldCoveragePercent();
        int trackedWorlds = Math.max(1, countActiveWorlds());
        String url = config.webUrl();

        sender.sendMessage(BaseMenu.colorizeItemText("&6&l══════ 🗺 伺服器活體拓荒圖誌（Living Atlas） ══════"));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7主世界生態域探索進度：&e" + overworldPct + "% &8｜ &7已收錄世界：&f" + trackedWorlds + " 個 &8｜ &7格網解析度：&f"
                        + config.cellSizeBlocks() + "×" + config.cellSizeBlocks() + " 格"
        ));
        if (sender instanceof Player p) {
            boolean contrib = isContributeEnabledFor(p);
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&7個人匿名拓荒統計貢獻：" + (contrib ? "&a✔ 開啟中" : "&c✘ 已關閉")
                            + " &8（可於 /sfu 個人設定隨時切換）"
            ));
        }

        Component linkLine = Component.text("▸ 點擊開啟網頁互動熱力地圖：", NamedTextColor.GOLD)
                .append(Component.text(url, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(url))
                        .hoverEvent(HoverEvent.showText(Component.text("點擊在瀏覽器開啟伺服器活體拓荒圖誌", NamedTextColor.YELLOW))));
        sender.sendMessage(linkLine);
    }

    public void handleAdminCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("sfutilitybridge.admin")) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        String sub = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (sub) {
            case "status" -> sendAdminStatus(sender);
            case "export" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 正在彙整並寫出本地圖誌快照..."));
                exportSnapshotAsync(false).thenAccept(outcome -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (outcome.localWritten()) {
                        sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] 本地快照已匯出：&f" + outcome.localPath()));
                    } else {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[LivingAtlas] 本地匯出失敗或設定已停用，請查看後台日誌。"));
                    }
                }));
            }
            case "push" -> {
                sender.sendMessage(BaseMenu.colorizeItemText("&e[LivingAtlas] 正在彙整快照並推送至 GitHub 分支 &f" + config.githubBranch() + "&e..."));
                exportSnapshotAsync(true).thenAccept(outcome -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (outcome.githubSucceeded()) {
                        sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] " + outcome.githubMessage()));
                    } else {
                        sender.sendMessage(BaseMenu.colorizeItemText("&c[LivingAtlas] " + outcome.githubMessage()));
                    }
                }));
            }
            case "reset" -> {
                if (args.length < 3 || args[2].isBlank()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfbridge atlas reset <世界名稱>"));
                    return;
                }
                String targetWorld = args[2].trim();
                resetWorldData(targetWorld);
                sender.sendMessage(BaseMenu.colorizeItemText("&a[LivingAtlas] 已清除世界 &f" + targetWorld + " &a的歷史拓荒圖誌資料。"));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/sfbridge atlas [status|export|push|reset <世界名稱>]"
            ));
        }
    }

    public List<String> tabCompleteAdmin(String[] args) {
        if (args.length == 2) {
            return List.of("status", "export", "push", "reset").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 3 && "reset".equalsIgnoreCase(args[1])) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            Set<String> worlds = new LinkedHashSet<>();
            for (World w : Bukkit.getWorlds()) worlds.add(w.getName());
            for (WeeklyCellRecord r : weeklyCells.values()) worlds.add(r.world());
            return worlds.stream().filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }

    public void resetWorldData(String worldName) {
        weeklyCells.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyCellKeys.removeIf(k -> worldName.equals(k.world()));
        worldBiomes.keySet().removeIf(k -> worldName.equals(k.world()));
        dirtyBiomeKeys.removeIf(k -> worldName.equals(k.world()));
        facilityCounters.entrySet().removeIf(e -> worldName.equals(e.getValue().world()));
        dirtyCounterKeys.removeIf(k -> !facilityCounters.containsKey(k));
        repository.deleteWorldSync(worldName);
        if (config.enabled()) {
            exportSnapshotAsync(false);
        }
    }

    private void sendAdminStatus(CommandSender sender) {
        LivingAtlasConfig cfg = this.config;
        PublishOutcome last = publisher.getLastOutcome();
        sender.sendMessage(BaseMenu.colorizeItemText("&6&l══════ Living Atlas 運行狀態 ══════"));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7模組狀態：" + (cfg.enabled() ? "&a啟用" : "&c停用")
                        + " &8｜ &7格網：&f" + cfg.cellSizeBlocks() + "×" + cfg.cellSizeBlocks()
                        + " &8｜ &7隱私門檻：&f≥" + cfg.minCellActivityThreshold()
                        + " &8｜ &7歷史週數：&f" + cfg.historyWeeks() + " 週"
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7週格網紀錄：&e" + weeklyCells.size()
                        + " &8｜ &7生態域紀錄：&e" + worldBiomes.size()
                        + " &8｜ &7設施計數：&e" + facilityCounters.size()
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7GitHub 推送：" + (cfg.isGithubPushReady()
                        ? "&a就緒 &7(" + cfg.githubRepo() + "@" + cfg.githubBranch() + ")"
                        : (cfg.githubEnabled() ? "&e已啟用但未設定 Token" : "&7未啟用（僅本地匯出）"))
        ));
        sender.sendMessage(BaseMenu.colorizeItemText(
                "&7選用 HTTP 端點：" + (publisher.isHttpRunning()
                        ? "&a運行中 &7(http://" + cfg.httpBindHost() + ":" + cfg.httpPort() + cfg.httpPath() + ")"
                        : "&7關閉")
        ));
        if (last != null) {
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&7最近一次匯出：本地=" + (last.localWritten() ? "&a成功" : "&c失敗/略過")
                            + " &7｜ GitHub=" + (last.githubAttempted() ? (last.githubSucceeded() ? "&a成功" : "&c失敗") : "&7未執行")
                            + " &8(" + last.githubMessage() + ")"
            ));
        }
    }

    // ==================== 內部排程與持久化 ====================

    private void restartTasks() {
        stopTasks();
        LivingAtlasConfig cfg = this.config;
        if (!cfg.enabled()) {
            return;
        }
        long sampleTicks = cfg.sampleIntervalSeconds() * 20L;
        this.sampleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickSampleOnlinePlayers, sampleTicks, sampleTicks);
        this.dbFlushTask = Bukkit.getScheduler().runTaskTimer(plugin, this::flushDirtyAsync, DB_FLUSH_INTERVAL_TICKS, DB_FLUSH_INTERVAL_TICKS);
        long syncTicks = cfg.syncIntervalMinutes() * 60L * 20L;
        this.publishTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            flushDirtyAsync();
            exportSnapshotAsync(cfg.isGithubPushReady());
        }, syncTicks, syncTicks);
    }

    private void stopTasks() {
        if (sampleTask != null) {
            sampleTask.cancel();
            sampleTask = null;
        }
        if (dbFlushTask != null) {
            dbFlushTask.cancel();
            dbFlushTask = null;
        }
        if (publishTask != null) {
            publishTask.cancel();
            publishTask = null;
        }
    }

    private void incrementCounter(String kind, String entityId, String world, long nowMs) {
        CounterKey key = new CounterKey(kind, entityId);
        facilityCounters.compute(key, (k, existing) -> {
            long next = (existing == null ? 0L : existing.totalCount()) + 1L;
            String resolvedWorld = (world != null && !world.isBlank()) ? world : (existing != null ? existing.world() : "");
            return new FacilityCounterRecord(kind, entityId, resolvedWorld, next, nowMs);
        });
        dirtyCounterKeys.add(key);
    }

    private void flushDirtyAsync() {
        DirtySnapshot snap = drainDirtySnapshot();
        if (snap == null) {
            return;
        }
        repository.saveBatchAsync(snap.cells(), snap.biomes(), snap.counters(), snap.keepWeeks());
    }

    private void flushDirtySync() {
        DirtySnapshot snap = drainDirtySnapshot();
        if (snap == null) {
            return;
        }
        repository.saveBatchSync(snap.cells(), snap.biomes(), snap.counters(), snap.keepWeeks());
    }

    private record DirtySnapshot(
            List<WeeklyCellRecord> cells,
            List<WorldBiomeRecord> biomes,
            List<FacilityCounterRecord> counters,
            Set<String> keepWeeks
    ) {
    }

    private @Nullable DirtySnapshot drainDirtySnapshot() {
        if (dirtyCellKeys.isEmpty() && dirtyBiomeKeys.isEmpty() && dirtyCounterKeys.isEmpty()) {
            return null;
        }
        List<WeeklyCellRecord> cells = new ArrayList<>();
        for (WeeklyCellKey k : new ArrayList<>(dirtyCellKeys)) {
            dirtyCellKeys.remove(k);
            WeeklyCellRecord rec = weeklyCells.get(k);
            if (rec != null) cells.add(rec);
        }
        List<WorldBiomeRecord> biomes = new ArrayList<>();
        for (WorldBiomeKey k : new ArrayList<>(dirtyBiomeKeys)) {
            dirtyBiomeKeys.remove(k);
            WorldBiomeRecord rec = worldBiomes.get(k);
            if (rec != null) biomes.add(rec);
        }
        List<FacilityCounterRecord> counters = new ArrayList<>();
        for (CounterKey k : new ArrayList<>(dirtyCounterKeys)) {
            dirtyCounterKeys.remove(k);
            FacilityCounterRecord rec = facilityCounters.get(k);
            if (rec != null) counters.add(rec);
        }

        Set<String> keepWeeks = new LinkedHashSet<>(
                LivingAtlasPolicy.recentWeekKeys(Instant.now(), ZoneId.systemDefault(), config.historyWeeks())
        );
        // 同步清理記憶體中的過期週格網
        weeklyCells.keySet().removeIf(k -> !keepWeeks.contains(k.weekKey()));

        return new DirtySnapshot(cells, biomes, counters, keepWeeks);
    }

    private boolean isSoulProjecting(Player player) {
        return plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player);
    }

    private boolean isPlayerAfk(Player player) {
        return plugin.getAfkProtectionManager() != null && plugin.getAfkProtectionManager().isAfk(player);
    }
}
