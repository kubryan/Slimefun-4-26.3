package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.furniture.FurnitureManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameEngine;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameManager;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.BoardGameSnapshot;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.ConfirmMode;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.GridCoord;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.PlayerGameStats;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameModels.TablePhase;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameTableSession;
import com.kubryan.sfutilitybridge.furniture.boardgame.BoardGameType;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 客廳胡桃木棋盤桌基岩版原生表單（Cumulus SimpleForm）：
 * 提供【我的桌遊戰績】檢視，以及在極端觸控不便時之備援開局／座標兩段式落子入口。
 */
final class BedrockBoardGameForms {

    private final SFUtilityBridge plugin;
    private final BedrockFormSupport support;

    BedrockBoardGameForms(BedrockFormSupport support) {
        this.plugin = support.getPlugin();
        this.support = support;
    }

    boolean openStatsForm(Player player) {
        FurnitureManager fm = plugin.getFurnitureManager();
        BoardGameManager mgr = fm != null ? fm.getBoardGameManager() : null;
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        Map<BoardGameType, PlayerGameStats> stats = mgr.getAllStatsForPlayer(player.getUniqueId(), player.getName());
        ConfirmMode mode = mgr.getConfirmMode(player);

        StringBuilder sb = new StringBuilder();
        sb.append("§7零賭注純娛樂客廳戰績（AI 與單人局不計入 PvP 連勝）：\n\n");
        for (BoardGameType type : BoardGameType.values()) {
            PlayerGameStats st = stats.get(type);
            sb.append("§6§l▪ ").append(type.displayName()).append("§r\n");
            sb.append("  §a").append(st.wins()).append(" 勝 §7/ §c").append(st.losses())
                    .append(" 敗 §7/ §f").append(st.draws()).append(" 和")
                    .append(" §8｜ §e最高 ").append(st.bestStreak()).append(" 連勝");
            if (type == BoardGameType.MEMORY_MATCH && st.soloBestMoves() > 0) {
                sb.append("\n  §b單人最佳步數：").append(st.soloBestMoves()).append(" 步");
            }
            sb.append("\n\n");
        }
        sb.append("§7目前桌面落子手感：§f").append(mode.displayName());

        List<String> buttons = List.of(
                "§e§l[切換] 落子確認模式§r\n§8目前：" + mode.displayName(),
                "§7關閉"
        );
        return support.sendSimpleForm(player, "§6§l客廳桌遊趣味統計", sb.toString(), buttons, idx -> {
            if (idx == 0) {
                mgr.toggleConfirmMode(player);
                openStatsForm(player);
            }
        }, null);
    }

    boolean openFallbackControlForm(Player player, UUID instanceId) {
        FurnitureManager fm = plugin.getFurnitureManager();
        BoardGameManager mgr = fm != null ? fm.getBoardGameManager() : null;
        if (mgr == null || !mgr.isEnabled() || !support.isAvailableFor(player)) {
            return false;
        }
        BoardGameTableSession session = mgr.getSession(instanceId);
        if (session == null) {
            return false;
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        TablePhase phase = session.phase();

        if (phase == TablePhase.IDLE) {
            buttons.add("§a§l[雙人] 開啟雙人對弈大廳§r\n§8目前遊戲：" + session.selectedGame().displayName());
            actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "start:pvp"));

            String soloLabel = session.selectedGame().supportsSolo() ? "單人計步挑戰" : "桌靈 AI 陪玩";
            buttons.add("§b§l[單人] 開始" + soloLabel);
            actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "start:solo_ai"));

            for (BoardGameType type : BoardGameType.values()) {
                String mark = type == session.selectedGame() ? "§e✔ " : "§7";
                buttons.add(mark + "切換遊戲：" + type.displayName());
                actions.add(() -> {
                    mgr.handleHoloButtonClick(player, instanceId, "select:" + type.id());
                    openFallbackControlForm(player, instanceId);
                });
            }
        } else if (phase == TablePhase.WAITING_OPPONENT) {
            if (player.getUniqueId().equals(session.seat0Uuid())) {
                buttons.add("§c§l[取消] 取消等待大廳");
                actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "cancel:wait"));
            } else {
                buttons.add("§a§l[加入] 加入 " + session.seat0Name() + " 的對局");
                actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "join:pvp"));
            }
        } else if (phase == TablePhase.PLAYING) {
            BoardGameEngine engine = session.engine();
            if (engine != null && session.isParticipant(player.getUniqueId())
                    && session.seatOf(player.getUniqueId()) == engine.currentTurnSeat()) {
                buttons.add("§a§l[落子] 座標按鈕備援落子§r\n§8（建議仍可直接點實體桌面更直覺）");
                actions.add(() -> openRowPickerForm(player, instanceId));
            }
            if (session.isParticipant(player.getUniqueId())) {
                buttons.add("§c§l[投降] 認輸結束本局");
                actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "action:resign"));
            }
        } else if (phase == TablePhase.FINISHED) {
            buttons.add("§a§l[重開] 再來一局");
            actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "action:rematch"));
            buttons.add("§e§l[大廳] 返回待機大廳");
            actions.add(() -> mgr.handleHoloButtonClick(player, instanceId, "action:lobby"));
        }

        ConfirmMode mode = mgr.getConfirmMode(player);
        buttons.add("§e[手感] 落子模式：" + mode.displayName());
        actions.add(() -> {
            mgr.toggleConfirmMode(player);
            openFallbackControlForm(player, instanceId);
        });
        buttons.add("§d[戰績] 我的桌遊趣味統計");
        actions.add(() -> openStatsForm(player));
        buttons.add("§7關閉");
        actions.add(() -> {});

        String content = "§7平時可直接準心點擊實體 2×2 桌面與上方全息投影操作；此表單為基岩觸控快速備援入口。";
        return support.sendSimpleForm(player, "§6§l胡桃木棋盤桌 · 快捷選單", content, buttons, idx -> {
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            }
        }, null);
    }

    private void openRowPickerForm(Player player, UUID instanceId) {
        FurnitureManager fm = plugin.getFurnitureManager();
        BoardGameManager mgr = fm != null ? fm.getBoardGameManager() : null;
        if (mgr == null) {
            return;
        }
        BoardGameTableSession session = mgr.getSession(instanceId);
        if (session == null || session.engine() == null || session.phase() != TablePhase.PLAYING) {
            return;
        }
        BoardGameSnapshot snap = session.engine().snapshot();

        List<String> buttons = new ArrayList<>();
        List<Integer> validRows = new ArrayList<>();
        for (int r = 0; r < snap.rows(); r++) {
            int rowLegalCount = 0;
            for (int c = 0; c < snap.cols(); c++) {
                if (snap.legalMoves().contains(new GridCoord(r, c))) {
                    rowLegalCount++;
                }
            }
            if (rowLegalCount > 0) {
                validRows.add(r);
                buttons.add("§e第 " + (r + 1) + " 列 §7（可落子格數：" + rowLegalCount + "）");
            }
        }
        buttons.add("§7返回");

        support.sendSimpleForm(player, "§6§l選擇落子列（" + snap.type().displayName() + "）",
                "§7請先選擇要落子的列號：", buttons, idx -> {
                    if (idx >= 0 && idx < validRows.size()) {
                        openColPickerForm(player, instanceId, validRows.get(idx));
                    } else {
                        openFallbackControlForm(player, instanceId);
                    }
                }, null);
    }

    private void openColPickerForm(Player player, UUID instanceId, int row) {
        FurnitureManager fm = plugin.getFurnitureManager();
        BoardGameManager mgr = fm != null ? fm.getBoardGameManager() : null;
        if (mgr == null) {
            return;
        }
        BoardGameTableSession session = mgr.getSession(instanceId);
        if (session == null || session.engine() == null || session.phase() != TablePhase.PLAYING) {
            return;
        }
        BoardGameSnapshot snap = session.engine().snapshot();

        List<String> buttons = new ArrayList<>();
        List<Integer> validCols = new ArrayList<>();
        for (int c = 0; c < snap.cols(); c++) {
            GridCoord coord = new GridCoord(row, c);
            if (snap.legalMoves().contains(coord)) {
                validCols.add(c);
                buttons.add("§a落子於 §f" + coord.label() + " §8(第 " + (row + 1) + " 列、第 " + (c + 1) + " 欄)");
            }
        }
        buttons.add("§7返回重選列");

        support.sendSimpleForm(player, "§6§l選擇第 " + (row + 1) + " 列之欄位",
                "§7點擊即落子於對應格子：", buttons, idx -> {
                    if (idx >= 0 && idx < validCols.size()) {
                        mgr.submitMoveFromBedrockForm(player, instanceId, row, validCols.get(idx));
                    } else {
                        openRowPickerForm(player, instanceId);
                    }
                }, null);
    }
}
