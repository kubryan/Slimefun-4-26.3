# SFUtilityBridge 通量無線電力網路（Flux Wireless Energy）設計規格書（✅ 已實作）

> 狀態：✅ 已實作（完成日期：2026-12-25，驗證：`.\gradlew.bat build --no-daemon` → `BUILD SUCCESSFUL in 27s`，零新增編譯警告，`FluxEnergyTest` 與全數 JUnit 5 離線測試通過）
> 適用版本：Paper / Purpur `26.3`、Java `25`、Slimefun4 `RC-37`、Floodgate / Geyser 雙端相容
> 歸屬分類：Slimefun 指南 `SFUtilityBridge 擴充總覽 → 物流與傳送（SfuSubCategory.LOGISTICS）`

### 訪談定案修訂紀錄（2026-12-25）
- **外觀載體**：三件套改用原版完整方塊（`SCULK_CATALYST` 總控制台、`WAXED_OXIDIZED_COPPER_BULB` 輸入點、`WAXED_COPPER_BULB` 輸出點，且銅燈運作時自動亮燈、停機熄燈；可於 `gameplay/storage.yml` 自訂覆寫），兼顧基岩版最佳 FPS 與零撞塊、零爆炸風險。
- **緩衝電量池**：單網路預設緩衝池由 `200,000 J` 調高至 **`500,000 J`**（維持精簡三件套，不增設第四種儲電方塊）。
- **防同網回流迴路**：Point 計算 `EnergyNet` 需求時強制排除所有 `SFU_FLUX_PLUG`；同能源網偵測到同網路 Plug＋Point 時立即暫停回流並於 GUI／Jade HUD 顯示迴路警告。
- **拆裝與小隊退隊**：拆下 Plug／Point 還原為乾淨可堆疊物品；刪除網路須二次確認並清空殘餘緩衝電量；`SQUAD` 隊友退隊後即刻撤銷編輯權，既有節點維持供電且擁有者可遠端一鍵解綁。
- **遠端監控 `/flux` 與主選單整合**：新增 `/flux`（別名 `/fluxnet`、`/fe`）與主選單「黏液科技」下排對稱入口，支援遠端檢視流量／在線節點數、遠端緊急切換總開關與遠端解綁節點。
- **領地權限對齊**：放置檢查 `PLACE`、破壞檢查 `DESTROY` + `SF_MACHINE_BREAK`、操作介面檢查 `USE` + `SF_MACHINE_USE`；研究項目 `flux_wireless_energy` 編號 `850017`（預設 35 級）。

---

## 1. 功能定位與核心共識

仿照知名模組 **Flux Networks** 的核心無線傳電體驗，專注於 **Slimefun 機器與能源網路之間的跨世界無線電力傳輸**，完整相容 Slimefun 本體與所有擴充插件（如 InfinityExpansion、FluffyMachines 等）的發電機、電容與消費機器，且兼顧 Java 與基岩版雙端單擊操作體驗。

### 已確認設計邊界
- **核心三件套（全部採用 Slimefun 自訂材質頭顱，黑色紅光能量核心風格）**：
  1. **通量總控制台（`SFU_FLUX_CONTROLLER`）**
  2. **通量輸入點（`SFU_FLUX_PLUG`）**
  3. **通量輸出點（`SFU_FLUX_POINT`）**
- **強制核心模式**：每條無線電力網路必須先放置並綁定 **1 座運作中的通量總控制台**，該網路底下的輸入點與輸出點才會開始運作（未放置、被拆除或總開關關閉時暫停傳電，但保留網路設定、節點綁定與緩衝電量）。
- **中後期高階定位**：配方採用強化合金錠、進階電路板、大型／黑金剛石電容與終界素材，並納入 `SfuResearchRegistry` 經驗研究解鎖。
- **跨世界零損耗**：主世界、地獄、終界與資源界互通，傳輸損耗為 `0%`。
- **原版平衡預設流量**：單節點預設上限 **`16,384 J / sf-tick`**（約 `32,768 J/s`），單網路內建緩衝電量池 **`200,000 J`**（皆可於 `gameplay/storage.yml` 彈性調整，內部以 `long` 儲存防 `int` 溢位）。
- **純方塊輸電定位**：**不做個人隨身裝備無線充電**（不實作玩家背包 `Rechargeable` 掃描），把效能與架構專注在基地／工廠能源調度。
- **零經濟依賴**：不使用 Vault 或任何金幣機制。

---

## 2. 系統架構與資料流

```mermaid
flowchart LR
    subgraph GenBase["發電基地（主世界／地獄／資源界）"]
        G1["Slimefun 發電機／電容"]
        R1["能源調節器 EnergyRegulator"]
        PLUG["通量輸入點 Flux Plug\n(EnergyNetComponent: CONSUMER)"]
        G1 --> R1 --> PLUG
    end

    subgraph Cloud["無線電力網路（FluxNetwork，強制綁定 1 座 Controller）"]
        CTRL["通量總控制台 Flux Controller\n總開關｜權限｜流量統計｜節點總覽"]
        BUF["網路緩衝電量池\n預設 200,000 J (long)\n依優先級收電／公平分電"]
        CTRL -. 啟用判定 .-> BUF
    end

    subgraph UseBaseA["用電基地 A（能源網模式）"]
        POINT_A["通量輸出點 Flux Point\n(EnergyNetProvider: GENERATOR)"]
        R2["能源調節器 EnergyRegulator"]
        M1["所有 Slimefun 與擴充機器"]
        POINT_A --> R2 --> M1
    end

    subgraph UseBaseB["用電基地 B（單機直充模式）"]
        POINT_B["通量輸出點 Flux Point\n無調節器時自動 6 面鄰接直充"]
        M2["單台相鄰 EnergyNetComponent 機器"]
        POINT_B --> M2
    end

    PLUG -- "依優先級與限流抽電" --> BUF
    BUF -- "跨世界 0% 損耗\n依優先級＋公平比例分電" --> POINT_A
    BUF -- "跨世界 0% 損耗" --> POINT_B
```

---

## 3. 三大核心方塊與 Slimefun 整合規格

### 3.1 外觀載體與材質頭顱
三種方塊皆以 `SlimefunItemStack` 自訂頭顱材質（Base64 材質雜湊，設定檔可覆寫）呈現黑色黑曜石底＋紅／綠／青能量光紋，避免與儲物網路的 `LODESTONE`/`BEACON` 及區塊加載器的 `CRYING_OBSIDIAN` 視覺混淆：

| Slimefun ID | 顯示名稱 | 視覺風格 | Slimefun 介面角色 |
| :--- | :--- | :--- | :--- |
| `SFU_FLUX_CONTROLLER` | `&c&l通量總控制台` | 紅黑能量核心頭顱 | 一般 `SlimefunItem`（網路中樞） |
| `SFU_FLUX_PLUG` | `&a&l通量輸入點` | 翠綠紅黑輸入核心頭顱 | `EnergyNetComponent`（`CONSUMER`）＋ `BlockTicker` |
| `SFU_FLUX_POINT` | `&b&l通量輸出點` | 霓虹青紅黑輸出核心頭顱 | `EnergyNetProvider`（`GENERATOR`）＋ `BlockTicker` |

### 3.2 合成配方與研究門檻（中後期高階）
統一註冊於 `SfuSubCategory.LOGISTICS`，並於 `SfuResearchRegistry` 新增研究項目 `flux_wireless_energy`（預設需 35 級經驗，可於 `gameplay/survival.yml` 調整，設 `0` 免研究）：

1. **通量總控制台（`SFU_FLUX_CONTROLLER`）** — 強化工作台
   - 上排：`REINFORCED_ALLOY_INGOT`、`ENDER_EYE`、`REINFORCED_ALLOY_INGOT`
   - 中排：`ADVANCED_CIRCUIT_BOARD`、`CARBONADO_EDGED_CAPACITOR`、`ADVANCED_CIRCUIT_BOARD`
   - 下排：`OBSIDIAN`、`REDSTONE_BLOCK`、`OBSIDIAN`
2. **通量輸入點（`SFU_FLUX_PLUG`）** — 強化工作台（一次產出 1 個）
   - 上排：`REINFORCED_ALLOY_INGOT`、`REDSTONE_BLOCK`、`REINFORCED_ALLOY_INGOT`
   - 中排：`BASIC_CIRCUIT_BOARD`、`LARGE_CAPACITOR`、`BASIC_CIRCUIT_BOARD`
   - 下排：`OBSIDIAN`、`ENDER_PEARL`、`OBSIDIAN`
3. **通量輸出點（`SFU_FLUX_POINT`）** — 強化工作台（一次產出 1 個）
   - 上排：`REINFORCED_ALLOY_INGOT`、`GLOWSTONE`、`REINFORCED_ALLOY_INGOT`
   - 中排：`BASIC_CIRCUIT_BOARD`、`LARGE_CAPACITOR`、`BASIC_CIRCUIT_BOARD`
   - 下排：`OBSIDIAN`、`ENDER_PEARL`、`OBSIDIAN`

> 註：配方皆採用 `SlimefunItems` 原生常數，不依賴任何第三方擴充插件。

---

## 4. 電力調度、雙模式輸出與優先級演算法

### 4.1 強制總控制台啟動規則
- 每個 `FluxNetwork` 記錄唯一 `controllerBlockKey`（世界＋座標）與 `controllerEnabled`（總開關）。
- **網路運作條件**：`controllerBlockKey != null && controllerEnabled == true`（且若 `config` 開啟 `require-controller-chunk-loaded: true` 時才額外要求總控制台所在區塊已載入；**預設為 `false`**，只要總控制台方塊存在且未被破壞，發電／用電端各自載入即可正常傳輸，避免玩家離開主家後斷電）。
- 若總控制台被拆除或爆炸摧毀：
  - 立即清空 `controllerBlockKey`，網路轉為 `NO_CONTROLLER` 停機狀態。
  - 所有 Plug 與 Point 的綁定關係、優先級、限流與網路緩衝電量皆完整保留；主人日後在任意位置重新放回 1 座總控制台並綁定該網路，立即恢復運作。
- 每條網路僅允許綁定 1 座總控制台；若想搬遷總控制台，拆掉舊的即可重新綁定新的。

### 4.2 輸入端（Flux Plug）收電流程
- `FluxPlugBlock` 實作 `EnergyNetComponent`：
  - `getEnergyComponentType()` → `EnergyNetComponentType.CONSUMER`
  - `getCapacity()` → 等於 `maxTransferPerTick`（預設 `16,384 J`），作為該節點單 tick 吸收緩衝。
- 運作機制：
  1. 所在能源網的 `EnergyRegulator` 每 Slimefun tick 自動把發電機／電容的電力灌進 Plug 的 `BlockStorage` 充能緩衝。
  2. Flux 統一調度器於每 Slimefun tick（與 `BlockTicker` 對齊）依 **優先級由高到低** 處理各已啟用且已載入的 Plug：
     - 計算本 tick 可抽取上限：`take = min(plugCharge, effectiveLimit, networkRemainingSpace)`。
     - 原子扣除 `plug.removeCharge(loc, take)`，再累加至 `network.bufferEnergy += take`，同時記錄該 Plug 本 tick 的 `lastTransferJ` 與網路 `tickInputJ`。
     - 若網路未綁定有效總控制台或已關閉總開關，Plug 停止抽取（自身緩衝滿後即不再吃發電網的電，絕不浪費發電燃料）。

### 4.3 輸出端（Flux Point）雙模式供電流程（防雙倍充電核心設計）
`FluxPointBlock` 實作 `EnergyNetProvider`（`EnergyNetComponentType.GENERATOR`）：
- **模式 A：能源網模式（預設，優先權最高）**
  - 當該 Point 位於某個 Slimefun `EnergyNet` 範圍內（亦即 `EnergyNet.getNetworkFromLocation(loc) != null`）時，Slimefun 原生調節器每 Slimefun tick 會自動呼叫 `getGeneratedOutput(loc, config)`。
  - 調度器依據該 Point 的**優先級**與**限流上限**，從網路緩衝池預配／扣減本 tick 額度，並透過 `getGeneratedOutput` 回傳精確 `int` 電量交給能源網分配給所有機器與電容。
  - **防無謂浪費電**：回傳前檢查目標能源網實際可消耗／儲存空間（或由 Point 預留小型本地緩衝並只請求能源網實際缺口），避免網路緩衝池被空轉能源網憑空燒乾！
    - 精準做法：計算 `EnergyNet` 內所有 `consumers` 與 `capacitors` 的剩餘空槽總和 `netDemand`，本 tick 實際從網路緩衝池提取 `grant = min(netDemand, pointQuota)` 回傳給 `getGeneratedOutput`！如此當用電基地所有機器與電容皆已滿電時，`netDemand == 0`，無線網路消耗 **`0 J`**！
- **模式 B：單機 6 面自動直充模式（免能源調節器）**
  - 當該 Point **不在任何 `EnergyNet` 覆蓋範圍內**（`EnergyNet.getNetworkFromLocation(loc) == null`）時，於 `BlockTicker` 檢查自身 6 個相鄰面（`UP / DOWN / NORTH / SOUTH / EAST / WEST`）：
    - 篩選出相鄰的 `EnergyNetComponent`（排除 `NONE`、排除 `GENERATOR`、排除另一顆 `SFU_FLUX_PLUG` 以**徹底杜絕無限循環迴路**！）。
    - 計算相鄰機器實際缺口 `deficit = max(0, comp.getCapacity() - comp.getCharge(adjLoc))`。
    - 從網路緩衝池扣除實際配額 `grant = min(deficit, remainingQuota)`，直接呼叫 `comp.addCharge(adjLoc, grant)`。
- **防雙倍充電保證**：同一個 Slimefun tick 內，Point 進入模式 A（被 `EnergyNet` 呼叫）時即標記 `servedByEnergyNetTick`，模式 B 直接跳過，**絕對不會同時執行能源網供電＋鄰接直充**。

### 4.4 優先級與公平比例分配演算法（純邏輯可測）
假設同一條無線網路目前緩衝電量為 `available`，共有多個已啟用且有需求的 Point：
1. 依 `priority`（`-100 ~ +100`）由高至低分組。
2. 逐組處理：
   - 若該優先級組的總需求 `groupDemand <= available`：全組每個節點拿滿各自需求，`available -= groupDemand`。
   - 若 `groupDemand > available`（電量吃緊）：同優先級內按需求比例公平分配 `share_i = floor(available * demand_i / groupDemand)`，餘數依穩定順序補 1 J，避免某單一節點把整組電吃乾導致其他同級機器停擺。
   - `available` 歸零後，較低優先級組本 tick 配額為 `0`。

---

## 5. 權限安全模型與領地／小隊整合

### 5.1 網路存取模式（`FluxAccessMode`）
| 模式 | 說明 | 誰可綁定新節點／檢視流量 | 誰可改名／改權限／刪網路 |
| :--- | :--- | :--- | :--- |
| `PRIVATE`（預設） | 私人網路 | 僅擁有者＋手動授權成員（`authorizedMembers`） | 僅擁有者（與管理員） |
| `SQUAD` | 統一小隊共用 | 擁有者＋授權成員＋與擁有者同小隊之現任隊友 | 僅擁有者（與管理員） |
| `PASSWORD` | 密碼保護 | 擁有者＋輸入正確密碼驗證過的授權成員 | 僅擁有者（與管理員） |

- 密碼一律以 **SHA-256 + 隨機鹽值** 雜湊儲存，絕不寫入明碼至資料庫或日誌；更換密碼不會踢除已授權成員（除非擁有者於成員清單手動移除）。
- 若網路切換為 `SQUAD`，隊友離開小隊後即刻喪失綁定與管理權限（與 `SquadModule` 動態即時查詢連動，不留幽靈權限）。

### 5.2 領地保護與防刷電／防套娃安全邊界
- **領地權限**：
  - 放置任一通量方塊：檢查 `LandFlag.SF_MACHINE_PLACE` 與 `PLACE`。
  - 破壞任一通量方塊：檢查 `LandFlag.SF_MACHINE_BREAK` 與 `DESTROY`。
  - 右鍵開啟節點設定介面：檢查 `LandFlag.SF_MACHINE_USE` 與 `USE`（且還需通過該網路的存取權限才能更改綁定或限流）。
- **防刷電與防複製**：
  - 單節點與單網路的所有電量扣減皆於主執行緒同步完成（Slimefun `BlockTicker` 與 `EnergyNet` 同在伺服器主執行緒），無併發競態條件。
  - 拆除 Plug 時，其未抽出之本地緩衝電量直接隨方塊歸零（與原版 Slimefun 電容相同），絕不透過反覆拆裝刷電。
  - 拆除 Point 時，立刻從網路登錄表移除，不殘留幽靈節點。
  - **方塊打包箱黑名單**：三種方塊皆為 Slimefun 方塊，已自動受 `CardboardBoxModule` 既有 Slimefun 黑名單攔截，無法打包套娃。
  - **防迴路自充**：單機 6 面直充模式明確跳過 `SFU_FLUX_PLUG` 與 `EnergyNetProvider`，避免 Plug 貼 Point 原地空轉洗流量統計。

---

## 6. 資料模型與持久化設計

整合專案既有的 `DatabaseManager`（SQLite／MySQL 雙後端）與 YAML 自動備援（`gameplay/flux-networks.yml`），跟隨 `ChunkLoaderRepository` 與 `SquadRepository` 的既定慣例：

### 資料表 1：`sfu_flux_networks`
| 欄位 | 型別 | 說明 |
| :--- | :--- | :--- |
| `network_id` | `VARCHAR(36)` PK | 網路 UUID |
| `owner_uuid` | `VARCHAR(36)` | 建立者 UUID |
| `owner_name` | `VARCHAR(32)` | 建立者名稱快取 |
| `name` | `VARCHAR(32)` | 網路名稱（全服擁有者內不重複） |
| `color` | `VARCHAR(16)` | 代表色（16 色，用於選單與 Jade 標示） |
| `access_mode` | `VARCHAR(16)` | `PRIVATE` / `SQUAD` / `PASSWORD` |
| `password_hash` | `VARCHAR(128)` | 加鹽 SHA-256 雜湊（可空） |
| `buffer_energy` | `BIGINT` | 當前緩衝池電量（`0 .. bufferCapacity`） |
| `controller_key` | `VARCHAR(128)` | 綁定之總控制台 `world:x,y,z`（可空） |
| `controller_enabled` | `BOOLEAN` | 總控制台開關（預設 `true`） |
| `members_json` | `TEXT` | 已授權成員 UUID 列表 |
| `created_at` | `BIGINT` | 建立時間戳 |

### 資料表 2：`sfu_flux_nodes`
| 欄位 | 型別 | 說明 |
| :--- | :--- | :--- |
| `block_key` | `VARCHAR(128)` PK | `world:x,y,z` |
| `world_name` | `VARCHAR(64)` | 世界名稱 |
| `x`, `y`, `z` | `INT` | 方塊座標 |
| `node_type` | `VARCHAR(16)` | `CONTROLLER` / `PLUG` / `POINT` |
| `owner_uuid` | `VARCHAR(36)` | 放置者 UUID |
| `network_id` | `VARCHAR(36)` | 所屬網路 UUID（未綁定時可空） |
| `label` | `VARCHAR(32)` | 玩家自訂節點名稱（預設依世界＋類型） |
| `enabled` | `BOOLEAN` | 單節點獨立開關 |
| `priority` | `INT` | `-100 ~ +100`（預設 `0`） |
| `transfer_limit` | `INT` | 單 sf-tick 上限（`0` 代表使用伺服器上限封頂） |

- **存檔策略**：平時純記憶體高速讀寫，每 30 秒批次非同步寫回異動資料（dirty flag）；網路建立／刪除／權限變更／節點拆裝立即非同步落盤；關服時同步落盤（`shutdown()`）。

---

## 7. 雙端 UI、指令與 Jade HUD 整合

### 7.1 Java 版 54 格雙色主題化 GUI（全面單擊友善，套用 `GuiTheme`）
1. **通量總控制台介面（`FluxControllerMenu`）**：
   - 未綁定網路時：顯示「`+ 建立新無線電力網路`」與「`綁定既有網路（僅限尚未放置總控制台者）`」。
   - 已綁定網路時分為 3 個單擊頁籤：
     - **總覽頁**：總開關、緩衝電量進度條、即時總輸入／總輸出（`J/s`）、Plug／Point 數量、網路改名／換色／切換權限模式（私有／小隊／密碼）、刪除網路（二次確認）。
     - **節點清單頁（支援分頁）**：列出全部已綁定 Plug 與 Point（顯示名稱、所在世界與座標、即時 J/s、優先級、開關狀態；單擊可直接切換該節點啟停或調整優先級）。
     - **成員管理頁**：檢視與移除受邀／密碼加入成員，或新增受邀玩家（聊天輸入 ID）。
2. **輸入點／輸出點設定介面（`FluxNodeMenu`）**：
   - **節點狀態卡**：顯示所屬網路（未綁定／無總控制台／運作中）、目前模式（能源網／單機直充）與即時流量 `J/s`。
   - **單擊按鈕列**（均勻對稱，零右鍵唯一操作）：
     - `切換綁定網路`（開啟網路挑選子頁，輸入密碼時走 `ChatInputManager`）
     - `啟用／停用此節點`
     - `傳輸上限`（單擊輪替：`512 → 2,048 → 4,096 → 8,192 → 16,384 → 上限封頂`）
     - `優先級 -10` / `優先級 +10`（兩顆獨立單擊按鈕，基岩與 Java 皆零障礙）
     - `重新命名此節點`

### 7.2 基岩版原生表單（`BedrockFluxForms`）
- 偵測到 Floodgate 基岩版玩家右鍵任一通量方塊時，自動開啟原生 `SimpleForm`／`CustomForm`：
  - **節點表單**：直接提供網路選擇、開關、限流檔位選單、優先級調整與節點改名。
  - **總控制台表單**：即時摘要文字段落（狀態、電量池、總輸入／輸出 J/s）＋ 總開關、節點一覽、權限設定、成員管理與建立／刪除網路（Modal 二次確認）。

### 7.3 Jade HUD 深度串接
於 `JadeHudManager#buildSlimefunBlockSnapshot` 直接以 O(1) 快取查詢顯示：
- **指向通量總控制台**：`網路: 主基地紅網 | 運作中 | 池 142K/200K J | +12.4K / -9.8K J/s`
- **指向通量輸入點**：`網路: 主基地紅網 | 輸入 +6,400 J/s | 優先 0`（若無總控制台則紅字提示 `未連接總控制台`）
- **指向通量輸出點**：`網路: 主基地紅網 | 輸出 -4,200 J/s (單機直充) | 優先 +10`

### 7.4 指南與設定檔
- 同步新增卡片至 `ConvenienceGuideMenu`（物流與自動化分類）與 `BedrockMainForms`（基岩指南）。
- 設定區段新增於 `gameplay/storage.yml`（與簡易儲物網路、區塊加載器並列管理）：

```yaml
flux-energy:
  enabled: true
  # 每位玩家最多可建立幾條無線電力網路
  max-networks-per-player: 5
  # 單一網路最多可綁定的 Plug 與 Point 總數
  max-nodes-per-network: 64
  # 單網路內建緩衝電量池上限（J，預設 200,000 J 原版平衡）
  network-buffer-capacity: 200000
  # 單節點每 Slimefun tick（約 0.5 秒）最高傳輸上限（J，預設 16,384）
  max-transfer-per-tick: 16384
  # 是否強制總控制台所在區塊必須保持載入才運作（false = 只要總控制台存在且開啟即運作）
  require-controller-chunk-loaded: false
  # 是否允許 Point 在周圍沒有能源調節器時自動 6 面鄰接直充單台機器
  allow-adjacent-direct-charge: true
  # 頭顱外觀材質（可替換為自訂 Base64 材質雜湊）
  textures:
    controller: "<red-obsidian-core-hash>"
    plug: "<green-flux-plug-hash>"
    point: "<cyan-flux-point-hash>"
```

---

## 8. 預計模組檔案規劃（`com.kubryan.sfutilitybridge.flux`）

1. `FluxModels.java` — 不可變／可變領域模型（`FluxNetwork`、`FluxNode`、`FluxNodeType`、`FluxAccessMode`、`NetworkRuntimeState`）與密碼雜湊工具。
2. `FluxAllocationEngine.java` — 純邏輯優先級收電／公平比例分電演算法與節點限流計算（零 Bukkit 依賴，100% 離線可測）。
3. `FluxRepository.java` — SQLite／MySQL 資料表建立、非同步批次寫回與 YAML 自動備援。
4. `FluxEnergyManager.java` — `BridgeModule`（id = `flux-energy`），管理網路生命週期、強制總控制台檢查、限流／權限驗證、領地整合、小隊權限整合與每秒 J/s 統計。
5. `FluxSlimefunRegistry.java` — 註冊 3 種頭顱方塊（`SFU_FLUX_CONTROLLER`、`SFU_FLUX_PLUG`、`SFU_FLUX_POINT`）、`EnergyNetComponent` / `EnergyNetProvider`、`BlockTicker` 與防雙倍充電邏輯。
6. `FluxControllerMenu.java` ＋ `FluxNodeMenu.java` — Java 版 54 格雙色主題化單擊友善 GUI。
7. `BedrockFluxForms.java` — 基岩版 Floodgate 原生表單並接入 `BedrockFormManager`。
8. 整合修訂：`SFUtilityBridge.java`、`PluginLifecycleCoordinator.java`、`SfuResearchRegistry.java`、`JadeHudManager.java`、`ConvenienceGuideMenu.java`、`BedrockMainForms.java`、`gameplay/storage.yml`、`gameplay/survival.yml`。

---

## 9. 驗證計畫

### 自動化離線單元測試（`FluxEnergyTest.java`）
- **優先級分配測試**：高優先級先拿滿、同優先級電量不足時按比例公平分配、低優先級在池空時拿 0、總發放永遠不超過可用電量（零無中生有刷電）。
- **強制總控制台狀態機**：無總控制台／總開關關閉時輸入與輸出配額強制歸零；重新綁定總控制台後立刻恢復運作。
- **權限模型測試**：`PRIVATE`、`SQUAD`（離隊即撤權）、`PASSWORD`（加鹽雜湊驗證與錯誤拒絕）。
- **限流與溢位防護**：`long` 緩衝池不超過上限、單節點上限封頂、負值與零值防呆。
- 執行 `.\gradlew.bat build --no-daemon` 驗證零新增編譯警告與全測試通過。

### 實機驗收清單
- [ ] **強制總控制台驗證**：未放總控制台時 Plug 不抽電、Point 不供電；放上總控制台並建立網路後立即開始傳電；敲掉總控制台瞬間停電、重放後無損恢復。
- [ ] **能源網＋跨世界傳輸**：主世界太陽能接 Plug，地獄／終界基地 Point 接能源調節器，驗證 0% 損耗正常供電給 Slimefun 本體與擴充機器；用電基地滿電時主基地不白白耗電。
- [ ] **單機 6 面直充驗證**：不放調節器直接將 Point 貼在單台電爐旁正常充電；放上調節器後不重複雙倍供電；Plug 貼 Point 不產生無限迴路。
- [ ] **優先級壓測**：發電量刻意小於兩台消費機總需求，確認高優先級 Point 穩定滿載、低優先級降載或停機。
- [ ] **雙端與 Jade HUD**：Java 版箱子 GUI、基岩版 Floodgate 表單與準星 Jade HUD 狀態顯示一致，領地保護與小隊共享皆正常生效。
