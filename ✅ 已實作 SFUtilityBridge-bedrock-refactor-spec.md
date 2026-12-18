# SFUtilityBridge `bedrock/` 模組重構規格清單（✅ 已實作）

> 實作完成日期：2026-12-18（`BedrockFormManager.java` 4,757 行 → 279 行薄門面 ＋ `BedrockFormSupport` ＋ 8 個領域表單類別，`BUILD SUCCESSFUL`）

> 目標檔案：`src/main/java/com/kubryan/sfutilitybridge/bedrock/BedrockFormManager.java`（現況 4,691 行、72 個方法、233 KB）
> 重構目標：將單一巨型類別拆分為 **薄門面（Facade）＋ 共用底層 ＋ 8 個領域表單類別**，每檔壓在 160–850 行內；**純結構重構，零功能變更、零外部呼叫端改動**。
> 必遵規範：全程遵守 `SFUtilityBridge-Gemini-agy-rules.md`（不改依賴、不改權限節點、不改設定路徑、不破壞 Floodgate／Cumulus 缺席時的優雅降級）。

## 1. 重構硬性原則（不可違反）

1. **100% 向下相容（外部 22 個呼叫檔案一行都不改）**：
   - `BedrockFormManager` 的類別名稱、套件路徑、建構子與所有既有 `public` 方法簽名完全保留，內部僅做轉發（Facade）。
   - `SFUtilityBridge.getBedrockFormManager()` 與 `reload()` 行為不變。
2. **純搬移重組，不順手改業務邏輯**：
   - 所有表單標題、按鈕順序、權限檢查、冷卻鍵（`cooldownKey`）、音效、空值防呆、主執行緒切換與 `pendingActions` 防連點鎖定必須與重構前完全一致。
3. **封裝性優先（同套件 package-private）**：
   - 拆分出的底層類別與 8 個領域表單類別皆置於 `com.kubryan.sfutilitybridge.bedrock` 同套件內並宣告為 **package-private**，避免把內部反射與 `sendSimpleForm` 等工具暴露為 `public` API。
4. **保持現有 `PlayerPingResolver.java` 不動**（88 行，職責已單一）。

## 2. 目標檔案結構（`com.kubryan.sfutilitybridge.bedrock`）

| 檔案 | 可見度 | 預估行數 | 職責摘要 |
| :--- | :--- | :--- | :--- |
| `BedrockFormManager.java` | `public` | ~190 | 薄門面（Facade），持有 `BedrockFormSupport` 與 8 個領域類別並轉發所有既有 `public` 方法 |
| `BedrockFormSupport.java` | package-private | ~380 | 設定狀態、Floodgate／Cumulus 反射、`sendSimpleForm`／`sendModalForm`／`sendCustomInputForm`、`executeServiceAction`、共用音效與文字淨化 |
| `BedrockMainForms.java` | package-private | ~700 | 主選單、分類頁、偏好中心、玩家資訊、便利指南、右鍵收割、計分板、自動整理、mcMMO |
| `BedrockTeleportForms.java` | package-private | ~900 | 傳送選單、家園（列表／搜尋／操作／重命名／設家）、地標（列表／搜尋／操作／建立）、TPA（待處理／目標／手動／彈窗） |
| `BedrockLandForms.java` | package-private | ~610 | 領地總覽、詳情、擴充與縮減、成員選擇、領地旗標設定 |
| `BedrockSlimefunSyncForms.java` | package-private | ~500 | 經驗銀行（整併兩支 `openXpBankForm`）、聯動倉儲、研究同步／搜尋／驗證碼輸入、Discord 綁定、儲物終端搜尋 |
| `BedrockPlannerForms.java` | package-private | ~480 | 合成規劃師首頁、搜尋、歷史、分類、物品清單、已儲存計畫與結果頁 |
| `BedrockWaypointForms.java` | package-private | ~330 | 路徑點總覽、詳情、分享對象選擇、分享邀請彈窗、手動建立路徑點 |
| `BedrockTutorialForms.java` | package-private | ~200 | 新手教學首頁、分類頁、章節內容頁 |
| `BedrockToolDecorForms.java` | package-private | ~170 | 生存調試棒、快捷背包、盔甲座編輯器、展示框編輯器 |

> 註：未來新系統（詞綴重鑄 `BedrockAffixForms`、三頁飾品欄 `BedrockAccessoryForms`、地牢選單 `BedrockDungeonForms`）直接比照新增同套件類別並在 `BedrockFormManager` 補轉發方法即可。

## 3. 逐方法搬移對照表（涵蓋原檔全部 72 個方法與欄位）

### 3.1 `BedrockFormSupport.java`（共用底座）
- **搬移欄位（原第 83–128 行）**：
  - `plugin`、`pendingActions`（`Set<UUID>`）
  - 設定開關：`enabled`、`homeFormsEnabled`、`warpFormsEnabled`、`tpaPopupEnabled`、`mainMenuFormsEnabled`、`teleportMenuFormsEnabled`
  - 全部 Cumulus／Floodgate 反射欄位（`cumulusAvailable`、`floodgateApiInstance`、`isFloodgatePlayerMethod`、`sendFormMethod`、`simple*`、`modal*`、`custom*`）
- **搬移方法**：
  - `reload()`（136–144）
  - `isAvailableFor(Player)`（145–156）
  - `isTpaPopupEnabled()`（157–160）
  - 旗標 getter：`isMainMenuFormsEnabled()`、`isTeleportMenuFormsEnabled()`、`isHomeFormsEnabled()`、`isWarpFormsEnabled()`、`getPlugin()`
  - `initReflection()`（3107–3176）
  - `sendSimpleForm(...)`（2853–2907）
  - `sendModalForm(...)`（3007–3057）
  - `sendCustomInputForm(...)`（3058–3106）
  - `openConfirmDeleteModal(...)`（2713–2738）
  - `executeServiceAction(...)` 3 個重載（2739–2837）
  - `isBlockedByHomeAnimation(Player)`（2838–2852）
  - `countPlainVanillaDiamonds(Player)`（2063–2075）
  - `isGuiSoundsEnabled()`（2076–2081）、`playToggleSound(Player, boolean)`（2082–2091）
  - `toBedrockSafeText(String)`（4664–4673，改為 package-private `static` 供所有表單共用）
  - `playClickSound(Player)`（4674–4679）、`playSuccessSound(Player)`（4680–4685）、`playErrorSound(Player)`（4686–4691）
- **注意**：原檔中直接操作 `customBuilderFactory`／`customToggleMethod`／`customDropdownMethod` 等多欄位表單（如 `openLandFlagsForm`、`openAutoSortForm`、`openManualWaypointForm`、`openPlannerResultForm` 等）可透過 `BedrockFormSupport` 提供 package-private helper（例如 `newCustomFormBuilder(String title)`、`sendRawForm(Player, Object form)` 或對應反射存取器），避免各子類別直接碰反射欄位。

### 3.2 `BedrockMainForms.java`
- 注入：`BedrockFormSupport support`、`BedrockFormManager manager`（跨表單跳轉一律經由 `manager.openXxxForm(...)`，避免子類別之間互相循環依賴）
- **搬移方法**：
  - `openMainForm(Player)`（190–305）
  - `openCategoryForm(Player, MainMenu.Category)`（306–732）
  - `openRightClickHarvestForm(Player)`（733–786）
  - `openPlayerInfoForm(Player)`（852–929）
  - `openScoreboardSettingsForm(Player)`（1541–1643）
  - `openAutoSortForm(Player)`（1644–1740）
  - `openAutoSortOrderForm(Player)`（1741–1798）
  - `openMcMmoForm(Player)`（4541–4581）
  - `openPreferencesHubForm(Player)`（4582–4632）
  - `openConvenienceGuideForm(Player)`（4633–4663）

### 3.3 `BedrockTeleportForms.java`
- 注入：`BedrockFormSupport support`、`BedrockFormManager manager`
- **搬移方法**：
  - 傳送與 TPA：`openTeleportForm(Player)`（1799–1899）、`openPendingTpaActionForm(...)`（1900–1958）、`openPlayerTpaTargetForm(...)`（1959–1996）、`openManualTpaCustomForm(Player)`（1997–2062）、`openTpaRequestForm(...)`（2659–2712）
  - 家園：`openHomeForm(Player)`（2092–2095）、`openHomeForm(Player, String, HomeMenu.SortMode)`（2096–2213）、`openHomeSearchCustomForm(...)`（2214–2231）、`openHomeActionForm(...)`（2291–2341）、`openRenameHomeCustomForm(...)`（2342–2379）、`openSetHomeCustomForm(...)`（2380–2421）
  - 地標：`openWarpForm(Player)`（2422–2425）、`openWarpForm(Player, String, WarpMenu.SortMode)`（2426–2544）、`openWarpSearchCustomForm(...)`（2545–2562）、`openWarpActionForm(...)`（2563–2616）、`openCreateWarpCustomForm(...)`（2617–2658）
- 若希望單檔更精簡，可進一步拆為 `BedrockHomeWarpForms.java`（家園＋地標，~520 行）與 `BedrockTpaForms.java`（傳送總覽＋TPA，~380 行）。

### 3.4 `BedrockLandForms.java`
- **搬移方法**：
  - `openLandForm(Player)`（930–1061）
  - `openLandDetailForm(Player, UUID)`（1062–1198）
  - `openLandExpandForm(Player, UUID)`（1199–1276）
  - `applyBedrockLandResize(...)`（1277–1296）
  - `openLandPlayerSelectForm(Player, UUID)`（1297–1384）
  - `openLandFlagsForm(Player, UUID, UUID, LandFlag.Category)`（1385–1540）

### 3.5 `BedrockSlimefunSyncForms.java`
- **搬移方法**：
  - 經驗銀行：`openXpBankForm(Player)`（787–851）與 `openXpBankForm(Player, Runnable)`（2232–2290）**集中放一起**（確認兩支返回行為完全保留，不合併破壞呼叫端）
  - 研究與搜尋：`openResearchSearchForm(...)`（161–189）、`openResearchSyncForm(Player)`（3266–3340）、`openResearchSyncCodeInputForm(...)`（3341–3363）
  - 儲物與聯動：`openLinkedInventoryForm(Player)`（2908–3006）、`openStorageSearchInputForm(...)`（3364–3392）
  - Discord：`openDiscordLinkForm(Player)`（3177–3265）

### 3.6 `BedrockPlannerForms.java`
- **搬移方法**：
  - `openPlannerHomeForm(Player)`（3909–3943）
  - `openPlannerSearchForm(Player)`（3944–3968）
  - `openPlannerHistoryForm(Player)`（3969–4014）
  - `openPlannerCategoriesForm(Player, int)`（4015–4073）
  - `openPlannerItemListForm(...)`（4074–4142）
  - `openPlannerSavedPlansForm(Player)`（4143–4194）
  - `openPlannerSavedPlanActionForm(...)`（4195–4244）
  - `openPlannerResultForm(...)`（4245–4381）

### 3.7 `BedrockWaypointForms.java`
- **搬移方法**：
  - `openWaypointForm(Player)`（3393–3476）
  - `openWaypointDetailForm(Player, WaypointManager.Waypoint)`（3477–3532）
  - `openWaypointShareTargetForm(Player, WaypointManager.Waypoint)`（3533–3578）
  - `openWaypointShareInviteModal(Player, WaypointManager.ShareInvite)`（3579–3608）
  - `openManualWaypointForm(...)`（3609–3716）

### 3.8 `BedrockTutorialForms.java`
- **搬移方法**：
  - `openTutorialHomeForm(Player)`（3717–3780）
  - `openTutorialCategoryForm(Player, TutorialModels.TutorialCategory)`（3781–3814）
  - `openTutorialPageForm(Player, TutorialModels.TutorialChapter, int)`（3815–3908）

### 3.9 `BedrockToolDecorForms.java`
- **搬移方法**：
  - `openDebugStickForm(Player, Block)`（4382–4420）
  - `openBackpackQuickForm(Player, List<BackpackQuickService.FoundBackpack>)`（4421–4448）
  - `openArmorStandEditorForm(Player, ArmorStand)`（4449–4499）
  - `openItemFrameEditorForm(Player, ItemFrame)`（4500–4540）

### 3.10 `BedrockFormManager.java`（薄門面）
- 建構子依序建立 `support` 與 8 個領域表單實例，呼叫 `support.reload()`。
- 保留原檔所有 32 個 `public` 方法，每支僅做單行委派（例如 `return landForms.openLandForm(player);`）。
- 特別確認以下 `public` 方法不可遺漏（皆有外部檔案直接呼叫）：
  - `reload`、`isAvailableFor`、`isTpaPopupEnabled`
  - `openMainForm`、`openCategoryForm`、`openPreferencesHubForm`、`openConvenienceGuideForm`、`openScoreboardSettingsForm`、`openAutoSortForm`、`openMcMmoForm`
  - `openTeleportForm`、`openHomeForm(Player)`、`openHomeForm(Player, String, HomeMenu.SortMode)`、`openWarpForm(Player)`、`openWarpForm(Player, String, WarpMenu.SortMode)`、`openTpaRequestForm`
  - `openLandForm`
  - `openXpBankForm(Player, Runnable)`、`openLinkedInventoryForm`、`openDiscordLinkForm`、`openResearchSyncForm`、`openResearchSearchForm`、`openResearchSyncCodeInputForm`、`openStorageSearchInputForm`
  - `openWaypointForm`、`openWaypointDetailForm`、`openWaypointShareTargetForm`、`openWaypointShareInviteModal`、`openManualWaypointForm`
  - `openTutorialHomeForm`、`openTutorialCategoryForm`、`openTutorialPageForm`
  - `openPlannerHomeForm`、`openPlannerSearchForm`、`openPlannerHistoryForm`、`openPlannerCategoriesForm`、`openPlannerItemListForm`、`openPlannerSavedPlansForm`、`openPlannerResultForm`
  - `openDebugStickForm`、`openBackpackQuickForm`、`openArmorStandEditorForm`、`openItemFrameEditorForm`

## 4. 建議執行順序（低風險分批搬移）

1. 先抽 `BedrockFormSupport.java`，讓 `BedrockFormManager` 改呼叫 `support`，跑一次編譯確認反射與共用方法無誤。
2. 依序抽出獨立度最高的模組：`BedrockTutorialForms` → `BedrockToolDecorForms` → `BedrockWaypointForms` → `BedrockPlannerForms` → `BedrockLandForms` → `BedrockSlimefunSyncForms` → `BedrockTeleportForms` → `BedrockMainForms`。
3. 確認 `BedrockFormManager.java` 內已無殘留實作邏輯與未使用的 `import`。

## 5. 驗收與測試清單（agy 完工必報項目）

1. **零外部改動檢查**：`git diff --stat` 確認修改範圍僅限 `src/main/java/com/kubryan/sfutilitybridge/bedrock/`（以及新增的測試檔），22 個外部呼叫端零變動。
2. **建置與單元測試**：執行 `./gradlew.bat build --no-daemon` 必須 100% 通過；在 `src/test/java` 補上 `BedrockFormSupportTest`（涵蓋 `toBedrockSafeText` 色碼／空值處理、以及無 Floodgate 環境下 `isAvailableFor` 優雅降級不噴錯）。
3. **實機回歸驗證（基岩版＋Java 版）**：
   - 啟動與 `/sfbridge reload` 正常（含未安裝 Floodgate 時不報錯）。
   - 基岩版抽測 4 條跨子模組跳轉鏈：主選單 → 分類頁 → 家園／領地旗標 → 返回主選單；TPA 彈窗接受／拒絕；合成規劃師搜尋 → 結果頁；路徑點手動建立與分享彈窗。
