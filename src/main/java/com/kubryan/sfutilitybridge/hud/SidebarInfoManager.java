package com.kubryan.sfutilitybridge.hud;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.RtpService;
import io.github.thebusybiscuit.slimefun4.api.geo.GEOResource;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.bukkit.scoreboard.Team;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class SidebarInfoManager implements Listener {

    private static final int MAX_MINECRAFT_LINES = 15;
    private static final int SETTINGS_FORMAT_VERSION = 1;
    private static final String DIVIDER_LINE = "&8&m----------------------";
    private static final DecimalFormat TPS_FORMAT = new DecimalFormat("0.0");

    // 15 組唯一不可見 entry，對應 Minecraft 側邊計分板最大 15 行限制
    private static final String[] LINE_ENTRIES = {
            "\u00a70\u00a7r", "\u00a71\u00a7r", "\u00a72\u00a7r", "\u00a73\u00a7r", "\u00a74\u00a7r",
            "\u00a75\u00a7r", "\u00a76\u00a7r", "\u00a77\u00a7r", "\u00a78\u00a7r", "\u00a79\u00a7r",
            "\u00a7a\u00a7r", "\u00a7b\u00a7r", "\u00a7c\u00a7r", "\u00a7d\u00a7r", "\u00a7e\u00a7r"
    };

    private static final Map<String, String> BIOME_NAMES = createBiomeNameMap();
    private final Map<String, String> dynamicGeoSummaryCache = new ConcurrentHashMap<>();

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;
    private final NamespacedKey moduleOverridesKey;
    private final NamespacedKey settingsVersionKey;

    private final Map<UUID, PlayerBoard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerSidebarPrefs> prefsCache = new ConcurrentHashMap<>();
    private final Map<ScoreboardModule, ModuleAdminConfig> moduleConfigs = new EnumMap<>(ScoreboardModule.class);

    private BukkitTask updateTask;
    private boolean featureEnabled;
    private boolean defaultEnabled;
    private long updateIntervalTicks;
    private int maxLines;
    private String rawBoardTitle;

    // ClearLag 軟依賴掃地倒數追蹤（無需 PlaceholderAPI，透過 EntityRemoveEvent 時間窗校準）
    private boolean clearLagAvailable;
    private boolean clearLagDebug;
    private ClearLagCountdownTracker clearLagTracker;
    private boolean clearLagEventRegistered;

    public SidebarInfoManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        // 沿用既有總開關鍵名，確保舊玩家設定不遺失
        this.toggleKey = new NamespacedKey(plugin, "sidebar_info_enabled");
        this.moduleOverridesKey = new NamespacedKey(plugin, "sidebar_module_overrides");
        this.settingsVersionKey = new NamespacedKey(plugin, "sidebar_settings_version");
        loadConfig();
    }

    private void loadConfig() {
        this.featureEnabled = plugin.getConfig().getBoolean("sidebar.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("sidebar.default-enabled", true);
        this.updateIntervalTicks = Math.max(5L, plugin.getConfig().getLong("sidebar.update-ticks", 10L));
        this.maxLines = Math.clamp(plugin.getConfig().getInt("sidebar.max-lines", MAX_MINECRAFT_LINES), 1, MAX_MINECRAFT_LINES);
        this.rawBoardTitle = plugin.getConfig().getString("sidebar.title", "&b&l✦ 探索與狀態資訊 ✦");
        this.clearLagDebug = plugin.getConfig().getBoolean("sidebar.clearlag-debug", false);
        initClearLagTracker();

        moduleConfigs.clear();
        ConfigurationSection modulesSec = plugin.getConfig().getConfigurationSection("sidebar.modules");
        for (ScoreboardModule module : ScoreboardModule.values()) {
            ConfigurationSection entry = findModuleConfigSection(modulesSec, module);
            boolean adminEnabled = (entry != null) ? entry.getBoolean("enabled", true) : true;
            boolean modDefault = (entry != null)
                    ? entry.getBoolean("default-enabled", module.fallbackDefaultEnabled())
                    : module.fallbackDefaultEnabled();
            moduleConfigs.put(module, new ModuleAdminConfig(adminEnabled, modDefault));
        }
    }

    private static ConfigurationSection findModuleConfigSection(ConfigurationSection parent, ScoreboardModule module) {
        if (parent == null) {
            return null;
        }
        ConfigurationSection byConfigKey = parent.getConfigurationSection(module.configKey());
        if (byConfigKey != null) {
            return byConfigKey;
        }
        return parent.getConfigurationSection(module.id());
    }

    public void start() {
        stopTask();
        if (!featureEnabled) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshPlayerBoard(player);
        }
        this.updateTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAll, 5L, updateIntervalTicks);
    }

    public void reload() {
        loadConfig();
        prefsCache.clear();
        dynamicGeoSummaryCache.clear();
        if (!featureEnabled) {
            shutdown();
            return;
        }
        for (UUID uuid : new ArrayList<>(boards.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                removeBoard(player);
            }
        }
        boards.clear();
        start();
    }

    public void shutdown() {
        stopTask();
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeBoard(player);
        }
        boards.clear();
        prefsCache.clear();
        dynamicGeoSummaryCache.clear();
    }

    private void stopTask() {
        if (this.updateTask != null) {
            this.updateTask.cancel();
            this.updateTask = null;
        }
    }

    // =========================================================================
    // 玩家與管理員設定存取
    // =========================================================================

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public int getMaxLines() {
        return maxLines;
    }

    public boolean isModuleAdminEnabled(ScoreboardModule module) {
        if (!featureEnabled || module == null) {
            return false;
        }
        ModuleAdminConfig cfg = moduleConfigs.get(module);
        return cfg == null || cfg.adminEnabled();
    }

    public boolean isModuleDefaultEnabled(ScoreboardModule module) {
        if (module == null) {
            return false;
        }
        ModuleAdminConfig cfg = moduleConfigs.get(module);
        return cfg != null ? cfg.defaultEnabled() : module.fallbackDefaultEnabled();
    }

    public boolean isSidebarEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Boolean stored = getPrefs(player).masterOverride();
        return stored != null ? stored : defaultEnabled;
    }

    public boolean isModuleEnabledFor(Player player, ScoreboardModule module) {
        if (!isModuleAdminEnabled(module) || player == null) {
            return false;
        }
        Boolean override = getPrefs(player).moduleOverrides().get(module);
        return override != null ? override : isModuleDefaultEnabled(module);
    }

    public int getEnabledModuleCount(Player player) {
        int count = 0;
        for (ScoreboardModule module : ScoreboardModule.values()) {
            if (isModuleEnabledFor(player, module)) {
                count++;
            }
        }
        return count;
    }

    public int getAdminEnabledModuleCount() {
        int count = 0;
        for (ScoreboardModule module : ScoreboardModule.values()) {
            if (isModuleAdminEnabled(module)) {
                count++;
            }
        }
        return count;
    }

    /**
     * 切換計分板總開關；關閉時隱藏計分板但保留各模組的個人選擇。
     */
    public boolean toggleSidebar(Player player) {
        PlayerSidebarPrefs current = getPrefs(player);
        boolean next = !isSidebarEnabledFor(player);
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        pdc.set(settingsVersionKey, PersistentDataType.INTEGER, SETTINGS_FORMAT_VERSION);

        prefsCache.put(player.getUniqueId(), new PlayerSidebarPrefs(next, current.moduleOverrides()));
        refreshPlayerBoard(player);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    /**
     * 切換單一模組開關並立即刷新計分板。
     */
    public boolean toggleModule(Player player, ScoreboardModule module) {
        if (player == null || module == null || !isModuleAdminEnabled(module)) {
            return false;
        }
        PlayerSidebarPrefs current = getPrefs(player);
        boolean next = !isModuleEnabledFor(player, module);

        Map<ScoreboardModule, Boolean> updatedOverrides = new EnumMap<>(ScoreboardModule.class);
        updatedOverrides.putAll(current.moduleOverrides());
        if (next == isModuleDefaultEnabled(module)) {
            updatedOverrides.remove(module);
        } else {
            updatedOverrides.put(module, next);
        }

        saveModuleOverridesToPdc(player, updatedOverrides);
        prefsCache.put(player.getUniqueId(), new PlayerSidebarPrefs(current.masterOverride(), updatedOverrides));
        refreshPlayerBoard(player);
        return next;
    }

    /**
     * 恢復預設：同時清除個人總開關與模組覆寫，回到管理員設定檔預設值。
     */
    public void resetPlayerSettings(Player player) {
        if (player == null) {
            return;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.remove(toggleKey);
        pdc.remove(moduleOverridesKey);
        pdc.set(settingsVersionKey, PersistentDataType.INTEGER, SETTINGS_FORMAT_VERSION);

        prefsCache.put(player.getUniqueId(), new PlayerSidebarPrefs(null, new EnumMap<>(ScoreboardModule.class)));
        refreshPlayerBoard(player);
    }

    private PlayerSidebarPrefs getPrefs(Player player) {
        return prefsCache.computeIfAbsent(player.getUniqueId(), uuid -> loadPrefsFromPdc(player));
    }

    private PlayerSidebarPrefs loadPrefsFromPdc(Player player) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Byte masterByte = pdc.get(toggleKey, PersistentDataType.BYTE);
        Boolean masterOverride = (masterByte == null) ? null : (masterByte == (byte) 1);

        Map<ScoreboardModule, Boolean> overrides = new EnumMap<>(ScoreboardModule.class);
        String rawOverrides = pdc.get(moduleOverridesKey, PersistentDataType.STRING);
        if (rawOverrides != null && !rawOverrides.isBlank()) {
            for (String token : rawOverrides.split(",")) {
                int sep = token.indexOf(':');
                if (sep <= 0 || sep >= token.length() - 1) {
                    continue;
                }
                ScoreboardModule module = ScoreboardModule.fromKey(token.substring(0, sep));
                if (module == null) {
                    // 安全忽略未知模組 ID
                    continue;
                }
                String flag = token.substring(sep + 1).trim();
                if ("1".equals(flag) || "true".equalsIgnoreCase(flag)) {
                    overrides.put(module, true);
                } else if ("0".equals(flag) || "false".equalsIgnoreCase(flag)) {
                    overrides.put(module, false);
                }
            }
        }
        return new PlayerSidebarPrefs(masterOverride, overrides);
    }

    private void saveModuleOverridesToPdc(Player player, Map<ScoreboardModule, Boolean> overrides) {
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(settingsVersionKey, PersistentDataType.INTEGER, SETTINGS_FORMAT_VERSION);
        if (overrides.isEmpty()) {
            pdc.remove(moduleOverridesKey);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<ScoreboardModule, Boolean> entry : overrides.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(entry.getKey().id()).append(':').append(Boolean.TRUE.equals(entry.getValue()) ? '1' : '0');
        }
        pdc.set(moduleOverridesKey, PersistentDataType.STRING, sb.toString());
    }

    // =========================================================================
    // 事件監聽與定時刷新
    // =========================================================================

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                refreshPlayerBoard(player);
            }
        }, 5L);
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refreshPlayerBoard(player);
            }
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        boards.remove(uuid);
        prefsCache.remove(uuid);
    }

    private void tickAll() {
        if (!featureEnabled) {
            return;
        }
        String formattedTps = formatTps(Bukkit.getTPS()[0]);

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (plugin.getQuestManager() != null) {
                plugin.getQuestManager().recordPlayerExploration(player, player.getLocation());
            }
            updateBoardWithTps(player, formattedTps);
        }
    }

    public void refreshPlayerBoard(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        updateBoardWithTps(player, formatTps(Bukkit.getTPS()[0]));
    }

    // =========================================================================
    // 計分板建立、渲染與 15 行硬性保護
    // =========================================================================

    private boolean setupBoard(Player player) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) {
            return false;
        }
        // 不強制覆蓋其他插件已經指派給玩家的獨立計分板
        Scoreboard mainBoard = manager.getMainScoreboard();
        if (!player.getScoreboard().equals(mainBoard) && !boards.containsKey(player.getUniqueId())) {
            return false;
        }

        Scoreboard board = manager.getNewScoreboard();
        Objective obj = board.registerNewObjective("sfub_info", Criteria.DUMMY, BaseMenu.colorizeTitle(rawBoardTitle));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);
        obj.numberFormat(NumberFormat.blank());

        Team[] teams = new Team[MAX_MINECRAFT_LINES];
        for (int i = 0; i < MAX_MINECRAFT_LINES; i++) {
            Team team = board.registerNewTeam("sfub_l_" + i);
            team.addEntry(LINE_ENTRIES[i]);
            teams[i] = team;
        }

        player.setScoreboard(board);
        boards.put(player.getUniqueId(), new PlayerBoard(board, obj, teams));
        return true;
    }

    private void removeBoard(Player player) {
        PlayerBoard removed = boards.remove(player.getUniqueId());
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (removed != null && manager != null && player.isOnline()
                && player.getScoreboard().equals(removed.scoreboard)) {
            player.setScoreboard(manager.getMainScoreboard());
        }
    }

    private void updateBoardWithTps(Player player, String formattedTps) {
        if (!featureEnabled || !isSidebarEnabledFor(player)) {
            if (boards.containsKey(player.getUniqueId())) {
                removeBoard(player);
            }
            return;
        }

        List<String> lines = buildLinesForPlayer(player, formattedTps);
        if (lines.isEmpty()) {
            // 所有模組均關閉時直接隱藏計分板，避免只剩空標題
            if (boards.containsKey(player.getUniqueId())) {
                removeBoard(player);
            }
            return;
        }

        PlayerBoard pb = boards.get(player.getUniqueId());
        if (pb == null) {
            if (!setupBoard(player)) {
                return;
            }
            pb = boards.get(player.getUniqueId());
            if (pb == null) {
                return;
            }
        } else if (!player.getScoreboard().equals(pb.scoreboard)) {
            // 若其他插件中途接管計分板，不強行搶回
            boards.remove(player.getUniqueId());
            return;
        }

        int newCount = Math.min(lines.size(), maxLines);
        boolean lineCountChanged = (newCount != pb.activeLineCount);

        for (int i = 0; i < newCount; i++) {
            String rawText = lines.get(i);
            if (!rawText.equals(pb.lastRawLines[i])) {
                pb.teams[i].prefix(BaseMenu.colorizeTitle(rawText));
                pb.lastRawLines[i] = rawText;
            }
            if (lineCountChanged) {
                pb.objective.getScore(LINE_ENTRIES[i]).setScore(newCount - i);
            }
        }

        for (int i = newCount; i < pb.activeLineCount; i++) {
            pb.scoreboard.resetScores(LINE_ENTRIES[i]);
            pb.lastRawLines[i] = null;
        }

        pb.activeLineCount = newCount;
    }

    private List<String> buildLinesForPlayer(Player player, String formattedTps) {
        Location loc = player.getLocation();
        World world = loc.getWorld();

        List<String> bodyBeforePerf = new ArrayList<>(ScoreboardModule.values().length);
        String perfLine = null;

        String cachedBiomeId = null;

        for (ScoreboardModule module : ScoreboardModule.values()) {
            if (!isModuleEnabledFor(player, module)) {
                continue;
            }
            String rendered = switch (module) {
                case WORLD -> "&7世界：&f" + resolveWorldDisplay(world);
                case COORDINATES -> "&7座標：&a" + loc.getBlockX() + "&7, &a" + loc.getBlockY()
                        + "&7, &a" + loc.getBlockZ() + " &8[" + getCardinalDirection(loc.getYaw()) + "]";
                case BIOME -> {
                    if (cachedBiomeId == null) {
                        cachedBiomeId = resolveBiomeId(loc);
                    }
                    yield "&7生態：&e" + translateBiome(cachedBiomeId);
                }
                case GEO_RESOURCE -> {
                    Biome biome = loc.getBlock().getBiome();
                    if (cachedBiomeId == null) {
                        cachedBiomeId = biome.getKey().getKey().toLowerCase(Locale.ROOT);
                    }
                    yield "&7資源：&6" + resolveDynamicSlimefunGeoHint(player, world, biome, cachedBiomeId);
                }
                case TIME_WEATHER -> "&7時間：&f" + formatTimeWeather(player, world, loc);
                case LIGHT_LEVEL -> "&7光照：" + formatLightLevel(loc);
                case ONLINE_PLAYERS -> "&7在線：&b" + countVisibleOnlinePlayers(player) + " &8/ &7" + Bukkit.getMaxPlayers();
                case EXPERIENCE_LEVEL -> {
                    String lvl = "&7等級：" + formatExperienceLevel(player);
                    var mcmmo = plugin.getMcMmoBridgeManager();
                    if (mcmmo != null && mcmmo.isAvailable()) {
                        int power = mcmmo.getPowerLevel(player);
                        if (power >= 0) {
                            yield lvl + " &8| &7戰力：&6" + power;
                        }
                    }
                    yield lvl;
                }
                case INVENTORY_FREE_SLOTS -> "&7空位：" + formatInventoryFreeSlots(player);
                case RTP_FREE_USES -> "&7RTP：" + formatRtpFreeUses(player);
                case MATERIAL_PROGRESS -> null;
                case SERVER_PERFORMANCE -> "&7TPS：" + formattedTps + " &8| &7延遲：" + formatPing(com.kubryan.sfutilitybridge.bedrock.PlayerPingResolver.getPing(player));
            };

            if (module == ScoreboardModule.MATERIAL_PROGRESS) {
                List<String> matLines = renderMaterialProgressLines(player);
                if (!matLines.isEmpty()) {
                    bodyBeforePerf.addAll(matLines);
                }
            } else if (module == ScoreboardModule.SERVER_PERFORMANCE) {
                perfLine = rendered;
            } else if (rendered != null) {
                bodyBeforePerf.add(rendered);
            }
        }

        if (perfLine != null) {
            // 若已安裝 ClearLag 並啟用自動清除，於 TPS 上方顯示精準掃地倒數（不與 ActionBar 搶版）
            String clearLagLine = formatClearLagCountdownLine();
            if (clearLagLine != null && bodyBeforePerf.size() + 1 < maxLines) {
                bodyBeforePerf.add(clearLagLine);
            }
        }

        int totalModuleLines = bodyBeforePerf.size() + (perfLine != null ? 1 : 0);
        if (totalModuleLines == 0) {
            return List.of();
        }

        // 嚴格計算行數上限（空白行與分隔線皆計入 maxLines，絕不超過 15 行）
        boolean includeDividers = (totalModuleLines + 2 <= maxLines);
        int usedLines = totalModuleLines + (includeDividers ? 2 : 0);
        boolean includeBlankBeforePerf = (perfLine != null && !bodyBeforePerf.isEmpty() && (usedLines + 1 <= maxLines));

        List<String> finalLines = new ArrayList<>(Math.min(maxLines, usedLines + (includeBlankBeforePerf ? 1 : 0)));
        if (includeDividers) {
            finalLines.add(DIVIDER_LINE);
        }
        finalLines.addAll(bodyBeforePerf);
        if (includeBlankBeforePerf) {
            finalLines.add(" ");
        }
        if (perfLine != null) {
            finalLines.add(perfLine);
        }
        if (includeDividers) {
            finalLines.add(DIVIDER_LINE);
        }

        if (finalLines.size() > maxLines) {
            return new ArrayList<>(finalLines.subList(0, maxLines));
        }
        return finalLines;
    }

    private List<String> renderMaterialProgressLines(Player player) {
        var pm = plugin.getMaterialPlannerManager();
        if (pm == null || !pm.isFeatureEnabled()) {
            return List.of();
        }
        var snap = pm.evaluatePinnedProgressForHud(player);
        if (snap == null) {
            return List.of();
        }
        List<String> lines = new ArrayList<>(5);
        String targetName = trimForSidebar(snap.result().targetName(), 12);
        lines.add("&b材料：&f" + targetName + " &e×" + snap.result().targetAmount());
        String pctLine = snap.hasUnresolvable()
                ? "&7進度：&e" + snap.percent() + "% &8(含不可拆)"
                : "&7進度：&a" + snap.percent() + "%";
        lines.add(pctLine);
        for (var missing : snap.topMissing()) {
            String matName = trimForSidebar(missing.key().getPlainDisplayName(), 11);
            String mark = missing.unresolvable() ? "&e⚠" : "";
            lines.add("&7缺：" + mark + "&f" + matName + " &c×" + missing.missing());
        }
        return lines;
    }

    private static String trimForSidebar(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, Math.max(1, maxChars - 1)) + "…";
    }

    @SuppressWarnings("unchecked")
    private void initClearLagTracker() {
        var cleanup = plugin.getItemCleanupManager();
        if (cleanup != null && cleanup.isEnabled()) {
            this.clearLagAvailable = false;
            return;
        }
        org.bukkit.plugin.PluginManager pm = Bukkit.getPluginManager();
        org.bukkit.plugin.Plugin cl = pm.getPlugin("ClearLag");
        if (cl == null) {
            cl = pm.getPlugin("ClearLagg");
        }
        if (cl == null || !cl.isEnabled()) {
            this.clearLagAvailable = false;
            return;
        }
        boolean autoEnabled = cl.getConfig().getBoolean("auto-removal.enabled", true);
        int interval = cl.getConfig().getInt("auto-removal.autoremoval-interval", 460);
        if (!autoEnabled || interval <= 0) {
            this.clearLagAvailable = false;
            return;
        }
        if (this.clearLagTracker == null) {
            this.clearLagTracker = new ClearLagCountdownTracker(interval, System.currentTimeMillis());
        } else {
            this.clearLagTracker.setInterval(interval);
        }
        this.clearLagAvailable = true;

        if (!clearLagEventRegistered) {
            try {
                Class<? extends org.bukkit.event.Event> removeEvt = (Class<? extends org.bukkit.event.Event>)
                        Class.forName("me.minebuilders.clearlag.events.EntityRemoveEvent");
                pm.registerEvent(removeEvt, this, org.bukkit.event.EventPriority.MONITOR,
                        (listener, event) -> handleClearLagRemoveEvent(event),
                        plugin, true);
                this.clearLagEventRegistered = true;
            } catch (Throwable ignored) {
                // 找不到事件類時仍可依設定檔週期循環倒數
            }
        }
    }

    private void handleClearLagRemoveEvent(org.bukkit.event.Event event) {
        ClearLagCountdownTracker tracker = this.clearLagTracker;
        if (tracker == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long elapsedBefore = tracker.elapsedSeconds(now);
        boolean wasSynced = tracker.isSynced();
        boolean accepted = tracker.onRemoveEvent(now);

        if (clearLagDebug) {
            String worldName = "?";
            String countStr = "?";
            try {
                Object worldObj = event.getClass().getMethod("getWorld").invoke(event);
                if (worldObj instanceof World w) {
                    worldName = w.getName();
                } else if (worldObj != null) {
                    worldName = worldObj.toString();
                }
            } catch (Throwable ignored) {
            }
            try {
                Object listObj = event.getClass().getMethod("getEntityList").invoke(event);
                if (listObj instanceof java.util.Collection<?> col) {
                    countStr = String.valueOf(col.size());
                }
            } catch (Throwable ignored) {
            }
            plugin.getLogger().info("[ClearLagDebug] "
                    + (accepted ? "採用" : "忽略")
                    + " | 世界=" + worldName
                    + " | 已過=" + elapsedBefore + "s/" + tracker.getIntervalSec() + "s"
                    + " | 移除數=" + countStr
                    + (wasSynced ? "" : " (首次對時)"));
        }
    }

    private String formatClearLagCountdownLine() {
        var cleanup = plugin.getItemCleanupManager();
        if (cleanup != null && cleanup.isEnabled()) {
            return cleanup.formatSidebarCountdownLine();
        }
        ClearLagCountdownTracker tracker = this.clearLagTracker;
        if (!clearLagAvailable || tracker == null) {
            return null;
        }
        long remain = tracker.remainingSeconds(System.currentTimeMillis());
        long min = remain / 60;
        long sec = remain % 60;
        String timeStr = String.format(java.util.Locale.ROOT, "%02d:%02d", min, sec);
        String color = (remain <= 10) ? "&c&l" : (remain <= 30 ? "&e" : "&a");
        return "&7掃地：" + color + timeStr;
    }

    // =========================================================================
    // 各模組資料來源格式化
    // =========================================================================

    private String resolveWorldDisplay(World world) {
        if (world == null) {
            return "unknown";
        }
        String worldKey = world.getName();
        String alias = plugin.getConfig().getString("world-aliases." + worldKey);
        if (alias != null && !alias.isBlank()) {
            return alias;
        }
        String legacy = plugin.getConfig().getString("worlds." + worldKey);
        if (legacy != null && !legacy.isBlank()) {
            return legacy;
        }
        return worldKey;
    }

    private static String resolveBiomeId(Location loc) {
        Biome biome = loc.getBlock().getBiome();
        return biome.getKey().getKey().toLowerCase(Locale.ROOT);
    }

    private static String formatTimeWeather(Player player, World world, Location loc) {
        if (world == null || world.getEnvironment() != World.Environment.NORMAL) {
            return "&8無晝夜循環";
        }
        long adjusted = (world.getTime() + 6000L) % 24000L;
        int hours = (int) (adjusted / 1000L);
        int minutes = (int) ((adjusted % 1000L) * 60L / 1000L);
        String timeStr = String.format(Locale.ROOT, "%02d:%02d", hours, minutes);

        String weather = resolveWeatherDisplay(player, world, loc);
        return "&f" + timeStr + " &8(" + weather + "&8)";
    }

    private static String resolveWeatherDisplay(Player player, World world, Location loc) {
        WeatherType playerWeather = player != null ? player.getPlayerWeather() : null;
        boolean storming;
        boolean thundering;

        if (playerWeather == WeatherType.CLEAR) {
            return "&e晴天";
        } else if (playerWeather == WeatherType.DOWNFALL) {
            storming = true;
            thundering = world.hasStorm() && world.isThundering();
        } else {
            // Minecraft 中只有同時 hasStorm() 且 isThundering() 才是真正雷雨；
            // 僅檢查 isThundering() 在放晴後可能因殘留旗標誤判為雷雨。
            storming = world.hasStorm();
            thundering = storming && world.isThundering();
        }

        if (!storming) {
            return "&e晴天";
        }

        if (loc != null) {
            int bx = loc.getBlockX();
            int by = loc.getBlockY();
            int bz = loc.getBlockZ();
            double temp = world.getTemperature(bx, by, bz);
            double humidity = world.getHumidity(bx, by, bz);

            // 乾燥生態域（沙漠、惡地、莽原等）不會降雨
            if (humidity <= 0.0 && temp >= 1.0) {
                return thundering ? "&c雷暴" : "&7陰天";
            }
            // 低溫生態域／高海拔會降雪而非降雨
            if (temp < 0.15) {
                return thundering ? "&c暴風雪" : "&f下雪";
            }
        }

        return thundering ? "&c雷雨" : "&b雨天";
    }

    private static String formatLightLevel(Location loc) {
        Block block = loc.getBlock();
        int total = block.getLightLevel();
        int fromBlocks = block.getLightFromBlocks();
        String color;
        if (total <= 0) {
            color = "&c";
        } else if (total <= 7) {
            color = "&e";
        } else {
            color = "&a";
        }
        return color + total + " &8(方塊 " + fromBlocks + ")";
    }

    private static long countVisibleOnlinePlayers(Player viewer) {
        return Bukkit.getOnlinePlayers().stream()
                .filter(viewer::canSee)
                .count();
    }

    private static String formatExperienceLevel(Player player) {
        int level = player.getLevel();
        int percent = Math.clamp(Math.round(player.getExp() * 100.0f), 0, 100);
        return "&aLv." + level + " &8(" + percent + "%)";
    }

    private static String formatInventoryFreeSlots(Player player) {
        ItemStack[] storage = player.getInventory().getStorageContents();
        int totalSlots = storage.length; // 主背包 + 快捷欄共 36 格，不含盔甲與副手
        int free = 0;
        for (ItemStack item : storage) {
            if (item == null || item.getType().isAir()) {
                free++;
            }
        }
        String color;
        if (free == 0) {
            color = "&c";
        } else if (free <= 4) {
            color = "&e";
        } else {
            color = "&a";
        }
        return color + free + " &8/ &7" + totalSlots + " 格";
    }

    private String formatRtpFreeUses(Player player) {
        if (plugin.getServiceManager() == null) {
            return "&8未啟用";
        }
        RtpService rtp = plugin.getServiceManager().getRtpService();
        if (rtp == null || !rtp.isEnabled()) {
            return "&8未啟用";
        }
        int remaining = rtp.getRemainingFreeUses(player);
        int max = rtp.getMaxFreeUses();
        int stored = rtp.getStoredUses(player);
        if (remaining > 0 && stored > 0) {
            return "&a" + remaining + "免費 &8+ &b" + stored + "預存";
        }
        if (stored > 0) {
            return "&b" + stored + " &7次預存";
        }
        String color = remaining > 0 ? "&a" : "&e";
        return color + remaining + " &8/ &7" + max + " 次免費";
    }

    private static String formatTps(double rawTps) {
        double capped = Math.min(20.0, Math.max(0.0, rawTps));
        String color;
        if (capped >= 19.5) {
            color = "&a";
        } else if (capped >= 17.0) {
            color = "&e";
        } else {
            color = "&c";
        }
        return color + TPS_FORMAT.format(capped);
    }

    private static String formatPing(int ping) {
        String color;
        if (ping < 80) {
            color = "&a";
        } else if (ping <= 180) {
            color = "&e";
        } else {
            color = "&c";
        }
        return color + ping + "ms";
    }

    private static String getCardinalDirection(float yaw) {
        float rot = (yaw % 360 + 360) % 360;
        if (rot >= 315 || rot < 45) {
            return "S 南";
        } else if (rot < 135) {
            return "W 西";
        } else if (rot < 225) {
            return "N 北";
        } else {
            return "E 東";
        }
    }

    private static String translateBiome(String biomeId) {
        String mapped = BIOME_NAMES.get(biomeId);
        if (mapped != null) {
            return mapped;
        }
        String[] parts = biomeId.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(' ');
            }
        }
        return sb.toString().trim();
    }

    /**
     * 動態查詢 Slimefun4 核心與全部已安裝擴充插件（SlimefunWarfare、TranscEndence、Galactifun、
     * Wildernether、DynaTech 等）向 {@code Slimefun.getRegistry().getGEOResources()} 註冊之地理資源，
     * 並依 {@code (世界維度, 生態域, Registry 註冊數)} 做記憶體快取，徹底消除終界／擴充資源盲區。
     */
    private String resolveDynamicSlimefunGeoHint(Player player, World world, Biome biome, String biomeId) {
        if (world == null || biome == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return resolveSlimefunGeoHint(biomeId);
        }
        try {
            var geoMap = Slimefun.getRegistry().getGEOResources();
            if (geoMap == null || geoMap.isEmpty()) {
                return resolveSlimefunGeoHint(biomeId);
            }
            World.Environment env = world.getEnvironment();
            String cacheKey = env.name() + "|" + biomeId + "|" + geoMap.size();
            String cached = dynamicGeoSummaryCache.get(cacheKey);
            if (cached != null) {
                return cached;
            }

            List<SlimefunHudBridgeHelper.GeoResourceEntry> entries = new ArrayList<>();
            for (GEOResource resource : geoMap.values()) {
                if (resource == null) {
                    continue;
                }
                try {
                    int supply = resource.getDefaultSupply(env, biome);
                    if (supply > 0) {
                        String rawName = null;
                        try {
                            rawName = resource.getName(player);
                        } catch (Throwable ignored) {
                        }
                        if (rawName == null || rawName.isBlank()) {
                            rawName = resource.getName();
                        }
                        String keyPath = resource.getKey() != null ? resource.getKey().getKey() : "";
                        entries.add(new SlimefunHudBridgeHelper.GeoResourceEntry(keyPath, rawName, supply));
                    }
                } catch (Throwable ignored) {
                    // 保護：個別擴充若尚未適配 1.21+/26.3 新生態域而不慎拋出例外，單獨跳過不影響其他資源
                }
            }
            String formatted = SlimefunHudBridgeHelper.formatSidebarGeoSummary(entries, 2);
            if (dynamicGeoSummaryCache.size() > 512) {
                dynamicGeoSummaryCache.clear();
            }
            dynamicGeoSummaryCache.put(cacheKey, formatted);
            return formatted;
        } catch (Throwable ignored) {
            return resolveSlimefunGeoHint(biomeId);
        }
    }

    private static String resolveSlimefunGeoHint(String biomeId) {
        if (biomeId.contains("nether") || biomeId.contains("crimson") || biomeId.contains("warped")
                || biomeId.contains("soul_sand") || biomeId.contains("basalt")) {
            return "下界冰";
        }
        if (biomeId.contains("end") || biomeId.equals("the_void")) {
            return "無地理資源";
        }
        if (biomeId.contains("ocean") || biomeId.contains("beach")) {
            return "高量石油 / 海鹽";
        }
        if (biomeId.contains("desert") || biomeId.contains("badlands")) {
            return "高量石油";
        }
        if (biomeId.contains("swamp")) {
            return "石油 / 海鹽";
        }
        if (biomeId.contains("river")) {
            return "海鹽 / 少量石油";
        }
        if (biomeId.contains("snow") || biomeId.contains("frozen") || biomeId.contains("ice") || biomeId.contains("grove") || biomeId.contains("peaks")) {
            return "冰 / 少量石油";
        }
        return "微量石油";
    }

    private static Map<String, String> createBiomeNameMap() {
        Map<String, String> map = new HashMap<>();
        map.put("plains", "平原");
        map.put("sunflower_plains", "向日葵平原");
        map.put("snowy_plains", "積雪平原");
        map.put("ice_spikes", "冰刺之地");
        map.put("desert", "沙漠");
        map.put("swamp", "沼澤");
        map.put("mangrove_swamp", "紅樹林沼澤");
        map.put("forest", "森林");
        map.put("flower_forest", "繁花森林");
        map.put("birch_forest", "樺木森林");
        map.put("old_growth_birch_forest", "原始樺木森林");
        map.put("dark_forest", "黑森林");
        map.put("pale_garden", "蒼白花園");
        map.put("old_growth_pine_taiga", "原始松木針葉林");
        map.put("old_growth_spruce_taiga", "原始雲杉針葉林");
        map.put("taiga", "針葉林");
        map.put("snowy_taiga", "積雪針葉林");
        map.put("savanna", "莽原");
        map.put("savanna_plateau", "莽原高地");
        map.put("windswept_hills", "風蝕丘陵");
        map.put("windswept_gravelly_hills", "風蝕礫質丘陵");
        map.put("windswept_forest", "風蝕森林");
        map.put("windswept_savanna", "風蝕莽原");
        map.put("jungle", "叢林");
        map.put("sparse_jungle", "稀疏叢林");
        map.put("bamboo_jungle", "竹林");
        map.put("badlands", "惡地");
        map.put("eroded_badlands", "風蝕惡地");
        map.put("wooded_badlands", "疏林惡地");
        map.put("meadow", "草甸");
        map.put("cherry_grove", "櫻花樹林");
        map.put("grove", "雪林");
        map.put("snowy_slopes", "積雪山坡");
        map.put("frozen_peaks", "冰凍山峰");
        map.put("jagged_peaks", "尖峭山峰");
        map.put("stony_peaks", "裸岩山峰");
        map.put("river", "河流");
        map.put("frozen_river", "結冰河流");
        map.put("beach", "沙灘");
        map.put("snowy_beach", "積雪沙灘");
        map.put("stony_shore", "石岸");
        map.put("warm_ocean", "溫暖海洋");
        map.put("lukewarm_ocean", "溫和海洋");
        map.put("deep_lukewarm_ocean", "溫和深海");
        map.put("ocean", "海洋");
        map.put("deep_ocean", "深海");
        map.put("cold_ocean", "冷水海洋");
        map.put("deep_cold_ocean", "冷水深海");
        map.put("frozen_ocean", "寒凍海洋");
        map.put("deep_frozen_ocean", "寒凍深海");
        map.put("mushroom_fields", "蘑菇島");
        map.put("dripstone_caves", "鐘乳石洞穴");
        map.put("lush_caves", "繁茂洞穴");
        map.put("deep_dark", "深淵");
        map.put("nether_wastes", "地獄荒原");
        map.put("warped_forest", "扭曲森林");
        map.put("crimson_forest", "緋紅森林");
        map.put("soul_sand_valley", "靈魂砂谷");
        map.put("basalt_deltas", "玄武岩三角洲");
        map.put("the_end", "終界");
        map.put("end_highlands", "終界高地");
        map.put("end_midlands", "終界中部");
        map.put("end_barrens", "終界荒地");
        map.put("small_end_islands", "終界小型島嶼");
        return map;
    }

    public static String translateBiomePublic(String biomeId) {
        return translateBiome(biomeId);
    }

    private record ModuleAdminConfig(boolean adminEnabled, boolean defaultEnabled) {}

    private record PlayerSidebarPrefs(
            Boolean masterOverride,
            Map<ScoreboardModule, Boolean> moduleOverrides
    ) {}

    private static final class PlayerBoard {
        final Scoreboard scoreboard;
        final Objective objective;
        final Team[] teams;
        final String[] lastRawLines = new String[MAX_MINECRAFT_LINES];
        int activeLineCount = 0;

        private PlayerBoard(Scoreboard scoreboard, Objective objective, Team[] teams) {
            this.scoreboard = scoreboard;
            this.objective = objective;
            this.teams = teams;
        }
    }
}