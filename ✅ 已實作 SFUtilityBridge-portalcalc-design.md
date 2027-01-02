# SFUtilityBridge 地獄門座標換算工具設計規格書（`/portalcalc`）（✅ 已實作）

> **文件狀態**：✅ 已實作並通過建置與單元測試驗證（2027-01-02｜`.\gradlew.bat build --no-daemon` 全專案 475 項 JUnit 5 測試通過，含 `PortalCalcLogicTest` 5 項純邏輯測試）  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 `AGENTS.md`，零新增主依賴、零新增資料表（直接複用 `WaypointManager#createWaypointManual(...)`）、無 Vault 金錢經濟、100% 雙端友好、純邏輯 JUnit 5 離線可測。

---

## 1. 功能定位與定案決策

| 項目 | 定案內容 |
| :--- | :--- |
| 指令 | `/portalcalc`（別名 `/pc`、`/ncalc`） |
| 權限 | `sfutilitybridge.portalcalc`（預設 `true`） |
| 支援維度 | `NORMAL`（主世界）↔ `NETHER`（地獄），自動依玩家所在世界辨識 8:1 換算方向；終界（`THE_END`）或 `Galactifun` 外星球等非 8:1 世界回傳友善提示。 |
| 套件歸屬 | `nether/`（或 `command/`）新增 `PortalCalcLogic.java` 與 `PortalCalcCommand.java`，不另開新模組。 |
| 資料持久化 | **零新資料表**，直接呼叫既有 `waypoint/WaypointManager#createWaypointManual(...)` 建立永久路徑點。 |

---

## 2. 指令語法與換算規則

### 2.1 支援語法
- `/portalcalc`：以玩家當前站立座標換算對應維度座標。
- `/portalcalc <x> <z>`：以指定 `X`、`Z` 搭配玩家當前 `Y` 換算（方便幫隊友查點）。
- `/portalcalc <x> <y> <z>`：以指定完整座標換算。
- `/portalcalc wp [x] [y] [z] [名稱]`：直接換算並呼叫 `WaypointManager#createWaypointManual(...)` 建立對應維度之永久路徑點（未填名稱時預設 `地獄門 (X,Z)` 或 `主世界門 (X,Z)`）。
- （選配）無參數時，基岩版玩家可觸發精簡 `SimpleForm`（直接展示換算結果＋「建立路徑點」單擊按鈕）。

### 2.2 純邏輯換算規則（`PortalCalcLogic`）
抽離為**零 Bukkit / Paper `Registry` 依賴**的純 Java 類別，供 JUnit 5 完整離線測試：
- **主世界 → 地獄（`NORMAL` → `NETHER`）**：
  - `targetX = Math.floorDiv(x, 8)`、`targetZ = Math.floorDiv(z, 8)`（使用 `floorDiv` 確保負數象限與遊戲內傳送門配對一致）。
  - `targetY = clamp(y, 5, 120)`（保留原高度並鉗制於安全上限 `120`，避免算出位於地獄上層基岩以上的座標；同時註記下限保護）。
- **地獄 → 主世界（`NETHER` → `NORMAL`）**：
  - `targetX = x * 8`、`targetZ = z * 8`。
  - `targetY = clamp(y, -60, 315)`（保留原高度並鉗制於主世界安全建築區間）。
- **目標世界解析**：
  - 以伺服器實際載入之對應維度世界名稱解析（例如預設主世界 ↔ `world_nether`；若目標世界不存在則僅顯示純文字座標並隱藏建點按鈕，不拋例外）。
- **輸入邊界驗證**：
  - 拒絕非整數或超出世界邊界（`|x|, |z| > 29_999_984`）之異常座標，回傳明確繁體中文提示。

---

## 3. 雙端輸出與 `waypoint/` 無縫連動

- **Java 版**：
  - 聊天訊息顯示來源座標、目標維度與精準換算座標（含「保留 Y 並已鉗制至 120」提示若觸發鉗制）。
  - 尾端附帶 Adventure 可點擊按鈕 **`[建立路徑點]`**（執行 `/portalcalc wp <srcX> <srcY> <srcZ>`），避開 Geyser 不相容的複雜巢狀 Component。
- **基岩版（Floodgate / Cumulus）**：
  - 於 `BedrockFormManager` 補上薄委派方法開啟精簡 `SimpleForm`（或直接使用 `/portalcalc wp` 單指令），展示換算座標與單擊 **`建立對應維度路徑點`** 按鈕。
- **錯誤與上限處理**：
  - 若 `WaypointManager` 停用或玩家已達路徑點上限，直接透傳 `CreateResult.errorMessage()` 友善提示，絕不吞掉失敗原因。

---

## 4. 註冊點與 JUnit 5 離線測試計畫

### 4.1 註冊點
- `src/main/resources/plugin.yml`：註冊指令 `portalcalc`（別名 `pc`、`ncalc`）與權限 `sfutilitybridge.portalcalc`。
- `PluginLifecycleCoordinator`：綁定 `PortalCalcCommand` 與 Tab 補全（支援提示 `<x> <z>`、`wp` 與玩家當前整數座標）。

### 4.2 離線測試（`PortalCalcLogicTest`）
1. 主世界 → 地獄正／負座標換算（驗證 `floorDiv`，如 `-1` → `-1`、`-8` → `-1`、`-9` → `-2`）。
2. 地獄 → 主世界 8 倍還原換算。
3. Y 軸鉗制邊界測試（主世界 `Y=200` → 地獄 `Y=120`；地獄 `Y=-10` → `Y=5`；主世界範圍 `-60..315`）。
4. 非 `NORMAL`/`NETHER` 維度（如 `THE_END`、`CUSTOM` 外星球）正確回傳不支援結果。
5. 參數解析（無參、`x z`、`x y z`、非法文字、超邊界座標）。

---

## 5. 實作完工核對清單（2027-01-02）

- [x] `nether/PortalCalcLogic.java`（8:1 `floorDiv`／×8 換算、Y 軸安全鉗制、世界邊界與非支援維度驗證、全參數解析與對應世界匹配）
- [x] `nether/PortalCalcCommand.java`（`/portalcalc`／`/pc`／`/ncalc` 指令與 Tab 補全、Java 可點擊 `[建立路徑點]` 按鈕、直接複用 `WaypointManager#createWaypointManual` 並透傳失敗原因）
- [x] `bedrock/BedrockWaypointForms.java` + `BedrockFormManager.java` 新增基岩版無參數精簡 `SimpleForm` 與單擊建點按鈕
- [x] `plugin.yml` 與 `PluginLifecycleCoordinator.java` 註冊指令與權限 `sfutilitybridge.portalcalc`
- [x] 離線 JUnit 5 測試 `PortalCalcLogicTest` 與 `.\gradlew.bat build --no-daemon`（475 項測試全數通過）
