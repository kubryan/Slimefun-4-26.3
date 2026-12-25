package com.kubryan.sfutilitybridge.waypoint;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.hud.SidebarInfoManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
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

    private static final int MAX_NAME_LENGTH = 24;

    private final SFUtilityBridge plugin;
    private final File storageFile;
    private final WaypointRepository repository;
    private final Map<UUID, List<Waypoint>> playerWaypoints = new ConcurrentHashMap<>();
    private final Map<UUID, String> activeTrackingId = new ConcurrentHashMap<>();
    private final Map<String, ShareInvite> pendingShares = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastShareSentAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> suppressedActionBarUntilMs = new ConcurrentHashMap<>();

    private BukkitTask compassTask;
    private boolean featureEnabled;
    private int maxWaypointsPerPlayer;
    private double arrivalRadius;
    private int shareExpireSeconds;
    private int shareCooldownSeconds;

    public record CreateResult(boolean success, Waypoint waypoint, String errorMessage) {
        public static CreateResult ok(Waypoint wp) {
            return new CreateResult(true, wp, null);
        }

        public static CreateResult fail(String message) {
            return new CreateResult(false, null, message);
        }
    }

    public record ShareInvite(
            String inviteId,
            UUID senderUuid,
            String senderName,
            UUID receiverUuid,
            String waypointName,
            String worldName,
            int x,
            int y,
            int z,
            String biomeDisplay,
            Material icon,
            long expiresAtMs
    ) {
        public boolean isExpired() {
            return System.currentTimeMillis() > expiresAtMs;
        }
    }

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
        this.arrivalRadius = Math.max(1.5, plugin.getConfig().getDouble("waypoints.arrival-radius", 4.0));
        this.shareExpireSeconds = Math.clamp(plugin.getConfig().getInt("waypoints.share-expire-seconds", 60), 15, 300);
        this.shareCooldownSeconds = Math.clamp(plugin.getConfig().getInt("waypoints.share-cooldown-seconds", 10), 1, 120);
        load();
        if (!featureEnabled) {
            stopTask();
            activeTrackingId.clear();
            temporaryTargets.clear();
            pendingShares.clear();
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
        pendingShares.clear();
        suppressedActionBarUntilMs.clear();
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

    public int getShareExpireSeconds() {
        return shareExpireSeconds;
    }

    public List<Waypoint> getWaypoints(UUID uuid) {
        return Collections.unmodifiableList(playerWaypoints.getOrDefault(uuid, List.of()));
    }

    public Waypoint getWaypointById(UUID uuid, String id) {
        return findWaypoint(uuid, id);
    }

    public String getActiveTrackingId(UUID uuid) {
        return activeTrackingId.get(uuid);
    }

    public void stopTracking(UUID uuid) {
        activeTrackingId.remove(uuid);
        temporaryTargets.remove(uuid);
    }

    public static boolean isTemporaryTrackId(@org.jetbrains.annotations.Nullable String id) {
        return id != null && (id.startsWith(BIOME_TEMP_PREFIX) || id.startsWith(STRUCT_TEMP_PREFIX));
    }

    public @org.jetbrains.annotations.Nullable Waypoint getTemporaryTarget(UUID uuid) {
        return temporaryTargets.get(uuid);
    }

    public void startTemporaryTracking(
            Player player,
            String tempTrackId,
            String name,
            String worldName,
            int x,
            int y,
            int z,
            Material icon
    ) {
        if (player == null || tempTrackId == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        Waypoint wp = new Waypoint(
                tempTrackId,
                name,
                worldName,
                x, y, z,
                tempTrackId.startsWith(BIOME_TEMP_PREFIX) ? "生態域目標" : "原版遺蹟目標",
                icon != null ? icon : Material.COMPASS
        );
        temporaryTargets.put(uuid, wp);
        activeTrackingId.put(uuid, tempTrackId);
        evaluateNavigationForPlayer(player, true);
    }

    public CreateResult saveTemporaryAsPermanent(Player player) {
        if (player == null) {
            return CreateResult.fail("無效的玩家。");
        }
        Waypoint temp = temporaryTargets.get(player.getUniqueId());
        if (temp == null) {
            return CreateResult.fail("目前沒有進行中的生態域或遺蹟追蹤目標。");
        }
        CreateResult res = createWaypointManual(player, temp.worldName(), temp.x(), temp.y(), temp.z(), temp.name());
        if (res.success()) {
            temporaryTargets.remove(player.getUniqueId());
        }
        return res;
    }

    /**
     * 暫時讓位 ActionBar（供高優先即時通知如耐久警告／TPA 使用），逾時後自動恢復導航顯示而不中斷追蹤。
     */
    public void suppressActionBar(UUID uuid, long durationMs) {
        if (uuid == null || durationMs <= 0L) {
            return;
        }
        long until = System.currentTimeMillis() + durationMs;
        suppressedActionBarUntilMs.merge(uuid, until, Math::max);
    }

    public boolean toggleTracking(Player player, String waypointId) {
        UUID uuid = player.getUniqueId();
        if (waypointId.equals(activeTrackingId.get(uuid))) {
            activeTrackingId.remove(uuid);
            return false;
        }
        activeTrackingId.put(uuid, waypointId);
        evaluateNavigationForPlayer(player, true);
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

        String finalName = sanitizeWaypointName(customName, biomeDisplay + " #" + (list.size() + 1));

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

    /**
     * 手動輸入目標世界與 X、Y、Z 建立路徑點（含完整世界存在、高度範圍與上限檢查）。
     */
    public CreateResult createWaypointManual(
            Player player,
            String worldName,
            int x,
            int y,
            int z,
            String customName
    ) {
        if (!featureEnabled || player == null) {
            return CreateResult.fail("&c個人探索路徑點系統目前已停用。");
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return CreateResult.fail("&c靈魂出竅期間無法建立路徑點。");
        }
        UUID uuid = player.getUniqueId();
        List<Waypoint> list = playerWaypoints.computeIfAbsent(uuid, k -> new ArrayList<>());
        if (list.size() >= maxWaypointsPerPlayer) {
            return CreateResult.fail("&c你的個人路徑點已達上限（最多 " + maxWaypointsPerPlayer + " 個），請先刪除舊路徑點。");
        }
        if (worldName == null || worldName.isBlank()) {
            return CreateResult.fail("&c請選擇有效的目標世界。");
        }
        World targetWorld = Bukkit.getWorld(worldName);
        if (targetWorld == null) {
            return CreateResult.fail("&c目標世界「" + worldName + "」不存在或尚未載入。");
        }
        int minY = targetWorld.getMinHeight();
        int maxY = targetWorld.getMaxHeight() - 1;
        if (y < minY || y > maxY) {
            return CreateResult.fail("&cY 座標超出目標世界允許範圍（" + minY + " ~ " + maxY + "）。");
        }
        if (Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) {
            return CreateResult.fail("&cX 或 Z 座標超出合法世界邊界。");
        }

        String biomeDisplay = "手動座標";
        Material icon = Material.COMPASS;
        if (targetWorld.isChunkLoaded(x >> 4, z >> 4)) {
            String biomeKey = targetWorld.getBlockAt(x, y, z).getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
            biomeDisplay = SidebarInfoManager.translateBiomePublic(biomeKey);
            icon = resolveIconForBiome(biomeKey);
        }

        String worldAlias = BaseMenu.formatWorldDisplay(plugin, targetWorld.getName(), true)
                .replaceAll("&[0-9a-fk-orA-FK-OR]", "");
        String finalName = sanitizeWaypointName(customName, worldAlias + "座標 #" + (list.size() + 1));

        String id = UUID.randomUUID().toString().substring(0, 8);
        Waypoint wp = new Waypoint(id, finalName, targetWorld.getName(), x, y, z, biomeDisplay, icon);
        list.add(wp);
        activeTrackingId.put(uuid, id);
        save();

        if (plugin.getQuestManager() != null) {
            plugin.getQuestManager().recordStatIncrement(uuid, "waypoint_created", 1);
        }
        evaluateNavigationForPlayer(player, true);
        return CreateResult.ok(wp);
    }

    public static final String SQUAD_TRACK_PREFIX = "sq:";
    public static final String SQUAD_MEMBER_TRACK_PREFIX = "sqmem:";
    public static final String BIOME_TEMP_PREFIX = "biome:";
    public static final String STRUCT_TEMP_PREFIX = "struct:";

    public static String squadMemberTrackId(UUID memberUuid) {
        return SQUAD_MEMBER_TRACK_PREFIX + memberUuid;
    }

    public static @org.jetbrains.annotations.Nullable UUID parseSquadMemberTrackId(@org.jetbrains.annotations.Nullable String trackId) {
        if (trackId == null || !trackId.startsWith(SQUAD_MEMBER_TRACK_PREFIX)) {
            return null;
        }
        try {
            return UUID.fromString(trackId.substring(SQUAD_MEMBER_TRACK_PREFIX.length()));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public @org.jetbrains.annotations.Nullable UUID getTrackedSquadMember(UUID viewerUuid) {
        return parseSquadMemberTrackId(activeTrackingId.get(viewerUuid));
    }

    /**
     * 切換即時羅盤追蹤指定小隊隊友（與一般路徑點共用 ActionBar 羅盤，不自動抵達取消）。
     * 回傳 true 代表已啟動追蹤，false 代表已停止追蹤或無法追蹤。
     */
    public boolean toggleTrackingSquadMember(Player viewer, UUID targetUuid) {
        if (!featureEnabled || viewer == null || targetUuid == null || viewer.getUniqueId().equals(targetUuid)) {
            return false;
        }
        String trackId = squadMemberTrackId(targetUuid);
        if (trackId.equals(activeTrackingId.get(viewer.getUniqueId()))) {
            activeTrackingId.remove(viewer.getUniqueId());
            viewer.sendActionBar(Component.text("🧭 已停止追蹤小隊隊友", NamedTextColor.GRAY));
            return false;
        }
        if (!areSameSquad(viewer.getUniqueId(), targetUuid)) {
            viewer.sendMessage(BaseMenu.colorizeItemText("&c你與目標玩家不在同一個小隊，無法開啟隊友羅盤。"));
            return false;
        }
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) {
            viewer.sendMessage(BaseMenu.colorizeItemText("&e目標隊友目前離線，無法即時追蹤。"));
            return false;
        }
        temporaryTargets.remove(viewer.getUniqueId());
        activeTrackingId.put(viewer.getUniqueId(), trackId);
        evaluateNavigationForPlayer(viewer, true);
        return true;
    }

    private boolean areSameSquad(UUID a, UUID b) {
        var sqModule = plugin.getSquadModule();
        if (sqModule == null || !sqModule.getManager().isEnabled()) {
            return false;
        }
        var sa = sqModule.getManager().getPlayerSquad(a);
        var sb = sqModule.getManager().getPlayerSquad(b);
        return sa.isPresent() && sb.isPresent() && sa.get().squadId().equals(sb.get().squadId());
    }

    private final Map<UUID, Waypoint> temporaryTargets = new ConcurrentHashMap<>();

    public record SharedSquadWaypoint(
            UUID ownerUuid,
            String ownerName,
            Waypoint waypoint,
            String resourceId
    ) {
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
            if (plugin.getSquadModule() != null) {
                plugin.getSquadModule().getManager().unlinkResourceGlobally(
                        com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT,
                        com.kubryan.sfutilitybridge.squad.SquadModels.waypointResourceId(uuid, waypointId)
                );
            }
            save();
        }
        return removed;
    }

    public List<SharedSquadWaypoint> getSquadSharedWaypoints(UUID viewerUuid) {
        var sqModule = plugin.getSquadModule();
        if (sqModule == null || !sqModule.getManager().isModuleIntegrationEnabled(
                com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT)) {
            return List.of();
        }
        var links = sqModule.getManager().listSquadLinks(
                viewerUuid, com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT);
        if (links.isEmpty()) {
            return List.of();
        }
        List<SharedSquadWaypoint> result = new ArrayList<>();
        for (var link : links) {
            var key = com.kubryan.sfutilitybridge.squad.SquadModels.parseWaypointResourceId(link.resourceId());
            if (key == null) {
                continue;
            }
            Waypoint wp = getWaypointById(key.ownerUuid(), key.waypointId());
            if (wp == null) {
                continue;
            }
            String ownerName = sqModule.resolvePlayerName(key.ownerUuid());
            result.add(new SharedSquadWaypoint(key.ownerUuid(), ownerName, wp, link.resourceId()));
        }
        return result;
    }

    public boolean startTrackingSquadWaypoint(Player player, UUID ownerUuid, String waypointId) {
        if (player == null || ownerUuid == null || waypointId == null) {
            return false;
        }
        String resId = com.kubryan.sfutilitybridge.squad.SquadModels.waypointResourceId(ownerUuid, waypointId);
        String trackKey = SQUAD_TRACK_PREFIX + resId;
        if (trackKey.equals(activeTrackingId.get(player.getUniqueId()))) {
            activeTrackingId.remove(player.getUniqueId());
            return false;
        }
        if (findWaypoint(player.getUniqueId(), trackKey) == null) {
            return false;
        }
        activeTrackingId.put(player.getUniqueId(), trackKey);
        evaluateNavigationForPlayer(player, true);
        return true;
    }

    public CreateResult copySquadWaypoint(Player player, UUID ownerUuid, String waypointId) {
        if (player == null || ownerUuid == null || waypointId == null) {
            return CreateResult.fail("無效的共用路徑點。");
        }
        String resId = com.kubryan.sfutilitybridge.squad.SquadModels.waypointResourceId(ownerUuid, waypointId);
        Waypoint source = findWaypoint(player.getUniqueId(), SQUAD_TRACK_PREFIX + resId);
        if (source == null) {
            return CreateResult.fail("找不到該共用路徑點或權限已被撤銷。");
        }
        return createWaypointManual(player, source.worldName(), source.x(), source.y(), source.z(), source.name());
    }

    public boolean setWaypointIcon(Player player, String waypointId, @org.jetbrains.annotations.Nullable Material icon) {
        if (player == null || waypointId == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        List<Waypoint> list = playerWaypoints.get(uuid);
        if (list == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            Waypoint wp = list.get(i);
            if (wp.id().equals(waypointId)) {
                Material nextIcon = (icon != null && icon.isItem() && !icon.isAir()) ? icon : Material.CAMPFIRE;
                list.set(i, new Waypoint(wp.id(), wp.name(), wp.worldName(), wp.x(), wp.y(), wp.z(), wp.biomeDisplay(), nextIcon));
                save();
                return true;
            }
        }
        return false;
    }

    public boolean relocateWaypoint(Player player, String waypointId) {
        if (player == null || waypointId == null) {
            return false;
        }
        UUID uuid = player.getUniqueId();
        List<Waypoint> list = playerWaypoints.get(uuid);
        if (list == null) {
            return false;
        }
        Location loc = player.getLocation();
        World world = loc.getWorld();
        if (world == null) {
            return false;
        }
        for (int i = 0; i < list.size(); i++) {
            Waypoint wp = list.get(i);
            if (wp.id().equals(waypointId)) {
                String biomeKey = world.getBlockAt(loc).getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
                String biomeDisplay = SidebarInfoManager.translateBiomePublic(biomeKey);
                list.set(i, new Waypoint(
                        wp.id(), wp.name(), world.getName(),
                        loc.getBlockX(), loc.getBlockY(), loc.getBlockZ(),
                        biomeDisplay, wp.icon()
                ));
                save();
                evaluateNavigationForPlayer(player, true);
                return true;
            }
        }
        return false;
    }

    // ==================== 私密分享路徑點 ====================

    public boolean sendShareInvite(Player sender, String waypointId, Player target) {
        if (!featureEnabled || sender == null || target == null || !target.isOnline()) {
            return false;
        }
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-share-self",
                    "&c無法將路徑點分享給自己。");
            return false;
        }

        Waypoint wp = findWaypoint(sender.getUniqueId(), waypointId);
        if (wp == null) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-not-found",
                    "&c找不到該路徑點，可能已被刪除。");
            return false;
        }

        long now = System.currentTimeMillis();
        Long lastSent = lastShareSentAtMs.get(sender.getUniqueId());
        if (lastSent != null && (now - lastSent) < shareCooldownSeconds * 1000L) {
            long waitSec = Math.max(1L, ((shareCooldownSeconds * 1000L) - (now - lastSent) + 999L) / 1000L);
            BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-share-cooldown",
                    "&e分享過於頻繁，請於 &f%seconds% 秒 &e後再試。",
                    s -> s.replace("%seconds%", String.valueOf(waitSec)));
            return false;
        }

        purgeExpiredShares();

        // 若同一對分享者→接收者已有未處理邀請，直接替換成最新一筆，避免洗頻堆疊
        pendingShares.values().removeIf(inv ->
                inv.senderUuid().equals(sender.getUniqueId())
                        && inv.receiverUuid().equals(target.getUniqueId())
        );

        String inviteId = UUID.randomUUID().toString().substring(0, 8);
        ShareInvite invite = new ShareInvite(
                inviteId,
                sender.getUniqueId(),
                sender.getName(),
                target.getUniqueId(),
                wp.name(),
                wp.worldName(),
                wp.x(),
                wp.y(),
                wp.z(),
                wp.biomeDisplay(),
                wp.icon(),
                now + shareExpireSeconds * 1000L
        );
        pendingShares.put(inviteId, invite);
        lastShareSentAtMs.put(sender.getUniqueId(), now);

        String worldDisplay = BaseMenu.formatWorldDisplay(plugin, wp.worldName(), true);
        BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-share-sent",
                "&a已私密分享路徑點「&f%name%&a」給 &b%target%&a（有效時間 %seconds% 秒）。",
                s -> s.replace("%name%", wp.name())
                        .replace("%target%", target.getName())
                        .replace("%seconds%", String.valueOf(shareExpireSeconds)));

        deliverShareInviteToReceiver(target, invite, worldDisplay);
        return true;
    }

    private void deliverShareInviteToReceiver(Player target, ShareInvite invite, String worldDisplay) {
        target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.35f);

        BedrockFormManager bedrock = plugin.getBedrockFormManager();
        if (bedrock != null && bedrock.isAvailableFor(target)) {
            bedrock.openWaypointShareInviteModal(target, invite);
            return;
        }

        String cleanWorld = worldDisplay.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
        Component header = Component.text("🧭 ", NamedTextColor.AQUA)
                .append(Component.text(invite.senderName(), NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(Component.text(" 分享了一個探索路徑點給你：", NamedTextColor.GRAY));
        Component detail = Component.text("   「" + invite.waypointName() + "」 ", NamedTextColor.WHITE, TextDecoration.BOLD)
                .append(Component.text(cleanWorld + " ", NamedTextColor.AQUA))
                .append(Component.text("(" + invite.x() + ", " + invite.y() + ", " + invite.z() + ")", NamedTextColor.GREEN));

        Component acceptBtn = Component.text("[✔ 接受並導航]", NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/sfbridge wpaccept " + invite.inviteId()))
                .hoverEvent(HoverEvent.showText(Component.text("將此路徑點存入你的清單並開始羅盤導航", NamedTextColor.GREEN)));
        Component denyBtn = Component.text("[✘ 拒絕]", NamedTextColor.RED, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand("/sfbridge wpdeny " + invite.inviteId()))
                .hoverEvent(HoverEvent.showText(Component.text("拒絕此次路徑點分享", NamedTextColor.RED)));

        Component actions = Component.text("   ")
                .append(acceptBtn)
                .append(Component.text("  "))
                .append(denyBtn)
                .append(Component.text("  (" + shareExpireSeconds + "秒內有效)", NamedTextColor.DARK_GRAY));

        target.sendMessage(header);
        target.sendMessage(detail);
        target.sendMessage(actions);
    }

    public boolean acceptShareInvite(Player receiver, String inviteId) {
        if (receiver == null || inviteId == null || inviteId.isBlank()) {
            return false;
        }
        purgeExpiredShares();

        ShareInvite invite = pendingShares.get(inviteId);
        if (invite == null || !invite.receiverUuid().equals(receiver.getUniqueId()) || invite.isExpired()) {
            pendingShares.remove(inviteId);
            BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-expired",
                    "&c該路徑點分享邀請已失效或逾時。");
            return false;
        }

        World targetWorld = Bukkit.getWorld(invite.worldName());
        if (targetWorld == null) {
            pendingShares.remove(inviteId);
            BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-world-missing",
                    "&c分享路徑點所屬的世界「%world%」已不存在，無法接受。",
                    s -> s.replace("%world%", invite.worldName()));
            return false;
        }

        if (invite.y() < targetWorld.getMinHeight() || invite.y() >= targetWorld.getMaxHeight()) {
            pendingShares.remove(inviteId);
            BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-invalid-coord",
                    "&c該路徑點座標高度無效，無法接受。");
            return false;
        }

        UUID receiverUuid = receiver.getUniqueId();
        List<Waypoint> list = playerWaypoints.computeIfAbsent(receiverUuid, k -> new ArrayList<>());
        if (list.size() >= maxWaypointsPerPlayer) {
            BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-list-full",
                    "&c你的路徑點清單已滿（%max% 個），請先刪除舊路徑點再接受分享！",
                    s -> s.replace("%max%", String.valueOf(maxWaypointsPerPlayer)));
            return false;
        }

        pendingShares.remove(inviteId);

        // 建立完全獨立的副本，分享者後續改名或刪除均不影響接收者
        String copyId = UUID.randomUUID().toString().substring(0, 8);
        Waypoint copy = new Waypoint(
                copyId,
                invite.waypointName(),
                invite.worldName(),
                invite.x(),
                invite.y(),
                invite.z(),
                invite.biomeDisplay(),
                invite.icon()
        );
        list.add(copy);
        activeTrackingId.put(receiverUuid, copyId);
        save();

        receiver.playSound(receiver.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
        BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-accepted",
                "&a已接受 &b%sender% &a分享的路徑點「&f%name%&a」，並啟動羅盤導航！",
                s -> s.replace("%sender%", invite.senderName())
                        .replace("%name%", copy.name()));

        Player sender = Bukkit.getPlayer(invite.senderUuid());
        if (sender != null && sender.isOnline()) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-share-accepted-sender",
                    "&a%target% 已接受你分享的路徑點「&f%name%&a」。",
                    s -> s.replace("%target%", receiver.getName())
                            .replace("%name%", copy.name()));
        }

        evaluateNavigationForPlayer(receiver, true);
        return true;
    }

    public boolean declineShareInvite(Player receiver, String inviteId) {
        if (receiver == null || inviteId == null || inviteId.isBlank()) {
            return false;
        }
        ShareInvite invite = pendingShares.get(inviteId);
        if (invite == null || !invite.receiverUuid().equals(receiver.getUniqueId())) {
            BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-expired",
                    "&c該路徑點分享邀請已失效或逾時。");
            return false;
        }
        pendingShares.remove(inviteId);
        BaseMenu.sendConfigMessage(plugin, receiver, "messages.waypoint-share-declined",
                "&e已拒絕 &b%sender% &e的路徑點分享。",
                s -> s.replace("%sender%", invite.senderName()));

        Player sender = Bukkit.getPlayer(invite.senderUuid());
        if (sender != null && sender.isOnline()) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.waypoint-share-declined-sender",
                    "&7%target% 拒絕了你的路徑點分享。",
                    s -> s.replace("%target%", receiver.getName()));
        }
        return true;
    }

    private void purgeExpiredShares() {
        pendingShares.values().removeIf(ShareInvite::isExpired);
    }

    // ==================== 事件監聽（跨世界暫停／恢復、登出清理） ====================

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        activeTrackingId.remove(uuid);
        temporaryTargets.remove(uuid);
        suppressedActionBarUntilMs.remove(uuid);
        pendingShares.values().removeIf(inv -> inv.receiverUuid().equals(uuid));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String activeId = activeTrackingId.get(uuid);
        if (isTemporaryTrackId(activeId)) {
            Waypoint temp = temporaryTargets.get(uuid);
            if (temp != null && !player.getWorld().getName().equals(temp.worldName())) {
                activeTrackingId.remove(uuid);
                temporaryTargets.remove(uuid);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&7[生態域指南針] 已切換世界，自動停止暫存目標「&f" + temp.name() + "&7」。"));
                return;
            }
        }
        if (activeTrackingId.containsKey(uuid)) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    evaluateNavigationForPlayer(player, true);
                }
            }, 5L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (activeTrackingId.containsKey(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    evaluateNavigationForPlayer(player, true);
                }
            }, 10L);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (!activeTrackingId.containsKey(player.getUniqueId())) {
            return;
        }
        if (event.getTo() == null) {
            return;
        }
        boolean worldChanged = event.getFrom().getWorld() != event.getTo().getWorld();
        if (worldChanged) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline()) {
                    evaluateNavigationForPlayer(player, true);
                }
            }, 5L);
        }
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
            evaluateNavigationForPlayer(player, false);
        }
    }

    private void evaluateNavigationForPlayer(Player player, boolean sendWorldHintChat) {
        UUID uuid = player.getUniqueId();
        String targetId = activeTrackingId.get(uuid);
        if (targetId == null) {
            return;
        }
        // 靈魂出竅、無縫傳送動畫、重啟倒數或暫時讓位期間不覆蓋高優先 ActionBar
        Long suppressedUntil = suppressedActionBarUntilMs.get(uuid);
        if (suppressedUntil != null) {
            if (System.currentTimeMillis() < suppressedUntil) {
                return;
            }
            suppressedActionBarUntilMs.remove(uuid);
        }
        if ((plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player))
                || (plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isAnimating(player))
                || (plugin.getAutoRestartManager() != null && plugin.getAutoRestartManager().isScheduled()
                    && plugin.getAutoRestartManager().getRemainingSeconds() <= 60L)) {
            return;
        }

        if (targetId.startsWith(SQUAD_MEMBER_TRACK_PREFIX)) {
            evaluateSquadMemberTracking(player, targetId, sendWorldHintChat);
            return;
        }

        Waypoint target = findWaypoint(uuid, targetId);
        if (target == null) {
            activeTrackingId.remove(uuid);
            return;
        }

        Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().getName().equals(target.worldName())) {
            String worldDisplay = plugin.getConfig().getString("world-aliases." + target.worldName(), target.worldName());
            player.sendActionBar(
                    Component.text("🧭 導航已暫停｜目標「" + target.name() + "」位於：", NamedTextColor.GRAY)
                            .append(Component.text(worldDisplay, NamedTextColor.YELLOW, TextDecoration.BOLD))
            );
            if (sendWorldHintChat) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-cross-world-paused",
                        "&e路徑點「&f%name%&e」位於 &b%world%&e，已暫停導航，回到該世界後將自動恢復。",
                        s -> s.replace("%name%", target.name()).replace("%world%", worldDisplay));
            }
            return;
        }

        double dx = (target.x() + 0.5) - loc.getX();
        double dy = target.y() - loc.getY();
        double dz = (target.z() + 0.5) - loc.getZ();
        double horizontalDist = Math.hypot(dx, dz);
        double dist3D = Math.sqrt(dx * dx + dy * dy + dz * dz);
        boolean isBiomeTemp = targetId.startsWith(BIOME_TEMP_PREFIX);

        if (isBiomeTemp ? (horizontalDist <= Math.max(8.0, arrivalRadius * 2.5)) : (dist3D <= arrivalRadius)) {
            activeTrackingId.remove(uuid);
            temporaryTargets.remove(uuid);
            player.playSound(loc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            String arrivedMsg = isBiomeTemp
                    ? "✔ 已抵達目標生態域方向「" + target.name() + "」！"
                    : "✔ 已抵達路徑點「" + target.name() + "」！";
            player.sendActionBar(Component.text(arrivedMsg, NamedTextColor.GREEN, TextDecoration.BOLD));
            BaseMenu.sendConfigMessage(plugin, player, "messages.waypoint-arrived",
                    "&a" + arrivedMsg + "，已自動停止導航。",
                    s -> s.replace("%name%", target.name()));
            return;
        }

        String arrow = computeRelativeArrow(loc.getYaw(), dx, dz);
        int yDiff = (int) Math.round(dy);
        String heightText = isBiomeTemp
                ? "水平方向"
                : (yDiff == 0 ? "同高度" : (yDiff > 0 ? "▲ +" + yDiff + "m" : "▼ " + yDiff + "m"));

        Component bar = Component.text("🧭 ", NamedTextColor.AQUA)
                .append(Component.text(target.name(), NamedTextColor.WHITE, TextDecoration.BOLD))
                .append(Component.text("  " + arrow + "  ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(Component.text((int) Math.round(horizontalDist) + "m", NamedTextColor.GREEN))
                .append(Component.text(" (" + heightText + ")", NamedTextColor.GRAY));
        player.sendActionBar(bar);
    }

    private void evaluateSquadMemberTracking(Player viewer, String targetId, boolean sendWorldHintChat) {
        UUID viewerUuid = viewer.getUniqueId();
        UUID targetUuid = parseSquadMemberTrackId(targetId);
        if (targetUuid == null || !areSameSquad(viewerUuid, targetUuid)) {
            activeTrackingId.remove(viewerUuid);
            return;
        }
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) {
            activeTrackingId.remove(viewerUuid);
            viewer.sendActionBar(Component.text("🧭 追蹤目標隊友已離線，羅盤已自動關閉", NamedTextColor.GRAY));
            return;
        }
        Location viewerLoc = viewer.getLocation();
        Location targetLoc = target.getLocation();
        if (viewerLoc.getWorld() == null || targetLoc.getWorld() == null) {
            return;
        }
        if (!viewerLoc.getWorld().equals(targetLoc.getWorld())) {
            String worldDisplay = plugin.getConfig().getString("world-aliases." + targetLoc.getWorld().getName(),
                    targetLoc.getWorld().getName());
            viewer.sendActionBar(
                    Component.text("🧭 隊友「" + target.getName() + "」位於：", NamedTextColor.GRAY)
                            .append(Component.text(worldDisplay, NamedTextColor.YELLOW, TextDecoration.BOLD))
            );
            if (sendWorldHintChat) {
                viewer.sendMessage(BaseMenu.colorizeItemText(
                        "&e[隊友羅盤] &f" + target.getName() + " &e目前位於 &b" + worldDisplay + "&e，進入相同世界後將即時指引方向。"));
            }
            return;
        }

        double dx = targetLoc.getX() - viewerLoc.getX();
        double dy = targetLoc.getY() - viewerLoc.getY();
        double dz = targetLoc.getZ() - viewerLoc.getZ();
        double horizontalDist = Math.hypot(dx, dz);
        int yDiff = (int) Math.round(dy);

        if (horizontalDist <= 4.0) {
            viewer.sendActionBar(
                    Component.text("🧭 隊友 ", NamedTextColor.AQUA)
                            .append(Component.text(target.getName(), NamedTextColor.WHITE, TextDecoration.BOLD))
                            .append(Component.text("  ● 就在身旁 ", NamedTextColor.GREEN, TextDecoration.BOLD))
                            .append(Component.text("(" + (int) Math.round(horizontalDist) + "m)", NamedTextColor.GRAY))
            );
            return;
        }

        String arrow = computeRelativeArrow(viewerLoc.getYaw(), dx, dz);
        String heightText = formatHeightDelta(yDiff);
        Component bar = Component.text("🧭 隊友 ", NamedTextColor.AQUA)
                .append(Component.text(target.getName(), NamedTextColor.WHITE, TextDecoration.BOLD))
                .append(Component.text("  " + arrow + "  ", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .append(Component.text((int) Math.round(horizontalDist) + "m", NamedTextColor.GREEN))
                .append(Component.text(" (" + heightText + ")", NamedTextColor.GRAY));
        viewer.sendActionBar(bar);
    }

    public static String formatHeightDelta(int yDiff) {
        if (yDiff == 0) {
            return "同高度";
        }
        return yDiff > 0 ? "▲ +" + yDiff + "m" : "▼ " + yDiff + "m";
    }

    private Waypoint findWaypoint(UUID uuid, String id) {
        if (isTemporaryTrackId(id)) {
            Waypoint temp = temporaryTargets.get(uuid);
            return (temp != null && id.equals(temp.id())) ? temp : null;
        }
        if (id != null && id.startsWith(SQUAD_TRACK_PREFIX)) {
            var sqModule = plugin.getSquadModule();
            if (sqModule == null || !sqModule.getManager().isModuleIntegrationEnabled(
                    com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT)) {
                return null;
            }
            String resId = id.substring(SQUAD_TRACK_PREFIX.length());
            if (!sqModule.getManager().hasResourceAccess(
                    com.kubryan.sfutilitybridge.squad.SquadLinkModule.WAYPOINT, resId, uuid)) {
                return null;
            }
            var key = com.kubryan.sfutilitybridge.squad.SquadModels.parseWaypointResourceId(resId);
            if (key == null) {
                return null;
            }
            return getWaypointById(key.ownerUuid(), key.waypointId());
        }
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

    private static String sanitizeWaypointName(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String cleaned = raw.replaceAll("[§&][0-9a-fk-orA-FK-OR]", "")
                .replace("\r", "")
                .replace("\n", "")
                .trim();
        if (cleaned.isEmpty()) {
            return fallback;
        }
        if (cleaned.length() > MAX_NAME_LENGTH) {
            return cleaned.substring(0, MAX_NAME_LENGTH);
        }
        return cleaned;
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
