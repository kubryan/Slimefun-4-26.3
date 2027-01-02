package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.flux.FluxAllocationEngine;
import com.kubryan.sfutilitybridge.flux.FluxEnergyManager;
import com.kubryan.sfutilitybridge.flux.FluxModels;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxAccessMode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNetwork;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNode;
import com.kubryan.sfutilitybridge.flux.FluxModels.FluxNodeType;
import com.kubryan.sfutilitybridge.flux.FluxModels.NetworkRuntimeState;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 通量無線電力網路（Flux Wireless Energy）基岩版 Floodgate 原生表單。
 */
final class BedrockFluxForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;
    private final BedrockFormManager manager;

    BedrockFluxForms(BedrockFormSupport support, BedrockFormManager manager) {
        this.plugin = support.getPlugin();
        this.support = support;
        this.manager = manager;
    }

    boolean openFluxControllerForm(Player player, String controllerBlockKey) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }
        FluxNode ctrlNode = mgr.getNodeByKey(controllerBlockKey);
        if (ctrlNode == null || ctrlNode.getNodeType() != FluxNodeType.CONTROLLER) {
            return false;
        }

        FluxNetwork net = (ctrlNode.getNetworkId() != null) ? mgr.getNetwork(ctrlNode.getNetworkId()) : null;
        if (net == null) {
            return openUnboundControllerForm(player, mgr, ctrlNode);
        }

        boolean isManager = mgr.canManageNetwork(player, net);
        NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
        FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(net.getNetworkId());

        String content = "§7網路：" + net.getColoredName().replace('&', '§') + " §8(" + net.getAccessMode().label() + ")"
                + "\n§7狀態：" + state.badge().replace('&', '§')
                + "\n§7緩衝池：§b" + FluxModels.formatEnergy(net.getBufferEnergy())
                + " §8/ §f" + FluxModels.formatEnergy(mgr.getNetworkBufferCapacity())
                + "\n§7流量：§a+" + FluxModels.formatRate(net.getInputJPerSec())
                + " §8/ §c-" + FluxModels.formatRate(net.getOutputJPerSec())
                + "\n§7在線節點：§a輸入 " + counts.plugsLoaded() + "/" + counts.plugsTotal()
                + " §8｜ §b輸出 " + counts.pointsLoaded() + "/" + counts.pointsTotal();

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (isManager) {
            buttons.add((net.isControllerEnabled() ? "§a§l[總開關] 運作中" : "§c§l[總開關] 已暫停") + "§r\n§8點擊立即切換電力開關");
            actions.add(() -> {
                feedback(player, mgr.toggleNetworkEnabled(player, net.getNetworkId()));
                openFluxControllerForm(player, controllerBlockKey);
            });
        }

        buttons.add("§b§l[節點清單] 檢視與管理節點§r\n§8共 " + (counts.plugsTotal() + counts.pointsTotal()) + " 個 Plug / Point");
        actions.add(() -> openControllerNodesForm(player, mgr, controllerBlockKey, net));

        if (isManager) {
            buttons.add("§e§l[存取模式] " + net.getAccessMode().label() + "§r\n§8點擊輪替：私人 → 小隊 → 密碼");
            actions.add(() -> {
                feedback(player, mgr.cycleAccessMode(player, net.getNetworkId()));
                openFluxControllerForm(player, controllerBlockKey);
            });

            buttons.add("§6§l[設定密碼] 加鹽密碼保護§r\n§8設定或更新加入密碼");
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§8§lSFU 終端 §7| §6§l設定網路密碼",
                    "請輸入新密碼（3～32 字元，不會公開顯示）：",
                    "輸入密碼...",
                    "",
                    input -> {
                        feedback(player, mgr.setNetworkPassword(player, net.getNetworkId(), input));
                        openFluxControllerForm(player, controllerBlockKey);
                    },
                    () -> openFluxControllerForm(player, controllerBlockKey)
            ));

            buttons.add("§f§l[重新命名] 更改網路名稱§r\n§8目前：" + net.getName());
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§8§lSFU 終端 §7| §f§l重新命名網路",
                    "請輸入新網路名稱（最多 24 字）：",
                    net.getName(),
                    net.getName(),
                    input -> {
                        feedback(player, mgr.renameNetwork(player, net.getNetworkId(), input));
                        openFluxControllerForm(player, controllerBlockKey);
                    },
                    () -> openFluxControllerForm(player, controllerBlockKey)
            ));

            buttons.add(net.getColor().legacyCode().replace('&', '§') + "§l[切換代表色] " + net.getColor().displayName() + "§r\n§8切換網路主題代表色");
            actions.add(() -> {
                feedback(player, mgr.cycleNetworkColor(player, net.getNetworkId()));
                openFluxControllerForm(player, controllerBlockKey);
            });

            buttons.add("§e§l[成員管理] 授權成員清單§r\n§8目前 " + net.getAuthorizedMembersView().size() + " 位授權成員");
            actions.add(() -> openMembersForm(player, mgr, controllerBlockKey, net));

            buttons.add("§6§l[解除綁定] 拆遷此總控制台§r\n§8保留網路、節點與緩衝電量");
            actions.add(() -> {
                feedback(player, mgr.unbindNode(player, controllerBlockKey));
                openFluxControllerForm(player, controllerBlockKey);
            });

            buttons.add("§c§l[刪除網路] 永久刪除整條網路§r\n§8將清空殘餘緩衝電量（需二次確認）");
            actions.add(() -> support.sendModalForm(
                    player,
                    "§c§l確認刪除無線電力網路",
                    "確定要永久刪除「" + net.getName() + "」嗎？\n殘餘緩衝電量 "
                            + FluxModels.formatEnergy(net.getBufferEnergy()) + " 將一併清空，所有節點將自動解綁。",
                    "§c確認永久刪除",
                    "§7取消返回",
                    confirmed -> {
                        if (Boolean.TRUE.equals(confirmed)) {
                            feedback(player, mgr.deleteNetwork(player, net.getNetworkId()));
                        }
                        openFluxControllerForm(player, controllerBlockKey);
                    },
                    () -> openFluxControllerForm(player, controllerBlockKey)
            ));
        }

        return support.sendSimpleForm(player, "§8§lSFU 終端 §7| §c§l通量總控制台", content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private boolean openUnboundControllerForm(Player player, FluxEnergyManager mgr, FluxNode ctrlNode) {
        String content = "§7此通量總控制台尚未綁定網路。\n§8你可以建立新網路，或接管下方尚未放置總控制台的既有網路。";
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§a§l＋ 建立新無線電力網路§r\n§8建立後立即綁定並啟用");
        actions.add(() -> support.sendCustomInputForm(
                player,
                "§8§lSFU 終端 §7| §a§l建立無線電力網路",
                "請輸入新無線電力網路名稱（最多 24 字）：",
                "例如：主基地紅網",
                "",
                input -> {
                    feedback(player, mgr.createNetworkAndBindController(player, ctrlNode, input));
                    openFluxControllerForm(player, ctrlNode.getBlockKey());
                },
                () -> openFluxControllerForm(player, ctrlNode.getBlockKey())
        ));

        for (FluxNetwork candidate : mgr.getBindableNetworksForNode(player, FluxNodeType.CONTROLLER)) {
            buttons.add(candidate.getColoredName().replace('&', '§') + " §8[待接管]§r\n§8緩衝 "
                    + FluxModels.formatEnergy(candidate.getBufferEnergy())
                    + " · " + mgr.countNonControllerNodes(candidate.getNetworkId()) + " 節點");
            actions.add(() -> {
                feedback(player, mgr.bindControllerToNetwork(player, ctrlNode, candidate.getNetworkId()));
                openFluxControllerForm(player, ctrlNode.getBlockKey());
            });
        }

        return support.sendSimpleForm(player, "§8§lSFU 終端 §7| §c§l通量總控制台 §7· §c§l綁定", content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private void openControllerNodesForm(Player player, FluxEnergyManager mgr, String controllerKey, FluxNetwork net) {
        List<FluxNode> nodes = new ArrayList<>();
        for (FluxNode n : mgr.getNodesInNetwork(net.getNetworkId(), null)) {
            if (n.getNodeType() != FluxNodeType.CONTROLLER) nodes.add(n);
        }
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (FluxNode node : nodes) {
            boolean loaded = mgr.isNodeChunkLoaded(node);
            String typeTag = node.getNodeType() == FluxNodeType.PLUG ? "§a[輸入]" : "§b[輸出]";
            buttons.add(typeTag + " §f" + node.getLabel() + "§r\n§8"
                    + (loaded ? "在線" : "未載入") + " · " + FluxModels.formatRate(node.getTransferJPerSec())
                    + " · 優先 " + node.getPriority() + (node.isLoopWarning() ? " §c[迴路警告]" : ""));
            actions.add(() -> openFluxNodeForm(player, node.getBlockKey()));
        }
        buttons.add("§7« 返回總控制台");
        actions.add(() -> openFluxControllerForm(player, controllerKey));

        support.sendSimpleForm(player, "§8§lSFU 終端 §7| §b§l網路節點清單",
                "§7共 " + nodes.size() + " 個節點，點擊可進入單節點設定：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private void openMembersForm(Player player, FluxEnergyManager mgr, String controllerKey, FluxNetwork net) {
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§a§l＋ 新增授權成員§r\n§8輸入玩家名稱加入授權清單");
        actions.add(() -> support.sendCustomInputForm(
                player,
                "§8§lSFU 終端 §7| §a§l新增授權成員",
                "請輸入玩家 ID：",
                "玩家名稱",
                "",
                input -> {
                    feedback(player, mgr.addAuthorizedMemberByName(player, net.getNetworkId(), input));
                    openMembersForm(player, mgr, controllerKey, net);
                },
                () -> openMembersForm(player, mgr, controllerKey, net)
        ));

        for (UUID memberUuid : net.getAuthorizedMembersView()) {
            OfflinePlayer off = Bukkit.getOfflinePlayer(memberUuid);
            String name = (off.getName() != null && !off.getName().isBlank()) ? off.getName() : memberUuid.toString().substring(0, 8);
            buttons.add("§e" + name + "§r\n§c點擊移除此成員授權");
            actions.add(() -> {
                feedback(player, mgr.removeAuthorizedMember(player, net.getNetworkId(), memberUuid));
                openMembersForm(player, mgr, controllerKey, net);
            });
        }

        buttons.add("§7« 返回總控制台");
        actions.add(() -> openFluxControllerForm(player, controllerKey));

        support.sendSimpleForm(player, "§8§lSFU 終端 §7| §e§l授權成員管理",
                "§7目前共 " + net.getAuthorizedMembersView().size() + " 位授權成員：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    boolean openFluxNodeForm(Player player, String nodeBlockKey) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }
        FluxNode node = mgr.getNodeByKey(nodeBlockKey);
        if (node == null || node.getNodeType() == FluxNodeType.CONTROLLER) {
            return false;
        }

        FluxNetwork net = (node.getNetworkId() != null) ? mgr.getNetwork(node.getNetworkId()) : null;
        boolean canEdit = mgr.canEditNode(player, node);
        int effLimit = FluxAllocationEngine.resolveEffectiveLimit(node.getTransferLimit(), mgr.getMaxTransferPerTick());

        String content = "§7節點：§f" + node.getLabel() + " §8(" + node.getNodeType().shortName() + ")"
                + "\n§7綁定網路：" + (net != null ? net.getColoredName().replace('&', '§') : "§c未綁定")
                + "\n§7即時流量：§b" + FluxModels.formatRate(node.getTransferJPerSec())
                + " §8｜ §7優先級：§e" + node.getPriority()
                + "\n§7單 tick 上限：§f" + (node.getTransferLimit() <= 0 ? "封頂 (" + effLimit + ")" : node.getTransferLimit() + " J/tick")
                + (node.isLoopWarning() ? "\n§c⚠ 同能源網回流迴路警告，已自動暫停！" : "");

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        buttons.add("§b§l[切換綁定網路]§r\n§8選擇或切換此節點所屬網路");
        actions.add(() -> openNodeNetworkPickerForm(player, mgr, node));

        if (canEdit) {
            buttons.add((node.isEnabled() ? "§a§l[狀態] 啟用中" : "§7§l[狀態] 已停用") + "§r\n§8點擊切換啟停");
            actions.add(() -> {
                feedback(player, mgr.toggleNodeEnabled(player, node));
                openFluxNodeForm(player, nodeBlockKey);
            });

            buttons.add("§e§l[傳輸上限] 輪替檔位§r\n§8目前等效 " + FluxModels.formatRate(effLimit * 2.0));
            actions.add(() -> {
                feedback(player, mgr.cycleNodeTransferLimit(player, node));
                openFluxNodeForm(player, nodeBlockKey);
            });

            buttons.add("§a§l[優先級 +10]§r\n§8提高收電／供電順位（目前 " + node.getPriority() + "）");
            actions.add(() -> {
                feedback(player, mgr.adjustNodePriority(player, node, 10));
                openFluxNodeForm(player, nodeBlockKey);
            });

            buttons.add("§c§l[優先級 -10]§r\n§8降低收電／供電順位（目前 " + node.getPriority() + "）");
            actions.add(() -> {
                feedback(player, mgr.adjustNodePriority(player, node, -10));
                openFluxNodeForm(player, nodeBlockKey);
            });

            buttons.add("§f§l[重新命名]§r\n§8更改此節點顯示標籤");
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§8§lSFU 終端 §7| §f§l重新命名節點",
                    "請輸入節點標籤（最多 28 字）：",
                    node.getLabel(),
                    node.getLabel(),
                    input -> {
                        feedback(player, mgr.renameNode(player, node, input));
                        openFluxNodeForm(player, nodeBlockKey);
                    },
                    () -> openFluxNodeForm(player, nodeBlockKey)
            ));

            if (net != null) {
                buttons.add("§6§l[解除網路綁定]§r\n§8移出目前無線電力網路");
                actions.add(() -> {
                    feedback(player, mgr.unbindNode(player, nodeBlockKey));
                    openFluxNodeForm(player, nodeBlockKey);
                });
            }
        }

        return support.sendSimpleForm(player, "§8§lSFU 終端 §7| §b§l通量節點設定", content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private void openNodeNetworkPickerForm(Player player, FluxEnergyManager mgr, FluxNode node) {
        List<FluxNetwork> candidates = mgr.getBindableNetworksForNode(player, node.getNodeType());
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (FluxNetwork candidate : candidates) {
            boolean hasAccess = mgr.canAccessNetwork(player, candidate);
            boolean needsPwd = !hasAccess && candidate.getAccessMode() == FluxAccessMode.PASSWORD;
            buttons.add(candidate.getColoredName().replace('&', '§') + "§r\n§8擁有者 " + candidate.getOwnerName()
                    + (needsPwd ? " · 需輸入密碼" : " · 點擊直接綁定"));
            actions.add(() -> {
                if (needsPwd) {
                    support.sendCustomInputForm(
                            player,
                            "§8§lSFU 終端 §7| §e§l輸入網路密碼",
                            "請輸入「" + candidate.getName() + "」的加入密碼：",
                            "輸入密碼...",
                            "",
                            pwd -> {
                                feedback(player, mgr.bindNodeToNetwork(player, node, candidate.getNetworkId(), pwd));
                                openFluxNodeForm(player, node.getBlockKey());
                            },
                            () -> openFluxNodeForm(player, node.getBlockKey())
                    );
                } else {
                    feedback(player, mgr.bindNodeToNetwork(player, node, candidate.getNetworkId(), null));
                    openFluxNodeForm(player, node.getBlockKey());
                }
            });
        }
        buttons.add("§7« 返回節點設定");
        actions.add(() -> openFluxNodeForm(player, node.getBlockKey()));

        support.sendSimpleForm(player, "§8§lSFU 終端 §7| §b§l選擇無線電力網路",
                candidates.isEmpty() ? "§7目前沒有可綁定的網路，請先放置並建立通量總控制台。" : "§7請選擇要綁定的無線電力網路：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    boolean openFluxRemoteOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        FluxEnergyManager mgr = plugin.getFluxEnergyManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }
        List<FluxNetwork> accessible = mgr.getAccessibleNetworks(player);
        String content = accessible.isEmpty()
                ? "§7目前沒有可檢視的無線電力網路。\n§8請先在 Slimefun 指南「通量無線電力」合成並放置通量總控制台建立網路！"
                : "§7共可檢視 §e" + accessible.size() + " §7條無線電力網路\n§8點擊網路可遠端查看流量、在線節點、緊急開關與遠端解綁。";

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (FluxNetwork net : accessible) {
            NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
            FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(net.getNetworkId());
            buttons.add(net.getColoredName().replace('&', '§') + " " + state.badge().replace('&', '§') + "§r\n§8"
                    + FluxModels.formatEnergy(net.getBufferEnergy()) + " · +"
                    + FluxModels.formatRate(net.getInputJPerSec()) + " / -"
                    + FluxModels.formatRate(net.getOutputJPerSec())
                    + " · 在線 " + (counts.plugsLoaded() + counts.pointsLoaded()) + "/" + (counts.plugsTotal() + counts.pointsTotal()));
            actions.add(() -> openFluxRemoteDetailForm(player, mgr, net.getNetworkId()));
        }

        buttons.add("§7« 返回黏液科技分類");
        actions.add(() -> {
            support.playClickSound(player);
            manager.openCategoryForm(player, MainMenu.Category.SLIMEFUN);
        });

        return support.sendSimpleForm(player, "§8§lSFU 終端 §7| §c§l通量遠端監控", content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private void openFluxRemoteDetailForm(Player player, FluxEnergyManager mgr, UUID networkId) {
        FluxNetwork net = mgr.getNetwork(networkId);
        if (net == null || !mgr.canAccessNetwork(player, net)) {
            openFluxRemoteOverviewForm(player);
            return;
        }
        boolean isManager = mgr.canManageNetwork(player, net);
        NetworkRuntimeState state = mgr.evaluateRuntimeState(net);
        FluxEnergyManager.NodeOnlineCounts counts = mgr.countLoadedNodes(networkId);

        String content = "§7網路：" + net.getColoredName().replace('&', '§')
                + "\n§7狀態：" + state.badge().replace('&', '§')
                + "\n§7緩衝池：§b" + FluxModels.formatEnergy(net.getBufferEnergy())
                + " §8/ §f" + FluxModels.formatEnergy(mgr.getNetworkBufferCapacity())
                + "\n§7即時流量：§a+" + FluxModels.formatRate(net.getInputJPerSec())
                + " §8/ §c-" + FluxModels.formatRate(net.getOutputJPerSec())
                + "\n§7在線節點：§a輸入 " + counts.plugsLoaded() + "/" + counts.plugsTotal()
                + " §8｜ §b輸出 " + counts.pointsLoaded() + "/" + counts.pointsTotal();

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (isManager) {
            buttons.add((net.isControllerEnabled() ? "§a§l[遠端緊急開關] 運作中" : "§c§l[遠端緊急開關] 已暫停") + "§r\n§8點擊立即切換總開關");
            actions.add(() -> {
                feedback(player, mgr.toggleNetworkEnabled(player, networkId));
                openFluxRemoteDetailForm(player, mgr, networkId);
            });
        }

        for (FluxNode node : mgr.getNodesInNetwork(networkId, null)) {
            if (node.getNodeType() == FluxNodeType.CONTROLLER) continue;
            boolean loaded = mgr.isNodeChunkLoaded(node);
            String tag = node.getNodeType() == FluxNodeType.PLUG ? "§a[輸入]" : "§b[輸出]";
            buttons.add(tag + " §f" + node.getLabel() + "§r\n§8"
                    + (loaded ? "已載入" : "未載入") + " · " + FluxModels.formatRate(node.getTransferJPerSec())
                    + (isManager ? " · 點擊遠端解綁" : ""));
            actions.add(() -> {
                if (!isManager) {
                    openFluxRemoteDetailForm(player, mgr, networkId);
                    return;
                }
                support.sendModalForm(
                        player,
                        "§e§l確認遠端解綁節點",
                        "確定要將節點「" + node.getLabel() + "」(" + node.getWorldName() + " "
                                + node.getX() + "," + node.getY() + "," + node.getZ() + ") 從網路解除綁定嗎？",
                        "§c確認遠端解綁",
                        "§7取消",
                        confirmed -> {
                            if (Boolean.TRUE.equals(confirmed)) {
                                feedback(player, mgr.unbindNode(player, node.getBlockKey()));
                            }
                            openFluxRemoteDetailForm(player, mgr, networkId);
                        },
                        () -> openFluxRemoteDetailForm(player, mgr, networkId)
                );
            });
        }

        buttons.add("§7« 返回網路清單");
        actions.add(() -> openFluxRemoteOverviewForm(player));

        support.sendSimpleForm(player, "§8§lSFU 終端 §7| §c§l遠端監控 §7· §c§l" + net.getName(), content, buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) actions.get(idx).run();
                }, null);
    }

    private void feedback(Player player, ServiceResult res) {
        if (res.status() == ServiceResult.Status.SUCCESS) {
            support.playSuccessSound(player);
        } else {
            support.playErrorSound(player);
        }
        BaseMenu.sendResult(plugin, player, res);
    }
}
