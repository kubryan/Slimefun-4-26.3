# SFUtilityBridge Gemini 記憶提示詞

你正在協助開發 Minecraft 伺服器插件 **SFUtilityBridge**。請先理解以下專案背景、既有架構與已完成功能，再處理我接下來貼上的程式碼與問題。不要在未確認既有實作前重寫整個系統，也不要重做已經完成的功能。

## 1. 專案基本資訊

- 專案名稱：SFUtilityBridge（主類別 `com.kubryan.sfutilitybridge.SFUtilityBridge`）
- 工作區：`c:\SF Utility Bridge\SFUtilityBridge`（**注意**：外層 `c:\SF Utility Bridge` 無 Gradle 原始碼根目錄，建置與測試一律在 `SFUtilityBridge` 內執行；GitHub repo：`kubryan/Slimefun-4-26.3`）
- 最後更新：2026-12-19
- 伺服器核心：Purpur 26.3（支援 Geyser / Floodgate 基岩版跨平台連線，託管面板為 Crafty Controller）
- Java：25；建置工具：Gradle Kotlin DSL（`build.gradle.kts`，已整合 JUnit 5 自動化測試）
- API：Paper API `26.3.build.+`、Adventure Component、Slimefun4 `RC-37`
- 依賴與整合：
  - 硬依賴：`Slimefun`
  - 軟依賴：`Essentials`、`LuckPerms`、`floodgate`、`Geyser-Spigot`、`SlimeHUD`、`Networks`
  - 執行期函式庫（`plugin.yml` `libraries`）：HikariCP 7.1.0、sqlite-jdbc 3.55.0.0、mysql-connector-j、mariadb-java-client、JDA 6.7.0
- 重要原則：**本伺服器不加入任何金錢／Vault 經濟功能**（「談錢傷感情」）。

## 2. 開發與輸出規則

1. 修改前先檢查既有程式碼、架構、依賴與呼叫關係，理解問題根源後再提出修改。
2. 優先最小修改並保持與既有系統相容，不要為了修一個問題重寫無關模組。
3. 不要使用省略號、偽程式碼或只給片段提示；一般修改提供需要修正方法的完整代碼。
4. 只有在我明確要求完整檔案，或新增檔案／修改範圍大到無法用完整方法清楚交付時，才提供完整檔案。
5. 若資訊不足，先指出缺少哪個檔案或哪段設定，不要捏造類別、方法、API 或欄位。
6. 未經我明確要求，不要執行 `git commit` 或 `git push`。
7. 每次改完程式碼後執行 `.\gradlew.bat build --no-daemon`（同時驗證編譯、JUnit 5 測試與 JAR 打包），並以繁體中文簡潔回報改動檔案、原因與編譯結果。
8. 依 repo 內的 `SFUtilityBridge-Gemini-agy-rules.md` 流程工作，不執行 Claude Code 專用指令。

## 3. 基岩版與觸控體驗原則

- 手機基岩版玩家在箱子 GUI 中的點擊通常只會被辨識為左鍵；**嚴禁把右鍵或 Shift+左鍵作為唯一操作方式**。
- 刪除、切換模式、領取數量、放入合成格等操作，必須提供單擊按鈕或模式切換開關。
- 電腦版右鍵／Shift 快捷操作可保留為附加快捷方式，但不可取代單擊操作。
- 所有重要功能需同時提供 **Java 版箱子 GUI** 與 **基岩版 Floodgate／Cumulus 原生表單**（`BedrockFormManager`），並透過 `PlayerPingResolver` 解析基岩版真實延遲。
- 避免對 Geyser 產生不相容的複雜巢狀 Component，必要時提供粒子等視覺輔助（如 3D 藍圖投影同步補上紅／藍粒子）。

## 4. 設定結構與資料庫保存原則

- **設定檔 4 大分類結構**（由 `ConfigManager` 管理並於 `SFUtilityBridge#getConfig()` 合併檢視，自動遷移舊版根目錄設定）：
  - 根目錄：`config.yml`（核心開關、資料庫、Slimefun 指南入口等）
  - `system/`：系統、資料庫、Discord、自動重啟、資源包等設定
  - `ui/`：GUI、訊息、HUD、記分板等設定
  - `gameplay/`：`survival.yml`、`land.yml`、`storage.yml`、`teleport.yml`、`affix.yml`、`apotheosis-expansion.yml`、`elite.yml`、`dungeon.yml`、`fishing.yml`、`accessories.yml`、`portal.yml`（共 11 檔）
  - `content/`：`quests.yml`、`tutorial.yml`、`quiz.yml` 等內容資料
- **統一資料庫層**（`database/`：`DatabaseManager`、`AbstractRepository`、`MigrationRunner`）：
  - 支援 SQLite / MySQL / MariaDB，失敗時優雅降級本地 YAML。
  - 所有結構變更必須使用版本化 `DatabaseMigration`，覆蓋 `.jar` 更新時絕不遺失既有玩家資料。

## 5. 目前已完成並驗證通過的核心系統總覽

以下系統皆已實作並通過編譯與測試，除非明確要求修改，否則不要重做：

### 5.1 入口、終端與個人總控
- **Slimefun 指南入口**（`slimefun/SfuGuideCategoryRegistry` + `SlimefunRegistry`）：指南書首頁僅保留 3 格——`-100` 實用橋接終端、`-99` SFU 任務書、`-98` SFUtilityBridge 擴充總覽（底下 5 大子分類：`LOGISTICS`、`TOOLS`、`FARMING`、`FISHING`、`GEAR`）。全專案已遷移完成，請勿再自行 `new ItemGroup(...)`。
- **Java 主選單 & 基岩版原生表單**（`MainMenu` 拆分為 `MainMenu`／`MainMenuCategoryRenderer`／`MainMenuClickRouter`、`BedrockFormManager`、`ConvenienceGuideMenu`）：含蹲下+F 快捷開啟、玩家資訊頭顱動態顯示、世界便利功能總覽。
- **共用圖示與重設位置 UI**：`GenericIconPickerMenu`、`GenericRelocateConfirmMenu`、`BedrockFormSupport.openIconPickerForm(...)`，已統一套用於家園、地標（Warp）、探索路徑點（Waypoint）與領地（Land）。
- **個人功能總控面板**（`preferences/`：`PlayerPreferencesManager`、`PreferencesRepository`、`PlayerPreferencesMenu` + 基岩單頁 `CustomForm`）：單頁整合個人開關，自動同步寫入 `player_preferences` 資料表，支援 `/sfbridge prefs`。

### 5.2 傳送、探索與領地
- **家園 / TPA / 公開地標 Warp / 返回 Back / RTP / `/top`**：全數支援 **歸航無縫傳送動畫**（`HomeTeleportAnimationManager`，含多主題傳送裂隙、礦洞防卡與基岩優化）與 Java／基岩單擊刪除模式。無參數 `/home`、`/homes`、`/warp`、`/warps` 會直開對應 GUI（基岩自動分流表單）。
- **跨維度傳送門網路**（`portal/`，`gameplay/portal.yml` 預設 `enabled: false` 待實機 P0）：`SFU_PORTAL_FRAME`／`CORE`、1×2～15×15、`BlockDisplay` 16 色同步、SQLite/MySQL/YAML 雙層持久化、寵物與栓繩生物同步傳送、`BedrockPortalForms`。
- **個人探索路徑點擴充**（`waypoint/`）：支援手動座標＋選世界、自訂圖示／重設位置、好友私密分享邀請、跨世界自動重算、羅盤 ActionBar 導航。
- **靈魂出竅**（`soul/`：`/soul`）：旁觀探索與安全回魂，支援**雙擊潛行（400ms 視窗）**與**點擊／附身自己假人**快速回魂，關服／重啟自動還原。
- **地獄上層基岩穿透**（`nether/NetherRoofPassManager`）：僅限地獄 Y=123~127 基岩，蹲下+右鍵上頂、蹲下+左鍵尋安全落點回下方。
- **完整領地系統**（`land/`）：
  - 對齊 Residence 共 **63 項 Flags**（含 `SPECIAL_SPAWN` 刷怪籠/珍珠終界蟎獨立控制、`SHOOT`、`ELYTRA`、`PRESSURE`、`DIODE`、`MOB_ENTRY`、`WITHER_SPAWN`、`DRY_UP`、`MOB_KILLING`、`ANVIL_BREAK`、`HEALING`、`FEED`、`ITEM_DURABILITY` 及 Slimefun 4 項專用旗標）。
  - Land v2 Phase 1 已完成：硬擋 `sfb_dungeon`、`ClaimMetadataCodec`（進出訊息／頻道／自訂傳送點／公開／描述／封鎖／圖示）、`LandFlagPreset` 四大範本（`home`/`shop`/`coop`/`afk`）、`/land preset|setmsg|setspawn|tp|public|kick|ban|unban|banlist` 與雙端 UI。
  - 領地保護：支援 Residence 風格 `/land expand`（好友額度協擴）、Slimefun `ProtectionManager` 延遲註冊防護、圈地工具防免費挖礦／打怪。

### 5.3 生存便利與世界互動
- **基本生存優化**：連鎖砍樹（`chop/`）、連鎖挖礦（`mining/`）、**樹葉快速腐爛**（`leafdecay/`：26 鄰格種子 BFS、距離重試 5 次、Slimefun `_SAPLING`/`_LEAVES`/`_LEAF`/`_BUSH`/`_TREE` 辨識、生長樹苗樹葉無鄰近原木時放行 `persistent`、事件後清方塊防浮空）、右鍵收割＋不掉種子（`harvest/`）、快捷欄自動補貨（`restock/`）、自動整理（`sort/`）、隨身雜物過濾（`filter/`）、工具耐久防爆與頭飾防誤戴（`durability/`）。
- **靈魂火焰世界內轉化**（`alchemy/SoulFireAlchemyManager`）：已修正 `SOUL_SAND` 碰撞箱 `0.875` 導致 `dy=+1` 偵測不到上方 `SOUL_FIRE` 而燒毀物品的 Bug。
- **自動切換效率最高工具**（`tool/`：`/bt`）、**生物特化命名**（`naming/`）、**銅塊氧還**（`copper/`）、**蜂箱資訊**（`beehive/`）、**夜魅控制**（`phantom/`：`/pt`）、**鐵砧懲罰查詢與突破 40 級上限**（`anvil/`：`/rct`）、**栓繩優化**（`leash/`）、**村民背包檢視／編輯器**（`villager/`）、**快速開啟黏液背包**（`backpack/`：`/sfbridge bp`）。

### 5.4 Slimefun 自訂系統、裝備養成與玩法擴充
- **SFU 任務書**（`quest/`）、**遊戲內 Slimefun 新手教學**（`tutorial/`）、**製作材料規劃器與進度 HUD**（`planner/` + `hud/SidebarInfoManager`）。
- **簡易儲物網路**（`storage/`，免電力，全面防吃物與禁界伏盒套娃）、**區塊加載器**（`chunkloader/`）、**多方塊結構框架＋3D 投影**（`multiblock/`）、**自動化農牧系統**（`farm/`，6 台機器）、**SFU 生存調試棒**（`debugstick/`）。
- **SFU 特殊附魔卷軸**（`enchant/`）：13 種原創特殊附魔（11 正面＋2 詛咒），維持既有設計上限。
- **裝備詞綴、寶石與拆解循環**（`affix/`）：
  - **詞綴重鑄台**（`SFU_AFFIX_REFORGE_TABLE`）、**寶石鑲嵌台**（`SFU_AFFIX_SOCKET_TABLE`）、**詞綴拆解台**（`SFU_AFFIX_SALVAGE_TABLE`，安全兩段式＋自動退回已鑲嵌寶石＋寶石拆粉＋4 合 1 精華升階）。
  - 簡化 3 階詞綴材料（`AffixEssenceTier`：`LOW` 凡品碎屑／`MID` 秘法結晶／`HIGH` 神話餘燼，無隨機 UUID 可堆疊）；檔位 1 保留純青金石＋經驗讓原版裝可直接起步。
  - 多來源取得（`AffixSourceListener`、`gameplay/affix.yml` `sources`）：附魔台覺醒 `20%–50%`、工作台／鍛造台 `12%`、一般敵對怪 `5%`（+1%/世界階級）掉凡品碎屑＋`3%` 掉低階詞綴裝（排除刷怪籠／菁英／小怪）、生態釣魚 `5%` 詞綴裝/寶石。
- **Apotheosis 擴充**（`apotheosis/`，`gameplay/apotheosis-expansion.yml`）：
  - 刷怪籠改造（限領地內放置）、寶石粉鐵砧砸碎、個人化戰利品箱、野外流氓刷怪籠。
  - 附魔台三屬性（力量／奧秘／穩定）＋ **突破原版附魔上限**（`OverCapEnchantCalculator` + `OverCapAnvilListener`：預設 `extra-levels: 2`、`hard-max-level: 8`、自動排除單級附魔；附魔台力量≥40 且花費≥35 時 `10%–35%` 突破 `+1` 級；鐵砧支援書+書／裝備+書／裝備+裝備保留與合併，每超 1 級額外 `+10` 經驗等級）。
- **菁英怪與世界階級**（`elite/`）：**領地內禁止自然生成／轉換菁英怪**；排除改造／流氓刷怪籠與召喚小怪。
- **地牢副本系統**（`dungeon/`）：Boss 戰與通關寶箱必掉 1 件詞綴裝 + 1 顆寶石（`rarityBias` 已修正為 `1.2 + bonus * 0.6`）。
- **生態釣魚與圖鑑**（`fishing/`）：37 種魚、5 階釣竿與 12 種模組、額外 `5%` 詞綴裝/寶石秘寶。
- **飾品欄系統**（`accessory/`）：`/acc` 與重複寶物分解寶石粉。

### 5.5 社交、HUD、系統與工程基建
- **聊天室物品／背包展示**（`chat/`）、**Discord 雙向橋接**（`discord/`）、**附加資源包推送**（`resourcepack/`，最新 Release **`pack-v4`** / SHA-1 `2903304f34b20cca5dc16d9d458aaea4e81fa399`）、**軍械快問快答**（`quiz/`）、**定時重啟管理**（`system/AutoRestartManager`）。
- **HUD 與提示**：Jade 頂部方塊資訊、模組化側邊欄（含 `ClearLagCountdownTracker` 時間窗防誤重置、基岩真實 Ping）、食物飽食度 Lore。
- **`BridgeModule` 分模組熱重載**（`module/`）與 **29 支 JUnit 5 單元測試**（`src/test/java`，無 Mockito；純邏輯測試勿觸碰 Paper `Registry`）。

## 6. 常見開發陷阱提醒（避免新對話踩雷）

1. **CRLF 換行**：`MainMenu`、`BaseMenu`、`WarpMenu`、`ClaimManager`、`Bedrock*Forms`、`plugin.yml` 等檔案為 CRLF，編輯時需注意換行一致。
2. **既有 API 名稱**：`ServiceResult.ok(...)` / `fail(...)`（非 `success`/`failure`）；`DatabaseManager` 使用 `withConnection(...)` 與 `getConfig().tablePrefix()`（無 `getProvider()`）；傳送動畫用 `plugin.getHomeTeleportAnimationManager()`。
3. **規格書自動結案規則**（`.agents/rules/spec-doc-completion.md`）：實作或修復規格／Bug `.md` 驗證通過後，自動於標題加上 `（✅ 已實作）`／`（✅ 已修復）`、勾選清單，並將檔名加上 `✅ 已實作 `／`✅ 已修復 ` 前綴。
4. **PowerShell 5.1**：指令串接用 `;` 勿用 `&&`/`||`；打包資源包使用 `powershell -ExecutionPolicy Bypass -File "resourcepack\build-pack.ps1"`。

## 7. 待實作／進行中清單（開新對話可接續）

- **Land System 2.0 Phase 2**（[SFUtilityBridge-land-v2-residence-spec.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/SFUtilityBridge-land-v2-residence-spec.md)）：領地轉讓、公開列表搜尋、1 層子領地（`subzone`）。
- **音樂系統基底 Phase 1**（[SFUtilityBridge-music-system-design.md](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/SFUtilityBridge-music-system-design.md)）：規格書已完成，待通知動工（混合 `.ogg`/`.nbs`/原版唱片引擎、預設靜默、預設開啟）。
- **野外結構**（`SFUtilityBridge-wild-structures-design.md` / `SFUtilityBridge-wild-structures-agy-tasks.md`）：尚未實作。
- **實機待確認**：正式服 `config.yml` `resource-pack` 更新至 `pack-v4`；`gameplay/portal.yml` 切換 `enabled: true` 跑 P0 實測。
