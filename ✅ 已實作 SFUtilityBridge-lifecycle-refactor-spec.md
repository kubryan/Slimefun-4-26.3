# SFUtilityBridge `SFUtilityBridge.java` 主類別瘦身重構規格清單（✅ 已實作）

> 實作完成日期：2026-12-18（`SFUtilityBridge.java` 880 行 → 253 行薄門面 ＋ `PluginLifecycleCoordinator.java` 680 行，監聽器／指令／熱重載／關閉順序 100% 一致，`BUILD SUCCESSFUL`）

> 目標檔案：`src/main/java/com/kubryan/sfutilitybridge/SFUtilityBridge.java`（現況 880 行、74 個方法）
> 重構目標：將龐大的 `onEnable`（157L）、`onDisable`（121L）、`reloadPlugin`（159L）、`registerListeners`、`registerCommands` 與 `registerManagedModules` 抽離至生命週期協調器，讓主類別成為清爽的模組索引與入口，方便後續接上 `affix/`、`elite/`、`accessory/`、`dungeon/` 等新系統時不再漏註冊或漏關閉。
> 必遵規範：全程遵守 `SFUtilityBridge-Gemini-agy-rules.md`（嚴格維持原有啟動／關閉順序與 `MenuSessionManager` 規範）。

## 1. 重構硬性原則

1. **啟動與關閉順序不得顛倒**：
   - `ConfigManager` → `DatabaseManager` → `ServiceManager` → 各業務 Manager → 監聽器／指令註冊 → `ModuleRegistry` 的先後依賴必須 100% 維持原順序。
   - `onDisable()` 必須沿用既有的 `runShutdownSafely(String, Runnable)` 逐模組防爆保護，確保單一模組關閉異常不影響資料庫安全落盤。
2. **所有 60+ 個 `getXxxManager()` Getter 簽名完全保留於 `SFUtilityBridge`**：
   - 外部 200+ 個檔案透過 `plugin.getXxxManager()` 存取的方式零改動。
3. **保留既有 `BridgeModule` 設計定位**：
   - `BridgeModule` 繼續維持熱重載註冊職責；所有監聽器維持顯式手動註冊，不做反射自動掃描。

## 2. 目標檔案結構（`com.kubryan.sfutilitybridge`）

| 檔案 | 可見度 | 預估行數 | 職責摘要 |
| :--- | :--- | :--- | :--- |
| `SFUtilityBridge.java` | `public` | ~280 | 插件主類別、靜態 `getInstance()`、各 Manager 欄位與 Getter、`getCoreConfig()`，以及精簡版 `onEnable`／`onDisable`／`reloadPlugin`／`reloadSingleModule` |
| `PluginLifecycleCoordinator.java` | package-private | ~380 | 負責 `initializeModules()`、`registerAllListeners()`、`registerAllCommands()`、`registerManagedModules()`、`reloadAllModules()`、`shutdownAllModules()` 與 `scheduleSlimefunProtectionRegistration()` |
| `PluginConfigBootstrap.java`（選配，若併入 Coordinator 亦可） | package-private | ~60 | `mergeDefaultConfig()` 預設設定合併邏輯 |

## 3. 逐段搬移對照表

### 3.1 `SFUtilityBridge.java`（保留）
- 保留全部 Manager 欄位（改為 package-private 或透過 package-private setter 讓 `PluginLifecycleCoordinator` 注入）。
- 保留全部 `public getXxxManager()` Getter（第 759–880 行）與 `getCoreConfig()`（第 642–645 行）。
- `onEnable()`、`onDisable()`、`reloadPlugin()`、`reloadSingleModule(String)` 改為呼叫 `lifecycleCoordinator` 對應方法（各縮減至 5–10 行）。

### 3.2 `PluginLifecycleCoordinator.java`（抽出）
- **啟動初始化（原 `onEnable` 170–326）**：拆為 4 個具語意的私有階段方法，讓 `agy` 一眼看懂掛接點：
  1. `initCoreInfrastructure()`（Config、Database、ServiceManager、Cooldown、ChatInput、GUI）
  2. `initGameplayManagers()`（依功能群組分區：傳送／生存／領地／Slimefun 機器／介面與社交）
  3. `registerListeners(PluginManager)`（原 672–690 ＋ 散落在 `onEnable` 的 `pm.registerEvents(...)`，含 `scheduleSlimefunProtectionRegistration` 原 448–474）
  4. `registerCommands()`（原 691–758）與 `registerManagedModules()`（原 814–849）
- **熱重載（原 `reloadPlugin` 483–641）**：依固定順序呼叫 `configManager.reload()` 與各模組 `reload()`，並保持 `reloadSingleModule` 行為一致。
- **安全關閉（原 `onDisable` 327–447 ＋ `runShutdownSafely` 475–482）**：以明確清單反序執行 `runShutdownSafely(name, runnable)`，最後才關閉 `DatabaseManager`。

## 4. 驗收清單（agy 完工必報）

1. `git diff --stat` 確認僅改動 `SFUtilityBridge.java` 與新增 `PluginLifecycleCoordinator.java`（及測試檔），其餘業務套件零變動。
2. 逐項比對重構前後的 `pm.registerEvents(...)`、指令註冊清單與 `runShutdownSafely(...)` 清單，**數量與順序 100% 一致，零遺漏**。
3. 執行 `./gradlew.bat build --no-daemon` 通過；實機驗證開服、`/sfbridge reload`、`/sfbridge reload <單一模組>` 與關服零報錯。
