# SFUtilityBridge 可圍觀客廳桌遊家具設計規格書（Tabletop Mini-Games）（✅ 已實作）

> **文件狀態**：✅ 已實作（2027-01-02 完工並通過 `.\gradlew.bat build --no-daemon` 全數單元測試）  
> **建立日期**：2027-01-02  
> **目標專案**：`SFUtilityBridge`（`kubryan/Slimefun-4-26.3`）  
> **目標平台**：Paper / Purpur 26.3（Java 25）、Slimefun4 RC-37、Java + 基岩版（Geyser / Floodgate）、GCP 生存伺服器  
> **架構原則**：遵循 [AGENTS.md](./AGENTS.md)，零新增主依賴、嚴禁金錢／Vault 經濟收費、無數值膨脹、純 Java 邏輯層離線 JUnit 5 測試覆蓋、雙端（Java＋基岩）無縫對弈。

---

## 1. 功能定位與五大硬性原則

### 1.1 設計目標
既有 `furniture/` 已建立完整的客廳沙發、扶手椅、茶几與留聲機體驗，但玩家在基地等待 Slimefun 機器加工或語音閒聊時缺乏即興同樂的社交焦點。本功能在 `furniture/` 內新增一款 **2×2「胡桃木棋盤桌」**，將三款零經濟、純腦力的經典桌遊直接搬上實體 3D 桌面，配合**桌面上方可點擊的全息懸浮投影面板**與**分遊戲連勝牌坊**，讓客廳成為全服零壓力的聚會茶室。

### 1.2 五大硬性原則
1. **零箱子介面、全實體桌面直點**：對弈全程**不開啟 54 格箱子 GUI**。待機時桌面上方浮現可點擊的全息懸浮投影（選遊戲、開局、設定與戰績）；開局後直接對準 2×2 實體桌面點擊落子／翻牌，旁觀隊友站在桌邊就能即時觀戰與加油。
2. **零經濟與零數值膨脹**：不設賭注、不發金錢或道具獎勵、不納入全服競爭型 `HonorLeaderboardService`。製作僅消耗原版／Slimefun 材料，戰績僅呈現於桌旁「本桌連勝牌坊」與個人趣味統計。
3. **一律公開客廳社交 × 嚴格屋主防線**：任何走到桌邊的玩家（含非領地成員）皆可直接上桌對弈、圍觀與點擊桌邊噴加油粒子；而移動、旋轉、換木種與收回桌子仍嚴格受既有屋主／領地保護（須透過傢俱扳手、潛行或佈置模式）。
4. **純 Java 邏輯與幾何層離線可測**：三款遊戲引擎、輕量桌靈 AI、防洗榜規則與 3D 射線桌面交點數學完全抽離 Bukkit / Paper `Registry` API，可直接以 JUnit 5 進行完整離線單元測試。
5. **GCP 友善效能與雙端相容**：所有棋子、投影與牌坊實體一律 `setPersistent(false)`＋專屬 PDC 標籤，承襲 48 格視距休眠與關服／收回全量回收；同時兼顧手機基岩版單擊操作、雙擊確認防誤觸與粒子自動降密。

---

## 2. 家具本體設計：胡桃木棋盤桌（`furniture/` 擴充）

### 2.1 靜態規格（`FurnitureBuiltinDefinitions`）
- **家具 ID**：`board_game_table`
- **Slimefun ID**：`SFU_FURN_BOARD_GAME_TABLE`
- **顯示名稱**：`胡桃木棋盤桌`
- **所屬分類**：`FurnitureCategory.LIVING_ROOM`（客廳）
- **佔位類型**：`FurniturePlacementType.SOLID_BARRIER`
- **佔位格組（`CELL_2X2`）**：`(0,0,0)`、`(1,0,0)`、`(0,0,1)`、`(1,0,1)`（2×2 獨立矮茶几棋盤桌）
- **木種與配色**：`supportsWood = true`、`supportsDye = false`；預設 `FurnitureWoodType.DARK_OAK`（胡桃木深褐基調），支援既有全部 11 種木種切換（依 `variant-cost-enabled` 規則消耗 1 木板）。
- **新增能力旗標**：於 `FurnitureDefinition` 新增 `boolean boardGameTable`（預設其他家具為 `false`），並同步更新 `withItemModelOverride(...)` 與所有建構呼叫點。
- **圖示與資源包**：納入 `BUILTIN_ICON_IDS`，預留 `furniture/board_game_table` 2D 物品圖示模型路徑；未載入資源包時安全降級為原版 `DARK_OAK_SLAB` 圖示。

### 2.2 木工傢俱工作台配方（無金錢成本）
| 材料 | 來源 | 數量 |
| :--- | :--- | :---: |
| `DARK_OAK_PLANKS`（深色橡木木板） | 原版 | 12 |
| `STRIPPED_DARK_OAK_LOG`（剝皮深色橡木原木） | 原版 | 4 |
| `SMOOTH_QUARTZ`（平滑石英塊，棋子原材） | 原版 | 2 |
| `POLISHED_BLACKSTONE`（拋光黑石，棋子原材） | 原版 | 2 |
| `SYNTHETIC_DIAMOND` 或 `GOLD_INGOT`（桌框黃銅鑲邊） | 原版 `GOLD_INGOT` | 2 |

> 配方維持親民門檻，讓生存前期玩家就能在基地客廳擺出棋盤桌。

### 2.3 2×2 複合 3D 幾何座標基準
沿用 `FurnitureBuiltinDefinitions` 座標系（主格 `(0,0,0)` 底部中心為 `(0,0,0)`，正面朝向 `+Z`）：
- **2×2 桌體覆蓋範圍**：局部 `x ∈ [-0.5, +1.5]`、`z ∈ [-0.5, +1.5]`，**桌面精確幾何中心為 `(0.5f, 0.82f, 0.5f)`**。
- **桌體結構**（`FurnitureModelPart` 複合拼裝）：
  - 四根胡桃木桌腳（`WOOD_LOG`，位於四角 `(-0.34, 1.34) × (-0.34, 1.34)`，高 `0.72`）。
  - 下層十字承重橫撐與收納層板（`WOOD_PLANKS`，`y = 0.24`）。
  - 厚實外框桌面（`WOOD_PLANKS`，中心 `(0.50, 0.77, 0.50)`，寬 `1.94 × 0.10 × 1.94`，頂面落於 **`localY = 0.82f`**，完美搭配沙發／扶手椅入座高度 `0.45f`）。
  - 內嵌淺胡桃／白樺溫潤棋盤底面（中心 `(0.50, 0.825, 0.50)`，有效棋盤區域 **`1.72 × 1.72` 格**，外圈留約 `0.11` 格實木護框）。
  - 桌框四角微縮黃銅包角裝飾（`RAW_GOLD_BLOCK` / `GOLD_BLOCK` 微縮片，呼應胡桃木＋黃銅視覺語言）。
- **桌盤表面精確常數**：
  - `BOARD_CENTER_LOCAL_X = 0.5f`、`BOARD_CENTER_LOCAL_Z = 0.5f`
  - `BOARD_SURFACE_LOCAL_Y = 0.83f`
  - `BOARD_PLAYABLE_SPAN = 1.72f`（涵蓋 `lx ∈ [-0.36, +1.36]`、`lz ∈ [-0.36, +1.36]`）

---

## 3. 純 Java 邏輯與幾何引擎（離線可測層）

所有純邏輯類別置於新套件 `com.kubryan.sfutilitybridge.furniture.boardgame`，**嚴禁引用任何 Bukkit / Paper `Registry` 類別**，確保 JUnit 5 離線測試穩定且毫秒級完成。

### 3.1 共用引擎抽象
- **`BoardGameType`**（列舉）：
  - `GOMOKU("gomoku", "九路五子棋", 9, 9, 10, true)`
  - `REVERSI("reversi", "經典黑白棋", 8, 8, 10, true)`
  - `MEMORY_MATCH("memory", "記憶翻牌", 4, 4, 4, false)`
- **`BoardGameEngine`**（介面）：
  - `BoardGameType type()`、`int rows()`、`int cols()`
  - `MoveResult applyMove(int seatIndex, int row, int col)`
  - `Optional<GridCoord> computeAiMove(int aiSeatIndex)`（五子棋與黑白棋實作）
  - `BoardGameSnapshot snapshot()`（不可變快照，包含每格狀態、合法步清單、最後一手、翻轉鏈、比數、回合數、是否達防洗榜門檻、終局結果）
  - `boolean isStreakEligible()`（反洗榜判定）

### 3.2 三款遊戲核心規格

#### 遊戲 1：9×9 九路五子棋（`GomokuEngine`）
- **盤面**：`9 × 9`（格距約 `0.191` 格，最多 81 顆實體棋子）。
- **規則**：黑先白後（先手座位 0、後手座位 1），於空格落子，橫／直／正斜／反斜任一方向達成 **連續 ≥ 5 顆同色棋子** 即勝；81 格滿盤無連線則和局。
- **防洗榜門檻**：雙方合計有效落子 **`≥ 10` 手**（避免秒投刷連勝）；對戰 AI 局永遠不計入 PvP 連勝。
- **輕量桌靈 AI（`GomokuAi`）**：純 Java 啟發式評分引擎（無需外部庫，單步計算 `< 2ms`）：
  1. 掃描距離現有棋子切比雪夫距離 ≤ 2 的候選空位（開局首手下天元 `(4,4)` 或鄰近）。
  2. 評分權重：我方成五（必勝）＞擋對手成五（必防）＞我方活四＞擋對手活四＞衝四／活三組合＞中心親和加權＋輕微隨機擾動避免死板重複棋譜。

#### 遊戲 2：8×8 標準黑白棋（`ReversiEngine`）
- **盤面**：`8 × 8`（格距約 `0.215` 格，最多 64 顆實體棋子）。
- **規則**：
  - 開局中央 4 格預置標準交叉棋子：`白(3,3)`、`黑(3,4)`、`黑(4,3)`、`白(4,4)`，黑先。
  - 落子必須在 8 方向至少夾住 1 顆對手棋子並將其全數翻轉。
  - `MoveResult` 回傳依「離落子點曼哈頓／歐氏距離排序」的 `flippedCoords` 清單，供渲染層做**逐顆 2-tick 骨牌延遲翻轉動畫**。
  - 若輪到某方時無任何合法步，引擎自動觸發 `PASS` 並將回合交還對手；雙方皆無合法步或滿盤時結束，子數多者勝、同數和局。
- **防洗榜門檻**：開局 4 子以外之有效落子數 **`≥ 10` 手**；AI 局不計入 PvP 連勝。
- **輕量桌靈 AI（`ReversiAi`）**：1~2 層輕量極小化極大（Minimax + Alpha-Beta，8×8 候選步少、計算 `< 3ms`），結合經典 8×8 靜態位置權重表（四角最高 `+100`、星位 X-square 懲罰 `-25`、邊格加權）與對手行動力（合法步數）壓制。

#### 遊戲 3：4×4 記憶翻牌（`MemoryMatchEngine`）
- **盤面**：`4 × 4`（16 張覆蓋木牌＝8 對配對，格距約 `0.43` 格，手機觸控亦零誤觸）。
- **圖示卡池（`MemoryCardCatalog`）**：使用純字串 Key 定義 20+ 種辨識度極高的原版與 Slimefun 特色圖示（例如 `SLIME_BALL`、`DIAMOND`、`EMERALD`、`AMETHYST_SHARD`、`GOLDEN_APPLE`、`BLAZE_POWDER`、`ENDER_PEARL`、`MAGMA_CREAM`、`NETHER_STAR`、`HEART_OF_THE_SEA`、`HONEYCOMB`、`PRISMARINE_CRYSTALS`、`COPPER_INGOT`、`ECHO_SHARD` 等，若伺服器載入 Slimefun 可選配 Slimefun 特色頭顱／道具外觀），每局亂數抽 8 對洗牌。
- **兩種模式**：
  - **單人計步挑戰**：每次翻開 2 張計為 1 步，全數配對完成後結算總步數，並更新個人 `solo_best_moves` 最佳紀錄（不計 PvP 連勝）。
  - **雙人輪流搶對數**：兩人輪流翻牌；翻出相同一對則該玩家得 1 分且**可連續翻牌**；翻出不同則進入 `PENDING_HIDE` 鎖定態（1.2 秒＝24 ticks 後自動蓋回並換對手）。8 對全清後得分高者勝、4:4 則和局。
- **防洗榜門檻**：雙人對局至少翻出 **`≥ 4` 對**（避免開局秒投刷榜）。

### 3.3 3D 射線平面投影工具（`TabletopRayMath`）
解決實心 `BARRIER`（高度 `1.0`）與視覺桌面（`localY = 0.83f`）之間的視差問題：
- **桌面格子求交 `raycastBoardCell(...)`**：
  1. 輸入玩家眼部世界座標 `eye(ex, ey, ez)`、單位視線向量 `dir(dx, dy, dz)`、桌子 `anchor`、`offset(ox, oy, oz)`、`yawDegrees` 與 `(rows, cols)`。
  2. 僅處理向下看（`dirY < -1e-4`）且距離合理（`t ∈ [0.1, 6.0]`）的射線；計算與視覺桌面水平面 `Y = anchor.y + oy + BOARD_SURFACE_LOCAL_Y` 的精確交點 `hitWorld`。
  3. 將 `hitWorld - tableOrigin - offset` 以 **`+yawDegrees`** 逆旋轉回桌子局部平面 `(lx, lz)`（與 `FurniturePolicy.transformLocalPoint` 互為精確反變換）。
  4. 若 `(lx, lz)` 落在有效棋盤範圍 `[0.5 - span/2, 0.5 + span/2]` 內，線性映射到 `(row, col)`；否則回傳 `null`。
- **全息按鈕射線求交 `raycastHoloButton(...)`**：
  - 針對每個全息按鈕定義的 3D 中心與寬高，提供視線射線最近球／平面盒交點檢測，作為 `Interaction` 實體的雙保險備援，確保 Java 與任何 Geyser/基岩版本對準懸浮投影點擊都 100% 命中。

---

## 4. 全息懸浮投影與零箱子雙端互動流程

### 4.1 待機大廳全息投影（`IDLE` / `WAITING_OPPONENT`）
擺放胡桃木棋盤桌後，桌面上方自動浮現半透明深胡桃玻璃底色（`ARGB(175, 26, 20, 15)`）的**全息懸浮大廳面板**（高度 `localY ≈ 1.35 ~ 2.10`）：

```
           ╔═══════════════════════════════╗
           ║   ✦ 胡桃木客廳棋盤桌 ✦        ║  ← 頂部標題 TextDisplay（僅展示）
           ╠═══════════════════════════════╣
           ║ [五子棋 9×9] [黑白棋 8×8] [記憶翻牌] ║  ← 第一排可點擊投影按鈕
           ║  [▶ 雙人對弈]   [🤖 單人／AI]  ║  ← 第二排開局按鈕（待機／等人切換）
           ║  [🎯 落子模式]   [📊 我的戰績]  ║  ← 第三排個人便利按鈕
           ╚═══════════════════════════════╝
```

- **按鈕雙重命中保障**：每顆投影按鈕皆由「視覺 `TextDisplay`」＋「精準對齊尺寸的 `Interaction` 實體（`setResponsive(true)`）」組成；同時監聽玩家空手點擊空氣時的 `TabletopRayMath.raycastHoloButton(...)` 作為備援。
- **準心懸停反饋**：對 5 格內正在注視該桌的玩家，每 3 ticks 更新懸停提示（ActionBar 顯示按鈕功能說明＋對應投影按鈕微幅高亮／加粗外框）。
- **多人大廳加入流程**：
  1. 玩家 A 點擊 `[▶ 雙人對弈]` → 桌子進入 `WAITING_OPPONENT`（最長等待 30 秒，可點 `[取消等待]`）。
  2. 全息大廳按鈕即時切換為高亮醒目的 **`[✔ 加入 {玩家A} 的對局！]`**，旁邊任何路過隊友點一下即立刻入局開打！
  3. 玩家 A 點擊 `[🤖 單人／AI]` → 五子棋／黑白棋直接開啟桌靈 AI 局；記憶翻牌直接開啟單人計步挑戰。

### 4.2 對局中排版（`PLAYING`）
開局瞬間，大廳 3 排投影平滑收回移除，**完全清出視線讓所有玩家與旁觀者清晰俯瞰 2×2 棋盤**：
- **高處戰況浮字**（正上方 `localY ≈ 1.95f`，`Billboard.CENTER`）：單行～雙行極簡資訊，例如：
  - `§6§l九路五子棋 §7｜ §f● 黑子 §e玩家A §7(輪到) §8vs §f○ 白子 §b玩家B §7｜ §e48s`
- **桌邊角落低調控制鈕**（位於桌面兩側外緣 `localY ≈ 1.08f`，不遮擋任何一格棋盤）：
  - `[🏳 投降]`（僅對局雙方可點；首次點擊提示「再點一次確認投降」防誤觸）
  - `[↺ 大廳／重開]`（對局結束後切換為 `[▶ 再來一局]` 與 `[⌂ 返回大廳]`）

### 4.3 實體桌面直點落子、防誤觸與基岩備援
- **即時準心光框**：每 2 ticks 針對「當前輪到行動的玩家」計算 `TabletopRayMath.raycastBoardCell(...)`，在對應格子上渲染一個低平微光預覽框（`BlockDisplay` 薄邊框，合法格呈翡翠綠／金黃，非法格呈暗紅或隱藏），讓玩家在點擊前 100% 確認落點。
- **落子確認模式（按玩家偏好存於記憶體／設定，可由投影 `[🎯 落子模式]` 一鍵切換）**：
  - **Java 預設**：`SINGLE_CLICK`（單擊即落子／翻牌，配合準心光框最流暢）。
  - **基岩預設**：`DOUBLE_CLICK_CONFIRM`（第一下點擊鎖定該格並於桌面浮出半透明預覽棋子＋ActionBar 提示「再點同格確認落子」；3 秒內再點同格確認落子，點他格則改選他格），徹底解決手機觸控偏差。
  - **4×4 記憶翻牌例外**：因格距寬達 `0.43` 格，預設雙端皆可單擊直接翻牌（除非玩家手動開啟全域雙擊模式）。
- **基岩備援表單（`BedrockBoardGameForms`）**：
  - 掛載於 `BedrockFormManager`，供基岩玩家在極端觸控不便時，透過點擊投影 `[📊 我的戰績]` 或對桌角輸入「快速操作表單（`SimpleForm`）」完成選遊戲、查戰績、認輸或座標快速落子（列→欄兩段式按鈕），作為零阻礙安全網。

### 4.4 公開社交與屋主防護邊界
- **與 `FurnitureListener` 整合分流**：
  - 若點擊的家具為 `def.boardGameTable() == true`：
    - **管理／編輯意圖**（手持傢俱扳手、潛行點擊、或開啟佈置模式）：沿用既有 `FurnitureManager.openEditor(player, inst)`，嚴格檢查屋主／領地權限與 `PERM_BYPASS`。若執行「收回桌子」，先呼叫 `BoardGameManager.abortSessionForRemoval(inst.instanceId())` 安全中止對局並清理所有棋盤與投影實體。
    - **日常社交點擊**（一般左鍵或右鍵點擊桌面 2×2 `BARRIER` 或全息投影按鈕）：**略過領地建築權限檢查**，直接交由 `BoardGameManager` 處理（落子／點擊投影／旁觀加油）。
- **旁觀路人丟粒子加油**：
  - 對局進行中，任何**非參賽玩家**點擊棋盤桌任意 `BARRIER` 或對局區外緣，即朝桌面噴出隨機歡呼粒子（`HEART`、`HAPPY_VILLAGER`、`FIREWORK` 微量星光）＋清脆祝賀音效，並於桌邊 ActionBar 顯示 `§d✦ {路人} 為這盤對局加油！`。
  - 每位旁觀者設有 **2.0 秒冷卻**防止洗屏；基岩玩家附近粒子密度自動降為 50%。

---

## 5. 3D 實體桌面渲染與動態演出（`BoardGameRenderer`）

### 5.1 棋盤線與棋子／卡牌視覺設計
所有遊戲期實體皆以 `setPersistent(false)` 生成並標記專屬 PDC `NamespacedKey(plugin, "board_game_entity")` 及 `board_game_instance_id`，獨立於靜態桌體實體之外，讓開局／翻轉／換模式不需重建整張桌子。

| 遊戲 | 盤面底紋 | 棋子／卡牌表現（`BlockDisplay` / `ItemDisplay`） | 特效演出 |
| :--- | :--- | :--- | :--- |
| **9×9 五子棋** | 淺木棋盤面＋細深色縱橫網格線（9 條橫線＋9 條直線合併為輕量薄條 `BlockDisplay`）＋5 顆星位點 | 黑子：`POLISHED_BLACKSTONE` 扁圓盤；白子：`SMOOTH_QUARTZ` 扁圓盤（尺寸約 `0.15 × 0.045 × 0.15`） | 最後一手底部加微亮**金框標記**（`GOLD_BLOCK` 薄框）＋木頭落子音效（`BLOCK_WOOD_PLACE`） |
| **8×8 黑白棋** | 深綠羊毛／苔蘚桌布質感盤面＋細白／木框格線 | 雙色圓盤棋子（尺寸約 `0.17 × 0.045 × 0.17`）；合法落點顯示極薄半透明**微光綠點**（僅對當前輪到玩家或全桌可見提示） | 翻轉鏈採 **2-tick 逐顆骨牌延遲翻轉**（先上彈 `0.06` 格並轉體切換顏色再落回）＋清脆遞升音高翻牌音效 |
| **4×4 記憶翻牌** | 16 格淺木鑲槽（格距 `0.43` 格） | 蓋牌：胡桃／橡木雕花木牌（`SPRUCE_TRAPDOOR`／`BOOKSHELF` 風格扁方塊）；翻開：牌面微降並升起立體 **`ItemDisplay`** 展示對應 Slimefun／原版物品（輕微旋轉展示） | 配對成功：冒出金色星光粒子＋和弦成功音效，物品維持翻開；配對失敗：鎖定 **1.2 秒（24 ticks）**讓雙方與旁觀者看清後自動翻回蓋牌 |

### 5.2 實體數量估算與 GCP 效能護欄
- **單桌最壞情況實體數**：
  - 靜態桌體（`FurnitureRenderer`）：~14 個 `BlockDisplay`。
  - 待機時：大廳全息投影（約 8 個 `TextDisplay`＋7 個 `Interaction`）＋連勝牌坊（1 個 `TextDisplay`）≈ **16 個動態實體**。
  - 對局中（五子棋滿盤極端值）：81 顆棋子＋20 條格線＋2 控鈕＋1 戰況浮字＋1 牌坊＋1 預覽光框 ≈ **106 個動態實體**（平時對局平均僅 25~50 個）。
- **四層效能安全閥**：
  1. **48 格視距休眠**：完全對齊 `FurnitureManager` 的 48 格視距掃描；超過 48 格無在線玩家時自動卸載棋盤與投影實體（保留記憶體中的對局狀態與牌坊資料），玩家走近立即無縫重建。
  2. **增量更新（Diff Update）**：落子或翻牌僅新增／修改異動格子的單顆實體，絕不整桌 despawn 重生。
  3. **同時活躍對局／渲染上限**：設定 `max-active-tables-rendered`（預設 24 桌）與 `max-game-entities-global`（預設 1600 實體），超過時優先渲染有活躍對局與距離玩家最近的桌子。
  4. **孤兒實體啟動清掃**：伺服器啟動與關服時，掃描已載入區塊清除任何殘留 `board_game_entity` PDC 實體。

---

## 6. 對局生命週期與防卡桌保護

```mermaid
stateDiagram-v2
    [*] --> IDLE: 擺放棋盤桌／初始化
    IDLE --> WAITING_OPPONENT: 玩家 A 點「雙人對弈」
    IDLE --> PLAYING: 玩家 A 點「單人／AI」
    WAITING_OPPONENT --> IDLE: 30 秒無人加入 / 取消 / 離線
    WAITING_OPPONENT --> PLAYING: 玩家 B 點「加入對局」
    PLAYING --> FINISHED: 勝負／和局／投降／逾時／離線／離桌過遠
    FINISHED --> IDLE: 8 秒展示後自動收盤 / 點「返回大廳」
    FINISHED --> PLAYING: 雙方點「再來一局」
```

- **單回合逾時保護**：每回合限時 **60 秒**（可於 YAML 調整）；剩餘 10 秒起於 ActionBar 與低頻計時音效提醒，逾時自動判當前行動方落敗並結算（不讓掛機玩家鎖死牌桌）。
- **離線與離桌距離保護**：
  - 任一參賽者斷線（`PlayerQuitEvent`）或切換世界 → 立即判負結算並收盤。
  - 任一參賽者離開桌中心超過 **12 格** → 開始 20 秒返桌倒數並於 ActionBar 提示，超時未歸則判負收盤。
- **一人一桌限制**：同一位玩家同時僅能參與 1 張棋盤桌的對局或等待佇列，避免同時開多桌占資源。

---

## 7. 分遊戲連勝牌坊、個人趣味統計與持久化設計

### 7.1 桌旁「分遊戲連勝牌坊」（`TextDisplay`）
- **位置**：懸浮於桌子側邊小立牌上方（局部 `(+1.28f, 1.38f, -0.30f)`，`Billboard.CENTER`），不擋棋盤視線。
- **分遊戲獨立計算**：五子棋、黑白棋、記憶翻牌各自獨立記錄：
  - **本桌目前連勝王**（玩家名＋連勝場數）
  - **本桌歷史最高連勝**（紀錄保持人＋最高場數）
- **顯示模式**：
  - 待機時每 **6 秒**自動輪播三款遊戲的牌坊內容（或在玩家切換大廳選中遊戲時立即同步切換至該遊戲）。
  - 開局對弈中鎖定顯示「當前正在遊玩遊戲」的連勝牌坊。
- **防洗榜規則**：
  1. 單人模式與桌靈 AI 局**絕不計入**連勝王與 PvP 連勝。
  2. 須達該遊戲有效對局門檻（五子棋 ≥ 10 手、黑白棋 ≥ 10 手、記憶翻牌雙人 ≥ 4 對）才計入連勝與勝負。
  3. 當現任連勝王被其他玩家擊敗，原連勝歸零、新勝者起算 1 連勝（歷史最高紀錄永久保留除非被打破）。

### 7.2 個人趣味統計與查閱入口
記錄欄位（依 `player_uuid` + `game_type` 分別累積）：
- `wins`（PvP 勝場）、`losses`（PvP 敗場）、`draws`（和局）
- `current_streak`（個人目前連勝）、`best_streak`（個人歷史最高連勝）
- `solo_best_moves`（記憶翻牌單人挑戰最佳完成步數；其他遊戲為 0）
- `matches_played`（累計有效完賽局數）

**兩個查閱入口（不進 `HonorLeaderboardService`）**：
1. **桌面全息投影 `[📊 我的戰績]`**：Java 端於聊天欄輸出簡潔排版戰績卡（附關閉免洗屏），基岩端透過 `BedrockBoardGameForms` 彈出清楚的 `SimpleForm` 戰績總覽。
2. **既有個人資訊頁（[PlayerInfoMenu.java](file:///C:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/java/com/kubryan/sfutilitybridge/gui/PlayerInfoMenu.java) 與基岩個人資訊表單）**：在現有面板新增一格「客廳桌遊趣味統計」卡片（例如槽位 28 或 34，不覆蓋既有功能卡），顯示三款遊戲累計勝場、最高連勝與記憶翻牌最佳步數。

### 7.3 資料庫版本化遷移（`FurnitureDatabaseMigration.v2()`）
沿用 `FurnitureRepository` 的版本化 `DatabaseMigration`（`moduleId = "furniture"`, `version = 2`），相容 SQLite / MySQL / MariaDB，並在無資料庫時自動降級為 YAML 原子寫入（`content/furniture-boardgames-data.yml`）：

1. **`furniture_board_streaks`**（本桌分遊戲連勝紀錄）：
   - `instance_id VARCHAR(36) NOT NULL`
   - `game_type VARCHAR(24) NOT NULL`
   - `current_king_uuid VARCHAR(36)`、`current_king_name VARCHAR(32)`、`current_streak INT NOT NULL DEFAULT 0`
   - `best_king_uuid VARCHAR(36)`、`best_king_name VARCHAR(32)`、`best_streak INT NOT NULL DEFAULT 0`
   - `updated_at BIGINT NOT NULL DEFAULT 0`
   - `PRIMARY KEY (instance_id, game_type)`
   - 當家具被徹底收回刪除時，同步清理該 `instance_id` 對應的牌坊列。
2. **`furniture_board_player_stats`**（玩家個人趣味統計）：
   - `player_uuid VARCHAR(36) NOT NULL`
   - `player_name VARCHAR(32) NOT NULL`
   - `game_type VARCHAR(24) NOT NULL`
   - `wins INT NOT NULL DEFAULT 0`、`losses INT NOT NULL DEFAULT 0`、`draws INT NOT NULL DEFAULT 0`
   - `current_streak INT NOT NULL DEFAULT 0`、`best_streak INT NOT NULL DEFAULT 0`
   - `solo_best_moves INT NOT NULL DEFAULT 0`、`matches_played INT NOT NULL DEFAULT 0`
   - `updated_at BIGINT NOT NULL DEFAULT 0`
   - `PRIMARY KEY (player_uuid, game_type)`

---

## 8. 設定檔結構（`gameplay/furniture.yml`）

於既有 [furniture.yml](file:///C:/SF%20Utility%20Bridge/SFUtilityBridge/src/main/resources/gameplay/furniture.yml) 的 `furniture:` 節點下擴充 `board-games:` 子區段（保持單一設定檔管理，支援 `/sfu reload furniture` 熱重載）：

```yaml
furniture:
  board-games:
    enabled: true
    turn-timeout-seconds: 60
    away-distance-blocks: 12
    away-timeout-seconds: 20
    waiting-timeout-seconds: 30
    finish-display-seconds: 8
    memory-mismatch-delay-ticks: 24
    reversi-flip-step-ticks: 2
    cheer-cooldown-ms: 2000
    plaque-rotate-seconds: 6
    max-active-tables-rendered: 24
    max-game-entities-global: 1600
    min-moves-for-streak:
      gomoku: 10
      reversi: 10
      memory: 4
```

---

## 9. 檔案清冊與分階段實作路線

### 9.1 新增檔案（預計）
- **純 Java 邏輯與數學層**（`com.kubryan.sfutilitybridge.furniture.boardgame`）：
  - `BoardGameType.java`、`BoardGameModels.java`（座標、快照、動作結果、連勝與統計不可變紀錄）
  - `BoardGameEngine.java`
  - `GomokuEngine.java`（含輕量桌靈 AI）
  - `ReversiEngine.java`（含骨牌翻轉鏈與輕量桌靈 AI）
  - `MemoryMatchEngine.java`（含 4×4 單人／雙人與圖示卡池）
  - `TabletopRayMath.java`（3D 視線射線對桌面與全息按鈕精確求交）
- **執行期管理、渲染、監聽與持久化層**：
  - `BoardGameTableSession.java`（單桌狀態機、逾時／離席追蹤、雙擊確認緩衝）
  - `BoardGameRenderer.java`（棋盤線、棋子／翻牌、骨牌動畫、準心預覽光框、全息大廳投影、分遊戲連勝牌坊與孤兒清理）
  - `BoardGameRepository.java`（SQLite／MySQL 存取＋YAML 原子降級）
  - `BoardGameManager.java`（對局協調器、玩家一桌鎖、旁觀加油粒子、48 格視距同步、安全關服）
  - `BoardGameListener.java`（`Interaction` 實體互動、空手射線備援、玩家離線／換世界清理）
- **基岩備援表單**：
  - `com.kubryan.sfutilitybridge.bedrock.BedrockBoardGameForms.java`
- **單元測試**（`src/test/java/com/kubryan/sfutilitybridge/furniture/boardgame/`）：
  - `GomokuEngineTest.java`、`ReversiEngineTest.java`、`MemoryMatchEngineTest.java`
  - `TabletopRayMathTest.java`、`BoardGameStreakPolicyTest.java`、`BoardGameRepositoryTest.java`

### 9.2 修改既有檔案（預計）
- `FurnitureDefinition.java`、`FurnitureBuiltinDefinitions.java`、`FurnitureRegistry.java`（新增 `board_game_table` 2×2 胡桃木棋盤桌與 `boardGameTable` 旗標）
- `FurnitureDatabaseMigration.java`（新增 `v2()` 兩張桌遊表）
- `FurnitureManager.java`、`FurnitureListener.java`（掛接 `BoardGameManager` 生命週期、視距同步、公開社交分流與收回前安全收盤）
- `BedrockFormManager.java`、`BedrockMainForms.java`（掛接 `BedrockBoardGameForms` 與基岩個人資訊表單桌遊段落）
- `PlayerInfoMenu.java`（個人資訊儀表板新增「客廳桌遊趣味統計」卡片）
- `gameplay/furniture.yml`（新增 `board-games:` 預設設定）
- `PROJECT_STATUS.md`（完工後同步里程碑）

### 9.3 分階段驗證里程碑
- [x] **Phase 1：純邏輯與數學引擎** — 完成三款遊戲引擎、桌靈 AI、`TabletopRayMath` 與全套 JUnit 5 測試。
- [x] **Phase 2：家具本體與持久化** — 註冊 2×2 胡桃木棋盤桌、`FurnitureDatabaseMigration.v2()`、`BoardGameRepository` 與序列化測試。
- [x] **Phase 3：全息投影、3D 桌面渲染與雙端互動** — 完成 `BoardGameRenderer`、`BoardGameManager`、`BoardGameListener`、骨牌翻轉動畫、防卡桌保護、旁觀加油與 `BedrockBoardGameForms`。
- [x] **Phase 4：統計整合與完整回歸驗證** — 串接 `PlayerInfoMenu`、`BedrockMainForms`、更新 `gameplay/furniture.yml`、跑完 `.\gradlew.bat build --no-daemon` 全套測試並確認零回歸。
