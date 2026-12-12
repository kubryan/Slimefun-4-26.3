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
            String matched = getAccessibleWarps(player).stream()
                    .filter(w -> w.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);

            if (matched == null) {
                return CompletableFuture.completedFuture(ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp% &c或你沒有前往權限。",
                        Map.of("%warp%", clean)
                ));
            }

            Location warpLocation;
            try {
                warpLocation = ess.getWarps().getWarp(matched);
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
                        () -> recordWarpBackLocation(player, origin)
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

    private List<String> getAccessibleWarps(Player player) {
        boolean perWarpPerm = ess.getSettings().getPerWarpPermission();
        return ess.getWarps().getList().stream()
                .filter(warp -> !perWarpPerm
                        || player.hasPermission("essentials.warps." + warp.toLowerCase(Locale.ROOT)))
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
        List<String> accessible = getAccessibleWarps(viewer);
        List<WarpEntry> entries = new ArrayList<>(accessible.size());
        boolean admin = isWarpAdmin(viewer);

        for (String warpName : accessible) {
            UUID ownerUuid = getWarpOwnerUuid(warpName);
            String ownerName = getWarpOwnerName(warpName);
            boolean canDelete = admin || (ownerUuid != null && ownerUuid.equals(viewer.getUniqueId()));

            String worldName = "unknown";
            int x = 0;
            int y = 0;
            int z = 0;
            boolean validWorld = false;

            try {
                Location loc = ess.getWarps().getWarp(warpName);
                if (loc != null && loc.getWorld() != null) {
                    worldName = loc.getWorld().getName();
                    x = loc.getBlockX();
                    y = loc.getBlockY();
                    z = loc.getBlockZ();
                    validWorld = Bukkit.getWorld(loc.getWorld().getUID()) != null;
                }
            } catch (Exception ignored) {
            }

            entries.add(new WarpEntry(warpName, ownerUuid, ownerName, canDelete, worldName, x, y, z, validWorld));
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
            boolean exists = ess.getWarps().getList().stream()
                    .anyMatch(existing -> existing.equalsIgnoreCase(clean));
            if (exists) {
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

            try {
                ess.getWarps().setWarp(clean, player.getLocation());
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "建立地標時發生錯誤: " + clean, e);
                return ServiceResult.fail("messages.internal-error", "&c建立地標時發生內部錯誤，請聯繫管理員。");
            }

            String key = "warps." + clean.toLowerCase(Locale.ROOT);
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

            String matchedOld = ess.getWarps().getList().stream()
                    .filter(w -> w.equalsIgnoreCase(cleanOld))
                    .findFirst()
                    .orElse(null);

            if (matchedOld == null) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp%&c。",
                        Map.of("%warp%", cleanOld)
                );
            }

            UUID ownerUuid = getWarpOwnerUuid(matchedOld);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail(
                        "messages.warp-rename-not-owner",
                        "&c你只能重新命名自己創建的地標（此地標由 &f%owner% &c創建）。",
                        Map.of("%owner%", getWarpOwnerName(matchedOld))
                );
            }

            if (matchedOld.equals(cleanNew)) {
                return ServiceResult.ok(
                        "messages.warp-renamed",
                        "&a已將地標 &f%old% &a重新命名為 &f%new%&a。",
                        Map.of("%old%", matchedOld, "%new%", cleanNew)
                );
            }

            boolean duplicate = ess.getWarps().getList().stream()
                    .anyMatch(existing -> !existing.equalsIgnoreCase(matchedOld) && existing.equalsIgnoreCase(cleanNew));
            if (duplicate) {
                return ServiceResult.fail(
                        "messages.warp-already-exists",
                        "&c地標 &f%warp% &c已存在，請使用其他名稱。",
                        Map.of("%warp%", cleanNew)
                );
            }

            Location warpLocation;
            try {
                warpLocation = ess.getWarps().getWarp(matchedOld);
                if (warpLocation == null) {
                    return ServiceResult.fail(
                            "messages.warp-not-found",
                            "&c找不到地標 &f%warp%&c。",
                            Map.of("%warp%", matchedOld)
                    );
                }
                // 先寫入新地標再移除舊地標（若僅大小寫不同則覆寫後不誤刪）
                ess.getWarps().setWarp(cleanNew, warpLocation);
                if (!matchedOld.equalsIgnoreCase(cleanNew)) {
                    ess.getWarps().removeWarp(matchedOld);
                }
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "重新命名地標時發生錯誤: " + matchedOld + " -> " + cleanNew, e);
                return ServiceResult.fail("messages.internal-error", "&c重新命名地標時發生內部錯誤，請聯繫管理員。");
            }

            String oldKey = "warps." + matchedOld.toLowerCase(Locale.ROOT);
            String newKey = "warps." + cleanNew.toLowerCase(Locale.ROOT);
            String preservedOwnerUuid = warpsConfig.getString(oldKey + ".owner-uuid",
                    ownerUuid != null ? ownerUuid.toString() : player.getUniqueId().toString());
            String preservedOwnerName = warpsConfig.getString(oldKey + ".owner-name",
                    getWarpOwnerName(matchedOld));

            if (!oldKey.equals(newKey)) {
                warpsConfig.set(oldKey, null);
            }
            warpsConfig.set(newKey + ".display-name", cleanNew);
            warpsConfig.set(newKey + ".owner-uuid", preservedOwnerUuid);
            warpsConfig.set(newKey + ".owner-name", preservedOwnerName);
            saveWarpsConfig();

            return ServiceResult.ok(
                    "messages.warp-renamed",
                    "&a已將地標 &f%old% &a重新命名為 &f%new%&a。",
                    Map.of("%old%", matchedOld, "%new%", cleanNew)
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
            String matched = ess.getWarps().getList().stream()
                    .filter(w -> w.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);

            if (matched == null) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp%&c。",
                        Map.of("%warp%", clean)
                );
            }

            UUID ownerUuid = getWarpOwnerUuid(matched);
            boolean isOwner = ownerUuid != null && ownerUuid.equals(player.getUniqueId());
            if (!isOwner && !isWarpAdmin(player)) {
                return ServiceResult.fail(
                        "messages.warp-delete-not-owner",
                        "&c你只能刪除自己創建的地標（此地標由 &f%owner% &c創建）。",
                        Map.of("%owner%", getWarpOwnerName(matched))
                );
            }

            try {
                ess.getWarps().removeWarp(matched);
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "刪除地標時發生錯誤: " + matched, e);
                return ServiceResult.fail("messages.internal-error", "&c刪除地標時發生內部錯誤，請聯繫管理員。");
            }

            warpsConfig.set("warps." + matched.toLowerCase(Locale.ROOT), null);
            saveWarpsConfig();

            return ServiceResult.ok(
                    "messages.warp-deleted",
                    "&a已成功刪除地標：&f%warp%",
                    Map.of("%warp%", matched)
            );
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