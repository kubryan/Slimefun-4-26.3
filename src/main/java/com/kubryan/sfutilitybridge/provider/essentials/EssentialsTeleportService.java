package com.kubryan.sfutilitybridge.provider.essentials;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.earth2me.essentials.User;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.tpa.TpaRequestManager;
import org.bukkit.Location;
import org.bukkit.Sound;
import java.util.Optional;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class EssentialsTeleportService extends EssentialsServiceSupport implements TeleportService {

    public EssentialsTeleportService(SFUtilityBridge plugin, Plugin essPlugin) {
        super(plugin, essPlugin);
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public CompletableFuture<ServiceResult> sendTpa(Player sender, String targetName) {
        return sendTpaInternal(sender, targetName, false);
    }

    @Override
    public CompletableFuture<ServiceResult> sendTpaHere(Player sender, String targetName) {
        return sendTpaInternal(sender, targetName, true);
    }

    private CompletableFuture<ServiceResult> sendTpaInternal(Player sender, String targetName, boolean teleportHere) {
        return supplyOnMainThread(() -> {
            String requiredPermission = teleportHere ? "essentials.tpahere" : "essentials.tpa";
            if (!sender.hasPermission(requiredPermission)) {
                return ServiceResult.noPermission();
            }
            if (targetName == null || targetName.isBlank()) {
                return ServiceResult.fail(
                        "messages.chat-input-invalid",
                        "&c玩家名稱格式無效。"
                );
            }

            String clean = targetName.trim();
            Player target = resolveOnlineTarget(sender, clean);
            if (target == null) {
                return ServiceResult.fail(
                        "messages.tpa-target-offline",
                        "&c找不到在線玩家：&f%target%",
                        Map.of("%target%", clean)
                );
            }
            if (plugin.getDungeonManager() != null && (plugin.getDungeonManager().isDungeonWorld(sender.getWorld()) || plugin.getDungeonManager().isDungeonWorld(target.getWorld()))) {
                return ServiceResult.fail("messages.dungeon-teleport-blocked", "&c[地牢] 地牢實例內禁止發送或接受 TPA 傳送。");
            }
            if (target.getUniqueId().equals(sender.getUniqueId())) {
                return ServiceResult.fail(
                        "messages.tpa-self",
                        "&c你無法向自己發送傳送請求。"
                );
            }

            User senderUser = ess.getUser(sender);
            User targetUser = ess.getUser(target);
            if (targetUser != null) {
                if (!targetUser.isTeleportEnabled()) {
                    return ServiceResult.fail(
                            "messages.tpa-target-disabled",
                            "&c玩家 &f%target% &c目前已關閉接收傳送請求。",
                            Map.of("%target%", target.getName())
                    );
                }
                if (senderUser != null && targetUser.isIgnoredPlayer(senderUser)) {
                    return ServiceResult.fail(
                            "messages.tpa-target-ignored",
                            "&c你無法向 &f%target% &c發送傳送請求。",
                            Map.of("%target%", target.getName())
                    );
                }
            }

            TpaRequestManager tpaManager = plugin.getTpaRequestManager();
            if (tpaManager != null && tpaManager.isFeatureEnabled() && tpaManager.isOverrideEssentialsCommands()) {
                tpaManager.handleIncomingRequest(sender, target, teleportHere);
                return teleportHere
                        ? ServiceResult.ok(
                        "messages.tpahere-sent",
                        "&a已向 &f%target% &a發送邀請傳送請求（TPAHere）。",
                        Map.of("%target%", target.getName())
                )
                        : ServiceResult.ok(
                        "messages.tpa-sent",
                        "&a已向 &f%target% &a發送傳送請求。",
                        Map.of("%target%", target.getName())
                );
            }

            String command = (teleportHere ? "essentials:tpahere " : "essentials:tpa ") + target.getName();
            ServiceResult successResult = teleportHere
                    ? ServiceResult.ok(
                    "messages.tpahere-sent",
                    "&a已向 &f%target% &a發送邀請傳送請求（TPAHere）。",
                    Map.of("%target%", target.getName())
            )
                    : ServiceResult.ok(
                    "messages.tpa-sent",
                    "&a已向 &f%target% &a發送傳送請求。",
                    Map.of("%target%", target.getName())
            );

            return executePlayerCommand(sender, command, successResult);
        });
    }

    private Player resolveOnlineTarget(Player sender, String rawInput) {
        String normalizedInput = rawInput.trim();
        String lowerInput = normalizedInput.toLowerCase(Locale.ROOT);

        // 1. 先以精確名稱比對可見線上玩家
        Player exact = Bukkit.getPlayerExact(normalizedInput);
        if (exact != null && exact.isOnline() && sender.canSee(exact)) {
            return exact;
        }

        // 2. 透過 Floodgate / Geyser 辨識基岩版玩家名稱（含自訂前綴與去前綴名稱）
        String prefix = resolveBedrockPrefix();
        String strippedInput = (!prefix.isEmpty() && normalizedInput.startsWith(prefix))
                ? normalizedInput.substring(prefix.length()).trim()
                : normalizedInput;
        String lowerStripped = strippedInput.toLowerCase(Locale.ROOT);

        for (Player candidate : Bukkit.getOnlinePlayers()) {
            if (!candidate.isOnline() || !sender.canSee(candidate)) {
                continue;
            }
            if (!isBedrockPlayer(candidate)) {
                continue;
            }

            List<String> candidateNames = collectBedrockNames(candidate, prefix);
            for (String name : candidateNames) {
                String lowerName = name.toLowerCase(Locale.ROOT);
                if (lowerName.equals(lowerInput) || lowerName.equals(lowerStripped)) {
                    return candidate;
                }
            }
        }

        // 3. 最後才做不分大小寫的一般線上玩家名稱比對
        for (Player candidate : Bukkit.getOnlinePlayers()) {
            if (!candidate.isOnline() || !sender.canSee(candidate)) {
                continue;
            }
            if (candidate.getName().equalsIgnoreCase(normalizedInput)) {
                return candidate;
            }
        }

        return null;
    }

    @Override
    public boolean isBedrockPlayer(Player player) {
        if (player == null) {
            return false;
        }
        if (checkFloodgateIsBedrock(player.getUniqueId())) {
            return true;
        }
        return checkGeyserIsBedrock(player.getUniqueId());
    }

    private List<String> collectBedrockNames(Player player, String prefix) {
        List<String> names = new ArrayList<>(4);
        addIfPresent(names, player.getName());

        String floodgateUsername = getFloodgateUsername(player.getUniqueId());
        addIfPresent(names, floodgateUsername);

        String geyserUsername = getGeyserUsername(player.getUniqueId());
        addIfPresent(names, geyserUsername);

        if (!prefix.isEmpty()) {
            String rawPlayerName = player.getName();
            if (rawPlayerName.startsWith(prefix)) {
                addIfPresent(names, rawPlayerName.substring(prefix.length()));
            } else {
                addIfPresent(names, prefix + rawPlayerName);
            }
        }
        return names;
    }

    private void addIfPresent(List<String> targetList, String value) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (!trimmed.isEmpty() && !targetList.contains(trimmed)) {
            targetList.add(trimmed);
        }
    }

    private String resolveBedrockPrefix() {
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        if (floodgate != null && floodgate.isEnabled()) {
            String cfgPrefix = floodgate.getConfig().getString("username-prefix");
            if (cfgPrefix != null) {
                return cfgPrefix;
            }
        }
        Plugin geyser = Bukkit.getPluginManager().getPlugin("Geyser-Spigot");
        if (geyser == null) {
            geyser = Bukkit.getPluginManager().getPlugin("Geyser-Paper");
        }
        if (geyser != null && geyser.isEnabled()) {
            String cfgPrefix = geyser.getConfig().getString("bedrock.username-prefix");
            if (cfgPrefix != null) {
                return cfgPrefix;
            }
        }
        return "";
    }

    private boolean checkFloodgateIsBedrock(UUID uuid) {
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = apiClass.getMethod("getInstance");
            Object api = getInstance.invoke(null);
            if (api == null) {
                return false;
            }
            Method isFloodgatePlayer = apiClass.getMethod("isFloodgatePlayer", UUID.class);
            Object result = isFloodgatePlayer.invoke(api, uuid);
            return Boolean.TRUE.equals(result);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String getFloodgateUsername(UUID uuid) {
        try {
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Method getInstance = apiClass.getMethod("getInstance");
            Object api = getInstance.invoke(null);
            if (api == null) {
                return null;
            }
            Method getPlayer = apiClass.getMethod("getPlayer", UUID.class);
            Object fgPlayer = getPlayer.invoke(api, uuid);
            if (fgPlayer == null) {
                return null;
            }
            Method getUsername = fgPlayer.getClass().getMethod("getUsername");
            Object username = getUsername.invoke(fgPlayer);
            return username != null ? username.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private boolean checkGeyserIsBedrock(UUID uuid) {
        return getGeyserUsername(uuid) != null;
    }

    private String getGeyserUsername(UUID uuid) {
        try {
            Class<?> geyserApiClass = Class.forName("org.geysermc.geyser.api.GeyserApi");
            Method apiMethod = geyserApiClass.getMethod("api");
            Object geyserApi = apiMethod.invoke(null);
            if (geyserApi == null) {
                return null;
            }
            Method connectionByUuid = geyserApiClass.getMethod("connectionByUuid", UUID.class);
            Object connection = connectionByUuid.invoke(geyserApi, uuid);
            if (connection == null) {
                return null;
            }
            Method bedrockUsername = connection.getClass().getMethod("bedrockUsername");
            Object username = bedrockUsername.invoke(connection);
            return username != null ? username.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Override
    public CompletableFuture<ServiceResult> acceptTpa(Player receiver) {
        return acceptTpa(receiver, null);
    }

    @Override
    public CompletableFuture<ServiceResult> acceptTpa(Player receiver, String requesterName) {
        return supplyOnMainThread(() -> {
            if (!receiver.hasPermission("essentials.tpaccept")) {
                return ServiceResult.noPermission();
            }
            TpaRequestManager tpaManager = plugin.getTpaRequestManager();
            if (tpaManager != null && tpaManager.isFeatureEnabled() && tpaManager.isOverrideEssentialsCommands()) {
                Optional<TpaRequestManager.PendingTpaRequest> reqOpt = (requesterName != null && !requesterName.isBlank())
                        ? tpaManager.pollByRequesterName(receiver.getUniqueId(), requesterName)
                        : tpaManager.pollLatest(receiver.getUniqueId());
                if (reqOpt.isEmpty()) {
                    return ServiceResult.fail(
                            "messages.tpa-no-pending",
                            "&c目前沒有待處理的傳送請求。"
                    );
                }

                TpaRequestManager.PendingTpaRequest req = reqOpt.get();
                Player requester = Bukkit.getPlayer(req.requesterUuid());
                if (requester == null || !requester.isOnline()) {
                    return ServiceResult.fail(
                            "messages.tpa-target-offline",
                            "&c找不到在線玩家：&f%target%",
                            Map.of("%target%", req.requesterName())
                    );
                }

                Player traveler = req.teleportHere() ? receiver : requester;
                Player anchor = req.teleportHere() ? requester : receiver;

                // 檢查雙方是否處於無縫傳送動畫（避免被拉至 Y+80 高空摔死）
                var animManager = plugin.getHomeTeleportAnimationManager();
                if (animManager != null) {
                    if (animManager.isAnimating(anchor)) {
                        return ServiceResult.fail("messages.tpa-target-animating", "&e目標玩家目前正在高空傳送中，請稍候再接受請求。");
                    }
                    if (animManager.isAnimating(traveler)) {
                        return ServiceResult.fail("messages.home-teleport-in-progress", "&e傳送方目前正在傳送中，請稍候再操作。");
                    }
                }

                // 若任一方處於靈魂出竅，先強制回魂至真身（防止把人拉進穿牆密室或將靈魂座標寫入 /back）
                var soulManager = plugin.getSoulProjectionManager();
                if (soulManager != null) {
                    soulManager.forceReturnBeforeTeleport(anchor);
                    soulManager.forceReturnBeforeTeleport(traveler);
                }

                Location destination = anchor.getLocation().clone();

                // 檢查跨世界傳送權限
                User travelerUser = ess.getUser(traveler);
                if (destination.getWorld() != null
                        && !traveler.getWorld().equals(destination.getWorld())
                        && ess.getSettings().isWorldTeleportPermissions()
                        && (travelerUser == null || !travelerUser.isAuthorized("essentials.worlds." + destination.getWorld().getName()))) {
                    return ServiceResult.noPermission();
                }

                // 寫入 EssentialsX /back 紀錄（僅當具備權限時）
                if (travelerUser != null && (plugin.getDungeonManager() == null || !plugin.getDungeonManager().isDungeonWorld(traveler.getWorld())) && traveler.hasPermission("essentials.back.onteleport")) {
                    travelerUser.setLastLocation(traveler.getLocation().clone());
                }

                // 若傳送方啟用傳送動畫且 TPA 來源開啟，交給多主題傳送動畫管理器演出
                if (animManager != null
                        && animManager.isAnimationEnabledFor(traveler)
                        && animManager.isSourceEnabled(com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession.TeleportKind.TPA)) {
                    animManager.startTeleport(
                            traveler,
                            com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession.TeleportKind.TPA,
                            anchor.getName(),
                            destination,
                            () -> {
                                if (requester.isOnline()) {
                                    BaseMenu.sendConfigMessage(
                                            plugin,
                                            requester,
                                            "messages.tpa-accepted-by-target",
                                            "&a玩家 &f%target% &a已接受你的傳送請求！",
                                            text -> text.replace("%target%", receiver.getName())
                                    );
                                }
                            }
                    );
                    return ServiceResult.ok(
                            "messages.tpa-accepted",
                            "&a已接受 &f%target% &a的傳送請求，傳送通道啟動中！",
                            Map.of("%target%", req.requesterName())
                    );
                }

                traveler.teleportAsync(destination).thenAccept(success ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (Boolean.TRUE.equals(success)) {
                                if (traveler.isOnline()) {
                                    traveler.playSound(traveler.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f);
                                }
                                if (requester.isOnline()) {
                                    BaseMenu.sendConfigMessage(
                                            plugin,
                                            requester,
                                            "messages.tpa-accepted-by-target",
                                            "&a玩家 &f%target% &a已接受你的傳送請求！",
                                            text -> text.replace("%target%", receiver.getName())
                                    );
                                }
                            } else if (receiver.isOnline()) {
                                BaseMenu.sendConfigMessage(
                                        plugin,
                                        receiver,
                                        "messages.tpa-teleport-failed",
                                        "&c傳送執行失敗，請確認雙方位置是否安全。"
                                );
                            }
                        })
                );

                return ServiceResult.ok(
                        "messages.tpa-accept-requested",
                        "&a已接受 &f%requester% &a的傳送請求。",
                        Map.of("%requester%", requester.getName())
                );
            }

            String command = "essentials:tpaccept";
            if (requesterName != null && !requesterName.isBlank()) {
                command = "essentials:tpaccept " + requesterName;
            } else if (tpaManager != null && tpaManager.isFeatureEnabled()) {
                Optional<TpaRequestManager.PendingTpaRequest> latest = tpaManager.getLatestRequest(receiver.getUniqueId());
                if (latest.isPresent()) {
                    command = "essentials:tpaccept " + latest.get().requesterName();
                }
            }
            return executePlayerCommand(
                    receiver,
                    command,
                    ServiceResult.ok("messages.tpa-accept-requested", "&a已執行接受傳送請求。")
            );
        });
    }

    @Override
    public CompletableFuture<ServiceResult> denyTpa(Player receiver) {
        return denyTpa(receiver, null);
    }

    @Override
    public CompletableFuture<ServiceResult> denyTpa(Player receiver, String requesterName) {
        return supplyOnMainThread(() -> {
            if (!receiver.hasPermission("essentials.tpdeny")) {
                return ServiceResult.noPermission();
            }
            TpaRequestManager tpaManager = plugin.getTpaRequestManager();
            if (tpaManager != null && tpaManager.isFeatureEnabled() && tpaManager.isOverrideEssentialsCommands()) {
                Optional<TpaRequestManager.PendingTpaRequest> reqOpt = (requesterName != null && !requesterName.isBlank())
                        ? tpaManager.pollByRequesterName(receiver.getUniqueId(), requesterName)
                        : tpaManager.pollLatest(receiver.getUniqueId());
                if (reqOpt.isEmpty()) {
                    return ServiceResult.fail(
                            "messages.tpa-no-pending",
                            "&c目前沒有待處理的傳送請求。"
                    );
                }

                TpaRequestManager.PendingTpaRequest req = reqOpt.get();
                Player requester = Bukkit.getPlayer(req.requesterUuid());
                if (requester != null && requester.isOnline()) {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            requester,
                            "messages.tpa-denied-by-target",
                            "&c玩家 &f%target% &c已拒絕你的傳送請求。",
                            text -> text.replace("%target%", receiver.getName())
                    );
                }

                return ServiceResult.ok(
                        "messages.tpa-deny-requested",
                        "&e已拒絕 &f%requester% &e的傳送請求。",
                        Map.of("%requester%", req.requesterName())
                );
            }

            String command = "essentials:tpdeny";
            if (requesterName != null && !requesterName.isBlank()) {
                command = "essentials:tpdeny " + requesterName;
            } else if (tpaManager != null && tpaManager.isFeatureEnabled()) {
                Optional<TpaRequestManager.PendingTpaRequest> latest = tpaManager.getLatestRequest(receiver.getUniqueId());
                if (latest.isPresent()) {
                    command = "essentials:tpdeny " + latest.get().requesterName();
                }
            }
            return executePlayerCommand(
                    receiver,
                    command,
                    ServiceResult.ok("messages.tpa-deny-requested", "&e已執行拒絕傳送請求。")
            );
        });
    }
}