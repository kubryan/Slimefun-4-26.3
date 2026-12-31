# SFUtilityBridge — AGENTS.md

> 最後更新：**2026-12-31**｜此檔為本專案**唯一** AI 協作規則與進度總覽（Antigravity 自動載入）。已整合並取代舊版 `SFUtilityBridge-Gemini-agy-rules.md` 與 `SFUtilityBridge-Gemini-memory-prompt.md`。

## 1. 溝通、推送與文件同步規則（必遵守）

- **語言與風格**：一律使用簡潔的**繁體中文**回覆，所有檔案與符號附可點擊連結。
- **設計文件**：產出或修改 `.md` 設計文件時，直接提供檔案連結與重點摘要，**不要在聊天室貼出全文**。
- **Git 推送**：作者已授權**測試通過後直接 commit 並 push 到 `origin/main`**。提交前確認 `git status`，勿混入無關檔案（建置產物、`.idea`、無關 `catalog.json` 時間戳變動）。
- **強制同步更新 `.md`**：**每次完成功能新增、重大修改、修復或架構變更並驗證通過後，必須同步更新本檔 `AGENTS.md`（模組／進度快照與「最後更新」日期）**；若任務依據某份規格書／Bug `.md`，也同步更新該文件狀態（標題補 `（✅ 已實作）`／`（✅ 已修復）`、清單打勾），確保進度與程式碼永遠一致。
- **不確定先問**：大型功能／架構改動先對齊設計再動工；不確定 Paper / Slimefun API 時先查依賴原始碼或現有程式碼，**禁止編造** API、設定或測試結果。

## 2. 專案定位、環境與硬原則

- **定位**：Slimefun4 RC-37 addon（Paper / Purpur 26.3、Java 25、Gradle Kotlin DSL `build.gradle.kts`；託管環境為 Crafty Controller，正式服**無 `PlaceholderAPI`、無 `ClearLag`**）。
- **無經濟系統／無 RPG 支線**：**嚴禁引入金錢／Vault 經濟收費**（成本僅限遊戲時間、原版／Slimefun 材料、經驗或冷卻）。舊 RPG 支線（`affix/`、`apotheosis/`、`elite/`、`dungeon/`、`accessory/`、`enchant/`、`combat/`）已移除，勿誤當成現存模組。
- **雙端友好（Java + 基岩版）**：改 Java GUI 或互動功能時，同步確認並實作基岩版（`BedrockFormManager` Floodgate / Cumulus 表單）。**嚴禁把右鍵或 Shift+左鍵當唯一操作**（手機基岩點擊皆為左鍵），必須提供單擊按鈕或模式切換；避免 Geyser 不相容的複雜巢狀 Component，延遲解析走 `PlayerPingResolver`。
- **依賴與軟依賴降級**：
  - `HikariCP`、`sqlite-jdbc`、`mysql-connector-j`、`mariadb-java-client`、`JDA`（由 `plugin.yml` `libraries` 載入）及 `netty-transport` 皆為 `compileOnly`，勿改 `implementation`；勿隨意升級主依賴版本。
  - `Slimefun` 為硬依賴；`Essentials`、`LuckPerms`、`floodgate`、`Geyser-Spigot`、`SlimeHUD`、`Networks` 等軟依賴缺少時必須優雅降級。

## 3. 安全、正確性與執行緒原則

- **伺服器端驗證**：權限檢查、領地保護、距離與狀態驗證一律在伺服器端執行，不可只靠隱藏按鈕。
- **防複製／防吃物**：GUI 點擊／拖曳／聊天輸入／表單輸入皆須驗證玩家、槽位、點擊類型（過濾 `Q`／數字鍵／`F` 誤觸）、世界與區塊載入狀態；容器優先逐格處理、禁界伏盒套娃；刪除等不可逆操作需確認或單擊刪除模式；失敗時正確退還或不扣除資源。
- **異常與清理**：勿吞掉 exception 假裝成功；Log 禁止輸出 Token、密碼等敏感資訊。玩家離線、reload 或關服時清理暫存狀態、會話、排程與 `BlockDisplay`／臨時實體。
- **執行緒與效能**：Bukkit / Paper API 原則上在主執行緒呼叫；非同步任務（DB、聊天）操作世界／實體／GUI 前切回主執行緒；勿在主執行緒做長時間 I/O 或每 tick 昂貴掃描；不假設支援 Folia。

## 4. 架構慣例與常見陷阱

- **設定檔結構**（`ConfigManager`）：根目錄 `config.yml` + 四分類資料夾（`system/`、`ui/`、`gameplay/`、`content/`）；新增設定放對應分類檔並同步註冊至 `ConfigManager.MODULE_SECTIONS`。
- **指令／權限／熱重載**：新增指令或權限必須同步更新 `plugin.yml` 與 `PluginLifecycleCoordinator`；支援分模組重載者掛入 `ModuleRegistry`。
- **Slimefun 指南分類**：統一走 `SfuGuideCategoryRegistry`，勿自行 `new ItemGroup(...)`。
- **資料庫與既有 API**：DB 結構變更一律使用版本化 `DatabaseMigration`（確保覆蓋 `.jar` 不遺失資料）；`DatabaseManager` 使用 `withConnection(...)` 與 `getConfig().tablePrefix()`（無 `getProvider()`）；`ServiceResult` 用 `ok(...)` / `fail(...)`。
- **禁忌區域**：`MenuSessionManager` 除非明確要求，勿刪除、初始化或擴充。
- **換行格式**：`MainMenu`、`BaseMenu`、`WarpMenu`、`ClaimManager`、`Bedrock*Forms`、`plugin.yml` 等檔案可能是 CRLF，編輯時留意換行一致。

## 5. 建置與測試指令

- **Linux / 雲端 VM**：`sh ./gradlew test compileJava`（`./gradlew` 無執行權限；依賴已快取時可加 `--offline`）。
- **Windows 本機**（根目錄 `c:\SF Utility Bridge\SFUtilityBridge`，PowerShell 5.1 用 `;` 串接指令）：`.\gradlew.bat build --no-daemon`。
- **純邏輯 JUnit 5 測試**（目前 `92` 支 `*Test.java`，不引入 Mockito/ByteBuddy）：**禁止呼叫 Paper `Registry` 相關 API**（如 `Villager.Profession.*`、`Material.isSolid()`、`Tag.*.isTagged()`），否則會拋出 `ExceptionInInitializerError`；請改抽 String key 或純靜態 helper。

## 6. 圖鑑站（`web/`）原則

- **視覺語言**：胡桃木＋黃銅＋羊皮紙配色（參考音樂歌單設計），禁止深色科技預設風、AI 儀表板 KPI 卡與品名內 emoji。
- **資料一致性**：配方／物品數量共用單一資料來源，避免 `NaN`／`undefined`／通用佔位文案；材質清單 `src/main/resources/planner-web-catalog-ids.txt` 應與圖鑑資料同步。
- **部署**：推送至 `main` 且異動 `web/`、`src/main/java/com/kubryan/sfutilitybridge/**`、`src/main/resources/**`、`resourcepack/**`、`fishing-textures/**`、`sfu_structures_datapack_phase1/**` 時，GitHub Actions 會自動部署 GitHub Pages。

## 7. 模組與進度快照（2026-12-31）

### 核心模組群（依實際套件盤點）
- **基建與介面**：`config/`、`database/`、`module/`、`service/`、`provider/`、`command/`、`cooldown/`、`input/`、`listener/`、`manager/`、`gui/`、`bedrock/`、`hud/`、`food/`、`lore/`、`preferences/`、`ranking/`、`resourcepack/`、`system/`、`cleanup/`、`afk/`、`chat/`、`discord/`、`quiz/`、`mcmmo/`。
- **傳送、探索與領地**：`teleport/`、`tpa/`、`waypoint/`、`signwaypoint/`、`portal/`、`soul/`、`nether/`、`compass/`、`land/`、`squad/`、`vehicle/`、`cableway/`。
- **生存便利與裝飾**：`chop/`、`mining/`、`leafdecay/`、`harvest/`、`restock/`、`sort/`、`filter/`、`durability/`、`tool/`、`alchemy/`、`anvil/`、`beehive/`、`copper/`、`door/`、`decor/`、`leash/`、`naming/`、`phantom/`、`placement/`、`pose/`、`shulker/`、`wool/`、`workbench/`、`villager/`、`xp/`、`backpack/`。
- **Slimefun 整合與工業擴充**：`slimefun/`、`research/`、`quest/`、`tutorial/`、`planner/`、`multiblock/`、`debugstick/`、`storage/`、`logistics/`、`cardboard/`、`chunkloader/`、`chunkdestroyer/`、`farm/`、`flux/`、`kinetic/`、`crusher/`、`modular/`、`inscription/`、`slimeae/`、`jei/`、`fishing/`、`gourmet/`、`music/`。

### 近期已完成里程碑
- **村民交易無縫刷新（`/vt`）**（`93320e4`）：純伺服器端類 Trade Cycling 系統——Java 交易視窗按 `F` 刷新、`MerchantView` 動態標題列提示與 3 秒冷卻倒數、村民背包第 9 格綠寶石一鍵刷新、個人關注附魔（最多 5 項、無價格上限）與 8 秒二次確認防刷過頭保護、基岩 Floodgate 表單與 `VillagerTradeCatalogTest`。
- **圖鑑站視覺精修與真實材質**（`c4076a0`、`864385b`、`773e18f`）：胡桃木＋黃銅＋羊皮紙配色、統一圖示框與去標籤噪音、結構藍圖真實方塊材質與等角示意、配方樹連線、桌機／手機響應式驗證並部署至 GitHub Pages。
- **配方規劃器 × 網頁圖鑑連動**（`3255f79`、`d8a4d84`）：Java／基岩雙端購物車產生規劃連結並自動於圖鑑站解碼載入，內建官方圖鑑網址預設值。
- **儲存效能優化**（`705b3b9`）：降低 SSD 寫入放大（60s 機器自動存檔、30s 漏斗 PDC 寫回、SQLite RAM `temp_store`/WAL 上限、DB 錯誤節流）。

### 待確認／設計中文件
- [SFUtilityBridge-visual-conveyor-design.md](./SFUtilityBridge-visual-conveyor-design.md) — CargoNet 純視覺 3D 輸送帶設計定稿，待排程實作。
- [SFUtilityBridge-music-playlists-design.md](./SFUtilityBridge-music-playlists-design.md) — 音樂歌單與復古木質視覺改版規格書（檢視實作／資源包進度後結案）。
- [SFUtilityBridge-planner-web-bridge-design.md](./SFUtilityBridge-planner-web-bridge-design.md) — 規劃器網頁連動設計文件 v2（核心已上線，待實機確認後結案）。
