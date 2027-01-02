# SFUtilityBridge 生存 QoL 雙件組設計規格書（Bulk Concrete / Enchanting Table Lapis Persistence）（✅ 已實作）

> **文件狀態**：✅ 已實作並通過建置與單元測試驗證（2027-01-02｜`.\gradlew.bat build --no-daemon` 全專案 470 項 JUnit 5 測試通過，含 `BulkConcreteLogicTest` 4 項與 `PersistentEnchantingLogicTest` 4 項純邏輯＋記憶體 SQLite 測試）  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 `AGENTS.md`，零新增主依賴、無 Vault 金錢經濟、100% 雙端友好、防複製／防吃物、純邏輯 JUnit 5 離線可測。
> **拍板修訂備註**：依使用者於 `/grill-me` 確認，功能一僅保留「丟入裝滿水煉藥鍋整組硬化」，取消右鍵煉藥鍋觸發；功能二同步整合 Jade HUD 顯示留存青金石數量與使用中狀態，第二人併發與無 `CONTAINER` 權限訪客均採與留存工作檯一致之阻擋提示。

---

## 1. 總覽與定案決策

| 模組 | 套件位置 | 設定檔區段 | 個人偏好開關 |
| :--- | :--- | :--- | :--- |
| 1. 混凝土粉末「裝滿水煉藥鍋整組硬化」 | `concrete/` | `gameplay/survival.yml` → `bulk-concrete` | `BULK_CONCRETE`（預設 `true`） |
| 2. 附魔台「青金石常駐留存」（方案 A） | `enchanting/` | `gameplay/survival.yml` → `enchanting-lapis` | 無（領地／方塊級共用，對齊 `workbench/`） |

---

## 2. 功能一：混凝土粉末「裝滿水煉藥鍋整組硬化」（`bulk-concrete`）

### 2.1 雙觸發互動（限裝滿水之煉藥鍋）
僅針對 `Material.WATER_CAULDRON` 且 `Levelled.getLevel() == Levelled.getMaximumLevel()`（即**裝滿水**）之煉藥鍋生效；水位未滿、空煉藥鍋、岩漿鍋或細雪鍋皆不觸發。

1. **手持右鍵點滿水煉藥鍋**：
   - 玩家主手（或副手）持 16 色原版 `*_CONCRETE_POWDER` 右鍵點擊滿水煉藥鍋（**Java 與基岩手機皆可單擊觸發**，不綁定蹲下手勢）。
   - 將該堆疊**整組**（`1..amount`）原地轉化為對應色 `*_CONCRETE`；不消耗煉藥鍋水位（可於 YAML 切換 `consume-water-level`）。
   - 若領地權限限制互動，尊重 `land/` `USE` / `CONTAINER` 檢查；處於 `soul/` 靈魂出竅狀態時忽略。
2. **將混凝土粉末丟入滿水煉藥鍋內**：
   - 玩家將 `*_CONCRETE_POWDER` 掉落物丟入（或漏斗／投擲器落入）滿水煉藥鍋方塊範圍內，經輕量延遲（預設 `10 ticks`）檢查該 `Item` 實體所在方塊仍為滿水煉藥鍋後，將整組轉化為對應色 `*_CONCRETE`（保留原本數量與位置，絕不吞物或重複生成）。
   - 使用低頻率統一排程批次掃描近期標記的掉落物（絕不每 tick 全世界掃描實體），物品被撿走、合併或離開煉藥鍋時自動從追蹤集移除。

### 2.2 防誤轉與安全護欄
- **嚴格排除 Slimefun 物品**：凡 `SlimefunItem.getByItem(stack) != null` 之物品一律放行原版行為。
- **反饋表現**：轉化成功時播放柔和潑水音效（`Sound.ENTITY_GENERIC_SPLASH`）與少量水花粒子（`Particle.SPLASH`），避免高頻大批轉化洗頻。
- **純邏輯映射（`BulkConcreteLogic`）**：抽離 `String materialName` → 對應混凝土名稱映射與滿水判定 helper（零 Bukkit `Registry` 呼叫，供 JUnit 5 離線測試）。

### 2.3 設定範例（`gameplay/survival.yml`）
```yaml
bulk-concrete:
  enabled: true
  allow-right-click-cauldron: true
  allow-drop-in-cauldron: true
  drop-convert-delay-ticks: 10
  consume-water-level: false
```

---

## 3. 功能二：附魔台「青金石常駐留存」（方案 A，`enchanting-lapis`）

### 3.1 設計對齊（直接沿用 `workbench/` 架構）
完全比照現有 `PersistentWorkbenchManager` 與 `PersistentWorkbenchRepository` 的安全設計模式，將每座附魔台的青金石槽位（`EnchantingInventory` slot `1`）獨立持久化於方塊座標：

- **開啟附魔台**：若該座標有已留存的青金石，自動填入槽位 `1`（僅限 `Material.LAPIS_LAZULI` 且非 Slimefun 物品）；領地內有 `CONTAINER` 權限之隊友打開可共用同一份青金石。
- **附魔／關閉介面**：
  - 玩家正常附魔耗用青金石或手動增減後，關閉介面時將槽位 `1` 剩餘之青金石寫回記憶體快取並排入持久化。
  - **目標武器／書本（槽位 `0`）不留存**，關閉時依原版行為安全退回玩家背包（避免誤留神裝或被隊友拿走）。
- **防雙人競態與複製保護**：
  - 同一座附魔台同時僅允許 **1 名玩家**存取留存青金石（第二人開啟時正常開原版空介面或提示使用中，絕不複製出雙份青金石）。
  - 排除 `soul/` 靈魂出竅與旁觀者模式開啟。
  - 附魔台被破壞、爆炸炸毀時，自動將留存青金石於方塊座標自然掉落並清除紀錄。
  - `/sfbridge reload enchanting` 與 `onDisable()` 時，強制先關閉並同步存檔所有開啟中的附魔台會話，再釋放快取，防關服掉物或複製。

### 3.2 持久化層（`PersistentEnchantingRepository`）
- 繼承 `AbstractRepository`，使用獨立模組 ID `persistent_enchanting` 與版本化 `DatabaseMigration`（v1）：
  - 資料表：`<prefix>persistent_enchanting_tables`
  - 欄位：`world`（TEXT）、`x`、`y`、`z`（INT）、`lapis_amount`（INT，範圍 `1..64`）、`updated_at`（BIGINT），主鍵 `(world, x, y, z)`。
- 資料庫停用或異常時自動降級原子寫入 `persistent-enchanting-data.yml`（比照 `PersistentWorkbenchRepository`）。

### 3.3 設定範例（`gameplay/survival.yml`）
```yaml
enchanting-lapis:
  enabled: true
  max-stored-lapis: 64
  check-land-container-permission: true
  drop-on-break: true
```

---

## 4. 建議套件結構與 JUnit 5 純邏輯測試

### 4.1 類別配置與註冊點
- **混凝土整組硬化**：`concrete/BulkConcreteLogic.java`、`concrete/BulkConcreteManager.java`（掛入 `ModuleRegistry`）。
- **附魔台青金石留存**：`enchanting/PersistentEnchantingLogic.java`、`enchanting/PersistentEnchantingManager.java`、`enchanting/PersistentEnchantingRepository.java`（掛入 `ModuleRegistry`）。
- **共用註冊**：
  - `ConfigManager.MODULE_SECTIONS` 補入 `bulk-concrete`、`enchanting-lapis`。
  - `PreferenceKey` 補入 `BULK_CONCRETE`（同步更新 `PlayerPreferencesMenu` 與基岩偏好表單）。

### 4.2 離線 JUnit 5 單元測試（嚴禁呼叫 Paper `Registry` API）
1. **`BulkConcreteLogicTest`**：
   - 驗證全部 16 色 `*_CONCRETE_POWDER` 精準對應至 `*_CONCRETE`，非混凝土粉末或 Slimefun ID 回傳 null。
   - 驗證滿水判定（`level == maxLevel` 為 true，未滿／空鍋／岩漿鍋為 false）。
2. **`PersistentEnchantingLogicTest`**：
   - 驗證單一附魔台併發鎖定（同座標第二位玩家不可取得留存青金石，關閉後自動釋放）。
   - 驗證 `lapis_amount` 邊界裁剪（`0` 時清除紀錄、`> 64` 截斷、非青金石不留存）。
   - 記憶體 SQLite 遷移 v1、CRUD 與原子刪除驗證。

---

## 5. 實作完工核對清單（2027-01-02）

- [x] `concrete/BulkConcreteLogic.java` + `concrete/BulkConcreteManager.java`（僅保留丟入滿水煉藥鍋整組硬化，不攔截右鍵；支援玩家丟棄與漏斗／投擲器投入、10 ticks 輕量批次追蹤、排除 Slimefun 與自訂 Meta 物品、`PreferenceKey.BULK_CONCRETE` 開關）
- [x] `enchanting/PersistentEnchantingLogic.java` + `enchanting/PersistentEnchantingRepository.java` + `enchanting/PersistentEnchantingManager.java`（`persistent_enchanting` v1 遷移表與原子 YAML 降級、Checkout 零複製鎖、單人獨占提示、無 `CONTAINER` 權限阻擋、破壞／爆炸掉落、關服／重載先結算落盤）
- [x] `hud/JadeHudManager.java` 整合附魔台青金石留存量與使用中狀態顯示
- [x] `SFUtilityBridge`、`PluginLifecycleCoordinator`、`ConfigManager`、`PreferenceKey`、`gameplay/survival.yml` 全面掛載與熱重載註冊
- [x] 離線 JUnit 5 測試 `BulkConcreteLogicTest` 與 `PersistentEnchantingLogicTest`（含記憶體 SQLite 遷移與 CRUD），`.\gradlew.bat build --no-daemon` 全專案 470 項測試通過
