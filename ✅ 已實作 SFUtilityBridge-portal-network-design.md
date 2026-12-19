# SFUtilityBridge 科技傳送門網路系統設計規格書（✅ 已實作）

> 狀態：**已實作（2026-12-19，Task 1～6 全部完成並通過 `.\gradlew.bat build --no-daemon`，待實機 P0 測試後即可將 `enabled` 改為 `true`）**
> 補充定案：預設基底方塊為 `DEEPSLATE_BRICKS`（框架）／`LODESTONE`（核心）＋ `SlimefunItems.BATTERY` 配方；收納於統一 Slimefun 指南書子分類 `物流與傳送`（`SfuGuideCategoryRegistry`），並加上研究解鎖 `portal_network`（ID `850016`）。
> 適用環境：Purpur / Paper 26.3、Java 25、Slimefun4 RC-37、MIT 授權（零 NMS、零新增外部硬相依、不引入金錢／Vault 經濟）
> 建議排程位置：與主線 `#1`–`#8` 無前置依賴，列為高回報**獨立穿插項目**（與 `#9` Ponder 投影、`#10` 傳送動畫同級）

## 1. 系統定位與核心設計原則

本系統提供玩家於基地之間建造實體科技傳送門網路的能力，與現有 `/home`、`/warp`、`Waypoint` 等個人指令做出明確區隔：指令負責個人快速移動，而科技傳送門負責**基地大廳裝潢、好友／公會免 `/tpa` 直通，以及和平生物與寵物跨據點搬運**。

- **免拉線科技定位（方案 2）**：傳送門核心於合成階段直接吃入 Slimefun 基礎電池／能量元件，設定為「內建微反應爐」，擺放並完成頻率配對後即可永久免費進出，**不需外部接線、無待機耗電**，延續 `SFUtilityBridge` 簡易儲物網路的減壓設計。
- **Mekanism 風格頻率制（`2/2` 雙向配對）**：以命名頻率作為連線頻道，支援三層權限（`PRIVATE`／`TRUSTED`／`PUBLIC`）與 16 色自訂門面，徹底消除記憶卡與倒數撥號的操作摩擦。
- **純 Paper 26.3 原生視覺**：門洞內實體方塊永遠維持 `AIR`，改由門洞每格 1 個壓薄 `BlockDisplay`（染色玻璃）呈現自發光半透明門膜，兼顧 Java 與 Geyser 基岩版畫質，並杜絕原版地獄門誤觸與方塊複製漏洞。
- **預設安全啟動**：新系統預設 `enabled: false`，設定檔收納於 `gameplay/portal.yml`，實作 `BridgeModule` 支援 `/sfbridge reload portal`。

## 2. Slimefun 物品與配方定義

兩項物品皆註冊於 `SFUtilityBridge` 專屬分類，透過 Slimefun `BlockStorage` 記錄方塊身分，防止原版方塊混充。

| 物品 ID | 顯示名稱 | 基底方塊 | 合成方式與材料 | 備註 |
| :--- | :--- | :--- | :--- | :--- |
| `SFU_PORTAL_FRAME` | 科技傳送門框架 | 哭泣黑曜石／深板岩磚（可設定） | 強化工作台：強化合金錠＋黑曜石＋終界珍珠 | 單次產出 6 塊（可於 YAML 調整 4–8 塊） |
| `SFU_PORTAL_CORE` | 科技傳送門核心 | 磁石／海燈籠（可設定） | 強化工作台：強化合金錠＋終界之眼＋Slimefun 基礎電池／能量元件＋框架×2 | 內建微反應爐，免接 `EnergyNet`，嵌入底部框架中央 |

## 3. 框架結構驗證與自訂尺寸規則

玩家可自由決定直立矩形的寬度與高度，系統在擺放或右鍵核心時自動沿東西軸（X）與南北軸（Z）掃描閉合結構：

- **方向**：直立矩形（東西向或南北向），核心必須位於底部橫樑上（不強制正中央，只要在底邊有效範圍內即可）。
- **尺寸上下限（皆可於 `gameplay/portal.yml` 調整）**：
  - 門洞內徑寬度：最小 `1` 格、最大 `15` 格（外框最寬 `17` 格）。
  - 門洞內徑高度：最小 `2` 格、最大 `15` 格（外框最高 `17` 格）。
- **角落容錯**：預設 `allow-missing-corners: true`（比照原版地獄門，四個角落可省去框架方塊，亦允許玩家填滿裝飾）。
- **即時解構保護**：監聽 `BlockBreakHandler`、爆炸與活塞事件；門框與核心免疫活塞推動，任一構成框架或核心被破壞時立即解除門面 `BlockDisplay`、將所屬頻率從 `2/2` 降回 `1/2`，並同步熄滅另一端門膜。

## 4. Mekanism 風格頻率與三層權限（4B）

### 4.1 頻率容量與狀態機

每個頻率固定容納 **2 座傳送門（`2/2` 雙向配對）**：

- **`0/2`（閒置）**：尚未有任何傳送門綁定。
- **`1/2`（等待配對）**：門洞保持透明空氣、不生成門膜；玩家踏入時於 ActionBar 提示「此頻率尚未配對另一端」。
- **`2/2`（連線就緒）**：兩端同步亮起該頻率的自訂顏色門膜，任一端踏入皆直接傳送至另一端。
- **滿額防護**：嘗試綁定已達 `2/2` 的頻率時直接拒絕並顯示繁體中文提示；單一玩家最多可建立的頻率數量預設上限為 `10`（可於 YAML 調整）。

### 4.2 三層權限模型（4B）

| 權限層級 | 誰能看到並接入此頻率 | 誰能改色／增刪好友／刪頻率 | 適用情境 |
| :--- | :--- | :--- | :--- |
| `PRIVATE`（預設） | 僅頻率建立者 | 僅建立者／管理員 | 個人主基地 ↔ 農場／分基地 |
| `TRUSTED` | 建立者＋白名單好友（輸入玩家 ID 加入） | 僅建立者／管理員 | 公會內部或好友合住共用 |
| `PUBLIC` | 全服所有玩家 | 僅建立者／管理員 | 公開市集、活動場地或公共交通樞紐 |

- **名稱隔離**：`PRIVATE` 與 `TRUSTED` 頻率以 `(owner_uuid, name)` 為唯一鍵，不同玩家可取相同名稱不衝突；`PUBLIC` 頻率名稱全服唯一（不分大小寫）。

## 5. 門面視覺與 16 色自訂設計

- **實體結構**：門洞內方塊永遠保持 `AIR`。當頻率進入 `2/2` 就緒狀態時，針對門洞內每一個空氣格生成 1 個 `BlockDisplay`（最大 15×15 門洞上限 225 個無 AI、無碰撞箱實體，標記 `sfu_portal_display` PDC 並設為 `persistent = false` 避免區塊重載殘留幽靈實體，由核心於區塊載入時分批重建）。
- **幾何與亮度**：使用原版 16 色 `*_STAINED_GLASS` 染色玻璃，透過 `Transformation` 沿垂直於門面的法線軸壓薄至 `0.25` 格（置中於方塊中央），其餘兩軸保持 `1.0` 原始比例避免基岩版貼圖拉伸；套用 `Display.Brightness(15, 15)` 達到夜間自發光效果。
- **顏色同步**：頻率預設為 Mekanism 經典青藍色（`CYAN`），建立者可於核心選單自由切換 16 色，**變更當下兩端傳送門同步換色**（若對面區塊未載入，則於下次載入時自動套用最新顏色）。
- **環境粒子**：就緒門面以低頻排程在邊框散發少量同色系 `DUST` 粒子（大尺寸門洞維持固定粒子上限不隨面積暴增），對 Floodgate 基岩版玩家自動降密以維持手機端流暢度。

## 6. 零延遲秒傳（5A）、寵物連帶（1B）與世界防線（3A）

### 6.1 傳送觸發與防鬼打牆

- **零延遲秒傳（5A）**：以低頻排程（預設每 4 ticks）或輕量 AABB 包圍盒檢查，當玩家進入已就緒（`2/2`）門洞包圍盒且不在冷卻中：
  1. 確認目標門點於資料庫仍有效，並透過 Paper `World#getChunkAtAsync` 非同步預載目標區塊（已載入則立即完成）。
  2. 檢查目標門前 2 格落地點安全性（無熔岩、無窒息方塊、腳下具實心支撐；若門前被方塊堵死則拒絕傳送並提示繁體中文原因）。
  3. 立即傳送玩家，朝向調整為面向目標門外側，播放清脆科技傳送音效與少量同色粒子。
- **防雙向無限循環**：落地後寫入 `4` 秒冷卻（可調），且要求玩家**先完全離開目標門洞包圍盒**後才重新允許觸發。

### 6.2 寵物與拴繩和平生物連帶傳送（1B）

- 玩家傳送當下，掃描玩家半徑 `5` 格內符合以下條件的實體一併傳送至目標門前安全點：
  - **已馴服寵物**（`Tameable` 且 `owner == player`、**且未處於坐下狀態**，避免把留在家看門的寵物誤帶出門）。
  - **正被該玩家以拴繩牽著的和平生物**（`LivingEntity` 且 `leashHolder == player`，白名單允許動物、村民、悅靈、鐵魔像等和平／中立非敵對生物；**嚴格禁止敵對怪、Boss、`elite/` 詞綴怪與不可傳送實體**）。
- 傳送完成後於下一 tick 自動重新建立拴繩連線，防止跨維度斷繩。

### 6.3 跨世界隔離與領地安全（3A）

- **世界白名單（3A）**：預設僅允許 `world`、`world_nether`、`world_the_end` 之間放置與互連。
- **硬封鎖區域**：
  - `sfb_dungeon` 虛空副本世界全面禁止放置框架與核心，並納入 `DungeonTeleportGuard` 攔截。
  - `Galactifun` 星球世界預設不列入白名單（封鎖跨星連頻，保留太空火箭科技線價值；未來若管理員想開放，僅需修改 `gameplay/portal.yml`）。
- **領地權限**：放置、拆除、開啟核心管理選單需通過 `land/` 領地權限檢查；已完成 `2/2` 的公開或好友傳送門允許有通行權的玩家直接走過。

## 7. 跨平台介面（Java GUI ＋ 基岩版表單）

右鍵 `SFU_PORTAL_CORE` 時自動偵測玩家平台（`BedrockFormManager`）：

- **Java 版箱子 GUI**：
  - 頂部狀態欄：顯示目前綁定頻率、狀態（`1/2`／`2/2`）、16 色色塊預覽與權限層級。
  - 中段清單：列出所有可見頻率（附建立者、權限圖示、狀態與色塊），左鍵直接切換綁定；刪除自己建立的頻率採單擊模式切換（底部「刪除模式」開關，開啟後左鍵點頻率刪除，附二次確認防誤刪），同時保留 Shift+右鍵作為電腦版快捷鍵。
  - 底部操作列：「新增頻率」（以聊天輸入或 Paper Dialog 命名）、「更換 16 色」、「管理信任好友（`TRUSTED`）」、「解除目前綁定」。
  - 嚴格過濾 `Q`／數字鍵／`F` 誤觸，避免物品異常移位。
- **基岩版（Floodgate / Cumulus 表單）**：
  - 主選單採用 `SimpleForm`（單擊切換頻率、選色、管理好友、刪除自己建立的頻率或斷開；刪除需二次確認 Modal 防誤刪）。
  - 新增頻率與輸入好友名稱採用 `CustomForm`（單頁輸入名稱＋下拉選擇權限層級與 16 色），符合基岩版單擊友好規範。

## 8. 程式套件、資料庫與設定檔結構

- **套件路徑**：`com.kubryan.sfutilitybridge.portal`
  - `PortalModule`（實作 `BridgeModule`，註冊至 `ModuleRegistry`）
  - `PortalConfig`、`PortalFrameValidator`、`PortalDisplayManager`、`PortalTeleportService`、`PortalRepository`、`PortalGui`、`PortalBedrockForm`
- **資料庫遷移（`MigrationRunner` 新增獨立版號，無 DB 自動降級本地 YAML）**：
  - `sfu_portal_frequencies`：`id`, `owner_uuid`, `name`, `visibility`（`PRIVATE`/`TRUSTED`/`PUBLIC`）, `color`（預設 `CYAN`）, `created_at`
  - `sfu_portal_trusted`：`frequency_id`, `trusted_uuid`
  - `sfu_portal_nodes`：`id`, `world`, `x`, `y`, `z`, `axis`（`X`/`Z`）, `inner_width`, `inner_height`, `frequency_id`, `owner_uuid`

```yaml
# gameplay/portal.yml
enabled: false

allowed-worlds:
  - world
  - world_nether
  - world_the_end

frame:
  min-inner-width: 1
  max-inner-width: 15
  min-inner-height: 2
  max-inner-height: 15
  allow-missing-corners: true
  craft-output-amount: 6

frequency:
  max-per-player: 10
  max-trusted-per-frequency: 15
  default-color: CYAN

teleport:
  cooldown-seconds: 4
  check-interval-ticks: 4
  bring-tamed-pets: true
  bring-leashed-peaceful-mobs: true
  companion-radius: 5.0
  bedrock-particle-scale: 0.4
```

## 9. 測試與 P0 實機驗收清單

- **JUnit 5 單元測試（無 Mockito，沿用記憶體內 SQLite）**：
  - `PortalFrameValidatorTest`：測試 1×2、2×3、15×15 合法矩形、缺角容錯、超限（16×15）拒絕與東西／南北雙軸判定。
  - `PortalRepositoryTest`：測試頻率建立、三層權限查詢隔離、`2/2` 滿額拒絕、拆除節點降回 `1/2` 與無 DB YAML 降級。
- **P0 實機驗收（Purpur 26.3 測試服）**：
  1. `enabled: false` 時開服零錯誤；開啟後於 Slimefun 指南書正確顯示框架與核心配方（含基礎電池／能量元件）。
  2. 蓋出 2×3 與 15×15 兩種極端尺寸的傳送門，透過核心建立頻率並完成 `2/2` 配對，確認每格壓薄 `BlockDisplay` 正常亮起、無顯著掉幀且支援 16 色雙端即時同步。
  3. 驗證 `PRIVATE`／`TRUSTED`／`PUBLIC` 三層權限隔離，以及第 3 座門嘗試接入 `2/2` 頻率時正確拒絕。
  4. 驗證主世界 ↔ 地獄零延遲秒傳、4 秒防鬼打牆冷卻、目標門前被堵死時安全拒絕，以及帶著非坐下寵物與拴繩村民跨門不斷繩、不誤傳敵對怪。
  5. 確認 `sfb_dungeon` 與 `Galactifun` 星球無法放置核心，拆掉任一框架後兩端門膜立即熄滅且無殘留 `BlockDisplay` 實體。
  6. Java 版與基岩版（Geyser）皆能流暢操作頻率建立、選色、好友管理與雙向進出。
