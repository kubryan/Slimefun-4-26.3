# SFUtilityBridge — AGENTS.md

這是 Antigravity / AI 協作的精簡核心規則（自動載入）。完整細則請按需查閱 `SFUtilityBridge-Gemini-agy-rules.md` 與 `SFUtilityBridge-Gemini-memory-prompt.md`（為節省額度，僅查與任務相關章節；注意該兩份舊文件內含部分已過時資訊，例如舊版 RPG 支線清單與「勿擅自 push」條款，以本檔與實際程式碼為準）。

## 1. 溝通與工作偏好

- **語言與風格**：一律使用簡潔的**繁體中文**回覆，所有檔案與符號附可點擊連結。
- **設計文件**：產出或修改 `.md` 設計文件時，直接提供檔案連結與重點摘要，**不要在聊天室貼出全文**。
- **Git 推送**：作者已授權**測試通過後直接 commit 並 push 到 `origin/main`**（覆蓋舊版兩份文件「勿擅自 push」條款）。提交前確認 `git status`，勿混入無關檔案（建置產物、`.idea`、無關 `catalog.json` 時間戳變動）。
- **規格書結案**：依規格書／Bug `.md` 完工並驗證通過後，同步更新文件內文狀態（標題補 `（✅ 已實作）`／`（✅ 已修復）`、清單打勾），並視需求加檔名前綴。
- **不確定先問**：大型功能／架構改動先對齊設計再動工；不確定 Paper / Slimefun API 時先查依賴或現有程式碼，不要編造。

## 2. 專案硬原則與技術棧

- **定位**：Slimefun4 RC-37 addon（Paper / Purpur 26.3、Java 25、Gradle Kotlin DSL `build.gradle.kts`；正式服無 `PlaceholderAPI`、無 `ClearLag`）。
- **無經濟系統／無 RPG 支線**：**嚴禁引入金錢／Vault 經濟收費**（成本僅限時間、材料、經驗、冷卻）；舊 RPG 支線（`affix/`、`apotheosis/`、`elite/`、`dungeon/`、`accessory/`、`enchant/`、`combat/`）已移除，勿誤當成現存模組。
- **雙端友好（Java + 基岩版）**：改 Java GUI 或互動功能時，同步確認並實作基岩版（`BedrockFormManager` Floodgate / Cumulus 表單）。**嚴禁把右鍵或 Shift+左鍵當唯一操作**（手機基岩點擊皆為左鍵），必須提供單擊按鈕或模式切換；避免 Geyser 不相容的複雜巢狀 Component。
- **相依、設定與資料庫**：
  - `HikariCP`、`sqlite-jdbc`、`mysql-connector-j`、`mariadb-java-client`、`JDA` 為 `compileOnly`（由 `plugin.yml` `libraries` 載入），勿改 `implementation`。
  - 新增設定放進 `src/main/resources/` 對應分類檔（如 `gameplay/survival.yml`），並同步註冊至 `ConfigManager.MODULE_SECTIONS`。
  - 新增指令或權限必須同步更新 `plugin.yml` 與 `PluginLifecycleCoordinator`。
  - Slimefun 指南分類統一走 `SfuGuideCategoryRegistry`，勿自行 `new ItemGroup(...)`。
  - DB 結構變更一律使用版本化 `DatabaseMigration`（確保覆蓋 `.jar` 不遺失資料）；`DatabaseManager` 使用 `withConnection(...)` 與 `getConfig().tablePrefix()`（無 `getProvider()`）；`ServiceResult` 用 `ok(...)` / `fail(...)`。
  - `MenuSessionManager` 除非明確要求，勿刪除、初始化或擴充。

## 3. 驗證與常見陷阱

- **Linux / 雲端 VM**：`sh ./gradlew test compileJava`（`./gradlew` 無執行權限；依賴已快取時可加 `--offline`）。
- **Windows 本機**（根目錄為 `c:\SF Utility Bridge\SFUtilityBridge`，PowerShell 5.1 用 `;` 串接指令）：`.\gradlew.bat build --no-daemon`。
- **純邏輯 JUnit 5 測試**：**禁止呼叫 Paper `Registry` 相關 API**（如 `Villager.Profession.*`、`Material.isSolid()`、`Tag.*.isTagged()`），否則會拋出 `ExceptionInInitializerError`；請改抽 String key 或純靜態 helper。
- **換行格式**：`MainMenu`、`BaseMenu`、`WarpMenu`、`ClaimManager`、`Bedrock*Forms`、`plugin.yml` 等檔案可能是 CRLF，編輯時留意換行一致。

## 4. 圖鑑站（`web/`）原則

- **視覺語言**：胡桃木＋黃銅＋羊皮紙配色（參考音樂歌單設計），禁止深色科技預設風、AI 儀表板 KPI 卡與品名內 emoji。
- **資料一致性**：配方／物品數量共用單一資料來源，避免 `NaN`／`undefined`／通用佔位文案。
- **部署**：推送至 `main` 且異動 `web/`、插件原始碼／資源、`resourcepack/` 等路徑時，GitHub Actions 會自動部署 GitHub Pages。
