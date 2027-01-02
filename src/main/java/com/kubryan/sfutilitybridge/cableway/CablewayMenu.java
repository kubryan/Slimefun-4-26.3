package com.kubryan.sfutilitybridge.cableway;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CableStyle;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayLine;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CablewayNode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CargoPhase;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.CargoRuntime;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.DispatchMode;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PassengerCarPhase;
import com.kubryan.sfutilitybridge.cableway.CablewayModels.PassengerRuntime;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.GuiTheme;
import com.kubryan.sfutilitybridge.music.MusicModels;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 空中纜車 Java 54 格車站與貨運雙視圖控制台：
 * <ul>
 *     <li>主車站視圖：顯示路線資訊、供電與貨運即時進度、一鍵呼叫／選擇目標站點上車出發、以及站主管理設定（改名、外觀、鋼索、調度、超頻、權限、BGM、掛卸車廂與無損拆線）。</li>
 *     <li>貨運吊籃視圖：27 格實體存取介面（點擊取出／點擊下方背包手動放入）＋自動排程與雙向對運切換。</li>
 * </ul>
 */
public final class CablewayMenu extends BaseMenu {

    private static final int[] STATION_DEST_SLOTS = {
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final CablewayManager manager;
    private final UUID lineId;
    private final int currentStationIdx;
    private boolean cargoView;
    private boolean confirmDismantle;

    public CablewayMenu(
            SFUtilityBridge plugin,
            CablewayManager manager,
            Player viewer,
            UUID lineId,
            int currentStationIdx,
            boolean cargoView
    ) {
        super(
                plugin,
                viewer,
                "gui.cableway-menu",
                resolveTitle(manager, lineId, currentStationIdx, cargoView),
                54
        );
        this.manager = manager;
        this.lineId = lineId;
        this.currentStationIdx = currentStationIdx;
        this.cargoView = cargoView;
    }

    private static String resolveTitle(CablewayManager mgr, UUID lineId, int stationIdx, boolean cargoView) {
        CablewayLine line = mgr.getLine(lineId);
        if (line == null) {
            return "&8&lSFU 終端 &7| &b&l空中纜車";
        }
        String stName = (stationIdx >= 0 && stationIdx < line.nodes().size())
                ? line.nodes().get(stationIdx).stationName()
                : line.name();
        return cargoView
                ? "&8&lSFU 終端 &7| &6&l貨運吊籃 &7· &f&l" + line.name()
                : "&8&lSFU 終端 &7| &b&l纜車站 &7· &f&l" + stName;
    }

    @Override
    protected void setupItems() {
        CablewayLine line = manager.getLine(lineId);
        if (line == null) {
            inventory.setItem(22, buildIcon(Material.BARRIER, "&c路線已不存在", List.of("&7該空中纜車路線已被拆除"), false));
            return;
        }
        if (cargoView) {
            renderCargoView(line);
        } else {
            renderStationConsole(line);
        }
    }

    private void renderStationConsole(CablewayLine line) {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.LIGHT_BLUE_STAINED_GLASS_PANE);

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, divider);
        }

        double totalLen = line.totalArcLength();
        double cargoTripLen = Math.max(0.0,
                line.distanceOfNode(line.lastStationIndex()) - line.distanceOfNode(line.firstStationIndex()));
        if (cargoTripLen <= 0.0) cargoTripLen = totalLen;
        int baseSec = CablewaySplineMath.estimateTripSeconds(totalLen, manager.getBaseSpeed());
        int ocSec = CablewaySplineMath.estimateTripSeconds(totalLen, manager.getOverclockSpeed());
        int lineCharge = manager.getLineTotalStationCharge(line);
        int cargoEnergy = CablewaySplineMath.computeCargoTripEnergy(cargoTripLen, false);
        boolean isManager = manager.canManageLine(viewer, line);

        String curStationName = (currentStationIdx >= 0 && currentStationIdx < line.nodes().size())
                ? line.nodes().get(currentStationIdx).stationName()
                : "車站";

        // Slot 4: 路線總覽卡片
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7目前車站：&f" + curStationName + " &8（" + (line.isLoop() ? "閉合環線" : "雙向往返") + "）");
        infoLore.add("&7路線總長：&e" + Math.round(totalLen) + "m &8｜ &7預計耗時：&f" + baseSec + "s &8(超頻 &e" + ocSec + "s&8)");
        infoLore.add("&7車站儲電：&b" + String.format(Locale.ROOT, "%,d", lineCharge) + " J &8（基礎客運免電｜接電享 2× 超頻）");
        infoLore.add("&7客運車廂：" + (line.isPassengerCarMounted()
                ? "&a✔ 已掛載 &7(" + line.carTheme().displayName() + "｜" + line.passengerRuntime().riderUuids().size() + "/4 人)"
                : "&c✘ 尚未掛載"));
        infoLore.add("&7貨運吊籃：" + (line.isCargoBasketMounted()
                ? formatCargoSummaryLine(line, cargoEnergy)
                : "&8未掛載"));
        infoLore.add("&7搭乘權限：&f" + line.accessPolicy().displayName());
        inventory.setItem(4, buildIcon(Material.LODESTONE, "&b&l✦ " + line.name(), infoLore, true));

        // Slot 2: 快速叫車 / 狀態（支援環線取餘距離）
        PassengerRuntime pr = line.passengerRuntime();
        double myDist = line.distanceOfNode(currentStationIdx);
        double distToHere = CablewaySplineMath.computeTravelPlan(
                pr.distance(), myDist, totalLen, line.isLoop(), 0).travelDistance();
        boolean carHere = distToHere <= 2.5 && pr.phase() != PassengerCarPhase.MOVING;
        if (line.isPassengerCarMounted()) {
            inventory.setItem(2, buildIcon(
                    carHere ? Material.EMERALD_BLOCK : Material.BELL,
                    carHere ? "&a&l✔ 車廂停靠本站中" : "&e&l🔔 呼叫車廂進站",
                    List.of(
                            carHere
                                    ? "&7點擊下方任一目的地站點即可立即上車出發！"
                                    : "&7目前車廂距離本站約 &e" + Math.round(distToHere) + "m",
                            carHere ? "&8（好友 3 秒內可加入共乘，最多 4 人）" : "&e▸ 點擊呼叫空車前來本站接送"
                    ),
                    true
            ));
            slotActions.put(2, "call-car");
        } else {
            inventory.setItem(2, buildIcon(
                    Material.GRAY_DYE,
                    "&7尚未掛載觀光車廂",
                    List.of("&7請先合成「觀光纜車車廂」並點擊左下角掛載"),
                    false
            ));
        }

        // Slot 6: 貨運狀態快速入口（僅路線建立者或管理員可進入存取，杜絕公開路線被路人偷光貨物！）
        if (line.isCargoBasketMounted() && isManager) {
            CargoRuntime cr = line.cargoRuntime();
            inventory.setItem(6, buildIcon(
                    Material.CHEST_MINECART,
                    "&6&l貨運吊籃監控 &7(" + cr.countNonEmptyStacks() + "/27 格)",
                    List.of(
                            "&7狀態：" + cr.phase().badge(),
                            "&7進度：&e" + formatCargoProgressText(line),
                            "&7單趟預扣電費：&b" + cargoEnergy + " J &8(超頻 2×)",
                            "",
                            "&e▸ 點擊開啟 27 格貨運介面與排程設定"
                    ),
                    cr.phase() == CargoPhase.IN_TRANSIT
            ));
            slotActions.put(6, "open-cargo");
        }

        // 中排（19..25，超過 7 站自動延伸至 28..34，最高支援 14 座車站）：列出全部停靠站點
        List<Integer> stationIndices = line.getStationIndices();
        for (int i = 0; i < stationIndices.size() && i < STATION_DEST_SLOTS.length; i++) {
            int sIdx = stationIndices.get(i);
            CablewayNode node = line.nodes().get(sIdx);
            boolean isCurrent = (sIdx == currentStationIdx);
            double distToTarget = CablewaySplineMath.computeTravelPlan(
                    myDist, line.distanceOfNode(sIdx), totalLen, line.isLoop(), 0).travelDistance();
            int eta = CablewaySplineMath.estimateTripSeconds(distToTarget,
                    line.isOverclockEnabled() && lineCharge >= 40 ? manager.getOverclockSpeed() : manager.getBaseSpeed());

            List<String> sLore = new ArrayList<>();
            sLore.add("&7座標：&f" + node.x() + ", " + node.y() + ", " + node.z());
            if (isCurrent) {
                sLore.add("&a✔ 你目前所在的車站");
            } else {
                sLore.add("&7距離本站：&e" + Math.round(distToTarget) + "m &8｜ &7約 &a" + eta + " 秒");
                sLore.add("");
                sLore.add(line.isPassengerCarMounted() ? "&e▸ 點擊直接登車前往此站！" : "&c需先掛載觀光車廂才能發車");
            }
            inventory.setItem(STATION_DEST_SLOTS[i], buildIcon(
                    isCurrent ? Material.LIME_CONCRETE : Material.MINECART,
                    (isCurrent ? "&a&l★ " : "&b&l▸ 前往：&f") + node.stationName(),
                    sLore,
                    !isCurrent && line.isPassengerCarMounted()
            ));
            if (!isCurrent) {
                slotActions.put(STATION_DEST_SLOTS[i], "board:" + sIdx);
            }
        }

        // 站主管理設定列（Slots 37..43）
        if (isManager) {
            inventory.setItem(37, buildIcon(
                    Material.NAME_TAG,
                    "&e&l重新命名車站／路線",
                    List.of(
                            "&7左鍵：修改目前車站站名（&f" + curStationName + "&7）",
                            "&7右鍵：修改整條路線名稱（&f" + line.name() + "&7）"
                    ),
                    false
            ));
            slotActions.put(37, "rename");

            inventory.setItem(38, buildIcon(
                    line.dispatchMode() == DispatchMode.SHUTTLE_LOOP ? Material.CLOCK : Material.LEVER,
                    "&b&l調度模式：&f" + line.dispatchMode().displayName(),
                    List.of("&7" + line.dispatchMode().description(), "", "&e▸ 點擊切換「按需叫車 ↔ 循環班車」"),
                    line.dispatchMode() == DispatchMode.SHUTTLE_LOOP
            ));
            slotActions.put(38, "toggle-dispatch");

            inventory.setItem(39, buildIcon(
                    line.carTheme().floorMat(),
                    "&d&l車廂外觀：&f" + line.carTheme().displayName(),
                    List.of("&7共 4 套免費主題外觀，即時切換無損", "", "&e▸ 點擊切換下一套外觀主題"),
                    true
            ));
            slotActions.put(39, "cycle-theme");

            inventory.setItem(40, buildIcon(
                    CablewaySlimefunRegistry.chainMaterial(),
                    "&7&l鋼索弧度：&f" + line.cableStyle().displayName(),
                    List.of("&7" + line.cableStyle().description(), "", "&e▸ 點擊切換「自然懸鏈線 ↔ 筆直鋼索」"),
                    false
            ));
            slotActions.put(40, "toggle-cable");

            inventory.setItem(41, buildIcon(
                    line.isOverclockEnabled() ? Material.REDSTONE_TORCH : Material.TORCH,
                    "&e&l供電 2× 超頻：&f" + (line.isOverclockEnabled() ? "&a允許" : "&c關閉"),
                    List.of("&7車站有電時自動以 2× 速度疾駛，沒電自動平滑降回原速", "", "&e▸ 點擊切換"),
                    line.isOverclockEnabled()
            ));
            slotActions.put(41, "toggle-overclock");

            inventory.setItem(42, buildIcon(
                    Material.SHIELD,
                    "&a&l搭乘權限：&f" + line.accessPolicy().displayName(),
                    List.of("&7" + line.accessPolicy().description(), "", "&e▸ 點擊輪換「公開 → 小隊 → 私人」"),
                    false
            ));
            slotActions.put(42, "cycle-access");

            var musicForLabel = plugin.getMusicModule();
            String bgmLabel;
            if (line.bgmTrackId() != null) {
                String desc = (musicForLabel != null) ? musicForLabel.getLibrary().describeTarget(line.bgmTrackId()) : null;
                bgmLabel = (desc != null) ? desc : "&d" + line.bgmTrackId();
            } else {
                String defTrack = (musicForLabel != null) ? musicForLabel.config().cablewayDefaultTrack() : null;
                String defDesc = (musicForLabel != null && defTrack != null) ? musicForLabel.getLibrary().describeTarget(defTrack) : null;
                bgmLabel = (defDesc != null) ? "&7預設：" + defDesc : "&8未設定（沿用環境／領地）";
            }
            inventory.setItem(43, buildIcon(
                    Material.JUKEBOX,
                    "&d&l觀光車廂 BGM：&f" + bgmLabel,
                    List.of("&7乘車時自動播放指定曲目或歌單，下車自動恢復原音樂", "", "&e▸ 左鍵切換歌單／曲目 ｜ 右鍵恢復預設"),
                    line.bgmTrackId() != null
            ));
            slotActions.put(43, "cycle-bgm");
        }

        // 底排功能鍵（45..53）
        if (isManager) {
            inventory.setItem(45, buildIcon(
                    Material.MINECART,
                    line.isPassengerCarMounted() ? "&e&l卸下觀光纜車車廂" : "&a&l掛載觀光纜車車廂",
                    List.of(line.isPassengerCarMounted()
                            ? "&7卸下並無損退回背包"
                            : "&7從背包消耗 1 顆「觀光纜車車廂」掛上路線"),
                    !line.isPassengerCarMounted()
            ));
            slotActions.put(45, "toggle-passenger-car");

            inventory.setItem(46, buildIcon(
                    Material.CHEST_MINECART,
                    line.isCargoBasketMounted() ? "&e&l卸下貨運吊籃車廂" : "&6&l掛載貨運吊籃車廂",
                    List.of(line.isCargoBasketMounted()
                            ? "&7卸下並無損退回吊籃與所有剩餘貨物"
                            : "&7從背包消耗 1 顆「貨運吊籃車廂」開啟 27 格自動貨運"),
                    !line.isCargoBasketMounted()
            ));
            slotActions.put(46, "toggle-cargo-car");

            inventory.setItem(51, buildIcon(
                    confirmDismantle ? Material.TNT : Material.SHEARS,
                    confirmDismantle ? "&c&l⚠ 再次點擊確認拆除整條路線！" : "&c&l拆除整條纜車路線",
                    List.of(
                            "&7移除鋼索並&a全額無損退還&7：所有車廂、貨物與 " + line.coilsSpent() + " 捲鋼索",
                            confirmDismantle ? "&c▸ 再次點擊立即拆除" : "&e▸ 點擊一次進入二次確認"
                    ),
                    confirmDismantle
            ));
            slotActions.put(51, "dismantle");
        }

        inventory.setItem(53, buildIcon(Material.BARRIER, "&c&l關閉控制台", List.of(), false));
        slotActions.put(53, "close");
    }

    private void renderCargoView(CablewayLine line) {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack divider = theme.createTopDividerPane(Material.ORANGE_STAINED_GLASS_PANE);

        for (int i = 0; i < 9; i++) inventory.setItem(i, bezel);
        for (int i = 36; i <= 44; i++) inventory.setItem(i, divider);
        for (int i = 45; i < 54; i++) inventory.setItem(i, bezel);

        CargoRuntime cr = line.cargoRuntime();
        int energyCost = CablewaySplineMath.computeCargoTripEnergy(line.totalArcLength(), false);

        inventory.setItem(4, buildIcon(
                Material.CHEST_MINECART,
                "&6&l貨運吊籃狀態 &7(" + cr.countNonEmptyStacks() + "/27 格)",
                List.of(
                        "&7目前狀態：" + cr.phase().badge(),
                        "&7行進進度：&e" + formatCargoProgressText(line),
                        "&7單趟預扣電費：&b" + energyCost + " J &8(超頻 2×｜中途 0 區塊加載)",
                        "&8點擊上方物資取出｜點擊下方背包手動放入"
                ),
                cr.phase() == CargoPhase.IN_TRANSIT
        ));

        ItemStack[] slots = cr.slots();
        for (int i = 0; i < CablewayModels.CARGO_SLOTS; i++) {
            ItemStack st = slots[i];
            if (st != null && !st.getType().isAir() && st.getAmount() > 0) {
                inventory.setItem(9 + i, st.clone());
                slotActions.put(9 + i, "cargo-take:" + i);
            } else {
                inventory.setItem(9 + i, null);
                slotActions.remove(9 + i);
            }
        }

        boolean isManager = manager.canManageLine(viewer, line);
        if (isManager) {
            inventory.setItem(46, buildIcon(
                    line.isCargoAutoEnabled() ? Material.LIME_DYE : Material.GRAY_DYE,
                    "&a&l自動裝卸排程：&f" + (line.isCargoAutoEnabled() ? "開啟" : "暫停"),
                    List.of("&7自動掃描相鄰箱子／簡易儲物網路裝卸並發車", "&e▸ 點擊切換"),
                    line.isCargoAutoEnabled()
            ));
            slotActions.put(46, "cargo-toggle-auto");

            inventory.setItem(47, buildIcon(
                    line.isCargoBidirectional() ? Material.COMPARATOR : Material.ARROW,
                    "&e&l貨運方向：&f" + (line.isCargoBidirectional() ? "雙向對運 (A ⇄ B)" : "單向專送 (A → B)"),
                    List.of("&7雙向模式於終點卸完會順便裝載回程物資", "&e▸ 點擊切換"),
                    line.isCargoBidirectional()
            ));
            slotActions.put(47, "cargo-toggle-bi");
        }

        inventory.setItem(49, buildIcon(Material.ARROW, "&b◀ 返回車站控制台", List.of(), false));
        slotActions.put(49, "back-station");

        inventory.setItem(50, buildIcon(Material.CLOCK, "&e刷新貨運進度", List.of(), false));
        slotActions.put(50, "refresh");

        inventory.setItem(53, buildIcon(Material.BARRIER, "&c&l關閉", List.of(), false));
        slotActions.put(53, "close");
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        CablewayLine line = manager.getLine(lineId);
        if (line == null) {
            viewer.closeInventory();
            return;
        }
        String action = slotActions.get(event.getRawSlot());
        if (action == null) return;

        if (action.startsWith("board:")) {
            int destIdx = Integer.parseInt(action.substring(6));
            viewer.closeInventory();
            manager.requestBoardOrCall(viewer, line, currentStationIdx, destIdx);
            return;
        }

        if (action.startsWith("cargo-take:")) {
            if (!manager.canManageLine(viewer, line)) {
                viewer.sendMessage(colorizeItemText("&c[空中纜車] 只有路線建立者或管理員可存取貨運吊籃！"));
                viewer.closeInventory();
                return;
            }
            int idx = Integer.parseInt(action.substring("cargo-take:".length()));
            ItemStack[] slots = line.cargoRuntime().slots();
            if (idx >= 0 && idx < slots.length && slots[idx] != null && !slots[idx].getType().isAir()) {
                Map<Integer, ItemStack> left = viewer.getInventory().addItem(slots[idx].clone());
                slots[idx] = left.isEmpty() ? null : left.values().iterator().next();
                line.markDirty();
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            return;
        }

        switch (action) {
            case "call-car" -> {
                viewer.closeInventory();
                manager.requestBoardOrCall(viewer, line, currentStationIdx, -1);
            }
            case "open-cargo" -> {
                if (!manager.canManageLine(viewer, line)) {
                    viewer.sendMessage(colorizeItemText("&c[空中纜車] 只有路線建立者或管理員可檢視與存取貨運吊籃！"));
                    return;
                }
                playClickSound(viewer);
                new CablewayMenu(plugin, manager, viewer, lineId, currentStationIdx, true).open();
            }
            case "back-station" -> {
                playClickSound(viewer);
                new CablewayMenu(plugin, manager, viewer, lineId, currentStationIdx, false).open();
            }
            case "refresh" -> {
                playClickSound(viewer);
                refreshSelf();
            }
            case "close" -> viewer.closeInventory();
            default -> {
                // 其餘皆為站主／管理員專屬管理操作，統一二次驗權
                if (!manager.canManageLine(viewer, line)) {
                    viewer.sendMessage(colorizeItemText("&c[空中纜車] 只有路線建立者或管理員可修改路線設定！"));
                    viewer.closeInventory();
                    return;
                }
                handleManagerAction(event, line, action);
            }
        }
    }

    private void handleManagerAction(InventoryClickEvent event, CablewayLine line, String action) {
        switch (action) {
            case "rename" -> {
                boolean renameLine = event.isRightClick();
                viewer.closeInventory();
                String prompt = renameLine
                        ? "&b[空中纜車] &f請在聊天室輸入新的「路線名稱」（輸入 cancel 取消）："
                        : "&b[空中纜車] &f請在聊天室輸入新的「目前車站站名」（輸入 cancel 取消）：";
                plugin.getChatInputManager().requestInput(
                        viewer,
                        null,
                        prompt,
                        input -> {
                            CablewayLine fresh = manager.getLine(lineId);
                            if (fresh == null) {
                                viewer.sendMessage(colorizeItemText("&e[空中纜車] 此路線已被拆除。"));
                                return;
                            }
                            String trimmed = input.trim();
                            if (!trimmed.isEmpty() && trimmed.length() <= 24) {
                                if (renameLine) {
                                    fresh.setName(trimmed);
                                } else if (currentStationIdx >= 0 && currentStationIdx < fresh.nodes().size()) {
                                    fresh.nodes().set(currentStationIdx, fresh.nodes().get(currentStationIdx).withStationName(trimmed));
                                    fresh.markDirty();
                                }
                                manager.saveAllAsync();
                                viewer.sendMessage(colorizeItemText("&a[空中纜車] 已更新名稱為：&f" + trimmed));
                            }
                            manager.openStationConsole(viewer, fresh, currentStationIdx);
                        },
                        () -> {
                            CablewayLine fresh = manager.getLine(lineId);
                            if (fresh != null) {
                                manager.openStationConsole(viewer, fresh, currentStationIdx);
                            }
                        }
                );
            }
            case "toggle-dispatch" -> {
                line.setDispatchMode(line.dispatchMode() == DispatchMode.ON_DEMAND ? DispatchMode.SHUTTLE_LOOP : DispatchMode.ON_DEMAND);
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "cycle-theme" -> {
                line.setCarTheme(line.carTheme().next());
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-cable" -> {
                line.setCableStyle(line.cableStyle() == CableStyle.CATENARY ? CableStyle.STRAIGHT : CableStyle.CATENARY);
                manager.rebuildWireForLine(line);
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-overclock" -> {
                line.setOverclockEnabled(!line.isOverclockEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "cycle-access" -> {
                line.setAccessPolicy(line.accessPolicy().next());
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "cycle-bgm" -> {
                if (event.isRightClick()) {
                    line.setBgmTrackId(null);
                } else {
                    var music = plugin.getMusicModule();
                    if (music != null && music.isEnabled()) {
                        List<String> targets = music.getLibrary().allSelectableTargets();
                        if (!targets.isEmpty()) {
                            int idx = -1;
                            if (line.bgmTrackId() != null) {
                                for (int i = 0; i < targets.size(); i++) {
                                    if (targets.get(i).equalsIgnoreCase(line.bgmTrackId())) {
                                        idx = i;
                                        break;
                                    }
                                }
                            }
                            line.setBgmTrackId(targets.get((idx + 1) % targets.size()));
                        }
                    }
                }
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "toggle-passenger-car" -> {
                if (line.isPassengerCarMounted()) {
                    manager.unmountPassengerCar(viewer, line);
                } else {
                    manager.mountPassengerCarFromHand(viewer, line, false);
                }
                refreshSelf();
            }
            case "toggle-cargo-car" -> {
                if (line.isCargoBasketMounted()) {
                    manager.unmountCargoBasket(viewer, line);
                } else {
                    manager.mountCargoBasketFromHand(viewer, line, false);
                }
                refreshSelf();
            }
            case "cargo-toggle-auto" -> {
                line.setCargoAutoEnabled(!line.isCargoAutoEnabled());
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "cargo-toggle-bi" -> {
                line.setCargoBidirectional(!line.isCargoBidirectional());
                manager.saveAllAsync();
                playClickSound(viewer);
                refreshSelf();
            }
            case "dismantle" -> {
                if (!confirmDismantle) {
                    confirmDismantle = true;
                    playClickSound(viewer);
                    refreshSelf();
                } else {
                    viewer.closeInventory();
                    manager.dismantleLine(viewer, line, viewer.getLocation());
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void handleBottomClick(InventoryClickEvent event) {
        if (!cargoView) return;
        CablewayLine line = manager.getLine(lineId);
        if (line == null || !line.isCargoBasketMounted() || !manager.canManageLine(viewer, line)) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;

        ItemStack[] slots = line.cargoRuntime().slots();
        int origAmount = clicked.getAmount();
        int left = CablewayManager.mergeIntoCargoSlots(slots, clicked.clone());
        if (left < origAmount) {
            if (left <= 0) {
                event.getClickedInventory().setItem(event.getSlot(), null);
            } else {
                ItemStack remain = clicked.clone();
                remain.setAmount(left);
                event.getClickedInventory().setItem(event.getSlot(), remain);
            }
            line.markDirty();
            manager.saveAllAsync();
            playClickSound(viewer);
            refreshSelf();
            return;
        }
        playErrorSound(viewer);
        viewer.sendMessage(colorizeItemText("&e[空中纜車] 貨運吊籃 27 格已滿！"));
    }

    private void refreshSelf() {
        slotActions.clear();
        setupItems();
    }

    private static String formatCargoSummaryLine(CablewayLine line, int energy) {
        CargoRuntime cr = line.cargoRuntime();
        return cr.phase().badge() + " &7(" + cr.countNonEmptyStacks() + "/27｜" + energy + " J/趟)";
    }

    private static String formatCargoProgressText(CablewayLine line) {
        CargoRuntime cr = line.cargoRuntime();
        double firstDist = line.distanceOfNode(line.firstStationIndex());
        double lastDist = line.distanceOfNode(line.lastStationIndex());
        double spanLen = Math.max(1.0, lastDist - firstDist);
        if (cr.phase() != CargoPhase.IN_TRANSIT) {
            return cr.phase().badge();
        }
        double rem = (cr.direction() >= 0) ? Math.max(0.0, lastDist - cr.distance()) : Math.max(0.0, cr.distance() - firstDist);
        double pct = Math.clamp((1.0 - rem / spanLen) * 100.0, 0.0, 100.0);
        int eta = CablewaySplineMath.estimateTripSeconds(rem, cr.activeSpeed());
        return String.format(Locale.ROOT, "%.0f%% ｜ 預計 %d 秒抵達", pct, eta);
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack s = new ItemStack(mat);
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String l : loreLines) lore.add(colorizeItemText(l));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) meta.setEnchantmentGlintOverride(true);
            s.setItemMeta(meta);
        }
        return s;
    }
}
