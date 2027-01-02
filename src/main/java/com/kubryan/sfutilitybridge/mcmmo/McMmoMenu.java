package com.kubryan.sfutilitybridge.mcmmo;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.MainMenu;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * mcMMO 技能總覽與快捷操作介面（Java 36 格 GUI）。
 */
public final class McMmoMenu extends BaseMenu {

    private final Map<Integer, String> actions = new HashMap<>();

    public McMmoMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "mcmmo-skills", "&8&lSFU 終端 &7| &6&lmcMMO 技能總覽", 36);
    }

    @Override
    protected void setupItems() {
        actions.clear();
        McMmoBridgeManager mgr = plugin.getMcMmoBridgeManager();
        if (mgr == null || !mgr.isAvailable()) {
            setBtn(13, "back", Material.BARRIER, "&c未偵測到 mcMMO", List.of("&e▸ 點擊返回主選單"));
            return;
        }

        int power = mgr.getPowerLevel(viewer);
        setBtn(4, "noop", Material.NETHER_STAR,
                "&6&l總戰力 (Power Level)：&e" + (power >= 0 ? power : "載入中"),
                List.of(
                        "&7所有主要技能等級總和",
                        "&8已自動啟用領地保護與砍樹／挖礦防衝突"
                ));

        // 13 個主要技能一覽
        record SkillDisplay(String key, String label, Material icon, int slot) {}
        List<SkillDisplay> list = List.of(
                new SkillDisplay("MINING", "採礦", Material.DIAMOND_PICKAXE, 10),
                new SkillDisplay("WOODCUTTING", "伐木", Material.DIAMOND_AXE, 11),
                new SkillDisplay("HERBALISM", "草藥學", Material.WHEAT, 12),
                new SkillDisplay("EXCAVATION", "挖掘", Material.DIAMOND_SHOVEL, 13),
                new SkillDisplay("FISHING", "釣魚", Material.FISHING_ROD, 14),
                new SkillDisplay("SWORDS", "劍術", Material.DIAMOND_SWORD, 15),
                new SkillDisplay("AXES", "斧術", Material.IRON_AXE, 16),
                new SkillDisplay("ARCHERY", "箭術", Material.BOW, 19),
                new SkillDisplay("UNARMED", "格鬥", Material.LEATHER_BOOTS, 20),
                new SkillDisplay("ACROBATICS", "特技", Material.FEATHER, 21),
                new SkillDisplay("TAMING", "馴獸", Material.BONE, 22),
                new SkillDisplay("REPAIR", "修理", Material.ANVIL, 23),
                new SkillDisplay("ALCHEMY", "煉金", Material.BREWING_STAND, 24)
        );

        for (SkillDisplay s : list) {
            int lv = mgr.getSkillLevel(viewer, s.key());
            setBtn(s.slot(), "cmd:" + s.key().toLowerCase(), s.icon(),
                    "&e" + s.label() + " &7Lv.&f" + lv,
                    List.of("&7點擊在聊天室查看詳細經驗與技能說明"));
        }

        // 底部功能列
        setBtn(27, "back", Material.ARROW, "&7« 返回橋接終端", List.of());
        setBtn(29, "cmd:mcstats", Material.BOOK, "&b&l完整技能數據 (/mcstats)",
                List.of("&7在聊天室輸出全部技能等級與經驗條"));
        setBtn(31, "cmd:mctop", Material.GOLD_INGOT, "&6&l全服戰力排行 (/mctop)",
                List.of("&7查看伺服器 mcMMO 總戰力排行榜"));
        setBtn(33, "cmd:mcrank", Material.EMERALD, "&a&l個人排名查詢 (/mcrank)",
                List.of("&7查看自己各項技能的全服名次"));
    }

    private void setBtn(int slot, String action, Material mat, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (!loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>();
                for (String l : loreLines) lore.add(colorizeItemText(l));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
        }
        inventory.setItem(slot, item);
        actions.put(slot, action);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = actions.get(event.getRawSlot());
        if (action == null || action.equals("noop")) {
            return;
        }
        playClickSound(viewer);
        if (action.equals("back")) {
            new MainMenu(plugin, viewer).open();
            return;
        }
        if (action.startsWith("cmd:")) {
            String cmd = action.substring(4);
            viewer.closeInventory();
            viewer.performCommand(cmd);
        }
    }
}
