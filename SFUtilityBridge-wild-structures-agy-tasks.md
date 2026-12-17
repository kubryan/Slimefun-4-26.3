# SFUtilityBridge 野外遺跡系統 Phase 1 — agy 實作任務清單

> 對應設計文件：`SFUtilityBridge-wild-structures-design.md`
> 適用規範：`SFUtilityBridge-Gemini-agy-rules.md`、`SFUtilityBridge-implementation-order.md`
> 運作方式：一次只做一個 Task；每個 Task 先 `/plan` 盤點影響檔案並等 KU 批准，再 `/goal` 實作＋執行 `./gradlew test` 編譯驗收。
> 硬性守則：純 Paper 26.3 API（零 NMS）、不新增 `build.gradle.kts` 主依賴、新功能預設 `enabled: false`、不引入金錢／Vault、JUnit 5 單元測試禁止使用 Mockito／ByteBuddy（沿用記憶體內 SQLite）。

## 前置條件檢查（開始 Task 1 前必做）

1. 確認主線基準建置（`./gradlew clean test`）為綠燈。
2. 將 `sfu_structures_datapack_phase1.zip` 解壓放入 `src/main/resources/datapack/sfu_structures/`（待 KU 補入實機錄製的 `ruin_outpost.nbt` 與 `sunken_shrine.nbt` 即可完整測試地形生成）。
3. 盤點現有 `ConfigManager`、`ModuleRegistry`、`SFUtilityBridge` 啟動註冊順序，確認新套件 `com.kubryan.sfutilitybridge.structure` 不與現有指令或監聽器衝突。

## Task 1：設定檔分層與 `StructureModule` 模組骨架

- **目標**：建立 `gameplay/structures.yml` 設定檔與 `StructureModule`（實作 `BridgeModule`），確保預設 `enabled: false` 時完全不註冊監聽器、不寫入任何 Datapack。
- **修改／新增範圍**：
  - 新增 `src/main/resources/gameplay/structures.yml`（預設 `enabled: false`、`allowed-worlds` 僅含 `world`／`world_nether`／`world_the_end`、`datapack.sync-mode: AUTO_SYNC`）。
  - 修改 `ConfigManager`（若需註冊新分類檔鍵名）與 `SFUtilityBridge` / `ModuleRegistry`，掛載模組名稱 `structure`，支援 `/sfbridge reload structure`。
  - 新增 `com.kubryan.sfutilitybridge.structure.StructureConfig`（強型別設定讀取物件，不可把原始 `FileConfiguration` 散落於業務邏輯）與 `StructureModule`。
- **驗收條件**：
  - `./gradlew test` 通過。
  - `enabled: false` 啟動時零警告、不更動世界資料夾；`/sfbridge reload structure` 可正常切換並重載設定。

## Task 2：`DatapackSyncService` 自動部署與版本檢查

- **目標**：在 `StructureModule` 啟用時，自動比對 `.jar` 內建的 `sfu-datapack-version.txt` 與目標世界 `datapacks/sfu_structures.zip` 的版號／雜湊，安全同步而不覆蓋管理員手動模式。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.structure.DatapackSyncService`。
  - 支援 `AUTO_SYNC`（不同版號時打包寫入 `datapacks/sfu_structures.zip` 並印出繁體中文重啟提醒）、`WARN_ONLY`（僅警告不寫檔）、`DISABLED`（完全跳過）。
  - 嚴格檢查目標世界存在性，絕不對 `Galactifun` 星球世界或 `sfb_dungeon` 寫入任何檔案。
  - 新增 JUnit 5 單元測試 `DatapackSyncServiceTest`（使用 `@TempDir` 驗證首次寫入、同版號跳過、改版覆寫、`WARN_ONLY` 不寫檔）。
- **驗收條件**：
  - `DatapackSyncServiceTest` 全數綠燈。
  - 產出的 `sfu_structures.zip` 內 `pack.mcmeta` 使用 Minecraft 26.3 原生 `min_format: [121, 0]` / `max_format: [121, 0]`（不含已棄用的 `pack_format`）。

## Task 3：`StructureLootListener` 戰利品動態注入與防刷保護

- **目標**：監聽 Paper `LootGenerateEvent`，僅在玩家首次開箱（或漏斗抽取）且戰利品表屬於 `sfu_structures:chests/*` 時，動態注入 Slimefun 材料、`sfb_dungeon` 鑰匙預留掛點與前中期過渡詞綴裝。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.structure.StructureLootTableRegistry`（讀取 `gameplay/structures.yml` 戰利品權重池與 `max-affix-tier` 上限鎖定）。
  - 新增 `com.kubryan.sfutilitybridge.structure.StructureLootListener`：
    - 嚴格檢查世界白名單與容器 `TileState` PDC 鍵 `sfu_structure_looted`（已觸發直接略過）。
    - 實作「單一玩家每小時高階箱軟上限（`anti-farm.hourly-vault-soft-cap`）」，超過後降級為基礎材料並發送繁體中文提示。
    - 軟相依降級：若 `affix/`、`sfb_dungeon` 或特定 Slimefun 物品尚未就緒，優雅略過並回退基礎戰利品，禁止拋出 `NullPointerException`。
  - 新增 JUnit 5 單元測試 `StructureLootTableRegistryTest`（驗證權重抽樣、軟上限降級、無效物品 ID 優雅降級）。
- **驗收條件**：
  - 單元測試全數通過。
  - 全程**不使用 `ChunkLoadEvent` 掃描方塊**。

## Task 4：`StructureGuardianManager`（`minecraft:marker` 惰性守衛喚醒）

- **目標**：透過 `.nbt` 內預埋的 `minecraft:marker`（Tag 格式 `sfu_spawn:<pool_id>`），在玩家靠近時惰性刷出 `elite/` 主題守衛並立即銷毀 Marker。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.structure.StructureGuardianManager`：
    - 監聽 `EntitiesLoadEvent`（僅遍歷事件傳入實體，不掃方塊）與 `EntitiesUnloadEvent`，以 Chunk Key 分桶維護待觸發 Marker 的記憶體索引。
    - 以每秒 1 次（`scan-interval-ticks: 20`）的低頻排程檢查白名單世界內玩家所在與相鄰 Chunk（**禁止綁定 `PlayerMoveEvent`**）。
    - 玩家進入 `activation-radius`（預設 20 格）時：立即 `marker.remove()` 防止重複觸發、受限於 `max-active-per-chunk` 上限、呼叫 `elite/` 套用器（若未啟用則降級為原版強化怪）、寫入防 `ClearLag` PDC 標記並設定 `despawn-after-seconds` 自動清理。
  - 新增 JUnit 5 單元測試 `StructureGuardianIndexTest`（驗證 Chunk 分桶索引註冊、卸載清除與單次消費防重入）。
- **驗收條件**：
  - 單元測試全數通過；卸載模組或 `/sfbridge reload structure` 時正確取消排程任務並清空記憶體索引，無 Memory Leak。

## Task 5：管理員測試指令、領地保護檢查與 P0 實機驗收

- **目標**：提供安全的管理員測試指令並對齊 `plugin.yml` 權限，完成 Purpur 26.3 實機 P0 驗收。
- **修改／新增範圍**：
  - 於 `/sfbridge` 新增子指令（需 `sfutilitybridge.admin` 權限，同步更新 `plugin.yml`）：
    - `/sfbridge structure status`：顯示模組狀態、已同步 Datapack 版號、目前索引中的待觸發 Marker 數量。
    - `/sfbridge structure sync`：手動觸發一次 `DatapackSyncService` 檢查。
    - `/sfbridge structure testloot <table_id>`：於管理員腳下測試生成一次指定遺跡戰利品箱（執行前先檢查 `land/` 玩家領地，若位於他人領地內直接拒絕並輸出繁體中文錯誤訊息）。
- **P0 實機驗收清單（逐項勾選通過才算 Phase 1 完成）**：
  - [ ] `./gradlew clean test` 全綠且 `enabled: false` 開服零報錯。
  - [ ] 改為 `enabled: true` 開服後，`world/datapacks/sfu_structures.zip` 自動建立並輸出重啟提示。
  - [ ] 放入 `ruin_outpost.nbt` 與 `sunken_shrine.nbt` 重啟後，`/locate structure #sfu_structures:all` 可定位並自然生成，地形融合無懸空，且 `Galactifun` 星球與 `sfb_dungeon` 無任何異狀。
  - [ ] 多人穿鞘翅跑新區塊，觀察 `/tps` 與 MSPT 無顯著尖峰。
  - [ ] 首次開箱正確產出 Slimefun／過渡詞綴戰利品，重複開箱或重啟後不會二次注入。
  - [ ] 靠近遺跡正確喚醒守衛並移除 `Marker`，`ClearLag` 倒數清怪時不會誤刪守衛，且 Java 與基岩版（Geyser）體驗一致。
