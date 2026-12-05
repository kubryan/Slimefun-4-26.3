package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class EssentialsHomeService extends EssentialsServiceSupport implements HomeService {

    public EssentialsHomeService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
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
            return List.copyOf(user.getHomes());
        });
    }

    @Override
    public List<HomeEntry> getHomeEntries(Player player) {
        User user = ess.getUser(player);
        if (user == null) {
            return List.of();
        }
        List<String> names = user.getHomes();
        List<HomeEntry> entries = new ArrayList<>(names.size());
        for (String name : names) {
            try {
                Location loc = user.getHome(name);
                if (loc != null && loc.getWorld() != null
                        && Bukkit.getWorld(loc.getWorld().getUID()) != null) {
                    entries.add(new HomeEntry(
                            name,
                            loc.getWorld().getName(),
                            loc.getBlockX(),
                            loc.getBlockY(),
                            loc.getBlockZ(),
                            true
                    ));
                } else {
                    String rawWorld = (loc != null && loc.getWorld() != null) ? loc.getWorld().getName() : "unknown";
                    entries.add(new HomeEntry(name, rawWorld, 0, 0, 0, false));
                }
            } catch (Exception e) {
                entries.add(new HomeEntry(name, "unknown", 0, 0, 0, false));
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
            List<String> homes = user.getHomes();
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
            if (!player.hasPermission("essentials.sethome")) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(homeName)) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            String clean = homeName.trim();
            return executePlayerCommand(
                    player,
                    "essentials:sethome " + clean,
                    ServiceResult.ok(
                            "messages.home-set-requested",
                            "&a已送出設定家園 &f%home% &a的請求。",
                            Map.of("%home%", clean)
                    )
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> deleteHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.delhome")) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(homeName)) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            String clean = homeName.trim();
            User user = ess.getUser(player);
            String matched = (user == null) ? null : user.getHomes().stream()
                    .filter(h -> h.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);
            if (matched == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", clean)
                );
            }
            return executePlayerCommand(
                    player,
                    "essentials:delhome " + matched,
                    ServiceResult.ok(
                            "messages.home-delete-requested",
                            "&a已送出刪除家園 &f%home% &a的請求。",
                            Map.of("%home%", matched)
                    )
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> teleportHome(Player player, String homeName) {
        return supplyOnMainThread(() -> {
            if (!player.hasPermission("essentials.home")) {
                return ServiceResult.noPermission();
            }
            if (!isValidName(homeName)) {
                return ServiceResult.fail(
                        "messages.home-input-invalid",
                        "&c家園名稱格式無效（限 1~16 字元，僅支援中英文、數字、底線與連字號）。"
                );
            }
            String clean = homeName.trim();
            User user = ess.getUser(player);
            String matched = (user == null) ? null : user.getHomes().stream()
                    .filter(h -> h.equalsIgnoreCase(clean))
                    .findFirst()
                    .orElse(null);
            if (matched == null) {
                return ServiceResult.fail(
                        "messages.home-not-found",
                        "&c找不到名為 &f%home% &c的家園。",
                        Map.of("%home%", clean)
                );
            }

            try {
                Location homeLocation = user.getHome(matched);
                if (homeLocation == null
                        || homeLocation.getWorld() == null
                        || Bukkit.getWorld(homeLocation.getWorld().getUID()) == null) {
                    return ServiceResult.fail(
                            "messages.home-invalid-world",
                            "&c家園 &f%home% &c所在的世界目前無法前往。",
                            Map.of("%home%", matched)
                    );
                }
            } catch (Exception e) {
                return ServiceResult.fail(
                        "messages.home-invalid-world",
                        "&c家園 &f%home% &c所在的世界目前無法前往。",
                        Map.of("%home%", matched)
                );
            }

            return executePlayerCommand(
                    player,
                    "essentials:home " + matched,
                    ServiceResult.ok(
                            "messages.home-teleport-requested",
                            "&a正在傳送至家園：&f%home%",
                            Map.of("%home%", matched)
                    )
            );
        });
    }
}