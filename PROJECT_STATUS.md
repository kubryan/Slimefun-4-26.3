# SFUtilityBridge — PROJECT_STATUS.md

> 最後更新：**2026-12-31**｜此檔為專案**模組盤點、里程碑與待辦清單**（不常駐載入，按需查閱）。  
> 常駐開發與協作規則見 [AGENTS.md](./AGENTS.md)。維護時請保留精簡摘要，舊條目適時合併收合，詳細 commit 歷史交給 `git log`。

## 1. 目前模組盤點（依實際套件）

- **測試規模**：`92` 支 `*Test.java`（JUnit 5 純邏輯 + 記憶體 SQLite，無 Mockito/ByteBuddy）。
- **基建與介面**：`config/`、`database/`、`module/`、`service/`、`provider/`、`command/`、`cooldown/`、`input/`、`listener/`、`manager/`、`gui/`、`bedrock/`、`hud/`、`food/`、`lore/`、`preferences/`、`ranking/`、`resourcepack/`、`system/`、`cleanup/`、`afk/`、`chat/`、`discord/`、`quiz/`、`mcmmo/`。
- **傳送、探索與領地**：`teleport/`、`tpa/`、`waypoint/`、`signwaypoint/`、`portal/`、`soul/`、`nether/`、`compass/`、`land/`、`squad/`、`vehicle/`、`cableway/`。
- **生存便利與裝飾**：`chop/`、`mining/`、`leafdecay/`、`harvest/`、`restock/`、`sort/`、`filter/`、`durability/`、`tool/`、`alchemy/`、`anvil/`、`beehive/`、`copper/`、`door/`、`decor/`、`leash/`、`naming/`、`phantom/`、`placement/`、`pose/`、`shulker/`、`wool/`、`workbench/`、`villager/`、`xp/`、`backpack/`。
- **Slimefun 整合與工業擴充**：`slimefun/`、`research/`、`quest/`、`tutorial/`、`planner/`、`multiblock/`、`debugstick/`、`storage/`、`logistics/`、`cardboard/`、`chunkloader/`、`chunkdestroyer/`、`farm/`、`flux/`、`kinetic/`、`crusher/`、`modular/`、`inscription/`、`slimeae/`、`jei/`、`fishing/`、`gourmet/`、`music/`。

## 2. 近期已完成里程碑

- **文件結構瘦身與常駐規則分離**（`2026-12-31`）：將舊版 `SFUtilityBridge-Gemini-agy-rules.md` 與 `SFUtilityBridge-Gemini-memory-prompt.md` 整合並移除，改為常駐規則 `AGENTS.md` + 按需進度檔 `PROJECT_STATUS.md`，避免常駐規則檔膨脹吃 token。
- **村民交易無縫刷新（`/vt`）**（`93320e4`）：純伺服器端類 Trade Cycling 系統——Java 交易視窗按 `F` 刷新、`MerchantView` 動態標題列提示與 3 秒冷卻倒數、村民背包第 9 格綠寶石一鍵刷新、個人關注附魔（最多 5 項、無價格上限）與 8 秒二次確認防刷過頭保護、基岩 Floodgate 表單與 `VillagerTradeCatalogTest`。
- **圖鑑站視覺精修與真實材質**（`c4076a0`、`864385b`、`773e18f`）：胡桃木＋黃銅＋羊皮紙配色、統一圖示框與去標籤噪音、結構藍圖真實方塊材質與等角示意、配方樹連線、桌機／手機響應式驗證並部署至 GitHub Pages。
- **配方規劃器 × 網頁圖鑑連動**（`3255f79`、`d8a4d84`）：Java／基岩雙端購物車產生規劃連結並自動於圖鑑站解碼載入，內建官方圖鑑網址預設值。
- **儲存效能優化**（`705b3b9`）：降低 SSD 寫入放大（60s 機器自動存檔、30s 漏斗 PDC 寫回、SQLite RAM `temp_store`/WAL 上限、DB 錯誤節流）。

## 3. 待確認／設計中文件

- [SFUtilityBridge-visual-conveyor-design.md](./SFUtilityBridge-visual-conveyor-design.md) — CargoNet 純視覺 3D 輸送帶設計定稿，待排程實作。
- [SFUtilityBridge-music-playlists-design.md](./SFUtilityBridge-music-playlists-design.md) — 音樂歌單與復古木質視覺改版規格書（檢視實作／資源包進度後結案）。
- [SFUtilityBridge-planner-web-bridge-design.md](./SFUtilityBridge-planner-web-bridge-design.md) — 規劃器網頁連動設計文件 v2（核心已上線，待實機確認後結案）。

## 4. 更新紀錄慣例

1. 每次完成功能新增、重大修改、修復或架構變更並驗證通過後，更新上方「最後更新」日期、對應模組清單與「近期已完成里程碑」。
2. 「近期已完成里程碑」建議維持最近 **5～10 筆**重點；更早期的項目可視情況收合或刪除（完整紀錄請查 `git log`）。
