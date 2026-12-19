package com.kubryan.sfutilitybridge.accessory;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 飾品欄三頁導覽總入口（不將三類飾品混塞同一頁）＋重複探索寶物分解為詞綴寶石粉出口。
 */
public final class AccessoryHubMenu extends BaseMenu {

    private static final int CHARM_SLOT = 11;
    private static final int COMBAT_SLOT = 13;
    private static final int RELIC_SLOT = 15;
    private static final int SALVAGE_SLOT = 22;

    private final AccessoryManager manager;

    public AccessoryHubMenu(SFUtilityBridge plugin, Player viewer, AccessoryManager manager) {
        super(plugin, viewer, "gui.accessory-hub", "&d&l💍 飾品欄（請選擇子分頁）", 27);
        this.manager = manager;
    }

    @Override
    protected void setupItems() {
        ItemStack bg = makeItem(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, bg);
        }

        inventory.setItem(CHARM_SLOT, makeItem(
                Material.POTION,
                "&d&l① 藥水護符頁 &8(護符 ×2)",
                List.of(
                        "&7放置已充能的 Slimefun 藥水護符（最高 II 級）",
                        "&7支援單件啟用／暫停開關與低電量提醒",
                        "&8▸ 充能：原版工作台放「SF 護符 + 正面藥水」",
                        "",
                        "&e▸ 點擊進入藥水護符頁"
                )
        ));

        inventory.setItem(COMBAT_SLOT, makeItem(
                Material.NETHER_STAR,
                "&c&l② 戰鬥飾品頁 &8(項鍊 ×1、戒指 ×2)",
                List.of(
                        "&7放置可重鑄詞綴的秘銀戒指與曜石項鍊",
                        "&7內建全身詞綴 caps 當前占用／上限總覽",
                        "",
                        "&e▸ 點擊進入戰鬥飾品頁"
                )
        ));

        inventory.setItem(RELIC_SLOT, makeItem(
                Material.SPYGLASS,
                "&b&l③ 探索與機能頁 &8(寶物 ×2、手鐲 ×1)",
                List.of(
                        "&7放置不可合成探索寶物與生存機能手鐲",
                        "&7支援單件啟用／暫停開關（夜視／羽落／抗火等）",
                        "",
                        "&e▸ 點擊進入探索與機能頁"
                )
        ));

        if (manager.getConfig().isSalvageDuplicateRelics()) {
            inventory.setItem(SALVAGE_SLOT, makeItem(
                    Material.GRINDSTONE,
                    "&e&l♻ 分解手持重複探索寶物",
                    List.of(
                            "&7將主手手持的多餘探索寶物分解回收",
                            "&7固定獲得：&d詞綴寶石粉 ×" + manager.getConfig().getSalvageRelicDustYield(),
                            "&e▸ 手持探索寶物點擊立即分解"
                    )
            ));
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int raw = event.getRawSlot();
        if (raw == CHARM_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            manager.openPage(viewer, AccessoryPage.CHARM);
        } else if (raw == COMBAT_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            manager.openPage(viewer, AccessoryPage.COMBAT);
        } else if (raw == RELIC_SLOT) {
            viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
            manager.openPage(viewer, AccessoryPage.RELIC);
        } else if (raw == SALVAGE_SLOT && manager.getConfig().isSalvageDuplicateRelics()) {
            String err = manager.salvageHeldDuplicateRelic(viewer);
            if (err != null) {
                viewer.sendMessage(colorizeItemText("&c[飾品] " + err));
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            } else {
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_AMETHYST_CLUSTER_BREAK, 0.9f, 1.2f);
                viewer.sendMessage(colorizeItemText(
                        "&a[飾品] 已分解重複探索寶物，獲得詞綴寶石粉 ×" + manager.getConfig().getSalvageRelicDustYield() + "！"
                ));
            }
        }
    }

    private static ItemStack makeItem(Material mat, String name, List<String> loreLines) {
        ItemStack s = new ItemStack(mat, 1);
        var meta = s.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> comps = new ArrayList<>(loreLines.size());
                for (String line : loreLines) comps.add(colorizeItemText(line));
                meta.lore(comps);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            s.setItemMeta(meta);
        }
        return s;
    }
}
