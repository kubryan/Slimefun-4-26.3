package com.kubryan.sfutilitybridge.fishing;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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

/**
 * 生態釣魚圖鑑 Java GUI（31 種啟用魚種、出沒條件提示、個人最大尺寸、前五名排行榜與稱號切換）。
 */
public final class FishingCodexMenu extends BaseMenu {

    private static final int LEADERBOARD_SLOT = 47;
    private static final int TITLE_SLOT = 49;
    private static final int CLOSE_SLOT = 51;

    private final FishingManager manager;
    private final List<FishSpecies> activeSpecies;

    public FishingCodexMenu(SFUtilityBridge plugin, Player viewer, FishingManager manager) {
        super(plugin, viewer, "gui.fishing-codex", "&8&lSFU 終端 &7| &3&l生態釣魚圖鑑", 54);
        this.manager = manager;
        this.activeSpecies = FishSpecies.getActiveSpecies();
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of(), null);
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        Map<FishSpecies, FishingCodexRepository.CodexEntry> codex = manager.getRepository().getPlayerCodex(viewer.getUniqueId());

        for (int i = 0; i < Math.min(45, activeSpecies.size()); i++) {
            FishSpecies sp = activeSpecies.get(i);
            FishingCodexRepository.CodexEntry entry = codex.get(sp);
            if (entry != null) {
                List<String> lore = new ArrayList<>();
                lore.add(sp.getRarity().getColorCode() + "【" + sp.getRarity().getDisplayName() + "】"
                        + " &8| " + sp.getPool().getColorCode() + sp.getPool().getDisplayName());
                lore.add("&7條件：&f" + sp.getConditionHint());
                lore.add("&a✔ 已收集 &7| 累計：&f" + entry.catchCount() + " 條 &7| 最大：&e"
                        + String.format(Locale.ROOT, "%.1f cm", entry.maxSizeCm()));
                List<FishingCodexRepository.CodexEntry> top = manager.getRepository().getTopSizesFor(sp, 3);
                if (!top.isEmpty()) {
                    lore.add("&8&m────────────────────");
                    lore.add("&6尺寸排行榜：");
                    for (int r = 0; r < top.size(); r++) {
                        var t = top.get(r);
                        lore.add("&7#" + (r + 1) + " &f" + t.playerName() + " &e"
                                + String.format(Locale.ROOT, "%.1f cm", t.maxSizeCm()));
                    }
                }
                inventory.setItem(i, makeItem(
                        Material.TROPICAL_FISH,
                        sp.getColoredName(),
                        lore,
                        new NamespacedKey("sfutilitybridge", "fish/" + sp.getId())
                ));
            } else {
                inventory.setItem(i, makeItem(
                        Material.GRAY_DYE,
                        "&7？？？ &8(" + sp.getRarity().getColorCode() + sp.getRarity().getDisplayName() + "&8)",
                        List.of(
                                "&8尚未收集",
                                "&7出沒提示：&f" + sp.getConditionHint()
                        ),
                        null
                ));
            }
        }

        // 傳說排行榜按鈕
        List<String> lbLore = new ArrayList<>();
        lbLore.add("&7全服傳說魚累計釣獲排行：");
        var topLeg = manager.getRepository().getTopLegendaryCatchers(5);
        if (topLeg.isEmpty()) {
            lbLore.add("&8目前尚無傳說魚紀錄");
        } else {
            for (int i = 0; i < topLeg.size(); i++) {
                var e = topLeg.get(i);
                lbLore.add("&6#" + (i + 1) + " &f" + e.getKey() + " &e" + e.getValue() + " 條");
            }
        }
        inventory.setItem(LEADERBOARD_SLOT, makeItem(Material.GOLD_INGOT, "&6&l🏆 傳說釣手排行榜", lbLore, null));

        // 稱號切換按鈕
        int unlocked = manager.getRepository().getUniqueUnlockedCount(viewer.getUniqueId());
        var unlockedTitles = manager.getTitleManager().getUnlockedTitles(viewer.getUniqueId());
        String currentId = manager.getRepository().getSelectedTitle(viewer.getUniqueId());
        List<String> titleLore = new ArrayList<>();
        titleLore.add("&7圖鑑收集進度：&f" + unlocked + " / " + activeSpecies.size());
        titleLore.add("&7已解鎖稱號數：&e" + unlockedTitles.size() + " 個");
        titleLore.add("&7目前顯示：&f" + (currentId == null ? "自動最高階" : (currentId.isBlank() ? "已隱藏" : currentId)));
        titleLore.add("");
        titleLore.add("&e▸ 點擊循環切換已解鎖稱號／關閉稱號顯示");
        inventory.setItem(TITLE_SLOT, makeItem(Material.NAME_TAG, "&d&l✦ 釣魚稱號管理", titleLore, null));

        inventory.setItem(CLOSE_SLOT, makeItem(Material.BARRIER, "&c關閉圖鑑", List.of(), null));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw == CLOSE_SLOT) {
            viewer.closeInventory();
            return;
        }
        if (raw == TITLE_SLOT) {
            cycleTitle();
            inventory.clear();
            setupItems();
        }
    }

    private void cycleTitle() {
        var unlocked = manager.getTitleManager().getUnlockedTitles(viewer.getUniqueId());
        if (unlocked.isEmpty()) {
            viewer.sendMessage(colorizeItemText("&e[釣魚稱號] 尚未解鎖任何釣魚稱號，快去收集更多魚種吧！"));
            return;
        }
        String current = manager.getRepository().getSelectedTitle(viewer.getUniqueId());
        FishingTitleManager.FishingTitle next = null;
        if (current == null || current.isBlank()) {
            next = unlocked.get(0);
        } else {
            for (int i = 0; i < unlocked.size(); i++) {
                if (unlocked.get(i).getId().equalsIgnoreCase(current)) {
                    next = (i + 1 < unlocked.size()) ? unlocked.get(i + 1) : null;
                    break;
                }
            }
        }
        manager.getTitleManager().selectAndApplyTitle(viewer, next);
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.25f);
        viewer.sendMessage(colorizeItemText(
                next == null
                        ? "&7[釣魚稱號] 已隱藏釣魚稱號前綴。"
                        : "&a[釣魚稱號] 已切換稱號為：" + next.getPrefix()
        ));
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines, NamespacedKey itemModel) {
        ItemStack s = new ItemStack(mat, 1);
        ItemMeta meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(colorizeItemText(line));
                meta.lore(comps);
            }
            if (itemModel != null) {
                meta.setItemModel(itemModel);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            s.setItemMeta(meta);
        }
        return s;
    }
}
