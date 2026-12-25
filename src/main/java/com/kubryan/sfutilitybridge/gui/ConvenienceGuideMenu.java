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
 * 集中展示世界互動類便利功能與近期核心新系統，讓玩家在終端內一眼看懂所有玩法。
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
        boolean fishingOn = plugin.getFishingManager() != null && plugin.getFishingManager().isFeatureEnabled();
        boolean alchemyOn = plugin.getSoulFireAlchemyManager() != null && plugin.getSoulFireAlchemyManager().isFeatureEnabled();
        boolean dyeOn = plugin.getWoolDyeInPlaceManager() != null && plugin.getWoolDyeInPlaceManager().isEnabled();
        boolean compassOn = plugin.getBiomeCompassManager() != null && plugin.getBiomeCompassManager().isEnabled();
        boolean gourmetOn = plugin.getGourmetCodexManager() != null && plugin.getGourmetCodexManager().isEnabled();
        boolean boxOn = plugin.getCardboardBoxModule() != null && plugin.getCardboardBoxModule().isEnabled();
        boolean afkOn = plugin.getAfkProtectionManager() != null && plugin.getAfkProtectionManager().isEnabled();
        boolean squadOn = plugin.getSquadModule() != null && plugin.getSquadModule().getConfig().isEnabled();
        boolean cleanupOn = plugin.getItemCleanupManager() != null && plugin.getItemCleanupManager().isEnabled();
        boolean musicOn = plugin.getMusicModule() != null && plugin.getMusicModule().isEnabled();
        boolean ponderOn = plugin.getMultiblockHologramManager() != null;
        boolean encaseOn = plugin.getGlassDisplayManager() != null && plugin.getGlassDisplayManager().isEnabled();

        // 第 2 排（10..16）：世界互動便利功能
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

        // 第 3 排（19..25）：生態、收集與新 QoL 道具系統
        placeCard(19, Material.FISHING_ROD,
                "&3&l生態釣魚與圖鑑 " + statusBadge(fishingOn),
                List.of(
                        "&7手持釣竿至不同生態域、日夜、雨天與深水垂釣",
                        "&f▪ 36 種生態魚 &7（5 階釣竿升階＋12 種功能模組）",
                        "&f▪ 釣魚工作台 &7：右鍵升階（保留附魔與模組）與裝卸模組",
                        "&8提示：自動漁網僅產原版魚獲，收集魚需手動垂釣"
                ));

        placeCard(20, Material.SOUL_CAMPFIRE,
                "&b&l靈魂火焰世界內轉化 " + statusBadge(alchemyOn),
                List.of(
                        "&7將純原版物品丟入藍色&b靈魂火焰&7分批轉化（每次 8 顆）：",
                        "&f▪ 沙子／紅沙 → 靈魂沙 &8| &f泥土 → 靈魂土",
                        "&f▪ 火把／燈籠／營火 → 對應靈魂版",
                        "&8每批 15% 機率熄火；投擲器丟入可於領地內自動化"
                ));

        placeCard(21, Material.RED_WOOL,
                "&d&l放置方塊直接染色 " + statusBadge(dyeOn),
                List.of(
                        "&7手持 16 色染料&f直接右鍵&7已放置方塊（免蹲下、單格）：",
                        "&f▪ 羊毛三形態 &7（完整／半磚／樓梯） &8| &f地毯",
                        "&f▪ 玻璃／玻璃片 &7（含未染色直染，保留連線）",
                        "&f▪ 蠟燭 &7（含原色直染，保留根數／點燃／含水）",
                        "&8整合領地建築權限，附輕聲與輕量粉塵粒子；同色不扣"
                ));

        placeCard(22, Material.COMPASS,
                "&b&l生態域指南針 " + statusBadge(compassOn),
                List.of(
                        "&7於黏液科技指南「&e建築工具&7」分類合成後右鍵開啟：",
                        "&f▪ &7搜尋主世界／地獄／終界之&a生態域&7與&e精選原版遺蹟",
                        "&f▪ &7整合 ActionBar 羅盤暫存追蹤（不佔用個人上限）",
                        "&8鎖定後可一鍵轉存永久路徑點或分享給小隊"
                ));

        placeCard(23, Material.COOKED_SALMON,
                "&6&l美食料理圖鑑 " + statusBadge(gourmetOn),
                List.of(
                        "&7指令：&f/sfbridge gourmet &7（或從生存分頁進入）",
                        "&f▪ &7動態收錄 ExoticGarden／Gastronomicon／BreweryMenu",
                        "&f▪ &7生態魚料理與 Slimefun 食物（&c不含原版食物&7）",
                        "&8收集達 10%～100% 解鎖純外觀稱號（無數值加成）"
                ));

        placeCard(24, Material.PAPER,
                "&e&l領地搬家「方塊打包箱」 " + statusBadge(boxOn),
                List.of(
                        "&7於黏液科技指南「&b物流與傳送&7」分類合成（單次消耗）：",
                        "&f▪ &7右鍵領地內白名單容器 → 打包成&6地上紙箱方塊",
                        "&f▪ &7挖下紙箱 → 掉出打包物品，放到領地新位置自動還原",
                        "&8嚴禁界伏盒／背包套娃與 Slimefun 方塊；防爆炸活塞燃燒"
                ));

        placeCard(25, Material.CLOCK,
                "&7&l智慧 AFK 掛機保護 " + statusBadge(afkOn),
                List.of(
                        "&7指令：&f/sfbridge afk &7（連動 EssentialsX AFK）",
                        "&f▪ &7自動加上 &7[AFK] &7標記（避開重複）並取消怪物仇恨",
                        "&f▪ &7防實體／活塞推擠、免疫岩漿／火焰／窒息",
                        "&f▪ &7隊友 TPA／密語自動提示「目前掛機中」",
                        "&8戰鬥後需滿 15 秒才啟動保護，防止戰鬥中避戰"
                ));

        // 第 4 排置中（29..33，對稱 5 格）：音樂／教學／展示／社群／伺服器清理
        placeCard(29, Material.JUKEBOX,
                "&d&l音樂播放器＆領地 BGM " + statusBadge(musicOn),
                List.of(
                        "&7指令：&f/music (/bgm) &8| &7探索分頁亦可開啟",
                        "&f▪ &7支援原版唱片、NBS 樂譜與材質包 .ogg（智慧降級）",
                        "&f▪ &7領地詳細管理內可設定專屬&d領地背景音樂",
                        "&8預設靜默無提示，可於播放器內調整音量／靜音"
                ));

        placeCard(30, Material.SPECTRAL_ARROW,
                "&b&lPonder 多方塊教學 " + statusBadge(ponderOn),
                List.of(
                        "&7指令：&f/ponder (/mbguide)",
                        "&f▪ &7內建 10 座 Slimefun 核心多方塊＋所有 SFU 自訂多方塊",
                        "&f▪ &7免板手直接在面前投影逐格動畫（上限 125 格）",
                        "&8單擊控制播放／暫停、上一步／下一步、旋轉與整層模式"
                ));

        placeCard(31, Material.GLASS,
                "&b&l展示玻璃封裝 " + statusBadge(encaseOn),
                List.of(
                        "&7替代舊版活塞卡龍蛋，重開機不消失、防爆炸活塞：",
                        "&f▪ &7手持龍蛋對完整玻璃 &f蹲下 + 右鍵 &7直接封裝",
                        "&f▪ &7指令 &f/encase &7封裝任意手持物品（手機免蹲下）",
                        "&8敲破玻璃或輸入 /encase remove 無損取回；相容玻璃染色"
                ));

        placeCard(32, Material.SHIELD,
                "&b&l統一小隊／共居群組 " + statusBadge(squadOn),
                List.of(
                        "&7指令：&f/squad (/sq) &7・隊頻：&f/sqc <訊息>",
                        "&f▪ &7整合領地 TRUST／COOP 權限、共用路標與傳送門",
                        "&f▪ &7可從主選單「帳號」分頁快速管理"
                ));

        placeCard(33, Material.HOPPER,
                "&a&l內建地面掉落物清理 " + statusBadge(cleanupOn),
                List.of(
                        "&7指令：&f/sfbridge cleanup info",
                        "&f▪ &7定時清理掉落物、卡牆箭矢（排除三叉戟）與經驗球",
                        "&f▪ &7自動保護靈魂綁定、背包、界伏盒與玩家死亡掉落物",
                        "&8僅於最後 10 秒以 ActionBar 倒數，完成後聊天欄回報 1 行"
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
        }
    }
}
