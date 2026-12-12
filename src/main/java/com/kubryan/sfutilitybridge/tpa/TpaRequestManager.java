package com.kubryan.sfutilitybridge.tpa;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.event.inventory.InventoryType;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.TeleportService;
import org.bukkit.Location;

public class TpaRequestManager implements Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, Deque<PendingTpaRequest>> pendingByTarget = new ConcurrentHashMap<>();

    private boolean featureEnabled;
    private boolean overrideEssentialsCommands;
    private long requestTimeoutMillis;
    private boolean javaClickableChat;
    private boolean showTitleForBedrock;
    private boolean showTitleForJava;
    private boolean showActionBar;
    private boolean playSound;

    public TpaRequestManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("tpa-notify.enabled", true);
        this.overrideEssentialsCommands = plugin.getConfig().getBoolean("tpa-notify.override-essentials-commands", true);
        long timeoutSec = Math.max(10L, plugin.getConfig().getLong("tpa-notify.request-timeout-seconds", 120L));
        this.requestTimeoutMillis = timeoutSec * 1000L;
        this.javaClickableChat = plugin.getConfig().getBoolean("tpa-notify.java-clickable-chat", true);
        this.showTitleForBedrock = plugin.getConfig().getBoolean("tpa-notify.show-title-for-bedrock", true);
        this.showTitleForJava = plugin.getConfig().getBoolean("tpa-notify.show-title-for-java", false);
        this.showActionBar = plugin.getConfig().getBoolean("tpa-notify.show-actionbar", true);
        this.playSound = plugin.getConfig().getBoolean("tpa-notify.play-sound", true);
    }

    public void shutdown() {
        pendingByTarget.clear();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isOverrideEssentialsCommands() {
        return overrideEssentialsCommands;
    }

    public void handleIncomingRequest(Player requester, Player target, boolean teleportHere) {
        if (!featureEnabled || requester == null || target == null) {
            return;
        }

        long now = System.currentTimeMillis();
        PendingTpaRequest request = new PendingTpaRequest(
                requester.getUniqueId(),
                requester.getName(),
                target.getUniqueId(),
                teleportHere,
                now,
                now + requestTimeoutMillis
        );

        Deque<PendingTpaRequest> deque = pendingByTarget.computeIfAbsent(target.getUniqueId(), k -> new ArrayDeque<>());
        synchronized (deque) {
            pruneDequeLocked(deque, now);
            deque.removeIf(existing -> existing.requesterUuid().equals(requester.getUniqueId()));
            deque.addFirst(request);
        }

        // 延遲 1 tick，讓互動按鈕顯示在 EssentialsX 原始提示訊息下方
        UUID targetUuid = target.getUniqueId();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player onlineTarget = Bukkit.getPlayer(targetUuid);
            if (onlineTarget == null || !onlineTarget.isOnline()) {
                return;
            }
            sendIncomingNotification(onlineTarget, request);
        }, 1L);
    }

    private void sendIncomingNotification(Player target, PendingTpaRequest request) {
        boolean bedrock = plugin.getServiceManager().getTeleportService().isBedrockPlayer(target);
        String requesterName = request.requesterName();
        Player requester = Bukkit.getPlayer(request.requesterUuid());
        String locationContext = formatLocationContext(requester, target);
        String detailedCoords = formatDetailedLocation(requester);

        String actionDesc = request.teleportHere()
                ? "邀請你傳送至對方身邊 (TPAHere)"
                : "請求傳送至你身邊 (TPA)";

        if (playSound) {
            target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.4f);
        }

        if (showActionBar) {
            Component bar = Component.text("✦ ", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text(requesterName, NamedTextColor.AQUA, TextDecoration.BOLD))
                    .append(Component.text(" " + actionDesc + " ", NamedTextColor.WHITE))
                    .append(Component.text("│ ", NamedTextColor.DARK_GRAY))
                    .append(BaseMenu.colorizeItemText(locationContext))
                    .append(Component.text(" │ 開啟選單回應", NamedTextColor.YELLOW));
            target.sendActionBar(bar);
        }

        if ((bedrock && showTitleForBedrock) || (!bedrock && showTitleForJava)) {
            Component mainTitle = Component.text("收到傳送請求", NamedTextColor.AQUA, TextDecoration.BOLD);
            Component subTitle = Component.text(requesterName, NamedTextColor.YELLOW)
                    .append(Component.text(request.teleportHere() ? " 邀請你傳送過去" : " 想傳送到你身邊", NamedTextColor.WHITE))
                    .append(Component.text("（請開啟傳送選單回應）", NamedTextColor.GRAY));

            Title title = Title.title(
                    mainTitle,
                    subTitle,
                    Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(3500), Duration.ofMillis(600))
            );
            target.showTitle(title);
        }

        if (!bedrock && javaClickableChat) {
            Component acceptHover = Component.text("點擊接受 " + requesterName + " 的傳送請求", NamedTextColor.GREEN)
                    .append(Component.newline())
                    .append(BaseMenu.colorizeItemText("&7對方位置：" + detailedCoords));

            Component denyHover = Component.text("點擊拒絕 " + requesterName + " 的傳送請求", NamedTextColor.RED)
                    .append(Component.newline())
                    .append(BaseMenu.colorizeItemText("&7對方位置：" + detailedCoords));

            Component acceptButton = Component.text("[✔ 接受]", NamedTextColor.GREEN, TextDecoration.BOLD)
                    .hoverEvent(HoverEvent.showText(acceptHover))
                    .clickEvent(ClickEvent.runCommand("/tpaccept " + requesterName));

            Component denyButton = Component.text("[✘ 拒絕]", NamedTextColor.RED, TextDecoration.BOLD)
                    .hoverEvent(HoverEvent.showText(denyHover))
                    .clickEvent(ClickEvent.runCommand("/tpdeny " + requesterName));

            Component menuButton = Component.text("[☰ 選單]", NamedTextColor.AQUA)
                    .hoverEvent(HoverEvent.showText(Component.text("點擊開啟 SFUtilityBridge 選單", NamedTextColor.AQUA)))
                    .clickEvent(ClickEvent.runCommand("/sfbridge"));

            long timeoutSec = Math.max(1L, requestTimeoutMillis / 1000L);
            Component line = Component.text("▸ ", NamedTextColor.GOLD)
                    .append(Component.text(requesterName, NamedTextColor.AQUA, TextDecoration.BOLD))
                    .append(Component.text(" " + actionDesc + " ", NamedTextColor.WHITE))
                    .append(Component.text("(", NamedTextColor.DARK_GRAY))
                    .append(BaseMenu.colorizeItemText(locationContext))
                    .append(Component.text(" · " + timeoutSec + "秒內有效)： ", NamedTextColor.DARK_GRAY))
                    .append(acceptButton)
                    .append(Component.text("  "))
                    .append(denyButton)
                    .append(Component.text("  "))
                    .append(menuButton);

            target.sendMessage(line);
        } else if (overrideEssentialsCommands) {
            long timeoutSec = Math.max(1L, requestTimeoutMillis / 1000L);
            target.sendMessage(BaseMenu.colorizeItemText(
                    "&6▸ &b" + requesterName + " &f" + actionDesc
                            + " &8(" + locationContext + " &8· " + timeoutSec + "秒內有效)"
                            + " &7請輸入 &a/tpaccept &7接受、&c/tpdeny &7拒絕，或開啟傳送選單回應。"
            ));
        }

        if (bedrock && plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().isTpaPopupEnabled()) {
            InventoryType openType = target.getOpenInventory().getTopInventory().getType();
            if (openType == InventoryType.CRAFTING || openType == InventoryType.CREATIVE) {
                plugin.getBedrockFormManager().openTpaRequestForm(target, request);
            }
        }
    }

    public String formatLocationContext(Player requester, Player target) {
        if (requester == null || !requester.isOnline() || target == null || !target.isOnline()) {
            return "&8位置未知";
        }
        Location reqLoc = requester.getLocation();
        Location targetLoc = target.getLocation();
        if (reqLoc.getWorld() == null || targetLoc.getWorld() == null) {
            return "&8位置未知";
        }

        String worldDisplay = BaseMenu.formatWorldDisplay(plugin, reqLoc.getWorld().getName(), true);
        if (reqLoc.getWorld().getUID().equals(targetLoc.getWorld().getUID())) {
            int distance = (int) Math.round(reqLoc.distance(targetLoc));
            return "&b" + worldDisplay + " &8· 距離約 &e" + distance + " &8格";
        }
        return "&d" + worldDisplay + " &8· 不同世界";
    }

    private String formatDetailedLocation(Player requester) {
        if (requester == null || !requester.isOnline() || requester.getLocation().getWorld() == null) {
            return "&8未知";
        }
        Location loc = requester.getLocation();
        String worldDisplay = BaseMenu.formatWorldDisplay(plugin, loc.getWorld().getName(), true);
        return "&f" + worldDisplay + " &7(" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
    }

    public List<PendingTpaRequest> getPendingRequests(UUID targetUuid) {
        Deque<PendingTpaRequest> deque = pendingByTarget.get(targetUuid);
        if (deque == null) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        List<PendingTpaRequest> result;
        synchronized (deque) {
            pruneDequeLocked(deque, now);
            result = new ArrayList<>(deque);
            if (deque.isEmpty()) {
                pendingByTarget.remove(targetUuid, deque);
            }
        }
        return result;
    }

    public Optional<PendingTpaRequest> getLatestRequest(UUID targetUuid) {
        List<PendingTpaRequest> list = getPendingRequests(targetUuid);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.getFirst());
    }

    public boolean hasPendingRequests(UUID targetUuid) {
        return !getPendingRequests(targetUuid).isEmpty();
    }

    public Optional<PendingTpaRequest> pollLatest(UUID targetUuid) {
        Deque<PendingTpaRequest> deque = pendingByTarget.get(targetUuid);
        if (deque == null) {
            return Optional.empty();
        }
        long now = System.currentTimeMillis();
        synchronized (deque) {
            pruneDequeLocked(deque, now);
            PendingTpaRequest first = deque.pollFirst();
            if (deque.isEmpty()) {
                pendingByTarget.remove(targetUuid, deque);
            }
            return Optional.ofNullable(first);
        }
    }

    public Optional<PendingTpaRequest> pollByRequesterName(UUID targetUuid, String requesterName) {
        Deque<PendingTpaRequest> deque = pendingByTarget.get(targetUuid);
        if (deque == null || requesterName == null || requesterName.isBlank()) {
            return Optional.empty();
        }
        long now = System.currentTimeMillis();
        synchronized (deque) {
            pruneDequeLocked(deque, now);
            PendingTpaRequest matched = null;
            var it = deque.iterator();
            while (it.hasNext()) {
                PendingTpaRequest req = it.next();
                if (req.requesterName().equalsIgnoreCase(requesterName.trim())) {
                    matched = req;
                    it.remove();
                    break;
                }
            }
            if (deque.isEmpty()) {
                pendingByTarget.remove(targetUuid, deque);
            }
            return Optional.ofNullable(matched);
        }
    }

    public void consumeLatest(UUID targetUuid) {
        Deque<PendingTpaRequest> deque = pendingByTarget.get(targetUuid);
        if (deque == null) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (deque) {
            pruneDequeLocked(deque, now);
            if (!deque.isEmpty()) {
                deque.removeFirst();
            }
            if (deque.isEmpty()) {
                pendingByTarget.remove(targetUuid, deque);
            }
        }
    }

    public void consumeByRequesterName(UUID targetUuid, String requesterName) {
        Deque<PendingTpaRequest> deque = pendingByTarget.get(targetUuid);
        if (deque == null || requesterName == null || requesterName.isBlank()) {
            return;
        }
        synchronized (deque) {
            deque.removeIf(req -> req.requesterName().equalsIgnoreCase(requesterName));
            if (deque.isEmpty()) {
                pendingByTarget.remove(targetUuid, deque);
            }
        }
    }

    public void clearAllForTarget(UUID targetUuid) {
        pendingByTarget.remove(targetUuid);
    }

    public void clearRequestsFromRequester(UUID requesterUuid) {
        var it = pendingByTarget.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Deque<PendingTpaRequest>> entry = it.next();
            Deque<PendingTpaRequest> deque = entry.getValue();
            synchronized (deque) {
                deque.removeIf(req -> req.requesterUuid().equals(requesterUuid));
                if (deque.isEmpty()) {
                    it.remove();
                }
            }
        }
    }

    private void pruneDequeLocked(Deque<PendingTpaRequest> deque, long nowMillis) {
        deque.removeIf(req -> {
            if (req.isExpired(nowMillis)) {
                return true;
            }
            Player requester = Bukkit.getPlayer(req.requesterUuid());
            return requester == null || !requester.isOnline();
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (!featureEnabled) {
            return;
        }
        String raw = event.getMessage();
        if (raw.length() < 2 || raw.charAt(0) != '/') {
            return;
        }

        String[] parts = raw.substring(1).trim().split("\\s+");
        if (parts.length == 0) {
            return;
        }

        String label = parts[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }

        Player player = event.getPlayer();
        UUID playerUuid = player.getUniqueId();

        if (overrideEssentialsCommands) {
            TeleportService teleportService = (plugin.getServiceManager() != null)
                    ? plugin.getServiceManager().getTeleportService()
                    : null;
            if (teleportService != null && teleportService.isEnabled()) {
                switch (label) {
                    case "tpa", "etpa" -> {
                        event.setCancelled(true);
                        if (parts.length < 2) {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.tpa-usage", "&e用法：&f/tpa <玩家名稱>");
                            return;
                        }
                        if (!checkAndApplyTpaSendCooldown(player)) {
                            return;
                        }
                        handleServiceFeedback(player, teleportService.sendTpa(player, parts[1]));
                        return;
                    }
                    case "tpahere", "etpahere" -> {
                        event.setCancelled(true);
                        if (parts.length < 2) {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.tpahere-usage", "&e用法：&f/tpahere <玩家名稱>");
                            return;
                        }
                        if (!checkAndApplyTpaSendCooldown(player)) {
                            return;
                        }
                        handleServiceFeedback(player, teleportService.sendTpaHere(player, parts[1]));
                        return;
                    }
                    case "tpaccept", "etpaccept", "tpyes", "etpyes" -> {
                        event.setCancelled(true);
                        String targetRequester = (parts.length >= 2 && !"*".equals(parts[1])) ? parts[1] : null;
                        handleServiceFeedback(player, teleportService.acceptTpa(player, targetRequester));
                        return;
                    }
                    case "tpdeny", "etpdeny", "tpno", "etpno" -> {
                        event.setCancelled(true);
                        String targetRequester = (parts.length >= 2 && !"*".equals(parts[1])) ? parts[1] : null;
                        handleServiceFeedback(player, teleportService.denyTpa(player, targetRequester));
                        return;
                    }
                    case "tpacancel", "etpacancel" -> {
                        event.setCancelled(true);
                        clearRequestsFromRequester(playerUuid);
                        BaseMenu.sendConfigMessage(plugin, player, "messages.tpa-cancelled", "&e已取消你發出的待處理傳送請求。");
                        return;
                    }
                    default -> {
                    }
                }
            }
        }

        switch (label) {
            case "tpaccept", "etpaccept", "tpyes", "etpyes",
                 "tpdeny", "etpdeny", "tpno", "etpno" -> {
                if (parts.length >= 2) {
                    if ("*".equals(parts[1])) {
                        clearAllForTarget(playerUuid);
                    } else {
                        consumeByRequesterName(playerUuid, parts[1]);
                    }
                } else {
                    consumeLatest(playerUuid);
                }
            }
            case "tpacancel", "etpacancel" -> clearRequestsFromRequester(playerUuid);
            default -> {
            }
        }
    }

    private void handleServiceFeedback(Player player, java.util.concurrent.CompletableFuture<ServiceResult> future) {
        future.whenComplete((result, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || result == null) {
                return;
            }
            if (result.messageKey() != null || result.defaultMessage() != null) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        result.messageKey() != null ? result.messageKey() : "messages.internal-error",
                        result.defaultMessage() != null ? result.defaultMessage() : "&c操作失敗。",
                        text -> {
                            String out = text;
                            for (Map.Entry<String, String> e : result.placeholders().entrySet()) {
                                out = out.replace(e.getKey(), e.getValue());
                            }
                            return out;
                        }
                );
            }
        }));
    }

    private boolean checkAndApplyTpaSendCooldown(Player player) {
        var cooldownManager = plugin.getCooldownManager();
        if (cooldownManager == null) {
            return true;
        }
        long remaining = cooldownManager.getRemainingSeconds(player, "tpa-send");
        if (remaining > 0L) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.cooldown-active",
                    "&c請稍候 &e%seconds% &c秒後再使用此功能。",
                    text -> text.replace("%seconds%", String.valueOf(remaining))
            );
            return false;
        }
        cooldownManager.applyCooldown(player, "tpa-send");
        return true;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        clearAllForTarget(uuid);
        clearRequestsFromRequester(uuid);
    }

    public record PendingTpaRequest(
            UUID requesterUuid,
            String requesterName,
            UUID targetUuid,
            boolean teleportHere,
            long createdAtMillis,
            long expiresAtMillis
    ) {
        public boolean isExpired(long nowMillis) {
            return nowMillis >= expiresAtMillis;
        }

        public long getRemainingSeconds(long nowMillis) {
            long diff = expiresAtMillis - nowMillis;
            return Math.max(0L, (diff + 999L) / 1000L);
        }
    }
}