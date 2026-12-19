# SFUtilityBridge 開發規則（給 Gemini / agy）

開始寫程式前，請先完整讀完這份規則，並先閱讀與本次任務相關的現有檔案，不要只憑舊版 Bukkit / Spigot 經驗猜測 API。

## 1. 專案定位

- 專案名稱：SFUtilityBridge
- 這是 Slimefun4 的 addon，不是 Slimefun 本體，也不是要重寫 Slimefun。
- 核心目的：讓黏液科技玩家輕鬆度過前期，改善整體生存與跨平台（Java + 基岩版）玩家體驗。
- 設計取向：減少前期跑圖、找東西、背包塞滿、工具爆掉、繁瑣農牧與多方塊建造等挫折；不要破壞遊戲平衡、研究進度或伺服器管理規則。
- **不引入金錢／Vault 經濟機制**（「談錢傷感情」）：所有功能以遊戲時間、原版／Slimefun 材料、經驗點數或冷卻作為成本，不新增金錢收費。
- 主要功能群組：
  - **傳送與探索**：家園、TPA、公開地標（Warp）、返回（Back）、隨機傳送（RTP）、`/top` 直達頂層、跨維度傳送門網路（`portal/`）、歸航無縫傳送動畫（含多主題特效）、個人探索路徑點（含跨世界／好友分享／自訂圖示與重設位置同步至家園／地標／領地）、地獄上層基岩穿透、靈魂出竅（支援雙擊潛行與點擊假人回魂）。
  - **生存與領地**：領地系統（完整對齊 Residence **63 項 Flags**，含 `SPECIAL_SPAWN`／`SHOOT`／`ELYTRA`／`PRESSURE`／`DIODE`／`MOB_ENTRY`／`WITHER_SPAWN`／`DRY_UP`／`MOB_KILLING`／`ANVIL_BREAK`／`HEALING`／`FEED`／`ITEM_DURABILITY`、Land v2 Phase 1 進出訊息／範本／自訂傳送點／踢人黑名單、好友額度協助擴充、圈地工具防免費挖礦）、連鎖砍樹、連鎖挖礦、樹葉快速腐爛（支援 Slimefun／ExoticGarden 樹葉、26 鄰格種子 BFS 與距離重試）、右鍵收割（含不掉種子）、自動補貨、自動整理、自動切換最佳工具（`/bt`）、雜物過濾、耐久防爆、頭飾防誤戴、栓繩優化、村民背包檢視／編輯、生物特化命名、銅塊氧還（原版斧頭）、蜂箱資訊、夜魅控制（`/pt`）、鐵砧懲罰查詢與解除 40 級上限（`/rct`）、靈魂火焰世界內轉化（`alchemy/`）。
  - **Slimefun 整合、裝備養成與自訂機器**：實用橋接終端、SFU 任務書、統一擴充總覽分類（`SfuGuideCategoryRegistry`，指南書首頁僅保留 3 格：`-100`／`-99`／`-98`）、個人功能總控面板（單頁開關＋DB 持久化）、世界便利功能總覽、遊戲內 Slimefun 新手教學（Paper Dialog + 基岩表單）、製作材料規劃器與進度 HUD、快速開啟黏液背包、多方塊批次合成、多方塊結構基底框架＋診斷／拆卸板手＋3D `BlockDisplay` 投影、SFU 生存調試棒、簡易儲物網路（仿 Tom's Storage，免電力）、區塊加載器／進階區塊加載器、自動化農牧系統（6 台機器）、SFU 特殊附魔卷軸（13 種特殊附魔＋鐵砧／砂輪整合）、**裝備詞綴／寶石／拆解台（`affix/`，含 3 階詞綴材料與 4 合 1 升階、附魔／鍛造／一般怪／釣魚多來源取得）**、**Apotheosis 擴充（`apotheosis/`，含刷怪籠改造、寶石粉、附魔台三屬性與突破原版附魔上限、個人化戰利品箱、野外流氓刷怪籠）**、**菁英怪與世界階級（`elite/`，領地內禁止生成）**、**地牢副本系統（`dungeon/`）**、**生態釣魚與圖鑑（`fishing/`）**、**飾品欄系統（`accessory/`）**。
  - **介面、社交與系統**：Jade 頂部 HUD、模組化側邊欄資訊板（含材料規劃進度、掃地倒數時間窗追蹤、基岩版真實 Ping 解析）、食物飽食度 Lore、聊天室 `[item]`/`[inv]` 展示、Discord 雙向橋接與事件通知、定時重啟管理、軍械題庫快問快答、附加資源包推送（Java + Bedrock，目前 Release `pack-v4`）、SQLite／MySQL／MariaDB 統一資料庫與遷移系統、`BridgeModule` 分模組熱重載。

## 2. 技術棧與相容性

- 目標平台：Paper / Purpur 26.3
- Java：25
- 建置工具：Gradle Kotlin DSL（`build.gradle.kts`）
- Slimefun4：RC-37，透過 JitPack 取得
- EssentialsX：2.21.2
- LuckPerms API：5.5
- 執行期由 Paper 透過 `plugin.yml` `libraries` 自動載入：HikariCP 7.1.0、sqlite-jdbc 3.55.0.0、mysql-connector-j、mariadb-java-client、JDA 6.7.0（上述主依賴在 `build.gradle.kts` 皆為 `compileOnly`，不要擅自改成 `implementation` 打包進插件）。
- 測試框架：`src/test/java` 已建置 **JUnit 5** + 記憶體內 SQLite（`testImplementation`），不依賴 ByteBuddy/Mockito（避免 Java 25 動態 agent 相容問題）。
- `build.gradle.kts` 中排除舊版 Bukkit / Spigot / Paper 傳遞依賴的設定是刻意的，不要移除。
- Paper 依賴目前是 `26.3.build.+`；不要擅自改版本、升級依賴或新增主依賴。需要變更時先說明原因並取得同意。
- `plugin.yml` 中 Slimefun 是硬依賴；Essentials、LuckPerms、floodgate、Geyser-Spigot、SlimeHUD、Networks 是 softdepend。缺少 softdepend 時插件必須能啟動，相關功能要優雅降級，不可直接噴錯或讓整個插件失效。
- 不確定 Paper 26.3 或 Slimefun4 RC-37 的 API 時，先查文件、依賴原始碼或現有專案用法；查不到就明確說不確定，不要編造方法或類別。

## 3. 現有架構，修改時要沿用

- 主類別：`com.kubryan.sfutilitybridge.SFUtilityBridge`
- `config/`（`ConfigManager`）：設定檔分為根目錄核心 `config.yml` 與 4 大分類資料夾（`system/`、`ui/`、`gameplay/`、`content/`），透過 `SFUtilityBridge#getConfig()` 提供合併檢視並自動遷移舊版根目錄設定。新增可設定項目時請放進對應分類檔（例如生存與機器放 `gameplay/survival.yml`），不要再把所有項目堆回根目錄 `config.yml`。
- `database/`（`DatabaseManager`、`AbstractRepository`、`MigrationRunner`、`SqlDialect`）：統一支援 SQLite / MySQL / MariaDB 與版號遷移，資料庫不可用時降級為本地 YAML。
- `module/`（`BridgeModule`、`ModuleRegistry`）：支援 `/sfbridge reload <模組>` 單獨熱重載指定子系統（`land`、`storage`、`farm`、`enchant`、`affix`、`apotheosis`、`elite`、`dungeon`、`fishing`、`accessory`、`portal`、`chat`、`hud`、`discord`、`survival`、`tutorial`、`planner`、`chunkloader` 等）。
- `service/` + `provider/essentials/` + `provider/luckperms/` + `provider/noop/`：功能介面、實作與無插件降級。
- `gui/`（含 `BaseMenu`、`MainMenu`／`MainMenuCategoryRenderer`／`MainMenuClickRouter`、`GenericIconPickerMenu`、`GenericRelocateConfirmMenu`、`ConvenienceGuideMenu` 等）：Java 版箱子 GUI。
- `bedrock/`（`BedrockFormManager`、`BedrockFormSupport` 及各系統表單）：基岩版 Floodgate / Cumulus 表單。改 Java GUI 功能時，必須檢查基岩版是否也需要同步修改，反之亦然。
- 各獨立業務套件：`accessory/`、`affix/`、`alchemy/`、`anvil/`、`apotheosis/`、`backpack/`、`beehive/`、`chat/`、`chop/`、`chunkloader/`、`combat/`、`command/`、`cooldown/`、`copper/`、`debugstick/`、`decor/`、`discord/`、`dungeon/`、`durability/`、`elite/`、`enchant/`、`farm/`、`filter/`、`fishing/`、`food/`、`harvest/`、`hud/`、`land/`、`leafdecay/`、`leash/`、`lore/`、`mcmmo/`、`mining/`、`multiblock/`、`naming/`、`nether/`、`phantom/`、`planner/`、`portal/`、`pose/`、`preferences/`、`quest/`、`quiz/`、`research/`、`resourcepack/`、`restock/`、`slimefun/`（含 `SfuGuideCategoryRegistry`）、`sort/`、`soul/`、`storage/`、`system/`、`teleport/`、`tool/`、`tpa/`、`tutorial/`、`villager/`、`waypoint/`、`xp/`。不要把所有邏輯塞回主類別或 GUI 類別。
- 新增指令或權限時，必須同步更新 `plugin.yml`。

## 4. 玩家體驗與遊戲平衡

- 每個新功能都要能回答：它減少了玩家的哪個挫折？
- 不要讓功能變成複製物品、刷資源、吃物品或繞過研究／領地保護的工具。
- 會消耗物品、次數或冷卻的功能，失敗時要正確退還或不扣除；成功與失敗都要給玩家看得懂的繁體中文訊息。
- 刪除家園、地標、領地、物品或清單等不可逆操作，必須有確認步驟或明確的單擊刪除模式。
- 雜物過濾、耐久防爆、簡易儲物網路、一鍵存入等自動功能要保守：寧可不處理，也不要吃掉或誤刪玩家的重要物品（黏液背包、界伏盒、無線終端、圈地工具等）。
- 訊息使用繁體中文，語氣清楚直接；沿用現有色碼與訊息風格。

## 5. 安全與正確性

- 所有權限檢查都要在伺服器端做，不能只靠 GUI 不顯示按鈕。
- GUI 點擊、聊天輸入、基岩版表單輸入都不可信任：要驗證玩家、物品、槽位、點擊類型（過濾 `Q`／數字鍵／`F` 誤觸）、名稱格式、目標玩家是否在線、世界與區塊是否已加載。
- 傳送前檢查世界、位置安全性、冷卻與權限；RTP 與地獄基岩穿透不可把玩家送到熔岩、窒息或虛空。
- 防止重複點擊、快速連點造成重複領取、重複扣料或重複建立資料；容器寫入優先逐格操作，禁止界伏盒套娃。
- 不要吞掉 exception 假裝成功；錯誤要記錄 log，並給玩家適當訊息。Log 不要輸出玩家隱私或敏感資料（如 Discord Token、資料庫密碼）。
- 玩家離線、插件 reload、伺服器關閉時，要清理該玩家的暫存狀態、輸入等待、3D `BlockDisplay` 投影、臨時黑曜石、靈魂出竅、傳送動畫或選單狀態，避免記憶體洩漏與殘留實體。

## 6. 執行緒與效能

- Bukkit / Paper API 原則上在主執行緒使用；非同步任務（如資料庫寫入、`AsyncChatEvent`）不可直接操作世界、實體或 GUI，需切回主執行緒。
- 不要在主執行緒做長時間 I/O、網路請求或全圖掃描。
- HUD、監聽器、排程任務（農場、農牧機器、3D 投影、特化命名巡檢等）要注意頻率與效能，不要每 tick 做昂貴計算。
- 不要假設支援 Folia；若任務涉及排程或區域執行緒，先提出來確認。

## 7. 修改流程

以下流程為 SFUtilityBridge 與 agy 的標準分階段工作法（不要執行 Claude Code 專用指令）：

1. **開始前檢查與盤點（Preflight / Assess）**：先讀相關檔案與設定，定位受影響模組、Java GUI 與基岩表單、設定檔與既有重複功能；盤點階段只讀不改。
2. **擷取現有規則（Extract Rules）**：確認權限、冷卻、領地保護、資料庫遷移相容性、softdepend 降級與 Java／基岩等效行為不可被意外破壞。
3. **計畫與批准（Brief / Approval Gate）**：大型功能、架構調整、資料格式變更或跨模組重構，必須先說明計畫並獲得批准後再動工；小型 bug 修正先簡短說明根因與最小修正範圍。
4. **最小必要實作（Transform）**：
   - 沿用現有模組結構，不要順手做無關大重構。
   - 不要提交建置產物、`.idea`、zip 或個人設定檔；未經要求不要擅自 commit 或 push 到 GitHub。
   - `MenuSessionManager` 除非明確要求，不要刪除、初始化或擴充。
   - 以後給我的代碼必須要給我需要修正方法的完整代碼。
   - Commit 訊息要清楚說明改動內容。
5. **驗證與回報（Harden / Verify）**：
   - 修改後務必執行 `./gradlew.bat build --no-daemon`（含編譯＋JUnit 5 測試＋打包）；沒跑就明說沒跑，絕不宣稱未實測的結果。
   - **規格書／Bug 文件自動結案標記**：若本次任務是依據專案內的設計／重構規格書或 Bug 回報 `.md` 執行，完工並驗證通過後直接自動更新文件內文狀態（標題補 `（✅ 已實作）`／`（✅ 已修復）`、清單打勾），並將檔名加上 `✅ 已實作 ` 或 `✅ 已修復 ` 前綴，不需等使用者額外提醒。
   - 回報：改了哪些檔案、為什麼改、測試與編譯結果，以及需要實機驗證的項目（Java + 基岩版）。

## 8. 測試要求

- 修改後至少執行 `./gradlew.bat build --no-daemon`（會自動執行 `src/test/java` 內的 JUnit 5 測試）。
- 新增核心純邏輯、解析器、權限判定、數學計算或資料庫遷移時，優先補上對應的 JUnit 5 單元測試；**純邏輯測試禁止直接呼叫 Paper `Registry` 相關方法（如 `Material.isSolid()`、`Tag.*.isTagged()`），否則會拋出 `ExceptionInInitializerError`**，請改用參數化 boolean 或純靜態 helper。
- Windows 環境使用 PowerShell 5.1（用 `;` 串接指令，勿用 `&&`/`||`）；打包資源包執行 `powershell -ExecutionPolicy Bypass -File "resourcepack\build-pack.ps1"`。
- 涉及 GUI 時，Java 版與基岩版都要驗證。
- 涉及設定時，驗證 `/sfbridge reload`（或 `/sfbridge reload <模組>`）生效，且舊設定缺新欄位時仍可正常啟動。
- 涉及權限、領地、容器存取與刪除時，驗證一般玩家、OP、無權限、背包滿、離線與斷線等邊界情況。

## 9. 禁止事項

- 不要編造不存在的 API、設定或測試結果。
- 不要未經同意新增主依賴、改版本號、改插件名稱、改指令名稱或改權限節點。
- 不要新增任何與金錢／Vault 經濟收費相關的功能。
- 不要硬編碼特定玩家、世界名稱或伺服器資料；世界別名等應走設定檔。
- 不要把 TODO、空方法或假資料當成已完成交付。
- 不要為了讓編譯通過而移除權限檢查、驗證、冷卻或降級邏輯。
- 不確定需求時先問，不要自行擴大功能範圍。
