package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.User;
import com.earth2me.essentials.commands.WarpNotFoundException;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public class EssentialsWarpService extends EssentialsServiceSupport implements WarpService {

    private static final java.util.regex.Pattern ESSENTIALS_SAFE_KEY = java.util.regex.Pattern.compile("^[A-Za-z0-9_-]{1,16}$");
    private static final String GENERATED_KEY_PREFIX = "sfuw_";

    private final File warpsFile;
    private final YamlConfiguration warpsConfig;

    public EssentialsWarpService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
        this.warpsFile = new File(plugin.getDataFolder(), "content/warps.yml");
        if (!this.warpsFile.exists() && plugin.getResource("content/warps.yml") != null) {
            plugin.saveResource("content/warps.yml", false);
        }
        this.warpsConfig = YamlConfiguration.loadConfiguration(this.warpsFile);
        migrateLegacyWarpData();
    }

    private void migrateLegacyWarpData() {
        boolean changed = false;

        if (!warpsConfig.contains("max-per-player")) {
            int legacyMax = plugin.getConfig().getInt("warps.max-per-player", 5);
            warpsConfig.set("max-per-player", Math.max(0, legacyMax));
            changed = true;
        }

        File legacyOwnersFile = new File(plugin.getDataFolder(), "warp-owners.yml");
        if (legacyOwnersFile.exists()) {
            YamlConfiguration legacyOwners = YamlConfiguration.loadConfiguration(legacyOwnersFile);
            if (legacyOwners.isConfigurationSection("warps") && !warpsConfig.isConfigurationSection("warps")) {
                warpsConfig.set("warps", legacyOwners.getConfigurationSection("warps"));
                changed = true;
            }
        }

        if (changed || !warpsFile.exists()) {
            saveWarpsConfig();
        }
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public boolean supportsWarpListing() {
        return true;
    }

    @Override
    public CompletableFuture<List<String>> listWarps(Player player) {
        return supplyOnMainThread(() -> getAccessibleWarps(player));
    }

    private boolean canUseWarp(Player player) {
        return player != null && (isWarpAdmin(player)
                || player.hasPermission("sfutilitybridge.warp.use")
                || player.hasPermission("sfutilitybridge.use")
                || player.hasPermission("essentials.warp"));
    }

    @Override
    public CompletableFuture<ServiceResult> viewWarps(Player player) {
        return supplyOnMainThread(() -> {
            if (!canUseWarp(player)) {
                return ServiceResult.noPermission();
            }
            List<String> warps = getAccessibleWarps(player);
            if (warps.isEmpty()) {
                return ServiceResult.fail("messages.warp-list-empty", "&e目前沒有可用的傳送地標。");
            }
            return ServiceResult.ok(
                    "messages.warp-list",
                    "&e可用地標清單（%count%）：&f%warps%",
                    Map.of(
                            "%count%", String.valueOf(warps.size()),
                            "%warps%", String.join(", ", warps)
                    )
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> teleportWarp(Player player, String warpName) {
        return supplyOnMainThread(() -> {
            if (!canUseWarp(player)) {
                return CompletableFuture.completedFuture(ServiceResult.noPermission());
            }
            if (!isValidName(warpName)) {
                return CompletableFuture.completedFuture(
                        ServiceResult.fail("messages.warp-input-invalid", "&c地標名稱格式無效。")
                );
            }
            String clean = warpName.trim();
            String matchedKey = getAccessibleWarpKeys(player).stream()
                    .filter(k -> getDisplayName(k).equalsIgnoreCase(clean) || k.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);

            if (matchedKey == null) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp% &c或你沒有前往權限。",
                        Map.of("%warp%", clean)
                ));
            }
            String matched = getDisplayName(matchedKey);

            Location warpLocation;
            try {
                warpLocation = ess.getWarps().getWarp(matchedKey);
            } catch (WarpNotFoundException e) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp% &c或你沒有前往權限。",
                        Map.of("%warp%", clean)
                ));
            } catch (Exception e) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.warp-invalid-world",
                        "&c地標 &f%warp% &c所在的世界目前無法前往。",
                        Map.of("%warp%", matched)
                ));
            }

            if (warpLocation == null
                    || warpLocation.getWorld() == null
                    || Bukkit.getWorld(warpLocation.getWorld().getUID()) == null) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.warp-invalid-world",
                        "&c地標 &f%warp% &c所在的世界目前無法前往。",
                        Map.of("%warp%", matched)
                ));
            }

            player.closeInventory();
            if (plugin.getSoulProjectionManager() != null) {
                plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
            }
            HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
            if (animManager != null && animManager.isAnimationEnabledFor(player)) {
                Location origin = player.getLocation().clone();
                return animManager.startTeleport(
                        player,
                        HomeTeleportAnimationSession.TeleportKind.WARP,
                        matched,
                        warpLocation,
                        () -> {
                            recordWarpBackLocation(player, origin);
                            if (plugin.getLivingAtlasManager() != null) {
                                String wName = warpLocation.getWorld() != null ? warpLocation.getWorld().getName() : "";
                                plugin.getLivingAtlasManager().recordWarpUse(matched, wName, player);
                            }
                        }
                );
            }

            int warmupSeconds = Math.max(0, plugin.getConfig().getInt("teleport-warmup.seconds", 3));
            if (warmupSeconds <= 0) {
                return executeAsyncWarpTeleport(player, matched, warpLocation);
            }
            return startWarmupTeleport(player, matched, warpLocation, warmupSeconds);
        }).thenCompose(future -> future);
    }

    private void recordWarpBackLocation(Player player, Location origin) {
        if (player == null || origin == null || origin.getWorld() == null) {
            return;
        }
        try {
            User user = ess.getUser(player);
            if (user != null) {
                if (user.isAuthorized("essentials.back.onteleport")) {
                    user.setLastLocation(origin);
                }
                user.setLastTeleportTimestamp(System.currentTimeMillis());
                user.enableInvulnerabilityAfterTeleport();
            }
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "同步 Essentials 地標抵達狀態時發生錯誤", ex);
        }
    }

    private CompletableFuture<ServiceResult> executeAsyncWarpTeleport(
            Player player,
            String warpName,
            Location warpLocation
    ) {
        return player.teleportAsync(warpLocation).thenApply(success -> {
            if (Boolean.TRUE.equals(success)) {
                if (plugin.getLivingAtlasManager() != null) {
                    String wName = warpLocation.getWorld() != null ? warpLocation.getWorld().getName() : "";
                    plugin.getLivingAtlasManager().recordWarpUse(warpName, wName, player);
                }
                return ServiceResult.ok(
                        "messages.warp-teleport-requested",
                        "&a已傳送至地標：&f%warp%",
                        Map.of("%warp%", warpName)
                );
            }
            return ServiceResult.fail(
                    "messages.warp-teleport-failed",
                    "&c傳送至地標 &f%warp% &c失敗或被其他插件攔截。",
                    Map.of("%warp%", warpName)
            );
        });
    }

    private List<String> getAccessibleWarpKeys(Player player) {
        boolean perWarpPerm = ess.getSettings().getPerWarpPermission();
        return ess.getWarps().getList().stream()
                .filter(warp -> !perWarpPerm
                        || player.hasPermission("essentials.warps." + warp.toLowerCase(Locale.ROOT)))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private List<String> getAccessibleWarps(Player player) {
        return getAccessibleWarpKeys(player).stream()
                .map(this::getDisplayName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private CompletableFuture<ServiceResult> startWarmupTeleport(
            Player player,
            String warpName,
            Location warpLocation,
            int warmupSeconds
    ) {
        CompletableFuture<ServiceResult> future = new CompletableFuture<>();
        Location origin = player.getLocation().clone();
        int totalTicks = warmupSeconds * 20;
        double moveThresholdSq = 0.6 * 0.6;

        new BukkitRunnable() {
            private int elapsedTicks = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead()) {
                    cancel();
                    future.complete(ServiceResult.fail("messages.warp-teleport-cancelled", "&e傳送已取消。"));
                    return;
                }

                Location current = player.getLocation();
                if (current.getWorld() == null
                        || origin.getWorld() == null
                        || !current.getWorld().equals(origin.getWorld())
                        || current.distanceSquared(origin) > moveThresholdSq) {
                    cancel();
                    future.complete(ServiceResult.fail(
                            "messages.warp-teleport-cancelled-move",
                            "&e偵測到移動，已取消前往地標 &f%warp%&e。",
                            Map.of("%warp%", warpName)
                    ));
                    return;
                }

                if (elapsedTicks >= totalTicks) {
                    cancel();
                    executeAsyncWarpTeleport(player, warpName, warpLocation).whenComplete((res, err) -> {
                        if (err != null) {
                            future.completeExceptionally(err);
                        } else {
                            future.complete(res);
                        }
                    });
                    return;
                }

                if (elapsedTicks % 20 == 0) {
                    int remainingSeconds = (totalTicks - elapsedTicks) / 20;
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.warp-teleport-countdown",
                            "&b正在準備傳送至地標 &f%warp%&7…… &e%seconds% &7秒（請勿移動）",
                            text -> text
                                    .replace("%warp%", warpName)
                                    .replace("%seconds%", String.valueOf(remainingSeconds))
                    );
                    float pitch = switch (remainingSeconds) {
                        case 3 -> 1.15f;
                        case 2 -> 1.40f;
                        default -> 1.65f;
                    };
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BIT, 0.5f, pitch);
                }

                elapsedTicks += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);

        return future;
    }

    @Override
    public int getMaxWarpsPerPlayer() {
        return Math.max(0, warpsConfig.getInt("max-per-player", 5));
    }

    @Override
    public int getOwnedWarpCount(Player player) {
        if (player == null) {
            return 0;
        }
        UUID targetUuid = player.getUniqueId();
        int count = 0;
        for (String warp : ess.getWarps().getList()) {
            UUID ownerUuid = getWarpOwnerUuid(warp);
            if (targetUuid.equals(ownerUuid)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public List<WarpEntry> getWarpEntries(Player viewer) {
        List<String> accessibleKeys = getAccessibleWarpKeys(viewer);
        List<WarpEntry> entries = new ArrayList<>(accessibleKeys.size());
        boolean admin = isWarpAdmin(viewer);

        for (String warpKey : accessibleKeys) {
            String displayName = getDisplayName(warpKey);
            UUID ownerUuid = getWarpOwnerUuid(warpKey);
            String ownerName = getWarpOwnerName(warpKey);
            boolean canDelete = admin || (ownerUuid != null && ownerUuid.equals(viewer.getUniqueId()));

            String worldName = "unknown";
            int x = 0;
            int y = 0;
            int z = 0;
            boolean validWorld = false;

            try {
                Location loc = ess.getWarps().getWarp(warpKey);
                if (loc != null && loc.getWorld() != null) {
                    worldName = loc.getWorld().getName();
                    x = loc.getBlockX();
                    y = loc.getBlockY();
                    z = loc.getBlockZ();
                    validWorld = Bukkit.getWorld(loc.getWorld().getUID()) != null;
                }
            } catch (Exception ignored) {
            }

            String iconMat = warpsConfig.getString("warps." + warpKey.toLowerCase(Locale.ROOT) + ".icon");
            entries.add(new WarpEntry(displayName, ownerUuid, ownerName, canDelete, worldName, x, y, z, validWorld, iconMat));
        }
        return entries;
    }

    @Override
    public List<WarpEntry> getAllWarpEntries() {
        List<String> keys = ess.getWarps().getList().stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        List<WarpEntry> entries = new ArrayList<>(keys.size());
        for (String warpKey : keys) {
            String displayName = getDisplayName(warpKey);
            UUID ownerUuid = getWarpOwnerUuid(warpKey);
            String ownerName = getWarpOwnerName(warpKey);
            String worldName = "unknown";
            int x = 0;
            int y = 0;
            int z = 0;
            boolean validWorld = false;
            try {
                Location loc = ess.getWarps().getWarp(warpKey);
                if (loc != null && loc.getWorld() != null) {
                    worldName = loc.getWorld().getName();
                    x = loc.getBlockX();
                    y = loc.getBlockY();
                    z = loc.getBlockZ();
                    validWorld = Bukkit.getWorld(loc.getWorld().getUID()) != null;
                }
            } catch (Exception ignored) {
            }
            String iconMat = warpsConfig.getString("warps." + warpKey.toLowerCase(Locale.ROOT) + ".icon");
            entries.add(new WarpEntry(displayName, ownerUuid, ownerName, false, worldName, x, y, z, validWorld, iconMat));
        }
        return entries;
    }

    private boolean canCreateWarp(Player player) {
        return player != null && (isWarpAdmin(player)
                || player.hasPermission("sfutilitybridge.warp.create")
                || player.hasPermission("essentials.warp"));
    }

    @Override
    public CompletableFuture<ServiceResult> createWarp(Player player, String warpName) {
        return supplyOnMainThread(() -> {
            if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                return ServiceResult.fail("messages.soul-action-blocked", "&e靈魂出竅期間無法建立公開地標，請先回魂！");
            }
            if (!canCreateWarp(player)) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(warpName)) {
                return ServiceResult.fail("messages.warp-input-invalid", "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。");
            }

            String clean = warpName.trim();
            if (resolveEssKey(clean) != null) {
                return ServiceResult.fail(
                        "messages.warp-already-exists",
                        "&c地標 &f%warp% &c已存在，請使用其他名稱（或先刪除舊地標）。",
                        Map.of("%warp%", clean)
                );
            }

            boolean unlimited = hasUnlimitedWarps(player);
            int maxWarps = getMaxWarpsPerPlayer();
            int currentOwned = getOwnedWarpCount(player);

            if (!unlimited && currentOwned >= maxWarps) {
                return ServiceResult.fail(
                        "messages.warp-limit-reached",
                        "&c你已達到個人地標上限（&f%max% &c個），請先刪除舊地標再建立。",
                        Map.of("%max%", String.valueOf(maxWarps))
                );
            }

            String essKey = allocateEssKey(clean);
            try {
                ess.getWarps().setWarp(essKey, player.getLocation());
            } catch (Exception e) {
                if (isEssentialsDuplicateWarpError(e)) {
                    return ServiceResult.fail(
                            "messages.warp-already-exists",
                            "&c地標 &f%warp% &c已存在，請使用其他名稱（或先刪除舊地標）。",
                            Map.of("%warp%", clean)
                    );
                }
                plugin.getLogger().log(Level.SEVERE, "建立地標時發生錯誤: " + clean + " (key=" + essKey + ")", e);
                return ServiceResult.fail("messages.internal-error", "&c建立地標時發生內部錯誤，請聯繫管理員。");
            }

            String key = "warps." + essKey.toLowerCase(Locale.ROOT);
            warpsConfig.set(key + ".display-name", clean);
            warpsConfig.set(key + ".owner-uuid", player.getUniqueId().toString());
            warpsConfig.set(key + ".owner-name", player.getName());
            saveWarpsConfig();

            if (unlimited) {
                return ServiceResult.ok(
                        "messages.warp-created-admin",
                        "&a已成功建立地標：&f%warp% &7（無上限額度）",
                        Map.of("%warp%", clean)
                );
            }

            int usedNow = currentOwned + 1;
            return ServiceResult.ok(
                    "messages.warp-created",
                    "&a已成功建立地標：&f%warp% &7（目前已使用 &e%used%&7/&e%max% &7個額度）",
                    Map.of(
                            "%warp%", clean,
                            "%used%", String.valueOf(usedNow),
                            "%max%", String.valueOf(maxWarps)
                    )
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> renameWarp(Player player, String oldWarpName, String newWarpName) {
        return supplyOnMainThread(() -> {
            if (!isValidName(oldWarpName) || !isValidName(newWarpName)) {
                return ServiceResult.fail(
                        "messages.warp-input-invalid",
                        "&c地標名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }

            String cleanOld = oldWarpName.trim();
            String cleanNew = newWarpName.trim();

            String matchedOldKey = resolveEssKey(cleanOld);
            if (matchedOldKey == null) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp%&c。",
                        Map.of("%warp%", cleanOld)
                );
            }
            String oldDisplay = getDisplayName(matchedOldKey);

            UUID ownerUuid = getWarpOwnerUuid(matchedOldKey);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail(
                        "messages.warp-rename-not-owner",
                        "&c你只能重新命名自己創建的地標（此地標由 &f%owner% &c創建）。",
                        Map.of("%owner%", getWarpOwnerName(matchedOldKey))
                );
            }

            if (oldDisplay.equals(cleanNew)) {
                return ServiceResult.ok(
                        "messages.warp-renamed",
                        "&a已將地標 &f%old% &a重新命名為 &f%new%&a。",
                        Map.of("%old%", oldDisplay, "%new%", cleanNew)
                );
            }

            String dupKey = resolveEssKey(cleanNew);
            if (dupKey != null && !dupKey.equalsIgnoreCase(matchedOldKey)) {
                return ServiceResult.fail(
                        "messages.warp-already-exists",
                        "&c地標 &f%warp% &c已存在，請使用其他名稱。",
                        Map.of("%warp%", cleanNew)
                );
            }

            String newEssKey = isEssentialsSafeKey(cleanNew)
                    ? cleanNew.toLowerCase(Locale.ROOT)
                    : (matchedOldKey.toLowerCase(Locale.ROOT).startsWith(GENERATED_KEY_PREFIX)
                            ? matchedOldKey
                            : allocateEssKey(cleanNew));

            if (!matchedOldKey.equalsIgnoreCase(newEssKey)) {
                Location warpLocation;
                try {
                    warpLocation = ess.getWarps().getWarp(matchedOldKey);
                    if (warpLocation == null) {
                        return ServiceResult.fail(
                                "messages.warp-not-found",
                                "&c找不到地標 &f%warp%&c。",
                                Map.of("%warp%", oldDisplay)
                        );
                    }
                    ess.getWarps().setWarp(newEssKey, warpLocation);
                    ess.getWarps().removeWarp(matchedOldKey);
                } catch (Exception e) {
                    plugin.getLogger().log(Level.SEVERE, "重新命名地標時發生錯誤: " + oldDisplay + " -> " + cleanNew, e);
                    return ServiceResult.fail("messages.internal-error", "&c重新命名地標時發生內部錯誤，請聯繫管理員。");
                }
            }

            String oldKey = "warps." + matchedOldKey.toLowerCase(Locale.ROOT);
            String newKey = "warps." + newEssKey.toLowerCase(Locale.ROOT);
            String preservedOwnerUuid = warpsConfig.getString(oldKey + ".owner-uuid",
                    ownerUuid != null ? ownerUuid.toString() : player.getUniqueId().toString());
            String preservedOwnerName = warpsConfig.getString(oldKey + ".owner-name",
                    getWarpOwnerName(matchedOldKey));

            if (!oldKey.equals(newKey)) {
                String preservedIcon = warpsConfig.getString(oldKey + ".icon");
                warpsConfig.set(oldKey, null);
                if (preservedIcon != null && !preservedIcon.isBlank()) {
                    warpsConfig.set(newKey + ".icon", preservedIcon);
                }
            }
            warpsConfig.set(newKey + ".display-name", cleanNew);
            warpsConfig.set(newKey + ".owner-uuid", preservedOwnerUuid);
            warpsConfig.set(newKey + ".owner-name", preservedOwnerName);
            saveWarpsConfig();

            return ServiceResult.ok(
                    "messages.warp-renamed",
                    "&a已將地標 &f%old% &a重新命名為 &f%new%&a。",
                    Map.of("%old%", oldDisplay, "%new%", cleanNew)
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> deleteWarp(Player player, String warpName) {
        return supplyOnMainThread(() -> {
            if (!isValidName(warpName)) {
                return ServiceResult.fail("messages.warp-input-invalid", "&c地標名稱格式無效。");
            }

            String clean = warpName.trim();
            String matchedKey = resolveEssKey(clean);
            if (matchedKey == null) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp%&c。",
                        Map.of("%warp%", clean)
                );
            }
            String displayName = getDisplayName(matchedKey);

            UUID ownerUuid = getWarpOwnerUuid(matchedKey);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail(
                        "messages.warp-delete-not-owner",
                        "&c你只能刪除自己創建的地標（此地標由 &f%owner% &c創建）。",
                        Map.of("%owner%", getWarpOwnerName(matchedKey))
                );
            }

            try {
                ess.getWarps().removeWarp(matchedKey);
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "刪除地標時發生錯誤: " + displayName, e);
                return ServiceResult.fail("messages.internal-error", "&c刪除地標時發生內部錯誤，請聯繫管理員。");
            }

            warpsConfig.set("warps." + matchedKey.toLowerCase(Locale.ROOT), null);
            saveWarpsConfig();

            return ServiceResult.ok(
                    "messages.warp-deleted",
                    "&a已成功刪除地標：&f%warp%",
                    Map.of("%warp%", displayName)
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> setWarpIcon(
            Player player,
            String warpName,
            @org.jetbrains.annotations.Nullable org.bukkit.Material icon
    ) {
        return supplyOnMainThread(() -> {
            String clean = warpName == null ? "" : warpName.trim();
            String matchedKey = resolveEssKey(clean);
            if (matchedKey == null) {
                return ServiceResult.fail("messages.warp-not-found", "&c找不到地標 &f%warp%&c。", Map.of("%warp%", clean));
            }
            String displayName = getDisplayName(matchedKey);
            UUID ownerUuid = getWarpOwnerUuid(matchedKey);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail("messages.warp-icon-not-owner", "&c你只能修改自己創建的地標圖示。");
            }
            String path = "warps." + matchedKey.toLowerCase(Locale.ROOT) + ".icon";
            if (icon == null || icon.isAir() || !icon.isItem()) {
                warpsConfig.set(path, null);
                saveWarpsConfig();
                return ServiceResult.ok("messages.warp-icon-reset", "&e已恢復地標 &f%warp% &e的預設圖示。", Map.of("%warp%", displayName));
            }
            warpsConfig.set(path, icon.name());
            saveWarpsConfig();
            return ServiceResult.ok("messages.warp-icon-updated", "&a已將地標 &f%warp% &a圖示更換為 &e" + icon.name() + "&a。", Map.of("%warp%", displayName));
        });
    }

    @Override
    public CompletableFuture<ServiceResult> relocateWarp(Player player, String warpName) {
        return supplyOnMainThread(() -> {
            String clean = warpName == null ? "" : warpName.trim();
            String matchedKey = resolveEssKey(clean);
            if (matchedKey == null) {
                return ServiceResult.fail("messages.warp-not-found", "&c找不到地標 &f%warp%&c。", Map.of("%warp%", clean));
            }
            String displayName = getDisplayName(matchedKey);
            UUID ownerUuid = getWarpOwnerUuid(matchedKey);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail("messages.warp-relocate-not-owner", "&c你只能重設自己創建的地標位置。");
            }
            try {
                ess.getWarps().setWarp(matchedKey, player.getLocation());
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "重設地標位置時發生錯誤: " + displayName, e);
                return ServiceResult.fail("messages.internal-error", "&c重設地標位置時發生內部錯誤。");
            }
            return ServiceResult.ok("messages.warp-relocated", "&a已將地標 &f%warp% &a更新為目前腳下位置。", Map.of("%warp%", displayName));
        });
    }

    private UUID getWarpOwnerUuid(String warpName) {
        String raw = warpsConfig.getString("warps." + warpName.toLowerCase(Locale.ROOT) + ".owner-uuid");
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private String getWarpOwnerName(String warpName) {
        String name = warpsConfig.getString("warps." + warpName.toLowerCase(Locale.ROOT) + ".owner-name");
        return (name != null && !name.isBlank()) ? name : "系統 / 管理員";
    }

        private boolean isEssentialsSafeKey(String name) {
        return name != null
                && ESSENTIALS_SAFE_KEY.matcher(name).matches()
                && !name.toLowerCase(Locale.ROOT).startsWith(GENERATED_KEY_PREFIX);
    }

    private String allocateEssKey(String displayName) {
        if (isEssentialsSafeKey(displayName)) {
            return displayName.toLowerCase(Locale.ROOT);
        }
        String candidate;
        do {
            candidate = GENERATED_KEY_PREFIX + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            String check = candidate;
            boolean exists = ess.getWarps().getList().stream().anyMatch(w -> w.equalsIgnoreCase(check));
            if (!exists) {
                return candidate;
            }
        } while (true);
    }

    private String getDisplayName(String essKey) {
        if (essKey == null || essKey.isBlank()) {
            return "";
        }
        String mapped = warpsConfig.getString("warps." + essKey.toLowerCase(Locale.ROOT) + ".display-name");
        return (mapped != null && !mapped.isBlank()) ? mapped : essKey;
    }

    private String resolveEssKey(String inputName) {
        if (inputName == null || inputName.isBlank()) {
            return null;
        }
        String target = inputName.trim();
        for (String essKey : ess.getWarps().getList()) {
            if (getDisplayName(essKey).equalsIgnoreCase(target)) {
                return essKey;
            }
        }
        for (String essKey : ess.getWarps().getList()) {
            if (essKey.equalsIgnoreCase(target)) {
                return essKey;
            }
        }
        return null;
    }

    private static boolean isEssentialsDuplicateWarpError(Throwable e) {
        if (e == null) return false;
        String cls = e.getClass().getSimpleName();
        String msg = e.getMessage() != null ? e.getMessage() : "";
        return "TranslatableException".equals(cls)
                || msg.contains("已存在")
                || msg.toLowerCase(Locale.ROOT).contains("already exists");
    }

    private static boolean hasNonAscii(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) return true;
        }
        return false;
    }

    private void saveWarpsConfig() {
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            warpsConfig.save(warpsFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "儲存 warps.yml 失敗", e);
        }
    }
}