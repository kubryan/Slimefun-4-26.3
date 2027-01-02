# SFUtilityBridge 視覺輸送帶設計規格書（Visual Conveyor Overlay）（✅ 已實作）

> **文件狀態**：✅ 已實作（2027-01-02 完工並通過 `.\gradlew.bat build --no-daemon` 全數單元測試）  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 `AGENTS.md`，零新增主依賴、無 Vault 金錢經濟、100% 只讀零侵入、完全尊重 Slimefun 原版物流機制。

## 1. 功能定位與核心原則

### 1.1 解決的玩家痛點
Slimefun4 原生物流網路（`CargoNet`）雖然功能完整，但物品是點對點瞬間傳送，整座工廠從外觀看起來完全靜止，玩家也無法直觀看出產線有沒有在運作、正在輸送什麼材料。

本模組專為 **Slimefun4 原生物流系統**打造一層 **Create 風格純視覺 3D 輸送帶覆蓋層**：玩家必須先依 Slimefun 原版規則架好物流網路（`CARGO_MANAGER`＋輸入／連接／輸出節點），再以輸送帶捲將同網同頻道的節點串成可視化輸送帶，即時顯示真實物流傳輸的物品。

### 1.2 五大硬性保證
1. **完全尊重 Slimefun 原版物流（純 `CargoNet` 專用）**：僅允許綁定真實存在於同一張 Slimefun `CargoNet` 的物流節點（`CARGO_NODE_INPUT`、中繼 `CARGO_NODE`、同頻道 `CARGO_NODE_OUTPUT`／`CARGO_NODE_OUTPUT_ADVANCED`）；不對任意原版箱子、漏斗或 `Networks` 開放。任何節點斷網、被拆或頻道變更時，輸送帶立即停機休眠。
2. **100% 只讀、絕不觸碰真實物品**：全程僅讀取節點貼附容器／`BlockMenu` 的快照數量，絕不呼叫 `setItem`、`addItem`、`removeItem` 或生成真實掉落物 `Item` 實體，從根本杜絕刷物、吃物品與物流衝突。
3. **Create 風格幾何與外觀**：每段嚴格限制為水平正交直線或 45° 上下斜坡，端點與轉角自動生成旋轉滾輪軸心、繃緊皮帶與滾動橫紋。
4. **GCP 友善效能與休眠保護**：48 格內無在線玩家時完全休眠；搭配全服實體上限（預設 1500 實體／80 條活躍）與「近期有流動優先 → 距離近優先」智慧降級，兼顧伺服器穩定與基岩版手機 FPS。
5. **預設關閉與無金錢收費**：`enabled: false` 預設關閉，由管理員確認後開啟；道具合成吃 Slimefun 物流材料（`CARGO_MOTOR`），不引入任何 Vault 經濟收費。

## 2. 核心偵測引擎：只讀容器快照比對（Read-Only Diff Engine）

### 2.1 為什麼採用快照比對
經查 Slimefun4 RC-37 原始碼，Slimefun4 未提供 `CargoMoveItemEvent` 等物流事件，且 `CargoUtils` 直接操作 `Inventory` 與 `BlockMenu`，不會觸發 Bukkit 的 `InventoryMoveItemEvent`。因此採用**週期性只讀快照差異比對**是最穩定、零侵入的實作方式。

### 2.2 物品指紋（`ConveyorItemFingerprint`）
為兼顧視覺辨識度與極低 GC 負擔，建立不可變輕量指紋：

| 欄位 | 來源 | 用途 |
| :--- | :--- | :--- |
| `materialName` | `ItemStack#getType().name()` | 原版材質分類 |
| `slimefunId` | `SlimefunItem.getByItem(stack)`（可為空） | 精準區分所有 Slimefun 與擴充插件物品 |
| `displayNameHash` | `ItemMeta#displayName()` 雜湊（無自訂名則為 0） | 區分自訂名稱道具與料理 |
| `customModelData` | 自訂模型資料（若有） | 確保附加資源包貼圖正確匹配 |
| `potionType` | `PotionMeta#getBasePotionType()`（若為藥水） | 區分不同種類／顏色的藥水（相容 `PotionExpansion`） |
| `hasEnchants` | `ItemStack#getEnchantments().isEmpty()` 反值（含附魔書） | 區分是否帶有附魔光澤 |

每次快照掃描起終點節點所貼附之容器（原版 `Container` 或 `BlockStorage.getInventory(block)` 取得之 `BlockMenu`），統計 `Map<ConveyorItemFingerprint, Integer>`，並緩存該指紋對應的單件展示用 `ItemStack` 複本（`amount = 1`）。

> **已知純視覺限制（須於指南書、道具 Lore 與說明中明示）**：指紋不含完整 `ItemMeta`；因此附魔具體詞條／等級不同、或自訂 PDC 內容不同的同材質同光澤物品會歸為同一指紋，展示圖示取該指紋緩存的單件複本，可能與實際搬運物品的細部 meta 不完全一致。此為純視覺限制，不影響任何真實物品。

### 2.3 兩種偵測模式

| 模式 | 判定邏輯 | 適用場景 |
| :--- | :--- | :--- |
| `DUAL_VERIFIED`（預設・雙端交叉驗證） | 同採樣週期內，計算來源減少量 $\Delta_{\text{out}} = \max(0, \text{prevSrc} - \text{currSrc})$ 與目標增加量 $\Delta_{\text{in}} = \max(0, \text{currDst} - \text{prevDst})$，取交集 $\min(\Delta_{\text{out}}, \Delta_{\text{in}})$ 作為確認傳輸量。 | 絕大多數箱子、木桶、倉庫、緩衝容器對接；精準排除玩家手動拿放與機器自然消耗。 |
| `SINGLE_SOURCE` / `SINGLE_TARGET`（單端監聽） | 僅追蹤來源減少或目標增加，並排除「最近 15 ticks 內有玩家對該容器觸發 `InventoryClickEvent` / `InventoryDragEvent`」的視窗。 | 終點為超高速消耗機器（同週期進料即消耗導致目標 diff 為 0）。 |

### 2.4 Slimefun `CargoNet` 即時連動驗證
- 系統透過 Slimefun 公開 API `CargoNet.getNetworkFromLocation(loc)` 與 `BlockStorage.checkID(loc)` 驗證：
  1. 起點必須為 `CARGO_NODE_INPUT`，終點必須為 `CARGO_NODE_OUTPUT` 或 `CARGO_NODE_OUTPUT_ADVANCED`。
  2. 所有中繼轉角點必須為 `CARGO_NODE`（物流連接節點）。
  3. 起點、所有中繼 `CARGO_NODE` 與終點必須屬於**同一張 `CargoNet`**，且起點與終點的 `BlockStorage.getLocationInfo(loc, "frequency")`（0～15）完全一致。
  4. 起點與終點依節點貼附朝向自動解析實際對應的容器或 Slimefun 機器 `BlockMenu` 座標。
- 每 20 ticks 隨休眠巡檢順便驗證節點有效性；若任一節點或 `CARGO_MANAGER` 被拆、斷網或頻道改掉，狀態切換為 `CARGO_DISCONNECTED` 並暫停動畫與採樣，待玩家修復物流後自動恢復。

## 3. 鋪設流程與 Create 風格幾何設計

### 3.1 鋪設操作流（完全依附真實 Slimefun 物流節點，Java 與基岩等效入口）
鋪設前，玩家須先依 Slimefun 原版規則放好 `CARGO_MANAGER`、輸入節點、沿線轉角所需的 `CARGO_NODE` 與同頻道輸出節點：

- **基岩版（Floodgate / Cumulus 表單主流程，無需潛行右鍵）**：
  - 玩家手持 **「視覺輸送帶捲」（`SFU_VISUAL_CONVEYOR_BELT`）** 點擊任意 Slimefun 物流節點時，開啟 Cumulus 表單，依當前狀態提供按鈕：**「設為起點（輸入節點）／新增中繼轉角（連接節點）／設為終點（輸出節點）／開啟連續加點模式／撤銷上一點／取消」**。
  - 預設每步由表單確認防誤觸；若玩家開啟 **「連續加點模式」**，後續點擊中繼 `CARGO_NODE` 直接加入轉角、點擊同網同頻道輸出節點自動完成建立，點擊空氣可隨時叫回表單取消或撤銷。
  - 點擊已建立輸送帶的任一端點節點時，表單顯示 **「管理此輸送帶」** 入口。
- **Java 版（Create 快捷手勢＋同款表單並存）**：
  - 保留流暢手勢：右鍵 `CARGO_NODE_INPUT` 設為起點 →（可選）右鍵同網中繼 `CARGO_NODE` 新增轉角（潛行左鍵撤銷上一點）→ 右鍵同網同頻道 `CARGO_NODE_OUTPUT`（／進階輸出）完成建立；潛行右鍵空氣或切換物品超過 60 秒自動取消。
  - 同時提供與基岩版一致的選單／管理入口（`/conveyor` 或點擊端點開啟）。

### 3.2 Create 風格幾何引擎（`ConveyorPathMath`）
純靜態幾何工具類（不依賴 Bukkit/Paper `Registry`，供 JUnit 5 完整測試）：
- **嚴格軸向與 45° 斜坡約束**：每一段相鄰節點 $(\Delta x, \Delta y, \Delta z)$ 必須滿足下列之一，否則拒絕連線並以繁體中文提示對齊方向：
  1. **水平正交直線**：$\Delta y = 0$，且（$\Delta x = 0$ 或 $\Delta z = 0$）。
  2. **45° 上下斜坡**：（$\Delta z = 0$ 且 $|\Delta y| = |\Delta x|$）或（$\Delta x = 0$ 且 $|\Delta y| = |\Delta z|$）。
- **長度與段數限制**：單段長度上限預設對齊 Create 為 `20.0` 格（可調），單條總長上限 `64.0` 格，最多 `8` 個中繼 `CARGO_NODE` 轉角，相鄰點距離須 `>= 1.0` 格。
- **插值採樣**：將所有合法線段轉為 `List<PathSegment>`，查詢 `sample(segments, distance)` 可 $O(k)$ 回傳 `(x, y, z, yaw, pitch)` 供 `ItemDisplay` 沿皮帶頂面平滑滑動。

## 4. 3D 視覺渲染與跨平台效能設計

### 4.1 Create 風格實體結構
所有顯示實體皆為執行期動態生成之非持久化實體（`setPersistent(false)`），並於 `PersistentDataContainer` 寫入 `NamespacedKey("sfutilitybridge", "visual_conveyor_entity")` 供開關服、區塊卸載與熱重載全圖回收。

| 實體類型 | 用途 | 數量估算 | 動畫與更新方式 |
| :--- | :--- | :--- | :--- |
| `BlockDisplay`（旋轉滾輪軸心） | 起點、終點與每個轉角 `CARGO_NODE` 處的滾輪 | 節點數各 1 個 | 運作時每 2 ticks 旋轉並設 `setInterpolationDuration(2)` |
| `BlockDisplay`（皮帶底板） | 每段水平／45° 斜坡的繃緊輸送帶主體 | 每段 1 個（拉長 `scale`） | 靜態定位，建立時一次套用 `Transformation` |
| `BlockDisplay`（細護欄，可選） | 皮帶兩側邊框 | 每段 2 個（簡化／降級模式關閉） | 靜態定位 |
| `BlockDisplay`（滾動橫紋） | 營造 Create 皮帶滾動感的橫條 | 每 2 格約 1 條（簡化／降級模式關閉） | 每 2 ticks 依相位推進並設 `setInterpolationDuration(2)` |
| `ItemDisplay`（傳輸物品） | 偵測到 Slimefun 物流搬運的實際物品模型 | 單條上限預設 `12` 個 | 每 2 ticks 推進進度並以 `teleport` + `setTeleportDuration(2)` 移動 |

### 4.2 四種預設外觀主題（`ConveyorTheme`）
可於單條控制台隨時切換，不需重鋪：
- `INDUSTRIAL_RUBBER`（經典黑膠・Create 風格）：深板岩磚底板＋黑羊毛橫紋＋鐵軸心。
- `HAZARD_YELLOW`（工業黃黑）：黑混凝土底板＋黃黑警示橫紋＋平滑石邊框。
- `COPPER_FACTORY`（銅件工坊）：切製銅邊框＋深色橡木皮帶，與 `kinetic/`、`crusher/` 一致。
- `SCIFI_CYAN`（科技光帶）：海晶燈／青色陶土發光條紋，適合搭配 `portal/` 基地。

### 4.3 GCP 友善安全閥、智慧降級與基岩版相容
- **單條流量節流**：大流量搬運（例如一次 64 個）依 `min-spawn-interval-ticks`（預設 4 ticks）最多拆成 2～3 個連續滑動圖示，受 `max-items-per-belt`（預設 12）保護，絕不洗爆實體。
- **48 格自動休眠**：每 20 ticks 檢查包圍盒周圍 `visual-active-radius`（預設 48 格）內是否有在線玩家；無人時立即移除實體並暫停快照，有人靠近時喚醒並重置初始快照。
- **全服安全閥與優先級降級（`ConveyorBudgetPolicy`）**：
  - 針對 GCP 生存服預設 **`max-total-display-entities: 1500`** 與 **`max-active-belts: 80`**。
  - 當活躍輸送帶總數或總展示實體觸頂時，依序排序保留完整動畫：**① 最近 60 秒內有偵測到物品流動（`lastTransferTick` 較新）優先 → ② 距離最近在線玩家較近優先**。
  - 排在額度之外的空轉／較遠輸送帶自動降級為 **「僅顯示皮帶底板、停用滾輪／橫紋／物品圖示與快照」**，並於控制台標示 **「已達全服顯示上限」**。
- **基岩版友善模式**：物品移動使用 `teleport` + `setTeleportDuration(2)` 避免 Geyser 矩陣補間偏移；`bedrock-friendly-mode: true` 時，若僅有基岩版玩家觀看則自動省略滾動橫紋以維持手機端 FPS。

## 5. Slimefun 道具、指令、權限與介面（Java + Bedrock）

### 5.1 Slimefun 道具註冊
註冊於 `SfuGuideCategoryRegistry.SfuSubCategory.LOGISTICS`：
- **視覺輸送帶捲**（`SFU_VISUAL_CONVEYOR_BELT`）
  - 配方類型：增強型合成台（`ENHANCED_CRAFTING_TABLE`）
  - 建議材料：Slimefun **`CARGO_MOTOR`（貨運馬達）** × 1 ＋ 乾燥的海帶塊 × 4 ＋ 黑羊毛 × 2 ＋ 紅石 × 2（自然卡在已解鎖黏液科技物流之後，且零金錢費用）。
  - Lore 明確註記：① 須先架設 Slimefun 物流網路並綁定同網同頻道節點；② 100% 純視覺不碰真實物品；③ 同材質同光澤之細部附魔／PDC 差異在視覺上合併顯示。

### 5.2 指令與權限（同步更新 `plugin.yml`）

| 指令 | 說明 | 權限節點 |
| :--- | :--- | :--- |
| `/conveyor`（別名 `/belt`） | 開啟個人視覺輸送帶清單 GUI（基岩版開 Cumulus 表單） | `sfutilitybridge.conveyor.use`（預設 `true`） |
| `/conveyor list` | 列出自己的輸送帶座標、頻道、狀態與近期流量 | `sfutilitybridge.conveyor.use` |
| `/conveyor toggle` | 切換個人是否觀看視覺輸送帶動畫（預留） | `sfutilitybridge.conveyor.use` |
| `/conveyor cleanup` | 管理員強制清理殘留展示實體並重新同步 | `sfutilitybridge.conveyor.admin`（預設 `op`） |
| `/sfbridge reload conveyor` | 透過 `BridgeModule` 單獨熱重載設定與視覺實體 | `sfutilitybridge.admin` |

額外豁免權限：`sfutilitybridge.conveyor.bypass`（豁免單人條數與長度上限，預設 `op`）。

### 5.3 雙平台管理控制台（Java `BaseMenu` ＋ 基岩 `BedrockConveyorForm`）
- **輸送帶總覽清單**：顯示起終點座標、綁定頻道（#0～#15）、即時狀態（運作中／休眠中／物流斷線／已達全服顯示上限）與近 1 分鐘偵測傳輸數。
- **單條設定面板**：
  - 切換偵測模式（`雙端交叉驗證` / `僅監聽來源` / `僅監聽目標`）
  - 切換外觀主題（4 種主題循環）
  - 調整滑動速度（慢速 2.0 格/秒、標準 3.5 格/秒、高速 5.5 格/秒）
  - 暫停／啟用該條輸送帶
  - 高亮標示起點、中繼 `CARGO_NODE` 與終點（5 秒粒子提示）
  - **刪除輸送帶**（提供二次確認步驟；刪除絕不影響原本的 Slimefun 物流節點與容器）

## 6. 領地保護、安全邊界與資料庫設計

### 6.1 領地保護與安全檢查
- 建立或修改時，起點、所有中繼 `CARGO_NODE` 與終點均須通過 `LandManager` 的建置／容器互動權限檢查；非擁有者且無管理權限者不得修改或刪除他人輸送帶。
- 每次採樣快照與節點檢查前強制驗證 `world.isChunkLoaded(chunkX, chunkZ)`，未載入區塊直接跳過。
- `ConveyorMenu` 嚴格過濾 `Q`／數字鍵／`F` 誤觸與快速連點；所有資料庫寫入走非同步執行緒，所有實體與容器讀取嚴格限制於主執行緒。

### 6.2 資料庫遷移（`moduleId = "conveyor"`, `version = 1`）
透過 `DatabaseManager#registerMigration(...)` 註冊，統一支援 SQLite / MySQL / MariaDB（無資料庫時降級本地 YAML `conveyors.yml`）：

```sql
CREATE TABLE IF NOT EXISTS {prefix}visual_conveyors (
    id VARCHAR(36) PRIMARY KEY,
    owner_uuid VARCHAR(36) NOT NULL,
    world_name VARCHAR(64) NOT NULL,
    input_node_x INT NOT NULL,
    input_node_y INT NOT NULL,
    input_node_z INT NOT NULL,
    output_node_x INT NOT NULL,
    output_node_y INT NOT NULL,
    output_node_z INT NOT NULL,
    relay_nodes_json TEXT NOT NULL,
    cargo_frequency INT NOT NULL,
    detect_mode VARCHAR(24) NOT NULL DEFAULT 'DUAL_VERIFIED',
    theme VARCHAR(32) NOT NULL DEFAULT 'INDUSTRIAL_RUBBER',
    speed_blocks_per_sec DOUBLE NOT NULL DEFAULT 3.5,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at BIGINT NOT NULL
);
```

> 資料庫**完全不儲存任何物品資料**，僅儲存 Slimefun 物流節點座標拓撲與外觀／偵測設定。

## 7. 設定檔規劃（`src/main/resources/gameplay/visual-conveyor.yml`）

```yaml
# ==============================================================================
# SFUtilityBridge 視覺輸送帶設定（gameplay/visual-conveyor.yml）
# ------------------------------------------------------------------------------
# 純 Slimefun CargoNet 專用、Create 風格 3D 純視覺輸送帶（100% 只讀不碰物品）
# 修改後輸入 /sfbridge reload conveyor 即可熱重載。
# ==============================================================================

visual-conveyor:
  # 大型新系統預設關閉，管理員確認後再開
  enabled: false
  # 每名玩家可建立之視覺輸送帶上限（OP 與 sfutilitybridge.conveyor.bypass 豁免）
  max-per-player: 16
  # 單段最大長度（預設對齊 Create 為 20 格）、單條最大總長與最多中繼 CARGO_NODE 數
  max-segment-length-blocks: 20.0
  max-total-length-blocks: 64.0
  max-relay-nodes: 8
  # 3D 渲染與快照偵測的可視半徑（格）：超過距離無在線玩家時自動休眠
  visual-active-radius: 48.0
  # GCP 友善全服上限：觸頂時依「近 60 秒有流動 → 距離玩家近」優先保留，其餘降級僅顯示底板
  max-total-display-entities: 1500
  max-active-belts: 80
  active-flow-priority-seconds: 60
  # 容器快照採樣間隔（ticks，建議 5～10，對齊 Slimefun 預設物流週期）
  sample-interval-ticks: 10
  # 單條輸送帶同時最多顯示的 3D 物品數（大流量自動節流，保護客戶端 FPS）
  max-items-per-belt: 12
  # 同一條輸送帶新生成物品動畫的最小間隔（ticks）
  min-spawn-interval-ticks: 4
  # 是否顯示兩側細護欄與滾動橫紋（關閉可進一步減少實體數）
  render-rails: true
  render-moving-slats: true
  # 僅有基岩版玩家觀看時是否自動簡化橫紋動畫以維持手機端流暢度
  bedrock-friendly-mode: true
```

## 8. 套件檔案結構與實作驗證計畫

### 8.1 新增與修改檔案清單
- **新增套件 `com.kubryan.sfutilitybridge.conveyor`**：
  - `ConveyorModels.java`（資料紀錄、`DetectMode`、`ConveyorTheme`、`ConveyorItemFingerprint`、`BeltVisualState`）
  - `ConveyorPathMath.java`（Create 正交／45° 斜坡驗證、單段 20 格上限、折線採樣）
  - `ConveyorDiffEngine.java`（純邏輯快照比對、雙端交集與單端過濾）
  - `ConveyorBudgetPolicy.java`（全服 1500 實體／80 條上限與「近期有流動 → 距離近」優先排序降級純邏輯）
  - `ConveyorRepository.java`（SQLite/MySQL/MariaDB 遷移 v1 與 YAML 降級）
  - `ConveyorRenderer.java`（Create 滾輪／底板／橫紋／物品之非持久化 Display 管理、48 格休眠與回收）
  - `ConveyorSlimefunRegistry.java`（註冊 `SFU_VISUAL_CONVEYOR_BELT` 至 `LOGISTICS` 分類）
  - `ConveyorManager.java`（`CargoNet` 拓撲與頻道驗證、鋪設狀態機、領地檢查、快照排程、`BridgeModule` 整合）
  - `ConveyorMenu.java`（Java 版清單與單條控制台 GUI）
  - `ConveyorCommand.java`（`/conveyor` 指令與 Tab 補全）
- **新增基岩版表單**：`bedrock/BedrockConveyorForm.java`（鋪設步驟表單、連續加點模式、端點管理入口與二次確認刪除，掛接至 `BedrockFormManager`）。
- **既有檔案最小改動**：
  - `ConfigManager.java`：新增 `VISUAL_CONVEYOR_PATH = "gameplay/visual-conveyor.yml"`。
  - `SFUtilityBridge.java`：初始化並向 `ModuleRegistry` 註冊 `conveyor` 模組。
  - `plugin.yml`：註冊 `/conveyor` 指令與權限節點。
  - `src/main/resources/gameplay/visual-conveyor.yml`：新增預設設定檔。

### 8.2 測試與實機驗證清單
- **JUnit 5 單元測試（`src/test/java/.../conveyor/`，不呼叫 Paper `Registry`）**：
  - [x] `ConveyorPathMathTest`：水平正交、45° 上下斜坡通過；歪斜線、單段超過 20 格、總長超過 64 格拒絕；距離採樣座標與每 2 格分段數驗證。
  - [x] `ConveyorDiffEngineTest`：雙端交叉驗證（正常傳輸、手動拿取不誤觸、機器消耗不誤觸）、單端互動視窗排除、藥水／附魔指紋區分與同時顯示上限節流。
  - [x] `ConveyorBudgetPolicyTest`：全服 1500 實體／80 條上限觸發時，「近 60 秒有流動」與「距離玩家近」優先保留完整動畫，空轉／較遠輸送帶降級為僅顯示底板。
  - [x] `ConveyorRepositoryTest`：記憶體內 SQLite 遷移 v1、CRUD、1 對多分流／重複配對攔截、反序列化中繼節點 JSON 與 YAML 降級驗證。
- **建置與圖鑑驗證**：
  - [x] 執行 `.\gradlew.bat build --no-daemon` 全數編譯與單元測試通過（2027-01-02）。
  - [x] 執行 `node web/scripts/extract-data.mjs` 同步 `SFU_VISUAL_CONVEYOR_BELT` 至 `web/src/data/catalog.json` 與 `planner-web-catalog-ids.txt`（259 筆）。
- **實機驗證（Java + 基岩版，待部署至正式／測試服目視確認）**：
  - [ ] 確認預設 `enabled: true` 啟動正常，並支援 `/sfbridge reload conveyor` 熱重載。
  - [ ] 驗證未接入同 `CargoNet`、不同頻道、或非 Slimefun 節點時明確拒絕建立；拆掉 `CARGO_MANAGER` 或中繼 `CARGO_NODE` 後輸送帶自動停機並於清單置頂標紅。
  - [ ] 驗證 Slimefun `CARGO_NODE_INPUT` → `CARGO_NODE` → `CARGO_NODE_OUTPUT` 搬運礦石、不同藥水與附魔物品時正確於槽型深板岩台階＋兩側銅條間滑動顯示，且頭顱機匣無侵入不影響原版右鍵設定。
  - [ ] 驗證離開 48 格休眠再返回、`/conveyor toggle` 個人隱藏、`/sfbridge reload conveyor`、關服重開後無幽靈實體殘留。
  - [ ] **基岩版驗證**：手持輸送帶捲點擊節點透過 Cumulus 表單（含連續加點模式）完成鋪設，點擊端點由表單進入「管理」切換主題／模式與二次確認刪除，全程不需潛行右鍵。

## 9. 設計定案與實作決議紀錄（2026-12-28 ～ 2027-01-02）

1. **預設啟用**：經 2027-01-02 實作前對齊，調整為預設 `visual-conveyor.enabled: true`（支援 `/sfbridge reload conveyor` 熱切換）。
2. **純 Slimefun 原版物流尊重與 1 對多拓撲**：嚴格限定同張 `CargoNet`、同頻道的 `CARGO_NODE_INPUT` → 中繼 `CARGO_NODE` → `CARGO_NODE_OUTPUT`（／進階輸出），允許 1 對多分流、多對 1 匯流與共用中繼節點（禁止相同 `(input, output)` 重複配對）；配方使用 `CARGO_MOTOR` 且工具可重複使用不消耗；Slimefun 機器 `BlockMenu` 優先掃描 `WITHDRAW`/`INSERT` 槽位並歸一化 `DoubleChest`。
3. **Create 風格槽型深板岩＋兩側銅條與無侵入頭顱機匣**：
   - 單段嚴格限制水平正交或 45° 斜坡（上限 20 格，每 2 格分段拼接防拉伸）。
   - 預設主題採 `POLISHED_DEEPSLATE_SLAB` 槽型半高基底（寬 `0.84` × 高 `0.44` 貼齊 `y = 0.0`）＋左右 `WAXED_CUT_COPPER` 導軌細條（寬 `0.08` × 高 `0.50`，總寬 `1.00`）＋薄型滾動橫紋。
   - 端點與中繼節點保留真實 Slimefun 方塊與 `BlockStorage`，外層以無碰撞 `0.66×0.58×0.66` `BlockDisplay` 滾輪機匣＋旋轉軸心＋頂部對應頻道 0～15 羊毛色環完整包覆頭顱（共用中繼點自動去重防 Z-fighting）。
4. **雙端操作入口與個人開關**：空手／他物右鍵一律放行給 Slimefun 原版節點 GUI；Java 手持捲軸右鍵既有端點開管理 GUI（內附「＋由此建立新輸送帶」）、潛行右鍵既有起點直接拉新；基岩點擊節點開 Cumulus 表單並支援連續加點模式；`/conveyor toggle` 實作 `Player#hideEntity`/`showEntity` 並整合 `PlayerPreferencesManager` 持久化。
5. **共居維護與斷線清理**：允許擁有者、同領地 `BUILD+CONTAINER` 成員與 OP 管理；斷線條目保留於 DB 並置頂標紅，附一鍵清理斷線按鈕（二次確認）。
6. **系統整合**：同步新增 Slimefun 研究 `#850028`（視覺輸送帶，15 級）、Java／基岩主選單「黏液科技」頁籤入口與 `web/` 圖鑑站同步（259 筆）。
7. **名稱統一**：中文統一為「視覺輸送帶」，英文識別字維持 `visual_conveyor`。
