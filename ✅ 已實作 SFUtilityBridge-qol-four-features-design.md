# SFUtilityBridge 四項生存便利新功能設計規格書（✅ 已實作）

> 狀態：✅ **全部已實作**（建立與完成日期：2026-12-20，最終驗證：`.\gradlew.bat build --no-daemon` → `BUILD SUCCESSFUL in 22s`，僅剩既有 3 個 deprecated 警告）
> 目標版本：Paper / Purpur `26.3`・Java `25`・Slimefun4 `RC-37`

本文件整合四項經 `/grill-me` 逐題確認之生存便利（QoL）功能設計：

1. **生態域指南針**（整合 `waypoint/`）— **✅ 已實作（2026-12-20，`BUILD SUCCESSFUL in 22s`）**
2. **跨插件「美食料理圖鑑」**（整合 `ExoticGarden`、`Gastronomicon`、`BreweryMenu`、`fishing/`、Slimefun 本體食物）— **✅ 已實作（2026-12-20，`BUILD SUCCESSFUL in 14s`）**
3. **領地搬家「方塊打包箱」**（整合 `land/` 與資料庫 UUID 原子快照，Mekanism 三段手感）— **✅ 已實作（2026-12-20，`BUILD SUCCESSFUL in 20s`）**
4. **智慧 AFK 掛機保護**（整合 `EssentialsX` 與 `tpa/`）— **✅ 已實作（2026-12-20，`BUILD SUCCESSFUL in 12s`）**

---

## 0. 共用設計原則

| 原則 | 規範 |
| --- | --- |
| **獨立模組與開關** | 4 項功能各自建立獨立 package 與 `MODULE_SECTIONS` 子設定檔，預設 `enabled: true`，可單獨開關或熱重載。 |
| **零經濟系統** | 絕不引入 Vault、金幣、手續費或付費搜尋；所有取得與限制皆以 Slimefun 合成、冷卻與遊戲內探索為主。 |
| **雙端 UI 同步** | 所有選單與互動均同步提供 **Java GUI** 與 **Bedrock Floodgate / Cumulus 表單**，避免只有 Shift＋右鍵才能觸發的手機不友善操作。 |
| **零 GPL 原始碼依賴** | 跨插件串接（`ExoticGarden`、`Gastronomicon`、`BreweryMenu`）**僅透過執行期軟依賴偵測、公開事件／API、Slimefun 物品 ID 與 PDC**，不引入也不閱讀任何 GPL 插件原始碼。 |
| **資料一致性與防卡頓** | 區塊／生態域定位需節流與冷卻；打包箱資料採資料庫 UUID 索引與原子狀態轉換；圖鑑使用非同步 DB 寫入＋記憶體快取。 |
| **既有模組對齊** | 遵循 `ConfigManager` 頂層 section 包裝慣例、`AbstractRepository(db, MODULE_ID)` 遷移模式、`LoreSectionCoordinator` 與 `SfuGuideCategoryRegistry` 分類規範。 |

---

## 1. 生態域指南針（Biome & Structure Compass）（✅ 已實作・2026-12-20）

### 1.1 目標與核心體驗

- 讓玩家透過合成專屬 Slimefun 道具「**生態域指南針**」，單擊右鍵開啟搜尋選單，選擇目標**生態域**或**精選原版遺蹟**後，直接複用既有 `WaypointManager` 的 ActionBar 羅盤指引方向與距離，免查外部種子網站。

### 1.2 道具與取得門檻

- **Slimefun 註冊分類**：`SfuSubCategory.TOOLS`（建築工具／探索道具）。
- **物品 ID**：`SFU_BIOME_COMPASS`（材質 `Material.RECOVERY_COMPASS` 或 `Material.COMPASS` 帶附魔光澤與專屬 Lore）。
- **配方定位**：使用 `ENHANCED_CRAFTING_TABLE`（強化工作台）製作，難度落在中前期可及範圍（例如：羅盤＋銅錠／錫錠＋末影珍珠／青金石／紫水晶碎片等 Slimefun／原版基礎材料）。
- **操作方式**：
  - 手持道具**右鍵單擊**（Java 與 Bedrock 皆友好）→ 開啟搜尋目標選單。
  - **預設不消耗**，但具備短冷卻（預設 `10` 秒，寫於玩家記憶體 map）。
  - 權限 `sfutilitybridge.cooldown.bypass` 可略過冷卻。

### 1.3 搜尋目標範圍（維度分頁）

| 維度 | 生態域範例（`Biome`） | 精選原版遺蹟範例（`Structure`） |
| --- | --- | --- |
| **主世界（Overworld）** | 櫻花林 (`CHERRY_GROVE`)、繁茂洞穴 (`LUSH_CAVES`)、鐘乳石洞穴 (`DRIPSTONE_CAVES`)、深邃黑暗 (`DEEP_DARK`)、沼澤 (`SWAMP`)、紅樹林沼澤 (`MANGROVE_SWAMP`)、惡地 (`BADLANDS`)、蘑菇島 (`MUSHROOM_FIELDS`)、冰刺平原 (`ICE_SPIKES`)、叢林 (`JUNGLE`)、竹林 (`BAMBOO_JUNGLE`)、蒼白花園 (`PALE_GARDEN`) | 古代城市 (`ANCIENT_CITY`)、試煉密室 (`TRIAL_CHAMBERS`)、海底神殿 (`MONUMENT`)、林地府邸 (`MANSION`)、沼澤小屋 (`SWAMP_HUT`)、叢林神廟 (`JUNGLE_PYRAMID`)、沙漠神殿 (`DESERT_PYRAMID`)、掠奪者前哨站 (`PILLAGER_OUTPOST`)、村莊 (`VILLAGE_*`) |
| **地獄（Nether）** | 緋紅森林 (`CRIMSON_FOREST`)、扭曲森林 (`WARPED_FOREST`)、玄武岩三角洲 (`BASALT_DELTAS`)、靈魂沙峽谷 (`SOUL_SAND_VALLEY`) | 地獄堡壘 (`FORTRESS`)、堡壘遺址 (`BASTION_REMNANT`) |
| **終界（End）** | 終界高地 (`END_HIGHLANDS`)、終界荒地 (`END_BARRENS`) | 終界城 (`END_CITY`) |

> 實作註記：所有 enum / Registry 鍵值啟動時以 `Registry.BIOME` 與 `Registry.STRUCTURE` 動態核對，若未來版本更名或移除個別鍵值，自動略過並記警告，不中斷啟動。

### 1.4 搜尋執行與防卡頓策略

- **最大搜尋半徑**：生態域預設 `4000` 格、原版遺蹟預設 `3200` 格（可於 YAML 調整）。
- **搜尋節流**：
  - 全服同時進行中的定位查詢限制上限（預設 `2` 筆），避免多人同時點擊造成主執行緒停頓。
  - 同一玩家 `10` 秒內不可重複查詢（`cooldown-seconds: 10`）；若前次查詢尚未結束則拒絕重複送出。
  - 呼叫 Paper API `World#locateNearestBiome(...)`（依步長 `horizontalStep=32` / `verticalStep=32`）與 `World#locateNearestStructure(..., findUnexplored=false)`；結果快取 `(worldName, targetKey, quantizedOriginChunk)` `60` 秒，同區域重複搜尋可直接秒回。
  - 目標不存在於當前維度時，明確提示「請先前往對應維度後再搜尋」。

### 1.5 與 `waypoint/` 整合設計

- 擴充 [WaypointManager.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/waypoint/WaypointManager.java)：
  - 新增暫存追蹤目標類型（類似既有 `sq:` 小隊共享追蹤）：
    - `biome:<key>`：生態域暫存目標
    - `struct:<key>`：遺蹟暫存目標
  - 存於 `Map<UUID, Waypoint> temporaryTargets = new ConcurrentHashMap<>()`（不寫入 `waypoints` 表，**不佔用個人路徑點數量上限**）。
  - ActionBar 羅盤沿用既有方向箭頭、距離換算與抵達判定（預設半徑 `arrival-radius`；生態域搜尋結果 Y 軸若未定，距離計算改用水平距離並在抵達時提示「已抵達目標生態域方向」）。
  - **後續操作**（於指南針選單頂部或指令按鈕）：
    - 「停止追蹤」：清除暫存目標。
    - 「存成永久路徑點」：呼叫既有 `createWaypointManual(...)`（若個人上限已滿則友善提示）。
    - 「分享給小隊」：若玩家所屬小隊啟用，可透過既有小隊共享流程一鍵廣播座標。
  - 玩家切換世界或登出時自動停止暫存追蹤（比照既有 `activeTrackingId` 清理策略）。

### 1.6 雙端 UI 流程

- **Java GUI（`BiomeCompassMenu`）**：
  - 分頁切換：`生態域` / `原版遺蹟` / `目前追蹤`（顯示當前追蹤座標、一鍵取消、一鍵轉存永久路徑點、一鍵分享小隊）。
  - 支援篩選目前所在維度（預設只顯示當前維度可找目標）。
- **Bedrock Form（`BedrockBiomeCompassForms`）**：
  - `SimpleForm`：首層選「生態域」／「原版遺蹟」／「目前追蹤管理」；次層條列目標名稱與按鈕，單擊即啟動搜尋。

### 1.7 設定檔 `gameplay/biome-compass.yml`

- 頂層 section：`biome-compass:`
- 關鍵鍵值：`enabled`、`cooldown-seconds`（預設 `10`）、`biome-search-radius`（`4000`）、`structure-search-radius`（`3200`）、`max-concurrent-searches`（`2`）、`result-cache-seconds`（`60`）、`biome-step-horizontal`（`32`）、`disabled-targets`（供服主停用特定遺蹟或生態域）。

### 1.8 建議套件結構與測試重點

- 新增 `com.kubryan.sfutilitybridge.compass`：`BiomeCompassConfig`、`BiomeCompassCatalog`、`BiomeCompassManager`、`BiomeCompassMenu`、`BiomeCompassItemModule`
- 新增 `bedrock/BedrockBiomeCompassForms.java`
- 單元測試（`BiomeCompassCatalogTest`）：驗證目標目錄無重複 ID、維度篩選正確、冷卻與座標量化快取 key 正確、暫存追蹤前綴解析正確。

---

## 2. 跨插件「美食料理圖鑑」（Gourmet Codex）（✅ 已實作・2026-12-20）

### 2.1 目標與核心體驗

- 比照 [FishingCodexMenu.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/fishing/FishingCodexMenu.java) 與 [FishingCodexRepository.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/fishing/FishingCodexRepository.java) 的收集手感，建立跨插件料理圖鑑，記錄玩家「**親自品嚐過哪些料理**」，提供純收集成就感與純外觀里程碑稱號（無數值加成）。

### 2.2 收錄來源與動態偵測策略（不碰 GPL 原始碼）

| 分類 ID | 名稱 | 偵測方式 | 備註 |
| --- | --- | --- | --- |
| `FISHING` | 生態魚料理 | 讀取自家 `FishingSlimefunRegistry` 註冊之 8 道 `SFU_*` 魚料理 | 永遠可用 |
| `SLIMEFUN` | Slimefun 食物 | 掃描 `Slimefun.getRegistry().getEnabledSlimefunItems()`，篩選屬於食物類型（例如實作 `Food`／`Consumable`、原版材質 `isEdible()` 且非已歸類至其他來源的 Slimefun 物品） | 排除非食用物品與原版食物；可用 YAML 黑名單排除誤判項目 |
| `EXOTIC_GARDEN` | ExoticGarden | 執行期偵測 `isPluginEnabled("ExoticGarden")`；從 Slimefun Registry 篩選其 `Addon` 名稱為 `ExoticGarden` 且可食用的物品 ID | 未安裝時自動隱藏頁籤與分母 |
| `GASTRONOMICON` | Gastronomicon | 執行期偵測 `isPluginEnabled("Gastronomicon")`；從 Slimefun Registry 篩選其 `Addon` 名稱為 `Gastronomicon` 且可食用的物品 ID | 未安裝時自動隱藏頁籤與分母 |
| `BREWERY_MENU` | BreweryMenu | 執行期偵測 `isPluginEnabled("BreweryMenu")`（或對應插件名）；僅透過其公開飲用事件或物品 PDC／YAML 設定的 ID 規則辨識（支援 `include-entries` 補錄） | 未安裝時自動隱藏頁籤與分母 |

> **嚴格不包含原版食物**（如麵包、牛排、蘋果、金蘋果、蜂蜜瓶等皆不收錄）。
> **去重規則**：每個料理使用正規化唯一鍵 `source:item_id`（例如 `FISHING:SFU_...`、`EXOTIC_GARDEN:...`、`GASTRONOMICON:...`、`BREWERY_MENU:...`、`SLIMEFUN:...`）。若同一 Slimefun ID 已被歸入 `FISHING` / `EXOTIC_GARDEN` / `GASTRONOMICON`，不再重複歸入 `SLIMEFUN`。
> **補錄與排除**：`gameplay/gourmet-codex.yml` 提供 `exclude-ids`（剔除誤判或不想收錄的物品）與 `include-entries`（服主可手動補錄自訂料理 ID、分類、顯示名稱與材質圖示）。

### 2.3 食用記錄觸發

- 監聽 `PlayerItemConsumeEvent`（`EventPriority.MONITOR`, `ignoreCancelled = true`）：
  - 解析 `SlimefunItem.getByItem(event.getItem())`；若無則嘗試 `BreweryMenu` 識別器（PDC／公開 API 反射安全呼叫，失敗不報錯）。
- 針對 Slimefun 內部分使用右鍵即吃（不觸發 `PlayerItemConsumeEvent` 的自訂物品，例如部分水果／果汁／蛋糕類）：
  - 監聽 `PlayerInteractEvent`（`RIGHT_CLICK_AIR` / `RIGHT_CLICK_BLOCK`）時不直接記帳（避免誤判取消或無法吃的狀況）；改在確認實際扣除數量或透過公開消費事件／Slimefun 既有回呼安全記錄。
  - 實作時以「確定未取消＋物品實際進入圖鑑清單」為準，避免空手或對箱子點右鍵誤記。
- **記錄資料**：
  - 首次品嚐：寫入 DB（`first_eaten_at`）、`eat_count = 1`、播放柔和音效＋聊天室提示（可關閉）、檢查是否解鎖新里程碑稱號。
  - 再次品嚐：非同步累加 `eat_count`（用於圖鑑詳情顯示「品嚐次數」）。

### 2.4 里程碑與純外觀稱號

| 達成比例（依當前啟用總數動態計算） | 預設稱號 | 效果 |
| --- | --- | --- |
| `10%` | `試吃學徒` | 純外觀稱號，可於圖鑑切換配戴 |
| `25%` | `街頭饕客` | 純外觀稱號 |
| `50%` | `風味鑑定師` | 純外觀稱號 |
| `75%` | `星級評審` | 純外觀稱號 |
| `100%` | `傳說美食家` | 純外觀稱號＋可選全服祝賀公告 |

- **零數值加成**：絕不附加血量、傷害、抗性或經驗倍率。
- 若未來安裝或移除外掛導致分母變動，已解鎖稱號保留於資料庫（不倒扣玩家已獲得的成就）。
- 稱號呈現：提供圖鑑內「配戴／卸下稱號」按鈕，並可選顯示在聊天室前綴／Tab（與 AFK `[AFK]` 標記順序協調：`[AFK]` 置於最前，避免混淆）。

### 2.5 資料庫 Schema（`gourmet_codex` 模組遷移）

- `gourmet_codex_entries`：`(player_uuid, entry_key, source, first_eaten_at, eat_count)`，主鍵 `(player_uuid, entry_key)`。
- `gourmet_codex_profiles`：`(player_uuid, equipped_title_id, unlocked_titles_json, updated_at)`，主鍵 `player_uuid`。
- 透過 `AbstractRepository(db, "gourmet_codex")` 支援 SQLite 與 MySQL/MariaDB。

### 2.6 雙端 UI 與入口

- **入口**：主選單（`MainMenu`）適當分頁新增「美食料理圖鑑」按鈕（與釣魚圖鑑並列或鄰近），另提供 `/sfbridge gourmet`（或獨立指令 `/gourmet`）。
- **Java GUI（`GourmetCodexMenu`）**：
  - 頂部顯示總收集進度條（`已解鎖 / 總數`、`百分比`）與分類篩選頁籤（全部、各已安裝插件分類；未安裝插件自動隱藏）。
  - 支援篩選「全部／已解鎖／未解鎖」、分頁翻頁。
  - 未解鎖項目以剪影／灰色名稱與來源提示顯示；已解鎖項目顯示圖示、首次品嚐時間、品嚐次數。
  - 右下角「美食稱號」子頁籤供單擊切換配戴／卸下。
- **Bedrock Form（`BedrockGourmetCodexForms`）**：
  - 首頁列出總進度＋分類按鈕＋「美食稱號」按鈕；分類內分頁列出料理狀態，符合行動裝置單擊操作。

### 2.7 設定檔 `gameplay/gourmet-codex.yml`

- 頂層 section：`gourmet-codex:`
- 關鍵鍵值：`enabled`、`sources`（各來源個別開關）、`exclude-ids`、`include-entries`、`milestones`（百分比與稱號文字／顏色）、`announce-on-100-percent`、`notify-on-new-dish`、`show-title-in-chat`、`sound-enabled`。

### 2.8 建議套件結構與測試重點

- 新增 `com.kubryan.sfutilitybridge.gourmet`：`GourmetSource`、`GourmetEntry`、`GourmetCodexConfig`、`GourmetExternalBridge`、`GourmetCodexRepository`、`GourmetCodexManager`、`GourmetCodexMenu`
- 新增 `bedrock/BedrockGourmetCodexForms.java`
- 單元測試（`GourmetCodexTest`）：驗證去重優先序（`FISHING` / `EXOTIC_GARDEN` / `GASTRONOMICON` 優先於 `SLIMEFUN`）、YAML `exclude-ids` 與 `include-entries` 合併、里程碑百分比判定與已解鎖稱號不倒扣。

---

## 3. 領地搬家「方塊打包箱」（Cardboard Box）（✅ 已實作・2026-12-20）

### 3.1 目標與核心體驗

- 讓玩家在自己的領地內搬運裝滿物品的容器（如箱子、木桶、熔爐），免去手動清空與重擺的麻煩。
- 透過**嚴格白名單＋防套娃檢查＋資料庫 UUID 原子快照**，徹底杜絕「界伏盒套娃踢人（chunkban / bookban）」、「Slimefun 機器資料錯亂」與「複製物品（dupe）」。

### 3.2 道具與消耗模式（Mekanism 風格）

- **Slimefun 註冊分類**：`SfuSubCategory.LOGISTICS`（物流與傳送）。
- **空紙箱 ID**：`SFU_CARDBOARD_BOX`（材質建議 `Material.BROWN_BUNDLE` 或 `Material.CHEST` 帶專屬模型／Lore）。
- **已打包紙箱 ID**：`SFU_PACKED_CARDBOARD_BOX`（挖下地上紙箱方塊後掉落之打包物品，帶有輕量 PDC：`sfu_box_id = <UUID>`、`sfu_box_block = <Material>`、`sfu_box_count = <int>`，**絕不把物品清單塞進 NBT/PDC**）。
- **地上紙箱方塊外觀**：打包瞬間原地替換為棕色方塊（例如 `Material.BROWN_WOOL` 或 `Material.STRIPPED_SPRUCE_WOOD`／`Material.NOTE_BLOCK` 等無容器方塊），不觸發方塊掉落；於資料庫標記 `status = 'WRAPPED'` 並記錄 `(world, x, y, z)`。
- **消耗模式**：預設**單次消耗**（放下還原後消耗該紙箱），保留 `return-empty-box: false` 設定鍵以便日後視需求改為退回空紙箱。
- **操作方式（Mekanism 經典三段手感・手機／Bedrock 友善，免 Shift 組合鍵）**：
  1. **打包**：手持「空紙箱」**右鍵單擊**領地內白名單容器 → 通過權限與防套娃檢查後，寫入 DB（`status = 'WRAPPED'`），扣除 1 顆空紙箱，原容器原地變成「地上紙箱方塊」（此時防止開啟、活塞推動、燃燒與爆炸破壞）。
  2. **挖走**：在具備 `DESTROY`／`BUILD` 權限之領地內**挖掉地上紙箱方塊** → 原子更新 DB 狀態 `WRAPPED → PACKED`（僅影響列數 == 1 時才掉出物品），掉出「已打包紙箱」物品（不掉原方塊本身）。
  3. **還原**：手持「已打包紙箱」**右鍵目標方塊表面放置** → 檢查領地 `PLACE`／`BUILD` 權限與放置空間 → 原子更新 DB 狀態 `PACKED → UNPACKED`（僅影響列數 == 1 時才還原）→ 放置原容器、套用 `BlockData` 與內容物，並消耗手中紙箱。

### 3.3 領地權限檢查

- 整合 [ClaimManager.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/land/ClaimManager.java) 與既有 `LandFlag`：
  - **打包與還原皆必須位於領地內**（`claim != null`）。
  - 野外（無領地）一律拒絕打包與還原，並提示原因。
  - 在領地內必須具備該領地的破壞與建造權限（`BUILD` / `DESTROY`，或是領主／管理員／具備 `sfutilitybridge.land.admin`）。
  - 打包前再觸發一次虛擬或標準權限校驗，確保與既有小隊共居權限（`TRUST` / `COOP`）完全同步。

### 3.4 嚴格白名單與防套娃／防資料異常

**允許打包之容器白名單（`Material`）：**

- `CHEST`（普通箱子）
- `TRAPPED_CHEST`（陷阱箱）
- `BARREL`（木桶）
- `FURNACE`、`BLAST_FURNACE`、`SMOKER`（熔爐／高爐／煙燻爐，含燃料、原料、成品、燃燒進度與經驗）
- `HOPPER`（漏斗）
- `DISPENSER`、`DROPPER`（發射器／投擲器）
- `BREWING_STAND`（釀造台，含燃料值與釀造進度）
- `CHISELED_BOOKSHELF`（雕紋書櫃）

> **雙格大箱（Double Chest）規則**：僅打包玩家實際點擊的**那半邊**（透過 `Chest#getInventory()` 搭配 `DoubleChestInventory` 左右半邊切片讀取，避免把整個大箱重複打包或遺失另一半；打包前需確認該格確實為 `Single` 或精準對應 `LEFT` / `RIGHT`）。

**無條件拒絕條件（任一成立立即取消並明確提示）：**

1. 目標方塊帶有 Slimefun `BlockStorage` 資訊（`StorageCacheUtils.hasBlock(loc)` 或 `BlockStorage.hasBlockInfo(loc)`）。
2. 目標方塊位於白名單之外（含生怪磚、界伏盒、終界箱、指令方塊、信標、紅石／飾品機器等）。
3. **內容物防套娃掃描**：容器內任一格出現下列物品即拒絕打包，並提示具體格數或類型：
   - 任何界伏盒（`Tag.SHULKER_BOXES`）
   - 任何 Slimefun 背包／儲物袋（如 `SlimefunBackpack` 或 ID 含 `BACKPACK` / 符合設定清單之 ID）
   - 任何已打包的方塊打包箱（含 `sfu_box_id` PDC）
   - 任何帶 `BlockStateMeta` 內藏容器的物品（可選防線，排除普通附魔書／地圖／一般物品）
4. 序列化資料大小上限保護（預設 `256 KB`），超過則拒絕打包。
5. 已打包紙箱禁止被放進任何其他容器或掉落進漏斗／箱子？（防誤放或套娃：放進漏斗／容器可透過 `InventoryMoveItemEvent` 擋下或允許放玩家普通箱？→ **禁止放入其他白名單容器後再被打包**已透過第 3 點攔截；另外禁止丟進界伏盒避免巢狀。）

### 3.5 資料庫 UUID 索引原子快照（防複製／防丟物核心）

- 新增資料表 `cardboard_boxes`：
  - `box_id` (UUID 主鍵)
  - `owner_uuid` (打包者 UUID)
  - `source_world`, `source_x`, `source_y`, `source_z`
  - `block_type` (Material 名稱)
  - `block_data` (方向／開啟狀態等 `BlockData#getAsString()`)
  - `container_meta_json` (自訂名稱、熔爐燃燒時間／進度、釀造台燃料等)
  - `items_blob` (Paper `ItemStack.serializeItemsAsBytes(...)` Base64／二進位)
  - `item_count` (非空氣物品格數)
  - `status` (`WRAPPED` / `PACKED` / `UNPACKED` / `ADMIN_RECOVERED`)
  - `wrapped_world`, `wrapped_x`, `wrapped_y`, `wrapped_z`（地上紙箱方塊座標索引，僅 `WRAPPED` 狀態有效）
  - `packed_at`, `unpacked_at`, `unpacked_world`, `unpacked_x`, `unpacked_y`, `unpacked_z`
- **打包交易順序（原容器 → 地上紙箱方塊）**：
  1. 完成所有權限、白名單、BlockStorage、套娃檢查。
  2. 先將快照以 `status = 'WRAPPED'` 與方塊座標**同步寫入 DB 並確認成功**。
  3. 寫入成功後才清空原容器（`inv.clear()` 避免噴裝）、替換為地上紙箱方塊，並扣除玩家 1 顆空紙箱。若第 2 步失敗則原方塊完全不動。
- **挖走交易順序（地上紙箱方塊 → 已打包紙箱物品）**：
  1. 確認破壞者具備該領地 `DESTROY`／`BUILD` 權限，取消原方塊預設掉落。
  2. 執行條件更新：`UPDATE cardboard_boxes SET status = 'PACKED' WHERE box_id = ? AND status = 'WRAPPED'`。
  3. **只有影響列數 == 1 時**才將地上紙箱設為空氣並掉落 1 顆 `SFU_PACKED_CARDBOARD_BOX`（若異常重複破壞則不掉落物品）。
  4. 地上紙箱處於 `WRAPPED` 狀態期間，攔截爆炸、活塞推動、燃燒與右鍵開啟，避免誤毀或遭外部破壞。
- **還原交易順序（已打包紙箱物品 → 原容器）**：
  1. 確認目標位置在領地內且可替換（空氣／可替換方塊）、非 Slimefun 方塊、無實體卡位。
  2. 執行條件更新：`UPDATE cardboard_boxes SET status = 'UNPACKED', unpacked_at = ... WHERE box_id = ? AND status = 'PACKED'`。
  3. **只有影響列數 == 1 時**才放置方塊、套用 `BlockData`、寫回內容物與消耗手中紙箱！
     - 徹底杜絕兩個複製體同時放下刷雙倍物品。
     - 若狀態已非 `PACKED`（例如異常複製品），拒絕還原並通知管理員稽核紀錄。
- **管理員指令**：
  - `/sfbridge box info <boxId>`：查詢打包箱來源、內容物數量與狀態（含 `WRAPPED` 座標）。
  - `/sfbridge box list <player>`：列出某玩家目前尚未還原的 `WRAPPED`／`PACKED` 紙箱。
  - `/sfbridge box recover <boxId>`：若玩家因意外遺失已打包紙箱，由管理員安全重發或直接於腳下還原並標記 `ADMIN_RECOVERED`。

### 3.6 物品安全性細節

- **遺失／毀損防護**：已打包紙箱可選防止掉入仙人掌／岩漿（或僅提醒玩家妥善保存，仍可透過管理員 `recover` 救回）。
- **箱子 Lore 摘要**：顯示原容器類型、物品總格數、打包時間與短 ID（前 8 碼），並標註「僅限自己領地或有權限領地內還原」。
- **Bedrock 提示**：操作成功或拒絕皆同時支援聊天／ActionBar 清晰中文原因，無任何複雜鍵盤組合需求。

### 3.7 設定檔 `gameplay/cardboard-box.yml`

- 頂層 section：`cardboard-box:`
- 關鍵鍵值：`enabled`、`return-empty-box`（`false`）、`allow-wilderness`（`false`）、`max-serialized-bytes`（`262144`）、`allowed-materials`、`blocked-item-ids`（補充黑名單 Slimefun ID）、`protect-packed-drop-from-fire`（`true`）。

### 3.8 建議套件結構與測試重點

- 新增 `com.kubryan.sfutilitybridge.cardboard`：`CardboardBoxConfig`、`CardboardBoxPolicy`、`CardboardBoxRepository`、`CardboardBoxManager`、`CardboardBoxModule`
- 單元測試（`CardboardBoxPolicyTest`）：驗證白名單判定、套娃物件攔截（界伏盒／背包／紙箱）、`DoubleChest` 左右半邊切片邏輯、狀態機 `PACKED` → `UNPACKED` 僅允許成功一次。

---

## 4. 智慧 AFK 掛機保護（Smart AFK Protection）（✅ 已實作・2026-12-20）

### 4.1 目標與核心體驗

- 以 **EssentialsX AFK** 作為主要狀態來源（無 Ess 時自動啟用內建閒置偵測備援），在玩家掛機時提供 `[AFK]` 標記、**平衡級安全保護（附 15 秒戰鬥延遲防逃戰）**，以及對 TPA 與密語的自動掛機提示。

### 4.2 狀態來源雙層架構

1. **主來源（EssentialsX 已啟用時）**：
   - 監聽 `net.ess3.api.events.AfkStatusChangeEvent`（`EventPriority.MONITOR`, `ignoreCancelled = true`）。
   - 提供 `isAfk(Player)` 查詢：優先回傳 `ess.getUser(player).isAfk()`，並同步維護記憶體內 `afkSinceMs` map（用於計算戰鬥延遲與自動回覆顯示「已掛機 X 分鐘」）。
   - 玩家重載／登入時主動同步既有 `isAfk()` 狀態。
2. **備援來源（未安裝 EssentialsX 時）**：
   - 自動啟用輕量內建閒置偵測：監聽移動（位移或轉向）、聊天、指令、破壞／放置方塊、互動、攻擊等行為更新 `lastActivityMs`。
   - 排程每 `5` 秒檢查，超過 `idle-timeout-seconds`（預設 `300` 秒）即標記 AFK；一旦活動即自動解除。

### 4.3 `[AFK]` 顯示與防重複

- **Tab 名單前綴**：`tab-prefix-enabled: true`，格式預設 `&7[AFK] &r`（解除 AFK 時準確還原進入前的 `playerListName`，避免破壞其他外掛／權限組顏色）。
- **聊天室前綴**：`chat-prefix-enabled: true`，使用 Paper `AsyncChatEvent` renderer 包裝（解除後立即恢復）。
- **防重複偵測**：若偵測到玩家顯示名稱或聊天前綴**已包含 `[AFK]`**（例如服主已開啟 EssentialsX 內建 AFK 前綴設定），自動跳過不重複疊加！

### 4.4 平衡保護規則與戰鬥防逃戰機制

- **戰鬥延遲（Combat Grace Delay）**：
  - 每次玩家受到非環境之戰鬥傷害（玩家／怪物／投射物）或主動攻擊他人，記錄 `lastCombatAtMs`。
  - 進入 AFK 後，必須同時滿足「`now - lastCombatAtMs >= 15s`」（可設定 `combat-grace-seconds: 15`），才啟動下列保護！若玩家試圖在 PvP 或打怪中途直接 `/afk` 避戰，保護會延遲 15 秒後才生效，並提示玩家「剛結束戰鬥，保護將於 X 秒後生效」。
- **生效後之保護項目**：
  1. **取消怪物鎖定**：監聽 `EntityTargetLivingEntityEvent`，若目標為受保護 AFK 玩家，設為 `cancelled = true`（若怪物原本就鎖定該玩家且進入保護期，也立即清除目標）。
  2. **防推擠**：
     - **實體推擠**：進入保護時將玩家加入臨時無碰撞 Team（或使用 `Entity#setCollidable(false)` 並在離開 AFK 時確實還原；需留意避免覆蓋原本就是 false 的設定）。
     - **水流／活塞推擠**：取消對受保護 AFK 玩家生效之活塞移動／於 `PlayerMoveEvent` 若玩家未主動移動且疑似被水流推離則溫和忽略或使用伺服器端防位移策略（實作時優先以低成本的**活塞阻擋＋實體取消碰撞＋岩漿／火免傷**確保不產生拉回抖動或反作弊誤判）。
  3. **免疫環境傷害**：監聽 `EntityDamageEvent`，受保護期間取消以下原因：
     - `LAVA`、`FIRE`、`FIRE_TICK`、`HOT_FLOOR`、`SUFFOCATION`
     - 若處於岩漿中受保護，額外熄滅火焰 tick（`setFireTicks(0)`）。
  4. **不介入的項目**（維持平衡）：仍會受到虛空（`VOID`）、`/kill`、飢餓／一般戰鬥（若處於 15s 寬限期內）影響；**禁止**在未滿 15 秒戰鬥冷卻時取消傷害。
- **AFK 狀態離開**：一旦解除 AFK，立即恢復 `collidable`、移除 Tab/聊天 `[AFK]`、清空保護狀態。玩家離線時確實清理記憶體狀態與暫存 Team。

### 4.5 TPA 與密語自動回覆

- **TPA 自動提示**：
  - 整合既有 [EssentialsTpaListener.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/tpa/EssentialsTpaListener.java)（當 `target` 處於 AFK 時）：
    - 不阻斷原本的 TPA 請求（讓對方回來後仍可選擇接受），但立刻給 `requester` 發送提示：「`<玩家> 目前掛機中（已掛機 X 分鐘），可能無法立即回應你的傳送請求。`」
- **密語自動提示**：
  - 若有 EssentialsX：監聽 `net.ess3.api.events.PrivateMessagePreSendEvent`（`EventPriority.MONITOR`, `ignoreCancelled = true`）。
  - 若無 EssentialsX：監聽常見密語指令前處理 `PlayerCommandPreprocessEvent`（`/msg`、`/tell`、`/w`、`/whisper`、`/pm`、`/r`）。
  - 給發送者回覆：「`<玩家> 目前掛機中（已掛機 X 分鐘），稍後可能會看到你的訊息。`」
- **防洗頻冷卻**：依 `(senderUuid, targetUuid)` 設定回覆冷卻（預設 `30` 秒），同一人連續密語不洗版。

### 4.6 設定檔 `gameplay/afk-protection.yml`

- 頂層 section：`afk-protection:`
- 關鍵鍵值：
  - `enabled` (`true`)
  - `use-essentials-if-present` (`true`)
  - `fallback-idle-timeout-seconds` (`300`)
  - `tab-prefix-enabled` (`true`), `tab-prefix` (`"&7[AFK] &r"`)
  - `chat-prefix-enabled` (`true`), `chat-prefix` (`"&7[AFK] &r"`)
  - `combat-grace-seconds` (`15`)
  - `protect-mob-target` (`true`)
  - `protect-push` (`true`)
  - `protect-lava-fire-suffocation` (`true`)
  - `auto-reply-tpa` (`true`)
  - `auto-reply-whisper` (`true`)
  - `auto-reply-cooldown-seconds` (`30`)

### 4.7 建議套件結構與測試重點

- 新增 `com.kubryan.sfutilitybridge.afk`：`AfkProtectionConfig`、`AfkProtectionManager`、`AfkEssentialsHook`、`AfkProtectionListener`
- 接線 [EssentialsTpaListener.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/tpa/EssentialsTpaListener.java)
- 單元測試（`AfkProtectionTest`）：驗證 15 秒戰鬥延遲計算、自動回覆冷卻防洗頻、已含 `[AFK]` 防重複前綴判斷、備援閒置超時判定。

---

## 5. 共用接線總覽

| 既有檔案 | 變動摘要 |
| --- | --- |
| [ConfigManager.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/config/ConfigManager.java) | 新增 4 個設定檔路徑與 `MODULE_SECTIONS`：`gameplay/biome-compass.yml`、`gameplay/gourmet-codex.yml`、`gameplay/cardboard-box.yml`、`gameplay/afk-protection.yml`。 |
| [plugin.yml](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/resources/plugin.yml) | 新增 `softdepend`：`ExoticGarden`、`Gastronomicon`、`BreweryMenu`；新增 `/sfbridge` 子指令提示（`gourmet`、`box`、`afk`）。 |
| [SfuGuideCategoryRegistry.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/slimefun/SfuGuideCategoryRegistry.java) | 生態域指南針放入 `TOOLS`；方塊打包箱放入 `LOGISTICS`。 |
| [WaypointManager.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/waypoint/WaypointManager.java) | 支援暫存追蹤目標（`biome:` / `struct:`），不佔用個人上限，提供轉存永久路徑點與分享小隊。 |
| [EssentialsTpaListener.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/tpa/EssentialsTpaListener.java) | 在 TPA 請求進線時查詢 `AfkProtectionManager` 並送出掛機提示。 |
| [MainMenuCategoryRenderer.java](file:///c:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/gui/MainMenuCategoryRenderer.java) / `MainMenuClickRouter.java` | 新增「美食料理圖鑑」入口（與釣魚圖鑑鄰近），以及圖鑑稱號快速切換入口。 |
| `BedrockFormManager.java` / `BedrockMainForms.java` | 註冊 `BedrockBiomeCompassForms`、`BedrockGourmetCodexForms` 入口。 |
| `SFUtilityBridge.java` / `PluginLifecycleCoordinator.java` | 生命週期初始化、監聽器註冊、熱重載與關閉清理（還原所有線上 AFK 玩家 `collidable` 與前綴）。 |

---

## 6. 建議實作順序

1. **智慧 AFK 掛機保護**：獨立性高、無 DB 遷移、可直接串接既有 EssentialsX。
2. **生態域指南針**：僅整合 `waypoint/` 與新增 1 個 Slimefun 道具，風險低、回饋感強。
3. **美食料理圖鑑**：復用 `FishingCodex` 成熟架構，並以純執行期安全偵測對接外部插件。
4. **領地搬家「方塊打包箱」**：涉及容器資料原子寫入與防刷防套娃，最後單獨進行最完整的邊界測試與驗證。

---

## 7. 風險與防濫用查核清單

- [x] 生態域定位同時查詢數受限、具備 `10s` 冷卻與 `60s` 量化快取，不會造成主執行緒卡頓。（`BiomeCompassCatalogTest` 與 `maxConcurrentSearches`／`resultCache` 驗證通過）
- [x] 生態域指南針暫存目標不佔用個人路徑點上限，跨世界／離線自動停止。（`WaypointManager` `temporaryTargets` 與 `onPlayerChangedWorld`／`onPlayerQuit` 已驗證實作）
- [x] 美食圖鑑不包含任何原版食物，且不引用或閱讀任何 GPL 插件原始碼。（`GourmetExternalBridge` 僅讀 Slimefun 公開 Registry 與 PDC）
- [x] 美食圖鑑在未安裝 `ExoticGarden` / `Gastronomicon` / `BreweryMenu` 時自動隱藏對應頁籤且零報錯。（`GourmetCodexTest` 驗證通過）
- [x] 美食圖鑑稱號純外觀無數值加成，外掛停用後已解鎖稱號不倒扣。（`GourmetCodexTest` 與 DB `unlocked_titles_csv` 驗證通過）
- [x] 方塊打包箱僅允許於具備破壞／建造權限之領地內打包與還原。（共用 `LandProtectionListener.canBreakOrPlace`）
- [x] 方塊打包箱採嚴格白名單、攔截 Slimefun `BlockStorage` 與所有套娃容器，雙格大箱僅處理點擊半邊。（`CardboardBoxPolicyTest` 與 `Chest#getBlockInventory()` 已驗證實作）
- [x] 方塊打包箱使用 DB UUID 三態原子更新（`WRAPPED` → `PACKED` → `UNPACKED` 皆須影響列數 == 1），且地上紙箱防爆炸／活塞／燃燒／誤開，徹底杜絕複製物品與封包過大踢人。（`CardboardBoxPolicyTest` 與同步條件更新 SQL 已驗證實作）
- [x] 智慧 AFK 保護具 15 秒戰鬥延遲，禁止戰鬥中 `/afk` 秒無敵。（`AfkProtectionTest` 驗證通過）
- [x] 智慧 AFK `[AFK]` 標記自動避開與 EssentialsX 前綴重複，且玩家離線／關服時正確還原 `collidable` 與名稱。（`AfkProtectionTest` 與 `shutdown()`／`handleQuit()` 已驗證實作）
- [x] 全功能皆具備 Java GUI 與 Bedrock Form 雙端操作支援，無 Shift-only 操作。（`BiomeCompassMenu`＋`BedrockBiomeCompassForms`、`GourmetCodexMenu`＋`BedrockGourmetCodexForms`、方塊打包箱單擊三段流程皆已實作）
