package com.kubryan.sfutilitybridge.bedrock;

import com.kubryan.sfutilitybridge.accessory.AccessoryManager;
import com.kubryan.sfutilitybridge.accessory.AccessoryPage;
import com.kubryan.sfutilitybridge.accessory.AccessoryProfile;
import com.kubryan.sfutilitybridge.accessory.AccessorySlotType;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 基岩版（Geyser / Floodgate）飾品欄三獨立子頁原生表單（先選分類再進入對應單頁，維持手機極簡操作）。
 */
final class BedrockAccessoryForms {

    private final BedrockFormSupport support;

    BedrockAccessoryForms(BedrockFormSupport support) {
        this.support = support;
    }

    boolean openHubForm(Player player) {
        AccessoryManager mgr = support.getPlugin().getAccessoryManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        if (mgr.getEffectEngine().isBlockedFromAccessoryUi(player, true)) {
            return true;
        }
        List<String> buttons = List.of(
                "① 藥水護符頁（護符 ×2）",
                "② 戰鬥飾品頁（項鍊 ×1、戒指 ×2）",
                "③ 探索與機能頁（寶物 ×2、手鐲 ×1）",
                "♻ 分解手持重複探索寶物"
        );
        return support.sendSimpleForm(
                player,
                "💍 SFU 飾品欄",
                "請選擇要管理的飾品分頁：",
                buttons,
                idx -> {
                    if (idx == null) return;
                    switch (idx) {
                        case 0 -> openPageForm(player, AccessoryPage.CHARM);
                        case 1 -> openPageForm(player, AccessoryPage.COMBAT);
                        case 2 -> openPageForm(player, AccessoryPage.RELIC);
                        case 3 -> {
                            String err = mgr.salvageHeldDuplicateRelic(player);
                            player.sendMessage(BaseMenu.colorizeItemText(
                                    err != null ? "&c[飾品] " + err
                                            : "&a[飾品] 已分解重複探索寶物，獲得詞綴寶石粉 ×" + mgr.getConfig().getSalvageRelicDustYield() + "！"
                            ));
                        }
                    }
                },
                null
        );
    }

    boolean openPageForm(Player player, AccessoryPage page) {
        AccessoryManager mgr = support.getPlugin().getAccessoryManager();
        if (mgr == null || !support.isAvailableFor(player)) {
            return false;
        }
        if (mgr.getEffectEngine().isBlockedFromAccessoryUi(player, true)) {
            return true;
        }
        AccessoryProfile profile = mgr.getRepository().getOrLoad(player.getUniqueId());
        List<String> buttons = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        for (int i = 0; i < page.slotCount(); i++) {
            int slotIdx = i;
            AccessorySlotType slotType = page.slotTypeAt(i);
            ItemStack eq = profile.getItem(page, i);
            boolean on = profile.isSlotEnabled(page, i);
            if (eq == null || eq.getType().isAir()) {
                buttons.add("槽 #" + (i + 1) + " [" + slotType.getLabel() + "]：空");
                actions.add(() -> openEquipPickerForm(player, mgr, page));
            } else {
                String itemName = resolveItemLabel(eq);
                String state = on ? "✔啟用" : "⏸暫停";
                buttons.add("槽 #" + (i + 1) + " " + itemName + " [" + state + "]");
                actions.add(() -> {
                    boolean next = mgr.toggleSlot(player, page, slotIdx);
                    player.sendMessage(BaseMenu.colorizeItemText(next ? "&a[飾品] 已啟用：" + itemName : "&7[飾品] 已暫停：" + itemName));
                    openPageForm(player, page);
                });
                buttons.add("槽 #" + (i + 1) + " 取回「" + itemName + "」");
                actions.add(() -> {
                    String err = mgr.unequipToInventory(player, page, slotIdx);
                    if (err != null) player.sendMessage(BaseMenu.colorizeItemText("&c[飾品] " + err));
                    openPageForm(player, page);
                });
            }
        }
        buttons.add("＋ 從背包裝備飾品到此頁");
        actions.add(() -> openEquipPickerForm(player, mgr, page));
        buttons.add("← 返回分類選單");
        actions.add(() -> openHubForm(player));

        return support.sendSimpleForm(
                player,
                page.getDisplayName(),
                "點選下方選項進行穿脫或暫停／啟用：",
                buttons,
                idx -> {
                    if (idx != null && idx >= 0 && idx < actions.size()) {
                        actions.get(idx).run();
                    }
                },
                null
        );
    }

    private void openEquipPickerForm(Player player, AccessoryManager mgr, AccessoryPage page) {
        List<Integer> candidates = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s != null && !s.getType().isAir() && mgr.getEffectEngine().detectAccessoryPage(s) == page) {
                candidates.add(i);
                labels.add("背包格 " + (i + 1) + "：" + resolveItemLabel(s));
            }
        }
        if (candidates.isEmpty()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e[飾品] 背包內沒有可裝入「" + page.getDisplayName() + "」的飾品。"));
            return;
        }
        support.sendSimpleForm(
                player,
                "選擇要裝入的飾品",
                "請選擇背包中的對應飾品：",
                labels,
                idx -> {
                    if (idx != null && idx >= 0 && idx < candidates.size()) {
                        String err = mgr.equipFromInventory(player, page, candidates.get(idx));
                        if (err != null) {
                            player.sendMessage(BaseMenu.colorizeItemText("&c[飾品] " + err));
                        } else {
                            player.sendMessage(BaseMenu.colorizeItemText("&a[飾品] 已裝入飾品欄！"));
                            openPageForm(player, page);
                        }
                    }
                },
                null
        );
    }

    private static String resolveItemLabel(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "未知物品";
        }
        var meta = item.getItemMeta();
        if (meta != null && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName()).trim();
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        return item.getType().name().toLowerCase().replace('_', ' ');
    }
}
