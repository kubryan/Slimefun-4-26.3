package com.kubryan.sfutilitybridge.provider.essentials;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.earth2me.essentials.commands.WarpNotFoundException;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Bukkit;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.UUID;
import java.util.logging.Level;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class EssentialsWarpService extends EssentialsServiceSupport implements WarpService {

    private final File ownersFile;
    private final YamlConfiguration ownersConfig;

    public EssentialsWarpService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
        this.ownersFile = new File(plugin.getDataFolder(), "warp-owners.yml");
        this.ownersConfig = YamlConfiguration.loadConfiguration(this.ownersFile);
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

    @Override
    public CompletableFuture<ServiceResult> viewWarps(Player player) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.warp")) {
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
            if (!player.hasPermission("essentials.warp")) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(warpName)) {
                return ServiceResult.fail("messages.warp-input-invalid", "&c地標名稱格式無效。");
            }
            String clean = warpName.trim();
            String matched = getAccessibleWarps(player).stream()
                    .filter(w -> w.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);

            if (matched == null) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp% &c或你沒有前往權限。",
                        Map.of("%warp%", clean)
                );
            }

            try {
                Location warpLocation = ess.getWarps().getWarp(matched);
                if (warpLocation == null
                        || warpLocation.getWorld() == null
                        || Bukkit.getWorld(warpLocation.getWorld().getUID()) == null) {
                    return ServiceResult.fail(
                            "messages.warp-invalid-world",
                            "&c地標 &f%warp% &c所在的世界目前無法前往。",
                            Map.of("%warp%", matched)
                    );
                }
            } catch (WarpNotFoundException e) {
                return ServiceResult.fail(
                        "messages.warp-not-found",
                        "&c找不到地標 &f%warp% &c或你沒有前往權限。",
                        Map.of("%warp%", clean)
                );
            } catch (Exception e) {
                return ServiceResult.fail(
                        "messages.warp-invalid-world",
                        "&c地標 &f%warp% &c所在的世界目前無法前往。",
                        Map.of("%warp%", matched)
                );
            }

            return executePlayerCommand(
                    player,
                    "essentials:warp " + matched,
                    ServiceResult.ok(
                            "messages.warp-teleport-requested",
                            "&a正在傳送至地標：&f%warp%",
                            Map.of("%warp%", matched)
                    )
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

    @Override
    public int getMaxWarpsPerPlayer() {
        return Math.max(0, plugin.getConfig().getInt("warps.max-per-player", 5));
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

    @Override
    public CompletableFuture<ServiceResult> createWarp(Player player, String warpName) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.warp") && !isWarpAdmin(player)) {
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
            ownersConfig.set(key + ".owner-uuid", player.getUniqueId().toString());
            ownersConfig.set(key + ".owner-name", player.getName());
            saveOwnersConfig();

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

            ownersConfig.set("warps." + matched.toLowerCase(Locale.ROOT), null);
            saveOwnersConfig();

            return ServiceResult.ok(
                    "messages.warp-deleted",
                    "&a已成功刪除地標：&f%warp%",
                    Map.of("%warp%", matched)
            );
        });
    }

    private UUID getWarpOwnerUuid(String warpName) {
        String raw = ownersConfig.getString("warps." + warpName.toLowerCase(Locale.ROOT) + ".owner-uuid");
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
        String name = ownersConfig.getString("warps." + warpName.toLowerCase(Locale.ROOT) + ".owner-name");
        return (name != null && !name.isBlank()) ? name : "系統 / 管理員";
    }

    private void saveOwnersConfig() {
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            ownersConfig.save(ownersFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "儲存 warp-owners.yml 失敗", e);
        }
    }
}