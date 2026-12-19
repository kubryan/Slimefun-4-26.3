# SFUtilityBridge `land/LandProtectionListener.java` 拆分重構規格清單（給 agy）（✅ 已實作）

> 完成日期：2026-12-19  
> 驗證結果：`.\gradlew.bat build --no-daemon` 通過（`BUILD SUCCESSFUL`）；`@EventHandler` 核對：原檔 47 個 → 拆分後 `21 + 15 + 10 + 1 = 47` 個完全一致、零重複註冊。  
> 目標檔案：`src/main/java/com/kubryan/sfutilitybridge/land/LandProtectionListener.java`（原 1,391 行 → 精簡門面 59 行＋共用底座＋3 支專職監聽器）
> 重構目標：將涵蓋 50 項 Residence Flags 的單一巨型監聽器，依事件性質拆為 **共用權限判斷底座 ＋ 3 支專職監聽器（方塊／互動與載具／實體與移動）**，大幅降低未來串接菁英怪生怪（`onCreatureSpawn`）、地牢與刷怪籠時的閱讀與除錯成本。
> 必遵規範：全程遵守 `SFUtilityBridge-Gemini-agy-rules.md`（嚴禁變更任何 `EventPriority`、`ignoreCancelled`、權限節點或 Flag 判定邏輯）。

## 1. 重構硬性原則

1. **事件優先級與邏輯 100% 不變**：
   - 每支 `@EventHandler` 的 `priority` 與 `ignoreCancelled` 參數必須與原檔完全一致。
   - 原本的 `createSlimefunListener()`（第 1134–1148 行）與 Slimefun 方塊保護機制必須完整保留。
2. **單一對外入口不變（薄包裝或統一註冊方法）**：
   - `LandProtectionListener` 保留原類別與建構子 `LandProtectionListener(SFUtilityBridge, ClaimManager, SelectionManager)`，新增 `registerAll(PluginManager pm)` 統一向 Paper 註冊內部 3 支子監聽器（或在 `SFUtilityBridge` 呼叫該方法），避免外部漏註冊其中一支。
3. **共用狀態集中管理**：
   - 玩家目前所在領地快取（給 `onPlayerMove`／`onPlayerTeleport`／`onQuit` 進入離開提示用）與拒絕提示冷卻必須保留在共用底座或移動監聽器內，且 `onQuit` 必須照常清理防記憶體洩漏。

## 2. 目標檔案結構（`com.kubryan.sfutilitybridge.land`）

| 檔案 | 可見度 | 預估行數 | 職責摘要 |
| :--- | :--- | :--- | :--- |
| `LandProtectionSupport.java` | package-private | ~240 | 共用權限／Flag 判斷 helper、實體／物品分類工具、拒絕訊息節流與 Slimefun 方塊偵測 |
| `LandBlockProtectionListener.java` | package-private | ~380 | 方塊破壞／放置、爆炸、燃燒蔓延、樹葉腐爛、結冰融化、流體、活塞、桶子、點火、發射器、骨粉、樹木生長、告示牌 |
| `LandInteractProtectionListener.java` | package-private | ~360 | 玩家方塊／容器互動（原 118L `onInteract`）、實體互動、盔甲座、展示框／掛畫、載具（傷害／破壞／移動）、栓繩、剪毛、騎乘、釣魚、丟棄與撿取物品 |
| `LandEntityProtectionListener.java` | package-private | ~380 | 實體傷害／PVP（原 84L `onEntityDamage`）、怪物破壞方塊、藥水噴濺與滯留雲、飢餓／死亡保留、**生物生成（`onCreatureSpawn`）**、玩家移動／傳送／登出領地進出提示 |
| `LandProtectionListener.java` | `public` | ~70 | 對外門面，持有上述 3 支監聽器並提供 `registerAll(PluginManager)` 與 `createSlimefunListener()` |

## 3. 逐方法搬移對照表（涵蓋原檔全部 60 個方法）

### 3.1 `LandProtectionSupport.java`
- `isGriefingMob(Entity)`（507–518）、`isSlimefunBlock(Block)`（1149–1159）、`isFriendlyMob(Entity)`（1160–1170）、`isWorldModifyingHandItem(ItemStack)`（1171–1186）、`hasHarmfulEffect(...)`（1187–1208）、`resolvePlayerAttacker(Entity)`（1209–1219）
- `canBreakOrPlace(...)`（1311–1329）、`canUseSubFlag(...)`（1330–1344）、`canIgnite(...)`（1345–1358）、`isUsableBlock(Material)`（1359–1367）、`isSameClaim(Claim, Claim)`（1368–1374）、`resolveOwnerName(UUID)`（1375–1380）、`notifyDenied(...)`（1381–1391）

### 3.2 `LandBlockProtectionListener.java`
- `onBlockBreak`（171–193）、`onBlockPlace`（194–217）、`onEntityExplode`（336–347）、`onBlockExplode`（348–359）
- `onBlockBurn`（519–529）、`onBlockSpread`（530–549）、`onLeavesDecay`（550–560）、`onBlockForm`（561–575）、`onEntityBlockForm`（576–589）、`onBlockFade`（590–604）
- `onFluidFlow`（640–657）、`onPistonExtend`（658–680）、`onPistonRetract`（681–707）
- `onBucketEmpty`（708–719）、`onBucketFill`（720–731）、`onBucketEntity`（732–743）
- `onBlockIgnite`（744–765）、`onBlockDispense`（766–789）、`onBlockFertilize`（790–809）、`onStructureGrow`（810–825）、`onSignChange`（826–837）

### 3.3 `LandInteractProtectionListener.java`
- `onInteract`（218–335，118 行，可在類內拆成 `handlePhysicalInteract` 與 `handleRightClickBlock` 兩個私有 helper 提升可讀性）
- `onHangingBreak`（360–391）、`onArmorStandManipulate`（838–849）、`onPlayerInteractEntity`（850–882）、`onEntityPlace`（883–894）、`onHangingPlace`（895–906）
- `onVehicleDamage`（907–922）、`onVehicleDestroy`（923–938）、`onVehicleMove`（939–969）
- `onPlayerLeash`（970–981）、`onPlayerShear`（982–993）、`onEntityMount`（994–1005）、`onPlayerFish`（1006–1021）
- `onItemPickup`（1082–1092）、`onItemDrop`（1093–1105）

### 3.4 `LandEntityProtectionListener.java`
- `onEntityDamage`（392–475）、`onEntityChangeBlock`（476–506）
- `onFoodLevelChange`（605–618）、`onPlayerDeath`（619–639）
- `onPotionSplash`（1022–1049）、`onAreaEffectCloudApply`（1050–1081）
- `onCreatureSpawn`（1106–1133，**未來 RC3 菁英怪與刷怪籠會直接對接此處**）
- `onPlayerMove`（1220–1261）、`onPlayerTeleport`（1262–1303）、`onQuit`（1304–1310）

## 4. 驗收清單（agy 完工必報）

1. [x] 僅改動 `src/main/java/com/kubryan/sfutilitybridge/land/` 及 `PluginLifecycleCoordinator.java` 註冊呼叫（改呼叫 `landProtectionListener.registerAll(pm)`）。
2. [x] 逐一核對原檔全部 47 個 `@EventHandler` 事件方法（含 `createSlimefunListener()` 1 個），確認全數已註冊且無重複註冊。
3. [x] 執行 `./gradlew.bat build --no-daemon` 通過（`BUILD SUCCESSFUL`）；待實機以一般玩家與 OP 抽測領地內破壞／開箱／PVP／刷怪／進出領地提示與 Slimefun 機器保護。
