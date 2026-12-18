package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.affix.AffixData;
import com.kubryan.sfutilitybridge.affix.AffixItemCodec;
import com.kubryan.sfutilitybridge.affix.AffixManager;
import com.kubryan.sfutilitybridge.affix.AffixRoll;
import com.kubryan.sfutilitybridge.affix.AffixType;
import com.kubryan.sfutilitybridge.affix.EquipCategory;
import com.kubryan.sfutilitybridge.affix.ReforgeGui;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）裝備詞綴重鑄台與寶石鑲嵌台原生表單。
 */
final class BedrockAffixForms {

    private final BedrockFormSupport support;

    BedrockAffixForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openReforgeForm(Player player) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<Integer> eligibleSlots = findEligibleEquipmentSlots(player, mgr);
        if (eligibleSlots.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[詞綴] 背包內沒有可重鑄的裝備。"));
            return true;
        }

        List<String> labels = new ArrayList<>();
        for (int slot : eligibleSlots) {
            ItemStack item = player.getInventory().getItem(slot);
            AffixData data = mgr.getCodec().read(item);
            String rarityTag = (data != null && data.rarity() != null) ? "[" + data.rarity().getDisplayName() + "] " : "";
            labels.add(rarityTag + formatItemLabel(item) + " (槽位 " + (slot + 1) + ")");
        }

        return support.sendSimpleForm(
                player,
                "✦ SFU 詞綴重鑄台",
                "請選擇要進行詞綴重鑄的裝備：",
                labels,
                index -> {
                    if (index != null && index >= 0 && index < eligibleSlots.size()) {
                        openReforgeOptionForm(player, eligibleSlots.get(index.intValue()));
                    }
                },
                null
        );
    }

    private void openReforgeOptionForm(Player player, int slot) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null) {
            return;
        }
        ItemStack target = player.getInventory().getItem(slot);
        if (target == null || target.getType().isAir()) {
            return;
        }
        EquipCategory cat = EquipCategory.classify(target, mgr.getConfig().getSlimefunWhitelist());
        if (cat == null) {
            return;
        }
        int worldTier = support.getPlugin().getEliteManager() != null
                ? support.getPlugin().getEliteManager().resolveWorldTier(player.getWorld())
                : 0;
        long baseSeed = mgr.getSeedStore().getOrCreateSeed(player.getUniqueId());

        StringBuilder content = new StringBuilder("目標裝備：").append(formatItemLabel(target)).append("\n");
        List<String> buttons = new ArrayList<>();
        for (int tier = 0; tier < 3; tier++) {
            long seed = ReforgeGui.computeOptionSeed(baseSeed, target.getType(), tier);
            AffixData preview = AffixItemCodec.rollDeterministic(
                    seed, cat, target.getType(), mgr.getConfig(),
                    mgr.getConfig().getReforgeRarityBias(tier), worldTier
            );
            int lapis = mgr.getConfig().getReforgeLapisCost(tier);
            int lvl = mgr.getConfig().getReforgeLevelCost(tier);
            int dust = mgr.getConfig().getReforgeGemDustCost(tier);
            content.append("\n檔位 ").append(tier + 1).append(" [").append(preview.rarity().getDisplayName()).append("]：");
            for (AffixRoll r : preview.rolls()) {
                content.append(" ").append(r.type().getDisplayName()).append("(").append(r.type().formatValueText(r.value())).append(")");
            }
            String dustSuffix = dust > 0 ? " / 寶石粉x" + dust : "";
            buttons.add("檔位 " + (tier + 1) + " [" + preview.rarity().getDisplayName() + "] - 青金石x" + lapis + " / " + lvl + "級" + dustSuffix);
        }
        buttons.add("← 返回裝備清單");

        support.sendSimpleForm(
                player,
                "✦ 選擇重鑄檔位",
                content.toString(),
                buttons,
                idx -> {
                    if (idx == null) {
                        return;
                    }
                    if (idx == 3) {
                        openReforgeForm(player);
                        return;
                    }
                    if (idx >= 0 && idx < 3) {
                        String err = mgr.performReforge(player, slot, idx, worldTier);
                        if (err != null) {
                            player.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] " + err));
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        } else {
                            player.playSound(player.getLocation(), Sound.BLOCK_SMITHING_TABLE_USE, 0.9f, 1.15f);
                            player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 重鑄成功！"));
                        }
                    }
                },
                null
        );
    }

    boolean openSocketForm(Player player) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<Integer> eligibleSlots = findEligibleEquipmentSlots(player, mgr);
        if (eligibleSlots.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[詞綴] 背包內沒有可鑲嵌寶石的裝備。"));
            return true;
        }
        List<String> labels = new ArrayList<>();
        for (int slot : eligibleSlots) {
            ItemStack item = player.getInventory().getItem(slot);
            AffixData data = mgr.getCodec().read(item);
            int sockets = data != null ? data.socketCount() : 0;
            int used = data != null ? data.gems().size() : 0;
            labels.add(formatItemLabel(item) + " [" + used + "/" + sockets + "槽]");
        }
        return support.sendSimpleForm(
                player,
                "◆ SFU 寶石鑲嵌台",
                "請選擇要管理寶石槽的裝備：",
                labels,
                idx -> {
                    if (idx != null && idx >= 0 && idx < eligibleSlots.size()) {
                        openSocketDetailForm(player, eligibleSlots.get(idx.intValue()));
                    }
                },
                null
        );
    }

    private void openSocketDetailForm(Player player, int equipSlot) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null) {
            return;
        }
        ItemStack target = player.getInventory().getItem(equipSlot);
        if (target == null || target.getType().isAir()) {
            return;
        }
        AffixData data = mgr.getCodec().read(target);
        int sockets = data != null ? data.socketCount() : 0;
        List<AffixData.SocketedGem> gems = data != null ? data.gems() : List.of();
        EquipCategory cat = EquipCategory.fromMaterial(target.getType());

        List<Integer> gemSlotsInInv = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (mgr.getGemCodec().isGem(s)) {
                gemSlotsInInv.add(i);
            }
        }

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (sockets < 3) {
            buttons.add("＋ 擴充 1 格寶石槽（" + mgr.getConfig().getSocketAddLevelCost() + "級 + 紫水晶塊x1）");
            actions.add(() -> {
                String err = mgr.addSocketSlot(player, equipSlot);
                if (err != null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] " + err));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 擴充寶石槽成功！"));
                    openSocketDetailForm(player, equipSlot);
                }
            });
        }

        if (gems.size() < sockets) {
            for (int gSlot : gemSlotsInInv) {
                AffixData.SocketedGem g = mgr.getGemCodec().readGem(player.getInventory().getItem(gSlot));
                if (g == null) {
                    continue;
                }
                AffixType a = g.type().resolveAffixFor(cat);
                double v = g.type().computeValue(cat, g.purity(), mgr.getConfig().getGlobalMultiplier());
                buttons.add("鑲嵌：" + g.purity().getDisplayName() + g.type().getDisplayName() + " (" + a.formatValueText(v) + ")");
                actions.add(() -> {
                    String err = mgr.socketGemFromSlot(player, equipSlot, gSlot);
                    if (err != null) {
                        player.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] " + err));
                    } else {
                        player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 寶石鑲嵌成功！"));
                        openSocketDetailForm(player, equipSlot);
                    }
                });
            }
        }

        for (int i = 0; i < gems.size(); i++) {
            int gemIdx = i;
            AffixData.SocketedGem g = gems.get(i);
            buttons.add("拆下槽 #" + (i + 1) + "：" + g.purity().getDisplayName() + g.type().getDisplayName()
                    + "（" + mgr.getConfig().getSocketRemoveLevelCost() + "級）");
            actions.add(() -> {
                String err = mgr.unsocketGem(player, equipSlot, gemIdx);
                if (err != null) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[詞綴] " + err));
                } else {
                    player.sendMessage(BaseMenu.colorizeItemText("&a[詞綴] 已拆回寶石！"));
                    openSocketDetailForm(player, equipSlot);
                }
            });
        }

        buttons.add("← 返回裝備清單");
        actions.add(() -> openSocketForm(player));

        support.sendSimpleForm(
                player,
                "◆ 管理寶石槽 (" + gems.size() + "/" + sockets + ")",
                "裝備：" + formatItemLabel(target),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx.intValue()).run();
                    }
                },
                null
        );
    }

    private static List<Integer> findEligibleEquipmentSlots(Player player, AffixManager mgr) {
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item == null || item.getType().isAir()) {
                continue;
            }
            if (mgr.getAttributeManager().isInsuredBroken(item)) {
                continue;
            }
            if (EquipCategory.classify(item, mgr.getConfig().getSlimefunWhitelist()) != null) {
                slots.add(i);
            }
        }
        return slots;
    }

    private static String formatItemLabel(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "未知裝備";
        }
        Material mat = item.getType();
        return mat.name().toLowerCase().replace('_', ' ');
    }
}
