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
            handlePackSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("affix")) {
            handleAffixAdminSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("elite")) {
            handleEliteAdminSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("apotheosis")) {
            handleApotheosisAdminSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && (args[0].equalsIgnoreCase("fish") || args[0].equalsIgnoreCase("fishing"))) {
            handleFishingSubcommand(sender, args);
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("acc")) {
            String[] forwarded = (args.length > 1) ? java.util.Arrays.copyOfRange(args, 1, args.length) : new String[0];
            new com.kubryan.sfutilitybridge.accessory.AccessoryCommand(plugin).onCommand(sender, command, label, forwarded);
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
                case "invview" -> {
                    if (args.length >= 2 && plugin.getChatItemShowcaseManager() != null) {
                        plugin.getChatItemShowcaseManager().openSnapshot(player, args[1]);
                    }
                    return true;
                }
                case "stats", "stat", "attr" -> {
                    if (args.length >= 2 && "chat".equalsIgnoreCase(args[1])) {
                        com.kubryan.sfutilitybridge.gui.StatsOverviewMenu.sendChatSummary(plugin, player);
                    } else {
                        new com.kubryan.sfutilitybridge.gui.StatsOverviewMenu(plugin, player).open();
                    }
                    return true;
                }
                case "tier", "tiers", "worldtier" -> {
                    handleWorldTierSubcommand(player, args);
                    return true;
                }
                case "enchants", "enchant", "enchantcodex" -> {
                    new com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu(plugin, player).open();
                    return true;
                }
                case "elites", "elitecodex", "mobaffix" -> {
                    new com.kubryan.sfutilitybridge.elite.EliteAffixCodexMenu(plugin, player).open();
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
            if ("acc".startsWith(prefix)) {
                suggestions.add("acc");
            }
            if ("stats".startsWith(prefix)) {
                suggestions.add("stats");
            }
            if ("tier".startsWith(prefix)) {
                suggestions.add("tier");
            }
            if ("enchants".startsWith(prefix)) {
                suggestions.add("enchants");
            }
            if ("elites".startsWith(prefix)) {
                suggestions.add("elites");
            }
            if ("shortcuts".startsWith(prefix)) {
                suggestions.add("shortcuts");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "reload".startsWith(prefix)) {
                suggestions.add("reload");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "affix".startsWith(prefix)) {
                suggestions.add("affix");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "elite".startsWith(prefix)) {
                suggestions.add("elite");
            }
            if (sender.hasPermission(PERMISSION_ADMIN) && "apotheosis".startsWith(prefix)) {
                suggestions.add("apotheosis");
            }
            return suggestions;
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
        if (args.length == 2 && args[0].equalsIgnoreCase("affix") && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("givegem", "roll", "clear", "info", "reload").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("elite") && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("spawn", "tier", "reload").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }
        if (args.length == 5 && args[0].equalsIgnoreCase("elite") && args[1].equalsIgnoreCase("spawn")
                && sender.hasPermission(PERMISSION_ADMIN)) {
            String raw = args[4];
            int comma = raw.lastIndexOf(',');
            String before = comma >= 0 ? raw.substring(0, comma + 1) : "";
            String prefix = (comma >= 0 ? raw.substring(comma + 1) : raw).toLowerCase(Locale.ROOT);
            return java.util.Arrays.stream(com.kubryan.sfutilitybridge.elite.EliteAffix.values())
                    .map(com.kubryan.sfutilitybridge.elite.EliteAffix::getId)
                    .filter(id -> id.startsWith(prefix))
                    .map(id -> before + id)
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("apotheosis") && sender.hasPermission(PERMISSION_ADMIN)) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("givedust", "stats", "reload").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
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
        return Collections.emptyList();
    }

    private void handleAffixAdminSubcommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        var mgr = plugin.getAffixManager();
        if (mgr == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] 詞綴系統尚未初始化。"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge affix <givegem|roll|clear|info|reload>"));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                plugin.reloadSingleModule("affix");
                sender.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 已重新載入 gameplay/affix.yml。"));
            }
            case "givegem" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                var type = args.length >= 3
                        ? com.kubryan.sfutilitybridge.affix.GemType.fromId(args[2])
                        : com.kubryan.sfutilitybridge.affix.GemType.RUBY;
                var purity = args.length >= 4
                        ? com.kubryan.sfutilitybridge.affix.GemPurity.fromId(args[3])
                        : com.kubryan.sfutilitybridge.affix.GemPurity.NORMAL;
                int amount = 1;
                if (args.length >= 5) {
                    try {
                        amount = Math.clamp(Integer.parseInt(args[4]), 1, 64);
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (type == null || purity == null) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c無效的寶石種類或純度（ruby/sapphire/topaz/amethyst_gem；cracked/flawed/normal/flawless/perfect）。"));
                    return;
                }
                player.getInventory().addItem(mgr.getGemCodec().createGem(type, purity, amount));
                player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 已發放 " + purity.getDisplayName() + type.getDisplayName() + " x" + amount));
            }
            case "roll" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                var hand = player.getInventory().getItemInMainHand();
                var cat = com.kubryan.sfutilitybridge.affix.EquipCategory.classify(hand, mgr.getConfig().getSlimefunWhitelist());
                if (cat == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c手持物品不支援詞綴。"));
                    return;
                }
                var rarity = args.length >= 3
                        ? com.kubryan.sfutilitybridge.affix.AffixRarity.fromId(args[2])
                        : com.kubryan.sfutilitybridge.affix.AffixRarity.EPIC;
                if (rarity == null) {
                    rarity = com.kubryan.sfutilitybridge.affix.AffixRarity.EPIC;
                }
                var data = com.kubryan.sfutilitybridge.affix.AffixItemCodec.rollWithRarity(
                        new java.util.Random(), rarity, cat, hand.getType(), mgr.getConfig()
                );
                mgr.getCodec().write(hand, data);
                mgr.getAttributeManager().syncAttributes(hand);
                player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 已為手持裝備套用 " + rarity.getColoredName() + " &a詞綴。"));
            }
            case "clear" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                var hand = player.getInventory().getItemInMainHand();
                mgr.getCodec().write(hand, null);
                mgr.getAttributeManager().syncAttributes(hand);
                player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 已清除手持裝備的詞綴與寶石。"));
            }
            case "info" -> sender.sendMessage(BaseMenu.colorizeItemText(
                    "&d[詞綴] 啟用=" + mgr.getConfig().isEnabled()
                            + " | 全域倍率=" + mgr.getConfig().getGlobalMultiplier()
                            + " | SF白名單=" + mgr.getConfig().getSlimefunWhitelist().size() + " 項"
            ));
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge affix <givegem|roll|clear|info|reload>"));
        }
    }

    private void handleEliteAdminSubcommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        var mgr = plugin.getEliteManager();
        if (mgr == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[菁英] 菁英怪系統尚未初始化。"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge elite <spawn|tier|reload>"));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                plugin.reloadSingleModule("elite");
                sender.sendMessage(BaseMenu.colorizeItemText("&a[菁英] 已重新載入 gameplay/elite.yml。"));
            }
            case "tier" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                int tier = mgr.resolveWorldTier(player.getWorld());
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&6[菁英] 世界 &f" + player.getWorld().getName() + " &6難度階級：&eTier +" + tier
                ));
            }
            case "spawn" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                org.bukkit.entity.EntityType type = org.bukkit.entity.EntityType.ZOMBIE;
                if (args.length >= 3) {
                    try {
                        type = org.bukkit.entity.EntityType.valueOf(args[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c未知生物類型：" + args[2]));
                        return;
                    }
                }
                int stars = 2;
                if (args.length >= 4) {
                    try {
                        stars = Math.clamp(Integer.parseInt(args[3]), 1, 4);
                    } catch (NumberFormatException ignored) {
                    }
                }
                java.util.Set<com.kubryan.sfutilitybridge.elite.EliteAffix> explicit = null;
                if (args.length >= 5) {
                    explicit = java.util.EnumSet.noneOf(com.kubryan.sfutilitybridge.elite.EliteAffix.class);
                    for (String token : args[4].split(",")) {
                        var parsed = com.kubryan.sfutilitybridge.elite.EliteAffix.fromId(token);
                        if (parsed != null) {
                            explicit.add(parsed);
                        }
                    }
                    if (explicit.isEmpty()) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c找不到有效的詞條 ID：" + args[4]));
                        return;
                    }
                }
                var spawned = mgr.spawnEliteAt(player.getLocation(), type, stars, explicit);
                if (spawned == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c生成失敗（該生物非 LivingEntity）。"));
                } else {
                    String extra = (explicit != null) ? "（指定詞條：" + args[4] + "）" : "";
                    player.sendMessage(BaseMenu.colorizeItemText("&a[菁英] 已生成 ★" + stars + " " + type.name() + extra + "！"));
                }
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge elite <spawn|tier|reload>"));
        }
    }

    private void handleApotheosisAdminSubcommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            BaseMenu.sendConfigMessage(plugin, sender, "messages.no-permission", "&c你沒有使用此指令的權限。");
            return;
        }
        var mgr = plugin.getApotheosisManager();
        if (mgr == null) {
            sender.sendMessage(BaseMenu.colorizeItemText("&c[Apotheosis] 擴充包尚未初始化。"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge apotheosis <givedust|stats|reload>"));
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                plugin.reloadSingleModule("apotheosis");
                sender.sendMessage(BaseMenu.colorizeItemText("&a[Apotheosis] 已重新載入 gameplay/apotheosis-expansion.yml。"));
            }
            case "givedust" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(BaseMenu.colorizeItemText("&c此指令僅限玩家執行。"));
                    return;
                }
                int amount = 8;
                if (args.length >= 3) {
                    try {
                        amount = Math.clamp(Integer.parseInt(args[2]), 1, 64);
                    } catch (NumberFormatException ignored) {
                    }
                }
                player.getInventory().addItem(mgr.getGemDustCodec().createDust(amount));
                player.sendMessage(BaseMenu.colorizeItemText("&a[Apotheosis] 已發放詞綴寶石粉 x" + amount + "。"));
            }
            case "stats" -> {
                var cfg = mgr.getConfig();
                sender.sendMessage(BaseMenu.colorizeItemText(
                        "&d[Apotheosis] 總開關=" + cfg.isEnabled()
                                + " | 刷怪籠=" + cfg.isSpawnerModdingEnabled()
                                + " | 寶石粉=" + cfg.isGemCrushingEnabled()
                                + " | 附魔台=" + cfg.isEnchantingStatsEnabled()
                                + " | 個人箱=" + cfg.isInstancedLootEnabled()
                                + " | 流氓籠=" + cfg.isRogueSpawnersEnabled()
                ));
            }
            default -> sender.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge apotheosis <givedust|stats|reload>"));
        }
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

    private void handleWorldTierSubcommand(Player player, String[] args) {
        var eliteMgr = plugin.getEliteManager();
        if (eliteMgr == null) {
            player.sendMessage(BaseMenu.colorizeItemText("&c[世界階級] 菁英怪與世界階級系統目前未啟用。"));
            return;
        }
        var tierMgr = eliteMgr.getPersonalTierManager();
        if (args.length < 2 || "menu".equalsIgnoreCase(args[1])) {
            new com.kubryan.sfutilitybridge.gui.WorldTierMenu(plugin, player).open();
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "set" -> {
                if (args.length < 3) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge tier set <0-4>"));
                    return;
                }
                try {
                    int lvl = Integer.parseInt(args[2]);
                    String err = tierMgr.selectTier(player, lvl);
                    if (err != null) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c[世界階級] " + err));
                    }
                } catch (NumberFormatException ex) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c請輸入 0～4 的數字。"));
                }
            }
            case "unlock" -> {
                if (!player.hasPermission(PERMISSION_ADMIN)) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c你沒有權限執行此指令。"));
                    return;
                }
                if (args.length < 4) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge tier unlock <玩家> <0-4>"));
                    return;
                }
                Player target = org.bukkit.Bukkit.getPlayerExact(args[2]);
                if (target == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c找不到在線玩家：" + args[2]));
                    return;
                }
                try {
                    int lvl = Math.clamp(Integer.parseInt(args[3]), 0, 4);
                    tierMgr.adminUnlockUpTo(target.getUniqueId(), lvl);
                    player.sendMessage(BaseMenu.colorizeItemText("&a[世界階級] 已為 " + target.getName() + " 解鎖至 T" + lvl + "。"));
                    target.sendMessage(BaseMenu.colorizeItemText("&6[世界階級] &a管理員已為你解鎖至 T" + lvl + "（輸入 /sfbridge tier 切換）。"));
                } catch (NumberFormatException ex) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c請輸入 0～4 的數字。"));
                }
            }
            default -> player.sendMessage(BaseMenu.colorizeItemText("&e用法：/sfbridge tier [menu|set <0-4>|unlock <玩家> <0-4>]"));
        }
    }
}