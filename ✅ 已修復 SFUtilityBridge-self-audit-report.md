# SFUtilityBridge 實機體驗與程式碼自檢報告（✅ 已修復）

> 檢查時間：2026-12-19  
> 修復完成：2026-12-19  
> 驗證結果：`.\gradlew.bat build --no-daemon` 通過（`BUILD SUCCESSFUL`，全部 JUnit 5 單元測試通過）。  
> 檢查範圍：近期新增之飾品欄、生態釣魚、裝備詞綴／菁英怪、Apotheosis 擴充、Slimefun 經驗研究解鎖、靈魂火焰轉化，以及主選單／基岩版表單整合。

---

## 🔴 高優先（玩家會遇到功能異常或完全沒效果）

### 1. 藥水護符「原版工作台充能」可能無法拿取成品或造成刷物
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/accessory/PotionCharmCodec.java`（L164–L215）
- **現象**：目前只在 `PrepareItemCraftEvent` 中偵測「Slimefun 護符 + 原版藥水」並呼叫 `inv.setResult(result)`，**沒有註冊對應的 `Recipe`，也沒有監聽 `InventoryClickEvent` 處理點擊合成結果格與扣除材料**。
- **影響**：在 Paper 26.3 中，當 `event.getRecipe() == null` 時手動塞入 `setResult(...)`，玩家點擊合成格往往**拿不出來**，或在 Shift 點擊時無法正確扣除護符與藥水（可能刷物或留空瓶異常）。
- **額外體驗問題**：
  - 充能後的 Lore 目前顯示英文 key（例如 `✦ 藥水充能：speed II (180 秒)`），對中文玩家偏生硬。
  - 遊戲內完全沒有任何配方提示或指南書說明「要去原版工作台把 Slimefun 護符＋藥水合在一起」。
- **建議修法**：
  1. 補上 `InventoryClickEvent`（針對 `SlotType.RESULT`）正確發放充能護符並消耗 1 個護符與 1 瓶藥水（歸還空玻璃瓶），並禁止 Shift 批次異常操作；或改為在飾品欄「藥水護符頁」內直接點擊背包藥水幫護符充能（體驗更直覺、基岩版也零障礙）。
  2. 補上常見正面藥水效果的繁體中文名稱對照表（速度、力量、急迫、抗火、夜視、再生、抗性等）。

### 2. 「補給強化手鐲」可合成、可裝備，但實際上沒有任何效果
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/accessory/AccessoryType.java`（L30–L31）、`AccessorySlimefunRegistry.java`（L69–L81）
- **現象**：`RESTOCK_AMP_BRACELET（補給強化手鐲）` 的說明寫著「強化隨身自動補貨與整理體驗（冷卻減免）」，玩家需要花強化合金錠＋終界箱＋鋼錠合成，還需要 30 級 Slimefun 研究解鎖，但**目前全專案沒有任何程式碼檢查玩家是否裝備了這條手鐲**（只有 `XP_RESONANCE_BRACELET` 有實際掛載經驗分流）。
- **影響**：玩家花材料做完戴上去會覺得「壞掉了／沒反應」。
- **建議修法**：在 `AccessoryEffectEngine` 新增 `hasActiveBracelet(Player, AccessoryType)` 查詢方法，並接入：
  - `AutoRestockManager`：裝備時自動補貨同時支援從副手／背包補充方塊、箭矢與工具，或額外提供食物自動補位。
  - `AutoSortManager` / `CooldownManager`：裝備時整理冷卻減半，或給予額外便利增益（例如拾取半徑微幅磁吸）。

---

## 🟡 中優先（玩家會一頭霧水或覺得怪怪的）

### 3. 重鑄台要吃「詞綴寶石粉」，但介面沒教玩家怎麼取得
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/affix/ReforgeGui.java`（L90–L92）、`apotheosis/GemCrushingListener.java`
- **現象**：重鑄台第 2／3 檔位顯示 `消耗寶石粉：2（持有 0）`，但畫面上沒有任何提示說明寶石粉要透過「把詞綴寶石丟地上，從上方砸下鐵砧」或「飾品欄分解重複探索寶物」取得。
- **影響**：玩家看到缺寶石粉，打開 Slimefun 指南書也搜不到寶石粉配方，會以為缺少實作。
- **建議修法**：
  1. 在 `ReforgeGui` 的說明格與不足提示裡加一行：`&8提示：寶石丟地用鐵砧砸碎，或分解重複探索寶物可得寶石粉`。
  2. 在 `ConvenienceGuideMenu` 補上詞綴／寶石／鐵砧砸粉專區說明。

### 4. 基岩版「飾品分頁表單」沒顯示已裝備的飾品名稱
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/bedrock/BedrockAccessoryForms.java`（L83–L96）
- **現象**：基岩版玩家打開飾品頁時，已裝備槽位的按鈕只寫：
  - `槽 #1 [✔啟用] 切換暫停／啟用`
  - `槽 #1 取回背包`
  沒有列出該槽位實際裝的是哪一件飾品（例如「夜鷹目鏡」或「秘銀戒指」）。
- **影響**：探索頁有 2 個寶物槽、戰鬥頁有 2 個戒指槽，基岩版玩家根本分不清哪格是哪件。
- **建議修法**：從 `eq.getItemMeta().displayName()` 擷取純文字名稱顯示在按鈕上，例如 `槽 #1 夜鷹目鏡 [✔啟用]`。

### 5. 「世界便利功能總覽」還沒收錄近期 5 大新系統
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/gui/ConvenienceGuideMenu.java`、`bedrock/BedrockMainForms.java`（`openConvenienceGuideForm`）
- **現象**：目前指南選單仍停留在舊的 8 張卡片（特化命名、銅塊氧還、蜂箱、基岩穿透、村民背包、栓繩、農牧、特殊附魔），以下新玩法玩家完全看不到遊戲內說明：
  1. **裝備詞綴、寶石鑲嵌與鐵砧砸寶石粉**
  2. **菁英怪與世界階級（主世界／地獄／終界／Galactifun 星球）**
  3. **生態釣魚、釣魚工作台（T1→T5 升階／模組）與圖鑑稱號**
  4. **飾品欄（`/acc`）與藥水護符充能方式**
  5. **靈魂火焰世界內轉化（沙子→靈魂沙等 6 組配方）**
- **建議修法**：將 `ConvenienceGuideMenu` 擴為 36 或 45 格（或分 2 頁），同步補齊基岩版 `openConvenienceGuideForm` 文字卡片。

### 6. 舊裝備殘留的 `[ZWSP]` 框框要等重鑄才會消失
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/lore/LoreSectionCoordinator.java`
- **現象**：今天已經修掉新版生成的 `[ZWSP]` 框框，但在更新前已經生成的詞綴裝備、特殊附魔書或食物，舊 Lore 裡的 `\u200B` 會一直留著，直到該物品重新重鑄／鑲嵌／觸發 Lore 重寫。
- **影響**：老玩家一早登入看到背包裡舊的史詩裝還是帶著 `[ZWSP]`，可能會誤以為沒修好。
- **建議修法**：在 `PlayerJoinEvent`（或手持／點擊裝備時）做一次輕量掃描，只要偵測到 Lore 內含 `\u200B\u200C`／`\u200B\u200D`／`\u200B\u200E`，就直接把零寬字元清掉並轉寫為新的 `insertion` 標記，全服舊裝自動無痛升級。

### 7. 「自動漁網」與「生態釣魚圖鑑」的關係容易誤會
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/farm/AgroMachineService.java`（`SFU_AUTO_FISHER`）、`fishing/FishingCatchListener.java`
- **現象**：`自動漁網`（農牧系統）只會產出原版魚獲，不會觸發 36 種生態收集魚或解鎖圖鑑；但兩個系統都叫「釣魚／漁網」，玩家可能會架自動漁網想掛機刷圖鑑。
- **建議修法**：在 `SFU_AUTO_FISHER` 物品 Lore 補一句 `&8（僅產出原版漁獲，生態收集魚需手動垂釣）`，避免玩家誤解。

---

## 🟢 低優先（視覺排版與小細節打磨）

### 8. Java 主選單「生存與背包」分頁按鈕浮在黑色分隔玻璃上
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/gui/MainMenu.java`（L197–L211）
- **現象**：`🐟 生態釣魚圖鑑`（槽 40）與 `💍 飾品欄`（槽 42）目前放在第 5 排（槽 36～44），該排原本是黑色玻璃分隔線，而且 40／42 偏右不對稱。
- **建議修法**：將第 3 排與第 4 排重新排成對稱的 5+5（例如第 3 排 `19, 20, 22, 24, 25`，第 4 排 `28, 29, 31, 33, 34`），把第 5 排還給乾淨的分隔線。

### 9. 靈魂火焰轉化設定鍵尚未列入 `ConfigManager` 遷移清單
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/config/ConfigManager.java`（L71–L76）
- **現象**：`gameplay/survival.yml` 已新增 `soul-fire-alchemy`，開服時 `ConfigManager` 會自動補進新鍵值到 `gameplay/survival.yml`（功能完全正常），但 `MODULE_SECTIONS` 清單還沒加上 `"soul-fire-alchemy"`（僅影響從舊版單一 `config.yml` 遷移的冷門情境，建議順手補上保持一致）。

### 10. Slimefun 經驗研究剛上線，老玩家需要補解鎖既有機器
- **位置**：`src/main/java/com/kubryan/sfutilitybridge/research/SfuResearchRegistry.java`
- **現象**：剛啟用 15 項 SFU 研究後，已經蓋好機器的老玩家在「再次合成」同款機器時會需要先花 10～35 級經驗解鎖一次（已放置的機器與既有物品仍可正常運作不受影響）。
- **建議**：因為已採用輕量定價（10～35 級）且可透過「科技研究助手」與經驗銀行快速解鎖，體感負擔很低；更新公告時順口提醒玩家一聲即可。

---

## 修復紀錄清單

- [x] **#1 藥水護符原版工作台充能安全領取＋中文名稱＋介面提示**（`PotionCharmCodec.java`、`AccessoryHubMenu.java`、`AccessorySystemTest.java`）
- [x] **#2 補給強化手鐲實際效果實裝**（`AccessoryEffectEngine.hasActiveBracelet`、`AutoRestockManager.java` 食物／投擲消耗品自動補貨、`CooldownManager.java` 冷卻時間 -25%、`AccessoryType.java` Lore 同步）
- [x] **#3 重鑄台寶石粉取得提示**（`ReforgeGui.java`）
- [x] **#4 基岩版飾品頁與選擇器顯示物品名稱**（`BedrockAccessoryForms.java`）
- [x] **#5 世界便利功能總覽擴充 45 格收錄 5 大新系統＋同步基岩版表單**（`ConvenienceGuideMenu.java`、`BedrockMainForms.java`）
- [x] **#6 舊裝備殘留 `[ZWSP]` 登入自動清理**（`LoreSectionCoordinator.sanitizeLegacyMarkers`、`AccessoryEffectEngine.onJoin`、`LoreSectionCoordinatorTest.java`）
- [x] **#7 自動漁網補充「僅產出原版漁獲」提示**（`AgroMachineService.java`）
- [x] **#8 Java 主選單「生存與背包」改為 5+5 對稱排版，還原第 5 排分隔線**（`MainMenu.java`）
- [x] **#9 `ConfigManager.MODULE_SECTIONS` 補上 `soul-fire-alchemy`**（`ConfigManager.java`）
- [x] **#10 說明確認**：Slimefun 研究採輕量 10～35 級，已放置機器不受影響；更新公告順帶提醒即可。
