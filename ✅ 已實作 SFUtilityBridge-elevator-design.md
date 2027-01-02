# SFUtilityBridge 平滑實體電梯設計規格書（Smooth Entity Elevator）（✅ 已實作）

> **文件狀態**：✅ 已實作（2027-01-02，Phase 1～3 ＋ 精雕 3D 轎廂／帶窗滑門／旋轉捲揚滾筒／壁掛數位屏與動態乘梯體驗全數完成，`pack-v15` 已發佈）  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 `AGENTS.md`，零新增主依賴、無 Vault 金錢經濟、100% 雙端友好、零實方塊搬運防複製／吃物、GCP 友善休眠護欄。

---

## 1. 功能定位與定案決策（`1B + 2A + 3A`）

### 1.1 解決的玩家痛點
傳統伺服器電梯多採「站上鐵塊瞬間上下傳送」，缺乏空間感與機械氛圍；而搬運真實方塊的方案又容易在 Slimefun `BlockStorage`、領地邊界與意外斷電時引發刷物或方塊遺失。

本模組沿用 `cableway/`（`pack-v12`）已實戰驗證的 **3D 建模雙端分流渲染** 與 **跨端平滑乘載架構**，打造一套專為多樓層莊園、地下倉庫與深層工業區設計的**平滑實體電梯系統（`elevator/`）**。

### 1.2 四大核心定案
1. **轎廂構成（`1B`・3D 建模主題轎廂）**：不搬動任何真實方塊，透過 Python 資源包管線產出 **3 款高質感 3D 主題轎廂**（Java 有材質包走單實體 3D 精細模型；基岩與無包 Java 自動降級為複合 `BlockDisplay`），徹底杜絕刷方塊與崩潰丟失建材風險。
2. **載人物理（`2A`・乘載托舉式）**：啟動後將 1～4 名乘客鎖定於隱形乘位，搭配 `Display#setInterpolationDuration(2)` 與 S-curve 加減速曲線平滑升降，抵達時將乘客安全釋放至該層出口落腳點；Java 與 Geyser 基岩版 100% 不穿地板、不橡皮筋回彈、不觸發反浮空踢出。
3. **動力成本（`3A`・免電基礎速 ＋ `flux/` 2× 超頻）**：無電力時可正常運行（預設 `4.0` 格/秒）；頂部捲揚機接入 `flux/` 通量電網時自動升級為 2× 高速直達梯（預設 `8.0` 格/秒），斷電時平滑降回基礎速，絕不卡在半空。
4. **聽覺與氛圍（原版機械音效標配 ＋ `music/` 電梯音樂選配）**：捲揚機啟動、滑輪低鳴與抵達「叮咚」全以原版音效調音高合成（零 `.ogg` 體積）；`music/` 電梯輕音樂預設關閉，可由捲揚機設定綁定歌單與「移動達 N 格才切歌」門檻，避免短程頻繁打斷領地 BGM。

---

## 2. Slimefun 物品、研究與 3 款主題轎廂

### 2.1 研究與指南分類
- **Slimefun 研究**：註冊於 `SfuResearchRegistry`，使用全新獨立 ID **`850029`**（鍵名 `sfu_elevator_system`，名稱「平滑實體電梯系統」，預設經驗等級可於 `gameplay/elevator.yml` 調整；設為 `0` 即免研究）。
- **指南分類**：統一掛入 `SfuGuideCategoryRegistry`（嚴禁自行 `new ItemGroup(...)`），並同步更新 `src/main/resources/planner-web-catalog-ids.txt` 與圖鑑站 `web/` 資料。

### 2.2 四件核心物品（無金錢收費，僅耗原版／Slimefun 材料）

| 物品 ID | 名稱 | 放置／用途 | 建議材料方向（可調） |
| :--- | :--- | :--- | :--- |
| `SFU_ELEVATOR_PULLEY` | 電梯捲揚機主機 | 放置於電梯井最頂部中央；為該電梯主控核心，支援接 `flux/` 電力超頻。 | 鐵塊、鏈條、紅石塊、Slimefun `ELECTRIC_MOTOR`（或強化合金） |
| `SFU_ELEVATOR_CALL_PANEL` | 樓層呼叫面板 | 放置於每層樓電梯門旁壁面；點擊可呼叫電梯、選擇樓層與直接上車。 | 磨製深板岩、銅錠、按鈕、玻璃片 |
| `SFU_ELEVATOR_CABIN_KIT` | 轎廂主題套件 | 消耗或工具切換 3 款 3D 轎廂外觀主題，亦可於管理面板直接切換（依設定決定是否消耗）。 | 對應主題木板／玻璃／切製銅＋鐵錠 |
| `SFU_ELEVATOR_WRENCH` | 電梯調校扳手 | 綁定捲揚機與各樓層呼叫面板、設定出口落腳點、檢視井道淨空與開啟管理選單。 | 銅錠、鐵錠、紅石粉 |

### 2.3 三款 3D 主題轎廂與井道規格
- **井道規格**：支援兩種標準寬度（建置捲揚機時可選，預設 `3×3`）：
  - **標準寬敞型（`3×3` 井道淨空）**：轎廂視覺尺寸約 `2.6 × 3.0 × 2.6` 格，最多同時乘載 **4 人**。
  - **緊湊家用型（`2×2` 井道淨空）**：轎廂視覺尺寸約 `1.7 × 2.8 × 1.7` 格，最多同時乘載 **2 人**。
- **三款主題風格（延續 `pack-v12` 美術規範）**：
  1. `WALNUT_BRASS` — **胡桃木黃銅古典梯**：溫潤深胡桃木框、黃銅欄杆與暖白頂燈，完美搭配現代莊園與 `furniture/` 裝潢。
  2. `PANORAMA_GLASS` — **全景玻璃現代觀光梯**：銀灰鋁框搭配三面透明玻璃與冷白 LED 邊條，適合高塔與景觀井道。
  3. `COPPER_FREIGHT` — **切製銅工業貨梯**：磨製深板岩底板、切製銅護欄與工業警示紋，呼應 `conveyor/` 與地下工業廳。

---

## 3. 井道結構、運動數學與防穿模安全（`ElevatorMotionMath`）

### 3.1 建置與綁定流程（Java＋基岩等效單擊）
1. 玩家在井道頂部放置 `SFU_ELEVATOR_PULLEY`，系統自動建立一組電梯實例並記錄井道中心 `(shaftX, shaftZ)` 與頂部上限 `pulleyY`。
2. 在各樓層電梯門旁壁面放置 `SFU_ELEVATOR_CALL_PANEL`。
3. 手持 `SFU_ELEVATOR_WRENCH` 點擊捲揚機選取目標電梯，再依序點擊各樓層呼叫面板完成綁定（基岩版透過 `BedrockElevatorForms` 步驟表單完成，**嚴禁依賴潛行左鍵或右鍵專屬手勢**）。
4. 綁定樓層時，系統自動以「呼叫面板前方 1 格且腳下有實心方塊之安全位置」作為該層預設**出口落腳點**（`exitX, exitY, exitZ, exitYaw`），玩家亦可站到理想位置在選單點「重設本層出口點」。

### 3.2 純靜態運動與校驗引擎（`ElevatorMotionMath`）
抽離為**零 Bukkit / Paper `Registry` 依賴**的純 Java 類別，供 JUnit 5 完整離線測試：
- **S-curve 平滑加減速**：
  - 設總行程高度 $H = |y_{\text{end}} - y_{\text{start}}|$，巡航速度 $v_{\max}$（基礎 `4.0` 格/秒、超頻 `8.0` 格/秒）。
  - 起步加速段（預設 `0.4s`）與停靠減速段（預設 `0.5s`）採平滑三次多項式（Smoothstep / Cubic Hermite）插值；當 $H$ 較短時自動縮放加減速時間，確保短程 3～4 格樓層一樣滑順無頓挫。
- **井道垂直對齊與深度約束**：
  - 各樓層面板與井道中心水平距離須在允許範圍內（預設 `<= 4` 格），樓層 `Y` 軸不得高於 `pulleyY - 3`，相鄰樓層垂直間距須 `>= 3` 格（防轎廂重疊），單部電梯最大總行程預設 `192` 格、最多 `16` 層樓。
- **4 席乘位偏移矩陣**：依 `3×3`（四角均勻分佈）或 `2×2`（左右對稱）回傳穩定局部偏移座標，避免多人同乘重疊。

### 3.3 零實方塊佔位與安全進出機制
- **無 `BARRIER` 殘留風險設計**：玩家點擊本層呼叫面板（或轎廂互動錨點）選擇目標樓層後，於 2 秒登車視窗（允許多名隊友一同點入共乘）自動掛載至轎廂乘位並啟動升降；抵達目標樓層時自動將所有乘客安全卸載至該層已驗證的「出口落腳點」，**全程不在世界寫入任何臨時方塊**。
- **出發前井道淨空掃描**：啟動前沿起點至終點的井道橫截面執行輕量方塊檢查，若偵測到玩家新放置的實心阻擋方塊，立即安全中止並以繁體中文提示確切阻擋座標，**絕不破壞或覆蓋任何方塊**。
- **異常斷線／死亡／Reload／關服護欄**：
  - 乘客離線、被傳送或跨世界時自動脫離乘位並於重登時安全落地至最近有效樓層出口。
  - `onDisable()` 與 `/sfbridge reload elevator` 強制結束運行中動畫、將乘客安全送至出發層／最近層出口，並徹底清除所有 `setPersistent(false)` 暫態實體。

---

## 4. 3D 雙端渲染、伸縮鋼索與效能護欄（`ElevatorCabinRenderer`）

### 4.1 實體結構與生命週期
所有顯示實體與乘位載具一律設為 `setPersistent(false)`，並寫入 PDC 標記 `NamespacedKey("sfutilitybridge", "elevator_entity")`，開服、關服與區塊卸載時全掃回收孤兒實體。

| 實體類型 | 用途 | 動畫與更新方式 |
| :--- | :--- | :--- |
| `ItemDisplay`（Java 有包 3D 轎廂） | 透過 `ResourcePackManager.hasLoadedPack(viewer)` 判定，顯示 `pack-v13` 單實體精細 3D 轎廂模型 | 每 2 ticks 更新位置並設 `setTeleportDuration(2)` / `setInterpolationDuration(2)` |
| 複合 `BlockDisplay`（基岩／無包降級） | 以底板、四柱、頂燈與半透玻璃拼裝對應主題轎廂，僅對未載入 Java 材質包或基岩玩家顯示 | 同上，與 Java 3D 轎廂共用同一套高度座標 |
| `BlockDisplay`（動態伸縮鋼索） | 連接頂部 `SFU_ELEVATOR_PULLEY` 與轎廂頂部中央的細鋼索／鐵鏈 | 每 2 ticks 依 `pulleyY - cabinTopY` 動態調整 `scale.y` 並設 `setInterpolationDuration(2)` |
| 隱形乘位載具（1～4 席） | 依 `cableway/` 跨端驗證模式承載乘客，確保 Java 與 Geyser 基岩版同步平移 | 僅於發車至抵達期間生成，抵達立即移除 |
| `TextDisplay`（可選樓層指示牌） | 轎廂頂端或呼叫面板上方輕量樓層數字顯示（如 `▲ 3F`、`● B2`） | 樓層變化或狀態切換時才更新文字（非每 tick） |

### 4.2 資源包管線（`pack-v13`）
- 新增 `resourcepack/tools/build_elevator_assets.py`（比照 `build_cableway_assets.py`）：
  - 產出 3 款 3D 轎廂 JSON 模型、4 件 Slimefun 物品 64×64 專屬貼圖、Blockbench `.bbmodel` 原始檔。
  - 同步更新 `sfutilitybridge_mappings.json`（Geyser v2 映射），發佈時依 `AGENTS.md` 自動遞增 `resourcepack/bedrock/manifest.json` 並推送 `pack-v13` 至 Releases。

### 4.3 GCP 友善效能保護
- **48 格自動休眠**：每 20 ticks 巡檢一次，井道 48 格內無在線玩家且非運行中時，銷毀暫態顯示實體進入 `SLEEPING`；玩家靠近時立即喚醒渲染。
- **數量上限**：預設單領地最多 `4` 部電梯、全服同時運行上限 `20` 部（超限排隊或降級提醒），確保低 TPS 負擔。

---

## 5. 跨模組連動（`land` / `squad` / `flux` / `music` / `soul` / `pose`）

- **領地與小隊（`land/`、`squad/`）**：
  - 建置、綁定、改名與拆除嚴格檢查伺服器端領地建造權限（`BUILD` / 擁有者）。
  - 每部電梯支援三段搭乘權限：`PRIVATE`（僅擁有者）、`SQUAD`（同小隊成員，串接 `SquadAccessService`）、`PUBLIC`（開放訪客免費搭乘）。
- **無線電力超頻（`flux/`）**：
  - 頂部 `SFU_ELEVATOR_PULLEY` 可選擇綁定或相鄰接入 `flux/` 電網；發車且有足夠電量時啟用 `2.0×` 速度超頻並按運行秒數扣除少量電力（預設 `16 J/s`）；電量不足時平滑降回 `1.0×` 基礎速並提示擁有者。
- **電梯輕音樂（`music/`，選配）**：
  - 預設 `music-enabled: false`；開啟後可為該電梯指定 `playlist:<id>` 或單曲，並設定觸發門檻（預設 `min-travel-blocks: 20`，避免短程上下 1 層打斷基地原本 BGM）。
  - 註冊於 `MusicModule` 優先級 **`290`**（纜車 `300` > 電梯 `290` > 留聲機 `250` > 領地 `200`），乘客下梯瞬間自動恢復原環境曲目。
- **狀態互斥保護**：
  - 禁止 `soul/` 靈魂出竅狀態下操作或搭乘電梯。
  - 上車前自動解除 `pose/` 坐下／趴下狀態，防止乘位衝突。

---

## 6. 資料庫設計與版本化遷移（`ElevatorRepository`）

透過 `DatabaseManager.withConnection(...)` 與 `getConfig().tablePrefix()`，新增獨立版本化 `DatabaseMigration`（確保覆蓋 `.jar` 無痛升級；資料庫不可用時降級本地 YAML 並記錄節流警告）：

1. **`<prefix>elevator_shafts`**
   - `shaft_id`（TEXT PK）、`world`（TEXT）、`pulley_x/y/z`（INT）、`shaft_size`（TEXT：`STANDARD_3X3` / `COMPACT_2X2`）
   - `theme`（TEXT：`WALNUT_BRASS` / `PANORAMA_GLASS` / `COPPER_FREIGHT`）
   - `current_floor_id`（TEXT NULL）、`access_mode`（TEXT：`PRIVATE` / `SQUAD` / `PUBLIC`）
   - `owner_uuid`（TEXT）、`squad_id`（TEXT NULL）
   - `music_enabled`（INT）、`music_playlist`（TEXT NULL）、`music_min_blocks`（INT）
   - `created_at`（BIGINT）
2. **`<prefix>elevator_floors`**
   - `floor_id`（TEXT PK）、`shaft_id`（TEXT FK ON DELETE CASCADE）
   - `panel_x/y/z`（INT）、`exit_x/y/z`（DOUBLE）、`exit_yaw`（FLOAT）
   - `floor_name`（TEXT，最長 24 字元）、`floor_y`（INT）

---

## 7. 指令、雙端介面與設定檔

### 7.1 指令與熱重載
- 指令：`/elevator`（別名 `/elev`），同步註冊於 `plugin.yml` 與 `PluginLifecycleCoordinator`。
  - `/elevator`：開啟個人電梯總覽／最近電梯管理選單。
  - `/elevator reload`（或 `/sfbridge reload elevator`）：透過 `ModuleRegistry` 支援分模組熱重載（重載前先安全釋放運行中乘客並清理實體）。
- 權限：`sfutilitybridge.elevator.use`（預設 `true`）、`sfutilitybridge.elevator.admin`（預設 `op`）。
- 主選單整合：於 `MainMenu`（7 大分類，Java／基岩同步）對應分頁掛入「實體電梯」入口，並同步更新 `MainMenuLayoutTest`。

### 7.2 雙端 UI 規範（嚴禁右鍵專屬操作）
- **樓層選擇介面（Java `ElevatorFloorMenu` ／ 基岩 `BedrockElevatorForms`）**：
  - 依樓層由高到低排列，清楚標示「當前電梯位置（`●`）」、「玩家所在樓層」與 `Y` 軸高度。
  - 單擊樓層按鈕：若電梯不在本層則自動呼叫前來並排隊登車；若已在本層則進入 2 秒共乘倒數並發車。
- **電梯管理介面（Java `ElevatorManageMenu` ／ 基岩管理表單）**：
  - 單擊切換 3 款主題轎廂、重新命名樓層（走 `ChatInputManager` / 基岩 `CustomForm`）、切換 `PRIVATE / SQUAD / PUBLIC`、開關電梯音樂與歌單、檢視 `flux/` 超頻狀態、安全拆除樓層或整部電梯（含二次確認防誤刪）。

### 7.3 設定檔（`src/main/resources/gameplay/elevator.yml`）
須同步將區段註冊至 `ConfigManager.MODULE_SECTIONS`：

```yaml
elevator:
  enabled: true
  research-cost: 25
  max-shafts-per-claim: 4
  max-active-rides-global: 20
  max-floors-per-shaft: 16
  max-travel-height: 192
  min-floor-gap: 3
  max-panel-horizontal-distance: 4
  base-speed-blocks-per-sec: 4.0
  overclock-speed-blocks-per-sec: 8.0
  flux-energy-per-second: 16
  boarding-countdown-seconds: 2
  sleep-distance-blocks: 48
  default-music-min-blocks: 20
  music-priority: 290
  sounds:
    enabled: true
```

---

## 8. 建議套件結構與分階段實作計畫

### 8.1 套件結構（對齊 `cableway/` 慣例）
- `com.kubryan.sfutilitybridge.elevator`
  - `ElevatorModels.java`（資料模型、枚舉：`CabinTheme`、`ShaftSize`、`AccessMode`、`ElevatorState`）
  - `ElevatorMotionMath.java`（純靜態 S-curve、座標驗證、乘位矩陣、耗電計算）
  - `ElevatorRepository.java`（SQLite / MySQL / MariaDB CRUD＋版本化 Migration）
  - `ElevatorCabinRenderer.java`（Java 3D 模型 / 基岩 `BlockDisplay` 雙端分流＋動態鋼索）
  - `ElevatorAudioService.java`（原版音效合成＋`MusicModule` 選配掛載）
  - `ElevatorManager.java`（狀態機、井道掃描、乘載生命週期、48 格休眠、`BridgeModule`）
  - `ElevatorSlimefunRegistry.java`（4 件物品與研究 `#850029`）
  - `ElevatorMenu.java`（Java 樓層選擇與管理選單）
  - `ElevatorCommand.java`（指令與權限路由）
- `com.kubryan.sfutilitybridge.bedrock`
  - `BedrockElevatorForms.java`（Cumulus `SimpleForm` / `CustomForm` 樓層選擇、綁定與管理表單）

### 8.2 實作與驗證階段
- [x] **Phase 1（純邏輯與資料庫）**（2027-01-02 完成）：完成 `ElevatorModels`、`ElevatorMotionMath`、`ElevatorRepository` 與版本化遷移（`elevator` v1），通過 `ElevatorLogicTest`（6 項涵蓋 S-curve、井道校驗、2×2 象限、權限矩陣、音樂門檻優先級 `290`、記憶體 SQLite 遷移／CRUD／`ON DELETE CASCADE` 與 YAML 降級恢復）。
- [x] **Phase 2（核心運行與雙端互動）**（2027-01-02 完成）：完成 `ElevatorManager`（含異層兩段式自動接送、簡易呼叫佇列、48 格休眠、雙擊 Shift 原地緩降）、`ElevatorCabinRenderer`（複合 `BlockDisplay` 3 款主題轎廂、轎廂內門＋各樓層外門雙重聯動 0.5 秒滑門、伸縮鋼索與 `use-3d-pack-models` 分流預留）、`ElevatorAudioService`、`ElevatorMusicProvider`、`ElevatorSlimefunRegistry`（4 件套掛入 `SKY_TRANSIT` 與研究 `#850029`，主題採首換消耗套件永久解鎖制）、`ElevatorMenu`、`BedrockElevatorForms`、`ElevatorCommand`、領地 `PUBLIC`/`SQUAD` 面板與 `RIDING` 放行、`PoseManager#clearPose` 與 `MainMenu`「生活與裝潢」雙端入口。全套 `.\gradlew.bat build --no-daemon` 448 項測試全數通過。
- [x] **Phase 3（3D 材質包 `pack-v14` 與圖鑑同步）**（2027-01-02 完成）：新增 `resourcepack/tools/build_elevator_assets.py` 產出 3 款 3D 主題轎廂（正面留空無縫銜接雙開滑門）＋4 件 Slimefun 物品 64×64 貼圖與 `.bbmodel`、更新 `build-pack.ps1` Geyser v2 映射（120 項）與 `manifest.json`（v1.14.0，172 張貼圖）、對齊 `ElevatorCabinRenderer` 3×3／2×2 精確縮放並啟用 `use-3d-pack-models: true`、同步 `web/` 圖鑑（264 項）與 `planner-web-catalog-ids.txt`、發佈 GitHub Release `pack-v14` 並更新 `config.yml` URL／SHA-1；全套 `.\gradlew.bat build --no-daemon` 448 項測試與 `web` Vite 建置全數通過。

### 8.3 必測項目（`ElevatorLogicTest`）
1. S-curve 運動曲線邊界（起點＝0、終點＝1、短程 3 格不超速震盪、2× 超頻時間減半）。
2. 樓層對齊與衝突驗證（超出水平距離、高於捲揚機、樓層間距 < 3 格、超過 16 層拒絕）。
3. 權限矩陣（`PRIVATE`／`SQUAD`／`PUBLIC` 搭配不同小隊與管理員繞過）。
4. 音樂門檻判定（開關關閉、短程 < 20 格不切歌、長程 ≥ 20 格觸發優先級 `290`）。
5. 記憶體 SQLite 遷移、CRUD、級聯刪除樓層與異常快照恢復。
