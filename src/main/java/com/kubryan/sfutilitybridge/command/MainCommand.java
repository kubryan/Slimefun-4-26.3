package com.kubryan.sfutilitybridge.command;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.discord.DiscordBridgeManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkManager;
import com.kubryan.sfutilitybridge.discord.DiscordLinkRepository;
import com.kubryan.sfutilitybridge.system.AutoRestartManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import com.kubryan.sfutilitybridge.gui.ResearchMenu;
import com.kubryan.sfutilitybridge.gui.TrashFilterMenu;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class MainCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION_USE = "sfutilitybridge.use";
    public static final String PERMISSION_ADMIN = "sfutilitybridge.admin";

    private final SFUtilityBridge plugin;

    public MainCommand(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission(PERMISSION_ADMIN)) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        sender,
                        "messages.no-permission",
                        "&c你沒有使用此指令的權限。"
                );
                return true;
            }

            if (args.length >= 2) {
                String modId = args[1].toLowerCase(Locale.ROOT);
                var registry = plugin.getModuleRegistry();
                if (registry != null && plugin.reloadSingleModule(modId)) {
                    var mod = registry.get(modId);
                    sender.sendMessage(BaseMenu.colorizeItemText(
                            "&a已單獨熱重載模組：&e" + mod.displayName() + " &7(" + mod.id() + ")"));
                } else {
                    String available = registry != null ? String.join(", ", registry.listIds()) : "";
                    sender.sendMessage(BaseMenu.colorizeItemText(
                            "&c找不到模組 &f" + modId + "&c！可用模組：&e" + available));
                }
                return true;
            }

            plugin.reloadPlugin();
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.reload-success",
                    "&a已重新載入 SFUtilityBridge 設定檔與服務模組。"
            );
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("restart")) {
            handleRestartSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("cleanup")) {
            handleCleanupSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("afk")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e此子指令僅供遊戲內玩家查詢自身掛機狀態。"));
                return true;
            }
            if (!player.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            var afk = plugin.getAfkProtectionManager();
            if (afk == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e智慧 AFK 保護模組尚未初始化。"));
                return true;
            }
            sender.sendMessage(BaseMenu.colorizeItemText(afk.formatStatusLine(player)));
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("gourmet")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e此子指令僅供遊戲內玩家開啟美食料理圖鑑。"));
                return true;
            }
            if (!player.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            var gourmet = plugin.getGourmetCodexManager();
            if (gourmet == null || !gourmet.isEnabled()) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e美食料理圖鑑目前未啟用（gameplay/gourmet-codex.yml）。"));
                return true;
            }
            gourmet.openCodex(player);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("box")) {
            var box = plugin.getCardboardBoxModule();
            if (box == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e方塊打包箱模組尚未初始化。"));
                return true;
            }
            box.handleAdminCommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("atlas")) {
            var atlas = plugin.getLivingAtlasManager();
            if (atlas == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e活體拓荒圖誌模組尚未初始化。"));
                return true;
            }
            atlas.handleAdminCommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("abp")) {
            if (sender instanceof Player p && !p.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, p, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            var abp = plugin.getAccurateBlockPlacementManager();
            if (abp == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&e精準方塊放置模組尚未初始化。"));
                return true;
            }
            abp.handleCommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("quiz")) {
            handleQuizSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("soul")) {
            String[] forwarded = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            new SoulCommand(plugin).onCommand(sender, command, label, forwarded);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("pack")) {
            if (sender instanceof Player p && !p.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, p, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            handlePackSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("rollback")) {
            if (!sender.hasPermission(PERMISSION_ADMIN)) {
                BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
                return true;
            }
            var rb = plugin.getLegacyItemRollbackService();
            if (rb == null) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c無損回退服務尚未初始化。"));
                return true;
            }
            var stats = rb.runFullOnlineSweep();
            sender.sendMessage(BaseMenu.colorizeItemText(
                    "&a[Rollback] 已完成掃描！清洗舊裝備 &e" + stats.cleanedItems()
                            + " &a件、降回原版上限附魔 &e" + stats.clampedEnchants()
                            + " &a項、清除實體／玩家殘留修飾符 &e" + stats.cleanedEntities() + " &a個。"));
            return true;
        }

        if (args.length > 0 && (args[0].equalsIgnoreCase("fish") || args[0].equalsIgnoreCase("fishing"))) {
            if (sender instanceof Player p && !p.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, p, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return true;
            }
            handleFishingSubcommand(sender, args);
            return true;
        }

        if (!(sender instanceof Player player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.player-only",
                    "&c此指令僅限遊戲內玩家執行。"
            );
            return true;
        }

        if (!player.hasPermission(PERMISSION_USE)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.no-permission",
                    "&c你沒有使用此功能的權限。"
            );
            return true;
        }

        if (plugin.getHomeTeleportAnimationManager() != null
                && plugin.getHomeTeleportAnimationManager().isAnimating(player)) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.home-teleport-in-progress",
                    "&e你目前正在進行家園傳送，請稍候。"
            );
            return true;
        }

        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "light" -> {
                    handleLightSubcommand(player, args);
                    return true;
                }
                case "invview" -> {
                    if (args.length >= 2 && plugin.getChatItemShowcaseManager() != null) {
                        plugin.getChatItemShowcaseManager().openSnapshot(player, args[1]);
                    }
                    return true;
                }
                case "shortcuts", "shortcut" -> {
                    new com.kubryan.sfutilitybridge.gui.TerminalShortcutEditorMenu(plugin, player, -1).open();
                    return true;
                }
                case "prefs", "preferences" -> {
                    if (plugin.getPlayerPreferencesManager() != null) {
                        var bedrock = plugin.getBedrockFormManager();
                        if (bedrock != null && bedrock.isAvailableFor(player)) {
                            bedrock.openPreferencesHubForm(player);
                        } else {
                            new com.kubryan.sfutilitybridge.preferences.PlayerPreferencesMenu(
                                    plugin, plugin.getPlayerPreferencesManager(), player).open();
                        }
                    }
                    return true;
                }
                case "hud" -> {
                    if (plugin.getJadeHudManager() == null || !plugin.getJadeHudManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    boolean enabled = plugin.getJadeHudManager().toggleHud(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            enabled ? "messages.hud-enabled" : "messages.hud-disabled",
                            enabled ? "&a已開啟原版資訊顯示 (HUD)。" : "&e已關閉原版資訊顯示 (HUD)。"
                    );
                    return true;
                }
                case "guard" -> {
                    if (plugin.getDurabilityGuardManager() == null || !plugin.getDurabilityGuardManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    boolean enabled = plugin.getDurabilityGuardManager().toggleGuard(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            enabled ? "messages.durability-guard-enabled" : "messages.durability-guard-disabled",
                            enabled
                                    ? "&a已開啟工具耐久防爆保護（剩餘最後 1 點耐久時將自動攔截）。"
                                    : "&e已關閉工具耐久防爆保護。"
                    );
                    return true;
                }
                case "research" -> {
                    if (!plugin.getConfig().getBoolean("research.enabled", true)) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    new ResearchMenu(plugin, player).open();
                    return true;
                }
                case "trash" -> {
                    if (plugin.getTrashFilterManager() == null || !plugin.getTrashFilterManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    new TrashFilterMenu(plugin, player).open();
                    return true;
                }
                case "homeanim", "anim" -> {
                    if (plugin.getHomeTeleportAnimationManager() == null
                            || !plugin.getHomeTeleportAnimationManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    boolean enabled = plugin.getHomeTeleportAnimationManager().toggleAnimationFor(player);
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            enabled ? "messages.home-teleport-anim-enabled" : "messages.home-teleport-anim-disabled",
                            enabled
                                    ? "&a已開啟家園無縫傳送鏡頭動畫（歸航協議）。"
                                    : "&e已關閉家園無縫傳送鏡頭動畫，改回直接傳送。"
                    );
                    return true;
                }
                case "discord" -> {
                    handleDiscordSubcommand(player, args);
                    return true;
                }
                case "wp", "waypoint", "waypoints" -> {
                    if (plugin.getWaypointManager() == null || !plugin.getWaypointManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openWaypointForm(player)) {
                        return true;
                    }
                    new com.kubryan.sfutilitybridge.gui.WaypointMenu(plugin, player).open();
                    return true;
                }
                case "tutorial", "guide", "learn" -> {
                    if (plugin.getTutorialManager() == null || !plugin.getTutorialManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e新手教學系統目前已停用。");
                        return true;
                    }
                    plugin.getTutorialManager().openTutorialHome(player);
                    return true;
                }
                case "planner", "plan" -> {
                    if (plugin.getMaterialPlannerManager() == null || !plugin.getMaterialPlannerManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e製作材料規劃器目前已停用。");
                        return true;
                    }
                    if (plugin.getBedrockFormManager() != null && plugin.getBedrockFormManager().openPlannerHomeForm(player)) {
                        return true;
                    }
                    new com.kubryan.sfutilitybridge.planner.PlannerHomeMenu(plugin, player).open();
                    return true;
                }
                case "multiblock", "mb" -> {
                    if (plugin.getMultiblockManager() == null) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e多方塊系統尚未就緒。");
                        return true;
                    }
                    new com.kubryan.sfutilitybridge.multiblock.MultiblockBlueprintMenu(plugin, player).open();
                    return true;
                }
                case "bp", "backpack", "backpacks" -> {
                    com.kubryan.sfutilitybridge.backpack.BackpackQuickService.quickOpen(plugin, player);
                    return true;
                }
                case "wpaccept" -> {
                    if (plugin.getWaypointManager() == null || !plugin.getWaypointManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    if (args.length < 2) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c用法：/sfbridge wpaccept <邀請ID>"));
                        return true;
                    }
                    plugin.getWaypointManager().acceptShareInvite(player, args[1].trim());
                    return true;
                }
                case "wpdeny" -> {
                    if (plugin.getWaypointManager() == null || !plugin.getWaypointManager().isFeatureEnabled()) {
                        BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
                        return true;
                    }
                    if (args.length < 2) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c用法：/sfbridge wpdeny <邀請ID>"));
                        return true;
                    }
                    plugin.getWaypointManager().declineShareInvite(player, args[1].trim());
                    return true;
                }
                default -> {
                }
            }
        }

        new MainMenu(plugin, player).open();
        return true;
    }

    private void handleCleanupSubcommand(CommandSender sender, String[] args) {
        var cleanup = plugin.getItemCleanupManager();
        if (cleanup == null || !cleanup.isEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e內建地面清理系統目前尚未啟用（system/cleanup.yml）。"));
            return;
        }
        String action = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "info";
        switch (action) {
            case "info", "status" -> {
                String state = cleanup.isPaused() ? "&e暫停中" : "&a倒數中";
                String time = com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanup.getRemainingSeconds());
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&7[掃地] 狀態：" + state + " &8｜ &7剩餘時間：&f" + time
                                + " &8（&7週期 " + cleanup.getIntervalSeconds() + " 秒&8）"));
                var last = cleanup.getLastResult();
                if (last != null) {
                    sender.sendMessage(BaseMenu.colorizeItemText(
                            "&7[掃地] 上次結果：清除 &e" + last.removedItems() + " &7件掉落物、&e"
                                    + last.removedArrows() + " &7支箭矢、&e" + last.removedOrbs()
                                    + " &7顆經驗球（已保護 &b" + last.protectedItems() + " &7件）"));
                }
            }
            case "now", "run" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
                    return;
                }
                var res = cleanup.executeCleanup();
                if (!(sender instanceof Player) || !cleanup.getConfig().isBroadcastCleanResultChat()) {
                    sender.sendMessage(BaseMenu.colorizeItemText(
                            com.kubryan.sfutilitybridge.cleanup.ItemCleanupManager.formatChatResultLine(res)));
                }
            }
            case "pause" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
                    return;
                }
                cleanup.setPaused(true);
                sender.sendMessage(BaseMenu.colorizeItemText("&7[掃地] &e已暫停自動清理倒數。"));
            }
            case "resume" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
                    return;
                }
                cleanup.setPaused(false);
                sender.sendMessage(BaseMenu.colorizeItemText("&7[掃地] &a已恢復自動清理倒數。"));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText(
                    "&e用法：&f/sfbridge cleanup [info|now|pause|resume]"));
        }
    }

    private void handleRestartSubcommand(CommandSender sender, String[] args) {
        AutoRestartManager manager = plugin.getAutoRestartManager();
        if (manager == null) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        String action = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "status";
        if (action.equals("status")) {
            if (sender instanceof Player p && !p.hasPermission(PERMISSION_USE)) {
                BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此功能的權限。");
                return;
            }
            String uptimeStr = AutoRestartManager.formatDuration(manager.getUptimeSeconds());
            if (!manager.isScheduled()) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        sender,
                        "messages.auto-restart-status-disabled",
                        "&7伺服器已運行 &f%uptime%&7；定時重啟目前為&e未排程／已暫停&7狀態。",
                        text -> text.replace("%uptime%", uptimeStr)
                );
                return;
            }
            String remainStr = AutoRestartManager.formatDuration(manager.getRemainingSeconds());
            BaseMenu.sendConfigMessage(
                    plugin,
                    sender,
                    "messages.auto-restart-status",
                    "&7伺服器已運行 &f%uptime% &8| &7距離下次定時重啟還有 &e%remaining%&7。",
                    text -> text
                            .replace("%uptime%", uptimeStr)
                            .replace("%remaining%", remainStr)
            );
            return;
        }

        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }

        switch (action) {
            case "delay" -> {
                int minutes = 30;
                if (args.length >= 3) {
                    try {
                        minutes = Integer.parseInt(args[2]);
                    } catch (NumberFormatException ex) {
                        BaseMenu.sendConfigMessage(plugin, sender, "messages.auto-restart-usage",
                                "&e用法：&f/sfbridge restart <status|delay [分鐘]|cancel|now [秒數]>");
                        return;
                    }
                }
                manager.delayMinutes(minutes);
            }
            case "cancel" -> manager.cancelSchedule();
            case "now" -> {
                int seconds = 10;
                if (args.length >= 3) {
                    try {
                        seconds = Integer.parseInt(args[2]);
                    } catch (NumberFormatException ex) {
                        BaseMenu.sendConfigMessage(plugin, sender, "messages.auto-restart-usage",
                                "&e用法：&f/sfbridge restart <status|delay [分鐘]|cancel|now [秒數]>");
                        return;
                    }
                }
                manager.triggerRestartInSeconds(seconds);
            }
            default -> BaseMenu.sendConfigMessage(plugin, sender, "messages.auto-restart-usage",
                    "&e用法：&f/sfbridge restart <status|delay [分鐘]|cancel|now [秒數]>");
        }
    }

    private void handleDiscordSubcommand(Player player, String[] args) {
        DiscordBridgeManager discord = plugin.getDiscordBridgeManager();
        if (discord == null || !discord.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.discord-disabled", "&eDiscord 雙向連通功能目前尚未啟用。");
            return;
        }
        DiscordLinkManager linkManager = discord.getLinkManager();
        if (linkManager == null || !linkManager.isAvailable()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.discord-link-unavailable", "&eDiscord 帳號綁定目前無法使用（請確認資料庫與帳號綁定已啟用）。");
            return;
        }

        String action = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "link" -> {
                Optional<DiscordLinkRepository.DiscordLinkRecord> existing = linkManager.getCachedByMcUuid(player.getUniqueId());
                if (existing.isPresent()) {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.discord-link-already",
                            "&e你已綁定 Discord 帳號 &b%discord%&e，如需更換請先執行 &f/sfbridge discord unlink&e。",
                            text -> text.replace("%discord%", existing.get().discordName())
                    );
                    return;
                }
                String code = linkManager.generateCodeFor(player);
                int expireSec = linkManager.getCodeExpireSeconds();
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.discord-link-code",
                        "&a已產生 Discord 綁定配對碼：&e&l%code% &7（%seconds% 秒內有效）\n&7請至 Discord 伺服器輸入斜線指令 &b/link %code% &7即可完成雙向綁定。",
                        text -> text
                                .replace("%code%", code)
                                .replace("%seconds%", String.valueOf(expireSec))
                );
            }
            case "unlink" -> linkManager.unlinkByMcUuid(player.getUniqueId()).whenComplete((outcome, err) ->
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        if (err != null || outcome == null) {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.internal-error", "&c執行功能時發生內部錯誤，請聯繫管理員。");
                            return;
                        }
                        if (outcome.success() && outcome.record() != null) {
                            BaseMenu.sendConfigMessage(
                                    plugin,
                                    player,
                                    "messages.discord-unlink-success",
                                    "&e已解除與 Discord 帳號 &b%discord% &e的綁定。",
                                    text -> text.replace("%discord%", outcome.record().discordName())
                            );
                        } else {
                            BaseMenu.sendConfigMessage(plugin, player, "messages.discord-link-status-unlinked", "&7你目前尚未綁定任何 Discord 帳號。");
                        }
                    })
            );
            default -> {
                Optional<DiscordLinkRepository.DiscordLinkRecord> existing = linkManager.getCachedByMcUuid(player.getUniqueId());
                if (existing.isPresent()) {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.discord-link-status-linked",
                            "&a目前已綁定 Discord 帳號：&b%discord% &7（輸入 &f/sfbridge discord unlink &7可解除）",
                            text -> text.replace("%discord%", existing.get().discordName())
                    );
                } else {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            player,
                            "messages.discord-link-status-unlinked",
                            "&7你目前尚未綁定任何 Discord 帳號（輸入 &f/sfbridge discord link &7產生配對碼）。"
                    );
                }
            }
        }
    }

    private void handleQuizSubcommand(CommandSender sender, String[] args) {
        var quizManager = plugin.getAmmoQuizManager();
        if (quizManager == null) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }

        String action = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "now", "start" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此功能的權限。");
                    return;
                }
                if (!quizManager.isFeatureEnabled()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&e彈藥快問快答目前未啟用（請檢查 config.yml 的 ammo-quiz.enabled）。"));
                    return;
                }
                if (!quizManager.triggerNextQuestion()) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c題庫目前為空，無法出題，請檢查 quiz.yml。"));
                    return;
                }
                sender.sendMessage(BaseMenu.colorizeItemText("&a已立即向全服廣播一題彈藥教冊快問快答！"));
            }
            case "skip", "stop" -> {
                if (!sender.hasPermission(PERMISSION_ADMIN)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此功能的權限。");
                    return;
                }
                if (!quizManager.cancelActiveRound(true)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&7目前沒有進行中的快問快答題目。"));
                }
            }
            default -> {
                String state = quizManager.isFeatureEnabled() ? "&a啟用中" : "&c已停用";
                String roundState = quizManager.hasActiveQuestion() ? "&e搶答進行中" : "&7待命中";
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&6[彈藥快問快答] &7狀態：" + state
                                + " &8| &7題庫：&f" + quizManager.getQuestionCount() + " 題"
                                + " &8| &7週期：&e每 " + quizManager.getIntervalMinutes() + " 分鐘"
                                + " &8| &7目前：" + roundState
                ));
            }
        }
    }

    private void handlePackSubcommand(CommandSender sender, String[] args) {
        var packManager = plugin.getResourcePackManager();
        if (packManager == null) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        String action = (args.length >= 2) ? args[1].toLowerCase(Locale.ROOT) : "status";
        switch (action) {
            case "send", "apply" -> {
                if (!(sender instanceof Player player)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.player-only", "&c此指令僅限遊戲內玩家執行。");
                    return;
                }
                if (!packManager.isFeatureEnabled() || !packManager.isConfigured()) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&e[附加材質包] 尚未於 config.yml 設定 resource-pack.url，請先上傳材質包並填妥網址。"
                    ));
                    return;
                }
                if (packManager.sendPack(player)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&a[附加材質包] 已重新推送 SFUtilityBridge 附加材質包（會自動與黏液科技材質包疊加）。"));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText("&7[附加材質包] 基岩版玩家由 Geyser packs 載入，無須使用 Java 端推送。"));
                }
            }
            case "remove", "off" -> {
                if (!(sender instanceof Player player)) {
                    BaseMenu.sendConfigMessage(plugin, sender, "messages.player-only", "&c此指令僅限遊戲內玩家執行。");
                    return;
                }
                if (packManager.removePack(player)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[附加材質包] 已卸載 SFUtilityBridge 附加材質包（黏液科技主材質包維持不變）。"));
                }
            }
            default -> {
                String state = (packManager.isFeatureEnabled() && packManager.isConfigured()) ? "&a已就緒" : "&e未設定 URL";
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&b[附加材質包] &7狀態：" + state
                                + " &8| &7Pack ID：&f" + packManager.getPackId()
                                + " &8| &7指令：&f/sfbridge pack send &8/ &fremove"
                ));
            }
        }
    }

    @Override
    public @NotNull List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> suggestions = new ArrayList<>(5);
            if ("hud".startsWith(prefix)) {
                suggestions.add("hud");
            }
            if ("guard".startsWith(prefix)) {
                suggestions.add("guard");
            }
            if ("research".startsWith(prefix)) {
                suggestions.add("research");
            }
            if ("trash".startsWith(prefix)) {
                suggestions.add("trash");
            }
            if ("homeanim".startsWith(prefix)) {
                suggestions.add("homeanim");
            }
            if ("discord".startsWith(prefix)) {
                suggestions.add("discord");
            }
            if ("restart".startsWith(prefix)) {
                suggestions.add("restart");
            }
            if ("cleanup".startsWith(prefix)) {
                suggestions.add("cleanup");
            }
            if ("afk".startsWith(prefix)) {
                suggestions.add("afk");
            }
            if ("gourmet".startsWith(prefix)) {
                suggestions.add("gourmet");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "box".startsWith(prefix)) {
                suggestions.add("box");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "atlas".startsWith(prefix)) {
                suggestions.add("atlas");
            }
            if ("quiz".startsWith(prefix)) {
                suggestions.add("quiz");
            }
            if ("soul".startsWith(prefix)) {
                suggestions.add("soul");
            }
            if ("pack".startsWith(prefix)) {
                suggestions.add("pack");
            }
            if ("fish".startsWith(prefix)) {
                suggestions.add("fish");
            }
            if ("shortcuts".startsWith(prefix)) {
                suggestions.add("shortcuts");
            }
            for (String extra : List.of("light", "prefs", "wp", "tutorial", "planner", "multiblock", "bp", "abp")) {
                if (extra.startsWith(prefix)) {
                    suggestions.add(extra);
                }
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "reload".startsWith(prefix)) {
                suggestions.add("reload");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "rollback".startsWith(prefix)) {
                suggestions.add("rollback");
            }
            return suggestions;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reload") && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            var registry = plugin.getModuleRegistry();
            if (registry == null) {
                return Collections.emptyList();
            }
            List<String> out = new ArrayList<>();
            for (String id : registry.listIds()) {
                if (id.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(id);
                }
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("pack")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> sub = new ArrayList<>(3);
            if ("status".startsWith(prefix)) {
                sub.add("status");
            }
            if ("send".startsWith(prefix)) {
                sub.add("send");
            }
            if ("remove".startsWith(prefix)) {
                sub.add("remove");
            }
            return sub;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("quiz")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> sub = new ArrayList<>(3);
            if ("status".startsWith(prefix)) {
                sub.add("status");
            }
            if (sender.hasPermission(PERMISSION_ADMIN)) {
                if ("now".startsWith(prefix)) {
                    sub.add("now");
                }
                if ("skip".startsWith(prefix)) {
                    sub.add("skip");
                }
            }
            return sub;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("box") && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> sub = new ArrayList<>(3);
            for (String s : List.of("info", "list", "recover")) {
                if (s.startsWith(prefix)) {
                    sub.add(s);
                }
            }
            return sub;
        }
        if (args.length >= 2 && args[0].equalsIgnoreCase("atlas") && sender.hasPermission(PERMISSION_ADMIN)) {
            var atlas = plugin.getLivingAtlasManager();
            return atlas != null ? atlas.tabCompleteAdmin(args) : Collections.emptyList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("cleanup")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> subs = sender.hasPermission(PERMISSION_ADMIN)
                    ? List.of("info", "now", "pause", "resume")
                    : List.of("info");
            List<String> out = new ArrayList<>();
            for (String s : subs) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("restart")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> sub = new ArrayList<>(4);
            if ("status".startsWith(prefix)) {
                sub.add("status");
            }
            if (sender.hasPermission(PERMISSION_ADMIN)) {
                if ("delay".startsWith(prefix)) {
                    sub.add("delay");
                }
                if ("cancel".startsWith(prefix)) {
                    sub.add("cancel");
                }
                if ("now".startsWith(prefix)) {
                    sub.add("now");
                }
            }
            return sub;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("discord")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> sub = new ArrayList<>(3);
            if ("link".startsWith(prefix)) {
                sub.add("link");
            }
            if ("unlink".startsWith(prefix)) {
                sub.add("unlink");
            }
            if ("status".startsWith(prefix)) {
                sub.add("status");
            }
            return sub;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("fish") || args[0].equalsIgnoreCase("fishing"))) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> opts = new ArrayList<>();
            if ("codex".startsWith(prefix)) opts.add("codex");
            if (sender.hasPermission(PERMISSION_ADMIN)) {
                if ("givefish".startsWith(prefix)) opts.add("givefish");
                if ("reload".startsWith(prefix)) opts.add("reload");
            }
            return opts;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("abp")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> opts = new ArrayList<>(4);
            for (String s : List.of("status", "debug", "mode", "hello")) {
                if (s.startsWith(prefix)) opts.add(s);
            }
            return opts;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("light")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> opts = new ArrayList<>(17);
            if ("toggle".startsWith(prefix)) {
                opts.add("toggle");
            }
            for (int lv = 15; lv >= 0; lv--) {
                String s = String.valueOf(lv);
                if (s.startsWith(prefix)) {
                    opts.add(s);
                }
            }
            return opts;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("abp") && args[1].equalsIgnoreCase("mode")) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> opts = new ArrayList<>(3);
            for (String s : List.of("auto", "v3", "v2")) {
                if (s.startsWith(prefix)) opts.add(s);
            }
            return opts;
        }
        return Collections.emptyList();
    }

    private void handleLightSubcommand(Player player, String[] args) {
        var mgr = plugin.getLightBlockManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            BaseMenu.sendConfigMessage(plugin, player, "messages.feature-not-enabled", "&e此功能目前已停用。");
            return;
        }
        if (args.length == 1 || args[1].equalsIgnoreCase("toggle")) {
            mgr.toggleVision(player);
            return;
        }
        var parsed = com.kubryan.sfutilitybridge.lightblock.LightBlockPolicy.parseLevel(args[1]);
        if (parsed.isPresent()) {
            mgr.updateHeldStackLevel(player, parsed.getAsInt());
            return;
        }
        player.sendMessage(BaseMenu.colorizeItemText("&e用法：&f/sfu light &7（切換周圍光源顯示）或 &f/sfu light <0-15> &7（調整主手光源預設亮度）"));
    }

    private void handleFishingSubcommand(CommandSender sender, String[] args) {
        var mgr = plugin.getFishingManager();
        if (mgr == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[釣魚] 生態釣魚系統尚未初始化。"));
            return;
        }
        if (args.length == 1 || args[1].equalsIgnoreCase("codex")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                return;
            }
            mgr.openCodex(player);
            return;
        }
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                plugin.reloadSingleModule("fishing");
                sender.sendMessage(BaseMenu.colorizeItemText("&a[釣魚] 已重新載入 gameplay/fishing.yml。"));
            }
            case "givefish" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                var sp = args.length >= 3
                        ? com.kubryan.sfutilitybridge.fishing.FishSpecies.fromId(args[2])
                        : com.kubryan.sfutilitybridge.fishing.FishSpecies.DEEP_SEA_NIGHT_LEGENDARY;
                if (sp == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c未知魚種 ID：" + args[2]));
                    return;
                }
                double size = sp.rollSizeCm(0.75, false);
                var item = mgr.getCodec().createFish(sp, size, player.getName());
                player.getInventory().addItem(item);
                mgr.getRepository().recordCatch(player.getUniqueId(), player.getName(), sp, size);
                player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚] 已發放並登錄圖鑑：" + sp.getColoredName()));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge fish [codex|givefish <id>|reload]"));
        }
    }

}