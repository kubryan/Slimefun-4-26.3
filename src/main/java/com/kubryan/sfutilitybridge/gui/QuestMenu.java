package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.quest.QuestManager;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class QuestMenu extends BaseMenu {

    private static final String MENU_PATH = "gui.quest-menu";

    private final String selectedCategoryId;

    public QuestMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, "main");
    }

    public QuestMenu(SFUtilityBridge plugin, Player viewer, String selectedCategoryId) {
        super(plugin, viewer, MENU_PATH, "&8&lSFU 任務書 &7| &6開荒導引與獎勵", 54);
        this.selectedCategoryId = selectedCategoryId;
    }

    @Override
    protected void setupItems() {
        QuestManager qm = plugin.getQuestManager();
        if (qm == null || !qm.isFeatureEnabled()) {
            registerButton(null, "disabled", 22, Material.BARRIER, "&c任務系統目前已停用", List.of());
            fillBackground();
            return;
        }

        // 頂部第 1 排：僅顯示目前已解鎖的任務分類頁籤
        List<QuestManager.QuestCategory> cats = qm.getVisibleCategories(viewer);
        int[] tabSlots = {1, 3, 5, 7};
        String activeCategory = selectedCategoryId;
        QuestManager.QuestCategory currentCatObj = qm.getCategory(activeCategory);
        if ((currentCatObj == null || !qm.isCategoryUnlocked(viewer, currentCatObj)) && !cats.isEmpty()) {
            activeCategory = cats.getFirst().id();
        }

        for (int i = 0; i < Math.min(cats.size(), tabSlots.length); i++) {
            QuestManager.QuestCategory cat = cats.get(i);
            int slot = tabSlots[i];
            boolean selected = cat.id().equals(activeCategory);

            List<QuestManager.QuestDefinition> allInCat = qm.getQuestsInCategory(cat.id());
            List<QuestManager.QuestDefinition> visibleInCat = qm.getVisibleQuestsInCategory(viewer, cat.id());

            long claimedInCat = allInCat.stream()
                    .filter(q -> qm.getQuestStatus(viewer, q) == QuestManager.QuestStatus.CLAIMED)
                    .count();
            long readyInCat = visibleInCat.stream()
                    .filter(q -> qm.getQuestStatus(viewer, q) == QuestManager.QuestStatus.READY_TO_CLAIM)
                    .count();

            List<String> lore = new ArrayList<>(cat.description());
            lore.add("");
            if (cat.sequential()) {
                int currentChapter = (int) Math.min(claimedInCat + 1, allInCat.size());
                if (claimedInCat >= allInCat.size()) {
                    lore.add("&7章節狀態：&a&l全數章節已完成");
                } else {
                    lore.add("&7目前章節：&e第 " + currentChapter + " 章 &7（已完成 &a" + claimedInCat + " &7章）");
                }
            } else {
                lore.add("&7完成進度：&a" + claimedInCat + " &7/ &e" + allInCat.size());
            }
            if (readyInCat > 0) {
                lore.add("&6&l✦ 有 " + readyInCat + " 項獎勵可領取！");
            }
            lore.add(selected ? "&a▸ 目前檢視中" : "&e▸ 點擊切換至此分類");

            ItemStack tabIcon = new ItemStack(cat.icon());
            ItemMeta meta = tabIcon.getItemMeta();
            if (meta != null) {
                meta.displayName(colorizeItemText(cat.name() + (selected ? " &a[檢視中]" : "")));
                List<Component> coloredLore = new ArrayList<>(lore.size());
                for (String l : lore) {
                    coloredLore.add(colorizeItemText(l));
                }
                meta.lore(coloredLore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
                if (selected || readyInCat > 0) {
                    meta.setEnchantmentGlintOverride(true);
                }
                tabIcon.setItemMeta(meta);
            }
            getInventory().setItem(slot, tabIcon);
            slotActions.put(slot, "tab:" + cat.id());
        }

        // 中央任務展示區（僅渲染已解鎖出現的任務，未解鎖的後續章節完全隱藏）
        int[] questSlots = {
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34
        };
        List<QuestManager.QuestDefinition> visibleQuests = qm.getVisibleQuestsInCategory(viewer, activeCategory);
        for (int i = 0; i < Math.min(visibleQuests.size(), questSlots.length); i++) {
            QuestManager.QuestDefinition quest = visibleQuests.get(i);
            int slot = questSlots[i];
            QuestManager.QuestStatus status = qm.getQuestStatus(viewer, quest);
            SlimefunItem guideTarget = qm.resolveGuideTarget(quest);
            placeQuestIcon(slot, quest, status, guideTarget != null);
        }

        // 底部導覽列：進度總覽（48）、返回主選單（49）、關閉（50）
        int totalClaimed = qm.getClaimedCount(viewer.getUniqueId());
        registerButton(
                null,
                "quest-summary",
                48,
                Material.WRITABLE_BOOK,
                "&e&l開荒累積紀錄",
                List.of(
                        "&7已領取獎勵任務：&a" + totalClaimed + " &7項",
                        "&7完成當前章節並領獎後，下一章節將會自動解鎖出現"
                )
        );

        registerButton(
                null,
                "back-main",
                49,
                Material.NETHER_STAR,
                "&b&l開啟 SFU 主選單",
                List.of("&7前往 SFUtilityBridge 綜合功能主選單")
        );

        registerButton(
                null,
                "close",
                50,
                Material.BARRIER,
                "&c&l關閉任務書",
                List.of()
        );

        fillBackground();
    }

    private void placeQuestIcon(
            int slot,
            QuestManager.QuestDefinition quest,
            QuestManager.QuestStatus status,
            boolean hasGuideTarget
    ) {
        Material displayMat = (status == QuestManager.QuestStatus.CLAIMED)
                ? Material.LIME_STAINED_GLASS_PANE
                : quest.icon();

        String statusTag = switch (status) {
            case IN_PROGRESS -> "&e[進行中]";
            case READY_TO_CLAIM -> "&a&l[可領取獎勵！]";
            case CLAIMED -> "&7[已完成領取]";
            default -> "&8[未解鎖]";
        };

        List<String> lore = new ArrayList<>();
        lore.add("&7狀態：" + statusTag);
        lore.add("");
        lore.addAll(quest.lore());
        lore.add("");
        lore.add("&6▸ 任務獎勵：&e+" + quest.xp() + " 經驗點數 &7+ 開荒物資");

        if (status == QuestManager.QuestStatus.READY_TO_CLAIM) {
            lore.add("&a&l▸ 左鍵點擊：&f立即領取獎勵（領取後解鎖下一章節）");
            if (hasGuideTarget) {
                lore.add("&b▸ 右鍵點擊：&7跳轉至該科技的指南書解鎖／配方頁面");
            }
        } else if (status == QuestManager.QuestStatus.IN_PROGRESS) {
            if (hasGuideTarget) {
                lore.add("&b&l▸ 點擊跳轉：&f前往黏液科技指南書查看解鎖位置與配方");
            } else {
                lore.add("&7（達成條件後點擊此處即可領取）");
            }
        } else if (status == QuestManager.QuestStatus.CLAIMED && hasGuideTarget) {
            lore.add("&b▸ 點擊查看：&7重新開啟該科技的指南書頁面");
        }

        ItemStack icon = new ItemStack(displayMat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(quest.name()));
            List<Component> colored = new ArrayList<>(lore.size());
            for (String line : lore) {
                colored.add(colorizeItemText(line));
            }
            meta.lore(colored);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            if (status == QuestManager.QuestStatus.READY_TO_CLAIM) {
                meta.setEnchantmentGlintOverride(true);
            }
            icon.setItemMeta(meta);
        }

        getInventory().setItem(slot, icon);
        slotActions.put(slot, "quest:" + quest.id());
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getSlot());
        if (action == null) {
            return;
        }

        Player player = (Player) event.getWhoClicked();
        QuestManager qm = plugin.getQuestManager();

        if (action.startsWith("tab:")) {
            String catId = action.substring("tab:".length());
            playClickSound(player);
            new QuestMenu(plugin, player, catId).open();
            return;
        }

        if (action.startsWith("quest:")) {
            String questId = action.substring("quest:".length());
            if (qm == null) {
                return;
            }

            // 可領獎狀態下：右鍵跳轉指南書，左鍵領取獎勵
            if (event.isRightClick() && qm.openQuestGuidePage(player, questId)) {
                return;
            }

            if (qm.claimQuest(player, questId)) {
                new QuestMenu(plugin, player, selectedCategoryId).open();
                return;
            }

            // 尚未達標或已領取時，若有對應黏液科技頁面則直接跳轉
            if (qm.openQuestGuidePage(player, questId)) {
                return;
            }

            playErrorSound(player);
            sendConfigMessage(
                    plugin,
                    player,
                    "messages.quest-not-ready",
                    "&e尚未滿足此任務的完成條件，或你已經領取過該獎勵。"
            );
            return;
        }

        switch (action) {
            case "back-main" -> {
                playClickSound(player);
                new MainMenu(plugin, player).open();
            }
            case "close" -> {
                playClickSound(player);
                player.closeInventory();
            }
            default -> {
            }
        }
    }
}