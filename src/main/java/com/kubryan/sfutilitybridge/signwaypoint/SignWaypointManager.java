package com.kubryan.sfutilitybridge.signwaypoint;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.HomeMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.gui.QuestMenu;
import com.kubryan.sfutilitybridge.gui.RtpMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardMenu;
import com.kubryan.sfutilitybridge.ranking.HonorLeaderboardService;
import com.kubryan.sfutilitybridge.service.BackService;
import com.kubryan.sfutilitybridge.service.HomeService;
import com.kubryan.sfutilitybridge.service.RtpService;
import com.kubryan.sfutilitybridge.service.ServiceManager;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.service.WarpService;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationManager;
import com.kubryan.sfutilitybridge.teleport.HomeTeleportAnimationSession;
import io.papermc.paper.event.player.PlayerOpenSignEvent;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuideMode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 快捷路牌（Sign Waypoint）核心管理器：
 * <ul>
 *     <li>監聽 {@link SignChangeEvent} 解析 {@code [/指令]}、{@code [?]} 與 {@code title:} / {@code msg:} 色碼標籤，並以 TileState PDC 獨立儲存正面與背面。</li>
 *     <li>一般右鍵觸發快捷動作（傳送類全走 {@link HomeTeleportAnimationManager} 個人傳送動畫），自動鎖定防誤開原版編輯框。</li>
 *     <li>建立者／領地建造權限者／OP 蹲下右鍵可原地還原原始語法進入編輯模式。</li>
 *     <li>{@code [?]} 範例精靈同時支援「蹲下+左鍵（強制攔截破壞，與 /bt 相容防誤拆）」與「一般右鍵」，同步更新範例並開啟 Java 互動聊天按鈕／基岩原生表單。</li>
 * </ul>
 */
public final class SignWaypointManager implements Listener, BridgeModule {

    private static final LegacyComponentSerializer AMPERSAND_SERIALIZER =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final SFUtilityBridge plugin;
    private final SignWaypointStorage storage;

    private final Map<UUID, Long> clickCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> helpBreakGuardUntil = new ConcurrentHashMap<>();
    private final Map<UUID, PendingEditSession> authorizedEdits = new ConcurrentHashMap<>();
    private final Set<UUID> pendingTeleports = ConcurrentHashMap.newKeySet();

    private boolean enabled;
    private boolean allowColorCodes;
    private boolean allowPublicUseInClaims;
    private long clickCooldownMs;
    private Set<String> allowedActionKeys = Set.of();

    private record PendingEditSession(String worldName, int x, int y, int z, Side side, long expireAtMs) {
        boolean matches(Block block, Side targetSide, long now) {
            return now <= expireAtMs
                    && block != null
                    && block.getWorld().getName().equals(worldName)
                    && block.getX() == x
                    && block.getY() == y
                    && block.getZ() == z
                    && side == targetSide;
        }
    }

    public SignWaypointManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.storage = new SignWaypointStorage(plugin);
        reload();
    }

    @Override
    public String id() {
        return "sign-waypoints";
    }

    @Override
    public String displayName() {
        return "快捷路牌（Sign Waypoint）";
    }

    @Override
    public void reload() {
        var cfg = plugin.getConfig();
        this.enabled = cfg.getBoolean("sign-waypoints.enabled", true);
        this.allowColorCodes = cfg.getBoolean("sign-waypoints.allow-color-codes", true);
        this.allowPublicUseInClaims = cfg.getBoolean("sign-waypoints.allow-public-use-in-claims", true);
        this.clickCooldownMs = Math.max(200L, cfg.getLong("sign-waypoints.click-cooldown-ms", 1500L));

        List<String> configured = cfg.getStringList("sign-waypoints.allowed-commands");
        if (configured.isEmpty()) {
            configured = SignWaypointAction.defaultAllowedKeys();
        }
        Set<String> allowed = new LinkedHashSet<>();
        for (String entry : configured) {
            if (entry != null && !entry.isBlank()) {
                SignWaypointAction act = SignWaypointAction.fromConfigKey(entry);
                if (act != null) {
                    allowed.add(act.configKey());
                }
            }
        }
        this.allowedActionKeys = Collections.unmodifiableSet(allowed);
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isAllowColorCodes() {
        return allowColorCodes;
    }

    public Set<String> getAllowedActionKeys() {
        return allowedActionKeys;
    }

    public List<SignWaypointAction> getAllowedActions() {
        List<SignWaypointAction> list = new ArrayList<>();
        for (SignWaypointAction act : SignWaypointAction.values()) {
            if (allowedActionKeys.contains(act.configKey())) {
                list.add(act);
            }
        }
        return list;
    }

    public SignWaypointStorage storage() {
        return storage;
    }

    /**
     * 供 {@code LandInteractProtectionListener} 呼叫：
     * 公開領地內若路人以「一般右鍵（未蹲下）」點擊已生效的快捷路牌，放行使用但不放行修改／破壞。
     */
    public boolean shouldBypassLandUseProtection(Block block, Player player) {
        if (!enabled || !allowPublicUseInClaims || block == null || player == null || player.isSneaking()) {
            return false;
        }
        if (!(block.getState() instanceof Sign sign)) {
            return false;
        }
        Side side = resolveTargetSide(sign, player);
        return storage.hasWaypoint(sign, side);
    }

    /**
     * 供 {@code AutoBestToolManager} 與內部破壞防誤拆呼叫：
     * 當玩家蹲下左鍵 {@code [?]} 範例告示牌時，阻止自動切斧頭與方塊破壞。
     */
    public boolean isProtectedHelpSignInteraction(Player player, Block block) {
        if (!enabled || player == null || block == null || !player.isSneaking()) {
            return false;
        }
        if (!(block.getState() instanceof Sign sign)) {
            return false;
        }
        return storage.isAnyHelpSign(sign);
    }

    // =========================================================================
    // 事件監聽：建立、觸發、原地修改與 [?] 防誤拆
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSignChange(SignChangeEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        Block block = event.getBlock();
        Side side = event.getSide();

        authorizedEdits.remove(player.getUniqueId());

        String[] rawLines = new String[4];
        for (int i = 0; i < 4; i++) {
            Component comp = event.line(i);
            rawLines[i] = (comp == null) ? "" : AMPERSAND_SERIALIZER.serialize(comp);
        }

        SignWaypointParser.ParseResult result = SignWaypointParser.parse(
                rawLines,
                allowedActionKeys,
                allowColorCodes,
                player.getUniqueId()
        );

        switch (result.kind()) {
            case HELP_MARKER -> {
                Component[] formatted = SignWaypointParser.formatHelpWaitingComponents();
                for (int i = 0; i < 4; i++) {
                    event.line(i, formatted[i]);
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (block.getState() instanceof Sign sign) {
                        storage.setHelpSign(sign, side, -1, player.getUniqueId());
                        sign.update(true, false);
                    }
                });
                player.playSound(block.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.3f);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[快捷路牌] &a已建立範例教學路牌！&f蹲下 + 左鍵 &7或 &f右鍵 &7這面告示牌，即可切換範例並開啟互動設定精靈。"
                ));
            }
            case WAYPOINT -> {
                SignWaypointParser.SignWaypointData data = result.data();
                if (data == null) {
                    return;
                }
                Component[] formatted = SignWaypointParser.formatDisplayComponents(data, allowColorCodes);
                for (int i = 0; i < 4; i++) {
                    event.line(i, formatted[i]);
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (block.getState() instanceof Sign sign) {
                        storage.writeWaypoint(sign, side, data);
                        sign.update(true, false);
                    }
                });
                player.playSound(block.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.25f);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&b[快捷路牌] &a已成功建立路牌：&f" + data.toCanonicalCommand()
                                + " &8（右鍵觸發｜蹲下+右鍵修改｜/signwp 可進階自訂標題與色碼）"
                ));
                warnIfTargetMissing(player, data);
            }
            case REJECTED -> {
                // 清除舊綁定，避免殘留失效路牌
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (block.getState() instanceof Sign sign && (storage.hasWaypoint(sign, side) || storage.isHelpSign(sign, side))) {
                        storage.clearSide(sign, side);
                        sign.update(true, false);
                    }
                });
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&c[快捷路牌] " + (result.errorMessage() != null ? result.errorMessage() : "語法格式不正確。")
                ));
            }
            case NONE -> {
                // 若原本是路牌或 [?]，玩家編輯成普通文字時順手清掉該面綁定
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (block.getState() instanceof Sign sign && (storage.hasWaypoint(sign, side) || storage.isHelpSign(sign, side))) {
                        storage.clearSide(sign, side);
                        sign.update(true, false);
                    }
                });
            }
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !(block.getState() instanceof Sign sign)) {
            return;
        }
        Action action = event.getAction();
        Player player = event.getPlayer();
        Side side = resolveTargetSide(sign, player);

        // 1. 蹲下 + 左鍵 [?] 教學路牌：強制攔截破壞（防止 /bt 切斧頭或創造模式誤敲碎），輪播範例並開啟互動精靈
        if (action == Action.LEFT_CLICK_BLOCK && player.isSneaking() && storage.isHelpSign(sign, side)) {
            event.setCancelled(true);
            helpBreakGuardUntil.put(player.getUniqueId(), System.currentTimeMillis() + 300L);
            handleHelpSignTrigger(player, block, sign, side);
            return;
        }

        if (action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        // 若正手持「裝飾調整工具」且蹲下，交由 DecorToolManager 處理塗蠟
        if (player.isSneaking() && isHoldingDecorTool(player)) {
            return;
        }

        // 2. 右鍵 [?] 教學路牌
        if (storage.isHelpSign(sign, side)) {
            if (player.isSneaking()) {
                // 蹲下右鍵直接進入原版編輯框，讓玩家自己手寫指令
                if (!canEditSign(player, block, storage.getCreator(sign, side))) {
                    event.setCancelled(true);
                    player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你沒有權限編輯這面告示牌。"));
                    return;
                }
                event.setCancelled(true);
                openRawSignEditor(player, block, sign, side, new String[]{"[?]", "", "", ""});
            } else {
                event.setCancelled(true);
                handleHelpSignTrigger(player, block, sign, side);
            }
            return;
        }

        // 3. 右鍵已生效的快捷路牌
        SignWaypointParser.SignWaypointData data = storage.readWaypoint(sign, side);
        if (data == null) {
            return;
        }

        if (player.isSneaking()) {
            event.setCancelled(true);
            if (!canEditSign(player, block, data.creatorUuid())) {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 只有建立者、領地建造權限者或管理員可修改此路牌。"));
                return;
            }
            String[] editable = SignWaypointParser.formatEditableRawLines(data);
            openRawSignEditor(player, block, sign, side, editable);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e[快捷路牌] 已還原原始語法供編輯 &8｜ &7長標題／色碼可用 /signwp title 與 /signwp msg"
            ));
            return;
        }

        // 一般右鍵：鎖定不開編輯框，直接觸發快捷功能
        event.setCancelled(true);
        if (isOnClickCooldown(player)) {
            return;
        }
        executeWaypoint(player, data);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockDamage(BlockDamageEvent event) {
        if (!enabled) {
            return;
        }
        if (isProtectedHelpSignInteraction(event.getPlayer(), event.getBlock())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockBreakEvent event) {
        if (!enabled) {
            return;
        }
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (isProtectedHelpSignInteraction(player, block)) {
            event.setCancelled(true);
            return;
        }
        Long guardUntil = helpBreakGuardUntil.get(player.getUniqueId());
        if (guardUntil != null && System.currentTimeMillis() <= guardUntil && block.getState() instanceof Sign) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onPlayerOpenSign(PlayerOpenSignEvent event) {
        if (!enabled || event.getCause() != PlayerOpenSignEvent.Cause.INTERACT) {
            return;
        }
        Sign sign = event.getSign();
        Side side = event.getSide();
        if (!storage.hasWaypoint(sign, side) && !storage.isHelpSign(sign, side)) {
            return;
        }
        PendingEditSession session = authorizedEdits.get(event.getPlayer().getUniqueId());
        if (session != null && session.matches(sign.getBlock(), side, System.currentTimeMillis())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        clickCooldowns.remove(uuid);
        helpBreakGuardUntil.remove(uuid);
        authorizedEdits.remove(uuid);
        pendingTeleports.remove(uuid);
    }

    // =========================================================================
    // [?] 範例精靈與直接寫入告示牌 API（供指令／Java 聊天按鈕／基岩表單共用）
    // =========================================================================

    private void handleHelpSignTrigger(Player player, Block block, Sign sign, Side side) {
        UUID creator = storage.getCreator(sign, side);
        if (!canEditSign(player, block, creator)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 這面路牌仍在設定中，僅建立者或領地建造者可套用範例。"));
            return;
        }
        int nextIdx = (storage.getHelpIndex(sign, side) + 1) % SignWaypointParser.HELP_EXAMPLES.size();
        Component[] preview = SignWaypointParser.formatHelpExampleComponents(nextIdx);
        SignSide signSide = sign.getSide(side);
        for (int i = 0; i < 4; i++) {
            signSide.line(i, preview[i]);
        }
        storage.setHelpSign(sign, side, nextIdx, creator != null ? creator : player.getUniqueId());
        sign.update(true, false);

        player.playSound(block.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.25f);
        openInteractiveWizard(player, block, side);
    }

    /**
     * 開啟雙端互動精靈：基岩版直接開啟 Floodgate 原生表單；Java 版發送可點擊的聊天互動面板。
     */
    public void openInteractiveWizard(Player player, Block block, Side side) {
        var bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openSignWaypointWizardForm(player, block, side)) {
            return;
        }
        sendJavaInteractiveWizard(player, block, side);
    }

    public void sendJavaInteractiveWizard(Player player, Block block, Side side) {
        String locArgs = block.getWorld().getName() + " " + block.getX() + " " + block.getY() + " " + block.getZ() + " " + side.name();

        player.sendMessage(BaseMenu.colorizeItemText("&8&m---------------------------------------------"));
        player.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 快捷路牌互動精靈 &7（點按鈕可直接寫上該面告示牌）"));

        // 第一排：需選目標的傳送類
        Component row1 = Component.text("  ").append(BaseMenu.colorizeItemText("&f傳送類："));
        if (allowedActionKeys.contains("warp")) {
            row1 = row1.append(clickableRunBtn("&b[地標 /warp]", "/signwp _pick " + locArgs + " warp",
                    "&e點擊列出公開地標，選一個直接寫上路牌")).append(Component.text(" "));
        }
        if (allowedActionKeys.contains("home")) {
            row1 = row1.append(clickableRunBtn("&a[家園 /home]", "/signwp _pick " + locArgs + " home",
                    "&e點擊直接套用 /home 或挑選指定家園")).append(Component.text(" "));
        }
        if (allowedActionKeys.contains("land")) {
            row1 = row1.append(clickableRunBtn("&2[領地 /land]", "/signwp _pick " + locArgs + " land",
                    "&e點擊列出可前往領地，選一個直接寫上路牌")).append(Component.text(" "));
        }
        if (allowedActionKeys.contains("rtp")) {
            row1 = row1.append(clickableRunBtn("&e[隨機 /rtp]", "/signwp _apply " + locArgs + " rtp",
                    "&e點擊立即將此告示牌設為 [/rtp]")).append(Component.text(" "));
        }
        if (allowedActionKeys.contains("back")) {
            row1 = row1.append(clickableRunBtn("&d[返回 /back]", "/signwp _apply " + locArgs + " back",
                    "&e點擊立即將此告示牌設為 [/back]")).append(Component.text(" "));
        }
        if (allowedActionKeys.contains("spawn")) {
            row1 = row1.append(clickableRunBtn("&6[主城 /spawn]", "/signwp _apply " + locArgs + " spawn",
                    "&e點擊立即將此告示牌設為 [/spawn]"));
        }
        player.sendMessage(row1);

        // 第二排：實用介面類
        Component row2 = Component.text("  ").append(BaseMenu.colorizeItemText("&f介面類："));
        String[][] uiButtons = {
                {"menu", "&b[主選單]"},
                {"xpbank", "&a[經驗銀行]"},
                {"quests", "&e[任務書]"},
                {"music", "&d[音樂]"},
                {"flux", "&c[通量電網]"},
                {"rank", "&6[排行榜]"},
                {"guide", "&3[黏液指南]"}
        };
        for (String[] pair : uiButtons) {
            if (allowedActionKeys.contains(pair[0])) {
                row2 = row2.append(clickableRunBtn(
                        pair[1],
                        "/signwp _apply " + locArgs + " " + pair[0],
                        "&e點擊立即將此告示牌設為 [/" + pair[0] + "]"
                )).append(Component.text(" "));
            }
        }
        player.sendMessage(row2);

        // 第三排：自訂外觀與複製語法
        Component row3 = Component.text("  ").append(BaseMenu.colorizeItemText("&f外觀自訂："))
                .append(clickableSuggestBtn("&6[設定標題 title]", "/signwp title &6&l",
                        "&7看著路牌設定自訂標題，支援 & 與 &#RRGGBB 色碼"))
                .append(Component.text(" "))
                .append(clickableSuggestBtn("&e[設定說明 msg]", "/signwp msg &7",
                        "&7看著路牌設定自訂說明，支援 & 與 &#RRGGBB 色碼"))
                .append(Component.text(" "))
                .append(clickableCopyBtn("&7[複製範例語法]", "[/warp 地標名]",
                        "&7點擊複製 [/warp 地標名] 到剪貼簿"));
        player.sendMessage(row3);
        player.sendMessage(BaseMenu.colorizeItemText("&7  提示：牌面亦可手寫 &f[/warp 名稱]&7、&ftitle:&6標題&7、&fmsg:&7說明&7（蹲下+右鍵可修改）"));
        player.sendMessage(BaseMenu.colorizeItemText("&8&m---------------------------------------------"));
    }

    /**
     * Java 聊天挑選子清單（地標／家園／領地），讓玩家一鍵點選直接寫上路牌。
     */
    public void sendJavaTargetPicker(Player player, Block block, Side side, SignWaypointAction action) {
        String locArgs = block.getWorld().getName() + " " + block.getX() + " " + block.getY() + " " + block.getZ() + " " + side.name();
        List<String> targets = collectAvailableTargets(player, action);

        player.sendMessage(BaseMenu.colorizeItemText("&b&l✦ 選擇要寫上路牌的「" + action.defaultDisplayTitle() + "」目標："));
        if (action == SignWaypointAction.HOME) {
            player.sendMessage(Component.text("  ").append(clickableRunBtn(
                    "&a&l[直接設為通用 /home（回各自預設家園）]",
                    "/signwp _apply " + locArgs + " home",
                    "&e點擊直接寫上 [/home]，每位玩家點擊都會傳回自己的家"
            )));
        }

        if (targets.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("  &7目前沒有現成目標可直接選擇，請點擊下方手動輸入名稱："));
        } else {
            Component line = Component.text("  ");
            int count = 0;
            for (String target : targets) {
                if (count >= 12) {
                    break;
                }
                line = line.append(clickableRunBtn(
                        "&f[" + target + "]",
                        "/signwp _apply " + locArgs + " " + action.configKey() + " " + target,
                        "&e點擊立即套用 [/" + action.configKey() + " " + target + "]"
                )).append(Component.text(" "));
                count++;
                if (count % 4 == 0) {
                    player.sendMessage(line);
                    line = Component.text("  ");
                }
            }
            if (count % 4 != 0) {
                player.sendMessage(line);
            }
        }

        player.sendMessage(Component.text("  ").append(clickableSuggestBtn(
                "&e[手動輸入自訂名稱]",
                "/signwp set /" + action.configKey() + " ",
                "&7看著該面告示牌輸入完整名稱（即使目標尚未建立也能先立牌）"
        )));
    }

    public List<String> collectAvailableTargets(Player player, SignWaypointAction action) {
        ServiceManager services = plugin.getServiceManager();
        if (action == SignWaypointAction.WARP && services != null && services.getWarpService() != null) {
            return services.getWarpService().getWarpEntries(player).stream()
                    .map(WarpService.WarpEntry::name)
                    .distinct()
                    .limit(20)
                    .toList();
        }
        if (action == SignWaypointAction.HOME && services != null && services.getHomeService() != null) {
            return services.getHomeService().getHomeEntries(player).stream()
                    .map(HomeService.HomeEntry::name)
                    .distinct()
                    .limit(20)
                    .toList();
        }
        if (action == SignWaypointAction.LAND && plugin.getClaimManager() != null) {
            ClaimManager cm = plugin.getClaimManager();
            Set<String> names = new LinkedHashSet<>();
            for (Claim c : cm.getPlayerClaims(player.getUniqueId())) {
                names.add(c.name());
            }
            for (Claim c : cm.getSharedClaimsFor(player)) {
                names.add(c.name());
            }
            for (Claim c : cm.getPublicClaimsFor(player)) {
                names.add(c.name());
            }
            return names.stream().limit(20).toList();
        }
        return List.of();
    }

    /**
     * 以程式直接將快捷路牌資料寫入指定告示牌的一面並即時渲染（供 /signwp、Java 互動按鈕與基岩表單呼叫）。
     */
    public boolean applyWaypointToSign(
            Player actor,
            Block block,
            Side side,
            SignWaypointParser.SignWaypointData data,
            boolean notify
    ) {
        if (actor == null || block == null || side == null || data == null) {
            return false;
        }
        if (!(block.getState() instanceof Sign sign)) {
            if (notify) {
                actor.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 目標方塊已不是告示牌。"));
            }
            return false;
        }
        UUID existingCreator = storage.getCreator(sign, side);
        if (!canEditSign(actor, block, existingCreator)) {
            if (notify) {
                actor.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你沒有權限修改這面告示牌。"));
            }
            return false;
        }

        SignWaypointParser.SignWaypointData finalData = data.creatorUuid() != null
                ? data
                : data.withCreator(existingCreator != null ? existingCreator : actor.getUniqueId());

        Component[] formatted = SignWaypointParser.formatDisplayComponents(finalData, allowColorCodes);
        SignSide signSide = sign.getSide(side);
        for (int i = 0; i < 4; i++) {
            signSide.line(i, formatted[i]);
        }
        storage.writeWaypoint(sign, side, finalData);
        sign.update(true, false);

        if (notify) {
            actor.playSound(block.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.25f);
            actor.sendMessage(BaseMenu.colorizeItemText(
                    "&b[快捷路牌] &a已套用至告示牌（" + sideLabel(side) + "）：&f" + finalData.toCanonicalCommand()
            ));
            warnIfTargetMissing(actor, finalData);
        }
        return true;
    }

    /**
     * 清除指定告示牌一面的快捷路牌綁定，還原為一般告示牌。
     */
    public boolean clearSignSide(Player actor, Block block, Side side, boolean notify) {
        if (actor == null || block == null || side == null) {
            return false;
        }
        if (!(block.getState() instanceof Sign sign)) {
            return false;
        }
        if (!canEditSign(actor, block, storage.getCreator(sign, side))) {
            if (notify) {
                actor.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 你沒有權限清除這面告示牌的設定。"));
            }
            return false;
        }
        storage.clearSide(sign, side);
        sign.update(true, false);
        if (notify) {
            actor.playSound(block.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_OFF, 0.8f, 1.0f);
            actor.sendMessage(BaseMenu.colorizeItemText(
                    "&e[快捷路牌] &a已清除該面（" + sideLabel(side) + "）的快捷路牌綁定，恢復為一般告示牌。"
            ));
        }
        return true;
    }

    // =========================================================================
    // 動作分派（全傳送類接 HomeTeleportAnimationManager，介面類接原版/基岩雙端）
    // =========================================================================

    private void executeWaypoint(Player player, SignWaypointParser.SignWaypointData data) {
        SignWaypointAction action = data.action();
        if (!allowedActionKeys.contains(action.configKey())) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 此指令（/" + action.configKey() + "）目前已被管理員停用。"));
            return;
        }

        HomeTeleportAnimationManager animManager = plugin.getHomeTeleportAnimationManager();
        if (action.isTeleport() && animManager != null && animManager.isAnimating(player)) {
            player.sendMessage(BaseMenu.colorizeItemText("&e你目前正在進行傳送，請稍候。"));
            return;
        }

        ServiceManager services = plugin.getServiceManager();
        switch (action) {
            case WARP -> {
                WarpService warpService = (services != null) ? services.getWarpService() : null;
                if (warpService == null || !warpService.isEnabled()) {
                    BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
                    return;
                }
                runTeleportAction(player, "warp-teleport", () -> warpService.teleportWarp(player, data.argument()));
            }
            case HOME -> {
                HomeService homeService = (services != null) ? services.getHomeService() : null;
                if (homeService == null || !homeService.isEnabled()) {
                    BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
                    return;
                }
                String homeName = data.argument();
                if (homeName.isEmpty()) {
                    List<HomeService.HomeEntry> homes = homeService.getHomeEntries(player);
                    if (homes.isEmpty()) {
                        player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 你尚未設定任何家園，請先開啟家園選單設定。"));
                        openHomeMenuForPlayer(player);
                        return;
                    }
                    if (homes.size() == 1) {
                        homeName = homes.get(0).name();
                    } else {
                        // 優先找名為 home 的預設家園，否則開啟家園選單讓玩家自選
                        String defaultHome = homes.stream()
                                .map(HomeService.HomeEntry::name)
                                .filter(n -> n.equalsIgnoreCase("home"))
                                .findFirst()
                                .orElse(null);
                        if (defaultHome == null) {
                            openHomeMenuForPlayer(player);
                            return;
                        }
                        homeName = defaultHome;
                    }
                }
                final String targetHome = homeName;
                runTeleportAction(player, "home-teleport", () -> homeService.teleportHome(player, targetHome));
            }
            case BACK -> {
                BackService backService = (services != null) ? services.getBackService() : null;
                if (backService == null || !backService.isEnabled()) {
                    BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
                    return;
                }
                runTeleportAction(player, "back", () -> backService.teleportBack(player));
            }
            case RTP -> {
                RtpService rtpService = (services != null) ? services.getRtpService() : null;
                if (rtpService == null || !rtpService.isEnabled()) {
                    BaseMenu.sendResult(plugin, player, ServiceResult.notEnabled());
                    return;
                }
                boolean canTeleport = rtpService.getRemainingFreeUses(player) > 0
                        || rtpService.getStoredUses(player) > 0
                        || rtpService.getDiamondCost() <= 0
                        || rtpService.countAvailableDiamonds(player) >= rtpService.getDiamondCost();
                if (!canTeleport) {
                    var bfm = plugin.getBedrockFormManager();
                    if (bfm == null || !bfm.isAvailableFor(player) || !bfm.openRtpForm(player)) {
                        new RtpMenu(plugin, player).open();
                    }
                    return;
                }
                runTeleportAction(player, "rtp", () -> rtpService.randomTeleport(player));
            }
            case LAND -> {
                ClaimManager cm = plugin.getClaimManager();
                if (cm == null || !cm.settings().isEnabled()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 領地系統目前尚未啟用。"));
                    return;
                }
                Claim claim = cm.findClaimByNameForPlayer(player, data.argument());
                if (claim == null) {
                    player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                    player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 找不到名為 &f" + data.argument() + " &c的領地（或尚未對你開放）。"));
                    return;
                }
                BaseMenu.sendResult(plugin, player, cm.teleportPlayerToClaim(player, claim));
            }
            case SPAWN -> {
                Location spawnLoc = (animManager != null)
                        ? animManager.resolveServerSpawnLocation(player)
                        : player.getWorld().getSpawnLocation();
                if (spawnLoc == null || spawnLoc.getWorld() == null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 目前無法取得主城重生點位置。"));
                    return;
                }
                String worldLabel = BaseMenu.formatWorldDisplay(plugin, spawnLoc.getWorld().getName(), true)
                        .replaceAll("&[0-9a-fk-orA-FK-OR]", "");
                if (animManager != null
                        && animManager.isAnimationEnabledFor(player)
                        && animManager.isSourceEnabled(HomeTeleportAnimationSession.TeleportKind.SPAWN)) {
                    runTeleportAction(player, "home-teleport", () -> animManager.startTeleport(
                            player,
                            HomeTeleportAnimationSession.TeleportKind.SPAWN,
                            worldLabel,
                            spawnLoc,
                            null
                    ));
                } else {
                    if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
                        plugin.getSoulProjectionManager().forceReturnBeforeTeleport(player);
                    }
                    player.setFallDistance(0.0f);
                    player.teleport(spawnLoc);
                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f);
                    player.sendMessage(BaseMenu.colorizeItemText("&a[快捷路牌] 已傳送至主城重生點（&f" + worldLabel + "&a）。"));
                }
            }
            case MENU -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                var bfm = plugin.getBedrockFormManager();
                if (bfm == null || !bfm.isAvailableFor(player) || !bfm.openMainForm(player)) {
                    new MainMenu(plugin, player).open();
                }
            }
            case XPBANK -> {
                if (plugin.getXpBankManager() == null || !plugin.getXpBankManager().isFeatureEnabled()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 隨身經驗銀行目前已停用。"));
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                var bfm = plugin.getBedrockFormManager();
                if (bfm == null || !bfm.isAvailableFor(player) || !bfm.openXpBankForm(player, null)) {
                    new MainMenu(plugin, player, MainMenu.Category.SURVIVAL).open();
                }
            }
            case QUESTS -> {
                if (plugin.getQuestManager() == null || !plugin.getQuestManager().isFeatureEnabled()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 開荒任務系統目前已停用。"));
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                new QuestMenu(plugin, player).open();
            }
            case MUSIC -> {
                var music = plugin.getMusicModule();
                if (music == null || !music.isEnabled()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 音樂系統目前尚未啟用。"));
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                music.openMenu(player);
            }
            case FLUX -> {
                var flux = plugin.getFluxEnergyManager();
                if (flux == null || !flux.isFeatureEnabled()) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] 通量無線電力網路目前尚未啟用。"));
                    return;
                }
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                flux.openRemoteOverview(player);
            }
            case RANK -> {
                player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
                var bfm = plugin.getBedrockFormManager();
                if (bfm == null || !bfm.isAvailableFor(player)
                        || !bfm.openHonorLeaderboardForm(player, HonorLeaderboardService.RankCategory.MCMMO_POWER)) {
                    new HonorLeaderboardMenu(plugin, player).open();
                }
            }
            case GUIDE -> {
                if (!Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
                    player.sendMessage(BaseMenu.colorizeItemText("&e[快捷路牌] Slimefun 尚未載入。"));
                    return;
                }
                player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.0f);
                if (InputValidator.isBedrockPlayer(player)) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> {
                        if (player.isOnline()) {
                            SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                        }
                    }, 2L);
                } else {
                    SlimefunGuide.openGuide(player, SlimefunGuideMode.SURVIVAL_MODE);
                }
            }
        }
    }

    private void openHomeMenuForPlayer(Player player) {
        var bfm = plugin.getBedrockFormManager();
        if (bfm == null || !bfm.isAvailableFor(player) || !bfm.openHomeForm(player)) {
            new HomeMenu(plugin, player).open();
        }
    }

    private void runTeleportAction(
            Player player,
            String cooldownKey,
            Supplier<CompletableFuture<ServiceResult>> actionSupplier
    ) {
        long remaining = plugin.getCooldownManager().getRemainingSeconds(player, cooldownKey);
        if (remaining > 0L) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.on-cooldown",
                    "&e此功能冷卻中，請於 &f%seconds% &e秒後再試。",
                    text -> text.replace("%seconds%", String.valueOf(remaining))
            );
            return;
        }
        UUID uuid = player.getUniqueId();
        if (!pendingTeleports.add(uuid)) {
            return;
        }
        CompletableFuture<ServiceResult> future;
        try {
            future = actionSupplier.get();
        } catch (Throwable ex) {
            pendingTeleports.remove(uuid);
            plugin.getLogger().warning("執行快捷路牌傳送動作失敗: " + ex.getMessage());
            return;
        }
        future.whenComplete((result, throwable) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    pendingTeleports.remove(uuid);
                    if (!player.isOnline()) {
                        return;
                    }
                    if (throwable != null) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c[快捷路牌] 執行傳送時發生錯誤，請稍後再試。"));
                        return;
                    }
                    if (result != null) {
                        if (result.status() == ServiceResult.Status.SUCCESS) {
                            plugin.getCooldownManager().applyCooldown(player, cooldownKey);
                            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.25f);
                        } else {
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
                        }
                        BaseMenu.sendResult(plugin, player, result);
                    }
                })
        );
    }

    // =========================================================================
    // 權限、冷卻、編輯還原與工具輔助
    // =========================================================================

    public boolean canEditSign(Player player, Block block, @Nullable UUID creatorUuid) {
        if (player == null || block == null) {
            return false;
        }
        if (player.isOp() || player.hasPermission("sfutilitybridge.admin")) {
            return true;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null) {
                return cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)
                        || cm.flagResolver().isAllowed(player, claim, LandFlag.PLACE);
            }
        }
        return creatorUuid == null || creatorUuid.equals(player.getUniqueId());
    }

    private void openRawSignEditor(Player player, Block block, Sign sign, Side side, String[] rawLines) {
        SignSide signSide = sign.getSide(side);
        for (int i = 0; i < 4; i++) {
            String text = (rawLines != null && i < rawLines.length && rawLines[i] != null) ? rawLines[i] : "";
            signSide.line(i, Component.text(text));
        }
        sign.update(true, false);

        authorizedEdits.put(player.getUniqueId(), new PendingEditSession(
                block.getWorld().getName(),
                block.getX(),
                block.getY(),
                block.getZ(),
                side,
                System.currentTimeMillis() + 5000L
        ));

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && block.getState() instanceof Sign freshSign) {
                player.openSign(freshSign, side);
            }
        });
    }

    private void warnIfTargetMissing(Player player, SignWaypointParser.SignWaypointData data) {
        if (data.action() == SignWaypointAction.WARP) {
            WarpService ws = plugin.getServiceManager() != null ? plugin.getServiceManager().getWarpService() : null;
            if (ws != null && ws.isEnabled()) {
                boolean exists = ws.getWarpEntries(player).stream()
                        .anyMatch(e -> e.name().equalsIgnoreCase(data.argument()));
                if (!exists) {
                    player.sendMessage(BaseMenu.colorizeItemText(
                            "&e[提醒] 目前尚未找到公開地標「&f" + data.argument() + "&e」，之後建立同名地標即可直接生效。"
                    ));
                }
            }
        } else if (data.action() == SignWaypointAction.LAND) {
            ClaimManager cm = plugin.getClaimManager();
            if (cm != null && cm.settings().isEnabled()
                    && cm.findClaimByNameForPlayer(player, data.argument()) == null) {
                player.sendMessage(BaseMenu.colorizeItemText(
                        "&e[提醒] 目前尚未找到可前往的領地「&f" + data.argument() + "&e」，待領地建立或開放傳送權限後即可生效。"
                ));
            }
        }
    }

    private boolean isOnClickCooldown(Player player) {
        long now = System.currentTimeMillis();
        Long last = clickCooldowns.get(player.getUniqueId());
        if (last != null && now - last < clickCooldownMs) {
            return true;
        }
        clickCooldowns.put(player.getUniqueId(), now);
        return false;
    }

    private boolean isHoldingDecorTool(Player player) {
        var decor = plugin.getDecorToolManager();
        if (decor == null) {
            return false;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        return decor.isDecorTool(held);
    }

    public static Side resolveTargetSide(Sign sign, Player player) {
        return sign.getInteractableSideFor(player);
    }

    public static String sideLabel(Side side) {
        return side == Side.BACK ? "背面" : "正面";
    }

    private static Component clickableRunBtn(String label, String command, String hover) {
        return BaseMenu.colorizeItemText(label)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(BaseMenu.colorizeItemText(hover)));
    }

    private static Component clickableSuggestBtn(String label, String suggestion, String hover) {
        return BaseMenu.colorizeItemText(label)
                .clickEvent(ClickEvent.suggestCommand(suggestion))
                .hoverEvent(HoverEvent.showText(BaseMenu.colorizeItemText(hover)));
    }

    private static Component clickableCopyBtn(String label, String textToCopy, String hover) {
        return BaseMenu.colorizeItemText(label)
                .clickEvent(ClickEvent.copyToClipboard(textToCopy))
                .hoverEvent(HoverEvent.showText(BaseMenu.colorizeItemText(hover)));
    }
}
