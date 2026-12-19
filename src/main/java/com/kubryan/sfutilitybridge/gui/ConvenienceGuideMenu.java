package com.kubryan.sfutilitybridge.gui;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/**
 * 世界便利功能與互動技巧總覽選單（45 格唯讀介面）：
 * 集中展示世界互動類便利功能與近期五大核心新系統，讓玩家在終端內一眼看懂所有玩法。
 */
public final class ConvenienceGuideMenu extends BaseMenu {

    public ConvenienceGuideMenu(SFUtilityBridge plugin, Player viewer) {
        super(plugin, viewer, "gui.convenience-guide-menu", "&b&l世界便利功能與操作指南", 45);
    }

    @Override
    protected void setupItems() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(Component.text(" "));
            pane.setItemMeta(pm);
        }
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, pane);
        }

        boolean namingOn = plugin.getSpecialNamingManager() != null && plugin.getSpecialNamingManager().isFeatureEnabled();
        boolean copperOn = plugin.getCopperOxidationManager() != null && plugin.getCopperOxidationManager().isFeatureEnabled();
        boolean hiveOn = plugin.getBeehiveInfoManager() != null && plugin.getBeehiveInfoManager().isFeatureEnabled();
        boolean roofOn = plugin.getNetherRoofPassManager() != null && plugin.getNetherRoofPassManager().isFeatureEnabled();
        boolean villagerOn = plugin.getVillagerInventoryManager() != null && plugin.getVillagerInventoryManager().isFeatureEnabled();
        boolean leashOn = plugin.getLeashEnhancementManager() != null && plugin.getLeashEnhancementManager().isFeatureEnabled();
        boolean agroOn = plugin.getAgroMachineService() != null && plugin.getAgroMachineService().isFeatureEnabled();
        boolean enchantOn = plugin.getSpecialEnchantManager() != null && plugin.getSpecialEnchantManager().isFeatureEnabled();
        boolean affixOn = plugin.getAffixManager() != null && plugin.getAffixManager().getConfig().isEnabled();
        boolean eliteOn = plugin.getEliteManager() != null && plugin.getEliteManager().getConfig().isEnabled();
        boolean fishingOn = plugin.getFishingManager() != null && plugin.getFishingManager().isFeatureEnabled();
        boolean accOn = plugin.getAccessoryManager() != null && plugin.getAccessoryManager().isFeatureEnabled();
        boolean alchemyOn = plugin.getSoulFireAlchemyManager() != null && plugin.getSoulFireAlchemyManager().isFeatureEnabled();

        // 第 2 排左到右展示 8 大便利功能（槽位 10..16 + 4）
        placeCard(10, Material.NAME_TAG,
                "&e&l生物特化命名 " + statusBadge(namingOn),
                List.of(
                        "&7用命名牌包含以下標籤即可賦予生物特殊狀態：",
                        "&f▪ nd &7無敵（限領地） &8| &fned &7不死（限領地）",
                        "&f▪ natk &7不攻擊（限領地） &8| &fnmove &7不動（保留重力水流）",
                        "&f▪ nbr &7隱藏凋零血條 &8| &fsilent &7完全靜音",
                        "&8範例：小黑 nd、展示怪 [nd][silent][nmove]"
                ));

        placeCard(11, Material.WEATHERED_COPPER,
                "&6&l銅塊氧還（原版斧頭） " + statusBadge(copperOn),
                List.of(
                        "&7手持&f原版任一斧頭&7對未上蠟銅系列方塊：",
                        "&f▪ 蹲下 + 左鍵 &7→ 一階一階&3氧化",
                        "&f▪ 蹲下 + 右鍵 &7→ 一階一階&e還原",
                        "&8已上蠟的銅方塊受保護無法操作，雙格銅門自動同步"
                ));

        placeCard(12, Material.BEEHIVE,
                "&e&l蜂箱內部資訊 " + statusBadge(hiveOn),
                List.of(
                        "&7空手（或非方塊）對蜂箱／蜂窩 &f蹲下 + 右鍵&7：",
                        "&f▪ &7查看箱內蜜蜂數、蜂蜜等級（0~5）、營火安撫與出口暢通",
                        "&f▪ &7絲綢之觸挖下蜂箱時，物品 Lore 自動標註蜜蜂數與蜂蜜等級"
                ));

        placeCard(13, Material.BEDROCK,
                "&c&l地獄上層基岩穿透 " + statusBadge(roofOn),
                List.of(
                        "&7僅限地獄上層基岩（Y = 123 ~ 127）：",
                        "&f▪ 蹲下 + 右鍵 &7→ 安全穿透至&b基岩上方（Y = 128）",
                        "&f▪ 蹲下 + 左鍵 &7→ 自動搜尋安全落腳點穿透回&6基岩下方",
                        "&8自動避開岩漿與窒息，相容栓繩隨玩家傳送"
                ));

        placeCard(14, Material.EMERALD,
                "&a&l村民背包檢視與編輯 " + statusBadge(villagerOn),
                List.of(
                        "&7對村民按 &fShift + 右鍵 &7（非手持栓繩）：",
                        "&f▪ &7開啟村民原生 8 格內部背包檢視或整理種子／麵包",
                        "&8整合領地容器權限，排除 NPC，單人鎖定防複製"
                ));

        placeCard(15, Material.LEAD,
                "&d&l栓繩優化 " + statusBadge(leashOn),
                List.of(
                        "&f▪ &7可直接用栓繩牽引&a村民&7與更多友善生物",
                        "&f▪ &7傳送（Home／Warp／基岩穿透等）時拴著的生物會自動跟隨",
                        "&f▪ &7高速移動拉遠時自動拉近防斷繩保護"
                ));

        placeCard(16, Material.HAY_BLOCK,
                "&a&l自動化農牧系統 " + statusBadge(agroOn),
                List.of(
                        "&7於黏液科技指南「&a自動化農牧系統&7」分類合成：",
                        "&f▪ 農場管理器 &7（圍欄繁殖＋超量擊殺＋經驗儲槽）",
                        "&f▪ 農田管理器 &7＋ &b溫室灑水器 &7（9×9 疊放自動收割催熟）",
                        "&f▪ 牧場採集機 &7（共用圍欄剪毛／擠奶／採蜜／收蛋）",
                        "&f▪ 林業管理器 &7（40 格大樹全砍補種） &8| &3自動漁網"
                ));

        placeCard(4, Material.ENCHANTED_BOOK,
                "&d&lSFU 特殊附魔圖鑑 " + statusBadge(enchantOn),
                List.of(
                        "&7於黏液科技指南「&d裝備與強化&7」魔法工作台合成卷軸：",
                        "&f▪ 初階／高階附魔卷軸 &7右鍵抽取 &e" + com.kubryan.sfutilitybridge.enchant.SpecialEnchantment.values().length + " 種&7原創特殊附魔書",
                        "&f▪ &7支援鐵砧敲裝、同階合書升等，砂輪洗魔保留紅字詛咒",
                        "&f▪ &7另支援 /rct 查詢鐵砧懲罰與「SFU 祛魔機」安全提取",
                        "",
                        "&e▸ 點擊開啟完整「特殊附魔圖鑑」（可篩選與查互斥）"
                ));
        slotActions.put(4, "enchant-codex");

        // 第 3 排（槽位 20, 21, 22, 23, 24）：近期 5 大核心系統
        placeCard(20, Material.SMITHING_TABLE,
                "&5&l裝備詞綴與寶石粉 " + statusBadge(affixOn),
                List.of(
                        "&7於黏液指南合成「詞綴重鑄台」與「寶石鑲嵌台」",
                        "&f▪ 重鑄台 &7：3 選 1 決定性預覽，保留既有寶石",
                        "&f▪ 寶石粉取得 &7：將詞綴寶石丟地用&e鐵砧砸碎",
                        "&8  或至 /acc 分解重複的探索寶物獲得寶石粉"
                ));

        placeCard(21, Material.NETHERITE_SWORD,
                "&c&l菁英怪詞條圖鑑 " + statusBadge(eliteOn),
                List.of(
                        "&7自然生成怪物有機率強化為 &e★1～★4 菁英怪&7（共 &f" + com.kubryan.sfutilitybridge.elite.EliteAffix.values().length + " 種&7詞條）",
                        "&f▪ 世界階級 &7：個人 5 階自由切換（/sfbridge tier）",
                        "&f▪ 獎勵 &7：詞綴裝備、寶石、探索寶物與特殊附魔書",
                        "&8領地內不會生成菁英怪；僕從／分裂體無掉落無經驗",
                        "",
                        "&e▸ 點擊開啟完整「菁英怪詞條圖鑑」（含反制技巧）"
                ));
        slotActions.put(21, "elite-codex");

        placeCard(22, Material.FISHING_ROD,
                "&3&l生態釣魚與圖鑑 " + statusBadge(fishingOn),
                List.of(
                        "&7手持釣竿至不同生態域、日夜、雨天與深水垂釣",
                        "&f▪ 36 種生態魚 &7（5 階釣竿升階＋12 種功能模組）",
                        "&f▪ 釣魚工作台 &7：右鍵升階（保留附魔與模組）與裝卸模組",
                        "&8提示：自動漁網僅產原版魚獲，收集魚需手動垂釣"
                ));

        placeCard(23, Material.TOTEM_OF_UNDYING,
                "&d&l飾品欄與藥水護符 " + statusBadge(accOn),
                List.of(
                        "&7指令 &e/acc &7開啟三大獨立子頁（護符／戰鬥／探索）",
                        "&f▪ 藥水護符充能 &7：原版工作台放「SF 護符 + 正面藥水」",
                        "&f▪ 機能手鐲 &7：經驗共鳴（分流 25%）與補給強化（冷卻 -25%）",
                        "&8戰鬥中自動鎖定飾品頁，探索寶物可分解換寶石粉"
                ));

        placeCard(24, Material.SOUL_CAMPFIRE,
                "&b&l靈魂火焰世界內轉化 " + statusBadge(alchemyOn),
                List.of(
                        "&7將純原版物品丟入藍色&b靈魂火焰&7分批轉化（每次 8 顆）：",
                        "&f▪ 沙子／紅沙 → 靈魂沙 &8| &f泥土 → 靈魂土",
                        "&f▪ 火把／燈籠／營火 → 對應靈魂版",
                        "&8每批 15% 機率熄火；投擲器丟入可於領地內自動化"
                ));

        // 返回主選單
        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta bm = back.getItemMeta();
        if (bm != null) {
            bm.displayName(colorizeItemText("&e◀ 返回實用橋接終端"));
            back.setItemMeta(bm);
        }
        inventory.setItem(40, back);
        slotActions.put(40, "back");
    }

    private void placeCard(int slot, Material mat, String name, List<String> loreLines) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(colorizeItemText(line));
            }
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
        slotActions.put(slot, "noop");
    }

    private static String statusBadge(boolean on) {
        return on ? "&7[&a已啟用&7]" : "&7[&c已停用&7]";
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        String action = slotActions.get(event.getRawSlot());
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer, MainMenu.Category.SURVIVAL).open();
        } else if ("enchant-codex".equals(action)) {
            playClickSound(viewer);
            new com.kubryan.sfutilitybridge.enchant.SpecialEnchantCodexMenu(plugin, viewer).open();
        } else if ("elite-codex".equals(action)) {
            playClickSound(viewer);
            new com.kubryan.sfutilitybridge.elite.EliteAffixCodexMenu(plugin, viewer).open();
        }
    }
}
