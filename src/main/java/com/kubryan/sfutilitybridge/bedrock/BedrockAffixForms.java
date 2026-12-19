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
                ? support.getPlugin().getEliteManager().resolveEffectiveTier(player)
                : 0;
        long baseSeed = mgr.getSeedStore().getOrCreateSeed(player.getUniqueId());

        StringBuilder content = new StringBuilder("目標裝備：").append(formatItemLabel(target))
                .append("（有效階級 T").append(worldTier).append("）\n");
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
            var essTier = mgr.getConfig().getReforgeEssenceTier(tier);
            int essCost = mgr.getConfig().isSalvageEnabled() && essTier != null
                    ? mgr.getConfig().getReforgeEssenceCost(tier)
                    : 0;
            content.append("\n檔位 ").append(tier + 1).append(" [").append(preview.rarity().getDisplayName()).append("]：");
            for (AffixRoll r : preview.rolls()) {
                content.append(" ").append(r.type().getDisplayName()).append("(").append(r.type().formatValueText(r.value())).append(")");
            }
            String dustSuffix = dust > 0 ? " / 寶石粉x" + dust : "";
            String essSuffix = essCost > 0 ? " / " + stripColor(essTier.getDisplayName()) + "x" + essCost : "";
            buttons.add("檔位 " + (tier + 1) + " [" + preview.rarity().getDisplayName() + "] - 青金石x" + lapis + " / " + lvl + "級" + dustSuffix + essSuffix);
        }
        buttons.add("前往詞綴拆解台");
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
                        openSalvageForm(player);
                        return;
                    }
                    if (idx == 4) {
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

    boolean openSalvageForm(Player player) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<Integer> salvageSlots = new ArrayList<>();
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = 0; i < 36; i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item == null || item.getType().isAir() || mgr.getAttributeManager().isInsuredBroken(item)) {
                continue;
            }
            AffixData.SocketedGem gem = mgr.getGemCodec().readGem(item);
            AffixData data = mgr.getCodec().read(item);
            if (gem != null) {
                int slot = i;
                salvageSlots.add(slot);
                buttons.add("寶石：" + gem.purity().getDisplayName() + gem.type().getDisplayName() + " x" + item.getAmount());
                actions.add(() -> openSalvageConfirmForm(player, slot));
            } else if (data != null) {
                int slot = i;
                salvageSlots.add(slot);
                String tag = data.rarity() != null ? "[" + data.rarity().getDisplayName() + "] " : "";
                buttons.add(tag + formatItemLabel(item) + " (槽位 " + (slot + 1) + ")");
                actions.add(() -> openSalvageConfirmForm(player, slot));
            }
        }

        int lowOwned = mgr.getEssenceCodec().countInInventory(player, com.kubryan.sfutilitybridge.affix.AffixEssenceTier.LOW);
        int midOwned = mgr.getEssenceCodec().countInInventory(player, com.kubryan.sfutilitybridge.affix.AffixEssenceTier.MID);
        int ratio = com.kubryan.sfutilitybridge.affix.AffixEssenceTier.UPGRADE_RATIO;

        buttons.add("升階：4×凡品碎屑 → 1×秘法結晶 (" + lowOwned + "/" + ratio + ")");
        actions.add(() -> {
            String err = mgr.upgradeEssence(player, com.kubryan.sfutilitybridge.affix.AffixEssenceTier.LOW);
            player.sendMessage(BaseMenu.colorizeItemText(err != null ? "&c[拆解] " + err : "&a[拆解] 升階成功！"));
            openSalvageForm(player);
        });
        buttons.add("升階：4×秘法結晶 → 1×神話餘燼 (" + midOwned + "/" + ratio + ")");
        actions.add(() -> {
            String err = mgr.upgradeEssence(player, com.kubryan.sfutilitybridge.affix.AffixEssenceTier.MID);
            player.sendMessage(BaseMenu.colorizeItemText(err != null ? "&c[拆解] " + err : "&a[拆解] 升階成功！"));
            openSalvageForm(player);
        });
        buttons.add("前往詞綴重鑄台");
        actions.add(() -> openReforgeForm(player));

        String header = salvageSlots.isEmpty()
                ? "背包內目前無可拆解的詞綴裝或寶石。\n仍可進行材料 4 合 1 升階："
                : "選擇要拆解的詞綴裝備（自動退回寶石）或整組寶石：";
        return support.sendSimpleForm(
                player,
                "✦ SFU 詞綴拆解台",
                header,
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openSalvageConfirmForm(Player player, int slot) {
        AffixManager mgr = support.getPlugin().getAffixManager();
        if (mgr == null) {
            return;
        }
        ItemStack target = player.getInventory().getItem(slot);
        if (target == null || target.getType().isAir()) {
            openSalvageForm(player);
            return;
        }
        StringBuilder sb = new StringBuilder();
        AffixData.SocketedGem gem = mgr.getGemCodec().readGem(target);
        if (gem != null) {
            var apo = support.getPlugin().getApotheosisManager();
            int yield = (apo != null)
                    ? com.kubryan.sfutilitybridge.apotheosis.GemDustCodec.computeTotalYield(gem.purity(), target.getAmount(), apo.getConfig())
                    : target.getAmount();
            sb.append("物品：").append(gem.purity().getDisplayName()).append(gem.type().getDisplayName())
                    .append(" x").append(target.getAmount()).append("\n")
                    .append("預計產出：詞綴寶石粉 x").append(yield).append("\n\n確認後將銷毀該整組寶石。");
        } else {
            AffixData data = mgr.getCodec().read(target);
            if (data == null) {
                openSalvageForm(player);
                return;
            }
            var essTier = com.kubryan.sfutilitybridge.affix.AffixEssenceTier.forRarity(data.rarity());
            int yield = mgr.getConfig().getSalvageYield(data.rarity());
            sb.append("裝備：").append(formatItemLabel(target))
                    .append(" [").append(data.rarity().getDisplayName()).append("]\n")
                    .append("預計產出：").append(stripColor(essTier.getDisplayName())).append(" x").append(yield).append("\n");
            if (!data.gems().isEmpty()) {
                sb.append("✔ 自動退回已鑲嵌寶石：").append(data.gems().size()).append(" 顆\n");
            }
            var sem = support.getPlugin().getSpecialEnchantManager();
            int specialCount = (sem != null && sem.isFeatureEnabled()) ? sem.getUtil().getEnchants(target).size() : 0;
            int overCapCount = com.kubryan.sfutilitybridge.enchant.SpecialEnchantUtil.countOverCapVanillaEnchants(target);
            if (specialCount > 0) {
                sb.append("⚠ 警告：帶有 ").append(specialCount).append(" 條特殊附魔！\n");
            }
            if (overCapCount > 0) {
                sb.append("⚠ 警告：帶有 ").append(overCapCount).append(" 條超上限原版附魔！\n");
            }
            if (specialCount > 0 || overCapCount > 0) {
                sb.append("建議先至「SFU 祛魔機」無損抽出後再拆解。\n");
            }
            sb.append("\n確認後將永久銷毀此裝備！");
        }

        support.sendSimpleForm(
                player,
                "確認拆解",
                sb.toString(),
                List.of("✔ 確認拆解", "← 取消返回"),
                idx -> {
                    if (idx != null && idx == 0) {
                        String res = mgr.performSalvage(player, slot);
                        if (res != null && res.startsWith("ERR:")) {
                            player.sendMessage(BaseMenu.colorizeItemText("&c[拆解] " + res.substring(4)));
                            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                        } else if (res != null) {
                            player.sendMessage(BaseMenu.colorizeItemText("&a[拆解] " + res));
                            player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.9f, 1.1f);
                        }
                    }
                    openSalvageForm(player);
                },
                null
        );
    }

    private static String stripColor(String text) {
        return text == null ? "" : text.replaceAll("&[0-9a-fk-orA-FK-OR]", "");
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
