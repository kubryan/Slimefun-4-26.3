package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.portal.PortalModels.PortalFrequency;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadCommand;
import com.kubryan.sfutilitybridge.squad.SquadLinkModule;
import com.kubryan.sfutilitybridge.squad.SquadManager;
import com.kubryan.sfutilitybridge.squad.SquadMenu;
import com.kubryan.sfutilitybridge.squad.SquadModels;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadInvite;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;
import com.kubryan.sfutilitybridge.squad.SquadModule;
import com.kubryan.sfutilitybridge.squad.SquadRole;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager.Waypoint;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 基岩版（Floodgate / Cumulus）統一小隊原生表單（全程單擊＋Modal 二次確認）。
 */
final class BedrockSquadForms {

    private final BedrockFormSupport support;
    private final BedrockFormManager facade;

    BedrockSquadForms(BedrockFormSupport support, BedrockFormManager facade) {
        this.support = support;
        this.facade = facade;
    }

    boolean openHome(Player player) {
        SFUtilityBridge plugin = support.getPlugin();
        SquadModule module = plugin.getSquadModule();
        if (module == null || !module.getManager().isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        SquadManager manager = module.getManager();
        Optional<Squad> squadOpt = manager.getPlayerSquad(player.getUniqueId());

        if (squadOpt.isEmpty()) {
            List<String> buttons = new ArrayList<>();
            List<Runnable> actions = new ArrayList<>();

            buttons.add("§a§l+ 建立新小隊");
            actions.add(() -> openCreateForm(player, module));

            List<SquadInvite> invites = manager.getPendingInvitesFor(player.getUniqueId());
            for (SquadInvite inv : invites) {
                Squad sq = manager.getSquad(inv.squadId()).orElse(null);
                String sqName = (sq != null) ? sq.name() : "未知小隊";
                String inviter = module.resolvePlayerName(inv.inviterUuid());
                buttons.add("§a接受邀請：" + sqName + "\n§8來自 " + inviter);
                actions.add(() -> {
                    ServiceResult res = manager.acceptInvite(player.getUniqueId(), inv.inviteId());
                    SquadCommand.sendResult(player, res);
                    if (res.status() == ServiceResult.Status.SUCCESS && sq != null) {
                        support.playSuccessSound(player);
                        module.broadcastToSquad(sq.squadId(),
                                "&8[&b小隊&8] &a" + player.getName() + " 加入了小隊！", true);
                    } else {
                        support.playErrorSound(player);
                    }
                    openHome(player);
                });
                buttons.add("§c拒絕邀請：" + sqName);
                actions.add(() -> {
                    ServiceResult res = manager.declineInvite(player.getUniqueId(), inv.inviteId());
                    SquadCommand.sendResult(player, res);
                    support.playClickSound(player);
                    openHome(player);
                });
            }

            buttons.add("§7返回主選單");
            actions.add(() -> facade.openMainForm(player));

            return support.sendSimpleForm(
                    player,
                    "§b§l統一小隊｜共居群組",
                    "§7目前尚未加入小隊。\n§8提示：加入小隊不會自動開放領地或傳送門，資源需由擁有者各自勾選。",
                    buttons,
                    idx -> {
                        if (idx >= 0 && idx < actions.size()) {
                            support.playClickSound(player);
                            actions.get(idx).run();
                        }
                    },
                    null
            );
        }

        Squad squad = squadOpt.get();
        List<SquadMember> members = manager.getMembers(squad.squadId());
        long onlineCount = members.stream().filter(m -> Bukkit.getPlayer(m.playerUuid()) != null).count();
        SquadMember self = manager.getMember(squad.squadId(), player.getUniqueId()).orElse(null);
        SquadRole myRole = (self != null) ? self.role() : SquadRole.MEMBER;
        boolean chatMode = manager.isInSquadChatMode(player.getUniqueId());
        boolean notifyOn = self == null || self.notifyEnabled();

        String content = "§7隊長：§f" + module.resolvePlayerName(squad.ownerUuid())
                + "\n§7我的職位：" + myRole.displayName()
                + " §8｜ §7人數：§f" + members.size() + "/" + manager.getConfig().getMaxMembers()
                + " §8(§a在線 " + onlineCount + "§8)";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l成員管理（" + members.size() + "）");
        actions.add(() -> openMembers(player, module));

        buttons.add("§a§l跨模組資源授權");
        actions.add(() -> openLinks(player, module));

        if (myRole.canInvite()) {
            buttons.add("§e§l+ 邀請玩家加入");
            actions.add(() -> openInviteForm(player, module, squad));
        }

        buttons.add(chatMode ? "§b隊頻模式：§a開啟中" : "§b隊頻模式：§7關閉");
        actions.add(() -> {
            boolean active = manager.toggleSquadChatMode(player.getUniqueId());
            support.playToggleSound(player, active);
            player.sendMessage(BaseMenu.colorizeItemText(
                    active ? "&b[隊頻] &a已切換至小隊專屬頻道。" : "&b[隊頻] &e已切回公開聊天頻道。"));
            openHome(player);
        });

        buttons.add(notifyOn ? "§e動態通知：§a開啟" : "§e動態通知：§7靜音");
        actions.add(() -> {
            SquadCommand.sendResult(player, manager.toggleNotify(player.getUniqueId()));
            support.playClickSound(player);
            openHome(player);
        });

        if (myRole.canEditMeta()) {
            buttons.add("§d切換代表色（目前：" + SquadModels.colorDisplayName(squad.color()) + "）");
            actions.add(() -> {
                int idx = SquadModels.ALLOWED_COLORS.indexOf(squad.color());
                String nextColor = SquadModels.ALLOWED_COLORS.get((idx + 1) % SquadModels.ALLOWED_COLORS.size());
                SquadCommand.sendResult(player, manager.setColor(player.getUniqueId(), nextColor));
                support.playClickSound(player);
                openHome(player);
            });
            buttons.add("§c§l解散小隊");
            actions.add(() -> openConfirm(player, SquadMenu.ConfirmAction.DISBAND, null, null));
        } else {
            buttons.add("§c§l退出小隊");
            actions.add(() -> openConfirm(player, SquadMenu.ConfirmAction.LEAVE, null, null));
        }

        buttons.add("§7返回主選單");
        actions.add(() -> facade.openMainForm(player));

        return support.sendSimpleForm(
                player,
                "§b§l" + squad.name(),
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openCreateForm(Player player, SquadModule module) {
        support.sendCustomInputForm(
                player,
                "§a建立新小隊",
                "輸入小隊名稱",
                "例如：星辰工坊",
                "",
                input -> {
                    if (input == null || input.isBlank()) {
                        openHome(player);
                        return;
                    }
                    ServiceResult res = module.getManager().createSquad(player.getUniqueId(), input);
                    SquadCommand.sendResult(player, res);
                    if (res.status() == ServiceResult.Status.SUCCESS) {
                        support.playSuccessSound(player);
                    } else {
                        support.playErrorSound(player);
                    }
                    openHome(player);
                },
                () -> openHome(player)
        );
    }

    private void openInviteForm(Player player, SquadModule module, Squad squad) {
        support.sendCustomInputForm(
                player,
                "§e邀請玩家加入小隊",
                "輸入玩家名稱（支援離線）",
                "例如：Steve",
                "",
                input -> {
                    if (input == null || input.isBlank()) {
                        openHome(player);
                        return;
                    }
                    OfflinePlayer op = findOfflinePlayer(input.trim());
                    if (op == null || op.getUniqueId() == null) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c找不到玩家「" + input.trim() + "」。"));
                        support.playErrorSound(player);
                        openHome(player);
                        return;
                    }
                    String name = op.getName() != null ? op.getName() : input.trim();
                    ServiceResult res = module.getManager().invitePlayer(player.getUniqueId(), op.getUniqueId(), name);
                    SquadCommand.sendResult(player, res);
                    if (res.status() == ServiceResult.Status.SUCCESS) {
                        support.playSuccessSound(player);
                        Player online = Bukkit.getPlayer(op.getUniqueId());
                        if (online != null && online.isOnline()) {
                            online.sendMessage(BaseMenu.colorizeItemText(
                                    "&b[小隊邀請] &f" + player.getName() + " &7邀請你加入「"
                                            + squad.colorCode() + squad.name() + "&7」！輸入 &a/sq accept &7接受。"));
                        }
                    } else {
                        support.playErrorSound(player);
                    }
                    openHome(player);
                },
                () -> openHome(player)
        );
    }

    private void openMembers(Player player, SquadModule module) {
        SquadManager manager = module.getManager();
        Squad squad = manager.getPlayerSquad(player.getUniqueId()).orElse(null);
        if (squad == null) {
            openHome(player);
            return;
        }
        List<SquadMember> members = manager.getMembers(squad.squadId());
        SFUtilityBridge plugin = support.getPlugin();
        UUID trackedMember = (plugin.getWaypointManager() != null)
                ? plugin.getWaypointManager().getTrackedSquadMember(player.getUniqueId())
                : null;
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (SquadMember m : members) {
            String name = module.resolvePlayerName(m.playerUuid());
            Player online = Bukkit.getPlayer(m.playerUuid());
            String status = (online != null) ? "§a在線" : "§8離線";
            if (m.playerUuid().equals(trackedMember)) {
                status += " §8｜ §b🧭 追蹤中";
            }
            buttons.add("§f" + name + " §8[" + m.role().displayName() + "§8]\n" + status);
            actions.add(() -> {
                if (m.playerUuid().equals(player.getUniqueId())) {
                    openMembers(player, module);
                } else {
                    openMemberAction(player, module, squad, m.playerUuid(), name);
                }
            });
        }
        buttons.add("§7返回小隊主頁");
        actions.add(() -> openHome(player));

        support.sendSimpleForm(
                player,
                "§b§l小隊成員管理",
                "§7點擊成員進行即時羅盤追蹤、職位管理或踢出：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openMemberAction(Player player, SquadModule module, Squad squad, UUID targetUuid, String name) {
        SquadManager manager = module.getManager();
        SquadMember actor = manager.getMember(squad.squadId(), player.getUniqueId()).orElse(null);
        SquadMember target = manager.getMember(squad.squadId(), targetUuid).orElse(null);
        if (actor == null || target == null) {
            openMembers(player, module);
            return;
        }
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        SFUtilityBridge plugin = support.getPlugin();
        if (plugin.getWaypointManager() != null && plugin.getWaypointManager().isFeatureEnabled()) {
            Player onlineTarget = Bukkit.getPlayer(targetUuid);
            if (onlineTarget != null && onlineTarget.isOnline()) {
                boolean trackingThis = targetUuid.equals(plugin.getWaypointManager().getTrackedSquadMember(player.getUniqueId()));
                buttons.add(trackingThis ? "§b§l🧭 停止羅盤追蹤此隊友" : "§b§l🧭 即時羅盤追蹤此隊友");
                actions.add(() -> {
                    boolean started = plugin.getWaypointManager().toggleTrackingSquadMember(player, targetUuid);
                    support.playToggleSound(player, started);
                    if (!started) {
                        openMemberAction(player, module, squad, targetUuid, name);
                    }
                });
            }
        }

        if (actor.role().canManageRoles()) {
            if (target.role() == SquadRole.MEMBER) {
                buttons.add("§a升職為幹部");
                actions.add(() -> {
                    SquadCommand.sendResult(player, manager.promoteMember(player.getUniqueId(), targetUuid, name));
                    openMembers(player, module);
                });
            } else if (target.role() == SquadRole.OFFICER) {
                buttons.add("§e降職為隊員");
                actions.add(() -> {
                    SquadCommand.sendResult(player, manager.demoteMember(player.getUniqueId(), targetUuid, name));
                    openMembers(player, module);
                });
            }
        }
        if (actor.role().canTransfer()) {
            buttons.add("§6轉讓隊長");
            actions.add(() -> openConfirm(player, SquadMenu.ConfirmAction.TRANSFER, targetUuid, name));
        }
        if (actor.role().canKick(target.role())) {
            buttons.add("§c踢出小隊");
            actions.add(() -> openConfirm(player, SquadMenu.ConfirmAction.KICK, targetUuid, name));
        }
        buttons.add("§7返回成員列表");
        actions.add(() -> openMembers(player, module));

        support.sendSimpleForm(
                player,
                "§b成員：" + name,
                "§7目前職位：" + target.role().displayName(),
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openLinks(Player player, SquadModule module) {
        SFUtilityBridge plugin = support.getPlugin();
        SquadManager manager = module.getManager();
        if (manager.getPlayerSquad(player.getUniqueId()).isEmpty()) {
            openHome(player);
            return;
        }
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (manager.isModuleIntegrationEnabled(SquadLinkModule.LAND) && plugin.getClaimManager() != null) {
            for (Claim claim : plugin.getClaimManager().getPlayerClaims(player.getUniqueId())) {
                String resId = claim.id().toString();
                String current = manager.getOwnLinkGrantLevel(SquadLinkModule.LAND, resId, player.getUniqueId()).orElse(null);
                String label = (claim.name() != null && !claim.name().isBlank()) ? claim.name() : "未命名領地";
                buttons.add("§a[領地] §f" + label + "\n§7目前：" + (current != null ? current : "關閉"));
                actions.add(() -> {
                    ServiceResult res;
                    if (current == null) {
                        res = manager.bindResource(player.getUniqueId(), SquadLinkModule.LAND, resId, SquadModels.GRANT_TRUST);
                    } else if (SquadModels.GRANT_TRUST.equalsIgnoreCase(current)) {
                        res = manager.bindResource(player.getUniqueId(), SquadLinkModule.LAND, resId, SquadModels.GRANT_COOP);
                    } else {
                        res = manager.unlinkResource(player.getUniqueId(), SquadLinkModule.LAND, resId);
                    }
                    SquadCommand.sendResult(player, res);
                    openLinks(player, module);
                });
            }
        }
        if (manager.isModuleIntegrationEnabled(SquadLinkModule.WAYPOINT) && plugin.getWaypointManager() != null) {
            for (Waypoint wp : plugin.getWaypointManager().getWaypoints(player.getUniqueId())) {
                String resId = SquadModels.waypointResourceId(player.getUniqueId(), wp.id());
                boolean linked = manager.getOwnLinkGrantLevel(SquadLinkModule.WAYPOINT, resId, player.getUniqueId()).isPresent();
                buttons.add("§b[路徑點] §f" + wp.name() + "\n§7目前：" + (linked ? "共用中" : "私有"));
                actions.add(() -> {
                    ServiceResult res = linked
                            ? manager.unlinkResource(player.getUniqueId(), SquadLinkModule.WAYPOINT, resId)
                            : manager.bindResource(player.getUniqueId(), SquadLinkModule.WAYPOINT, resId, SquadModels.GRANT_VIEW);
                    SquadCommand.sendResult(player, res);
                    openLinks(player, module);
                });
            }
        }
        if (manager.isModuleIntegrationEnabled(SquadLinkModule.PORTAL) && plugin.getPortalModule() != null) {
            for (PortalFrequency freq : plugin.getPortalModule().getRepository()
                    .listVisibleFrequencies(player.getUniqueId(), false)) {
                if (!freq.isOwner(player.getUniqueId())) {
                    continue;
                }
                boolean linked = manager.getOwnLinkGrantLevel(SquadLinkModule.PORTAL, freq.id(), player.getUniqueId()).isPresent();
                buttons.add("§d[傳送門] §f" + freq.name() + "\n§7目前：" + (linked ? "允許小隊" : "未授權"));
                actions.add(() -> {
                    ServiceResult res = linked
                            ? manager.unlinkResource(player.getUniqueId(), SquadLinkModule.PORTAL, freq.id())
                            : manager.bindResource(player.getUniqueId(), SquadLinkModule.PORTAL, freq.id(), SquadModels.GRANT_VIEW);
                    SquadCommand.sendResult(player, res);
                    openLinks(player, module);
                });
            }
        }

        buttons.add("§7返回小隊主頁");
        actions.add(() -> openHome(player));

        support.sendSimpleForm(
                player,
                "§a§l跨模組資源授權",
                "§7單擊切換每項資源的小隊授權（領地依序：關閉 → TRUST → COOP）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    boolean openConfirm(
            Player player,
            SquadMenu.ConfirmAction action,
            @Nullable UUID targetUuid,
            @Nullable String targetName
    ) {
        SFUtilityBridge plugin = support.getPlugin();
        SquadModule module = plugin.getSquadModule();
        if (module == null || !support.isAvailableFor(player)) {
            return false;
        }
        String detail = (targetName != null ? "目標：" + targetName + "\n" : "") + action.warning();
        return support.sendModalForm(
                player,
                "§c確認：" + action.label(),
                detail,
                "§c確認" + action.label(),
                "§7取消",
                confirmed -> {
                    if (!confirmed) {
                        support.playClickSound(player);
                        openHome(player);
                        return;
                    }
                    SquadManager manager = module.getManager();
                    Squad sq = manager.getPlayerSquad(player.getUniqueId()).orElse(null);
                    ServiceResult res = switch (action) {
                        case LEAVE -> manager.leaveSquad(player.getUniqueId());
                        case DISBAND -> manager.disbandSquad(player.getUniqueId());
                        case KICK -> manager.kickMember(player.getUniqueId(), targetUuid, targetName != null ? targetName : "成員");
                        case TRANSFER -> manager.transferOwner(player.getUniqueId(), targetUuid, targetName != null ? targetName : "成員");
                    };
                    SquadCommand.sendResult(player, res);
                    if (res.status() == ServiceResult.Status.SUCCESS && sq != null) {
                        support.playSuccessSound(player);
                        switch (action) {
                            case LEAVE -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &e" + player.getName() + " 退出了小隊。", true);
                            case KICK -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &e" + (targetName != null ? targetName : "成員") + " 已被移出小隊。", true);
                            case TRANSFER -> module.broadcastToSquad(sq.squadId(),
                                    "&8[&b小隊&8] &6" + (targetName != null ? targetName : "成員") + " 成為了新隊長！", true);
                            default -> {}
                        }
                    } else {
                        support.playErrorSound(player);
                    }
                    openHome(player);
                },
                () -> openHome(player)
        );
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
}
