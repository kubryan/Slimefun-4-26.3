package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.fishing.FishBiomePool;
import com.kubryan.sfutilitybridge.fishing.FishSpecies;
import com.kubryan.sfutilitybridge.fishing.FishingCodexRepository;
import com.kubryan.sfutilitybridge.fishing.FishingManager;
import com.kubryan.sfutilitybridge.fishing.FishingTitleManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 基岩版（Geyser / Floodgate）生態釣魚圖鑑、排行榜與稱號原生表單。
 */
final class BedrockFishingForms {

    private final BedrockFormSupport support;

    BedrockFishingForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openFishingCodexForm(Player player) {
        FishingManager mgr = support.getPlugin().getFishingManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        int unlocked = mgr.getRepository().getUniqueUnlockedCount(player.getUniqueId());
        int total = FishSpecies.getActiveSpecies().size();

        List<String> buttons = new ArrayList<>();
        FishBiomePool[] pools = {
                FishBiomePool.OCEAN, FishBiomePool.RIVER, FishBiomePool.SWAMP,
                FishBiomePool.SNOW, FishBiomePool.CAVE, FishBiomePool.END
        };
        for (FishBiomePool pool : pools) {
            buttons.add("查看魚池：" + pool.getDisplayName());
        }
        buttons.add("🏆 傳說釣手排行榜");
        buttons.add("✦ 切換釣魚稱號");

        return support.sendSimpleForm(
                player,
                "🐟 生態釣魚圖鑑 (" + unlocked + "/" + total + ")",
                "請選擇要查看的魚池或排行榜：",
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx < pools.length) {
                        openPoolDetailForm(player, mgr, pools[idx]);
                    } else if (idx == pools.length) {
                        openLeaderboardForm(player, mgr);
                    } else if (idx == pools.length + 1) {
                        openTitleForm(player, mgr);
                    }
                },
                null
        );
    }

    boolean openWorkbenchForm(Player player) {
        var plugin = support.getPlugin();
        if (!support.isAvailableFor(player)) {
            return false;
        }
        var rod = player.getInventory().getItemInMainHand();
        int tier = com.kubryan.sfutilitybridge.fishing.FishingRodModule.readRodTier(plugin, rod);
        if (tier <= 0) {
            return support.sendSimpleForm(
                    player,
                    "⚓ SFU 釣魚工作台",
                    "請先手持 SFU 生態釣竿（T1～T5）再開啟釣魚工作台。\n可在 Slimefun 指南「生態釣魚與料理」合成 T1 生態釣竿。",
                    List.of("關閉"),
                    idx -> {},
                    null
            );
        }
        int maxSlots = com.kubryan.sfutilitybridge.fishing.FishingRodModule.slotsForRodTier(tier);
        var installed = com.kubryan.sfutilitybridge.fishing.FishingRodModule.readRodModules(plugin, rod);

        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        sb.append("目前釣竿：T").append(tier).append(" 生態釣竿（模組槽 ")
                .append(installed.size()).append("/").append(maxSlots).append("）\n");

        if (tier < 5) {
            int nextTier = tier + 1;
            int scaleCost = nextTier * 4;
            int oilCost = nextTier * 2;
            int lvlCost = nextTier * 5;
            sb.append("升階消耗：魚鱗 x").append(scaleCost).append(" ＋ 精煉魚油 x").append(oilCost)
                    .append(" ＋ ").append(lvlCost).append(" 級經驗\n");
            buttons.add("⬆ 升階至 T" + nextTier + " 生態釣竿");
            actions.add(() -> {
                if (player.getLevel() < lvlCost
                        || countSfItem(player, com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.FISH_SCALES_ID) < scaleCost
                        || countSfItem(player, com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.FISH_OIL_ID) < oilCost) {
                    player.sendMessage(BaseMenu.colorizeItemText("&c[釣魚] 材料或經驗等級不足（需魚鱗x" + scaleCost + "、精煉魚油x" + oilCost + "、" + lvlCost + "級）。"));
                } else {
                    consumeSfItem(player, com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.FISH_SCALES_ID, scaleCost);
                    consumeSfItem(player, com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.FISH_OIL_ID, oilCost);
                    player.setLevel(Math.max(0, player.getLevel() - lvlCost));
                    var curMods = com.kubryan.sfutilitybridge.fishing.FishingRodModule.readRodModules(plugin, rod);
                    com.kubryan.sfutilitybridge.fishing.FishingRodModule.writeRodData(plugin, rod, nextTier, curMods);
                    com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, nextTier, curMods);
                    player.getInventory().setItemInMainHand(rod);
                    player.playSound(player.getLocation(), org.bukkit.Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
                    player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚] 釣竿已升階至 T" + nextTier + "（保留所有附魔與模組）！"));
                }
                openWorkbenchForm(player);
            });
        } else {
            sb.append("✔ 已達最高階 T5 傳說生態釣竿！\n");
        }

        // 拆下已安裝模組
        for (int i = 0; i < installed.size(); i++) {
            int idxMod = i;
            var mod = installed.get(i);
            buttons.add("拆下模組：" + mod.getDisplayName());
            actions.add(() -> {
                var curMods = com.kubryan.sfutilitybridge.fishing.FishingRodModule.readRodModules(plugin, rod);
                if (idxMod < curMods.size()) {
                    var removed = curMods.remove(idxMod);
                    com.kubryan.sfutilitybridge.fishing.FishingRodModule.writeRodData(plugin, rod, tier, curMods);
                    com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, tier, curMods);
                    player.getInventory().setItemInMainHand(rod);
                    var modSf = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getById(removed.slimefunId());
                    if (modSf != null) player.getInventory().addItem(modSf.getItem().clone());
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.2f);
                    player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚] 已拆下模組：" + removed.getDisplayName() + "。"));
                }
                openWorkbenchForm(player);
            });
        }

        // 安裝背包內模組
        if (installed.size() < maxSlots) {
            for (int s = 0; s < 36; s++) {
                var item = player.getInventory().getItem(s);
                if (item == null || item.getType().isAir()) continue;
                var sf = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(item);
                if (sf == null || !sf.getId().startsWith("SFU_ROD_MODULE_")) continue;
                var mod = com.kubryan.sfutilitybridge.fishing.FishingRodModule.fromId(sf.getId().substring("SFU_ROD_MODULE_".length()));
                if (mod == null || installed.contains(mod)) continue;
                int slotIdx = s;
                buttons.add("安裝模組：" + mod.getDisplayName());
                actions.add(() -> {
                    var src = player.getInventory().getItem(slotIdx);
                    if (src != null && !src.getType().isAir()) {
                        if (src.getAmount() <= 1) player.getInventory().setItem(slotIdx, null);
                        else { src.setAmount(src.getAmount() - 1); player.getInventory().setItem(slotIdx, src); }
                        var curMods = com.kubryan.sfutilitybridge.fishing.FishingRodModule.readRodModules(plugin, rod);
                        curMods.add(mod);
                        com.kubryan.sfutilitybridge.fishing.FishingRodModule.writeRodData(plugin, rod, tier, curMods);
                        com.kubryan.sfutilitybridge.fishing.FishingSlimefunRegistry.refreshRodLoreAndName(plugin, rod, tier, curMods);
                        player.getInventory().setItemInMainHand(rod);
                        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.3f);
                        player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚] 已安裝模組：" + mod.getDisplayName() + "！"));
                    }
                    openWorkbenchForm(player);
                });
            }
        }

        buttons.add("關閉");
        return support.sendSimpleForm(
                player,
                "⚓ SFU 釣魚工作台",
                sb.toString().trim(),
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private static int countSfItem(Player player, String sfId) {
        int total = 0;
        for (var s : player.getInventory().getStorageContents()) {
            if (s != null && !s.getType().isAir()) {
                var sf = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(s);
                if (sf != null && sfId.equals(sf.getId())) total += s.getAmount();
            }
        }
        return total;
    }

    private static void consumeSfItem(Player player, String sfId, int amount) {
        int remain = amount;
        var contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && remain > 0; i++) {
            var s = contents[i];
            if (s != null && !s.getType().isAir()) {
                var sf = io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem.getByItem(s);
                if (sf != null && sfId.equals(sf.getId())) {
                    int take = Math.min(remain, s.getAmount());
                    remain -= take;
                    if (s.getAmount() <= take) contents[i] = null;
                    else s.setAmount(s.getAmount() - take);
                }
            }
        }
        player.getInventory().setStorageContents(contents);
    }

    private void openPoolDetailForm(Player player, FishingManager mgr, FishBiomePool pool) {
        Map<FishSpecies, FishingCodexRepository.CodexEntry> codex = mgr.getRepository().getPlayerCodex(player.getUniqueId());
        StringBuilder sb = new StringBuilder();
        for (FishSpecies sp : FishSpecies.getActiveSpecies()) {
            if (sp.getPool() != pool) continue;
            FishingCodexRepository.CodexEntry e = codex.get(sp);
            if (e != null) {
                sb.append("✔ ").append(sp.getDisplayName())
                        .append(" [").append(sp.getRarity().getDisplayName()).append("] - 最大 ")
                        .append(String.format(Locale.ROOT, "%.1fcm", e.maxSizeCm()))
                        .append(" (").append(e.catchCount()).append("條)\n");
            } else {
                sb.append("✖ ？？？ [").append(sp.getRarity().getDisplayName()).append("] - ")
                        .append(sp.getCondition().getHint()).append("\n");
            }
        }
        support.sendSimpleForm(
                player,
                "魚池：" + pool.getDisplayName(),
                sb.toString(),
                List.of("← 返回圖鑑"),
                idx -> openFishingCodexForm(player),
                null
        );
    }

    private void openLeaderboardForm(Player player, FishingManager mgr) {
        var top = mgr.getRepository().getTopLegendaryCatchers(10);
        StringBuilder sb = new StringBuilder("全服傳說魚累計釣獲前十名：\n\n");
        if (top.isEmpty()) {
            sb.append("目前尚無任何傳說魚紀錄。");
        } else {
            for (int i = 0; i < top.size(); i++) {
                var e = top.get(i);
                sb.append("#").append(i + 1).append(" ").append(e.getKey())
                        .append(" — ").append(e.getValue()).append(" 條\n");
            }
        }
        support.sendSimpleForm(
                player,
                "🏆 傳說釣手排行榜",
                sb.toString(),
                List.of("← 返回圖鑑"),
                idx -> openFishingCodexForm(player),
                null
        );
    }

    private void openTitleForm(Player player, FishingManager mgr) {
        var unlocked = mgr.getTitleManager().getUnlockedTitles(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        for (FishingTitleManager.FishingTitle t : unlocked) {
            buttons.add("套用稱號：" + t.getDisplayName());
        }
        buttons.add("隱藏釣魚稱號");
        buttons.add("← 返回圖鑑");

        support.sendSimpleForm(
                player,
                "✦ 釣魚稱號管理",
                "已解鎖 " + unlocked.size() + " 個稱號（不覆蓋原權限組前綴）：",
                buttons,
                idx -> {
                    if (idx == null || idx < 0) return;
                    if (idx < unlocked.size()) {
                        var chosen = unlocked.get(idx);
                        mgr.getTitleManager().selectAndApplyTitle(player, chosen);
                        player.sendMessage(BaseMenu.colorizeItemText("&a[釣魚稱號] 已套用：" + chosen.getPrefix()));
                    } else if (idx == unlocked.size()) {
                        mgr.getTitleManager().selectAndApplyTitle(player, null);
                        player.sendMessage(BaseMenu.colorizeItemText("&7[釣魚稱號] 已隱藏釣魚稱號。"));
                    } else {
                        openFishingCodexForm(player);
                    }
                },
                null
        );
    }
}
