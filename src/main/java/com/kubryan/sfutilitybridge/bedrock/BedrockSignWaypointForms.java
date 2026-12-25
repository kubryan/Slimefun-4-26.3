package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointAction;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointManager;
import com.kubryan.sfutilitybridge.signwaypoint.SignWaypointParser;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

/**
 * 快捷路牌（Sign Waypoint）基岩版 Floodgate 原生表單精靈：
 * <ul>
 *     <li>Step 1：SimpleForm 挑選快捷指令分類（傳送類與實用介面類）。</li>
 *     <li>Step 2：CustomForm 選擇既有目標（地標／家園／領地）或手動輸入名稱，並可選填自訂標題與說明（支援 & 色碼），送出後直接寫上該面告示牌。</li>
 * </ul>
 */
final class BedrockSignWaypointForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockSignWaypointForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openSignWaypointWizardForm(Player player, Block block, Side side) {
        if (!support.isAvailableFor(player) || block == null || side == null) {
            return false;
        }
        SignWaypointManager mgr = plugin.getSignWaypointManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }
        if (!(block.getState() instanceof Sign sign)) {
            return false;
        }

        List<SignWaypointAction> actions = mgr.getAllowedActions();
        if (actions.isEmpty()) {
            return false;
        }

        boolean hasExisting = mgr.storage().hasWaypoint(sign, side);
        List<String> buttons = new ArrayList<>(actions.size() + 2);
        for (SignWaypointAction act : actions) {
            String tag = act.isTeleport() ? "§b[傳送] " : "§a[介面] ";
            buttons.add(tag + "§f§l" + act.defaultDisplayTitle() + " §7(/" + act.configKey() + ")§r\n§8" + act.description());
        }
        if (hasExisting) {
            buttons.add("§c§l[清除] 還原為一般告示牌§r\n§8移除此面的快捷路牌綁定");
        }
        buttons.add("§7取消關閉");

        String sideText = SignWaypointManager.sideLabel(side);
        return support.sendSimpleForm(
                player,
                "§b§l✦ 快捷路牌精靈 §7(" + sideText + ")",
                "§7選擇要寫上這面告示牌的快捷指令（選完會自動美化並鎖定防誤觸）：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < actions.size()) {
                        support.playClickSound(player);
                        openConfigureActionForm(player, block, side, actions.get(idx));
                    } else if (hasExisting && idx == actions.size()) {
                        mgr.clearSignSide(player, block, side, true);
                    } else {
                        support.playClickSound(player);
                    }
                },
                null
        );
    }

    private void openConfigureActionForm(Player player, Block block, Side side, SignWaypointAction action) {
        SignWaypointManager mgr = plugin.getSignWaypointManager();
        if (mgr == null || !(block.getState() instanceof Sign sign)) {
            return;
        }
        SignWaypointParser.SignWaypointData existing = mgr.storage().readWaypoint(sign, side);
        String defaultTitle = (existing != null && existing.customTitle() != null) ? existing.customTitle() : "";
        String defaultMsg = (existing != null && existing.customMsg() != null) ? existing.customMsg() : "";
        String defaultArg = (existing != null && existing.action() == action) ? existing.argument() : "";

        List<String> targets = action.acceptsArg() ? mgr.collectAvailableTargets(player, action) : List.of();
        boolean useDropdown = action.acceptsArg() && !targets.isEmpty() && support.hasCustomDropdownSupport();

        try {
            Object builder = support.newCustomFormBuilder("§b§l設定路牌 · " + action.defaultDisplayTitle());

            final List<String> dropdownOptions = new ArrayList<>();
            int idxDropdown = -1;
            int idxArgInput = -1;
            int idxTitleInput;
            int idxMsgInput;
            int cursor = 0;

            if (useDropdown) {
                dropdownOptions.add(action == SignWaypointAction.HOME ? "（預設家園 / 或改填下方欄位）" : "（改用手動輸入下方名稱）");
                dropdownOptions.addAll(targets);
                int preselect = 0;
                if (!defaultArg.isEmpty()) {
                    for (int i = 1; i < dropdownOptions.size(); i++) {
                        if (dropdownOptions.get(i).equalsIgnoreCase(defaultArg)) {
                            preselect = i;
                            break;
                        }
                    }
                }
                support.addCustomDropdown(builder, "§f從現有清單挑選目標：", dropdownOptions, preselect);
                idxDropdown = cursor++;
            }

            if (action.acceptsArg()) {
                String label = action.requiresArg()
                        ? "§f目標名稱（手動輸入，優先於上方清單）："
                        : "§f指定家園名稱（選填，留空則傳回各自預設家園）：";
                support.addCustomInput(builder, label, action.exampleCommand(), defaultArg);
                idxArgInput = cursor++;
            }

            support.addCustomInput(builder, "§e自訂標題（選填，支援 & 色碼，留空使用預設）：", "例如 &6&l黃金商店街", defaultTitle);
            idxTitleInput = cursor++;

            support.addCustomInput(builder, "§e自訂說明（選填，支援 & 色碼，留空使用預設）：", "例如 &7點擊立即傳送", defaultMsg);
            idxMsgInput = cursor;

            final int fDropdown = idxDropdown;
            final int fArgInput = idxArgInput;
            final int fTitleInput = idxTitleInput;
            final int fMsgInput = idxMsgInput;

            support.sendCustomForm(
                    player,
                    builder,
                    response -> {
                        try {
                            String chosenArg = "";
                            if (fArgInput >= 0) {
                                String typed = support.readCustomInput(response, fArgInput);
                                if (typed != null && !typed.trim().isEmpty()) {
                                    chosenArg = typed.trim();
                                }
                            }
                            if (chosenArg.isEmpty() && fDropdown >= 0) {
                                int pickedIdx = support.readCustomDropdown(response, fDropdown);
                                if (pickedIdx > 0 && pickedIdx < dropdownOptions.size()) {
                                    chosenArg = dropdownOptions.get(pickedIdx);
                                }
                            }
                            String rawTitle = support.readCustomInput(response, fTitleInput);
                            String rawMsg = support.readCustomInput(response, fMsgInput);

                            final String finalArg = chosenArg;
                            final String finalTitle = (rawTitle == null || rawTitle.isBlank())
                                    ? null
                                    : SignWaypointParser.sanitizeColorCodes(rawTitle.trim(), mgr.isAllowColorCodes());
                            final String finalMsg = (rawMsg == null || rawMsg.isBlank())
                                    ? null
                                    : SignWaypointParser.sanitizeColorCodes(rawMsg.trim(), mgr.isAllowColorCodes());

                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (!player.isOnline()) {
                                    return;
                                }
                                if (action.requiresArg() && finalArg.isEmpty()) {
                                    support.playErrorSound(player);
                                    player.sendMessage(BaseMenu.colorizeItemText(
                                            "&c[快捷路牌] 請挑選或輸入目標名稱！範例：" + action.exampleCommand()
                                    ));
                                    openConfigureActionForm(player, block, side, action);
                                    return;
                                }
                                List<String> keptNotes = (existing != null) ? existing.extraNotes() : List.of();
                                SignWaypointParser.SignWaypointData data = new SignWaypointParser.SignWaypointData(
                                        action,
                                        finalArg,
                                        finalTitle,
                                        finalMsg,
                                        keptNotes,
                                        player.getUniqueId()
                                );
                                mgr.applyWaypointToSign(player, block, side, data, true);
                            });
                        } catch (Throwable t) {
                            plugin.getLogger().log(Level.WARNING, "處理快捷路牌表單回應失敗", t);
                        }
                    },
                    () -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (player.isOnline()) {
                            openSignWaypointWizardForm(player, block, side);
                        }
                    })
            );
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "建立快捷路牌 CustomForm 失敗，改用 Java 聊天精靈", t);
            mgr.sendJavaInteractiveWizard(player, block, side);
        }
    }
}
