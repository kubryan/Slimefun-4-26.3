# SFUtilityBridge Gemini 記憶提示詞

你正在協助開發 Minecraft 伺服器插件 **SFUtilityBridge**。請先理解以下專案背景、既有架構與已完成功能，再處理我接下來貼上的程式碼與問題。不要在未確認既有實作前重寫整個系統，也不要重做已經完成的功能。

## 1. 專案基本資訊

- 專案名稱：SFUtilityBridge（主類別 `com.kubryan.sfutilitybridge.SFUtilityBridge`）
- 工作區：`c:\SF Utility Bridge\untitled`（GitHub repo：`kubryan/Slimefun-4-26.3`）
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
  - `gameplay/`：`survival.yml`、`land.yml`、`storage.yml`、`teleport.yml`
  - `content/`：`quests.yml`、`tutorial.yml`、`quiz.yml` 等內容資料
- **統一資料庫層**（`database/`：`DatabaseManager`、`AbstractRepository`、`MigrationRunner`）：
  - 支援 SQLite / MySQL / MariaDB，失敗時優雅降級本地 YAML。
  - 所有結構變更必須使用版本化 `DatabaseMigration`，覆蓋 `.jar` 更新時絕不遺失既有玩家資料。

## 5. 目前已完成並驗證通過的核心系統總覽

以下系統皆已實作並通過編譯與測試，除非明確要求修改，否則不要重做：

### 5.1 入口、終端與個人總控
- **Slimefun 指南入口**（`SlimefunRegistry`）：實用橋接終端（tier -100）、SFU 任務書（tier -99）、多方塊工程系統（-96）、SFU 生存調試棒（-95）、自動化農牧系統（-94）、SFU 特殊附魔卷軸（-93）、簡易儲物網路與區塊加載器等。
- **Java 主選單 & 基岩版原生表單**（`MainMenu`、`BedrockFormManager`、`ConvenienceGuideMenu`）：含蹲下+F 快捷開啟、玩家資訊頭顱動態顯示、世界便利功能總覽（8 大互動功能說明）。
- **個人功能總控面板**（`preferences/`：`PlayerPreferencesManager`、`PreferencesRepository`、`PlayerPreferencesMenu` + 基岩單頁 `CustomForm`）：單頁整合 14 項個人開關，自動同步寫入 `player_preferences` 資料表，支援 `/sfbridge prefs`。

### 5.2 傳送、探索與領地
- **家園 / TPA / 公開地標 Warp / 返回 Back / RTP**：全數支援 **歸航無縫傳送動畫**（`HomeTeleportAnimationManager`，含礦洞防卡與基岩優化）與 Java／基岩單擊刪除模式。
- **個人探索路徑點擴充**（`waypoint/`）：支援手動座標＋選世界、好友私密分享邀請、跨世界自動重算、羅盤 ActionBar 導航。
- **靈魂出竅**（`soul/`：`/soul`）：旁觀探索與安全回魂，關服／重啟自動還原。
- **地獄上層基岩穿透**（`nether/NetherRoofPassManager`）：僅限地獄 Y=123~127 基岩，蹲下+右鍵上頂、蹲下+左鍵尋安全落點回下方（相容栓繩與 Geyser `nether-roof-workaround`）。
- **完整領地系統**（`land/`）：對齊 Residence 擴充至 **50 項 Flags**（含 `door`/`button`/`lever`/`anvil`/`beacon`/`trade`/`shear`/`leash`/`riding`/`hook`/`ignite`/`ender-pearl`/`chorus-fruit`/`phantom-spawn`/`mob-grief`/`damage`/`fall-damage`/`hunger`/`keep-inventory`/`keep-exp`/`leaf-decay`/`ice-form`/`ice-melt`/`snow-trail`/`spread` 及 Slimefun 專用旗標），支援 Residence 風格 `/land expand`（含好友額度協助擴充）、Slimefun `ProtectionManager` 延遲註冊防護、圈地工具防免費挖礦／打怪。

### 5.3 生存便利與世界互動
- **基本生存優化**：連鎖砍樹（`chop/`）、連鎖挖礦（`mining/`）、樹葉快速腐爛（`leafdecay/`）、右鍵收割＋不掉種子開關（`harvest/`）、快捷欄自動補貨（`restock/`）、自動整理（`sort/`）、隨身雜物過濾（`filter/`）、工具耐久防爆與頭飾防誤戴（`durability/`）。
- **自動切換效率最高工具**（`tool/`：`/bt`）：使用 Paper 原生 `getDestroySpeed(item, true)` 與 `isPreferredTool`，同速絲綢／時運不亂換、跳過 1 耐久瀕危工具。
- **生物特化命名**（`naming/`）：命名牌含 `nd`、`ned`、`natk`、`nbr`、`silent`、`nmove`（獨立詞／符號邊界防誤觸、移出領地自動失效、改名自動還原、`nmove` 保留重力與水流）。
- **銅塊氧還**（`copper/`）：手持原版任一斧頭蹲下+左鍵一階氧化、蹲下+右鍵一階還原；保護已上蠟銅塊與非空銅箱、雙格銅門上下同步。
- **蜂箱資訊**（`beehive/`）：空手蹲下+右鍵開啟 27 格唯讀介面（蜜蜂數、蜂蜜等級、營火安撫、出口暢通、花朵座標）；絲綢挖掘自動附加 Lore。
- **夜魅控制**（`phantom/`：`/pt toggle`、`/pt info`）：個人開關＋領地 `phantom-spawn` Flag 雙重控制。
- **鐵砧懲罰查詢與突破 40 級上限**（`anvil/`：`/rct`）：查詢懲罰等級與操作次數，並透過 `AnvilView` 解除原版「太貴了！」上限（設定檔可選封頂 39 級或真實等級＋ActionBar 提示）。
- **栓繩優化**（`leash/`）：可拴村民與更多友善生物、隨玩家傳送、防拉斷。
- **村民背包檢視／編輯器**（`villager/`）：Shift+右鍵村民開啟 9 格安全介面（單人鎖定、即時回寫、領地與 NPC 防護）。
- **快速開啟黏液背包**（`backpack/`：`/sfbridge bp`）：免放快捷欄直接開啟（單個直開、多個選單）。

### 5.4 Slimefun 自訂系統與機器
- **SFU 任務書**（`quest/`）：順序主線＋自由支線，經驗與開荒物資獎勵。
- **遊戲內 Slimefun 新手教學**（`tutorial/`）：Paper 26.x Dialog API（`.pause(false).afterAction(CLOSE)`）＋基岩原生表單，12 章主線＋7 大擴充＋SFU 附錄。
- **製作材料規劃器與進度 HUD**（`planner/` + `hud/SidebarInfoManager`）：直接／基礎材料計算、智慧扣除背包中間產物、釘選至側邊欄即時追蹤完成度。
- **簡易儲物網路**（`storage/`，仿 Tom's Storage，免電力）：已全面強化防吃物安全（禁止界伏盒套娃、逐格 `setItem` 寫入、領取／批量合成先算背包容量不丟地上、一鍵存入保護背包／界伏盒／無線終端／圈地工具、BFS 跨領地逐格權限過濾、過濾非滑鼠誤觸按鍵）。
- **區塊加載器 & 進階區塊加載器**（`chunkloader/`）：SQLite/MySQL 持久化與管理介面。
- **多方塊結構基底框架＋3D 實體投影**（`multiblock/`）：`AbstractSFUMultiblock`、四向旋轉驗證、診斷板手與 MEK 風格快速拆卸板手（`SFU_DISMANTLE_WRENCH`）、逐層藍圖目錄，以及 **3D `BlockDisplay` 私人投影**（缺漏水藍框、錯位紅框＋紅粒子、Shift+左鍵旋轉、蓋完自動關閉）。
- **自動化農牧系統**（`farm/`，6 台機器共用分類、免電力、工具槽不耗耐久但吃附魔、旁貼箱子優先輸出）：
  1. 農場管理器（封閉柵欄繁殖＋超量擊殺＋經驗儲槽）
  2. 農田管理器（9×9、Y-2~Y+1 收割補種＋不收種子開關）
  3. 牧場採集機（雙模式共用圍欄／上下疊放／9×9，剪羊毛／擠奶／採蜜／撿蛋鱗片）
  4. 林業管理器（9×9、向上 40 格含大雲杉全砍＋2×2 全補種樹苗）
  5. 溫室灑水器（9×9 自動耕地保濕＋催熟＋骨粉加倍）
  6. 自動漁網（3×3 水源自動釣魚＋經驗儲槽）
- **SFU 特殊附魔卷軸**（`enchant/`）：魔法工作台合成初階／高階附魔卷軸，右鍵抽取 13 種原創特殊附魔書（11 正面＋2 紅字詛咒），完整整合鐵砧合書升等／敲裝、砂輪洗魔保留詛咒與附魔台衝突過濾。
- **SFU 生存調試棒**（`debugstick/`）：防刷物白名單建築外觀微調工具，支援基岩表單。

### 5.5 社交、HUD、系統與工程基建
- **聊天室物品／背包展示**（`chat/`）：輸入 `[item]`/`[inv]` 顯示懸停卡片或 2 分鐘唯讀背包快照，並同步轉發精簡摘要至 Discord。
- **HUD 與提示**：Jade 頂部方塊資訊（含多方塊結構辨識）、模組化側邊欄（含材料規劃進度、基岩真實 Ping）、食物飽食度 Lore。
- **Discord 雙向橋接**（`discord/`）、**附加資源包推送**（`pack/`）、**軍械快問快答**（`quiz/`）、**定時重啟管理**（`system/AutoRestartManager`，若使用 Crafty Controller 建議交由面板排程執行）。
- **`BridgeModule` 分模組熱重載**（`module/`）：`/sfbridge reload <模組>` 單獨重載指定子系統。
- **JUnit 5 自動化測試**（`src/test/java`）：涵蓋 `MigrationRunner`（記憶體內 SQLite）、`FlagResolver`、`MultiblockRotation`、`SpecialNamingTag`、`AnvilPenaltyMath`、`ModuleRegistry`。
