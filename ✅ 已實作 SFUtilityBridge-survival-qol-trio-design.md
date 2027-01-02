# SFUtilityBridge 生存 QoL 三件組設計規格書（Pass-Through Labels / Slot Lock Guard / Ladder QoL）（✅ 已實作）

> **文件狀態**：✅ 已實作並通過建置與單元測試驗證（2027-01-02｜`.\gradlew.bat build --no-daemon` 全專案 462 項 JUnit 5 測試通過，含 `PassThroughLabelLogicTest`、`SlotLockLogicTest`、`LadderQolLogicTest` 共 14 項純邏輯測試）  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 `AGENTS.md`，零新增主依賴、零新增資料表（沿用 `PlayerPreferencesManager` 持久化）、無 Vault 金錢經濟、100% 雙端友好、防複製／防吃物、純邏輯 JUnit 5 離線可測。

---

## 1. 總覽與預設拍板清單

本規格書涵蓋三項輕量高頻日常生存 QoL，皆可透過 `ModuleRegistry` 獨立熱重載，並提供 `PlayerPreferencesManager` 個人開關：

| 模組 | 套件位置 | 設定檔區段 | 個人偏好開關 |
| :--- | :--- | :--- | :--- |
| 1. 穿透告示牌／展示框直開箱子 | `chest/`（擴充）或 `passthrough/` | `gameplay/decor-and-building.yml` → `pass-through-labels` | `PASS_THROUGH_LABELS`（預設 `true`） |
| 2. 快捷欄槽位防誤丟鎖 | `slotlock/` | `gameplay/survival.yml` → `slot-lock` | `SLOT_LOCK_MASK`（10-bit 整數，預設 `0`） |
| 3. 梯子極速滑降＋向下延伸 | `ladder/` | `gameplay/survival.yml` → `ladder-qol` | `LADDER_FAST_CLIMB`（預設 `true`） |

---

## 2. 功能一：穿透告示牌／展示框直開箱子（Pass-Through Labels）

### 2.1 互動行為與衝突排除
- **觸發條件**：玩家在**未蹲下（`!isSneaking()`）**狀態下，右鍵點擊貼附於容器表面的**牆面告示牌（`WallSign`）**或**展示框／發光展示框（`ItemFrame` / `GlowItemFrame`）**時，取消告示牌編輯或展示框旋轉，直接開啟後方附著的容器。
- **保留原版編輯**：**蹲下＋右鍵**一律放行原版行為（編輯告示牌文字、上蠟、旋轉或取放展示框物品）。
- **嚴格排除清單（絕不攔截）**：
  1. 該告示牌為 `signwaypoint/` 快捷路牌（已寫入路牌 TileState PDC）。
  2. 玩家主手持有 `decor/DecorToolManager` 裝飾調整工具。
  3. 玩家處於 `soul/` 靈魂出竅（`isProjecting(player)`）或旁觀者模式。
  4. 玩家在個人設定關閉了 `PASS_THROUGH_LABELS`。
  5. 展示框目前為空且玩家手持物品（允許玩家先將標記物品放進空展示框，避免無法佈置標籤）。

### 2.2 支援容器白名單與 `BlockedChestOpenManager` 銜接
- **僅限原版容器**（排除所有 Slimefun 方塊 `BlockStorage.hasBlockInfo(block)`，避免與 Slimefun 機器自訂右鍵互動衝突）：
  - 普通箱、陷阱箱、全 8 種銅箱（含大箱）、木桶、終界箱、17 色界伏盒、熔爐、高爐、煙燻爐、漏斗、發射器、投擲器、原版合成器（`CRAFTER`）。
- **與被擋箱子無縫串接**：
  - 取得後方目標方塊後，先執行伺服器端領地 `CONTAINER` 權限檢查（大箱須同時驗證雙半）與原版 `Lockable` 鎖定驗證。
  - 若目標為箱子／界伏盒／終界箱且上方受完整方塊或坐貓阻擋，直接委託既有的 `chest/BlockedChestOpenManager` 執行安全開啟（包含終界箱引用計數 `Lidded` 開關蓋動畫與音效）。

### 2.3 設定範例（`gameplay/decor-and-building.yml`）
```yaml
pass-through-labels:
  enabled: true
  support-wall-signs: true
  support-item-frames: true
  allow-insert-into-empty-frame: true
```

---

## 3. 功能二：快捷欄槽位防誤丟鎖（Slot Lock Guard）

### 3.1 鎖定範圍與持久化（零新資料表）
- **範圍**：固定涵蓋 **快捷欄 1～9 格（Bukkit 槽位 `0..8`）＋副手（`OFFHAND`）**，共 10 格。
- **儲存方式**：於 `PreferenceKey` 新增整數型設定 `SLOT_LOCK_MASK`（10-bit bitmask，bit `0..8` 對應快捷欄 `0..8`、bit `9` 對應副手），由既有 `PlayerPreferencesManager`／`PreferencesRepository` 持久化，免新增資料庫表結構。

### 3.2 完整防呆保護規則（伺服器端嚴格驗證）
當玩家任一鎖定槽位（bit = 1）內有物品時，攔截以下誤操作並給予節流 ActionBar 提示（冷卻 1 秒防洗頻）：
1. **防誤丟**：
   - 攔截 `PlayerDropItemEvent`（按 `Q`／`Ctrl+Q` 丟棄）。
   - 攔截 `InventoryClickEvent` 中的 `DROP`、`CONTROL_DROP` 與游標拖至視窗外點擊丟棄。
2. **防誤塞進外部容器（完整防呆預設）**：
   - 當開啟非純個人背包之外部容器（箱子、木桶、漏斗、熔爐、交易視窗、Slimefun 機器等）時，攔截對鎖定格的 **`Shift+左鍵`（`MOVE_TO_OTHER_INVENTORY`）**、**數字鍵 `1–9` 熱鍵交換（`HOTBAR_SWAP`）**、**`F` 副手交換（`SWAP_OFFHAND`）**、**點擊拿起／放置移出**與對應 `InventoryDragEvent`。
   - 玩家在無外部容器時，正常手持使用工具、右鍵互動、進食、切換快捷欄與自動拾取物品至空鎖定格均完全不受影響。
3. **與 `AutoSortManager` 整合**：
   - 在 `sort/AutoSortManager` 執行背包整理時，讀取該玩家的 `SLOT_LOCK_MASK`，跳過所有已鎖定槽位不參與合併或換位（亦同步檢查 `restock/` 避免誤覆蓋鎖定格）。

### 3.3 指令與雙端介面（單擊切換，無右鍵手勢依賴）
- **指令**：`/lockslot`（別名 `/sl`，權限 `sfutilitybridge.lockslot` 預設 `true`），同步註冊於 `plugin.yml`、`PluginLifecycleCoordinator` 與 `PlayerPreferencesMenu`（個人設定總控面板入口）。
- **Java 介面（`SlotLockMenu`）**：
  - 27 格精簡箱子 GUI：上排（slot `0..8`）鏡像展示快捷欄 1～9 物品（空槽顯示淺灰玻璃片），中排（slot `9..17`）顯示對應的 `🔒 已鎖定（紅）／🔓 未鎖定（綠）` 狀態按鈕；下排放置「副手鎖定切換」、「全部解鎖」與「返回個人設定」。
  - **點擊上排或中排任一格皆直接單擊切換鎖定狀態**，過濾 `Q`／數字鍵／`F` 防複製或誤操作。
- **基岩介面（`BedrockSlotLockForms`）**：
  - 透過 `BedrockFormManager` 開啟 Cumulus `SimpleForm`，列出 10 個按鈕（`[1] 鑽石鎬 — 🔒 已鎖定` … `[副手] 盾牌 — 🔓 未鎖定`）＋「全部解鎖」，單擊即切換並重開刷新。

### 3.4 設定範例（`gameplay/survival.yml`）
```yaml
slot-lock:
  enabled: true
  block-container-transfer: true
  protect-from-auto-sort: true
  actionbar-cooldown-ms: 1000
```

---

## 4. 功能三：梯子極速滑降＋向下延伸放置（Ladder QoL）

### 4.1 滑降與加速攀爬物理（Java＋基岩安全防回彈）
為完整保留原版「按住蹲下抓緊梯子停住」的肌肉記憶，**嚴格不以蹲下作為滑降觸發鍵**：
- **觸發條件**（`PlayerMoveEvent` 或輕量 2-tick 狀態檢查，僅針對正在梯子方塊內且非飛行／非旁觀／非靈魂出竅／已開啟 `LADDER_FAST_CLIMB` 之玩家）：
  1. **向下極速滑降**：未按住蹲下（`!isSneaking()`）、視角低頭 **`pitch >= 55.0°`**、且未主動往上爬（`deltaY <= 0.02`）時，將垂直速度平滑設定為 `slide-speed`（預設 `-0.35` 格/tick），同時清除 `fallDistance` 確保滑到底部零摔傷著陸。
  2. **向上溫和加速**：未按住蹲下、視角抬頭 **`pitch <= -45.0°`**、且正在向上攀爬（`deltaY > 0.05`）時，將垂直速度溫和提升至 `climb-speed`（預設 `+0.22` 格/tick，保留安全餘量避免 Geyser 基岩端或伺服器反浮空回彈）。
- **防異常狀態**：離開梯子方塊或切換世界、穿戴鞘翅滑翔中時立即停止介入。

### 4.2 向下延伸放置（不連拆整串，防誤毀礦井梯）
- **觸發條件**：玩家在**未蹲下**狀態下，主手（或副手）持 `Material.LADDER` 右鍵點擊一面既有 `LADDER` 方塊。
- **延伸演算法（純邏輯抽離至 `LadderPathLogic`）**：
  1. 讀取被點擊梯子的 `BlockFace` 朝向，沿 `(x, y - 1, z)` 向下逐格檢查，最多 `max-extend-depth`（預設 `32` 格）。
  2. 遇到同朝向 `LADDER` 則繼續往下找；遇到第一個 `AIR`（或可替換空氣）格時，檢查該格**背後附著方塊**是否為可支撐實心方塊，且玩家在該座標具備 `land/` `BUILD` 權限。
  3. 通過驗證後扣除 1 個梯子（創造模式不扣）、以相同朝向放置梯子並播放原版放置音效；若中途遇到實心方塊阻擋、背後懸空或達最大深度，則安全中止並以 ActionBar 簡短提示。
- **拆除維持原版單格拆**：不實作敲頂端整串連拆，避免玩家在深層礦井誤拆整條逃生梯。

### 4.3 設定範例（`gameplay/survival.yml`）
```yaml
ladder-qol:
  enabled: true
  fast-slide-enabled: true
  fast-climb-enabled: true
  slide-min-pitch: 55.0
  slide-speed: -0.35
  climb-max-pitch: -45.0
  climb-speed: 0.22
  extend-down-enabled: true
  max-extend-depth: 32
```

---

## 5. 建議實作結構與 JUnit 5 純邏輯測試計畫

### 5.1 類別配置與註冊點
- **穿透開箱**：`PassThroughLabelManager.java`、`PassThroughLabelLogic.java`（置於 `chest/`，直接複用 `BlockedChestOpenManager`）。
- **槽位鎖定**：`slotlock/SlotLockManager.java`、`slotlock/SlotLockLogic.java`、`slotlock/SlotLockMenu.java`、`bedrock/BedrockSlotLockForms.java`。
- **梯子 QoL**：`ladder/LadderQolManager.java`、`ladder/LadderQolLogic.java`。
- **共用註冊**：
  - `ConfigManager.MODULE_SECTIONS` 補入 `pass-through-labels`、`slot-lock`、`ladder-qol`。
  - `PluginLifecycleCoordinator` 與 `ModuleRegistry` 註冊熱重載、`plugin.yml` 補入 `/lockslot` 指令與權限。
  - `PreferenceKey` 補入 `PASS_THROUGH_LABELS`、`SLOT_LOCK_MASK`、`LADDER_FAST_CLIMB`，同步更新 `PlayerPreferencesMenu` 與基岩偏好表單。

### 5.2 離線 JUnit 5 單元測試（嚴禁呼叫 Paper `Registry` API）
1. **`PassThroughLabelLogicTest`**：
   - 驗證原版容器白名單判定與 Slimefun 方塊排除。
   - 驗證牆面告示牌／展示框朝向反推附著方塊座標（東／西／南／北／上／下）。
   - 驗證蹲下、裝飾工具、快捷路牌、靈魂出竅與空展示框手持物品之排除優先序。
2. **`SlotLockLogicTest`**：
   - 驗證 10-bit `SLOT_LOCK_MASK` 單格開關、全部解鎖與越界槽位安全處理。
   - 驗證外部容器點擊矩陣（`DROP`、`MOVE_TO_OTHER_INVENTORY`、`HOTBAR_SWAP`、`SWAP_OFFHAND`）與 `AutoSortManager` 鎖定格跳過邏輯。
3. **`LadderQolLogicTest`**：
   - 驗證滑降／攀爬 pitch 門檻、蹲下時絕不介入、速度上限安全裁剪。
   - 驗證向下延伸搜尋在「連續梯子 → 合法空氣格」、「水源格含水梯子」、「無背後支撐方塊」、「無領地權限」、「實心阻擋」、「達 32 格上限」情境下的準確回傳。

---

## 6. 實作完工核對清單（2027-01-02）

- [x] `PreferencesRepository` / `PlayerPreferencesManager` 擴充整數鍵值編解碼（同 `prefs_data` 欄位儲存 `slot_lock_mask`，零新資料表）與新增 `PreferenceKey.PASS_THROUGH_LABELS`、`PreferenceKey.LADDER_FAST_CLIMB`
- [x] `BlockedChestOpenManager` 公開 `openVanillaContainer` 與 `hasVanillaContainerAccess`，完整支援雙箱／銅箱／終界箱（引用計數動畫＋音效）／界伏盒／木桶／熔爐系／漏斗／發射器／投擲器／合成器
- [x] `chest/PassThroughLabelLogic.java` + `PassThroughLabelManager.java` 與 `LandInteractProtectionListener` 領地 `CONTAINER` 穿透放行
- [x] `slotlock/SlotLockLogic.java` + `SlotLockManager.java` + `SlotLockMenu.java` + `SlotLockCommand.java` + `bedrock/BedrockSlotLockForms.java`（自身背包僅防丟棄、開外部容器嚴格鎖死，雙端個人設定入口）
- [x] `ladder/LadderQolLogic.java` + `LadderQolManager.java`（快速滑落清摔傷、輕量加速上爬與最深 32 格向下含水延伸鋪設）
- [x] `SFUtilityBridge`、`PluginLifecycleCoordinator`、`ConfigManager`、`gameplay/decor-and-building.yml`、`gameplay/survival.yml`、`plugin.yml` 全面掛載與熱重載註冊
- [x] 離線 JUnit 5 測試 `PassThroughLabelLogicTest`、`SlotLockLogicTest`、`LadderQolLogicTest` 與 `.\gradlew.bat build --no-daemon`（462 項測試全數通過）
