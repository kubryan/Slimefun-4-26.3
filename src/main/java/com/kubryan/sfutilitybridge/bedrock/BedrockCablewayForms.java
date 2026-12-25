package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayManager;
import com.kubryan.sfutilitybridge.cableway.CablewayMenu;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CableStyle;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.DispatchMode;
import com.kubryan.sfutilitybridge.cableway.CablewaySplineMath;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 空中纜車（Aerial Cableway）基岩版 Floodgate 原生表單控制台。
 */
final class BedrockCablewayForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockCablewayForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openCablewayForm(Player player, UUID lineId, int currentStationIdx) {
        if (!support.isAvailableFor(player)) return false;
        CablewayManager mgr = plugin.getCablewayManager();
        if (mgr == null || !mgr.isFeatureEnabled()) return false;
        CablewayLine line = mgr.getLine(lineId);
        if (line == null) return false;

        String stationName = (currentStationIdx >= 0 && currentStationIdx < line.nodes().size())
                ? line.nodes().get(currentStationIdx).stationName()
                : line.name();
        double totalLen = line.totalArcLength();
        int charge = mgr.getLineTotalStationCharge(line);
        boolean isManager = mgr.canManageLine(player, line);

        String content = "§7路線：§f" + line.name() + " §8(" + (line.isLoop() ? "環線" : "往返") + "｜" + Math.round(totalLen) + "m)"
                + "\n§7目前車站：§b" + stationName
                + "\n§7車站儲電：§b" + String.format(Locale.ROOT, "%,d", charge) + " J §8(基礎免費｜接電 2×)"
                + "\n§7客運車廂：" + (line.isPassengerCarMounted() ? "§a✔ " + line.carTheme().displayName() : "§c✘ 未掛載")
                + "\n§7貨運吊籃：" + (line.isCargoBasketMounted()
                ? BedrockFormSupport.toBedrockSafeText(line.cargoRuntime().phase().badge().replace("&", "§"))
                + " §7(" + line.cargoRuntime().countNonEmptyStacks() + "/27)"
                : "§8未掛載");

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        // 1. 直接登車前往各目標站
        if (line.isPassengerCarMounted()) {
            double myDist = line.distanceOfNode(currentStationIdx);
            for (int sIdx : line.getStationIndices()) {
                if (sIdx == currentStationIdx) continue;
                CablewayNode target = line.nodes().get(sIdx);
                double dist = CablewaySplineMath.computeTravelPlan(
                        myDist, line.distanceOfNode(sIdx), totalLen, line.isLoop(), 0).travelDistance();
                int eta = CablewaySplineMath.estimateTripSeconds(dist, mgr.getBaseSpeed());
                buttons.add("§b§l[上車] 前往：" + target.stationName() + "§r\n§8距離 " + Math.round(dist) + "m · 約 " + eta + " 秒（支援 4 人共乘）");
                actions.add(() -> mgr.requestBoardOrCall(player, line, currentStationIdx, sIdx));
            }
            buttons.add("§e§l[叫車] 呼叫車廂進站§r\n§8若車廂在別站可立即呼叫過來");
            actions.add(() -> mgr.requestBoardOrCall(player, line, currentStationIdx, -1));
        }

        // 2. 貨運吊籃介面（僅站主／管理員可進入存取，杜絕公開路線遭路人偷取）
        if (line.isCargoBasketMounted() && isManager) {
            buttons.add("§6§l[貨運] 開啟 27 格貨運吊籃介面§r\n§8查看進度、存取物資與切換雙向／自動排程");
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                support.playClickSound(player);
                new CablewayMenu(plugin, mgr, player, lineId, currentStationIdx, true).open();
            });
        }

        // 3. 站主管理按鈕（每次回呼重新查詢 live line，杜絕 Stale Reference 雙重拆線／卸載刷物）
        if (isManager) {
            buttons.add(line.isPassengerCarMounted() ? "§e[車廂] 卸下觀光纜車車廂" : "§a[車廂] 掛載觀光纜車車廂");
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null) return;
                if (fresh.isPassengerCarMounted()) mgr.unmountPassengerCar(player, fresh);
                else mgr.mountPassengerCarFromHand(player, fresh, false);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add(line.isCargoBasketMounted() ? "§e[貨運] 卸下貨運吊籃車廂" : "§6[貨運] 掛載貨運吊籃車廂");
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null) return;
                if (fresh.isCargoBasketMounted()) mgr.unmountCargoBasket(player, fresh);
                else mgr.mountCargoBasketFromHand(player, fresh, false);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§d[外觀] 切換車廂主題：§f" + line.carTheme().displayName());
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                fresh.setCarTheme(fresh.carTheme().next());
                mgr.saveAllAsync();
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§b[調度] 切換模式：§f" + line.dispatchMode().displayName());
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                fresh.setDispatchMode(fresh.dispatchMode() == DispatchMode.ON_DEMAND ? DispatchMode.SHUTTLE_LOOP : DispatchMode.ON_DEMAND);
                mgr.saveAllAsync();
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§7[鋼索] 切換弧度：§f" + line.cableStyle().displayName());
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                fresh.setCableStyle(fresh.cableStyle() == CableStyle.CATENARY ? CableStyle.STRAIGHT : CableStyle.CATENARY);
                mgr.rebuildWireForLine(fresh);
                mgr.saveAllAsync();
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§b[超頻] 2× 超頻加速：§f" + (line.isOverclockEnabled() ? "§a開啟" : "§7關閉"));
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                fresh.setOverclockEnabled(!fresh.isOverclockEnabled());
                mgr.saveAllAsync();
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§a[權限] 搭乘權限：§f" + line.accessPolicy().displayName());
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                fresh.setAccessPolicy(fresh.accessPolicy().next());
                mgr.saveAllAsync();
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§d[音樂] 路線 BGM：§f" + (line.bgmTrackId() != null ? line.bgmTrackId() : "無"));
            actions.add(() -> {
                CablewayLine fresh = mgr.getLine(lineId);
                if (fresh == null || !mgr.canManageLine(player, fresh)) return;
                var music = plugin.getMusicModule();
                if (music != null && music.isEnabled()) {
                    var tracks = new ArrayList<>(music.getLibrary().all());
                    if (!tracks.isEmpty()) {
                        int idx = -1;
                        if (fresh.bgmTrackId() != null) {
                            for (int i = 0; i < tracks.size(); i++) {
                                if (tracks.get(i).id().equalsIgnoreCase(fresh.bgmTrackId())) {
                                    idx = i;
                                    break;
                                }
                            }
                        }
                        if (idx == tracks.size() - 1) {
                            fresh.setBgmTrackId(null);
                        } else {
                            fresh.setBgmTrackId(tracks.get(idx + 1).id());
                        }
                        mgr.saveAllAsync();
                    }
                }
                support.playClickSound(player);
                openCablewayForm(player, lineId, currentStationIdx);
            });

            buttons.add("§e[改名] 修改目前車站站名");
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§e§l修改車站站名",
                    "輸入新的車站名稱：",
                    stationName,
                    stationName,
                    input -> {
                        CablewayLine fresh = mgr.getLine(lineId);
                        if (fresh == null || !mgr.canManageLine(player, fresh)) {
                            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此路線已被拆除。"));
                            return;
                        }
                        if (input != null && !input.trim().isEmpty() && input.trim().length() <= 24
                                && currentStationIdx >= 0 && currentStationIdx < fresh.nodes().size()) {
                            fresh.nodes().set(currentStationIdx, fresh.nodes().get(currentStationIdx).withStationName(input.trim()));
                            fresh.markDirty();
                            mgr.saveAllAsync();
                            player.sendMessage(BaseMenu.colorizeItemText("&a[空中纜車] 已更新站名為：&f" + input.trim()));
                        }
                        openCablewayForm(player, lineId, currentStationIdx);
                    },
                    () -> openCablewayForm(player, lineId, currentStationIdx)
            ));

            buttons.add("§e[路線名] 修改整條路線名稱");
            actions.add(() -> support.sendCustomInputForm(
                    player,
                    "§e§l修改纜車路線名稱",
                    "輸入新的路線名稱：",
                    line.name(),
                    line.name(),
                    input -> {
                        CablewayLine fresh = mgr.getLine(lineId);
                        if (fresh == null || !mgr.canManageLine(player, fresh)) {
                            player.sendMessage(BaseMenu.colorizeItemText("&e[空中纜車] 此路線已被拆除。"));
                            return;
                        }
                        if (input != null && !input.trim().isEmpty() && input.trim().length() <= 24) {
                            fresh.setName(input.trim());
                            mgr.saveAllAsync();
                            player.sendMessage(BaseMenu.colorizeItemText("&a[空中纜車] 已更新路線名稱為：&f" + input.trim()));
                        }
                        openCablewayForm(player, lineId, currentStationIdx);
                    },
                    () -> openCablewayForm(player, lineId, currentStationIdx)
            ));

            buttons.add("§c[拆除] 拆除整條路線（全額退還車廂與鋼索）");
            actions.add(() -> support.sendModalForm(
                    player,
                    "§c§l確認拆除空中纜車路線",
                    "§f確定要拆除路線 §e§l" + line.name() + " §r§f嗎？\n§a所有掛載車廂、貨物與 " + line.coilsSpent() + " 捲鋼索將全額無損退還。",
                    "§c§l[確認] 立即拆除",
                    "§7取消返回",
                    confirmed -> {
                        if (confirmed) {
                            CablewayLine fresh = mgr.getLine(lineId);
                            if (fresh != null && mgr.canManageLine(player, fresh)) {
                                mgr.dismantleLine(player, fresh, player.getLocation());
                            }
                        } else {
                            openCablewayForm(player, lineId, currentStationIdx);
                        }
                    },
                    () -> openCablewayForm(player, lineId, currentStationIdx)
            ));
        }

        buttons.add("§7關閉面板");
        actions.add(() -> support.playClickSound(player));

        return support.sendSimpleForm(
                player,
                "§b§l🚡 " + stationName,
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }
}
