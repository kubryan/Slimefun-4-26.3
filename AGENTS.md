# SFUtilityBridge — AGENTS.md

> 最後更新：**2027-01-02**｜此檔為**精簡常駐規則**（Antigravity 自動載入，目標維持 **≤ 8 KB**，**禁止堆疊歷史紀錄**）。  
> 完整模組盤點、里程碑與待辦清單見 [PROJECT_STATUS.md](./PROJECT_STATUS.md)（按需查閱，不常駐載入）。

## 1. 溝通、推送與文件同步規則（必遵守）

- **語言與風格**：一律使用簡潔的**繁體中文**回覆，所有檔案與符號附可點擊連結。
- **設計文件**：產出或修改 `.md` 設計文件時，直接提供檔案連結與重點摘要，**不要在聊天室貼出全文**。
- **Git 推送**：作者已授權**測試通過後直接 commit 並 push 到 `origin/main`**。提交前確認 `git status`，勿混入無關檔案（建置產物、`.idea`、無關 `catalog.json` 時間戳變動）或任何受版權保護的曲檔（`*.nbs`／`*.mp3`／`*.ogg`／`local-music/`）。
- **資源包自動推送**：凡新增或修改 `resourcepack/` 材質／模型時，作者已授權自動遞增 `resourcepack/bedrock/manifest.json` 版本、執行 `resourcepack/build-pack.ps1` 打包、以 `gh release create pack-v<N>` 直接推送至 `kubryan/Slimefun-4-26.3` Releases（附 `SFUtilityBridge-Pack.zip`、`SFUtilityBridge-Pack-Bedrock.mcpack`、`sfutilitybridge_mappings.json`），並同步更新 `src/main/resources/config.yml` 的 `resource-pack.url` 與 `sha1`。
- **強制同步更新進度（防膨脹）**：
  - 每次完成功能新增、重大修改、修復或架構變更並驗證通過後，**必須同步更新 [PROJECT_STATUS.md](./PROJECT_STATUS.md)**（更新「最後更新」日期、模組狀態與里程碑；舊細目適時收合，歷史細節交給 `git log`）。
  - 本檔 `AGENTS.md` 僅在**規則、架構硬原則、建置方式或關鍵踩雷變更時**才更新，不附加每次 commit 的流水帳。
  - 若任務依據某份規格書／Bug `.md`，同步更新該文件狀態（標題補 `（✅ 已實作）`／`（✅ 已修復）`、清單打勾）。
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
- **主選單分類與純視覺降級**：`MainMenu` 採 7 大分類（`1–7`：傳送／生存與領地／黏液科技／生活與裝潢／進度與排行／個人設定／帳號與系統，Java／基岩同步；傢俱、音樂、光源、傳送動畫與選單主題歸「生活與裝潢」）。任何使用附加材質包 Bitmap Font／`item_model` 的 Java GUI 必須嚴格以 `ResourcePackManager.hasLoadedPack(player)` 判定並提供無材質包降級，避免被黏液科技主包誤判產生 `□□□` 亂碼。
- **禁忌區域**：`MenuSessionManager` 除非明確要求，勿刪除、初始化或擴充。
- **換行格式**：`MainMenu`、`BaseMenu`、`WarpMenu`、`ClaimManager`、`Bedrock*Forms`、`plugin.yml` 等檔案可能是 CRLF，編輯時留意換行一致。

## 5. 建置與測試指令

- **Linux / 雲端 VM**：`sh ./gradlew test compileJava`（`./gradlew` 無執行權限；依賴已快取時可加 `--offline`）。
- **Windows 本機**（根目錄 `c:\SF Utility Bridge\SFUtilityBridge`，PowerShell 5.1 用 `;` 串接指令）：`.\gradlew.bat build --no-daemon`。
- **純邏輯 JUnit 5 測試**（不引入 Mockito/ByteBuddy）：**禁止呼叫 Paper `Registry` 相關 API**（如 `Villager.Profession.*`、`Material.isSolid()`、`Tag.*.isTagged()`），否則會拋出 `ExceptionInInitializerError`；請改抽 String key 或純靜態 helper。

## 6. 圖鑑站（`web/`）原則

- **視覺語言**：胡桃木＋黃銅＋羊皮紙配色（參考音樂歌單設計），禁止深色科技預設風、AI 儀表板 KPI 卡與品名內 emoji。
- **資料一致性**：配方／物品數量共用單一資料來源，避免 `NaN`／`undefined`／通用佔位文案；材質清單 `src/main/resources/planner-web-catalog-ids.txt` 應與圖鑑資料同步。
- **部署**：推送至 `main` 且異動 `web/`、`src/main/java/com/kubryan/sfutilitybridge/**`、`src/main/resources/**`、`resourcepack/**`、`fishing-textures/**`、`sfu_structures_datapack_phase1/**` 時，GitHub Actions 會自動部署 GitHub Pages。
