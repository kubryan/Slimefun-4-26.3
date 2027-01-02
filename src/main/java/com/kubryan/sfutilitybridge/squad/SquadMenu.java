package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadInvite;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager.Waypoint;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Java 版小隊／共居群組箱子 GUI（全面單擊友善，嚴禁將右鍵或 Shift 作為唯一操作）。
 * <ul>
 *     <li>主頁（HOME）：隊伍摘要、成員、資源聯動、邀請、隊頻切換、退出／解散。</li>
 *     <li>成員頁（MEMBERS）：顯示每位成員頭顱、職位、在線狀態與維度，單擊進入操作子頁。</li>
 *     <li>資源聯動頁（LINKS）：列出自己擁有的領地、路徑點、傳送門頻率，單擊切換小隊授權。</li>
 *     <li>單擊成員操作頁（MEMBER_ACTION）與獨立確認頁（CONFIRM）。</li>
 * </ul>
 */
public final class SquadMenu extends BaseMenu {

    public enum Tab {
        HOME, MEMBERS, LINKS, MEMBER_ACTION, CONFIRM
    }

    public enum ConfirmAction {
        LEAVE("退出小隊", "退出後，你個人綁定到此小隊的領地／路徑點／傳送門授權將立即解除。"),
        DISBAND("解散小隊", "解散後，所有成員關聯與跨模組授權將立即清空，無法復原！"),
        KICK("踢出成員", "踢出後，該成員與其個人綁定資源的授權將立即解除。"),
        TRANSFER("轉讓隊長", "轉讓後，對方成為新隊長，你將轉為幹部。");

        private final String label;
        private final String warning;

        ConfirmAction(String label, String warning) {
            this.label = label;
            this.warning = warning;
        }

        public String label() {
            return label;
        }

        public String warning() {
            return warning;
        }
    }

    private final Tab tab;
    @Nullable
    private final ConfirmAction confirmAction;
    @Nullable
    private final UUID targetUuid;
    @Nullable
    private final String targetName;
    private int page = 0;

    private final Map<Integer, Runnable> clickHandlers = new HashMap<>();

    public SquadMenu(SFUtilityBridge plugin, Player viewer, Tab tab) {
        this(plugin, viewer, tab, null, null, null, 0);
    }

    public SquadMenu(
            SFUtilityBridge plugin,
            Player viewer,
            ConfirmAction confirmAction,
            @Nullable UUID targetUuid,
            @Nullable String targetName
    ) {
        this(plugin, viewer, Tab.CONFIRM, confirmAction, targetUuid, targetName, 0);
    }

    private SquadMenu(
            SFUtilityBridge plugin,
            Player viewer,
            Tab tab,
            @Nullable ConfirmAction confirmAction,
            @Nullable UUID targetUuid,
            @Nullable String targetName,
            int page
    ) {
        super(plugin, viewer, "squad-menu", resolveTitle(tab, confirmAction), 54);
        this.tab = tab;
        this.confirmAction = confirmAction;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.page = Math.max(0, page);
    }

    private static String resolveTitle(Tab tab, @Nullable ConfirmAction confirmAction) {
        return switch (tab) {
            case HOME -> "&8&lSFU 終端 &7| &b&l統一小隊";
            case MEMBERS -> "&8&lSFU 終端 &7| &b&l小隊成員管理";
            case LINKS -> "&8&lSFU 終端 &7| &b&l跨模組授權";
            case MEMBER_ACTION -> "&8&lSFU 終端 &7| &b&l成員操作";
            case CONFIRM -> "&8&lSFU 終端 &7| &c&l確認 &7· &f&l" + (confirmAction != null ? confirmAction.label() : "操作");
        };
    }

    @Override
    protected void setupItems() {
        clickHandlers.clear();
        fillBackground();

        SquadModule module = plugin.getSquadModule();
        if (module == null || !module.getManager().isEnabled()) {
            placeButton(22, Material.BARRIER, "&e小隊系統尚未啟用",
                    List.of("&7請確認 gameplay/squad.yml 與資料庫狀態。"), false, () -> viewer.closeInventory());
            placeBackToMain(49);
            return;
        }

        switch (tab) {
            case HOME -> renderHome(module);
            case MEMBERS -> renderMembers(module);
            case LINKS -> renderLinks(module);
            case MEMBER_ACTION -> renderMemberAction(module);
            case CONFIRM -> renderConfirm(module);
        }
    }

    private void renderHome(SquadModule module) {
        SquadManager manager = module.getManager();
        Optional<Squad> squadOpt = manager.getPlayerSquad(viewer.getUniqueId());

        if (squadOpt.isEmpty()) {
            placeButton(20, Material.EMERALD_BLOCK, "&a&l+ 建立新小隊",
                    List.of(
                            "&7成為隊長並開始建立你的共居群組",
                            "&7（加入小隊不會自動開放領地或傳送門）",
                            "",
                            "&e▸ 單擊輸入小隊名稱"
                    ), true, () -> {
                        viewer.closeInventory();
                        plugin.getChatInputManager().requestInput(
                                viewer,
                                "messages.squad-input-create",
                                "&b請輸入要建立的小隊名稱（輸入 &fcancel &b取消）：",
                                text -> {
                                    ServiceResult res = manager.createSquad(viewer.getUniqueId(), text);
                                    SquadCommand.sendResult(viewer, res);
                                    playResultSound(viewer, res.status());
                                    new SquadMenu(plugin, viewer, Tab.HOME).open();
                                },
                                () -> new SquadMenu(plugin, viewer, Tab.HOME).open()
                        );
                    });

            List<SquadInvite> invites = manager.getPendingInvitesFor(viewer.getUniqueId());
            if (invites.isEmpty()) {
                placeButton(24, Material.PAPER, "&7待處理邀請 &8(0)",
                        List.of("&7目前沒有收到任何小隊邀請。", "&7收到後可於此單擊接受或拒絕。"), false, null);
            } else {
                SquadInvite inv = invites.get(0);
                Squad invSquad = manager.getSquad(inv.squadId()).orElse(null);
                String sqName = (invSquad != null) ? invSquad.colorCode() + invSquad.name() : "未知小隊";
                String inviterName = module.resolvePlayerName(inv.inviterUuid());
                placeButton(23, Material.LIME_CONCRETE, "&a&l接受邀請：" + sqName,
                        List.of("&7邀請人：&f" + inviterName, "", "&e▸ 單擊加入此小隊"), true, () -> {
                            ServiceResult res = manager.acceptInvite(viewer.getUniqueId(), inv.inviteId());
                            SquadCommand.sendResult(viewer, res);
                            playResultSound(viewer, res.status());
                            if (res.status() == ServiceResult.Status.SUCCESS && invSquad != null) {
                                module.broadcastToSquad(invSquad.squadId(),
                                        "&8[&b小隊&8] &a" + viewer.getName() + " 加入了小隊！", true);
                            }
                            open();
                        });
                placeButton(25, Material.RED_CONCRETE, "&c拒絕邀請",
                        List.of("&7來自：&f" + inviterName, "", "&e▸ 單擊拒絕"), false, () -> {
                            ServiceResult res = manager.declineInvite(viewer.getUniqueId(), inv.inviteId());
                            SquadCommand.sendResult(viewer, res);
                            playClickSound(viewer);
                            open();
                        });
            }
            placeBackToMain(49);
            return;
        }

        Squad squad = squadOpt.get();
        List<SquadMember> members = manager.getMembers(squad.squadId());
        long onlineCount = members.stream().filter(m -> Bukkit.getPlayer(m.playerUuid()) != null).count();
        SquadMember self = manager.getMember(squad.squadId(), viewer.getUniqueId()).orElse(null);
        SquadRole myRole = (self != null) ? self.role() : SquadRole.MEMBER;
        boolean chatMode = manager.isInSquadChatMode(viewer.getUniqueId());
        boolean notifyOn = self == null || self.notifyEnabled();

        // 頂部資訊卡
        placeButton(13, Material.BEACON,
                squad.displayTagPrefix() + squad.colorCode() + "&l" + squad.name(),
                List.of(
                        "&7隊長：&f" + module.resolvePlayerName(squad.ownerUuid()),
                        "&7我的職位：" + myRole.coloredDisplayName(),
                        "&7成員人數：&f" + members.size() + "/" + manager.getConfig().getMaxMembers()
                                + " &8（&a在線 " + onlineCount + "&8）",
                        "&7代表色：" + squad.colorCode() + SquadModels.colorDisplayName(squad.color()),
                        "",
                        "&8加入小隊不會自動共享資源，請至「跨模組授權」手動開啟。"
                ), true, null);

        // 成員清單
        placeButton(20, Material.PLAYER_HEAD, "&b&l成員管理 &8(" + members.size() + ")",
                List.of("&7檢視所有隊友的在線狀態與所在維度", "&7並進行升職、降職、轉讓或踢出", "", "&e▸ 單擊開啟"), false,
                () -> new SquadMenu(plugin, viewer, Tab.MEMBERS).open());

        // 資源聯動
        placeButton(22, Material.LODESTONE, "&a&l跨模組資源授權",
                List.of("&7單擊開關自己擁有的：", "&8• 領地（關閉／TRUST／COOP）", "&8• 路徑點（動態共用）",
                        "&8• 傳送門頻率（TRUSTED 放行隊友）", "", "&e▸ 單擊開啟"), false,
                () -> new SquadMenu(plugin, viewer, Tab.LINKS).open());

        // 邀請新成員
        if (myRole.canInvite()) {
            placeButton(24, Material.WRITABLE_BOOK, "&e&l+ 邀請玩家加入",
                    List.of("&7支援邀請在線或離線玩家", "&7有效時間：&f" + manager.getConfig().getInviteExpireSeconds() + " 秒", "", "&e▸ 單擊輸入玩家 ID"), false, () -> {
                        viewer.closeInventory();
                        plugin.getChatInputManager().requestInput(
                                viewer,
                                "messages.squad-input-invite",
                                "&b請輸入要邀請的玩家名稱（輸入 &fcancel &b取消）：",
                                text -> {
                                    OfflinePlayer op = findOfflinePlayer(text.trim());
                                    if (op == null || op.getUniqueId() == null) {
                                        viewer.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + text.trim() + "」。"));
                                        playErrorSound(viewer);
                                        new SquadMenu(plugin, viewer, Tab.HOME).open();
                                        return;
                                    }
                                    String name = op.getName() != null ? op.getName() : text.trim();
                                    ServiceResult res = manager.invitePlayer(viewer.getUniqueId(), op.getUniqueId(), name);
                                    SquadCommand.sendResult(viewer, res);
                                    playResultSound(viewer, res.status());
                                    if (res.status() == ServiceResult.Status.SUCCESS) {
                                        Player online = Bukkit.getPlayer(op.getUniqueId());
                                        if (online != null && online.isOnline()) {
                                            online.sendMessage(BaseMenu.colorizeItemText(
                                                    "&b[小隊邀請] &f" + viewer.getName() + " &7邀請你加入「"
                                                            + squad.colorCode() + squad.name() + "&7」！輸入 &a/sq accept &7接受。"));
                                        }
                                    }
                                    new SquadMenu(plugin, viewer, Tab.HOME).open();
                                },
                                () -> new SquadMenu(plugin, viewer, Tab.HOME).open()
                        );
                    });
        } else {
            placeButton(24, Material.GRAY_DYE, "&7邀請玩家加入 &8(需幹部以上)",
                    List.of("&7僅隊長與幹部可以發送小隊邀請。"), false, null);
        }

        // 隊頻模式開關
        placeButton(29, chatMode ? Material.LIME_DYE : Material.GRAY_DYE,
                chatMode ? "&b&l小隊頻道模式：&a開啟中" : "&b&l小隊頻道模式：&7關閉",
                List.of("&7開啟後直接打字只會傳給隊友", "&7指令快速發言：&f/sqc <訊息>", "", "&e▸ 單擊切換"), chatMode, () -> {
                    boolean active = manager.toggleSquadChatMode(viewer.getUniqueId());
                    playToggleSound(viewer, active);
                    viewer.sendMessage(BaseMenu.colorizeItemText(
                            active ? "&b[隊頻] &a已切換至小隊專屬頻道。" : "&b[隊頻] &e已切回公開聊天頻道。"));
                    open();
                });

        // 通知開關
        placeButton(31, notifyOn ? Material.BELL : Material.PAPER,
                notifyOn ? "&e動態通知：&a開啟" : "&e動態通知：&7靜音",
                List.of("&7控制是否接收隊友進出／職位變動通知", "", "&e▸ 單擊切換"), notifyOn, () -> {
                    ServiceResult res = manager.toggleNotify(viewer.getUniqueId());
                    SquadCommand.sendResult(viewer, res);
                    playClickSound(viewer);
                    open();
                });

        // 隊長外觀設定或退出
        if (myRole.canEditMeta()) {
            placeButton(33, Material.NAME_TAG, "&d&l切換代表色",
                    List.of("&7目前：" + squad.colorCode() + SquadModels.colorDisplayName(squad.color()),
                            "&7改名：&f/sq rename <名稱>",
                            "&7短標籤：&f/sq tag <標籤>",
                            "", "&e▸ 單擊輪替顏色"), false, () -> {
                        int idx = SquadModels.ALLOWED_COLORS.indexOf(squad.color());
                        String nextColor = SquadModels.ALLOWED_COLORS.get((idx + 1) % SquadModels.ALLOWED_COLORS.size());
                        ServiceResult res = manager.setColor(viewer.getUniqueId(), nextColor);
                        SquadCommand.sendResult(viewer, res);
                        playClickSound(viewer);
                        open();
                    });
            placeButton(40, Material.TNT, "&c&l解散小隊",
                    List.of("&7清空所有成員與跨模組授權", "&c需於下一頁二次確認", "", "&e▸ 單擊前往確認"), false,
                    () -> new SquadMenu(plugin, viewer, ConfirmAction.DISBAND, null, null).open());
        } else {
            placeButton(40, Material.OAK_DOOR, "&c&l退出小隊",
                    List.of("&7個人綁定的資源將自動解除授權", "&c需於下一頁二次確認", "", "&e▸ 單擊前往確認"), false,
                    () -> new SquadMenu(plugin, viewer, ConfirmAction.LEAVE, null, null).open());
        }

        placeBackToMain(49);
    }

    private void renderMembers(SquadModule module) {
        SquadManager manager = module.getManager();
        Squad squad = manager.getPlayerSquad(viewer.getUniqueId()).orElse(null);
        if (squad == null) {
            new SquadMenu(plugin, viewer, Tab.HOME).open();
            return;
        }
        List<SquadMember> members = manager.getMembers(squad.squadId());
        UUID trackedMember = (plugin.getWaypointManager() != null)
                ? plugin.getWaypointManager().getTrackedSquadMember(viewer.getUniqueId())
                : null;
        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        for (int i = 0; i < Math.min(members.size(), slots.length); i++) {
            SquadMember m = members.get(i);
            String name = module.resolvePlayerName(m.playerUuid());
            Player online = Bukkit.getPlayer(m.playerUuid());
            String status = (online != null) ? "&a在線" : "&8離線";
            String dim = (online != null && manager.getConfig().isShowMemberDimension())
                    ? formatWorldDim(online.getWorld()) : "—";
            boolean isTracked = m.playerUuid().equals(trackedMember);

            List<String> lore = new ArrayList<>();
            lore.add("&7職位：" + m.role().coloredDisplayName());
            lore.add("&7狀態：" + status);
            if (online != null && manager.getConfig().isShowMemberDimension()) {
                lore.add("&7維度：&f" + dim);
            }
            if (isTracked) {
                lore.add("&b🧭 目前正以羅盤即時追蹤中");
            }
            if (!m.playerUuid().equals(viewer.getUniqueId())) {
                lore.add("");
                lore.add("&e▸ 單擊開啟成員操作／即時羅盤追蹤");
            }
            ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
            ItemMeta meta = skull.getItemMeta();
            if (meta instanceof SkullMeta sm) {
                sm.setOwningPlayer(Bukkit.getOfflinePlayer(m.playerUuid()));
                sm.displayName(colorizeItemText(m.role().colorCode() + "&l" + name));
                sm.lore(lore.stream().map(BaseMenu::colorizeItemText).toList());
                sm.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                skull.setItemMeta(sm);
            }
            int slot = slots[i];
            inventory.setItem(slot, skull);
            if (!m.playerUuid().equals(viewer.getUniqueId())) {
                clickHandlers.put(slot, () ->
                        new SquadMenu(plugin, viewer, Tab.MEMBER_ACTION, null, m.playerUuid(), name, 0).open());
            }
        }
        placeButton(49, Material.ARROW, "&7返回小隊主頁", List.of("&e▸ 單擊返回"), false,
                () -> new SquadMenu(plugin, viewer, Tab.HOME).open());
    }

    private void renderMemberAction(SquadModule module) {
        SquadManager manager = module.getManager();
        Squad squad = manager.getPlayerSquad(viewer.getUniqueId()).orElse(null);
        if (squad == null || targetUuid == null) {
            new SquadMenu(plugin, viewer, Tab.MEMBERS).open();
            return;
        }
        SquadMember actor = manager.getMember(squad.squadId(), viewer.getUniqueId()).orElse(null);
        SquadMember target = manager.getMember(squad.squadId(), targetUuid).orElse(null);
        if (actor == null || target == null) {
            new SquadMenu(plugin, viewer, Tab.MEMBERS).open();
            return;
        }
        String name = targetName != null ? targetName : module.resolvePlayerName(targetUuid);
        placeButton(13, Material.PLAYER_HEAD, target.role().colorCode() + "&l" + name,
                List.of("&7目前職位：" + target.role().coloredDisplayName()), false, null);

        if (actor.role().canManageRoles()) {
            if (target.role() == SquadRole.MEMBER) {
                placeButton(20, Material.EMERALD, "&a&l升職為幹部",
                        List.of("&7幹部可邀請新成員與踢出一般隊員", "", "&e▸ 單擊升職"), false, () -> {
                            ServiceResult res = manager.promoteMember(viewer.getUniqueId(), targetUuid, name);
                            SquadCommand.sendResult(viewer, res);
                            playResultSound(viewer, res.status());
                            new SquadMenu(plugin, viewer, Tab.MEMBERS).open();
                        });
            } else if (target.role() == SquadRole.OFFICER) {
                placeButton(20, Material.GOLD_INGOT, "&e&l降職為隊員",
                        List.of("&7收回邀請與踢人權限", "", "&e▸ 單擊降職"), false, () -> {
                            ServiceResult res = manager.demoteMember(viewer.getUniqueId(), targetUuid, name);
                            SquadCommand.sendResult(viewer, res);
                            playResultSound(viewer, res.status());
                            new SquadMenu(plugin, viewer, Tab.MEMBERS).open();
                        });
            }
        }
        if (actor.role().canTransfer()) {
            placeButton(22, Material.NETHER_STAR, "&6&l轉讓隊長",
                    List.of("&7將隊長交給 &f" + name, "&7你將轉為幹部", "", "&e▸ 單擊前往確認"), false,
                    () -> new SquadMenu(plugin, viewer, ConfirmAction.TRANSFER, targetUuid, name).open());
        }
        if (actor.role().canKick(target.role())) {
            placeButton(24, Material.RED_CONCRETE, "&c&l踢出小隊",
                    List.of("&7立即解除其個人綁定資源的授權", "", "&e▸ 單擊前往確認"), false,
                    () -> new SquadMenu(plugin, viewer, ConfirmAction.KICK, targetUuid, name).open());
        }

        // 隊友即時羅盤追蹤（全體隊員皆可使用，不限幹部／隊長）
        if (plugin.getWaypointManager() != null && plugin.getWaypointManager().isFeatureEnabled()) {
            Player onlineTarget = Bukkit.getPlayer(targetUuid);
            boolean trackingThis = targetUuid.equals(plugin.getWaypointManager().getTrackedSquadMember(viewer.getUniqueId()));
            if (onlineTarget != null && onlineTarget.isOnline()) {
                placeButton(31, Material.COMPASS,
                        trackingThis ? "&b&l🧭 停止追蹤此隊友" : "&b&l🧭 即時羅盤追蹤隊友",
                        trackingThis
                                ? List.of("&a目前正於 ActionBar 即時顯示方向與距離", "", "&e▸ 單擊停止追蹤")
                                : List.of("&7於 ActionBar 即時顯示 &f" + name + " &7的方向、距離與高低差",
                                "&8（跨世界時會提示對方所在維度）", "", "&e▸ 單擊開啟即時羅盤"),
                        trackingThis,
                        () -> {
                            boolean started = plugin.getWaypointManager().toggleTrackingSquadMember(viewer, targetUuid);
                            playToggleSound(viewer, started);
                            if (started) {
                                viewer.closeInventory();
                            } else {
                                new SquadMenu(plugin, viewer, Tab.MEMBER_ACTION, null, targetUuid, name, 0).open();
                            }
                        });
            } else {
                placeButton(31, Material.CLOCK, "&7🧭 即時羅盤追蹤 &8(隊友離線)",
                        List.of("&7隊友目前不在線上，上線後即可開啟即時追蹤。"), false, null);
            }
        }

        placeButton(49, Material.ARROW, "&7返回成員列表", List.of("&e▸ 單擊返回"), false,
                () -> new SquadMenu(plugin, viewer, Tab.MEMBERS).open());
    }

    private void renderLinks(SquadModule module) {
        SquadManager manager = module.getManager();
        if (manager.getPlayerSquad(viewer.getUniqueId()).isEmpty()) {
            new SquadMenu(plugin, viewer, Tab.HOME).open();
            return;
        }
        record LinkEntry(SquadLinkModule mod, String resourceId, String label, Material icon) {
        }
        List<LinkEntry> entries = new ArrayList<>();

        if (manager.isModuleIntegrationEnabled(SquadLinkModule.LAND) && plugin.getClaimManager() != null) {
            for (Claim claim : plugin.getClaimManager().getPlayerClaims(viewer.getUniqueId())) {
                entries.add(new LinkEntry(SquadLinkModule.LAND, claim.id().toString(),
                        claim.name() != null && !claim.name().isBlank() ? claim.name() : "未命名領地",
                        Material.GRASS_BLOCK));
            }
        }
        if (manager.isModuleIntegrationEnabled(SquadLinkModule.WAYPOINT) && plugin.getWaypointManager() != null) {
            for (Waypoint wp : plugin.getWaypointManager().getWaypoints(viewer.getUniqueId())) {
                String resId = SquadModels.waypointResourceId(viewer.getUniqueId(), wp.id());
                entries.add(new LinkEntry(SquadLinkModule.WAYPOINT, resId, wp.name(),
                        wp.icon() != null ? wp.icon() : Material.COMPASS));
            }
        }
        if (manager.isModuleIntegrationEnabled(SquadLinkModule.PORTAL) && plugin.getPortalModule() != null) {
            for (PortalFrequency freq : plugin.getPortalModule().getRepository()
                    .listVisibleFrequencies(viewer.getUniqueId(), false)) {
                if (freq.isOwner(viewer.getUniqueId())) {
                    entries.add(new LinkEntry(SquadLinkModule.PORTAL, freq.id(), freq.name(), Material.ENDER_PEARL));
                }
            }
        }

        int[] slots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        int perPage = slots.length;
        int totalPages = Math.max(1, (entries.size() + perPage - 1) / perPage);
        int safePage = Math.clamp(page, 0, totalPages - 1);
        int start = safePage * perPage;

        if (entries.isEmpty()) {
            placeButton(22, Material.BARRIER, "&7目前沒有可授權的個人資源",
                    List.of("&7擁有領地、路徑點或傳送門頻率後，", "&7即可於此單擊開啟小隊授權。"), false, null);
        } else {
            for (int i = 0; i < perPage && start + i < entries.size(); i++) {
                LinkEntry e = entries.get(start + i);
                String current = manager.getOwnLinkGrantLevel(e.mod(), e.resourceId(), viewer.getUniqueId()).orElse(null);
                boolean linked = current != null;
                String statusText = switch (e.mod()) {
                    case LAND -> linked ? "&a" + current : "&7關閉";
                    case WAYPOINT -> linked ? "&a共用中" : "&7私有";
                    case PORTAL -> linked ? "&a允許小隊使用 (TRUSTED 模式)" : "&7未授權";
                };
                String clickHint = (e.mod() == SquadLinkModule.LAND)
                        ? "&e▸ 單擊切換：關閉 → TRUST → COOP"
                        : "&e▸ 單擊切換開啟／關閉";

                placeButton(slots[i], e.icon(),
                        "&f[" + e.mod().displayName() + "] " + (linked ? "&a" : "&7") + e.label(),
                        List.of("&7目前授權：" + statusText, "", clickHint), linked, () -> {
                            ServiceResult res;
                            if (e.mod() == SquadLinkModule.LAND) {
                                if (current == null) {
                                    res = manager.bindResource(viewer.getUniqueId(), SquadLinkModule.LAND,
                                            e.resourceId(), SquadModels.GRANT_TRUST);
                                } else if (SquadModels.GRANT_TRUST.equalsIgnoreCase(current)) {
                                    res = manager.bindResource(viewer.getUniqueId(), SquadLinkModule.LAND,
                                            e.resourceId(), SquadModels.GRANT_COOP);
                                } else {
                                    res = manager.unlinkResource(viewer.getUniqueId(), SquadLinkModule.LAND, e.resourceId());
                                }
                            } else {
                                if (linked) {
                                    res = manager.unlinkResource(viewer.getUniqueId(), e.mod(), e.resourceId());
                                } else {
                                    res = manager.bindResource(viewer.getUniqueId(), e.mod(), e.resourceId(), SquadModels.GRANT_VIEW);
                                }
                            }
                            SquadCommand.sendResult(viewer, res);
                            playToggleSound(viewer, manager.getOwnLinkGrantLevel(e.mod(), e.resourceId(), viewer.getUniqueId()).isPresent());
                            new SquadMenu(plugin, viewer, Tab.LINKS, null, null, null, safePage).open();
                        });
            }
        }

        if (safePage > 0) {
            placeButton(45, Material.ARROW, "&e上一頁", List.of(), false,
                    () -> new SquadMenu(plugin, viewer, Tab.LINKS, null, null, null, safePage - 1).open());
        }
        if (safePage + 1 < totalPages) {
            placeButton(53, Material.ARROW, "&e下一頁", List.of(), false,
                    () -> new SquadMenu(plugin, viewer, Tab.LINKS, null, null, null, safePage + 1).open());
        }
        placeButton(49, Material.ARROW, "&7返回小隊主頁", List.of("&e▸ 單擊返回"), false,
                () -> new SquadMenu(plugin, viewer, Tab.HOME).open());
    }

    private void renderConfirm(SquadModule module) {
        SquadManager manager = module.getManager();
        if (confirmAction == null) {
            new SquadMenu(plugin, viewer, Tab.HOME).open();
            return;
        }
        String detail = (targetName != null) ? "&7目標：&f" + targetName : "&7請確認是否執行此操作";
        placeButton(13, Material.PAPER, "&c&l" + confirmAction.label(),
                List.of(detail, "&e" + confirmAction.warning()), false, null);

        placeButton(29, Material.LIME_CONCRETE, "&a&l確認執行",
                List.of("&e▸ 單擊確認" + confirmAction.label()), true, () -> {
                    Squad sq = manager.getPlayerSquad(viewer.getUniqueId()).orElse(null);
                    ServiceResult res = switch (confirmAction) {
                        case LEAVE -> manager.leaveSquad(viewer.getUniqueId());
                        case DISBAND -> manager.disbandSquad(viewer.getUniqueId());
                        case KICK -> manager.kickMember(viewer.getUniqueId(), targetUuid, targetName != null ? targetName : "成員");
                        case TRANSFER -> manager.transferOwner(viewer.getUniqueId(), targetUuid, targetName != null ? targetName : "成員");
                    };
                    SquadCommand.sendResult(viewer, res);
                    playResultSound(viewer, res.status());
                    if (res.status() == ServiceResult.Status.SUCCESS && sq != null) {
                        switch (confirmAction) {
                            case LEAVE -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &e" + viewer.getName() + " 退出了小隊。", true);
                            case KICK -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &e" + (targetName != null ? targetName : "成員") + " 已被移出小隊。", true);
                            case TRANSFER -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &6" + (targetName != null ? targetName : "成員") + " 成為了新隊長！", true);
                            default -> {}
                        }
                    }
                    new SquadMenu(plugin, viewer, Tab.HOME).open();
                });

        placeButton(33, Material.RED_CONCRETE, "&c&l取消返回",
                List.of("&7不執行任何變更"), false,
                () -> new SquadMenu(plugin, viewer, Tab.HOME).open());
    }

    private void placeBackToMain(int slot) {
        placeButton(slot, Material.ARROW, "&7返回主選單", List.of("&e▸ 單擊返回"), false,
                () -> new MainMenu(plugin, viewer).open());
    }

    private void placeButton(
            int slot,
            Material material,
            String name,
            List<String> loreLines,
            boolean glint,
            @Nullable Runnable onClick
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                meta.lore(loreLines.stream().map(BaseMenu::colorizeItemText).toList());
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        if (onClick != null) {
            clickHandlers.put(slot, onClick);
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        Runnable handler = clickHandlers.get(event.getRawSlot());
        if (handler != null) {
            playClickSound(viewer);
            handler.run();
        }
    }

    private static OfflinePlayer findOfflinePlayer(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null && op.getName().equalsIgnoreCase(name)) {
                return op;
            }
        }
        return null;
    }

    private static String formatWorldDim(World world) {
        if (world == null) {
            return "未知";
        }
        return switch (world.getEnvironment()) {
            case NORMAL -> "主世界";
            case NETHER -> "地獄";
            case THE_END -> "終界";
            default -> world.getName();
        };
    }
}
