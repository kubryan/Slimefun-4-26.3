# SFUtilityBridge — AGENTS.md

這是 Antigravity / AI 協作的精簡核心規則（自動載入）。完整模組清單、資安與執行緒細則請按需查閱 `SFUtilityBridge-Gemini-agy-rules.md`（為節省上下文額度，不需每次全文讀入，僅查與任務相關章節）。

## 1. 溝通與工作偏好

- **語言與風格**：一律使用簡潔的**繁體中文**回覆，所有檔案與符號附可點擊連結。
- **設計文件**：產出或修改 `.md` 設計文件時，直接提供檔案連結與重點摘要，**不要在聊天室貼出全文**。
- **Git 推送**：作者已授權**測試通過後直接 commit 並 push 到 `origin/main`**（此偏好覆蓋舊版 `SFUtilityBridge-Gemini-agy-rules.md` 第 7.4 節的「勿擅自 push」）。提交前確認 `git status`，勿混入無關檔案（例如建置產物、`.idea`、無關的 `catalog.json` 時間戳變動）。
- **規格書結案**：依規格書／Bug `.md` 完工並驗證通過後，同步更新文件內文狀態與勾選。
- **不確定先問**：大型功能／架構改動先對齊設計再動工；不確定 Paper / Slimefun API 時先查依賴或現有程式碼，不要編造。

## 2. 專案硬原則與技術棧

- **定位**：Slimefun4 RC-37 addon（Paper / Purpur 26.3、Java 25、Gradle Kotlin DSL `build.gradle.kts`）。
- **無經濟系統**：**嚴禁引入金錢／Vault 經濟收費**；成本僅限遊戲時間、材料、經驗或冷卻。
- **雙端友好（Java + 基岩版）**：改 Java GUI 或互動功能時，同步確認並實作基岩版（Floodgate / Cumulus 表單或免右鍵／免左鍵操作路徑）。
- **相依與設定**：
  - `HikariCP`、`sqlite-jdbc`、`mysql-connector-j`、`mariadb-java-client`、`JDA` 為 `compileOnly`（由 `plugin.yml` `libraries` 載入），勿改 `implementation`。
  - 新增設定放進 `src/main/resources/` 對應分類檔（如 `gameplay/survival.yml`），並同步註冊至 `ConfigManager.MODULE_SECTIONS`。
  - 新增指令或權限必須同步更新 `plugin.yml` 與 `PluginLifecycleCoordinator`。
  - `MenuSessionManager` 除非明確要求，勿刪除、初始化或擴充。

## 3. 驗證與建置指令

- **Linux / 雲端 VM**：`sh ./gradlew test compileJava`（`./gradlew` 無執行權限；依賴已快取時可加 `--offline`）。
- **Windows 本機**：`.\gradlew.bat build --no-daemon`。
- **純邏輯 JUnit 5 測試**：**禁止呼叫 Paper `Registry` 相關 API**（如 `Villager.Profession.*`、`Material.isSolid()`、`Tag.*.isTagged()`），否則會拋出 `ExceptionInInitializerError`；請改抽 String key 或純靜態 helper。

## 4. 圖鑑站（`web/`）原則

- **視覺語言**：胡桃木＋黃銅＋羊皮紙配色（參考音樂歌單設計），禁止深色科技預設風、AI 儀表板 KPI 卡與品名內 emoji。
- **資料一致性**：配方／物品數量共用單一資料來源，避免 `NaN`／`undefined`／通用佔位文案。
- **部署**：推送至 `main` 且異動 `web/`、插件原始碼／資源、`resourcepack/` 等路徑時，GitHub Actions 會自動部署 GitHub Pages。
