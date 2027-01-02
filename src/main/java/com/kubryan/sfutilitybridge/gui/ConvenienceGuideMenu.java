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
 * 世界便利功能與操作指南（54 格雙色鑲框 5 分類頁籤手冊）：
 * 完整收錄本服全部 29 項特色便利系統（含最新雙扇木門、工具防誤改、隨身界伏盒、畫作切換、裝飾工具、熔爐守衛、漏斗過濾／計數器與 JEI 橋接），
 * 並支援部分功能卡片一鍵直達開啟。
 */
public final class ConvenienceGuideMenu extends BaseMenu {

    public enum GuideTab {
        WORLD(
                2, Material.GRASS_BLOCK, Material.LIME_STAINED_GLASS_PANE,
                "&a&l世界互動",
                "快捷路牌、雙扇木門、工具防誤改、方塊直染、銅氧還、蜂箱與基岩穿透"
        ),
        DECOR(
                3, Material.PAINTING, Material.MAGENTA_STAINED_GLASS_PANE,
                "&d&l裝飾與展示",
                "畫作切換器、裝飾調整工具、盔甲座／展示框編輯與展示玻璃封裝"
        ),
        LOGISTICS(
                4, Material.HOPPER, Material.LIGHT_BLUE_STAINED_GLASS_PANE,
                "&b&l物流與自動化",
                "熔爐原料格守衛、漏斗過濾與黏貼板、漏斗計數器、打包箱與自動化農牧"
        ),
        ADVENTURE(
                5, Material.SHULKER_BOX, Material.YELLOW_STAINED_GLASS_PANE,
                "&e&l隨身與探索",
                "界伏盒免放置開啟、生態指南針、雙圖鑑、Ponder 教學與領地音樂"
        ),
        SYSTEM(
                6, Material.NETHER_STAR, Material.ORANGE_STAINED_GLASS_PANE,
                "&6&l系統與協作",
                "純伺服器端 JEI 協議橋接、統一小隊、智慧 AFK 保護與內建地面清理"
        );

        private final int tabSlot;
        private final Material icon;
        private final Material accentPane;
        private final String title;
        private final String description;

        GuideTab(int tabSlot, Material icon, Material accentPane, String title, String description) {
            this.tabSlot = tabSlot;
            this.icon = icon;
            this.accentPane = accentPane;
            this.title = title;
            this.description = description;
        }

        public int tabSlot() {
            return tabSlot;
        }

        public Material icon() {
            return icon;
        }

        public Material accentPane() {
            return accentPane;
        }

        public String title() {
            return title;
        }

        public String dimmedTitle() {
            return "&7" + title.replaceAll("&[0-9a-fA-Fk-oK-OrR]", "");
        }

        public String description() {
            return description;
        }

        public static GuideTab fromTabSlot(int slot) {
            for (GuideTab tab : values()) {
                if (tab.tabSlot == slot) {
                    return tab;
                }
            }
            return null;
        }
    }

    private record GuideCard(
            Material icon,
            String title,
            boolean enabled,
            List<String> lore,
            String actionKey,
            boolean glint
    ) {
    }

    private GuideTab activeTab;

    public ConvenienceGuideMenu(SFUtilityBridge plugin, Player viewer) {
        this(plugin, viewer, GuideTab.WORLD);
    }

    public ConvenienceGuideMenu(SFUtilityBridge plugin, Player viewer, GuideTab initialTab) {
        super(
                plugin,
                viewer,
                "gui.convenience-guide-menu",
                GuiTitleFormatter.format("&b&l便利指南 &7· " + (initialTab != null ? initialTab : GuideTab.WORLD).title()),
                54
        );
        this.activeTab = (initialTab != null) ? initialTab : GuideTab.WORLD;
    }

    @Override
    protected void setupItems() {
        drawTwoToneFrame();
        renderTopTabs();

        List<GuideCard> cards = buildCardsForTab(activeTab);
        int[] slots = computeSymmetricalSlots(cards.size());
        for (int i = 0; i < cards.size() && i < slots.length; i++) {
            placeGuideCard(slots[i], cards.get(i));
        }

        renderBottomBar();
    }

    private void drawTwoToneFrame() {
        GuiTheme theme = GuiTheme.readFor(plugin, viewer);
        ItemStack bezel = theme.createBezelPane();
        ItemStack topDiv = theme.createTopDividerPane(activeTab.accentPane());
        ItemStack canvas = theme.createCanvasItem();

        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, bezel);
        }
        for (int i = 9; i <= 17; i++) {
            inventory.setItem(i, topDiv);
        }
        int[] rowStarts = {19, 28, 37};
        for (int start : rowStarts) {
            for (int c = 0; c < 7; c++) {
                inventory.setItem(start + c, canvas);
            }
        }
    }

    private void renderTopTabs() {
        for (GuideTab tab : GuideTab.values()) {
            boolean selected = (tab == activeTab);
            List<GuideCard> tabCards = buildCardsForTab(tab);
            long onCount = tabCards.stream().filter(GuideCard::enabled).count();

            List<String> lore = new ArrayList<>();
            lore.add("&7" + tab.description());
            lore.add("&7本分類功能：&a" + onCount + " &7/ &f" + tabCards.size() + " 項已啟用");
            lore.add("");
            lore.add(selected ? "&a✔ 目前檢視中" : "&e▸ 點擊切換分類");

            inventory.setItem(tab.tabSlot(), buildIcon(
                    tab.icon(),
                    selected ? tab.title() + " &f●" : tab.dimmedTitle(),
                    lore,
                    selected
            ));
            slotActions.put(tab.tabSlot(), "tab:" + tab.name());

            if (selected) {
                GuiTheme theme = GuiTheme.readFor(plugin, viewer);
                inventory.setItem(
                        tab.tabSlot() + 9,
                        theme.createIndicatorPane("&f▲ " + tab.title())
                );
            }
        }
    }

    private void renderBottomBar() {
        int totalAll = 0;
        int enabledAll = 0;
        for (GuideTab tab : GuideTab.values()) {
            List<GuideCard> list = buildCardsForTab(tab);
            totalAll += list.size();
            for (GuideCard c : list) {
                if (c.enabled()) {
                    enabledAll++;
                }
            }
        }

        inventory.setItem(46, buildIcon(
                Material.ENCHANTED_BOOK,
                "&b&l✦ 本服特色總覽",
                List.of(
                        "&7共收錄：&f" + totalAll + " 項特色系統",
                        "&7已啟用：&a" + enabledAll + " &7/ &f" + totalAll + " 項",
                        "",
                        "&8提示：標有「▸ 點擊」的卡片可直接開啟！"
                ),
                true
        ));

        inventory.setItem(49, buildIcon(
                Material.ARROW,
                "&e◀ 返回實用橋接終端",
                List.of("&7回到 SFUtilityBridge 主選單"),
                false
        ));
        slotActions.put(49, "back");

        inventory.setItem(53, buildIcon(
                Material.BARRIER,
                "&c&l關閉指南",
                List.of("&7點擊關閉介面"),
                false
        ));
        slotActions.put(53, "close");
    }

    private List<GuideCard> buildCardsForTab(GuideTab tab) {
        return switch (tab) {
            case WORLD -> buildWorldCards();
            case DECOR -> buildDecorCards();
            case LOGISTICS -> buildLogisticsCards();
            case ADVENTURE -> buildAdventureCards();
            case SYSTEM -> buildSystemCards();
        };
    }

    private List<GuideCard> buildWorldCards() {
        boolean signWpOn = plugin.getSignWaypointManager() != null && plugin.getSignWaypointManager().isFeatureEnabled();
        boolean doorOn = plugin.getDoubleDoorSyncManager() != null && plugin.getDoubleDoorSyncManager().isFeatureEnabled();
        boolean toolGuardOn = plugin.getToolTransformGuardManager() != null && plugin.getToolTransformGuardManager().isFeatureEnabled();
        boolean dyeOn = plugin.getWoolDyeInPlaceManager() != null && plugin.getWoolDyeInPlaceManager().isEnabled();
        boolean copperOn = plugin.getCopperOxidationManager() != null && plugin.getCopperOxidationManager().isFeatureEnabled();
        boolean hiveOn = plugin.getBeehiveInfoManager() != null && plugin.getBeehiveInfoManager().isFeatureEnabled();
        boolean roofOn = plugin.getNetherRoofPassManager() != null && plugin.getNetherRoofPassManager().isFeatureEnabled();
        boolean villagerOn = plugin.getVillagerInventoryManager() != null && plugin.getVillagerInventoryManager().isFeatureEnabled();
        boolean villagerTradeOn = plugin.getVillagerTradeCycleManager() != null && plugin.getVillagerTradeCycleManager().isFeatureEnabled();
        boolean leashOn = plugin.getLeashEnhancementManager() != null && plugin.getLeashEnhancementManager().isFeatureEnabled();
        boolean namingOn = plugin.getSpecialNamingManager() != null && plugin.getSpecialNamingManager().isFeatureEnabled();
        boolean alchemyOn = plugin.getSoulFireAlchemyManager() != null && plugin.getSoulFireAlchemyManager().isFeatureEnabled();

        return List.of(
                new GuideCard(Material.OAK_HANGING_SIGN, "&b&l快捷路牌 &7(Sign Waypoint)", signWpOn, List.of(
                        "&7在告示牌寫入 &b[/warp 地標]&7、&a[/home]&7、&2[/land 領地]&7、&e[/rtp]&7 等即自動鎖定美化：",
                        "&f▪ 一般右鍵 &7→ 直接傳送（搭配個人傳送動畫）或開啟功能介面（跨領地公開可用）",
                        "&f▪ 寫 [?] 後蹲下+左鍵或右鍵 &7→ 切換範例並開啟 Java／基岩互動精靈（防 /bt 誤拆）",
                        "&f▪ 蹲下+右鍵修改 &8| &f/signwp title/msg &7自訂彩色標題與說明（支援雙面獨立）"
                ), null, true),
                new GuideCard(Material.OAK_DOOR, "&a&l雙扇木門同步開關", doorOn, List.of(
                        "&7右鍵成對木門自動同步開關兩扇（排除鐵門／銅門／柵欄門）",
                        "&f▪ 蹲下 + 右鍵 &7→ 單獨操作其中一扇門",
                        "&8支援紅石與村民同步；可於個人總控獨立切換",
                        "",
                        "&e▸ 點擊前往個人功能總控切換"
                ), "open:prefs", true),
                new GuideCard(Material.DIAMOND_AXE, "&6&l工具防誤改方塊保護", toolGuardOn, List.of(
                        "&7防止斧頭／鏟子／鋤頭普通右鍵誤觸以下操作：",
                        "&f▪ &7原木去皮、銅方塊刮氧／去蠟、草地鏟徑、泥土耕地",
                        "&f▪ 蹲下 + 右鍵 &7→ 立即放行原版改方塊操作",
                        "",
                        "&e▸ 點擊前往個人功能總控切換"
                ), "open:prefs", true),
                new GuideCard(Material.RED_WOOL, "&d&l放置方塊直接染色", dyeOn, List.of(
                        "&7手持 16 色染料&f直接右鍵&7已放置方塊（免蹲下、單格）：",
                        "&f▪ 羊毛三形態 &7（完整／半磚／樓梯） &8| &f地毯",
                        "&f▪ 玻璃／玻璃片 &7（含未染色直染，保留連線）",
                        "&f▪ 蠟燭 &7（含原色直染，保留根數／點燃／含水）"
                ), null, false),
                new GuideCard(Material.WEATHERED_COPPER, "&6&l銅塊氧還（原版斧頭）", copperOn, List.of(
                        "&7手持&f原版任一斧頭&7對未上蠟銅系列方塊：",
                        "&f▪ 蹲下 + 左鍵 &7→ 一階一階&3氧化",
                        "&f▪ 蹲下 + 右鍵 &7→ 一階一階&e還原",
                        "&8已上蠟銅方塊受保護無法操作，雙格銅門自動同步"
                ), null, false),
                new GuideCard(Material.BEEHIVE, "&e&l蜂箱內部資訊", hiveOn, List.of(
                        "&7空手（或非方塊）對蜂箱／蜂窩 &f蹲下 + 右鍵&7：",
                        "&f▪ &7查看箱內蜜蜂數、蜂蜜等級（0~5）、營火安撫與出口暢通",
                        "&f▪ &7絲綢挖下蜂箱時，Lore 自動標註蜜蜂與蜂蜜資訊"
                ), null, false),
                new GuideCard(Material.BEDROCK, "&c&l地獄上層基岩穿透", roofOn, List.of(
                        "&7僅限地獄上層基岩（Y = 123 ~ 127）：",
                        "&f▪ 蹲下 + 右鍵 &7→ 安全穿透至&b基岩上方（Y = 128）",
                        "&f▪ 蹲下 + 左鍵 &7→ 自動搜尋安全點穿透回&6基岩下方",
                        "&8自動避開岩漿與窒息，相容栓繩生物跟隨"
                ), null, false),
                new GuideCard(Material.EMERALD, "&a&l村民背包檢視與編輯", villagerOn, List.of(
                        "&7對村民按 &fShift + 右鍵 &7（非手持栓繩）：",
                        "&f▪ &7開啟村民原生 8 格內部背包檢視或整理種子／麵包",
                        "&f▪ &7點擊第 9 格綠寶石可一鍵刷新未鎖定村民交易（基岩友好）",
                        "&8整合領地容器權限，排除 NPC，單人鎖定防複製"
                ), null, false),
                new GuideCard(Material.LECTERN, "&a&l村民交易無縫刷新 &7(/vt)", villagerTradeOn, List.of(
                        "&7免拆講台直接重抽未鎖定村民交易（原生相容 Trade Cycling 模組）：",
                        "&f▪ Java 版 &7→ 交易視窗內按 &aF 鍵 &7即時刷新，或用 Trade Cycling 模組&a按鈕／C 鍵",
                        "&f▪ 基岩版／跨端 &7→ 蹲下右鍵開背包點第 9 格&a綠寶石&7，或看準輸入 &a/vt",
                        "&f▪ 防刷過頭保護 &7→ 命中珍稀附魔或 &d/vt target &7個人關注自動 8 秒二次確認",
                        "&8限成年未交易且有工作方塊的村民（不限時段），冷卻 3 秒"
                ), null, true),
                new GuideCard(Material.LEAD, "&d&l栓繩優化", leashOn, List.of(
                        "&f▪ &7可直接用栓繩牽引&a村民&7與更多友善生物",
                        "&f▪ &7傳送（Home／Warp／基岩穿透）時拴著的生物自動跟隨",
                        "&f▪ &7高速移動拉遠時自動拉近防斷繩保護"
                ), null, false),
                new GuideCard(Material.NAME_TAG, "&e&l生物特化命名", namingOn, List.of(
                        "&7用命名牌包含標籤即可賦予生物特殊狀態：",
                        "&f▪ nd &7無敵 &8| &fned &7不死 &8| &fnatk &7不攻擊 &8| &fnmove &7不動",
                        "&f▪ nbr &7隱藏凋零血條 &8| &fsilent &7完全靜音",
                        "&8前四項限領地內生效；例：展示怪 [nd][silent][nmove]"
                ), null, false),
                new GuideCard(Material.SOUL_CAMPFIRE, "&b&l靈魂火焰世界內轉化", alchemyOn, List.of(
                        "&7將純原版物品丟入藍色&b靈魂火焰&7分批轉化（每次 8 顆）：",
                        "&f▪ 沙子／紅沙 → 靈魂沙 &8| &f泥土 → 靈魂土",
                        "&f▪ 火把／燈籠／營火 → 對應靈魂版",
                        "&8每批 15% 熄火；投擲器丟入可於領地內自動化"
                ), null, false)
        );
    }

    private List<GuideCard> buildDecorCards() {
        boolean paintingOn = plugin.getDecorEditorManager() != null && plugin.getDecorEditorManager().isPaintingSwitchEnabled();
        boolean toolOn = plugin.getDecorToolManager() != null && plugin.getDecorToolManager().isFeatureEnabled();
        boolean lightOn = plugin.getLightBlockManager() != null && plugin.getLightBlockManager().isFeatureEnabled();
        boolean editorOn = plugin.getDecorEditorManager() != null && plugin.getDecorEditorManager().isFeatureEnabled();
        boolean encaseOn = plugin.getGlassDisplayManager() != null && plugin.getGlassDisplayManager().isEnabled();
        boolean anvilColorOn = plugin.getAnvilPenaltyManager() != null && plugin.getAnvilPenaltyManager().isFeatureEnabled();

        return List.of(
                new GuideCard(Material.LIGHT, "&e&l生存光源方塊 &7(/sfu light)", lightOn, List.of(
                        "&7於黏液指南「&e建築與探索工具&7」合成（8 玻璃＋1 螢光石 → 4 個）：",
                        "&f▪ 右鍵方塊面 &7→ 以該疊預設亮度放置隱形光源（支援水下含水）",
                        "&f▪ 右鍵空氣 / /sfu light <0-15> &7→ 修改手上此疊預設亮度",
                        "&f▪ 點擊已放置光源 &7→ 開啟編輯介面調亮度或一鍵回收",
                        "&8輸入 /sfu light 切換周圍顯示；覆蓋／回收／外力破壞均退還亮度 15"
                ), null, true),
                new GuideCard(Material.PAINTING, "&6&l畫作切換器", paintingOn, List.of(
                        "&7空手對已掛好的畫作 &f蹲下 + 右鍵 &7開啟畫廊選圖：",
                        "&f▪ &7依尺寸分組（1×1 ～ 4×4），自動涵蓋 26.3 新畫作",
                        "&f▪ &7自動偵測牆面空位，放不進灰掉提示、絕不掉落原畫",
                        "&8基岩版自動切換兩層原生表單；整合領地 BUILD 權限"
                ), null, true),
                new GuideCard(Material.FEATHER, "&e&l裝飾調整工具 &7(4 模式批量)", toolOn, List.of(
                        "&7於黏液指南「&e建築與探索工具&7」分類合成（僅主手有效）：",
                        "&f▪ 右鍵空氣（含蹲下） &7→ 切換 4 模式（鎖定塗蠟／隱形／雙手／底板）",
                        "&f▪ 蹲下右鍵展示框／盔甲座／告示牌 &7→ 批量套用",
                        "&8靠近空的隱形展示框自動播粒子提示；與 GUI 完全同步"
                ), null, true),
                new GuideCard(Material.ARMOR_STAND, "&d&l盔甲座＆展示框編輯器", editorOn, List.of(
                        "&7空手對盔甲座或展示框 &f蹲下 + 右鍵 &7開啟編輯面板：",
                        "&f▪ 盔甲座 &7：顯示雙手、底座、迷你、重力、鎖定與 5 種姿勢",
                        "&f▪ 展示框 &7：隱形外框、鎖定防誤拆旋轉、45° 旋轉物品",
                        "&8基岩版自動開啟 Floodgate 原生開關表單"
                ), null, false),
                new GuideCard(Material.GLASS, "&b&l展示玻璃封裝 &7(雙端分流)", encaseOn, List.of(
                        "&7替代舊版活塞卡龍蛋，重開機不消失、防爆炸與活塞：",
                        "&f▪ &7手持龍蛋對玻璃 &f蹲下 + 右鍵 &7直接居中封裝",
                        "&f▪ &7指令 &f/encase &7封裝任意手持物品（敲破或 /encase remove 取回）",
                        "&8Java 顯示 Display 實體、基岩自動分流無損顯示"
                ), null, false),
                new GuideCard(Material.OAK_SIGN, "&a&l彩色告示牌＆鐵砧免懲罰改名", anvilColorOn, List.of(
                        "&7在告示牌或鐵砧改名輸入 &f&0~&f &7與 &f&l &7即可套用彩色文字：",
                        "&f▪ 鐵砧純改名 &7：固定只收 &e1 級經驗 &7且絕不增加鐵砧懲罰值",
                        "&f▪ 告示牌上色 &7：正反面與懸掛告示牌皆支援，整合領地權限",
                        "&8自動阻擋 &k 閃爍亂碼；可搭配 /rct 查詢裝備懲罰值"
                ), null, false)
        );
    }

    private List<GuideCard> buildLogisticsCards() {
        boolean furnaceOn = plugin.getFurnaceIngredientGuardManager() != null && plugin.getFurnaceIngredientGuardManager().isFeatureEnabled();
        boolean filterOn = plugin.getHopperFilterManager() != null && plugin.getHopperFilterManager().isFeatureEnabled();
        boolean counterOn = plugin.getHopperCounterManager() != null && plugin.getHopperCounterManager().isFeatureEnabled();
        boolean storageOn = plugin.getStorageNetworkManager() != null && plugin.getStorageNetworkManager().isEnabled();
        boolean loaderOn = plugin.getChunkLoaderManager() != null && plugin.getChunkLoaderManager().isFeatureEnabled();
        boolean portalOn = plugin.getPortalModule() != null && plugin.getPortalModule().isEnabled();
        boolean boxOn = plugin.getCardboardBoxModule() != null && plugin.getCardboardBoxModule().isEnabled();
        boolean agroOn = plugin.getAgroMachineService() != null && plugin.getAgroMachineService().isFeatureEnabled();
        boolean fluxOn = plugin.getFluxEnergyManager() != null && plugin.getFluxEnergyManager().isFeatureEnabled();
        boolean forgeOn = plugin.getSoulInscriptionManager() != null && plugin.getSoulInscriptionManager().isFeatureEnabled();
        boolean quarryOn = plugin.getChunkDestroyerManager() != null && plugin.getChunkDestroyerManager().isFeatureEnabled();
        boolean kineticOn = plugin.getKineticEnergyManager() != null && plugin.getKineticEnergyManager().isFeatureEnabled();
        boolean crusherOn = plugin.getCrushingMillManager() != null && plugin.getCrushingMillManager().isFeatureEnabled();
        boolean modularOn = plugin.getModularMachineryManager() != null && plugin.getModularMachineryManager().isFeatureEnabled();

        return List.of(
                new GuideCard(Material.BLAST_FURNACE, "&6&l熔爐原料格守衛", furnaceOn, List.of(
                        "&7支援熔爐、煙燻爐、高爐（依各自燒煉配方表自動快取）：",
                        "&f▪ &7自動攔截上方漏斗／投擲器推入不可燒雜物與 Slimefun 物品",
                        "&f▪ &7側面燃料供給、下方抽成品與玩家手動放置皆照原版",
                        "&8內建智慧跳格主動搬運，上游第 0 格有雜物也不會餓死爐子"
                ), null, true),
                new GuideCard(Material.HOPPER, "&b&l漏斗／發射器／投擲器過濾", filterOn, List.of(
                        "&7空手 &f蹲下 + 右鍵 &7開啟 54 格過濾設定（白／黑名單、上游推入）：",
                        "&f▪ 比對模式 &7：可切換「完全比對／僅比對原版材質（忽略耐久附魔）」",
                        "&f▪ 過濾容量升級 &7（漏斗與搬家物流合成）：9 → 18 → 27 格",
                        "&f▪ 漏斗過濾黏貼板 &7：蹲下右鍵複製、右鍵貼上、右鍵空氣清空"
                ), null, true),
                new GuideCard(Material.CLOCK, "&e&l漏斗計數器", counterOn, List.of(
                        "&7於黏液指南「&6漏斗與搬家物流&7」合成後，&f主手蹲下右鍵漏斗&7：",
                        "&f▪ &7即時統計總數、前 27 種分項數量、佔比與每小時產量",
                        "&f▪ &7支援暫停續計、二次確認歸零、重啟自動保留 PDC 資料",
                        "&8精準掛於 MONITOR 層：被過濾擋下不計入、手動放不計入"
                ), null, true),
                new GuideCard(Material.ENDER_CHEST, "&b&l簡易儲物網路＆無線終端", storageOn, List.of(
                        "&7於黏液指南「&b簡易儲物網路&7」合成連接器、終端與無線終端：",
                        "&f▪ &7深度支援 &e蓬鬆木桶、無盡儲存單元、量子儲存與黏液多格箱",
                        "&f▪ &7內建 5 大分類頁籤，存入優先回填同類大桶且強制防溢出銷毀",
                        "&8合成無線終端時自動攔截已使用背包防誤吞；完整領地權限保護"
                ), null, false),
                new GuideCard(Material.BEACON, "&3&l區塊加載器（燃料緩存＆預警）", loaderOn, List.of(
                        "&7於黏液指南「&5區塊加載與傳送門&7」合成，維持領地內機器運作：",
                        "&f▪ &7點擊燃料庫存可開啟 27 格燃料緩存區，時間快到自動續航",
                        "&f▪ 低燃料預警 &7：剩餘不足門檻或耗盡時遊戲內＋Discord 私訊提醒",
                        "&8拆除時緩存區剩餘燃料無損掉落，整合領地與效能上限"
                ), null, false),
                new GuideCard(Material.OBSIDIAN, "&5&l科技傳送門網路", portalOn, List.of(
                        "&7於黏液指南「&5區塊加載與傳送門&7」合成傳送門節點：",
                        "&f▪ &7支援跨點傳送與統一小隊共居成員授權共用",
                        "&8雙端原生介面管理，整合領地保護"
                ), null, false),
                new GuideCard(Material.PAPER, "&e&l領地搬家「方塊打包箱」", boxOn, List.of(
                        "&7於黏液指南「&6漏斗與搬家物流&7」分類合成（單次消耗）：",
                        "&f▪ &7右鍵領地內白名單容器 → 打包成&6地上紙箱方塊",
                        "&f▪ &7挖下紙箱 → 放到領地新位置自動還原內容物",
                        "&8嚴禁界伏盒／背包套娃與 Slimefun 方塊；防爆炸活塞"
                ), null, false),
                new GuideCard(Material.HAY_BLOCK, "&a&l自動化農牧系統", agroOn, List.of(
                        "&7於黏液指南「&a自動化農牧&7」分類合成：",
                        "&f▪ 農場管理器 &7（圍欄繁殖＋超量擊殺＋經驗儲槽）",
                        "&f▪ 農田管理器 &7＋ &b溫室灑水器 &7（9×9 疊放自動收割催熟）",
                        "&f▪ 牧場採集機 &7| &f林業管理器 &7| &3自動漁網"
                ), null, false),
                new GuideCard(Material.SCULK_CATALYST, "&c&l通量無線電力網路", fluxOn, List.of(
                        "&7於黏液指南「&c通量無線電力&7」合成三件套（強制總控制台）：",
                        "&f▪ &7跨世界 &a0% 損耗 &7無線傳電，支援能源網與 &f單機 6 面直充",
                        "&f▪ &7內建優先級公平分電、防同網迴路與私人／小隊／密碼共享",
                        "",
                        "&e▸ 點擊開啟 /flux 遠端監控面板"
                ), "open:flux", true),
                new GuideCard(Material.SCULK_SHRIEKER, "&3&l鑄魂銘刻台 (3×3×2)", forgeOn, List.of(
                        "&7於黏液指南「&3鑄魂銘刻工坊&7」查看 3×3×2 祭壇與供電核心：",
                        "&f▪ &7消耗同部位 Slimefun 盔甲，將效果銘刻至原版盔甲（數值不變）",
                        "&f▪ &7支援藥水甲、防化／養蜂 4 件混穿與本體特殊機能甲（不含飛行／太空）",
                        "&8支援 Ponder 3D 教學、斷電暫停不吃料、砂輪保留銘刻"
                ), "open:ponder", false),
                new GuideCard(Material.NETHERITE_PICKAXE, "&4&lT1～T5 區塊破壞器 &7(5×5×4)", quarryOn, List.of(
                        "&7於黏液指南「&4重型採礦工坊&7」合成核心並依 &f/ponder &7建造龍門鑽井架：",
                        "&f▪ &7固定 1×1 區塊（2→32 格/秒），支援「整地挖空／精準採礦原地換石」",
                        "&f▪ &74 顆律動活塞、抽液補玻璃、絲綢切換、儲物直推與 T5 單區塊加載",
                        "&8嚴格跳過他人領地／容器／黏液機器；支援能源網與通量電力直充"
                ), "open:ponder", true),
                new GuideCard(Material.WHITE_BANNER, "&a&l動能綠能工坊 &7(大型風車／水車)", kineticOn, List.of(
                        "&7於黏液指南「&a動能綠能工坊&7」合成核心並依 &f/ponder &7組裝 3×3×3 機座：",
                        "&f▪ &7裝配 1～8 枚葉片／水車斗成長至 &b5m→15m &7大型實景旋轉輪體",
                        "&f▪ &724H 免燃料寫實綠能（風車 &e64～384 J/s&7、水車 &b96～512 J/s&7）",
                        "&84 款免費風格主題、智慧淨空與尾流／水流偵測，支援能源網＆通量電力"
                ), "open:ponder", true),
                new GuideCard(Material.WAXED_CHISELED_COPPER, "&6&l巨型雙齒輪粉碎磨坊 &7(5×5×4)", crusherOn, List.of(
                        "&7於黏液指南「&6重工實景工廠&7」合成核心並依 &f/ponder &7建造 5×5×4 機座：",
                        "&f▪ &7兩顆 3.5m 反向咬合巨齒輪，支援直接丟料＋頂部吸箱／底部推箱",
                        "&f▪ &7動態整合全服擴充 ORE_CRUSHER／GRIND_STONE 與 1×～5× 壓縮圓石分批連破",
                        "&a▪ 已接軌模塊化系統 &7：Y-1 底座外框可直接鑲嵌通用輸入／輸出／能源／並行倉"
                ), "open:ponder", true),
                new GuideCard(Material.OBSERVER, "&b&l模塊化工業機械系統 &7(組裝線＋煉金槽)", modularOn, List.of(
                        "&7於黏液指南「&6重工實景工廠&7」合成共用外殼、5 類 15 款倉室與控制器：",
                        "&f▪ 多擴充自動組裝線 &7：中央須真蓋黏液工作台（專機專用、9 格記憶槽、等價料相容）",
                        "&f▪ 工業煉金發酵槽 &7：3D 動態變色液面、全藥水／酒類／飲品／樹液／靈魂批次轉化",
                        "&8輸入 &f/mm help &8或 &f/ponder &8查看 3D 逐格組裝教學（EcoPower 前期即可起步）"
                ), "open:ponder", true)
        );
    }

    private List<GuideCard> buildAdventureCards() {
        boolean shulkerOn = plugin.getShulkerOpenInHandManager() != null && plugin.getShulkerOpenInHandManager().isFeatureEnabled();
        boolean compassOn = plugin.getBiomeCompassManager() != null && plugin.getBiomeCompassManager().isEnabled();
        boolean fishingOn = plugin.getFishingManager() != null && plugin.getFishingManager().isFeatureEnabled();
        boolean gourmetOn = plugin.getGourmetCodexManager() != null && plugin.getGourmetCodexManager().isEnabled();
        boolean ponderOn = plugin.getMultiblockHologramManager() != null;
        boolean musicOn = plugin.getMusicModule() != null && plugin.getMusicModule().isEnabled();
        boolean vehicleOn = plugin.getVehicleQoLManager() != null && plugin.getVehicleQoLManager().isFeatureEnabled();
        boolean cablewayOn = plugin.getCablewayManager() != null && plugin.getCablewayManager().isFeatureEnabled();

        return List.of(
                new GuideCard(Material.SHULKER_BOX, "&d&l界伏盒免放置開啟", shulkerOn, List.of(
                        "&7主手手持單顆界伏盒即可隨時存取內容物：",
                        "&f▪ 右鍵空氣 &7（或蹲下右鍵空氣／輸入 &f/shulker&7）立即開啟",
                        "&f▪ &7內建鎖格防複製與死亡優先寫回，防界伏盒套娃",
                        "",
                        "&e▸ 點擊嘗試開啟主手界伏盒"
                ), "open:shulker", true),
                new GuideCard(Material.COMPASS, "&b&l生態域指南針", compassOn, List.of(
                        "&7於黏液指南「&e建築與探索工具&7」分類合成後右鍵開啟：",
                        "&f▪ &7搜尋主世界／地獄／終界之&a生態域&7與&e精選原版遺蹟",
                        "&f▪ &7整合 ActionBar 羅盤暫存追蹤（不佔個人路徑點上限）",
                        "",
                        "&e▸ 點擊開啟生態域指南針（需背包持有）"
                ), "open:biome-compass", false),
                new GuideCard(Material.FISHING_ROD, "&3&l生態釣魚與圖鑑", fishingOn, List.of(
                        "&7手持釣竿至不同生態域、日夜、雨天與深水垂釣：",
                        "&f▪ 36 種生態魚 &7（5 階釣竿升階＋12 種功能模組）",
                        "&f▪ 釣魚工作台 &7：升階保留附魔與模組，自動漁網僅產原版魚",
                        "",
                        "&e▸ 點擊開啟生態釣魚圖鑑"
                ), "open:fishing", false),
                new GuideCard(Material.COOKED_SALMON, "&6&l美食料理圖鑑", gourmetOn, List.of(
                        "&7收錄 ExoticGarden／Gastronomicon／BreweryMenu／魚料理／SF 食物",
                        "&f▪ &7吃過即自動解鎖圖鑑紀錄（&c不含原版食物&7）",
                        "&f▪ &7收集達 10%～100% 解鎖純外觀稱號（無數值加成）",
                        "",
                        "&e▸ 點擊開啟美食料理圖鑑"
                ), "open:gourmet", false),
                new GuideCard(Material.SPECTRAL_ARROW, "&b&lPonder 多方塊教學", ponderOn, List.of(
                        "&7指令：&f/ponder (/mbguide)",
                        "&f▪ &7內建 13 座 Slimefun 核心＋自動匯入已安裝擴充多方塊（支援分頁）",
                        "&f▪ &7免扳手在面前投影 3D 逐格組裝動畫（上限 125 格）",
                        "",
                        "&e▸ 點擊開啟 Ponder 教學面板"
                ), "open:ponder", false),
                new GuideCard(Material.JUKEBOX, "&d&l音樂播放器＆領地／情境 BGM", musicOn, List.of(
                        "&7指令：&f/music (/bgm) &8| &7診斷：&f/music check",
                        "&f▪ &7支援領地專屬 BGM 與釣魚／雨夜情境自動 BGM（領地優先）",
                        "&8支援原版唱片、NBS 與材質包 .ogg，預設靜默可隨時調音量",
                        "",
                        "&e▸ 點擊開啟音樂播放器"
                ), "open:music", false),
                new GuideCard(Material.POWERED_RAIL, "&6&l載具回包＆高速鐵軌", vehicleOn, List.of(
                        "&f▪ 載具直接回包 &7：打掉船隻或空礦車直接進背包（不再沉海／掉岩漿）",
                        "&f▪ 高速鐵軌 &7：充能動力鐵軌下墊&6銅塊 (1.5×)&7 或 &e金塊 (2.0×) &7提速",
                        "&8僅玩家乘坐時提速，轉彎／上下坡前 2 格自動降速防脫軌"
                ), null, false),
                new GuideCard(Material.MINECART, "&b&l空中纜車＆觀光交通網 &7(/cableway)", cablewayOn, List.of(
                        "&7於黏液指南「&b空中交通工坊&7」合成 7 件套架設跨山谷懸鏈纜車：",
                        "&f▪ 客運共乘 &7：1～4 人平順滑行、4 套主題車廂、進站報站與觀光 BGM",
                        "&f▪ 貨運吊籃 &7：27 格對接箱子／簡易儲物網（中途 0 區塊加載）",
                        "&8基礎客運免電、接電 2× 超頻；連按兩次 Shift 跳車附 12 秒緩降"
                ), null, true)
        );
    }

    private List<GuideCard> buildSystemCards() {
        boolean jeiOn = plugin.getJeiBridgeModule() != null && plugin.getJeiBridgeModule().isEnabled();
        boolean squadOn = plugin.getSquadModule() != null && plugin.getSquadModule().getConfig().isEnabled();
        boolean afkOn = plugin.getAfkProtectionManager() != null && plugin.getAfkProtectionManager().isEnabled();
        boolean cleanupOn = plugin.getItemCleanupManager() != null && plugin.getItemCleanupManager().isEnabled();
        boolean showcaseOn = plugin.getChatItemShowcaseManager() != null && plugin.getChatItemShowcaseManager().isFeatureEnabled();
        boolean poseOn = plugin.getPoseManager() != null && plugin.getPoseManager().isFeatureEnabled();
        boolean leafOn = plugin.getFastLeafDecayManager() != null
                && plugin.getConfig().getBoolean("fast-leaf-decay.enabled", true);

        return List.of(
                new GuideCard(Material.CRAFTING_TABLE, "&a&l純伺服器端 JEI 協議橋接", jeiOn, List.of(
                        "&7支援 Fabric／NeoForge JEI 26.x 與 1.21.x（&a玩家免裝伴侶模組&7）：",
                        "&f▪ &7在工作台／熔爐／釀造台／鍛造台點 JEI「&e+&7」號一鍵擺料",
                        "&f▪ &7支援 Shift 填滿最大組數，不影響未裝模組與基岩版玩家",
                        "",
                        "&e▸ 點擊查看 JEI 橋接狀態"
                ), "open:jei-status", true),
                new GuideCard(Material.SHIELD, "&b&l統一小隊／共居群組", squadOn, List.of(
                        "&7指令：&f/squad (/sq) &7・隊頻：&f/sqc <訊息>",
                        "&f▪ &7整合領地 TRUST／COOP 權限、共用路標、傳送門與&b隊友即時羅盤",
                        "&8所有跨模組授權皆可由隊長於介面勾選控制",
                        "",
                        "&e▸ 點擊開啟統一小隊選單"
                ), "open:squad", false),
                new GuideCard(Material.CLOCK, "&7&l智慧 AFK 掛機保護", afkOn, List.of(
                        "&7指令：&f/sfbridge afk &7（連動 EssentialsX AFK）",
                        "&f▪ &7加上 [AFK] 標記、取消怪物仇恨、防推擠、免疫岩漿火窒息",
                        "&f▪ &7隊友 TPA／密語自動提示「目前掛機中」（戰後 15 秒啟動）",
                        "",
                        "&e▸ 點擊查看目前掛機保護狀態"
                ), "open:afk", false),
                new GuideCard(Material.CAULDRON, "&a&l內建地面掉落物清理", cleanupOn, List.of(
                        "&7取代外部 ClearLag，定時清理掉落物、卡牆箭矢與經驗球：",
                        "&f▪ &7自動保護靈魂綁定、背包、界伏盒、展示實體與死亡掉落物",
                        "&f▪ &7最後 10 秒 ActionBar 倒數，完成後聊天欄回報 1 行",
                        "",
                        "&e▸ 點擊查看距離下次掃地倒數"
                ), "open:cleanup", false),
                new GuideCard(Material.WRITABLE_BOOK, "&e&l聊天欄展示手持物品", showcaseOn, List.of(
                        "&7在聊天訊息輸入 &f[i] &7或 &f[item] &7即可展示主手物品：",
                        "&f▪ &7其他玩家移到聊天名稱上可直接檢視附魔與 Lore",
                        "&8同時相容 Slimefun 自訂裝備與物品（附冷卻防洗版）"
                ), null, false),
                new GuideCard(Material.OAK_STAIRS, "&d&l動作姿勢＆樹葉快速腐爛", poseOn || leafOn, List.of(
                        "&f▪ 動作姿勢 &7：輸入 &f/sit &7或空手右鍵樓梯／半磚／地毯坐下",
                        "&f▪ 快速落葉 &7：砍完原木後樹葉自動加速自然腐爛並掉落樹苗",
                        "&8基岩版亦可透過生存分頁一鍵坐下與快捷換副手 (/offhand)"
                ), null, false)
        );
    }

    private void placeGuideCard(int slot, GuideCard card) {
        List<String> fullLore = new ArrayList<>(card.lore().size() + 1);
        fullLore.add("&7伺服器狀態：" + statusBadge(card.enabled()));
        fullLore.addAll(card.lore());

        inventory.setItem(slot, buildIcon(
                card.icon(),
                card.title(),
                fullLore,
                card.glint() && card.enabled()
        ));
        if (card.actionKey() != null) {
            slotActions.put(slot, card.actionKey());
        }
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int rawSlot = event.getRawSlot();
        String action = slotActions.get(rawSlot);
        if (action == null) {
            return;
        }
        if ("back".equals(action)) {
            playClickSound(viewer);
            new MainMenu(plugin, viewer).open();
            return;
        }
        if ("close".equals(action)) {
            playClickSound(viewer);
            viewer.closeInventory();
            return;
        }
        if (action.startsWith("tab:")) {
            GuideTab clicked = GuideTab.fromTabSlot(rawSlot);
            if (clicked != null && clicked != activeTab) {
                playClickSound(viewer);
                new ConvenienceGuideMenu(plugin, viewer, clicked).open();
            }
            return;
        }
        if (action.startsWith("open:")) {
            dispatchQuickOpen(action.substring(5));
        }
    }

    private void dispatchQuickOpen(String target) {
        switch (target) {
            case "prefs" -> {
                var pm = plugin.getPlayerPreferencesManager();
                if (pm != null) {
                    playClickSound(viewer);
                    new com.kubryan.sfutilitybridge.preferences.PlayerPreferencesMenu(plugin, pm, viewer).open();
                }
            }
            case "shulker" -> {
                var mgr = plugin.getShulkerOpenInHandManager();
                if (mgr == null || !mgr.isFeatureEnabled()) {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&e[界伏盒] 界伏盒免放置開啟目前尚未啟用。"));
                    return;
                }
                viewer.closeInventory();
                mgr.tryOpenMainHandShulker(viewer, true);
            }
            case "biome-compass" -> {
                var mgr = plugin.getBiomeCompassManager();
                if (mgr == null || !mgr.isEnabled()) {
                    playErrorSound(viewer);
                    return;
                }
                boolean has = false;
                for (ItemStack item : viewer.getInventory().getContents()) {
                    if (mgr.isBiomeCompass(item)) {
                        has = true;
                        break;
                    }
                }
                if (has) {
                    playClickSound(viewer);
                    mgr.openMenu(viewer);
                } else {
                    playErrorSound(viewer);
                    viewer.sendMessage(colorizeItemText("&e[生態域指南針] 請先於黏液指南「&f建築與探索工具&e」分類合成專屬道具後再開啟！"));
                }
            }
            case "fishing" -> {
                var mgr = plugin.getFishingManager();
                if (mgr != null && mgr.isFeatureEnabled()) {
                    playClickSound(viewer);
                    mgr.openCodex(viewer);
                }
            }
            case "gourmet" -> {
                var mgr = plugin.getGourmetCodexManager();
                if (mgr != null && mgr.isEnabled()) {
                    playClickSound(viewer);
                    mgr.openCodex(viewer);
                }
            }
            case "ponder" -> {
                if (plugin.getMultiblockHologramManager() != null) {
                    playClickSound(viewer);
                    var bfm = plugin.getBedrockFormManager();
                    if (bfm != null && bfm.isAvailableFor(viewer) && bfm.openPonderForm(viewer)) {
                        return;
                    }
                    new com.kubryan.sfutilitybridge.multiblock.PonderMenu(plugin, viewer).open();
                }
            }
            case "music" -> {
                var music = plugin.getMusicModule();
                if (music != null && music.isEnabled()) {
                    playClickSound(viewer);
                    music.openMenu(viewer);
                }
            }
            case "squad" -> {
                var sq = plugin.getSquadModule();
                if (sq != null && sq.getManager().isEnabled()) {
                    playClickSound(viewer);
                    var bfm = plugin.getBedrockFormManager();
                    if (bfm != null && bfm.isAvailableFor(viewer) && bfm.openSquadHome(viewer)) {
                        return;
                    }
                    new com.kubryan.sfutilitybridge.squad.SquadMenu(
                            plugin, viewer, com.kubryan.sfutilitybridge.squad.SquadMenu.Tab.HOME).open();
                }
            }
            case "afk" -> {
                var afk = plugin.getAfkProtectionManager();
                if (afk != null && afk.isEnabled()) {
                    playClickSound(viewer);
                    viewer.sendMessage(colorizeItemText(afk.formatStatusLine(viewer)));
                }
            }
            case "cleanup" -> {
                var cleanup = plugin.getItemCleanupManager();
                if (cleanup != null && cleanup.isEnabled()) {
                    playClickSound(viewer);
                    String state = cleanup.isPaused() ? "&e暫停中" : "&a倒數中";
                    String remain = com.kubryan.sfutilitybridge.cleanup.ItemCleanupPolicy.formatCountdown(cleanup.getRemainingSeconds());
                    viewer.sendMessage(colorizeItemText("&a[地面清理] &7狀態：" + state + " &8｜ &7距離下次清理尚餘 &e" + remain));
                }
            }
            case "jei-status" -> {
                var jei = plugin.getJeiBridgeModule();
                playClickSound(viewer);
                if (jei != null && jei.isEnabled()) {
                    viewer.sendMessage(colorizeItemText(
                            "&a[JEI 協議橋接] &7狀態：&a已啟用 &8｜ &7支援 Fabric／NeoForge JEI 26.x 與 1.21.x 原版容器「+」號一鍵擺料"
                                    + " &8（作弊模式：" + (jei.isAllowCheatMode() ? "&e限 OP" : "&7關閉") + "&8）"));
                } else {
                    viewer.sendMessage(colorizeItemText("&e[JEI 協議橋接] 目前尚未啟用。"));
                }
            }
            case "flux" -> {
                var flux = plugin.getFluxEnergyManager();
                if (flux != null && flux.isFeatureEnabled()) {
                    playClickSound(viewer);
                    flux.openRemoteOverview(viewer);
                } else {
                    playErrorSound(viewer);
                }
            }
            default -> {
            }
        }
    }

    /**
     * 依卡片數量自動計算 7×3 內畫布（19..25、28..34、37..43）中對稱且視覺平衡的格位配置。
     */
    public static int[] computeSymmetricalSlots(int count) {
        if (count <= 0) {
            return new int[0];
        }
        return switch (count) {
            case 1 -> new int[]{31};
            case 2 -> new int[]{30, 32};
            case 3 -> new int[]{30, 31, 32};
            case 4 -> new int[]{29, 30, 32, 33};
            case 5 -> new int[]{29, 30, 31, 32, 33};
            case 6 -> new int[]{21, 22, 23, 30, 31, 32};
            case 7 -> new int[]{28, 29, 30, 31, 32, 33, 34};
            case 8 -> new int[]{20, 21, 23, 24, 29, 30, 32, 33};
            case 9 -> new int[]{20, 21, 22, 23, 24, 29, 30, 32, 33};
            case 10 -> new int[]{20, 21, 22, 23, 24, 29, 30, 31, 32, 33};
            default -> {
                int clamped = Math.min(count, 21);
                int[] out = new int[clamped];
                int[] starts = {19, 28, 37};
                int idx = 0;
                int fullRows = clamped / 7;
                int rem = clamped % 7;
                for (int r = 0; r < fullRows; r++) {
                    for (int c = 0; c < 7; c++) {
                        out[idx++] = starts[r] + c;
                    }
                }
                if (rem > 0) {
                    int pad = (7 - rem) / 2;
                    for (int c = 0; c < rem; c++) {
                        out[idx++] = starts[fullRows] + pad + c;
                    }
                }
                yield out;
            }
        };
    }

    private static String statusBadge(boolean on) {
        return on ? "&a✔ 已啟用" : "&c✘ 已停用";
    }

    private static ItemStack buildPane(Material mat, String name) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta pm = pane.getItemMeta();
        if (pm != null) {
            pm.displayName(colorizeItemText(name));
            pane.setItemMeta(pm);
        }
        return pane;
    }

    private static ItemStack buildIcon(Material mat, String name, List<String> loreLines, boolean glint) {
        ItemStack icon = new ItemStack(mat);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.displayName(colorizeItemText(name));
            if (loreLines != null && !loreLines.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreLines.size());
                for (String line : loreLines) {
                    lore.add(colorizeItemText(line));
                }
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
            icon.setItemMeta(meta);
        }
        return icon;
    }
}
