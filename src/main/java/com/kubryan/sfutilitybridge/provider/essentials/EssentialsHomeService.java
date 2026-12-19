package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.ChargeException;
import com.earth2me.essentials.Trade;
import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import net.ess3.api.events.UserTeleportHomeEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.regex.Pattern;

public class EssentialsHomeService extends EssentialsServiceSupport implements HomeService {

    private static final Pattern ESSENTIALS_SAFE_KEY = Pattern.compile("^[A-Za-z0-9_-]{1,16}$");
    private static final String GENERATED_KEY_PREFIX = "sfh_";

    private final File namesFile;
    private final YamlConfiguration namesConfig;

    public EssentialsHomeService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
        this.namesFile = new File(plugin.getDataFolder(), "home-names.yml");
        this.namesConfig = YamlConfiguration.loadConfiguration(this.namesFile);
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public boolean supportsHomeListing() {
        return true;
    }

    @Override
    public CompletableFuture<List<String>> listHomes(Player player) {
        return supplyOnMainThread(() -> {
            User user = ess.getUser(player);
            if (user == null) {
                return Collections.emptyList();
            }
            UUID uuid = player.getUniqueId();
            List<String> displayNames = new ArrayList<>();
            for (String essKey : user.getHomes()) {
                displayNames.add(getDisplayName(uuid, essKey));
            }
            return List.copyOf(displayNames);
        });
    }

    @Override
    public List<HomeEntry> getHomeEntries(Player player) {
        User user = ess.getUser(player);
        if (user == null) {
            return List.of();
        }
        UUID uuid = player.getUniqueId();
        List<String> essKeys = user.getHomes();
        List<HomeEntry> entries = new ArrayList<>(essKeys.size());
        for (String essKey : essKeys) {
            String displayName = getDisplayName(uuid, essKey);
            try {
                Location loc = user.getHome(essKey);
                Material icon = getIconMapping(uuid, essKey);
                if (loc != null && loc.getWorld() != null
                        && Bukkit.getWorld(loc.getWorld().getUID()) != null) {
                    entries.add(new HomeEntry(
                            displayName,
                            loc.getWorld().getName(),
                            loc.getBlockX(),
                            loc.getBlockY(),
                            loc.getBlockZ(),
                            true,
                            icon
                    ));
                } else {
                    String rawWorld = (loc != null && loc.getWorld() != null) ? loc.getWorld().getName() : "unknown";
                    entries.add(new HomeEntry(displayName, rawWorld, 0, 0, 0, false, icon));
                }
            } catch (Exception e) {
                entries.add(new HomeEntry(displayName, "unknown", 0, 0, 0, false, getIconMapping(uuid, essKey)));
            }
        }
        return entries;
    }

    @Override
    public CompletableFuture<ServiceResult> viewHomes(Player player) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.home")) {
                return ServiceResult.noPermission();
            }
            User user = ess.getUser(player);
            if (user == null || user.getHomes().isEmpty()) {
                return ServiceResult.fail("messages.home-list-empty", "&e你目前尚未設定任何家園。");
            }
            UUID uuid = player.getUniqueId();
            List<String> homes = user.getHomes().stream()
                    .map(key -> getDisplayName(uuid, key))
                    .toList();
            return ServiceResult.ok(
                    "messages.home-list",
                    "&a你的家園清單（%count%）：&f%homes%",
                    Map.of(
                            "%count%", String.valueOf(homes.size()),
                            "%homes%", String.join(", ", homes)
                    )
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> setHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
                return ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 地牢實例內禁止設定家園。");
            }
            if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法設定家園，請先回魂！");
            }
            if (!player.hasPermission("essentials.sethome")) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(homeName)) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            User user = ess.getUser(player);
            if (user == null) {
                return ServiceResult.fail("messages.internal-error", "&c執行功能時發生內部錯誤，請聯繫管理員。");
            }

            String clean = homeName.trim();
            UUID uuid = player.getUniqueId();
            String existingKey = resolveEssKey(uuid, user, clean);
            String targetKey = (existingKey != null) ? existingKey : allocateEssKey(user, clean);

            ServiceResult result = executePlayerCommand(
                    player,
                    "essentials:sethome " + targetKey,
                    ServiceResult.ok(
                            "messages.home-set-requested",
                            "&a已送出設定家園 &f%home% &a的請求。",
                            Map.of("%home%", clean)
                    )
            );

            boolean existsAfter = user.getHomes().stream()
                    .anyMatch(h -> h.equalsIgnoreCase(targetKey));
            if (existsAfter) {
                saveDisplayNameMapping(uuid, targetKey, clean);
                return result;
            }
            return ServiceResult.fail("messages.home-set-failed", "&c設定家園失敗，可能已達家園數量上限。");
        });
    }

    @Override
    public CompletableFuture<ServiceResult> renameHome(Player player, String oldName, String newName) {
        return supplyOnMainThread(() -> {
            if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
                return ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 地牢實例內禁止設定家園。");
            }
            if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法設定家園，請先回魂！");
            }
            if (!player.hasPermission("essentials.sethome")) {
                return ServiceResult.noPermission();
            }
            if (oldName == null || oldName.isBlank()) {
                return ServiceResult.fail("messages.home-not-found", "&c找不到指定的家園。");
            }
            if (!isValidName(newName)) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            User user = ess.getUser(player);
            if (user == null) {
                return ServiceResult.fail("messages.internal-error", "&c執行功能時發生內部錯誤，請聯繫管理員。");
            }

            UUID uuid = player.getUniqueId();
            String cleanOld = oldName.trim();
            String cleanNew = newName.trim();
            String oldKey = resolveEssKey(uuid, user, cleanOld);
            if (oldKey == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", cleanOld)
                );
            }

            String oldDisplayName = getDisplayName(uuid, oldKey);
            String conflictKey = resolveEssKey(uuid, user, cleanNew);
            if (conflictKey != null && !conflictKey.equalsIgnoreCase(oldKey)) {
                return ServiceResult.fail(
                        "messages.home-already-exists",
                        "&c已存在名為 &f%home% &c的家園，請改用其他名稱。",
                        Map.of("%home%", cleanNew)
                );
            }

            // 若原本就使用內部編碼鍵且新名稱也含中文／非英數，僅更新顯示名稱即可
            if (oldKey.toLowerCase(Locale.ROOT).startsWith(GENERATED_KEY_PREFIX) && !isEssentialsSafeKey(cleanNew)) {
                saveDisplayNameMapping(uuid, oldKey, cleanNew);
                return ServiceResult.ok(
                        "messages.home-renamed",
                        "&a已將家園 &f%old% &a重新命名為 &f%new%&a。",
                        Map.of("%old%", oldDisplayName, "%new%", cleanNew)
                );
            }

            Location oldLocation;
            try {
                oldLocation = user.getHome(oldKey);
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "讀取家園座標失敗: " + oldKey, e);
                return ServiceResult.fail("messages.internal-error", "&c重新命名家園時發生內部錯誤，請聯繫管理員。");
            }
            if (oldLocation == null) {
                return ServiceResult.fail(
                        "messages.home-invalid-world",
                        "&c家園 &f%home% &c所在的世界目前無法前往。",
                        Map.of("%home%", oldDisplayName)
                );
            }

            String newKey = allocateEssKey(user, cleanNew);
            Material preservedIcon = getIconMapping(uuid, oldKey);
            try {
                if (!newKey.equalsIgnoreCase(oldKey)) {
                    user.setHome(newKey, oldLocation);
                    user.delHome(oldKey);
                    removeDisplayNameMapping(uuid, oldKey);
                    removeIconMapping(uuid, oldKey);
                    if (preservedIcon != null) {
                        saveIconMapping(uuid, newKey, preservedIcon);
                    }
                }
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "重新命名家園失敗: " + oldKey + " -> " + newKey, e);
                return ServiceResult.fail("messages.internal-error", "&c重新命名家園時發生內部錯誤，請聯繫管理員。");
            }

            saveDisplayNameMapping(uuid, newKey, cleanNew);
            return ServiceResult.ok(
                    "messages.home-renamed",
                    "&a已將家園 &f%old% &a重新命名為 &f%new%&a。",
                    Map.of("%old%", oldDisplayName, "%new%", cleanNew)
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> deleteHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.delhome")) {
                return ServiceResult.noPermission();
            }
            if (homeName == null || homeName.isBlank()) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            String clean = homeName.trim();
            User user = ess.getUser(player);
            UUID uuid = player.getUniqueId();
            String matchedKey = (user == null) ? null : resolveEssKey(uuid, user, clean);
            if (matchedKey == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", clean)
                );
            }

            String displayName = getDisplayName(uuid, matchedKey);
            ServiceResult result = executePlayerCommand(
                    player,
                    "essentials:delhome " + matchedKey,
                    ServiceResult.ok(
                            "messages.home-delete-requested",
                            "&a已送出刪除家園 &f%home% &a的請求。",
                            Map.of("%home%", displayName)
                    )
            );

            boolean stillExists = user.getHomes().stream()
                    .anyMatch(h -> h.equalsIgnoreCase(matchedKey));
            if (!stillExists) {
                removeDisplayNameMapping(uuid, matchedKey);
            removeIconMapping(uuid, matchedKey);
            }
            return result;
        });
    }

    @Override
    public CompletableFuture<ServiceResult> teleportHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.home")) {
                return CompletableFuture.completedFuture(ServiceResult.noPermission());
            }
            if (homeName == null || homeName.isBlank()) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                ));
            }
            String clean = homeName.trim();
            User user = ess.getUser(player);
            UUID uuid = player.getUniqueId();
            String matchedKey = (user == null) ? null : resolveEssKey(uuid, user, clean);
            if (matchedKey == null) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", clean)
                ));
            }

            String displayName = getDisplayName(uuid, matchedKey);
            Location homeLocation;
            try {
                homeLocation = user.getHome(matchedKey);
            } catch (Exception e) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.home-invalid-world",
                        "&c家園 &f%home% &c所在的世界目前無法前往。",
                        Map.of("%home%", displayName)
                ));
            }

            if (homeLocation == null
                    || homeLocation.getWorld() == null
                    || Bukkit.getWorld(homeLocation.getWorld().getUID()) == null) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.home-invalid-world",
                        "&c家園 &f%home% &c所在的世界目前無法前往。",
                        Map.of("%home%", displayName)
                ));
            }

            if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(homeLocation.getWorld())) {
                return CompletableFuture.completedFuture(ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 無法透過家園傳送進入地牢實例。"));
            }
            HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
            if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                if (!player.getWorld().equals(homeLocation.getWorld())
                        && ess.getSettings().isWorldHomePermissions()
                        && !user.isAuthorized("essentials.worlds." + homeLocation.getWorld().getName())) {
                    return CompletableFuture.completedFuture(ServiceResult.noPermission());
                }

                long essCooldownRemain = getEssentialsTeleportCooldownSeconds(user);
                if (essCooldownRemain > 0L) {
                    return CompletableFuture.completedFuture(ServiceResult.fail(
                            "messages.on-cooldown",
                            "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                            Map.of("%seconds%", String.valueOf(essCooldownRemain))
                    ));
                }

                Trade charge = (ess instanceof net.ess3.api.IEssentials apiEss)
                        ? new Trade("home", apiEss)
                        : null;
                if (charge != null) {
                    try {
                        charge.isAffordableFor(user);
                    } catch (ChargeException ex) {
                        return CompletableFuture.completedFuture(ServiceResult.fail(
                                "messages.home-teleport-insufficient-funds",
                                "&c餘額或經驗不足，無法啟動家園傳送。"
                        ));
                    }
                }

                UserTeleportHomeEvent homeEvent = new UserTeleportHomeEvent(
                        user,
                        matchedKey,
                        homeLocation.clone(),
                        UserTeleportHomeEvent.HomeType.HOME
                );
                Bukkit.getPluginManager().callEvent(homeEvent);
                if (homeEvent.isCancelled()) {
                    return CompletableFuture.completedFuture(ServiceResult.fail(
                            "messages.home-teleport-cancelled-external",
                            "&e家園傳送已被伺服器規則或其他插件攔截。",
                            Map.of("%home%", displayName)
                    ));
                }

                if (plugin.getSoulProjectionManager() != null) {
                    plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
                }
                Location origin = player.getLocation().clone();
                return animManager.startHomeTeleport(
                        player,
                        displayName,
                        homeLocation,
                        () -> completeEssentialsArrival(player, origin, charge)
                );
            }

            if (plugin.getSoulProjectionManager() != null) {
                plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
            }
            return CompletableFuture.completedFuture(executePlayerCommand(
                    player,
                    "essentials:home " + matchedKey,
                    ServiceResult.ok(
                            "messages.home-teleport-requested",
                            "&a正在傳送至家園：&f%home%",
                            Map.of("%home%", displayName)
                    )
            ));
        }).thenCompose(future -> future);
    }

    private long getEssentialsTeleportCooldownSeconds(User user) {
        if (user == null || user.isAuthorized("essentials.teleport.cooldown.bypass")) {
            return 0L;
        }
        double cooldownSec = ess.getSettings().getTeleportCooldown();
        if (cooldownSec <= 0.0) {
            return 0L;
        }
        long lastTp = user.getLastTeleportTimestamp();
        long now = System.currentTimeMillis();
        if (lastTp <= 0L || lastTp > now) {
            return 0L;
        }
        long remainMs = Math.round(cooldownSec * 1000.0) - (now - lastTp);
        return (remainMs > 0L) ? ((remainMs + 999L) / 1000L) : 0L;
    }

    private void completeEssentialsArrival(Player player, Location origin, Trade charge) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            User liveUser = ess.getUser(player);
            if (liveUser == null) {
                return;
            }
            if (charge != null) {
                try {
                    charge.charge(liveUser);
                } catch (ChargeException ex) {
                    plugin.getLogger().log(Level.WARNING, "扣除 Essentials home 傳送費用失敗: " + player.getName(), ex);
                }
            }
            if (origin != null && origin.getWorld() != null && (plugin.getDungeonManager() == null || !plugin.getDungeonManager().isDungeonWorld(origin.getWorld())) && liveUser.isAuthorized("essentials.back.onteleport")) {
                liveUser.setLastLocation(origin);
            }
            liveUser.setLastTeleportTimestamp(System.currentTimeMillis());
            liveUser.enableInvulnerabilityAfterTeleport();
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "同步 Essentials 家園抵達狀態時發生錯誤", ex);
        }
    }

    private boolean isEssentialsSafeKey(String name) {
        return ESSENTIALS_SAFE_KEY.matcher(name).matches()
                && !name.toLowerCase(Locale.ROOT).startsWith(GENERATED_KEY_PREFIX);
    }

    private String allocateEssKey(User user, String displayName) {
        if (isEssentialsSafeKey(displayName)) {
            return displayName.toLowerCase(Locale.ROOT);
        }
        String candidate;
        do {
            candidate = GENERATED_KEY_PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String check = candidate;
            boolean exists = user.getHomes().stream().anyMatch(h -> h.equalsIgnoreCase(check));
            if (!exists) {
                return candidate;
            }
        } while (true);
    }

    private String resolveEssKey(UUID uuid, User user, String inputName) {
        if (user == null || inputName == null || inputName.isBlank()) {
            return null;
        }
        String target = inputName.trim();
        for (String essKey : user.getHomes()) {
            if (getDisplayName(uuid, essKey).equalsIgnoreCase(target)) {
                return essKey;
            }
        }
        for (String essKey : user.getHomes()) {
            if (essKey.equalsIgnoreCase(target)) {
                return essKey;
            }
        }
        return null;
    }

    private String getDisplayName(UUID uuid, String essKey) {
        String path = "players." + uuid + "." + essKey.toLowerCase(Locale.ROOT);
        String mapped = namesConfig.getString(path);
        return (mapped != null && !mapped.isBlank()) ? mapped : essKey;
    }

    private void saveDisplayNameMapping(UUID uuid, String essKey, String displayName) {
        String path = "players." + uuid + "." + essKey.toLowerCase(Locale.ROOT);
        if (essKey.equals(displayName)) {
            if (namesConfig.contains(path)) {
                namesConfig.set(path, null);
                saveNamesConfig();
            }
            return;
        }
        namesConfig.set(path, displayName);
        saveNamesConfig();
    }

    private void removeDisplayNameMapping(UUID uuid, String essKey) {
        String path = "players." + uuid + "." + essKey.toLowerCase(Locale.ROOT);
        if (namesConfig.contains(path)) {
            namesConfig.set(path, null);
            saveNamesConfig();
        }
    }

        @Override
    public CompletableFuture<ServiceResult> setHomeIcon(Player player, String homeName, Material icon) {
        return supplyOnMainThread(() -> {
            if (homeName == null || homeName.isBlank()) {
                return ServiceResult.fail("messages.home-not-found", "&c找不到指定的家園。");
            }
            User user = ess.getUser(player);
            UUID uuid = player.getUniqueId();
            String matchedKey = (user == null) ? null : resolveEssKey(uuid, user, homeName.trim());
            if (matchedKey == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", homeName.trim())
                );
            }
            String displayName = getDisplayName(uuid, matchedKey);
            if (icon == null || icon.isAir() || !icon.isItem()) {
                removeIconMapping(uuid, matchedKey);
                return ServiceResult.ok(
                        "messages.home-icon-reset",
                        "&a已將家園 &f%home% &a的圖示恢復為預設床鋪。",
                        Map.of("%home%", displayName)
                );
            }
            saveIconMapping(uuid, matchedKey, icon);
            return ServiceResult.ok(
                    "messages.home-icon-updated",
                    "&a已更新家園 &f%home% &a的圖示為 &e%icon%&a！",
                    Map.of("%home%", displayName, "%icon%", icon.name())
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> relocateHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (plugin.getDungeonManager() != null && plugin.getDungeonManager().isDungeonWorld(player.getWorld())) {
                return ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 地牢實例內禁止更新家園位置。");
            }
            if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法更新家園位置，請先回魂！");
            }
            if (!player.hasPermission("essentials.sethome")) {
                return ServiceResult.noPermission();
            }
            if (homeName == null || homeName.isBlank()) {
                return ServiceResult.fail("messages.home-not-found", "&c找不到指定的家園。");
            }
            User user = ess.getUser(player);
            UUID uuid = player.getUniqueId();
            String matchedKey = (user == null) ? null : resolveEssKey(uuid, user, homeName.trim());
            if (matchedKey == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", homeName.trim())
                );
            }
            String displayName = getDisplayName(uuid, matchedKey);
            Location oldLoc = null;
            try {
                oldLoc = user.getHome(matchedKey);
            } catch (Exception ignored) {
            }
            Location newLoc = player.getLocation().clone();
            try {
                user.setHome(matchedKey, newLoc);
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "更新家園位置失敗: " + matchedKey, e);
                return ServiceResult.fail("messages.internal-error", "&c更新家園位置時發生內部錯誤，請聯繫管理員。");
            }
            String oldText = (oldLoc != null && oldLoc.getWorld() != null)
                    ? oldLoc.getWorld().getName() + " (" + oldLoc.getBlockX() + ", " + oldLoc.getBlockY() + ", " + oldLoc.getBlockZ() + ")"
                    : "未知位置";
            String newText = newLoc.getWorld().getName() + " (" + newLoc.getBlockX() + ", " + newLoc.getBlockY() + ", " + newLoc.getBlockZ() + ")";
            return ServiceResult.ok(
                    "messages.home-relocated",
                    "&a已更新家園 &f%home% &a位置！&7（%old% → &e%new%&7）",
                    Map.of("%home%", displayName, "%old%", oldText, "%new%", newText)
            );
        });
    }

    private Material getIconMapping(UUID uuid, String essKey) {
        String raw = namesConfig.getString("icons." + uuid + "." + essKey.toLowerCase(Locale.ROOT));
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Material mat = Material.matchMaterial(raw.trim());
        return (mat != null && !mat.isAir() && mat.isItem()) ? mat : null;
    }

    private void saveIconMapping(UUID uuid, String essKey, Material icon) {
        if (icon == null || icon.isAir() || !icon.isItem()) {
            removeIconMapping(uuid, essKey);
            return;
        }
        namesConfig.set("icons." + uuid + "." + essKey.toLowerCase(Locale.ROOT), icon.name());
        saveNamesConfig();
    }

    private void removeIconMapping(UUID uuid, String essKey) {
        String path = "icons." + uuid + "." + essKey.toLowerCase(Locale.ROOT);
        if (namesConfig.contains(path)) {
            namesConfig.set(path, null);
            saveNamesConfig();
        }
    }

    private void saveNamesConfig() {
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            namesConfig.save(namesFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "儲存 home-names.yml 失敗", e);
        }
    }
}