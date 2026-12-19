# SFUtilityBridge 科技傳送門網路 — agy 實作任務清單（✅ 已實作）

> 對應設計文件：`SFUtilityBridge-portal-network-design.md`
> 適用規範：`SFUtilityBridge-Gemini-agy-rules.md`、`SFUtilityBridge-implementation-order.md`
> 運作方式：一次只做一個 Task；每個 Task 先 `/plan` 盤點影響檔案並等 KU 批准，再 `/goal` 實作＋執行 `./gradlew test` 編譯驗收。
> 硬性守則：純 Paper 26.3 API（零 NMS）、不新增 `build.gradle.kts` 主依賴、新功能預設 `enabled: false`、免接外部電網（內建電池配方）、不引入金錢／Vault、JUnit 5 測試禁止使用 Mockito／ByteBuddy（沿用記憶體內 SQLite）。

## 前置條件檢查（開始 Task 1 前必做）

1. 確認主線基準建置（`./gradlew clean test`）為綠燈。
2. 盤點現有 `ConfigManager`、`DatabaseManager`／`MigrationRunner`、`ModuleRegistry`、`BedrockFormManager` 與 `land/` 領地權限介面，確認新套件 `com.kubryan.sfutilitybridge.portal` 不與既有功能衝突。

## Task 1：設定檔、模組骨架與 Slimefun 物品註冊

- **目標**：建立 `gameplay/portal.yml`、`PortalModule`（實作 `BridgeModule`）以及 `SFU_PORTAL_FRAME` 與 `SFU_PORTAL_CORE` 兩項 Slimefun 自訂方塊。
- **修改／新增範圍**：
  - 新增 `src/main/resources/gameplay/portal.yml`（預設 `enabled: false`、內徑 `1×2` 至 `15×15`、`allow-missing-corners: true`、預設色 `CYAN`、世界白名單僅含 `world`／`world_nether`／`world_the_end`）。
  - 新增 `com.kubryan.sfutilitybridge.portal.PortalConfig` 與 `PortalModule`，註冊至 `ModuleRegistry` 支援 `/sfbridge reload portal`。
  - 註冊 `SFU_PORTAL_FRAME`（強化合金錠＋黑曜石＋終界珍珠，單次產出依 YAML 預設 6 塊）與 `SFU_PORTAL_CORE`（含 Slimefun 基礎電池／能量元件，不掛 `EnergyNetComponent`，免外部接線）。
- **驗收條件**：
  - `./gradlew test` 通過；`enabled: false` 啟動時零錯誤且不註冊監聽器。

## Task 2：資料庫遷移與 `PortalRepository`（Mekanism 頻率與三層權限）

- **目標**：持久化頻率、信任名單與傳送門節點，確保跨未載入區塊也能即時查詢 `1/2`／`2/2` 狀態與權限。
- **修改／新增範圍**：
  - 於 `MigrationRunner` 新增獨立版號遷移，建立 `sfu_portal_frequencies`、`sfu_portal_trusted`、`sfu_portal_nodes` 三張表（保留無 DB 時降級本地 YAML 機制）。
  - 新增 `com.kubryan.sfutilitybridge.portal.PortalRepository`：
    - 實作 `PRIVATE`／`TRUSTED`／`PUBLIC` 三層可見性查詢與名稱唯一性規則（`PUBLIC` 全服唯一、`PRIVATE`/`TRUSTED` 以 `(owner_uuid, name)` 唯一）。
    - 嚴格執行每頻率上限 `2/2`（滿額拒絕綁定）、單人頻率數量上限（預設 10）與 16 色更新。
  - 新增 JUnit 5 單元測試 `PortalRepositoryTest`（記憶體內 SQLite，測試建立、權限隔離、`2/2` 滿額拒絕、拆除降回 `1/2`、刪頻率級聯清除與 YAML 降級）。
- **驗收條件**：
  - `PortalRepositoryTest` 全數綠燈。

## Task 3：`PortalFrameValidator` 結構掃描與解構保護

- **目標**：驗證任意 `1×2` 至 `15×15` 直立矩形框架（東西／南北雙軸），並在框架或核心被破壞時安全降級頻率。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.portal.PortalFrameValidator`（僅依 `BlockStorage` 辨識 `SFU_PORTAL_FRAME`／`SFU_PORTAL_CORE`，支援 `allow-missing-corners` 容錯，確認門洞內部為空氣）。
  - 掛載 `BlockBreakHandler`、爆炸與活塞事件防護：禁止活塞推動框架與核心；任一構成方塊被破壞時立即移除該節點、清除門面 `BlockDisplay`，並將原頻率從 `2/2` 降回 `1/2` 且同步通知熄滅對面門膜。
  - 新增 JUnit 5 單元測試 `PortalFrameValidatorTest`（覆蓋 `1×2`、`2×3`、`15×15` 合法矩形、缺角容錯、`16×15` 超限拒絕、雙軸判斷與非框架方塊混充拒絕）。
- **驗收條件**：
  - `PortalFrameValidatorTest` 全數綠燈。

## Task 4：`PortalDisplayManager`（每格壓薄 `BlockDisplay` 16 色門膜）

- **目標**：在 `2/2` 就緒時以每格 1 個壓薄 `0.25` 格的自發光染色玻璃 `BlockDisplay` 渲染門膜，兼顧大尺寸 `15×15` 效能與基岩版畫質。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.portal.PortalDisplayManager`：
    - 門洞實際方塊嚴格維持 `AIR`，依門洞內徑每格生成 `BlockDisplay`（`Brightness(15, 15)`、`persistent = false`、標記 `sfu_portal_display` PDC），大於一定格數時分批於 2–3 ticks 內建完避免尖峰。
    - 區塊載入時重建就緒門膜、卸載或 `/sfbridge reload portal` 時徹底清理無殘留。
    - 支援建立者修改 16 色時雙端同步即時換色；邊框粒子維持固定總量上限（不隨 `15×15` 面積暴增）並對 Floodgate 玩家套用 `bedrock-particle-scale` 降密。
- **驗收條件**：
  - 編譯通過；重複重載與拆裝核心後確認世界內無殘留幽靈 `BlockDisplay`。

## Task 5：`PortalTeleportService`（秒傳、寵物／拴繩連帶與世界防線）

- **目標**：實作零延遲秒傳（5A）、寵物與拴繩和平生物連帶（1B）及三維度隔離（3A）。
- **修改／新增範圍**：
  - 新增 `com.kubryan.sfutilitybridge.portal.PortalTeleportService`：
    - 每 `check-interval-ticks`（預設 4 ticks）檢查位於白名單世界玩家是否踏入 `2/2` 門洞 AABB 包圍盒（`1/2` 狀態僅於 ActionBar 提示尚未配對）。
    - 透過 `World#getChunkAtAsync` 非同步預載目標區塊，檢查目標門前 2 格落地安全性（無熔岩／窒息／懸空），安全才秒傳並面朝門外，落地寫入 `4` 秒冷卻＋「須先離開目標門洞」防鬼打牆鎖。
    - 連帶傳送半徑 `5` 格內「非坐下狀態的已馴服寵物」與「玩家拴繩牽著的和平生物」，嚴格過濾敵對怪／Boss／`elite/` 怪，傳送後下一 tick 自動重掛拴繩。
    - 串接世界白名單（預設僅 `world`、`world_nether`、`world_the_end`）與 `DungeonTeleportGuard`，全面禁止於 `sfb_dungeon` 與 `Galactifun` 星球放置或連入傳送門。
- **驗收條件**：
  - `./gradlew test` 通過；防鬼打牆冷卻與實體過濾邏輯具備單元測試覆蓋。

## Task 6：Java GUI、基岩版表單與 P0 實機驗收

- **目標**：完成雙平台核心管理介面與領地權限整合，並執行完整 P0 實機驗收。
- **修改／新增範圍**：
  - 新增 `PortalGui`（Java 箱子 GUI：狀態欄、可見頻率列表、新增／改色／管理 `TRUSTED` 好友／解除綁定、Shift+右鍵刪除附二次確認，過濾 `Q`／數字鍵／`F` 誤觸）。
  - 新增 `PortalBedrockForm`（透過 `BedrockFormManager` 提供 `SimpleForm` 主選單＋`CustomForm` 建頻／選色／加好友；無 Floodgate 時優雅降級）。
  - 串接 `land/` 領地權限檢查（放／拆／開核心選單需有領地權限），並確認 `plugin.yml` 權限與 `/sfbridge reload portal` 說明同步更新。
- **P0 實機驗收清單（程式碼已完成；以下僅第 1 項為自動化驗證，其餘留待實機測試勾選）**：
  - [x] `.\gradlew.bat build --no-daemon` 全綠（`BUILD SUCCESSFUL in 20s`；`PortalFrameValidatorTest` 5/5、`PortalRepositoryTest` 2/2、`PortalTeleportServiceTest` 4/4、`SfuResearchRegistryTest` 1/1 通過）且預設 `enabled: false`。
  - [ ] `enabled: true` 後 Slimefun 指南書可正常合成框架（6 塊）與內建電池核心，免接電線即可使用。
  - [ ] 實測 2×3 與 15×15 兩種極端尺寸配對 `2/2`，確認每格壓薄 `BlockDisplay` 正常發光、16 色雙端即時同步且無顯著掉幀。
  - [ ] 實測 `PRIVATE`／`TRUSTED`／`PUBLIC` 三層權限隔離，第 3 座門接入 `2/2` 頻率時正確拒絕。
  - [ ] 實測主世界 ↔ 地獄零延遲秒傳、4 秒防鬼打牆、目標門前被堵死時拒絕傳送，以及非坐下寵物與拴繩村民跨門不斷繩、不誤傳敵對怪。
  - [ ] 實測 `sfb_dungeon` 與 `Galactifun` 星球禁止放置核心；拆掉任一框架後兩端門膜立即熄滅且無殘留實體。
  - [ ] Java 版與基岩版（Geyser）皆能順利建頻、換色、管好友並雙向進出。
