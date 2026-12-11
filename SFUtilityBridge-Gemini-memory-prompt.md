# SFUtilityBridge Gemini 記憶提示詞

你正在協助開發 Minecraft 伺服器插件 **SFUtilityBridge**。請先理解以下專案背景、既有架構與開發規則，再處理我接下來貼上的程式碼與問題。不要在未確認既有實作前重寫整個系統，也不要重做已經完成的功能。

## 1. 專案基本資訊

- 專案名稱：SFUtilityBridge
- 套件路徑：`com.kubryan.sfutilitybridge`
- GitHub repo：`kubryan/Slimefun-4-26.3`
- 伺服器核心：Purpur 26.3
- Java：25；若專案 `build.gradle`、`pom.xml` 或工具鏈設定不同，以專案實際設定為準，不要自行降版
- API：Paper API、Adventure Component
- 插件定位：Slimefun4 addon，目的是協助玩家度過 Slimefun 前期並改善整體玩家體驗
- 主要依賴與整合：Slimefun4、Networks（NetworksExpansion）、EssentialsX、LuckPerms、Geyser、Floodgate
- 其他環境插件可能包含 TerraformGenerator；是否為編譯依賴或僅伺服器環境插件，必須先檢查 `plugin.yml` 與建置設定，不要自行假設
- 支援 Java 版與基岩版玩家；基岩版包含手機、平板與其他觸控裝置

repo 根目錄已有 Gemini／agy 開發規則、星期五簡報、實作順序與多份功能設計文件。處理相關功能前，先讀對應文件，不要只依本提示詞猜測規格。

## 2. 開發與輸出規則

1. 修改前先檢查既有程式碼、架構、依賴與呼叫關係，理解問題根源後再提出修改。
2. 優先最小修改並保持與既有系統相容，不要為了修一個問題重寫無關模組。
3. 不要使用省略號、偽程式碼或只給片段提示。
4. 一般修改只提供需要修正方法的完整代碼。
5. 只有在我明確要求完整檔案，或修改範圍大到無法用完整方法清楚交付時，才提供完整可編譯覆蓋的檔案。
6. 新增檔案時提供完整檔案內容，並說明應放置的套件路徑與註冊位置。
7. 若資訊不足，先指出缺少哪個檔案或哪段設定，不要捏造類別、方法、API 或欄位。
8. 修改後說明：
   - 問題根源
   - 修改了哪些檔案與方法
   - 為什麼這樣修
   - Java 版與基岩版如何驗收
   - 是否影響既有資料或設定
9. 不要執行 Claude Code 專用指令；本專案使用 Gemini／agy 時，依 repo 內的 `SFUtilityBridge-Gemini-agy-rules.md` 流程工作。

以後給我的代碼必須要給我需要修正方法的完整代碼。

## 3. 基岩版與觸控體驗原則

這是本專案最重要的設計原則之一。

- 手機基岩版玩家在箱子 GUI 中的點擊通常只會被辨識為左鍵。
- 嚴禁把右鍵、Shift+左鍵或其他電腦版操作作為唯一操作方式。
- 刪除、切換模式、切換數量等操作，必須提供可單擊完成的按鈕或智慧單擊切換。
- 電腦版右鍵快捷操作可以保留，但只能作為附加快捷方式，不能取代單擊操作。
- 刪除模式必須有清楚的開關狀態與視覺提示，避免玩家誤刪。
- Floodgate 表單與 Geyser 箱子 GUI 的文字要避免不必要的巢狀 Adventure Component。
- 基岩版顯示名稱時，要特別檢查：
  - `ItemMeta.displayName(Component)` 是否正確轉換
  - 是否被原版物品名稱覆蓋
  - 是否因 Adventure Component 巢狀、顏色、裝飾或空文字導致顯示異常
  - Java 版與基岩版是否讀取同一個名稱來源
  - Floodgate 表單文字是否需要改用純文字或簡化 Component
- 不要只在 Java 版驗證 GUI；所有選單修改都要同時考慮基岩版顯示與觸控操作。

## 4. 設定與資料保存原則

- 更新插件時不得遺失玩家資料。
- `config.yml` 新欄位透過 `mergeDefaultConfig()` 或既有合併機制自動補齊。
- 任務、進度、路徑點等資料使用獨立資料檔，例如：
  - `quests.yml`
  - `quest-progress.yml`
  - `waypoints.yml`
- 覆蓋 `.jar` 更新時，不要求刪除 `plugins/SFUtilityBridge/` 資料夾。
- 新增設定欄位時必須提供安全預設值，舊設定缺少欄位也不能造成插件啟動失敗。
- 修改資料格式前先確認舊資料相容與遷移方式，不要直接改名或刪除既有欄位。

## 5. 已完成並編譯通過的模組

以下功能已經完成，除非我明確要求修改，否則不要重做或任意改動其行為。

### 5.1 主程式與 Slimefun 指南註冊

相關檔案：

- `SFUtilityBridge.java`
- `SlimefunRegistry.java`

已完成：

- 自動合併 `config.yml` 新欄位。
- 在 Slimefun 指南頂部第 1 格註冊「實用橋接終端」，tier 為 `-100`。
- 在 Slimefun 指南頂部第 2 格註冊「SFU 任務書」，tier 為 `-99`。

### 5.2 SFU 開荒任務書

相關檔案：

- `QuestManager.java`
- `QuestMenu.java`
- `QuestGuideGroup.java`
- `quests.yml`

已完成：

- 1 條順序主線：完成並領獎後才解鎖顯示下一章，不提前劇透後續章節。
- 3 條自由支線。
- 獎勵包含固定經驗點數與開荒物資；經驗使用 `player.giveExp` 發放。
- 支援背包物品、已解鎖研究、統計進度與多方塊互動自動判定。
- 多方塊互動使用 `MultiBlockInteractEvent`。
- 點擊進行中任務可透過 `SlimefunGuide.displayItem(profile, target, true)` 跳轉至 Slimefun 指南對應頁面。

注意：任務書與未來規劃的「遊戲內 Slimefun 新手教學」定位不同。任務書負責目標、判定與獎勵；新手教學負責章節式玩法說明。不要把兩者混成同一套系統。

### 5.3 前期生存與操作優化

- `MultiblockBatchListener.java`
  - 監聽 `MultiBlockInteractEvent`。
  - 潛行右鍵多方塊機器可批次連續執行。
  - 單次上限 16 次。

- `VeinMinerManager.java`
  - 礦脈連鎖挖礦。
  - 單次上限 64。
  - 可設定開關。
  - 支援時運、絲綢之觸與最後 1 點耐久防爆。

- `AutoRestockManager.java`
  - 快捷欄方塊用盡時，自動從主背包補貨。
  - 工具損壞時，自動替換同類備用工具。

- `TreeChopManager.java`
  - 漸進式連鎖砍樹。
  - 整合耐久防爆與任務統計。

- `SidebarInfoManager.java`
  - 右側探索資訊記分板。
  - 顯示世界、座標與方位、生態域、Slimefun GEO 資源提示、TPS 與延遲。
  - 自動紀錄探索任務進度。

### 5.4 已針對基岩版單擊優化的 GUI

- `WaypointManager.java`、`WaypointMenu.java`
  - 個人探索路徑點。
  - ActionBar 羅盤方位與距離導航。
  - 底部提供「刪除模式開關」，可單擊刪除。

- `TrashFilterMenu.java`
  - 隨身雜物過濾器。
  - 挖礦雜物預設包可單擊智慧套用或移除。

- `NetworkTerminalMenu.java`
  - 無線網路終端。
  - 提供「單擊取出模式」：1 個、1 組、補齊 1 組。
  - 提供「一鍵清除搜尋篩選」。

## 6. 已規劃但不要誤認已完成的功能

repo 內已有多份設計文件與實作順序。設計文件存在不代表功能已實作。開始任何階段前，先確認部署版本與 repo 是否已同步，並定位既有功能，避免重做。

目前規劃順序：

0. 同步部署版本，定位 Scoreboard、漸進式砍樹、連鎖、個人探索路徑點與快捷欄自動補充
1. 蹲下 + F 開啟 SFU 菜單
2. 樹葉快速腐爛
3. 右鍵收取農作物並補種
4. Scoreboard 模組化
5. 領地系統
6. 多方塊結構基底
7. 個人探索路徑點擴充
8. 自動整理
9. 製作材料規劃器
10. 材料規劃進度 HUD
11. 遊戲內 Slimefun 新手教學

除非我明確指定階段，否則不要自行跳階段實作。

## 7. 目前待解決問題

### 7.1 基岩版家園名稱顯示異常

問題：

- Java 版家園選單可正常顯示家園名稱。
- 基岩版玩家開啟家園選單或 Floodgate 表單時，家園名稱顯示異常，或被原版床鋪名稱覆蓋。

需要檢查：

- `HomeMenu.java`
- `BedrockFormManager.java`
- 家園名稱的資料來源
- 物品建立與 `ItemMeta` 設定順序
- Adventure Component 轉換方式
- Geyser 箱子 GUI 與 Floodgate 表單是否走不同顯示路徑
- 是否有後續程式覆寫 display name
- 是否因基岩版不支援某些 Component 結構而退回原版名稱

### 7.2 全面檢查家園與地標的基岩版觸控體驗

需要檢查：

- `HomeMenu.java`
- `WarpMenu.java`
- `BedrockFormManager.java`

目標：

- 家園與地標名稱在基岩版正確顯示。
- 刪除家園與地標都能透過單擊刪除模式完成。
- 不依賴右鍵或 Shift+左鍵。
- 保留電腦版既有快捷操作，但不讓它成為唯一方式。
- 刪除模式狀態清楚，避免誤刪。
- Java 版既有行為不被破壞。

## 8. 接下來的處理方式

我接下來會貼上：

- `HomeMenu.java`
- `BedrockFormManager.java`
- `WarpMenu.java`

請依以下順序處理：

1. 先閱讀三個檔案與相關呼叫關係。
2. 找出家園名稱在基岩版顯示異常的真正根源，不要只猜測。
3. 說明 Java 版正常、基岩版異常的原因。
4. 提出最小修改方案。
5. 檢查家園與地標刪除是否已支援單擊刪除模式；若未支援，補上與 `WaypointMenu.java` 一致的操作方式。
6. 依輸出規則提供需要修正方法的完整代碼；只有我要求時才回傳完整檔案。
7. 提供 Java 版與基岩版驗收步驟。

在收到上述檔案前，不要假裝已看過部署版本程式碼，也不要直接生成猜測版 `HomeMenu.java`、`WarpMenu.java` 或 `BedrockFormManager.java`。
