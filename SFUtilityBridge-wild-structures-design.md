# SFUtilityBridge 野外自然生成遺跡系統設計規格書

> 狀態：初稿草案（2026-12-17，依顧問團複審共識「方案 C 混合架構＋模式 1 上下游漏斗（70% 副本導流／30% 野外專屬收集）」起草；未 push、未實作）
> 適用環境：Purpur / Paper 26.3、Java 25、Slimefun4 RC-37、MIT 授權（零 NMS、零新增外部硬相依、不引入金錢／Vault 經濟）
> 建議排程位置：排於主線 `#1`–`#8`（詞綴菁英 RC3、飾品欄、個人戰利品箱、`sfb_dungeon` 地牢 Phase 1）之後；其中純原版 Datapack 建築模板可獨立先行驗證

## 1. 系統定位與核心設計原則

本系統旨在於主世界、地獄與終界自然生成模組級品質的探索建築（遺跡、哨站、秘境神殿），解決原版跑圖缺乏黏液科技回饋與探索動力的痛點，同時與現有 `sfb_dungeon` 虛空副本形成互補而非內耗。

- **架構選型（方案 C 混合式）**：由**原版 Datapack（Worldgen JSON + Jigsaw + `.nbt`）**負責多執行緒世界生成、地形融合（`beard_thin`／`bury`）與 `/locate` 探險家地圖；由 **`SFUtilityBridge`（`structure/` 套件，純 Paper 26.3 API）**負責戰利品動態注入、菁英守衛喚醒、探險圖鑑與防刷防護。
- **進度區隔（70% 副本導流＋30% 野外專屬收集）**：
  - **70% 上游漏斗**：產出 `sfb_dungeon` 入場鑰匙碎片／稀缺合成材料、前期至中期過渡詞綴裝（嚴格鎖定稀有度上限，不掉終局畢業裝與副本 Boss 專屬掉落）與基礎 Slimefun 資源。
  - **30% 野外專屬收集**：提供不打高壓副本的建築黨、休閒探索黨與基岩版玩家獨立收尾目標，包含遺跡限定裝飾品／稱號、探索向過渡飾品，以及與「生態釣魚收集系統」聯動的秘境釣魚池（提供特定水池加權或隱藏圖鑑線索）。
- **嚴格效能紅線（48 插件環境守則）**：
  - **禁止**在 `ChunkLoadEvent` 或 `BlockPopulator` 遍歷整個區塊方塊。
  - **禁止**對 `Galactifun` 星球世界與 `sfb_dungeon` 虛空世界啟用自然生成或事件注入。
  - 新系統預設 `enabled: false`，所有可調參數收納於 `gameplay/structures.yml`，並實作 `BridgeModule` 支援 `/sfbridge reload structure`（熱重載插件端戰利品、怪池與冷卻；Datapack 結構定義異動需重啟生效）。

## 2. 系統架構與套件規劃

沿用 `SFUtilityBridge` 既有分層規範，不將邏輯塞回主類別或 GUI 類別，亦不修改 `build.gradle.kts` 既有依賴。

| 層級／路徑 | 職責說明 | 備註 |
| :--- | :--- | :--- |
| `src/main/resources/datapack/sfu_structures/` | 內建原版 Datapack 原始檔（`pack.mcmeta`、Worldgen JSON、`.nbt` 模板與空殼 Loot Table） | 隨 `.jar` 打包，由啟動同步器部署 |
| `com.kubryan.sfutilitybridge.structure.StructureModule` | 實作 `BridgeModule`，管理生命週期、設定重載與監聽器狀態 | 註冊至 `ModuleRegistry` |
| `com.kubryan.sfutilitybridge.structure.DatapackSyncService` | 啟動時比對版號，自動將內建 Datapack 同步至白名單世界的 `datapacks/` | 偵測更新時印出重啟提醒，不強制覆蓋管理員自訂檔 |
| `com.kubryan.sfutilitybridge.structure.StructureLootListener` | 監聽 `LootGenerateEvent`，攔截 `sfu_structures:chests/*` 並動態注入 Slimefun／鑰匙／詞綴物品 | 零平時開銷，開箱當下才運算並寫入防重複 PDC |
| `com.kubryan.sfutilitybridge.structure.StructureGuardianManager` | 偵測 `.nbt` 預埋的 `minecraft:marker`（帶 `sfu_guard` Tag），於玩家靠近時喚醒 `elite/` 守衛 | 單次觸發即移除 Marker，掛載防 `ClearLag` 標記 |
| `com.kubryan.sfutilitybridge.structure.StructureDiscoveryService` | 記錄玩家首次發現各類遺跡的探索進度（SQLite / MySQL 持久化，無 DB 降級 YAML） | 串接 Java GUI 與基岩版 `BedrockFormManager` |
| `gameplay/structures.yml` | 系統開關、世界白名單、Datapack 自動同步策略、戰利品權重、守衛上限與冷卻設定 | 透過 `ConfigManager` 統一載入 |

## 3. Datapack 自動部署與版本管理策略

為消弭「`.jar` ＋ `world/datapacks/` 雙軌維運」的操作摩擦，啟動流程採**版本雜湊比對＋保守覆蓋**機制：

1. **版本識別**：內建 Datapack 根目錄包含 `sfu-datapack-version.txt`（記錄語意版號與 SHA-256 摘要）。
2. **啟動檢查（`onEnable`）**：僅針對 `gameplay/structures.yml` `allowed-worlds` 清單中已存在的主世界資料夾（預設僅 `world`，因 Minecraft 由主世界 `datapacks/` 統一載入全維度 Worldgen）檢查 `datapacks/sfu_structures.zip`。
3. **三種同步模式（可於 YAML 設定）**：
   - `AUTO_SYNC`（預設）：版本不同時自動寫入新的 `sfu_structures.zip`，並在主控台輸出醒目提示：`[SFUtilityBridge] 已更新野外遺跡 Datapack（vX.Y），請重啟伺服器以套用最新地形結構。`
   - `WARN_ONLY`：僅比對版號並警告，適合管理員自行魔改 Datapack 的情境。
   - `DISABLED`：完全交由管理員手動管理。
4. **相容性隔離**：Worldgen JSON 中的 `biomes` 與 `dimension` 嚴格指定原版主世界／地獄／終界生態域標籤（如 `#minecraft:is_forest`、`#minecraft:is_ocean`），確保不污染 `Galactifun` 自訂星球維度與 `sfb_dungeon`。

## 4. 零卡頓內容注入機制（效能核心）

### 4.1 戰利品箱注入（`LootGenerateEvent`）

- Datapack 的 `.nbt` 模板中，寶箱不預放物品，而是綁定自訂命名空間的空殼戰利品表，例如：
  - `sfu_structures:chests/outpost_common`（野外哨站一般箱）
  - `sfu_structures:chests/ruin_vault`（大型遺跡密室箱）
  - `sfu_structures:chests/shrine_fishing`（秘境水畔神龕箱）
- 當玩家首次打開寶箱（或漏斗嘗試抽取）觸發原版 `LootGenerateEvent` 時，`StructureLootListener` 檢查 `LootTable#getKey()` 是否符合 `sfu_structures:chests/*`：
  1. 確認所屬世界位於白名單，且該容器 `TileState` 的 PDC 不含 `sfu_structure_looted`。
  2. 清空或保留原版基礎雜物，依 `gameplay/structures.yml` 權重池動態生成 Slimefun 材料、副本鑰匙碎片、過渡詞綴裝或收集品。
  3. 寫入 `sfu_structure_looted = 1` 至容器 PDC，防止任何重置漏洞或重複領取。
  4. 若 `#7` 個人化戰利品箱系統已啟用，可於 Phase 2 選擇將「密室主箱」無縫轉交個人箱機制，避免先到玩家洗劫後後來玩家撲空。

### 4.2 菁英守衛與機關喚醒（`minecraft:marker` 惰性觸發）

- 嚴禁於區塊載入時掃描羊毛方塊。改在製作 `.nbt` 模板時，於指定刷怪座標放置原版 `minecraft:marker` 實體（純伺服端資料實體，無 AI、無碰撞、不傳送封包給客戶端，對 Java 與基岩版皆零渲染負擔），並賦予自訂 Tag（例如 `sfu_spawn:ruin_guard_t1`）。
- 監聽 `EntitiesLoadEvent`（僅檢視該事件傳入的少量實體列表，不掃方塊）：若發現帶有 `sfu_spawn:*` Tag 的 Marker，將其座標註冊進記憶體內的輕量空間索引（以 Chunk Key 分桶）。
- 當玩家移動進入觸發半徑（預設 20 格，採每秒 1 次的低頻排程檢查玩家所在與相鄰 Chunk，不綁高頻 `PlayerMoveEvent`）：
  1. 立即移除該 `Marker` 實體（確保絕不重複刷怪）。
  2. 呼叫既有的 `elite/` 屬性與詞綴套用器生成 1–3 隻主題守衛（難度上限鎖定於主世界前中期菁英，不搶副本 Boss 鋒頭）。
  3. 為守衛掛上與 `sfb_dungeon` 一致的防 `ClearLag` PDC 標記，並設定離戰過遠或超過存活上限（預設 15 分鐘）後自動消散，避免野外殘留大量實體拖累 TPS。

## 5. 建築類型規劃與獎勵分層

初期（Phase 1）先以 4 種辨識度高、能直接串聯現有系統的代表性結構落地，待實機驗證 TPS 與掉率後再擴充：

| 結構代號 | 生態域與維度 | 規模與拼裝方式 | 核心玩法與獎勵定位 | 連動系統 |
| :--- | :--- | :--- | :--- | :--- |
| `sfu_ruin_outpost`（古文明前哨站） | 主世界平原／森林／針葉林 | 中型單體（約 15×15，原生 `beard_thin` 墊地基） | **70% 副本導流**：掉落低階詞綴裝、Slimefun 基礎礦粉與 `sfb_dungeon` 鑰匙碎片 | `elite/`、`affix/`、`sfb_dungeon` |
| `sfu_sunken_shrine`（秘境水畔神龕） | 主世界沼澤／溫暖海洋／河流 | 中小型水景（約 13×13） | **30% 休閒收集**：內建特色水池標記，在此釣魚可觸發遺跡秘境加權，箱子含魚餌與限定外觀 | `生態釣魚收集系統` |
| `sfu_clockwork_tower`（失落齒輪高塔） | 主世界山地／惡地 | 大型 Jigsaw（3–4 層垂直隨機拼裝） | **混合導流**：中層守衛把關、頂層密室箱必掉高機率鑰匙組件與探索向飾品碎片 | `elite/`、`accessory/`、`sfb_dungeon` |
| `sfu_nether_forge`（煉獄古鍛爐） | 地獄玄武岩三角洲／緋紅森林 | 中大型地底嵌入（`bury` 適配） | **中後期導流**：產出進階重鑄素材、耐熱探索道具與地獄主題鑰匙組件 | `affix/`、`sfb_dungeon` |

- **戰力天花板守則**：野外遺跡**絕不掉落**最高階傳說詞綴畢業裝、`sfb_dungeon` 專屬 Boss 掉落物或無限制免費刷怪籠，確保野外探索是副本與 Slimefun 科技線的「催化劑」而非「替代品」。
- **跨平台探索引導（Java + 基岩版）**：
  - 支援原版 `/locate structure #sfu_structures:all`（管理員除錯用）與原版探險家地圖（可作為 SFU 任務書獎勵或村民／任務兌換物，不收金錢）。
  - 於 `/sfu` 實用橋接終端新增「野外遺跡圖鑑」分頁（同步實作 Java GUI 與 `BedrockFormManager` 單擊表單），顯示已發現的結構類型、首次發現獎勵與生態域提示。

## 6. 跨系統安全防線與防刷設計

- **領地與建築保護**：自然生成僅發生於未探索新區塊，絕不覆蓋玩家既有建築；管理員測試用的手動生成指令（`/sfbridge structure paste <id>`）必須先檢查是否與 `land/` 玩家領地重疊，重疊時直接拒絕並提示繁體中文錯誤訊息。
- **防鞘翅掠奪式跑圖膨脹**：透過 Datapack `structure_set` 的 `spacing`（建議 28–40 區塊）與 `separation`（建議 12–16 區塊）拉開合理間距，並於 `gameplay/structures.yml` 設定「單一玩家每小時可觸發的遺跡高階獎勵箱軟上限」（超過後改掉基礎材料並給出友善提示），降低惡意開圖撐爆硬碟的誘因。
- **軟相依優雅降級**：
  - 若 `elite/` 或 `sfb_dungeon` 模組尚未啟用或關閉，戰利品池自動略過對應品項並退回原版／Slimefun 基礎獎勵，守衛改刷原版強化怪，不得拋出 `NullPointerException` 或阻斷開服。
  - 缺少 `Geyser-Spigot`／`floodgate` 時僅略過基岩表單註冊，不影響 Java 端運作。
- **資料持久化與遷移**：玩家「遺跡首次發現紀錄」走既有的 `DatabaseManager`（`MigrationRunner` 新增獨立版號資料表 `sfu_structure_discovery`），資料庫不可用時自動降級為本地 YAML。

## 7. `gameplay/structures.yml` 設定檔結構草案

```yaml
enabled: false

datapack:
  sync-mode: AUTO_SYNC # AUTO_SYNC | WARN_ONLY | DISABLED
  target-world: world

allowed-worlds:
  - world
  - world_nether
  - world_the_end

guardian:
  activation-radius: 20
  scan-interval-ticks: 20
  despawn-after-seconds: 900
  max-active-per-chunk: 4

anti-farm:
  hourly-vault-soft-cap: 8

loot:
  enable-dungeon-key-drops: true
  enable-affix-drops: true
  max-affix-tier: RARE
  enable-fishing-shrine-bonus: true
```

## 8. 分期實作與 P0 實機驗收清單

### 分期規劃

- **Phase 1（骨架與單一遺跡閉環）**：完成 `StructureModule`、`DatapackSyncService`、`StructureLootListener`、`StructureGuardianManager`，搭配 1 個主世界前哨站（`sfu_ruin_outpost`）與 1 個水畔神龕（`sfu_sunken_shrine`）Datapack 模板。
- **Phase 2（大型 Jigsaw 結構與圖鑑 UI）**：補齊齒輪高塔、煉獄古鍛爐、遺跡發現圖鑑（Java GUI＋基岩表單）與探險家地圖獲取途徑，並串接個人戰利品箱（若 `#7` 已上線）。
- **Phase 3（深度生態聯動）**：秘境水畔神龕正式接入「生態釣魚收集系統」的特殊池加權，並評估是否在 `Galactifun` 獨立星球維度製作專屬太空遺跡（嚴格獨立白名單）。

### 單元測試與 P0 實機驗收清單

- **JUnit 5 單元測試（無 Mockito，沿用記憶體內 SQLite）**：
  - `DatapackSyncService` 版號比對、首次寫入、`WARN_ONLY` 不覆蓋邏輯測試。
  - `StructureLootListener` 權重抽樣、軟上限降級、PDC 防重複觸發測試。
  - `StructureDiscoveryService` SQLite 寫入與無 DB YAML 降級測試。
- **P0 實機驗收（Purpur 26.3 測試服）**：
  1. `enabled: false` 時開服零錯誤、不寫入 Datapack；改為 `true` 後自動同步並提示重啟。
  2. 重啟後透過 `/locate structure` 定位新生成遺跡，確認地形融合無懸空、無切山壁，且 `Galactifun` 星球與 `sfb_dungeon` 完全不受影響。
  3. 玩家穿鞘翅高速探索新區塊，觀察 `/tps` 與 MSPT 無顯著尖峰。
  4. 首次開箱正確注入 Slimefun 物品與鑰匙碎片，重複開箱或重載伺服器不會二次生成；靠近遺跡正確喚醒守衛並移除 `Marker`，且 `ClearLag` 倒數歸零時不誤清守衛。
  5. Java 版與基岩版（Geyser）皆能正常檢視遺跡結構、開箱與操作圖鑑選單。
