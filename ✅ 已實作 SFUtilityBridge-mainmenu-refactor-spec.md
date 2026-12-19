# SFUtilityBridge `gui/MainMenu.java` 重構規格清單（給 agy）（✅ 已實作）

> 目標檔案：`src/main/java/com/kubryan/sfutilitybridge/gui/MainMenu.java`（現況 2,262 行、79 個方法）
> 重構目標：將主選單拆分為 **骨架與頁籤路由（`MainMenu`）＋ 分頁按鈕繪製器（`MainMenuCategoryRenderer`）＋ 點擊事件路由器（`MainMenuClickRouter`）**，讓後續新增詞綴、飾品欄與地牢入口時只需在對應檔案加一個按鈕與一個分支，**零外部呼叫端改動、零行為變更**。
> 必遵規範：全程遵守 `SFUtilityBridge-Gemini-agy-rules.md`。

## 1. 重構硬性原則

1. **100% 向下相容**：
   - `MainMenu` 的建構子、`Category` enum、`open()`、`formatPackStatus(...)` 等所有 `public` 成員與簽名完全保留。
   - 所有外部檔案（`BedrockFormManager`、`BackpackQuickMenu`、各子選單返回按鈕）一行都不改。
2. **封裝性優先**：
   - 拆出的輔助類別放於同套件 `com.kubryan.sfutilitybridge.gui` 並宣告為 **package-private**，避免擴大 `public` API。
3. **純結構重組**：
   - 所有槽位編號、按鈕名稱、Lore、權限判斷、音效、基岩版自動導向（`open()` 內判斷）與 `openSubMenu` 行為必須完全不變。

## 2. 目標檔案結構（`com.kubryan.sfutilitybridge.gui`）

| 檔案 | 可見度 | 預估行數 | 職責摘要 |
| :--- | :--- | :--- | :--- |
| `MainMenu.java` | `public` | ~220 | 保留 `Category` enum、建構子、`open()`、`setupItems()`、`handleClick()` 入口、`formatPackStatus()`、頁籤與分隔列、共用槽位註冊 API |
| `MainMenuCategoryRenderer.java` | package-private | ~1,180 | 5 個分類頁籤（Teleport / Survival / Slimefun / Exploration / Account）與底部捷徑列的所有 `register*Button(...)` 繪製方法 |
| `MainMenuClickRouter.java` | package-private | ~780 | `handleClick` 的動作分發（原 208 行 switch）與所有 25 支 `handle*Click` / `handle*Toggle` 處理方法 |

> 註：若 `MainMenuCategoryRenderer.java` 仍嫌偏長，可選擇依頁籤再細分為 `MainMenuCoreTabRenderer`（Teleport / Exploration / Account＋底部捷徑）與 `MainMenuFeatureTabRenderer`（Survival / Slimefun），每檔控制在 ~600 行以內。

## 3. 逐方法搬移對照表（涵蓋原檔全部 79 個方法）

### 3.1 `MainMenu.java`（保留骨架＋package-private 繪製輔助）
- 保留：`Category` enum、欄位與建構子、`open()`（113–120）、`setupItems()`（121–142）、`setupCategoryTabs()`（143–173）、`setupSeparatorRows()`（174–186）、`formatPackStatus(...)`（1413–1433）。
- 保留並開放為 package-private 供 Renderer／Router 呼叫：`reopenCurrentTab(Player)`（1642–1645）、`placeCustomIcon(...)`（2199–2225）、`createPlainPane(...)`（2226–2236）、`openSubMenu(Player, Runnable)`（2237–2249）、`countPlainVanillaDiamonds(Player)`（2250–2262），以及 `BaseMenu` 的按鈕註冊／動作查詢存取。
- `handleClick(InventoryClickEvent)`（1434–1641）：保留事件過濾（取消事件、檢查點擊位置與有效動作鍵），業務 switch 委派給 `clickRouter.dispatch(...)`。

### 3.2 `MainMenuCategoryRenderer.java`（原第 187–1412 行）
- 頁籤入口：`setupTeleportTab`（187–196）、`setupSurvivalTab`（197–210）、`setupSlimefunTab`（211–220）、`setupExplorationTab`（430–438）、`setupAccountTab`（439–445）、`setupBottomShortcuts`（446–510）。
- 全數 38 支 `register*Button` 方法（第 221–429 行與第 511–1412 行）：
  - 傳送與探索：`registerHomeButton`、`registerTeleportButton`、`registerWarpButton`、`registerBackButton`、`registerRtpButton`、`registerWaypointsButton`、`registerSoulProjectionButton`、`registerHomeTpAnimButton`、`registerPlayerInfoButton`。
  - 生存與領地：`registerLandButton`、`registerPreferencesHubButton`、`registerPhantomControlButton`、`registerAnvilPenaltyButton`、`registerConvenienceGuideButton`、`registerMcMmoButton`、`registerAutoBestToolButton`、`registerTreeChopButton`、`registerVeinMinerButton`、`registerAutoRestockButton`、`registerAutoSortButton`、`registerTrashFilterButton`、`registerDurabilityGuardButton`、`registerHeadEquipGuardButton`、`registerRightClickHarvestButton`。
  - Slimefun 與任務：`registerQuickBackpackButton`、`registerMaterialPlannerButton`、`registerTutorialButton`、`registerSlimefunGuideButton`、`registerResearchButton`、`registerQuestsButton`、`registerXpBankButton`、`registerMultiblockBatchButton`。
  - 介面與帳號：`registerSidebarInfoButton`、`registerHudToggleButton`、`registerResearchSyncButton`、`registerLinkedInventoryButton`、`registerDiscordLinkButton`、`registerAutoRestartStatusButton`、`registerResourcePackButton`。

### 3.3 `MainMenuClickRouter.java`（原第 1434–2198 行）
- 動作分發方法 `dispatch(Player player, String actionKey, InventoryClickEvent event)`（承接原 `handleClick` 內 208 行 switch）。
- 全數 25 支點擊處理方法（原第 1646–2198 行）：
  - `handleQuickSortNow`、`handleOpenSlimefunGuide`、`handleSidebarInfoOpen`
  - `handleTreeChopToggle`、`handleVeinMinerToggle`、`handlePhantomControlClick`、`handleAutoBestToolToggle`、`handleAutoRestockToggle`、`handleHudToggle`、`handleDurabilityGuardToggle`、`handleHeadEquipGuardToggle`、`handleHomeTpAnimToggle`、`handleRightClickHarvestClick`、`handleXpBankClick`、`handleMultiblockBatchToggle`、`handleAutoRestartStatusClick`、`handleResourcePackClick`
  - `handleResearchSyncClick`、`handleFallbackResearchSyncClick`、`handleLinkedInventoryClick`、`handleFallbackLinkedInventoryClick`、`handleDiscordLinkClick`、`handleFallbackDiscordLinkClick`

## 4. 驗收清單（agy 完工必報）

- [x] `git status`／重構改動確認：本次重構僅異動 `src/main/java/com/kubryan/sfutilitybridge/gui/` 下的 `MainMenu.java`、`MainMenuCategoryRenderer.java`、`MainMenuClickRouter.java`（零外部呼叫端改動）。
- [x] 執行 `.\gradlew.bat build --no-daemon` 100% 通過（`BUILD SUCCESSFUL in 15s`，含 `:compileJava`、`:jar`、`:test` 全部通過；僅既有 3 項 `[removal]` 警告）。
- [ ] 實機抽測 Java 版 `/sfbridge` 5 個分類頁籤切換、左右鍵／Shift 互動（經驗銀行、夜魅控制、資源包、右鍵收割）及底部捷徑按鈕，確認行為與重構前完全一致。

## 5. 完工摘要（2026-12-19）

| 檔案 | 可見度 | 實際行數 | 職責 |
| :--- | :--- | :--- | :--- |
| `MainMenu.java` | `public` | 333 | 保留 `Category` enum、建構子、`open()`、`setupItems()`、`setupCategoryTabs()`、`setupSeparatorRows()`、`formatPackStatus(...)`、`handleClick(...)` 入口與 package-private bridge 方法 |
| `MainMenuCategoryRenderer.java` | package-private (`final class`) | 1,414 | 5 個分類頁籤與底部捷徑列繪製、42 支 `register*Button(...)` 方法 |
| `MainMenuClickRouter.java` | package-private (`final class`) | 889 | `dispatch(...)` 動作分發與 23 支 `handle*` 點擊／切換處理方法（音效委派 `menu.play*Sound(...)`） |

> 註：本次一併保留重構前已新增的按鈕與分支（如地牢、飾品、釣魚等），共 42 支 `register*Button(...)`。
