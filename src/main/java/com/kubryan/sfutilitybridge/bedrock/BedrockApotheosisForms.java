package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.apotheosis.EnchantingTableStats;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）Apotheosis 擴充包原生表單（附魔台三屬性明細）。
 */
final class BedrockApotheosisForms {

    private final BedrockFormSupport support;

    BedrockApotheosisForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openEnchantingStatsForm(Player player, EnchantingTableStats stats) {
        if (stats == null || !support.isAvailableFor(player)) {
            return false;
        }
        int unlock = support.getPlugin().getApotheosisManager() != null
                ? support.getPlugin().getApotheosisManager().getConfig().getEnchantingSpecialUnlockPower()
                : 30;
        int bonusPct = (int) Math.round(stats.specialEnchantBonusChance(unlock) * 100.0);

        String content = "力量（Eterna）：" + stats.power() + " / " + stats.maxPower()
                + "（等級上限 " + stats.effectiveLevelCap() + " 級）\n"
                + "奧秘（Arcana）：" + stats.arcana() + "%（特殊附魔額外觸發率 " + bonusPct + "%）\n"
                + "穩定（Stability）：" + stats.stability() + "%（詛咒抵銷率 " + stats.stability() + "%）\n\n"
                + (stats.unlocksSpecialEnchants(unlock)
                ? "✔ 已達力量門檻，特殊附魔已解鎖進池！"
                : "✖ 放置更多書架使力量達 " + unlock + " 可解鎖特殊附魔進池。");

        return support.sendSimpleForm(
                player,
                "✦ 附魔台三屬性明細",
                content,
                List.of("✦ 開啟特殊附魔圖鑑", "關閉"),
                idx -> {
                    if (idx == 0) {
                        openSpecialEnchantCodexForm(player);
                    }
                },
                null
        );
    }

    boolean openStatsOverviewForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var maxHpAttr = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double maxHp = (maxHpAttr != null) ? maxHpAttr.getValue() : 20.0;
        double baseHp = (maxHpAttr != null) ? maxHpAttr.getBaseValue() : 20.0;
        var armorAttr = player.getAttribute(org.bukkit.attribute.Attribute.ARMOR);
        double armor = (armorAttr != null) ? armorAttr.getValue() : 0.0;
        var toughAttr = player.getAttribute(org.bukkit.attribute.Attribute.ARMOR_TOUGHNESS);
        double tough = (toughAttr != null) ? toughAttr.getValue() : 0.0;
        var dmgAttr = player.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
        double dmg = (dmgAttr != null) ? dmgAttr.getValue() : 1.0;

        StringBuilder sb = new StringBuilder();
        sb.append("生命值：").append(String.format(java.util.Locale.ROOT, "%.1f / %.1f", player.getHealth(), maxHp))
                .append("（基礎 ").append(String.format(java.util.Locale.ROOT, "%.1f", baseHp)).append("）\n");
        if (player.isHealthScaled()) {
            sb.append("⚠ 愛心條已縮放顯示為 ").append(Math.round(player.getHealthScale() / 2.0)).append(" 顆心\n");
        }
        sb.append("護甲：").append(String.format(java.util.Locale.ROOT, "%.1f", armor))
                .append(" | 韌性：").append(String.format(java.util.Locale.ROOT, "%.1f", tough))
                .append(" | 攻擊：").append(String.format(java.util.Locale.ROOT, "%.1f", dmg)).append("\n\n");

        var affixMgr = support.getPlugin().getAffixManager();
        if (affixMgr != null && affixMgr.getConfig().isEnabled()) {
            var totals = affixMgr.getAttributeManager().computeEquippedAffixTotals(player);
            appendGroup(sb, "【生存與防禦】", affixMgr, totals, com.kubryan.sfutilitybridge.gui.StatsOverviewMenu.DEFENSE_TYPES);
            appendGroup(sb, "【近戰與輸出】", affixMgr, totals, com.kubryan.sfutilitybridge.gui.StatsOverviewMenu.MELEE_TYPES);
            appendGroup(sb, "【遠程與機動】", affixMgr, totals, com.kubryan.sfutilitybridge.gui.StatsOverviewMenu.RANGED_MOBILITY_TYPES);
            appendGroup(sb, "【採掘與資源】", affixMgr, totals, com.kubryan.sfutilitybridge.gui.StatsOverviewMenu.UTILITY_TYPES);
        }

        var sem = support.getPlugin().getSpecialEnchantManager();
        if (sem != null && sem.isFeatureEnabled()) {
            var active = sem.getUtil().collectEquippedSpecialEnchants(player);
            sb.append("【生效中的特殊附魔】\n");
            if (active.isEmpty()) {
                sb.append("  （目前無特殊附魔）\n");
            } else {
                for (var e : active.entrySet()) {
                    sb.append("• ").append(e.getKey().getDisplayName())
                            .append(e.getKey().getMaxLevel() > 1 ? " " + com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.toRoman(e.getValue()) : "")
                            .append("\n");
                }
            }
            sb.append("\n");
        }

        return support.sendSimpleForm(
                player,
                "✦ 角色總屬性加成總覽",
                sb.toString().trim(),
                List.of("切換個人世界階級", "特殊附魔圖鑑", "關閉"),
                idx -> {
                    if (idx == 0) {
                        openWorldTierForm(player);
                    } else if (idx == 1) {
                        openSpecialEnchantCodexForm(player);
                    }
                },
                null
        );
    }

    boolean openWorldTierForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var eliteMgr = support.getPlugin().getEliteManager();
        var tierMgr = (eliteMgr != null) ? eliteMgr.getPersonalTierManager() : null;
        if (tierMgr == null) {
            return false;
        }
        tierMgr.evaluateAndUnlock(player);
        int selected = tierMgr.getSelectedTier(player.getUniqueId());
        int worldBase = eliteMgr.resolveWorldTier(player.getWorld());
        int effective = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.mergeEffectiveTier(selected, worldBase);

        String content = "目前個人選擇：T" + selected + "｜目前世界基礎：T" + worldBase + "\n"
                + "實際生效階級：T" + effective + "（取較高者）\n\n點擊下方階級切換：";

        var tiers = com.kubryan.sfutilitybridge.elite.PersonalWorldTier.values();
        java.util.List<String> buttons = new java.util.ArrayList<>(tiers.length + 1);
        for (var t : tiers) {
            boolean unlocked = tierMgr.isUnlocked(player.getUniqueId(), t.getLevel());
            String status = (t.getLevel() == selected) ? " [目前]" : (unlocked ? "" : " [未解鎖]");
            buttons.add("T" + t.getLevel() + " " + t.getDisplayName() + status);
        }
        buttons.add("✦ 菁英怪詞條圖鑑");
        buttons.add("返回");

        return support.sendSimpleForm(
                player,
                "✦ 個人世界階級",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < tiers.length) {
                        String err = tierMgr.selectTier(player, idx);
                        if (err != null) {
                            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&c[世界階級] " + err));
                        }
                        openWorldTierForm(player);
                    } else if (idx == tiers.length) {
                        openEliteAffixCodexForm(player);
                    } else if (idx == tiers.length + 1) {
                        openStatsOverviewForm(player);
                    }
                },
                null
        );
    }

    boolean openSpecialEnchantCodexForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var cats = com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.CodexCategory.values();
        List<String> buttons = new java.util.ArrayList<>(cats.length + 1);
        for (var cat : cats) {
            long cnt = com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu.filterEnchants(cat, null).size();
            buttons.add(cat.getLabel() + " (" + cnt + ")");
        }
        buttons.add("關閉");
        String content = "目前共有 " + com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.values().length + " 種原創特殊附魔。\n"
                + "取得方式：初階／高階附魔卷軸、附魔台（力量 ≥ 30）。\n"
                + "紅字詛咒無法用砂輪移除，請用「SFU 祛魔機」提取。\n\n請選擇分類瀏覽：";
        return support.sendSimpleForm(
                player,
                "✦ 特殊附魔圖鑑",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < cats.length) {
                        openSpecialEnchantCategoryForm(player, cats[idx]);
                    }
                },
                null
        );
    }

    private void openSpecialEnchantCategoryForm(Player player, com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.CodexCategory cat) {
        var list = com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu.filterEnchants(cat, null);
        List<String> buttons = new java.util.ArrayList<>(list.size() + 1);
        for (var e : list) {
            String tag = e.isCurse() ? "[詛咒] " : "";
            buttons.add(tag + e.getDisplayName() + "（" + e.getTargetGroup().getLabel() + "）");
        }
        buttons.add("返回分類");
        support.sendSimpleForm(
                player,
                "✦ " + cat.getLabel() + "（" + list.size() + " 種）",
                "點擊查看完整效果、等級、互斥與移除方式：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < list.size()) {
                        openSpecialEnchantDetailForm(player, list.get(idx), cat);
                    } else if (idx == list.size()) {
                        openSpecialEnchantCodexForm(player);
                    }
                },
                null
        );
    }

    private void openSpecialEnchantDetailForm(
            Player player,
            com.kubryan.sfutilitybridge.enchant.SpecialEnchantment ench,
            com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.CodexCategory backCat
    ) {
        List<String> allConflicts = new java.util.ArrayList<>(ench.getVanillaConflictLabels());
        allConflicts.addAll(ench.getSpecialConflictNames());
        String conflictText = allConflicts.isEmpty() ? "無" : String.join("、", allConflicts);
        String removeText = ench.isCurse()
                ? "砂輪無法移除，僅能以「SFU 祛魔機」花費 15 級安全提取"
                : "砂輪洗除，或「SFU 祛魔機」花費 6 級抽出為附魔書";
        String maxRoman = com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.toRoman(ench.getMaxLevel());

        String content = "名稱：" + ench.getDisplayName() + (ench.isCurse() ? " [紅字詛咒]" : "") + "\n"
                + "最高等級：" + maxRoman + "\n"
                + "適用部位：" + ench.getTargetGroup().getLabel() + "\n"
                + "效果：" + ench.getDescription() + "\n"
                + "互斥附魔：" + conflictText + "\n"
                + "移除方式：" + removeText;
        support.sendSimpleForm(
                player,
                "✦ " + ench.getDisplayName(),
                content,
                List.of("返回列表", "關閉"),
                idx -> {
                    if (idx == 0) {
                        openSpecialEnchantCategoryForm(player, backCat);
                    }
                },
                null
        );
    }

    boolean openEliteAffixCodexForm(Player player) {
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var cats = com.kubryan.sfutilitybridge.elite.EliteAffix.CodexCategory.values();
        List<String> buttons = new java.util.ArrayList<>(cats.length + 1);
        for (var cat : cats) {
            int cnt = com.kubryan.sfutilitybridge.elite.EliteAffixCodexMenu.filterAffixes(cat).size();
            buttons.add(cat.getLabel() + " (" + cnt + ")");
        }
        buttons.add("關閉");
        String content = "菁英怪共分 ★1～★4，擁有 " + com.kubryan.sfutilitybridge.elite.EliteAffix.values().length + " 種詞條。\n"
                + "• 領地內不會自然生成菁英怪\n"
                + "• 僕從與分裂體無掉落／無經驗\n"
                + "• 滿血 ≥ 90% 受致命怪傷保留半顆心（冷卻 60s）\n\n請選擇分類查詢：";
        return support.sendSimpleForm(
                player,
                "✦ 菁英怪詞條圖鑑",
                content,
                buttons,
                idx -> {
                    if (idx >= 0 && idx < cats.length) {
                        openEliteAffixCategoryForm(player, cats[idx]);
                    }
                },
                null
        );
    }

    private void openEliteAffixCategoryForm(Player player, com.kubryan.sfutilitybridge.elite.EliteAffix.CodexCategory cat) {
        var list = com.kubryan.sfutilitybridge.elite.EliteAffixCodexMenu.filterAffixes(cat);
        List<String> buttons = new java.util.ArrayList<>(list.size() + 1);
        for (var a : list) {
            buttons.add("[" + a.getDisplayName() + "] " + a.getCategory().getLabel());
        }
        buttons.add("返回分類");
        support.sendSimpleForm(
                player,
                "✦ " + cat.getLabel() + "（" + list.size() + " 種）",
                "點擊查看詞條效果、反制技巧與互斥規則：",
                buttons,
                idx -> {
                    if (idx >= 0 && idx < list.size()) {
                        openEliteAffixDetailForm(player, list.get(idx), cat);
                    } else if (idx == list.size()) {
                        openEliteAffixCodexForm(player);
                    }
                },
                null
        );
    }

    private void openEliteAffixDetailForm(
            Player player,
            com.kubryan.sfutilitybridge.elite.EliteAffix affix,
            com.kubryan.sfutilitybridge.elite.EliteAffix.CodexCategory backCat
    ) {
        List<String> conflicts = affix.getConflictNames();
        String content = "詞條：[" + affix.getDisplayName() + "]（" + affix.getId() + "）\n"
                + "分類：" + affix.getCategory().getLabel() + "\n"
                + "效果：" + affix.getDescription() + "\n"
                + "反制：" + affix.getCounterHint() + "\n"
                + "互斥：" + (conflicts.isEmpty() ? "無" : String.join("、", conflicts));
        support.sendSimpleForm(
                player,
                "✦ [" + affix.getDisplayName() + "]",
                content,
                List.of("返回列表", "關閉"),
                idx -> {
                    if (idx == 0) {
                        openEliteAffixCategoryForm(player, backCat);
                    }
                },
                null
        );
    }

    boolean openDisenchanterForm(Player player) {
        var sem = support.getPlugin().getSpecialEnchantManager();
        if (sem == null || !support.isAvailableFor(player)) {
            return false;
        }
        List<Integer> slots = new ArrayList<>();
        List<String> buttons = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item == null || item.getType().isAir() || sem.getUtil().isInsuredBroken(item)) {
                continue;
            }
            int count = countDisenchantEntries(sem, item);
            if (count > 0) {
                slots.add(i);
                buttons.add(item.getType().name().toLowerCase().replace('_', ' ')
                        + "（" + count + " 條附魔｜槽位 " + (i + 1) + "）");
            }
        }
        buttons.add("✦ 特殊附魔圖鑑");
        String content = slots.isEmpty()
                ? "背包內目前沒有帶有附魔的裝備或附魔書。\n需要普通書 + 經驗等級即可無損剝離。"
                : "選擇要進行祛魔／拆書的物品（保留原裝備與超上限等級）：";
        return support.sendSimpleForm(
                player,
                "✦ SFU 祛魔機",
                content,
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx < slots.size()) {
                        openDisenchanterItemForm(player, slots.get(idx));
                    } else if (idx == slots.size()) {
                        openSpecialEnchantCodexForm(player);
                    }
                },
                null
        );
    }

    private void openDisenchanterItemForm(Player player, int slot) {
        var sem = support.getPlugin().getSpecialEnchantManager();
        if (sem == null) return;
        ItemStack target = player.getInventory().getItem(slot);
        if (target == null || target.getType().isAir()) {
            openDisenchanterForm(player);
            return;
        }
        int booksOwned = countPlainVanillaBooks(player);
        int level = player.getLevel();

        record Entry(boolean special, org.bukkit.enchantments.Enchantment vanilla,
                     com.kubryan.sfutilitybridge.enchant.SpecialEnchantment se, int lvl, boolean curse, int cost, String label) {}
        List<Entry> entries = new ArrayList<>();

        var meta = target.getItemMeta();
        if (meta != null) {
            var vanillaMap = (target.getType() == org.bukkit.Material.ENCHANTED_BOOK
                    && meta instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta storage)
                    ? storage.getStoredEnchants()
                    : meta.getEnchants();
            for (var e : vanillaMap.entrySet()) {
                var ench = e.getKey();
                int lvl = e.getValue();
                boolean curse = ench.equals(org.bukkit.enchantments.Enchantment.BINDING_CURSE)
                        || ench.equals(org.bukkit.enchantments.Enchantment.VANISHING_CURSE);
                int cost = com.kubryan.sfutilitybridge.enchant.DisenchanterCalculator.vanillaExtractCost(lvl, ench.getMaxLevel(), curse);
                String name = ench.getKey().getKey() + " Lv." + lvl + (curse ? " [詛咒]" : (lvl > ench.getMaxLevel() ? " [超上限]" : ""));
                entries.add(new Entry(false, ench, null, lvl, curse, cost, name));
            }
        }
        for (var e : sem.getUtil().getEnchants(target).entrySet()) {
            var se = e.getKey();
            int cost = com.kubryan.sfutilitybridge.enchant.DisenchanterCalculator.specialExtractCost(se.isCurse());
            entries.add(new Entry(true, null, se, e.getValue(), se.isCurse(), cost,
                    se.getDisplayName() + (se.getMaxLevel() > 1 ? " " + com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.toRoman(e.getValue()) : "")
                            + (se.isCurse() ? " [詛咒]" : "")));
        }

        if (entries.isEmpty()) {
            openDisenchanterForm(player);
            return;
        }
        int totalCost = com.kubryan.sfutilitybridge.enchant.DisenchanterCalculator.totalBatchCost(
                entries.stream().map(Entry::cost).toList()
        );

        List<String> buttons = new ArrayList<>();
        for (Entry en : entries) {
            buttons.add("剝離：" + en.label() + "（1書+" + en.cost() + "級）");
        }
        buttons.add("一鍵全抽（" + entries.size() + "書+" + totalCost + "級）");
        buttons.add("← 返回物品列表");

        support.sendSimpleForm(
                player,
                "✦ 選擇要剝離的附魔",
                "持有普通書：" + booksOwned + " 本｜經驗等級：" + level + " 級",
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx == entries.size() + 1) {
                        openDisenchanterForm(player);
                        return;
                    }
                    if (idx == entries.size()) {
                        if (countPlainVanillaBooks(player) < entries.size() || player.getLevel() < totalCost) {
                            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&c[祛魔] 普通書或經驗等級不足。"));
                            return;
                        }
                        List<ItemStack> created = new ArrayList<>();
                        for (Entry en : entries) {
                            ItemStack b = extractEntry(sem, target, en.special(), en.vanilla(), en.se());
                            if (b != null) created.add(b);
                        }
                        if (!created.isEmpty()) {
                            consumePlainVanillaBooks(player, created.size());
                            player.setLevel(Math.max(0, player.getLevel() - totalCost));
                            player.getInventory().setItem(slot, cleanEmptyBook(sem, target));
                            for (ItemStack b : created) {
                                var ov = player.getInventory().addItem(b);
                                for (ItemStack d : ov.values()) player.getWorld().dropItemNaturally(player.getLocation(), d);
                            }
                            player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.15f);
                            player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&a[祛魔] 已一次抽出 " + created.size() + " 本附魔書！"));
                        }
                        openDisenchanterForm(player);
                        return;
                    }
                    Entry en = entries.get(idx);
                    if (countPlainVanillaBooks(player) < 1 || player.getLevel() < en.cost()) {
                        player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&c[祛魔] 需要 1 本普通書與 " + en.cost() + " 級經驗。"));
                        return;
                    }
                    ItemStack book = extractEntry(sem, target, en.special(), en.vanilla(), en.se());
                    if (book != null) {
                        consumePlainVanillaBooks(player, 1);
                        player.setLevel(Math.max(0, player.getLevel() - en.cost()));
                        player.getInventory().setItem(slot, cleanEmptyBook(sem, target));
                        var ov = player.getInventory().addItem(book);
                        for (ItemStack d : ov.values()) player.getWorld().dropItemNaturally(player.getLocation(), d);
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.25f);
                        player.sendMessage(com.kubryan.sfutilitybridge.gui.BaseMenu.colorizeItemText("&a[祛魔] 成功剝離 1 條附魔並封裝成書！"));
                    }
                    openDisenchanterItemForm(player, slot);
                },
                null
        );
    }

    private static int countDisenchantEntries(com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager sem, ItemStack item) {
        int count = sem.getUtil().getEnchants(item).size();
        var meta = item.getItemMeta();
        if (meta != null) {
            count += (item.getType() == org.bukkit.Material.ENCHANTED_BOOK
                    && meta instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta storage)
                    ? storage.getStoredEnchants().size()
                    : meta.getEnchants().size();
        }
        return count;
    }

    private static ItemStack extractEntry(
            com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager sem,
            ItemStack target,
            boolean special,
            org.bukkit.enchantments.Enchantment vanilla,
            com.kubryan.sfutilitybridge.enchant.SpecialEnchantment se
    ) {
        if (special) {
            var specials = new java.util.LinkedHashMap<>(sem.getUtil().getEnchants(target));
            Integer lvl = specials.remove(se);
            if (lvl == null) return null;
            sem.getUtil().setEnchants(target, specials);
            return sem.getUtil().createSpecialBook(java.util.Map.of(se, lvl));
        }
        var meta = target.getItemMeta();
        if (meta == null) return null;
        int lvl;
        if (target.getType() == org.bukkit.Material.ENCHANTED_BOOK
                && meta instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta storage) {
            lvl = storage.getStoredEnchantLevel(vanilla);
            if (lvl <= 0) return null;
            storage.removeStoredEnchant(vanilla);
            target.setItemMeta(storage);
        } else {
            lvl = meta.getEnchantLevel(vanilla);
            if (lvl <= 0) return null;
            meta.removeEnchant(vanilla);
            target.setItemMeta(meta);
        }
        ItemStack book = new ItemStack(org.bukkit.Material.ENCHANTED_BOOK, 1);
        if (book.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta bm) {
            bm.addStoredEnchant(vanilla, lvl, true);
            book.setItemMeta(bm);
        }
        return book;
    }

    private static ItemStack cleanEmptyBook(com.kubryan.sfutilitybridge.enchant.SpecialEnchantManager sem, ItemStack target) {
        if (target.getType() != org.bukkit.Material.ENCHANTED_BOOK) return target;
        boolean hasSpecial = !sem.getUtil().getEnchants(target).isEmpty();
        boolean hasVanilla = (target.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta s)
                && !s.getStoredEnchants().isEmpty();
        return (!hasSpecial && !hasVanilla) ? new ItemStack(org.bukkit.Material.BOOK, 1) : target;
    }

    private static int countPlainVanillaBooks(Player player) {
        int total = 0;
        for (ItemStack s : player.getInventory().getStorageContents()) {
            if (s != null && s.getType() == org.bukkit.Material.BOOK && !s.hasItemMeta()) {
                total += s.getAmount();
            }
        }
        return total;
    }

    private static void consumePlainVanillaBooks(Player player, int amount) {
        int remain = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remain > 0; i++) {
            ItemStack s = contents[i];
            if (s != null && s.getType() == org.bukkit.Material.BOOK && !s.hasItemMeta()) {
                int take = Math.min(remain, s.getAmount());
                remain -= take;
                if (s.getAmount() <= take) contents[i] = null;
                else s.setAmount(s.getAmount() - take);
            }
        }
        player.getInventory().setStorageContents(contents);
    }

    private static void appendGroup(
            StringBuilder sb,
            String title,
            com.kubryan.sfutilitybridge.affix.AffixManager affixMgr,
            java.util.Map<com.kubryan.sfutilitybridge.affix.AffixType, Double> totals,
            com.kubryan.sfutilitybridge.affix.AffixType[] types
    ) {
        sb.append(title).append("\n");
        boolean any = false;
        for (var type : types) {
            double val = totals.getOrDefault(type, 0.0);
            if (val <= 0.0) {
                continue;
            }
            any = true;
            double cap = affixMgr.getConfig().getCap(type.getCapKey(), 100.0);
            String unit = type.isPercentage() ? "%" : "";
            sb.append("• ").append(type.getDisplayName()).append(" +")
                    .append(String.format(java.util.Locale.ROOT, "%.1f", val)).append(unit)
                    .append(" / ").append(String.format(java.util.Locale.ROOT, "%.1f", cap)).append(unit);
            if (val >= cap - 1e-6) {
                sb.append(" [滿]");
            }
            sb.append("\n");
        }
        if (!any) {
            sb.append("  （目前無加成）\n");
        }
        sb.append("\n");
    }
}
