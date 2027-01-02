package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.conveyor.ConveyorManager;
import com.kubryan.sfutilitybridge.conveyor.ConveyorManager.PlacementSession;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltSpeed;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.BeltVisualState;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.ConveyorBelt;
import com.kubryan.sfutilitybridge.conveyor.ConveyorModels.OpResult;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 基岩版（Floodgate / Cumulus）視覺輸送帶原生表單：
 * <ul>
 *     <li>全程免潛行右鍵：手持「視覺輸送帶捲」點擊任意 Slimefun 物流節點即彈出對應表單，並支援「連續加點模式」。</li>
 *     <li>提供總覽清單（斷線條目置頂標紅＋一鍵清理確認）、單條管理控制台與二次確認刪除。</li>
 * </ul>
 */
final class BedrockConveyorForm {

    private final BedrockFormSupport support;

    BedrockConveyorForm(BedrockFormSupport support) {
        this.support = support;
    }

    /** 點擊 Slimefun 物流節點時開啟鋪設／端點管理分流表單。 */
    boolean openNodeInteractForm(Player player, Block clicked) {
        ConveyorManager manager = support.getPlugin().getConveyorManager();
        if (manager == null || clicked == null || !support.isAvailableFor(player)) {
            return false;
        }
        String nodeId = BlockStorage.checkID(clicked);
        PlacementSession session = manager.getPlacementSession(player.getUniqueId());
        List<ConveyorBelt> endpointBelts = manager.getRepository()
                .findByEndpoint(clicked.getWorld().getName(), clicked.getX(), clicked.getY(), clicked.getZ())
                .stream()
                .filter(b -> manager.canManageBelt(player, b))
                .toList();

        String nodeLabel = switch (nodeId == null ? "" : nodeId) {
            case ConveyorManager.NODE_INPUT_ID -> "物流輸入節點（起點）";
            case ConveyorManager.NODE_CONNECTOR_ID -> "物流連接節點（中繼轉角）";
            case ConveyorManager.NODE_OUTPUT_ID -> "物流輸出節點（終點）";
            case ConveyorManager.NODE_OUTPUT_ADV_ID -> "進階物流輸出節點（終點）";
            default -> "Slimefun 物流節點";
        };
        int freq = ConveyorManager.readNodeFrequency(clicked.getLocation());

        StringBuilder content = new StringBuilder();
        content.append("§7節點類型：§f").append(nodeLabel).append("\n")
                .append("§7座標：§f").append(clicked.getX()).append(", ").append(clicked.getY()).append(", ").append(clicked.getZ());
        if (!ConveyorManager.NODE_CONNECTOR_ID.equals(nodeId)) {
            content.append(" §8｜ §7頻道：§b#").append(freq).append(" ").append(ConveyorModels.channelColorLabel(freq));
        }
        content.append("\n");
        if (session != null) {
            content.append("§a目前鋪設中：§f起點 (").append(session.inputNode().formatShort())
                    .append(") → 已加 ").append(session.relayNodes().size()).append(" 個中繼點\n")
                    .append("§7連續加點模式：").append(session.isContinuousMode() ? "§a開啟中" : "§7關閉");
        } else {
            content.append("§7目前狀態：尚未開始鋪設");
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 依節點類型與鋪設狀態提供主操作按鈕
        if (session == null) {
            if (ConveyorManager.NODE_INPUT_ID.equals(nodeId)) {
                buttons.add("§a§l設為起點（開始建立新輸送帶）");
                actions.add(() -> {
                    OpResult<PlacementSession> res = manager.beginSessionAtInput(player, clicked);
                    sendResult(player, res);
                });
            }
        } else {
            if (ConveyorManager.NODE_CONNECTOR_ID.equals(nodeId)) {
                buttons.add("§b§l新增為中繼轉角");
                actions.add(() -> {
                    OpResult<PlacementSession> res = manager.addRelayNode(player, clicked);
                    sendResult(player, res);
                });
            } else if (ConveyorManager.NODE_OUTPUT_ID.equals(nodeId) || ConveyorManager.NODE_OUTPUT_ADV_ID.equals(nodeId)) {
                buttons.add("§a§l設為終點並完成建立");
                actions.add(() -> {
                    OpResult<ConveyorBelt> res = manager.finishSessionAtOutput(player, clicked);
                    sendResult(player, res);
                });
            }

            buttons.add(session.isContinuousMode()
                    ? "§e關閉連續加點模式\n§8改回每步由表單確認"
                    : "§a開啟連續加點模式\n§8後續點擊中繼點直接加入、點輸出點自動完成");
            actions.add(() -> {
                session.setContinuousMode(!session.isContinuousMode());
                player.sendMessage(BaseMenu.colorizeItemText(session.isContinuousMode()
                        ? "&a[視覺輸送帶] 已開啟連續加點模式！點擊中繼節點直接加入，點擊空氣可隨時叫回表單。"
                        : "&e[視覺輸送帶] 已關閉連續加點模式。"));
            });

            buttons.add("§6撤銷上一點");
            actions.add(() -> {
                OpResult<String> res = manager.undoLastRelay(player);
                sendResult(player, res);
            });

            buttons.add("§c取消目前鋪設");
            actions.add(() -> manager.cancelPlacementSession(player, true));
        }

        // 2. 若該節點已有既有輸送帶，提供「管理此輸送帶」入口
        if (endpointBelts.size() == 1) {
            ConveyorBelt b = endpointBelts.get(0);
            buttons.add("§e§l管理此輸送帶\n§8頻道 #" + b.cargoFrequency() + " · " + manager.getState(b.id()).label());
            actions.add(() -> openDetailForm(player, b.id()));
        } else if (endpointBelts.size() > 1) {
            buttons.add("§e§l管理此端點的輸送帶（" + endpointBelts.size() + " 條）");
            actions.add(() -> openFilteredListForm(player, endpointBelts));
        }

        buttons.add("§7開啟我的全部輸送帶清單");
        actions.add(() -> openListForm(player));

        return support.sendSimpleForm(
                player,
                "§6視覺輸送帶鋪設與管理",
                content.toString(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    /** 連續加點模式下點擊空氣叫回的控制表單。 */
    boolean openSessionControlForm(Player player) {
        ConveyorManager manager = support.getPlugin().getConveyorManager();
        if (manager == null || !support.isAvailableFor(player)) {
            return false;
        }
        PlacementSession session = manager.getPlacementSession(player.getUniqueId());
        if (session == null) {
            return false;
        }

        String content = "§7起點：§f" + session.inputNode().formatShort()
                + " §8｜ §7頻道：§b#" + session.cargoFrequency() + "\n"
                + "§7已加入中繼轉角：§f" + session.relayNodes().size() + " 個\n"
                + "§7連續加點模式：" + (session.isContinuousMode() ? "§a開啟中" : "§7關閉");

        List<String> buttons = List.of(
                session.isContinuousMode() ? "§e關閉連續加點模式" : "§a開啟連續加點模式",
                "§6撤銷上一點",
                "§c取消本次鋪設"
        );
        return support.sendSimpleForm(
                player,
                "§6視覺輸送帶鋪設控制",
                content,
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    if (idx == 0) {
                        session.setContinuousMode(!session.isContinuousMode());
                        player.sendMessage(BaseMenu.colorizeItemText(session.isContinuousMode()
                                ? "&a[視覺輸送帶] 已開啟連續加點模式。"
                                : "&e[視覺輸送帶] 已關閉連續加點模式。"));
                    } else if (idx == 1) {
                        sendResult(player, manager.undoLastRelay(player));
                    } else if (idx == 2) {
                        manager.cancelPlacementSession(player, true);
                    }
                },
                null
        );
    }

    /** 開啟個人視覺輸送帶總覽清單表單。 */
    boolean openListForm(Player player) {
        ConveyorManager manager = support.getPlugin().getConveyorManager();
        if (manager == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<ConveyorBelt> belts = manager.listPlayerBeltsSorted(player);
        return openBeltListInternal(player, manager, belts, true);
    }

    private boolean openFilteredListForm(Player player, List<ConveyorBelt> belts) {
        ConveyorManager manager = support.getPlugin().getConveyorManager();
        if (manager == null || !support.isAvailableFor(player)) {
            return false;
        }
        return openBeltListInternal(player, manager, belts, false);
    }

    private boolean openBeltListInternal(
            Player player,
            ConveyorManager manager,
            List<ConveyorBelt> belts,
            boolean showPersonalControls
    ) {
        int owned = manager.getRepository().countByOwner(player.getUniqueId());
        int maxAllowed = manager.getConfig().maxPerPlayer();
        boolean bypass = player.isOp() || player.hasPermission(ConveyorManager.BYPASS_PERMISSION);
        int disconnectedCount = manager.countDisconnectedFor(player.getUniqueId());
        boolean visible = manager.isVisibleFor(player);

        StringBuilder content = new StringBuilder();
        content.append("§7名下輸送帶：§f").append(owned).append(" / ").append(bypass ? "∞" : maxAllowed)
                .append(" §8｜ §7個人顯示：").append(visible ? "§a顯示中" : "§7已隱藏").append("\n")
                .append("§8100% 純視覺只讀；同材質同光澤之細部附魔／PDC 差異合併顯示。");

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (showPersonalControls) {
            buttons.add(visible
                    ? "§a個人視覺動畫：顯示中\n§8點擊隱藏所有視覺輸送帶"
                    : "§7個人視覺動畫：已隱藏\n§8點擊恢復顯示視覺輸送帶");
            actions.add(() -> {
                boolean next = manager.toggleVisibleFor(player);
                player.sendMessage(BaseMenu.colorizeItemText(next
                        ? "&a[視覺輸送帶] 已開啟個人視覺輸送帶動畫顯示。"
                        : "&e[視覺輸送帶] 已隱藏個人視覺輸送帶動畫。"));
                openListForm(player);
            });

            if (disconnectedCount > 0) {
                buttons.add("§c§l一鍵清理全部斷線條目（" + disconnectedCount + " 條）\n§8不影響任何真實方塊與物品");
                actions.add(() -> support.openConfirmDeleteModal(
                        player,
                        "§c確認清理斷線輸送帶",
                        "確定要一次清除你名下全部 §c" + disconnectedCount + " 條§r「物流斷線」視覺輸送帶紀錄嗎？\n§a（絕不會影響原本的 Slimefun 節點或箱子物品）",
                        () -> {
                            int cleaned = manager.cleanupDisconnectedForPlayer(player);
                            player.sendMessage(BaseMenu.colorizeItemText("&a[視覺輸送帶] 已清理 " + cleaned + " 條斷線紀錄。"));
                            openListForm(player);
                        },
                        () -> openListForm(player)
                ));
            }
        }

        for (ConveyorBelt belt : belts) {
            BeltVisualState state = manager.getState(belt.id());
            int flow = manager.getRecentMinuteFlow(belt.id());
            String prefix = (state == BeltVisualState.CARGO_DISCONNECTED) ? "§c[斷線] " : state.sectionColor();
            buttons.add(prefix + "頻道 #" + belt.cargoFrequency() + " " + ConveyorModels.channelColorLabel(belt.cargoFrequency())
                    + " §7(" + state.label() + ")\n§8"
                    + belt.inputNode().formatShort() + " → " + belt.outputNode().formatShort() + " · 近1分:" + flow);
            actions.add(() -> openDetailForm(player, belt.id()));
        }

        if (belts.isEmpty()) {
            buttons.add("§7尚無輸送帶（點擊返回）");
            actions.add(() -> {});
        }

        return support.sendSimpleForm(
                player,
                showPersonalControls ? "§6視覺輸送帶控制台" : "§6端點關聯輸送帶",
                content.toString(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    /** 開啟單條輸送帶設定面板表單（含二次確認刪除）。 */
    boolean openDetailForm(Player player, String beltId) {
        ConveyorManager manager = support.getPlugin().getConveyorManager();
        if (manager == null || !support.isAvailableFor(player)) {
            return false;
        }
        Optional<ConveyorBelt> opt = manager.getRepository().getById(beltId);
        if (opt.isEmpty()) {
            return openListForm(player);
        }
        ConveyorBelt belt = opt.get();
        BeltVisualState state = manager.getState(belt.id());
        BeltSpeed speed = BeltSpeed.nearest(belt.speedBlocksPerSec());
        int flow = manager.getRecentMinuteFlow(belt.id());
        double length = manager.getBeltLength(belt);

        StringBuilder content = new StringBuilder();
        content.append("§7狀態：").append(state.sectionColor()).append(state.label())
                .append(" §8｜ §7頻道：§b#").append(belt.cargoFrequency()).append(" ")
                .append(ConveyorModels.channelColorLabel(belt.cargoFrequency())).append("\n")
                .append("§7起點：§f").append(belt.inputNode().formatShort())
                .append(" §7→ 終點：§f").append(belt.outputNode().formatShort()).append("\n")
                .append("§7全長：§f").append(String.format(Locale.ROOT, "%.1f", length))
                .append(" 格 §8｜ §7中繼：§f").append(belt.relayNodes().size())
                .append(" 個 §8｜ §7近 1 分流量：§b").append(flow).append(" 件");
        if (state == BeltVisualState.BUDGET_DEGRADED) {
            content.append("\n§6⚠ 已達全服顯示上限：暫降級僅顯示底板");
        }

        List<String> buttons = List.of(
                "§b偵測模式：" + belt.detectMode().displayName() + "\n§8點擊循環切換",
                "§6外觀主題：" + belt.theme().displayName() + "\n§8點擊循環 4 套外觀",
                "§e滑動速度：" + speed.label() + "\n§8點擊切換慢／標準／高速",
                belt.enabled() ? "§a目前啟用中（點擊暫停）" : "§e目前暫停中（點擊啟用）",
                "§d高亮標示起點／中繼／終點（5 秒粒子）",
                "§c§l刪除此視覺輸送帶\n§8不影響原本的 Slimefun 物流節點與容器",
                "§7◀ 返回輸送帶清單"
        );

        return support.sendSimpleForm(
                player,
                "§6單條輸送帶設定",
                content.toString(),
                buttons,
                idx -> {
                    if (idx == null) return;
                    support.playClickSound(player);
                    switch (idx) {
                        case 0 -> {
                            sendResultIfError(player, manager.cycleDetectMode(player, beltId));
                            openDetailForm(player, beltId);
                        }
                        case 1 -> {
                            sendResultIfError(player, manager.cycleTheme(player, beltId));
                            openDetailForm(player, beltId);
                        }
                        case 2 -> {
                            sendResultIfError(player, manager.cycleSpeed(player, beltId));
                            openDetailForm(player, beltId);
                        }
                        case 3 -> {
                            sendResultIfError(player, manager.toggleBeltEnabled(player, beltId));
                            openDetailForm(player, beltId);
                        }
                        case 4 -> {
                            manager.getRenderer().highlightBelt(player, belt);
                            player.sendMessage(BaseMenu.colorizeItemText("&d[視覺輸送帶] 已發送 5 秒節點粒子高亮提示。"));
                        }
                        case 5 -> support.openConfirmDeleteModal(
                                player,
                                "§c確認刪除視覺輸送帶",
                                "確定要刪除這條頻道 §b#" + belt.cargoFrequency() + " §r的視覺輸送帶嗎？\n§a（絕不會影響原本的 Slimefun 物流節點與容器）",
                                () -> {
                                    OpResult<ConveyorBelt> res = manager.deleteBelt(player, beltId);
                                    sendResult(player, res);
                                    openListForm(player);
                                },
                                () -> openDetailForm(player, beltId)
                        );
                        case 6 -> openListForm(player);
                        default -> {
                        }
                    }
                },
                null
        );
    }

    private void sendResult(Player player, OpResult<?> res) {
        if (res.success()) {
            support.playSuccessSound(player);
            player.sendMessage(BaseMenu.colorizeItemText("&a[視覺輸送帶] " + res.message()));
        } else {
            support.playErrorSound(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] " + res.message()));
        }
    }

    private void sendResultIfError(Player player, OpResult<?> res) {
        if (!res.success()) {
            support.playErrorSound(player);
            player.sendMessage(BaseMenu.colorizeItemText("&c[視覺輸送帶] " + res.message()));
        }
    }
}
