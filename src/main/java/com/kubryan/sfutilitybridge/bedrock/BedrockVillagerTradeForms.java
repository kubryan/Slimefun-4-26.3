package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.villager.VillagerTradeCatalog;
import com.kubryan.sfutilitybridge.villager.VillagerTradeCycleManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

/**
 * 村民交易無縫刷新（/vt）基岩版 Floodgate 原生表單：
 * - 主選單（SimpleForm）：檢視目前個人關注附魔、內建珍稀保護清單與交易內 F 鍵開關狀態。
 * - 新增關注附魔：支援 CustomForm 下拉選單挑選（免打字），不支援下拉時退回 SimpleForm 清單挑選。
 * - 移除關注附魔：SimpleForm 一鍵點選移除。
 */
final class BedrockVillagerTradeForms {

    private final BedrockFormSupport support;
    private final SFUtilityBridge plugin;

    BedrockVillagerTradeForms(BedrockFormSupport support) {
        this.support = support;
        this.plugin = support.getPlugin();
    }

    boolean openVillagerTradeForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        VillagerTradeCycleManager mgr = plugin.getVillagerTradeCycleManager();
        if (mgr == null || !mgr.isFeatureEnabled()) {
            return false;
        }

        List<String> personal = mgr.getPersonalTargets(player);
        int maxTargets = mgr.getMaxPersonalTargets();
        boolean fKeyOn = mgr.isFKeyEnabled(player);

        StringBuilder content = new StringBuilder();
        content.append("§7基岩版刷新方式：對未鎖定職業村民 §f蹲下 + 右鍵 §7開背包，點擊第 9 格§a綠寶石§7，或看準村民輸入 §a/vt§7。\n");
        content.append("§7刷新冷卻：§e").append(String.format("%.1f", mgr.getCooldownMs() / 1000.0)).append(" 秒 §8| ");
        content.append("§7交易內 F 鍵：").append(fKeyOn ? "§a已開啟" : "§c已關閉").append("\n\n");

        content.append("§d§l個人關注附魔（").append(personal.size()).append("/").append(maxTargets).append("，不限價格）：\n");
        if (personal.isEmpty()) {
            content.append("§8尚未設定任何個人關注附魔\n");
        } else {
            for (int i = 0; i < personal.size(); i++) {
                if (i > 0) content.append("§7、");
                content.append("§d").append(VillagerTradeCatalog.formatEnchantName(personal.get(i)));
            }
            content.append("\n");
        }

        List<VillagerTradeCatalog.ProtectedRule> builtins = mgr.getBuiltinRules();
        if (!builtins.isEmpty()) {
            content.append("\n§6§l內建珍稀防刷過頭清單：\n");
            for (int i = 0; i < builtins.size(); i++) {
                if (i > 0) content.append("§7、");
                content.append("§6").append(builtins.get(i).displayLabel());
            }
        }

        List<String> buttons = new ArrayList<>();
        buttons.add("§a§l＋ 新增關注附魔§r\n§8目前 " + personal.size() + " / " + maxTargets + " 項（任意等級自動提醒）");
        buttons.add("§c§l✕ 移除關注附魔§r\n§8從個人關注清單點選移除");
        buttons.add("§e清空個人關注清單§r\n§8保留系統內建珍稀附魔保護");
        buttons.add((fKeyOn ? "§b切換交易內 F 鍵（目前：開啟）" : "§7切換交易內 F 鍵（目前：關閉）")
                + "§r\n§8僅影響鍵鼠操作，基岩觸控可使用綠寶石或 /vt");
        buttons.add("§7關閉");

        return support.sendSimpleForm(
                player,
                "§a§l✦ 村民交易刷新設定 §7(/vt)",
                content.toString(),
                buttons,
                idx -> {
                    switch (idx) {
                        case 0 -> {
                            if (personal.size() >= maxTargets) {
                                support.playErrorSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText(
                                        "&c個人關注清單已達上限（最多 &f" + maxTargets + " &c項），請先移除舊項目。"));
                                openVillagerTradeForm(player);
                            } else {
                                support.playClickSound(player);
                                openAddTargetForm(player, mgr, personal);
                            }
                        }
                        case 1 -> {
                            if (personal.isEmpty()) {
                                support.playErrorSound(player);
                                player.sendMessage(BaseMenu.colorizeItemText("&7你的個人關注清單目前為空。"));
                                openVillagerTradeForm(player);
                            } else {
                                support.playClickSound(player);
                                openRemoveTargetForm(player, mgr, personal);
                            }
                        }
                        case 2 -> {
                            int removed = mgr.clearPersonalTargets(player);
                            support.playSuccessSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText(
                                    removed > 0 ? "&a✔ 已清空個人關注附魔清單（移除 &f" + removed + " &a項）。"
                                            : "&7個人關注清單本來就是空的。"));
                            openVillagerTradeForm(player);
                        }
                        case 3 -> {
                            boolean next = mgr.toggleFKeyEnabled(player);
                            support.playSuccessSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText(
                                    next ? "&a✔ 已開啟「交易視窗內按 F 刷新」。" : "&e✖ 已關閉「交易視窗內按 F 刷新」。"));
                            openVillagerTradeForm(player);
                        }
                        default -> support.playClickSound(player);
                    }
                },
                null
        );
    }

    private void openAddTargetForm(Player player, VillagerTradeCycleManager mgr, List<String> current) {
        List<String> availableKeys = new ArrayList<>();
        List<String> availableLabels = new ArrayList<>();
        for (Map.Entry<String, String> e : VillagerTradeCatalog.allEnchantments().entrySet()) {
            if (!current.contains(e.getKey())) {
                availableKeys.add(e.getKey());
                availableLabels.add(e.getValue() + " (" + e.getKey() + ")");
            }
        }
        if (availableKeys.isEmpty()) {
            openVillagerTradeForm(player);
            return;
        }

        if (support.hasCustomDropdownSupport()) {
            try {
                Object builder = support.newCustomFormBuilder("§a§l＋ 新增個人關注附魔");
                support.addCustomDropdown(builder, "§f選擇要關注的附魔（刷出任意等級皆會觸發防刷過頭保護）：", availableLabels, 0);
                support.sendCustomForm(
                        player,
                        builder,
                        response -> {
                            try {
                                int chosen = support.readCustomDropdown(response, 0);
                                Bukkit.getScheduler().runTask(plugin, () -> {
                                    if (!player.isOnline()) {
                                        return;
                                    }
                                    if (chosen >= 0 && chosen < availableKeys.size()) {
                                        String key = availableKeys.get(chosen);
                                        var res = mgr.addPersonalTarget(player, key);
                                        if (res.status() == VillagerTradeCycleManager.TargetEditStatus.ADDED) {
                                            support.playSuccessSound(player);
                                            player.sendMessage(BaseMenu.colorizeItemText(
                                                    "&a✔ 已新增個人關注附魔：&d" + VillagerTradeCatalog.formatEnchantName(key)));
                                        } else {
                                            support.playErrorSound(player);
                                        }
                                    }
                                    openVillagerTradeForm(player);
                                });
                            } catch (Throwable t) {
                                plugin.getLogger().log(Level.WARNING, "處理村民關注附魔下拉回應失敗", t);
                            }
                        },
                        () -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                openVillagerTradeForm(player);
                            }
                        })
                );
                return;
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "開啟村民關注附魔下拉表單失敗，改用按鈕清單", t);
            }
        }

        // Fallback：直接以 SimpleForm 條列所有可選附魔
        List<String> buttons = new ArrayList<>(availableLabels.size() + 1);
        for (String label : availableLabels) {
            buttons.add("§d" + label);
        }
        buttons.add("§7返回上一頁");
        support.sendSimpleForm(
                player,
                "§a§l＋ 新增個人關注附魔",
                "§7點選要加入關注清單的附魔：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < availableKeys.size()) {
                        String key = availableKeys.get(idx);
                        var res = mgr.addPersonalTarget(player, key);
                        if (res.status() == VillagerTradeCycleManager.TargetEditStatus.ADDED) {
                            support.playSuccessSound(player);
                            player.sendMessage(BaseMenu.colorizeItemText(
                                    "&a✔ 已新增個人關注附魔：&d" + VillagerTradeCatalog.formatEnchantName(key)));
                        }
                    }
                    openVillagerTradeForm(player);
                },
                () -> openVillagerTradeForm(player)
        );
    }

    private void openRemoveTargetForm(Player player, VillagerTradeCycleManager mgr, List<String> current) {
        List<String> buttons = new ArrayList<>(current.size() + 1);
        for (String key : current) {
            buttons.add("§c✕ " + VillagerTradeCatalog.formatEnchantName(key) + " §7(" + key + ")");
        }
        buttons.add("§7返回上一頁");

        support.sendSimpleForm(
                player,
                "§c§l✕ 移除個人關注附魔",
                "§7點選要從個人關注清單移除的附魔：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < current.size()) {
                        String key = current.get(idx);
                        mgr.removePersonalTarget(player, key);
                        support.playSuccessSound(player);
                        player.sendMessage(BaseMenu.colorizeItemText(
                                "&a✔ 已移除個人關注附魔：&f" + VillagerTradeCatalog.formatEnchantName(key)));
                    }
                    openVillagerTradeForm(player);
                },
                () -> openVillagerTradeForm(player)
        );
    }
}
